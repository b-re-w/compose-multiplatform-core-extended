package org.thisisthepy.compose.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp

/**
 * The contract every design system in this project implements.
 *
 * A caller names a role. The design system answers with pixels. That direction is the
 * whole point of the split: a widget never says "blue" or "8dp corner", it says
 * `ColorRole.Primary` and `ShapeRole.Medium`, so the same widget code draws a Material
 * button, a Cupertino one and a Fluent one without knowing that any of them exist.
 *
 * The answer has two halves. This interface holds the tokens: the values a role resolves
 * to. [rules] holds how a component is put together from them. They are apart because an
 * application may replace a token, a brand colour for the accent, and still want the
 * system's own button, so the rules read their colours from a [DesignTheme] rather than
 * from here.
 *
 * Adding a design system therefore means writing one more implementation of this interface
 * and of [ComponentRules]. It does not mean touching a widget.
 *
 * The tokens are resolved for one colour scheme. Light and dark are two instances, not a
 * flag threaded through every call, because a design system is free to change more than
 * colours between them. The rules are one object for both, and read [DesignTheme.dark]
 * where the scheme changes how something is built.
 */
@Immutable
interface DesignSystem {

    val id: DesignSystemId

    /** True when this instance resolves its roles for a dark scheme. */
    val isDark: Boolean

    /** How this system builds each component out of a theme's tokens. */
    val rules: ComponentRules

    fun color(role: ColorRole): Color

    fun type(role: TypeRole): TextStyle

    fun shape(role: ShapeRole): Shape

    fun space(role: SpaceRole): Dp
}
