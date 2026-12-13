package org.thisisthepy.compose.window

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * One `scrollWheel:` event as the records both macOS windows send (#401, the table in
 * docs/trackpad-pan.md). AppKit's deltas go in as `scrollingDeltaX`/`scrollingDeltaY` give
 * them: negative y is the fingers pushed up with natural scrolling on, which asks for what
 * is below.
 */
class AppKitScrollTest {

    private val start = AppKitScrollStep(WindowEvent.PAN_START, 0f, 0f)
    private val end = AppKitScrollStep(WindowEvent.PAN_END, 0f, 0f)
    private fun move(x: Float, y: Float) = AppKitScrollStep(WindowEvent.PAN_MOVE, x, y)
    private fun scroll(x: Float, y: Float) = AppKitScrollStep(WindowEvent.SCROLL, x, y)

    private fun run(
        panning: Boolean,
        phase: Int,
        momentum: Int = AppKitPhase.NONE,
        precise: Boolean = true,
        dx: Double = 0.0,
        dy: Double = 0.0,
        scale: Double = 1.0,
    ) = appKitScroll(panning, phase, momentum, precise, dx, dy, scale)

    @Test
    fun the_phase_numbers_are_nsevent_s() {
        assertEquals(0, AppKitPhase.NONE)
        assertEquals(1, AppKitPhase.BEGAN)
        assertEquals(2, AppKitPhase.STATIONARY)
        assertEquals(4, AppKitPhase.CHANGED)
        assertEquals(8, AppKitPhase.ENDED)
        assertEquals(16, AppKitPhase.CANCELLED)
        assertEquals(32, AppKitPhase.MAY_BEGIN)
    }

    @Test
    fun rows_1_and_2_momentum_is_never_a_scroll_and_closes_a_pan_whose_end_was_lost() {
        for (momentum in listOf(AppKitPhase.BEGAN, AppKitPhase.CHANGED, AppKitPhase.ENDED)) {
            val idle = run(panning = false, phase = AppKitPhase.NONE, momentum = momentum, dy = -12.0)
            assertEquals(emptyList(), idle.steps, "momentum $momentum with no pan")
            assertFalse(idle.panning)
            val open = run(panning = true, phase = AppKitPhase.NONE, momentum = momentum, dy = -12.0)
            assertEquals(listOf(end), open.steps, "momentum $momentum with a pan open")
            assertFalse(open.panning)
        }
    }

    @Test
    fun rows_3_and_4_no_phase_is_a_wheel_as_before() {
        for (panning in listOf(false, true)) {
            val precise = run(panning, AppKitPhase.NONE, precise = true, dy = -30.0)
            assertEquals(listOf(scroll(0f, 3f)), precise.steps, "a precise event with no phase is points / 10")
            assertEquals(panning, precise.panning)
            val lines = run(panning, AppKitPhase.NONE, precise = false, dx = 1.0, dy = -3.0, scale = 2.0)
            assertEquals(listOf(scroll(-1f, 3f)), lines.steps, "a line event with no phase is lines, not scaled")
            assertEquals(panning, lines.panning)
        }
    }

    @Test
    fun row_5_fingers_resting_send_nothing() {
        for (panning in listOf(false, true)) {
            val resting = run(panning, AppKitPhase.MAY_BEGIN)
            assertEquals(emptyList(), resting.steps)
            assertEquals(panning, resting.panning)
        }
    }

    @Test
    fun rows_6_and_7_began_starts_a_pan_and_closes_one_left_open() {
        val fresh = run(panning = false, phase = AppKitPhase.BEGAN, dy = -40.0)
        assertEquals(listOf(start, move(0f, 40f)), fresh.steps)
        assertTrue(fresh.panning)
        assertEquals(listOf(start), run(false, AppKitPhase.BEGAN).steps, "a zero delta adds no move")
        val again = run(panning = true, phase = AppKitPhase.BEGAN, dy = -40.0)
        assertEquals(listOf(end, start, move(0f, 40f)), again.steps)
        assertTrue(again.panning)
    }

    @Test
    fun rows_8_and_9_changed_or_stationary_moves_and_opens_a_pan_whose_began_was_not_heard() {
        for (phase in listOf(AppKitPhase.CHANGED, AppKitPhase.STATIONARY)) {
            val open = run(panning = true, phase = phase, dx = 5.0, dy = -40.0)
            assertEquals(listOf(move(-5f, 40f)), open.steps)
            assertTrue(open.panning)
            assertEquals(emptyList(), run(true, phase).steps, "a zero delta sends nothing")
            val closed = run(panning = false, phase = phase, dy = -40.0)
            assertEquals(listOf(start, move(0f, 40f)), closed.steps)
            assertTrue(closed.panning)
        }
    }

    @Test
    fun rows_10_and_11_ended_or_cancelled_lifts() {
        for (phase in listOf(AppKitPhase.ENDED, AppKitPhase.CANCELLED)) {
            val open = run(panning = true, phase = phase, dy = -4.0)
            assertEquals(listOf(move(0f, 4f), end), open.steps)
            assertFalse(open.panning)
            assertEquals(listOf(end), run(true, phase).steps)
            val closed = run(panning = false, phase = phase, dy = -4.0)
            assertEquals(emptyList(), closed.steps)
            assertFalse(closed.panning)
        }
    }

    @Test
    fun a_pan_is_in_scene_pixels() {
        assertEquals(listOf(move(0f, 40f)), run(true, AppKitPhase.CHANGED, dy = -40.0, scale = 1.0).steps)
        assertEquals(listOf(move(0f, 80f)), run(true, AppKitPhase.CHANGED, dy = -40.0, scale = 2.0).steps)
        // AppKit counts a line as ten points.
        assertEquals(
            listOf(move(0f, 60f)),
            run(true, AppKitPhase.CHANGED, precise = false, dy = -3.0, scale = 2.0).steps,
        )
    }

    @Test
    fun the_sign_is_scroll_s() {
        // Fingers pushed up with natural scrolling on: AppKit's -40 asks for what is below.
        assertEquals(listOf(move(0f, 80f)), run(true, AppKitPhase.CHANGED, dy = -40.0, scale = 2.0).steps)
        assertEquals(listOf(move(-80f, 0f)), run(true, AppKitPhase.CHANGED, dx = 40.0, scale = 2.0).steps)
        assertEquals(listOf(scroll(0f, 4f)), run(false, AppKitPhase.NONE, dy = -40.0).steps)
    }

    @Test
    fun may_begin_then_cancelled_sends_nothing() {
        val gesture = AppKitScrollGesture()
        assertEquals(emptyList(), gesture.heard(AppKitPhase.MAY_BEGIN, AppKitPhase.NONE, true, 0.0, 0.0, 1.0, 0, 0, 1L))
        assertEquals(emptyList(), gesture.heard(AppKitPhase.CANCELLED, AppKitPhase.NONE, true, 0.0, 0.0, 1.0, 0, 0, 2L))
        assertFalse(gesture.panning)
    }

    @Test
    fun a_gesture_and_its_momentum_tail_are_one_pan_and_then_nothing() {
        val gesture = AppKitScrollGesture()
        val sent = ArrayList<WindowEvent>()
        var time = 1000L
        fun hear(phase: Int, momentum: Int, dy: Double) {
            sent += gesture.heard(phase, momentum, true, 0.0, dy, 2.0, 1, 1 shl 17, time)
            time += 16
        }
        hear(AppKitPhase.BEGAN, AppKitPhase.NONE, 0.0)
        repeat(3) { hear(AppKitPhase.CHANGED, AppKitPhase.NONE, -40.0) }
        hear(AppKitPhase.ENDED, AppKitPhase.NONE, 0.0)
        hear(AppKitPhase.NONE, AppKitPhase.BEGAN, -30.0)
        hear(AppKitPhase.NONE, AppKitPhase.CHANGED, -20.0)
        hear(AppKitPhase.NONE, AppKitPhase.ENDED, 0.0)
        assertEquals(
            listOf(
                WindowEvent(WindowEvent.PAN_START, 0f, 0f, 1, 1 shl 17, 0, 0, "", 1000L),
                WindowEvent(WindowEvent.PAN_MOVE, 0f, 80f, 1, 1 shl 17, 0, 0, "", 1016L),
                WindowEvent(WindowEvent.PAN_MOVE, 0f, 80f, 1, 1 shl 17, 0, 0, "", 1032L),
                WindowEvent(WindowEvent.PAN_MOVE, 0f, 80f, 1, 1 shl 17, 0, 0, "", 1048L),
                WindowEvent(WindowEvent.PAN_END, 0f, 0f, 1, 1 shl 17, 0, 0, "", 1064L),
            ),
            sent,
            "the records carry the buttons, the modifiers and the event's own time",
        )
        assertFalse(gesture.panning)
    }

    @Test
    fun clear_forgets_an_open_pan() {
        val gesture = AppKitScrollGesture()
        gesture.heard(AppKitPhase.BEGAN, AppKitPhase.NONE, true, 0.0, 0.0, 1.0, 0, 0, 1L)
        assertTrue(gesture.panning)
        gesture.clear()
        assertFalse(gesture.panning)
        val next = gesture.heard(AppKitPhase.BEGAN, AppKitPhase.NONE, true, 0.0, 0.0, 1.0, 0, 0, 2L)
        assertEquals(listOf(WindowEvent.PAN_START), next.map { it.kind }, "no end for a pan that was forgotten")
    }

    @Test
    fun the_pan_kinds_are_the_reserved_numbers() {
        assertEquals(25, WindowEvent.PAN_START)
        assertEquals(26, WindowEvent.PAN_MOVE)
        assertEquals(27, WindowEvent.PAN_END)
    }

    @Test
    fun windows_modifiers_and_held_modifiers_treat_a_pan_as_a_pointer_event() {
        val shift = ModifierKeys.SHIFT_BIT
        for (kind in listOf(WindowEvent.PAN_START, WindowEvent.PAN_MOVE, WindowEvent.PAN_END)) {
            val raw = WindowEvent(kind, 0f, 40f, 0, 1, 0, 0, "")
            assertEquals(shift, win32SharedEvent(raw).modifiers, "kind $kind reaches the shared bits")
            val held = HeldModifiers()
            held.heard(WindowEvent(WindowEvent.KEY_DOWN, 0f, 0f, 0, 0, ModifierKeys.COMMAND, 0, ""))
            assertEquals(shift, held.heard(WindowEvent(kind, 0f, 0f, 0, shift, 0, 0, "")), "kind $kind carries the held state")
        }
    }
}
