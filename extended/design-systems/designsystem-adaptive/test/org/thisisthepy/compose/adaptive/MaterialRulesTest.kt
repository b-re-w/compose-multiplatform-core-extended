package org.thisisthepy.compose.adaptive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.MaterialRole
import org.thisisthepy.compose.designsystem.SurfaceMaterial
import org.thisisthepy.compose.liquidglass.drawsAsGlass
import org.thisisthepy.compose.liquidglass.glassBlurRadius
import org.thisisthepy.compose.liquidglass.glassFill

/**
 * The same declaration, answered by each system in its own terms: a screen says what a surface
 * is made of and never how much to blur, because four of the seven systems do not blur.
 */
class MaterialRulesTest {

    @Test
    fun fr23_the_same_material_gives_a_different_fill_in_each_system() {
        val fills = themes().map { (_, theme) ->
            glassFill(
                material = theme.rules.material(MaterialRole.Regular, theme),
                reduceTransparency = false,
                blurAvailable = true,
            )
        }
        assertEquals(
            fills.size,
            fills.toSet().size,
            "two systems painted the same pixels: ${DesignSystemId.entries.zip(fills)}",
        )
    }

    @Test
    fun fr23_thickness_separates_a_surface_further_from_its_page() {
        for ((_, theme) in themes()) {
            val radii = MaterialRole.entries.map {
                glassBlurRadius(theme.rules.material(it, theme), false, true).value
            }
            // Either the system blurs, and thickness is more blur, or it does not blur at
            // all and every role answers zero. What it must not do is disagree with
            // itself about which of those it is.
            assertTrue(radii == radii.sorted(), "thickness ran backwards")
        }
    }

    @Test
    fun fr23_a_surface_that_cannot_blur_falls_back_to_an_opaque_fill() {
        for ((system, theme) in themes()) {
            val material = theme.rules.material(MaterialRole.Regular, theme)
            val fallback = glassFill(material, reduceTransparency = true, blurAvailable = true)
            assertEquals(1f, fallback.alpha, "$system left a see-through fallback")
            assertEquals(
                0f,
                glassBlurRadius(material, reduceTransparency = true, blurAvailable = true).value,
                "$system kept paying for a blur nobody can see",
            )
        }
        assertTrue(!drawsAsGlass(reduceTransparency = true, blurAvailable = true))
        assertTrue(!drawsAsGlass(reduceTransparency = false, blurAvailable = false))
    }

    @Test
    fun fr23_the_systems_that_have_translucency_use_it_and_the_others_do_not() {
        // Three do: both Apple systems, and Windows, whose acrylic predates them. The
        // GNOME and KDE panels are opaque, and Material 3 raises and tints instead.
        val translucent = setOf(
            DesignSystemId.LiquidGlass,
            DesignSystemId.Cupertino,
            DesignSystemId.Fluent,
        )
        for ((system, theme) in themes()) {
            val material = theme.rules.material(MaterialRole.Regular, theme)
            assertEquals(
                system in translucent,
                material is SurfaceMaterial.Glass,
                "$system answered with the wrong kind of material",
            )
        }
    }

    @Test
    fun fr23_an_opaque_material_stays_between_the_systems_own_two_colours() {
        val theme = theme(DesignSystemId.Gnome)
        val surface = theme.color(ColorRole.Surface)
        val variant = theme.color(ColorRole.SurfaceVariant)
        for (role in MaterialRole.entries) {
            val fill = (theme.rules.material(role, theme) as SurfaceMaterial.Opaque).color
            assertTrue(between(fill.red, surface.red, variant.red))
            assertTrue(between(fill.green, surface.green, variant.green))
            assertTrue(between(fill.blue, surface.blue, variant.blue))
        }
    }

    private fun themes() = DesignSystemId.entries.map { it to theme(it) }

    private fun between(value: Float, first: Float, second: Float): Boolean =
        value >= minOf(first, second) - TOLERANCE && value <= maxOf(first, second) + TOLERANCE
}

private const val TOLERANCE = 0.001f
