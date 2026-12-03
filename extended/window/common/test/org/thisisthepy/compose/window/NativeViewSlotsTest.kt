@file:OptIn(InternalWindowApi::class)

package org.thisisthepy.compose.window

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the platform was asked, in order, and what it answers when asked where the focus is. */
private class FakeSlotsBackend : NativeViewSlotsBackend {
    val calls = ArrayList<String>()
    val placed = ArrayList<Pair<Int, NativeViewRegion>>()
    val restacks = ArrayList<List<Int>>()
    val answers = ArrayDeque<FocusAnswer>()
    var refuse = false
    override var parentHandle: Long = 0x1234

    override fun attach(id: Int, handle: Long): Boolean {
        calls += "attach $id $handle"
        return !refuse
    }

    override fun place(id: Int, region: NativeViewRegion) {
        calls += "place $id"
        placed += id to region
    }

    override fun setVisible(id: Int, visible: Boolean) {
        calls += "visible $id $visible"
    }

    override fun focus(id: Int) {
        calls += "focus $id"
    }

    override fun focusScene() {
        calls += "scene"
    }

    override fun detach(id: Int) {
        calls += "detach $id"
    }

    override fun focusNow(): FocusAnswer = answers.removeFirst()

    // Kept apart from the calls: the order is asked for after most changes, and the call lists
    // read better without it.
    override fun restack(order: List<Int>) {
        restacks += order
    }
}

// The slot logic every platform shares (NativeViewSlots), over a backend of the test's own, and
// the rectangles a region is cut into. No window and no display: what reaches the platform's
// windows is checked by each platform's own tests.
class NativeViewSlotsTest {

    // ----- NativeViewRegion.visibleRects -----

    /** Checks that [rects] do not overlap and together are exactly the pixels [region] shows. */
    private fun assertCoversExactly(region: NativeViewRegion, rects: List<PixelRect>) {
        val bounds = region.bounds
        for (i in rects.indices) {
            assertFalse(rects[i].isEmpty, "rectangle $i is empty: ${rects[i]}")
            for (j in i + 1 until rects.size) {
                assertFalse(rects[i].intersects(rects[j]), "${rects[i]} overlaps ${rects[j]}")
            }
        }
        // Every pixel of the bounds and a margin around them, sampled at its centre.
        for (y in bounds.y - 3 until bounds.bottom + 3) for (x in bounds.x - 3 until bounds.right + 3) {
            val px = x + 0.5
            val py = y + 0.5
            val inRects = rects.any { it.contains(px - bounds.x, py - bounds.y) }
            assertEquals(region.contains(px, py), inRects, "the pixel at $x, $y")
        }
    }

    @Test
    fun a_region_without_holes_is_its_bounds() {
        val region = NativeViewRegion(PixelRect(10, 20, 200, 120), clip = PixelRect(10, 20, 200, 60))
        assertEquals(listOf(PixelRect(0, 0, 200, 60)), region.visibleRects())
        assertEquals(emptyList(), NativeViewRegion(PixelRect(10, 20, 0, 50)).visibleRects())
    }

    @Test
    fun a_hole_in_the_middle_leaves_four_rectangles() {
        val region = NativeViewRegion(PixelRect(10, 10, 100, 80), holes = listOf(PixelRoundRect(50, 40, 20, 10)))
        val rects = region.visibleRects()
        assertEquals(4, rects.size, "$rects")
        assertCoversExactly(region, rects)
    }

    @Test
    fun a_hole_over_an_edge_cuts_only_what_is_inside() {
        val region = NativeViewRegion(PixelRect(0, 0, 60, 40), holes = listOf(PixelRoundRect(-10, 10, 30, 10)))
        val rects = region.visibleRects()
        assertEquals(3, rects.size, "$rects")
        assertCoversExactly(region, rects)
    }

    @Test
    fun overlapping_holes_are_cut_once() {
        val region = NativeViewRegion(
            PixelRect(0, 0, 80, 80),
            holes = listOf(PixelRoundRect(10, 10, 30, 30), PixelRoundRect(25, 25, 30, 30)),
        )
        assertCoversExactly(region, region.visibleRects())
    }

    @Test
    fun a_hole_outside_the_bounds_changes_nothing() {
        val region = NativeViewRegion(
            PixelRect(0, 0, 50, 50),
            clip = PixelRect(0, 0, 50, 30),
            holes = listOf(PixelRoundRect(0, 35, 20, 10), PixelRoundRect(100, 0, 10, 10)),
        )
        assertEquals(listOf(PixelRect(0, 0, 50, 30)), region.visibleRects())
    }

    @Test
    fun a_rounded_hole_follows_its_arc() {
        val hole = PixelRoundRect(20, 20, 60, 40, cornerRadius = 12)
        val region = NativeViewRegion(PixelRect(0, 0, 100, 100), holes = listOf(hole))
        val rects = region.visibleRects()
        assertCoversExactly(region, rects)
        // The corners give the view back what the arc leaves out, so less is cut than the
        // square hole, and the rows inside the arc are one span each side.
        val cut = 100 * 100 - rects.sumOf { it.width * it.height }
        assertTrue(cut < 60 * 40, "cut $cut pixels")
        assertTrue(cut > 60 * 40 - 4 * 12 * 12, "cut $cut pixels")
    }

    @Test
    fun the_rectangles_are_relative_to_the_bounds() {
        val region = NativeViewRegion(
            PixelRect(100, 100, 50, 50),
            clip = PixelRect(110, 0, 1000, 1000),
            holes = listOf(PixelRoundRect(110, 100, 10, 50)),
        )
        assertEquals(listOf(PixelRect(10, 0, 30, 50)), region.visibleRects())
    }

    // ----- NativeViewSlots -----

    @Test
    fun what_cannot_be_a_slot_is_refused() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        assertEquals(0x1234L, views.parentHandle)
        assertFalse(views.attach(1, 0L), "no handle")
        assertTrue(views.attach(1, 77L))
        assertFalse(views.attach(1, 78L), "the id is in use")
        backend.refuse = true
        assertFalse(views.attach(2, 79L), "the platform refused it")
        assertEquals(listOf(1), views.attached)
        assertEquals(listOf("attach 1 77", "attach 2 79"), backend.calls)
    }

    @Test
    fun the_whole_region_is_sent_once_per_change() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(3, 10L)
        views.setFrame(3, 10, 20, 100, 80)
        views.setFrame(3, 10, 20, 100, 80)
        val hole = PixelRoundRect(30, 70, 20, 20, cornerRadius = 4)
        views.setVisibleRegion(3, PixelRect(0, 60, 300, 300), listOf(hole, PixelRoundRect(0, 0, 0, 5)))
        views.setFrameAndVisibleRegion(3, 10, 30, 100, 80, PixelRect(0, 60, 300, 300), listOf(hole))
        views.setFrameAndVisibleRegion(3, 10, 30, 100, 80, PixelRect(0, 60, 300, 300), listOf(hole))
        // A negative size is no size; an unknown slot is nothing.
        views.setFrame(3, 10, 30, -5, 80)
        views.setFrame(9, 0, 0, 1, 1)
        assertEquals(
            listOf(
                NativeViewRegion(PixelRect(10, 20, 100, 80)),
                NativeViewRegion(PixelRect(10, 20, 100, 80), PixelRect(0, 60, 300, 300), listOf(hole)),
                NativeViewRegion(PixelRect(10, 30, 100, 80), PixelRect(0, 60, 300, 300), listOf(hole)),
                NativeViewRegion(PixelRect(10, 30, 0, 80), PixelRect(0, 60, 300, 300), listOf(hole)),
            ),
            backend.placed.map { it.second },
        )
        assertTrue(backend.placed.all { it.first == 3 })
    }

    @Test
    fun the_same_region_twice_is_placed_once() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(1, 10L)
        val clip = PixelRect(0, 0, 50, 50)
        views.setFrameAndVisibleRegion(1, 0, 0, 100, 100, clip, emptyList())
        views.setFrameAndVisibleRegion(1, 0, 0, 100, 100, clip, emptyList())
        views.setVisibleRegion(1, clip, emptyList())
        assertEquals(listOf("attach 1 10", "place 1"), backend.calls)
    }

    @Test
    fun only_a_shown_slot_is_focused_and_a_slot_is_detached_once() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(1, 10L)
        views.attach(2, 20L)
        views.focus(1)
        views.setVisible(1, true)
        views.setVisible(1, true)
        views.focus(1)
        views.focusScene()
        views.setVisible(1, false)
        views.focus(1)
        views.detach(2)
        views.detach(2)
        views.detachAll()
        assertEquals(
            listOf(
                "attach 1 10", "attach 2 20",
                "visible 1 true", "focus 1", "scene", "visible 1 false",
                "detach 2", "detach 1",
            ),
            backend.calls,
        )
        assertEquals(emptyList(), views.attached)
        // A slot detached can be attached again under its id.
        assertTrue(views.attach(1, 10L))
    }

    @Test
    fun focus_read_from_the_platform_is_reported_once_and_given_back_when_key_again() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(1, 10L)
        views.setVisible(1, true)
        backend.answers += listOf(FocusAnswer.Slot(1), FocusAnswer.Outside, FocusAnswer.Scene, FocusAnswer.Slot(1))
        backend.calls.clear()

        assertEquals(listOf(WindowEvent.NativeViewFocusIn(1)), views.focusChanged(), "the slot took the focus")
        assertEquals(listOf(WindowEvent.NativeViewFocusOut(1)), views.focusChanged(), "the window lost it")
        assertFalse(views.isKey)
        assertEquals(1, views.focused, "the slot is remembered")
        assertEquals(emptyList(), views.focusChanged(), "key again, the focus on the top level")
        assertTrue(views.isKey)
        assertEquals(listOf("focus 1"), backend.calls, "the slot is given its focus back")
        assertEquals(listOf(WindowEvent.NativeViewFocusIn(1)), views.focusChanged(), "and has it")
        assertEquals(listOf("focus 1"), backend.calls)
    }

    @Test
    fun a_slot_that_does_not_take_its_focus_back_is_forgotten_quietly() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(1, 10L)
        views.setVisible(1, true)
        backend.answers += listOf(FocusAnswer.Slot(1), FocusAnswer.Outside, FocusAnswer.Scene, FocusAnswer.Scene)
        views.focusChanged()
        views.focusChanged()
        assertEquals(emptyList(), views.focusChanged())
        assertEquals(emptyList(), views.focusChanged(), "the focus stayed on the scene: nothing to report")
        assertNull(views.focused)
        assertTrue(views.isKey)
    }

    @Test
    fun focus_asked_for_while_the_window_is_not_key_is_remembered_and_not_sent() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend, key = false)
        views.attach(1, 10L)
        views.setVisible(1, true)
        backend.calls.clear()
        views.focus(1)
        assertEquals(1, views.focused)
        views.focusScene()
        assertNull(views.focused)
        assertEquals(emptyList(), backend.calls)
    }

    @Test
    fun hiding_or_detaching_the_focused_slot_gives_the_focus_to_the_scene_first() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(1, 10L)
        views.attach(2, 20L)
        views.setVisible(1, true)
        views.setVisible(2, true)
        backend.answers += listOf(FocusAnswer.Slot(1), FocusAnswer.Slot(2))
        views.focusChanged()
        backend.calls.clear()
        views.setVisible(1, false)
        views.focusChanged()
        views.detach(2)
        assertEquals(listOf("scene", "visible 1 false", "scene", "detach 2"), backend.calls)
    }

    @Test
    fun an_answer_naming_no_slot_of_this_window_is_the_scene() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        backend.answers += FocusAnswer.Slot(5)
        assertEquals(emptyList(), views.focusChanged())
        assertNull(views.focused)
    }

    @Test
    fun covers_is_the_shown_slots_regions() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(1, 10L)
        views.attach(2, 20L)
        views.setFrameAndVisibleRegion(
            1, 0, 0, 100, 100, PixelRect(0, 0, 100, 80), listOf(PixelRoundRect(40, 40, 20, 20)),
        )
        views.setFrame(2, 200, 0, 50, 50)
        assertFalse(views.covers(10.0, 10.0), "slot 1 is hidden")
        views.setVisible(1, true)
        assertTrue(views.covers(10.0, 10.0))
        assertFalse(views.covers(50.0, 50.0), "in the hole")
        assertFalse(views.covers(10.0, 90.0), "below the clip")
        assertFalse(views.covers(210.0, 10.0), "slot 2 is hidden")
        views.setVisible(2, true)
        assertTrue(views.covers(210.0, 10.0))
        views.detach(2)
        assertFalse(views.covers(210.0, 10.0), "slot 2 is gone")
    }

    @Test
    fun detach_all_detaches_in_the_order_attached() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(3, 30L)
        views.attach(1, 10L)
        views.attach(2, 20L)
        backend.calls.clear()
        views.detachAll()
        assertEquals(listOf("detach 3", "detach 1", "detach 2"), backend.calls)
        assertEquals(emptyList(), views.attached)
    }

    @Test
    fun the_platform_is_given_the_order_top_first() {
        val backend = FakeSlotsBackend()
        val views = NativeViewSlots(backend)
        views.attach(1, 10L)
        views.attach(2, 20L)
        assertEquals(listOf(2, 1), backend.restacks.last())
        views.setFrame(1, 0, 0, 10, 10)
        assertEquals(listOf(2, 1), backend.restacks.last(), "re-placed, still under 2")
        views.setVisible(1, true)
        assertEquals(listOf(2, 1), backend.restacks.last(), "shown, still under 2")
    }
}
