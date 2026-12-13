package org.thisisthepy.compose.window

/** `NSEventPhase`, as NSEvent.h numbers it: the `phase` and `momentumPhase` of a scroll. */
object AppKitPhase {
    const val NONE = 0
    const val BEGAN = 1
    const val STATIONARY = 2
    const val CHANGED = 4
    const val ENDED = 8
    const val CANCELLED = 16
    const val MAY_BEGIN = 32
}

/** One record a `scrollWheel:` becomes: a [WindowEvent] kind and its [x], [y]. */
data class AppKitScrollStep(val kind: Int, val x: Float, val y: Float)

/** What [appKitScroll] made of one event: whether a pan is open after it, and its records. */
data class AppKitScrollSteps(val panning: Boolean, val steps: List<AppKitScrollStep>)

/**
 * One `scrollWheel:` event as records, the decision both macOS windows share (#401,
 * docs/trackpad-pan.md, "macOS"). Pure: whether a pan is open goes in as [panning] and comes
 * out in the answer.
 *
 * [deltaX] and [deltaY] are `scrollingDeltaX`/`scrollingDeltaY` as AppKit gives them; they are
 * negated, as for [WindowEvent.SCROLL], so a pan has the sign of a scroll. [scale] is the
 * window's `backingScaleFactor`, the factor a pointer's place is given.
 *
 * Rows, in order (P is [panning]):
 * 1, 2. Momentum (`momentumPhase` not NONE) is never a scroll: nothing, or the [WindowEvent.PAN_END]
 *    of a pan whose `Ended` was lost. Compose flings on the lift instead.
 * 3, 4. No phase: a wheel, [WindowEvent.SCROLL] in lines (points / 10 for a precise device).
 * 5. MayBegin (fingers resting): nothing.
 * 6, 7. Began: [WindowEvent.PAN_START] (after a [WindowEvent.PAN_END] if P), then a move.
 * 8, 9. Changed or Stationary: a move (after a start if not P, a Began this view did not hear).
 * 10, 11. Ended or Cancelled: a move and [WindowEvent.PAN_END] if P, else nothing.
 *
 * A move is in scene pixels, `d × scale` for a precise delta and `d × 10 × scale` for a delta
 * in lines (AppKit counts a line as ten points), and is left out when it is zero.
 */
fun appKitScroll(
    panning: Boolean,
    phase: Int,
    momentumPhase: Int,
    precise: Boolean,
    deltaX: Double,
    deltaY: Double,
    scale: Double,
): AppKitScrollSteps {
    // + 0f: AppKit's zero travel negated is -0, which a Float record tells apart from 0.
    val dx = -deltaX
    val dy = -deltaY
    if (momentumPhase != AppKitPhase.NONE) {
        return AppKitScrollSteps(false, if (panning) listOf(END) else emptyList())
    }
    if (phase == AppKitPhase.NONE) {
        val divisor = if (precise) 10.0 else 1.0
        return AppKitScrollSteps(
            panning,
            listOf(AppKitScrollStep(WindowEvent.SCROLL, (dx / divisor).toFloat() + 0f, (dy / divisor).toFloat() + 0f)),
        )
    }
    val pixels = scale * (if (precise) 1.0 else 10.0)
    val steps = ArrayList<AppKitScrollStep>(3)
    fun move() {
        val x = (dx * pixels).toFloat() + 0f
        val y = (dy * pixels).toFloat() + 0f
        if (x != 0f || y != 0f) steps += AppKitScrollStep(WindowEvent.PAN_MOVE, x, y)
    }
    return when (phase) {
        AppKitPhase.BEGAN -> {
            if (panning) steps += END
            steps += START
            move()
            AppKitScrollSteps(true, steps)
        }
        AppKitPhase.CHANGED, AppKitPhase.STATIONARY -> {
            if (!panning) steps += START
            move()
            AppKitScrollSteps(true, steps)
        }
        AppKitPhase.ENDED, AppKitPhase.CANCELLED -> {
            if (panning) {
                move()
                steps += END
            }
            AppKitScrollSteps(false, steps)
        }
        // MayBegin, and a phase AppKit may add later.
        else -> AppKitScrollSteps(panning, emptyList())
    }
}

private val START = AppKitScrollStep(WindowEvent.PAN_START, 0f, 0f)
private val END = AppKitScrollStep(WindowEvent.PAN_END, 0f, 0f)

/**
 * Whether a trackpad pan is open in one view, and [appKitScroll] turned into [WindowEvent]s for
 * it. Both macOS windows keep one per view: the Kotlin/Native window calls [heard] from
 * `scrollWheel:`, and the GraalVM window from the raw record its queue holds. [clear] runs when
 * the view's window closes.
 */
class AppKitScrollGesture {
    var panning: Boolean = false
        private set

    /** The records one `scrollWheel:` sends, with the event's [buttons], [modifiers] and time. */
    fun heard(
        phase: Int,
        momentumPhase: Int,
        precise: Boolean,
        deltaX: Double,
        deltaY: Double,
        scale: Double,
        buttons: Int,
        modifiers: Int,
        timeMillis: Long,
    ): List<WindowEvent> {
        val result = appKitScroll(panning, phase, momentumPhase, precise, deltaX, deltaY, scale)
        panning = result.panning
        return result.steps.map { step ->
            WindowEvent(
                kind = step.kind,
                x = step.x,
                y = step.y,
                buttons = buttons,
                modifiers = modifiers,
                keyCode = 0,
                codePoint = 0,
                text = "",
                timeMillis = timeMillis,
            )
        }
    }

    /** Forgets an open pan, without an end: nothing is left to hear it. */
    fun clear() {
        panning = false
    }
}
