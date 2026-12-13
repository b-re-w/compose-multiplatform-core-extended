@file:OptIn(InternalWindowApi::class)

package org.thisisthepy.compose.window.graalvm.macos

import org.thisisthepy.compose.window.FocusAnswer
import org.thisisthepy.compose.window.InternalWindowApi
import org.thisisthepy.compose.window.NativeViewRegion
import org.thisisthepy.compose.window.PixelRoundRect
import org.thisisthepy.compose.window.WindowEvent
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the window was asked, in order, its own destruction among it; [answer] is where focus is. */
private class FakeBackend(private val log: MutableList<String>) : GraalMacosViewsBackend {
    var answer: FocusAnswer = FocusAnswer.Scene

    // Never 0, so a 0 from the window after close is the window's own answer.
    override val parentHandle: Long = 0x55

    override fun attach(id: Int, handle: Long): Boolean {
        log += "attach $id"
        return true
    }

    override fun place(id: Int, region: NativeViewRegion) {}
    override fun setVisible(id: Int, visible: Boolean) {}

    override fun focus(id: Int) {
        log += "focus $id"
    }

    override fun focusScene() {
        log += "focusScene"
    }

    override fun detach(id: Int) {
        log += "detach $id"
    }

    override fun restack(order: List<Int>) {}

    override fun focusAnswer(): FocusAnswer = answer
}

private fun event(kind: Int, keyCode: Int = 0) = WindowEvent(
    kind = kind, x = 0f, y = 0f, buttons = 0, modifiers = 0, keyCode = keyCode, codePoint = 0, text = "",
)

private val maybeMoved = event(FOCUS_MAYBE_MOVED_EVENT)

/**
 * The GraalVM macOS window's native views, over a backend of the test's own. Needs no macOS and
 * no native library: the C is reached only through the backend and the destroy call.
 */
class GraalMacosNativeViewsTest {

    private val log = ArrayList<String>()
    private val backend = FakeBackend(log)
    private val window = NativeWindow(0x10, 0x20, 0, 0, 0, backend) { log += "destroy ${it.window}" }

    @Test
    fun closing_the_window_detaches_every_slot_in_order_before_it_is_destroyed() {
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

    @Test
    fun a_focused_slot_gives_the_keyboard_back_to_the_scene_as_the_window_closes() {
        val views = window.nativeViews
        assertTrue(views.attach(3, 30L))
        views.setVisible(3, true)
        backend.answer = FocusAnswer.Slot(3)
        window.withFocus(listOf(maybeMoved))
        log.clear()

        window.close()

        assertEquals(listOf("focusScene", "detach 3", "destroy 16"), log)
    }

    @Test
    fun focus_moving_into_a_slot_is_reported_where_the_c_said_it_may_have_moved() {
        val views = window.nativeViews
        assertTrue(views.attach(3, 30L))
        views.setVisible(3, true)
        backend.answer = FocusAnswer.Slot(3)
        val before = event(WindowEvent.POINTER_DOWN)
        val after = event(WindowEvent.POINTER_UP)

        val drained = window.withFocus(listOf(before, maybeMoved, after))

        assertEquals(listOf(before, WindowEvent.NativeViewFocusIn(3), after), drained)
    }

    @Test
    fun a_remembered_slot_is_given_its_focus_back_when_the_window_is_key_again() {
        val views = window.nativeViews
        assertTrue(views.attach(3, 30L))
        views.setVisible(3, true)
        backend.answer = FocusAnswer.Slot(3)
        window.withFocus(listOf(maybeMoved))

        backend.answer = FocusAnswer.Outside
        assertEquals(listOf(WindowEvent.NativeViewFocusOut(3)), window.withFocus(listOf(maybeMoved)))

        log.clear()
        backend.answer = FocusAnswer.Scene
        assertEquals(emptyList(), window.withFocus(listOf(maybeMoved)), "nothing until AppKit says it moved")
        assertEquals(listOf("focus 3"), log, "the slot is asked for its focus back")

        backend.answer = FocusAnswer.Slot(3)
        assertEquals(listOf(WindowEvent.NativeViewFocusIn(3)), window.withFocus(listOf(maybeMoved)))
    }

    @Test
    fun the_internal_focus_event_never_reaches_the_caller() {
        backend.answer = FocusAnswer.Scene
        val move = event(WindowEvent.POINTER_MOVE)

        val drained = window.withFocus(listOf(maybeMoved, move, maybeMoved))

        assertEquals(listOf(move), drained)
        assertTrue(drained.none { it.kind == FOCUS_MAYBE_MOVED_EVENT })
        window.close()
        assertEquals(emptyList(), window.withFocus(listOf(maybeMoved)), "nor after close")
    }

    @Test
    fun the_c_answer_maps_to_where_the_focus_is() {
        assertEquals(FocusAnswer.Outside, focusAnswerOf(-2))
        assertEquals(FocusAnswer.Scene, focusAnswerOf(-1))
        assertEquals(FocusAnswer.Slot(0), focusAnswerOf(0))
        assertEquals(FocusAnswer.Slot(7), focusAnswerOf(7))
    }

    @Test
    fun holes_cross_as_five_ints_each_and_none_as_null() {
        assertNull(packHoles(emptyList()))
        assertContentEquals(
            intArrayOf(1, 2, 30, 40, 5, 10, 20, 3, 4, 0),
            packHoles(listOf(PixelRoundRect(1, 2, 30, 40, 5), PixelRoundRect(10, 20, 3, 4))),
        )
    }

    @Test
    fun native_views_are_known_to_be_supported_before_a_window_opens() {
        assertTrue(NATIVE_VIEWS_SUPPORTED)
    }
}
