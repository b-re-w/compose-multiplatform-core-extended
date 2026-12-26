@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, org.thisisthepy.compose.window.InternalWindowApi::class)

package org.thisisthepy.compose.window.linux

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.MemScope
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.set
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import org.thisisthepy.compose.window.FocusAnswer
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.NativeViewSlotsBackend
import org.thisisthepy.compose.window.PixelRect
import org.thisisthepy.compose.window.visibleRects
import platform.posix.fputs
import platform.posix.stderr
import x11.*

/**
 * The X11 side of [X11Window]'s native views, under common's
 * [org.thisisthepy.compose.window.NativeViewSlots] (docs/linux-native-views.md).
 *
 * Each caller's window is put in a container window of ours, a child of the top level. The
 * container is the visible part of the slot: X clips a child to its parent, so the view keeps
 * its whole frame and is cut without being resized, and the holes are the container's shape,
 * for drawing and for the pointer alike. The caller's own window is never shaped, because its
 * client may set a shape of its own at any time.
 *
 * The X requests are linux-shared's `x11_native_views.c`, which the GraalVM X11 window calls too.
 * Each runs in that file's error trap, because the caller may destroy its window at any time:
 * a call that answers `DXC_NATIVE_VIEW_GONE` marks the slot gone, and a gone slot does nothing
 * more until it is detached. What is kept here is what was asked for and what was last given.
 *
 * Placement, showing and stacking wait for [apply], which the window calls after a frame is
 * presented and at the end of a pump turn, so a view never moves ahead of the scene drawn
 * around it.
 */
internal class LinuxNativeViewsBackend(private val owner: X11Window) : NativeViewSlotsBackend {
    private class Slot(val id: Int, val child: Window, val container: Window, val childMask: Long) {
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

    private val connection: X11Connection? get() = owner.sharedConnection
    private val display: CPointer<Display>? get() = connection?.display

    override val parentHandle: Long get() = owner.openWindowId.toLong()

    /** Whether [id] is the container of a slot, which is where the pointer is when it is in the slot. */
    fun isContainer(id: Window): Boolean = id != 0uL && slots.values.any { it.container == id }

    override fun attach(id: Int, handle: Long): Boolean {
        val connection = connection ?: return false
        val top = owner.openWindowId
        if (top == 0uL) return false
        val child = handle.toULong()
        if (slots.values.any { it.child == child }) return false
        if (!connection.hasInputShape) {
            if (!connection.shapeRefusalWritten) {
                connection.shapeRefusalWritten = true
                val version = connection.shapeVersion?.let { (major, minor) -> "SHAPE $major.$minor" } ?: "no SHAPE"
                fputs("compose window: this X server has $version; native views need SHAPE 1.1 or later, so none is attached\n", stderr)
            }
            return false
        }
        val made = memScoped {
            val container = alloc<ULongVar>()
            val mask = alloc<LongVar>()
            if (dxc_native_view_attach(connection.display, top, child, container.ptr, mask.ptr) != DXC_NATIVE_VIEW_OK) {
                null
            } else {
                Slot(id, child, container.value, mask.value)
            }
        } ?: return false
        slots[id] = made
        connection.registerSlotWindow(child, owner)
        connection.registerSlotWindow(made.container, owner)
        return true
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
        val display = display ?: return
        slot.answer(dxc_native_view_focus(display, owner.openWindowId, slot.child))
    }

    override fun focusScene() {
        focusWaiting = null
        val top = owner.openWindowId
        if (top == 0uL) return
        val display = display ?: return
        dxc_native_view_focus_scene(display, top)
    }

    override fun detach(id: Int) {
        val slot = slots.remove(id) ?: return
        if (focusWaiting == id) focusWaiting = null
        val connection = connection ?: return
        dxc_native_view_detach(connection.display, owner.openWindowId, slot.child, slot.container, slot.childMask, if (slot.gone) 1 else 0)
        connection.unregisterSlotWindow(slot.child)
        connection.unregisterSlotWindow(slot.container)
        owner.focusMayHaveMoved()
    }

    override fun restack(order: List<Int>) {
        this.order = order
    }

    /**
     * Gives the X windows what was asked for since the last time: each slot's place, shape
     * and whether it shows, then the stacking order, then a focus that was waiting for its slot
     * to be mapped. Called after a frame is presented and at the end of a pump turn.
     */
    fun apply() {
        if (!changed && order == null && focusWaiting == null) return
        val display = display ?: return
        val top = owner.openWindowId
        val stack = order
        changed = false
        order = null
        for (slot in slots.values) if (!slot.gone) applySlot(display, top, slot)
        if (stack != null) {
            // Only the order among the containers matters: every child of the top level is
            // above the scene, which is drawn into the top level itself.
            val shown = stack.mapNotNull { slots[it] }.filter { it.mapped }.map { it.container }
            if (shown.size > 1) {
                memScoped { dxc_native_view_restack(display, top, windowArray(shown), shown.size) }
            }
        }
        // Asked once: a slot that still does not show is given nothing, as a hidden one is.
        val waiting = focusWaiting?.let { slots[it] }
        focusWaiting = null
        if (waiting != null && waiting.mapped && !waiting.gone) {
            waiting.answer(dxc_native_view_focus(display, top, waiting.child))
        }
    }

    private fun Slot.shows(): Boolean = visible && region?.bounds?.isEmpty == false

    private fun applySlot(display: CPointer<Display>, top: Window, slot: Slot) {
        val region = slot.region
        val bounds = region?.bounds
        // An empty region only hides the slot: a window of no size is an X error.
        if (region != null && bounds != null && !bounds.isEmpty && region != slot.applied) {
            var flags = 0
            if (bounds != slot.applied?.bounds) flags = flags or DXC_NATIVE_VIEW_MOVE_CONTAINER
            val frame = region.frame
            val childRect = PixelRect(frame.x - bounds.x, frame.y - bounds.y, frame.width, frame.height)
            if (childRect != slot.childRect) flags = flags or DXC_NATIVE_VIEW_MOVE_CHILD
            val shape = if (region.holes.any { it.rect.intersects(bounds) }) region.visibleRects() else null
            if (shape != slot.shape) flags = flags or DXC_NATIVE_VIEW_SET_SHAPE
            if (flags != 0) {
                // The shape as words, four to a rectangle; null clears it. An empty shape (holes
                // over the whole slot) must still be a pointer, never null, or the C clears the
                // shape and the whole slot shows: so the buffer always has room for one rectangle.
                val words = shape?.flatMap { listOf(it.x, it.y, it.width, it.height) }?.toIntArray()
                val answer = memScoped {
                    val buffer = words?.let { w ->
                        allocArray<IntVar>(maxOf(w.size, 4)).also { b -> w.forEachIndexed { i, v -> b[i] = v } }
                    }
                    dxc_native_view_place(
                        display, top, slot.child, slot.container, flags,
                        bounds.x, bounds.y, bounds.width, bounds.height,
                        childRect.x, childRect.y, childRect.width, childRect.height,
                        buffer, shape?.size ?: 0,
                    )
                }
                slot.childRect = childRect
                slot.shape = shape
                slot.answer(answer)
            }
            slot.applied = region
        }
        val shows = slot.shows()
        if (shows != slot.mapped) {
            slot.answer(dxc_native_view_set_visible(display, top, slot.child, slot.container, if (shows) 1 else 0))
            slot.mapped = shows
        }
    }

    // A C array of X ids, for the shared C. Never of size 0, which allocArray does not promise to give.
    private fun MemScope.windowArray(ids: List<Window>): CPointer<ULongVar> {
        val array = allocArray<ULongVar>(maxOf(1, ids.size))
        for ((index, id) in ids.withIndex()) array[index] = id
        return array
    }

    /** Marks the slot gone when the shared C says a BadWindow named its windows. */
    private fun Slot.answer(result: Int) {
        if (result != DXC_NATIVE_VIEW_GONE || gone) return
        gone = true
        owner.focusMayHaveMoved()
    }

    /**
     * An event on a slot's window, which the connection routed here: the caller's window gone,
     * or the focus moving into or out of it.
     */
    fun handle(event: XEvent) {
        when (event.type) {
            DestroyNotify -> {
                val slot = slots.values.firstOrNull { it.child == event.xdestroywindow.window } ?: return
                slot.gone = true
                owner.focusMayHaveMoved()
            }
            FocusIn, FocusOut -> if (isFocusTrigger(event.xfocus)) owner.focusMayHaveMoved()
        }
    }

    /**
     * Where the server says the keyboard focus is (`dxc_native_view_focus_owner`, which walks up
     * from the focus window only when it is not the top level or a slot's own window, as it is
     * when the caller's window has children of its own).
     *
     * A container holds the focus only when the caller's window that had it was destroyed and
     * the focus reverted to its parent. It is then moved to the top level, and the answer is
     * the scene.
     */
    fun readFocus(): FocusAnswer? {
        val display = display ?: return null
        val top = owner.openWindowId
        if (top == 0uL) return null
        val windows = slots.values.flatMap { listOf(it.child, it.container) }
        val (answer, found, focused) = memScoped {
            val found = alloc<ULongVar>()
            val focused = alloc<ULongVar>()
            val answer = dxc_native_view_focus_owner(
                display, top, windowArray(windows), windows.size, found.ptr, focused.ptr,
            )
            Triple(answer, found.value, focused.value)
        }
        return when (answer) {
            DXC_NATIVE_VIEW_FOCUS_SCENE -> FocusAnswer.Scene
            DXC_NATIVE_VIEW_FOCUS_WINDOW -> {
                slots.values.firstOrNull { it.child == found }?.let { return FocusAnswer.Slot(it.id) }
                if (found == focused) dxc_native_view_focus_scene(display, top)
                FocusAnswer.Scene
            }
            else -> FocusAnswer.Outside
        }
    }

    companion object {
        /**
         * Whether a focus event says the focus may have moved. Grabs move it only for their
         * length, and the pointer details are about where keys go while no window has the
         * focus, which is never this window's.
         */
        fun isFocusTrigger(event: XFocusChangeEvent): Boolean =
            event.mode != NotifyGrab && event.mode != NotifyUngrab &&
                event.detail != NotifyPointer && event.detail != NotifyPointerRoot && event.detail != NotifyDetailNone
    }
}
