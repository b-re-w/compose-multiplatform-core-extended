@file:OptIn(InternalComposeUiApi::class)

package org.thisisthepy.compose.window.scene

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.ComposeScene
import kotlinx.coroutines.Dispatchers

/**
 * A recomposer for a scene a test makes itself. Since v1.13.0-rc01 a scene's recomposer is the
 * host's, and graphics and text reach Skia through a registry that the host fills, as
 * [ComposeWindow] does.
 */
internal fun sceneTestRecomposer(): FrameRecomposer {
    registerSkikoComposeImplementation()
    return FrameRecomposer(Dispatchers.Unconfined)
}

/** One frame as upstream draws one since v1.13.0-rc01: the recomposer's, layout, drawing. */
internal fun ComposeScene.renderFrame(recomposer: FrameRecomposer, canvas: Canvas, nanos: Long) {
    recomposer.performFrame(nanos)
    measureAndLayout()
    draw(canvas)
}
