package org.thisisthepy.compose.material3

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.ComponentRules
import org.thisisthepy.compose.designsystem.DesignSystem
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.ShapeRole
import org.thisisthepy.compose.designsystem.SpaceRole
import org.thisisthepy.compose.designsystem.TypeRole

/**
 * Material 3, resolved by delegating to androidx.compose.material3.
 *
 * Every value here comes out of a real [ColorScheme], [Typography] and [Shapes]. Nothing
 * is redrawn from foundation primitives: a hand written Material button is always a worse
 * Material button, and ripple, state layers, motion and accessibility semantics come free
 * from the library.
 *
 * Light and dark are two instances ([Light] and [Dark]) rather than one instance with a
 * flag, so a caller holding a design system never has to also carry the scheme it belongs
 * to.
 */
@Immutable
class Material3DesignSystem(
    private val colorScheme: ColorScheme,
    private val typography: Typography,
    private val shapes: Shapes,
    override val isDark: Boolean,
) : DesignSystem {

    override val id: DesignSystemId = DesignSystemId.Material3

    override val rules: ComponentRules get() = Material3Rules

    override fun color(role: ColorRole): Color = when (role) {
        ColorRole.Primary -> colorScheme.primary
        ColorRole.OnPrimary -> colorScheme.onPrimary
        ColorRole.Secondary -> colorScheme.secondary
        ColorRole.OnSecondary -> colorScheme.onSecondary
        ColorRole.Surface -> colorScheme.surface
        ColorRole.OnSurface -> colorScheme.onSurface
        ColorRole.SurfaceVariant -> colorScheme.surfaceVariant
        ColorRole.OnSurfaceVariant -> colorScheme.onSurfaceVariant
        ColorRole.Background -> colorScheme.background
        ColorRole.OnBackground -> colorScheme.onBackground
        ColorRole.Outline -> colorScheme.outline
        ColorRole.OutlineVariant -> colorScheme.outlineVariant
        ColorRole.Error -> colorScheme.error
        ColorRole.OnError -> colorScheme.onError
        // Material 3's own answer to depth: surface and background are one value here,
        // and the container roles are what a raised layer is made of.
        ColorRole.SurfaceContainer -> colorScheme.surfaceContainer
        // The third accent and the container tones are Material's own idea, so these are
        // the scheme's members rather than anything derived here.
        ColorRole.Tertiary -> colorScheme.tertiary
        ColorRole.OnTertiary -> colorScheme.onTertiary
        ColorRole.PrimaryContainer -> colorScheme.primaryContainer
        ColorRole.OnPrimaryContainer -> colorScheme.onPrimaryContainer
        ColorRole.SecondaryContainer -> colorScheme.secondaryContainer
        ColorRole.OnSecondaryContainer -> colorScheme.onSecondaryContainer
        ColorRole.TertiaryContainer -> colorScheme.tertiaryContainer
        ColorRole.OnTertiaryContainer -> colorScheme.onTertiaryContainer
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
     * Material 3's type scale has fifteen steps in five families; this ladder has nine.
     * The mapping below picks the member of each family that Material's own components
     * use, and notes the three roles Material has no name for.
     */
    override fun type(role: TypeRole): TextStyle = when (role) {
        TypeRole.Display -> typography.displayLarge
        TypeRole.Headline -> typography.headlineLarge
        TypeRole.Title -> typography.titleLarge
        // No counterpart: Material has no "subtitle". titleMedium is the nearest, being
        // the step Material puts directly under titleLarge in list and dialog headers.
        TypeRole.Subtitle -> typography.titleMedium
        TypeRole.Body -> typography.bodyLarge
        // No counterpart: the Material scale carries no bold body step, because Material
        // emphasises with colour and size rather than weight. titleMedium is body's own size
        // and line height at medium weight, which is the emphasis Material does set.
        TypeRole.BodyStrong -> typography.titleMedium
        TypeRole.Label -> typography.labelLarge
        TypeRole.Caption -> typography.bodySmall
        // No counterpart: Material's scale names no monospaced style, and font resources
        // do not cross this library's boundary, so this asks the platform for its generic
        // monospaced family at body metrics.
        TypeRole.Mono -> typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    }

    override fun shape(role: ShapeRole): Shape = when (role) {
        ShapeRole.None -> RectangleShape
        ShapeRole.ExtraSmall -> shapes.extraSmall
        // Material has five steps and this ladder has four, so its small (8dp) has no role.
        // Dropping that one keeps the two corners a reader recognises Material by: 12dp on a
        // card and 28dp on a dialog or a sheet.
        ShapeRole.Small -> shapes.medium
        ShapeRole.Medium -> shapes.large
        ShapeRole.Large -> shapes.extraLarge
        // Material's Shapes ends at extraLarge (28dp), which is a large radius and not a
        // pill. Fully rounded is what Material's own buttons and FABs clip to, and that
        // is CircleShape rather than a Shapes entry.
        ShapeRole.Full -> CircleShape
    }

    /**
     * MaterialTheme exposes no spacing scale, so these are not delegation: they are the
     * 4dp grid the Material 3 layout guidance is written on, with the 16dp body margin
     * and 24dp pane gutter landing on Md and Lg where Material's own components put them.
     */
    override fun space(role: SpaceRole): Dp = when (role) {
        SpaceRole.None -> 0.dp
        SpaceRole.Xs -> 4.dp
        SpaceRole.Sm -> 8.dp
        SpaceRole.Md -> 16.dp
        SpaceRole.Lg -> 24.dp
        SpaceRole.Xl -> 32.dp
        SpaceRole.Xxl -> 48.dp
    }

    companion object {

        /** Material 3's baseline scheme, unmodified, for a light surface. */
        val Light: Material3DesignSystem = Material3DesignSystem(
            colorScheme = lightColorScheme(),
            typography = Typography(),
            shapes = Shapes(),
            isDark = false,
        )

        /** The same, for a dark one. */
        val Dark: Material3DesignSystem = Material3DesignSystem(
            colorScheme = darkColorScheme(),
            typography = Typography(),
            shapes = Shapes(),
            isDark = true,
        )
    }
}

/**
 * The design system for whatever MaterialTheme is in scope here.
 *
 * Use this when the application already owns its Material theme, for instance because it
 * derived a scheme from a wallpaper or a brand colour. Anything MaterialTheme is told,
 * this reports.
 */
@Composable
@ReadOnlyComposable
fun materialDesignSystem(isDark: Boolean): Material3DesignSystem =
    Material3DesignSystem(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        isDark = isDark,
    )

/**
 * The code colours, derived from the base roles by the rule compose-rust's tables follow,
 * because Material 3 publishes no code editor scheme. The same values as compose-rust's token
 * table, so a code block reads the same through either.
 */
private val LIGHT_CODE: Map<ColorRole, Color> = mapOf(
    ColorRole.SyntaxKeyword to Color(0xFF6750A4),
    ColorRole.SyntaxString to Color(0xFF7D5260),
    ColorRole.SyntaxComment to Color(0xFF49454F),
    ColorRole.SyntaxNumber to Color(0xFF31111D),
    ColorRole.SyntaxConstant to Color(0xFF31111D),
    ColorRole.SyntaxType to Color(0xFF625B71),
    ColorRole.SyntaxFunction to Color(0xFF21005D),
    ColorRole.SyntaxVariable to Color(0xFF1D1B20),
    ColorRole.SyntaxProperty to Color(0xFF1D192B),
    ColorRole.SyntaxOperator to Color(0xFF49454F),
    ColorRole.SyntaxPunctuation to Color(0xFF49454F),
    ColorRole.SyntaxTag to Color(0xFF6750A4),
    ColorRole.SyntaxAttribute to Color(0xFF625B71),
    ColorRole.SyntaxEscape to Color(0xFFB3261E),
    ColorRole.SyntaxMacro to Color(0xFF625B71),
    ColorRole.DiffAdded to Color(0xFF006D17),
    ColorRole.DiffRemoved to Color(0xFFB3261E),
    ColorRole.DiffModified to Color(0xFF7D5260),
    ColorRole.DiffAddedContainer to Color(0xFFD6DEDC),
    ColorRole.DiffRemovedContainer to Color(0xFFEBD5DD),
    ColorRole.DiffAddedEmphasis to Color(0xFFAAC7B4),
    ColorRole.DiffRemovedEmphasis to Color(0xFFE0B1B6),
    ColorRole.HoverHighlight to Color(0x266750A4),
    ColorRole.StackFrameHighlight to Color(0x33FFFF66),
    ColorRole.FocusedStackFrameHighlight to Color(0x73CEE7CE),
)

private val DARK_CODE: Map<ColorRole, Color> = mapOf(
    ColorRole.SyntaxKeyword to Color(0xFFD0BCFF),
    ColorRole.SyntaxString to Color(0xFFEFB8C8),
    ColorRole.SyntaxComment to Color(0xFFCAC4D0),
    ColorRole.SyntaxNumber to Color(0xFFFFD8E4),
    ColorRole.SyntaxConstant to Color(0xFFFFD8E4),
    ColorRole.SyntaxType to Color(0xFFCCC2DC),
    ColorRole.SyntaxFunction to Color(0xFFEADDFF),
    ColorRole.SyntaxVariable to Color(0xFFE6E0E9),
    ColorRole.SyntaxProperty to Color(0xFFE8DEF8),
    ColorRole.SyntaxOperator to Color(0xFFCAC4D0),
    ColorRole.SyntaxPunctuation to Color(0xFFCAC4D0),
    ColorRole.SyntaxTag to Color(0xFFD0BCFF),
    ColorRole.SyntaxAttribute to Color(0xFFCCC2DC),
    ColorRole.SyntaxEscape to Color(0xFFF2B8B5),
    ColorRole.SyntaxMacro to Color(0xFFCCC2DC),
    ColorRole.DiffAdded to Color(0xFFB2CEAA),
    ColorRole.DiffRemoved to Color(0xFFF2B8B5),
    ColorRole.DiffModified to Color(0xFFEFB8C8),
    ColorRole.DiffAddedContainer to Color(0xFF3E4240),
    ColorRole.DiffRemovedContainer to Color(0xFF4B3E43),
    ColorRole.DiffAddedEmphasis to Color(0xFF5B655B),
    ColorRole.DiffRemovedEmphasis to Color(0xFF755C5F),
    ColorRole.HoverHighlight to Color(0x40D0BCFF),
    ColorRole.StackFrameHighlight to Color(0x33FFFF00),
    ColorRole.FocusedStackFrameHighlight to Color(0x4D7ABD7A),
)

private fun codeColor(role: ColorRole, dark: Boolean): Color =
    (if (dark) DARK_CODE else LIGHT_CODE).getValue(role)
