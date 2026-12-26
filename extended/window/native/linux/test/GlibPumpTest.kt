@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.linux

import glibpump.dxc_glib_available
import glibpump.dxc_glib_test_count
import glibpump.dxc_glib_test_fd
import glibpump.dxc_glib_test_hold_start
import glibpump.dxc_glib_test_hold_stop
import glibpump.dxc_glib_test_load
import glibpump.dxc_glib_test_reset
import glibpump.dxc_glib_test_timeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.convert
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import org.thisisthepy.compose.window.WindowConfig
import org.thisisthepy.compose.window.WindowEvent
import org.thisisthepy.compose.window.WindowListener
import platform.posix.CLOCK_MONOTONIC
import platform.posix.clock_gettime
import platform.posix.close
import platform.posix.getenv
import platform.posix.pipe
import platform.posix.timespec
import platform.posix.usleep
import platform.posix.write

/**
 * The pump waits on the GLib main context too (#358, docs/x11-glib-pump.md).
 *
 * GLib is loaded here with `dlopen(RTLD_GLOBAL)`, which is what WebKitGTK does to a process, so
 * the pump's `RTLD_NOLOAD` lookup finds it. Every case is skipped where there is no display or
 * no `libglib-2.0.so.0`; the case for a process without GLib is skipped once GLib is loaded,
 * since a library cannot be unloaded from under the pump.
 */
@OptIn(ObsoleteWorkersApi::class)
class GlibPumpTest {
    private var window: X11Window? = null

    @AfterTest
    fun closeWindow() {
        window?.close()
        window = null
        dxc_glib_test_reset()
    }

    private fun open(): X11Window? {
        if (getenv("DISPLAY")?.toKString().isNullOrEmpty()) return null
        val made = X11Window()
        val listener = object : WindowListener {
            override fun onEvent(event: WindowEvent) {}
        }
        assertTrue(made.open(WindowConfig("glib pump", 320, 240), listener), "no window on a display that is there")
        window = made
        // Settle: the map, the first expose and the like.
        repeat(10) { made.pump(5) }
        return made
    }

    /** Loads GLib into the process and opens a window, or null where either is impossible. */
    private fun openWithGlib(): X11Window? {
        if (getenv("DISPLAY")?.toKString().isNullOrEmpty()) return null
        if (dxc_glib_test_load() == 0) return null
        val made = open() ?: return null
        // Drain whatever the context had pending before the case adds its own source.
        repeat(3) { made.pump(0) }
        dxc_glib_test_reset()
        return made
    }

    @Test
    fun a_timeout_source_runs_within_one_pump() {
        val window = openWithGlib() ?: return
        dxc_glib_test_timeout(5u, null)
        val started = monotonicMillis()
        window.pump(100)
        val took = monotonicMillis() - started
        assertEquals(1, dxc_glib_test_count(), "the GLib timeout did not run in the pump")
        assertTrue(took < 50, "pump(100) took $took ms; it did not end the wait for the GLib timeout")
    }

    @Test
    fun an_fd_source_ends_the_wait() {
        val window = openWithGlib() ?: return
        memScoped {
            val ends = allocArray<IntVar>(2)
            assertEquals(0, pipe(ends))
            val readEnd = ends[0]
            val writeEnd = ends[1]
            try {
                dxc_glib_test_fd(readEnd)
                val worker = Worker.start()
                val written = worker.execute(TransferMode.SAFE, { writeEnd }) { fd ->
                    usleep(10_000u)
                    memScoped {
                        val byte = alloc<IntVar>()
                        write(fd, byte.ptr, 1u.convert())
                    }
                }
                // A pump also ends early for an X event or a window wake that comes before the
                // byte, so it is turned until the source has run; the time is what it took.
                val started = monotonicMillis()
                while (dxc_glib_test_count() == 0 && monotonicMillis() - started < 500) window.pump(500)
                val took = monotonicMillis() - started
                written.result
                worker.requestTermination().result
                assertEquals(1, dxc_glib_test_count(), "the GLib fd source did not run in the pump")
                assertTrue(took < 100, "pump(500) took $took ms; the GLib descriptor did not end the wait")
            } finally {
                close(readEnd)
                close(writeEnd)
            }
        }
    }

    @Test
    fun without_glib_the_wait_is_unchanged() {
        if (dxc_glib_available() != 0) return
        val window = open() ?: return
        val started = monotonicMillis()
        window.pump(20)
        val took = monotonicMillis() - started
        assertTrue(took >= 15, "pump(20) returned after $took ms with nothing to do")
        window.wake()
        val woken = monotonicMillis()
        window.pump(500)
        assertTrue(monotonicMillis() - woken < 100, "a wake no longer ends the wait")
    }

    @Test
    fun a_context_another_thread_owns_is_left_alone() {
        val window = openWithGlib() ?: return
        assertTrue(dxc_glib_test_hold_start() != 0, "the other thread could not acquire the context")
        try {
            dxc_glib_test_timeout(0u, null)
            val started = monotonicMillis()
            window.pump(20)
            val took = monotonicMillis() - started
            assertEquals(0, dxc_glib_test_count(), "the pump dispatched a context another thread owns")
            assertTrue(took >= 15, "pump(20) returned after $took ms; the ready GLib source should not end the wait")
            assertTrue(took < 200, "pump(20) took $took ms; it blocked on the context")
            window.wake()
            val woken = monotonicMillis()
            window.pump(500)
            assertTrue(monotonicMillis() - woken < 100, "a wake no longer ends the wait while GLib is busy elsewhere")
        } finally {
            dxc_glib_test_hold_stop()
        }
        window.pump(50)
        assertEquals(1, dxc_glib_test_count(), "the source did not run once the context was free")
    }

    @Test
    fun a_pump_inside_a_glib_callback_does_not_dispatch_again() {
        val window = openWithGlib() ?: return
        reentrantWindow = window
        countInsideNestedPump = -1
        try {
            // The first source pumps from inside its callback; the second, equally ready, must not
            // run inside that nested pump.
            dxc_glib_test_timeout(0u, staticCFunction(::pumpFromCallback))
            dxc_glib_test_timeout(0u, null)
            window.pump(50)
            window.pump(0)
            assertEquals(1, countInsideNestedPump, "the nested pump dispatched GLib recursively")
            assertEquals(2, dxc_glib_test_count(), "both sources should have run by the outer pumps")
        } finally {
            reentrantWindow = null
        }
    }

    private companion object {
        fun monotonicMillis(): Long = memScoped {
            val now = alloc<timespec>()
            clock_gettime(CLOCK_MONOTONIC, now.ptr)
            now.tv_sec * 1_000L + now.tv_nsec / 1_000_000L
        }
    }
}

// The re-entrant case's state, top level so the C callback can reach it.
private var reentrantWindow: X11Window? = null
private var countInsideNestedPump = -1

private fun pumpFromCallback() {
    reentrantWindow?.pump(0)
    // This source's own run is already counted; the other one must not be yet.
    countInsideNestedPump = dxc_glib_test_count()
}
