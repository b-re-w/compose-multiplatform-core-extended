@file:OptIn(InternalComposeUiApi::class)

package org.thisisthepy.compose.liquidglass

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue
import org.thisisthepy.compose.designsystem.HostPlatform
import org.thisisthepy.compose.designsystem.SystemTheme
import org.thisisthepy.compose.designsystem.WidthClass

/** Measured on a real path, so it runs where the drawing library is loaded: the JVM. */
class SidebarCornerTest {

    // Every Compose window and off-screen scene does this for an application. This test draws
    // a path with neither.
    @BeforeTest
    fun registerSkia() = registerSkikoComposeImplementation()

    /**
     * The sidebar's corner, traced the way the reference was: how far in the outline is at
     * each of a few rows down from the panel's top edge.
     *
     * Measured along the reference's lit rim, those are fifteen, eleven, seven, three and
     * one points at one, two, four, eight and twelve rows down. The panel was cut to the
     * right radius and drawn as a superellipse squarer than the reference's, so it came in
     * seven, five, three, one and nothing: a corner that read as half the size it was.
     */
    @Test
    fun fr21_2_1_the_glass_sidebar_corner_is_the_reference_corner() {
        val glass = SystemTheme(LiquidGlassDesignSystem.Light, platform = HostPlatform.MacOs)
        val shape = glass.rules.navigation(WidthClass.Expanded, glass).stripShape
        val size = Size(230f, 844f)
        val outline = shape.createOutline(
            size,
            LayoutDirection.Ltr,
            Density(1f),
        ) as Outline.Generic
        val measure = PathMeasure()
        measure.setPath(outline.path, false)
        // The furthest right the outline reaches on a row, which near the top right corner
        // is how far in the corner has pulled it.
        fun inset(rowsDown: Float): Float {
            var furthest = 0f
            val steps = 20_000
            for (i in 0..steps) {
                val p = measure.getPosition(measure.length * i / steps)
                if (abs(p.y - rowsDown) < 0.35f && p.x > furthest) furthest = p.x
            }
            return size.width - furthest
        }
        val reference = listOf(1f to 15f, 2f to 11f, 4f to 7f, 8f to 3f, 12f to 1f)
        for ((rows, expected) in reference) {
            val actual = inset(rows)
            assertTrue(
                abs(actual - expected) <= 2f,
                "$rows rows down the sidebar's corner is $actual in where the reference's " +
                    "is $expected, so the corner reads as a different size",
            )
        }
    }
}
