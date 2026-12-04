# Native views in the GraalVM X11 window (#362, compose-rust darkpyonix #932)

`linux-native-views.md` is the SPEC for both X11 windows. Its rules (container per slot, holes as
the container's shape, focus read from the server, placement after the present, stacking,
lifecycle) are not repeated here. This document says how `graalvm/graalvm-linux` meets them, which
the shared SPEC covers in one short section. Nothing here is implemented yet. Tests come first.

Paths are relative to `extended/window/`. The base is `feat/linux-native-view-slots` (#374, with #373).

## Where it starts

- `graalvm-linux`'s `X11Window` has no `nativeViews` (the default `null`).
- All X calls are in `c/x11_window.c`, bound with `@CFunction` in `X11Natives`. The C keeps one
  window per process: `static Display *dxc_display`, `static Window dxc_window` (`:105-106`).
  `close` sends `ACTION_CLOSE` and pumps once. The C destroys the window (`:1472`).
- The C pump (`dxc_pump_events`, `:1025`) does not check `xany.window`. `FocusIn`/`FocusOut`
  set `dxc_focused` (`:1125-1131`) with no look at mode or detail.
- No `XSetErrorHandler`. The C is built with `cc -c c/x11_window.c` and linked with
  `-lX11 -lXext -lGL` (`.github/workflows/extended-window-graalvm-linux.yml`). `shape.h` is not
  included yet.
- The Kotlin/Native backend (`native/linux/src/LinuxNativeViews.kt`, `LinuxNativeViewsBackend`)
  and `X11ErrorTrap.kt` are written in Kotlin over cinterop. Neither can run under native-image.
- The Windows analogue (`graalvm-windows/.../Win32NativeViews.kt`) binds the shared C
  (`dxc_native_view_*`) with `@CFunction` and wraps it in common's `NativeViewSlots`.
  `Win32GraalWindow.close` calls `slots.detachAll()` before it destroys the window.

## Decisions

1. **A C backend in `x11_window.c`, not a reuse of the Kotlin one.** The Kotlin/Native backend
   cannot be shared: it is cinterop code, and the GraalVM module is a JVM module. Binding Xlib
   function by function with `@CFunction` from Kotlin would give one downcall per request, and
   the error handler would have to be a `@CEntryPoint` upcall that runs while Xlib holds its
   lock. Instead the C gets the same slot backend as the Windows C has:

   | C (`x11_window.c`)                      | `NativeViewSlotsBackend`  |
   |-----------------------------------------|---------------------------|
   | `dxc_native_view_parent()`              | `parentHandle`            |
   | `dxc_native_view_attach(id, child)`     | `attach`                  |
   | `dxc_native_view_place(id, frame, clip, rects, count)` | `place`    |
   | `dxc_native_view_set_visible(id, v)`    | `setVisible`              |
   | `dxc_native_view_focus(id)`             | `focus`                   |
   | `dxc_native_view_focus_scene()`         | `focusScene`              |
   | `dxc_native_view_restack(ids, count)`   | `restack`                 |
   | `dxc_native_view_detach(id)`            | `detach`                  |
   | `dxc_native_view_focus_now(out_id)`     | (read by the window)      |

   `place` passes `NativeViewRegion.visibleRects()` already computed in common, as int words
   (`x, y, w, h` per rectangle, container coordinates), so the C does no region arithmetic and
   the arithmetic stays tested once, without a display. `Win32NativeViews.kt` is the model for the
   Kotlin side: a `X11NativeViewsBackend` in `graalvm-linux/src/.../X11NativeViews.kt` with the
   `@CFunction` declarations (in `X11Natives`) and `UnmanagedMemory` for the rectangle words.
   The C mirrors `LinuxNativeViewsBackend` step for step: same requests, same order, same
   pending/apply split. Its comments cite the Kotlin function each part mirrors.
2. **`X11Window.nativeViews` is `NativeViewSlots(X11NativeViewsBackend, key = false)`.** It is
   created in `open` and kept until `close`. Events it returns go out through
   `WindowListener.onEvent`, as on Kotlin/Native.
3. **The window id stays C-side.** The C has one window, so the `dxc_native_view_*` calls take
   no window argument (the Windows ones do). If the C ever gets more than one window, they gain
   one, as `dxc_native_view_*` on Windows has.

## Error trap (one per process)

- `x11_window.c` gets `dxc_trap_begin()` / `dxc_trap_end(out)` with the same rules as
  `X11ErrorTrap`: `XSync` before, `XSync` after, a nested trap is part of the outer one, errors
  outside a trap go to the previous handler.
- The handler is installed once per process, by the first `XOpenDisplay` (`:1443`), with
  `XSetErrorHandler`, and the previous one is kept. Xlib has one handler per process; the
  GraalVM process has only the C's connection, so there is no second installer to race. If the
  application also loads the Kotlin/Native window in the same process (it cannot today), the
  first one wins and the other chains to it.
- The handler is plain C. No upcall into Java runs inside an Xlib callback.
- **Only `BadWindow` marks a slot gone**, and only when the resource is that slot's child or
  container. The slot then does nothing until it is detached; `detach` of a gone slot destroys
  only the container (guarded too).
- **`BadMatch` is transient.** `XSetInputFocus` on a child its own client has just unmapped is
  refused this time; nothing is reported, the window stays key, and a later `focus` works once
  the child is mapped again. Any other error in a trap is recorded and ignored, as `BadMatch` is.

## SHAPE 1.1

- `XShapeQueryExtension` and `XShapeQueryVersion` run once, after `XOpenDisplay`. The result is
  kept in `dxc_has_input_shape` (major > 1, or 1 and minor >= 1).
- Without it, `dxc_native_view_attach` returns 0 for every view, and the first refusal writes one
  line on standard error naming the server's SHAPE version and saying native views need 1.1.
  `nativeViews` is still non-null. No degraded mode.
- A test seam, `dxc_native_view_set_shape_version_for_test(major, minor)`, overrides the answer,
  as the Kotlin/Native test seam does.
- `#include <X11/extensions/shape.h>`. The link line already has `-lXext`. The native-image
  build's link flags gain `-lXext` if they lack it (open question 3).

## Focus

- The pump checks `xany.window` for each event. Events for a slot's child or container are
  handled by the slot code. `DestroyNotify` for a child (seen through the container's
  `SubstructureNotifyMask`) marks the slot gone.
- `FocusIn`/`FocusOut` on the top level or a slot's child stop setting `dxc_focused`. When they
  pass `isFocusTrigger` (mode not `NotifyGrab`/`NotifyUngrab`, detail not `NotifyPointer`,
  `NotifyPointerRoot` or `NotifyDetailNone`) they set `dxc_focus_dirty` and push one
  `DXC_EVENT_FOCUS_DIRTY` record per turn.
- On that record, Kotlin calls `dxc_native_view_focus_now(&id)` once. The C does
  `XGetInputFocus`, walks up with `XQueryTree` only when the window is not the top level, a child
  or a container, and answers: 0 outside, 1 scene (top level or a container), 2 slot `id`.
  Kotlin maps that to `FocusAnswer.Outside`, `Scene`, `Slot(id)` and calls
  `slots.focusChanged(answer)`. The returned events go to the listener. `isFocused`, the key
  change and `XSetICFocus` follow the answer; input method focus is dropped while a slot has it.
- `KeyPress`/`KeyRelease` on the top level while a slot is focused are dropped in C.

## Pointer

- The top level's mask gains `EnterWindowMask | LeaveWindowMask`. The C pushes
  `DXC_EVENT_POINTER_ENTER` / `_EXIT` by the shared SPEC's rules (`NotifyInferior` with a
  container `subwindow` is an exit, back from one is an enter, nothing while `mode != NotifyNormal`).
- Motion and buttons on the top level are dropped in Kotlin when `slots.covers(x, y)`.

## Close ordering

`X11Window.close`, in this order:

1. `slots.detachAll()`: each slot is unfocused, its child unmapped, its mask restored, reparented
   to the root and its container destroyed, while the top level still exists.
2. `ACTION_CLOSE` and the pump, as now, which destroys the top level.
3. `parentHandle` is 0 from here on (the C resets `dxc_window` to `None` after `XDestroyWindow`).

The C's own window destroy also detaches any slot still there before `XDestroyWindow`, as the
Windows C does, so a crash path never destroys a caller's window with ours.

## Tests (written first)

**No display** (`graalvm-linux/test`, JVM, run on every host):

- `X11NativeViewsTest.focus_answers_map_codes_to_focus_answer`: 0, 1, 2+id give `Outside`,
  `Scene`, `Slot(id)`.
- `X11NativeViewsTest.place_passes_visible_rects_as_words_in_container_coordinates`: a fake
  native sink records the words for one hole; they equal `visibleRects()`.
- `X11NativeViewsTest.closing_the_window_detaches_every_slot_in_order_before_it_is_destroyed`:
  as `Win32NativeViewsTest`, with a fake backend and a recorded close order.

**C under Xvfb** (`graalvm-linux/test/c/native_views_test.c`, including `../../c/x11_window.c`,
built in the workflow like `chrome_test.c`). One function per case, named as the Kotlin/Native
`LinuxNativeViewSlotTest` cases so the two lists can be compared:

- `the_child_keeps_its_size_when_the_clip_cuts_it_and_when_it_scrolls`
- `the_container_is_shaped_around_the_holes_for_drawing_and_for_the_pointer`
- `a_place_asked_for_during_a_frame_waits_for_its_present`
- `a_server_without_shape_1_1_takes_no_views_and_says_so_once`
- `each_slot_is_above_the_slots_attached_before_it_after_a_re_place`
- `focus_moving_to_an_inferior_does_not_unfocus_the_window`
- `focus_is_reported_as_the_server_moves_it`
- `a_focus_the_server_refuses_with_bad_match_leaves_the_slot_working`
- `the_pointer_crossing_into_a_slot_exits_the_scene_and_a_hole_enters_it`
- `close_gives_the_child_back_to_the_root_unmapped_and_forgets_the_parent`
- `a_destroyed_child_marks_only_its_slot_gone_and_the_process_lives` (new: `XDestroyWindow` on the
  child from a second connection, then `place`, `focus`, `detach`; the error trap hears
  `BadWindow`, the other slot still works).
- `an_error_outside_a_trap_goes_to_the_previous_handler` (new: a handler installed before open
  still hears an unrelated error).

The workflow gets a "Native views" step that builds and runs it with `-lX11 -lXext -lGL`, and
the `nm` check gains the `dxc_native_view_*` names.

## Open questions for the leader

1. **C backend vs Kotlin over `@CFunction` Xlib.** This SPEC chooses a C backend mirroring
   `LinuxNativeViewsBackend`, so there are two implementations of the same X sequence to keep in
   step. The alternative is to move the Kotlin/Native backend's X sequence into a C file both
   bindings share (as `windows-shared/c` does), with Kotlin/Native calling it through cinterop.
   That removes the duplicate but reworks #374. Which one?
2. **One window per process.** The C keeps one static window. Do the `dxc_native_view_*`
   calls take a window argument now (matching Windows) or later?
3. **native-image link flags.** Where the image's link line is set for `graalvm-linux` (the
   application's build, not this module), is `-lXext` there already, or is it a new requirement
   for users?
4. **Event delivery.** Slot focus events go out through `WindowListener.onEvent`, per the issue.
   Should `onFocusChanged` still fire for the top level's key change, as on Kotlin/Native?
5. **Test location.** The Xvfb cases are C tests (as every existing graalvm-linux display test
   is). Is a JVM-side Xvfb test through a native image wanted as well, or is the C suite enough?
