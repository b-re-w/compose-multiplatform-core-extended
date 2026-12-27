package org.thisisthepy.compose.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The kinds of surface the toolkit draws floating over other content. */
enum class OverlayKind {
    /** Opens against an anchor: a menu, a list of choices, a popover, a picker's popup. */
    Anchored,

    /** Stands in the middle of the window over a scrim. */
    Dialog,

    /** Attached to an edge of the window. */
    Sheet,

    /** A hint beside what it describes. */
    Tooltip,
}

/**
 * How an overlay comes in and goes out. The lengths and curves are the design system's
 * motion roles, so the same kind runs for a different time under each system.
 *
 * It fades in from nothing while growing from [enterScale] to its own size, and fades out
 * while shrinking to [exitScale]. One that [slides] keeps its opacity and its size and
 * moves in from outside the edge it is attached to by its own length.
 */
data class OverlayMotion(
    val enterRole: MotionRole,
    val exitRole: MotionRole,
    val enterScale: Float = 1f,
    val exitScale: Float = 1f,
    val slides: Boolean = false,
)

/** How a design system draws a press on a surface that carries no press modifier. */
sealed interface PressLook {
    /** The surface shrinks a little and a tint of its content colour covers it. */
    data object ScaleAndTint : PressLook

    /**
     * A circle of the content colour at [alpha] spreads from where the surface was pressed
     * until it covers the surface, cut to the surface's shape. The surface keeps its size.
     */
    data class Ripple(val alpha: Float) : PressLook
}

/**
 * The hand-written half of a design system: elevation rendering, `ButtonVariant` styling
 * and motion.
 *
 * A new design system is one [DesignSystem] with its tokens plus one implementation of this
 * interface, and nothing else. No widget changes.
 */
interface ComponentRules {
    /**
     * A colour this system answers differently in a window of this class, or null to take
     * the system's own token.
     *
     * Null for almost everything, because a design system has one palette. Apple is the
     * exception and only in one place: its page is a different colour on a phone and in a
     * desktop window, and both values are part of the same design language. The table can
     * carry one value per role, so the choice between two of Apple's own has to be made
     * here.
     *
     * This is not a way for a system to redecorate at will. A role answered here is one
     * the platform vendor specifies twice; anything else belongs in the table, where the
     * application's own colour resolution can see it.
     *
     * [widthClass] is asked only for a role that is answered by class. Asking it is what
     * makes the caller follow the window's class, and every node asks for colours.
     */
    fun color(role: ColorRole, dark: Boolean, widthClass: () -> WidthClass): Color? = null

    /**
     * How a raised surface is drawn. A caller gives a dp value and nothing else, because the
     * systems disagree about what raising something looks like.
     *
     * Some systems also paint a raised surface in a lifted tone. That paint is opaque, so a
     * surface that already has the application's own background passes [tinted] as false
     * and is given the depth without the tone.
     */
    fun elevation(
        modifier: Modifier,
        elevation: Dp,
        shape: Shape,
        theme: DesignTheme,
        tinted: Boolean = true,
    ): Modifier

    /**
     * What that button becomes when it is a line in a menu rather than a control on a page.
     *
     * The default is that it becomes nothing: the system draws its menu out of its own
     * buttons. Override it where a menu row is its own thing, which on the Apple systems it
     * is: a row there runs the width of the menu, is cut shallow rather than into a capsule,
     * and is read as a list rather than as a stack of controls.
     */
    fun menuEntry(base: ButtonStyle, theme: DesignTheme): ButtonStyle = base

    /** How a `ButtonVariant` looks, resting and pressed. */
    fun button(
        variant: ButtonVariant,
        theme: DesignTheme,
    ): ButtonStyle

    /**
     * The silhouette of a key in a dense grid of them, a calculator's pad above all.
     *
     * A key is a different component from a button on a page, and the systems disagree
     * about it in ways a shape role cannot say: Apple draws a circle, Windows 11 a
     * rectangle at its small control corner, Deepin a rounder one. The application sends neither a
     * radius nor a role for it, so this is the only place the answer can come from.
     *
     * Deliberately without a default. A system that inherited someone else's key would draw
     * another platform's calculator, so every system has to say what its own is. The
     * variant still chooses the fill; only the outline is answered here.
     */
    fun actionKeyShape(theme: DesignTheme): Shape

    /**
     * How a container or overlay looks. The widget says which kind of container it is and
     * nothing else: the background, the corner, the resting height, the scrim behind a
     * modal and the hairline under a bar are all decided here.
     */
    fun container(role: ContainerRole, theme: DesignTheme): ContainerStyle

    /**
     * How a pressed surface shows that it is pressed, when the application said nothing about it.
     * The default is the surface growing smaller under a tint of its content colour. A
     * system that answers differently overrides this, and no widget code changes.
     */
    fun press(theme: DesignTheme): PressLook = PressLook.ScaleAndTint

    /**
     * How an overlay of this kind comes in and goes out. A system that moves its overlays
     * differently overrides this, and no widget code changes.
     */
    fun overlayMotion(kind: OverlayKind, theme: DesignTheme): OverlayMotion = when (kind) {
        OverlayKind.Anchored -> OverlayMotion(MotionRole.Quick, MotionRole.Quick, enterScale = 0.92f, exitScale = 0.96f)
        OverlayKind.Dialog -> OverlayMotion(MotionRole.Standard, MotionRole.Quick, enterScale = 0.92f, exitScale = 0.92f)
        OverlayKind.Sheet -> OverlayMotion(MotionRole.Emphasized, MotionRole.Standard, slides = true)
        OverlayKind.Tooltip -> OverlayMotion(MotionRole.Quick, MotionRole.Quick)
    }

    /** How a tab strip and its selection indicator look. */
    fun tabs(theme: DesignTheme): TabsStyle

    /**
     * How the selection controls and the two indicators are drawn.
     *
     * One call for the six of them because they are one family: something that holds a
     * state, something that shows it, and a reaction to being touched. A widget sends
     * whether it is on, where it sits between two ends, or which way it runs. The size of
     * the box, the shape of the tick, the dimensions of a track and a thumb, the speed of
     * an indeterminate sweep and the weight of a rule are all decided here, which is why
     * the same declaration comes out as a Material checkbox and as a Cupertino one.
     */
    fun controls(theme: DesignTheme): ControlsStyle

    /**
     * Who draws those six.
     *
     * The default draws them from [controls], so a new design system implements `controls()`
     * and nothing else. Material 3 overrides this because `androidx.compose.material3`
     * already draws Material's controls, and a copy of them would only drift from the
     * specification it claims to follow.
     */
    val controlWidgets: ControlWidgets get() = DrawnControlWidgets

    /**
     * The metrics this system's icon set is drawn to.
     *
     * The application registers a meaning, never a picture or a system icon name, so the artwork
     * is chosen here. That is what makes one declaration come out as the shape Cupertino
     * draws and as the shape Material 3 draws, without the application knowing either.
     */
    fun icon(role: IconRole, theme: DesignTheme): IconStyle

    /**
     * How this system asks for a date, a time and a choice.
     *
     * The three systems do not merely style their pickers differently, they are operated
     * differently: a calendar grid, a wheel, a flyout. The widget carries a value, a range
     * and a change event, so the way of picking is decided here and nowhere else.
     */
    val pickers: PickerRules

    /**
     * The frame around a text field.
     *
     * A field with nothing around it is the same field in all six systems, and it was:
     * no fill, no line, no inner room, no focus mark. Which of those a system draws, and
     * what changes when the caret goes in, is decided here.
     */
    fun field(theme: DesignTheme): FieldStyle

    /** State transition timing. Motion is a design system rule, not an application parameter. */
    val motion: Motion

    /**
     * What a surface of this role is made of here.
     *
     * Four roles and no blur radius, because the systems disagree about what a material
     * even is: Apple's blur what is behind them, Material 3 lifts the surface and lays a
     * tone over it, and the GNOME and KDE systems draw an opaque panel. A radius from the
     * screen would be a blur instruction handed to systems that never blur.
     *
     * The default is the opaque reading, and it is the reading four of the seven want. It
     * is built from this system's own surface and outline tokens, so a screen asking for
     * the same material still comes out in this system's colours rather than in someone
     * else's.
     */
    fun material(role: MaterialRole, theme: DesignTheme): SurfaceMaterial =
        SurfaceMaterial.Opaque(opaqueMaterial(role, theme))

    // The three answers below have defaults, and that is the point of them. A design
    // system implements what it has an opinion about; what it says nothing about is
    // derived from its own token table, so it still comes out in its own colours rather
    // than in someone else's. A seventh design system is one more implementation of this
    // interface, and it does not stop compiling when the vocabulary grows again.

    /**
     * How a set of destinations is presented at this width, and what it is drawn with.
     *
     * The width decides between a bar across the bottom, a rail down the side and a
     * drawer standing open, because that is the correspondence every one of these design
     * systems already makes. The application declared one navigation and said nothing about
     * which of the three it wanted.
     */
    fun navigation(widthClass: WidthClass, theme: DesignTheme): NavigationStyle =
        NavigationStyle(
            presentation = when (widthClass) {
                WidthClass.Compact -> NavigationPresentation.Bar
                WidthClass.Medium -> NavigationPresentation.Rail
                WidthClass.Expanded -> NavigationPresentation.Drawer
            },
            container = theme.color(ColorRole.SurfaceContainer),
            content = theme.color(ColorRole.OnSurfaceVariant),
            selectedContent = theme.color(ColorRole.Primary),
            indicator = Color.Transparent,
            indicatorShape = theme.shape(ShapeRole.Full),
            indicatorKind = NavigationIndicator.None,
            separator = theme.color(ColorRole.OutlineVariant),
            countContent = theme.color(ColorRole.OnSurfaceVariant),
            selectedCountContent = theme.color(ColorRole.OnSurfaceVariant),
            barHeight = 64.dp,
            railWidth = 80.dp,
            drawerWidth = 240.dp,
            itemSpacing = theme.space(SpaceRole.Xs),
            itemPadding = theme.space(SpaceRole.Sm),
            labelInRail = true,
            typeRole = TypeRole.Label,
        )

    /**
     * Which edge a sheet enters from at this width, and what it is drawn with.
     *
     * Up from the bottom where the window is narrow, in from the side where it is wide:
     * the same convention in all of these systems, and the same reason as the navigation
     * presentation. The application has no property that could ask for one of them.
     */
    fun sheet(widthClass: WidthClass, theme: DesignTheme): SheetStyle = SheetStyle(
        edge = if (widthClass == WidthClass.Compact) SheetEdge.Bottom else SheetEdge.End,
        container = theme.color(ColorRole.SurfaceContainer),
        content = theme.color(ColorRole.OnSurface),
        shape = theme.shape(ShapeRole.Large),
        elevation = 6.dp,
        scrim = Color.Black.copy(alpha = 0.32f),
        // Material's drag handle colour: OutlineVariant is too close to the sheet's surface to
        // see in a light theme, under 1.5:1.
        handle = theme.color(ColorRole.OnSurfaceVariant).copy(alpha = SHEET_HANDLE_ALPHA),
        widthFraction = 0.4f,
        heightFraction = 0.5f,
        padding = theme.space(SpaceRole.Lg),
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
    )

    /**
     * How this system draws the window's own caption: the three buttons, and where the
     * title sits.
     *
     * Only the platforms where the application draws the caption itself use this. macOS
     * keeps its own buttons, and imitating them would be the most visible way to fail at
     * looking native. Everywhere else the window is undecorated, so these three are the
     * only way to minimise, maximise or close it: they are not decoration.
     *
     * A window is not asked this of the application's design system. It asks the design
     * system of the operating system it is on, with the application's palette for the
     * colours (see [platformCaption]): Fluent's answer is what every window on Windows
     * draws, and the desktop's system answers on Linux. A system's own answer is what it
     * draws on the platform it belongs to.
     *
     * The application has no say here, deliberately. The position and the shape of a window
     * button belong to the platform, and its colours to the design system.
     *
     * The default is a plain set at the trailing edge with a tinted hover, which is what
     * most of these systems do. A system overrides what it actually differs about.
     */
    fun caption(theme: DesignTheme, titleBar: TitleBar = TitleBar.Normal): CaptionStyle = CaptionStyle(
        side = CaptionSide.End,
        buttonWidth = 32.dp,
        buttonHeight = 32.dp,
        shape = theme.shape(ShapeRole.Small),
        minimiseContainer = Color.Transparent,
        maximiseContainer = Color.Transparent,
        closeContainer = Color.Transparent,
        hover = theme.color(ColorRole.SurfaceVariant),
        closeHover = theme.color(ColorRole.Error),
        glyph = theme.color(ColorRole.OnSurfaceVariant),
        closeHoverGlyph = theme.color(ColorRole.OnError),
        glyphStroke = 1.dp,
        glyphAtRest = true,
        spacing = theme.space(SpaceRole.Xs),
        edgePadding = theme.space(SpaceRole.Sm),
        titleAlignment = CaptionTitleAlignment.Start,
    )

    /**
     * How a transient message is drawn, and how long each of the two durations lasts.
     *
     * The milliseconds are here rather than asked of the caller because they are a rule of the
     * design language: Material's four and ten seconds are not Apple's, and an application that
     * sent a number would be overruling whichever system it ended up under.
     */
    fun message(theme: DesignTheme): MessageStyle = MessageStyle(
        container = theme.color(ColorRole.OnSurface),
        content = theme.color(ColorRole.Surface),
        actionContent = theme.color(ColorRole.Primary),
        shape = theme.shape(ShapeRole.Small),
        elevation = 3.dp,
        placement = MessagePlacement.BottomCenter,
        horizontalPadding = theme.space(SpaceRole.Md),
        verticalPadding = theme.space(SpaceRole.Sm),
        inset = theme.space(SpaceRole.Md),
        shortMillis = 4_000,
        longMillis = 10_000,
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        typeRole = TypeRole.Body,
    )

    /**
     * How a chip looks, chosen and not.
     *
     * The chip sends a label, perhaps a glyph, and whether it is chosen, and nothing else.
     * The corner, the height, whether choosing it fills it or ticks it, and whether it has a
     * line around it are all answered here, which is why one declaration comes out as a
     * Material filter chip, an Apple filter pill and a Fluent tag button.
     *
     * The default is an outlined capsule that fills with the accent when chosen, made of
     * this system's own tokens.
     */
    fun chip(theme: DesignTheme): ChipStyle = ChipStyle(
        container = Color.Transparent,
        selectedContainer = theme.color(ColorRole.Primary),
        content = theme.color(ColorRole.OnSurface),
        selectedContent = theme.color(ColorRole.OnPrimary),
        borderWidth = 1.dp,
        borderColor = theme.color(ColorRole.Outline),
        selectedBorderColor = Color.Transparent,
        shape = theme.shape(ShapeRole.Full),
        height = 32.dp,
        horizontalPadding = theme.space(SpaceRole.Md),
        iconGap = theme.space(SpaceRole.Xs),
        typeRole = TypeRole.Label,
        leadingCheck = false,
        pressedAlpha = 0.7f,
        disabledAlpha = 0.38f,
    )

    /**
     * How the one action a screen is about is drawn, and where the frame it is in puts it.
     *
     * **Floating is one system's answer, not the concept.** The application sends an icon, a label
     * and a click, so whether this is a disc over the corner of the page, a plus at the
     * end of the bar or an accent button at the head of a command bar is decided here and
     * nowhere else. The width is part of the question because a few systems answer it
     * differently on a phone, where the thumb is at the bottom, and on a desktop, where the
     * pointer is already at the top.
     *
     * The default floats a disc where the window is phone-shaped and sets a labelled button
     * at the trailing end of the top elsewhere, in this system's own colours.
     */
    fun floatingAction(widthClass: WidthClass, theme: DesignTheme): FloatingActionStyle {
        val floats = floatingActionFloats(widthClass)
        return FloatingActionStyle(
            placement = if (floats) {
                FloatingActionPlacement.OverPageBottomEnd
            } else {
                FloatingActionPlacement.BarEnd
            },
            form = if (floats) FloatingActionForm.Disc else FloatingActionForm.Labelled,
            container = theme.color(ColorRole.Primary),
            content = theme.color(ColorRole.OnPrimary),
            shape = theme.shape(ShapeRole.Full),
            size = if (floats) 56.dp else 36.dp,
            horizontalPadding = theme.space(SpaceRole.Md),
            elevation = if (floats) 6.dp else 0.dp,
            borderWidth = 0.dp,
            borderColor = Color.Transparent,
            typeRole = TypeRole.Label,
            inset = if (floats) theme.space(SpaceRole.Lg) else theme.space(SpaceRole.Sm),
            pressedAlpha = 0.8f,
        )
    }

    /**
     * How a badge is drawn: where it sits on what it is attached to, what shape it is, and
     * how a large count is written.
     *
     * The application sends a count, a word or neither, and a colour role. Whether the mark
     * overlaps the corner of an icon or waits at the end of a row, and whether 120 is
     * written out or cut to `99+`, are this system's answers, and the same declaration
     * comes out differently under each of them.
     *
     * The default is the overlapping capsule most of these systems draw, writing every
     * count out, in this system's own colours.
     */
    fun badge(theme: DesignTheme): BadgeStyle = BadgeStyle(
        placement = BadgePlacement.Overlap,
        maxCount = null,
        height = 16.dp,
        dotSize = 6.dp,
        horizontalPadding = 4.dp,
        shape = theme.shape(ShapeRole.Full),
        labelSize = 11.sp,
        labelWeight = FontWeight.Medium,
        offsetX = (-4).dp,
        offsetY = 4.dp,
        ringWidth = 0.dp,
        ring = Color.Transparent,
        gap = theme.space(SpaceRole.Sm),
    )

    /**
     * What a scroll container's scrollbar looks like, from the design system's scroll
     * tokens: a 4 dp bar in the outline variant colour that shows while the content
     * scrolls and fades once it stops. A system that answers differently overrides this.
     */
    fun scroll(theme: DesignTheme): ScrollStyle = ScrollStyle(
        persistentScrollbar = false,
        scrollbarThickness = 4.dp,
        scrollbarColor = theme.color(ColorRole.OutlineVariant),
    )

    /**
     * How a split pane is shown at a size class, and what its divider looks like.
     *
     * The size class is the split pane's own width, not the window's, because a split pane
     * can sit in a narrow place inside a wide window. The default stacks when compact and
     * puts the panes side by side otherwise; the split pane itself lays the side pane over
     * the body instead when the side pane's minimum and the body's minimum do not both fit.
     * A system that answers differently overrides this, and no widget code changes.
     */
    fun splitPane(widthClass: WidthClass, theme: DesignTheme): SplitPaneStyle = SplitPaneStyle(
        presentation = when (widthClass) {
            WidthClass.Compact -> SplitPanePresentation.Stacked
            WidthClass.Medium -> SplitPanePresentation.SideBySide
            WidthClass.Expanded -> SplitPanePresentation.SideBySide
        },
        defaultWidth = 280.dp,
        minWidth = 200.dp,
        maxWidth = 400.dp,
        bodyMinWidth = 360.dp,
        collapseDistance = 48.dp,
        keyStep = 8.dp,
        lineWidth = 1.dp,
        lineColor = theme.color(ColorRole.OutlineVariant),
        handle = null,
        grabWidth = 8.dp,
        resizeCursor = true,
        sideBackground = Color.Transparent,
        scrim = Color.Black.copy(alpha = 0.32f),
        backButton = true,
        edgeSwipeBack = false,
        focusRing = theme.color(ColorRole.Primary),
    )

    /**
     * How a code editor is drawn: its gutter and line numbers, how the current line is shown,
     * how a diagnostic is marked and in which roles, how faint a suggestion is, and how far a
     * tab advances.
     *
     * The default is read from this system's own table, so a system that says nothing still
     * draws an editor in its own colours.
     */
    fun codeEditor(theme: DesignTheme): CodeEditorStyle = defaultCodeEditorStyle(theme)
}

fun opaqueMaterial(role: MaterialRole, theme: DesignTheme): Color {
    val surface = theme.color(ColorRole.Surface)
    val toward = theme.color(ColorRole.SurfaceVariant)
    val distance = when (role) {
        MaterialRole.Thin -> 0.18f
        MaterialRole.Regular -> 0.38f
        MaterialRole.Thick -> 0.62f
        MaterialRole.Chrome -> 0.85f
    }
    return Color(
        red = surface.red + (toward.red - surface.red) * distance,
        green = surface.green + (toward.green - surface.green) * distance,
        blue = surface.blue + (toward.blue - surface.blue) * distance,
        alpha = 1f,
    )
}

/** How strongly a Material sheet's drag handle shows: `OnSurfaceVariant` at this alpha. */
const val SHEET_HANDLE_ALPHA = 0.4f

/**
 * Where the one action a screen is about goes, for a design system that has no opinion of
 * its own.
 *
 * It floats over the page where there is room below for a thumb to reach it, and moves
 * to the top where the window is wide and the pointer is already up there. Compact is the
 * phone case and the only one that floats. A system that answers differently says so in
 * its own `floatingAction` rule, and the frame follows that answer rather than this one.
 */
fun floatingActionFloats(widthClass: WidthClass): Boolean =
    widthClass == WidthClass.Compact

/**
 * The two caption heights the systems other than Apple's choose between.
 *
 * Height is all they choose. A window's outline belongs to the compositor on those
 * platforms, and their caption buttons sit at the end the platform puts them.
 */
val TALL_CAPTION = 44.dp

val PLAIN_CAPTION = 32.dp
