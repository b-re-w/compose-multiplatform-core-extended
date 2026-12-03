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

import androidx.compose.foundation.DesktopPlatform
import androidx.compose.foundation.InternalFoundationApi
import androidx.compose.foundation.awtWheelEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import kotlin.math.sqrt
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@OptIn(InternalComposeUiApi::class, InternalFoundationApi::class)
@ExperimentalTestApi
@RunWith(JUnit4::class)
class DesktopMouseWheelScrollDeltaTest {
    private val size = Size(100f, 100f)
    private val density = Density(2f)

    private fun scrollLineLinux(bounds: Dp) = sqrt(bounds.value * density.density)
    private fun scrollLineWindows(bounds: Dp) = bounds.value * density.density / 20f
    private fun scrollLineMacOs() = density.density * 10f
    private fun scrollPage(bounds: Dp) = bounds.value * density.density

    private class TestColumn {
        var offset = 0f
            private set

        val controller = ScrollableState { delta ->
            offset += delta
            delta
        }
    }

    private val defaultConfig: ScrollConfig =
        when (DesktopPlatform.Current) {
            DesktopPlatform.Linux -> LinuxGnomeConfig
            DesktopPlatform.Windows -> WindowsWinUIConfig
            DesktopPlatform.MacOS -> MacOSCocoaConfig
            DesktopPlatform.Unknown -> WindowsWinUIConfig
        }

    /**
     * Sends one notch (or one page) under [config] and checks that the probe answers what the
     * scrollable scrolls, and [expectedLine] per notch.
     */
    private fun probeEqualsScroll(
        config: ScrollConfig,
        isScrollByPages: Boolean,
        expectedLine: Float,
        waitForIdle: Boolean = true,
    ) = runSkikoComposeUiTest(size = size, density = density) {
        val column = TestColumn()
        val inner = MouseWheelProbe()
        val outer = MouseWheelProbe()
        setContent {
            Box(Modifier.mouseWheelProbe(outer)) {
                CompositionLocalProvider(LocalScrollConfig provides config) {
                    Box(
                        Modifier.size(10.dp, 20.dp)
                            .mouseWheelProbe(inner)
                            .scrollable(
                                orientation = Orientation.Vertical,
                                state = column.controller,
                            )
                    )
                }
            }
        }

        scene.sendPointerEvent(
            eventType = PointerEventType.Scroll,
            position = Offset.Zero,
            scrollDelta = Offset(0f, 1f),
            nativeEvent = awtWheelEvent(isScrollByPages),
        )
        if (waitForIdle) waitForIdle()

        assertThat(inner.lastDelta.y).isWithin(0.1f).of(-expectedLine)
        assertThat(column.offset).isWithin(0.01f).of(-inner.lastDelta.y)

        // A probe outside the provider answers the default config.
        val (event, bounds) = outer.events.last { it.first.type == PointerEventType.Scroll }
        val expectedOuter =
            with(defaultConfig) { with(density) { calculateMouseWheelScroll(event, bounds) } }
        assertEquals(expectedOuter, outer.deltas[outer.events.indexOfLast { it.first === event }])
    }

    @Test
    fun linuxLine() = probeEqualsScroll(LinuxGnomeConfig, false, scrollLineLinux(20.dp))

    @Test
    fun linuxPage() = probeEqualsScroll(LinuxGnomeConfig, true, scrollPage(20.dp))

    @Test
    fun windowsLine() = probeEqualsScroll(WindowsWinUIConfig, false, scrollLineWindows(20.dp))

    @Test
    fun windowsPage() = probeEqualsScroll(WindowsWinUIConfig, true, scrollPage(20.dp))

    @Test fun macOsLine() = probeEqualsScroll(MacOSCocoaConfig, false, scrollLineMacOs())

    @Test
    fun macOsPage() = probeEqualsScroll(MacOSCocoaConfig, true, scrollPage(20.dp))

    private fun withSmoothScrollingDisabled(block: () -> Unit) {
        val configs = listOf(LinuxGnomeConfig, WindowsWinUIConfig, MacOSCocoaConfig)
        configs.forEach {
            assertTrue(it.isSmoothScrollingEnabled)
            it.isSmoothScrollingEnabled = false
        }
        try {
            block()
        } finally {
            configs.forEach { it.isSmoothScrollingEnabled = true }
        }
    }

    @Test
    fun smoothScrollingDisabled() = withSmoothScrollingDisabled {
        probeEqualsScroll(LinuxGnomeConfig, false, scrollLineLinux(20.dp), waitForIdle = false)
        probeEqualsScroll(WindowsWinUIConfig, false, scrollLineWindows(20.dp), waitForIdle = false)
        probeEqualsScroll(MacOSCocoaConfig, false, scrollLineMacOs(), waitForIdle = false)
        probeEqualsScroll(LinuxGnomeConfig, true, scrollPage(20.dp), waitForIdle = false)
    }

    /** The immediate path: the run stops 50 ms after the last delta was applied. */
    @Test
    fun immediateRunStopsAfter50ms() = withSmoothScrollingDisabled {
        runSkikoComposeUiTest(size = size, density = density) {
            mainClock.autoAdvance = false
            val column = TestColumn()
            val probe = MouseWheelProbe()
            setContent {
                CompositionLocalProvider(LocalScrollConfig provides WindowsWinUIConfig) {
                    Box(
                        Modifier.size(10.dp, 20.dp)
                            .mouseWheelProbe(probe)
                            .scrollable(
                                orientation = Orientation.Vertical,
                                state = column.controller,
                            )
                    )
                }
            }
            scene.sendPointerEvent(
                eventType = PointerEventType.Scroll,
                position = Offset.Zero,
                scrollDelta = Offset(0f, 1f),
                nativeEvent = awtWheelEvent(),
            )
            val run = probe.run!!
            assertTrue(column.controller.isScrollInProgress)
            assertTrue(run.isRunning)

            mainClock.advanceTimeBy(49, ignoreFrameDuration = true)
            assertTrue(column.controller.isScrollInProgress)
            assertTrue(run.isRunning)

            mainClock.advanceTimeBy(1, ignoreFrameDuration = true)
            assertFalse(column.controller.isScrollInProgress)
            assertFalse(run.isRunning)
        }
    }
}
