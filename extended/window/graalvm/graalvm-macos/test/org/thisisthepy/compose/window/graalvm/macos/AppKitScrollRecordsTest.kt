package org.thisisthepy.compose.window.graalvm.macos

import org.thisisthepy.compose.window.AppKitPhase
import org.thisisthepy.compose.window.AppKitScrollGesture
import org.thisisthepy.compose.window.WindowEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * #401: `appkit_window.m` writes a scrollWheel: down raw (APPKIT_SCROLL_EVENT, the phases in
 * keyCode and codePoint, SCROLL_PRECISE in buttons), and the drain turns it into the same
 * records the Kotlin/Native window sends from the NSEvent itself.
 */
class AppKitScrollRecordsTest {

    private fun raw(phase: Int, momentum: Int, dx: Float, dy: Float, precise: Boolean, time: Long) = WindowEvent(
        kind = APPKIT_SCROLL_EVENT,
        x = dx,
        y = dy,
        buttons = 1 or (if (precise) SCROLL_PRECISE else 0),
        modifiers = 1 shl 17,
        keyCode = phase,
        codePoint = momentum,
        text = "",
        timeMillis = time,
    )

    @Test
    fun the_raw_numbers_are_the_ones_the_c_writes() {
        assertEquals(64, APPKIT_SCROLL_EVENT)
        assertEquals(1 shl 24, SCROLL_PRECISE)
    }

    @Test
    fun a_raw_gesture_gives_the_records_the_kotlin_native_window_gives() {
        val gesture = listOf(
            Triple(AppKitPhase.MAY_BEGIN, AppKitPhase.NONE, 0f),
            Triple(AppKitPhase.BEGAN, AppKitPhase.NONE, 0f),
            Triple(AppKitPhase.CHANGED, AppKitPhase.NONE, -40f),
            Triple(AppKitPhase.CHANGED, AppKitPhase.NONE, -40f),
            Triple(AppKitPhase.ENDED, AppKitPhase.NONE, -4f),
            Triple(AppKitPhase.NONE, AppKitPhase.BEGAN, -30f),
            Triple(AppKitPhase.NONE, AppKitPhase.ENDED, 0f),
        )
        for (scale in listOf(1.0, 2.0)) {
            val graal = AppKitScrollGesture()
            val native = AppKitScrollGesture()
            var time = 100L
            for ((phase, momentum, dy) in gesture) {
                val drained = graal.heardRaw(raw(phase, momentum, 0f, dy, precise = true, time = time), scale)
                val sent = native.heard(phase, momentum, true, 0.0, dy.toDouble(), scale, 1, 1 shl 17, time)
                assertEquals(sent, drained, "phase $phase, momentum $momentum at scale $scale")
                time += 16
            }
        }
    }

    @Test
    fun a_raw_wheel_is_a_scroll_in_lines_without_the_precise_bit() {
        val drained = AppKitScrollGesture().heardRaw(raw(AppKitPhase.NONE, AppKitPhase.NONE, 0f, -3f, precise = false, time = 5L), 2.0)
        assertEquals(listOf(WindowEvent(WindowEvent.SCROLL, 0f, 3f, 1, 1 shl 17, 0, 0, "", 5L)), drained)
        val precise = AppKitScrollGesture().heardRaw(raw(AppKitPhase.NONE, AppKitPhase.NONE, 0f, -30f, precise = true, time = 5L), 2.0)
        assertEquals(listOf(WindowEvent(WindowEvent.SCROLL, 0f, 3f, 1, 1 shl 17, 0, 0, "", 5L)), precise)
    }
}
