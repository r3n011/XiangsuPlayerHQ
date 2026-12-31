package com.theveloper.pixelplay.presentation.components

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.data.preferences.CollagePattern
import com.theveloper.pixelplay.utils.shapes.RoundedStarShape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The classic hand-placed collage, preserved from the original PixelPlayer implementation. */
@Stable
data class Config(
    val size: Dp,
    val width: Dp,
    val height: Dp,
    val align: Alignment,
    val rot: Float,
    val shape: Shape,
    val offsetX: Dp,
    val offsetY: Dp,
    val motion: ClassicMotion = ClassicMotion.None,
)

sealed interface ClassicMotion {
    data object None : ClassicMotion
    data class Rock(val degrees: Float, val frequency: Float = 1f) : ClassicMotion
    data class Drift(val x: Dp, val y: Dp, val frequency: Float = 1f) : ClassicMotion
    class Turn(val degreesPerSecond: Float, val starAt: (angle: Float) -> RoundedStarShape) : ClassicMotion
}

internal fun classicCollageConfigs(min: Dp, boxMaxHeight: Dp): List<Config> = listOf(
    Config(size = min * 0.8f, width = min * 0.48f, height = min * 0.8f, align = Alignment.Center, rot = 45f, shape = RoundedCornerShape(percent = 50), offsetX = 0.dp, offsetY = 0.dp, motion = ClassicMotion.Rock(degrees = 5f, frequency = 1f)),
    Config(size = min * 0.4f, width = min * 0.24f, height = min * 0.24f, align = Alignment.TopStart, rot = 0f, shape = CircleShape, offsetX = (300.dp * 0.05f), offsetY = (boxMaxHeight * 0.05f), motion = ClassicMotion.Drift(x = 3.dp, y = 2.dp, frequency = 1f)),
    Config(size = min * 0.4f, width = min * 0.24f, height = min * 0.24f, align = Alignment.BottomEnd, rot = 0f, shape = CircleShape, offsetX = -(300.dp * 0.05f), offsetY = -(boxMaxHeight * 0.05f), motion = ClassicMotion.Drift(x = (-3).dp, y = (-2).dp, frequency = 0.8f)),
    Config(size = min * 0.6f, width = min * 0.35f, height = min * 0.35f, align = Alignment.TopStart, rot = -20f, shape = RoundedCornerShape(20.dp), offsetX = (300.dp * 0.1f), offsetY = (boxMaxHeight * 0.1f), motion = ClassicMotion.Rock(degrees = -4f, frequency = 1.25f)),
    Config(size = min * 0.9f, width = min * 0.9f, height = min * 0.9f, align = Alignment.BottomEnd, rot = 0f, shape = RoundedStarShape(sides = 6, curve = 0.09, rotation = 45f), offsetX = 42.dp, offsetY = 0.dp, motion = ClassicMotion.Turn(degreesPerSecond = 10f) { angle -> RoundedStarShape(sides = 6, curve = 0.09, rotation = 45f + angle) })
)

enum class CollageShapeId(val spins: Boolean, val corners: List<Int>? = null) {
    COOKIE_4(true),
    COOKIE_6(true),
    COOKIE_7(true),
    COOKIE_9(true),
    COOKIE_12(true),
    SUNNY(true),
    VERY_SUNNY(true),
    FLOWER(true),
    SOFT_BURST(true),
    CLOVER_4(true),
    CLOVER_8(true),
    CIRCLE(false),
    SQUIRCLE(false),
    HEART(false),
    PUFFY(false),
    DIAMOND(false),
    CELL_SQUIRCLE(false, listOf(28, 28, 28, 28)),
    CELL_STADIUM(false, listOf(50, 50, 50, 50)),
    CELL_LEAF_A(false, listOf(50, 12, 50, 12)),
    CELL_LEAF_B(false, listOf(12, 50, 12, 50)),
    CELL_ARCH_UP(false, listOf(50, 50, 14, 14)),
    CELL_ARCH_DOWN(false, listOf(14, 14, 50, 50)),
}

enum class SlotMotion {
    NONE,
    SPIN,
    SWAY,
    BREATHE,
    MORPH,
}

@Immutable
data class CollageSlot(
    val shape: CollageShapeId,
    val cx: Float,
    val cy: Float,
    val w: Float,
    val h: Float = w,
    val dir: Int = 1,
    val motion: SlotMotion = if (shape.spins) SlotMotion.SPIN else SlotMotion.NONE,
    val morphTo: CollageShapeId? = null,
)

@Immutable
data class SlotRect(val cx: Float, val cy: Float, val w: Float, val h: Float)

@Immutable
class CollageLayout(
    val slots: List<CollageSlot>,
    val rectsAt: ((cycle: Float) -> List<SlotRect>)? = null,
    internal val rectsInto: ((cycle: Float, out: FloatArray) -> Unit)? = null,
) {
    val isDynamic: Boolean get() = rectsInto != null || rectsAt != null
    internal val longestEdges: FloatArray by lazy(LazyThreadSafetyMode.NONE) {
        FloatArray(slots.size).also { longest ->
            val samples = if (isDynamic) 12 else 1
            for (sample in 0 until samples) {
                rects(sample / samples.toFloat()).forEachIndexed { i, rect ->
                    longest[i] = maxOf(longest[i], rect.w, rect.h)
                }
            }
        }
    }

    fun rects(cycle: Float): List<SlotRect> {
        rectsAt?.let { return it(cycle) }
        val into = rectsInto
        if (into != null) {
            val coords = FloatArray(slots.size * 4)
            into(cycle, coords)
            return List(slots.size) { i ->
                val o = i * 4
                SlotRect(coords[o], coords[o + 1], coords[o + 2], coords[o + 3])
            }
        }
        return slots.map { SlotRect(it.cx, it.cy, it.w, it.h) }
    }
}

object CollageLayouts {
    const val MIN_GAP = 0.03f
    const val MAX_SWAY_DEGREES = 7f
    const val CYCLE_SECONDS = 7f

    fun layoutFor(pattern: CollagePattern): CollageLayout = when (pattern) {
        CollagePattern.CLASSIC -> CollageLayout(emptyList())
        CollagePattern.COOKIE_GARDEN -> cookieGarden
        CollagePattern.ORBIT -> orbit
        CollagePattern.PYRAMID -> pyramid
        CollagePattern.PLAYGROUND -> playground
        CollagePattern.CASCADE -> cascade
        CollagePattern.GALLERY -> gallery
        CollagePattern.CONFETTI -> confetti
        CollagePattern.SHAPESHIFT -> shapeshift
        CollagePattern.FLUX -> flux
        CollagePattern.SEESAW -> seesaw
    }

    private fun slot(
        shape: CollageShapeId, cx: Float, cy: Float, w: Float, h: Float = w, dir: Int = 1,
        motion: SlotMotion = if (shape.spins) SlotMotion.SPIN else SlotMotion.NONE,
        morphTo: CollageShapeId? = null,
    ) = CollageSlot(shape, cx, cy, w, h, dir, motion, morphTo)

    private val cookieGarden = CollageLayout(
        listOf(
            slot(CollageShapeId.COOKIE_9, 0.34f, 0.36f, 0.54f, dir = 1),
            slot(CollageShapeId.COOKIE_6, 0.80f, 0.20f, 0.30f, dir = -1),
            slot(CollageShapeId.COOKIE_12, 0.83f, 0.56f, 0.26f, dir = 1),
            slot(CollageShapeId.COOKIE_7, 0.17f, 0.81f, 0.30f, dir = -1),
            slot(CollageShapeId.COOKIE_4, 0.52f, 0.80f, 0.32f, dir = 1),
            slot(CollageShapeId.SUNNY, 0.88f, 0.86f, 0.20f, dir = -1),
        )
    )

    private val orbit = CollageLayout(
        buildList {
            add(slot(CollageShapeId.VERY_SUNNY, 0.5f, 0.5f, 0.32f, dir = 1))
            val ring = listOf(
                slot(CollageShapeId.SQUIRCLE, 0f, 0f, 0.22f, motion = SlotMotion.SWAY),
                slot(CollageShapeId.COOKIE_7, 0f, 0f, 0.24f, dir = -1),
                slot(CollageShapeId.HEART, 0f, 0f, 0.22f, motion = SlotMotion.BREATHE),
                slot(CollageShapeId.COOKIE_12, 0f, 0f, 0.24f, dir = 1),
                slot(CollageShapeId.PUFFY, 0f, 0f, 0.22f, motion = SlotMotion.SWAY),
            )
            ring.forEachIndexed { index, piece ->
                val angle = (-90.0 + index * 72.0) * PI / 180.0
                add(piece.copy(cx = 0.5f + 0.37f * cos(angle).toFloat(), cy = 0.5f + 0.37f * sin(angle).toFloat()))
            }
        }
    )

    private val pyramid = CollageLayout(
        listOf(
            slot(CollageShapeId.SQUIRCLE, 0.15f, 0.14f, 0.20f, motion = SlotMotion.BREATHE),
            slot(CollageShapeId.COOKIE_6, 0.50f, 0.14f, 0.24f, motion = SlotMotion.MORPH, morphTo = CollageShapeId.SQUIRCLE),
            slot(CollageShapeId.PUFFY, 0.85f, 0.14f, 0.20f, motion = SlotMotion.SWAY),
            slot(CollageShapeId.FLOWER, 0.28f, 0.47f, 0.34f, dir = -1),
            slot(CollageShapeId.SUNNY, 0.72f, 0.47f, 0.34f, dir = 1),
            slot(CollageShapeId.COOKIE_12, 0.50f, 0.80f, 0.36f, dir = -1),
        )
    )

    private val playground = CollageLayout(
        listOf(
            slot(CollageShapeId.SQUIRCLE, 0.20f, 0.22f, 0.36f, motion = SlotMotion.BREATHE),
            slot(CollageShapeId.COOKIE_9, 0.70f, 0.24f, 0.44f, dir = 1),
            slot(CollageShapeId.CELL_STADIUM, 0.30f, 0.61f, 0.56f, 0.22f, motion = SlotMotion.BREATHE),
            slot(CollageShapeId.FLOWER, 0.80f, 0.66f, 0.28f, dir = -1),
            slot(CollageShapeId.HEART, 0.14f, 0.88f, 0.20f, motion = SlotMotion.SWAY),
            slot(CollageShapeId.COOKIE_12, 0.50f, 0.87f, 0.22f, motion = SlotMotion.MORPH, morphTo = CollageShapeId.SQUIRCLE),
        )
    )

    private val cascade = CollageLayout(
        listOf(
            slot(CollageShapeId.COOKIE_7, 0.24f, 0.24f, 0.44f, dir = 1),
            slot(CollageShapeId.COOKIE_12, 0.66f, 0.17f, 0.28f, dir = -1),
            slot(CollageShapeId.SUNNY, 0.82f, 0.48f, 0.30f, dir = 1),
            slot(CollageShapeId.HEART, 0.50f, 0.58f, 0.24f, motion = SlotMotion.BREATHE),
            slot(CollageShapeId.SQUIRCLE, 0.18f, 0.68f, 0.24f, motion = SlotMotion.SWAY),
            slot(CollageShapeId.FLOWER, 0.74f, 0.84f, 0.30f, dir = -1),
        )
    )

    private val gallery = CollageLayout(
        listOf(
            slot(CollageShapeId.SQUIRCLE, 0.25f, 0.25f, 0.46f, motion = SlotMotion.BREATHE),
            slot(CollageShapeId.CELL_STADIUM, 0.76f, 0.12f, 0.44f, 0.20f, motion = SlotMotion.BREATHE),
            slot(CollageShapeId.PUFFY, 0.65f, 0.38f, 0.18f, motion = SlotMotion.SWAY),
            slot(CollageShapeId.COOKIE_9, 0.88f, 0.40f, 0.18f, dir = 1),
            slot(CollageShapeId.HEART, 0.19f, 0.74f, 0.34f, motion = SlotMotion.BREATHE),
            slot(CollageShapeId.CELL_ARCH_UP, 0.70f, 0.75f, 0.46f, 0.36f, motion = SlotMotion.BREATHE),
        )
    )

    private val confetti = CollageLayout(
        listOf(
            slot(CollageShapeId.CLOVER_8, 0.20f, 0.20f, 0.30f, dir = 1),
            slot(CollageShapeId.DIAMOND, 0.62f, 0.14f, 0.22f, motion = SlotMotion.SWAY),
            slot(CollageShapeId.COOKIE_6, 0.88f, 0.34f, 0.22f, dir = -1),
            slot(CollageShapeId.SQUIRCLE, 0.50f, 0.50f, 0.28f, motion = SlotMotion.BREATHE),
            slot(CollageShapeId.HEART, 0.17f, 0.74f, 0.26f, motion = SlotMotion.SWAY),
            slot(CollageShapeId.SOFT_BURST, 0.78f, 0.82f, 0.32f, dir = 1),
        )
    )

    private val shapeshift = CollageLayout(
        listOf(
            slot(CollageShapeId.COOKIE_9, 0.27f, 0.27f, 0.50f, motion = SlotMotion.MORPH, morphTo = CollageShapeId.SQUIRCLE),
            slot(CollageShapeId.FLOWER, 0.775f, 0.225f, 0.41f, motion = SlotMotion.MORPH, morphTo = CollageShapeId.CIRCLE),
            slot(CollageShapeId.CLOVER_4, 0.66f, 0.57f, 0.18f, motion = SlotMotion.MORPH, morphTo = CollageShapeId.SQUIRCLE),
            slot(CollageShapeId.SUNNY, 0.89f, 0.57f, 0.18f, motion = SlotMotion.MORPH, morphTo = CollageShapeId.CIRCLE),
            slot(CollageShapeId.PUFFY, 0.18f, 0.73f, 0.32f, motion = SlotMotion.MORPH, morphTo = CollageShapeId.COOKIE_7),
            slot(CollageShapeId.HEART, 0.515f, 0.855f, 0.25f, motion = SlotMotion.MORPH, morphTo = CollageShapeId.PUFFY),
        )
    )

    private const val GRID_GAP = 0.035f
    private const val GRID_MARGIN = 0.01f
    private fun oscillation(cycle: Float): Float = 0.5f - 0.5f * cos(2f * PI.toFloat() * cycle)
    private class Cell(val c0: Int, val c1: Int, val r0: Int, val r1: Int)

    private val flux: CollageLayout = run {
        val cells = arrayOf(
            Cell(0, 1, 0, 1), Cell(2, 2, 0, 0), Cell(2, 2, 1, 1),
            Cell(0, 0, 2, 2), Cell(1, 1, 2, 2), Cell(2, 2, 2, 2),
        )
        val shapes = listOf(
            CollageShapeId.CELL_SQUIRCLE, CollageShapeId.CELL_ARCH_DOWN, CollageShapeId.CELL_LEAF_A,
            CollageShapeId.CELL_LEAF_B, CollageShapeId.CELL_STADIUM, CollageShapeId.CELL_ARCH_UP,
        )
        fun fill(cycle: Float, out: FloatArray) {
            val tx = oscillation(cycle)
            val wx0 = 1f + (0.7f - 1f) * tx
            val wx1 = 1f + (0.7f - 1f) * tx
            val wx2 = 0.7f + (1.2f - 0.7f) * tx
            val avail = 1f - 2f * GRID_MARGIN - GRID_GAP * 2f
            val invX = avail / (wx0 + wx1 + wx2)
            val xw0 = wx0 * invX; val xw1 = wx1 * invX; val xw2 = wx2 * invX
            val xPos = floatArrayOf(GRID_MARGIN, GRID_MARGIN + xw0 + GRID_GAP, GRID_MARGIN + xw0 + xw1 + GRID_GAP * 2)
            val xW = floatArrayOf(xw0, xw1, xw2)
            val ty = oscillation(cycle - 0.25f)
            val wy0 = 1f + (0.7f - 1f) * ty
            val wy1 = 1f + (0.7f - 1f) * ty
            val wy2 = 0.7f + (1.2f - 0.7f) * ty
            val invY = avail / (wy0 + wy1 + wy2)
            val yh0 = wy0 * invY; val yh1 = wy1 * invY; val yh2 = wy2 * invY
            val yPos = floatArrayOf(GRID_MARGIN, GRID_MARGIN + yh0 + GRID_GAP, GRID_MARGIN + yh0 + yh1 + GRID_GAP * 2)
            val yH = floatArrayOf(yh0, yh1, yh2)
            for (i in cells.indices) {
                val c = cells[i]
                val x0 = xPos[c.c0]
                val x1 = xPos[c.c1] + xW[c.c1]
                val y0 = yPos[c.r0]
                val y1 = yPos[c.r1] + yH[c.r1]
                val o = i * 4
                out[o] = (x0 + x1) * 0.5f
                out[o + 1] = (y0 + y1) * 0.5f
                out[o + 2] = x1 - x0
                out[o + 3] = y1 - y0
            }
        }
        val first = FloatArray(cells.size * 4).also { fill(0f, it) }
        CollageLayout(
            slots = shapes.mapIndexed { i, shape ->
                val o = i * 4
                CollageSlot(shape, first[o], first[o + 1], first[o + 2], first[o + 3], motion = SlotMotion.NONE)
            },
            rectsInto = ::fill,
        )
    }

    private val seesaw: CollageLayout = run {
        val shapes = listOf(
            CollageShapeId.CELL_LEAF_A, CollageShapeId.CELL_STADIUM,
            CollageShapeId.CELL_STADIUM, CollageShapeId.CELL_LEAF_B,
            CollageShapeId.CELL_ARCH_UP, CollageShapeId.CELL_SQUIRCLE,
        )
        val columnWidth = (1f - 2f * GRID_MARGIN - 2f * GRID_GAP) / 3f
        val half = columnWidth * 0.5f
        val height = 1f - 2f * GRID_MARGIN - GRID_GAP
        val twoPi = 2f * PI.toFloat()
        fun fill(cycle: Float, out: FloatArray) {
            for (column in 0 until 3) {
                val fraction = 0.5f + 0.2f * sin(twoPi * (cycle + column / 3f))
                val top = height * fraction
                val bottom = height - top
                val cx = GRID_MARGIN + column * (columnWidth + GRID_GAP) + half
                val topOffset = column * 8
                out[topOffset] = cx
                out[topOffset + 1] = GRID_MARGIN + top * 0.5f
                out[topOffset + 2] = columnWidth
                out[topOffset + 3] = top
                val bottomOffset = topOffset + 4
                out[bottomOffset] = cx
                out[bottomOffset + 1] = GRID_MARGIN + top + GRID_GAP + bottom * 0.5f
                out[bottomOffset + 2] = columnWidth
                out[bottomOffset + 3] = bottom
            }
        }
        val first = FloatArray(shapes.size * 4).also { fill(0f, it) }
        CollageLayout(
            slots = shapes.mapIndexed { i, shape ->
                val o = i * 4
                CollageSlot(shape, first[o], first[o + 1], first[o + 2], first[o + 3], motion = SlotMotion.NONE)
            },
            rectsInto = ::fill,
        )
    }
}
