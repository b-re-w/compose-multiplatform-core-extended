# How far a mouse wheel event scrolls, and when a run of them stops (#371, compose-rust DarkPyonix #1116)

compose-rust reports overscroll to the application through Compose's nested scroll. A touch drag
and a trackpad pan already reach nested scroll at an edge. A mouse wheel does not: at an edge the
scrollable leaves the `Scroll` event unconsumed. compose-rust picks that event up and dispatches it
through a `NestedScrollDispatcher` of its own. For that it needs two answers that only Compose has:

1. **How many pixels this wheel event is.** It must be the distance the same event would scroll
   inside the container. Otherwise a pull past the edge moves at a different speed from the scroll
   just before it.
2. **When a run of wheel events has stopped.** A wheel has no lift. Compose ends a wheel scroll by
   its own rule. compose-rust must report the end at the moment Compose would, not by a timer of
   its own.

## What is wrong today

Paths are under `compose/foundation/foundation/src/`. Line numbers are at `2c1ffaa1915`.

- **The distance is internal.** `ScrollConfig` (`commonMain/.../gestures/Scrollable.kt:568-577`)
  and `platformScrollConfig()` (`:579`) are `internal`. `ScrollConfig.calculateMouseWheelScroll` is
  per platform, and on Windows and Linux it depends on the container's size. Nothing outside the
  module can ask it.
- **The stop rule is private.** `ScrollProgressTimeout = 50L` (`MouseWheelScrollingLogic.kt:311`)
  and `MaxAnimationDuration = 100` (`:310`) are private. They are read in two places inside
  `dispatchMouseWheelScroll` (`:210`, `:243-244`), interleaved with the animation.
- **An edge event is unconsumed only outside a run.** `NonTouchScrollingLogic.onPointerEvent`
  (`NonTouchScrollingLogic.kt:82-102`) consumes every wheel event in the `Initial` pass while
  `isScrolling` is true (`:88-91`), whether or not it can scroll. In the `Main` pass, outside a run,
  `onScrollingEvent` (`MouseWheelScrollingLogic.kt:133-151`) returns `isScrolling`, which is false,
  when `canConsumeDelta` (`NonTouchScrollingLogic.kt:133-141`) refuses. So the edge event stays
  unconsumed only after the run has stopped. Events swallowed at the edge during a run are not sent
  to the channel, so they do not extend the run.

### Where the issue is stale or wrong

The issue cites `c7fc0146067`. On this branch:

- `MouseWheelScrollingLogic.kt` was refactored. Pointer handling moved to the new base class
  `NonTouchScrollingLogic` (`NonTouchScrollingLogic.kt:42-106`), shared with the trackpad. There
  are now a 1D and a 2D logic (`MouseWheel1DScrollingLogic` `:42-60`, `MouseWheel2DScrollingLogic`
  `:62-77`). The issue's `onPointerEvent :51-79`, `onMouseWheel :121-143`, `canConsumeDelta
  :154-165`, `dispatchMouseWheelScroll :174-274`, `waitNextScrollDelta :199-217` and the constants
  at `:319-320` are now `onPointerEvent` (`NonTouchScrollingLogic.kt:82-102`), `onScrollingEvent`
  (`MouseWheelScrollingLogic.kt:133-151`), `ScrollingLogic.canConsumeDelta`
  (`NonTouchScrollingLogic.kt:133-141`), `dispatchMouseWheelScroll` (`:154-257`),
  `waitNextScrollDelta` (`:179-197`), and `:310-311`.
- `Scrollable.kt`: `ScrollConfig` is at `:568-577`, not `:702-711`. The `expect` is at `:579`, not
  `:713`. The node builds the logic in `createMouseWheelScrollingLogic` (`:312-318`), not
  `:417-429`. It does so lazily, on the first `Initial`-pass `Scroll` event
  (`AbstractScrollableNode.kt:131-136`, `:156-159`). The stop callback is
  `onMouseWheelScrollStopped` (`:376-380`), not `onWheelScrollStopped :401-405`. `Scrollable2D.kt`
  does the same (`:163-169`, `:201-205`). The issue misses it.
- "At an edge, `MouseWheelScrollingLogic` neither consumes the wheel nor dispatches." That holds
  only outside a run (above).
- **The sign is the other way round.** The issue says "positive y scrolls forward" and "wheel
  towards the reader is positive". Every config answers the opposite: a wheel turned towards the
  reader gives a *negative* y, and that moves a default `verticalScroll` forward. See
  `WheelTravel.native.kt:23-33` and `WheelTravelTest` (`nativeTest/.../WheelTravelTest.kt`).
- **`onWheel(uptimeMillis)` cannot reproduce the rule.** The rule never reads the event's time.
  `uptimeMillis` feeds only the velocity tracker (`MouseWheelScrollingLogic.kt:141`, `:293-295`).
  The wait is a coroutine timer started when the delta is applied. In smooth mode it also depends on
  the delta's size, through the animation's length. See "The stop rule".
- "Send one event with smooth scrolling off" cannot be done on the native targets.
  `MacOsScrollConfig`, `WindowsScrollConfig` and `LinuxScrollConfig` keep the default
  `isSmoothScrollingEnabled = true`, have no switch, and never report a precise wheel. Only the
  desktop configs have the switch (`DesktopScrollable.desktop.kt:49-54`).
- "For each config ... in `skikoTest`" cannot be done. The native configs are `private object`s in
  `macosMain`, `mingwMain` and `linuxMain`. A `skikoTest` reaches only the running target's config,
  through `platformScrollConfig()`. Desktop's configs are `internal` and reachable from
  `desktopTest`.
- `extended/AGENTS.md` does not exist on this branch. The API rule is in the root `AGENTS.md`.
- Line numbers in the issue that still hold: `DesktopScrollable.desktop.kt:58-75`, `:77-94`,
  `:96-111` (`LocalScrollConfig` is `:38-45`, its `actual` `:47`); `MacosScrollable.macos.kt:27-62`;
  `WindowsScrollable.mingw.kt:25-42`; `LinuxScrollable.linux.kt:25-41`;
  `WheelTravel.native.kt:36-47`. Stale: `UikitScrollable.ios.kt` is `:28-42`,
  `AndroidScrollable.android.kt` `:31-70`, `JsScrollable.web.kt` `:41-178`.

## The stop rule, exactly

This is what `dispatchMouseWheelScroll` (`MouseWheelScrollingLogic.kt:154-257`) does today. `awaitStop`
must follow it step by step.

Terms. `threshold` is `AnimationThreshold`, 6 dp (`:306-307`). `speed` is `AnimationSpeed`, 1 dp/ms
(`:308-309`). A delta is **low** when it is below 0.5 px: on the scroll axis for 1D
(`NonTouchScrollingLogic.kt:287`), on both axes for 2D (`:344-347`). A delta is **immediate** when
`!isSmoothScrollingEnabled || isPreciseWheelScroll(event)` (`MouseWheelScrollingLogic.kt:142-146`).

1. **Start.** The receiving coroutine takes the first delta from the channel (`:121`) and adds every
   delta already queued (`:162-165`). If the sum is low, it returns (`:167-169`). There is no run,
   no `isScrollInProgress`, and no `onScrollStopped`.
2. **The run begins.** `userScroll` (`NonTouchScrollingLogic.kt:58-63`) sets `isScrolling` and
   enters `scrollableState.scroll(UserInput)`, so `isScrollInProgress` turns true. The immediate
   flag of the run's first delta holds for the whole run (`:98-109`, `:183-189`).
3. **A step.** `leftover = target − animated so far`.
   - **Immediate path**, when the run is immediate or `leftover < threshold` (`:205-210`): the
     leftover is applied in one `scrollBy`. Then the logic waits up to **50 ms** for the next delta.
   - **Animated path** (`:211-245`): `threshold` is applied at once. The rest is animated with a
     linear tween of `d = min(round(rest / speed), 100)` ms. The animation is frame-driven
     (`animateTo`). On every frame it sums new deltas into the target. If any arrived and the
     remaining distance is not low, the animation is cancelled and the step repeats with no wait
     (`:229-239`). If a frame's dispatch is not consumed in full, the animation is cancelled
     (`:275-277`). When the animation ends with no new delta, the logic waits up to **`50 − d` ms**
     (`:243-244`).
4. **The wait** (`waitNextScrollDelta`, `:179-197`) is `withTimeoutOrNull(t) { channel.busyReceive() }`.
   - If `t ≤ 0`, the run stops at once. A negative `t` returns before the call. A zero `t` makes
     `withTimeoutOrNull` return null at once. So a smooth step of 50 ms or more stops right when its
     animation ends.
   - The time is a **coroutine timer** on the node's dispatcher. It is not counted in frames.
     `busyReceive` (`NonTouchScrollingLogic.kt:113-124`) only asks for a frame every frame while it
     waits, so the frame clock does not go idle (a test's `waitForIdle` keeps advancing).
   - The first delta to arrive ends the wait. It replaces the target, not adds to it, and the
     animation state is reset (`:188-192`). **If that delta is low, the run stops at once.**
     Otherwise the step repeats.
5. **The stop** is the moment `userScroll` returns. `isScrollInProgress` and `isScrolling` turn false
   there. Only then is the velocity computed and `onScrollStopped(velocity)` called (`:250-256`). The
   node launches `ScrollingLogic.onScrollStopped(isMouseWheel = true)` (`Scrollable.kt:376-380`). That
   flings only when the fling behavior is not a `ScrollableDefaultFlingBehavior`
   (`AbstractScrollableNode.kt:259-260`, `Scrollable.kt:698-700`). Such a fling makes
   `isScrollInProgress` true again, but the run has already stopped.

In short: smooth scrolling off (or a precise wheel), the run stops 50 ms after the last delta was
applied with no new delta arriving. Smooth scrolling on, it stops `50 − d` ms after the last
animation's final frame, or at that frame when `d ≥ 50`. The 50 ms is never measured from the
event's `uptimeMillis`.

In tests the timer is virtual. `runSkikoComposeUiTest` builds the composition dispatcher on the
same `TestCoroutineScheduler` as `mainClock` (`compose/ui/ui-test/src/skikoMain/.../ComposeUiTest.skiko.kt:197-205`).
A frame is 16 ms (`FRAME_DELAY_MILLIS`, `:644`).

## The API

A new file, `commonMain/kotlin/androidx/compose/foundation/gestures/MouseWheelScroll.kt`. The
opt-in marker is an open question (see "Public API policy"). It is shown as `@ExperimentalFoundationApi`.

```kotlin
/**
 * How far [event], a PointerEventType.Scroll event, scrolls a scrollable of size [bounds] at this
 * node, in pixels. It is exactly the delta that scrollable hands its nested scroll for the same
 * event. It is not projected to an axis and not reversed. Returns Offset.Zero for any other
 * event type.
 */
@ExperimentalFoundationApi
fun CompositionLocalConsumerModifierNode.mouseWheelScrollDelta(
    event: PointerEvent,
    bounds: IntSize,
): Offset

/**
 * Follows a run of mouse wheel events by the rule a scrollable uses to end a wheel scroll. The
 * caller hears "the wheel scroll stopped" at the moment a scrollable would.
 */
@ExperimentalFoundationApi
class MouseWheelScrollRun(node: CompositionLocalConsumerModifierNode) {
    /** Feeds one Scroll event of the run, with the delta the caller dispatches for it. */
    fun onWheel(event: PointerEvent, delta: Offset)

    /** True while a run is in progress. Snapshot state. */
    val isRunning: Boolean

    /** Returns when the current run stops. Returns at once when no run is in progress. */
    suspend fun awaitStop()
}
```

### How `mouseWheelScrollDelta` derives

```kotlin
if (event.type != PointerEventType.Scroll) return Offset.Zero
return with(platformScrollConfig()) { with(requireDensity()) { calculateMouseWheelScroll(event, bounds) } }
```

This is the same expression as `MouseWheelScrollingLogic.kt:134-135`. `ScrollConfig` stays
`internal`. No new `expect` or `actual` is needed. Every platform's config stays the one source.

- **Only `Scroll`.** The desktop configs also answer `PanMove` (`DesktopScrollable.desktop.kt:62-64`).
  The wheel logic never asks them for it (`MouseWheelScrollingLogic.kt:90-91`), so neither does this.
- **Density** is the node's at call time. The scrollable's logic follows the node's density
  (`AbstractScrollableNode.kt:109-129`), so the two agree.
- **The calculation is pure** on every platform, so a second call for the same event changes
  nothing. `isPreciseWheelScroll` is not: the web's `JsConfig` keeps state per call
  (`JsScrollable.web.kt:70-86`). This API never calls it. `MouseWheelScrollRun` calls it once per
  event (below).

### Sign and direction

- The answer is in the scrollable's input space, the same as a touch drag and as every
  `NestedScrollConnection` delta. A negative y moves content up and shows what is below. A wheel
  turned towards the reader gives a negative y. A default `verticalScroll` or `LazyColumn`
  (`reverseDirection = !reverseScrolling`, `Scrollable.kt:551-565`) then grows its `value`.
- The scrollable sends this delta to `dispatchPreScroll` and `dispatchPostScroll` as it is
  (`Scrollable.kt:651-673`). Only its own consumption reverses it (`reverseIfNeeded`, `:619-621`).
  So a caller dispatches it through nested scroll unchanged.
- To know which edge the delta pushes against, reverse it as `canConsumeDelta` does
  (`NonTouchScrollingLogic.kt:133-141`). After reversing, a negative delta needs
  `canScrollBackward` and a positive one needs `canScrollForward`.
- **1D projection.** A 1D scrollable keeps one axis (`OneDimensionalScrollValueAdapter.toScrollValue`,
  `NonTouchScrollingLogic.kt:255-264`). If `|y| ≥ |x|`, it keeps y when vertical and 0 when
  horizontal. Otherwise it keeps x when horizontal and 0 when vertical. A caller that stands in for
  a 1D scrollable must project the same way. A 2D scrollable uses the whole offset. The function
  returns the whole offset so it serves both.

### The desktop `LocalScrollConfig` case

On desktop, `platformScrollConfig()` is `currentValueOf(LocalScrollConfig)`
(`DesktopScrollable.desktop.kt:38-47`). It is read at the node that calls it. So:

- The caller's node must sit under the same `LocalScrollConfig` as the scrollable it stands in for.
  Tests provide `LinuxGnomeConfig`, `WindowsWinUIConfig` or `MacOSCocoaConfig` this way.
- The scrollable reads the config once, when it builds its logic on the first wheel event
  (`Scrollable.kt:315`, `Scrollable2D.kt:166`), and keeps it. `mouseWheelScrollDelta` reads it on
  every call. If an app changes `LocalScrollConfig` after a scrollable's first wheel event, the two
  differ. This is upstream's behavior and is not changed here.
- `DesktopScrollConfig.isSmoothScrollingEnabled` (`:50-51`) is read on every event by both, so the
  run's mode always agrees.

### How `MouseWheelScrollRun` derives: one shared run loop

A timer that copies "50 ms" would drift from the logic: in smooth mode the stop depends on `d`. So
the rule moves out of `MouseWheelScrollingLogicImpl` into internal code that both use. Nothing in
the logic reads `ScrollProgressTimeout` any more.

- **The stop rule** is one internal function in `MouseWheelScrollingLogic.kt`:

  ```kotlin
  /** The wait after a step whose animation took [animationMillis] (0 when applied at once). */
  internal suspend fun <E> Channel<E>.awaitNextMouseWheelDelta(animationMillis: Int): E? {
      val timeoutMillis = ScrollProgressTimeout - animationMillis
      if (timeoutMillis <= 0) return null
      return withTimeoutOrNull(timeoutMillis.milliseconds) { busyReceive() }
  }
  ```

  `ScrollProgressTimeout` is read only here.
- **The run loop.** The body of `dispatchMouseWheelScroll` (`:159-248`) becomes an internal
  function in the same file. It takes the first delta, the channel, the adapter, `threshold`,
  `speed`, a `dispatch: (ScrollValue) -> ScrollValue` that returns what was consumed, and a
  velocity hook. Both waits (`:210`, `:243-244`) call `awaitNextMouseWheelDelta` with 0 and `d`.
  The low checks and the immediate flag stay in it.
- `MouseWheelScrollingLogicImpl` runs the loop inside `userScroll`, with `dispatch` as `scrollBy`.
  Its behavior does not change. That is checked by the existing tests.
- `MouseWheelScrollRun`:
  - At construction it takes the node's `platformScrollConfig()` and `requireDensity()`.
  - `onWheel` ignores anything that is not `Scroll`, and does nothing when the node is detached. It
    queues `delta` with `immediate = !isSmoothScrollingEnabled || isPreciseWheelScroll(event)` on a
    channel of its own. It does not use `uptimeMillis`. The first call starts a receiving coroutine
    in the node's `coroutineScope`, as `startReceivingEvents` does (`MouseWheelScrollingLogic.kt:116-131`).
  - The coroutine runs the same loop on a 2D adapter, because the caller has already projected
    `delta`. On a projected delta, the 2D low test equals the 1D one. `dispatch` returns its
    argument: the run treats every delta as consumed in full.
  - `isRunning` turns true where the logic calls `userScroll`, after the low check of step 1. It
    turns false where `userScroll` returns, in a `finally`, so a detached node does not leave it
    set.
  - `awaitStop` returns at once if `!isRunning`. Otherwise it suspends until that run's end.
  - The only difference from a scrollable fed the same events is in step 3. A scrollable whose
    frame dispatch is not consumed in full cancels its animation early and starts the `50 − d` wait
    sooner. The run does not know the caller's consumption. See open question 2.

## Public API policy

- **The fork's rule.** The root `AGENTS.md` says: "Unless a feature is intended for GA, avoid
  introduction of public API changes." It also says: before changing common code, notify and ask
  for approval. This change adds public API to an upstream module and touches `commonMain`
  (`MouseWheelScrollingLogic.kt` and the new `MouseWheelScroll.kt`). Both need the leader's
  approval before code is written.
- **The `Api:` commit.** `.github/workflows/extended-public-api.yml` lets an upstream `*.api` file
  change only in a commit whose subject starts with `Api: `. The glob matches
  `api/desktop/foundation.api`, `api/android/foundation.api` and `api/foundation.klib.api`. It does not
  match `api/current.txt` or `bcv/native/current.txt`. CI then runs `:compose:foundation:foundation:desktopApiCheck`.
- **What the dumps hide.** The fork's validator lists `androidx.compose.foundation.ExperimentalFoundationApi`
  and `androidx.compose.foundation.InternalFoundationApi` as non-public markers
  (`buildSrc-fork/private/.../JetBrainsAndroidXImplPlugin.kt:94`, `:102-114`). Declarations under
  either marker are left out of the desktop and klib dumps. For example, `BasicTooltipDefaults`
  (`@ExperimentalFoundationApi public object`, `BasicTooltip.kt:406-407`) is absent from
  `api/desktop/foundation.api`. In `api/foundation.klib.api` it appears only as the Compose
  compiler's `$stableprop` pair (`:2332`, `:2780`).
- **What changes.**
  - `api/desktop/foundation.api`: nothing. The class, its `$stable` field and the function are
    all hidden.
  - `api/foundation.klib.api`: two lines for the new public class, in the top-level `final val` and
    `final fun` blocks, sorted with the others:

    ```
    final val androidx.compose.foundation.gestures/androidx_compose_foundation_gestures_MouseWheelScrollRun$stableprop // androidx.compose.foundation.gestures/androidx_compose_foundation_gestures_MouseWheelScrollRun$stableprop|#static{}androidx_compose_foundation_gestures_MouseWheelScrollRun$stableprop[0]
    final fun androidx.compose.foundation.gestures/androidx_compose_foundation_gestures_MouseWheelScrollRun$stableprop_getter(): kotlin/Int // androidx.compose.foundation.gestures/androidx_compose_foundation_gestures_MouseWheelScrollRun$stableprop_getter|androidx_compose_foundation_gestures_MouseWheelScrollRun$stableprop_getter(){}[0]
    ```

    These are derived from the `BasicTooltipDefaults` pair, not from a build. The dump task writes
    the real lines. If it writes anything else, that is a finding to report.
  - `mouseWheelScrollDelta` adds no line anywhere: a function has no `$stableprop`.
  - `api/android/foundation.api` is empty and the fork does not build Android. `api/current.txt`
    is upstream's metalava file, which would list the API with `@SuppressCompatibility`. The fork
    does not run metalava. Neither is changed (open question 3).
- So the `Api:` commit is those two klib lines. Its subject is like
  `Api: MouseWheelScrollRun's $stableprop in foundation's klib dump (#371)`.

## Tests, written first

Helpers that exist: `runSkikoComposeUiTest(size, density)` and `scene.sendPointerEvent(eventType,
position, scrollDelta, nativeEvent)` (as in `MacosScrollableTest`, `DesktopScrollableTest`);
`mainClock.autoAdvance`, `mainClock.advanceTimeByFrame()`, `mainClock.advanceTimeBy(ms)`;
`awtWheelEvent(isScrollByPages)` (`desktopTest/.../foundation/TestUtils.kt:24`); the
`TestColumn` recording state in `MacosScrollableTest` and `DesktopScrollableTest`. Foundation's
source sets: `skikoTest` runs on desktop and on every native and web target (`desktopTest`,
`nonJvmTest` → `nativeTest` → `darwinTest` → `macosTest`, per `build-fork.gradle`). Per the root
`AGENTS.md`, nothing goes in `commonTest`.

Each test uses a probe: a `Modifier.Node` that is a `CompositionLocalConsumerModifierNode` and a
`PointerInputModifierNode`. It sits on the same layout as the scrollable, before it, so it has the
same bounds. It records `mouseWheelScrollDelta(event, bounds)` and feeds a `MouseWheelScrollRun`
when asked.

- **`skikoTest/.../gestures/MouseWheelScrollDeltaTest.kt`**, on every target, with whatever config
  that target has:
  - One `Scroll` event (`scrollDelta = Offset(0f, 1f)`, no native event) to `Modifier.scrollable(Vertical)`
    over a `TestColumn`-style state. After `waitForIdle()` the state's float total equals the
    probe's `y` (±0.01). On the native targets this goes through the smooth path, which still ends
    on the target.
  - The same at heights 300 and 1200 px. On Linux and Windows the two answers differ, and each
    equals its scroll.
  - Sign: a `verticalScroll` with room. The event above gives a probe `y < 0`, and
    `ScrollState.value` grows.
  - A horizontal-only event on a vertical scrollable: the state does not move, and the probe's
    offset projected by the 1D rule is 0.
  - A non-`Scroll` event gives `Offset.Zero`.
- **`desktopTest/.../gestures/DesktopMouseWheelScrollDeltaTest.kt`**: for each of `LinuxGnomeConfig`,
  `WindowsWinUIConfig` and `MacOSCocoaConfig` under `CompositionLocalProvider(LocalScrollConfig provides …)`,
  with `nativeEvent = awtWheelEvent()` and with `awtWheelEvent(isScrollByPages = true)`:
  - Probe equals scroll. Expected values as in `DesktopScrollableTest.scrollLineLinux`,
    `scrollLineWindows`, `scrollLineMacOs` and `scrollPage`.
  - Once more with `isSmoothScrollingEnabled = false`, checked without `waitForIdle`, restored in
    `finally`, as `DesktopScrollableTest.smoothScrollingDisabled` does.
  - A probe outside the provider answers the default config, and one inside answers the provided one.
  - Note: `DesktopScrollableTest`'s Linux and Windows vertical tests and `multipleScrollingModifiers`
    are `@Ignore`d as flaky (CMP-9422). The new tests must run, not be ignored.
- **`macosTest/.../gestures/MacosScrollableTest.kt`** (extended): the probe equals the scroll for
  `sendScrollingEvent(unit = kCGScrollEventUnitPixel)` (precise: multiplier 1),
  `kCGScrollEventUnitLine` (`LineDistance`), and `sendTravel` (no NSEvent).
- **`skikoTest/.../gestures/MouseWheelScrollRunTest.kt`**, with `mainClock.autoAdvance = false`,
  stepping `advanceTimeByFrame()`. The same events go to a scrollable with room and, through the
  probe, to a `MouseWheelScrollRun`:
  - Two events 20 ms apart, then nothing: `isRunning == state.isScrollInProgress` on every frame.
    `awaitStop` returns once, on the frame where `isScrollInProgress` turns false.
  - Two events 200 ms apart: two runs, two stops, both matched frame by frame.
  - A first event whose delta is low: no run. `isRunning` stays false and `awaitStop` returns at once.
  - A low event during the wait: the run stops at once, as the scrollable does.
- **The immediate path**, which the native configs cannot switch on:
  - In `desktopTest`, the run test again with `isSmoothScrollingEnabled = false`. The stop must be
    50 ms after the last delta was applied: `advanceTimeBy(49, ignoreFrameDuration = true)`
    after the event leaves it running, and one more millisecond stops it. Both the run and the
    scrollable must agree at each point.
  - In `macosTest`, pixel deltas smaller than 6 dp take the immediate path (`leftover < threshold`).
- **The edge**, which is compose-rust's premise. A scrollable at its end, and an outer
  `pointerInput` that records `Scroll` events in the `Main` pass:
  - Outside a run, an edge event reaches the outer node unconsumed.
  - During a run, edge events are consumed and do not extend the run.
- **Unchanged and green:** `nativeTest/.../WheelTravelTest.kt`, `DesktopScrollableTest`,
  `MacosScrollableTest`'s existing cases, `SkikoScrollableTest`, and the mouse wheel cases in
  `skikoTest/.../copyPasteAndroidTests/ScrollableTest.kt`. They show the shared loop did not change
  the scrollable.

## Done when

- The leader has approved the API, the marker, and the `commonMain` change (open questions 1 to 3).
- `MouseWheelScroll.kt` is on `extended`. `ScrollProgressTimeout` is read only in
  `awaitNextMouseWheelDelta`. `MouseWheelScrollingLogicImpl` and `MouseWheelScrollRun` run the same
  loop.
- The `Api:` commit holds only the klib dump lines. `desktopApiCheck` passes with no desktop change.
- All tests above are green on desktop (JVM), macOS, Windows (mingwX64) and Linux (linuxX64) native.
- The commit is named in compose-rust#1116, so compose-rust can move
  `renderer/scripts/build-compose.sh` `REVISION` to it.

## Open questions for the leader

1. **The marker.** `@ExperimentalFoundationApi` says "for apps, may change". compose-rust is a
   single embedder. `@InternalFoundationApi` (`RequiresOptIn`, "internal to library") says what
   this is. Both are non-public markers in the fork's validator, so the dump change is the same two
   lines either way. Other choices: a fork-only marker (not in `NON_PUBLIC_MARKERS`, so every
   signature would enter the dumps), or exposing only `mouseWheelScrollDelta` and leaving the stop
   to compose-rust.
2. **Consumption.** Should `MouseWheelScrollRun` take the caller's `dispatch`, so a partly consumed
   frame cancels the animation as in a scrollable? Without it, `awaitStop` matches exactly while
   every delta is consumed, and can be later by up to `d − elapsed` (under 100 ms) in smooth mode
   when the caller's parent consumes only part.
3. **The Android files.** Leave `api/current.txt` and `api/android/foundation.api` alone, as the
   fork does not build Android?
4. **Events swallowed during a run.** At an edge, wheel events in a run's tail are consumed and do
   not reach compose-rust (`NonTouchScrollingLogic.kt:88-91`). The first notches past the edge,
   within 50 ms of the last scroll, are lost to overscroll. This spec does not change that, because
   it is upstream's priority rule for nested scrollables. Is the loss acceptable for #1116?
5. **Velocity.** The scrollable hands `onScrollStopped` a velocity. Does compose-rust need it for
   `onPreFling`/`onPostFling`? If so, `awaitStop` could return it, from the same tracker.
6. **Projection.** Should `mouseWheelScrollDelta` take an `Orientation` and project, instead of the
   caller copying the 1D rule?

## Open questions: findings

Checked at `16cf784a18a`. Paths under `compose/foundation/foundation/` unless stated.

### (a) `@ExperimentalFoundationApi` or an internal marker

Evidence:

- Both markers are `@RequiresOptIn`: `ExperimentalFoundationApi` ("experimental and is likely to
  change or be removed", `src/commonMain/.../ExperimentalFoundationApi.kt:19-25`) and
  `InternalFoundationApi` ("This API is internal to library.", `InternalFoundationApi.kt:19`).
- Both are in `NON_PUBLIC_MARKERS`
  (`buildSrc-fork/private/src/main/kotlin/org/jetbrains/androidx/build/JetBrainsAndroidXImplPlugin.kt:102-114`,
  applied at `:94`). So the desktop and klib dumps change the same way under either one.
- The fork already uses `@InternalFoundationApi` for its own platform hooks:
  `src/webMain/.../gestures/JsScrollable.web.kt:186` and `src/desktopMain/.../text/TextFieldKeyInput.desktop.kt:34`.
  Those are the only two uses in foundation.
- Root `AGENTS.md:66`: "Unless a feature is intended for GA, avoid introduction of public API changes."
  This API is for one embedder (compose-rust), not for GA.

Recommendation: **`@InternalFoundationApi`**. It says what the API is (an embedder hook, not an
app API on its way to stable), it has fork precedent for exactly this kind of hook, and it costs
the same in the dumps. `@ExperimentalFoundationApi` would invite app use and imply a path to GA,
which `AGENTS.md:66` asks us to avoid. Do not invent a fork-only marker: it is not in
`NON_PUBLIC_MARKERS`, so every signature would land in the dumps.

### (b) Where dispatch happens

Evidence:

- The scrollable dispatches its own wheel delta through its node's `NestedScrollDispatcher`
  (`src/commonMain/.../gestures/Scrollable.kt:652` `dispatchPreScroll`, `:668` `dispatchPostScroll`,
  `:704-710` fling). It does so only for deltas it takes; at an edge outside a run it leaves the
  event unconsumed (spec, "What is wrong today").
- Everything the spec adds is a *reading* of Compose's rule (delta, run stop). Neither piece needs
  to dispatch.
- The only dispatch-related coupling is open question 2: the run loop cancels an animation when a
  frame is not consumed in full (`MouseWheelScrollingLogic.kt:275-277`).

Recommendation: **dispatch stays in compose-rust**, through its own `NestedScrollDispatcher`, as
the spec's opening says. Compose exposes only `mouseWheelScrollDelta` and `MouseWheelScrollRun`;
it does not dispatch on the caller's behalf. For exact parity in smooth mode, let
`MouseWheelScrollRun` take an optional `dispatch: (Offset) -> Offset` (returning consumed,
default identity). That is the caller's own dispatch handed in, not Compose dispatching, and it
closes open question 2 at no API-dump cost under an internal marker.

Placement: put the new public file in **`src/skikoMain`**, not `commonMain`. `platformScrollConfig()`
is an `internal expect` in `commonMain` (`Scrollable.kt:579`) and is visible from `skikoMain`.
That keeps the new API off Android entirely (see (c)). The shared-loop refactor of
`MouseWheelScrollingLogic.kt` stays in `commonMain`, is internal-only, and still needs approval
under `AGENTS.md:65`.

### (c) Whether Android files are touched

Evidence:

- `AGENTS.md:18`: the fork does not validate, build or test Android.
- `api/android/foundation.api` is 0 bytes. `api/current.txt` is upstream's metalava file; it lists
  experimental APIs with `@SuppressCompatibility` (for example `BasicTooltipDefaults`, `:61`), and
  the fork does not run metalava.
- `.github/workflows/extended-public-api.yml:43` checks `*.api` only; `current.txt` is not gated.
- The Android config `AndroidConfig` (`src/androidMain/.../gestures/AndroidScrollable.android.kt:31-70`)
  already implements `calculateMouseWheelScroll`; nothing there needs to change. `androidMain`
  has no wheel logic of its own: it uses the common `MouseWheelScrollingLogic`.

Recommendation: **touch no Android files.** With the API in `skikoMain`, there is nothing for
`api/current.txt` or `api/android/foundation.api` to list, so they stay correct, not just
untouched. The internal `commonMain` refactor compiles into Android too but changes no Android
API and no behavior; the existing skiko tests cover it.

### Summary for the leader

1. Marker: `@InternalFoundationApi`.
2. Dispatch: in compose-rust; `MouseWheelScrollRun` optionally takes the caller's `dispatch` for
   consumption parity.
3. Android: untouched; new API in `skikoMain`. Only the klib dump gets the `Api:` commit; the
   desktop dump does not change. Approval still needed for the internal `commonMain` refactor.
