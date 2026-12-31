package io.github.zennmn.lyrickt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Renders the AMLL three-dot interlude at the same media time as the lyrics.
 *
 * The dot box shares the timed lyric's content inset. Its measured slot and
 * its breathing pivot come from the same layout model.
 */
internal class LyricInterludeView(context: Context) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val evaluator = InterludeDotsEvaluator()
    private var gap: LyricTimeline.Interlude? = null
    private var time = 0L
    private var anchorTime = 0L
    private var reduceMotion = false
    private var seekAnchorMs: Long? = null
    private var rightAligned = false
    private var layoutDirty = true
    private var viewportHeightPx = 0f
    private var centers = FloatArray(3)
    private var centerY = 0f
    private var radius = 0f
    private var pivotX = 0f
    private var typography = LyricTypography()

    private val lyricFontPx: Float get() = typography.timedMainTextPx(resources.displayMetrics)

    /** Applies host-measured typography without restarting the interlude animation. */
    fun setTypography(value: LyricTypography) {
        if (typography == value) return
        val layoutChanged = typography.mainTextSizeSp != value.mainTextSizeSp ||
            typography.textSizeOffsetSp != value.textSizeOffsetSp ||
            typography.leftContentInsetDp != value.leftContentInsetDp ||
            typography.rightContentInsetDp != value.rightContentInsetDp
        typography = value
        if (layoutChanged) {
            layoutDirty = true
            requestLayout()
            invalidate()
        }
    }

    /**
     * Updates the AMLL performance.
     *
     * [seekAnchorMs] corresponds to AMLL's resetInterlude seek/rebuild path.
     * The host persists this absolute timeline anchor while the gap is active,
     * including across holder recycling and repeated seeks in the same gap.
     * [nextLineDuet] makes the dots follow the next lyric's duet alignment.
     */
    fun present(
        interlude: LyricTimeline.Interlude,
        position: Long,
        reduceMotion: Boolean,
        nextLineDuet: Boolean = false,
        seekAnchorMs: Long? = null,
    ) {
        if (gap == interlude && time == position && this.reduceMotion == reduceMotion &&
            rightAligned == nextLineDuet && this.seekAnchorMs == seekAnchorMs) return
        val changedAlignment = rightAligned != nextLineDuet
        gap = interlude
        anchorTime = seekAnchorMs ?: interlude.start
        this.time = position
        this.reduceMotion = reduceMotion
        this.rightAligned = nextLineDuet
        this.seekAnchorMs = seekAnchorMs
        layoutDirty = layoutDirty || changedAlignment
        evaluate()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val viewportHeight = rootView.height.takeIf { rootView !== this && it > 0 }
            ?: resources.displayMetrics.heightPixels
        if (viewportHeightPx != viewportHeight.toFloat()) {
            viewportHeightPx = viewportHeight.toFloat()
            layoutDirty = true
        }
        val target = ceil(interludeSlotHeight(lyricFontPx, viewportHeightPx)).toInt()
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            resolveSize(target, heightMeasureSpec),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutDirty = true
    }

    override fun onDraw(canvas: Canvas) {
        if (!evaluator.isActive) return
        if (layoutDirty) updateGeometry()

        // AMLL applies one transform to the whole dots element. Scaling from
        // the first dot makes the group slide sideways and is visibly wrong.
        val save = canvas.save()
        canvas.scale(evaluator.scale, evaluator.scale, pivotX, centerY)
        for (dot in 0..2) {
            val alpha = (255f * evaluator.opacity * evaluator.dotOpacities[dot]).roundToInt()
            if (alpha <= 0) continue
            ink.alpha = alpha.coerceIn(0, 255)
            canvas.drawCircle(centers[dot], centerY, radius, ink)
        }
        canvas.restoreToCount(save)
    }

    /**
     * Captures the current visible frame for AMLL's 150ms abrupt-dismissal
     * fade. The returned object owns all geometry and opacity values, so it
     * remains drawable after this row is recycled or removed.
     *
     * This evaluates [time] again before copying state. A gap removed at its
     * natural end therefore returns null instead of starting a second fade.
     */
    internal fun captureDismissal(): InterludeDotsDismissal? {
        if (width <= 0) return null
        if (layoutDirty) updateGeometry()
        evaluate()
        if (!evaluator.isActive || evaluator.opacity <= 0f) return null
        if (evaluator.dotOpacities.none { it > 0f }) return null
        return InterludeDotsDismissal(
            centers = centers.copyOf(),
            centerY = centerY,
            pivotX = pivotX,
            radius = radius,
            opacity = evaluator.opacity,
            scale = evaluator.scale,
            dotOpacities = evaluator.dotOpacities.copyOf(),
            color = ink.color,
        )
    }

    private fun evaluate() {
        evaluator.evaluate(
            interlude = gap,
            position = time,
            anchorTime = anchorTime,
            reduceMotion = reduceMotion,
            seekAnchorMs = seekAnchorMs,
        )
    }

    private fun updateGeometry() {
        val insetDp = if (rightAligned) typography.rightContentInsetDp else typography.leftContentInsetDp
        val insetPx = (insetDp ?: LyricMotion.karaokeContentInsetDp) * resources.displayMetrics.density
        val geometry = interludeDotsGeometry(
            widthPx = width.toFloat(),
            viewportHeightPx = viewportHeightPx,
            fontPx = lyricFontPx,
            lyricInsetPx = insetPx,
            rightAligned = rightAligned,
        )
        centers = geometry.centers
        centerY = geometry.centerY
        radius = geometry.radius
        pivotX = geometry.pivotX
        layoutDirty = false
    }
}

/**
 * Immutable AMLL dots frame used only while an abruptly removed interlude
 * fades for 150ms. [opacityFraction] is the dismissal progress supplied by
 * the host, from 1 at capture to 0 at completion.
 */
internal class InterludeDotsDismissal internal constructor(
    private val centers: FloatArray,
    private val centerY: Float,
    private val pivotX: Float,
    private val radius: Float,
    private val opacity: Float,
    private val scale: Float,
    private val dotOpacities: FloatArray,
    private val color: Int,
) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun draw(canvas: Canvas, top: Float, opacityFraction: Float) {
        val fraction = opacityFraction.coerceIn(0f, 1f)
        if (fraction <= 0f) return
        val save = canvas.save()
        canvas.translate(0f, top)
        canvas.scale(scale, scale, pivotX, centerY)
        for (dot in centers.indices) {
            val alpha = (255f * opacity * dotOpacities[dot] * fraction).roundToInt()
            if (alpha <= 0) continue
            ink.alpha = alpha.coerceIn(0, 255)
            canvas.drawCircle(centers[dot], centerY, radius, ink)
        }
        canvas.restoreToCount(save)
    }
}
