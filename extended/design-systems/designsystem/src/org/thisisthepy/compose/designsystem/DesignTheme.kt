package org.thisisthepy.compose.designsystem

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp

/**
 * What [ComponentRules] read their values from.
 *
 * An interface, so a toolkit that resolves its own themes, with an application's colours or
 * tokens of its own, hands that theme to the rules directly instead of copying it into a
 * type from here. [SystemTheme] is the one for a design system as it stands.
 */
@Stable
interface DesignTheme {

    /** The rules of the system this theme belongs to. */
    val rules: ComponentRules

    /** True when the roles are resolved for a dark scheme. */
    val dark: Boolean

    /**
     * How wide the window is.
     *
     * Read only by the answers that depend on it. In a composition the reading is what makes
     * a caller follow the window, so a rule that does not need the width does not ask.
     */
    val widthClass: WidthClass

    /** Where the application runs, for the answers a system gives differently per platform. */
    val platform: HostPlatform

    /**
     * Whether the window itself is translucent, so a surface drawn on it can let the desktop
     * through. False means every surface has to cover what is behind the window.
     */
    val windowBackdrop: Boolean

    fun color(role: ColorRole): Color

    fun shape(role: ShapeRole): Shape

    fun space(role: SpaceRole): Dp

    /** How text of this role is set: its size, weight, line height, tracking and family. */
    fun textStyle(role: TypeRole): TextStyle
}

/**
 * A design system as a theme, with whatever the application replaced in it.
 *
 * [widthClassOf] is asked each time rather than read once, so a theme does not have to be
 * rebuilt, and everything reading it recomposed, when a window changes its class.
 *
 * [applicationColor] answers the roles an application named a colour of its own for, and null
 * for the ones it left to the system.
 */
@Stable
class SystemTheme(
    val system: DesignSystem,
    override val platform: HostPlatform = HostPlatform.Unknown,
    override val windowBackdrop: Boolean = false,
    private val widthClassOf: () -> WidthClass = { WidthClass.Compact },
    private val applicationColor: (ColorRole) -> Color? = { null },
) : DesignTheme {

    override val rules: ComponentRules get() = system.rules

    override val dark: Boolean get() = system.isDark

    override val widthClass: WidthClass get() = widthClassOf()

    /**
     * The application's colour, then the one this system's rules choose by the window's width,
     * then the system's token.
     */
    override fun color(role: ColorRole): Color =
        applicationColor(role)
            ?: rules.color(role, dark, widthClassOf)
            ?: system.color(role)

    override fun shape(role: ShapeRole): Shape = system.shape(role)

    override fun space(role: SpaceRole): Dp = system.space(role)

    override fun textStyle(role: TypeRole): TextStyle = system.type(role)
}

/** The theme in effect here. */
val LocalDesignTheme = staticCompositionLocalOf<DesignTheme> {
    error(
        "No design theme is in scope. Wrap this content in AdaptiveTheme, or provide " +
            "LocalDesignTheme with the theme it should be drawn in.",
    )
}
