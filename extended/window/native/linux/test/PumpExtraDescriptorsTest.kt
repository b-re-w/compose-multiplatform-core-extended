@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
)

package org.thisisthepy.compose.window.linux

import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import org.thisisthepy.compose.window.WindowConfig
import org.thisisthepy.compose.window.WindowEvent
import org.thisisthepy.compose.window.WindowListener
import platform.posix.CLOCK_MONOTONIC
import platform.posix.POLLIN
import platform.posix.clock_gettime
import platform.posix.close
import platform.posix.getenv
import platform.posix.pipe
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.read
import platform.posix.timespec
import platform.posix.usleep
import platform.posix.write

/**
 * [X11Window.pump] with extra descriptors (a WebView host's, compose-rust #1127): a readable
 * one ends the wait the way an X event does, and the pump leaves it unread.
 *
 * A probe thread writes a pipe while the window's thread waits with a 1000 ms timeout; the
 * pump returns well before that (asserted under 200 ms, for a shared CI machine). With an
 * empty array the wait is what it always was. Skipped where there is no display.
 */
class PumpExtraDescriptorsTest {
    @Test
    fun a_readable_extra_descriptor_ends_the_wait_and_stays_unread() {
        if (getenv("DISPLAY")?.toKString().isNullOrEmpty()) return
        val window = openWindow()
        val ends = IntArray(2)
        memScoped {
            val raw = allocArray<IntVar>(2)
            assertEquals(0, pipe(raw), "no pipe")
            ends[0] = raw[0]
            ends[1] = raw[1]
        }
        val worker = Worker.start()
        try {
            repeat(30) { window.pump(10) }
            val writeEnd = ends[1]
            val done = worker.execute(TransferMode.SAFE, { writeEnd }) { fd ->
                // Long enough that the window's thread is blocked in its wait.
                usleep(50_000u)
                memScoped {
                    val byte = alloc<ByteVar>()
                    byte.value = 1
                    write(fd, byte.ptr, 1u)
                }
            }
            val start = monotonicMillis()
            var elapsed: Long
            // An X event may end a wait first; wait again until the pipe does.
            do {
                window.pump(1_000, intArrayOf(ends[0]))
                elapsed = monotonicMillis() - start
            } while (!readable(ends[0]) && elapsed < 1_000)
            done.result
            println("kotlin/native x11 pump with an extra descriptor returned after $elapsed ms")
            assertTrue(elapsed < 200, "a readable extra descriptor did not end the wait ($elapsed ms)")
            assertTrue(readable(ends[0]), "the pump read the extra descriptor")
            memScoped {
                val byte = alloc<ByteVar>()
                read(ends[0], byte.ptr, 1u)
            }
        } finally {
            worker.requestTermination().result
            close(ends[0])
            close(ends[1])
            window.close()
        }
    }

    @Test
    fun an_empty_array_waits_as_before() {
        if (getenv("DISPLAY")?.toKString().isNullOrEmpty()) return
        val window = openWindow()
        try {
            repeat(30) { window.pump(10) }
            val start = monotonicMillis()
            window.pump(300, IntArray(0))
            val elapsed = monotonicMillis() - start
            println("kotlin/native x11 pump with no extra descriptors returned after $elapsed ms")
            assertTrue(elapsed >= 250, "with no extra descriptors the wait ended early ($elapsed ms)")
        } finally {
            window.close()
        }
    }

    private fun openWindow(): X11Window {
        val window = X11Window()
        val listener = object : WindowListener {
            override fun onEvent(event: WindowEvent) {}
        }
        assertTrue(window.open(WindowConfig("pump fds", 320, 240), listener), "no window on a display that is there")
        return window
    }

    private fun readable(fd: Int): Boolean = memScoped {
        val check = alloc<pollfd>()
        check.fd = fd
        check.events = POLLIN.toShort()
        poll(check.ptr, 1u, 0) == 1
    }

    private fun monotonicMillis(): Long = memScoped {
        val now = alloc<timespec>()
        clock_gettime(CLOCK_MONOTONIC, now.ptr)
        now.tv_sec * 1_000L + now.tv_nsec / 1_000_000L
    }
}
