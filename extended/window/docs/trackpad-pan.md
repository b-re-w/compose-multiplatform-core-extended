# A trackpad scroll is a pan with a lift (#372, compose-rust darkpyonix #1116)

This SPEC covers the macOS windows (Kotlin/Native `native/macos` and GraalVM `graalvm/graalvm-macos`)
and the Windows window (`windows-shared`, one C window for Kotlin/Native and GraalVM). Linux X11 does
not change. Paths are relative to `extended/window/` unless they start with `compose/`. Line numbers
are at `2c1ffaa1915`.

## Status

Implemented in #401. The windows send `WindowEvent.PAN_START`, `PAN_MOVE` and `PAN_END` (25, 26,
27) for a trackpad, and the scene maps them to Compose's `PanStart`, `PanMove` and `PanEnd`:

- **macOS, both windows.** `common/src/org/thisisthepy/compose/window/AppKitScroll.kt`
  (`appKitScroll`, `AppKitScrollGesture`) is the table below, once. `MacosWindow.scrollWheel`
  calls it with the NSEvent; `appkit_window.m` writes a raw `DXC_EVENT_APPKIT_SCROLL` (64) and
  `AppKitWindow.kt`'s drain calls it with that record and the window's scale.
- **Windows.** `windows-shared/c/win32_pan.h` maps a DirectManipulation viewport's status and
  content to pan records; `c/win32_direct_manipulation.cpp` (`.h`) holds the COM objects, one
  set a window, and `win32_window.c` hands a touchpad contact to them on `DM_POINTERHITTEST`,
  updates them once a turn while a gesture is live, and pushes their records.
- **Scene.** `SceneInput.receive` sends the pan kinds at the pointer with `panGestureOffset`.
- **Linux.** Unchanged.

The edge pull reaches nested scroll since #378 (option A of "Question 1: findings"), so the scene's
edge test expects `onPostScroll`. Open questions 2, 4 and 5 are as proposed (no
`TRANSLATION_INERTIA`, Chromium's rails, the C-only kind 64); question 3 (fingers resting stop a
fling) is not in scope. The sections below are the design as it was written before #401; where
the code differs, it says so.

## Why

compose-rust pulls a page past its top and decides "open or spring back" when the gesture ends. A
touch drag ends when the finger lifts. A trackpad scroll never ends in these windows: every one of
them records it as wheel travel (`WindowEvent.SCROLL`), and the OS momentum after the lift arrives as
more wheel travel. Compose already has the model for a trackpad: `PanStart`, `PanMove`, `PanEnd`,
with a fling on `PanEnd`. The windows only have to send it.

## What was wrong before #401

**The windows.**

- **The record has no pan.** `WindowEvent.SCROLL` (`common/src/org/thisisthepy/compose/window/WindowEvent.kt:68-87`)
  is the only scroll kind. Its table says a macOS trackpad is sent as points / 10 (`:80`). The highest
  kind is `FLAGS_CHANGED = 24` (`:210`). The issue said `ACCESSIBILITY_ACTION = 23` (`:202`); 24 came
  after it.
- **The scene sends only `Scroll`.** `SceneInput.kt:102-110` (`scene/src/org/thisisthepy/compose/window/scene/`)
  maps `SCROLL` to `PointerEventType.Scroll` at `pointer.at`. No `WindowEvent` reaches `PanStart`.
- **macOS, Kotlin/Native.** `MacosWindow.scrollWheel` (`native/macos/src/org/thisisthepy/compose/window/macos/MacosWindow.kt:806-834`)
  negates `scrollingDelta`, divides precise deltas by 10 (`:820`), and never reads `phase` or
  `momentumPhase`. The momentum tail scrolls a second time.
- **macOS, GraalVM.** `appkit_window.m` (`graalvm/graalvm-macos/native/`) does the same in C:
  `dxcSend:event:` (`:713-761`), its scroll branch (`:746-751`), `scrollWheel:` (`:807`). The enum is
  at `:42-77` and `struct dxc_event` at `:92-112`. The records are read in `drainWindowEvents`
  (`src/org/thisisthepy/compose/window/graalvm/macos/AppKitWindow.kt:251-283`).
- **Windows.** `win32_window.c` (`windows-shared/c/`) has its enum at `:90-112` and its struct at
  `:119-139`. `WM_MOUSEWHEEL` and `WM_MOUSEHWHEEL` (`:5094-5102`) go through `dxc_wheel_to_scroll`
  (`c/win32_wheel.h:1-38`) and `dxc_push_scroll` (`:2514-2526`). A precision touchpad arrives here as
  wheel messages that Windows synthesizes. They have no phases, so a lift cannot be seen.
- **Linux.** `X11Window.kt:1326-1350` (`native/linux/src/`) and `x11_window.c:1063-1072`
  (`graalvm/graalvm-linux/c/`) read core buttons 4 to 7 at `SCROLL_LINES = 3` (`LinuxInput.kt:134`).
  This stays.

**Where the issue is wrong or stale.** The issue's Compose references are at `c7fc0146067`. This
branch has the v1.13.0-rc01 base, and some of that Compose changed.

1. **The sign is the other way.** The issue says a positive pan `y` moves the content down. It moves
   the content up. `TrackpadScrollingLogic` scrolls by `-panOffset` (`compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/TrackpadScrollingLogic.kt:134,148`)
   through the same path as a drag delta. A vertical scrollable reverses a drag delta, because the
   content follows the finger (`Scrollable.kt:551-563`). So a positive `panOffset.y` scrolls forward.
   `InputEventDispatchTest.panPointerEventProcessedSynchronously`
   (`compose/ui/ui/src/skikoTest/kotlin/androidx/compose/ui/platform/InputEventDispatchTest.kt:108-133`)
   pins it: a `PanMove` of (0, 40) moves a `verticalScroll` off 0. iOS builds the offset the same way,
   as previous position minus position (`compose/ui/ui/src/iosMain/kotlin/androidx/compose/ui/window/InputViews.ios.kt:514`).
   A pan has the sign of `SCROLL`.
2. **An edge pan no longer reaches nested scroll.** At `c7fc0146067`, `canConsumeDelta` checked only
   the axis. On this branch the 1-D logic asks `ScrollingLogic.canConsumeDelta`
   (`TrackpadScrollingLogic.kt:48`, `NonTouchScrollingLogic.kt:133-140`). That is `canScrollBackward`
   or `canScrollForward`. A pull past the top of a `verticalScroll` at 0 is dropped
   (`TrackpadScrollingLogic.kt:135,150`). It is not scrolled, not sent to `onPreScroll`/`onPostScroll`,
   and not sent to overscroll. Only `PanEnd` always passes (`:150`). It ends in
   `onScrollStopped(velocity)` (`:191`) and `dispatchPreFling` (`Scrollable.kt:697-705`), with
   about zero velocity. The issue's nested-scroll test expects `onPostScroll` for that pull. It would
   fail here. See open question 1.
3. **The flags are gone.** `ComposeUiFlags.isTrackpadGestureHandlingEnabled` and the foundation flag of
   the same name do not exist on this base. Trackpad scrolling is always on. The trackpad flags left
   are `isTrackpadPanHoverFixEnabled` (`compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/ComposeUiFlags.kt:138`)
   and `isTrackpadPinchReinterpretationEnabled` (`:147`). Both are true, and neither stops a pan.
4. **Moved lines.**
   - `PanStart = 10`, `PanMove = 11`, `PanEnd = 12` are at `PointerEvent.kt:334,342,346`.
   - The routing is in `AbstractScrollableNode.kt:161-169`, not `Scrollable.kt:582-590`.
   - `Scrollable.kt:320-325` makes the trackpad logic.
   - `ComposeScene.sendPointerEvent` with `panGestureOffset` is at `ComposeScene.skiko.kt:215-227`,
     and the multi-pointer form is at `:250-261`.
   - `SyntheticEventSender` is at `SyntheticEventSender.skiko.kt:89-109,289-297,333-348`.
   - In the window layer: `MacosWindow.kt:806-834`, `appkit_window.m:92` (struct), `:746-751` and
     `:807`, `win32_window.c:2514-2526` and `:5094-5102`.
5. **"Compared by a test" is weaker than it sounds.** `win32_shared_test.c` includes
   `cinterop/include/win32_window.h`. It fixes the struct layout (`c/test/win32_shared_test.c:34-36`)
   and checks a few kind numbers (`:1398-1399`). Nothing compares the header's enum with the copy in
   `win32_window.c`, which does not include the header (`:45-81`). The rule below closes that gap
   for the new kinds.
6. **`directmanipulation.h` and mingw do not meet.** The window's C and C++ are compiled by MSVC
   against the Windows SDK (`.github/workflows/extended-window-windows-shared.yml:86-92`,
   `cinterop/win32_window.def:1-7`). Kotlin/Native's mingw headers only read `win32_window.h`
   through cinterop. See "Headers".
7. **The macOS test recipe needs two fixes.** See "Tests".

## The record

Three new kinds in `WindowEvent`, the next free numbers:

| Kind | Number | `x`, `y` |
|---|---|---|
| `PAN_START` | 25 | 0, 0 |
| `PAN_MOVE` | 26 | this step's pan offset |
| `PAN_END` | 27 | 0, 0 |

- **Units.** Scene pixels, the unit of a pointer's place: points × backing scale on macOS, and client
  pixels on Windows (the window is per-monitor aware, `win32_window.c:7072`). `SCROLL` stays in
  lines.
- **Sign.** Compose's `panOffset`, which is the sign of `SCROLL`. A positive `y` asks for what is
  below, so the content moves up. A positive `x` asks for what is to the right. The OS has already
  applied the user's natural-scrolling setting, as it has for `SCROLL`.
- **Time.** `timeMillis` is the OS event time, on the clock `SCROLL` uses. Compose's velocity tracker
  reads a gap of more than 40 ms before the last sample as a stop
  (`compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/input/pointer/util/VelocityTracker.kt:31,266`).
  So the fling after a lift depends on these times. A pan record is never `TIME_UNKNOWN`. If it were,
  the scene would time a whole batch at the moment it was read.
- **Other fields.** `buttons` holds the held buttons and `modifiers` the modifier flags, as `SCROLL`
  has them. `keyCode`, `codePoint` and `text` are empty.
- **Ordering, which every window guarantees.**
  - A `PAN_MOVE` or `PAN_END` comes only after its gesture's `PAN_START`.
  - Every `PAN_START` is closed by exactly one `PAN_END` before the next `PAN_START`.
  - Nothing of a gesture follows its `PAN_END`. Momentum is neither `PAN_MOVE` nor `SCROLL`.
  - A mouse wheel stays `SCROLL`, unchanged, and may come between pan records.
- **Common lists that grow.** The pan kinds join the pointer kinds in `win32SharedEvent`
  (`common/src/org/thisisthepy/compose/window/Win32Keys.kt:73`), so Windows modifiers reach the
  shared bits. They also join `HeldModifiers.heard` (`ModifierKeys.kt:78-79`).

**Keeping the C enums in step.** Each C file that names a kind keeps its own enum, as now.

- **`windows-shared`.** The three kinds go into both `c/win32_window.c` and
  `cinterop/include/win32_window.h`. A new `c/win32_pan.h` (below) defines `DXC_PAN_START 25`,
  `DXC_PAN_MOVE 26`, `DXC_PAN_END 27`. That gives a chain of checks:
  - `win32_window.c` checks with `_Static_assert` that its `DXC_EVENT_PAN_*` equal `win32_pan.h`'s.
  - `win32_shared_test.c` does the same with the header's.
  - `Win32RecordsTest.kt` asserts that the header constants cinterop exposes equal
    `WindowEvent.PAN_*`.

  Together these tie the `.c` file, the header and Kotlin.
- **`graalvm-macos`.** `appkit_window.m` never sends a pan kind, because the decision is made in
  Kotlin (below). It gets one C-only raw kind, `DXC_EVENT_APPKIT_SCROLL = 64`, outside the shared
  numbers. This follows Linux's `DXC_EVENT_TEXT_PASTE = 64` (`x11_window.c:50`), which `X11Window.kt:567`
  names on the Kotlin side. `AppKitWindow.kt` names it the same way. `appkit_window_test.m` checks
  the record it writes.
- **`graalvm-linux`.** No pan kinds are added.

## The scene

`SceneInput.receive` gets three branches beside `SCROLL`:

```kotlin
WindowEvent.PAN_START, WindowEvent.PAN_MOVE, WindowEvent.PAN_END -> sendPointerEvent(
    eventType = PanStart | PanMove | PanEnd,
    position = pointer.at,
    panGestureOffset = Offset(event.x, event.y),
    timeMillis = timeMillis,
)
```

The type is `PointerType.Mouse`, the overload's default, as for `SCROLL`. `ScenePointer.heard`
ignores the pan kinds: a pan has no place of its own.

**What the scene repairs and what it does not.** `SyntheticEventSender` repairs a missing start and
an overlapping start. It never repairs a missing end.

- **A `PanMove` or `PanEnd` with no pan in progress.** One synthetic `PanStart` is inserted first
  (`SyntheticEventSender.skiko.kt:333-340`). It has a zero offset and no history (`:381-410`), so
  `TrackpadScrollingLogic` ignores it (`TrackpadScrollingLogic.kt:125-131`). Several `PanMove`s get
  one start. Tests: `SyntheticEventSenderTest.kt:656-700`.
- **A lone `PanEnd`.** It becomes `PanStart` and `PanEnd`, and then a fling of about zero velocity
  with `onPreFling`.
- **A `PanStart` during a pan.** A synthetic `PanEnd` is inserted first (`:342-348`). That ends the
  first gesture, with its fling.
- **No `PanEnd` at all.** Nothing ends the pan. The scrollable's coroutine waits in `busyReceive`
  (`TrackpadScrollingLogic.kt:180-181`). That asks for a frame every frame (`NonTouchScrollingLogic.kt:113-124`)
  until some other end arrives. That is the reason for the ordering guarantee: a window may leave
  out a start, but never an end.

## macOS

**One decision, in common.** A new `common/src/org/thisisthepy/compose/window/AppKitScroll.kt`
lives beside `ModifierKeys.kt`. It holds the decision both macOS windows share, in the same way as
`AppKitModifierKeys`:

```kotlin
/** NSEventPhase, as NSEvent.h numbers it. */
object AppKitPhase { NONE = 0; BEGAN = 1; STATIONARY = 2; CHANGED = 4; ENDED = 8; CANCELLED = 16; MAY_BEGIN = 32 }

/** One scrollWheel: event as records. Pure: the state goes in and comes out. */
fun appKitScroll(
    panning: Boolean, phase: Int, momentumPhase: Int, precise: Boolean,
    deltaX: Double, deltaY: Double, scale: Double,
): AppKitScrollSteps   // (panning after, list of (kind, x, y))

/** Holds `panning` for one view. */
class AppKitScrollGesture { fun heard(...): List<...>; fun clear() }
```

**The table.** Rows are checked in order. *P* is "a pan is open" before the event. *d* is
`(-scrollingDeltaX, -scrollingDeltaY)`, the same negation `SCROLL` uses.

| # | Event | P | Records | P after |
|---|---|---|---|---|
| 1 | `momentumPhase != NONE` (Began, Changed or Ended) | false | nothing | false |
| 2 | `momentumPhase != NONE` | true | `PAN_END` (an `Ended` was lost) | false |
| 3 | `phase == NONE`, `momentumPhase == NONE`, precise | any | `SCROLL` d / 10, as now | P |
| 4 | `phase == NONE`, `momentumPhase == NONE`, not precise | any | `SCROLL` d, as now | P |
| 5 | `MAY_BEGIN` (fingers resting) | any | nothing | P |
| 6 | `BEGAN` | false | `PAN_START`, then `PAN_MOVE` px(d) if non-zero | true |
| 7 | `BEGAN` | true | `PAN_END`, `PAN_START`, `PAN_MOVE` px(d) if non-zero | true |
| 8 | `CHANGED` or `STATIONARY` | true | `PAN_MOVE` px(d) if non-zero | true |
| 9 | `CHANGED` or `STATIONARY` | false | `PAN_START`, `PAN_MOVE` px(d) if non-zero (a `Began` this view did not hear) | true |
| 10 | `ENDED` or `CANCELLED` | true | `PAN_MOVE` px(d) if non-zero, `PAN_END` | false |
| 11 | `ENDED` or `CANCELLED` | false | nothing (includes `MAY_BEGIN` then `CANCELLED`) | false |

- **Pixels.** `px(d) = d × scale` for precise deltas. For a phased event that is not precise, it is
  `d × 10 × scale`. AppKit counts a line as ten points: an event made in lines and marked continuous
  reads ten times larger (see "Tests").
- **The scale.** It is `backingScaleFactor`, the factor `scenePoint` (`MacosWindow.kt:1360-1363`)
  and `dxcSend:` (`appkit_window.m:718`) apply to a pointer's place. `SCROLL` is not scaled, because
  it is in lines, and `MacOsScrollConfig` turns a line into 10 dp. So a 40-point trackpad move reaches
  a column as 40 × scale pixels either way. `WheelScrollTest.a_trackpad_moves_the_column_as_far_as_the_fingers_moved`
  measures exactly that.
- **A precise device with no phase.** Some mice, and synthesized events, are precise with no phase.
  They are rows 3 and 4: a wheel, as now. Only a phase makes a pan.
- **Momentum is decided by `momentumPhase` alone,** so it needs no timer and no state. Momentum
  arrives with `phase == NONE` after the gesture's `Ended`. Rows 1 and 2 come before rows 3 and 4,
  so it never becomes `SCROLL`.
- **Fingers resting during a fling.** These send `MAY_BEGIN`, which is row 5. Compose's fling keeps
  running until a non-zero `PanMove` arrives. See open question 3.
- **When state is cleared.** `clear()` runs when the view's window closes.

**Kotlin/Native.** `scrollWheel` keeps its first-move placement (`MacosWindow.kt:815-819`). It then
calls `AppKitScrollGesture.heard(event.phase, event.momentumPhase, event.hasPreciseScrollingDeltas,
event.scrollingDeltaX, event.scrollingDeltaY, window.backingScaleFactor)`. It sends each step as a
`WindowEvent` with `pressedMouseButtons`, `modifierFlags` and `timeFromSeconds(event.timestamp)`. The
`/ 10` at `:820` moves into common, in row 3.

**GraalVM.** `scrollWheel:` writes one raw record and decides nothing:

- `kind = DXC_EVENT_APPKIT_SCROLL`;
- `x`, `y` = `scrollingDeltaX`, `scrollingDeltaY` as AppKit gives them;
- `key_code` = `phase`, `code_point` = `momentumPhase`;
- `buttons` = `pressedMouseButtons | DXC_SCROLL_PRECISE` (`1 << 24`, above every button bit) when
  the deltas are precise;
- `modifiers` and `time_millis` as now.

`drainWindowEvents` turns that record into steps with the same `AppKitScrollGesture` and the
window's scale, which `AppKitWindowPlatform.pump` already measures (`AppKitWindowPlatform.kt:110`)
and passes in. This works the way `modifierKeys.heard` turns `FLAGS_CHANGED` into keys
(`AppKitWindow.kt:280-281`). The scroll branch of `dxcSend:` (`:746-751`) goes, so both windows
convert a wheel in one place.

## Windows: DirectManipulation

A precision touchpad's two-finger scroll is read through DirectManipulation, as Chromium reads it
([`direct_manipulation_helper_win.cc`](https://chromium.googlesource.com/chromium/src/+/main/content/browser/renderer_host/direct_manipulation_helper_win.cc),
[`direct_manipulation_event_handler_win.cc`](https://chromium.googlesource.com/chromium/src/+/main/content/browser/renderer_host/direct_manipulation_event_handler_win.cc)).
Once a touchpad contact is handed to a viewport, Windows stops synthesizing `WM_MOUSEWHEEL` for it.
The viewport reports the fingers going down, moving and lifting.

**Files.**

- `c/win32_direct_manipulation.cpp` and `.h` hold the COM part. It is one C++ unit in the style of
  `win32_dcomp.cpp`: no exceptions, no RTTI, no STL, and a plain C surface. It is built with the
  same `cl /std:c++17 /GR- /EHs-c-` line and added to `dxc_win32_window.lib`.
- `c/win32_pan.h` holds the status-to-record mapping as plain C, so the test reaches it without a
  touchpad.
- `win32_window.h` names no DirectManipulation type.

**Objects, one set per window (`DxcWin`).** The order is Chromium's `CreateInstanceImpl`:

1. `CoCreateInstance(__uuidof(DirectManipulationManager), CLSCTX_INPROC_SERVER)` gives an
   `IDirectManipulationManager`. `__uuidof` is used, as in `win32_dcomp.cpp:233`, so the consumer's
   link line gains no GUID library. COM is already an STA on this thread: `dxc_accept_files` calls
   `OleInitialize` (`win32_window.c:6068-6073`, called at `:7523`).
2. `GetUpdateManager` gives an `IDirectManipulationUpdateManager`.
3. `CreateViewport(NULL, hwnd)` gives an `IDirectManipulationViewport`.
4. `ActivateConfiguration(INTERACTION | TRANSLATION_X | TRANSLATION_Y | RAILS_X | RAILS_Y)`. This is
   Chromium's set without `SCALING`, because pinch is not part of this issue, and without
   `TRANSLATION_INERTIA`. Inertia is dropped anyway. Without it the lift is a single
   `RUNNING → READY`, and no inertia animation has to be updated and thrown away. The mapping
   still handles `INERTIA`, in case the flag comes back.
5. `SetViewportOptions(DIRECTMANIPULATION_VIEWPORT_OPTIONS_MANUALUPDATE)`. Content moves only when
   the window calls `Update`
   ([options](https://learn.microsoft.com/en-us/windows/win32/api/directmanipulation/ne-directmanipulation-directmanipulation_viewport_options)).
6. `SetViewportRect` to the client size in pixels. It is set again on `WM_SIZE` with `Stop` first, as
   Chromium's `SetSizeInPixels` does.
7. `manager->Activate(hwnd)`, then `viewport->Enable()`.
8. `AddEventHandler(hwnd, handler)`. The handler implements `IDirectManipulationViewportEventHandler`
   and `IDirectManipulationInteractionEventHandler`. Then call `Update(NULL)` once.

**Contact.** `case DM_POINTERHITTEST` goes into `dxc_window_message`:

```c
UINT32 id = GET_POINTERID_WPARAM(wparam);
POINTER_INPUT_TYPE type;
if (!GetPointerType(id, &type)) type = PT_POINTER;
if (type == PT_TOUCHPAD && win->dm != NULL) dxc_dm_set_contact(win->dm, id);
```

Other pointer types keep their current path. A contact over a native view slot goes to that child
window, so the slot keeps its own scroll.

**Status → records (`win32_pan.h`).** `win32_pan.h` defines its own status numbers:
`DXC_DM_BUILDING 0`, `ENABLED 1`, `DISABLED 2`, `RUNNING 3`, `INERTIA 4`, `READY 5`, `SUSPENDED 6`.
The `.cpp` checks each one against `DIRECTMANIPULATION_STATUS` with `static_assert`, so the C test
needs no SDK COM header.

```c
struct dxc_pan { int32_t running; float last_x, last_y; };
/* Status change: writes up to two kinds, answers how many. */
static inline int32_t dxc_pan_status(struct dxc_pan *pan, int32_t previous, int32_t current, int32_t kinds[2]);
/* Content update with translation tx, ty: answers DXC_PAN_MOVE and the step, or 0. */
static inline int32_t dxc_pan_content(struct dxc_pan *pan, float tx, float ty, float *x, float *y);
```

| Event | Records | Then |
|---|---|---|
| status → `RUNNING`, not running | `PAN_START` | running; last = (0, 0) |
| status → `RUNNING`, running | nothing | |
| status `RUNNING` → `INERTIA` | `PAN_END` | not running |
| status `RUNNING` → `READY`, `ENABLED`, `DISABLED` or `SUSPENDED` | `PAN_END` | not running |
| status → `READY` | (after the above) | `ZoomToRect(0, 0, w, h, FALSE)` resets the content, as in Chromium |
| content update, running | `PAN_MOVE` (−(tx − last_x), −(ty − last_y)) if non-zero | last = (tx, ty) |
| content update, not running | nothing (inertia, or the reset's own update) | |

- **Translation.** It is `GetContentTransform` `xform[4]`, `xform[5]`, in client pixels. It is not
  divided by the scale, because Chromium divides only to get DIPs and the scene measures in pixels.
- **Sign.** Chromium sends `offset − last` as a gesture scroll delta, which is the content's motion.
  `panOffset` is the opposite, so it is negated. The hardware check confirms it.
- **Pushing records.** `dxc_push_pan(kind, x, y)` pushes them with `pointer_buttons` and
  `held_modifiers`, as `dxc_push_scroll` does.
- **Time.** It is `GetTickCount()` read unsigned 32-bit, the clock `GetMessageTime` counts on
  (`win32_window.c:2495-2500`). These callbacks run inside `Update`, not inside a message, so
  `GetMessageTime` would be stale.

**Update cadence.** DirectManipulation reads the touchpad on its own thread. With `MANUALUPDATE` the
viewport's content and status move only when `IDirectManipulationUpdateManager::Update` is called
([Update](https://learn.microsoft.com/en-us/windows/win32/api/directmanipulation/nf-directmanipulation-idirectmanipulationupdatemanager-update)).
Chromium calls `update_manager_->Update(nullptr)` from `OnAnimationStep`, once per compositor frame
("Simulate 1 frame"). It adds the animation observer on `OnInteraction(DIRECTMANIPULATION_INTERACTION_BEGIN)`
and removes it on `INTERACTION_END`, and it passes no frame-info provider. Here:

- **Begin and end.** `OnInteraction` arrives through the thread's message queue, so it fires inside
  `dxc_pump_messages`. `BEGIN` sets `win->dm_live`, and `END` clears it once the status has left
  `RUNNING`.
- **One `Update` a turn.** `dxc_native_pump` (`win32_window.c:5651-5672`) runs once per turn,
  whatever the frame clock does. After `dxc_pump_messages` it calls `Update(NULL)` for every window
  with `dm_live`. The handler's callbacks run inside that call, on this thread, and push records
  that the same turn drains. That is Chromium's cadence, one update per frame, without a
  compositor observer.
- **No long sleep during a gesture.** While any window has `dm_live`, the wait before the pump
  (`:5652-5664`) is capped at one display period (`DwmGetCompositionTimingInfo`, else 16 ms).
  DirectManipulation posts nothing between updates. Without the cap, an idle host's long timeout
  would hold the pan.
- **Once more on contact.** `DM_POINTERHITTEST` also calls `Update` once after `SetContact`, so
  `RUNNING` is seen in the turn the fingers moved.
- **No frame-info provider.** Its only job is latency prediction for a compositor that draws the
  viewport's content. Nothing here draws DirectManipulation's content.

**Headers.** The C++ unit includes `<directmanipulation.h>` from the Windows SDK that MSVC uses. The
SDK ships it with the Windows 8 SDK and later. Kotlin/Native's mingw headers never see it: cinterop
reads only `win32_window.h`, and mingw compiles none of this C. For the record, the toolchain on disk
(`~/.konan/dependencies/msys2-mingw-w64-x86_64-2`, which `toolchainDependency.mingw_x64` names in
Kotlin/Native 2.4.20) has no `directmanipulation.h`, only the Windows 7 `manipulations.h`. Its
`winuser.h` has no `PT_TOUCHPAD` and no `DM_POINTERHITTEST`. Nothing is redeclared from the IDL.

**GraalVM.** It links the same `dxc_win32_window.lib` and reads the same queue
(`graalvm/graalvm-windows/src/.../Win32GraalWindow.kt:444-480`). Records go through `win32Event` →
`win32SharedEvent`, which, with the kinds added at `Win32Keys.kt:73`, is all it needs.

**When DirectManipulation fails to set up.** DirectManipulation is on every supported Windows
(1809 and later), so a failure is a bug, not a mode. Each step above can fail: `CoCreateInstance`,
then any call after it. On a failure the window releases what it made, sets `win->dm = NULL`, and
logs one error line to standard error, once for that window: `compose-rust: error: DirectManipulation <call> failed hr=0x<hr>; trackpad stays SCROLL`. `win32_shared_test.c`
(`direct_manipulation_failure_is_logged_once_per_window`) makes a step fail through the test-only
`dxc_dm_fail_next_for_test` and checks the line. `DM_POINTERHITTEST` then goes to `DefWindowProcW`.
Windows keeps synthesizing `WM_MOUSEWHEEL` for the touchpad, which is `SCROLL` as today, with no
lift. There is no switch to force this path: the window has one way to read a touchpad, and
DirectManipulation that fails to set up is the only way to the wheel messages.

## Linux

No change. X11 has no finger-lift marker for a two-finger scroll:

- XI2 scroll valuators carry no end.
- xf86-input-libinput does not pass on libinput's scroll stop.
- A touchpad is not a touch device there, so `XI_TouchEnd` never comes.
- XInput 2.4 gestures are pinch and swipe, not scroll.

A `PAN_END` could only be guessed from silence, which is the timeout this issue removes. A trackpad
on X11 stays `SCROLL`, and `WindowEvent.kt:82` stays as written. XI2.1 smooth scrolling (pixel
`SCROLL` deltas, no lift) is optional and separate. Wayland's `wl_pointer.axis_source(finger)` …
`axis_stop` is exactly a pan. That is its own issue, and it can reuse kinds 25 to 27.

## Tests, written first

**Scene** (`scene/test/org/thisisthepy/compose/window/scene/SceneScrollTest.kt`, with its
`CanvasLayersComposeScene` at density 1, `sceneTestRecomposer()`, `ScenePointer` and `frames()`). Every
record carries a `timeMillis` 16 ms after the one before.

- `POINTER_MOVE` (50, 50), `PAN_START`, three `PAN_MOVE` (0, +40), `PAN_END`. The column is at 120
  after the last move. It keeps rising over the frames after `PAN_END` (the fling).
- The same with (0, −40) after scrolling to 200 moves it back to 80, then lower.
- A `Modifier.pointerInput` sees `PanStart`, `PanMove` with `panOffset == (0, 40)`, and `PanEnd`, at
  the pointer's place.
- **Edge.** A `NestedScrollConnection` above a `verticalScroll` at 0 receives `onPostScroll`
  (available (0, 40)) for `PAN_MOVE` (0, −40), and `onPreFling` after `PAN_END`: question 1 was
  answered with option A in #378.
- A lone `PAN_MOVE` scrolls, through the synthetic start. A `PAN_START` with no `PAN_END`, followed
  by a `PAN_START`, flings the first gesture.

**Common** (`common/test/org/thisisthepy/compose/window/AppKitScrollTest.kt`, new). Every row of the
macOS table, with P both ways:

- `MAY_BEGIN` then `CANCELLED` gives nothing.
- A full gesture then a momentum tail (Began, Changed, Ended) gives the pan and then nothing.
- A precise event with no phase is `SCROLL` / 10. A line event with no phase is `SCROLL`.
- `px` at scale 1 and 2, and a phased line event at 10 × scale.
- Signs: AppKit −40 points is `PAN_MOVE` (0, 40 × scale).

`WindowEventButtonsTest`-style checks that `win32SharedEvent` and `HeldModifiers` treat the pan kinds
as pointer kinds.

**macOS, Kotlin/Native** (`native/macos/test/WheelScrollTest.kt`). Its `scroll()` helper gains a
`phase` and a `momentum` parameter. Two facts were checked on macOS 26.5.1 (SDK 26.5) with a
throwaway program that ran `CGEventCreateScrollWheelEvent2` → `CGEventSetIntegerValueField` →
`NSEvent.eventWithCGEvent`:

- **The phase fields work, in CoreGraphics' numbers.** `kCGScrollWheelEventScrollPhase` set to
  `kCGScrollPhaseBegan` (1), `Changed` (2), `Ended` (4), `Cancelled` (8), `MayBegin` (128) reads
  back as `NSEvent.phase` 1, 4, 8, 16, 32. `kCGScrollWheelEventMomentumPhase` set to
  `kCGMomentumScrollPhaseBegin` (1), `Continue` (2), `End` (3) reads back as `momentumPhase` 1, 4, 8.
  A test must write the CG constants, not NSEventPhase numbers.
- **Do not set `kCGScrollWheelEventIsContinuous`,** although the issue says to. The unit already
  decides it: `kCGScrollEventUnitPixel` reads `hasPreciseScrollingDeltas = 1` and
  `kCGScrollEventUnitLine` reads 0. Setting it to 1 on a line event multiplied the deltas by ten
  (−40 read as −400). Setting it to 0 on a pixel event divided them by ten.

The tests:

- Began, Changed (−40) × 3, Ended. The window records `PAN_START`, `PAN_MOVE` (0, 40 × s) × 3, and
  `PAN_END`, where s is `window.window.backingScaleFactor`. The column moves at least 120 × s, and
  keeps moving after `PAN_END`.
- A momentum tail after it records nothing.
- `MayBegin` then `Cancelled` records nothing.
- The existing wheel and trackpad tests (no phase) are unchanged, and still record `SCROLL`.

A runner has one screen at one scale, and `backingScaleFactor` cannot be forced. That is why scale 1
and 2 are covered by the common test, not here.

**macOS, GraalVM** (`graalvm/graalvm-macos/native/appkit_window_test.m`):

- A new `check_scroll_phases(window, view)` in `main` builds the same CG events and calls
  `[view scrollWheel:]`. `dxc_native_poll_event` then reads one `DXC_EVENT_APPKIT_SCROLL` per event,
  with the raw deltas, `key_code`/`code_point` = 1, 4, 8 and 0 or the momentum phase, and
  `DXC_SCROLL_PRECISE` set for pixel units only.
- A Kotlin test beside `AccessibilityRecordsTest.kt` feeds those raw records to the drain-side
  conversion. It checks that the pan records match the Kotlin/Native ones.

**Windows** (`windows-shared/c/test/win32_shared_test.c`, MSVC, `CHECK`):

- `win32_pan.h`:
  - `READY→RUNNING`, three content updates (0, −40, −80, −120), `RUNNING→READY` gives `PAN_START`,
    `PAN_MOVE` (0, 40) × 3, `PAN_END`.
  - `READY→RUNNING→INERTIA`, then inertia updates, then `INERTIA→READY` gives `PAN_END` at
    `INERTIA` and nothing after.
  - `RUNNING→SUSPENDED` gives `PAN_END`.
  - A zero update gives nothing.
  - `INERTIA→RUNNING` (fingers back down) gives `PAN_START`.
- `DXC_EVENT_PAN_* == DXC_PAN_*` with `_Static_assert` against the header. `Win32RecordsTest.kt`
  asserts that the header constants equal `WindowEvent.PAN_*`.
- `wheel_messages_reach_the_scene_with_the_documented_sign` (`:860`) still passes: a wheel message
  is `SCROLL` whether or not the window has a viewport, since only a touchpad contact is handed to it.
- **By hand.** Windows cannot inject `PT_TOUCHPAD` input. A precision touchpad is checked on
  hardware and recorded in `windows-shared/README.md`. Check that the scroll direction follows the
  system setting both ways, that the lift flings, and that there is no second scroll after the lift.

**Linux** (`native/linux/test/WheelDirectionTest.kt`, `LinuxInputTest.kt`): buttons 4 to 7 still
record `SCROLL` at three lines, and no X11 input records kind 25, 26 or 27.

**Parity** (`common/test/.../WindowParityTest.kt`). The four gestures below are written once in this
doc. The common test runs them through `appKitScroll`, and `win32_shared_test.c` runs them through
`win32_pan.h`. Both expect the same kinds and pixel offsets:

1. Down, move 3 × 40, lift.
2. Down, rest, lift with no move.
3. Down, move, lift, momentum.
4. Two gestures in a row.

## Done when

- Both macOS windows send `PAN_START`/`PAN_MOVE`/`PAN_END` with a real lift and drop momentum.
- The Windows window does the same through DirectManipulation, and falls back to `SCROLL` when
  DirectManipulation is off.
- The tests above are green in `extended-window-common`, `-scene`, `-macos`, `-graalvm-macos`,
  `-windows-shared` and `-linux`.
- The hand check on a precision touchpad is recorded.
- The commit that lands it is named in compose-rust #1116, so compose-rust can move `REVISION`,
  `WINDOW_REVISION` and `MINGW_REVISION`.

## Open questions for the leader

1. **The edge pull.** On this base a trackpad pan at the edge is dropped before nested scroll, and
   only the end (`onPreFling`, about zero velocity) arrives. Either compose-rust reads the pull from
   the unconsumed `PanMove` in its own `pointerInput`, or the fork changes `TrackpadScrollingLogic`
   to dispatch edge deltas to nested scroll and overscroll, as touch does. That would be the first
   Compose change in this issue. Which one?
2. **Inertia.** Leave `TRANSLATION_INERTIA` out, as proposed, or keep Chromium's configuration and
   drop inertia in the mapping?
3. **Fingers resting during a fling.** macOS `MAY_BEGIN` and a Windows contact can stop a running
   fling, as native views do. A zero `PanStart` does not stop Compose's fling. Is that in scope?
4. **Rails.** Keep Chromium's `RAILS_X | RAILS_Y` on Windows? They match native Windows scrolling,
   but they stop a diagonal pan in a 2-D scrollable.
5. **The raw GraalVM record.** Is a C-only kind 64 with the phases in `key_code`/`code_point`
   acceptable? It avoids a 28th shared kind that only one window writes. The scale is read at drain
   time, so a scale change between the event and the drain sizes that batch's pan at the new scale.

## Question 1: findings

### Why the edge pull is dropped

All paths are under `compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/`.

1. `Scrollable`'s pointer node hands `PanStart`/`PanMove`/`PanEnd` to
   `NonTouchScrollingLogic.onPointerEvent` (`NonTouchScrollingLogic.kt:79-101`). In the Main pass,
   when the node is not already scrolling, the event is consumed only if `onScrollingEvent` returns
   true.
2. `TrackpadScrollingLogicImpl.onScrollingEvent` (`TrackpadScrollingLogic.kt:115-163`) puts a delta
   on its channel only if `canConsumeDelta(delta)` is true (`:135` for historical changes, `:150`
   for the current change; `PanEnd` passes anyway).
3. For 1-D, `canConsumeDelta` is `ScrollingLogic.canConsumeDelta` (`NonTouchScrollingLogic.kt:133-140`).
   It returns `canScrollBackward` or `canScrollForward` for the delta's direction. For 2-D it is
   `Scrollable2DState.canScroll(offset)` (`TrackpadScrollingLogic.kt:63`).
4. Only deltas on the channel reach `dispatchTrackpadScroll` → `userScroll` →
   `scrollByWithOverscroll` (`:166-195`, `Scrollable.kt:632-643`). That is the call that runs
   `onPreScroll`, the scroll, `onPostScroll`, and `OverscrollEffect.applyToScroll`. A delta the filter
   rejects never reaches it. Nested scroll and overscroll see nothing.
5. The rejected event is left unconsumed, so an outer `Modifier.scrollable` or `pointerInput` gets
   the raw pan at the pointer level. This is how the filter hands an edge pan to an outer scrollable.
   It is wheel semantics: `MouseWheelScrollingLogic.kt:58,75,136` uses the same filter. Touch has no
   such filter: a drag past slop always goes through `scrollByWithOverscroll`, so the leftover reaches
   `onPostScroll` and overscroll.
6. `PanEnd` then starts `userScroll` with a zero delta and ends in `onScrollStopped` with about zero
   velocity. That is why only `onPreFling`/`onPostFling` arrive.

compose-rust #1116 needs the leftover in `onPostScroll`, or the overscroll, as touch delivers it.
It gets neither.

### Options

**A. Filter on the axis only, as `c7fc0146067` did (recommended).** In `TrackpadScrollingLogic.kt`,
the 1-D factory (`:48`) checks only that the delta has a non-zero component on the scrollable's axis.
The 2-D factory (`:63`) checks only `delta != Offset.Zero`. Add a small internal helper next to
`ScrollingLogic.canConsumeDelta`, for example `ScrollingLogic.hasDeltaOnAxis(delta: Float) =
delta != 0f`, so the wheel keeps its current helper. This is about 5 lines, all `internal`. There is
no API change and the wheel is unchanged. An edge pull then goes through `scrollByWithOverscroll`,
like touch. It reaches `onPreScroll`/`onPostScroll`, and the `OverscrollEffect` stretches. An outer
scrollable still scrolls, through its `NestedScrollConnection` and not through the raw pointer event,
which is how touch chains.
Cost: the inner scrollable now consumes the pointer event at the edge. A non-scrollable ancestor
`pointerInput` that reads raw `PanMove`s no longer sees them while the pan is over the scrollable.
This differs from upstream, so the change must be marked with an `// extended:` comment.

**B. Gate per gesture, not per delta.** Keep the filter, but only to decide at the first non-zero
delta after `PanStart` whether this node claims the gesture. Once it claims the gesture, enqueue every
delta (add a `claimed` flag in `TrackpadScrollingLogicImpl` and reset it on `PanEnd`). This fixes a
pan that scrolls into the edge and keeps pulling. It does **not** fix a pull that starts at the edge,
which is the case #1116 has. The change is internal, with no API change. It is only a partial fix.

**C. No Compose change.** compose-rust reads the unconsumed `PanMove` in its own
`pointerInput(PointerEventPass.Main/Final)` and works out the pull itself. This needs no fork change
and no API change. But it leaves out overscroll, duplicates nested-scroll logic outside Compose,
and the scrollable at the edge stays silent to any `NestedScrollConnection`.

### Recommendation

Take **A**, for trackpad only. It makes trackpad pans behave like touch drags: the delta reaches
nested scroll and then overscroll. That is what native macOS and iOS do (rubber-band at the edge),
and it changes no public API. The wheel keeps the upstream filter, because a wheel has no overscroll
gesture. After A, the "Edge, pinned as the base behaves" test above flips. A `PAN_MOVE` (0, −40) at 0
gives `onPostScroll(available = (0, 40))`: the scroll delta is the negated pan offset
(`TrackpadScrollingLogic.kt:137,151`), and nested scroll sees it before a vertical scrollable
reverses it, as it sees a touch drag.

### Tests that would prove it

- `compose/foundation/foundation/src/androidDeviceTest/kotlin/androidx/compose/foundation/ScrollableTest.kt`.
  Next to `scrollable_horizontalScroll_trackpad` (`:472`), add
  `scrollable_trackpad_edgePull_dispatchesPostScroll`. A `nestedScroll(connection)` wraps a
  `scrollable` at 0, `performTrackpadInput { pan(Offset(0f, 40f)) }` runs, and the test asserts that
  `onPostScroll` received the full unconsumed delta with source `UserInput`. A second test uses a
  test `OverscrollEffect` and asserts that `applyToScroll` saw the delta.
- `compose/foundation/foundation/src/androidDeviceTest/kotlin/androidx/compose/foundation/TrackpadScrollable2DTest.kt`.
  The `capturingScrollConnection` setup at `:167` already exists. Add a 2-D edge case that asserts
  `onPostScroll` gets the delta.
- Add a regression test that an outer `verticalScroll` still scrolls when an inner one is at its edge,
  now through nested scroll.
- `compose/ui/ui/src/skikoTest/kotlin/androidx/compose/ui/platform/InputEventDispatchTest.kt`.
  Flip the base-behavior edge test from this spec to expect `onPostScroll`. Keep the wheel's edge
  behavior pinned as it is.
