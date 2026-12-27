package org.thisisthepy.compose.adaptive

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.thisisthepy.compose.designsystem.ButtonStyle
import org.thisisthepy.compose.designsystem.ButtonVariant
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.ContainerRole
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.DesignTheme
import org.thisisthepy.compose.designsystem.FloatingActionPlacement
import org.thisisthepy.compose.designsystem.MotionRole
import org.thisisthepy.compose.designsystem.OverlayKind
import org.thisisthepy.compose.designsystem.WidthClass
import org.thisisthepy.compose.liquidglass.relativeLuminance

/**
 * The places where one design system's answer has to stay its own, and where an answer that
 * is merely plausible turns out to be invisible on screen.
 *
 * A wrong colour here fails nothing else in the build: a white thumb on a white page is drawn
 * full size, in the right place, and cannot be seen.
 */
class DesignSystemRulesTest {

    /**
     * One action-key declaration takes the silhouette of the platform's calculator.
     *
     * The radius is measured against an eighty dp square: Apple's forty is a circle,
     * Windows keeps its four dp control corner, and Deepin's lozenge rounds farther at ten.
     * Every system is listed, so a new one cannot silently inherit another platform's key,
     * and a change to any answer has to be made here on purpose.
     */
    @Test
    fun fr30_every_design_system_answers_the_shape_of_an_action_key() {
        val size = 80.dp
        val expected = mapOf(
            DesignSystemId.Material3 to 40f,
            DesignSystemId.Cupertino to 40f,
            DesignSystemId.Fluent to 4f,
            DesignSystemId.Gnome to 6f,
            DesignSystemId.Breeze to 4f,
            DesignSystemId.Deepin to 10f,
            DesignSystemId.LiquidGlass to 40f,
        )
        assertEquals(DesignSystemId.entries.toSet(), expected.keys, "a design system has no expected action key")
        expected.forEach { (system, radius) ->
            val theme = theme(system, dark = false)
            val measured = cornerRadius(theme.rules.actionKeyShape(theme), size)
            assertTrue(
                abs(measured - radius) < 0.5f,
                "$system rounds an $size action key by $measured dp, expected $radius dp",
            )
        }
    }

    /**
     * The same key under Cupertino and Fluent 2: Apple's corner is half the short side,
     * which makes a circle of a square key and a capsule of a wide one, and Windows' is
     * smaller. A wide key is measured as well as a square one, because a corner that only
     * happened to equal forty on an eighty dp square would pass the square alone.
     */
    @Test
    fun fr30_a_cupertino_action_key_is_round_and_a_fluent_one_is_not() {
        val cupertino = theme(DesignSystemId.Cupertino, dark = false)
        val fluent = theme(DesignSystemId.Fluent, dark = false)
        for ((width, height) in listOf(80.dp to 80.dp, 120.dp to 60.dp, 64.dp to 96.dp)) {
            val half = minOf(width.value, height.value) / 2f
            val apple = cornerRadius(cupertino.rules.actionKeyShape(cupertino), width, height)
            val windows = cornerRadius(fluent.rules.actionKeyShape(fluent), width, height)
            assertTrue(
                abs(apple - half) < 0.5f,
                "Cupertino rounds a $width by $height action key by $apple dp, not by half its short side, $half dp",
            )
            assertTrue(
                windows < apple,
                "Fluent rounds a $width by $height action key by $windows dp, which is not less than Cupertino's $apple dp",
            )
        }
    }

    @Test
    fun fr30_a_deepin_action_key_is_rounder_than_a_fluent_one() {
        val fluent = theme(DesignSystemId.Fluent, dark = false)
        val deepin = theme(DesignSystemId.Deepin, dark = false)
        val size = 80.dp
        val windows = cornerRadius(fluent.rules.actionKeyShape(fluent), size)
        val uos = cornerRadius(deepin.rules.actionKeyShape(deepin), size)
        assertTrue(uos > windows, "Deepin rounds an action key by $uos dp, which is not more than Fluent's $windows dp")
    }

    /**
     * Material cuts its corners on the expressive ladder, not the baseline one.
     *
     * The reference screens are Material 3 Expressive, and the corner is the thing a
     * reader sees first: a card there is cut at twenty eight, and the same layout drawn
     * on the baseline ladder at sixteen reads as the previous version of Material. This
     * is the only system here that rounds a card that far, so the number is the
     * signature.
     */
    @Test
    fun fr14_7_material_cuts_a_card_on_the_expressive_ladder() {
        val theme = theme(DesignSystemId.Material3, dark = false)
        val card = theme.rules.container(ContainerRole.Card, theme)
        val radius = cornerRadius(card.shape, 200.dp)
        assertTrue(
            radius >= 24f,
            "a Material card is cut at $radius, which is the baseline ladder rather than " +
                "the expressive one the reference screens are drawn in",
        )
    }

    /**
     * A checkbox is drawn as a box, except in the two systems that draw a circle.
     *
     * A round checkbox is Apple's own answer in both of its languages. Everywhere else a corner
     * that grows past a third of the control stops reading as a box, and a reader is left with
     * two circles that differ only in what is drawn inside them.
     */
    @Test
    fun fr14_1_a_checkbox_is_a_box_except_where_the_system_draws_a_circle() {
        val round = setOf(DesignSystemId.Cupertino, DesignSystemId.LiquidGlass)
        DesignSystemId.entries.forEach { system ->
            val theme = theme(system, dark = false)
            val checkbox = theme.rules.controls(theme).checkbox
            val radius = cornerRadius(checkbox.shape, checkbox.size)
            if (system in round) {
                assertTrue(
                    radius >= checkbox.size.value / 2f - 0.5f,
                    "$system's checkbox is a circle: ${checkbox.size} rounded at $radius",
                )
            } else {
                assertTrue(
                    radius <= checkbox.size.value / 3f,
                    "$system rounds a ${checkbox.size} checkbox by $radius, which is round " +
                        "enough to be mistaken for its own radio button",
                )
            }
        }
    }

    /**
     * GNOME, KDE and Deepin all draw a light switch handle, whichever way the switch is
     * thrown and whichever scheme is in effect.
     *
     * None of the three recolours the handle when the switch turns on: what changes is the
     * track behind it. A handle taken from the ink colour of whatever is under it comes out
     * dark grey when the switch is off and near black on KDE's blue when it is on, which is
     * a control nobody on those desktops would recognise.
     */
    @Test
    fun fr14_1_the_linux_switches_keep_a_light_handle() {
        listOf(DesignSystemId.Gnome, DesignSystemId.Breeze, DesignSystemId.Deepin).forEach { system ->
            bothSchemes(system).forEach { theme ->
                val switch = theme.rules.controls(theme).switch
                listOf("on" to switch.mark, "off" to switch.markUnchecked).forEach { (state, handle) ->
                    assertTrue(
                        relativeLuminance(handle) >= LIGHT_HANDLE_LUMINANCE,
                        "$system draws a dark handle on a switch that is $state " +
                            "(dark scheme: ${theme.dark})",
                    )
                }
            }
        }
    }

    /**
     * A slider's thumb can be seen against the page it sits on, in every system and both
     * schemes.
     *
     * A thumb filled with the reading surface and given no ring is the failure this whole
     * set of tables exists to catch: it is drawn, at the right size, in the right place,
     * and there is nothing on screen. A system may earn the contrast with the fill or with
     * a ring around it, and which of the two is its own decision.
     */
    @Test
    fun fr14_1_a_slider_thumb_can_be_seen_against_the_page() {
        DesignSystemId.entries.forEach { system ->
            bothSchemes(system).forEach { theme ->
                val slider = theme.rules.controls(theme).slider
                val page = theme.color(ColorRole.Surface)
                val byFill = apart(slider.thumb, page)
                val byRing = if (slider.thumbBorderWidth.value > 0f) {
                    apart(slider.thumbBorder, page)
                } else {
                    0f
                }
                assertTrue(
                    max(byFill, byRing) >= VISIBLE_APART,
                    "$system (dark scheme: ${theme.dark}) draws a slider thumb $byFill from " +
                        "the page it sits on, with a ring $byRing from it",
                )
            }
        }
    }

    /**
     * A rule between two rows can be seen on the panel a list of rows sits on.
     *
     * A divider is the one thing on a screen that is nothing but contrast, so one taken
     * from a colour a hair away from the layer under it is not a faint rule, it is no rule
     * at all: three rows run together with no gap and nothing to see. The panel rather than
     * the page, because that is where a list is.
     */
    @Test
    fun fr15_2_4_a_rule_can_be_seen_on_the_panel_a_list_sits_on() {
        DesignSystemId.entries.forEach { system ->
            bothSchemes(system).forEach { theme ->
                val divider = theme.rules.controls(theme).divider
                val panel = theme.color(ColorRole.SurfaceContainer)
                assertTrue(
                    apart(divider.color, panel) >= VISIBLE_RULE,
                    "$system (dark scheme: ${theme.dark}) rules its rows in a colour " +
                        "${apart(divider.color, panel)} from the panel they sit on",
                )
            }
        }
    }

    /**
     * No two systems lay a set of destinations out alike.
     *
     * The colours are left out of this on purpose. Every system has its own palette, so
     * comparing whole styles would pass while all of them drew the identical strip in their
     * own tints, which is exactly what three of them were doing: they answered nothing at all
     * and took the shared default, so the rail was the same width and the selection was
     * marked the same way on GNOME, on KDE and on Deepin.
     */
    @Test
    fun fr21_no_two_systems_lay_a_set_of_destinations_out_alike() {
        val shapes = DesignSystemId.entries.associateWith { system ->
            val theme = theme(system, dark = false)
            // The rail, because it is the presentation where the three measurements and
            // the mark are all in play at once.
            val style = theme.rules.navigation(WidthClass.Medium, theme)
            listOf(
                style.indicatorKind,
                style.barHeight,
                style.railWidth,
                style.drawerWidth,
                style.labelInRail,
                style.typeRole,
                style.separator != null,
            )
        }
        assertDistinct(shapes, "a set of destinations")
    }

    @Test
    fun fr21_no_two_systems_draw_a_sheet_alike() {
        val shapes = DesignSystemId.entries.associateWith { system ->
            val theme = theme(system, dark = false)
            val style = theme.rules.sheet(WidthClass.Compact, theme)
            listOf(
                style.edge,
                style.elevation,
                style.handle != null,
                style.widthFraction,
                style.heightFraction,
                style.borderWidth,
            )
        }
        assertDistinct(shapes, "a sheet")
    }

    /**
     * No two systems say something transient the same way.
     *
     * Where it appears and how long it stays are the two parts of this that a reader
     * actually experiences, and they are the parts a system that answered nothing was
     * taking from somebody else.
     */
    @Test
    fun fr21_no_two_systems_say_something_transient_alike() {
        val shapes = DesignSystemId.entries.associateWith { system ->
            val theme = theme(system, dark = false)
            val style = theme.rules.message(theme)
            listOf(
                style.placement,
                style.elevation,
                style.shortMillis,
                style.longMillis,
                style.borderWidth,
            )
        }
        assertDistinct(shapes, "a transient message")
    }

    /**
     * Every system frames a text field, and no two frame it the same way.
     *
     * A field drawn with no fill, no line, no inner room and no focus mark is not a plain
     * field, it is an editing area with nothing around it, and it looked identical under
     * every system. The frame is one of the places these languages diverge most: a filled box
     * with a rule under it, a rounded fill, a box whose bottom line goes accent, a macOS
     * focus ring.
     */
    @Test
    fun fr14_7_every_system_frames_a_field_and_no_two_frame_it_alike() {
        val shapes = DesignSystemId.entries.associateWith { system ->
            val theme = theme(system, dark = false)
            val field = theme.rules.field(theme)
            assertTrue(
                field.container != Color.Transparent ||
                    field.borderWidth.value > 0f ||
                    field.underline != null,
                "$system draws a field with no frame at all",
            )
            assertTrue(
                field.container != field.containerFocused ||
                    field.border != field.borderFocused ||
                    field.borderWidth != field.borderWidthFocused ||
                    field.underline?.let { it.color != it.focusedColor || it.width != it.focusedWidth } == true,
                "$system does not change a field's frame when the caret goes into it",
            )
            listOf(
                field.borderWidth,
                field.borderWidthFocused,
                field.underline != null,
                field.shape,
                field.horizontalPadding,
                field.verticalPadding,
                field.minHeight,
            )
        }
        assertDistinct(shapes, "a text field")
    }

    @Test
    fun fr14_2_button_variants_differ_in_shape_weight_and_feedback_between_systems() {
        val material = theme(DesignSystemId.Material3)
        val hig = theme(DesignSystemId.Cupertino)
        val fluent = theme(DesignSystemId.Fluent)
        val variant = ButtonVariant.Filled
        val m = material.rules.button(variant, material)
        val h = hig.rules.button(variant, hig)
        val f = fluent.rules.button(variant, fluent)

        // Shape: Material is a pill, HIG and Fluent are rounded rectangles of their own radius.
        assertNotEquals(m.shape, h.shape)
        assertNotEquals(h.shape, f.shape)

        // Weight: the label rung differs, so the same text is not set the same way.
        assertNotEquals(
            material.textStyle(m.typeRole).fontWeight,
            hig.textStyle(h.typeRole).fontWeight,
        )

        // Feedback: Material layers a colour and rises, HIG dims, Fluent only shades.
        assertTrue(m.pressedElevation > m.restElevation, "Material press does not rise")
        assertEquals(0.dp, h.pressedElevation)
        assertTrue(h.pressedContentAlpha < 1f, "HIG press does not dim")
        assertEquals(1f, f.pressedContentAlpha)
        assertNotEquals(f.container, f.pressedContainer)
        assertTrue(f.topHighlight != null, "Fluent has no top edge highlight")
        assertTrue(m.topHighlight == null && h.topHighlight == null)

        // Motion is a design system rule too: transition duration and easing are part of
        // the table each system fills in, not something a caller sends.
        assertTrue(fluent.rules.motion.pressMillis < material.rules.motion.pressMillis)
    }

    @Test
    fun fr14_2_every_variant_is_distinct_within_a_system() {
        DesignSystemId.entries.forEach { system ->
            val theme = theme(system)
            // The calculator's keys are left out: a system may draw an operator as one of
            // its buttons, and its digit as its standard grey button (Material 3, GNOME and
            // Deepin do). The neutral tiers are checked by the test beside this one.
            val calculatorKeys = setOf(
                ButtonVariant.Operator,
                ButtonVariant.Neutral,
                ButtonVariant.NeutralSecondary,
            )
            val styles = ButtonVariant.entries
                .filterNot { it in calculatorKeys }
                .map { theme.rules.button(it, theme) }
            assertEquals(styles.size, styles.distinct().size, "$system draws two variants identically")
        }
    }

    @Test
    fun fr22_operator_keys_follow_the_calculator_language_of_each_system() {
        val cupertino = theme(DesignSystemId.Cupertino)
        val cupertinoOperator = cupertino.rules.button(ButtonVariant.Operator, cupertino)
        assertEquals(
            cupertino.rules.button(ButtonVariant.Filled, cupertino),
            cupertinoOperator,
        )

        val fluent = theme(DesignSystemId.Fluent)
        val fluentOperator = fluent.rules.button(ButtonVariant.Operator, fluent)
        assertEquals(fluent.rules.button(ButtonVariant.Tonal, fluent), fluentOperator)
        assertNotEquals(fluent.rules.button(ButtonVariant.Filled, fluent).container, fluentOperator.container)

        val deepin = theme(DesignSystemId.Deepin)
        val deepinOperator = deepin.rules.button(ButtonVariant.Operator, deepin)
        val deepinNumber = deepin.rules.button(ButtonVariant.Tonal, deepin)
        assertEquals(deepinNumber.container, deepinOperator.container)
        assertEquals(deepin.color(ColorRole.Primary), deepinOperator.content)
        assertNotEquals(deepinNumber.content, deepinOperator.content)
    }

    /**
     * The calculator's digit and function keys are grey in every system, and no part of
     * either tier is the accent: not the fill, the ink, the line, or any of them pressed.
     *
     * Checked two ways. No paint equals the theme's own primary, and a theme whose
     * primary is replaced by a loud brand orange draws both tiers exactly as before, which
     * also catches a primary mixed into a grey rather than used as it is. Beside each
     * other the two tiers are two different greys, except in Deepin, whose calculator
     * draws both kinds of key alike.
     */
    @Test
    fun fr22_2_neutral_button_tiers_carry_no_accent() {
        val tiers = listOf(ButtonVariant.Neutral, ButtonVariant.NeutralSecondary)
        DesignSystemId.entries.forEach { system ->
            listOf(false, true).forEach { dark ->
                val mode = if (dark) "dark" else "light"
                val own = theme(system, dark)
                val branded = theme(system, dark) { role -> BRAND.takeIf { role == ColorRole.Primary } }
                assertEquals(
                    BRAND,
                    branded.color(ColorRole.Primary),
                    "$system $mode did not take the replaced primary, so the comparison below proves nothing",
                )
                val accent = own.color(ColorRole.Primary).copy(alpha = 1f)
                val styles = tiers.map { variant ->
                    val where = "$system $mode $variant"
                    val plain = own.rules.button(variant, own)
                    for ((part, paint) in buttonPaints(plain)) {
                        if (paint.alpha == 0f) continue
                        assertNotEquals(accent, paint.copy(alpha = 1f), "$where draws its $part in the accent")
                    }
                    assertEquals(
                        buttonPaints(plain),
                        buttonPaints(branded.rules.button(variant, branded)),
                        "$where changed when only the primary colour did",
                    )
                    plain
                }
                if (system != DesignSystemId.Deepin) {
                    assertNotEquals(
                        styles[0].container,
                        styles[1].container,
                        "$system $mode draws its digit and function keys in the same grey",
                    )
                } else {
                    assertEquals(styles[0], styles[1], "Deepin $mode tells its calculator keys apart")
                }
            }
        }
    }

    /**
     * The action is not put in one place by every system.
     *
     * Floating over the corner of the page is Material's answer. Apple puts a plus at the
     * top right and Fluent an accent button at the head of the command bar, so the rules
     * between them have to name more than one place, at the phone width as much as at the
     * desktop one.
     */
    @Test
    fun fr15_2_10_the_floating_action_goes_to_more_than_one_place() {
        WidthClass.entries.forEach { widthClass ->
            val places = DesignSystemId.entries.map { system ->
                val theme = theme(system)
                theme.rules.floatingAction(widthClass, theme).placement
            }.toSet()
            assertTrue(places.size >= 2, "every system puts the action in $places at $widthClass")
        }
        val material = theme(DesignSystemId.Material3)
        assertEquals(
            FloatingActionPlacement.OverPageBottomEnd,
            material.rules.floatingAction(WidthClass.Expanded, material).placement,
        )
        val apple = theme(DesignSystemId.Cupertino)
        assertEquals(
            FloatingActionPlacement.BarEnd,
            apple.rules.floatingAction(WidthClass.Expanded, apple).placement,
        )
        val fluent = theme(DesignSystemId.Fluent)
        assertEquals(
            FloatingActionPlacement.BarStart,
            fluent.rules.floatingAction(WidthClass.Expanded, fluent).placement,
        )
    }

    @Test
    fun fr24_each_design_system_answers_standard_with_its_own_length() {
        val lengths = DesignSystemId.entries.map { theme(it).rules }.map { it.motion.millis(MotionRole.Standard) }
        assertEquals(lengths.size, lengths.toSet().size, "two systems gave the same length")
    }

    @Test
    fun fr24_importance_orders_the_lengths_within_a_system() {
        for (rules in DesignSystemId.entries.map { theme(it).rules }) {
            val motion = rules.motion
            assertTrue(motion.millis(MotionRole.Instant) == 0)
            assertTrue(motion.millis(MotionRole.Quick) < motion.millis(MotionRole.Standard))
            assertTrue(motion.millis(MotionRole.Standard) < motion.millis(MotionRole.Slow))
            assertTrue(motion.millis(MotionRole.Emphasized) > motion.millis(MotionRole.Quick))
        }
    }

    @Test
    fun fr98_a_dialog_grows_in_and_a_tooltip_only_fades() {
        for (system in DesignSystemId.entries) {
            val theme = theme(system)
            val dialog = theme.rules.overlayMotion(OverlayKind.Dialog, theme)
            assertTrue(dialog.enterScale < 1f, "$system opens a dialog at its full size")
            val tooltip = theme.rules.overlayMotion(OverlayKind.Tooltip, theme)
            assertEquals(1f, tooltip.enterScale, "$system scales a tooltip")
            assertFalse(tooltip.slides, "$system slides a tooltip")
            val menu = theme.rules.overlayMotion(OverlayKind.Anchored, theme)
            assertEquals(MotionRole.Quick, menu.enterRole, "$system opens a menu slowly")
            for (kind in OverlayKind.entries) {
                val motion = theme.rules.overlayMotion(kind, theme)
                assertTrue(theme.rules.motion.millis(motion.enterRole) > 0, "$system $kind does not run in")
                assertTrue(theme.rules.motion.millis(motion.exitRole) > 0, "$system $kind does not run out")
            }
        }
    }
}

/** Both schemes of one system, which is how a colour answer has to be checked. */
private fun bothSchemes(system: DesignSystemId): List<DesignTheme> =
    listOf(theme(system, dark = false), theme(system, dark = true))

private fun buttonPaints(style: ButtonStyle): List<Pair<String, Color>> = listOfNotNull(
    "container" to style.container,
    "pressed container" to style.pressedContainer,
    "ink" to style.content,
    "line" to style.borderColor,
    "pressed line" to style.pressedBorderColor,
    style.topHighlight?.let { "top highlight" to it },
)

/**
 * How far apart two colours are on their widest channel, in the 0 to 255 the values were
 * written as.
 *
 * A ratio would say two dark greys are alike when a reader can see the edge between them
 * perfectly well; the widest channel is closer to what the eye picks up on small shapes
 * like a thumb against a page.
 */
private fun apart(first: Color, second: Color): Float = max(
    max(abs(first.red - second.red), abs(first.green - second.green)),
    abs(first.blue - second.blue),
) * 255f

/** An application's own primary, loud enough that a trace of it in a grey is caught. */
private val BRAND = Color(0xFFE8590C)

private const val LIGHT_HANDLE_LUMINANCE = 0.55f
private const val VISIBLE_APART = 24f
private const val VISIBLE_RULE = 12f
