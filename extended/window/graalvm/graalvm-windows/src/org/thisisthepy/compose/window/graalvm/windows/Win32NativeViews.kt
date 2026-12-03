package org.thisisthepy.compose.window.graalvm.windows

import org.graalvm.nativeimage.UnmanagedMemory
import org.graalvm.nativeimage.c.function.CFunction
import org.graalvm.nativeimage.c.type.CIntPointer
import org.graalvm.word.Pointer
import org.graalvm.word.WordFactory
import org.thisisthepy.compose.window.FocusAnswer
import org.thisisthepy.compose.window.InternalWindowApi
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.NativeViewSlotsBackend

// The native view calls of the shared C (windows-shared/c/win32_window.c, dxc_native_view_*),
// the same the Kotlin/Native window makes through cinterop. Each names its window, so none
// needs the window selected.

@CFunction("dxc_native_view_parent")
private external fun nativeViewParent(window: Pointer?): Long

@CFunction("dxc_native_view_attach")
private external fun nativeViewAttach(window: Pointer?, id: Int, handle: Long): Int

@CFunction("dxc_native_view_place")
private external fun nativeViewPlace(
    window: Pointer?,
    id: Int,
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    hasClip: Int,
    clipX: Int,
    clipY: Int,
    clipWidth: Int,
    clipHeight: Int,
    holes: CIntPointer?,
    holeCount: Int,
)

@CFunction("dxc_native_view_set_visible")
private external fun nativeViewSetVisible(window: Pointer?, id: Int, visible: Int)

@CFunction("dxc_native_view_focus")
private external fun nativeViewFocus(window: Pointer?, id: Int)

@CFunction("dxc_native_view_focus_scene")
private external fun nativeViewFocusScene(window: Pointer?)

@CFunction("dxc_native_view_detach")
private external fun nativeViewDetach(window: Pointer?, id: Int)

@CFunction("dxc_native_window_destroy")
private external fun nativeWindowDestroy(window: Pointer?)

/** Destroys the window [window]. The C takes out whatever views are still in it as it goes. */
internal fun destroyNativeWindow(window: Long) = nativeWindowDestroy(WordFactory.pointer(window))

/**
 * The shared C window [window] as the backend of its native views (common's
 * [org.thisisthepy.compose.window.NativeViewSlots]): HWNDs the caller made against the top-level
 * window, placed above the scene. The C does the rest as it does for the Kotlin/Native window
 * (windows-shared's README, "Native views"): a container per slot, the holes as a window region,
 * placement with the next frame, and focus and the pointer reported through its event queue,
 * which [Win32GraalWindow.drainEvents] reads.
 *
 * The window is a word made at each call, as everywhere in this module: native-image takes a
 * word value only in straight-line code inside one method.
 */
@InternalWindowApi
internal class Win32GraalNativeViewsBackend(private val window: Long) : NativeViewSlotsBackend {
    override val parentHandle: Long get() = nativeViewParent(WordFactory.pointer(window))

    override fun attach(id: Int, handle: Long): Boolean =
        nativeViewAttach(WordFactory.pointer(window), id, handle) != 0

    override fun place(id: Int, region: NativeViewRegion) {
        val frame = region.frame
        val clip = region.clip
        val holes = region.holes
        // Five numbers a hole: x, y, width, height and the corner radius as asked, which the C
        // keeps within half the shorter side. On the heap, as the C reads it only during the call.
        val words = if (holes.isEmpty()) {
            WordFactory.nullPointer<CIntPointer>()
        } else {
            UnmanagedMemory.malloc<CIntPointer>(holes.size * 5 * 4)
        }
        try {
            for ((index, hole) in holes.withIndex()) {
                val at = index * 5
                words.write(at, hole.rect.x)
                words.write(at + 1, hole.rect.y)
                words.write(at + 2, hole.rect.width)
                words.write(at + 3, hole.rect.height)
                words.write(at + 4, hole.cornerRadius)
            }
            nativeViewPlace(
                WordFactory.pointer(window), id, frame.x, frame.y, frame.width, frame.height,
                if (clip != null) 1 else 0, clip?.x ?: 0, clip?.y ?: 0, clip?.width ?: 0, clip?.height ?: 0,
                words, holes.size,
            )
        } finally {
            if (holes.isNotEmpty()) UnmanagedMemory.free(words)
        }
    }

    override fun setVisible(id: Int, visible: Boolean) =
        nativeViewSetVisible(WordFactory.pointer(window), id, if (visible) 1 else 0)

    override fun focus(id: Int) = nativeViewFocus(WordFactory.pointer(window), id)

    override fun focusScene() = nativeViewFocusScene(WordFactory.pointer(window))

    override fun detach(id: Int) = nativeViewDetach(WordFactory.pointer(window), id)

    // The C reads the focus itself, at the end of every pump (GetFocus) and on WM_ACTIVATE, and
    // reports it through its own event queue, so the slot logic is never asked where it is: this
    // window does not call NativeViewSlots.focusChanged. Any answer made up here would be
    // reported a second time, so being asked is a mistake and says so.
    override fun focusNow(): FocusAnswer =
        throw UnsupportedOperationException("the Win32 window reports native view focus itself")

    // Nothing to do: the order asked for is already the windows' order. The C puts each
    // container at HWND_TOP when it is attached (dxc_native_view_attach) and moves it after that
    // only with SWP_NOZORDER (dxc_nv_apply), so the slots stay in the order they were attached,
    // the last on top, which is the order the slot logic asks for.
    override fun restack(order: List<Int>) {}
}
