package org.thisisthepy.compose.cupertino

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.ComponentRules
import org.thisisthepy.compose.designsystem.DesignSystem
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.ShapeRole
import org.thisisthepy.compose.designsystem.SpaceRole
import org.thisisthepy.compose.designsystem.TypeRole
import org.thisisthepy.compose.liquidglass.ContinuousCornerShape

/**
 * Apple's flat design language, the one before macOS 26 and iOS 26.
 *
 * Four things separate this from the other systems here, and none of them is a colour
 * choice.
 *
 * Corners are continuous rather than circular, so the curvature rises out of the straight
 * edge instead of starting abruptly at a tangent point. An element nested inside a
 * container gets a radius cut for that container rather than a radius of its own, which
 * is why the corner ladder is only half the story and [org.thisisthepy.compose.liquidglass.inset]
 * is the other half.
 *
 * Bars are a material, not a fill: translucent, with the application's content underneath
 * showing through. The limit is worth stating rather than glossing: Compose cannot sample
 * what is behind the window, so the material reflects what this application drew and nothing
 * else.
 *
 * Pressing dims. There is no ripple anywhere in this system.
 *
 * Raising a surface casts a wide soft shadow and changes nothing else. Apple never tints
 * a raised surface the way Material does, and never draws Fluent's lit hairline along the
 * top of a card.
 *
 * This is the flat language. What macOS 26 and iOS 26 draw is
 * [org.thisisthepy.compose.liquidglass.LiquidGlassDesignSystem].
 */
@Immutable
class CupertinoDesignSystem private constructor(
    private val palette: CupertinoPalette,
    override val isDark: Boolean,
) : DesignSystem {

    override val id: DesignSystemId = DesignSystemId.Cupertino

    override val rules: ComponentRules get() = CupertinoRules

    override fun color(role: ColorRole): Color = when (role) {
        ColorRole.Primary -> palette.accent
        ColorRole.OnPrimary -> palette.onAccent
        ColorRole.Secondary -> palette.accentSecondary
        ColorRole.OnSecondary -> palette.onAccentSecondary
        ColorRole.Surface -> palette.surface
        ColorRole.OnSurface -> palette.label
        ColorRole.SurfaceVariant -> palette.surfaceVariant
        ColorRole.OnSurfaceVariant -> palette.labelSecondary
        ColorRole.Background -> palette.canvas
        ColorRole.OnBackground -> palette.label
        ColorRole.Outline -> palette.separator
        ColorRole.OutlineVariant -> palette.separatorFaint
        ColorRole.Error -> palette.danger
        ColorRole.OnError -> palette.onDanger
        // A grouped box on the grouped page is the plain reading surface, and what makes
        // it a panel is that the page underneath it is not.
        ColorRole.SurfaceContainer -> palette.surface
        ColorRole.Tertiary -> palette.accentTertiary
        ColorRole.OnTertiary -> palette.onAccentTertiary
        ColorRole.PrimaryContainer -> palette.accentContainer
        ColorRole.OnPrimaryContainer -> palette.onAccentContainer
        ColorRole.SecondaryContainer -> palette.accentSecondaryContainer
        ColorRole.OnSecondaryContainer -> palette.onAccentSecondaryContainer
        ColorRole.TertiaryContainer -> palette.accentTertiaryContainer
        ColorRole.OnTertiaryContainer -> palette.onAccentTertiaryContainer
        // Code colours, the same values compose-rust's token table holds.
        ColorRole.SyntaxKeyword,
        ColorRole.SyntaxString,
        ColorRole.SyntaxComment,
        ColorRole.SyntaxNumber,
        ColorRole.SyntaxConstant,
        ColorRole.SyntaxType,
        ColorRole.SyntaxFunction,
        ColorRole.SyntaxVariable,
        ColorRole.SyntaxProperty,
        ColorRole.SyntaxOperator,
        ColorRole.SyntaxPunctuation,
        ColorRole.SyntaxTag,
        ColorRole.SyntaxAttribute,
        ColorRole.SyntaxEscape,
        ColorRole.SyntaxMacro,
        ColorRole.DiffAdded,
        ColorRole.DiffRemoved,
        ColorRole.DiffModified,
        ColorRole.DiffAddedContainer,
        ColorRole.DiffRemovedContainer,
        ColorRole.DiffAddedEmphasis,
        ColorRole.DiffRemovedEmphasis,
        ColorRole.HoverHighlight,
        ColorRole.StackFrameHighlight,
        ColorRole.FocusedStackFrameHighlight,
        -> codeColor(role, isDark)
    }

    /**
     * The San Francisco text styles, by their Apple names, at the sizes Dynamic Type
     * publishes for its default setting.
     *
     * Font resources do not cross this library's boundary, so these ask for the platform
     * default face, which is San Francisco on Apple platforms and the nearest neutral
     * grotesque elsewhere. What can be carried without the font file is the part that
     * makes a paragraph look like Apple's rather than Google's or Microsoft's: the metrics,
     * and the tracking, which is open at title sizes and tight at reading sizes.
     */
    override fun type(role: TypeRole): TextStyle = when (role) {
        // Large Title, in the bold a navigation bar sets it in.
        TypeRole.Display -> style(34.sp, 41.sp, FontWeight.Bold, 0.37.sp)
        // Title 1.
        TypeRole.Headline -> style(28.sp, 34.sp, FontWeight.Normal, 0.36.sp)
        // Title 2.
        TypeRole.Title -> style(22.sp, 28.sp, FontWeight.Normal, 0.35.sp)
        // Headline, which is Body in semibold. Apple's naming puts Headline below the
        // titles for exactly this reason: it is an emphasis, not a size.
        TypeRole.Subtitle -> style(17.sp, 22.sp, FontWeight.SemiBold, (-0.41).sp)
        TypeRole.Body -> style(17.sp, 22.sp, FontWeight.Normal, (-0.41).sp)
        TypeRole.BodyStrong -> style(17.sp, 22.sp, FontWeight.SemiBold, (-0.41).sp)
        // Subheadline, the size a control is labelled at.
        TypeRole.Label -> style(15.sp, 20.sp, FontWeight.Normal, (-0.24).sp)
        // Caption 1. SF stops tightening here.
        TypeRole.Caption -> style(12.sp, 16.sp, FontWeight.Normal, 0.sp)
        // SF Mono has no step of its own in the ramp. Subheadline's metrics are where it
        // looks as large as the body text around it.
        TypeRole.Mono -> style(15.sp, 20.sp, FontWeight.Normal, 0.sp, FontFamily.Monospace)
    }

    /**
     * Continuous corners at every step, which is the point.
     *
     * A caller that needs an element to stay concentric with its container asks for the
     * container's shape and insets it, rather than picking a smaller step off this
     * ladder: two steps of a ladder are concentric only by coincidence, and the
     * coincidence breaks the moment the inset changes.
     */
    override fun shape(role: ShapeRole): Shape = when (role) {
        ShapeRole.None -> RectangleShape
        ShapeRole.ExtraSmall -> ContinuousCornerShape(4.dp)
        ShapeRole.Small -> ContinuousCornerShape(8.dp)
        // The radius of a standard control and of a grouped table section.
        ShapeRole.Medium -> ContinuousCornerShape(10.dp)
        // A sheet or a card.
        ShapeRole.Large -> ContinuousCornerShape(14.dp)
        // A true half circle at each end. Apple draws a pill and a round key with circular
        // arcs, and a continuous corner this deep would flatten them.
        ShapeRole.Full -> RoundedCornerShape(percent = 50)
    }

    /**
     * Apple's spacing, which is looser than Fluent's and lands on a different grid from
     * Material's. The standard content inset on both platforms is 16, and the gap between
     * grouped sections is 20, so those two sit next to each other in the middle of the
     * ladder rather than a step apart.
     */
    override fun space(role: SpaceRole): Dp = when (role) {
        SpaceRole.None -> 0.dp
        SpaceRole.Xs -> 4.dp
        SpaceRole.Sm -> 8.dp
        SpaceRole.Md -> 16.dp
        SpaceRole.Lg -> 20.dp
        SpaceRole.Xl -> 32.dp
        SpaceRole.Xxl -> 44.dp
    }

    companion object {
        val Light: CupertinoDesignSystem =
            CupertinoDesignSystem(CupertinoPalette.Light, isDark = false)
        val Dark: CupertinoDesignSystem =
            CupertinoDesignSystem(CupertinoPalette.Dark, isDark = true)
    }
}

private fun style(
    size: TextUnit,
    lineHeight: TextUnit,
    weight: FontWeight,
    tracking: TextUnit,
    family: FontFamily? = null,
): TextStyle = TextStyle(
    fontSize = size,
    lineHeight = lineHeight,
    fontWeight = weight,
    fontFamily = family,
    letterSpacing = tracking,
)

/**
 * The code colours, after Xcode's Default (Light) and Default (Dark), moved in tone where a
 * value missed 4.5:1 on the panel. Unverified: Xcode's themes are not published as files, so
 * these need checking against Xcode itself. The same values as compose-rust's token table, so
 * a code block reads the same through either.
 */
private val LIGHT_CODE: Map<ColorRole, Color> = mapOf(
    ColorRole.SyntaxKeyword to Color(0xFF9B2393),
    ColorRole.SyntaxString to Color(0xFFC41A16),
    ColorRole.SyntaxComment to Color(0xFF5D6C79),
    ColorRole.SyntaxNumber to Color(0xFF1C00CF),
    ColorRole.SyntaxConstant to Color(0xFF6C36A9),
    ColorRole.SyntaxType to Color(0xFF3900A0),
    ColorRole.SyntaxFunction to Color(0xFF326D74),
    ColorRole.SyntaxVariable to Color(0xFF000000),
    ColorRole.SyntaxProperty to Color(0xFF326D74),
    ColorRole.SyntaxOperator to Color(0xFF000000),
    ColorRole.SyntaxPunctuation to Color(0xFF000000),
    ColorRole.SyntaxTag to Color(0xFF0B4F79),
    ColorRole.SyntaxAttribute to Color(0xFF815F03),
    ColorRole.SyntaxEscape to Color(0xFF1C00CF),
    ColorRole.SyntaxMacro to Color(0xFF643820),
    ColorRole.DiffAdded to Color(0xFF087A2F),
    ColorRole.DiffRemoved to Color(0xFFCE0014),
    ColorRole.DiffModified to Color(0xFF007AFF),
    ColorRole.DiffAddedContainer to Color(0xFFE1EFE6),
    ColorRole.DiffRemovedContainer to Color(0xFFF9E0E3),
    ColorRole.DiffAddedEmphasis to Color(0xFFB5D7C1),
    ColorRole.DiffRemovedEmphasis to Color(0xFFF0B3B9),
    ColorRole.HoverHighlight to Color(0x26007AFF),
    ColorRole.StackFrameHighlight to Color(0x33FFFF66),
    ColorRole.FocusedStackFrameHighlight to Color(0x73CEE7CE),
)

private val DARK_CODE: Map<ColorRole, Color> = mapOf(
    ColorRole.SyntaxKeyword to Color(0xFFFC5FA3),
    ColorRole.SyntaxString to Color(0xFFFC6A5D),
    ColorRole.SyntaxComment to Color(0xFF798693),
    ColorRole.SyntaxNumber to Color(0xFFD0BF69),
    ColorRole.SyntaxConstant to Color(0xFFA167E6),
    ColorRole.SyntaxType to Color(0xFFD0A8FF),
    ColorRole.SyntaxFunction to Color(0xFF67B7A4),
    ColorRole.SyntaxVariable to Color(0xFFDFDFE0),
    ColorRole.SyntaxProperty to Color(0xFF67B7A4),
    ColorRole.SyntaxOperator to Color(0xFFDFDFE0),
    ColorRole.SyntaxPunctuation to Color(0xFFDFDFE0),
    ColorRole.SyntaxTag to Color(0xFF5DD8FF),
    ColorRole.SyntaxAttribute to Color(0xFFBF8555),
    ColorRole.SyntaxEscape to Color(0xFFD0BF69),
    ColorRole.SyntaxMacro to Color(0xFFFD8F3F),
    ColorRole.DiffAdded to Color(0xFF30D158),
    ColorRole.DiffRemoved to Color(0xFFFF6E66),
    ColorRole.DiffModified to Color(0xFF0A84FF),
    ColorRole.DiffAddedContainer to Color(0xFF20402A),
    ColorRole.DiffRemovedContainer to Color(0xFF492C2C),
    ColorRole.DiffAddedEmphasis to Color(0xFF246435),
    ColorRole.DiffRemovedEmphasis to Color(0xFF773D3B),
    ColorRole.HoverHighlight to Color(0x400A84FF),
    ColorRole.StackFrameHighlight to Color(0x33FFFF00),
    ColorRole.FocusedStackFrameHighlight to Color(0x4D7ABD7A),
)

private fun codeColor(role: ColorRole, dark: Boolean): Color =
    (if (dark) DARK_CODE else LIGHT_CODE).getValue(role)
