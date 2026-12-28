package org.thisisthepy.compose.adaptive

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.thisisthepy.compose.designsystem.BadgePlacement
import org.thisisthepy.compose.designsystem.ButtonStyle
import org.thisisthepy.compose.designsystem.ButtonVariant
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.DesignSystem
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.PressLook
import org.thisisthepy.compose.designsystem.Severity
import org.thisisthepy.compose.designsystem.ShapeRole
import org.thisisthepy.compose.designsystem.SpaceRole
import org.thisisthepy.compose.designsystem.SplitPanePresentation
import org.thisisthepy.compose.designsystem.SystemTheme
import org.thisisthepy.compose.designsystem.TypeRole
import org.thisisthepy.compose.designsystem.WidthClass
import org.thisisthepy.compose.liquidglass.contrastRatio

/**
 * All seven systems, asked the same questions side by side.
 *
 * What is asserted here is that no two systems answer a whole family of roles the same
 * way. It is deliberately not "no two systems ever agree on any single role", because
 * they legitimately do and should: a square corner is a square corner, white is the only
 * sensible label on half of these accent colours, and both of Apple's systems are blue. Those coincidences are not the failure mode. The
 * failure mode is a system that is another system with the numbers nudged, and a system
 * that answers an entire ladder identically to its neighbour is exactly that.
 */
class AllDesignSystemsDifferTest {

    /** Both of Apple's languages, which share the system colours. */
    private val apple = setOf(DesignSystemId.Cupertino, DesignSystemId.LiquidGlass)

    private fun systems(dark: Boolean): List<DesignSystem> = DesignSystemId.entries.map { it.resolve(dark) }

    private fun eachPair(dark: Boolean, body: (DesignSystem, DesignSystem) -> Unit) {
        val all = systems(dark)
        for (i in all.indices) {
            for (j in i + 1 until all.size) body(all[i], all[j])
        }
    }

    private fun bothSchemes(body: (DesignSystem, DesignSystem) -> Unit) {
        for (dark in listOf(false, true)) eachPair(dark, body)
    }

    @Test
    fun fr14_there_are_seven_systems_and_each_reports_its_own_identity() {
        for (dark in listOf(false, true)) {
            val ids = systems(dark).map { it.id }
            assertEquals(7, ids.size)
            assertEquals(ids.size, ids.toSet().size, "two systems report the same id: $ids")
            assertEquals(DesignSystemId.entries.toSet(), ids.toSet())
        }
    }

    @Test
    fun fr14_every_system_resolves_every_role_in_both_schemes() {
        for (dark in listOf(false, true)) {
            for (system in systems(dark)) {
                assertEquals(dark, system.isDark, "${system.id} disagrees about its scheme")
                for (role in ColorRole.entries) {
                    assertNotEquals(
                        Color.Unspecified,
                        system.color(role),
                        "${system.id} has no answer for $role",
                    )
                }
                for (role in TypeRole.entries) {
                    assertTrue(
                        system.type(role).fontSize.value > 0f,
                        "${system.id} sets $role at no size",
                    )
                }
                for (role in ShapeRole.entries) system.shape(role)
                for (role in SpaceRole.entries) {
                    assertTrue(system.space(role).value >= 0f, "${system.id} pads $role negatively")
                }
                for (variant in ButtonVariant.entries) system.rules.button(variant, SystemTheme(system))
                assertTrue(system.rules.motion.pressMillis > 0, "${system.id} presses instantly")
            }
        }
    }

    @Test
    fun fr14_a_panel_lifts_off_the_page_in_every_system() {
        // `SurfaceContainer` is the one role a panel can be made of, so it has to be
        // visible against the page it sits on. `Surface` cannot carry that promise:
        // several systems give it the same value as the page on purpose, and a panel
        // painted with it is drawn full size, in the right colour, and cannot be seen.
        //
        // Three systems answered this role with their own `Surface` when it was added,
        // and two of those were within twenty parts of their own page.
        for (dark in listOf(false, true)) {
            for (system in systems(dark)) {
                val panel = system.color(ColorRole.SurfaceContainer)
                val page = system.color(ColorRole.Background)
                val apart = (
                    abs(panel.red - page.red) +
                        abs(panel.green - page.green) +
                        abs(panel.blue - page.blue)
                    ) * 255f
                assertTrue(
                    apart >= 24f,
                    "${system.id} ${if (dark) "dark" else "light"}: a panel and the page " +
                        "it sits on are $apart apart, so the panel is invisible",
                )
                // The accent containers answer the same question for a tinted panel. A
                // tint nobody can see is a panel that is not there, and these are the
                // fills a screen made of coloured tiles is built out of.
                for (role in listOf(
                    ColorRole.PrimaryContainer,
                    ColorRole.SecondaryContainer,
                    ColorRole.TertiaryContainer,
                )) {
                    val tint = system.color(role)
                    val tintApart = (
                        abs(tint.red - page.red) +
                            abs(tint.green - page.green) +
                            abs(tint.blue - page.blue)
                        ) * 255f
                    assertTrue(
                        tintApart >= 24f,
                        "${system.id} ${if (dark) "dark" else "light"}: $role and the page " +
                            "are $tintApart apart, so a tinted panel is invisible",
                    )
                }
            }
        }
    }

    /**
     * Every `On*` role is readable on the role it names, in every system.
     *
     * Only Cupertino was checked before, so the others could put unreadable ink on
     * their own fills and nothing here would say so. Breeze shipped white on its
     * "positive" teal until the port to the running path replaced it with dark ink, and
     * that pairing was never measured on this side at all.
     *
     * The thresholds are the ones the Cupertino test explains: reading surfaces carry
     * body text and are held to 4.5, accent fills carry short control labels and are
     * held to the 3.0 that Apple's own systemBlue and systemRed land near.
     */
    @Test
    fun fr14_every_on_role_is_readable_on_its_pair_in_every_system() {
        // `SurfaceContainer` has no ink of its own: a panel filled with it holds the
        // page's reading ink, and that is the promise a caller relies on.
        val reading = listOf(
            ColorRole.Surface to ColorRole.OnSurface,
            ColorRole.SurfaceVariant to ColorRole.OnSurfaceVariant,
            ColorRole.Background to ColorRole.OnBackground,
            ColorRole.SurfaceContainer to ColorRole.OnSurface,
            // The accent containers exist so a paragraph can land on a tinted panel, not
            // just a word, so they are held to the reading bound rather than to the looser
            // bound their accents keep.
            ColorRole.PrimaryContainer to ColorRole.OnPrimaryContainer,
            ColorRole.SecondaryContainer to ColorRole.OnSecondaryContainer,
            ColorRole.TertiaryContainer to ColorRole.OnTertiaryContainer,
        )
        val accent = listOf(
            ColorRole.Primary to ColorRole.OnPrimary,
            ColorRole.Secondary to ColorRole.OnSecondary,
            ColorRole.Tertiary to ColorRole.OnTertiary,
            ColorRole.Error to ColorRole.OnError,
        )
        for (dark in listOf(false, true)) {
            for (system in systems(dark)) {
                for ((container, content) in reading) {
                    val ratio = contrastRatio(system.color(container), system.color(content))
                    assertTrue(
                        ratio >= 4.5f,
                        "${system.id} ${if (dark) "dark" else "light"}: $content on " +
                            "$container reads at $ratio, below the 4.5 body minimum",
                    )
                }
                for ((container, content) in accent) {
                    val ratio = contrastRatio(system.color(container), system.color(content))
                    assertTrue(
                        ratio >= 3f,
                        "${system.id} ${if (dark) "dark" else "light"}: $content on " +
                            "$container reads at $ratio, below the 3.0 control label minimum",
                    )
                }
            }
        }
    }

    @Test
    fun fr14_no_two_systems_share_an_accent() {
        // The accent is the single most identity bearing colour a system has: it is the
        // one a reader names when asked what the screen looks like. Unlike the label and
        // outline roles, there is no excuse for two systems landing on the same one, except
        // the two that are Apple's: system blue is the accent of both of its languages.
        bothSchemes { a, b ->
            if (setOf(a.id, b.id) == apple) return@bothSchemes
            assertNotEquals(
                a.color(ColorRole.Primary),
                b.color(ColorRole.Primary),
                "${a.id} and ${b.id} use the same accent",
            )
        }
    }

    @Test
    fun fr13_no_two_systems_share_a_colour_table() {
        bothSchemes { a, b ->
            // Apple did not change its system colours between its two languages, and their dark
            // tables are one table. What sets them apart in the dark is the test below.
            if (a.isDark && setOf(a.id, b.id) == apple) return@bothSchemes
            assertNotEquals(
                ColorRole.entries.map(a::color),
                ColorRole.entries.map(b::color),
                "${a.id} and ${b.id} are one palette under two names",
            )
        }
    }

    /**
     * Apple's two languages in the dark: one table and two pages. On a phone the page is black
     * in both. In a desktop window Liquid Glass paints it a system grey.
     */
    @Test
    fun fr14_apples_two_systems_share_their_dark_colours_and_not_their_dark_window() {
        val flat = DesignSystemId.Cupertino.resolve(darkTheme = true)
        val glass = DesignSystemId.LiquidGlass.resolve(darkTheme = true)
        for (role in ColorRole.entries) {
            assertEquals(flat.color(role), glass.color(role), "$role is an Apple system colour in both")
        }

        fun page(system: DesignSystem, width: WidthClass): Color =
            SystemTheme(system, widthClassOf = { width }).color(ColorRole.Background)
        assertEquals(page(flat, WidthClass.Compact), page(glass, WidthClass.Compact))
        assertNotEquals(page(flat, WidthClass.Expanded), page(glass, WidthClass.Expanded))
    }

    @Test
    fun fr13_no_two_systems_share_a_type_ladder() {
        bothSchemes { a, b ->
            assertNotEquals(
                TypeRole.entries.map(a::type),
                TypeRole.entries.map(b::type),
                "${a.id} and ${b.id} set every step of the ladder identically",
            )
        }
    }

    @Test
    fun fr13_no_two_systems_share_a_corner_ladder() {
        bothSchemes { a, b ->
            assertNotEquals(
                ShapeRole.entries.map(a::shape),
                ShapeRole.entries.map(b::shape),
                "${a.id} and ${b.id} round every step identically",
            )
        }
    }

    @Test
    fun fr13_no_two_systems_share_a_spacing_ladder() {
        bothSchemes { a, b ->
            assertNotEquals(
                SpaceRole.entries.map(a::space),
                SpaceRole.entries.map(b::space),
                "${a.id} and ${b.id} have the same density at every step",
            )
        }
    }

    @Test
    fun fr14_no_two_systems_paint_the_same_set_of_buttons() {
        bothSchemes { a, b ->
            assertNotEquals(
                buttons(a),
                buttons(b),
                "${a.id} and ${b.id} draw every button variant the same way",
            )
        }
    }

    @Test
    fun fr14_no_two_systems_raise_a_surface_the_same_way() {
        // The Apple systems are one pair here too: both lift a layer with the same wide, faint
        // shadow, and what tells them apart is what the layer is made of.
        bothSchemes { a, b ->
            if (setOf(a.id, b.id) == apple) return@bothSchemes
            assertNotEquals(
                listOf(2, 8, 24).map { raise(a, it.dp) },
                listOf(2, 8, 24).map { raise(b, it.dp) },
                "${a.id} and ${b.id} treat height identically, so depth reads the same",
            )
        }
    }

    @Test
    fun fr14_a_surface_at_rest_is_left_as_it_was_in_every_system() {
        for (dark in listOf(false, true)) {
            for (system in systems(dark)) {
                assertEquals<Modifier>(Modifier, raise(system, 0.dp), "${system.id} draws depth at no height")
            }
        }
    }

    @Test
    fun fr14_material_is_the_only_system_that_ripples() {
        // Ripple is a Material behaviour. Every other system shrinks and tints what is
        // pressed instead, and a ripple in one of them would be a visible mistake.
        for (dark in listOf(false, true)) {
            for (system in systems(dark)) {
                assertEquals(
                    system.id == DesignSystemId.Material3,
                    system.rules.press(SystemTheme(system)) is PressLook.Ripple,
                    "${system.id} ripples: ${system.id == DesignSystemId.Material3} expected",
                )
            }
        }
    }

    private fun buttons(system: DesignSystem): List<ButtonStyle> {
        val theme = SystemTheme(system)
        return ButtonVariant.entries.map { system.rules.button(it, theme) }
    }

    private fun raise(system: DesignSystem, height: Dp): Modifier =
        system.rules.elevation(Modifier, height, RectangleShape, SystemTheme(system))
}

/**
 * The three background roles have to be telling apart on screen, in every system.
 *
 * A chat bubble filled with SurfaceVariant on a Background page vanished entirely under
 * Cupertino, because the two colours were three parts in 255 apart. Nothing failed: the
 * bubble was drawn, with the right colour, and it was invisible. Layering is the whole
 * point of having three roles, so any pair of them collapsing is a bug even though each
 * value on its own looks reasonable in a palette file.
 */
class LayeringIsVisibleTest {

    private fun systems(dark: Boolean): List<Pair<String, DesignSystem>> =
        DesignSystemId.entries.map { it.name to it.resolve(dark) }

    /** Summed channel distance in eight bit terms, which is enough to catch a collapse. */
    private fun distance(first: Color, second: Color): Int {
        fun channels(color: Color) = listOf(color.red, color.green, color.blue)
        return channels(first).zip(channels(second))
            .sumOf { (a, b) -> (abs(a - b) * 255f).toInt() }
    }

    /**
     * Background and Surface are deliberately not compared. Material 3 gives them the same
     * value on purpose and expresses depth through tonal containers and elevation instead,
     * so requiring them to differ would be requiring Material 3 to stop being Material 3.
     * SurfaceVariant is the role a filled thing is given when it has to read as a thing,
     * and it is the one that has to hold its own against both.
     */
    @Test
    fun fr14_surface_variant_is_visible_against_the_page_and_the_surface() {
        for (dark in listOf(false, true)) {
            for ((name, system) in systems(dark)) {
                for (under in listOf(ColorRole.Background, ColorRole.Surface)) {
                    val apart = distance(
                        system.color(ColorRole.SurfaceVariant),
                        system.color(under),
                    )
                    assertTrue(
                        apart >= 24,
                        "$name ${if (dark) "dark" else "light"}: SurfaceVariant and $under " +
                            "are $apart apart, which reads as one flat surface. Anything " +
                            "filled with one on a page of the other disappears.",
                    )
                }
            }
        }
    }

    /**
     * A count of 120 is not written and placed the same way seven times. Some systems write
     * it out, some cut it at their ceiling, and one sets it beside what it counts instead
     * of on its corner.
     */
    @Test
    fun fr15_2_11_a_large_count_is_not_drawn_the_same_way_by_every_system() {
        for (dark in listOf(false, true)) {
            val answers = systems(dark).map { it.second }.associate { system ->
                val badge = system.rules.badge(SystemTheme(system))
                system.id to (badge.label(120) to badge.placement)
            }
            assertTrue(answers.values.toSet().size >= 2, "every system drew 120 alike: $answers")
            assertEquals("120", answers.getValue(DesignSystemId.Material3).first)
            assertEquals("99+", answers.getValue(DesignSystemId.Fluent).first)
            assertEquals(
                BadgePlacement.Trailing,
                answers.getValue(DesignSystemId.Gnome).second,
            )
        }
    }

    /** Every system draws a badge with a legible figure on it. */
    @Test
    fun fr15_2_11_every_system_draws_a_legible_badge() {
        for (dark in listOf(false, true)) {
            for ((_, system) in systems(dark)) {
                val badge = system.rules.badge(SystemTheme(system))
                // The mark is the error role with that role's own ink on it, in every system.
                val ratio = contrastRatio(system.color(ColorRole.Error), system.color(ColorRole.OnError))
                assertTrue(ratio >= 3f, "${system.id} hides its figure")
                assertTrue(badge.labelSize.value <= badge.height.value, "${system.id} cuts its figure off")
                assertTrue(badge.height > badge.dotSize, "${system.id} draws a dot as big as a count")
            }
        }
    }

    /**
     * Every syntax ink reads at 4.5:1 on the panel a code block sits on, and the same
     * keyword is not painted alike by all of them.
     */
    @Test
    fun fr13_1_3_code_colours_read_on_the_code_panel_and_differ_between_systems() {
        val syntax = ColorRole.entries.filter { it.name.startsWith("Syntax") }
        assertEquals(15, syntax.size)
        for (dark in listOf(false, true)) {
            val keywords = mutableSetOf<Color>()
            for ((_, system) in systems(dark)) {
                val panel = system.color(ColorRole.SurfaceContainer)
                for (role in syntax) {
                    val ratio = contrastRatio(system.color(role), panel)
                    assertTrue(ratio >= 4.5f, "${system.id} $role is $ratio:1 on its code panel")
                }
                keywords += system.color(ColorRole.SyntaxKeyword)
            }
            assertTrue(keywords.size >= 2, "every system paints keywords alike")
        }
    }

    /**
     * The highlight behind a hovered or found range (compose-rust #1090, ColorRole 46): each
     * system's accent at Code-OSS's 15 % light and 25 % dark (Fluent: Code-OSS's own
     * `editor.hoverHighlightBackground`), see-through so the text and the selection show.
     * compose-rust's design_system_parity.rs compares the same ARGB values.
     */
    @Test
    fun fr13_1_hover_highlight_is_each_systems_accent_seen_through() {
        val expected = mapOf(
            DesignSystemId.Material3 to (0x266750A4L to 0x40D0BCFFL),
            DesignSystemId.Cupertino to (0x26007AFFL to 0x400A84FFL),
            DesignSystemId.Fluent to (0x26ADD6FFL to 0x40264F78L),
            DesignSystemId.Gnome to (0x263584E4L to 0x403584E4L),
            DesignSystemId.Breeze to (0x263DAEE9L to 0x403DAEE9L),
            DesignSystemId.Deepin to (0x260081FFL to 0x403BA2FFL),
            DesignSystemId.LiquidGlass to (0x26007AFFL to 0x400A84FFL),
        )
        assertEquals(ColorRole.DiffRemovedEmphasis.ordinal + 1, ColorRole.HoverHighlight.ordinal)
        for (dark in listOf(false, true)) {
            for ((_, system) in systems(dark)) {
                val (light, night) = expected.getValue(system.id)
                val color = system.color(ColorRole.HoverHighlight)
                assertEquals(Color(if (dark) night else light), color, "${system.id} dark=$dark")
                assertTrue(color.alpha < 0.5f, "${system.id} hides the text under its hover highlight")
            }
        }
    }

    /**
     * The highlights behind a debugger's paused stack frame line and its focused frame
     * (compose-rust #1082, ColorRole 47 and 48): every system takes Code-OSS's own
     * `editor.stackFrameHighlightBackground` and `editor.focusedStackFrameHighlightBackground`,
     * see-through so the text and the selection show. compose-rust's design_system_parity.rs
     * compares the same ARGB values.
     */
    @Test
    fun fr13_2_stack_frame_highlights_are_code_oss_own() {
        // compose-rust counts ColorRole from 1: its 46, 47 and 48 are ordinals 45, 46 and 47.
        assertEquals(45, ColorRole.HoverHighlight.ordinal)
        assertEquals(ColorRole.HoverHighlight.ordinal + 1, ColorRole.StackFrameHighlight.ordinal)
        assertEquals(ColorRole.HoverHighlight.ordinal + 2, ColorRole.FocusedStackFrameHighlight.ordinal)
        assertEquals(ColorRole.FocusedStackFrameHighlight, ColorRole.entries.last())
        val expected = mapOf(
            ColorRole.StackFrameHighlight to (0x33FFFF66L to 0x33FFFF00L),
            ColorRole.FocusedStackFrameHighlight to (0x73CEE7CEL to 0x4D7ABD7AL),
        )
        val ids = mutableSetOf<DesignSystemId>()
        for (dark in listOf(false, true)) {
            for ((_, system) in systems(dark)) {
                ids += system.id
                for ((role, values) in expected) {
                    val (light, night) = values
                    val color = system.color(role)
                    assertEquals(Color(if (dark) night else light), color, "${system.id} $role dark=$dark")
                    assertTrue(color.alpha < 0.5f, "${system.id} hides the text under $role")
                }
            }
        }
        assertEquals(DesignSystemId.entries.toSet(), ids)
    }

    /**
     * The divider is not drawn alike everywhere, a medium width does not get the same answer
     * everywhere, and every system stacks a compact place.
     */
    @Test
    fun fr15_2_12_split_panes_differ_in_divider_and_medium_answer() {
        val looks = mutableSetOf<Pair<Boolean, Float>>()
        val medium = mutableSetOf<SplitPanePresentation>()
        for ((_, system) in systems(false)) {
            val style = system.rules.splitPane(WidthClass.Medium, SystemTheme(system))
            looks += (style.handle != null) to style.lineWidth.value
            medium += style.presentation
            assertEquals(
                SplitPanePresentation.Stacked,
                system.rules.splitPane(WidthClass.Compact, SystemTheme(system)).presentation,
                "${system.id} shows two panes in a compact place",
            )
        }
        assertTrue(looks.size >= 2, "every system draws the same divider: $looks")
        assertTrue(medium.size >= 2, "every system answers a medium width the same way")
    }

    /**
     * Every system draws a code editor whose numbers and text can be told from the page,
     * and the seven do not all draw it the same way.
     */
    @Test
    fun fr38_every_system_draws_its_own_code_editor() {
        for (dark in listOf(false, true)) {
            val styles = systems(dark).map { (_, system) ->
                val editor = system.rules.codeEditor(SystemTheme(system))
                assertNotEquals(editor.container, editor.text, "${system.id} hides its code")
                assertNotEquals(editor.gutter, editor.lineNumber, "${system.id} hides its line numbers")
                assertTrue(editor.tabWidth > 0, "${system.id} has no tab width")
                val theme = SystemTheme(system)
                assertEquals(
                    system.color(ColorRole.Error),
                    editor.underlineColor(Severity.Error, named = null, theme = theme),
                    "${system.id}",
                )
                assertEquals(
                    system.color(ColorRole.Tertiary),
                    editor.underlineColor(Severity.Error, named = ColorRole.Tertiary, theme = theme),
                    "${system.id} ignores the role the application named",
                )
                editor
            }
            assertTrue(styles.toSet().size >= 2, "every system drew its editor alike")
        }
    }
}
