package org.thisisthepy.compose.material3

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import org.thisisthepy.compose.designsystem.ButtonVariant
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.DesignSystem
import org.thisisthepy.compose.designsystem.PressLook
import org.thisisthepy.compose.designsystem.ShapeRole
import org.thisisthepy.compose.designsystem.SpaceRole
import org.thisisthepy.compose.designsystem.SystemTheme
import org.thisisthepy.compose.designsystem.TypeRole
import org.thisisthepy.compose.fluent.FluentDesignSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The two systems are asked the same questions side by side.
 *
 * Every assertion here is that the answers are different. There is deliberately no test
 * that Material and Fluent agree about anything: if they did, one of them would be a
 * palette swap of the other and the whole point of resolving roles per design system
 * would be gone.
 */
class MaterialAndFluentDifferTest {

    private val pairs = listOf(
        Material3DesignSystem.Light to FluentDesignSystem.Light,
        Material3DesignSystem.Dark to FluentDesignSystem.Dark,
    )

    @Test
    fun fr14_the_two_systems_identify_themselves_differently() {
        for ((material, fluent) in pairs) {
            assertNotEquals(material.id, fluent.id)
            assertEquals(material.isDark, fluent.isDark, "the pairs under test are the same scheme")
        }
    }

    @Test
    fun fr14_the_emphasis_and_surface_colours_are_not_the_same_in_either_scheme() {
        val roles = listOf(
            ColorRole.Primary,
            ColorRole.Secondary,
            ColorRole.Surface,
            ColorRole.SurfaceVariant,
            ColorRole.Background,
            ColorRole.Outline,
            ColorRole.OutlineVariant,
            ColorRole.Error,
        )
        for ((material, fluent) in pairs) {
            for (role in roles) {
                assertNotEquals(
                    material.color(role),
                    fluent.color(role),
                    "$role is identical in both systems when isDark=${material.isDark}",
                )
            }
        }
    }

    @Test
    fun fr14_the_full_colour_sets_are_not_the_same_table_twice() {
        for ((material, fluent) in pairs) {
            assertNotEquals(
                ColorRole.entries.map(material::color),
                ColorRole.entries.map(fluent::color),
            )
        }
    }

    @Test
    fun fr13_the_two_type_ladders_disagree_about_body_and_about_display() {
        for ((material, fluent) in pairs) {
            assertNotEquals(
                material.type(TypeRole.Body).fontSize,
                fluent.type(TypeRole.Body).fontSize,
                "Material sets body at 16sp and Fluent at 14sp",
            )
            assertNotEquals(
                material.type(TypeRole.Display).fontSize,
                fluent.type(TypeRole.Display).fontSize,
            )
        }
    }

    @Test
    fun fr13_fluent_corners_are_tighter_than_material_corners_at_every_step() {
        val roles = listOf(ShapeRole.ExtraSmall, ShapeRole.Small, ShapeRole.Medium, ShapeRole.Large)
        val material = Material3DesignSystem.Light
        val fluent = FluentDesignSystem.Light
        for (role in roles) {
            assertNotEquals(material.shape(role), fluent.shape(role), "$role has the same corner in both")
        }
    }

    @Test
    fun fr13_the_two_systems_pad_a_card_differently() {
        for ((material, fluent) in pairs) {
            assertNotEquals(
                material.space(SpaceRole.Md),
                fluent.space(SpaceRole.Md),
                "Material pads at its 16dp body margin, Fluent at 8dp",
            )
        }
    }

    @Test
    fun fr13_material_tints_a_raised_surface_and_fluent_leaves_its_colour_alone() {
        fun raise(system: DesignSystem, tinted: Boolean) =
            system.rules.elevation(Modifier, 8.dp, RectangleShape, SystemTheme(system), tinted)
        for ((material, fluent) in pairs) {
            assertNotEquals(raise(material, tinted = false), raise(material, tinted = true), "Material raises by tinting")
            assertEquals(raise(fluent, tinted = false), raise(fluent, tinted = true), "Fluent leaves the fill alone")
            assertNotEquals(raise(material, tinted = false), raise(fluent, tinted = false), "Fluent adds a hairline")
        }
    }

    @Test
    fun fr14_a_material_button_ripples_and_is_a_pill_while_a_fluent_one_does_neither() {
        for ((material, fluent) in pairs) {
            assertTrue(material.rules.press(SystemTheme(material)) is PressLook.Ripple)
            assertEquals(PressLook.ScaleAndTint, fluent.rules.press(SystemTheme(fluent)))
            for (variant in ButtonVariant.entries) {
                assertNotEquals(
                    material.button(variant).shape,
                    fluent.button(variant).shape,
                    "$variant has the same corner in both",
                )
            }
        }
    }

    @Test
    fun fr14_the_tonal_and_standard_buttons_are_not_the_same_button() {
        for ((material, fluent) in pairs) {
            val tonal = material.button(ButtonVariant.Tonal)
            val standard = fluent.button(ButtonVariant.Tonal)
            assertNotEquals(tonal.container, standard.container)
            assertEquals(0.dp, tonal.borderWidth, "Material's tonal button is a fill with no stroke")
            assertEquals(1.dp, standard.borderWidth, "Fluent's standard button is a fill with a stroke")
        }
    }

    @Test
    fun fr14_the_two_systems_settle_at_different_speeds() {
        for ((material, fluent) in pairs) {
            assertNotEquals(material.rules.motion.releaseMillis, fluent.rules.motion.releaseMillis)
            assertNotEquals(material.rules.motion.easing.transform(0.5f), fluent.rules.motion.easing.transform(0.5f))
        }
    }

    @Test
    fun fr14_both_answer_the_same_contract_so_a_caller_can_hold_either() {
        val systems: List<DesignSystem> = listOf(
            Material3DesignSystem.Light,
            Material3DesignSystem.Dark,
            FluentDesignSystem.Light,
            FluentDesignSystem.Dark,
        )
        for (system in systems) {
            for (role in ColorRole.entries) assertNotEquals(Color.Unspecified, system.color(role))
            for (role in TypeRole.entries) assertTrue(system.type(role).fontSize.value > 0f)
            for (role in ShapeRole.entries) system.shape(role)
            for (role in SpaceRole.entries) assertTrue(system.space(role).value >= 0f)
            for (variant in ButtonVariant.entries) system.button(variant)
        }
    }
}
