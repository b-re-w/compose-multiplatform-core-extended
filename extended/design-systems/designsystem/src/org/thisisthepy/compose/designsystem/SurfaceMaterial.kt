package org.thisisthepy.compose.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/**
 * What a surface is made of.
 *
 * Most surfaces are a flat colour. Cupertino's are not: since iOS 26 they sample and blur
 * what is behind them and catch light along their edges.
 */
@Immutable
sealed interface SurfaceMaterial {

    /** A flat fill. What Material 3, Fluent and the Linux systems use. */
    @Immutable
    data class Opaque(val color: Color) : SurfaceMaterial

    /**
     * A translucent, blurred, edge-lit surface: Liquid Glass.
     *
     * The blur applies to content this application drew. Sampling the system background
     * behind the window is not something a Compose surface can do, so this describes a
     * real effect over app content rather than a claim about the desktop behind it.
     */
    @Immutable
    data class Glass(
        val tint: Color,
        val tintAlpha: Float,
        val blurRadius: Dp,
        /** The bright edge where light would catch the top of the surface. */
        val highlight: Color,
        /** The darker edge along the bottom, which gives the surface thickness. */
        val shade: Color,
        /**
         * The opaque colour to use instead when blur is unavailable or the reader asked
         * for reduced transparency. It has to meet contrast on its own.
         */
        val fallback: Color,
    ) : SurfaceMaterial
}
