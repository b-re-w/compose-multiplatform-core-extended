package org.thisisthepy.compose.window.windows

import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.thisisthepy.compose.window.FocusAnswer
import org.thisisthepy.compose.window.InternalWindowApi
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.NativeViewSlotsBackend
import org.thisisthepy.compose.window.windows.c.dxc_native_view_attach
import org.thisisthepy.compose.window.windows.c.dxc_native_view_detach
import org.thisisthepy.compose.window.windows.c.dxc_native_view_focus
import org.thisisthepy.compose.window.windows.c.dxc_native_view_focus_scene
import org.thisisthepy.compose.window.windows.c.dxc_native_view_parent
import org.thisisthepy.compose.window.windows.c.dxc_native_view_place
import org.thisisthepy.compose.window.windows.c.dxc_native_view_set_visible

/**
 * The holes of [region] as `dxc_native_view_place` takes them: five numbers each, the
 * rectangle's x, y, width and height and the corner radius as asked (the window keeps it
 * within half the shorter side).
 */
internal fun nativeViewHoleWords(region: NativeViewRegion): IntArray {
    val words = IntArray(region.holes.size * 5)
    for ((index, hole) in region.holes.withIndex()) {
        val at = index * 5
        words[at] = hole.rect.x
        words[at + 1] = hole.rect.y
        words[at + 2] = hole.rect.width
        words[at + 3] = hole.rect.height
        words[at + 4] = hole.cornerRadius
    }
    return words
}

/**
 * The shared C window [window] as the backend of its native views (common's
 * [org.thisisthepy.compose.window.NativeViewSlots]): HWNDs the caller made against the top-level
 * window, placed above the scene. Every call names this window, whichever window is selected.
 *
 * The window (`c/win32_window.c`) puts each view in a child window of its own, above every slot
 * attached before it and above the frame on both of its routes; cuts it to its clip and cuts
 * the holes out of it with a window region, so a click in a hole reaches the scene; gives the
 * windows their place with the next frame, after it is presented; and reports focus through its
 * event queue ([org.thisisthepy.compose.window.WindowEvent.NATIVE_VIEW_FOCUS_IN] and `_OUT`),
 * and the pointer leaving the scene for a slot and coming back
 * ([org.thisisthepy.compose.window.WindowEvent.POINTER_EXIT] and `_ENTER`). A detached view, and
 * every view still attached when the window closes, is hidden and kept for the caller to destroy.
 *
 * Positions are client pixels, which on Windows are the pixels the scene measures in: there is
 * nothing to convert at a change of DPI, when the caller lays out again and sends the new
 * frames.
 */
@InternalWindowApi
internal class Win32CNativeViewsBackend(private val window: COpaquePointer) : NativeViewSlotsBackend {
    override val parentHandle: Long get() = dxc_native_view_parent(window)

    override fun attach(id: Int, handle: Long): Boolean = dxc_native_view_attach(window, id, handle) != 0

    override fun place(id: Int, region: NativeViewRegion) {
        val frame = region.frame
        val clip = region.clip
        val holes = nativeViewHoleWords(region)
        if (holes.isEmpty()) {
            dxc_native_view_place(
                window, id, frame.x, frame.y, frame.width, frame.height,
                if (clip != null) 1 else 0, clip?.x ?: 0, clip?.y ?: 0, clip?.width ?: 0, clip?.height ?: 0,
                null, 0,
            )
        } else {
            holes.usePinned { pinned ->
                dxc_native_view_place(
                    window, id, frame.x, frame.y, frame.width, frame.height,
                    if (clip != null) 1 else 0, clip?.x ?: 0, clip?.y ?: 0, clip?.width ?: 0, clip?.height ?: 0,
                    pinned.addressOf(0), holes.size / 5,
                )
            }
        }
    }

    override fun setVisible(id: Int, visible: Boolean) = dxc_native_view_set_visible(window, id, if (visible) 1 else 0)

    override fun focus(id: Int) = dxc_native_view_focus(window, id)

    override fun focusScene() = dxc_native_view_focus_scene(window)

    override fun detach(id: Int) = dxc_native_view_detach(window, id)

    // The C reads the focus itself, at the end of every pump (GetFocus) and on WM_ACTIVATE, and
    // reports it through its own event queue, so the slot logic is never asked where it is: a
    // Win32 window does not call NativeViewSlots.focusChanged. Any answer made up here would be
    // reported a second time, so being asked is a mistake and says so.
    override fun focusNow(): FocusAnswer =
        throw UnsupportedOperationException("the Win32 window reports native view focus itself")

    // Nothing to do: the order asked for is already the windows' order. The C puts each
    // container at HWND_TOP when it is attached (dxc_native_view_attach) and moves it after that
    // only with SWP_NOZORDER (dxc_nv_apply), so the slots stay in the order they were attached,
    // the last on top, which is the order the slot logic asks for.
    override fun restack(order: List<Int>) {}
}
