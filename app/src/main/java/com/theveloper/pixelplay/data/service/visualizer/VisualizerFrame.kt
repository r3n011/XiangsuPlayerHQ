package com.theveloper.pixelplay.data.service.visualizer

/** Number of frequency bands the visualizer draws. */
const val VISUALIZER_BANDS = AudioVisualizer.BANDS

/** What one moment of the music looks like. Everything runs from 0 to 1. */
class VisualizerFrame {
    val bands = FloatArray(VISUALIZER_BANDS)
    var level = 0f
    var beats = 0
    var beatStrength = 0f

    fun silence() {
        bands.fill(0f)
        level = 0f
        beatStrength = 0f
    }
}

/**
 * Adapts the app's existing 25-band AudioVisualizer FFT into the frame shape expected by the
 * upstream visualizer motion/painter, including simple bass beat detection.
 */
class LocalVisualizerSignal {
    val frame = VisualizerFrame()
    private var beatCooldown = 0f
    private var bassAverage = 0f
    private var previousBass = 0f

    fun sample(levels: FloatArray, seconds: Float): VisualizerFrame {
        val count = minOf(VISUALIZER_BANDS, levels.size)
        var sum = 0f
        var bass = 0f
        for (i in 0 until VISUALIZER_BANDS) {
            val v = if (i < count) levels[i].coerceIn(0f, 1f) else 0f
            frame.bands[i] = v
            sum += v
            if (i < 5) bass += v
        }
        frame.level = if (count > 0) (sum / count).coerceIn(0f, 1f) else 0f
        bass /= 5f
        bassAverage = bassAverage * 0.85f + bass * 0.15f
        beatCooldown = (beatCooldown - seconds.coerceAtLeast(0f)).coerceAtLeast(0f)
        if (bass > 0.66f && bass > previousBass * 1.18f && bass > bassAverage * 1.25f && beatCooldown <= 0f) {
            frame.beats++
            frame.beatStrength = ((bass - 0.5f) * 1.6f).coerceIn(0.25f, 1f)
            beatCooldown = 0.24f
        }
        previousBass = bass
        return frame
    }

    fun silence(): VisualizerFrame {
        frame.silence()
        return frame
    }
}
