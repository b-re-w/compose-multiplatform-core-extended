package org.thisisthepy.compose.window.scene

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
import org.jetbrains.skia.Surface
import org.thisisthepy.compose.window.ContextMenuItem
import org.thisisthepy.compose.window.FramePresentRecord
import org.thisisthepy.compose.window.SystemTheme
import org.thisisthepy.compose.window.WindowConfig
import org.thisisthepy.compose.window.WindowListener
import org.thisisthepy.compose.window.WindowMeasurement
import org.thisisthepy.compose.window.WindowPlatform
import org.thisisthepy.compose.window.WindowVisibility

/**
 * A window drawn on its display's clock (docs/frame-clock.md). The test is the display: it
 * advances [now] and calls the host's drawFrame when it ticks. [requests] counts what the host
 * asked of the clock.
 */
private class ClockedDisplay(override val drawsOnDisplayClock: Boolean) : WindowPlatform {
    override val name = "clocked-display"
    var now = 1_000_000_000L
    var requests = 0

    override fun open(config: WindowConfig, listener: WindowListener) = true
    override fun pump(timeoutMillis: Long) {}
    override fun measure() = WindowMeasurement(32, 32, 1f)
    override fun requestFrame() {
        requests++
    }
    override fun frameTimeNanos(): Long = now
    override fun present(drawnWidth: Int, drawnHeight: Int) =
        FramePresentRecord(drawnWidth, drawnHeight, 32, 32)

    override fun systemTheme() = SystemTheme.Light
    override fun setTitle(title: String) {}
    override fun setMinimumSize(width: Int, height: Int) {}
    override fun setVisibility(visibility: WindowVisibility) {}
    override fun readClipboardText(): String? = null
    override fun writeClipboardText(text: String) {}
    override fun setImeSpot(x: Int, y: Int) {}
    override fun showContextMenu(items: List<ContextMenuItem>) {}
    override fun close() {}
}

/** Counts the frames drawn: every frame begins on the surface. */
private class CountingSurface : WindowSurface {
    var frames = 0

    override fun begin(width: Int, height: Int): FrameTarget {
        frames++
        val surface = Surface.makeRasterN32Premul(width, height)
        return object : FrameTarget {
            override val surface = surface
            override fun close() = surface.close()
        }
    }

    override fun setResizePainter(paint: (() -> Boolean)?) {}
    override fun close() {}
}

class DisplayClockTest {

    private fun animating(platform: ClockedDisplay, surface: CountingSurface): ComposeWindowHost {
        val host = ComposeWindowHost(platform, WindowConfig("display clock", 32, 32), { surface }) {
            // Never settles: every frame invalidates the next one, as a spinner does.
            val turning = rememberInfiniteTransition().animateFloat(
                0f, 360f, infiniteRepeatable(tween(500), RepeatMode.Restart),
            )
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turning.value }.background(Color.Red))
        }
        assertTrue(host.open())
        return host
    }

    @Test
    fun nfr9_on_a_display_clock_a_turn_never_draws_and_asks_the_clock_instead() {
        val platform = ClockedDisplay(drawsOnDisplayClock = true)
        val surface = CountingSurface()
        val host = animating(platform, surface)
        repeat(30) {
            platform.now += TICK_NANOS / 2
            host.turn(0)
        }
        assertEquals(0, surface.frames, "a turn drew on a window whose display clock draws")
        assertTrue(platform.requests > 0, "an animating scene never asked the display clock for a frame")
        host.close()
    }

    @Test
    fun nfr9_each_display_tick_draws_exactly_one_frame() {
        val platform = ClockedDisplay(drawsOnDisplayClock = true)
        val surface = CountingSurface()
        val host = animating(platform, surface)
        // The embedder's turns and the display's ticks interleave as they do under compose-rust:
        // two turns a tick, each asking for a frame.
        repeat(TICKS) {
            host.turn(0)
            host.requestFrame()
            host.turn(0)
            platform.now += TICK_NANOS
            host.drawFrame()
        }
        assertEquals(TICKS, surface.frames, "frames drawn are not the display's ticks")
        host.close()
    }

    @Test
    fun nfr9_an_animating_frame_asks_for_the_next_tick_itself() {
        val platform = ClockedDisplay(drawsOnDisplayClock = true)
        val surface = CountingSurface()
        val host = animating(platform, surface)
        host.turn(0)
        // No turn between ticks: the clock must still have a frame to draw on each, or a tick
        // that comes before the embedder's next turn finds nothing asked and the animation
        // skips it.
        repeat(TICKS) {
            val asked = platform.requests
            platform.now += TICK_NANOS
            host.drawFrame()
            assertTrue(platform.requests > asked, "an animating frame did not ask for the next tick")
        }
        assertEquals(TICKS, surface.frames)
        host.close()
    }

    @Test
    fun without_a_display_clock_the_turn_draws_as_before() {
        val platform = ClockedDisplay(drawsOnDisplayClock = false)
        val surface = CountingSurface()
        val host = animating(platform, surface)
        repeat(10) {
            platform.now += TICK_NANOS
            host.turn(0)
        }
        assertEquals(10, surface.frames, "a platform without a display clock no longer draws from its turn")
        host.close()
    }

    private companion object {
        const val TICKS = 20
        const val TICK_NANOS = 16_666_667L
    }
}
