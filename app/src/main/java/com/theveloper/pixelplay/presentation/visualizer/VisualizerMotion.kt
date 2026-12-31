package com.theveloper.pixelplay.presentation.visualizer

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.theveloper.pixelplay.data.preferences.VisualizerPreferences
import com.theveloper.pixelplay.data.service.visualizer.VISUALIZER_BANDS
import com.theveloper.pixelplay.data.service.visualizer.VisualizerFrame
import kotlin.math.PI
import kotlin.math.exp

@Immutable
internal data class VisualizerPalette(val background: Int, val first: Int, val second: Int, val third: Int) {
    companion object {
        fun from(scheme: ColorScheme): VisualizerPalette {
            val isDark = scheme.surface.luminance() < 0.5f
            return VisualizerPalette(
                background = lerp(if (isDark) scheme.surface else scheme.inverseSurface, Color.Black, 0.45f).toArgb(),
                first = (if (isDark) scheme.primary else scheme.primaryContainer).toArgb(),
                second = (if (isDark) scheme.tertiary else scheme.tertiaryContainer).toArgb(),
                third = (if (isDark) scheme.secondary else scheme.secondaryContainer).toArgb()
            )
        }
    }
}

@Immutable
internal data class VisualizerResponse(
    val reactivity: Float,
    val reactToBeat: Boolean,
    val isCalm: Boolean
) {
    constructor(preferences: VisualizerPreferences, isCalm: Boolean) :
        this(preferences.reactivityPercent / 100f, preferences.reactToBeat, isCalm)
}

@Stable
internal class VisualizerMotion {
    val bands = FloatArray(VISUALIZER_BANDS)
    val slowBands = FloatArray(VISUALIZER_BANDS)
    var pulse = 0f
        private set
    var glow = 0f
        private set
    var time = 0f
        private set
    var travel = 0f
        private set
    var background = 0
        private set
    var first = 0
        private set
    var second = 0
        private set
    var third = 0
        private set

    private val frame = mutableIntStateOf(0)
    private var flow = 0f
    private var pulseGoal = 0f
    private var lastBeats = -1
    private var fadeFrom: VisualizerPalette? = null
    private var fadeTo: VisualizerPalette? = null
    private var fadeProgress = 1f

    fun observe() {
        frame.intValue
    }

    fun setPalette(palette: VisualizerPalette) {
        if (palette == fadeTo) return
        if (fadeTo == null) {
            fadeProgress = 1f
            fadeFrom = palette
        } else {
            fadeFrom = VisualizerPalette(background, first, second, third)
            fadeProgress = 0f
        }
        fadeTo = palette
        applyPalette()
    }

    fun advance(signal: VisualizerFrame?, response: VisualizerResponse, seconds: Float): Boolean {
        val isCalm = response.isCalm
        val attack = share(seconds, if (isCalm) 0.7f else 0.035f)
        val decay = share(seconds, if (isCalm) 1.2f else 0.2f)
        val slow = share(seconds, if (isCalm) 1.4f else 0.45f)
        val reach = response.reactivity * if (isCalm) 0.5f else 1f

        var highest = 0f
        for (i in bands.indices) {
            val goal = if (signal == null) 0f else (signal.bands[i] * reach).coerceAtMost(1f)
            bands[i] += (goal - bands[i]) * if (goal > bands[i]) attack else decay
            slowBands[i] += (goal - slowBands[i]) * slow
            highest = maxOf(highest, bands[i], slowBands[i])
        }

        val level = if (signal == null) 0f else (signal.level * reach).coerceAtMost(1f)
        val maxGlowStep = seconds * MAX_GLOW_CHANGE_PER_SECOND
        glow += ((level - glow) * slow).coerceIn(-maxGlowStep, maxGlowStep)

        if (signal != null) {
            if (lastBeats >= 0 && signal.beats != lastBeats && response.reactToBeat && !isCalm) {
                pulseGoal = (signal.beatStrength * response.reactivity).coerceAtMost(1f)
            }
            lastBeats = signal.beats
        }
        pulse += (pulseGoal - pulse) * share(seconds, 0.05f)
        pulseGoal *= 1f - share(seconds, 0.22f)

        flow += ((if (signal == null) 0f else 1f) - flow) * share(seconds, 0.5f)
        val pace = flow * if (isCalm) 0.3f else 1f
        time = (time + seconds * pace) % TIME_PERIOD
        travel = (travel + seconds * pace * (0.05f + 0.15f * glow)) % TRAVEL_PERIOD

        if (fadeProgress < 1f) {
            fadeProgress = (fadeProgress + seconds / PALETTE_FADE_SECONDS).coerceAtMost(1f)
            applyPalette()
        }

        val isResting = signal == null && fadeProgress >= 1f &&
            highest < RESTING && glow < RESTING && pulse < RESTING && flow < RESTING
        if (isResting) {
            bands.fill(0f)
            slowBands.fill(0f)
            glow = 0f
            pulse = 0f
            pulseGoal = 0f
            flow = 0f
        }
        frame.intValue++
        return !isResting
    }

    private fun applyPalette() {
        val from = fadeFrom ?: return
        val to = fadeTo ?: return
        background = mixArgb(from.background, to.background, fadeProgress)
        first = mixArgb(from.first, to.first, fadeProgress)
        second = mixArgb(from.second, to.second, fadeProgress)
        third = mixArgb(from.third, to.third, fadeProgress)
    }

    private fun share(seconds: Float, timeConstant: Float): Float = 1f - exp(-seconds / timeConstant)

    companion object {
        const val MAX_GLOW_CHANGE_PER_SECOND = 0.8f
        const val TIME_PERIOD = (200 * PI).toFloat()
        const val TRAVEL_PERIOD = 20f
        private const val PALETTE_FADE_SECONDS = 0.8f
        private const val RESTING = 0.003f
    }
}

internal fun mixArgb(from: Int, to: Int, share: Float): Int {
    val s = (share.coerceIn(0f, 1f) * 256f).toInt()
    val a = (from ushr 24) + (((to ushr 24) - (from ushr 24)) * s shr 8)
    val r = (from shr 16 and 0xFF) + (((to shr 16 and 0xFF) - (from shr 16 and 0xFF)) * s shr 8)
    val g = (from shr 8 and 0xFF) + (((to shr 8 and 0xFF) - (from shr 8 and 0xFF)) * s shr 8)
    val b = (from and 0xFF) + (((to and 0xFF) - (from and 0xFF)) * s shr 8)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

internal fun Int.withAlpha(alpha: Float): Int =
    (this and 0xFFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24)
