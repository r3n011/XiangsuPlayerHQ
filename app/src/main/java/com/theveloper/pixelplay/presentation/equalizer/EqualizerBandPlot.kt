@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.theveloper.pixelplay.presentation.equalizer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.HapticFeedbackConstantsCompat
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.equalizer.EqualizerPreset
import com.theveloper.pixelplay.presentation.utils.LocalAppHapticsConfig
import com.theveloper.pixelplay.presentation.utils.performAppCompatHapticFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.roundToInt

private const val BANDS = 10
internal const val EQ_MAX_DB = 15
private const val READOUT_MS = 2_500L
private const val DOUBLE_TAP_MS = 300L
private val PlotInset = 12.dp
private val HandleRadius = 6.dp
private val DraggedHandleRadius = 9.dp
private val HaloRadius = 20.dp
private val GrabReach = 28.dp

/** Slopes for a smooth curve through [ys] that never passes the values it connects. */
internal fun monotoneSlopes(ys: FloatArray, step: Float, out: FloatArray) {
    val last = ys.lastIndex
    for (i in 0..last) {
        val before = if (i > 0) (ys[i] - ys[i - 1]) / step else 0f
        val after = if (i < last) (ys[i + 1] - ys[i]) / step else 0f
        out[i] = when {
            i == 0 || i == last || before * after <= 0f -> 0f
            else -> 2f * before * after / (before + after)
        }
    }
}

/** Replaces this path with the curve through [ys], from [startX] in even [step]s. */
internal fun Path.setCurve(ys: FloatArray, startX: Float, step: Float, slopes: FloatArray) {
    monotoneSlopes(ys, step, slopes)
    rewind()
    moveTo(startX, ys[0])
    val third = step / 3f
    for (i in 0 until ys.lastIndex) {
        val x = startX + step * i
        cubicTo(
            x + third, ys[i] + slopes[i] * third,
            x + step - third, ys[i + 1] - slopes[i + 1] * third,
            x + step, ys[i + 1],
        )
    }
}

/** A preset's shape at a glance, for lists. */
@Composable
internal fun MiniCurve(bands: List<Int>, color: androidx.compose.ui.graphics.Color, zeroColor: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier.drawWithCache {
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val inset = stroke.width
            val middle = size.height / 2f
            val range = bands.maxOfOrNull { abs(it) }?.coerceIn(9, EQ_MAX_DB) ?: 9
            val perDb = (middle - inset) / range
            val ys = FloatArray(bands.size) { middle - (bands.getOrElse(it) { 0 }) * perDb }
            val path = Path().apply {
                setCurve(ys, inset, (size.width - 2 * inset) / (bands.size - 1).coerceAtLeast(1), FloatArray(bands.size))
            }
            onDrawBehind {
                drawLine(zeroColor, Offset(inset, middle), Offset(size.width - inset, middle), 1.dp.toPx())
                drawPath(path, color, style = stroke)
            }
        },
    )
}

@Stable
internal class BandPlotState {
    var activeBand by mutableStateOf<Int?>(null)
        private set
    var isTouched by mutableStateOf(false)
        private set
    var isDragging by mutableStateOf(false)
        internal set
    internal var shownBand by mutableIntStateOf(0)
        private set
    private var touches by mutableIntStateOf(0)
    internal var finishedDrags by mutableIntStateOf(0)
        private set

    internal fun touch(band: Int) {
        shownBand = band
        activeBand = band
        isTouched = true
        touches++
    }

    internal fun release() {
        isTouched = false
        if (isDragging) finishedDrags++
        isDragging = false
    }

    internal fun hideReadout() { activeBand = null }

    internal fun peek(band: Int) {
        touch(band)
        release()
    }

    internal suspend fun hideReadoutWhenIdle() {
        snapshotFlow { touches to isTouched }.collectLatest { (_, touched) ->
            if (touched) return@collectLatest
            delay(READOUT_MS)
            activeBand = null
        }
    }
}

@Composable
internal fun BandPlot(
    levels: State<List<Int>>,
    state: BandPlotState,
    isOn: Boolean,
    isEditable: Boolean,
    onBandChange: (Int, Int) -> Unit,
    onBandChangeFinished: () -> Unit,
    onBandReset: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(state) { state.hideReadoutWhenIdle() }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier = modifier) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                BandCanvas(levels, state, isOn, isEditable, onBandChange, onBandChangeFinished, onBandReset)
                BandSemantics(levels, isEditable, onBandChange, onBandChangeFinished, onBandReset, state)
            }
            FrequencyLabels(state, Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun BandCanvas(
    levels: State<List<Int>>,
    state: BandPlotState,
    isOn: Boolean,
    isEditable: Boolean,
    onBandChange: (Int, Int) -> Unit,
    onBandChangeFinished: () -> Unit,
    onBandReset: (Int) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val shown = remember { FloatArray(BANDS) { levels.value.getOrElse(it) { 0 }.toFloat() } }
    var frame by remember { mutableIntStateOf(0) }
    val presetSpec = motion.defaultSpatialSpec<Float>()
    LaunchedEffect(levels, shown) {
        val from = FloatArray(BANDS)
        snapshotFlow { Triple(levels.value, state.isDragging, state.finishedDrags) }.collectLatest { (next, isDragging) ->
            if (isDragging || shown.indices.all { shown[it] == next.getOrElse(it) { 0 }.toFloat() }) return@collectLatest
            shown.copyInto(from)
            Animatable(0f).animateTo(1f, presetSpec) {
                for (i in shown.indices) shown[i] = from[i] + (next.getOrElse(i) { 0 } - from[i]) * value
                frame++
            }
        }
    }
    val onFraction = animateFloatAsState(if (isOn && isEditable) 1f else if (isOn) 1f else 0f, motion.fastSpatialSpec(), label = "eqOn")
    val grab = animateFloatAsState(if (state.isTouched) 1f else 0f, motion.fastSpatialSpec(), label = "eqGrab")
    val view = LocalView.current
    val haptics = LocalAppHapticsConfig.current
    val change by rememberUpdatedState(onBandChange)
    val finish by rememberUpdatedState(onBandChangeFinished)
    val reset by rememberUpdatedState(onBandReset)
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val zeroColor = MaterialTheme.colorScheme.outlineVariant

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(isEditable) {
                if (!isEditable) return@pointerInput
                var tappedBand = -1
                var tappedAt = 0L
                fun tick(level: Int) = performAppCompatHapticFeedback(
                    view, haptics,
                    if (level == 0 || abs(level) == EQ_MAX_DB) HapticFeedbackConstantsCompat.SEGMENT_TICK
                    else HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK,
                )
                fun tap(band: Int, uptime: Long) {
                    if (band == tappedBand && uptime - tappedAt < DOUBLE_TAP_MS) {
                        tappedBand = -1
                        if (levels.value.getOrElse(band) { 0 } != 0) tick(0)
                        reset(band)
                    } else {
                        tappedBand = band
                        tappedAt = uptime
                    }
                    state.peek(band)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val band = (down.position.x / size.width * BANDS).toInt().coerceIn(0, BANDS - 1)
                    val perDb = (size.height - 2 * PlotInset.toPx()) / (2 * EQ_MAX_DB)
                    val start = levels.value.getOrElse(band) { 0 }
                    val handleY = size.height / 2f - start * perDb
                    if (abs(down.position.y - handleY) > GrabReach.toPx()) {
                        waitForUpOrCancellation()?.let { tap(band, it.uptimeMillis) }
                        return@awaitEachGesture
                    }
                    state.touch(band)
                    try {
                        var moved = 0f
                        var last = start
                        fun follow() {
                            val position = (start - moved / perDb).coerceIn(-EQ_MAX_DB.toFloat(), EQ_MAX_DB.toFloat())
                            val level = levelFor(position)
                            shown[band] = if (level == 0) 0f else position
                            frame++
                            if (level == last) return
                            last = level
                            tick(level)
                            change(band, level)
                        }
                        val drag = awaitVerticalTouchSlopOrCancellation(down.id) { move, over ->
                            move.consume()
                            moved = over
                        }
                        if (drag != null) {
                            state.isDragging = true
                            follow()
                            verticalDrag(drag.id) {
                                moved += it.positionChange().y
                                it.consume()
                                follow()
                            }
                        } else {
                            currentEvent.changes.firstOrNull { it.id == down.id && !it.pressed && !it.isConsumed }
                                ?.let { tap(band, it.uptimeMillis) }
                        }
                    } finally {
                        state.release()
                        finish()
                    }
                }
            }
            .drawWithCache {
                val inset = PlotInset.toPx()
                val middle = size.height / 2f
                val perDb = (size.height - 2 * inset) / (2 * EQ_MAX_DB)
                val step = size.width / BANDS
                val ys = FloatArray(BANDS)
                val slopes = FloatArray(BANDS)
                val curve = Path()
                val fill = Path()
                val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val dash = 4.dp.toPx()
                val ghostStroke = Stroke(
                    width = 2.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, 2 * dash)),
                )
                fun Path.follow(fraction: Float) {
                    for (i in ys.indices) {
                        ys[i] = (middle - shown[i] * fraction * perDb).coerceIn(inset, size.height - inset)
                    }
                    setCurve(ys, step / 2f, step, slopes)
                }
                onDrawBehind {
                    frame
                    val on = onFraction.value
                    val visible = on.coerceIn(0f, 1f)
                    drawLine(zeroColor, Offset(0f, middle), Offset(size.width, middle), 1.dp.toPx())
                    if (visible < 1f) {
                        curve.follow(1f)
                        drawPath(curve, outline, alpha = 1f - visible, style = ghostStroke)
                    }
                    curve.follow(on)
                    fill.rewind()
                    fill.addPath(curve)
                    fill.lineTo(size.width - step / 2f, middle)
                    fill.lineTo(step / 2f, middle)
                    fill.close()
                    drawPath(fill, primary, alpha = 0.14f * visible)
                    drawPath(curve, outline, alpha = 1f - visible, style = stroke)
                    drawPath(curve, primary, alpha = visible, style = stroke)
                    if (!isEditable) return@onDrawBehind
                    val touched = grab.value.coerceAtLeast(0f)
                    for (i in ys.indices) {
                        val center = Offset(step * (i + 0.5f), ys[i])
                        val growth = if (i == state.shownBand) touched else 0f
                        if (growth > 0f) {
                            drawLine(zeroColor, Offset(center.x, 0f), Offset(center.x, size.height), 1.dp.toPx(), alpha = growth.coerceAtMost(1f))
                            drawCircle(primary, HaloRadius.toPx() * growth, center, alpha = 0.16f)
                        }
                        val radius = HandleRadius.toPx() + (DraggedHandleRadius - HandleRadius).toPx() * growth
                        drawCircle(primary, radius, center, alpha = visible)
                    }
                }
            },
    )
}

internal fun levelFor(db: Float): Int =
    if (abs(db) < 0.75f) 0 else db.roundToInt().coerceIn(-EQ_MAX_DB, EQ_MAX_DB)

@Composable
private fun BandSemantics(
    levels: State<List<Int>>,
    isEditable: Boolean,
    onBandChange: (Int, Int) -> Unit,
    onBandChangeFinished: () -> Unit,
    onBandReset: (Int) -> Unit,
    state: BandPlotState,
) {
    Row(modifier = Modifier.fillMaxSize()) {
        repeat(BANDS) { band ->
            val resources = LocalResources.current
            val name = stringResource(R.string.eq_band_frequency_cd, EqualizerPreset.BAND_FREQUENCIES_HZ[band].toString())
            Box(
                modifier = Modifier.weight(1f).fillMaxSize().semantics {
                    val level = levels.value.getOrElse(band) { 0 }
                    contentDescription = name
                    stateDescription = resources.getString(R.string.eq_band_gain_cd, signedDb(level))
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = level.toFloat(),
                        range = -EQ_MAX_DB.toFloat()..EQ_MAX_DB.toFloat(),
                        steps = 2 * EQ_MAX_DB - 1,
                    )
                    if (!isEditable) {
                        disabled()
                        return@semantics
                    }
                    setProgress { target ->
                        state.peek(band)
                        onBandChange(band, target.roundToInt())
                        onBandChangeFinished()
                        true
                    }
                    if (band == state.shownBand) onClick { onBandReset(band); true }
                },
            )
        }
    }
}

@Composable
private fun FrequencyLabels(state: BandPlotState, modifier: Modifier = Modifier) {
    val stride = if (LocalDensity.current.fontScale > 1.3f) 2 else 1
    Row(modifier = modifier.fillMaxWidth().height(16.dp * LocalDensity.current.fontScale).clearAndSetSemantics {}) {
        EqualizerPreset.BAND_FREQUENCIES_HZ.forEachIndexed { band, hz ->
            val isActive by remember(state, band) {
                derivedStateOf { state.activeBand == band }
            }
            if (band % stride == 0) {
                Text(
                    text = if (hz < 1_000) hz.toString() else "${hz / 1_000}k",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isActive) FontWeight.Bold else null,
                    color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f).wrapContentWidth(unbounded = true),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

internal fun signedDb(db: Int): String = if (db > 0) "\u200E+$db" else "\u200E$db"

@Composable
internal fun bandLabel(hz: Int): String = if (hz < 1_000) {
    stringResource(R.string.audio_value_hz, hz.toString())
} else {
    stringResource(R.string.audio_value_khz, (hz / 1_000).toString())
}
