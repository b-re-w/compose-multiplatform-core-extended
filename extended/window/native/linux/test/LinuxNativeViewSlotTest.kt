@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, org.thisisthepy.compose.window.InternalWindowApi::class)

package org.thisisthepy.compose.window.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import org.thisisthepy.compose.window.*
import platform.posix.F_SETFL
import platform.posix.O_NONBLOCK
import platform.posix.dup
import platform.posix.dup2
import platform.posix.fcntl
import platform.posix.fflush
import platform.posix.pipe
import platform.posix.read
import platform.posix.stderr
import x11.*

/**
 * Native views in an X11 window (#361), against a real server: the caller's window is put in
 * a container of ours that clips it and is shaped around the holes, placement waits for the
 * frame, focus is what the server says, and the pointer crossing into a slot leaves the scene.
 *
 * Each test needs a display; CI runs them under Xvfb. The caller's view is an
 * `XCreateSimpleWindow` on the window's own connection, as a caller in the same process
 * would make it. X is asynchronous, so a test pumps until what it waits for holds, for at
 * most two seconds, and then asserts.
 *
 * The spec is docs/linux-native-views.md, "Tests (written first)".
 */
class LinuxNativeViewSlotTest {

    private class Recorder : WindowListener {
        val events = mutableListOf<WindowEvent>()
        val focus = mutableListOf<Boolean>()

        override fun onEvent(event: WindowEvent) {
            events += event
        }

        override fun onFocusChanged(focused: Boolean) {
            focus += focused
        }

        /** The native view focus events heard, as kind and slot, since the time each carries does not matter. */
        fun viewFocus(): List<Pair<Int, Int>> = events
            .filter { it.kind == WindowEvent.NATIVE_VIEW_FOCUS_IN || it.kind == WindowEvent.NATIVE_VIEW_FOCUS_OUT }
            .map { it.kind to it.nativeViewId }
    }

    private class Fixture(val window: X11Window, val heard: Recorder) {
        val views: NativeViews get() = window.nativeViews
        val display: CPointer<Display> get() = window.sharedConnection!!.display
        val top: ULong get() = window.windowId

        /** A window of the caller's, made at the root as a caller makes it before attaching it. */
        fun child(width: Int = 100, height: Int = 80): ULong {
            val made = XCreateSimpleWindow(display, XDefaultRootWindow(display), 0, 0, width.convert(), height.convert(), 0u, 0uL, 0uL)
            XFlush(display)
            return made
        }
    }

    private fun pumpUntil(window: X11Window, millis: Long = 2_000, done: () -> Boolean): Boolean {
        val started = TimeSource.Monotonic.markNow()
        while (started.elapsedNow().inWholeMilliseconds < millis) {
            window.pump(10)
            if (done()) return true
        }
        return done()
    }

    /** Pumps for [millis] whatever happens, for a test that checks that something did not. */
    private fun pumpFor(window: X11Window, millis: Long) {
        pumpUntil(window, millis) { false }
    }

    private fun withWindow(body: (Fixture) -> Unit) {
        val heard = Recorder()
        val window = X11Window()
        // No display: nothing to test here, as in LinuxNativeViewsTest.
        if (!window.open(WindowConfig(title = "NativeViewSlots", width = 400, height = 300, x = 20, y = 20), heard)) return
        try {
            // Mapping, exposure and the first configure, so what follows starts from an idle window.
            repeat(30) { window.pump(10) }
            body(Fixture(window, heard))
        } finally {
            window.close()
        }
    }

    /** Asks for the keyboard and waits until the server has given it. */
    private fun Fixture.makeKey() {
        window.focus()
        assertTrue(pumpUntil(window) { window.isKey }, "the window did not become key")
    }

    private fun Fixture.parentOf(id: ULong): ULong = memScoped {
        val root = alloc<ULongVar>()
        val parent = alloc<ULongVar>()
        val children = alloc<CPointerVar<ULongVar>>()
        val count = alloc<UIntVar>()
        assertNotEquals(0, XQueryTree(display, id, root.ptr, parent.ptr, children.ptr, count.ptr))
        children.value?.let { XFree(it) }
        parent.value
    }

    /** The children of [id], bottom first, as the server stacks them. */
    private fun Fixture.childrenOf(id: ULong): List<ULong> = memScoped {
        val root = alloc<ULongVar>()
        val parent = alloc<ULongVar>()
        val children = alloc<CPointerVar<ULongVar>>()
        val count = alloc<UIntVar>()
        assertNotEquals(0, XQueryTree(display, id, root.ptr, parent.ptr, children.ptr, count.ptr))
        val list = children.value
        val result = List(count.value.toInt()) { list!![it] }
        list?.let { XFree(it) }
        result
    }

    /** Where [id] is in its parent and how big it is. */
    private fun Fixture.geometry(id: ULong): PixelRect = memScoped {
        val root = alloc<ULongVar>()
        val x = alloc<IntVar>()
        val y = alloc<IntVar>()
        val width = alloc<UIntVar>()
        val height = alloc<UIntVar>()
        val border = alloc<UIntVar>()
        val depth = alloc<UIntVar>()
        assertNotEquals(0, XGetGeometry(display, id, root.ptr, x.ptr, y.ptr, width.ptr, height.ptr, border.ptr, depth.ptr))
        PixelRect(x.value, y.value, width.value.toInt(), height.value.toInt())
    }

    private fun Fixture.mapState(id: ULong): Int = memScoped {
        val attributes = alloc<XWindowAttributes>()
        assertNotEquals(0, XGetWindowAttributes(display, id, attributes.ptr))
        attributes.map_state
    }

    /** The pixels a list of rectangles covers in a [width] by [height] area, as their indices. */
    private fun covered(rects: List<PixelRect>, width: Int, height: Int): Set<Int> {
        val pixels = HashSet<Int>()
        for (rect in rects) {
            for (y in maxOf(0, rect.y) until minOf(height, rect.bottom)) {
                for (x in maxOf(0, rect.x) until minOf(width, rect.right)) pixels += y * width + x
            }
        }
        return pixels
    }

    private fun Fixture.shape(id: ULong, kind: Int): List<PixelRect> = memScoped {
        val count = alloc<IntVar>()
        val ordering = alloc<IntVar>()
        val rects = XShapeGetRectangles(display, id, kind, count.ptr, ordering.ptr)
        val result = List(count.value) { i ->
            val r = rects!![i]
            PixelRect(r.x.toInt(), r.y.toInt(), r.width.toInt(), r.height.toInt())
        }
        rects?.let { XFree(it) }
        result
    }

    /** Moves the pointer to [x], [y] of the top level, as a user would. The server sends the crossings. */
    private fun Fixture.warp(x: Int, y: Int) {
        XWarpPointer(display, 0uL, top, 0, 0, 0u, 0u, x, y)
        XFlush(display)
    }

    /**
     * What [body] writes to standard error. The descriptor itself is swapped for a pipe, so a
     * line written with fputs or with Kotlin's own printing is caught alike.
     */
    private fun standardError(body: () -> Unit): String {
        fflush(stderr)
        val ends = IntArray(2) { -1 }
        assertEquals(0, ends.usePinned { pipe(it.addressOf(0)) })
        fcntl(ends[0], F_SETFL, O_NONBLOCK)
        val saved = dup(2)
        dup2(ends[1], 2)
        platform.posix.close(ends[1])
        try {
            body()
        } finally {
            fflush(stderr)
            dup2(saved, 2)
            platform.posix.close(saved)
        }
        val text = StringBuilder()
        val buffer = ByteArray(4096)
        while (true) {
            val got = buffer.usePinned { read(ends[0], it.addressOf(0), buffer.size.convert()) }
            if (got <= 0) break
            text.append(buffer.decodeToString(0, got.toInt()))
        }
        platform.posix.close(ends[0])
        return text.toString()
    }

    @Test
    fun the_child_keeps_its_size_when_the_clip_cuts_it_and_when_it_scrolls() = withWindow { f ->
        val child = f.child()
        try {
            assertTrue(f.views.attach(1, child.toLong()))
            f.views.setFrameAndVisibleRegion(1, 10, 20, 200, 120, PixelRect(10, 20, 200, 60), emptyList())
            f.views.setVisible(1, true)
            val container = f.parentOf(child)
            assertNotEquals(f.top, container, "the child is in a container, not straight in the top level")
            assertEquals(f.top, f.parentOf(container), "and the container is in the top level")
            pumpUntil(f.window) { f.geometry(container) == PixelRect(10, 20, 200, 60) }
            assertEquals(PixelRect(10, 20, 200, 60), f.geometry(container), "the container is the visible part")
            assertEquals(PixelRect(0, 0, 200, 120), f.geometry(child), "the child keeps its whole frame")

            // Scrolled up by 30: the clip stays, so the container stays, and the child moves inside it.
            f.views.setFrameAndVisibleRegion(1, 10, -10, 200, 120, PixelRect(10, 20, 200, 60), emptyList())
            pumpUntil(f.window) { f.geometry(child) == PixelRect(0, -30, 200, 120) }
            assertEquals(PixelRect(0, -30, 200, 120), f.geometry(child), "a scroll moves the child, not its size")
            assertEquals(PixelRect(10, 20, 200, 60), f.geometry(container))
            f.views.detach(1)
        } finally {
            XDestroyWindow(f.display, child)
            XFlush(f.display)
        }
    }

    @Test
    fun the_container_is_shaped_around_the_holes_for_drawing_and_for_the_pointer() = withWindow { f ->
        val child = f.child()
        try {
            assertTrue(f.views.attach(1, child.toLong()))
            val holes = listOf(PixelRoundRect(50, 40, 40, 30))
            f.views.setFrameAndVisibleRegion(1, 10, 20, 200, 120, null, holes)
            f.views.setVisible(1, true)
            val container = f.parentOf(child)
            val region = NativeViewRegion(PixelRect(10, 20, 200, 120), null, holes)
            // The server keeps the shape as a region and answers with rectangles of its own
            // making, so the pixels they cover are compared, not the rectangles.
            val expected = covered(region.visibleRects(), 200, 120)
            fun bounding() = covered(f.shape(container, ShapeBounding), 200, 120)
            fun input() = covered(f.shape(container, ShapeInput), 200, 120)
            pumpUntil(f.window) { bounding() == expected && input() == expected }
            assertTrue(bounding() == expected, "ShapeBounding: ${f.shape(container, ShapeBounding)}, not ${region.visibleRects()}")
            assertTrue(input() == expected, "ShapeInput: ${f.shape(container, ShapeInput)}, not ${region.visibleRects()}")

            // With the hole gone the whole container shows and takes the pointer again.
            f.views.setVisibleRegion(1, null, emptyList())
            val whole = covered(listOf(PixelRect(0, 0, 200, 120)), 200, 120)
            pumpUntil(f.window) { bounding() == whole && input() == whole }
            assertEquals(listOf(PixelRect(0, 0, 200, 120)), f.shape(container, ShapeBounding), "no shape beyond the bounds")
            assertEquals(listOf(PixelRect(0, 0, 200, 120)), f.shape(container, ShapeInput), "no input shape beyond the bounds")
            f.views.detach(1)
        } finally {
            XDestroyWindow(f.display, child)
            XFlush(f.display)
        }
    }

    @Test
    fun holes_covering_the_whole_slot_leave_the_container_empty_for_drawing_and_for_the_pointer() = withWindow { f ->
        val child = f.child()
        try {
            assertTrue(f.views.attach(1, child.toLong()))
            f.views.setFrameAndVisibleRegion(1, 10, 20, 200, 120, null, listOf(PixelRoundRect(50, 40, 40, 30)))
            f.views.setVisible(1, true)
            val container = f.parentOf(child)
            fun bounding() = covered(f.shape(container, ShapeBounding), 200, 120)
            fun input() = covered(f.shape(container, ShapeInput), 200, 120)
            // A first, partial shape, so the empty one below is a change the server must see.
            pumpUntil(f.window) { bounding().isNotEmpty() && bounding().size < 200 * 120 }

            // A hole over the whole slot: the shape is empty, not cleared, so nothing shows.
            f.views.setVisibleRegion(1, null, listOf(PixelRoundRect(0, 0, 220, 160)))
            pumpUntil(f.window) { bounding().isEmpty() && input().isEmpty() }
            assertEquals(emptyList(), f.shape(container, ShapeBounding), "nothing drawn")
            assertEquals(emptyList(), f.shape(container, ShapeInput), "no pointer taken")
            f.views.detach(1)
        } finally {
            XDestroyWindow(f.display, child)
            XFlush(f.display)
        }
    }

    @Test
    fun a_place_asked_for_during_a_frame_waits_for_its_present() = withWindow { f ->
        val child = f.child()
        try {
            assertTrue(f.views.attach(1, child.toLong()))
            f.views.setFrame(1, 10, 20, 200, 120)
            f.views.setVisible(1, true)
            val container = f.parentOf(child)
            assertTrue(pumpUntil(f.window) { f.geometry(container) == PixelRect(10, 20, 200, 120) }, "first placed")

            val width = f.window.measure().width
            val height = f.window.measure().height
            f.window.draw(width, height) { }
            // Asked for while the frame is drawn, as a layout pass in it does. Nothing pumps
            // from here on, so only the present can let it through.
            f.views.setFrame(1, 30, 50, 200, 120)
            assertEquals(PixelRect(10, 20, 200, 120), f.geometry(container), "the container waits for the frame")
            f.window.present(width, height)
            assertEquals(PixelRect(30, 50, 200, 120), f.geometry(container), "and moves once it is presented")
            f.views.detach(1)
        } finally {
            XDestroyWindow(f.display, child)
            XFlush(f.display)
        }
    }

    @Test
    fun a_server_without_shape_1_1_takes_no_views_and_says_so_once() {
        val previous = X11Connection.shapeVersionQuery
        // A connection of its own, so the version is asked again rather than remembered.
        X11Connection.forgetShared()
        X11Connection.shapeVersionQuery = { _ -> 1 to 0 }
        try {
            var opened = false
            val written = standardError {
                withWindow { f ->
                    opened = true
                    val first = f.child()
                    val second = f.child()
                    try {
                        assertNotEquals(0L, f.views.parentHandle, "the views are still there")
                        assertFalse(f.views.attach(1, first.toLong()), "SHAPE 1.0 has no input shape, so no view")
                        assertFalse(f.views.attach(2, second.toLong()), "nor a second one")
                        assertEquals(XDefaultRootWindow(f.display), f.parentOf(first), "the refused view is left where it was")
                    } finally {
                        XDestroyWindow(f.display, first)
                        XDestroyWindow(f.display, second)
                        XFlush(f.display)
                    }
                }
            }
            // No display: nothing was tried, so there is no line to look for.
            if (!opened) return
            val lines = written.lines().filter { "SHAPE" in it }
            assertEquals(1, lines.size, "one line on standard error, however many refusals: $written")
            assertTrue("1.0" in lines.single() && "1.1" in lines.single(), "it names the version and the one needed: ${lines.single()}")
        } finally {
            X11Connection.shapeVersionQuery = previous
            X11Connection.forgetShared()
        }
    }

    @Test
    fun each_slot_is_above_the_slots_attached_before_it_after_a_re_place() = withWindow { f ->
        val first = f.child()
        val second = f.child()
        try {
            assertTrue(f.views.attach(1, first.toLong()))
            f.views.setFrame(1, 10, 20, 200, 120)
            f.views.setVisible(1, true)
            assertTrue(f.views.attach(2, second.toLong()))
            f.views.setFrame(2, 60, 60, 200, 120)
            f.views.setVisible(2, true)
            val one = f.parentOf(first)
            val two = f.parentOf(second)
            assertTrue(pumpUntil(f.window) { f.mapState(one) == IsViewable && f.mapState(two) == IsViewable }, "both shown")

            // Placing the first again must not lift it over the second.
            f.views.setFrame(1, 20, 30, 200, 120)
            pumpUntil(f.window) { f.geometry(one) == PixelRect(20, 30, 200, 120) }
            val stack = f.childrenOf(f.top)
            assertTrue(stack.indexOf(two) > stack.indexOf(one), "the container of 2 is above that of 1: $stack, 1 = $one, 2 = $two")
            f.views.detach(2)
            f.views.detach(1)
        } finally {
            XDestroyWindow(f.display, first)
            XDestroyWindow(f.display, second)
            XFlush(f.display)
        }
    }

    @Test
    fun focus_moving_to_an_inferior_does_not_unfocus_the_window() = withWindow { f ->
        f.makeKey()
        f.heard.focus.clear()
        f.heard.events.clear()
        memScoped {
            // What the server sends the top level when the focus moves into one of its children.
            val event = alloc<XEvent>()
            event.xfocus.type = FocusOut
            event.xfocus.window = f.top
            event.xfocus.mode = NotifyNormal
            event.xfocus.detail = NotifyInferior
            XSendEvent(f.display, f.top, 0, FocusChangeMask, event.ptr)
            // Then a motion, so that hearing it says the focus event before it was handled.
            val motion = alloc<XEvent>()
            motion.xmotion.type = MotionNotify
            motion.xmotion.window = f.top
            motion.xmotion.x = 5
            motion.xmotion.y = 5
            XSendEvent(f.display, f.top, 0, PointerMotionMask, motion.ptr)
        }
        XFlush(f.display)
        assertTrue(pumpUntil(f.window) { f.heard.events.any { it.kind == WindowEvent.POINTER_MOVE } }, "the marker motion")
        assertTrue(f.window.isKey, "focus inside the window keeps it key")
        assertTrue(f.window.isFocused)
        assertFalse(false in f.heard.focus, "no focus loss was heard: ${f.heard.focus}")
    }

    @Test
    fun focus_is_reported_as_the_server_moves_it() = withWindow { f ->
        val child = f.child()
        var destroyed = false
        try {
            assertTrue(f.views.attach(1, child.toLong()))
            f.views.setFrame(1, 10, 20, 200, 120)
            f.views.setVisible(1, true)
            val container = f.parentOf(child)
            f.makeKey()
            assertTrue(pumpUntil(f.window) { f.mapState(child) == IsViewable }, "the slot shows")
            f.heard.events.clear()
            f.heard.focus.clear()

            f.views.focus(1)
            assertEquals(emptyList<Pair<Int, Int>>(), f.heard.viewFocus(), "nothing is reported before the server has moved the focus")
            assertTrue(pumpUntil(f.window) { f.heard.viewFocus().isNotEmpty() }, "the focus in was heard")
            // Long enough for a second report to arrive if there were one.
            pumpFor(f.window, 200)
            assertEquals(listOf(WindowEvent.NATIVE_VIEW_FOCUS_IN to 1), f.heard.viewFocus(), "exactly one focus in")
            assertTrue(f.window.isKey, "the window is still key with the focus in a slot")
            assertFalse(false in f.heard.focus, "and was never told it lost it")

            f.heard.events.clear()
            f.views.focusScene()
            assertTrue(pumpUntil(f.window) { f.heard.viewFocus().isNotEmpty() }, "the focus out was heard")
            assertEquals(listOf(WindowEvent.NATIVE_VIEW_FOCUS_OUT to 1), f.heard.viewFocus())

            // A hidden slot cannot take the focus. The X request would fail with BadMatch; the
            // slot must not ask, and it must still work once shown again.
            f.views.setVisible(1, false)
            assertTrue(pumpUntil(f.window) { f.mapState(container) == IsUnmapped }, "the slot is hidden")
            f.heard.events.clear()
            f.views.focus(1)
            pumpFor(f.window, 200)
            assertEquals(emptyList<Pair<Int, Int>>(), f.heard.viewFocus(), "focus on a hidden slot does nothing")
            f.views.setVisible(1, true)
            assertTrue(pumpUntil(f.window) { f.mapState(child) == IsViewable }, "shown again")
            f.views.focus(1)
            assertTrue(
                pumpUntil(f.window) { f.heard.viewFocus() == listOf(WindowEvent.NATIVE_VIEW_FOCUS_IN to 1) },
                "the slot takes the focus again: ${f.heard.viewFocus()}",
            )

            // The caller destroys its view while it is attached and focused. Requests on it
            // fail now, and none of them may end the process.
            f.heard.events.clear()
            XDestroyWindow(f.display, child)
            destroyed = true
            XFlush(f.display)
            f.views.focus(1)
            f.views.setFrame(1, 30, 40, 200, 120)
            assertTrue(
                pumpUntil(f.window) { f.heard.viewFocus() == listOf(WindowEvent.NATIVE_VIEW_FOCUS_OUT to 1) },
                "the focus went back to the scene: ${f.heard.viewFocus()}",
            )
            f.views.focus(1)
            pumpFor(f.window, 200)
            assertTrue(f.window.isKey, "the window keeps the focus")
            f.views.detach(1)
        } finally {
            if (!destroyed) {
                XDestroyWindow(f.display, child)
                XFlush(f.display)
            }
        }
    }

    @Test
    fun a_focus_the_server_refuses_with_bad_match_leaves_the_slot_working() = withWindow { f ->
        val child = f.child()
        try {
            assertTrue(f.views.attach(1, child.toLong()))
            f.views.setFrame(1, 10, 20, 200, 120)
            f.views.setVisible(1, true)
            f.makeKey()
            assertTrue(pumpUntil(f.window) { f.mapState(child) == IsViewable }, "the slot shows")

            // The caller hides its own view, which the slot does not know: the slot is still
            // shown, so focus asks, and XSetInputFocus on a window that is not viewable is
            // BadMatch. That is transient, not a slot that is gone.
            XUnmapWindow(f.display, child)
            XFlush(f.display)
            assertTrue(pumpUntil(f.window) { f.mapState(child) == IsUnmapped }, "the caller hid its view")
            f.heard.events.clear()
            f.views.focus(1)
            pumpFor(f.window, 200)
            assertEquals(emptyList<Pair<Int, Int>>(), f.heard.viewFocus(), "the refused focus is not reported")
            assertTrue(f.window.isKey, "the window keeps the focus")

            // Shown again by its caller, the slot takes the focus: BadMatch did not mark it gone.
            XMapWindow(f.display, child)
            XFlush(f.display)
            assertTrue(pumpUntil(f.window) { f.mapState(child) == IsViewable }, "the caller showed its view")
            f.views.focus(1)
            assertTrue(
                pumpUntil(f.window) { f.heard.viewFocus() == listOf(WindowEvent.NATIVE_VIEW_FOCUS_IN to 1) },
                "the slot takes the focus after a BadMatch: ${f.heard.viewFocus()}",
            )
            f.views.detach(1)
        } finally {
            XDestroyWindow(f.display, child)
            XFlush(f.display)
        }
    }

    @Test
    fun the_pointer_crossing_into_a_slot_exits_the_scene_and_a_hole_enters_it() = withWindow { f ->
        val child = f.child()
        try {
            assertTrue(f.views.attach(1, child.toLong()))
            // The hole is inside the slot, away from its edges.
            f.views.setFrameAndVisibleRegion(1, 40, 40, 240, 160, null, listOf(PixelRoundRect(120, 80, 60, 50)))
            f.views.setVisible(1, true)
            assertTrue(pumpUntil(f.window) { f.mapState(child) == IsViewable }, "the slot shows")
            fun crossings() = f.heard.events.filter { it.kind == WindowEvent.POINTER_ENTER || it.kind == WindowEvent.POINTER_EXIT }

            // Two moves, so the pointer moves even if an earlier test left it at the first spot.
            f.warp(30, 260)
            f.warp(20, 250)
            assertTrue(pumpUntil(f.window) { f.heard.events.any { it.kind == WindowEvent.POINTER_MOVE || it.kind == WindowEvent.POINTER_ENTER } }, "the pointer is on the scene")
            f.heard.events.clear()

            f.warp(60, 60)
            assertTrue(pumpUntil(f.window) { crossings().size == 1 }, "into the slot")
            // Moves inside the slot are the view's own, not the scene's.
            f.warp(70, 70)
            f.warp(90, 180)
            f.warp(150, 105)
            assertTrue(pumpUntil(f.window) { crossings().size == 2 }, "into the hole")
            f.warp(250, 180)
            assertTrue(pumpUntil(f.window) { crossings().size == 3 }, "back into the slot")
            f.warp(20, 250)
            assertTrue(pumpUntil(f.window) { crossings().size == 4 }, "back onto the scene")

            assertEquals(
                listOf(WindowEvent.POINTER_EXIT, WindowEvent.POINTER_ENTER, WindowEvent.POINTER_EXIT, WindowEvent.POINTER_ENTER),
                crossings().map { it.kind },
            )
            // Between an exit and the enter after it the pointer was in the slot, and the scene
            // heard no motion there.
            var inside = false
            for (event in f.heard.events) {
                when (event.kind) {
                    WindowEvent.POINTER_EXIT -> inside = true
                    WindowEvent.POINTER_ENTER -> inside = false
                    WindowEvent.POINTER_MOVE -> assertFalse(inside, "a move at ${event.x}, ${event.y} reached the scene from inside the slot")
                }
            }
            f.views.detach(1)
        } finally {
            XDestroyWindow(f.display, child)
            XFlush(f.display)
        }
    }

    @Test
    fun close_gives_the_child_back_to_the_root_unmapped_and_forgets_the_parent() {
        assertEquals(0L, X11Window().nativeViews.parentHandle, "0 before open")
        // A second window holds the shared connection, so the child, which is a window of
        // that connection, outlives the first one and can still be asked about.
        val holder = X11Window()
        if (!holder.open(WindowConfig(title = "holder", width = 100, height = 100, x = 500, y = 20), Recorder())) return
        try {
            val window = X11Window()
            assertTrue(window.open(WindowConfig(title = "NativeViewSlots", width = 400, height = 300, x = 20, y = 20), Recorder()))
            val f = Fixture(window, Recorder())
            val display = f.display
            val child = f.child()
            try {
                repeat(30) { window.pump(10) }
                assertTrue(f.views.attach(1, child.toLong()))
                f.views.setFrame(1, 10, 20, 200, 120)
                f.views.setVisible(1, true)
                assertTrue(pumpUntil(window) { f.mapState(child) == IsViewable }, "the slot shows")
                val views = f.views
                window.close()
                assertEquals(0L, views.parentHandle, "0 after close")

                val root = XDefaultRootWindow(display)
                val asker = Fixture(holder, Recorder())
                // Asked through the root's children first: a request on a window that is gone
                // is an X error, and this question has a plain answer either way.
                assertTrue(child in asker.childrenOf(root), "the child still exists, at the root")
                assertEquals(root, asker.parentOf(child))
                assertEquals(IsUnmapped, asker.mapState(child), "and unmapped")
            } finally {
                if (!window.isClosed) window.close()
                XDestroyWindow(display, child)
                XFlush(display)
            }
        } finally {
            holder.close()
        }
    }
}
