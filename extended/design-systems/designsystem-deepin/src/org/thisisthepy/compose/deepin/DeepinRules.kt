package org.thisisthepy.compose.deepin

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.thisisthepy.compose.designsystem.BadgePlacement
import org.thisisthepy.compose.designsystem.BadgeStyle
import org.thisisthepy.compose.designsystem.ButtonStyle
import org.thisisthepy.compose.designsystem.ButtonVariant
import org.thisisthepy.compose.designsystem.CaptionSide
import org.thisisthepy.compose.designsystem.CaptionStyle
import org.thisisthepy.compose.designsystem.CaptionTitleAlignment
import org.thisisthepy.compose.designsystem.ChipStyle
import org.thisisthepy.compose.designsystem.ChoicePresentation
import org.thisisthepy.compose.designsystem.CodeEditorStyle
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.ComponentRules
import org.thisisthepy.compose.designsystem.ContainerRole
import org.thisisthepy.compose.designsystem.ContainerStyle
import org.thisisthepy.compose.designsystem.ControlsStyle
import org.thisisthepy.compose.designsystem.DatePresentation
import org.thisisthepy.compose.designsystem.DesignTheme
import org.thisisthepy.compose.designsystem.DividerStyle
import org.thisisthepy.compose.designsystem.FieldStyle
import org.thisisthepy.compose.designsystem.FloatingActionForm
import org.thisisthepy.compose.designsystem.FloatingActionPlacement
import org.thisisthepy.compose.designsystem.FloatingActionStyle
import org.thisisthepy.compose.designsystem.IconRole
import org.thisisthepy.compose.designsystem.IconStyle
import org.thisisthepy.compose.designsystem.MessagePlacement
import org.thisisthepy.compose.designsystem.MessageStyle
import org.thisisthepy.compose.designsystem.Motion
import org.thisisthepy.compose.designsystem.NavigationExtent
import org.thisisthepy.compose.designsystem.NavigationIndicator
import org.thisisthepy.compose.designsystem.NavigationPresentation
import org.thisisthepy.compose.designsystem.NavigationStyle
import org.thisisthepy.compose.designsystem.PLAIN_CAPTION
import org.thisisthepy.compose.designsystem.PickerRules
import org.thisisthepy.compose.designsystem.ProgressStyle
import org.thisisthepy.compose.designsystem.ShapeRole
import org.thisisthepy.compose.designsystem.SheetEdge
import org.thisisthepy.compose.designsystem.SheetStyle
import org.thisisthepy.compose.designsystem.SliderStyle
import org.thisisthepy.compose.designsystem.SpaceRole
import org.thisisthepy.compose.designsystem.SplitPaneStyle
import org.thisisthepy.compose.designsystem.TALL_CAPTION
import org.thisisthepy.compose.designsystem.TabsStyle
import org.thisisthepy.compose.designsystem.TimePresentation
import org.thisisthepy.compose.designsystem.TitleBar
import org.thisisthepy.compose.designsystem.ToggleStyle
import org.thisisthepy.compose.designsystem.TypeRole
import org.thisisthepy.compose.designsystem.WidthClass
import org.thisisthepy.compose.designsystem.defaultCodeEditorStyle

/**
 * Deepin rules, and the look a Linux session that is neither GNOME nor KDE gets.
 *
 * Reference: the Deepin Design specification and the DTK control defaults, deepin 23, the
 * revision the token table cites. Only token values and style rules are taken: Deepin's
 * icon set and its bundled typeface carry their own licences.
 *
 * Depth here is a wide, soft, warm shadow plus a small lightening of the surface itself,
 * never a border: a hairline would fight the large radii that make the language what it
 * is.
 */
object DeepinRules : ComponentRules {
    /**
     * Deepin's Calculator keys are the 10 dp lozenge with room between them, visibly
     * rounder than the Windows key and nowhere near a circle.
     */
    override fun actionKeyShape(theme: DesignTheme): Shape = theme.shape(ShapeRole.Medium)

    // The same value Material, Cupertino and Fluent use for a control nobody can press.
    private const val DISABLED_ALPHA = 0.38f

    /** The knob on a switch: white, and white again in a dark session. */
    private val HANDLE = Color(0xFFFFFFFF)

    override fun controls(theme: DesignTheme): ControlsStyle {
        val primary = theme.color(ColorRole.Primary)
        val onPrimary = theme.color(ColorRole.OnPrimary)
        val outline = theme.color(ColorRole.Outline)
        // Deepin rounds everything and leans on fill rather than outline, so its controls
        // read as softer and heavier than the other two. A checkbox is still a box: a
        // 20 dp square rounded by 6, which is soft next to Adwaita's 4 and Breeze's 2
        // without turning into the radio button underneath it.
        return ControlsStyle(
            checkbox = ToggleStyle(
                size = 20.dp,
                container = Color.Transparent,
                containerChecked = primary,
                mark = onPrimary,
                markUnchecked = Color.Transparent,
                border = outline,
                borderWidth = 1.dp,
                shape = theme.shape(ShapeRole.ExtraSmall),
                thumbSize = 0.dp,
                trackWidth = 0.dp,
                trackHeight = 0.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            radioButton = ToggleStyle(
                size = 20.dp,
                container = Color.Transparent,
                containerChecked = Color.Transparent,
                mark = primary,
                markUnchecked = Color.Transparent,
                border = outline,
                borderWidth = 1.dp,
                shape = theme.shape(ShapeRole.Full),
                thumbSize = 9.dp,
                trackWidth = 0.dp,
                trackHeight = 0.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            // The one control here with no line around it at all. A zero width border is
            // a hairline rather than nothing, so the colour has to go as well.
            switch = ToggleStyle(
                size = 24.dp,
                container = theme.color(ColorRole.SurfaceVariant),
                containerChecked = primary,
                mark = HANDLE,
                markUnchecked = HANDLE,
                border = Color.Transparent,
                borderWidth = 0.dp,
                shape = theme.shape(ShapeRole.Full),
                thumbSize = 20.dp,
                trackWidth = 44.dp,
                trackHeight = 24.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            // The handle is filled with the accent rather than with the page. Deepin draws
            // it that way, and it is also the only thing that keeps it on screen: a white
            // handle with no ring on Deepin's near white page is drawn at the right size
            // in the right place and cannot be seen.
            slider = SliderStyle(
                trackHeight = 6.dp,
                track = theme.color(ColorRole.OutlineVariant),
                activeTrack = primary,
                thumbSize = 20.dp,
                thumb = primary,
                thumbBorder = Color.Transparent,
                thumbBorderWidth = 0.dp,
                tick = null,
            ),
            progress = ProgressStyle(
                thickness = 6.dp,
                track = theme.color(ColorRole.OutlineVariant),
                indicator = primary,
                diameter = 32.dp,
                rounded = true,
                periodMillis = 1100,
            ),
            // The stronger outline rather than the fainter one, for the same reason GNOME
            // takes the stronger of its two: Deepin's panel in a dark session is a step
            // lighter than its reading surface, and the faint line is within eight parts
            // of it, so a list of rows comes out as one unbroken block.
            divider = DividerStyle(
                thickness = 1.dp,
                color = outline,
                inset = 0.dp,
            ),
        )
    }

    override fun elevation(modifier: Modifier, elevation: Dp, shape: Shape, theme: DesignTheme, tinted: Boolean): Modifier {
        if (elevation.value <= 0f) return modifier
        // Spread further than the dp asked for, and lightened, so a card at 8 dp sits
        // visibly above one at 2 dp even where the shadow itself is hard to see.
        val raised = modifier.shadow(
            elevation = elevation * SPREAD,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = AMBIENT_ALPHA),
            spotColor = Color.Black.copy(alpha = SPOT_ALPHA),
        )
        if (!tinted) return raised
        val lifted = lerp(
            theme.color(ColorRole.Surface),
            if (theme.dark) LIFT_DARK else Color.White,
            (elevation.value / LIFT_FULL_DP).coerceIn(0f, 1f) * MAX_LIFT,
        )
        return raised.background(lifted, shape)
    }

    override fun button(variant: ButtonVariant, theme: DesignTheme): ButtonStyle {
        val accent = theme.color(ColorRole.Primary)
        val tonal = theme.color(ColorRole.SurfaceVariant)
        val onTonal = theme.color(ColorRole.OnSurface)
        val base = ButtonStyle(
            container = tonal,
            pressedContainer = lerp(tonal, theme.color(ColorRole.Outline), PRESS_MIX),
            content = onTonal,
            pressedContentAlpha = 1f,
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
            pressedBorderColor = Color.Transparent,
            topHighlight = null,
            // A lozenge: 10 dp, which is ShapeRole.Medium in the Deepin table.
            shape = theme.shape(ShapeRole.Medium),
            horizontalPadding = theme.space(SpaceRole.Lg),
            verticalPadding = theme.space(SpaceRole.Sm),
            minHeight = 36.dp,
            typeRole = TypeRole.Body,
            restElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledAlpha = DISABLED_ALPHA,
        )
        return when (variant) {
            // A rounded slab of brand blue with no border at all.
            ButtonVariant.Filled -> base.copy(
                container = accent,
                pressedContainer = lerp(accent, Color.Black, PRESS_SHADE),
                content = theme.color(ColorRole.OnPrimary),
            )

            // A plain grey fill, a step off whatever it sits on.
            ButtonVariant.Tonal -> base

            ButtonVariant.Operator -> base.copy(content = accent)

            ButtonVariant.Outlined -> base.copy(
                container = Color.Transparent,
                pressedContainer = tonal,
                borderWidth = 1.dp,
                borderColor = theme.color(ColorRole.Outline),
                pressedBorderColor = accent,
            )

            // A text button keeps the accent for its label, which is the one place the
            // brand colour appears without a fill behind it.
            ButtonVariant.Text -> base.copy(
                container = Color.Transparent,
                pressedContainer = tonal,
                content = accent,
            )

            // The calculator keys. Deepin's calculator draws digits and function keys in
            // the same grey, so both tiers are the plain grey fill a tonal button is.
            ButtonVariant.Neutral, ButtonVariant.NeutralSecondary -> base
        }
    }

    /**
     * Deepin containers: large radii throughout, depth by shadow, and a title bar that is
     * part of the rounded window rather than a bar ruled off from it.
     */
    override fun container(role: ContainerRole, theme: DesignTheme): ContainerStyle {
        val base = ContainerStyle(
            container = theme.color(ColorRole.Surface),
            content = theme.color(ColorRole.OnSurface),
            shape = theme.shape(ShapeRole.Medium),
            elevation = 0.dp,
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
            horizontalPadding = theme.space(SpaceRole.Md),
            verticalPadding = theme.space(SpaceRole.Md),
            separator = null,
            scrim = Color.Transparent,
            typeRole = TypeRole.Body,
        )
        return when (role) {
            ContainerRole.Card -> base.copy(
                shape = theme.shape(ShapeRole.Large),
                elevation = 3.dp,
            )

            // A panel is a layer raised off the page holding the page's own reading ink,
            // which is `SurfaceContainer`. `Surface` is the base reading colour and is too
            // close to the page in some systems to be seen against it.
            ContainerRole.Surface -> base.copy(
                container = theme.color(ColorRole.SurfaceContainer),
                shape = theme.shape(ShapeRole.None),
            )

            // Part of the window, not a bar over it: no rule underneath, and the title
            // sits on the same warm surface as the content.
            ContainerRole.TopAppBar -> base.copy(
                shape = theme.shape(ShapeRole.None),
                verticalPadding = theme.space(SpaceRole.Sm),
                typeRole = TypeRole.Subtitle,
            )

            ContainerRole.Dialog -> base.copy(
                shape = theme.shape(ShapeRole.Large),
                elevation = 12.dp,
                horizontalPadding = theme.space(SpaceRole.Xl),
                verticalPadding = theme.space(SpaceRole.Xl),
                scrim = Color.Black.copy(alpha = SCRIM_ALPHA),
            )

            ContainerRole.Menu -> base.copy(
                shape = theme.shape(ShapeRole.Small),
                elevation = 8.dp,
                horizontalPadding = theme.space(SpaceRole.Xs),
                verticalPadding = theme.space(SpaceRole.Xs),
            )

            ContainerRole.Tooltip -> base.copy(
                container = theme.color(ColorRole.SurfaceVariant),
                content = theme.color(ColorRole.OnSurfaceVariant),
                shape = theme.shape(ShapeRole.ExtraSmall),
                elevation = 6.dp,
                horizontalPadding = theme.space(SpaceRole.Sm),
                verticalPadding = theme.space(SpaceRole.Xs),
                typeRole = TypeRole.Caption,
            )
        }
    }

    /**
     * A pill switcher: the selected view is a fully rounded slab of the accent, which is
     * the mark Deepin uses where Material underlines and Breeze frames a page tab.
     */
    override fun tabs(theme: DesignTheme): TabsStyle = TabsStyle(
        container = theme.color(ColorRole.SurfaceVariant),
        shape = theme.shape(ShapeRole.Full),
        selectedContent = theme.color(ColorRole.OnPrimary),
        unselectedContent = theme.color(ColorRole.OnSurfaceVariant),
        selectedContainer = theme.color(ColorRole.Primary),
        selectedShape = theme.shape(ShapeRole.Full),
        indicator = Color.Transparent,
        indicatorHeight = 0.dp,
        indicatorShape = theme.shape(ShapeRole.None),
        indicatorFillsTab = true,
        horizontalPadding = theme.space(SpaceRole.Lg),
        verticalPadding = theme.space(SpaceRole.Xs),
        typeRole = TypeRole.Body,
    )

    /**
     * A warm filled lozenge with no line on it at all until the caret goes in.
     *
     * Depth and fill rather than outline, the same way everything else here works: at rest
     * the field is a tinted shape on the page, and focusing it lightens the fill to the
     * reading surface and draws the accent round it. The largest corner and the most inner
     * room of the six.
     */
    override fun field(theme: DesignTheme): FieldStyle = FieldStyle(
        container = theme.color(ColorRole.SurfaceVariant),
        containerFocused = theme.color(ColorRole.Surface),
        border = Color.Transparent,
        borderFocused = theme.color(ColorRole.Primary),
        borderWidth = 0.dp,
        borderWidthFocused = 2.dp,
        underline = null,
        shape = theme.shape(ShapeRole.Medium),
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        cursor = theme.color(ColorRole.Primary),
        minHeight = 36.dp,
    )

    /**
     * A large, soft icon grid: 24 dp drawn with a heavy rounded stroke and bevelled
     * joins, to match the rounded shapes rather than fight them.
     */
    override fun icon(role: IconRole, theme: DesignTheme): IconStyle = IconStyle(
        size = 24.dp,
        strokeWidth = 2.25.dp,
        cap = StrokeCap.Round,
        join = StrokeJoin.Bevel,
    )

    /** A calendar flyout, a dial for the time, and a drop down list for a choice. */
    override val pickers: PickerRules = PickerRules(
        date = DatePresentation.CalendarFlyout,
        time = TimePresentation.Dial,
        choice = ChoicePresentation.ExposedMenu,
    )

    override val motion: Motion = Motion(
        // The slowest and softest here, to match the rounded shapes.
        pressMillis = 250,
        releaseMillis = 200,
        easing = LinearOutSlowInEasing,
        tooltipDelayMillis = 600,
        // The longest set here, to match the rounded shapes and the soft elevation.
        quickMillis = 200,
        standardMillis = 400,
        slowMillis = 600,
        emphasizedMillis = 450,
    )

    /**
     * A sidebar of large rounded rows, with the selected one filled with the brand blue.
     *
     * Deepin's mark is the only fully rounded one of the six: the same lozenge its buttons
     * and its view switcher are, carried behind a destination. The strip is the panel
     * white and it is not ruled off from the screen, which is the same decision the title
     * bar makes: a Deepin window is one rounded surface rather than bars stacked on
     * content.
     *
     * The rows are the tallest and the sidebar is the narrowest, because the labels sit
     * beside icons drawn on a 24 dp grid and the whole language is roomy vertically.
     */
    override fun navigation(widthClass: WidthClass, theme: DesignTheme): NavigationStyle =
        NavigationStyle(
            presentation = when (widthClass) {
                WidthClass.Compact -> NavigationPresentation.Bar
                WidthClass.Medium -> NavigationPresentation.Rail
                WidthClass.Expanded -> NavigationPresentation.Drawer
            },
            container = theme.color(ColorRole.SurfaceContainer),
            content = theme.color(ColorRole.OnSurfaceVariant),
            selectedContent = theme.color(ColorRole.OnPrimary),
            indicator = theme.color(ColorRole.Primary),
            indicatorShape = theme.shape(ShapeRole.Full),
            indicatorKind = NavigationIndicator.Pill,
            indicatorExtent = NavigationExtent.Destination,
            separator = null,
            // The selected row is filled with the accent, so its count takes the ink made
            // to read on the accent, as its label does.
            countContent = theme.color(ColorRole.OnSurfaceVariant),
            selectedCountContent = theme.color(ColorRole.OnPrimary),
            barHeight = 68.dp,
            railWidth = 72.dp,
            drawerWidth = 200.dp,
            itemSpacing = theme.space(SpaceRole.Xs),
            itemPadding = theme.space(SpaceRole.Sm),
            labelInRail = true,
            typeRole = TypeRole.Body,
        )

    /**
     * A sheet with the largest corner and the deepest shadow here, and no line anywhere.
     *
     * Depth is how this language separates layers, so the sheet is lifted rather than
     * framed, and it covers more of the window than the others because its padding is
     * already the roomiest of the six.
     */
    override fun sheet(widthClass: WidthClass, theme: DesignTheme): SheetStyle = SheetStyle(
        edge = if (widthClass == WidthClass.Compact) SheetEdge.Bottom else SheetEdge.End,
        container = theme.color(ColorRole.SurfaceContainer),
        content = theme.color(ColorRole.OnSurface),
        shape = theme.shape(ShapeRole.Large),
        elevation = 12.dp,
        scrim = Color.Black.copy(alpha = SCRIM_ALPHA),
        handle = theme.color(ColorRole.Outline),
        widthFraction = 0.44f,
        heightFraction = 0.58f,
        padding = theme.space(SpaceRole.Xl),
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
    )

    /**
     * A floating message: a lozenge that drops in at the top of the window, centred.
     *
     * The only one of the six that comes from the top middle. Deepin puts a desktop
     * notification in the corner and an application's own "done that" at the top of its
     * window, over the title bar, so this is the second of those and not a corner toast.
     */
    /**
     * DTK's badge: a capsule over the top end corner, cut at 99, with a thin ring in the
     * page colour that separates it from the icon it overlaps.
     */
    override fun badge(theme: DesignTheme): BadgeStyle = BadgeStyle(
        placement = BadgePlacement.Overlap,
        maxCount = 99,
        height = 18.dp,
        dotSize = 8.dp,
        horizontalPadding = 5.dp,
        shape = theme.shape(ShapeRole.Full),
        labelSize = 11.sp,
        labelWeight = FontWeight.Medium,
        offsetX = (-4).dp,
        offsetY = 4.dp,
        ringWidth = 1.5.dp,
        ring = theme.color(ColorRole.Surface),
        gap = theme.space(SpaceRole.Sm),
    )

    /** DTK's splitter: a faint line and a soft grey sidebar sunk into the white window. */
    override fun splitPane(widthClass: WidthClass, theme: DesignTheme): SplitPaneStyle =
        super.splitPane(widthClass, theme).copy(
            defaultWidth = 240.dp,
            minWidth = 180.dp,
            maxWidth = 400.dp,
            keyStep = 10.dp,
            lineColor = theme.color(ColorRole.OutlineVariant),
            sideBackground = theme.color(ColorRole.SurfaceContainer),
        )

    /**
     * The deepin editor: a gutter on the same surface separated by a faint rule, the current
     * line a wash of the accent, and a squiggle for a problem.
     */
    override fun codeEditor(theme: DesignTheme): CodeEditorStyle =
        defaultCodeEditorStyle(theme).copy(
            gutterDivider = theme.color(ColorRole.OutlineVariant).copy(alpha = 0.6f),
            gutterDividerWidth = 1.dp,
            currentLine = theme.color(ColorRole.Primary).copy(alpha = 0.08f),
            textInset = 8.dp,
        )

    override fun message(theme: DesignTheme): MessageStyle = MessageStyle(
        container = theme.color(ColorRole.SurfaceContainer),
        content = theme.color(ColorRole.OnSurface),
        actionContent = theme.color(ColorRole.Primary),
        shape = theme.shape(ShapeRole.Full),
        elevation = 6.dp,
        placement = MessagePlacement.TopCenter,
        horizontalPadding = theme.space(SpaceRole.Lg),
        verticalPadding = theme.space(SpaceRole.Sm),
        inset = theme.space(SpaceRole.Md),
        shortMillis = 4_000,
        longMillis = 8_000,
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        typeRole = TypeRole.Body,
    )

    /**
     * Deepin's caption: bare glyphs at the trailing edge in a square hover zone, with the
     * close zone turning red.
     *
     * The rounding on the hover zone is what makes it Deepin's rather than Windows': the
     * whole language rounds, and a square hover in a window cut at eighteen looks
     * borrowed. Both reference screens put the glyphs on the same line as the rest of the
     * bar's content, which the caption layout already does.
     */
    override fun caption(theme: DesignTheme, titleBar: TitleBar): CaptionStyle = CaptionStyle(
        side = CaptionSide.End,
        buttonWidth = 40.dp,
        buttonHeight = 40.dp,
        shape = theme.shape(ShapeRole.Small),
        minimiseContainer = Color.Transparent,
        maximiseContainer = Color.Transparent,
        closeContainer = Color.Transparent,
        hover = theme.color(ColorRole.SurfaceVariant),
        closeHover = theme.color(ColorRole.Error),
        glyph = theme.color(ColorRole.OnSurfaceVariant),
        closeHoverGlyph = Color.White,
        glyphStroke = 1.5.dp,
        glyphAtRest = true,
        spacing = 0.dp,
        edgePadding = theme.space(SpaceRole.Xs),
        titleAlignment = CaptionTitleAlignment.Center,
        // The window's outline belongs to the compositor here and the buttons are drawn at
        // the end this platform puts them, so there is no corner to come in from. What the
        // mode chooses is how tall the caption is.
        height = if (titleBar == TitleBar.Normal) TALL_CAPTION else PLAIN_CAPTION,
    )

    private const val SCRIM_ALPHA = 0.35f
    private const val PRESS_MIX = 0.35f
    private const val PRESS_SHADE = 0.2f
    private const val AMBIENT_ALPHA = 0.1f
    private const val SPOT_ALPHA = 0.18f
    private const val SPREAD = 1.6f
    private const val LIFT_FULL_DP = 24f
    private const val MAX_LIFT = 0.08f
    private val LIFT_DARK = Color(0xFFFFFFFF)

    /**
     * A DTK toggle button: an 8dp corner on the soft control fill, taking the active colour
     * when chosen. No frame.
     */
    override fun chip(theme: DesignTheme): ChipStyle = ChipStyle(
        container = theme.color(ColorRole.SurfaceVariant),
        selectedContainer = theme.color(ColorRole.Primary),
        content = theme.color(ColorRole.OnSurface),
        selectedContent = theme.color(ColorRole.OnPrimary),
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        selectedBorderColor = Color.Transparent,
        shape = theme.shape(ShapeRole.Medium),
        height = 30.dp,
        horizontalPadding = theme.space(SpaceRole.Md),
        iconGap = 4.dp,
        typeRole = TypeRole.Label,
        leadingCheck = false,
        pressedAlpha = 0.7f,
        disabledAlpha = 0.4f,
    )

    /**
     * The title bar's add button: a small round button in the active colour at the start
     * of the title bar, which is where a DTK application keeps the thing it makes.
     */
    override fun floatingAction(widthClass: WidthClass, theme: DesignTheme): FloatingActionStyle =
        FloatingActionStyle(
            placement = FloatingActionPlacement.BarStart,
            form = FloatingActionForm.Disc,
            container = theme.color(ColorRole.Primary),
            content = theme.color(ColorRole.OnPrimary),
            shape = theme.shape(ShapeRole.Full),
            size = 32.dp,
            horizontalPadding = theme.space(SpaceRole.Sm),
            elevation = 0.dp,
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
            typeRole = TypeRole.Label,
            inset = theme.space(SpaceRole.Sm),
            pressedAlpha = 0.7f,
        )
}
