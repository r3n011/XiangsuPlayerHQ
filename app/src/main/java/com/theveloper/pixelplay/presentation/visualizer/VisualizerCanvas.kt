package com.theveloper.pixelplay.presentation.visualizer

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.preferences.VisualizerStyle
import com.theveloper.pixelplay.data.service.visualizer.VisualizerFrame

private const val MAX_STEP_SECONDS = 0.1f

@get:StringRes
internal val VisualizerStyle.labelRes: Int
    get() = when (this) {
        VisualizerStyle.BARS -> R.string.visualizer_style_bars
        VisualizerStyle.WAVE -> R.string.visualizer_style_wave
        VisualizerStyle.RING -> R.string.visualizer_style_ring
        VisualizerStyle.AURORA -> R.string.visualizer_style_aurora
        VisualizerStyle.PARTICLES -> R.string.visualizer_style_particles
        VisualizerStyle.SHAPES -> R.string.visualizer_style_shapes
    }

@Composable
internal fun VisualizerCanvas(
    style: VisualizerStyle,
    motion: VisualizerMotion,
    modifier: Modifier = Modifier,
    coverRadius: Dp = 0.dp
) {
    val painter = remember { VisualizerPainter() }
    Spacer(
        modifier = modifier
            .clipToBounds()
            .drawBehind {
                motion.observe()
                with(painter) { draw(style, motion, coverRadius.toPx()) }
            }
    )
}

@Composable
internal fun rememberVisualizerMotion(
    palette: VisualizerPalette,
    response: VisualizerResponse,
    isPlaying: Boolean,
    signal: (seconds: Float) -> VisualizerFrame
): VisualizerMotion {
    val motion = remember { VisualizerMotion().apply { setPalette(palette) } }
    LaunchedEffect(motion, palette, response, isPlaying, signal) {
        motion.setPalette(palette)
        var previousNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                val seconds = if (previousNanos < 0L) {
                    0f
                } else {
                    ((frameNanos - previousNanos) / 1e9f).coerceAtMost(MAX_STEP_SECONDS)
                }
                previousNanos = frameNanos
                motion.advance(if (isPlaying) signal(seconds) else null, response, seconds)
            }
        }
    }
    return motion
}
