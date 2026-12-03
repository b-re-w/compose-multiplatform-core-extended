@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, org.thisisthepy.compose.window.InternalWindowApi::class)

package org.thisisthepy.compose.window.linux

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.set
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
 * Placement, showing and stacking wait for [apply], which the window calls after a frame is
 * presented and at the end of a pump turn, so a view never moves ahead of the scene drawn
 * around it. Every request on a caller's window runs in an [X11ErrorTrap], because the caller
 * may destroy it at any time; a slot whose window is gone does nothing more until it is detached.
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
        val display = connection.display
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
        var mask = 0L
        var container = 0uL
        val errors = X11ErrorTrap.trap(display) {
            val known = memScoped {
                val attributes = alloc<XWindowAttributes>()
                val found = XGetWindowAttributes(display, child, attributes.ptr) != 0
                mask = attributes.your_event_mask
                found
            }
            if (!known) return@trap
            container = memScoped {
                val settings = alloc<XSetWindowAttributes>()
                // No background, so the server paints nothing of its own where the view has not drawn.
                settings.background_pixmap = 0uL
                settings.event_mask = SubstructureNotifyMask
                XCreateWindow(
                    display, top, 0, 0, 1u, 1u, 0u,
                    COPY_FROM_PARENT, InputOutput.convert(), null,
                    (CWBackPixmap or CWEventMask).convert(), settings.ptr,
                )
            }
            // The focus is read from the server, and this is how a move into the view is heard.
            XSelectInput(display, child, mask or FocusChangeMask)
            XUnmapWindow(display, child)
            XReparentWindow(display, child, container, 0, 0)
            // Shown when the container is.
            XMapWindow(display, child)
        }
        if (container == 0uL || errors.isNotEmpty()) {
            if (container != 0uL) X11ErrorTrap.trap(display) { XDestroyWindow(display, container) }
            return false
        }
        slots[id] = Slot(id, child, container, mask)
        connection.registerSlotWindow(child, owner)
        connection.registerSlotWindow(container, owner)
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
        guarded { display -> XSetInputFocus(display, slot.child, RevertToParent, CurrentTime.convert()) }
    }

    override fun focusScene() {
        focusWaiting = null
        val top = owner.openWindowId
        if (top == 0uL) return
        guarded { display -> XSetInputFocus(display, top, RevertToParent, CurrentTime.convert()) }
    }

    override fun detach(id: Int) {
        val slot = slots.remove(id) ?: return
        if (focusWaiting == id) focusWaiting = null
        val connection = connection ?: return
        guarded { display ->
            if (!slot.gone) {
                XUnmapWindow(display, slot.child)
                XSelectInput(display, slot.child, slot.childMask)
                // Back to the root, unmapped: the caller still owns its window and destroys it.
                XReparentWindow(display, slot.child, connection.root, 0, 0)
            }
            XDestroyWindow(display, slot.container)
        }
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
        val stack = order
        changed = false
        order = null
        guarded { display ->
            for (slot in slots.values) if (!slot.gone) applySlot(display, slot)
            if (stack != null) {
                // Only the order among the containers matters: every child of the top level is
                // above the scene, which is drawn into the top level itself.
                val shown = stack.mapNotNull { slots[it] }.filter { it.mapped }.map { it.container }
                if (shown.size > 1) {
                    memScoped {
                        val windows = allocArray<ULongVar>(shown.size)
                        for ((index, container) in shown.withIndex()) windows[index] = container
                        XRestackWindows(display, windows, shown.size)
                    }
                }
            }
            // Asked once: a slot that still does not show is given nothing, as a hidden one is.
            val waiting = focusWaiting?.let { slots[it] }
            focusWaiting = null
            if (waiting != null && waiting.mapped && !waiting.gone) {
                XSetInputFocus(display, waiting.child, RevertToParent, CurrentTime.convert())
            }
        }
    }

    private fun Slot.shows(): Boolean = visible && region?.bounds?.isEmpty == false

    private fun applySlot(display: CPointer<Display>, slot: Slot) {
        val region = slot.region
        val bounds = region?.bounds
        // An empty region only hides the slot: a window of no size is an X error.
        if (region != null && bounds != null && !bounds.isEmpty && region != slot.applied) {
            if (bounds != slot.applied?.bounds) {
                XMoveResizeWindow(display, slot.container, bounds.x, bounds.y, bounds.width.convert(), bounds.height.convert())
            }
            val frame = region.frame
            val childRect = PixelRect(frame.x - bounds.x, frame.y - bounds.y, frame.width, frame.height)
            if (childRect != slot.childRect) {
                XMoveResizeWindow(display, slot.child, childRect.x, childRect.y, childRect.width.convert(), childRect.height.convert())
                slot.childRect = childRect
            }
            val shape = if (region.holes.any { it.rect.intersects(bounds) }) region.visibleRects() else null
            if (shape != slot.shape) {
                setShape(display, slot.container, shape)
                slot.shape = shape
            }
            slot.applied = region
        }
        val shows = slot.shows()
        if (shows != slot.mapped) {
            if (shows) XMapWindow(display, slot.container) else XUnmapWindow(display, slot.container)
            slot.mapped = shows
        }
    }

    /**
     * Shapes [container] to [rects], for what it shows and for where it takes the pointer, or
     * gives it back its whole rectangle when null. One request per kind sets the whole shape,
     * so no shape in between is ever shown.
     */
    private fun setShape(display: CPointer<Display>, container: Window, rects: List<PixelRect>?) {
        for (kind in intArrayOf(ShapeBounding, ShapeInput)) {
            if (rects == null) {
                XShapeCombineMask(display, container, kind, 0, 0, 0uL, ShapeSet)
                continue
            }
            memScoped {
                val list = allocArray<XRectangle>(maxOf(1, rects.size))
                for ((index, rect) in rects.withIndex()) {
                    list[index].x = rect.x.toShort()
                    list[index].y = rect.y.toShort()
                    list[index].width = rect.width.toUShort()
                    list[index].height = rect.height.toUShort()
                }
                XShapeCombineRectangles(display, container, kind, 0, 0, list, rects.size, ShapeSet, Unsorted)
            }
        }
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
     * Where the server says the keyboard focus is. Found by walking up from the focus window
     * only when it is not the top level or a slot's own window, as it is when the caller's
     * window has children of its own.
     *
     * A container holds the focus only when the caller's window that had it was destroyed and
     * the focus reverted to its parent. It is then moved to the top level, and the answer is
     * the scene.
     */
    fun readFocus(): FocusAnswer? {
        val display = display ?: return null
        val top = owner.openWindowId
        if (top == 0uL) return null
        val focused = memScoped {
            val window = alloc<ULongVar>()
            val revert = alloc<IntVar>()
            XGetInputFocus(display, window.ptr, revert.ptr)
            window.value
        }
        // None, or PointerRoot: the keyboard follows the pointer, and no window was given it.
        if (focused == 0uL || focused == POINTER_ROOT) return FocusAnswer.Outside
        var at = focused
        while (true) {
            if (at == top) return FocusAnswer.Scene
            slots.values.firstOrNull { it.child == at }?.let { return FocusAnswer.Slot(it.id) }
            if (isContainer(at)) {
                if (at == focused) guarded { XSetInputFocus(it, top, RevertToParent, CurrentTime.convert()) }
                return FocusAnswer.Scene
            }
            at = parentOf(display, at) ?: return FocusAnswer.Outside
        }
    }

    /** The parent of [id], or null at the root or for a window that is gone. */
    private fun parentOf(display: CPointer<Display>, id: Window): Window? {
        var parent: Window? = null
        guarded {
            memScoped {
                val root = alloc<ULongVar>()
                val up = alloc<ULongVar>()
                val children = alloc<CPointerVar<ULongVar>>()
                val count = alloc<UIntVar>()
                if (XQueryTree(display, id, root.ptr, up.ptr, children.ptr, count.ptr) != 0) {
                    children.value?.let { XFree(it) }
                    if (up.value != 0uL && id != root.value) parent = up.value
                }
            }
        }
        return parent
    }

    /**
     * Runs requests that may name a destroyed window. A `BadWindow` on a slot's window marks
     * the slot gone. Every error is heard here, since each request in [body] is one of ours:
     * a `BadMatch` (a focus asked for a window its client has just unmapped) changes nothing.
     */
    private fun guarded(body: (CPointer<Display>) -> Unit) {
        val display = display ?: return
        for (error in X11ErrorTrap.trap(display) { body(display) }) {
            if (error.code != BadWindow) continue
            val slot = slots.values.firstOrNull { it.child == error.resource || it.container == error.resource } ?: continue
            if (!slot.gone) {
                slot.gone = true
                owner.focusMayHaveMoved()
            }
        }
    }

    companion object {
        /** `PointerRoot`, which the header gives as a cast. */
        private const val POINTER_ROOT = 1uL

        /** `CopyFromParent`, for a container of the top level's depth. */
        private const val COPY_FROM_PARENT = 0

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
