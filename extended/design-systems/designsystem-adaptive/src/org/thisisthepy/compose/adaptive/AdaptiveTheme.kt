package org.thisisthepy.compose.adaptive

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.thisisthepy.compose.breeze.BreezeDesignSystem
import org.thisisthepy.compose.cupertino.CupertinoDesignSystem
import org.thisisthepy.compose.deepin.DeepinDesignSystem
import org.thisisthepy.compose.designsystem.DesignSystem
import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.LocalDesignTheme
import org.thisisthepy.compose.designsystem.SystemTheme
import org.thisisthepy.compose.designsystem.WidthClass
import org.thisisthepy.compose.fluent.FluentDesignSystem
import org.thisisthepy.compose.gnome.GnomeDesignSystem
import org.thisisthepy.compose.liquidglass.LiquidGlassDesignSystem
import org.thisisthepy.compose.material3.Material3DesignSystem

/** Resolves a Layer 1 [DesignSystem] instance for this [DesignSystemId] and colour scheme. */
fun DesignSystemId.resolve(darkTheme: Boolean): DesignSystem = when (this) {
    DesignSystemId.Material3 -> if (darkTheme) Material3DesignSystem.Dark else Material3DesignSystem.Light
    DesignSystemId.Cupertino -> if (darkTheme) CupertinoDesignSystem.Dark else CupertinoDesignSystem.Light
    DesignSystemId.Fluent -> if (darkTheme) FluentDesignSystem.Dark else FluentDesignSystem.Light
    DesignSystemId.Gnome -> GnomeDesignSystem.of(darkTheme)
    DesignSystemId.Breeze -> BreezeDesignSystem.of(darkTheme)
    DesignSystemId.Deepin -> DeepinDesignSystem.of(darkTheme)
    DesignSystemId.LiquidGlass -> LiquidGlassDesignSystem.of(darkTheme)
}

/** Returns the host platform's default [DesignSystem] for [darkTheme]. */
fun platformDesignSystem(darkTheme: Boolean): DesignSystem =
    platformDefaultDesignSystemId().resolve(darkTheme)

/**
 * Layer 2 entry point: installs a theme for [designSystem] into [LocalDesignTheme] and
 * configures the matching Layer 1 theme wrapper so adaptive components delegate to the active
 * system. The theme follows the window's width without being rebuilt.
 */
@Composable
fun AdaptiveTheme(
    designSystem: DesignSystem = platformDesignSystem(darkTheme = isSystemInDarkTheme()),
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val resolved = if (designSystem.isDark == darkTheme) {
        designSystem
    } else {
        designSystem.id.resolve(darkTheme)
    }
    val width = rememberUpdatedState(windowWidthClass())
    val theme = remember(resolved) {
        SystemTheme(resolved, platform = hostPlatform(), widthClassOf = { width.value })
    }
    CompositionLocalProvider(LocalDesignTheme provides theme) {
        if (resolved.id == DesignSystemId.Material3) {
            MaterialTheme(
                colorScheme = if (resolved.isDark) darkColorScheme() else lightColorScheme(),
                content = content,
            )
        } else {
            content()
        }
    }
}

/** How wide the window around this content is. */
@Composable
private fun windowWidthClass(): WidthClass {
    val width = LocalWindowInfo.current.containerSize.width
    return widthClassOf(with(LocalDensity.current) { width.toDp() })
}

/** The class a window of [width] belongs to: compact below 600 dp, medium below 840 dp. */
internal fun widthClassOf(width: Dp): WidthClass = when {
    width < 600.dp -> WidthClass.Compact
    width < 840.dp -> WidthClass.Medium
    else -> WidthClass.Expanded
}
