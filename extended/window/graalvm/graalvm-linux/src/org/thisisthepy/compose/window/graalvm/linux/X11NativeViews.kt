package org.thisisthepy.compose.window.graalvm.linux

import org.graalvm.nativeimage.UnmanagedMemory
import org.graalvm.nativeimage.c.function.CFunction
import org.graalvm.nativeimage.c.type.CIntPointer
import org.graalvm.nativeimage.c.type.CLongPointer
import org.graalvm.word.Pointer
import org.graalvm.word.WordFactory
import org.thisisthepy.compose.window.FocusAnswer
import org.thisisthepy.compose.window.InternalWindowApi
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.NativeViewSlotsBackend
import org.thisisthepy.compose.window.PixelRect
import org.thisisthepy.compose.window.visibleRects

// The native view calls of linux-shared's C (linux-shared/c/x11_native_views.c, dxc_*), the same
// the Kotlin/Native window makes through cinterop. Each names the display and the top-level
// window whose slot it is. X ids (Window, unsigned long) cross as Long, which is 64 bits on every
// Linux this runs on.

@CFunction("dxc_x11_error_trap_install")
private external fun x11ErrorTrapInstall()

@CFunction("dxc_native_view_shape_version")
private external fun nativeViewShapeVersion(display: Pointer?, major: CIntPointer?, minor: CIntPointer?): Int

@CFunction("dxc_native_view_has_input_shape")
private external fun nativeViewHasInputShape(major: Int, minor: Int): Int

@CFunction("dxc_native_view_attach")
private external fun nativeViewAttach(display: Pointer?, window: Long, child: Long, container: CLongPointer?, childMask: CLongPointer?): Int

@CFunction("dxc_native_view_place")
private external fun nativeViewPlace(
    display: Pointer?,
    window: Long,
    child: Long,
    container: Long,
    flags: Int,
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    childX: Int,
    childY: Int,
    childWidth: Int,
    childHeight: Int,
    rects: CIntPointer?,
    rectCount: Int,
): Int

@CFunction("dxc_native_view_set_visible")
private external fun nativeViewSetVisible(display: Pointer?, window: Long, child: Long, container: Long, visible: Int): Int

@CFunction("dxc_native_view_focus")
private external fun nativeViewFocus(display: Pointer?, window: Long, child: Long): Int

@CFunction("dxc_native_view_focus_scene")
private external fun nativeViewFocusScene(display: Pointer?, window: Long): Int

@CFunction("dxc_native_view_detach")
private external fun nativeViewDetach(display: Pointer?, window: Long, child: Long, container: Long, childMask: Long, childGone: Int): Int

@CFunction("dxc_native_view_restack")
private external fun nativeViewRestack(display: Pointer?, window: Long, containers: CLongPointer?, count: Int): Int

@CFunction("dxc_native_view_focus_owner")
private external fun nativeViewFocusOwner(
    display: Pointer?,
    window: Long,
    slotWindows: CLongPointer?,
    count: Int,
    found: CLongPointer?,
    focused: CLongPointer?,
): Int

/** A slot's container, made by `dxc_native_view_attach`, and the child's own event mask it kept. */
internal class X11AttachedView(val container: Long, val childMask: Long)

/** What `dxc_native_view_focus_owner` answered: the code, the slot window found, the focus window. */
internal class X11FocusOwner(val answer: Int, val found: Long, val focused: Long)

/**
 * linux-shared's native view C, one Kotlin call per entry point (`x11_native_views.h` says what
 * each does). [SharedX11NativeViewCalls] binds it; a test answers it itself.
 */
internal interface X11NativeViewCalls {
    fun installErrorTrap()

    /** The server's SHAPE major and minor, or null where it has none. */
    fun shapeVersion(display: Long): Pair<Int, Int>?

    fun hasInputShape(major: Int, minor: Int): Boolean

    /** The slot made for [child], or null where it failed and nothing was attached. */
    fun attach(display: Long, window: Long, child: Long): X11AttachedView?

    /**
     * [rects] is the shape as words, four to a rectangle (x, y, width, height, container
     * coordinates), or null to clear it.
     */
    fun place(
        display: Long, window: Long, child: Long, container: Long, flags: Int,
        bounds: PixelRect, childRect: PixelRect, rects: IntArray?,
    ): Int

    fun setVisible(display: Long, window: Long, child: Long, container: Long, visible: Boolean): Int

    fun focus(display: Long, window: Long, child: Long): Int

    fun focusScene(display: Long, window: Long): Int

    fun detach(display: Long, window: Long, child: Long, container: Long, childMask: Long, childGone: Boolean): Int

    fun restack(display: Long, window: Long, containers: LongArray): Int

    fun focusOwner(display: Long, window: Long, slotWindows: LongArray): X11FocusOwner

    companion object {
        // x11_native_views.h's answers and flags.
        const val OK = 0
        const val GONE = 1
        const val MOVE_CONTAINER = 1
        const val MOVE_CHILD = 2
        const val SET_SHAPE = 4
        const val FOCUS_OUTSIDE = 0
        const val FOCUS_SCENE = 1
        const val FOCUS_WINDOW = 2
    }
}

/**
 * [X11NativeViewCalls] over linux-shared's C, compiled into the image with `x11_window.c`.
 *
 * The display is a word made at each call, as everywhere in this module: native-image takes a
 * word value only in straight-line code inside one method. Arrays and answers go through memory
 * of the C heap, freed before the call returns.
 */
internal object SharedX11NativeViewCalls : X11NativeViewCalls {
    override fun installErrorTrap() = x11ErrorTrapInstall()

    override fun shapeVersion(display: Long): Pair<Int, Int>? {
        val out = UnmanagedMemory.calloc<CIntPointer>(8)
        try {
            if (nativeViewShapeVersion(WordFactory.pointer(display), out, out.addressOf(1)) == 0) return null
            return out.read(0) to out.read(1)
        } finally {
            UnmanagedMemory.free(out)
        }
    }

    override fun hasInputShape(major: Int, minor: Int): Boolean = nativeViewHasInputShape(major, minor) != 0

    override fun attach(display: Long, window: Long, child: Long): X11AttachedView? {
        val out = UnmanagedMemory.calloc<CLongPointer>(16)
        try {
            val answer = nativeViewAttach(WordFactory.pointer(display), window, child, out, out.addressOf(1))
            return if (answer == X11NativeViewCalls.OK) X11AttachedView(out.read(0), out.read(1)) else null
        } finally {
            UnmanagedMemory.free(out)
        }
    }

    override fun place(
        display: Long, window: Long, child: Long, container: Long, flags: Int,
        bounds: PixelRect, childRect: PixelRect, rects: IntArray?,
    ): Int {
        // Null clears the shape. An empty array is a shape with nothing in it, every hole
        // covering the bounds, and is passed as memory all the same (never of size 0, which
        // malloc does not promise to give): a null there would show the whole view.
        val words = if (rects == null) {
            WordFactory.nullPointer<CIntPointer>()
        } else {
            UnmanagedMemory.malloc<CIntPointer>(maxOf(1, rects.size) * 4)
        }
        try {
            if (rects != null) for ((index, word) in rects.withIndex()) words.write(index, word)
            return nativeViewPlace(
                WordFactory.pointer(display), window, child, container, flags,
                bounds.x, bounds.y, bounds.width, bounds.height,
                childRect.x, childRect.y, childRect.width, childRect.height,
                words, (rects?.size ?: 0) / 4,
            )
        } finally {
            if (rects != null) UnmanagedMemory.free(words)
        }
    }

    override fun setVisible(display: Long, window: Long, child: Long, container: Long, visible: Boolean): Int =
        nativeViewSetVisible(WordFactory.pointer(display), window, child, container, if (visible) 1 else 0)

    override fun focus(display: Long, window: Long, child: Long): Int =
        nativeViewFocus(WordFactory.pointer(display), window, child)

    override fun focusScene(display: Long, window: Long): Int =
        nativeViewFocusScene(WordFactory.pointer(display), window)

    override fun detach(display: Long, window: Long, child: Long, container: Long, childMask: Long, childGone: Boolean): Int =
        nativeViewDetach(WordFactory.pointer(display), window, child, container, childMask, if (childGone) 1 else 0)

    override fun restack(display: Long, window: Long, containers: LongArray): Int {
        // Never of size 0, which malloc does not promise to give.
        val array = UnmanagedMemory.malloc<CLongPointer>(maxOf(1, containers.size) * 8)
        try {
            for ((index, id) in containers.withIndex()) array.write(index, id)
            return nativeViewRestack(WordFactory.pointer(display), window, array, containers.size)
        } finally {
            UnmanagedMemory.free(array)
        }
    }

    override fun focusOwner(display: Long, window: Long, slotWindows: LongArray): X11FocusOwner {
        // The slot windows, then the found window and the focus window.
        val array = UnmanagedMemory.calloc<CLongPointer>((slotWindows.size + 2) * 8)
        try {
            for ((index, id) in slotWindows.withIndex()) array.write(index, id)
            val answer = nativeViewFocusOwner(
                WordFactory.pointer(display), window, array, slotWindows.size,
                array.addressOf(slotWindows.size), array.addressOf(slotWindows.size + 1),
            )
            return X11FocusOwner(answer, array.read(slotWindows.size), array.read(slotWindows.size + 1))
        } finally {
            UnmanagedMemory.free(array)
        }
    }
}

/**
 * What [X11Window] asks of its native views' backend beyond common's: applying what was asked
 * for after a present and at the end of a pump turn, and where the server says the focus is.
 */
@InternalWindowApi
internal interface X11ViewsBackend : NativeViewSlotsBackend {
    fun apply()

    /** Where the focus is, or null while the window is not open. */
    fun readFocus(): FocusAnswer?
}

/**
 * The X11 side of [X11Window]'s native views, under common's
 * [org.thisisthepy.compose.window.NativeViewSlots] (docs/linux-native-views.md and
 * docs/graalvm-linux-native-views.md). The Kotlin/Native window's `LinuxNativeViewsBackend`
 * over the same C, step for step: what was asked for is kept here, and given to the X windows by
 * [apply], which the window calls after a frame is presented and at the end of a pump turn, so a
 * view never moves ahead of the scene drawn around it.
 *
 * Each caller's window is put in a container window of ours, a child of the top level, shaped
 * around the holes. Every request runs in linux-shared's error trap: a call that answers
 * [X11NativeViewCalls.GONE] marks the slot gone, and a gone slot does nothing more until it is
 * detached.
 *
 * [display] and [window] answer 0 while the window is not open.
 */
@InternalWindowApi
internal class X11NativeViewsBackend(
    private val calls: X11NativeViewCalls,
    private val display: () -> Long,
    private val window: () -> Long,
    private val focusMayHaveMoved: () -> Unit,
) : X11ViewsBackend {
    private class Slot(val id: Int, val child: Long, val container: Long, val childMask: Long) {
        // What was asked for, and what the X windows were last given.
        var region: NativeViewRegion? = null
        var visible = false
        var applied: NativeViewRegion? = null
        var childRect: PixelRect? = null
        var shape: List<PixelRect>? = null
        var mapped = false

        /** The caller's window was destroyed under the slot. */
        var gone = false
    }

    private val slots = LinkedHashMap<Int, Slot>()
    private var changed = false
    private var order: List<Int>? = null

    // A slot asked to take the focus before its container was mapped: the server refuses focus
    // to a window that is not viewable, so it is given once [apply] has mapped it.
    private var focusWaiting: Int? = null

    // The display whose SHAPE was asked about, and whether it has the input shape.
    private var shapeDisplay = 0L
    private var inputShape = false
    private var shapeRefusalWritten = false

    override val parentHandle: Long get() = window()

    override fun attach(id: Int, handle: Long): Boolean {
        val display = display()
        val top = window()
        if (display == 0L || top == 0L) return false
        if (slots.values.any { it.child == handle }) return false
        if (!hasInputShape(display)) return false
        val made = calls.attach(display, top, handle) ?: return false
        slots[id] = Slot(id, handle, made.container, made.childMask)
        return true
    }

    // Asked once per display. Without SHAPE 1.1 no view is attached, and the first refusal says
    // why on standard error, once.
    private fun hasInputShape(display: Long): Boolean {
        if (shapeDisplay != display) {
            shapeDisplay = display
            val version = calls.shapeVersion(display)
            inputShape = version != null && calls.hasInputShape(version.first, version.second)
            if (!inputShape && !shapeRefusalWritten) {
                shapeRefusalWritten = true
                val named = version?.let { (major, minor) -> "SHAPE $major.$minor" } ?: "no SHAPE"
                System.err.println("compose window: this X server has $named; native views need SHAPE 1.1 or later, so none is attached")
            }
        }
        return inputShape
    }

    override fun place(id: Int, region: NativeViewRegion) {
        val slot = slots[id] ?: return
        slot.region = region
        changed = true
    }

    override fun setVisible(id: Int, visible: Boolean) {
        val slot = slots[id] ?: return
        slot.visible = visible
        if (!visible && focusWaiting == id) focusWaiting = null
        changed = true
    }

    override fun focus(id: Int) {
        val slot = slots[id] ?: return
        if (slot.gone) return
        if (!slot.mapped || !slot.shows()) {
            focusWaiting = id
            return
        }
        focusWaiting = null
        val display = display()
        if (display == 0L) return
        slot.answer(calls.focus(display, window(), slot.child))
    }

    override fun focusScene() {
        focusWaiting = null
        val display = display()
        val top = window()
        if (display == 0L || top == 0L) return
        calls.focusScene(display, top)
    }

    override fun detach(id: Int) {
        val slot = slots.remove(id) ?: return
        if (focusWaiting == id) focusWaiting = null
        val display = display()
        if (display == 0L) return
        calls.detach(display, window(), slot.child, slot.container, slot.childMask, slot.gone)
        focusMayHaveMoved()
    }

    override fun restack(order: List<Int>) {
        this.order = order
    }

    /**
     * Gives the X windows what was asked for since the last time: each slot's place, shape
     * and whether it shows, then the stacking order, then a focus that was waiting for its slot
     * to be mapped.
     */
    override fun apply() {
        if (!changed && order == null && focusWaiting == null) return
        val display = display()
        if (display == 0L) return
        val top = window()
        val stack = order
        changed = false
        order = null
        for (slot in slots.values) if (!slot.gone) applySlot(display, top, slot)
        if (stack != null) {
            // Only the order among the containers matters: every child of the top level is
            // above the scene, which is drawn into the top level itself.
            val shown = stack.mapNotNull { slots[it] }.filter { it.mapped }.map { it.container }
            if (shown.size > 1) calls.restack(display, top, shown.toLongArray())
        }
        // Asked once: a slot that still does not show is given nothing, as a hidden one is.
        val waiting = focusWaiting?.let { slots[it] }
        focusWaiting = null
        if (waiting != null && waiting.mapped && !waiting.gone) {
            waiting.answer(calls.focus(display, top, waiting.child))
        }
    }

    private fun Slot.shows(): Boolean = visible && region?.bounds?.isEmpty == false

    private fun applySlot(display: Long, top: Long, slot: Slot) {
        val region = slot.region
        val bounds = region?.bounds
        // An empty region only hides the slot: a window of no size is an X error.
        if (region != null && bounds != null && !bounds.isEmpty && region != slot.applied) {
            var flags = 0
            if (bounds != slot.applied?.bounds) flags = flags or X11NativeViewCalls.MOVE_CONTAINER
            val frame = region.frame
            val childRect = PixelRect(frame.x - bounds.x, frame.y - bounds.y, frame.width, frame.height)
            if (childRect != slot.childRect) flags = flags or X11NativeViewCalls.MOVE_CHILD
            val shape = if (region.holes.any { it.rect.intersects(bounds) }) region.visibleRects() else null
            if (shape != slot.shape) flags = flags or X11NativeViewCalls.SET_SHAPE
            if (flags != 0) {
                // The shape as words, four to a rectangle; null clears it.
                val words = shape?.flatMap { listOf(it.x, it.y, it.width, it.height) }?.toIntArray()
                val answer = calls.place(display, top, slot.child, slot.container, flags, bounds, childRect, words)
                slot.childRect = childRect
                slot.shape = shape
                slot.answer(answer)
            }
            slot.applied = region
        }
        val shows = slot.shows()
        if (shows != slot.mapped) {
            slot.answer(calls.setVisible(display, top, slot.child, slot.container, shows))
            slot.mapped = shows
        }
    }

    /** Marks the slot gone when the shared C says a BadWindow named its windows. */
    private fun Slot.answer(result: Int) {
        if (result != X11NativeViewCalls.GONE || gone) return
        gone = true
        focusMayHaveMoved()
    }

    /**
     * Where the server says the keyboard focus is (`dxc_native_view_focus_owner`).
     *
     * A container holds the focus only when the caller's window that had it was destroyed and
     * the focus reverted to its parent. It is then moved to the top level, and the answer is
     * the scene.
     */
    override fun readFocus(): FocusAnswer? {
        val display = display()
        val top = window()
        if (display == 0L || top == 0L) return null
        val windows = slots.values.flatMap { listOf(it.child, it.container) }.toLongArray()
        val owner = calls.focusOwner(display, top, windows)
        return when (owner.answer) {
            X11NativeViewCalls.FOCUS_SCENE -> FocusAnswer.Scene
            X11NativeViewCalls.FOCUS_WINDOW -> {
                slots.values.firstOrNull { it.child == owner.found }?.let { return FocusAnswer.Slot(it.id) }
                if (owner.found == owner.focused) calls.focusScene(display, top)
                FocusAnswer.Scene
            }
            else -> FocusAnswer.Outside
        }
    }
}

/** Makes linux-shared's X error handler the process's first, when the window's connection opens. */
internal fun installX11ErrorTrap() = SharedX11NativeViewCalls.installErrorTrap()
