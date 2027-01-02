package org.thisisthepy.compose.adaptive

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.thisisthepy.compose.designsystem.ButtonVariant
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.ContainerRole
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.DesignTheme
import org.thisisthepy.compose.designsystem.HostPlatform
import org.thisisthepy.compose.designsystem.IconRole
import org.thisisthepy.compose.designsystem.MaterialRole
import org.thisisthepy.compose.designsystem.NavigationPresentation
import org.thisisthepy.compose.designsystem.SurfaceMaterial
import org.thisisthepy.compose.designsystem.WidthClass
import org.thisisthepy.compose.liquidglass.LiquidGlass
import org.thisisthepy.compose.liquidglass.compositeOver
import org.thisisthepy.compose.liquidglass.glassFill
import org.thisisthepy.compose.liquidglass.relativeLuminance

/**
 * Liquid Glass where it stands beside the flat systems: what is glass, at which width, and what
 * the window behind it changes.
 */
class LiquidGlassRulesTest {

    /**
     * A tinted button is tinted with the accent, not with grey.
     *
     * This language's tinted style is the accent at low opacity carrying accent content:
     * a pale blue capsule with blue in it. Ours was black or white at low opacity, which
     * over a white surface is grey, and grey is what every other neutral fill on the
     * screen already is. The one in the reference's composer reads as a quiet blue and
     * ours read as a disabled control.
     *
     * Checked by the channels rather than by a stored colour. Composited over the surface
     * it sits on, a neutral tint leaves red, green and blue equal; an accent tint in a
     * language whose accent is blue leaves blue ahead of red.
     */
    @Test
    fun fr14_1_2_a_tinted_button_is_tinted_with_the_accent() {
        for (dark in listOf(false, true)) {
            val theme = glass(WidthClass.Expanded, dark)
            val tonal = theme.rules.button(ButtonVariant.Tonal, theme)
            val over = compositeOver(tonal.container, theme.color(ColorRole.Surface))
            assertTrue(
                over.blue > over.red + ACCENT_LEAD,
                "the tinted button came out neutral in ${if (dark) "dark" else "light"}: " +
                    "red ${over.red}, blue ${over.blue}. A grey capsule is what every " +
                    "other neutral fill on the screen already is",
            )
        }
    }

    @Test
    fun fr14_1_3_chrome_is_glass_at_every_window_size() {
        val chrome = listOf(
            ContainerRole.TopAppBar,
            ContainerRole.Menu,
            ContainerRole.Dialog,
            ContainerRole.Tooltip,
        )
        for (widthClass in WidthClass.entries) {
            for (role in chrome) {
                assertTrue(
                    materialOf(role, dark = false, widthClass = widthClass) is SurfaceMaterial.Glass,
                    "$role is chrome and is glass at every width; it was not at $widthClass",
                )
            }
        }
    }

    @Test
    fun fr14_1_3_content_surfaces_are_glass_only_in_a_compact_window() {
        val content = listOf(ContainerRole.Card, ContainerRole.Surface)
        for (role in content) {
            assertTrue(
                materialOf(role, dark = false, widthClass = WidthClass.Compact)
                    is SurfaceMaterial.Glass,
                "$role carries glass on a phone sized window",
            )
            for (wide in listOf(WidthClass.Medium, WidthClass.Expanded)) {
                assertTrue(
                    materialOf(role, dark = false, widthClass = wide) is SurfaceMaterial.Opaque,
                    "$role is the document on a desktop window and stays opaque; it did not at $wide",
                )
            }
        }
    }

    /**
     * A tinted button has to be a step away from whatever it lands on: the page, a panel,
     * or the bar. A stored grey cannot promise that. The secondary fill and the tint of a
     * dark bar are neighbours, so a tinted button on a toolbar came out the colour of the
     * toolbar and the control simply was not there.
     */
    @Test
    fun fr14_2_a_tinted_button_is_visible_on_everything_it_can_land_on() {
        listOf(true, false).forEach { dark ->
            listOf(WidthClass.Compact, WidthClass.Expanded).forEach { widthClass ->
                val theme = glass(widthClass, dark)
                val fill = theme.rules.button(ButtonVariant.Tonal, theme).container
                val backdrops = mapOf(
                    "the page" to theme.color(ColorRole.Background),
                    "a panel" to theme.color(ColorRole.Surface),
                    "the bar" to barFill(theme),
                )
                backdrops.forEach { (name, backdrop) ->
                    val drawn = compositeOver(fill, backdrop)
                    assertTrue(
                        channelDistance(drawn, backdrop) >= MIN_FILL_STEP,
                        "a tinted button on $name is ${channelDistance(drawn, backdrop)} levels " +
                            "from it (dark=$dark, $widthClass), which is not a control anyone can see",
                    )
                }
            }
        }
    }

    /**
     * The page is the one colour Apple specifies twice, so it is the one colour the
     * window's width is allowed to change. A phone's grouped page is black; a desktop
     * window's is not, or the panels on it have no edge.
     */
    @Test
    fun fr14_1_3_the_dark_page_is_black_on_a_phone_and_not_in_a_desktop_window() {
        val phone = glass(WidthClass.Compact, dark = true)
        val desktop = glass(WidthClass.Expanded, dark = true)

        assertEquals(Color(0xFF000000), phone.color(ColorRole.Background))
        assertNotEquals(Color(0xFF000000), desktop.color(ColorRole.Background))
        // The panel has to be visible against whichever page it sits on, and against the
        // desktop page it is the darker of the two: a well in the window, which is what a
        // macOS document area is.
        assertNotEquals(desktop.color(ColorRole.Background), desktop.color(ColorRole.Surface))
        assertTrue(
            relativeLuminance(desktop.color(ColorRole.Background)) >
                relativeLuminance(desktop.color(ColorRole.Surface)),
            "the desktop page is no lighter than the panels on it, so they have no edge",
        )
    }

    @Test
    fun fr14_1_3_only_the_page_changes_with_the_window() {
        val phone = glass(WidthClass.Compact, dark = true)
        val desktop = glass(WidthClass.Expanded, dark = true)
        ColorRole.entries.filter { it != ColorRole.Background }.forEach { role ->
            assertEquals(phone.color(role), desktop.color(role), "$role changed with the window width")
        }

        val lightPhone = glass(WidthClass.Compact, dark = false)
        val lightDesktop = glass(WidthClass.Expanded, dark = false)
        ColorRole.entries.forEach { role ->
            assertEquals(
                lightPhone.color(role),
                lightDesktop.color(role),
                "$role changed with the window width in light mode",
            )
        }
    }

    @Test
    fun fr14_1_2_the_glass_systems_material_differs_from_the_flat_systems() {
        val glass = glass(WidthClass.Compact, dark = false)
        val glassBar = glass.rules.container(ContainerRole.TopAppBar, glass)
        assertTrue(glassBar.material is SurfaceMaterial.Glass)

        // Cupertino is in this list on purpose. It is the other Apple system and it is
        // not glass: that is the whole reason the two exist side by side.
        for (system in listOf(DesignSystemId.Material3, DesignSystemId.Fluent, DesignSystemId.Cupertino)) {
            val theme = theme(system, platform = HostPlatform.Unknown, widthClass = WidthClass.Compact)
            val bar = theme.rules.container(ContainerRole.TopAppBar, theme)
            assertEquals(
                null,
                bar.material,
                "$system is a flat fill by design, not a degraded glass",
            )
        }
    }

    /**
     * A glass surface is coloured by what is behind it.
     *
     * That is the property the flat language does not have, and the one that was missing:
     * at 0.85 of a grey tint, a composer over a blue page and a composer over a white one
     * came out six levels apart, which is the same grey twice. At least a quarter of what
     * is behind a surface that carries text reaches the eye, and more of it through a
     * clear one.
     */
    @Test
    fun fr14_1_2_glass_takes_the_colour_of_what_is_behind_it() {
        for (dark in listOf(false, true)) {
            val theme = glass(WidthClass.Compact, dark = dark)
            val regular = theme.rules.material(MaterialRole.Regular, theme) as SurfaceMaterial.Glass
            val thin = theme.rules.material(MaterialRole.Thin, theme) as SurfaceMaterial.Glass
            assertTrue(regular.tintAlpha <= 0.75f, "regular glass is ${regular.tintAlpha} opaque (dark=$dark)")
            assertTrue(thin.tintAlpha <= 0.4f, "thin glass is ${thin.tintAlpha} opaque (dark=$dark)")
        }

        val theme = glass(WidthClass.Compact)
        val regular = theme.rules.material(MaterialRole.Regular, theme) as SurfaceMaterial.Glass
        val fill = regular.tint.copy(alpha = regular.tintAlpha)
        val overPage = compositeOver(fill, theme.color(ColorRole.Background))
        val overBlue = compositeOver(fill, theme.color(ColorRole.PrimaryContainer))
        assertTrue(
            channelDistance(overPage, overBlue) >= 10,
            "the same glass over the page and over the blue wash is only " +
                "${channelDistance(overPage, overBlue)} levels apart, so it does not take the colour " +
                "of what is behind it",
        )
    }

    /**
     * Over a window the platform has backed with its own material, chrome is mostly that
     * material. The ordinary recipe laid seventy percent of a tint over the desktop the
     * platform had been asked to show.
     */
    @Test
    fun fr29_chrome_on_a_window_that_shows_the_desktop_is_mostly_the_desktop() {
        for (dark in listOf(false, true)) {
            val backed = glass(WidthClass.Expanded, dark = dark, windowBackdrop = true)
            val chrome = backed.rules.material(MaterialRole.Chrome, backed) as SurfaceMaterial.Glass
            assertTrue(
                chrome.tintAlpha <= 0.35f,
                "chrome over the desktop covers ${chrome.tintAlpha} of it (dark=$dark)",
            )
            assertEquals(1f, chrome.fallback.alpha, "the reduced transparency path is still opaque")

            val opaque = glass(WidthClass.Expanded, dark = dark, windowBackdrop = false)
            val ordinary = opaque.rules.material(MaterialRole.Chrome, opaque) as SurfaceMaterial.Glass
            assertTrue(
                ordinary.tintAlpha > chrome.tintAlpha,
                "chrome over the application's own page has to carry more of its own tint",
            )
        }
    }

    /**
     * The sidebar sits straight on the window's material and the page is painted beside
     * it, translucent, so the wallpaper is strongest under the sidebar and still reaches
     * the page. Where the window is opaque the sidebar is glass over the page instead.
     */
    @Test
    fun fr29_the_sidebar_sits_on_the_desktop_and_the_page_lets_some_of_it_through() {
        val backed = glass(WidthClass.Expanded, windowBackdrop = true)
        val onWindow = backed.rules.navigation(WidthClass.Expanded, backed)
        val strip = onWindow.stripMaterial as SurfaceMaterial.Glass
        assertTrue(strip.tintAlpha <= LiquidGlass.WINDOW_TINT_ALPHA_LIGHT + 0.001f)
        assertFalse(onWindow.pageBehindStrip, "the page is painted under a sidebar that should show the desktop")
        assertTrue(onWindow.pageGradientStart!!.alpha < 1f, "the top of the page hides the desktop")
        assertTrue(onWindow.pageGradientEnd!!.alpha < 1f, "the foot of the page hides the desktop")

        val opaque = glass(WidthClass.Expanded, windowBackdrop = false)
        val overPage = opaque.rules.navigation(WidthClass.Expanded, opaque)
        assertTrue(overPage.pageBehindStrip, "a sidebar over an opaque window has only the page to be glass over")
        assertEquals(1f, overPage.pageGradientStart!!.alpha)
        assertEquals(1f, overPage.pageGradientEnd!!.alpha)
    }

    /**
     * A narrow window puts the sidebar away and leaves the button that brings it back.
     *
     * A state the destinations used to lack. Notes, Mail, Finder and the application the chat
     * sample is drawn from all do this, and none of them shows a column of icons with the
     * words taken off instead. A sidebar that cannot be put away is not this platform's
     * sidebar.
     *
     * Compact is where it happens, because that is the width at which a sidebar and a page
     * cannot both be read. Above it the sidebar stays, with its labels, at every width.
     */
    @Test
    fun fr21_2_1_a_narrow_window_puts_the_destinations_away() {
        val phone = glass(WidthClass.Compact)
        val put = phone.rules.navigation(WidthClass.Compact, phone)
        assertEquals(
            NavigationPresentation.PutAway,
            put.presentation,
            "a phone width still draws a strip of destinations, so the page does not have " +
                "the window",
        )
        for (widthClass in listOf(WidthClass.Medium, WidthClass.Expanded)) {
            val theme = glass(widthClass)
            assertEquals(
                NavigationPresentation.Drawer,
                theme.rules.navigation(widthClass, theme).presentation,
                "$widthClass does not keep its sidebar",
            )
        }

        // The other platform this language is drawn on answers the same width differently,
        // and has to: a phone has its own tab bar and the destinations are handed to it
        // rather than put away behind a button nobody on a phone would look for.
        val onIos = theme(DesignSystemId.LiquidGlass, platform = HostPlatform.Ios, widthClass = WidthClass.Compact)
        assertEquals(
            NavigationPresentation.Bar,
            onIos.rules.navigation(WidthClass.Compact, onIos).presentation,
            "a phone lost its tab bar, which is the one the platform itself draws",
        )
    }

    /**
     * In a strip down the side, a selected destination is marked by its fill and keeps the
     * colour of the words around it.
     *
     * The Apple references put a rounded fill behind the selected row and leave its words
     * the colour every other row's words are. Blue words with no fill is what a link looks
     * like, and a sidebar of links reads as a list of things to go and fetch rather than as
     * a place you already are.
     *
     * A tab bar is the other way round and stays that way: iOS tints the selected tab and
     * draws no fill at all, because a fill behind one tab of five is a button in a row of
     * labels.
     */
    @Test
    fun fr21_a_selected_destination_in_a_strip_keeps_the_colour_of_the_others() {
        for (widthClass in WidthClass.entries) {
            val theme = glass(widthClass)
            val style = theme.rules.navigation(widthClass, theme)
            if (style.presentation == NavigationPresentation.Bar) {
                assertEquals(
                    0f,
                    style.indicator.alpha,
                    "a tab bar fills its selected tab, which makes one tab a button",
                )
                continue
            }
            assertEquals(
                style.content,
                style.selectedContent,
                "the $widthClass navigation colours its selected words differently, so the " +
                    "fill is not what says which one you are on",
            )
            assertTrue(
                style.indicator.alpha > 0f,
                "nothing fills the selected destination, so with the words left alone " +
                    "there is no mark on it at all",
            )
        }
    }

    /**
     * A bar on a phone and a sidebar from a tablet up, and neither is a strip on the
     * window's edge.
     *
     * No rail. A column of icons without their labels is Material's answer to a medium
     * window and it is not Apple's: Notes, Mail and Finder keep a sidebar with its labels
     * at every width a Mac window can be dragged to, and the one thing they do when there
     * is no room is take it away entirely behind a button. None of the three shows icons
     * with the words removed. A rail at 780dp was this project's own invention in an
     * Apple language.
     */
    @Test
    fun fr21_liquid_glass_floats_its_navigation_at_every_width() {
        val expected = mapOf(
            WidthClass.Compact to NavigationPresentation.PutAway,
            WidthClass.Medium to NavigationPresentation.Drawer,
            WidthClass.Expanded to NavigationPresentation.Drawer,
        )
        for ((widthClass, presentation) in expected) {
            val theme = glass(widthClass)
            val style = theme.rules.navigation(widthClass, theme)
            assertEquals(presentation, style.presentation)
            assertTrue(style.floatingInset > 0.dp, "the $presentation is attached to the window's edge")
            assertTrue(style.stripMaterial is SurfaceMaterial.Glass, "the $presentation is not glass")
            assertTrue(
                style.carriesCaption,
                "a strip down the side runs to the top of the window and carries its buttons",
            )
        }

        // And the flat systems keep their strips, exactly as they were.
        for (system in listOf(DesignSystemId.Material3, DesignSystemId.Fluent, DesignSystemId.Cupertino)) {
            val theme = theme(system, platform = HostPlatform.Unknown, widthClass = WidthClass.Expanded)
            val style = theme.rules.navigation(WidthClass.Expanded, theme)
            assertEquals(0.dp, style.floatingInset, "$system")
            assertEquals(null, style.stripMaterial, "$system")
            assertFalse(style.carriesCaption, "$system")
        }
    }

    @Test
    fun fr14_1_4_the_top_bar_floats() {
        for (widthClass in WidthClass.entries) {
            val theme = glass(widthClass)
            val bar = theme.rules.container(ContainerRole.TopAppBar, theme)
            assertTrue(bar.floats, "the top bar is a strip at $widthClass")
            assertTrue(bar.material is SurfaceMaterial.Glass, "its capsules are glass at $widthClass")
        }
        for (system in listOf(DesignSystemId.Material3, DesignSystemId.Fluent, DesignSystemId.Cupertino)) {
            val theme = theme(system, platform = HostPlatform.Unknown)
            assertFalse(theme.rules.container(ContainerRole.TopAppBar, theme).floats, "$system")
        }
    }

    /**
     * The sidebar's measurements, all four read off the reference window.
     *
     * Asserted together because they are one measurement: the icon column is where every
     * inset from the window's edge inwards adds up to, and the row pitch is the icon plus
     * the room above and below it with nothing between one row and the next.
     */
    @Test
    fun fr21_2_1_a_glass_sidebar_is_measured_off_the_reference() {
        val glass = theme(DesignSystemId.LiquidGlass)
        val style = glass.rules.navigation(WidthClass.Expanded, glass)
        assertEquals(NavigationPresentation.Drawer, style.presentation)
        val icon = glass.rules.icon(IconRole.Search, glass).size
        val padding = style.itemPadding
        assertEquals(32.dp, icon + padding * 2, "a row is not as tall as the reference's")
        assertEquals(0.dp, style.destinationGap, "the rows do not touch")
        // Where the middle of the icon column falls, measured from the window's own edge:
        // the panel stands off it, the mark behind the selected row stands off the panel,
        // the row's own room stands off the mark, and then half the box the glyph is drawn
        // in. The reference's is thirty three and a half.
        val column = style.floatingInset +
            (style.stripPadding ?: padding) +
            (style.destinationInset ?: padding) +
            icon / 2
        assertEquals(34.dp, column, "the icon column is not where the reference's is")
        assertEquals(10.dp, style.itemSpacing, "the label does not clear its icon")
    }

    /**
     * The mark behind the row you are on is the quietest state in the system, and quieter
     * than any button. A fifth of black over a white panel came out a solid grey slab.
     */
    @Test
    fun fr21_2_1_the_selected_sidebar_row_is_quieter_than_a_button() {
        val glass = theme(DesignSystemId.LiquidGlass)
        val style = glass.rules.navigation(WidthClass.Expanded, glass)
        val tonal = glass.rules.button(ButtonVariant.Tonal, glass)
        assertTrue(
            style.indicator.alpha < tonal.container.alpha,
            "the selected row is as loud as a tinted button",
        )
    }

    /**
     * A menu's entries are declared as buttons and are not drawn as ones.
     *
     * What they are to the application is a thing with a name that does something; what
     * they are to the reader is a list. Drawn as buttons under a system that cuts every
     * button into a capsule, the list came out as a stack of pills with air between them.
     */
    @Test
    fun fr14_a_glass_menu_row_is_a_line_in_a_list_and_not_a_capsule() {
        val glass = theme(DesignSystemId.LiquidGlass)
        val button = glass.rules.button(ButtonVariant.Text, glass)
        val row = glass.rules.menuEntry(button, glass)
        assertNotEquals(button.shape, row.shape, "a menu row is cut like a button")
        assertTrue(row.minHeight < button.minHeight, "a menu row is as tall as a button")
        assertTrue(
            row.verticalPadding < button.verticalPadding,
            "a menu row keeps as much room round it as a button does",
        )
        // And the systems that draw their menus out of their own buttons are left alone.
        val fluent = theme(DesignSystemId.Fluent)
        val plain = fluent.rules.button(ButtonVariant.Text, fluent)
        assertEquals(plain, fluent.rules.menuEntry(plain, fluent))
    }

    @Test
    fun fr22_liquid_glass_navigation_has_a_translucent_gradient() {
        val glass = theme(DesignSystemId.LiquidGlass)
        val style = glass.rules.navigation(WidthClass.Expanded, glass)
        assertTrue(style.container.alpha < 1f, "the drawer hides the page behind it")
        assertEquals(glass.color(ColorRole.Background), style.pageGradientStart)
        // The foot of the page is the container role carried back towards the accent it is
        // a tint of, so it is deeper than the container on its own and still short of the
        // accent: the palest tint alone reads as a fill rather than as light.
        val container = glass.color(ColorRole.PrimaryContainer)
        val accent = glass.color(ColorRole.Primary)
        val foot = style.pageGradientEnd
        assertTrue(foot != null, "the page has no foot colour")
        assertTrue(
            foot!!.red < container.red && foot.red > accent.red,
            "the foot is not between the container and the accent",
        )
        assertTrue(
            foot.green < container.green && foot.green > accent.green,
            "the foot is not between the container and the accent",
        )
        // And the light that rises from it, without which the wash is one colour across the
        // whole window and reads as a fill.
        assertTrue(style.pageCornerGlow != null, "the page has no light at its corners")

        val fluent = theme(DesignSystemId.Fluent)
        val flat = fluent.rules.navigation(WidthClass.Expanded, fluent)
        assertEquals(null, flat.pageGradientStart)
        assertEquals(null, flat.pageGradientEnd)
        assertEquals(null, flat.pageCornerGlow)
    }
}

private fun materialOf(role: ContainerRole, dark: Boolean, widthClass: WidthClass): SurfaceMaterial {
    val theme = glass(widthClass, dark)
    return requireNotNull(theme.rules.container(role, theme).material) {
        "the Liquid Glass rules answer every container role with a material"
    }
}

private fun barFill(theme: DesignTheme): Color {
    val material = requireNotNull(theme.rules.container(ContainerRole.TopAppBar, theme).material)
    val glass = glassFill(material, reduceTransparency = false, blurAvailable = true)
    return compositeOver(glass, theme.color(ColorRole.Background))
}

private fun channelDistance(a: Color, b: Color): Int = maxOf(
    abs(a.red - b.red),
    abs(a.green - b.green),
    abs(a.blue - b.blue),
).let { (it * 255f).toInt() }

private const val MIN_FILL_STEP = 6
private const val ACCENT_LEAD = 0.02f

private fun glass(
    widthClass: WidthClass,
    dark: Boolean = false,
    windowBackdrop: Boolean = false,
): DesignTheme = theme(
    DesignSystemId.LiquidGlass,
    dark = dark,
    widthClass = widthClass,
    windowBackdrop = windowBackdrop,
)
