/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.compose.foundation.gestures

import androidx.compose.foundation.InternalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.launch

/**
 * The same wheel events go to a scrollable with room and, through a probe, to a
 * [MouseWheelScrollRun]. The run must be in progress exactly when the scrollable's scroll is.
 */
@OptIn(InternalComposeUiApi::class, ExperimentalTestApi::class, InternalFoundationApi::class)
class MouseWheelScrollRunTest {
    private val density = Density(1f)

    private class Fixture(val state: ScrollableState, val probe: MouseWheelProbe) {
        var stops = 0
        val run
            get() = probe.run!!
    }

    private fun SkikoComposeUiTest.setUp(): Fixture {
        mainClock.autoAdvance = false
        val state = ScrollableState { it }
        val probe = MouseWheelProbe()
        setContent {
            Box(
                Modifier.size(200.dp)
                    .mouseWheelProbe(probe)
                    .scrollable(orientation = Orientation.Vertical, state = state)
            )
        }
        return Fixture(state, probe)
    }

    private fun SkikoComposeUiTest.wheel(y: Float) {
        scene.sendPointerEvent(
            eventType = PointerEventType.Scroll,
            position = Offset(10f, 10f),
            scrollDelta = Offset(0f, y),
        )
    }

    /** Listens for the end of the current run. */
    private fun Fixture.listenForStop() {
        probe.scope!!.launch {
            run.awaitStop()
            stops++
        }
    }

    /**
     * Steps [frames] frames and checks on each that the run and the scrollable agree. Returns the
     * number of frames on which they were in progress.
     */
    private fun SkikoComposeUiTest.stepAndCompare(fixture: Fixture, frames: Int): Int {
        var running = 0
        repeat(frames) { frame ->
            mainClock.advanceTimeByFrame()
            assertEquals(
                fixture.state.isScrollInProgress,
                fixture.run.isRunning,
                "frame $frame",
            )
            if (fixture.run.isRunning) running++
        }
        return running
    }

    @Test
    fun twoEventsCloseTogetherStopWithTheScrollable() = runSkikoComposeUiTest(
        size = Size(400f, 400f),
        density = density,
    ) {
        val fixture = setUp()
        wheel(1f)
        fixture.listenForStop()
        mainClock.advanceTimeBy(20, ignoreFrameDuration = true)
        assertEquals(fixture.state.isScrollInProgress, fixture.run.isRunning)
        wheel(1f)
        var wasRunning = fixture.run.isRunning
        assertTrue(wasRunning)
        repeat(40) { frame ->
            mainClock.advanceTimeByFrame()
            assertEquals(fixture.state.isScrollInProgress, fixture.run.isRunning, "frame $frame")
            if (wasRunning && !fixture.run.isRunning) {
                // awaitStop returns on the frame the scroll stops, and only once.
                mainClock.advanceTimeBy(0)
                assertEquals(1, fixture.stops)
            }
            if (fixture.run.isRunning) assertEquals(0, fixture.stops)
            wasRunning = fixture.run.isRunning
        }
        assertFalse(fixture.run.isRunning)
        assertEquals(1, fixture.stops)
    }

    @Test
    fun twoEventsFarApartAreTwoRuns() = runSkikoComposeUiTest(
        size = Size(400f, 400f),
        density = density,
    ) {
        val fixture = setUp()
        wheel(1f)
        fixture.listenForStop()
        assertTrue(stepAndCompare(fixture, 13) > 0) // ~200 ms
        assertFalse(fixture.run.isRunning)
        assertEquals(1, fixture.stops)

        wheel(1f)
        fixture.listenForStop()
        assertTrue(stepAndCompare(fixture, 13) > 0)
        assertFalse(fixture.run.isRunning)
        assertEquals(2, fixture.stops)
    }

    @Test
    fun lowFirstEventIsNoRun() = runSkikoComposeUiTest(
        size = Size(400f, 400f),
        density = density,
    ) {
        val fixture = setUp()
        wheel(0.0001f)
        assertEquals(0, stepAndCompare(fixture, 6))
        assertFalse(fixture.run.isRunning)
        fixture.listenForStop()
        mainClock.advanceTimeByFrame()
        assertEquals(1, fixture.stops)
    }

    @Test
    fun lowEventDuringTheRunMatchesTheScrollable() = runSkikoComposeUiTest(
        size = Size(400f, 400f),
        density = density,
    ) {
        val fixture = setUp()
        wheel(1f)
        fixture.listenForStop()
        // Until the animation, if any, ends and the wait begins.
        var frames = 0
        while (frames < 10 && fixture.run.isRunning) {
            mainClock.advanceTimeByFrame()
            assertEquals(fixture.state.isScrollInProgress, fixture.run.isRunning)
            frames++
        }
        wheel(0.0001f)
        stepAndCompare(fixture, 10)
        assertFalse(fixture.run.isRunning)
        assertEquals(1, fixture.stops)
    }

    @Test
    fun edgeEventOutsideARunReachesTheParentUnconsumed() = runSkikoComposeUiTest(
        size = Size(400f, 400f),
        density = density,
    ) {
        val seen = mutableListOf<Boolean>()
        setContent {
            Box(
                Modifier.size(200.dp).pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.type == PointerEventType.Scroll) {
                                seen += event.changes.any { it.isConsumed }
                            }
                        }
                    }
                }
            ) {
                // No room: the scrollable sits at both of its ends.
                Box(Modifier.size(200.dp).verticalScroll(ScrollState(0))) {
                    Box(Modifier.size(200.dp))
                }
            }
        }
        wheel(1f)
        waitForIdle()
        assertEquals(listOf(false), seen)
    }

    @Test
    fun edgeEventDuringARunIsConsumed() = runSkikoComposeUiTest(
        size = Size(400f, 400f),
        density = density,
    ) {
        mainClock.autoAdvance = false
        val seen = mutableListOf<Boolean>()
        val state = ScrollState(0)
        setContent {
            Box(
                Modifier.size(200.dp).pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.type == PointerEventType.Scroll) {
                                seen += event.changes.any { it.isConsumed }
                            }
                        }
                    }
                }
            ) {
                // One pixel of room: the first event takes it all.
                Box(Modifier.size(200.dp).verticalScroll(state)) {
                    Box(Modifier.size(200.dp, 201.dp))
                }
            }
        }
        wheel(1f)
        mainClock.advanceTimeByFrame()
        assertTrue(state.isScrollInProgress)
        assertEquals(state.maxValue, state.value)
        wheel(1f)
        mainClock.advanceTimeByFrame()
        assertEquals(listOf(true, true), seen)
    }
}
