package io.github.zennmn.lyrickt

import android.content.Context
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.TypedValue
import kotlin.math.roundToInt

/** Host-owned artwork and font selection for a lyric row. */
public interface LyricInkTheme {
    public fun typeface(
        context: Context,
        sizeSp: Float,
        weight: Int,
        exactWeight: Boolean,
    ): Typeface?

    public fun rowPressBackground(context: Context): Drawable?

    public fun attributionBadge(context: Context): Drawable?
}

/** Platform typography and AMLL's 250 ms row background-color transition. */
public object DefaultLyricInkTheme : LyricInkTheme {
    override fun typeface(
        context: Context,
        sizeSp: Float,
        weight: Int,
        exactWeight: Boolean,
    ): Typeface? = null

    override fun rowPressBackground(context: Context): Drawable = AmllRowBackground(TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, LyricMotion.karaokeMainSp * .25f, context.resources.displayMetrics))

    override fun attributionBadge(context: Context): Drawable? = null
}

private class AmllRowBackground(private val radius: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private var from = 0f
    private var target = 0f
    private var startedAt = 0L
    private var duration = 0L
    private var drawableAlpha = 255

    private fun current(now: Long): Float = if (duration == 0L) target else from + (target - from) *
        AmllWordMotion.rowEase(LyricMotion.fraction(now - startedAt, duration))

    override fun isStateful(): Boolean = true

    override fun onStateChange(state: IntArray): Boolean {
        val next = when {
            android.R.attr.state_pressed in state -> 5f
            android.R.attr.state_hovered in state -> 17f
            else -> 0f
        }
        if (next == target) return false
        val now = SystemClock.uptimeMillis()
        from = current(now)
        target = next
        startedAt = now
        duration = if (ValueAnimator.areAnimatorsEnabled()) 250L else 0L
        invalidateSelf()
        return true
    }

    override fun draw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        paint.alpha = (current(now) * drawableAlpha / 255f).roundToInt()
        if (paint.alpha > 0) canvas.drawRoundRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(),
            bounds.bottom.toFloat(), radius, radius, paint)
        if (duration > 0L && now < startedAt + duration) invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun jumpToCurrentState() {
        duration = 0L
        invalidateSelf()
    }

    @Deprecated("Deprecated by Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
