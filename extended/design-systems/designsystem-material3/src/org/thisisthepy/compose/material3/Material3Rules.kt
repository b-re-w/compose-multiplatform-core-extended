package org.thisisthepy.compose.material3

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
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
import org.thisisthepy.compose.designsystem.ControlWidgets
import org.thisisthepy.compose.designsystem.ControlsStyle
import org.thisisthepy.compose.designsystem.DatePresentation
import org.thisisthepy.compose.designsystem.DesignTheme
import org.thisisthepy.compose.designsystem.DividerStyle
import org.thisisthepy.compose.designsystem.FieldStyle
import org.thisisthepy.compose.designsystem.FieldUnderline
import org.thisisthepy.compose.designsystem.FloatingActionForm
import org.thisisthepy.compose.designsystem.FloatingActionPlacement
import org.thisisthepy.compose.designsystem.FloatingActionStyle
import org.thisisthepy.compose.designsystem.IconRole
import org.thisisthepy.compose.designsystem.IconStyle
import org.thisisthepy.compose.designsystem.MaterialRole
import org.thisisthepy.compose.designsystem.MessagePlacement
import org.thisisthepy.compose.designsystem.MessageStyle
import org.thisisthepy.compose.designsystem.Motion
import org.thisisthepy.compose.designsystem.NavigationIndicator
import org.thisisthepy.compose.designsystem.NavigationPresentation
import org.thisisthepy.compose.designsystem.NavigationStyle
import org.thisisthepy.compose.designsystem.PLAIN_CAPTION
import org.thisisthepy.compose.designsystem.PickerRules
import org.thisisthepy.compose.designsystem.PressLook
import org.thisisthepy.compose.designsystem.ProgressStyle
import org.thisisthepy.compose.designsystem.SHEET_HANDLE_ALPHA
import org.thisisthepy.compose.designsystem.ShapeRole
import org.thisisthepy.compose.designsystem.SheetEdge
import org.thisisthepy.compose.designsystem.SheetStyle
import org.thisisthepy.compose.designsystem.SliderStyle
import org.thisisthepy.compose.designsystem.SpaceRole
import org.thisisthepy.compose.designsystem.SplitHandle
import org.thisisthepy.compose.designsystem.SplitPaneStyle
import org.thisisthepy.compose.designsystem.SurfaceMaterial
import org.thisisthepy.compose.designsystem.TALL_CAPTION
import org.thisisthepy.compose.designsystem.TabsStyle
import org.thisisthepy.compose.designsystem.TimePresentation
import org.thisisthepy.compose.designsystem.TitleBar
import org.thisisthepy.compose.designsystem.ToggleStyle
import org.thisisthepy.compose.designsystem.TypeRole
import org.thisisthepy.compose.designsystem.WidthClass
import org.thisisthepy.compose.designsystem.defaultCodeEditorStyle

/**
 * Material 3 Expressive rules: elevation, button variants and motion.
 *
 * Reference: m3.material.io, "Elevation", "Buttons", "Shape" and "Motion easing and
 * duration", the 2025 expressive revision, which is the revision the generated token
 * table cites and the one the screens in `docs/references/design-systems/material3/` are
 * drawn in.
 *
 * Elevation is tonal plus a shadow, buttons are capsules at every size with a state layer
 * that grows on press, motion uses the emphasised easing, and corners are cut on the
 * expressive ladder, which is the part of this that a reader sees first.
 */
object Material3Rules : ComponentRules {
    /**
     * Google's Calculator draws its keys round: a circle where the cell is square and a
     * pill where it is wider, the full shape every Material 3 button rests at.
     */
    override fun actionKeyShape(theme: DesignTheme): Shape = theme.shape(ShapeRole.Full)

    /** Material's pressed state layer: a ripple at a tenth of the content colour. */
    override fun press(theme: DesignTheme): PressLook = PressLook.Ripple(alpha = 0.10f)

    override fun elevation(modifier: Modifier, elevation: Dp, shape: Shape, theme: DesignTheme, tinted: Boolean): Modifier {
        if (elevation.value <= 0f) return modifier
        val raised = modifier.shadow(elevation, shape)
        if (!tinted) return raised
        // Material 3 raises the surface tone with height as well as casting a shadow.
        val tint = lerp(
            theme.color(ColorRole.Surface),
            theme.color(ColorRole.Primary),
            (elevation.value / TONE_FULL_DP).coerceIn(0f, MAX_TONE),
        )
        return raised.background(tint, shape)
    }

    override fun button(variant: ButtonVariant, theme: DesignTheme): ButtonStyle {
        val outline = theme.color(ColorRole.Outline)
        val base = ButtonStyle(
            container = Color.Transparent,
            pressedContainer = Color.Transparent,
            content = theme.color(ColorRole.Primary),
            // The state layer, not opacity, is Material's press feedback, so the label
            // keeps its full opacity.
            pressedContentAlpha = 1f,
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
            pressedBorderColor = Color.Transparent,
            topHighlight = null,
            // Material 3 buttons are pills.
            shape = theme.shape(ShapeRole.Full),
            horizontalPadding = theme.space(SpaceRole.Lg),
            verticalPadding = theme.space(SpaceRole.Sm) + 2.dp,
            minHeight = 40.dp,
            typeRole = TypeRole.Label,
            restElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledAlpha = DISABLED_ALPHA,
        )
        return when (variant) {
            ButtonVariant.Filled -> base.copy(
                container = theme.color(ColorRole.Primary),
                pressedContainer = stateLayer(theme.color(ColorRole.Primary), theme.color(ColorRole.OnPrimary)),
                content = theme.color(ColorRole.OnPrimary),
                // A pressed filled button rises: Material's feedback is tonal and spatial.
                pressedElevation = 2.dp,
            )

            ButtonVariant.Tonal -> base.copy(
                container = theme.color(ColorRole.SurfaceVariant),
                pressedContainer = stateLayer(
                    theme.color(ColorRole.SurfaceVariant),
                    theme.color(ColorRole.OnSurfaceVariant),
                ),
                content = theme.color(ColorRole.OnSurfaceVariant),
                pressedElevation = 1.dp,
            )

            ButtonVariant.Operator -> base.copy(
                container = theme.color(ColorRole.SurfaceVariant),
                pressedContainer = stateLayer(
                    theme.color(ColorRole.SurfaceVariant),
                    theme.color(ColorRole.Primary),
                ),
                content = theme.color(ColorRole.Primary),
                pressedElevation = 1.dp,
            )

            ButtonVariant.Outlined -> base.copy(
                pressedContainer = stateLayer(Color.Transparent, theme.color(ColorRole.Primary)),
                borderWidth = 1.dp,
                borderColor = outline,
                pressedBorderColor = outline,
            )

            ButtonVariant.Text -> base.copy(
                pressedContainer = stateLayer(Color.Transparent, theme.color(ColorRole.Primary)),
            )

            // The two neutral tiers carry no accent anywhere, pressed or not: the state
            // layer is the tier's own ink rather than the primary colour.
            ButtonVariant.Neutral -> base.copy(
                container = theme.color(ColorRole.SurfaceVariant),
                pressedContainer = stateLayer(
                    theme.color(ColorRole.SurfaceVariant),
                    theme.color(ColorRole.OnSurfaceVariant),
                ),
                content = theme.color(ColorRole.OnSurfaceVariant),
                pressedElevation = 1.dp,
            )

            // One state layer of the body ink over the digit tier. Material has no second
            // neutral container token that differs from SurfaceVariant in both schemes
            // (OutlineVariant equals it in the dark one), so the step is drawn the way
            // Material draws any step above a container.
            ButtonVariant.NeutralSecondary -> base.copy(
                container = stateLayer(
                    theme.color(ColorRole.SurfaceVariant),
                    theme.color(ColorRole.OnSurface),
                ),
                pressedContainer = stateLayer(
                    stateLayer(theme.color(ColorRole.SurfaceVariant), theme.color(ColorRole.OnSurface)),
                    theme.color(ColorRole.OnSurface),
                ),
                content = theme.color(ColorRole.OnSurface),
                pressedElevation = 1.dp,
            )
        }
    }

    /** Material's pressed state layer: the content colour at 12% over the container. */
    private fun stateLayer(container: Color, content: Color): Color =
        lerp(container, content.copy(alpha = 1f), STATE_LAYER_ALPHA)
            .copy(alpha = if (container.alpha == 0f) STATE_LAYER_ALPHA else container.alpha)

    /**
     * Material's containers: the card is a tonal surface with a large corner, the dialog
     * and the menu rise above the screen, and the tooltip inverts the surface so it reads
     * as an overlay rather than part of the page.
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
                container = theme.color(ColorRole.SurfaceVariant),
                content = theme.color(ColorRole.OnSurfaceVariant),
                shape = theme.shape(ShapeRole.Large),
                elevation = 1.dp,
            )

            // A `Surface` is a panel: a layer raised off the page, holding the page's own
            // reading ink. That is `SurfaceContainer`, not `Surface`. `Surface` is the base
            // reading colour, and Material 3 gives it the same value as `Background` on
            // purpose, so a panel painted with it was drawn full size, in the right colour,
            // and could not be seen against the page it sat on.
            ContainerRole.Surface -> base.copy(container = theme.color(ColorRole.SurfaceContainer))

            ContainerRole.TopAppBar -> base.copy(
                shape = theme.shape(ShapeRole.None),
                verticalPadding = theme.space(SpaceRole.Sm),
                typeRole = TypeRole.Title,
            )

            ContainerRole.Dialog -> base.copy(
                shape = theme.shape(ShapeRole.Large),
                elevation = 6.dp,
                horizontalPadding = theme.space(SpaceRole.Lg),
                verticalPadding = theme.space(SpaceRole.Lg),
                scrim = Color.Black.copy(alpha = SCRIM_ALPHA),
            )

            ContainerRole.Menu -> base.copy(
                shape = theme.shape(ShapeRole.Small),
                elevation = 3.dp,
                horizontalPadding = 0.dp,
                verticalPadding = theme.space(SpaceRole.Xs),
            )

            // The inverse surface: light text on a dark chip, and the reverse in dark mode.
            ContainerRole.Tooltip -> base.copy(
                container = theme.color(ColorRole.OnSurface),
                content = theme.color(ColorRole.Surface),
                shape = theme.shape(ShapeRole.ExtraSmall),
                horizontalPadding = theme.space(SpaceRole.Sm),
                verticalPadding = theme.space(SpaceRole.Xs),
                typeRole = TypeRole.Caption,
            )
        }
    }

    /**
     * A Material tab row: the selected tab is underlined across its full width.
     *
     * The rule under it is a thick rounded bar rather than a hairline. That is the
     * expressive indicator, and it is what the reference screens draw under a selected
     * destination: a stub of capsule, not a line.
     */
    override fun tabs(theme: DesignTheme): TabsStyle = TabsStyle(
        container = theme.color(ColorRole.Surface),
        shape = theme.shape(ShapeRole.None),
        selectedContent = theme.color(ColorRole.Primary),
        unselectedContent = theme.color(ColorRole.OnSurfaceVariant),
        selectedContainer = Color.Transparent,
        selectedShape = theme.shape(ShapeRole.None),
        indicator = theme.color(ColorRole.Primary),
        indicatorHeight = 4.dp,
        indicatorShape = theme.shape(ShapeRole.Full),
        indicatorFillsTab = true,
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        typeRole = TypeRole.Label,
    )

    /**
     * Material draws its own controls: `androidx.compose.material3` is already here, and a
     * hand-written copy of a filled box with a tick would only be a worse one.
     */
    override val controlWidgets: ControlWidgets get() = Material3ControlWidgets

    /**
     * Material's controls: a filled box with a tick, a ring with a dot, and a wide track
     * whose thumb travels across it. The unchecked states are outlined rather than
     * filled, which is what makes a checked one read as a deliberate choice.
     *
     * The colours here are what [Material3ControlWidgets] hands the library, and the
     * divider is drawn from them directly. The dimensions are the library's own.
     */
    override fun controls(theme: DesignTheme): ControlsStyle {
        val outline = theme.color(ColorRole.Outline)
        val primary = theme.color(ColorRole.Primary)
        return ControlsStyle(
            checkbox = ToggleStyle(
                size = 18.dp,
                container = Color.Transparent,
                containerChecked = primary,
                mark = theme.color(ColorRole.OnPrimary),
                markUnchecked = Color.Transparent,
                border = outline,
                borderWidth = 2.dp,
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
                borderWidth = 2.dp,
                shape = theme.shape(ShapeRole.Full),
                thumbSize = 10.dp,
                trackWidth = 0.dp,
                trackHeight = 0.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            // Material's switch is the widest of the three: a 52 by 32 track carrying a
            // thumb that nearly fills its height.
            switch = ToggleStyle(
                size = 32.dp,
                container = theme.color(ColorRole.SurfaceVariant),
                containerChecked = primary,
                mark = theme.color(ColorRole.OnPrimary),
                markUnchecked = outline,
                border = outline,
                borderWidth = 2.dp,
                shape = theme.shape(ShapeRole.Full),
                thumbSize = 24.dp,
                trackWidth = 52.dp,
                trackHeight = 32.dp,
                disabledAlpha = DISABLED_ALPHA,
            ),
            slider = SliderStyle(
                trackHeight = 4.dp,
                track = theme.color(ColorRole.SurfaceVariant),
                activeTrack = primary,
                thumbSize = 20.dp,
                thumb = primary,
                thumbBorder = Color.Transparent,
                thumbBorderWidth = 0.dp,
                // Material marks the stops of a stepped slider on the track itself.
                tick = theme.color(ColorRole.OnPrimary),
            ),
            progress = ProgressStyle(
                thickness = 4.dp,
                track = theme.color(ColorRole.SurfaceVariant),
                indicator = primary,
                diameter = 40.dp,
                rounded = true,
                periodMillis = 1_200,
            ),
            divider = DividerStyle(
                thickness = 1.dp,
                color = theme.color(ColorRole.OutlineVariant),
                inset = 0.dp,
            ),
        )
    }

    /**
     * A filled field with a rule under it, and nothing down the sides.
     *
     * The rule is the whole of Material's frame: it darkens and doubles in width when the
     * caret goes in, and the box it sits under never gets a line at all. Tall, because a
     * filled Material field leaves room above the text for a label whether or not one is
     * there.
     */
    override fun field(theme: DesignTheme): FieldStyle = FieldStyle(
        container = theme.color(ColorRole.SurfaceVariant),
        containerFocused = theme.color(ColorRole.SurfaceVariant),
        border = Color.Transparent,
        borderFocused = Color.Transparent,
        borderWidth = 0.dp,
        borderWidthFocused = 0.dp,
        underline = FieldUnderline(
            color = theme.color(ColorRole.OnSurfaceVariant),
            focusedColor = theme.color(ColorRole.Primary),
            width = 1.dp,
            focusedWidth = 2.dp,
        ),
        shape = theme.shape(ShapeRole.ExtraSmall),
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        cursor = theme.color(ColorRole.Primary),
        minHeight = 56.dp,
    )

    /**
     * Material Symbols metrics: a 24 dp grid, a 2 dp stem and flat ends.
     *
     * Every role is drawn to the same weight, which is what makes a row of them line up.
     */
    override fun icon(role: IconRole, theme: DesignTheme): IconStyle = IconStyle(
        size = 24.dp,
        strokeWidth = 2.dp,
        cap = StrokeCap.Butt,
        join = StrokeJoin.Miter,
    )

    /** A calendar grid for the date, a dial for the time, a menu under the field. */
    override val pickers: PickerRules = PickerRules(
        date = DatePresentation.CalendarGrid,
        time = TimePresentation.Dial,
        choice = ChoicePresentation.ExposedMenu,
    )

    /**
     * Material 3 does not blur. It raises the surface and lays a tone of the primary
     * colour over it, and thickness is how much of that tone there is. Drawing Apple's
     * blur here would be the mistake the shared vocabulary exists to prevent: the
     * declaration is the same, the answer is this system's own.
     */
    override fun material(role: MaterialRole, theme: DesignTheme): SurfaceMaterial {
        val tone = when (role) {
            MaterialRole.Thin -> 0.05f
            MaterialRole.Regular -> 0.08f
            MaterialRole.Thick -> 0.11f
            MaterialRole.Chrome -> 0.14f
        }
        val tint = theme.color(ColorRole.Primary).copy(alpha = tone)
        return SurfaceMaterial.Opaque(tint.compositeOver(theme.color(ColorRole.Surface)))
    }

    override val motion: Motion = Motion(
        pressMillis = 100,
        releaseMillis = 200,
        easing = FastOutSlowInEasing,
        tooltipDelayMillis = 500,
        // Material 3's own durations: short4, medium2, long2, and the emphasized
        // transition that the system asks for whenever a change is worth noticing.
        quickMillis = 150,
        standardMillis = 300,
        slowMillis = 450,
        emphasizedMillis = 500,
    )


    /**
     * Material's navigation set: a bar of destinations at the bottom of a phone-shaped
     * window, a rail beside a tablet-shaped one, a drawer standing open on a desktop.
     *
     * The mark is the pill Material 3 puts behind the selected icon, which is the single
     * thing that reads most as Material in a row of destinations.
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
            selectedContent = theme.color(ColorRole.OnSurface),
            indicator = theme.color(ColorRole.SurfaceVariant),
            indicatorShape = theme.shape(ShapeRole.Full),
            indicatorKind = NavigationIndicator.Pill,
            // Material's bars sit flush against the content and are separated by tone.
            separator = null,
            // A destination's count is the quiet ink beside its label, and the selected
            // row's mark is the same tonal fill that ink is paired with.
            countContent = theme.color(ColorRole.OnSurfaceVariant),
            selectedCountContent = theme.color(ColorRole.OnSurfaceVariant),
            barHeight = 80.dp,
            railWidth = 80.dp,
            drawerWidth = 280.dp,
            itemSpacing = theme.space(SpaceRole.Xs),
            itemPadding = theme.space(SpaceRole.Sm),
            labelInRail = true,
            typeRole = TypeRole.Label,
        )

    /**
     * Material has no desktop caption of its own, so this is Material's vocabulary applied
     * to one: a capsule hover behind each glyph, in the tonal grey a Material icon button
     * uses, and the error colour under close. The title sits at the start, where a
     * Material top app bar puts it.
     *
     * No platform's window buttons are Material's, so a desktop window under Material
     * draws its operating system's buttons in Material's colours (see [platformCaption]),
     * and only the title alignment is read from here there.
     */
    override fun caption(theme: DesignTheme, titleBar: TitleBar): CaptionStyle = CaptionStyle(
        side = CaptionSide.End,
        buttonWidth = 40.dp,
        buttonHeight = 40.dp,
        shape = theme.shape(ShapeRole.Full),
        minimiseContainer = Color.Transparent,
        maximiseContainer = Color.Transparent,
        closeContainer = Color.Transparent,
        hover = theme.color(ColorRole.SurfaceVariant),
        closeHover = theme.color(ColorRole.Error),
        glyph = theme.color(ColorRole.OnSurfaceVariant),
        closeHoverGlyph = theme.color(ColorRole.OnError),
        glyphStroke = 1.5.dp,
        glyphAtRest = true,
        spacing = theme.space(SpaceRole.Xs),
        edgePadding = theme.space(SpaceRole.Sm),
        titleAlignment = CaptionTitleAlignment.Start,
        // The window's outline belongs to the compositor here and the buttons are drawn at
        // the end this platform puts them, so there is no corner to come in from. What the
        // mode chooses is how tall the caption is.
        height = if (titleBar == TitleBar.Normal) TALL_CAPTION else PLAIN_CAPTION,
    )

    /** A bottom sheet with a drag handle, or a side sheet once there is room for one. */
    override fun sheet(widthClass: WidthClass, theme: DesignTheme): SheetStyle = SheetStyle(
        edge = if (widthClass == WidthClass.Compact) SheetEdge.Bottom else SheetEdge.End,
        container = theme.color(ColorRole.SurfaceContainer),
        content = theme.color(ColorRole.OnSurface),
        shape = theme.shape(ShapeRole.Large),
        elevation = 1.dp,
        scrim = Color.Black.copy(alpha = SCRIM_ALPHA),
        // Material's drag handle colour: OutlineVariant is too close to the sheet's surface to
        // see in a light theme, under 1.5:1.
        handle = theme.color(ColorRole.OnSurfaceVariant).copy(alpha = SHEET_HANDLE_ALPHA),
        widthFraction = 0.4f,
        heightFraction = 0.5f,
        padding = theme.space(SpaceRole.Lg),
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        // Material's drag handle keeps 22 dp above and below its bar, more than the sheet's
        // padding, so the first line of the content does not sit level with the handle.
        handleGap = 22.dp,
    )

    /** A snackbar: the inverse surface, low and to the leading side, with four seconds. */
    /**
     * Material's `Badge` in a `BadgedBox`: a small error capsule over the top end corner of
     * an icon, and a six dp dot where there is nothing to count. A count is written out up
     * to 999 and becomes `999+` past it, which is the ceiling the large badge is specified
     * to hold before it would outgrow its icon.
     */
    override fun badge(theme: DesignTheme): BadgeStyle = BadgeStyle(
        placement = BadgePlacement.Overlap,
        maxCount = 999,
        height = 16.dp,
        dotSize = 6.dp,
        horizontalPadding = 4.dp,
        shape = theme.shape(ShapeRole.Full),
        labelSize = 11.sp,
        labelWeight = FontWeight.Medium,
        offsetX = (-6).dp,
        offsetY = 6.dp,
        ringWidth = 0.dp,
        ring = Color.Transparent,
        gap = theme.space(SpaceRole.Sm),
    )

    /**
     * The list-detail scaffold's panes. Material draws no line between them: the two panes
     * are separate tonal surfaces, and the divider is the pill drag handle
     * (`PaneExpansionDragHandle`) that sits in the gap. The list pane opens at 360, Material's
     * list width, and a key press moves it two steps of the eight dp grid at once.
     */
    override fun splitPane(widthClass: WidthClass, theme: DesignTheme): SplitPaneStyle =
        super.splitPane(widthClass, theme).copy(
            defaultWidth = 360.dp,
            minWidth = 240.dp,
            maxWidth = 412.dp,
            collapseDistance = 64.dp,
            keyStep = 16.dp,
            lineWidth = 0.dp,
            lineColor = Color.Transparent,
            handle = SplitHandle(
                thickness = 4.dp,
                length = 48.dp,
                color = theme.color(ColorRole.Outline),
                shape = theme.shape(ShapeRole.Full),
            ),
            grabWidth = 24.dp,
            sideBackground = theme.color(ColorRole.SurfaceContainer),
        )

    /**
     * Material has no code editor of its own, so this one is its surfaces put to the job:
     * the gutter a container tone below the text, the current line in the surface variant,
     * a squiggle for a problem, and a suggestion at the 38 percent Material gives content
     * that is there but not yet the reader's.
     */
    override fun codeEditor(theme: DesignTheme): CodeEditorStyle =
        defaultCodeEditorStyle(theme).copy(
            gutter = theme.color(ColorRole.SurfaceContainer),
            ghostTextAlpha = 0.38f,
        )

    override fun message(theme: DesignTheme): MessageStyle = MessageStyle(
        container = theme.color(ColorRole.OnSurface),
        content = theme.color(ColorRole.Surface),
        actionContent = theme.color(ColorRole.Primary),
        shape = theme.shape(ShapeRole.ExtraSmall),
        elevation = 6.dp,
        placement = MessagePlacement.BottomStart,
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        inset = theme.space(SpaceRole.Md),
        // The two durations Material documents for a snackbar.
        shortMillis = 4_000,
        longMillis = 10_000,
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        typeRole = TypeRole.Body,
    )

    private const val SCRIM_ALPHA = 0.32f
    private const val DISABLED_ALPHA = 0.38f
    private const val STATE_LAYER_ALPHA = 0.12f
    private const val TONE_FULL_DP = 24f
    private const val MAX_TONE = 0.14f

    /**
     * A filter chip: a shallow rounded rectangle with an outline, which loses the line and
     * takes the secondary container when chosen, and leads with a tick so the choice is not
     * carried by colour alone.
     */
    override fun chip(theme: DesignTheme): ChipStyle = ChipStyle(
        container = Color.Transparent,
        selectedContainer = theme.color(ColorRole.SecondaryContainer),
        content = theme.color(ColorRole.OnSurfaceVariant),
        selectedContent = theme.color(ColorRole.OnSecondaryContainer),
        borderWidth = 1.dp,
        borderColor = theme.color(ColorRole.Outline),
        selectedBorderColor = Color.Transparent,
        shape = theme.shape(ShapeRole.Small),
        height = 32.dp,
        horizontalPadding = theme.space(SpaceRole.Md),
        iconGap = 8.dp,
        typeRole = TypeRole.Label,
        leadingCheck = true,
        pressedAlpha = 0.88f,
        disabledAlpha = DISABLED_ALPHA,
    )

    /**
     * The floating action button: a raised rounded square in the primary container, over
     * the bottom trailing corner of the page at every width. Floating is Material's answer
     * and it gives the same one on a desktop.
     */
    override fun floatingAction(widthClass: WidthClass, theme: DesignTheme): FloatingActionStyle =
        FloatingActionStyle(
            placement = FloatingActionPlacement.OverPageBottomEnd,
            form = FloatingActionForm.Disc,
            container = theme.color(ColorRole.PrimaryContainer),
            content = theme.color(ColorRole.OnPrimaryContainer),
            shape = theme.shape(ShapeRole.Large),
            size = 56.dp,
            horizontalPadding = theme.space(SpaceRole.Md),
            elevation = 6.dp,
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
            typeRole = TypeRole.Label,
            inset = theme.space(SpaceRole.Lg),
            pressedAlpha = 0.9f,
        )
}
