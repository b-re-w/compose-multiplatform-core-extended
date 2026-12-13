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
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(InternalComposeUiApi::class, ExperimentalTestApi::class, InternalFoundationApi::class)
class MouseWheelScrollDeltaTest {
    private val density = Density(1f)

    private class TestColumn {
        var offset = 0f
            private set

        val controller = ScrollableState { delta ->
            offset += delta
            delta
        }
    }

    private fun assertClose(expected: Float, actual: Float) {
        assertTrue(abs(expected - actual) <= 0.01f, "expected $expected but was $actual")
    }

    private fun probeEqualsScroll(heightPx: Int): Float {
        var result = 0f
        runSkikoComposeUiTest(size = Size(400f, 1600f), density = density) {
            val column = TestColumn()
            val probe = MouseWheelProbe()
            setContent {
                Box(
                    Modifier.size(100.dp, heightPx.dp)
                        .mouseWheelProbe(probe)
                        .scrollable(orientation = Orientation.Vertical, state = column.controller)
                )
            }
            scene.sendPointerEvent(
                eventType = PointerEventType.Scroll,
                position = Offset(10f, 10f),
                scrollDelta = Offset(0f, 1f),
            )
            waitForIdle()
            // Modifier.scrollable without reverseDirection consumes the delta as it is.
            assertClose(probe.lastDelta.y, column.offset)
            assertTrue(probe.lastDelta.y != 0f)
            result = probe.lastDelta.y
        }
        return result
    }

    @Test
    fun deltaEqualsScroll() {
        probeEqualsScroll(200)
    }

    @Test
    fun deltaEqualsScrollAtEachHeight() {
        // On Linux and Windows the two answers differ; on every platform each equals its scroll.
        probeEqualsScroll(300)
        probeEqualsScroll(1200)
    }

    @Test
    fun wheelTowardsReaderIsNegativeAndScrollsForward() =
        runSkikoComposeUiTest(size = Size(400f, 400f), density = density) {
            val state = ScrollState(0)
            val probe = MouseWheelProbe()
            setContent {
                Box(Modifier.size(100.dp).mouseWheelProbe(probe).verticalScroll(state)) {
                    Box(Modifier.size(100.dp, 10000.dp))
                }
            }
            scene.sendPointerEvent(
                eventType = PointerEventType.Scroll,
                position = Offset(10f, 10f),
                scrollDelta = Offset(0f, 1f),
            )
            waitForIdle()
            assertTrue(probe.lastDelta.y < 0f, "probe y = ${probe.lastDelta.y}")
            assertTrue(state.value > 0, "value = ${state.value}")
        }

    @Test
    fun horizontalEventOnVerticalScrollable() =
        runSkikoComposeUiTest(size = Size(400f, 400f), density = density) {
            val column = TestColumn()
            val probe = MouseWheelProbe()
            setContent {
                Box(
                    Modifier.size(100.dp)
                        .mouseWheelProbe(probe)
                        .scrollable(orientation = Orientation.Vertical, state = column.controller)
                )
            }
            scene.sendPointerEvent(
                eventType = PointerEventType.Scroll,
                position = Offset(10f, 10f),
                scrollDelta = Offset(1f, 0f),
            )
            waitForIdle()
            assertEquals(0f, column.offset)
            assertEquals(Offset.Zero, project(probe.lastDelta, Orientation.Vertical))
        }

    @Test
    fun otherEventTypesGiveZero() =
        runSkikoComposeUiTest(size = Size(400f, 400f), density = density) {
            val probe = MouseWheelProbe()
            setContent { Box(Modifier.size(100.dp).mouseWheelProbe(probe)) }
            scene.sendPointerEvent(
                eventType = PointerEventType.Move,
                position = Offset(10f, 10f),
                scrollDelta = Offset(0f, 1f),
            )
            waitForIdle()
            assertTrue(probe.deltas.isNotEmpty())
            probe.deltas.forEach { assertEquals(Offset.Zero, it) }
        }
}
