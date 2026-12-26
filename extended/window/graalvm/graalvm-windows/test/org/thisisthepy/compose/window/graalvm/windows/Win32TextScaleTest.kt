package org.thisisthepy.compose.window.graalvm.windows

import org.thisisthepy.compose.window.WindowEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** The text size change the C side writes as a percent reaches the window as a multiplier. */
class Win32TextScaleTest {

    private fun raw(kind: Int, x: Float) = WindowEvent(
        kind = kind, x = x, y = 0f, buttons = 0, modifiers = 0, keyCode = 0, codePoint = 0, text = "",
    )

    @Test
    fun a_text_scale_event_turns_the_percent_into_a_multiplier() {
        assertEquals(WindowEvent.TextScaleChanged(1.5f), win32Event(raw(WindowEvent.TEXT_SCALE_CHANGED, 150f)))
    }

    @Test
    fun a_slider_never_moved_reads_as_the_default() {
        assertEquals(WindowEvent.TextScaleChanged(1f), win32Event(raw(WindowEvent.TEXT_SCALE_CHANGED, 0f)))
    }

    @Test
    fun every_other_event_passes_through_unchanged() {
        val move = raw(WindowEvent.TEXT_SCALE_CHANGED - 1, 150f)
        assertSame(move, win32Event(move))
    }

    /** FR-96: minimise and session lock reach the GraalVM window as the C side wrote them. */
    @Test
    fun fr96_visibility_events_pass_through_with_their_reasons() {
        val hidden = raw(WindowEvent.WINDOW_HIDDEN, 0f).copy(keyCode = WindowEvent.HIDDEN_MINIMISED)
        val read = win32Event(hidden)
        assertEquals(hidden, read)
        assertEquals(true, read.isWindowHidden)
        assertEquals(WindowEvent.HIDDEN_MINIMISED, read.hiddenReasons)
        val shown = raw(WindowEvent.WINDOW_SHOWN, 0f)
        assertEquals(true, win32Event(shown).isWindowShown)
        // The numbers the C enum (win32_window.c) gives them.
        assertEquals(28, WindowEvent.WINDOW_HIDDEN)
        assertEquals(29, WindowEvent.WINDOW_SHOWN)
        assertEquals(1, WindowEvent.HIDDEN_MINIMISED)
        assertEquals(2, WindowEvent.HIDDEN_SESSION_LOCKED)
    }
}
