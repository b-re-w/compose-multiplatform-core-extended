@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import org.thisisthepy.compose.window.WindowConfig
import org.thisisthepy.compose.window.WindowEvent
import org.thisisthepy.compose.window.WindowListener
import platform.posix.getenv
import x11.Display
import x11.XCloseDisplay
import x11.XFree
import x11.XGetWindowProperty
import x11.XInternAtom
import x11.XOpenDisplay

/**
 * The icon a window wears, read back by another client of the server, as a task bar reads it.
 * The arithmetic is linux-shared's, tested in linux-shared/c/test/x11_icon_test.c.
 *
 * Needs a display; a CI run without one fails rather than skipping.
 */
class WindowIconTest {
    private object Quiet : WindowListener {
        override fun onEvent(event: WindowEvent) = Unit
    }

    /** The width, the height and the number of pixels of the icon the server holds for [window]. */
    private fun worn(peer: CPointer<Display>, window: ULong): Triple<Int, Int, Int> = memScoped {
        val type = alloc<ULongVar>()
        val format = alloc<IntVar>()
        val count = alloc<ULongVar>()
        val remaining = alloc<ULongVar>()
        val data = alloc<CPointerVar<UByteVar>>()
        XGetWindowProperty(
            peer, window, XInternAtom(peer, "_NET_WM_ICON", 0), 0, 2, 0, 0uL,
            type.ptr, format.ptr, count.ptr, remaining.ptr, data.ptr,
        )
        val bytes = assertNotNull(data.value, "the window wears no icon")
        val words = bytes.reinterpret<ULongVar>()
        val size = words[0].toInt() to words[1].toInt()
        XFree(bytes)
        Triple(size.first, size.second, (remaining.value / 4uL).toInt())
    }

    @Test
    fun aPictureLongerThanARequestIsWornSmallerAndTheWindowStays() {
        if (getenv("DISPLAY")?.toKString().isNullOrEmpty()) {
            assertTrue(getenv("CI") == null, "no DISPLAY under CI, so the icon was not tested")
            return
        }
        val window = X11Window()
        assertFalse(window.setIcon(ByteArray(4), 1, 1), "a window that is not open takes no icon")
        assertTrue(window.open(WindowConfig("icon", 320, 240), Quiet), "no window on a display that is there")
        val peer = assertNotNull(XOpenDisplay(null))
        try {
            assertTrue(window.setIcon(ByteArray(2048 * 2048 * 4) { -1 }, 2048, 2048))
            repeat(10) { window.pump(10) }
            assertEquals(Triple(256, 256, 256 * 256), worn(peer, window.windowId))

            assertTrue(window.setIcon(ByteArray(2 * 4) { -1 }, 2, 1), "and it takes another one after it")
            repeat(10) { window.pump(10) }
            assertEquals(Triple(2, 1, 2), worn(peer, window.windowId))

            assertFalse(window.setIcon(ByteArray(7), 2, 1), "too few bytes for two pixels")
        } finally {
            XCloseDisplay(peer)
            window.close()
        }
    }
}
