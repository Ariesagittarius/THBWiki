package cc.thbwiki.reader.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect

/**
 * Wraps [Modifier.hazeEffect] on a dedicated backdrop layer so that software-canvas
 * frame captures (such as Microsoft Clarity's ~1fps AndroidComposeView.draw(PictureCanvas)
 * session-replay capture) never invoke HazeEffectNode.draw() with a non-hardware canvas.
 *
 * Without this guard, Haze 1.6.4 sees `nativeCanvas.isHardwareAccelerated == false` during
 * Clarity's capture pass, tears down `RenderEffectBlurEffect` in favor of async
 * `RenderScriptBlurEffect`, and causes the on-screen GPU Gaussian blur to vanish.
 *
 * IMPORTANT: Always apply this modifier to a dedicated backdrop-only Box (e.g.
 * `Box(Modifier.matchParentSize().clip(shape).claritySafeHazeBackdrop(...))`) behind
 * foreground icons/text so foreground content is still drawn normally during Clarity capture.
 */
fun Modifier.claritySafeHazeBackdrop(
    state: HazeState,
    style: HazeStyle,
    fallbackScrim: Color
): Modifier = this
    .drawWithContent {
        if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawContent()
        } else {
            drawRect(fallbackScrim)
        }
    }
    .hazeEffect(state = state, style = style)
