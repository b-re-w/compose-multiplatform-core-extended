package org.thisisthepy.compose.adaptive

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.test.assertTrue
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.DesignTheme
import org.thisisthepy.compose.designsystem.HostPlatform
import org.thisisthepy.compose.designsystem.SystemTheme
import org.thisisthepy.compose.designsystem.WidthClass

/** The theme of one system as an application on [platform] gets it, with nothing replaced. */
internal fun theme(
    system: DesignSystemId,
    dark: Boolean = false,
    platform: HostPlatform = HostPlatform.MacOs,
    widthClass: WidthClass = WidthClass.Compact,
    windowBackdrop: Boolean = false,
    applicationColor: (ColorRole) -> Color? = { null },
): DesignTheme = SystemTheme(
    system = system.resolve(dark),
    platform = platform,
    windowBackdrop = windowBackdrop,
    widthClassOf = { widthClass },
    applicationColor = applicationColor,
)

internal fun assertDistinct(shapes: Map<DesignSystemId, List<Any>>, what: String) {
    val systems = shapes.keys.toList()
    for (i in systems.indices) {
        for (j in i + 1 until systems.size) {
            assertTrue(
                shapes[systems[i]] != shapes[systems[j]],
                "${systems[i]} and ${systems[j]} give $what the same shape: " +
                    "${shapes[systems[i]]}",
            )
        }
    }
}

/** The corner this shape would round a square of [size] to, in dp. */
internal fun cornerRadius(shape: Shape, size: Dp): Float {
    val rounded = shape as? RoundedCornerShape ?: return 0f
    return rounded.topStart.toPx(Size(size.value, size.value), Density(1f))
}

/** The corner this shape would round a [width] by [height] rectangle to, in dp. */
internal fun cornerRadius(shape: Shape, width: Dp, height: Dp): Float {
    val rounded = shape as? RoundedCornerShape ?: return 0f
    return rounded.topStart.toPx(Size(width.value, height.value), Density(1f))
}
