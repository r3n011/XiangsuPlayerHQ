package io.github.zennmn.lyrickt

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * AMLL word timing and emphasis using the same animation curves as Music+.
 *
 * These functions operate in media time and CSS-em units. The renderer still
 * decides whether a line is active, paused, or released.
 */
internal object AmllWordMotion {
    const val FRAME_QUANTITY = 32
    const val LINE_ENTER_MS = 200L
    const val LINE_EXIT_DELAY_MS = 80L
    const val LINE_EXIT_MS = 150L
    const val BLUR_EXIT_DELAY_MS = 200L
    const val BLUR_TRANSITION_MS = 420L

    data class NormalFloat(
        val progress: Float,
        val translateYEm: Float,
    )

    data class EmphasisTiming(
        val amount: Float,
        val blur: Float,
        val durationMs: Double,
        val floatDurationMs: Double,
        val wordDelayMs: Double,
        val spacingMs: Double,
        val anchorCharCount: Int,
    ) {
        // Set the gain once per note. Using the instantaneous alpha here
        // would light the tail of a strong note again as it fades.
        private val peakGain: Float
        private val backdropDimming: Float

        init {
            val weak = (1f - blur / .60f).coerceAtLeast(0f)
            val basePeak = blur + .25f * weak * weak
            // Taper the extra halo opacity to zero at the three-second blur (.5).
            // Keep the original blur for the AMLL pulse, its radius and HDR gain.
            val relativeBlur = blur / .50f
            val peak = basePeak + .15f * (1f - relativeBlur * relativeBlur).coerceAtLeast(0f)
            peakGain = if (blur > 0f) peak / blur else 1f
            val compression = 1.5f * peak * (1f + peak)
            backdropDimming = compression / (1f + compression)
        }

        fun glowGain(luminance: Float): Float {
            val t = ((luminance - .22f) / .43f).coerceIn(0f, 1f)
            return peakGain * (1f - backdropDimming * t * t * (3f - 2f * t))
        }

        /** Multiply the same AMLL pulse by this gain to get linear light above SDR white. */
        fun hdrGain(luminance: Float, headroom: Float): Float {
            if (headroom <= 1f || blur <= 0f) return 0f
            // Keep mid-tone artwork from suppressing the pulse. Still reach zero
            // on bright backgrounds at the same threshold as before.
            val light = ((luminance - .34f) / .36f).coerceIn(0f, 1f)
            val available = min(headroom, NativeLyricsView.MAX_HDR_HEADROOM) - 1f
            // One- and two-second notes use most of the available surplus, while
            // the longest notes retain the strongest crest.
            val peak = available * (.70f + .30f * sqrt(blur / .8f))
            return peak * (1f - light * light * (3f - 2f * light)) / blur
        }

        fun delayForCharacter(index: Int): Double = wordDelayMs + spacingMs * index
    }

    data class EmphasisSample(
        val progress: Float,
        val scale: Float,
        val translateXEm: Float,
        /** Glow animation's replace-composite translation; add [floatYEm]. */
        val translateYEm: Float,
        val glowRadiusEm: Float,
        val glowAlpha: Float,
        /** Additive float animation translation. */
        val floatYEm: Float,
    )

    /** CSS ease-out, used by ordinary word floats. */
    fun lineEaseOut(progress: Float): Float =
        cubicBezier(progress.coerceIn(0f, 1f), 0f, 0f, .58f, 1f)

    /** The default CSS ease curve, available to other row transitions. */
    fun rowEase(progress: Float): Float =
        cubicBezier(progress.coerceIn(0f, 1f), .25f, .1f, .25f, 1f)

    fun normalFloat(
        timeMs: Long,
        lineStartMs: Long,
        wordStartMs: Long,
        wordEndMs: Long,
        background: Boolean,
    ): NormalFloat = normalFloatAtCursor(
        lineElapsedMs = timeMs - lineStartMs,
        wordStartMs = wordStartMs,
        lineStartMs = lineStartMs,
        wordEndMs = wordEndMs,
        background = background,
    )

    /**
     * lineElapsedMs is the WAAPI currentTime on the line animation timeline,
     * not elapsed time from wordStartMs.
     */
    fun normalFloatAtCursor(
        lineElapsedMs: Long,
        wordStartMs: Long,
        lineStartMs: Long,
        wordEndMs: Long,
        background: Boolean,
    ): NormalFloat = normalFloatAt(
        sampleTimeMs = (lineStartMs + lineElapsedMs).toDouble(),
        wordStartMs = wordStartMs.toDouble(),
        wordEndMs = wordEndMs.toDouble(),
        background = background,
    )

    /**
     * Fractional-time entry point for mask crossing times. The duration has the
     * same one-second floor as AMLL's Web Animation.
     */
    fun normalFloatYEm(
        sampleTimeMs: Double,
        wordStartMs: Double,
        wordDurationMs: Double,
        background: Boolean,
    ): Float {
        val progress = ((sampleTimeMs - wordStartMs) / max(1_000.0, wordDurationMs)).toFloat()
        return -(if (background) .10f else .05f) * lineEaseOut(progress)
    }

    private fun normalFloatAt(
        sampleTimeMs: Double,
        wordStartMs: Double,
        wordEndMs: Double,
        background: Boolean,
    ): NormalFloat {
        val durationMs = max(1_000.0, wordEndMs - wordStartMs)
        val progress = ((sampleTimeMs - wordStartMs) / durationMs).coerceIn(0.0, 1.0)
        val amplitude = if (background) .10f else .05f
        return NormalFloat(
            progress = progress.toFloat(),
            translateYEm = -amplitude * lineEaseOut(progress.toFloat()),
        )
    }

    /**
     * AMLL returns ordinary floats by setting playbackRate=-1 from the current
     * line cursor. Emphasis floats use another animation id and keep running.
     */
    fun reverseNormalFloatCursor(releaseCursorMs: Long, elapsedSinceReleaseMs: Long): Long =
        (releaseCursorMs - elapsedSinceReleaseMs.coerceAtLeast(0L)).coerceAtLeast(0L)

    fun shouldEmphasize(text: String, durationMs: Long): Boolean {
        if (text.isBlank()) return false
        if (isAmllCjk(text)) return durationMs >= 1_000L
        val trimmedLength = text.trim().length
        return durationMs >= 1_000L && trimmedLength in 2..7
    }

    /**
     * AMLL applies this extra criterion while words still carry inline reading.
     * A multi-character CJK chunk is split for timing, so its whole-word duration
     * is reduced to a per-character duration before the one-second test.
     */
    fun shouldEmphasizeChunk(
        text: String,
        durationMs: Long,
        hasInlineReading: Boolean,
    ): Boolean {
        val unitCount = nonSpaceCodePointCount(text)
        if (!hasInlineReading || unitCount <= 1 || !isAmllCjk(text)) {
            return shouldEmphasize(text, durationMs)
        }
        return durationMs / unitCount >= 1_000L
    }

    /** Emphasis parameters for one merged word/chunk group. */
    fun emphasisTiming(
        wordStartMs: Long,
        wordEndMs: Long,
        lineStartMs: Long,
        characterCount: Int,
        rubyCharCount: Int,
        lastWord: Boolean,
        motionScale: Double = 1.0,
    ): EmphasisTiming {
        val delayMs = (wordStartMs - lineStartMs).coerceAtLeast(0L).toDouble()
        var durationMs = max(1_000L, wordEndMs - wordStartMs).toDouble()
        val anchorCount = if (rubyCharCount > 0) rubyCharCount else max(1, characterCount)

        var amount = durationMs / 2_000.0
        amount = if (amount > 1.0) sqrt(amount) else amount.pow(3.0)
        var blur = durationMs / 3_000.0
        blur = if (blur > 1.0) sqrt(blur) else blur.pow(3.0)
        amount *= .6
        blur *= .5

        if (lastWord) {
            amount *= 1.6
            blur *= 1.5
            durationMs *= 1.2
        }
        amount = min(1.2, amount)
        blur = min(.8, blur)

        // Keep the sung onset, peak strength and texture radius independent of
        // tempo. The attack changes less than the vertical motion's release.
        val pulse = durationMs * (1.0 + motionScale) * .5
        return EmphasisTiming(
            amount = amount.toFloat(),
            blur = blur.toFloat(),
            durationMs = pulse,
            floatDurationMs = durationMs * 1.4 * motionScale,
            wordDelayMs = delayMs,
            spacingMs = pulse / 2.5 / anchorCount,
            anchorCharCount = anchorCount,
        )
    }

    /**
     * Samples a character after its emphasis delay. lineElapsedMs is relative
     * to the lyric line and can also be a wall-clock cursor after a seek.
     */
    fun emphasis(
        lineElapsedMs: Double,
        timing: EmphasisTiming,
        characterIndex: Int,
        totalCharacters: Int,
        background: Boolean,
        liftTimeMs: Double = lineElapsedMs,
    ): EmphasisSample {
        val onset = timing.delayForCharacter(characterIndex)
        val wordElapsed = (lineElapsedMs - onset).coerceAtLeast(0.0)
        val progress = (wordElapsed / timing.durationMs).coerceIn(0.0, 1.0)
        val frame = progress * FRAME_QUANTITY
        val lower = frame.toInt()
        val upper = min(lower + 1, FRAME_QUANTITY)
        val fraction = frame - lower
        val eased = lerp(glowFrames[lower], glowFrames[upper], fraction)
        fun scaleAt(index: Int): Double =
            round((1.0 + glowFrames[index] * .1 * timing.amount) * 10_000.0) / 10_000.0

        // Pin only the vertical pose at release. The original AMLL pulse still drives
        // scale, horizontal expansion, halo radius and exposure through its own end.
        val rise = if (liftTimeMs == lineElapsedMs) wordElapsed else (liftTimeMs - onset).coerceAtLeast(0.0)
        val height = if (rise == wordElapsed) eased else sampleFrames(glowFrames, rise / timing.durationMs)
        val up = sampleFrames(floatFrames, rise / timing.floatDurationMs)

        return EmphasisSample(
            progress = progress.toFloat(),
            scale = lerp(scaleAt(lower), scaleAt(upper), fraction).toFloat(),
            translateXEm = (-eased * .03 * timing.amount * (totalCharacters / 2.0 - characterIndex)).toFloat(),
            translateYEm = (-height * .025 * timing.amount).toFloat(),
            glowRadiusEm = (min(.3, timing.blur * .3) * min(frame, 1.0)).toFloat(),
            glowAlpha = (eased * timing.blur).toFloat(),
            floatYEm = (if (background) 2.0 * up else up).toFloat(),
        )
    }

    private fun sampleFrames(frames: DoubleArray, progress: Double): Double {
        val frame = progress.coerceIn(0.0, 1.0) * FRAME_QUANTITY
        val first = frame.toInt()
        return lerp(frames[first], frames[min(first + 1, FRAME_QUANTITY)], frame - first)
    }

    /** Scalar cubic Bezier matching bezier-easing / CSS transitions. */
    fun cubicBezier(progress: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        require(x1 in 0f..1f && x2 in 0f..1f) { "bezier x values must be in [0, 1]" }
        val x = progress.toDouble()
        if (!(x > 0.0 && x < 1.0)) return x.coerceIn(0.0, 1.0).toFloat()
        if (x1 == y1 && x2 == y2) return x.toFloat()

        val a = (3.0 * x1 - 3.0 * x2 + 1.0) / 2.0
        val b = x2 - 2.0 * x1
        val c = x1.toDouble()
        val t = solveBezierParameter(x, a, b, c)
        val ay = 3.0 * y1 - 3.0 * y2 + 1.0
        val by = 3.0 * (y2 - 2.0 * y1)
        val cy = 3.0 * y1
        return (((ay * t + by) * t + cy) * t).toFloat()
    }

    // As in WAAPI, compute each whole keyframe once, then interpolate between them.
    private val glowFrames = DoubleArray(FRAME_QUANTITY + 1) { emphasisEasing(it / FRAME_QUANTITY.toDouble()) }
    private val floatFrames = DoubleArray(FRAME_QUANTITY + 1) {
        val x = it / FRAME_QUANTITY.toDouble()
        -(.05 * sin(x * Math.PI) + .05 * x)
    }

    private fun lerp(from: Double, to: Double, fraction: Double): Double = from + (to - from) * fraction

    private fun emphasisEasing(x: Double): Double {
        val bounded = x.coerceIn(0.0, 1.0)
        return if (bounded < .5) {
            cubicBezier((bounded / .5).toFloat(), .2f, .4f, .58f, 1f).toDouble()
        } else {
            1.0 - cubicBezier(((bounded - .5) / .5).toFloat(), .3f, 0f, .58f, 1f)
        }
    }

    /** Port of bezier-easing's stable cubic inverse. */
    private fun solveBezierParameter(x: Double, a: Double, b: Double, c: Double): Double {
        val j = 1.0 / max(c, sqrt(x))
        val k = x * j
        val l = k * j
        val s = c * j
        val q = b * l
        val m = s * s + q
        val h = -s * (s * s + 1.5 * q) - a * k * l
        val discriminant = h * h - m * m * m
        val v: Double
        if (m == 0.0 || discriminant > 1e-12 * h * h) {
            val root = sqrt(max(0.0, discriminant))
            val cubeRoot = -Math.cbrt(if (h < 0.0) h - root else h + root)
            v = if (abs(cubeRoot) < 1e-15) 0.0 else cubeRoot + m / cubeRoot
        } else {
            val r = sqrt(m)
            val cosine = (-h / (m * r)).coerceIn(-1.0, 1.0)
            v = 2.0 * r * cos(acos(cosine) / 3.0)
        }
        return min(1.0, k / (v + s))
    }

    fun isAmllCjk(text: String): Boolean {
        var hasNonSpace = false
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            index += Character.charCount(codePoint)
            if (isSpace(codePoint)) continue
            if (!isAmllCjk(codePoint)) return false
            hasNonSpace = true
        }
        return hasNonSpace
    }

    private fun nonSpaceCodePointCount(text: String): Int {
        var count = 0
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            index += Character.charCount(codePoint)
            if (!isSpace(codePoint)) count++
        }
        return count
    }

    private fun isSpace(codePoint: Int): Boolean =
        Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)

    fun isAmllCjk(codePoint: Int): Boolean =
        Character.isIdeographic(codePoint) || codePoint in 0x0800..0x9FFC
}
