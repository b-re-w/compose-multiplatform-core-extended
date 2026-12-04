package org.thisisthepy.compose.window

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Where the platform says the keyboard focus is, as the window reads it for [NativeViewSlots.focusChanged]:
 * outside the window, in the window but in no slot (the scene), or inside slot [Slot.id].
 */
@InternalWindowApi
sealed class FocusAnswer {
    /** Another window, or another application, has the focus. */
    data object Outside : FocusAnswer()

    /** The window has the focus and no slot holds it. */
    data object Scene : FocusAnswer()

    /** A window inside slot [id] has the focus. */
    data class Slot(val id: Int) : FocusAnswer()
}

/**
 * What [NativeViewSlots] asks of one window's platform: the system calls that put a view in a
 * slot, place it, show it, focus it and take it out again. It decides nothing; the slot logic
 * has already checked the id, the handle and whether anything changed.
 */
@InternalWindowApi
interface NativeViewSlotsBackend {
    /** The handle a caller creates its view against, 0 while the window is not open. */
    val parentHandle: Long

    /** Puts the view [handle] into the window as slot [id], hidden. False where the platform refused it. */
    fun attach(id: Int, handle: Long): Boolean

    /** Where slot [id] is and what of it shows. The platform may wait for the next frame to apply it. */
    fun place(id: Int, region: NativeViewRegion)

    fun setVisible(id: Int, visible: Boolean)

    /** Gives slot [id] the keyboard. Only asked while the window has the focus and the slot is shown. */
    fun focus(id: Int)

    /** Gives the keyboard back to the scene. Only asked while the window has the focus. */
    fun focusScene()

    /** Takes slot [id] out of the window, hidden and kept for its caller. */
    fun detach(id: Int)

    /**
     * Stacks the slots in [order], top first: each slot above every slot attached before it.
     * Asked after a slot is attached, shown or placed. The platform may wait for the next frame.
     */
    fun restack(order: List<Int>)
}

/**
 * The [NativeViews] logic every platform shares, over a [backend] that makes the system calls.
 *
 * It keeps the slots in the order they were attached, with each one's frame, clip and holes
 * (empty holes dropped). It sends a region to the platform only when it changed, and focus only
 * to a shown slot. It answers [covers] for a window that has to keep a slot's pointer events
 * from the scene, and it turns what the platform says about the focus into the events to report
 * ([focusChanged], through [NativeViewFocus]).
 *
 * A platform that reports focus itself (the Win32 window does, from its C) never calls
 * [focusChanged]. Then [focused] stays null, [isKey] stays as constructed, and every [focus] and
 * [focusScene] goes straight to the backend.
 */
@InternalWindowApi
class NativeViewSlots(private val backend: NativeViewSlotsBackend, key: Boolean = true) : NativeViews {
    private class Slot {
        var region = NativeViewRegion(PixelRect(0, 0, 0, 0))
        var placed: NativeViewRegion? = null
        var visible = false
    }

    private val slots = LinkedHashMap<Int, Slot>()
    private val focus = NativeViewFocus(key)

    // Whether the window has the focus, as the platform last said. It runs ahead of
    // focus.isKey while a slot is being given its focus back after the window was activated:
    // the slot is said to have it again only once the platform says it does.
    private var key = key

    // The slot given its focus back after the window was activated, until the platform says
    // where the focus went.
    private var restoring: Int? = null

    /** The attached slots, in the order they were attached, bottom first. */
    val attached: List<Int> get() = slots.keys.toList()

    /** Whether the window has the keyboard focus, as the platform last answered [focusChanged]. */
    val isKey: Boolean get() = key

    /** The slot that has the focus, or had it when the window lost it; null for the scene. */
    val focused: Int? get() = focus.focused

    override val parentHandle: Long get() = backend.parentHandle

    override fun attach(id: Int, handle: Long): Boolean {
        if (handle == 0L || id in slots) return false
        if (!backend.attach(id, handle)) return false
        slots[id] = Slot()
        restack()
        return true
    }

    override fun setFrame(id: Int, x: Int, y: Int, width: Int, height: Int) {
        val slot = slots[id] ?: return
        slot.region = slot.region.copy(frame = PixelRect(x, y, maxOf(0, width), maxOf(0, height)))
        place(id, slot)
    }

    override fun setVisibleRegion(id: Int, clip: PixelRect?, holes: List<PixelRoundRect>) {
        val slot = slots[id] ?: return
        slot.region = slot.region.copy(clip = clip, holes = holes.filter { !it.rect.isEmpty })
        place(id, slot)
    }

    override fun setFrameAndVisibleRegion(
        id: Int,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        clip: PixelRect?,
        holes: List<PixelRoundRect>,
    ) {
        val slot = slots[id] ?: return
        slot.region = NativeViewRegion(
            PixelRect(x, y, maxOf(0, width), maxOf(0, height)),
            clip,
            holes.filter { !it.rect.isEmpty },
        )
        place(id, slot)
    }

    override fun setVisible(id: Int, visible: Boolean) {
        val slot = slots[id] ?: return
        if (slot.visible == visible) return
        if (!visible && focus.focused == id) focusScene()
        slot.visible = visible
        backend.setVisible(id, visible)
        if (visible) restack()
    }

    override fun focus(id: Int) {
        val slot = slots[id] ?: return
        if (!slot.visible) return
        // A window without the focus cannot give it to a slot. The slot is remembered, and
        // given the focus when the window has it again.
        if (key) backend.focus(id) else focus.responderChanged(id)
    }

    override fun focusScene() {
        if (key) backend.focusScene() else focus.responderChanged(null)
    }

    override fun detach(id: Int) {
        if (id !in slots) return
        if (focus.focused == id) focusScene()
        if (restoring == id) restoring = null
        slots.remove(id)
        backend.detach(id)
    }

    /** Detaches every slot, in the order they were attached. A window does this as it closes. */
    fun detachAll() {
        for (id in slots.keys.toList()) detach(id)
    }

    /**
     * Whether the window pixel ([x], [y]) shows a slot's view, so a pointer event there is the
     * view's and not the scene's: inside a shown slot's region, outside its holes.
     */
    fun covers(x: Double, y: Double): Boolean =
        slots.values.any { it.visible && it.region.contains(x, y) }

    /**
     * Takes where the platform says the focus is now, [answer], read from the system rather than
     * from what was asked, and answers the events to report. A window that reads the focus itself
     * (X11) calls it when the system said the focus may have moved; one whose system reports
     * native view focus by itself (Win32) never calls it.
     *
     * When the window has the focus again, with a shown slot remembered and the focus not in it,
     * the slot is given the focus back and nothing is reported until the platform says it has
     * it. If the next answer is the scene again, the slot is forgotten.
     */
    fun focusChanged(answer: FocusAnswer): List<WindowEvent> {
        if (answer == FocusAnswer.Outside) {
            key = false
            restoring = null
            return focus.keyChanged(false)
        }
        key = true
        // A slot the window does not hold (detached a moment ago) is the scene.
        val id = (answer as? FocusAnswer.Slot)?.id?.takeIf { it in slots }
        if (focus.isKey) return focus.responderChanged(id)
        if (id == null) {
            val remembered = focus.focused
            if (remembered != null && remembered != restoring && slots[remembered]?.visible == true) {
                restoring = remembered
                backend.focus(remembered)
                return emptyList()
            }
        }
        restoring = null
        // Not key yet, so this is recorded and not reported; becoming key reports it once.
        focus.responderChanged(id)
        return focus.keyChanged(true)
    }

    private fun place(id: Int, slot: Slot) {
        if (slot.region == slot.placed) return
        slot.placed = slot.region
        backend.place(id, slot.region)
        restack()
    }

    private fun restack() = backend.restack(slots.keys.reversed())
}

/**
 * The pixels this region shows, as rectangles relative to [NativeViewRegion.bounds]'s top left:
 * the bounds less every hole. No two overlap, and together they are exactly the pixels whose
 * centre [NativeViewRegion.contains] holds, so a rounded hole is cut one span per pixel row of
 * each corner's arc. Rows that are cut alike are one band. Empty when nothing shows; the bounds
 * alone when no hole meets them.
 */
@InternalWindowApi
fun NativeViewRegion.visibleRects(): List<PixelRect> {
    val bounds = bounds
    if (bounds.isEmpty) return emptyList()
    val cutting = holes.filter { it.rect.intersects(bounds) }
    if (cutting.isEmpty()) return listOf(PixelRect(0, 0, bounds.width, bounds.height))

    val rects = ArrayList<PixelRect>()
    // The spans of the band being built, as start and end columns (end excluded), and its top row.
    var band = emptyList<Int>()
    var bandTop = bounds.y
    for (row in bounds.y..bounds.bottom) {
        val spans = if (row < bounds.bottom) visibleSpans(bounds, cutting, row) else emptyList()
        if (row < bounds.bottom && spans == band) continue
        for (index in band.indices step 2) {
            rects += PixelRect(band[index] - bounds.x, bandTop - bounds.y, band[index + 1] - band[index], row - bandTop)
        }
        band = spans
        bandTop = row
    }
    return rects
}

/** The columns of [row] inside [bounds] that no hole covers, as start and end pairs (end excluded). */
private fun visibleSpans(bounds: PixelRect, holes: List<PixelRoundRect>, row: Int): List<Int> {
    val cuts = ArrayList<Int>()
    for (hole in holes) {
        val span = holeSpan(hole, row) ?: continue
        cuts += maxOf(span.first, bounds.x)
        cuts += minOf(span.last + 1, bounds.right)
    }
    val order = (0 until cuts.size / 2).sortedBy { cuts[it * 2] }
    val spans = ArrayList<Int>()
    var from = bounds.x
    for (index in order) {
        val start = cuts[index * 2]
        val end = cuts[index * 2 + 1]
        if (end <= start) continue
        if (start > from) {
            spans += from
            spans += start
        }
        if (end > from) from = end
    }
    if (from < bounds.right) {
        spans += from
        spans += bounds.right
    }
    return spans
}

/**
 * The columns of [row] whose pixel centre [hole] contains, or null for none. A row of a rounded
 * rectangle is one run of columns, so the run is estimated from the arc and then settled with
 * [PixelRoundRect.contains] itself, which keeps the two in agreement to the pixel.
 */
private fun holeSpan(hole: PixelRoundRect, row: Int): IntRange? {
    val rect = hole.rect
    if (rect.isEmpty || row < rect.y || row >= rect.bottom) return null
    val cy = row + 0.5
    var first = rect.x
    var last = rect.right - 1
    val r = hole.radius.toDouble()
    val arcCentre = when {
        r <= 0.0 -> null
        cy < rect.y + r -> rect.y + r
        cy > rect.bottom - r -> rect.bottom - r
        else -> null
    }
    if (arcCentre != null) {
        val dy = cy - arcCentre
        val half = sqrt(maxOf(0.0, r * r - dy * dy))
        first = maxOf(first, floor(rect.x + r - half - 0.5).toInt())
        last = minOf(last, ceil(rect.right - r + half - 0.5).toInt())
        while (first <= last && !hole.contains(first + 0.5, cy)) first++
        while (last >= first && !hole.contains(last + 0.5, cy)) last--
        if (first > last) return null
        while (first > rect.x && hole.contains(first - 0.5, cy)) first--
        while (last < rect.right - 1 && hole.contains(last + 1.5, cy)) last++
    }
    return first..last
}
