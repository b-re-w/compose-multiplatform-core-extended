package org.thisisthepy.compose.liquidglass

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

/**
 * Apple's current language, the one macOS 26 and iOS 26 draw.
 *
 * It shares its system colours with the flat Cupertino language, because those did not
 * change. What changed is what a surface is made of, how deep a corner is cut and how far a
 * control is allowed to float. Most of that is in [LiquidGlassRules]; what a token can carry
 * is the page colour, the heavier labels, the deeper corners and the wider spacing below.
 */
@Immutable
class LiquidGlassDesignSystem private constructor(
    override val isDark: Boolean,
) : DesignSystem {

    override val id: DesignSystemId = DesignSystemId.LiquidGlass

    override val rules: ComponentRules get() = LiquidGlassRules

    override fun color(role: ColorRole): Color = if (isDark) darkColor(role) else lightColor(role)

    private fun lightColor(role: ColorRole): Color = when (role) {
        ColorRole.Primary -> Color(0xFF007AFF)
        ColorRole.OnPrimary -> Color(0xFFFFFFFF)
        ColorRole.Secondary -> Color(0xFF5856D6)
        ColorRole.OnSecondary -> Color(0xFFFFFFFF)
        ColorRole.Surface -> Color(0xFFFFFFFF)
        ColorRole.OnSurface -> Color(0xFF000000)
        ColorRole.SurfaceVariant -> Color(0xFFE9E9EB)
        ColorRole.OnSurfaceVariant -> Color(0xFF3C3C43)
        // The page is the document, not a grey well for it to sit in. That is the sharpest
        // difference from the flat language, where the grouped page is grey: here the
        // separation comes from the material a panel is made of.
        ColorRole.Background -> Color(0xFFFFFFFF)
        ColorRole.OnBackground -> Color(0xFF000000)
        ColorRole.Outline -> Color(0xFFC6C6C8)
        ColorRole.OutlineVariant -> Color(0xFFE5E5EA)
        ColorRole.Error -> Color(0xFFFF3B30)
        ColorRole.OnError -> Color(0xFFFFFFFF)
        // A panel has to lift off a page that is already white, so this is the lightest
        // system grey rather than another white.
        ColorRole.SurfaceContainer -> Color(0xFFF2F2F7)
        ColorRole.Tertiary -> Color(0xFFAF52DE)
        ColorRole.OnTertiary -> Color(0xFFFFFFFF)
        ColorRole.PrimaryContainer -> Color(0xFFD6E4FF)
        ColorRole.OnPrimaryContainer -> Color(0xFF003070)
        ColorRole.SecondaryContainer -> Color(0xFFE2E0FF)
        ColorRole.OnSecondaryContainer -> Color(0xFF2A1B70)
        ColorRole.TertiaryContainer -> Color(0xFFF3DDFB)
        ColorRole.OnTertiaryContainer -> Color(0xFF3D0B52)
        // Code colours, after Xcode as Cupertino's are. The panel is a step greyer here, so
        // the diff inks are moved further in tone and their backgrounds resolve differently.
        ColorRole.SyntaxKeyword -> Color(0xFF9B2393)
        ColorRole.SyntaxString -> Color(0xFFC41A16)
        ColorRole.SyntaxComment -> Color(0xFF5D6C79)
        ColorRole.SyntaxNumber -> Color(0xFF1C00CF)
        ColorRole.SyntaxConstant -> Color(0xFF6C36A9)
        ColorRole.SyntaxType -> Color(0xFF3900A0)
        ColorRole.SyntaxFunction -> Color(0xFF326D74)
        ColorRole.SyntaxVariable -> Color(0xFF000000)
        ColorRole.SyntaxProperty -> Color(0xFF326D74)
        ColorRole.SyntaxOperator -> Color(0xFF000000)
        ColorRole.SyntaxPunctuation -> Color(0xFF000000)
        ColorRole.SyntaxTag -> Color(0xFF0B4F79)
        ColorRole.SyntaxAttribute -> Color(0xFF815F03)
        ColorRole.SyntaxEscape -> Color(0xFF1C00CF)
        ColorRole.SyntaxMacro -> Color(0xFF643820)
        ColorRole.DiffAdded -> Color(0xFF00722A)
        ColorRole.DiffRemoved -> Color(0xFFC40012)
        ColorRole.DiffModified -> Color(0xFF007AFF)
        ColorRole.DiffAddedContainer -> Color(0xFFD5E3DE)
        ColorRole.DiffRemovedContainer -> Color(0xFFECD5DC)
        ColorRole.DiffAddedEmphasis -> Color(0xFFA9CCB9)
        ColorRole.DiffRemovedEmphasis -> Color(0xFFE4A9B2)
        // The accent at the strength Code-OSS lays its own hover highlight.
        ColorRole.HoverHighlight -> Color(0x26007AFF)
        ColorRole.StackFrameHighlight -> Color(0x33FFFF66)
        ColorRole.FocusedStackFrameHighlight -> Color(0x73CEE7CE)
    }

    private fun darkColor(role: ColorRole): Color = when (role) {
        ColorRole.Primary -> Color(0xFF0A84FF)
        ColorRole.OnPrimary -> Color(0xFFFFFFFF)
        ColorRole.Secondary -> Color(0xFF5E5CE6)
        ColorRole.OnSecondary -> Color(0xFFFFFFFF)
        ColorRole.Surface -> Color(0xFF1C1C1E)
        ColorRole.OnSurface -> Color(0xFFFFFFFF)
        ColorRole.SurfaceVariant -> Color(0xFF2C2C2E)
        ColorRole.OnSurfaceVariant -> Color(0xFFEBEBF5)
        // Pure black, which is right on a phone. The rules answer a desktop window with the
        // darkest system grey instead, which is the other value Apple gives this role.
        ColorRole.Background -> Color(0xFF000000)
        ColorRole.OnBackground -> Color(0xFFFFFFFF)
        ColorRole.Outline -> Color(0xFF38383A)
        ColorRole.OutlineVariant -> Color(0xFF48484A)
        ColorRole.Error -> Color(0xFFFF453A)
        ColorRole.OnError -> Color(0xFFFFFFFF)
        ColorRole.SurfaceContainer -> Color(0xFF1C1C1E)
        ColorRole.Tertiary -> Color(0xFFBF5AF2)
        ColorRole.OnTertiary -> Color(0xFFFFFFFF)
        ColorRole.PrimaryContainer -> Color(0xFF0A2D52)
        ColorRole.OnPrimaryContainer -> Color(0xFFCFE3FF)
        ColorRole.SecondaryContainer -> Color(0xFF262663)
        ColorRole.OnSecondaryContainer -> Color(0xFFDEDCFF)
        ColorRole.TertiaryContainer -> Color(0xFF3F1A52)
        ColorRole.OnTertiaryContainer -> Color(0xFFF1D9FA)
        ColorRole.SyntaxKeyword -> Color(0xFFFC5FA3)
        ColorRole.SyntaxString -> Color(0xFFFC6A5D)
        ColorRole.SyntaxComment -> Color(0xFF798693)
        ColorRole.SyntaxNumber -> Color(0xFFD0BF69)
        ColorRole.SyntaxConstant -> Color(0xFFA167E6)
        ColorRole.SyntaxType -> Color(0xFFD0A8FF)
        ColorRole.SyntaxFunction -> Color(0xFF67B7A4)
        ColorRole.SyntaxVariable -> Color(0xFFDFDFE0)
        ColorRole.SyntaxProperty -> Color(0xFF67B7A4)
        ColorRole.SyntaxOperator -> Color(0xFFDFDFE0)
        ColorRole.SyntaxPunctuation -> Color(0xFFDFDFE0)
        ColorRole.SyntaxTag -> Color(0xFF5DD8FF)
        ColorRole.SyntaxAttribute -> Color(0xFFBF8555)
        ColorRole.SyntaxEscape -> Color(0xFFD0BF69)
        ColorRole.SyntaxMacro -> Color(0xFFFD8F3F)
        ColorRole.DiffAdded -> Color(0xFF30D158)
        ColorRole.DiffRemoved -> Color(0xFFFF6E66)
        ColorRole.DiffModified -> Color(0xFF0A84FF)
        ColorRole.DiffAddedContainer -> Color(0xFF20402A)
        ColorRole.DiffRemovedContainer -> Color(0xFF492C2C)
        ColorRole.DiffAddedEmphasis -> Color(0xFF246435)
        ColorRole.DiffRemovedEmphasis -> Color(0xFF773D3B)
        ColorRole.HoverHighlight -> Color(0x400A84FF)
        ColorRole.StackFrameHighlight -> Color(0x33FFFF00)
        ColorRole.FocusedStackFrameHighlight -> Color(0x4D7ABD7A)
    }

    /**
     * The same sizes as the flat language, because Dynamic Type did not move, and heavier at
     * every step that labels something. A label on a translucent surface competes with
     * whatever shows through it, which is why Apple sets these in semibold.
     */
    override fun type(role: TypeRole): TextStyle = when (role) {
        TypeRole.Display -> style(34.sp, 41.sp, FontWeight.Bold, 0.37.sp)
        TypeRole.Headline -> style(28.sp, 34.sp, FontWeight.Bold, 0.36.sp)
        TypeRole.Title -> style(22.sp, 28.sp, FontWeight.Bold, 0.35.sp)
        TypeRole.Subtitle -> style(17.sp, 22.sp, FontWeight.SemiBold, (-0.41).sp)
        TypeRole.Body -> style(17.sp, 22.sp, FontWeight.Normal, (-0.41).sp)
        TypeRole.BodyStrong -> style(17.sp, 22.sp, FontWeight.SemiBold, (-0.41).sp)
        TypeRole.Label -> style(15.sp, 20.sp, FontWeight.SemiBold, (-0.24).sp)
        TypeRole.Caption -> style(12.sp, 16.sp, FontWeight.Medium, 0.sp)
        TypeRole.Mono -> style(15.sp, 20.sp, FontWeight.Normal, 0.sp, FontFamily.Monospace)
    }

    /**
     * Deeper than the flat language, and continuous. A surface that catches light along its
     * rim needs a corner long enough for the rim to travel round it.
     */
    override fun shape(role: ShapeRole): Shape = when (role) {
        ShapeRole.None -> RectangleShape
        ShapeRole.ExtraSmall -> ContinuousCornerShape(6.dp)
        ShapeRole.Small -> ContinuousCornerShape(10.dp)
        ShapeRole.Medium -> ContinuousCornerShape(16.dp)
        ShapeRole.Large -> ContinuousCornerShape(22.dp)
        // A true half circle at each end, as Apple draws a pill and a round key.
        ShapeRole.Full -> RoundedCornerShape(percent = 50)
    }

    /**
     * Roomier than the flat language above the smallest step. A deep corner needs more room
     * inside it before text stops crowding the curve, and these surfaces float with a margin
     * around them, so the margin is a spacing step as well.
     */
    override fun space(role: SpaceRole): Dp = when (role) {
        SpaceRole.None -> 0.dp
        SpaceRole.Xs -> 4.dp
        SpaceRole.Sm -> 10.dp
        SpaceRole.Md -> 18.dp
        SpaceRole.Lg -> 24.dp
        SpaceRole.Xl -> 36.dp
        SpaceRole.Xxl -> 48.dp
    }

    companion object {
        val Light: LiquidGlassDesignSystem = LiquidGlassDesignSystem(isDark = false)
        val Dark: LiquidGlassDesignSystem = LiquidGlassDesignSystem(isDark = true)

        /** The system for the scheme in effect. */
        fun of(isDark: Boolean): LiquidGlassDesignSystem = if (isDark) Dark else Light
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
