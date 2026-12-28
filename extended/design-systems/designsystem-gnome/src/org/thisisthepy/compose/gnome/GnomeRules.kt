package org.thisisthepy.compose.gnome

import androidx.compose.animation.core.FastOutSlowInEasing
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
import org.thisisthepy.compose.designsystem.SplitPanePresentation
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
 * GNOME 50 rules, in the Adwaita design language.
 *
 * Reference: the GNOME Human Interface Guidelines ("Ui Styling") and the libadwaita
 * stylesheet, GNOME 50, the same revision the generated token table cites.
 *
 * Adwaita keeps surfaces flat and separates layers with a hairline rather than a tint, it
 * spends its accent on one suggested action per view, and a pressed control changes fill
 * and stops: nothing ripples and nothing rises.
 */
object GnomeRules : ComponentRules {
    /**
     * GNOME Calculator's keys are ordinary GTK buttons, so they keep the 6 dp button
     * corner, which is ShapeRole.Small in the Adwaita table.
     */
    override fun actionKeyShape(theme: DesignTheme): Shape = theme.shape(ShapeRole.Small)

    // The same value Material, Cupertino and Fluent use for a control nobody can press.
    private const val DISABLED_ALPHA = 0.38f

    /**
     * The knob on a switch and on a slider, which is white in both schemes.
     *
     * GTK does not recolour a knob when the switch is thrown or when the session turns
     * dark: what changes is the track behind it. Taking the knob from the reading surface
     * instead loses it entirely in a dark session, where the surface is the same near
     * black the knob would be sitting on.
     */
    private val HANDLE = Color(0xFFFFFFFF)

    override fun controls(theme: DesignTheme): ControlsStyle {
        val primary = theme.color(ColorRole.Primary)
        val onPrimary = theme.color(ColorRole.OnPrimary)
        val outline = theme.color(ColorRole.Outline)
        // Adwaita: a softly rounded box, a radio button that fills in when it is chosen,
        // and a wide pill switch carrying a white knob. The switch is the widest of the
        // six, which is what makes GNOME read as GNOME at a glance.
        return ControlsStyle(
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
            // A chosen radio button fills with the accent and carries a white dot. It does
            // not keep a pale centre with a coloured dot inside it, which is the Material
            // answer and reads as the wrong desktop.
            radioButton = ToggleStyle(
                size = 18.dp,
                container = Color.Transparent,
                containerChecked = primary,
                mark = onPrimary,
                markUnchecked = Color.Transparent,
                border = outline,
                borderWidth = 1.dp,
                shape = theme.shape(ShapeRole.Full),
                thumbSize = 8.dp,
                trackWidth = 0.dp,
                trackHeight = 0.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            // 48 by 26 carrying a 22 knob: the GTK switch, and the roomiest of the six.
            switch = ToggleStyle(
                size = 20.dp,
                container = theme.color(ColorRole.SurfaceVariant),
                containerChecked = primary,
                mark = HANDLE,
                markUnchecked = HANDLE,
                border = outline,
                borderWidth = 1.dp,
                shape = theme.shape(ShapeRole.Full),
                thumbSize = 22.dp,
                trackWidth = 48.dp,
                trackHeight = 26.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            slider = SliderStyle(
                trackHeight = 4.dp,
                track = theme.color(ColorRole.OutlineVariant),
                activeTrack = primary,
                thumbSize = 18.dp,
                thumb = HANDLE,
                thumbBorder = outline,
                thumbBorderWidth = 1.dp,
                tick = null,
            ),
            progress = ProgressStyle(
                thickness = 4.dp,
                track = theme.color(ColorRole.OutlineVariant),
                indicator = primary,
                diameter = 32.dp,
                rounded = true,
                periodMillis = 1000,
            ),
            // The border grey rather than the fainter one. A boxed list is the place
            // Adwaita rules between rows, and the layer it sits on is a step off white
            // already: the faint rule is within five parts of that layer, so the rows run
            // together with nothing between them.
            divider = DividerStyle(
                thickness = 1.dp,
                color = outline,
                inset = 0.dp,
            ),
        )
    }

    override fun elevation(modifier: Modifier, elevation: Dp, shape: Shape, theme: DesignTheme, tinted: Boolean): Modifier {
        if (elevation.value <= 0f) return modifier
        // Half the requested height, because a Material shadow at the same number reads as
        // a floating card rather than a GTK popover. The surface colour is left alone: a
        // raised Adwaita layer is marked by its border, not by a tone shift.
        return modifier
            .shadow(elevation * SHADOW_SCALE, shape, clip = false)
            .border(1.dp, theme.color(ColorRole.OutlineVariant), shape)
    }

    override fun button(variant: ButtonVariant, theme: DesignTheme): ButtonStyle {
        val neutral = theme.color(ColorRole.SurfaceVariant)
        val neutralPressed = lerp(neutral, theme.color(ColorRole.OnSurface), PRESS_MIX)
        val onNeutral = theme.color(ColorRole.OnSurface)
        val base = ButtonStyle(
            container = neutral,
            pressedContainer = neutralPressed,
            content = onNeutral,
            pressedContentAlpha = 1f,
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
            pressedBorderColor = Color.Transparent,
            topHighlight = null,
            // GTK buttons are 6 dp rounded, which is ShapeRole.Small in the Adwaita table.
            shape = theme.shape(ShapeRole.Small),
            horizontalPadding = theme.space(SpaceRole.Md),
            verticalPadding = theme.space(SpaceRole.Sm),
            minHeight = 34.dp,
            typeRole = TypeRole.BodyStrong,
            restElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledAlpha = DISABLED_ALPHA,
        )
        return when (variant) {
            // The suggested action, and the only place the accent appears.
            ButtonVariant.Filled -> base.copy(
                container = theme.color(ColorRole.Primary),
                pressedContainer = lerp(theme.color(ColorRole.Primary), Color.Black, PRESS_SHADE),
                content = theme.color(ColorRole.OnPrimary),
                shape = theme.shape(ShapeRole.Full),
            )

            // The standard button: grey, not a tinted accent, which is the visible
            // difference from a Material screen where every variant carries the hue.
            ButtonVariant.Tonal -> base

            ButtonVariant.Operator -> base.copy(content = theme.color(ColorRole.Primary))

            ButtonVariant.Outlined -> base.copy(
                container = Color.Transparent,
                borderWidth = 1.dp,
                borderColor = theme.color(ColorRole.Outline),
                pressedBorderColor = theme.color(ColorRole.Outline),
            )

            // A flat button, which takes the neutral fill only while it is held.
            ButtonVariant.Text -> base.copy(
                container = Color.Transparent,
                pressedContainer = neutral,
            )

            // The calculator's digit is the standard button as it stands.
            ButtonVariant.Neutral -> base

            // The function key beside it: the same grey one step towards the ink.
            ButtonVariant.NeutralSecondary -> {
                val deeper = lerp(neutral, onNeutral, NEUTRAL_STEP)
                base.copy(
                    container = deeper,
                    pressedContainer = lerp(deeper, onNeutral, PRESS_MIX),
                )
            }
        }
    }

    /**
     * Adwaita containers: a card is a flat view with a hairline, a header bar is the
     * chrome grey ruled off from the view below it, and a dialog is a rounded sheet.
     */
    override fun container(role: ContainerRole, theme: DesignTheme): ContainerStyle {
        val hairline = theme.color(ColorRole.OutlineVariant)
        val base = ContainerStyle(
            container = theme.color(ColorRole.Surface),
            content = theme.color(ColorRole.OnSurface),
            shape = theme.shape(ShapeRole.Large),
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
            // A boxed list: the view white, a 12 dp corner and a single line around it.
            ContainerRole.Card -> base.copy(
                shape = theme.shape(ShapeRole.Medium),
                borderWidth = 1.dp,
                borderColor = hairline,
            )

            // A panel is a layer raised off the page holding the page's own reading ink,
            // which is `SurfaceContainer`. `Surface` is the base reading colour and is too
            // close to the page in some systems to be seen against it.
            ContainerRole.Surface -> base.copy(
                container = theme.color(ColorRole.SurfaceContainer),
                shape = theme.shape(ShapeRole.None),
            )

            // A header bar: the chrome grey, flat, with a rule under it.
            ContainerRole.TopAppBar -> base.copy(
                container = theme.color(ColorRole.SurfaceVariant),
                shape = theme.shape(ShapeRole.None),
                verticalPadding = theme.space(SpaceRole.Sm),
                separator = hairline,
                typeRole = TypeRole.BodyStrong,
            )

            ContainerRole.Dialog -> base.copy(
                elevation = 4.dp,
                borderWidth = 1.dp,
                borderColor = hairline,
                horizontalPadding = theme.space(SpaceRole.Xl),
                verticalPadding = theme.space(SpaceRole.Lg),
                scrim = Color.Black.copy(alpha = SCRIM_ALPHA),
            )

            // A popover: rounded, bordered, and only shallowly raised.
            ContainerRole.Menu -> base.copy(
                shape = theme.shape(ShapeRole.Medium),
                elevation = 3.dp,
                borderWidth = 1.dp,
                borderColor = hairline,
                horizontalPadding = 0.dp,
                verticalPadding = theme.space(SpaceRole.Xs),
            )

            // A GTK tooltip is a dark chip with light text in both schemes.
            ContainerRole.Tooltip -> base.copy(
                container = theme.color(ColorRole.OnSurface),
                content = theme.color(ColorRole.Surface),
                shape = theme.shape(ShapeRole.Small),
                horizontalPadding = theme.space(SpaceRole.Sm),
                verticalPadding = theme.space(SpaceRole.Xs),
                typeRole = TypeRole.Caption,
            )
        }
    }

    /**
     * A view switcher: the selected view is a filled pill in the header bar, which is
     * what GNOME uses where Material would underline and Fluent would draw a pivot bar.
     */
    override fun tabs(theme: DesignTheme): TabsStyle = TabsStyle(
        container = theme.color(ColorRole.SurfaceVariant),
        shape = theme.shape(ShapeRole.None),
        selectedContent = theme.color(ColorRole.OnSurface),
        unselectedContent = theme.color(ColorRole.OnSurfaceVariant),
        selectedContainer = theme.color(ColorRole.Surface),
        selectedShape = theme.shape(ShapeRole.Full),
        indicator = Color.Transparent,
        indicatorHeight = 0.dp,
        indicatorShape = theme.shape(ShapeRole.None),
        indicatorFillsTab = true,
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Xs),
        typeRole = TypeRole.BodyStrong,
    )

    /**
     * A GTK entry: the chrome grey filled in, rounded at six, with the accent taking over
     * the line when the caret goes in.
     *
     * No rule underneath. Adwaita marks the focused entry all the way round, which is the
     * clearest difference from the Material field beside it.
     */
    override fun field(theme: DesignTheme): FieldStyle = FieldStyle(
        container = theme.color(ColorRole.SurfaceVariant),
        containerFocused = theme.color(ColorRole.SurfaceVariant),
        border = theme.color(ColorRole.Outline),
        borderFocused = theme.color(ColorRole.Primary),
        borderWidth = 1.dp,
        borderWidthFocused = 2.dp,
        underline = null,
        shape = theme.shape(ShapeRole.Small),
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        cursor = theme.color(ColorRole.Primary),
        minHeight = 34.dp,
    )

    /**
     * Adwaita icon metrics: a 16 dp symbolic grid drawn with a heavier stem and rounded
     * ends, which is what makes a GNOME icon read as solid rather than outlined.
     */
    override fun icon(role: IconRole, theme: DesignTheme): IconStyle = IconStyle(
        size = 16.dp,
        strokeWidth = 2.dp,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )

    /** A calendar grid, a stepped time entry, and a popover list for a choice. */
    override val pickers: PickerRules = PickerRules(
        date = DatePresentation.CalendarGrid,
        time = TimePresentation.Stepper,
        choice = ChoicePresentation.ComboBox,
    )

    override val motion: Motion = Motion(
        // GTK state changes are a short symmetric ease, and nothing ripples.
        pressMillis = 200,
        releaseMillis = 200,
        easing = FastOutSlowInEasing,
        tooltipDelayMillis = 500,
        // Adwaita's transitions are even and unhurried, and its emphasis is a longer
        // version of the same curve rather than a different one.
        quickMillis = 180,
        standardMillis = 350,
        slowMillis = 500,
        emphasizedMillis = 420,
    )

    /**
     * A view switcher across the bottom of a narrow window, a sidebar down the side of a
     * wide one.
     *
     * The mark is a tint of the accent behind the selected view, rounded at the corner GTK
     * rounds a button. It is not a capsule and it is not opaque: a solid pill behind a
     * sidebar row is the Material answer, and Adwaita does not draw one anywhere.
     *
     * The strip is the header bar grey with a rule between it and the view, which is how
     * GNOME separates chrome from content everywhere else.
     */
    override fun navigation(widthClass: WidthClass, theme: DesignTheme): NavigationStyle =
        NavigationStyle(
            presentation = when (widthClass) {
                WidthClass.Compact -> NavigationPresentation.Bar
                WidthClass.Medium -> NavigationPresentation.Rail
                WidthClass.Expanded -> NavigationPresentation.Drawer
            },
            container = theme.color(ColorRole.SurfaceVariant),
            content = theme.color(ColorRole.OnSurfaceVariant),
            selectedContent = theme.color(ColorRole.Primary),
            indicator = theme.color(ColorRole.Primary).copy(alpha = SELECTED_TINT),
            indicatorShape = theme.shape(ShapeRole.Medium),
            indicatorKind = NavigationIndicator.Pill,
            indicatorExtent = NavigationExtent.Destination,
            separator = theme.color(ColorRole.OutlineVariant),
            // The selected row is a faint tint of the accent, light enough that the
            // secondary ink still reads on it.
            countContent = theme.color(ColorRole.OnSurfaceVariant),
            selectedCountContent = theme.color(ColorRole.OnSurfaceVariant),
            barHeight = 60.dp,
            railWidth = 68.dp,
            drawerWidth = 240.dp,
            itemSpacing = theme.space(SpaceRole.Xs),
            itemPadding = theme.space(SpaceRole.Sm),
            labelInRail = true,
            typeRole = TypeRole.Caption,
        )

    /**
     * A bottom sheet with a grab handle, rounded at the corner Adwaita rounds a window.
     *
     * Barely raised and lined instead: everywhere else here a layer is separated from what
     * it covers by a hairline rather than by a shadow, and a sheet is no exception.
     */
    override fun sheet(widthClass: WidthClass, theme: DesignTheme): SheetStyle = SheetStyle(
        edge = if (widthClass == WidthClass.Compact) SheetEdge.Bottom else SheetEdge.End,
        container = theme.color(ColorRole.Surface),
        content = theme.color(ColorRole.OnSurface),
        shape = theme.shape(ShapeRole.Large),
        elevation = 2.dp,
        scrim = Color.Black.copy(alpha = SCRIM_ALPHA),
        handle = theme.color(ColorRole.Outline),
        widthFraction = 0.34f,
        heightFraction = 0.52f,
        padding = theme.space(SpaceRole.Lg),
        borderWidth = 1.dp,
        borderColor = theme.color(ColorRole.OutlineVariant),
    )

    /**
     * A toast: a dark capsule centred along the bottom edge.
     *
     * Dark in a light session and dark again in a dark one, because GTK draws a toast in
     * the overlay colours it uses for anything laid over content, and those do not follow
     * the scheme. Fully rounded, which is the shape nothing else in Adwaita has, and five
     * seconds, which is what a toast is given when nobody names a time.
     */
    /**
     * The count pill at the end of a libadwaita sidebar row. It does not sit on a corner
     * at all: it waits beside the thing it counts, at the end of its line, and writes the
     * number out in full, so 120 reads as 120 at the end of the row.
     */
    override fun badge(theme: DesignTheme): BadgeStyle = BadgeStyle(
        placement = BadgePlacement.Trailing,
        maxCount = null,
        height = 20.dp,
        dotSize = 8.dp,
        horizontalPadding = 7.dp,
        shape = theme.shape(ShapeRole.Full),
        labelSize = 12.sp,
        labelWeight = FontWeight.Bold,
        offsetX = 0.dp,
        offsetY = 0.dp,
        ringWidth = 0.dp,
        ring = Color.Transparent,
        gap = theme.space(SpaceRole.Sm),
    )

    /**
     * `AdwOverlaySplitView`: the sidebar sits beside the content when there is room, and in
     * a medium window it is laid over the content instead of squeezing it, which is the
     * libadwaita breakpoint answer. A one pixel border separates the sidebar's grey from
     * the view.
     */
    override fun splitPane(widthClass: WidthClass, theme: DesignTheme): SplitPaneStyle =
        super.splitPane(widthClass, theme).copy(
            presentation = when (widthClass) {
                WidthClass.Compact -> SplitPanePresentation.Stacked
                WidthClass.Medium -> SplitPanePresentation.Overlay
                WidthClass.Expanded -> SplitPanePresentation.SideBySide
            },
            defaultWidth = 260.dp,
            minWidth = 180.dp,
            maxWidth = 360.dp,
            keyStep = 6.dp,
            lineColor = theme.color(ColorRole.OutlineVariant),
            grabWidth = 6.dp,
            sideBackground = theme.color(ColorRole.SurfaceContainer),
        )

    /**
     * GtkSourceView under Adwaita: quiet numbers on the view's own surface, the current line
     * a light wash of the ink, the wavy line the platform uses for spelling, and the eight
     * column tab GtkSourceView sets when nobody chooses one.
     */
    override fun codeEditor(theme: DesignTheme): CodeEditorStyle =
        defaultCodeEditorStyle(theme).copy(
            currentLine = theme.color(ColorRole.OnSurface).copy(alpha = 0.05f),
            lineNumber = theme.color(ColorRole.OnSurface).copy(alpha = 0.45f),
            tabWidth = 8,
            textInset = 6.dp,
        )

    override fun message(theme: DesignTheme): MessageStyle = MessageStyle(
        container = OVERLAY,
        content = ON_OVERLAY,
        actionContent = ON_OVERLAY,
        shape = theme.shape(ShapeRole.Full),
        elevation = 3.dp,
        placement = MessagePlacement.BottomCenter,
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        inset = theme.space(SpaceRole.Md),
        shortMillis = 5_000,
        longMillis = 10_000,
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        typeRole = TypeRole.Body,
    )

    /**
     * Adwaita's caption: three grey circles at the trailing edge, and the title centred.
     *
     * A GNOME window button is a filled disc rather than a bare glyph or a hover zone, and
     * the fill is there at rest rather than appearing under the pointer. That, and the
     * centred title, are what the GNOME 50 screen in the reference shows on every window
     * in it, and they are the two things that make a header bar read as GNOME's before
     * anything inside it is read at all.
     */
    override fun caption(theme: DesignTheme, titleBar: TitleBar): CaptionStyle = CaptionStyle(
        side = CaptionSide.End,
        buttonWidth = 26.dp,
        buttonHeight = 26.dp,
        shape = theme.shape(ShapeRole.Full),
        // A tint rather than a stored grey. The header bar's own colour is the grey a
        // stored one would have been, so the discs came out the colour of the bar and
        // the set read as three bare glyphs, which is the GTK button this is not.
        // libadwaita defines its own button fill the same way, and for the same reason.
        minimiseContainer = captionFill(theme.dark, BUTTON_TINT),
        maximiseContainer = captionFill(theme.dark, BUTTON_TINT),
        closeContainer = captionFill(theme.dark, BUTTON_TINT),
        hover = captionFill(theme.dark, BUTTON_TINT_HOVER),
        closeHover = theme.color(ColorRole.Error),
        glyph = theme.color(ColorRole.OnSurface),
        closeHoverGlyph = Color.White,
        glyphStroke = 1.5.dp,
        glyphAtRest = true,
        spacing = theme.space(SpaceRole.Sm),
        edgePadding = theme.space(SpaceRole.Sm),
        titleAlignment = CaptionTitleAlignment.Center,
        // The window's outline belongs to the compositor here and the buttons are drawn at
        // the end this platform puts them, so there is no corner to come in from. What the
        // mode chooses is how tall the caption is.
        height = if (titleBar == TitleBar.Normal) TALL_CAPTION else PLAIN_CAPTION,
    )

    /** A fill that darkens a light bar and lightens a dark one, whatever colour it is. */
    private fun captionFill(dark: Boolean, alpha: Float): Color =
        if (dark) Color.White.copy(alpha = alpha) else Color.Black.copy(alpha = alpha)

    /** How far a window button's fill moves the header bar under it. */
    private const val BUTTON_TINT = 0.10f
    private const val BUTTON_TINT_HOVER = 0.20f

    private const val SCRIM_ALPHA = 0.45f
    private const val PRESS_MIX = 0.1f

    /** How far a calculator's function key sits from its digit, towards the ink. */
    private const val NEUTRAL_STEP = 0.08f
    private const val PRESS_SHADE = 0.16f
    private const val SHADOW_SCALE = 0.5f

    /** How much of the accent stands behind the selected destination. */
    private const val SELECTED_TINT = 0.25f

    /** The overlay grey GTK lays over content, and the white it writes on it. */
    private val OVERLAY = Color(0xFF383838)
    private val ON_OVERLAY = Color(0xFFFFFFFF)

    /**
     * A pill button: Adwaita's capsule on the neutral button fill, taking the accent when
     * toggled. No line, as no Adwaita button has one.
     */
    override fun chip(theme: DesignTheme): ChipStyle = ChipStyle(
        container = theme.color(ColorRole.SurfaceVariant),
        selectedContainer = theme.color(ColorRole.Primary),
        content = theme.color(ColorRole.OnSurface),
        selectedContent = theme.color(ColorRole.OnPrimary),
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        selectedBorderColor = Color.Transparent,
        shape = theme.shape(ShapeRole.Full),
        height = 34.dp,
        horizontalPadding = theme.space(SpaceRole.Md),
        iconGap = 6.dp,
        typeRole = TypeRole.Label,
        leadingCheck = false,
        pressedAlpha = 0.75f,
        disabledAlpha = 0.5f,
    )

    /**
     * The header bar's new button: the glyph alone on the neutral button fill, at the
     * start of the header bar, where an Adwaita application puts the thing it makes.
     */
    override fun floatingAction(widthClass: WidthClass, theme: DesignTheme): FloatingActionStyle =
        FloatingActionStyle(
            placement = FloatingActionPlacement.BarStart,
            form = FloatingActionForm.Glyph,
            container = theme.color(ColorRole.SurfaceVariant),
            content = theme.color(ColorRole.OnSurface),
            shape = theme.shape(ShapeRole.Small),
            size = 34.dp,
            horizontalPadding = theme.space(SpaceRole.Sm),
            elevation = 0.dp,
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
            typeRole = TypeRole.Label,
            inset = theme.space(SpaceRole.Sm),
            pressedAlpha = 0.7f,
        )
}
