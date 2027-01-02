package org.thisisthepy.compose.fluent

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import org.thisisthepy.compose.designsystem.ButtonStyle
import org.thisisthepy.compose.designsystem.ButtonVariant
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.DesignSystem
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.MaterialRole
import org.thisisthepy.compose.designsystem.PressLook
import org.thisisthepy.compose.designsystem.ShapeRole
import org.thisisthepy.compose.designsystem.SpaceRole
import org.thisisthepy.compose.designsystem.SurfaceMaterial
import org.thisisthepy.compose.designsystem.SystemTheme
import org.thisisthepy.compose.designsystem.TypeRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FluentDesignSystemTest {

    private val light = FluentDesignSystem.Light
    private val dark = FluentDesignSystem.Dark

    @Test
    fun fr14_every_color_role_resolves_to_a_real_color_in_both_schemes() {
        for (system in listOf(light, dark)) {
            for (role in ColorRole.entries) {
                val color = system.color(role)
                assertNotEquals(Color.Unspecified, color, "$role is unresolved when isDark=${system.isDark}")
                assertTrue(color.alpha > 0f, "$role is fully transparent when isDark=${system.isDark}")
            }
        }
    }

    @Test
    fun fr14_dark_scheme_changes_every_color_role_it_is_asked_for() {
        for (role in ColorRole.entries) {
            assertNotEquals(
                light.color(role),
                dark.color(role),
                "$role is the same colour in light and dark, so the dark scheme is not doing its job",
            )
        }
    }

    @Test
    fun fr14_the_accent_moves_up_the_brand_ramp_in_dark_and_its_foreground_flips() {
        assertTrue(
            dark.color(ColorRole.Primary).relativeLightness() > light.color(ColorRole.Primary).relativeLightness(),
            "Fluent's dark accent is a lighter step of the brand ramp, not the same blue",
        )
        assertTrue(light.color(ColorRole.OnPrimary).relativeLightness() > 0.9f, "white on the light accent")
        assertTrue(
            dark.color(ColorRole.OnPrimary).relativeLightness() < 0.1f,
            "the dark accent is too light to carry white text, so the foreground goes near black",
        )
    }

    @Test
    fun fr14_is_dark_is_a_property_of_the_instance_rather_than_an_argument() {
        assertFalse(light.isDark)
        assertTrue(dark.isDark)
        assertEquals(DesignSystemId.Fluent, light.id)
        assertEquals(DesignSystemId.Fluent, dark.id)
    }

    @Test
    fun fr13_every_type_role_answers_with_a_sized_style_in_both_schemes() {
        for (system in listOf(light, dark)) {
            for (role in TypeRole.entries) {
                val style = system.type(role)
                assertTrue(style.fontSize.isSpecified, "$role has no size")
                assertTrue(style.fontSize.value > 0f, "$role is sized at zero")
                assertTrue(style.lineHeight.isSpecified, "$role has no line height")
            }
        }
    }

    @Test
    fun fr13_the_type_ladder_descends_from_display_to_caption() {
        val ladder = listOf(TypeRole.Display, TypeRole.Headline, TypeRole.Title, TypeRole.Subtitle, TypeRole.Body)
        val sizes = ladder.map { light.type(it).fontSize.value }
        assertEquals(sizes.sortedDescending(), sizes, "the ladder is not monotonic: $sizes")
        assertTrue(light.type(TypeRole.Caption).fontSize.value < light.type(TypeRole.Body).fontSize.value)
    }

    @Test
    fun fr13_body_strong_is_a_real_ramp_step_at_body_size_in_semibold() {
        val body = light.type(TypeRole.Body)
        val strong = light.type(TypeRole.BodyStrong)
        assertEquals(14f, body.fontSize.value)
        assertEquals(body.fontSize, strong.fontSize)
        assertEquals(FontWeight.Normal, body.fontWeight)
        assertEquals(FontWeight.SemiBold, strong.fontWeight)
    }

    @Test
    fun fr13_the_fluent_ramp_does_not_track_letters_at_any_step() {
        for (role in TypeRole.entries) {
            assertEquals(0f, light.type(role).letterSpacing.value, "$role should not track")
        }
    }

    @Test
    fun fr13_mono_asks_for_a_monospaced_family_a_step_under_body() {
        val mono = light.type(TypeRole.Mono)
        assertEquals(FontFamily.Monospace, mono.fontFamily)
        assertEquals(13f, mono.fontSize.value)
    }

    @Test
    fun fr13_a_standard_control_is_cornered_at_four_dp() {
        assertEquals(RoundedCornerShape(4.dp), light.shape(ShapeRole.Medium))
        for (variant in ButtonVariant.entries) {
            assertEquals(light.shape(ShapeRole.Medium), light.button(variant).shape, "$variant")
        }
    }

    @Test
    fun fr13_the_corner_ladder_stays_tight_and_never_reaches_a_material_radius() {
        val ladder = listOf(ShapeRole.ExtraSmall, ShapeRole.Small, ShapeRole.Medium, ShapeRole.Large)
        assertEquals(listOf(2.dp, 3.dp, 4.dp, 8.dp).map { RoundedCornerShape(it) }, ladder.map(light::shape))
    }

    @Test
    fun fr13_the_space_ladder_pads_content_at_eight() {
        val values = SpaceRole.entries.map { light.space(it).value }
        assertEquals(values.sorted(), values, "spacing is not monotonic: $values")
        assertEquals(0f, light.space(SpaceRole.None).value)
        assertEquals(8f, light.space(SpaceRole.Md).value)
    }

    @Test
    fun fr13_raising_a_surface_pairs_its_shadow_with_a_hairline_and_leaves_its_colour_alone() {
        for (system in listOf(light, dark)) {
            assertEquals(
                Modifier
                    .shadow(8.dp, RectangleShape, clip = false)
                    .border(1.dp, system.color(ColorRole.OutlineVariant), RectangleShape),
                system.raise(8.dp),
                "the thin stroke is what keeps the edge of a Fluent layer crisp",
            )
            assertEquals(system.raise(8.dp, tinted = false), system.raise(8.dp), "Fluent does not tint a raised surface")
        }
    }

    @Test
    fun fr13_a_flat_surface_has_neither_shadow_nor_hairline() {
        assertEquals<Modifier>(Modifier, light.raise(0.dp))
    }

    @Test
    fun fr13_a_control_is_lit_along_its_top_edge_and_only_faintly_in_dark() {
        val lightEdge = assertNotNull(light.button(ButtonVariant.Tonal).topHighlight)
        val darkEdge = assertNotNull(dark.button(ButtonVariant.Tonal).topHighlight)
        assertTrue(darkEdge.alpha < lightEdge.alpha, "white at the light scheme's strength is a line on a dark control")
        for (variant in listOf(ButtonVariant.Outlined, ButtonVariant.Text)) {
            assertNull(light.button(variant).topHighlight, "$variant has no fill to light the edge of")
        }
    }

    @Test
    fun fr14_accent_and_standard_and_subtle_are_three_visibly_different_buttons() {
        for (system in listOf(light, dark)) {
            val accent = system.button(ButtonVariant.Filled)
            val standard = system.button(ButtonVariant.Tonal)
            val subtle = system.button(ButtonVariant.Text)
            assertEquals(system.color(ColorRole.Primary), accent.container)
            assertNotEquals(accent.container, standard.container)
            assertEquals(Color.Transparent, subtle.container)
            assertNotEquals(standard.container, subtle.container)
        }
    }

    @Test
    fun fr14_the_standard_button_always_carries_its_hairline_stroke() {
        val standard = light.button(ButtonVariant.Tonal)
        assertEquals(light.color(ColorRole.Outline), standard.borderColor)
        assertEquals(1.dp, standard.borderWidth)
        val accent = light.button(ButtonVariant.Filled)
        assertEquals(accent.container, accent.borderColor, "the accent button's stroke is its own fill")
        assertEquals(0.dp, light.button(ButtonVariant.Text).borderWidth, "a subtle button has no stroke")
    }

    @Test
    fun fr14_nothing_ripples_in_fluent() {
        for (system in listOf(light, dark)) {
            assertEquals(PressLook.ScaleAndTint, system.rules.press(SystemTheme(system)), "Fluent has no ripple")
        }
    }

    @Test
    fun fr14_pressing_a_button_shades_its_fill_and_keeps_its_label() {
        for (system in listOf(light, dark)) {
            for (variant in listOf(ButtonVariant.Filled, ButtonVariant.Tonal, ButtonVariant.Text)) {
                val style = system.button(variant)
                assertNotEquals(style.container, style.pressedContainer, "$variant")
                assertEquals(1f, style.pressedContentAlpha, "$variant")
            }
        }
    }

    @Test
    fun fr14_a_material_is_acrylic_over_the_surface_colour_and_opaque_without_it() {
        for (system in listOf(light, dark)) {
            for (role in MaterialRole.entries) {
                val acrylic = system.material(role)
                assertTrue(acrylic is SurfaceMaterial.Glass, "$role is not acrylic")
                assertEquals(system.color(ColorRole.Surface), acrylic.tint)
                assertEquals(1f, acrylic.fallback.alpha, "$role is see-through where nothing can blur")
            }
        }
    }

    @Test
    fun fr14_a_press_is_quicker_than_the_release_that_follows_it() {
        for (system in listOf(light, dark)) {
            assertTrue(system.rules.motion.pressMillis > 0)
            assertTrue(
                system.rules.motion.releaseMillis > system.rules.motion.pressMillis,
                "pressing should feel immediate, settling back is allowed to be seen",
            )
        }
    }

    @Test
    fun fr22_2_neutral_button_tiers_carry_no_accent() {
        for (system in listOf(light, dark)) {
            val accent = system.color(ColorRole.Primary)
            for (variant in listOf(ButtonVariant.Neutral, ButtonVariant.NeutralSecondary)) {
                val style = system.button(variant)
                val paints = mapOf(
                    "container" to style.container,
                    "pressed container" to style.pressedContainer,
                    "ink" to style.content,
                    "line" to style.borderColor,
                    "pressed line" to style.pressedBorderColor,
                )
                for ((name, paint) in paints) {
                    assertNotEquals(
                        accent,
                        paint,
                        "the $variant button's $name is the accent in the ${if (system.isDark) "dark" else "light"} scheme",
                    )
                }
            }
        }
    }
}

internal fun Color.relativeLightness(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

private fun DesignSystem.button(variant: ButtonVariant): ButtonStyle = rules.button(variant, SystemTheme(this))

private fun DesignSystem.raise(height: Dp, tinted: Boolean = true): Modifier =
    rules.elevation(Modifier, height, RectangleShape, SystemTheme(this), tinted)

private fun DesignSystem.material(role: MaterialRole): SurfaceMaterial = rules.material(role, SystemTheme(this))
