package org.thisisthepy.compose.breeze

import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.border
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
import org.thisisthepy.compose.designsystem.SplitHandle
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
 * KDE Breeze rules, the Plasma design language.
 *
 * Reference: the Breeze colour schemes shipped with Plasma, the KDE Human Interface
 * Guidelines and Kirigami's unit scale, Plasma 6, the revision the token table cites.
 *
 * Breeze draws with thin, precise strokes: every frame is a hairline, a raised layer is
 * marked by a line before it is marked by a shadow, and an outlined control recolours its
 * line on press rather than filling in.
 */
object BreezeRules : ComponentRules {
    /**
     * KCalc's keys are Breeze push buttons, so they keep the 4 dp control corner, which is
     * ShapeRole.Medium in the Breeze table.
     */
    override fun actionKeyShape(theme: DesignTheme): Shape = theme.shape(ShapeRole.Medium)

    // The same value Material, Cupertino and Fluent use for a control nobody can press.
    private const val DISABLED_ALPHA = 0.38f

    /**
     * The knob on a switch and on a slider.
     *
     * Plasma's view white, held here rather than read from the table because the knob does
     * not follow the scheme: a Breeze switch carries a light knob in a dark session too,
     * and the ink the table puts on the highlight is for text rather than for a knob.
     */
    private val HANDLE = Color(0xFFFCFCFC)

    override fun controls(theme: DesignTheme): ControlsStyle {
        val primary = theme.color(ColorRole.Primary)
        val onPrimary = theme.color(ColorRole.OnPrimary)
        val outline = theme.color(ColorRole.Outline)
        // Breeze draws a barely rounded box, a switch a little over two grid units wide,
        // and indicators with square ends, which is the KDE house style against GNOME next
        // door.
        return ControlsStyle(
            // Plasma 6 takes the hard corner off a checkbox without rounding it: two
            // pixels, which still reads as the square one beside Adwaita's four and
            // Deepin's six.
            checkbox = ToggleStyle(
                size = 18.dp,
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
                size = 18.dp,
                container = Color.Transparent,
                containerChecked = Color.Transparent,
                mark = primary,
                markUnchecked = Color.Transparent,
                border = outline,
                borderWidth = 1.dp,
                shape = theme.shape(ShapeRole.Full),
                thumbSize = 8.dp,
                trackWidth = 0.dp,
                trackHeight = 0.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            // Kirigami measures in grid units, and a Plasma switch is a little over two of
            // them wide by a little over one tall. That leaves it shorter than the GTK
            // switch beside it and longer than the Windows toggle, which is where it
            // really sits; the earlier 36 dp track was written from a description and made
            // Breeze the most compact of the six, a place WinUI holds.
            switch = ToggleStyle(
                size = 22.dp,
                container = theme.color(ColorRole.SurfaceVariant),
                containerChecked = primary,
                mark = HANDLE,
                markUnchecked = HANDLE,
                border = outline,
                borderWidth = 1.dp,
                shape = theme.shape(ShapeRole.Full),
                thumbSize = 18.dp,
                trackWidth = 42.dp,
                trackHeight = 22.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            slider = SliderStyle(
                trackHeight = 3.dp,
                track = theme.color(ColorRole.OutlineVariant),
                activeTrack = primary,
                thumbSize = 16.dp,
                thumb = HANDLE,
                thumbBorder = outline,
                thumbBorderWidth = 1.dp,
                tick = null,
            ),
            progress = ProgressStyle(
                thickness = 3.dp,
                track = theme.color(ColorRole.OutlineVariant),
                indicator = primary,
                diameter = 32.dp,
                rounded = false,
                periodMillis = 900,
            ),
            divider = DividerStyle(
                thickness = 1.dp,
                color = theme.color(ColorRole.OutlineVariant),
                inset = 0.dp,
            ),
        )
    }

    override fun elevation(modifier: Modifier, elevation: Dp, shape: Shape, theme: DesignTheme, tinted: Boolean): Modifier {
        if (elevation.value <= 0f) return modifier
        return modifier
            .shadow(elevation * SHADOW_SCALE, shape, clip = false)
            .border(1.dp, theme.color(ColorRole.Outline), shape)
    }

    override fun button(variant: ButtonVariant, theme: DesignTheme): ButtonStyle {
        val accent = theme.color(ColorRole.Primary)
        val line = theme.color(ColorRole.Outline)
        val standard = theme.color(ColorRole.Surface)
        val onStandard = theme.color(ColorRole.OnSurface)
        val base = ButtonStyle(
            container = standard,
            pressedContainer = lerp(standard, onStandard, PRESS_MIX),
            content = onStandard,
            pressedContentAlpha = 1f,
            borderWidth = 1.dp,
            borderColor = line,
            pressedBorderColor = accent,
            topHighlight = null,
            // Breeze rounds a control at 4 dp, which is ShapeRole.Medium in its table.
            shape = theme.shape(ShapeRole.Medium),
            horizontalPadding = theme.space(SpaceRole.Lg),
            verticalPadding = theme.space(SpaceRole.Sm),
            minHeight = 30.dp,
            typeRole = TypeRole.Body,
            restElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledAlpha = DISABLED_ALPHA,
        )
        return when (variant) {
            // Even the accent button is a filled rectangle inside a darker line.
            ButtonVariant.Filled -> base.copy(
                container = accent,
                pressedContainer = lerp(accent, Color.Black, PRESS_SHADE),
                content = theme.color(ColorRole.OnPrimary),
                borderColor = lerp(accent, Color.Black, BORDER_SHADE),
                pressedBorderColor = lerp(accent, Color.Black, BORDER_SHADE),
            )

            // The standard button: a light fill inside a hairline.
            ButtonVariant.Tonal -> base

            ButtonVariant.Operator -> base.copy(content = accent)

            // Hovering or pressing an outlined Breeze button recolours its line rather
            // than filling it in.
            ButtonVariant.Outlined -> base.copy(
                container = Color.Transparent,
                pressedContainer = Color.Transparent,
            )

            ButtonVariant.Text -> base.copy(
                container = Color.Transparent,
                pressedContainer = Color.Transparent,
                borderWidth = 0.dp,
                borderColor = Color.Transparent,
                pressedBorderColor = Color.Transparent,
            )

            // The calculator's digit is the standard button, except that pressing it keeps
            // its own line: the accent a pressed standard button outlines itself in is
            // exactly what this tier does not carry.
            ButtonVariant.Neutral -> base.copy(pressedBorderColor = line)

            // The function key beside it: a neutral fill one step deeper than the
            // variant surface, inside the same line.
            ButtonVariant.NeutralSecondary -> {
                val deeper = lerp(theme.color(ColorRole.SurfaceVariant), onStandard, NEUTRAL_STEP)
                base.copy(
                    container = deeper,
                    pressedContainer = lerp(deeper, onStandard, PRESS_MIX),
                    pressedBorderColor = line,
                )
            }
        }
    }

    /**
     * Breeze containers: everything is framed. A card is a view inside a single pixel
     * line, a toolbar is ruled off from the content, and a menu is a framed list.
     */
    override fun container(role: ContainerRole, theme: DesignTheme): ContainerStyle {
        val line = theme.color(ColorRole.Outline)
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
                borderWidth = 1.dp,
                borderColor = line,
            )

            // A panel is a layer raised off the page holding the page's own reading ink,
            // which is `SurfaceContainer`. `Surface` is the base reading colour and is too
            // close to the page in some systems to be seen against it.
            ContainerRole.Surface -> base.copy(
                container = theme.color(ColorRole.SurfaceContainer),
                shape = theme.shape(ShapeRole.None),
            )

            // A Plasma toolbar: the window grey, tight, ruled off below.
            ContainerRole.TopAppBar -> base.copy(
                container = theme.color(ColorRole.Background),
                shape = theme.shape(ShapeRole.None),
                verticalPadding = theme.space(SpaceRole.Sm),
                separator = line,
                typeRole = TypeRole.Subtitle,
            )

            ContainerRole.Dialog -> base.copy(
                shape = theme.shape(ShapeRole.Large),
                elevation = 6.dp,
                borderWidth = 1.dp,
                borderColor = line,
                horizontalPadding = theme.space(SpaceRole.Xl),
                verticalPadding = theme.space(SpaceRole.Lg),
                scrim = Color.Black.copy(alpha = SCRIM_ALPHA),
            )

            ContainerRole.Menu -> base.copy(
                shape = theme.shape(ShapeRole.Small),
                elevation = 4.dp,
                borderWidth = 1.dp,
                borderColor = line,
                horizontalPadding = 0.dp,
                verticalPadding = theme.space(SpaceRole.Xs),
            )

            ContainerRole.Tooltip -> base.copy(
                shape = theme.shape(ShapeRole.ExtraSmall),
                borderWidth = 1.dp,
                borderColor = line,
                horizontalPadding = theme.space(SpaceRole.Sm),
                verticalPadding = theme.space(SpaceRole.Xs),
                typeRole = TypeRole.Caption,
            )
        }
    }

    /**
     * A Plasma tab bar: the selected tab is a framed page tab sitting on the toolbar,
     * with a thin highlight line along its top edge.
     */
    override fun tabs(theme: DesignTheme): TabsStyle = TabsStyle(
        container = theme.color(ColorRole.Background),
        shape = theme.shape(ShapeRole.None),
        selectedContent = theme.color(ColorRole.OnSurface),
        unselectedContent = theme.color(ColorRole.OnSurfaceVariant),
        selectedContainer = theme.color(ColorRole.Surface),
        selectedShape = theme.shape(ShapeRole.ExtraSmall),
        indicator = theme.color(ColorRole.Primary),
        indicatorHeight = 2.dp,
        indicatorShape = theme.shape(ShapeRole.None),
        indicatorFillsTab = true,
        horizontalPadding = theme.space(SpaceRole.Lg),
        verticalPadding = theme.space(SpaceRole.Xs),
        typeRole = TypeRole.Body,
    )

    /**
     * A framed view: the white of a list inside a hairline that is recoloured rather than
     * thickened when the caret goes in.
     *
     * The same thing a Breeze outlined button does when it is pressed, and the same reason:
     * a line that grows moves everything beside it by a pixel, and Plasma does not.
     * Shortest of the six after the HIG field, because Kirigami packs tightly.
     */
    override fun field(theme: DesignTheme): FieldStyle = FieldStyle(
        container = theme.color(ColorRole.Surface),
        containerFocused = theme.color(ColorRole.Surface),
        border = theme.color(ColorRole.Outline),
        borderFocused = theme.color(ColorRole.Primary),
        borderWidth = 1.dp,
        borderWidthFocused = 1.dp,
        underline = null,
        shape = theme.shape(ShapeRole.Medium),
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        cursor = theme.color(ColorRole.Primary),
        minHeight = 28.dp,
    )

    /**
     * Breeze icon metrics: a 22 dp grid drawn with a thin, even stroke and mitred joins,
     * which is what gives the set its drafted look next to Adwaita's solid symbolics.
     */
    override fun icon(role: IconRole, theme: DesignTheme): IconStyle = IconStyle(
        size = 22.dp,
        strokeWidth = 1.25.dp,
        cap = StrokeCap.Butt,
        join = StrokeJoin.Miter,
    )

    /** A calendar grid, a stepped time field, and a drop down list for a choice. */
    override val pickers: PickerRules = PickerRules(
        date = DatePresentation.CalendarGrid,
        time = TimePresentation.Stepper,
        choice = ChoicePresentation.ExposedMenu,
    )

    override val motion: Motion = Motion(
        // Plasma's transitions are quick and nearly linear: a Breeze control is meant to
        // feel mechanical, so the release is shorter than the press.
        pressMillis = 100,
        releaseMillis = 80,
        easing = LinearEasing,
        tooltipDelayMillis = 700,
        // Mechanical: the quickest standard change of the seven.
        quickMillis = 80,
        standardMillis = 150,
        slowMillis = 250,
        emphasizedMillis = 200,
    )

    /**
     * A Kirigami page stack: a dense strip of destinations, and the selected one filled
     * solid with the highlight.
     *
     * That solid fill is the one place Plasma spends its accent on a large area, and it is
     * what a selected row in a KDE sidebar, a file manager list and a settings tree all
     * look like. The strip is the window grey rather than the view white, and it is ruled
     * off, because Breeze marks every edge.
     *
     * Everything here is tighter than the other five: Kirigami's grid unit is smaller than
     * GNOME's six pixel step, and a Plasma sidebar fits more rows in the same height.
     */
    override fun navigation(widthClass: WidthClass, theme: DesignTheme): NavigationStyle =
        NavigationStyle(
            presentation = when (widthClass) {
                WidthClass.Compact -> NavigationPresentation.Bar
                WidthClass.Medium -> NavigationPresentation.Rail
                WidthClass.Expanded -> NavigationPresentation.Drawer
            },
            container = theme.color(ColorRole.Background),
            content = theme.color(ColorRole.OnSurfaceVariant),
            selectedContent = theme.color(ColorRole.OnPrimary),
            indicator = theme.color(ColorRole.Primary),
            indicatorShape = theme.shape(ShapeRole.ExtraSmall),
            indicatorKind = NavigationIndicator.Pill,
            indicatorExtent = NavigationExtent.Destination,
            separator = theme.color(ColorRole.Outline),
            // The selected row is filled with the accent, so its count takes the ink made
            // to read on the accent, as its label does.
            countContent = theme.color(ColorRole.OnSurfaceVariant),
            selectedCountContent = theme.color(ColorRole.OnPrimary),
            barHeight = 48.dp,
            railWidth = 56.dp,
            drawerWidth = 220.dp,
            itemSpacing = theme.space(SpaceRole.Xs),
            itemPadding = theme.space(SpaceRole.Sm),
            labelInRail = true,
            typeRole = TypeRole.Caption,
        )

    /**
     * An overlay drawer: a framed panel, barely rounded, that covers less of the window
     * than the others do.
     *
     * No grab handle inside it. Plasma puts the thing you pull on outside the drawer, on
     * the edge it comes from, so a bar drawn along the sheet's own edge would be a second
     * handle for a gesture this one does not offer.
     */
    override fun sheet(widthClass: WidthClass, theme: DesignTheme): SheetStyle = SheetStyle(
        edge = if (widthClass == WidthClass.Compact) SheetEdge.Bottom else SheetEdge.End,
        container = theme.color(ColorRole.Surface),
        content = theme.color(ColorRole.OnSurface),
        shape = theme.shape(ShapeRole.Large),
        elevation = 4.dp,
        scrim = Color.Black.copy(alpha = SCRIM_ALPHA),
        handle = null,
        widthFraction = 0.32f,
        heightFraction = 0.45f,
        padding = theme.space(SpaceRole.Lg),
        borderWidth = 1.dp,
        borderColor = theme.color(ColorRole.Outline),
    )

    /**
     * A framed chip along the bottom edge, centred.
     *
     * Breeze marks a layer with a line before it marks it with anything else, and a
     * message is a layer: this is the same frame a menu, a tooltip and a card get, rather
     * than the inverted surface Material uses or the dark overlay GNOME lays over content.
     * The two timings are Kirigami's own short and long.
     */
    /**
     * The notification count Plasma puts on a task manager entry: a small rounded
     * rectangle rather than a capsule, over the top end corner, cut at 99. Breeze draws
     * its corners square enough that a pill would read as another system's.
     */
    override fun badge(theme: DesignTheme): BadgeStyle = BadgeStyle(
        placement = BadgePlacement.Overlap,
        maxCount = 99,
        height = 16.dp,
        dotSize = 6.dp,
        horizontalPadding = 4.dp,
        shape = theme.shape(ShapeRole.Small),
        labelSize = 10.sp,
        labelWeight = FontWeight.Bold,
        offsetX = (-4).dp,
        offsetY = 4.dp,
        ringWidth = 0.dp,
        ring = Color.Transparent,
        gap = theme.space(SpaceRole.Sm),
    )

    /**
     * `QSplitter` under Breeze: a line in the frame colour with a short grip of dots across
     * its middle, which is the one splitter of the seven that shows where to take it.
     */
    override fun splitPane(widthClass: WidthClass, theme: DesignTheme): SplitPaneStyle =
        super.splitPane(widthClass, theme).copy(
            defaultWidth = 240.dp,
            minWidth = 160.dp,
            maxWidth = 480.dp,
            lineColor = theme.color(ColorRole.Outline),
            handle = SplitHandle(
                thickness = 3.dp,
                length = 24.dp,
                color = theme.color(ColorRole.OnSurfaceVariant),
                shape = theme.shape(ShapeRole.ExtraSmall),
            ),
            grabWidth = 6.dp,
            sideBackground = theme.color(ColorRole.Background),
        )

    /**
     * Kate under Breeze: a gutter a shade off the text with a rule along its edge, the
     * current line filled, and the red squiggle KTextEditor uses.
     */
    override fun codeEditor(theme: DesignTheme): CodeEditorStyle =
        defaultCodeEditorStyle(theme).copy(
            gutter = theme.color(ColorRole.SurfaceContainer),
            gutterDivider = theme.color(ColorRole.OutlineVariant),
            gutterDividerWidth = 1.dp,
            currentLine = theme.color(ColorRole.Primary).copy(alpha = 0.1f),
            gutterPadding = 8.dp,
            textInset = 4.dp,
        )

    override fun message(theme: DesignTheme): MessageStyle = MessageStyle(
        container = theme.color(ColorRole.SurfaceContainer),
        content = theme.color(ColorRole.OnSurface),
        actionContent = theme.color(ColorRole.Primary),
        shape = theme.shape(ShapeRole.Small),
        elevation = 4.dp,
        placement = MessagePlacement.BottomCenter,
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        inset = theme.space(SpaceRole.Md),
        shortMillis = 4_000,
        longMillis = 7_000,
        borderWidth = 1.dp,
        borderColor = theme.color(ColorRole.Outline),
        typeRole = TypeRole.Body,
    )

    /**
     * Breeze's caption: small square buttons at the trailing edge, barely rounded, with a
     * light hover and the negative colour under close.
     *
     * The smallest set of the seven, which is the house style: Plasma spends less room on
     * chrome than GNOME next door, and the Dolphin window in the reference screen puts
     * three small glyphs where GNOME puts three circles. The title is centred, which both
     * Breeze windows in the reference do.
     */
    override fun caption(theme: DesignTheme, titleBar: TitleBar): CaptionStyle = CaptionStyle(
        side = CaptionSide.End,
        buttonWidth = 24.dp,
        buttonHeight = 24.dp,
        shape = theme.shape(ShapeRole.ExtraSmall),
        minimiseContainer = Color.Transparent,
        maximiseContainer = Color.Transparent,
        closeContainer = Color.Transparent,
        hover = theme.color(ColorRole.SurfaceVariant),
        closeHover = theme.color(ColorRole.Error),
        glyph = theme.color(ColorRole.OnSurfaceVariant),
        closeHoverGlyph = Color.White,
        glyphStroke = 1.dp,
        glyphAtRest = true,
        spacing = theme.space(SpaceRole.Xs),
        edgePadding = theme.space(SpaceRole.Sm),
        titleAlignment = CaptionTitleAlignment.Center,
        // The window's outline belongs to the compositor here and the buttons are drawn at
        // the end this platform puts them, so there is no corner to come in from. What the
        // mode chooses is how tall the caption is.
        height = if (titleBar == TitleBar.Normal) TALL_CAPTION else PLAIN_CAPTION,
    )

    private const val SCRIM_ALPHA = 0.5f
    private const val PRESS_MIX = 0.12f

    /** How far a calculator's function key sits from its digit, towards the ink. */
    private const val NEUTRAL_STEP = 0.08f
    private const val PRESS_SHADE = 0.1f
    private const val BORDER_SHADE = 0.22f
    private const val SHADOW_SCALE = 0.75f

    /**
     * A checkable button: Breeze's shallow corner and frame, which a checked one keeps and
     * draws in the highlight colour over a light tint of it, rather than filling solid.
     */
    override fun chip(theme: DesignTheme): ChipStyle {
        val highlight = theme.color(ColorRole.Primary)
        return ChipStyle(
            container = theme.color(ColorRole.Surface),
            selectedContainer = highlight.copy(alpha = 0.2f),
            content = theme.color(ColorRole.OnSurface),
            selectedContent = theme.color(ColorRole.OnSurface),
            borderWidth = 1.dp,
            borderColor = theme.color(ColorRole.Outline),
            selectedBorderColor = highlight,
            shape = theme.shape(ShapeRole.Small),
            height = 30.dp,
            horizontalPadding = theme.space(SpaceRole.Sm) + 2.dp,
            iconGap = 4.dp,
            typeRole = TypeRole.Label,
            leadingCheck = false,
            pressedAlpha = 0.8f,
            disabledAlpha = 0.5f,
        )
    }

    /**
     * Kirigami's main action. On a phone it floats as a round highlight button over the
     * bottom of the page; on a desktop it is a tool button with its label beside the glyph
     * at the end of the toolbar.
     */
    override fun floatingAction(widthClass: WidthClass, theme: DesignTheme): FloatingActionStyle =
        if (widthClass == WidthClass.Compact) {
            FloatingActionStyle(
                placement = FloatingActionPlacement.OverPageBottomEnd,
                form = FloatingActionForm.Disc,
                container = theme.color(ColorRole.Primary),
                content = theme.color(ColorRole.OnPrimary),
                shape = theme.shape(ShapeRole.Full),
                size = 48.dp,
                horizontalPadding = theme.space(SpaceRole.Sm),
                elevation = 4.dp,
                borderWidth = 0.dp,
                borderColor = Color.Transparent,
                typeRole = TypeRole.Label,
                inset = theme.space(SpaceRole.Lg),
                pressedAlpha = 0.8f,
            )
        } else {
            FloatingActionStyle(
                placement = FloatingActionPlacement.BarEnd,
                form = FloatingActionForm.Labelled,
                container = Color.Transparent,
                content = theme.color(ColorRole.OnSurface),
                shape = theme.shape(ShapeRole.Small),
                size = 32.dp,
                horizontalPadding = theme.space(SpaceRole.Sm),
                elevation = 0.dp,
                borderWidth = 0.dp,
                borderColor = Color.Transparent,
                typeRole = TypeRole.Label,
                inset = theme.space(SpaceRole.Sm),
                pressedAlpha = 0.8f,
            )
        }
}
