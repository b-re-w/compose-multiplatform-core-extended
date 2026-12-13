package org.thisisthepy.compose.window.graalvm.macos

import org.graalvm.nativeimage.UnmanagedMemory
import org.graalvm.nativeimage.c.function.CFunction
import org.graalvm.nativeimage.c.type.CIntPointer
import org.graalvm.word.WordFactory
import org.thisisthepy.compose.window.FocusAnswer
import org.thisisthepy.compose.window.InternalWindowApi
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.NativeViewSlotsBackend
import org.thisisthepy.compose.window.PixelRoundRect

/**
 * Whether this window module places native views (`NativeWindow.nativeViews`), readable before
 * a window is open: the platform's `nativeViews` is null until then by contract, and a caller
 * picking a code path needs to know earlier.
 */
const val NATIVE_VIEWS_SUPPORTED: Boolean = true

// The native view calls of native/appkit_native_views.h. None names a window: the process has
// one, and the C keeps it.

@CFunction("dxc_appkit_native_view_parent_handle")
private external fun nativeViewParentHandle(): Long

@CFunction("dxc_appkit_native_view_attach")
private external fun nativeViewAttach(id: Int, handle: Long): Int

@CFunction("dxc_appkit_native_view_place")
private external fun nativeViewPlace(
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

@CFunction("dxc_appkit_native_view_set_visible")
private external fun nativeViewSetVisible(id: Int, visible: Int)

@CFunction("dxc_appkit_native_view_focus")
private external fun nativeViewFocus(id: Int)

@CFunction("dxc_appkit_native_view_focus_scene")
private external fun nativeViewFocusScene()

@CFunction("dxc_appkit_native_view_detach")
private external fun nativeViewDetach(id: Int)

@CFunction("dxc_appkit_native_view_focus_answer")
private external fun nativeViewFocusAnswer(): Int

/**
 * The C's events that never reach a caller: the window's first responder or key state may have
 * changed, and the window asks where the focus is ([GraalMacosViewsBackend.focusAnswer]) and
 * reports what common's slot logic makes of it. Matches `DXC_EVENT_FOCUS_MAYBE_MOVED`. Outside
 * [org.thisisthepy.compose.window.WindowEvent]'s kinds, so it can never be taken for one.
 */
internal const val FOCUS_MAYBE_MOVED_EVENT = 1000

/** The C's slots, plus the question only AppKit can answer: where the keyboard focus is. */
@InternalWindowApi
internal interface GraalMacosViewsBackend : NativeViewSlotsBackend {
    /** Where the first responder is, read on the main thread. */
    fun focusAnswer(): FocusAnswer
}

/** What `dxc_appkit_native_view_focus_answer` answers, as common's [FocusAnswer]. */
@InternalWindowApi
internal fun focusAnswerOf(code: Int): FocusAnswer = when {
    code == -1 -> FocusAnswer.Scene
    code < 0 -> FocusAnswer.Outside
    else -> FocusAnswer.Slot(code)
}

/**
 * The holes as the C reads them, five numbers each: x, y, width, height and the corner radius as
 * asked, which the C keeps under half the shorter side. Null for none, so the C is given null.
 */
internal fun packHoles(holes: List<PixelRoundRect>): IntArray? {
    if (holes.isEmpty()) return null
    val packed = IntArray(holes.size * 5)
    for ((index, hole) in holes.withIndex()) {
        val at = index * 5
        packed[at] = hole.rect.x
        packed[at + 1] = hole.rect.y
        packed[at + 2] = hole.rect.width
        packed[at + 3] = hole.rect.height
        packed[at + 4] = hole.cornerRadius
    }
    return packed
}

/**
 * The AppKit window's native views as common's slot backend: `NSView`s the caller made, each in a
 * container above the Metal view in the window's slot root (native/appkit_native_views.h). The C
 * places, masks and hit tests them and reports the pointer leaving the scene for one; focus is
 * read back through [focusAnswer] when the C says it may have moved.
 */
@InternalWindowApi
internal class GraalMacosNativeViewsBackend : GraalMacosViewsBackend {
    override val parentHandle: Long get() = nativeViewParentHandle()

    override fun attach(id: Int, handle: Long): Boolean = nativeViewAttach(id, handle) != 0

    override fun place(id: Int, region: NativeViewRegion) {
        val frame = region.frame
        val clip = region.clip
        val packed = packHoles(region.holes)
        // On the heap, as the C reads it only during the call; one main-thread hop for the frame,
        // the clip and the holes together.
        val words = if (packed == null) {
            WordFactory.nullPointer<CIntPointer>()
        } else {
            UnmanagedMemory.malloc<CIntPointer>(packed.size * 4)
        }
        try {
            if (packed != null) for (index in packed.indices) words.write(index, packed[index])
            nativeViewPlace(
                id, frame.x, frame.y, frame.width, frame.height,
                if (clip != null) 1 else 0, clip?.x ?: 0, clip?.y ?: 0, clip?.width ?: 0, clip?.height ?: 0,
                words, region.holes.size,
            )
        } finally {
            if (packed != null) UnmanagedMemory.free(words)
        }
    }

    override fun setVisible(id: Int, visible: Boolean) = nativeViewSetVisible(id, if (visible) 1 else 0)

    override fun focus(id: Int) = nativeViewFocus(id)

    override fun focusScene() = nativeViewFocusScene()

    override fun detach(id: Int) = nativeViewDetach(id)

    // Nothing to do: the C adds each container on top of the root's views when it is attached
    // and never moves it after, so attach order is the stacking order the slot logic asks for.
    override fun restack(order: List<Int>) {}

    override fun focusAnswer(): FocusAnswer = focusAnswerOf(nativeViewFocusAnswer())
}
