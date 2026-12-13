@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.macos

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import platform.AppKit.NSApplication
import platform.Foundation.NSDate
import platform.Foundation.NSDefaultRunLoopMode
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.Foundation.NSTimer
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runMode

/**
 * NFR-9 5.1.1 (compose-rust #1144, docs/frame-clock.md): a window draws on one clock, its
 * display's. An animation runs for [MEASURED_SECONDS] while the embedder pumps the host on its
 * own 1/60 s timer, as compose-rust does; every frame that reaches the layer, by any path, is
 * counted against the display's ticks.
 */
class DisplayClockTest {

    @Test
    fun nfr9_one_frame_clock_per_window_frames_drawn_equal_display_ticks() {
        NSApplication.sharedApplication()
        val window = MacosWindow(name = "display clock", width = 200, height = 120)
        var presented = 0L
        window.onFrameDrawn = { _, _ -> presented++ }
        val pump = NSTimer.timerWithTimeInterval(1.0 / 60.0, repeats = true) { _: NSTimer? -> window.pumpHost(0) }
        try {
            window.setContent {
                val turning = rememberInfiniteTransition().animateFloat(
                    0f, 360f, infiniteRepeatable(tween(700), RepeatMode.Restart),
                )
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turning.value }.background(Color.Red))
            }
            NSRunLoop.mainRunLoop.addTimer(pump, NSRunLoopCommonModes)
            runFor(WARM_UP_SECONDS)

            val ticksBefore = window.clock.ticks
            val drawnBefore = window.clock.drawn
            val presentedBefore = presented
            runFor(MEASURED_SECONDS)
            val ticks = window.clock.ticks - ticksBefore
            val drawn = window.clock.drawn - drawnBefore
            val frames = presented - presentedBefore

            println("display clock: $ticks ticks, $drawn drawn on them, $frames frames in $MEASURED_SECONDS s")
            // How often the display ticks depends on the machine: a busy main thread makes the
            // link drop ticks. What the clock owes is to keep running while the scene animates.
            // A tick that found the window clean would have paused it.
            assertEquals(ticks, drawn, "the display clock paused during the animation: $drawn of $ticks ticks had a frame to draw")
            assertTrue(ticks >= MEASURED_SECONDS * STALLED_BELOW_HZ, "the display clock stalled: $ticks ticks in $MEASURED_SECONDS s")
            assertTrue(frames <= ticks, "$frames frames reached the layer on $ticks display ticks: a second clock draws")
            assertTrue(frames >= ticks * 95 / 100, "$frames frames on $ticks display ticks: the animation missed ticks")
        } finally {
            pump.invalidate()
            // Taken off the screen rather than closed, as FrameTimeTest does: a closed window
            // releases itself.
            window.window.orderOut(null)
        }
    }

    private fun runFor(seconds: Double) {
        val start = TimeSource.Monotonic.markNow()
        while (start.elapsedNow().inWholeMilliseconds < seconds * 1000) {
            NSRunLoop.currentRunLoop.runMode(NSDefaultRunLoopMode, beforeDate = NSDate.dateWithTimeIntervalSinceNow(0.05))
        }
    }

    private companion object {
        const val WARM_UP_SECONDS = 0.5
        const val MEASURED_SECONDS = 2.0
        const val STALLED_BELOW_HZ = 10
    }
}
