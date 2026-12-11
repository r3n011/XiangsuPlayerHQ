package com.theveloper.pixelplay.presentation.bit

import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.provider.Settings

/**
 * Bit 的语义颜色令牌。
 *
 * 组件只能经由 [LocalBitVisuals] 取色，不允许再出现 `Color.White` / `Color.Black`
 * 或散落的十六进制字面量；装饰性渐变也由令牌里的装饰色组合而成。
 */
@Immutable
data class BitVisualTokens(
    val isDark: Boolean,
    val pageBackground: Color,
    val cardBackground: Color,
    val cardElevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val stroke: Color,
    val divider: Color,
    val accent: Color,
    val accentText: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val scrim: Color,
    val hudSurface: Color,
    val hudText: Color,
    val hudTextSecondary: Color,
    /** 装饰：主按钮 / 进度条的强调渐变。 */
    val accentGradient: List<Color>,
    /** 装饰：强调色的深色端，用于光球与阴影。 */
    val accentDeep: Color,
    /** 装饰：跑马灯底环。 */
    val ringBase: Color,
    /** 装饰：跑马灯高光。 */
    val ringHighlight: Color,
    /** 装饰：光球核心高光。 */
    val orbHighlight: Color
)

/** 深色令牌（沿用既有深色配色）。 */
val BitDarkVisuals: BitVisualTokens = BitVisualTokens(
    isDark = true,
    pageBackground = Color(0xFF0F1827),
    cardBackground = Color(0xFF121A1B),
    cardElevated = Color(0xFF1A2527),
    textPrimary = Color(0xFFEAFBF6),
    textSecondary = Color(0xFF9DB9B3),
    textDisabled = Color(0xFF7A9690),
    stroke = Color(0xFFEAFBF6).copy(alpha = 0.18f),
    divider = Color(0xFFEAFBF6).copy(alpha = 0.12f),
    accent = Color(0xFF2FE3B0),
    accentText = Color(0xFF2FE3B0),
    onAccent = Color(0xFF04211B),
    success = Color(0xFF58E6A8),
    warning = Color(0xFFFFC46B),
    error = Color(0xFFFF6B6B),
    scrim = Color(0xFF000000).copy(alpha = 0.58f),
    hudSurface = Color(0xFF121A1B),
    hudText = Color(0xFFEAFBF6),
    hudTextSecondary = Color(0xFF9DB9B3),
    accentGradient = listOf(Color(0xFF2FE3B0), Color(0xFF7DFCD6)),
    accentDeep = Color(0xFF0E8F7A),
    ringBase = Color(0xFFEAFBF6),
    ringHighlight = Color(0xFF7DFCD6),
    orbHighlight = Color(0xFFFFFFFF)
)

/** 浅色令牌：白卡深字 + 深青强调，全部满足对比度要求。 */
val BitLightVisuals: BitVisualTokens = BitVisualTokens(
    isDark = false,
    pageBackground = Color(0xFFFFFFFF),
    cardBackground = Color(0xFFFFFFFF),
    cardElevated = Color(0xFFF5F7F7),
    textPrimary = Color(0xFF10201C),
    textSecondary = Color(0xFF4A5C57),
    textDisabled = Color(0xFF607269),
    stroke = Color(0xFF10201C).copy(alpha = 0.18f),
    divider = Color(0xFF10201C).copy(alpha = 0.12f),
    accent = Color(0xFF0E8F7A),
    accentText = Color(0xFF0B7F6C),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF1B7F4B),
    warning = Color(0xFF7A4B00),
    error = Color(0xFFB3261E),
    scrim = Color(0xFF000000).copy(alpha = 0.66f),
    hudSurface = Color(0xFFFFFFFF),
    hudText = Color(0xFF10201C),
    hudTextSecondary = Color(0xFF4A5C57),
    accentGradient = listOf(Color(0xFF0B7A68), Color(0xFF075E50)),
    accentDeep = Color(0xFF0B7F6C),
    ringBase = Color(0xFF10201C),
    ringHighlight = Color(0xFF0E8F7A),
    orbHighlight = Color(0xFF2FE3B0)
)

val LocalBitVisuals = staticCompositionLocalOf { BitDarkVisuals }

/**
 * 按当前主题选择深浅令牌。
 *
 * 用背景亮度判定，而不是只看 `isSystemInDarkTheme()`，这样「强制浅色 / 强制深色 /
 * 纯黑主题 / 专辑取色」都能拿到正确的一套。
 */
@Composable
fun rememberBitVisuals(): BitVisualTokens {
    val background = MaterialTheme.colorScheme.background
    val isDark = background.luminance() < 0.5f
    return remember(background, isDark) {
        (if (isDark) BitDarkVisuals else BitLightVisuals).copy(pageBackground = background)
    }
}

/** 把 Bit 组件包裹进主题感知的令牌环境。 */
@Composable
fun BitTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBitVisuals provides rememberBitVisuals(), content = content)
}

/** 跑马灯环的轮廓形状。 */
sealed interface BitRingShape {
    data object Circle : BitRingShape
    data class RoundedRect(val cornerRadius: Dp) : BitRingShape
}

private fun bitGlowStops(tokens: BitVisualTokens): List<Pair<Float, Color>> = listOf(
    0.000f to Color.Transparent,
    0.560f to tokens.accent.copy(alpha = 0.02f),
    0.700f to tokens.accent.copy(alpha = 0.10f),
    0.800f to tokens.accent.copy(alpha = 0.38f),
    0.880f to tokens.ringHighlight.copy(alpha = 0.82f),
    0.915f to tokens.orbHighlight.copy(alpha = 0.96f),
    0.945f to tokens.ringHighlight.copy(alpha = 0.90f),
    0.980f to tokens.accent.copy(alpha = 0.26f),
    1.000f to Color.Transparent
)

/**
 * 系统「动画时长缩放」为 0 或 App 不在前台时返回 false。
 *
 * 用来让光环退化为静态光斑，避免在低端机 / 省电模式下持续重绘。
 */
@Composable
fun rememberBitMotionEnabled(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val durationScale = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
    }
    return resumed && durationScale > 0f
}

/**
 * 光环角度提供器：只在绘制阶段读取，不会因为每帧角度变化触发组合重组。
 */
@Composable
fun rememberBitAngleProvider(
    active: Boolean,
    rotationSpeed: Float = 0.08f
): () -> Float {
    val motionEnabled = rememberBitMotionEnabled()
    val angle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, motionEnabled) {
        if (!active || !motionEnabled) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val delta = (now - last).coerceAtLeast(0L) / 1_000_000_000f
                last = now
                angle.floatValue = (angle.floatValue + delta * rotationSpeed * 360f) % 360f
            }
        }
    }
    val staticAngle = if (active) 120f else 0f
    return { if (active && motionEnabled) angle.floatValue else staticAngle }
}

/** Apple Intelligence 风格的青绿跑马灯环。 */
@Composable
fun BitGlowRing(
    modifier: Modifier = Modifier,
    shape: BitRingShape = BitRingShape.Circle,
    lineWidth: Dp = 3.dp,
    glowIntensity: Float = 1f,
    isActive: Boolean = true,
    rotationSpeed: Float = 0.08f
) {
    val tokens = LocalBitVisuals.current
    val angleProvider = rememberBitAngleProvider(isActive, rotationSpeed)
    Canvas(modifier) {
        drawBitRing(
            tokens = tokens,
            shape = shape,
            lineWidthPx = lineWidth.toPx(),
            intensity = glowIntensity,
            angleDegrees = angleProvider(),
            isActive = isActive
        )
    }
}

/** 在已有视图边缘叠加卡片跑马灯描边。 */
@Composable
fun Modifier.bitGlowRing(
    active: Boolean,
    cornerRadius: Dp = 20.dp,
    lineWidth: Dp = 2.dp,
    intensity: Float = 1f,
    rotationSpeed: Float = 0.08f
): Modifier {
    val tokens = LocalBitVisuals.current
    val angleProvider = rememberBitAngleProvider(active, rotationSpeed)
    return this.drawWithContent {
        drawContent()
        drawBitRing(
            tokens = tokens,
            shape = BitRingShape.RoundedRect(cornerRadius),
            lineWidthPx = lineWidth.toPx(),
            intensity = intensity,
            angleDegrees = angleProvider(),
            isActive = active
        )
    }
}

private fun DrawScope.drawBitRing(
    tokens: BitVisualTokens,
    shape: BitRingShape,
    lineWidthPx: Float,
    intensity: Float,
    angleDegrees: Float,
    isActive: Boolean
) {
    val effectiveIntensity = if (isActive) intensity else intensity * 0.42f
    val baseInset = maxOf(1f, lineWidthPx) / 2f
    val stops = bitGlowStops(tokens)
    drawPath(
        path = ringPath(shape, baseInset),
        color = tokens.ringBase.copy(alpha = if (isActive) 0.05f else 0.10f),
        style = Stroke(width = 1f)
    )
    drawRingLayer(
        stops = stops,
        shape = shape,
        widthPx = lineWidthPx * 4.2f,
        opacity = 0.18f * effectiveIntensity,
        angleDegrees = angleDegrees
    )
    drawRingLayer(
        stops = stops,
        shape = shape,
        widthPx = lineWidthPx * 2.2f,
        opacity = 0.36f * effectiveIntensity,
        angleDegrees = angleDegrees
    )
    drawRingLayer(
        stops = stops,
        shape = shape,
        widthPx = lineWidthPx * 1.2f,
        opacity = 0.60f * effectiveIntensity,
        angleDegrees = angleDegrees
    )
    drawRingLayer(
        stops = stops,
        shape = shape,
        widthPx = lineWidthPx,
        opacity = 0.95f * effectiveIntensity,
        angleDegrees = angleDegrees
    )
}

private fun DrawScope.drawRingLayer(
    stops: List<Pair<Float, Color>>,
    shape: BitRingShape,
    widthPx: Float,
    opacity: Float,
    angleDegrees: Float
) {
    val path = ringPath(shape, widthPx / 2f)
    val center = Offset(size.width / 2f, size.height / 2f)
    val colors = IntArray(stops.size) { index -> stops[index].second.toArgb() }
    val positions = FloatArray(stops.size) { index -> stops[index].first }
    drawIntoCanvas { canvas ->
        val androidPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = widthPx
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
            alpha = (opacity.coerceIn(0f, 1f) * 255f).toInt()
            xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        }
        val shader = android.graphics.SweepGradient(center.x, center.y, colors, positions)
        if (angleDegrees != 0f) {
            shader.setLocalMatrix(
                android.graphics.Matrix().apply {
                    postRotate(angleDegrees, center.x, center.y)
                }
            )
        }
        androidPaint.shader = shader
        canvas.nativeCanvas.drawPath(path.asAndroidPath(), androidPaint)
    }
}

private fun DrawScope.ringPath(shape: BitRingShape, inset: Float): Path {
    val left = inset
    val top = inset
    val right = (size.width - inset).coerceAtLeast(left + 1f)
    val bottom = (size.height - inset).coerceAtLeast(top + 1f)
    val rect = Rect(left, top, right, bottom)
    val cornerPx = if (shape is BitRingShape.RoundedRect) {
        shape.cornerRadius.toPx().coerceAtMost(minOf(rect.width, rect.height) / 2f)
    } else {
        0f
    }
    return Path().apply {
        when (shape) {
            BitRingShape.Circle -> addOval(rect)
            is BitRingShape.RoundedRect -> addRoundRect(
                RoundRect(
                    rect = rect,
                    cornerRadius = CornerRadius(x = cornerPx, y = cornerPx)
                )
            )
        }
    }
}

/** Bit 的视觉主体：青绿发光球 + 外环。 */
@Composable
fun BitOrb(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    glowIntensity: Float = 1f,
    isActive: Boolean = true
) {
    val outer = size * 1.72f
    val tokens = LocalBitVisuals.current
    Box(
        modifier = modifier.size(outer),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = this.size.minDimension / 1.72f
            val center = this.center
            val glowAlpha = 0.55f * glowIntensity
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tokens.accent.copy(alpha = glowAlpha),
                        tokens.accentDeep.copy(alpha = 0.22f * glowIntensity),
                        Color.Transparent
                    ),
                    center = center,
                    radius = s * 0.60f
                ),
                radius = s * 0.78f,
                center = center
            )
            val sphereCenter = Offset(center.x - s * 0.12f, center.y - s * 0.13f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tokens.orbHighlight.copy(alpha = 0.95f),
                        tokens.ringHighlight,
                        tokens.accent,
                        tokens.accentDeep
                    ),
                    center = sphereCenter,
                    radius = s * 0.62f
                ),
                radius = s * 0.33f,
                center = center
            )
        }
        BitGlowRing(
            modifier = Modifier.size(size),
            lineWidth = maxOf(1.5.dp, size * 0.055f),
            glowIntensity = glowIntensity,
            isActive = isActive
        )
    }
}

/** 全屏边缘流光：沿屏幕四周缓慢流动的青绿光带。 */
@Composable
fun BitScreenGlow(
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    intensity: Float = 1f,
    cornerRadius: Dp = 54.dp
) {
    val angleProvider = rememberBitAngleProvider(isActive, 0.05f)
    val tokens = LocalBitVisuals.current
    Canvas(modifier.fillMaxSize()) {
        if (!isActive) return@Canvas
        val shape = BitRingShape.RoundedRect(cornerRadius)
        val angle = angleProvider()
        val stops = bitGlowStops(tokens)
        val layers = listOf(
            Triple(110.dp.toPx(), 0.18f, angle),
            Triple(40.dp.toPx(), 0.34f, angle),
            Triple(5.dp.toPx(), 0.82f, angle)
        )
        layers.forEach { (width, alpha, rotation) ->
            drawRingLayer(
                stops = stops,
                shape = shape,
                widthPx = width,
                opacity = (alpha * intensity).coerceIn(0f, 1f),
                angleDegrees = rotation
            )
        }
    }
}
