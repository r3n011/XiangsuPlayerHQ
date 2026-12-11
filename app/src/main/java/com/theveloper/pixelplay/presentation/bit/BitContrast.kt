package com.theveloper.pixelplay.presentation.bit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.pow
import kotlin.math.roundToLong

/** WCAG 正文（≤16sp）最小对比度。 */
const val BitContrastBodyText = 4.5f

/** WCAG 大字（≥18sp 或 ≥14sp bold）与图标的最小对比度。 */
const val BitContrastLargeText = 3.0f

private const val OPAQUE_WHITE_ARGB = 4_294_967_295L
private const val OPAQUE_ALPHA_MASK = 4_278_190_080L
private const val MAX_CHANNEL = 255L

/**
 * WCAG 2.x 对比度：`(L1 + 0.05) / (L2 + 0.05)`。
 *
 * 前景若带透明度，会先合成到背景上再计算；背景若带透明度，则先合成到白底上。
 */
fun contrastRatio(foreground: Color, background: Color): Float =
    contrastRatio(foreground.toArgb().toLong(), background.toArgb().toLong())

/** [contrastRatio] 的 ARGB Long 版本，便于纯 JVM 单测。 */
fun contrastRatio(foregroundArgb: Long, backgroundArgb: Long): Float {
    val background = compositeOver(backgroundArgb, OPAQUE_WHITE_ARGB)
    val foreground = compositeOver(foregroundArgb, background)
    val foregroundLuminance = relativeLuminance(foreground)
    val backgroundLuminance = relativeLuminance(background)
    val lighter = maxOf(foregroundLuminance, backgroundLuminance)
    val darker = minOf(foregroundLuminance, backgroundLuminance)
    return (lighter + 0.05f) / (darker + 0.05f)
}

private fun alphaOf(argb: Long): Float = ((argb ushr 24) and MAX_CHANNEL).toFloat() / 255f

private fun compositeOver(foregroundArgb: Long, backgroundArgb: Long): Long {
    val alpha = alphaOf(foregroundArgb)
    if (alpha >= 1f) return foregroundArgb or OPAQUE_ALPHA_MASK
    val red = blendChannel(foregroundArgb, backgroundArgb, 16, alpha)
    val green = blendChannel(foregroundArgb, backgroundArgb, 8, alpha)
    val blue = blendChannel(foregroundArgb, backgroundArgb, 0, alpha)
    return OPAQUE_ALPHA_MASK or (red shl 16) or (green shl 8) or blue
}

private fun blendChannel(foregroundArgb: Long, backgroundArgb: Long, shift: Int, alpha: Float): Long {
    val foreground = ((foregroundArgb ushr shift) and MAX_CHANNEL).toFloat()
    val background = ((backgroundArgb ushr shift) and MAX_CHANNEL).toFloat()
    return (foreground * alpha + background * (1f - alpha)).roundToLong().coerceIn(0L, MAX_CHANNEL)
}

private fun relativeLuminance(argb: Long): Float {
    val red = linearize(((argb ushr 16) and MAX_CHANNEL).toFloat() / 255f)
    val green = linearize(((argb ushr 8) and MAX_CHANNEL).toFloat() / 255f)
    val blue = linearize((argb and MAX_CHANNEL).toFloat() / 255f)
    return 0.2126f * red + 0.7152f * green + 0.0722f * blue
}

private fun linearize(channel: Float): Float =
    if (channel <= 0.03928f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)
