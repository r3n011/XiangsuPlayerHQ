package com.theveloper.pixelplay.presentation.splash

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import com.theveloper.pixelplay.R
import kotlin.math.hypot
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val SystemSplashIconSize = 288.dp
private const val GlyphSettledScale = 0.6f
private const val ContainerToGlyph = 1.85f
private const val HaloToContainer = 1.24f
private const val SystemSplashWaitTimeoutMs = 700L
private const val NoteBeatDelayMs = 170L
private const val EmblemBeatDelayMs = 500L
private const val RevealDelayMs = 700L
private const val RevealDurationMs = 480
private const val AppWarmUpFrames = 3
private const val AppReturnLeadMs = 100L
private const val CircularHoleProgress = 2.9f
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

@Stable
class PixelPlayerSplashState {
    var systemSplashGone by mutableStateOf(false)
    var hidesApp by mutableStateOf(false)
        internal set
}

/**
 * 1:1 upstream launch animation: expressive container blooms behind the app mark, the note
 * beats, the emblem pulses, shapes morph SoftBurst → Cookie9 → Cookie12 → Circle while a
 * counter-rotating halo trails it, then the container becomes a circular hole revealing the app.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PixelPlayerSplash(
    state: PixelPlayerSplashState,
    isAppReady: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glyph = rememberSplashGlyph()
    val scheme = MaterialTheme.colorScheme
    // 起始底色必须与系统启动画面（Theme.App.Starting 的 windowSplashScreenBackground）
    // 是同一个资源：values / night / v31 / night-v31 四套各自解析，交棒时零色差。
    // 原先用的 splash_background 只有一份浅色 #FDF7FF，深色模式下就是「开屏闪一下白」。
    val startBackground = colorResource(R.color.pixelplay_background)
    val startGlyph = colorResource(R.color.splash_glyph)
    val systemIconSizePx = systemSplashIconSizePx()
    val currentOnFinished by rememberUpdatedState(onFinished)

    val containerMorphs = remember {
        morphChain(
            MaterialShapes.SoftBurst,
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Cookie12Sided,
            MaterialShapes.Circle
        )
    }
    val haloMorphs = remember {
        morphChain(
            MaterialShapes.Cookie12Sided,
            MaterialShapes.SoftBurst,
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Circle
        )
    }
    val scratch = remember { android.graphics.Path() }

    val blend = remember { Animatable(0f) }
    val enter = remember { Animatable(0f) }
    val settle = remember { Animatable(0f) }
    val spin = remember { Animatable(0f) }
    val morph = remember { Animatable(0f) }
    val noteBeat = remember { Animatable(0f) }
    val emblemBeat = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val isAppNeeded = remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withTimeoutOrNull(SystemSplashWaitTimeoutMs) {
            snapshotFlow { state.systemSplashGone }.first { it }
        }
        coroutineScope {
            launch { blend.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
            launch { enter.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f)) }
            launch { settle.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 320f)) }
            launch {
                spin.animateTo(
                    1f,
                    tween((RevealDelayMs + RevealDurationMs).toInt(), easing = LinearOutSlowInEasing)
                )
            }
            launch {
                morph.animateTo(2f, tween(RevealDelayMs.toInt(), easing = FastOutSlowInEasing))
                morph.animateTo(3f, tween(RevealDurationMs, easing = FastOutSlowInEasing))
            }
            launch {
                delay(NoteBeatDelayMs)
                noteBeat.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
                noteBeat.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 380f))
            }
            launch {
                delay(EmblemBeatDelayMs)
                emblemBeat.animateTo(1f, tween(110, easing = FastOutSlowInEasing))
                emblemBeat.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 420f))
            }
            delay(RevealDelayMs - AppReturnLeadMs)
            isAppNeeded.value = true
            delay(AppReturnLeadMs)
            reveal.animateTo(1f, tween(RevealDurationMs, easing = EmphasizedAccelerate))
        }
        currentOnFinished()
    }

    val currentIsAppReady by rememberUpdatedState(isAppReady)
    LaunchedEffect(Unit) {
        try {
            snapshotFlow { currentIsAppReady }.first { it }
            repeat(AppWarmUpFrames) { withFrameNanos { } }
            if (!isAppNeeded.value) {
                state.hidesApp = true
                snapshotFlow { isAppNeeded.value }.first { it }
            }
        } finally {
            state.hidesApp = false
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        val t = blend.value
        val r = reveal.value
        val background = lerp(startBackground, scheme.surface, t)
        val glyphColor = lerp(startGlyph, scheme.onPrimaryContainer, t)
        val emblemAlpha = (1f - r / 0.6f).coerceIn(0f, 1f)
        val emblemScale = (1f + 0.07f * emblemBeat.value) * (1f + 0.6f * r)

        val unit = systemIconSizePx / glyph.viewport
        val glyphScale = 1f + (GlyphSettledScale - 1f) * settle.value
        val containerDiameter = glyph.extent * unit * GlyphSettledScale * ContainerToGlyph
        val containerRotation = -70f + 160f * spin.value
        val morphProgress = morph.value

        drawRect(background)

        if (r > 0f) {
            val start = containerDiameter * 0.45f
            val end = hypot(size.width, size.height) * 1.05f
            val diameter = start + (end - start) * r
            if (morphProgress >= CircularHoleProgress) {
                drawCircle(Color.Black, radius = diameter / 2f, blendMode = BlendMode.Clear)
            } else {
                drawMorph(
                    chain = containerMorphs,
                    progress = morphProgress,
                    scratch = scratch,
                    diameter = diameter,
                    rotation = containerRotation,
                    color = Color.Black,
                    blendMode = BlendMode.Clear
                )
            }
        }

        if (emblemAlpha <= 0f) return@Canvas

        drawMorph(
            chain = haloMorphs,
            progress = morphProgress,
            scratch = scratch,
            diameter = containerDiameter * HaloToContainer * enter.value * emblemScale,
            rotation = 40f - 130f * spin.value,
            color = scheme.tertiary.copy(alpha = 0.22f * emblemAlpha * t)
        )
        drawMorph(
            chain = containerMorphs,
            progress = morphProgress,
            scratch = scratch,
            diameter = containerDiameter * enter.value * emblemScale,
            rotation = containerRotation,
            color = scheme.primaryContainer.copy(alpha = emblemAlpha)
        )

        val iconSize = glyph.viewport * unit
        val viewportCenter = Offset(glyph.viewport / 2f, glyph.viewport / 2f)
        val beat = noteBeat.value
        withTransform({
            translate(center.x - iconSize / 2f, center.y - iconSize / 2f)
            scale(unit, unit, pivot = Offset.Zero)
            scale(glyphScale * emblemScale, glyphScale * emblemScale, pivot = viewportCenter)
        }) {
            val color = glyphColor.copy(alpha = glyphColor.alpha * emblemAlpha)
            drawPath(glyph.body, color)
            withTransform({
                translate(0f, -glyph.noteLift * beat)
                rotate(-12f * beat, pivot = glyph.notePivot)
                scale(1f + 0.22f * beat, 1f + 0.22f * beat, pivot = glyph.notePivot)
            }) {
                drawPath(glyph.note, color)
            }
        }
    }
}

@Composable
private fun systemSplashIconSizePx(): Float {
    val density = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        LocalContext.current.applicationContext.resources.displayMetrics.density
    } else {
        LocalDensity.current.density
    }
    return SystemSplashIconSize.value * density
}

private fun morphChain(vararg shapes: RoundedPolygon): List<Morph> =
    shapes.toList().zipWithNext { a, b -> Morph(a, b) }

private fun DrawScope.drawMorph(
    chain: List<Morph>,
    progress: Float,
    scratch: android.graphics.Path,
    diameter: Float,
    rotation: Float,
    color: Color,
    blendMode: BlendMode = BlendMode.SrcOver,
) {
    if (diameter <= 0f) return
    val index = progress.toInt().coerceIn(0, chain.lastIndex)
    val fraction = (progress - index).coerceIn(0f, 1f)
    scratch.rewind()
    chain[index].toPath(fraction, scratch)
    withTransform({
        translate(center.x, center.y)
        rotate(rotation, pivot = Offset.Zero)
        scale(diameter, diameter, pivot = Offset.Zero)
        translate(-0.5f, -0.5f)
    }) {
        drawPath(scratch.asComposePath(), color, blendMode = blendMode)
    }
}

private class SplashGlyph(
    val body: Path,
    val note: Path,
    val notePivot: Offset,
    val noteLift: Float,
    val viewport: Float,
    val extent: Float,
)

@Composable
private fun rememberSplashGlyph(): SplashGlyph {
    val vector = ImageVector.vectorResource(R.drawable.splash_icon)
    return remember(vector) {
        val paths = mutableListOf<android.graphics.Path>()
        collectPaths(vector.root, android.graphics.Matrix(), paths)
        val body = paths.first()
        val note = paths.last()

        val bodyBounds = android.graphics.RectF().also { body.computeBounds(it, true) }
        val noteBounds = android.graphics.RectF().also { note.computeBounds(it, true) }
        val all = android.graphics.RectF(bodyBounds).apply { union(noteBounds) }
        SplashGlyph(
            body = body.asComposePath(),
            note = note.asComposePath(),
            notePivot = Offset(noteBounds.centerX(), noteBounds.bottom),
            noteLift = noteBounds.height() * 0.12f,
            viewport = vector.viewportWidth,
            extent = maxOf(all.width(), all.height())
        )
    }
}

private fun collectPaths(
    group: VectorGroup,
    parent: android.graphics.Matrix,
    out: MutableList<android.graphics.Path>,
) {
    val matrix = android.graphics.Matrix().apply {
        setTranslate(-group.pivotX, -group.pivotY)
        postScale(group.scaleX, group.scaleY)
        postRotate(group.rotation)
        postTranslate(group.translationX + group.pivotX, group.translationY + group.pivotY)
        postConcat(parent)
    }
    for (node in group) {
        when (node) {
            is VectorGroup -> collectPaths(node, matrix, out)
            is VectorPath -> out += node.pathData.toPath().asAndroidPath().apply { transform(matrix) }
        }
    }
}
