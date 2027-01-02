package org.thisisthepy.compose.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp

/**
 * The colours and size the application asked a Switch, Slider, Checkbox or RadioButton to
 * draw with.
 *
 * Every slot is null until the application set it, and a slot that is null keeps what the design
 * system draws. A look with nothing in it changes nothing, which is how a control that
 * sends none of these properties stays exactly as it was.
 */
class ControlLook(
    /** The track of a Switch, or the part of a Slider's track that is not filled. */
    val track: Color? = null,
    /** The travelling thumb of a Switch or a Slider. */
    val thumb: Color? = null,
    /** The filled part of a Slider's track. */
    val activeTrack: Color? = null,
    /** The box of a checked Checkbox, or a RadioButton's ring. */
    val container: Color? = null,
    /** The check mark, or a RadioButton's dot. */
    val check: Color? = null,
    /** A Switch's width, or a Checkbox's side or a RadioButton's diameter. */
    val width: Dp? = null,
    /** A Switch's height. */
    val height: Dp? = null,
    /** The corner shape the node asked for, or null where the design system's applies. */
    val shape: Shape? = null,
    /** A Slider thumb's diameter. The track and the area that takes presses keep theirs. */
    val thumbSize: Dp? = null,
    /** A Checkbox's border, in every state alike. */
    val outline: Color? = null,
    /**
     * How high a Switch lifts its thumb: the shadow under it. Zero is no shadow, and null is
     * the design system's, which is no shadow in every system today.
     */
    val thumbElevation: Dp? = null,
    /** The width of the line around a Switch's track, zero for none, or null for the design system's. */
    val trackBorderWidth: Dp? = null,
    /** The colour of that line. Set whenever [trackBorderWidth] is. */
    val trackBorder: Color? = null,
    /** The width of a Checkbox's border in every state, zero for none, or null for the design system's. */
    val outlineWidth: Dp? = null,
    /** Whether a mixed Checkbox is filled, or null for filled, which is the default. */
    val mixedFill: Boolean? = null,
    /** The bar a mixed Checkbox draws, or null for the design system's. */
    val mixedBar: MixedBar? = null,
) {
    /**
     * Whether a toggle has to be drawn from this look rather than by default.
     *
     * A Checkbox's corner shape counts as well as its colours and size: a library that draws
     * its own box has no shape to take, so a box the application rounded is drawn here too.
     */
    fun appliesTo(role: ToggleRole): Boolean = when (role) {
        ToggleRole.Switch -> track != null || thumb != null || width != null || height != null ||
            thumbElevation != null || trackBorderWidth != null
        ToggleRole.Checkbox -> container != null || check != null || width != null || outline != null || shape != null ||
            outlineWidth != null || mixedFill != null || mixedBar != null
        ToggleRole.RadioButton -> container != null || check != null || width != null
    }

    companion object {
        val None = ControlLook()
    }
}

/**
 * The bar a mixed Checkbox draws: [thickness] tall, [inset] in from the inner edge of the
 * border on the left and the right, centred vertically, with corners of [radius].
 */
class MixedBar(val thickness: Dp, val inset: Dp, val radius: Dp) {
    override fun equals(other: Any?): Boolean =
        other is MixedBar && other.thickness == thickness && other.inset == inset && other.radius == radius

    override fun hashCode(): Int = (thickness.hashCode() * 31 + inset.hashCode()) * 31 + radius.hashCode()
}
