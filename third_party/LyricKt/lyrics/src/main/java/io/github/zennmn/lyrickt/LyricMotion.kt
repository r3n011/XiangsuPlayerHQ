package io.github.zennmn.lyrickt

import kotlin.math.exp

/** Host typography and common render interpolation helpers. */
internal object LyricMotion {
    const val staticMainSp = 20f
    const val staticBackgroundSp = 16f
    const val staticAnnotationSp = 15f
    const val staticBackgroundAnnotationSp = 13f
    const val staticCreditsSp = 14f
    const val staticAnnotationColor = 0x99ebebf5.toInt()
    const val staticBackgroundAnnotationColor = 0x73ebebf5
    const val staticAnnotationTrackingEm = -32f / 2048f
    const val staticAnnotationMarginDp = 4f
    const val staticBackgroundAnnotationMarginDp = 3f
    const val staticMainAlpha = 224
    const val staticBackgroundAlpha = 153
    const val karaokeMainSp = 34f
    const val karaokeContentInsetDp = 32f
    const val karaokeRowTopPaddingDp = 2f
    const val karaokeRowBottomPaddingDp = 10f
    const val backgroundSp = 22f
    const val karaokePronunciationSp = 20f
    const val backgroundPronunciationSp = 14f
    const val pronunciationRowPaddingDp = 8f
    const val secondaryTextAlpha = 115 // Player credits and attribution, not karaoke translation masks.
    const val mainAnnotationTrackingEm = -46f / 2048f
    const val backgroundAnnotationTrackingEm = -22f / 2048f
    const val karaokeTranslationSp = 20f
    const val backgroundTranslationSp = 14f
    const val karaokeTranslationMarginDp = 10f
    const val backgroundTranslationMarginDp = 2f
    const val normalScale = .97f

    /** Retarget from the displayed value, including while a delayed exit is waiting. */
    class Transition(private val riseTimeConstantMs: Int = 0) {
        private var from = 0f
        var target = 0f
            private set
        var start = 0L
            private set
        private var duration = 0L

        fun sample(now: Long): Float {
            if (!moving(now)) return target
            if (now <= start) return from
            if (riseTimeConstantMs > 0 && target > from) {
                // Closed form of MelismaKit's exponential approach. Sampling a
                // skipped frame or reversing a fade preserves the same curve.
                return target - (target - from) * exp((start - now).toDouble() / riseTimeConstantMs).toFloat()
            }
            val t = fraction(now - start, duration)
            return from + (target - from) * AmllWordMotion.rowEase(t)
        }

        fun snap(value: Float) {
            from = value
            target = value
            duration = 0L
        }

        fun set(value: Float, now: Long, durationMs: Long, delayMs: Long = 0L): Boolean {
            if (target == value) return false
            from = sample(now)
            target = value
            start = now + delayMs
            duration = durationMs
            return true
        }

        fun settledAt(value: Float) = from == value && target == value

        fun moving(now: Long) = duration > 0L && from != target && now < start + duration
    }

    /** Once the last word ends, every vertical offset in that voice settles together. */
    fun remainingLift(elapsed: Long, cadence: Double): Float {
        if (elapsed <= 0L) return 1f
        val duration = 2_400.0 * cadence
        if (elapsed >= duration) return 0f
        return 1f - AmllWordMotion.rowEase((elapsed / duration).toFloat())
    }

    fun fraction(elapsed: Long, duration: Long): Float =
        if (duration <= 0) { if (elapsed >= 0) 1f else 0f } else (elapsed.toFloat() / duration).coerceIn(0f, 1f)
}
