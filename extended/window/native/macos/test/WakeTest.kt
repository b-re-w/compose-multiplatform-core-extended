@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.macos

import kotlin.concurrent.Volatile
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import org.thisisthepy.compose.window.WindowConfig
import org.thisisthepy.compose.window.WindowEvent
import org.thisisthepy.compose.window.WindowListener
import platform.AppKit.NSApplication
import platform.posix.usleep

/**
 * The wait in [MacosWindowPlatform.pump], ended early by [MacosWindowPlatform.wake] from another
 * thread. Without it the work that thread handed over is seen when the wait runs out.
 */
@OptIn(kotlin.experimental.ExperimentalNativeApi::class, kotlin.native.concurrent.ObsoleteWorkersApi::class)
class WakeTest {
    private class Work(val window: MacosWindowPlatform) {
        /** When it was ready, just before the wake. */
        @Volatile
        var ready: TimeSource.Monotonic.ValueTimeMark? = null
    }

    private fun openWindow(): MacosWindowPlatform {
        NSApplication.sharedApplication()
        val window = MacosWindowPlatform()
        val listener = object : WindowListener {
            override fun onEvent(event: WindowEvent) {}
        }
        assertTrue(window.open(WindowConfig("wake", 320, 240), listener), "the window did not open")
        // What opening it brought is read here, so the waits below have nothing else to end them.
        repeat(30) { window.pump(10) }
        return window
    }

    @Test
    fun wake_from_another_thread_ends_the_wait() {
        val window = openWindow()
        val worker = Worker.start()
        try {
            val work = Work(window)
            worker.execute(TransferMode.SAFE, { work }) {
                usleep(100_000u)
                it.ready = TimeSource.Monotonic.markNow()
                it.window.wake()
            }
            while (work.ready == null) window.pump(5_000)
            val late = work.ready!!.elapsedNow().inWholeMilliseconds
            assertTrue(late < 1_000, "work from another thread was seen $late ms after it was ready")
        } finally {
            worker.requestTermination().result
            window.close()
        }
    }

    @Test
    fun a_wake_sent_before_the_wait_ends_it() {
        val window = openWindow()
        try {
            window.wake()
            window.wake()
            val started = TimeSource.Monotonic.markNow()
            window.pump(5_000)
            val waited = started.elapsedNow().inWholeMilliseconds
            assertTrue(waited < 1_000, "a wake sent before the wait did not end it ($waited ms)")
        } finally {
            window.close()
        }
    }
}
