@file:OptIn(InternalWindowApi::class)

package org.thisisthepy.compose.window.graalvm.windows

import org.thisisthepy.compose.window.FocusAnswer
import org.thisisthepy.compose.window.InternalWindowApi
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.NativeViewSlotsBackend
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the window was asked, in order, the window's own destruction among it. */
private class RecordingBackend(private val log: MutableList<String>) : NativeViewSlotsBackend {
    // Never 0, so a 0 from the window after close is the window's own answer.
    override val parentHandle: Long = 0x55

    override fun attach(id: Int, handle: Long): Boolean {
        log += "attach $id"
        return true
    }

    override fun place(id: Int, region: NativeViewRegion) {}
    override fun setVisible(id: Int, visible: Boolean) {}
    override fun focus(id: Int) {}
    override fun focusScene() {}

    override fun detach(id: Int) {
        log += "detach $id"
    }

    override fun focusNow(): FocusAnswer = FocusAnswer.Scene
    override fun restack(order: List<Int>) {}
}

/**
 * The GraalVM Win32 window's native views, over a backend of the test's own. Needs no Windows
 * and no native library: the C is reached only through the backend and the destroy call, and
 * both are the test's here.
 */
class Win32NativeViewsTest {

    @Test
    fun closing_the_window_detaches_every_slot_in_order_before_it_is_destroyed() {
        val log = ArrayList<String>()
        val window = Win32GraalWindow(
            0x10, 0, 0, 0, 0,
            viewsBackend = RecordingBackend(log),
            destroyWindow = { log += "destroy $it" },
        )
        val views = window.nativeViews
        assertEquals(0x55L, views.parentHandle)
        assertTrue(views.attach(2, 20L))
        assertTrue(views.attach(1, 10L))
        assertTrue(views.attach(3, 30L))
        log.clear()

        window.close()

        assertEquals(listOf("detach 2", "detach 1", "detach 3", "destroy 16"), log)
        assertEquals(0L, views.parentHandle, "no handle to make a view against once closed")
        assertFalse(views.attach(4, 40L), "nothing is attached to a closed window")
        window.close()
        assertEquals(4, log.size, "closed once")
    }
}
