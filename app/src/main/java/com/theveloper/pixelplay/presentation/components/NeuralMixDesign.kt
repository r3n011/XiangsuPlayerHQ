@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.theveloper.pixelplay.presentation.components

import android.graphics.Matrix
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.google.android.material.color.utilities.Hct
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.ui.theme.GoogleSansRounded
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

@Immutable
internal data class NeuralMixPalette(
    val surface: Color,
    val panel: Color,
    val lights: List<Color>,
    val onAction: Color,
    val dark: Boolean,
)

@Composable
internal fun neuralMixPalette(): NeuralMixPalette {
    val c = MaterialTheme.colorScheme
    return remember(c.primary, c.secondary, c.tertiary, c.surface, c.surfaceContainerHigh, c.onPrimary, c.onSurface) {
        val dark = c.surface.luminance() < 0.2f
        fun light(color: Color, tone: Double): Color {
            val hct = Hct.fromInt(color.toArgb())
            return Color(Hct.from(hct.hue, (hct.chroma * 1.8).coerceAtMost(70.0), tone).toInt())
        }
        val lights = listOf(light(c.primary, 65.0), light(c.tertiary, 60.0), light(c.secondary, 70.0), light(c.primary, 78.0))
        val foreground = listOf(c.onPrimary, c.onSurface, c.surface).maxBy { candidate ->
            lights.minOf { background ->
                (maxOf(candidate.luminance(), background.luminance()) + .05f) /
                    (minOf(candidate.luminance(), background.luminance()) + .05f)
            }
        }
        NeuralMixPalette(c.surface, c.surfaceContainerHigh, lights, foreground, dark)
    }
}

internal class MixPolygonShape(private val polygon: RoundedPolygon) : Shape {
    private var cachedSizePacked: Long = Long.MIN_VALUE
    private var cachedOutline: Outline? = null
    private val bounds = RectF()
    private val dest = RectF()
    private val matrix = Matrix()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val packed = size.packedValue
        val existing = cachedOutline
        if (existing != null && cachedSizePacked == packed) return existing
        val path = polygon.toPath()
        path.computeBounds(bounds, true)
        dest.set(0f, 0f, size.width, size.height)
        matrix.setRectToRect(bounds, dest, Matrix.ScaleToFit.FILL)
        path.transform(matrix)
        return Outline.Generic(path.asComposePath()).also {
            cachedSizePacked = packed
            cachedOutline = it
        }
    }
}

private const val FullTurn = (2 * PI).toFloat()
private val NoMotion: () -> Float = { 0f }

@Composable
private fun mixPhase(periodMillis: Int, animated: Boolean = true): () -> Float {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!animated || !lifecycle.isAtLeast(Lifecycle.State.STARTED)) return NoMotion
    val phase = rememberMixLoopingPhase(running = true, periodMillis = periodMillis)
    return remember(phase) { { phase.floatValue * FullTurn } }
}

@Composable
private fun mixAmbientPhase(animated: Boolean = true): () -> Float {
    val round = mixPhase(periodMillis = 32000, animated = animated)
    return remember(round) { { FastOutSlowInEasing.transform(mixThereAndBack(round() / FullTurn)) * FullTurn } }
}

@Composable
private fun rememberMixLoopingPhase(running: Boolean, periodMillis: Int): FloatState {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running, periodMillis) {
        if (!running) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val elapsedMs = ((now - last) / 1_000_000L).coerceAtMost(100L)
                    phase.floatValue = (phase.floatValue + elapsedMs.toFloat() / periodMillis) % 1f
                }
                last = now
            }
        }
    }
    return phase
}

private fun mixThereAndBack(phase: Float): Float = 1f - abs(2f * phase - 1f)

private suspend fun <T> withMixDecorativeFrames(block: suspend CoroutineScope.() -> T): T =
    coroutineScope(block)

/**
 * Mesh painter with optional full-bleed variants. Kept from upstream for 1:1 visuals.
 */
internal fun mixMesh(
    palette: NeuralMixPalette, phase: () -> Float, dim: Boolean = false, shaded: Boolean = true,
    sway: Float = 1f, colorFlow: () -> Float = { 0f },
): Painter = NeuralMixMeshPainter(palette, phase, dim, shaded, sway, colorFlow)

private class NeuralMixMeshPainter(
    private val palette: NeuralMixPalette,
    private val phase: () -> Float,
    private val dim: Boolean,
    private val shaded: Boolean,
    private val sway: Float,
    private val colorFlow: () -> Float,
) : Painter() {
    private val layerPaint = Paint()
    private val addPaint = Paint().apply { blendMode = BlendMode.Plus }

    override val intrinsicSize: Size get() = Size.Unspecified

    override fun DrawScope.onDraw() {
        val t = phase()
        val flow = colorFlow() / (2 * PI.toFloat()) * palette.lights.size
        fun lightAt(index: Int): Color {
            val position = index + flow
            val base = floor(position).toInt()
            return lerp(palette.lights[base % palette.lights.size], palette.lights[(base + 1) % palette.lights.size], position - base)
        }
        fun colorAt(r: Int, c: Int): Color {
            val light = lightAt((c + r) % 4)
            return when {
                dim && r == 0 -> light.copy(alpha = 0f)
                dim && r == 1 -> light.copy(alpha = if (palette.dark) .20f else .12f)
                dim -> light.copy(alpha = if (palette.dark) .28f else .16f)
                r == 0 && shaded -> lerp(light, palette.surface, .66f)
                r == 1 -> light
                else -> lightAt((c + 3) % 4)
            }
        }
        var rise = 0f
        for (c in 0..3) rise += cos(t + c * 1.7f) * .14f * sway
        val middle = (.5f + rise / 4f).coerceIn(.2f, .8f)
        val bounds = Rect(Offset.Zero, size)
        drawIntoCanvas { canvas ->
            canvas.saveLayer(bounds, layerPaint)
            for (r in 0..2) {
                val stops = Array(4) { c ->
                    val x = c / 3f + if (r == 1 && c in 1..2) sin(t + c) * .09f * sway else 0f
                    x.coerceIn(0f, 1f) to colorAt(r, c)
                }
                val weight = when (r) {
                    0 -> Brush.verticalGradient(0f to Color.Black, middle to Color.Transparent, endY = size.height)
                    1 -> Brush.verticalGradient(0f to Color.Transparent, middle to Color.Black, 1f to Color.Transparent, endY = size.height)
                    else -> Brush.verticalGradient(middle to Color.Transparent, 1f to Color.Black, endY = size.height)
                }
                canvas.saveLayer(bounds, addPaint)
                drawRect(Brush.horizontalGradient(*stops, endX = size.width))
                drawRect(weight, blendMode = BlendMode.DstIn)
                canvas.restore()
            }
            canvas.restore()
        }
    }
}

@Composable
internal fun NeuralMixAtmosphere(modifier: Modifier = Modifier, animated: Boolean = true, strength: Float = 1f) {
    val palette = neuralMixPalette()
    val phase = mixAmbientPhase(animated)
    val mesh = remember(palette, phase) { mixMesh(palette, phase, dim = true) }
    Canvas(modifier) {
        val height = size.height * .32f
        translate(top = size.height - height) {
            with(mesh) { draw(Size(size.width, height), alpha = strength.coerceIn(0f, 1f)) }
        }
    }
}

@Stable
internal class NeuralMixStage {
    internal var anchor: LayoutCoordinates? = null
    internal val moves = mutableIntStateOf(0)
}

internal fun Modifier.neuralMixStage(stage: NeuralMixStage) = onPlaced {
    stage.anchor = it
    stage.moves.intValue++
}

@Stable
private class BubbleShape {
    var from by mutableIntStateOf(0)
    var to by mutableIntStateOf(0)
    var morph by mutableStateOf<Morph?>(null)
    val progress = Animatable(1f)
    val rotation = Animatable(0f)
}

internal val ThinkingShapes: List<RoundedPolygon> by lazy {
    with(MaterialShapes) {
        listOf(Circle, Pill, Cookie4Sided, Clover4Leaf, Cookie6Sided, Sunny, Clover8Leaf,
            SoftBurst, Cookie9Sided, Puffy, PuffyDiamond, Flower, Oval).map { it.normalized() }
    }
}

@Composable
internal fun NeuralMixThinking(
    stage: NeuralMixStage,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    visibility: () -> Float = { 1f },
) {
    val palette = neuralMixPalette()
    val phase = mixAmbientPhase()
    val activation = animateFloatAsState(if (active) 1f else 0f, spring(.85f, 90f), label = "mix_thinking")
    val isWaveNeeded by remember(active, activation) {
        androidx.compose.runtime.derivedStateOf { active || activation.value > 0.01f }
    }
    val wave = mixPhase(periodMillis = 2600, animated = isWaveNeeded)
    val drift = mixPhase(periodMillis = 9000)
    val workOrigin = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) { if (active) workOrigin.floatValue = wave() }
    val bubbles = remember { List(4) { BubbleShape() } }
    val morphs = remember { HashMap<Long, Morph>() }
    fun morphOf(from: Int, to: Int) = morphs.getOrPut(from.toLong() shl 32 or to.toLong()) {
        Morph(ThinkingShapes[from], ThinkingShapes[to])
    }
    LaunchedEffect(active) {
        val morphSpec = spring(dampingRatio = .6f, stiffness = 200f, visibilityThreshold = .01f)
        val turnSpec = spring(dampingRatio = .9f, stiffness = 120f, visibilityThreshold = .5f)
        withMixDecorativeFrames {
            bubbles.forEachIndexed { index, bubble ->
                launch {
                    suspend fun morphTo(next: Int, turn: Float) {
                        bubble.morph = morphOf(bubble.to, next)
                        bubble.from = bubble.to
                        bubble.to = next
                        bubble.progress.snapTo(0f)
                        launch { bubble.rotation.animateTo(bubble.rotation.value + turn, turnSpec) }
                        bubble.progress.animateTo(1f, morphSpec)
                    }
                    if (active) {
                        val random = Random(System.nanoTime() + index)
                        delay(220L * index + random.nextLong(0, 160))
                        while (true) {
                            var next = random.nextInt(1, ThinkingShapes.size)
                            if (next == bubble.to) next = next % (ThinkingShapes.size - 1) + 1
                            val turn = (if (random.nextBoolean()) 1f else -1f) * random.nextInt(35, 90)
                            morphTo(next, turn)
                            delay(random.nextLong(260, 720))
                        }
                    } else if (bubble.to != 0) {
                        morphTo(0, if (bubble.rotation.value % 90f > 0f) 30f else -30f)
                    }
                }
            }
        }
    }
    val meshes = remember(palette, phase, wave, activation) {
        List(4) { index ->
            val shiftedPalette = palette.copy(lights = List(4) { palette.lights[(it + index) % 4] })
            mixMesh(shiftedPalette, { phase() + (wave() - workOrigin.floatValue) * activation.value })
        }
    }
    var canvas by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Spacer(modifier.onPlaced { canvas = it }.drawWithCache {
        val dotSpacing = 10.dp.toPx()
        val dotRadius = .65.dp.toPx()
        val path = android.graphics.Path()
        val composePath = path.asComposePath()
        val transform = Matrix()
        val bounds = RectF()
        val layerPaint = Paint()
        onDrawBehind {
            stage.moves.intValue
            val anchor = stage.anchor?.takeIf { it.isAttached } ?: return@onDrawBehind
            val host = canvas?.takeIf { it.isAttached } ?: return@onDrawBehind
            val visible = visibility().coerceIn(0f, 1f)
            if (visible <= 0f) return@onDrawBehind
            val rect = host.localBoundingBoxOf(anchor, clipBounds = false)
            val t = phase()
            val d = drift()
            val a = activation.value
            val pulse = wave() - workOrigin.floatValue
            val w = rect.width
            val h = rect.height
            if (w <= 0f || h <= 0f) return@onDrawBehind
            translate(rect.left, rect.top) {
                for (row in 0..(h / dotSpacing).toInt()) for (col in 0..(w / dotSpacing).toInt()) {
                    val x = col * dotSpacing + if (row % 2 == 0) 0f else dotSpacing / 2
                    val envelope = sin(PI * (x / w).coerceIn(0f, 1f)).toFloat()
                    val y = row * dotSpacing + sin(x / w * 7f + t + row * .13f) * (5f + a * 6f) * envelope
                    val fade = (1f - abs(y / h - .55f) * 1.7f).coerceIn(0f, 1f)
                    drawCircle(palette.lights[2].copy(alpha = .15f * fade * envelope * visible), dotRadius, Offset(x, y))
                }
                for (i in 0..3) {
                    val offset = i * 1.65f
                    val bubble = bubbles[i]
                    val rest = 1f - a
                    val driftX = sin(d + offset) * w * .014f * rest
                    val driftY = sin(2 * d + offset * 1.3f) * h * .06f * rest
                    val breath = 1f + .06f * sin(d + offset * 2.1f) * rest
                    val crest = .5f + .5f * cos(pulse - i * (PI / 2).toFloat())
                    val radius = (w * (.047f + a * (.023f + .072f * crest * crest)) * breath).coerceAtMost(h * .44f)
                    val center = Offset(w * (.5f + (i - 1.5f) * (.18f + a * .03f)) + driftX,
                        h * .5f + driftY + a * sin(pulse - i * (PI / 2).toFloat()) * h * .08f)
                    val glow = radius * (2.9f + a * .5f)
                    val light = palette.lights[i]
                    drawCircle(Brush.radialGradient(0f to light.copy(alpha = (.40f + a * .12f) * visible),
                        .45f to light.copy(alpha = (.14f + a * .06f) * visible), 1f to Color.Transparent,
                        center = center, radius = glow), glow, center)
                    val morph = bubble.morph
                    if (morph != null) morph.toPath(bubble.progress.value, path)
                    else ThinkingShapes[bubble.to].toPath(path)
                    transform.reset()
                    transform.setScale(radius * 2, radius * 2)
                    transform.postRotate(bubble.rotation.value + a * sin(pulse - offset) * 12f, radius, radius)
                    transform.postTranslate(center.x - radius, center.y - radius)
                    path.transform(transform)
                    path.computeBounds(bounds, true)
                    val area = Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)
                    val feather = a * .38f
                    layerPaint.alpha = visible
                    drawContext.canvas.saveLayer(area, layerPaint)
                    clipPath(composePath) {
                        translate(bounds.left, bounds.top) {
                            with(meshes[i]) { draw(Size(bounds.width(), bounds.height())) }
                        }
                        drawCircle(Brush.radialGradient(listOf(light.copy(alpha = .20f), Color.Transparent),
                            center - Offset(radius * .2f, radius * .35f), radius * 1.4f), radius * 1.5f, center)
                    }
                    if (feather > .01f) {
                        val rim = maxOf(area.width, area.height) / 2f
                        drawRect(Brush.radialGradient(0f to Color.Black, (1f - feather) to Color.Black,
                            1f to Color.Transparent, center = center, radius = rim),
                            area.topLeft, area.size, blendMode = BlendMode.DstIn)
                    }
                    drawContext.canvas.restore()
                }
            }
        }
    })
}

@Composable
internal fun NeuralMixEmblem(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = remember { MixPolygonShape(MaterialShapes.PuffyDiamond) }
    Box(modifier.size(40.dp).clip(shape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_smart_mix), null, Modifier.size(22.dp), tint = colors.onPrimaryContainer)
    }
}

@Composable
internal fun NeuralMixButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    secondary: Boolean = false,
    busy: Boolean = false,
    shape: Shape = RoundedCornerShape(50),
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val palette = neuralMixPalette()
    val colors = MaterialTheme.colorScheme
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = remember { MotionScheme.expressive() }
    val compression = animateFloatAsState(if (pressed) .97f else 1f, motion.fastSpatialSpec(), label = "mix_press")
    val illuminated = !secondary && (enabled || busy)
    val phase = mixPhase(periodMillis = 11000, animated = illuminated)
    val flow = mixPhase(periodMillis = 32000, animated = illuminated)
    val mesh = remember(palette, phase, flow) {
        mixMesh(palette, phase, shaded = false, sway = 1.3f, colorFlow = flow)
    }
    val illumination = animateFloatAsState(if (illuminated) 1f else 0f,
        motion.defaultEffectsSpec(), label = "mix_action_light")
    Button(
        onClick, enabled = enabled,
        modifier = modifier.heightIn(min = 60.dp).graphicsLayer {
            scaleX = compression.value; scaleY = compression.value
        }.clip(shape).drawWithCache {
            onDrawBehind {
                drawRect(if (secondary) colors.secondaryContainer else palette.panel)
                if (illumination.value > 0f) {
                    with(mesh) { draw(size, alpha = illumination.value) }
                    drawRect(Brush.verticalGradient(listOf(palette.surface.copy(alpha = .20f), Color.Transparent), endY = size.height * .72f))
                }
            }
        },
        interactionSource = interaction,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = if (secondary) colors.onSecondaryContainer else palette.onAction,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = if (busy) {
                if (secondary) colors.onSecondaryContainer else palette.onAction
            } else colors.onSurface.copy(alpha = .38f),
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
internal fun NeuralMixChoice(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = remember { MotionScheme.expressive() }
    val corner by animateDpAsState(if (selected) 16.dp else 28.dp,
        motion.fastSpatialSpec(), label = "mix_choice_shape")
    FilterChip(
        selected, onClick, enabled = enabled, shape = RoundedCornerShape(corner),
        label = { Text(label, fontFamily = GoogleSansRounded) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerHigh,
            selectedContainerColor = colors.secondaryContainer,
            selectedLabelColor = colors.onSecondaryContainer,
        ),
        border = null,
    )
}
