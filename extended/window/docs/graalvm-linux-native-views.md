# Native views in the GraalVM X11 window (#362, compose-rust darkpyonix #932)

`linux-native-views.md` is the SPEC for both X11 windows. Its rules (container per slot, holes as
the container's shape, focus read from the server, placement after the present, stacking,
lifecycle, the error trap) are not repeated here. This document says how `graalvm/graalvm-linux`
meets them.

Paths are relative to `extended/window/`.

## The X requests are the shared C

Every X request a slot makes is in `linux-shared/c/x11_native_views.{c,h}`, the file the
Kotlin/Native window reaches through cinterop. The GraalVM window compiles the same file into
its image and binds its eleven entry points with `@CFunction`. There is no second copy of the
X sequence.

| `x11_native_views.h`               | Kotlin (`X11NativeViews.kt`)                  |
|------------------------------------|-----------------------------------------------|
| `dxc_x11_error_trap_install`       | `installX11ErrorTrap()`, when the window opens |
| `dxc_native_view_shape_version`    | `X11NativeViewCalls.shapeVersion`             |
| `dxc_native_view_has_input_shape`  | `hasInputShape`                               |
| `dxc_native_view_attach`           | `attach`                                      |
| `dxc_native_view_place`            | `place`                                       |
| `dxc_native_view_set_visible`      | `setVisible`                                  |
| `dxc_native_view_focus`            | `focus`                                       |
| `dxc_native_view_focus_scene`      | `focusScene`                                  |
| `dxc_native_view_detach`           | `detach`                                      |
| `dxc_native_view_restack`          | `restack`                                     |
| `dxc_native_view_focus_owner`      | `focusOwner`                                  |

- Every entry point takes the display and the top-level window now, as on Kotlin/Native. The
  display and the window id are the ones `dxc_native_window_open` already answers
  (`struct dxc_native_window`'s `queue` and `window`), so `x11_window.c` gains no accessor.
- `SharedX11NativeViewCalls` is the `@CFunction` side: one Kotlin call per entry point, arrays
  and out parameters in `UnmanagedMemory` freed before the call returns, the display a word made
  at each call. `X11NativeViewCalls` is the interface it implements, so a JVM test answers the C
  itself.
- `X11NativeViewsBackend` is the `NativeViewSlotsBackend`: `LinuxNativeViewsBackend` over the
  same calls, step for step. What was asked for is kept, and `apply()` gives it to the X windows
  after a present and at the end of a pump turn. The shape is `NativeViewRegion.visibleRects()`,
  computed in common and passed as words (`x, y, w, h` per rectangle, container coordinates).
- The error trap is the shared C's. Only `BadWindow` naming a slot's child or container answers
  `GONE`, and the slot does nothing more until it is detached; `BadMatch` answers OK. Errors
  outside a trap go to the handler that was there before. The handler is plain C: no upcall into
  Java runs inside an Xlib callback.

## The window

- `X11Window.nativeViews` is `NativeViewSlots(backend, key = false)`, made with the window and
  kept for its life. After `close` the views answer as a closed window's: `parentHandle` is 0 and
  nothing is attached.
- The public `X11Window()` is a secondary constructor that builds the shared backend itself. The
  primary one, which takes the backend and what closing does to the C window, is `internal`, so a
  caller of the public one never needs `@InternalWindowApi` (the leak #373 fixed for Win32).
- `open` calls `dxc_x11_error_trap_install()` after the display opens, so the trap is the
  process's first X error handler and chains to any installed before it.

## SHAPE 1.1

- The first `attach` asks `dxc_native_view_shape_version` once per display and keeps
  `dxc_native_view_has_input_shape`'s answer.
- Without SHAPE 1.1 every `attach` answers false, and the first refusal writes one line on
  standard error naming the server's SHAPE version. `nativeViews` is still non-null. No degraded
  mode.
- The image links `-lXext` beside `-lX11 -lGL`: the SHAPE calls are libXext's. This is a link
  requirement for the application's native-image build, written in the README and CHANGELOG.
  The runtime check stays: a server without SHAPE 1.1 links fine and refuses views.

## Focus

The pump in `x11_window.c` no longer decides focus from events.

- `FocusIn`/`FocusOut` on the top level or a slot's child (the slot selects `FocusChangeMask` on
  it) set `dxc_focus_dirty` when they pass the focus trigger test (mode not
  `NotifyGrab`/`NotifyUngrab`, detail not `NotifyPointer`, `NotifyPointerRoot` or
  `NotifyDetailNone`), the C twin of `LinuxNativeViewsBackend.isFocusTrigger`.
- `DestroyNotify` closes the window only for the top level. For a slot's child (heard through the
  container's `SubstructureNotifyMask`) it sets `dxc_focus_dirty`: the focus it had reverted to
  its parent. The slot learns it is gone at its next request.
- `ConfigureNotify` for a slot's child is not the window's size: it is skipped.
- Each pump turn, Kotlin asks `dxc_native_take_focus_dirty()` (or its own flag, set when a slot is
  detached or found gone). If set, `readFocus` asks the shared focus-owner query, maps it to
  `FocusAnswer.Outside`, `Scene` or `Slot(id)` (a container holding the focus is moved to the top
  level and is the scene), and calls `slots.focusChanged(answer)`. The events it answers go to
  `WindowListener.onEvent`.
- `onFocusChanged` still fires for the top-level window, when the answer moves between outside and
  inside it; a slot taking the focus does not unfocus the window. `isFocused` and `isKey` follow
  the answer.
- Kotlin tells the C the answer with `dxc_native_set_focus(focused, view)`. While a view has the
  focus, `KeyPress`/`KeyRelease` reaching the top level came up from the view and are dropped
  before the input method sees them, and the input method's focus is unset.

## Pointer

- Motion and buttons over a shown slot came up from a view whose client does not take them: the
  window drops them when `slots.covers(x, y)`.
- The GraalVM window selects no crossing events, so it reports no `POINTER_ENTER`/`EXIT` at all,
  with or without views. The SPEC's crossing rules come with crossing events, not with this issue.

## Close ordering

`X11Window.close`, in this order:

1. `slots.detachAll()`: each slot is unfocused, its child unmapped, its mask restored, reparented
   to the root and its container destroyed, while the top level still exists.
2. The window is closed (`ACTION_CLOSE` and a pump, as before).
3. `parentHandle` is 0 from here on, and `attach` answers false.

## Tests

**No display** (`graalvm-linux/test`, JVM, every host), `X11NativeViewsTest`:

- `focus_answers_map_codes_to_focus_answer`: the focus owner's codes give `Outside`, `Scene`,
  `Slot(id)`; a container holding the focus is moved to the scene.
- `place_passes_visible_rects_as_words_in_container_coordinates`: the words given to `place`
  equal `visibleRects()`, and nothing is sent before `apply` or when nothing changed.
- `closing_the_window_detaches_every_slot_in_order_before_it_is_destroyed`: as
  `Win32NativeViewsTest`, with a recording backend and a recorded close.

**C under Xvfb**: the shared C's own suite (`linux-shared/c/test/x11_native_views_test.c`, run by
the Kotlin/Native workflow) covers the requests and the trap. `graalvm-linux/test/c/native_views_test.c`
covers what is this window's, its pump, named as the `LinuxNativeViewSlotTest` cases it matches:

- `focus_moving_to_an_inferior_does_not_unfocus_the_window`
- `focus_is_reported_as_the_server_moves_it`
- `the_child_keeps_its_size_when_the_clip_cuts_it_and_when_it_scrolls` (and its configure is not
  the window's size)
- `a_destroyed_child_marks_only_its_slot_gone_and_the_process_lives`
- `a_key_that_reaches_the_top_level_while_a_slot_has_the_focus_is_the_slots`

The workflow builds it with `-lX11 -lXext -lGL` and the shared C, and checks with `nm` that
`x11_native_views.o` defines the eleven entry points the Kotlin binds and `x11_window.o` the two
focus calls.

## Assessment: the slot bookkeeping in common

`X11NativeViewsBackend` (GraalVM) and `LinuxNativeViewsBackend` (Kotlin/Native,
`native/linux/src/LinuxNativeViews.kt`) are the same state machine over the same eleven C calls:
the `Slot` record (asked-for region and visibility, applied region, child rect, shape, mapped,
gone), the SHAPE 1.1 check once per display, the deferred focus (`focusWaiting`), `apply` and
`applySlot` (the flags diff, `visibleRects()` as words, map and unmap), the stacking of mapped
containers, `answer` marking a slot gone on `GONE`, and `readFocus`'s mapping of the focus owner
to `FocusAnswer` (a container holding the focus is moved to the scene). None of that is platform
code: it uses only `PixelRect`, `NativeViewRegion`, `visibleRects` and `FocusAnswer`, all in
common already.

What could move to `common`, behind `@InternalWindowApi` (common already carries X11-only helpers
such as `X11Chrome` and `X11Scale`):

- `X11NativeViewCalls` as it is in this module: the eleven calls with the display and X ids as
  `Long`, and the `OK`/`GONE`/flag/focus constants. Kotlin/Native converts at its binding
  (`Window` is `ULong` there, the display a `CPointer`), a few lines.
- The backend, about 200 lines, taking the calls, `display()`, `window()` and
  `focusMayHaveMoved()` as `X11NativeViewsBackend` does now, plus `isContainer(id)` and a
  `childDestroyed(id)` for the Kotlin/Native connection's `DestroyNotify` routing. (The GraalVM
  pump only marks the focus dirty and lets the slot's next request answer `GONE`; both end with
  the slot gone.)
- `isFocusTrigger` as a function of the event's `mode` and `detail`, so Kotlin/Native keeps one
  copy (the GraalVM pump keeps its C twin, `dxc_is_focus_trigger`).
- The fake-calls tests (`X11NativeViewsTest`'s first two), run for both windows.

What stays per window: the binding of the calls (`SharedX11NativeViewCalls` with `@CFunction` and
`UnmanagedMemory`, about 90 lines; the cinterop one with `memScoped`, about as many), routing
events into the backend, and when each window calls `apply` and `readFocus`.

Net: about 200 of this module's 450 lines, and most of `LinuxNativeViews.kt`, become one copy.
The cost is one more internal common API that both modules must agree on. The two copies were
written step for step, yet this PR's review found one slip in this copy: an empty shape (holes
covering the whole bounds) was passed as NULL, which clears the shape and shows the whole view.
It is fixed here. Kotlin/Native passes `IntArray(0).toCValues()`, whose pointer is not promised
to be non-null either, so it is worth the same check there. A shared copy would have one place to
get it right. Not done in this PR.
