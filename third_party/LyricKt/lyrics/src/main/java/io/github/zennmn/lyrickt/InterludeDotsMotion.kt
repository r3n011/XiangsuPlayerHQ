package io.github.zennmn.lyrickt

import android.view.animation.PathInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val DOT_COUNT = 3L

private const val DOT3_TRAILING_MS = 750L
private const val EXIT_PHASE1_MS = 750L
private const val EXIT_PHASE2_MS = 250L
private const val EXIT_TOTAL_MS = EXIT_PHASE1_MS + EXIT_PHASE2_MS
private const val EXIT_FADE_MS = 250L
private const val DISMISS_FADE_MS = 150L
private const val ENTER_HOLD_MS = 500L
private const val ENTER_FADE_MS = 180L
private const val DOT_ENTER_FADE_MS = 750L
private const val DOT_ENTER_STAGGER_MS = 80L
private const val DOT_ENTER_TOTAL_MS =
    (DOT_COUNT - 1) * DOT_ENTER_STAGGER_MS + DOT_ENTER_FADE_MS
private const val BREATHE_BASE_PERIOD_MS = 4_000.0
private const val FALLBACK_HOLD_MS = 3_000L
private const val BREATHE_MAX_SCALE = 1.25f
private const val BREATHE_MIN_SCALE = .4f
private const val DOT_INACTIVE_OPACITY = .2f
private const val DOT_ACTIVE_OPACITY = .9f
private val exitFade = PathInterpolator(.43f, .08f, .83f, .31f)

/**
 * Faithful port of AMLL's interlude-dots state machine.
 *
 * The view consumes one reusable snapshot per frame, so playback does not
 * allocate three opacities and a frame object on every draw.
 */
internal class InterludeDotsEvaluator {
    var isActive = false
        private set
    var opacity = 0f
        private set
    var scale = 1f
        private set
    val dotOpacities = FloatArray(3)

    fun evaluate(
        interlude: LyricTimeline.Interlude?,
        position: Long,
        anchorTime: Long,
        reduceMotion: Boolean,
        seekAnchorMs: Long?,
    ) {
        if (interlude == null) {
            hide()
            return
        }

        val delay = if (reduceMotion) {
            0L
        } else if (seekAnchorMs != null || interlude.previousLineIndex >= 0) {
            ENTER_HOLD_MS
        } else {
            0L
        }
        val remaining = (interlude.end - anchorTime).coerceAtLeast(0L)
        val body = remaining - delay - EXIT_TOTAL_MS
        if (body < DOT_ENTER_TOTAL_MS) {
            hide()
            return
        }

        val elapsed = position - anchorTime
        val bodyEnd = delay + body
        val totalEnd = bodyEnd + EXIT_TOTAL_MS
        if (elapsed !in 0L until totalEnd) {
            hide()
            return
        }
        if (reduceMotion) {
            isActive = true
            opacity = 1f
            scale = 1f
            dotOpacities.fill(1f)
            return
        }
        if (elapsed < delay) {
            isActive = true
            opacity = 0f
            scale = 1f
            dotOpacities.fill(0f)
            return
        }

        val internalMs = elapsed - delay
        val fallback = body < FALLBACK_HOLD_MS
        val cycles = maxOf(1L, floor(body / BREATHE_BASE_PERIOD_MS.toDouble()).toLong())
        val period = body.toDouble() / cycles
        val segment = ((body + DOT3_TRAILING_MS) / DOT_COUNT.toDouble()).roundToInt()
            .coerceAtLeast(1)
        val dot3Duration = (body - segment * 2L).coerceAtLeast(1L)
        val dot3Target = if (fallback) 1f else (dot3Duration.toFloat() / segment).coerceIn(0f, 1f)
        isActive = true

        if (elapsed >= bodyEnd) {
            val exit = elapsed - bodyEnd
            val fade = fraction(exit - (EXIT_TOTAL_MS - EXIT_FADE_MS), EXIT_FADE_MS)
            opacity = enterOpacity(internalMs) * (1f - exitFade.getInterpolation(fade))
            scale = if (exit < EXIT_PHASE1_MS) {
                1f + exitPhase1.getInterpolation(fraction(exit, EXIT_PHASE1_MS)) *
                    (BREATHE_MAX_SCALE - 1f)
            } else {
                BREATHE_MAX_SCALE - exitPhase2.getInterpolation(
                    fraction(exit - EXIT_PHASE1_MS, EXIT_PHASE2_MS),
                ) * (BREATHE_MAX_SCALE - BREATHE_MIN_SCALE)
            }
            val trailing = fraction(exit, DOT3_TRAILING_MS)
            writeOpacities(
                internalMs,
                1f,
                1f,
                dot3Target + (1f - dot3Target) * trailing,
            )
            return
        }

        opacity = enterOpacity(internalMs)
        if (fallback) {
            scale = 1f
            writeOpacities(internalMs, 1f, 1f, 1f)
            return
        }

        val cycle = ((internalMs % period) / period).toFloat()
        val progress = breathingProgress(cycle)
        scale = if (progress <= .5) {
            1f + (progress / .5f) * (BREATHE_MAX_SCALE - 1f)
        } else {
            BREATHE_MAX_SCALE - ((progress - .5f) / .5f) * (BREATHE_MAX_SCALE - 1f)
        }
        writeOpacities(
            internalMs,
            computeFraction(0L, segment.toLong(), internalMs, 1f),
            computeFraction(segment.toLong(), segment.toLong(), internalMs, 1f),
            computeFraction(segment * 2L, dot3Duration, internalMs, dot3Target),
        )
    }

    private fun writeOpacities(
        internalMs: Long,
        first: Float,
        second: Float,
        third: Float,
    ) {
        dotOpacities[0] = dotOpacity(first) * dotEnterAlpha(0, internalMs)
        dotOpacities[1] = dotOpacity(second) * dotEnterAlpha(1, internalMs)
        dotOpacities[2] = dotOpacity(third) * dotEnterAlpha(2, internalMs)
    }

    private fun hide() {
        isActive = false
        opacity = 0f
        scale = 1f
        dotOpacities.fill(0f)
    }

    private fun computeFraction(
        startDelay: Long,
        duration: Long,
        internalMs: Long,
        target: Float,
    ): Float {
        if (internalMs <= startDelay) return 0f
        val local = (internalMs - startDelay).toFloat() / duration
        return lighting.getInterpolation(local.coerceIn(0f, 1f)) * target
    }

    private fun enterOpacity(internalMs: Long): Float =
        enterFade.getInterpolation(fraction(internalMs, ENTER_FADE_MS))

    private fun dotEnterAlpha(index: Int, internalMs: Long): Float {
        val t = fraction(internalMs - index * DOT_ENTER_STAGGER_MS, DOT_ENTER_FADE_MS)
        return t * t
    }

    private companion object {
        val lighting = PathInterpolator(.56f, .01f, .45f, 1f)
        val enterFade = PathInterpolator(.59f, .02f, .07f, 1f)
        val exitPhase1 = PathInterpolator(.14f, .06f, .25f, 1f)
        val exitPhase2 = PathInterpolator(.29f, .03f, 1f, .38f)
        fun dotOpacity(fraction: Float): Float =
            DOT_INACTIVE_OPACITY +
                (DOT_ACTIVE_OPACITY - DOT_INACTIVE_OPACITY) * fraction.coerceIn(0f, 1f)

        fun fraction(elapsed: Long, duration: Long): Float =
            if (duration <= 0L) {
                if (elapsed >= 0L) 1f else 0f
            } else {
                (elapsed.toFloat() / duration).coerceIn(0f, 1f)
            }

        fun breathingProgress(t: Float): Float {
            if (t <= 0f) return 0f
            if (t >= 1f) return 1f
            val angle = 4.0 * PI * t
            val sine = sin(angle)
            val cosine = cos(angle)
            return (t - .084 * sine + .008 * (1.0 - cosine) + .0046 * sine * (cosine - sine)).toFloat()
        }
    }
}

/**
 * AMLL's abrupt dismissal multiplier. The host keeps the capture timestamp
 * and screen position, then multiplies the frozen dots snapshot by this
 * factor for 150ms.
 */
internal fun interludeDismissalAlpha(elapsedMs: Long): Float {
    if (elapsedMs <= 0L) return 1f
    if (elapsedMs >= DISMISS_FADE_MS) return 0f
    return 1f - exitFade.getInterpolation(elapsedMs.toFloat() / DISMISS_FADE_MS)
}

/**
 * Returns whether AMLL would have enough remaining time for both the dot
 * entrance and its 1000ms tail. A seek anchor always gets the 500ms hold,
 * matching AMLL's resetInterlude path.
 *
 * The caller can use this before inserting the interlude row. When this is
 * false, its existing neighboring lyric keeps the focus slot.
 */
internal fun canShowInterludeDots(
    gap: LyricTimeline.Interlude,
    seekAnchorMs: Long? = null,
): Boolean {
    val anchor = seekAnchorMs ?: gap.start
    val delay = if (seekAnchorMs != null || gap.previousLineIndex >= 0) ENTER_HOLD_MS else 0L
    return gap.end - anchor - delay - EXIT_TOTAL_MS >= DOT_ENTER_TOTAL_MS
}

internal data class InterludeDotsGeometry(
    val centers: FloatArray,
    val centerY: Float,
    val radius: Float,
    val pivotX: Float,
)

/**
 * The AMLL interlude slot is the dot box's border-box height plus the
 * layout calculator's outer margins. CSS gives each boundary .4em of
 * padding and .4em of margin around a clamp(.5em, 1vh, 3em) content box.
 */
internal fun interludeSlotHeight(fontPx: Float, viewportHeightPx: Float): Float =
    (viewportHeightPx * .01f).coerceIn(fontPx * .5f, fontPx * 3f) + fontPx * 1.6f

/** In AMLL the dot box and lyric wrapper both use the same horizontal padding. */
internal fun interludeDotsGeometry(
    widthPx: Float,
    viewportHeightPx: Float,
    fontPx: Float,
    lyricInsetPx: Float,
    rightAligned: Boolean,
): InterludeDotsGeometry {
    val radius = fontPx * .15f
    val diameter = radius * 2f
    val gap = fontPx * .18f
    val inset = lyricInsetPx.coerceIn(0f, (widthPx - diameter * DOT_COUNT - gap * (DOT_COUNT - 1)).coerceAtLeast(0f))
    val leftDot = if (rightAligned) widthPx - inset - diameter * DOT_COUNT - gap * (DOT_COUNT - 1) else inset
    val centers = FloatArray(DOT_COUNT.toInt()) { index ->
        leftDot + radius + index * (diameter + gap)
    }
    return InterludeDotsGeometry(
        centers = centers,
        centerY = interludeSlotHeight(fontPx, viewportHeightPx) * .5f,
        radius = radius,
        pivotX = centers[1],
    )
}
