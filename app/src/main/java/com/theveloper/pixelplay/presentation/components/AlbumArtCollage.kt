@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.theveloper.pixelplay.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.toPath
import coil.size.Size as CoilSize
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.preferences.CollageMotion
import com.theveloper.pixelplay.data.preferences.CollagePattern
import com.theveloper.pixelplay.data.preferences.CollageSpacing
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private const val SPIN_DEGREES_PER_SECOND = 12f

private fun CollageMotion.rate(): Float = when (this) {
    CollageMotion.STILL -> 0f
    CollageMotion.GENTLE -> 1f
    CollageMotion.LIVELY -> 2.6f
}

private fun morphProgress(cycle: Float, phase: Float): Float {
    val raw = 0.5f + 0.75f * sin(2f * PI.toFloat() * (cycle + phase))
    val t = raw.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Upstream PixelPlayer collage: each pattern has its own Material 3 Expressive shape layout and
 * its own animation (spin / sway / breathe / morph / grid resize). Classic keeps the original
 * hand-placed layout and motion.
 */
@Composable
fun AlbumArtCollage(
    songs: ImmutableList<Song>,
    modifier: Modifier = Modifier,
    height: Dp = 400.dp,
    padding: Dp = 0.dp,
    pattern: CollagePattern = CollagePattern.default,
    motion: CollageMotion = CollageMotion.default,
    spacing: CollageSpacing = CollageSpacing.default,
    animate: Boolean = true,
    animateEntrance: Boolean = true,
    onSongClick: (Song) -> Unit,
) {
    val songsToShow = remember(songs) {
        (songs.take(6) + List(6 - songs.size.coerceAtMost(6)) { null }).toImmutableList()
    }
    val clock = remember { mutableFloatStateOf(0f) }
    val rate = if (animate) motion.rate() else 0f
    LaunchedEffect(rate) {
        if (rate <= 0f) return@LaunchedEffect
        var last = -1L
        while (true) {
            withFrameNanos { now ->
                if (last >= 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                    clock.floatValue = (clock.floatValue + dt * rate) % 10000f
                }
                last = now
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(if (height == Dp.Unspecified) Modifier.fillMaxHeight() else Modifier.height(height))
            .padding(padding)
    ) {
        if (pattern == CollagePattern.CLASSIC) {
            ClassicCollage(songsToShow, clock, maxHeight, onSongClick)
        } else {
            val layout = remember(pattern) { CollageLayouts.layoutFor(pattern) }
            val side = minOf(maxWidth, maxHeight)
            val density = LocalDensity.current
            val sidePx = with(density) { side.toPx() }
            Box(Modifier.size(side).align(Alignment.Center)) {
                layout.slots.forEachIndexed { index, slot ->
                    val song = songsToShow.getOrNull(index)
                    val phase = index * 0.37f
                    val cycle: () -> Float = { clock.floatValue / CollageLayouts.CYCLE_SECONDS }
                    val rectProvider: () -> SlotRect = if (layout.isDynamic) {
                        { layout.rects(cycle())[index] }
                    } else {
                        { SlotRect(slot.cx, slot.cy, slot.w, slot.h) }
                    }
                    val staticShape = remember(slot.shape, slot.morphTo) {
                        if (slot.motion == SlotMotion.MORPH && slot.morphTo != null) null
                        else collageShape(slot.shape)
                    }
                    val morph = remember(slot.shape, slot.morphTo) {
                        if (slot.motion == SlotMotion.MORPH && slot.morphTo != null) {
                            Morph(collagePolygon(slot.shape).normalized(), collagePolygon(slot.morphTo).normalized())
                        } else null
                    }
                    Box(
                        modifier = Modifier
                            .layout { measurable, _ ->
                                val r = rectProvider()
                                val w = (r.w * spacing.shapeScale * sidePx).roundToInt().coerceAtLeast(1)
                                val h = (r.h * spacing.shapeScale * sidePx).roundToInt().coerceAtLeast(1)
                                val left = (r.cx * sidePx - w / 2f).roundToInt()
                                val top = (r.cy * sidePx - h / 2f).roundToInt()
                                val placeable = measurable.measure(Constraints.fixed(w, h))
                                layout(placeable.width, placeable.height) { placeable.place(left, top) }
                            }
                            .graphicsLayer {
                                val p = cycle()
                                val t = clock.floatValue
                                var scale = 1f
                                var rotation = 0f
                                when (slot.motion) {
                                    SlotMotion.SPIN -> {
                                        val speed = SPIN_DEGREES_PER_SECOND * (0.14f / (slot.w / 2f)).coerceIn(0.6f, 1.4f)
                                        rotation = (slot.dir * t * speed + phase * 100f) % 360f
                                    }
                                    SlotMotion.SWAY -> rotation = CollageLayouts.MAX_SWAY_DEGREES * 0.9f *
                                        sin(2f * PI.toFloat() * (p * 0.8f + phase))
                                    SlotMotion.BREATHE -> scale = 1f - 0.06f * (0.5f + 0.5f * sin(2f * PI.toFloat() * (p * 0.8f + phase)))
                                    SlotMotion.MORPH -> {
                                        if (morph != null) {
                                            this.shape = MorphFrameShape(morph, morphProgress(p, phase))
                                            clip = true
                                        }
                                    }
                                    SlotMotion.NONE -> Unit
                                }
                                scaleX = scale
                                scaleY = scale
                                rotationZ = rotation
                                if (slot.motion != SlotMotion.MORPH && staticShape != null) {
                                    this.shape = staticShape
                                    clip = true
                                }
                            }
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { song?.let(onSongClick) }
                    ) {
                        if (song != null) {
                            SmartImage(
                                model = song.albumArtUriString,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                targetSize = CoilSize(384, 384),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        if (songs.isEmpty()) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.rounded_music_note_24),
                    contentDescription = null,
                    modifier = Modifier.size(100.dp),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                )
            }
        }
    }
}

@Composable
private fun ClassicCollage(
    songs: ImmutableList<Song?>,
    clock: androidx.compose.runtime.State<Float>,
    boxMaxHeight: Dp,
    onSongClick: (Song) -> Unit,
) {
    val density = LocalDensity.current
    val configs = remember(boxMaxHeight) {
        val min = minOf(300.dp, boxMaxHeight)
        classicCollageConfigs(min, boxMaxHeight)
    }
    Column(Modifier.fillMaxSize()) {
        listOf(0 to 0.6f, 3 to 0.4f).forEach { (startIndex, heightFraction) ->
            Box(Modifier.fillMaxWidth().height(boxMaxHeight * heightFraction)) {
                configs.drop(startIndex).take(3).forEachIndexed { j, cfg ->
                    val index = startIndex + j
                    val song = songs.getOrNull(index) ?: return@forEachIndexed
                    val move = cfg.motion
                    val phase = index * 0.85f
                    val xPx = with(density) { cfg.offsetX.toPx() }
                    val yPx = with(density) { cfg.offsetY.toPx() }
                    val driftX = with(density) { if (move is ClassicMotion.Drift) move.x.toPx() else 0f }
                    val driftY = with(density) { if (move is ClassicMotion.Drift) move.y.toPx() else 0f }
                    Box(
                        modifier = Modifier
                            .size(cfg.width, cfg.height)
                            .align(cfg.align)
                            .graphicsLayer {
                                val p = clock.value
                                translationX = xPx + if (move is ClassicMotion.Drift) driftX * sin(2f * PI.toFloat() * p * move.frequency + phase) else 0f
                                translationY = yPx + if (move is ClassicMotion.Drift) driftY * sin(4f * PI.toFloat() * p * move.frequency + phase) else 0f
                                rotationZ = when (move) {
                                    is ClassicMotion.Rock -> cfg.rot + move.degrees * sin(2f * PI.toFloat() * p * move.frequency + phase)
                                    is ClassicMotion.Turn -> cfg.rot + move.degreesPerSecond * p % 360f
                                    else -> cfg.rot
                                }
                                if (move !is ClassicMotion.Turn) {
                                    shape = cfg.shape
                                    clip = true
                                } else {
                                    shape = move.starAt(move.degreesPerSecond * p % 360f)
                                    clip = true
                                }
                            }
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSongClick(song) }
                    ) {
                        SmartImage(
                            model = song.albumArtUriString,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            targetSize = CoilSize(384, 384),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

private class PolygonShape(private val polygon: RoundedPolygon) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = polygon.toPath()
        val bounds = path.computeBounds()
        val scale = minOf(size.width / bounds.width(), size.height / bounds.height())
        path.transform(
            android.graphics.Matrix().apply {
                setScale(scale, scale)
                postTranslate(size.width / 2f - bounds.centerX() * scale, size.height / 2f - bounds.centerY() * scale)
            }
        )
        return Outline.Generic(path.asComposePath())
    }
}

private class MorphFrameShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress.coerceIn(0f, 1f))
        val bounds = path.computeBounds()
        val scale = minOf(size.width / bounds.width(), size.height / bounds.height())
        path.transform(
            android.graphics.Matrix().apply {
                setScale(scale, scale)
                postTranslate(size.width / 2f - bounds.centerX() * scale, size.height / 2f - bounds.centerY() * scale)
            }
        )
        return Outline.Generic(path.asComposePath())
    }
}

private fun android.graphics.Path.computeBounds(): android.graphics.RectF =
    android.graphics.RectF().also { computeBounds(it, true) }

private fun collagePolygon(id: CollageShapeId): RoundedPolygon = when (id) {
    CollageShapeId.COOKIE_4 -> MaterialShapes.Cookie4Sided
    CollageShapeId.COOKIE_6 -> MaterialShapes.Cookie6Sided
    CollageShapeId.COOKIE_7 -> MaterialShapes.Cookie7Sided
    CollageShapeId.COOKIE_9 -> MaterialShapes.Cookie9Sided
    CollageShapeId.COOKIE_12 -> MaterialShapes.Cookie12Sided
    CollageShapeId.SUNNY -> MaterialShapes.Sunny
    CollageShapeId.VERY_SUNNY -> MaterialShapes.VerySunny
    CollageShapeId.FLOWER -> MaterialShapes.Flower
    CollageShapeId.SOFT_BURST -> MaterialShapes.SoftBurst
    CollageShapeId.CLOVER_4 -> MaterialShapes.Clover4Leaf
    CollageShapeId.CLOVER_8 -> MaterialShapes.Clover8Leaf
    CollageShapeId.CIRCLE -> MaterialShapes.Circle
    CollageShapeId.SQUIRCLE -> RoundedPolygon.rectangle(width = 2f, height = 2f, rounding = CornerRounding(0.62f, smoothing = 1f))
    CollageShapeId.HEART -> MaterialShapes.Heart
    CollageShapeId.PUFFY -> MaterialShapes.Puffy
    CollageShapeId.DIAMOND -> MaterialShapes.Diamond
    else -> RoundedPolygon.rectangle(width = 2f, height = 2f, rounding = CornerRounding(0.25f))
}

private fun collageShape(id: CollageShapeId): Shape {
    val corners = id.corners
    return if (corners != null) {
        RoundedCornerShape(
            topStartPercent = corners[0], topEndPercent = corners[1],
            bottomEndPercent = corners[2], bottomStartPercent = corners[3]
        )
    } else {
        PolygonShape(collagePolygon(id))
    }
}
