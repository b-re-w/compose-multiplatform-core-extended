package org.thisisthepy.compose.window.windows

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.PixelRect
import org.thisisthepy.compose.window.PixelRoundRect
import org.thisisthepy.compose.window.WindowEvent
import org.thisisthepy.compose.window.windows.c.dxc_event

// What is Windows' own in the native view slots: the holes as the C takes them and the focus
// records it writes. The slot logic is common's (NativeViewSlotsTest); the window's own half
// (placing the HWNDs, the region, the focus reports) is checked by c/test/win32_shared_test.c on
// a real window (fr81_native_views_in_a_real_window).
class WindowsNativeViewsTest {

    @Test
    fun fr81_windows_native_view_holes_are_five_words_each() {
        val region = NativeViewRegion(
            PixelRect(0, 0, 100, 100),
            holes = listOf(PixelRoundRect(1, 2, 3, 4, cornerRadius = 9), PixelRoundRect(5, 6, 7, 8)),
        )
        assertContentEquals(intArrayOf(1, 2, 3, 4, 9, 5, 6, 7, 8, 0), nativeViewHoleWords(region))
        assertContentEquals(intArrayOf(), nativeViewHoleWords(NativeViewRegion(PixelRect(0, 0, 1, 1))))
    }

    /**
     * A focus report the window wrote reads as common's event, the slot in nativeViewId. That the
     * C numbers are common's (19 to 22) is checked by c/test/win32_shared_test.c.
     */
    @Test
    fun fr81_a_focus_record_reads_as_commons_event() = memScoped {
        val record = alloc<dxc_event>()
        record.kind = WindowEvent.NATIVE_VIEW_FOCUS_IN
        record.key_code = 7
        val event = Win32Records.readEvent(record)
        assertEquals(WindowEvent.NATIVE_VIEW_FOCUS_IN, event.kind)
        assertEquals(7, event.nativeViewId)
    }
}
