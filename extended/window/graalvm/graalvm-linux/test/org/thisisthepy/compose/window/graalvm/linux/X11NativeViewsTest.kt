@file:OptIn(InternalWindowApi::class)

package org.thisisthepy.compose.window.graalvm.linux

import org.thisisthepy.compose.window.FocusAnswer
import org.thisisthepy.compose.window.InternalWindowApi
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.PixelRect
import org.thisisthepy.compose.window.PixelRoundRect
import org.thisisthepy.compose.window.visibleRects
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val DISPLAY = 0x7000L
private const val TOP = 0x400001L

/**
 * linux-shared's C as the test answers it: every request recorded, the focus owner and the
 * containers the test's own. Stands where [SharedX11NativeViewCalls] binds the C with @CFunction.
 */
private class FakeCalls : X11NativeViewCalls {
    val log = ArrayList<String>()
    var nextContainer = 0x900L
    var shape: Pair<Int, Int>? = 1 to 1
    var owner = X11FocusOwner(X11NativeViewCalls.FOCUS_OUTSIDE, 0, 0)

    /** The words of the last place that set a shape, as the C was given them. */
    var shapeWords: IntArray? = null

    override fun installErrorTrap() {
        log += "install"
    }

    override fun shapeVersion(display: Long): Pair<Int, Int>? = shape

    override fun hasInputShape(major: Int, minor: Int): Boolean = major > 1 || (major == 1 && minor >= 1)

    override fun attach(display: Long, window: Long, child: Long): X11AttachedView? {
        log += "attach $child"
        return X11AttachedView(nextContainer++, 0x20000L)
    }

    override fun place(
        display: Long, window: Long, child: Long, container: Long, flags: Int,
        bounds: PixelRect, childRect: PixelRect, rects: IntArray?,
    ): Int {
        log += "place $child $flags"
        if (flags and X11NativeViewCalls.SET_SHAPE != 0) shapeWords = rects
        return X11NativeViewCalls.OK
    }

    override fun setVisible(display: Long, window: Long, child: Long, container: Long, visible: Boolean): Int {
        log += "visible $child $visible"
        return X11NativeViewCalls.OK
    }

    override fun focus(display: Long, window: Long, child: Long): Int {
        log += "focus $child"
        return X11NativeViewCalls.OK
    }

    override fun focusScene(display: Long, window: Long): Int {
        log += "focus scene"
        return X11NativeViewCalls.OK
    }

    override fun detach(display: Long, window: Long, child: Long, container: Long, childMask: Long, childGone: Boolean): Int {
        log += "detach $child"
        return X11NativeViewCalls.OK
    }

    override fun restack(display: Long, window: Long, containers: LongArray): Int {
        log += "restack ${containers.toList()}"
        return X11NativeViewCalls.OK
    }

    override fun focusOwner(display: Long, window: Long, slotWindows: LongArray): X11FocusOwner = owner
}

private fun backendOver(calls: FakeCalls) = X11NativeViewsBackend(
    calls,
    display = { DISPLAY },
    window = { TOP },
    focusMayHaveMoved = {},
)

/** What the window was asked, in order, the window's own close among it. */
private class RecordingBackend(private val log: MutableList<String>) : X11ViewsBackend {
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

    override fun restack(order: List<Int>) {}
    override fun apply() {}
    override fun readFocus(): FocusAnswer? = null
}

/**
 * The GraalVM X11 window's native views over linux-shared's C, with the C answered by the test.
 * Needs no display and no native library: the C is reached only through [X11NativeViewCalls]
 * and the window's close, and both are the test's here. What the C does against a server is
 * tested under Xvfb (linux-shared/c/test and graalvm-linux/test/c/native_views_test.c).
 */
class X11NativeViewsTest {

    @Test
    fun focus_answers_map_codes_to_focus_answer() {
        val calls = FakeCalls()
        val backend = backendOver(calls)
        assertTrue(backend.attach(1, 0x100L))
        val container = calls.nextContainer - 1

        calls.owner = X11FocusOwner(X11NativeViewCalls.FOCUS_OUTSIDE, 0, 0x123)
        assertEquals(FocusAnswer.Outside, backend.readFocus())
        calls.owner = X11FocusOwner(X11NativeViewCalls.FOCUS_SCENE, 0, TOP)
        assertEquals(FocusAnswer.Scene, backend.readFocus())
        calls.owner = X11FocusOwner(X11NativeViewCalls.FOCUS_WINDOW, 0x100L, 0x101L)
        assertEquals(FocusAnswer.Slot(1), backend.readFocus(), "a window inside the caller's is its slot")

        // The focus reverted to a container when the caller's window that had it was destroyed:
        // it is moved to the top level, and the answer is the scene.
        calls.log.clear()
        calls.owner = X11FocusOwner(X11NativeViewCalls.FOCUS_WINDOW, container, container)
        assertEquals(FocusAnswer.Scene, backend.readFocus())
        assertEquals(listOf("focus scene"), calls.log)
    }

    @Test
    fun place_passes_visible_rects_as_words_in_container_coordinates() {
        val calls = FakeCalls()
        val backend = backendOver(calls)
        assertTrue(backend.attach(1, 0x100L))
        val region = NativeViewRegion(
            frame = PixelRect(10, 20, 200, 120),
            clip = PixelRect(0, 0, 180, 400),
            holes = listOf(PixelRoundRect(PixelRect(40, 50, 30, 20))),
        )
        backend.place(1, region)
        backend.setVisible(1, true)
        assertFalse(calls.log.any { it.startsWith("place") }, "nothing is placed before apply")

        backend.apply()

        val words = assertNotNull(calls.shapeWords, "the shape was set")
        val expected = region.visibleRects().flatMap { listOf(it.x, it.y, it.width, it.height) }
        assertEquals(expected, words.toList())
        assertTrue(expected.size > 4, "the hole cuts the bounds into more than one rectangle")
        assertEquals(listOf("place 256 7", "visible 256 true"), calls.log.drop(1))

        // Asked again with nothing changed, the C is asked nothing.
        calls.log.clear()
        backend.place(1, region)
        backend.apply()
        assertEquals(emptyList(), calls.log)
    }

    @Test
    fun closing_the_window_detaches_every_slot_in_order_before_it_is_destroyed() {
        val log = ArrayList<String>()
        val window = X11Window(
            viewsBackend = { RecordingBackend(log) },
            closeWindow = { log += "destroy" },
        )
        val views = window.nativeViews
        assertEquals(0x55L, views.parentHandle)
        assertTrue(views.attach(2, 20L))
        assertTrue(views.attach(1, 10L))
        assertTrue(views.attach(3, 30L))
        log.clear()

        window.close()

        assertEquals(listOf("detach 2", "detach 1", "detach 3", "destroy"), log)
        assertEquals(0L, views.parentHandle, "no handle to make a view against once closed")
        assertFalse(views.attach(4, 40L), "nothing is attached to a closed window")
        window.close()
        assertEquals(4, log.size, "closed once")
    }
}
