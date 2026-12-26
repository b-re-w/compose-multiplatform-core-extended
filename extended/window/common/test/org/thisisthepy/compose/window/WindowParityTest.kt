package org.thisisthepy.compose.window

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The decisions both macOS windows share: the GraalVM window and the Kotlin/Native window
 * call these and make only the system calls themselves, so one set of tests covers both.
 */
class WindowParityTest {

    private class FakePasteboard(var text: String? = null) : TextPasteboard {
        override fun read() = text
        override fun write(text: String) { this.text = text }
    }

    @Test
    fun fr19_a_window_that_named_a_minimum_gets_it_and_one_that_did_not_gets_none() {
        assertEquals(320.0 to 240.0, contentMinimum(320, 240))
        assertEquals(320.0 to 0.0, contentMinimum(320, 0), "one axis may be named alone")
        assertNull(contentMinimum(0, 0), "zero means the application did not ask")
        assertNull(contentMinimum(-1, -1))
    }

    @Test
    fun fr19_3_an_icon_buffer_is_four_bytes_a_pixel_with_no_padding() {
        assertTrue(isIconBuffer(size = 16 * 16 * 4, width = 16, height = 16))
        assertFalse(isIconBuffer(size = 16 * 16 * 3, width = 16, height = 16), "no alpha channel")
        assertFalse(isIconBuffer(size = 16 * 16 * 4 + 1, width = 16, height = 16), "padded rows")
        assertFalse(isIconBuffer(size = 0, width = 0, height = 0), "no picture")
        assertFalse(isIconBuffer(size = 4, width = -1, height = -1))
    }

    @Test
    fun fr19_3_the_dock_icon_waits_for_the_asset_and_is_put_on_once() {
        var arrived: String? = null
        val applied = ArrayList<String>()
        val icon = DockIcon(lookup = { arrived }, apply = { applied.add(it) })

        assertFalse(icon.tryApply(0), "no icon named")
        assertFalse(icon.tryApply(7), "the asset has not arrived")
        assertTrue(applied.isEmpty())

        arrived = "picture"
        assertTrue(icon.tryApply(7))
        assertTrue(icon.tryApply(7))
        assertEquals(listOf("picture"), applied, "applied once however often it is asked")
        assertTrue(icon.applied)
    }

    @Test
    fun fr14_4_the_dark_family_of_appearance_names_reads_as_dark() {
        assertTrue(isDarkAppearanceName("NSAppearanceNameDarkAqua"))
        assertTrue(isDarkAppearanceName("NSAppearanceNameVibrantDark"))
        assertFalse(isDarkAppearanceName("NSAppearanceNameAqua"))
        assertFalse(isDarkAppearanceName(null))
    }

    @Test
    fun fr14_4_a_change_after_the_window_opened_is_published_and_asks_for_a_frame() {
        var system = false
        var frames = 0
        val heard = ArrayList<Boolean>()
        val monitor = SystemDarkMonitor(read = { system }, requestFrame = { frames++ }, onChange = { heard.add(it) })
        assertFalse(monitor.dark)
        system = true
        monitor.refresh()
        assertTrue(monitor.dark, "the window stayed light after the system went dark")
        assertEquals(1, frames)
        system = false
        monitor.refresh()
        assertFalse(monitor.dark)
        assertEquals(2, frames)
        assertEquals(listOf(true, false), heard)
    }

    @Test
    fun fr14_4_a_refresh_that_changes_nothing_costs_no_frame() {
        var frames = 0
        val monitor = SystemDarkMonitor(read = { true }, requestFrame = { frames++ })
        assertTrue(monitor.dark, "the first answer is the system's own")
        monitor.refresh()
        monitor.refresh()
        assertEquals(0, frames)
    }

    @Test
    fun a_scale_change_is_published_once_and_a_zero_scale_is_ignored() {
        var scale = 1f
        var frames = 0
        val monitor = ScaleMonitor(read = { scale }, requestFrame = { frames++ })
        scale = 2f
        monitor.refresh()
        monitor.refresh()
        assertEquals(2f, monitor.scale)
        assertEquals(1, frames)
        scale = 0f
        monitor.refresh()
        assertEquals(2f, monitor.scale)
    }

    @Test
    fun fr5_a_copy_reaches_the_pasteboard_and_a_paste_reads_it_back() {
        val board = FakePasteboard()
        board.copyText("안녕 hello")
        assertEquals("안녕 hello", board.text)
        assertEquals("안녕 hello", board.pasteText())
        assertTrue(board.hasText())
    }

    @Test
    fun fr5_an_empty_pasteboard_pastes_nothing_and_greys_out_paste() {
        assertNull(FakePasteboard().pasteText())
        assertNull(FakePasteboard("").pasteText(), "an empty string is not a paste")
        assertFalse(FakePasteboard().hasText())
        assertFalse(FakePasteboard(null).apply { copyText(null) }.hasText(), "null clears")
    }

    /**
     * #401: the four trackpad gestures of docs/trackpad-pan.md ("Parity"), as AppKit reports them
     * at scale 1. win32_shared_test.c runs the same four through win32_pan.h, as DirectManipulation
     * reports them, and expects these same records, so a pan reads the same on macOS and Windows.
     */
    @Test
    fun the_four_trackpad_gestures_give_the_records_windows_gives() {
        val start = WindowEvent.PAN_START to Pair(0f, 0f)
        val end = WindowEvent.PAN_END to Pair(0f, 0f)
        val move = WindowEvent.PAN_MOVE to Pair(0f, 40f)
        fun gesture(vararg events: Triple<Int, Int, Double>): List<Pair<Int, Pair<Float, Float>>> {
            var panning = false
            val records = ArrayList<Pair<Int, Pair<Float, Float>>>()
            for ((phase, momentum, dy) in events) {
                val result = appKitScroll(panning, phase, momentum, true, 0.0, dy, 1.0)
                panning = result.panning
                result.steps.forEach { records += it.kind to Pair(it.x, it.y) }
            }
            return records
        }
        val began = Triple(AppKitPhase.BEGAN, AppKitPhase.NONE, 0.0)
        val moved = Triple(AppKitPhase.CHANGED, AppKitPhase.NONE, -40.0)
        val rested = Triple(AppKitPhase.STATIONARY, AppKitPhase.NONE, 0.0)
        val lifted = Triple(AppKitPhase.ENDED, AppKitPhase.NONE, 0.0)
        val momentum = listOf(AppKitPhase.BEGAN, AppKitPhase.CHANGED, AppKitPhase.ENDED)
            .map { Triple(AppKitPhase.NONE, it, -25.0) }
        // 1. Down, move 3 x 40, lift.
        assertEquals(listOf(start, move, move, move, end), gesture(began, moved, moved, moved, lifted))
        // 2. Down, rest, lift with no move.
        assertEquals(listOf(start, end), gesture(began, rested, lifted))
        // 3. Down, move, lift, momentum.
        assertEquals(listOf(start, move, end), gesture(began, moved, lifted, *momentum.toTypedArray()))
        // 4. Two gestures in a row.
        assertEquals(listOf(start, move, end, start, move, end), gesture(began, moved, lifted, began, moved, lifted))
    }
}
