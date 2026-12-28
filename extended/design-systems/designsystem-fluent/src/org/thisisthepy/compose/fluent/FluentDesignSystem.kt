package org.thisisthepy.compose.fluent

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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
 * Fluent 2, written from Microsoft's specification.
 *
 * There is no Compose implementation of Fluent from Microsoft to delegate to, so unlike
 * the Material system in this project, this one resolves every role itself from the
 * published Fluent 2 token set. Konyaco/compose-fluent-ui is a readable cross check for
 * the same values and is deliberately not a dependency: it describes its own API as
 * experimental and subject to change without notice, and every dependency added here is
 * another surface that has to stay reachable under GraalVM native image.
 *
 * What makes the result read as Fluent rather than as Material with different colours:
 * tight 4dp corners on controls instead of large or pill shapes, a lighter stroke along
 * the top edge of anything raised so it reads as a slab lit from above, layered shadows
 * rather than a tinted surface, and Accent, Standard and Subtle button weights in place
 * of Material's filled and tonal pair. No ripple anywhere: Fluent changes a control's
 * fill on press, it does not spread a wave from the pointer.
 *
 * Light and dark are two instances because Fluent changes more than lightness between
 * them. Its accent moves up the brand ramp and the foreground on the accent flips to
 * near black, its top stroke goes from a faint white line to a pronounced one, and its
 * shadows deepen.
 */
@Immutable
class FluentDesignSystem private constructor(
    private val palette: FluentPalette,
    override val isDark: Boolean,
) : DesignSystem {

    override val id: DesignSystemId = DesignSystemId.Fluent

    override val rules: ComponentRules get() = FluentRules

    override fun color(role: ColorRole): Color = when (role) {
        ColorRole.Primary -> palette.accent
        ColorRole.OnPrimary -> palette.onAccent
        ColorRole.Secondary -> palette.accentSecondary
        ColorRole.OnSecondary -> palette.onAccentSecondary
        ColorRole.Surface -> palette.background1
        ColorRole.OnSurface -> palette.foreground1
        ColorRole.SurfaceVariant -> palette.background3
        ColorRole.OnSurfaceVariant -> palette.foreground2
        ColorRole.Background -> palette.canvas
        ColorRole.OnBackground -> palette.foreground1
        ColorRole.Outline -> palette.stroke1
        ColorRole.OutlineVariant -> palette.stroke2
        ColorRole.Error -> palette.danger
        ColorRole.OnError -> palette.onDanger
        // A card sits on the solid background base, one layer lighter than the canvas.
        ColorRole.SurfaceContainer -> palette.card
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
     * The Fluent 2 type ramp, which is a size and line height pair per step with no
     * letter spacing adjustment at any step, unlike Material's scale.
     *
     * Fluent names its faces (Segoe UI Variable on Windows, Cascadia Code for code) but
     * font resources do not cross this library's boundary, so these ask for the default
     * and the generic monospaced family and let the platform choose.
     */
    override fun type(role: TypeRole): TextStyle = when (role) {
        // LargeTitle. Fluent's Display step is 68sp, which fills a window with one word.
        TypeRole.Display -> style(40.sp, 52.sp, FontWeight.SemiBold)
        // Title1.
        TypeRole.Headline -> style(28.sp, 36.sp, FontWeight.SemiBold)
        // Title3.
        TypeRole.Title -> style(20.sp, 28.sp, FontWeight.SemiBold)
        // Subtitle2.
        TypeRole.Subtitle -> style(16.sp, 22.sp, FontWeight.SemiBold)
        // Body1, Fluent's default text, and the strong weight of the same step. Fluent
        // does carry a distinct bold body step, which is why this role exists at all.
        TypeRole.Body -> style(14.sp, 20.sp, FontWeight.Normal)
        TypeRole.BodyStrong -> style(14.sp, 20.sp, FontWeight.SemiBold)
        // Caption1, both as a label and as a caption: Fluent tells them apart by colour.
        TypeRole.Label -> style(12.sp, 16.sp, FontWeight.Normal)
        TypeRole.Caption -> style(12.sp, 16.sp, FontWeight.Normal)
        // Fluent names no monospaced step in the ramp. One size under Body1 is where a
        // monospaced face looks as large as the text around it.
        TypeRole.Mono -> style(13.sp, 18.sp, FontWeight.Normal, FontFamily.Monospace)
    }

    /**
     * Windows rounds a control at 4dp and a flyout, a card or a dialog at 8dp. Those two are
     * Medium and Large, and the steps under them are for the parts inside a control.
     */
    override fun shape(role: ShapeRole): Shape = when (role) {
        ShapeRole.None -> RectangleShape
        ShapeRole.ExtraSmall -> RoundedCornerShape(2.dp)
        ShapeRole.Small -> RoundedCornerShape(3.dp)
        ShapeRole.Medium -> RoundedCornerShape(4.dp)
        ShapeRole.Large -> RoundedCornerShape(8.dp)
        // Fluent expresses circular as a radius large enough to always clip to a pill.
        ShapeRole.Full -> RoundedCornerShape(percent = 50)
    }

    /** Fluent's spacing ramp, which is far denser than Material's: a Windows window is full. */
    override fun space(role: SpaceRole): Dp = when (role) {
        SpaceRole.None -> 0.dp
        SpaceRole.Xs -> 2.dp
        SpaceRole.Sm -> 4.dp
        SpaceRole.Md -> 8.dp
        SpaceRole.Lg -> 12.dp
        SpaceRole.Xl -> 20.dp
        SpaceRole.Xxl -> 32.dp
    }

    companion object {
        val Light: FluentDesignSystem = FluentDesignSystem(FluentPalette.Light, isDark = false)
        val Dark: FluentDesignSystem = FluentDesignSystem(FluentPalette.Dark, isDark = true)
    }
}

private fun style(
    size: androidx.compose.ui.unit.TextUnit,
    lineHeight: androidx.compose.ui.unit.TextUnit,
    weight: FontWeight,
    family: FontFamily? = null,
): TextStyle = TextStyle(
    fontSize = size,
    lineHeight = lineHeight,
    fontWeight = weight,
    fontFamily = family,
    // The Fluent 2 ramp tracks at zero at every step. Material's does not, and that
    // difference is visible in a paragraph.
    letterSpacing = 0.sp,
)

/**
 * The code colours, read from VS Code's Light+ and Dark+ (microsoft/vscode,
 * extensions/theme-defaults/themes) with its default diff highlights from editorColors.ts
 * resolved over the panel. The same values as compose-rust's token table, so a code block
 * reads the same through either.
 */
private val LIGHT_CODE: Map<ColorRole, Color> = mapOf(
    ColorRole.SyntaxKeyword to Color(0xFF0000FF),
    ColorRole.SyntaxString to Color(0xFFA31515),
    ColorRole.SyntaxComment to Color(0xFF008000),
    ColorRole.SyntaxNumber to Color(0xFF098658),
    ColorRole.SyntaxConstant to Color(0xFF0070C1),
    ColorRole.SyntaxType to Color(0xFF267F99),
    ColorRole.SyntaxFunction to Color(0xFF795E26),
    ColorRole.SyntaxVariable to Color(0xFF001080),
    ColorRole.SyntaxProperty to Color(0xFF001080),
    ColorRole.SyntaxOperator to Color(0xFF000000),
    ColorRole.SyntaxPunctuation to Color(0xFF000000),
    ColorRole.SyntaxTag to Color(0xFF800000),
    ColorRole.SyntaxAttribute to Color(0xFFE50000),
    ColorRole.SyntaxEscape to Color(0xFFEE0000),
    ColorRole.SyntaxMacro to Color(0xFFAF00DB),
    ColorRole.DiffAdded to Color(0xFF007B50),
    ColorRole.DiffRemoved to Color(0xFFA31515),
    ColorRole.DiffModified to Color(0xFF0451A5),
    ColorRole.DiffAddedContainer to Color(0xFFEBF1DD),
    ColorRole.DiffRemovedContainer to Color(0xFFFFCCCC),
    ColorRole.DiffAddedEmphasis to Color(0xFFD7E8B1),
    ColorRole.DiffRemovedEmphasis to Color(0xFFFF9999),
    ColorRole.HoverHighlight to Color(0x26ADD6FF),
    ColorRole.StackFrameHighlight to Color(0x33FFFF66),
    ColorRole.FocusedStackFrameHighlight to Color(0x73CEE7CE),
)

private val DARK_CODE: Map<ColorRole, Color> = mapOf(
    ColorRole.SyntaxKeyword to Color(0xFF569CD6),
    ColorRole.SyntaxString to Color(0xFFCE9178),
    ColorRole.SyntaxComment to Color(0xFF6F9E5A),
    ColorRole.SyntaxNumber to Color(0xFFB5CEA8),
    ColorRole.SyntaxConstant to Color(0xFF4FC1FF),
    ColorRole.SyntaxType to Color(0xFF4EC9B0),
    ColorRole.SyntaxFunction to Color(0xFFDCDCAA),
    ColorRole.SyntaxVariable to Color(0xFF9CDCFE),
    ColorRole.SyntaxProperty to Color(0xFF9CDCFE),
    ColorRole.SyntaxOperator to Color(0xFFD4D4D4),
    ColorRole.SyntaxPunctuation to Color(0xFFD4D4D4),
    ColorRole.SyntaxTag to Color(0xFF569CD6),
    ColorRole.SyntaxAttribute to Color(0xFF9CDCFE),
    ColorRole.SyntaxEscape to Color(0xFFD7BA7D),
    ColorRole.SyntaxMacro to Color(0xFFC586C0),
    ColorRole.DiffAdded to Color(0xFFB5CEA8),
    ColorRole.DiffRemoved to Color(0xFFCE9178),
    ColorRole.DiffModified to Color(0xFF569CD6),
    ColorRole.DiffAddedContainer to Color(0xFF414733),
    ColorRole.DiffRemovedContainer to Color(0xFF552222),
    ColorRole.DiffAddedEmphasis to Color(0xFF536232),
    ColorRole.DiffRemovedEmphasis to Color(0xFF771B1B),
    ColorRole.HoverHighlight to Color(0x40264F78),
    ColorRole.StackFrameHighlight to Color(0x33FFFF00),
    ColorRole.FocusedStackFrameHighlight to Color(0x4D7ABD7A),
)

private fun codeColor(role: ColorRole, dark: Boolean): Color =
    (if (dark) DARK_CODE else LIGHT_CODE).getValue(role)
