package com.theveloper.pixelplay.data.service.transition

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** 节拍网格分析结果：BPM、首拍相位与拍 / 小节长度。 */
data class BeatGridResult(
    val bpm: Double?,
    val firstBeatMs: Long?,
    val beatIntervalMs: Double,
    val barMs: Double,
)

/** 纯数学节拍检测：包络自相关 + 二次谐波增强 + 118BPM 先验，可在 JVM 单测。 */
object BeatGridMath {
    private const val MIN_BPM = 60.0
    private const val MAX_BPM = 200.0
    private const val FOLD_HIGH_BPM = 185.0
    private const val FOLD_LOW_BPM = 70.0
    private const val PRIOR_BPM = 118.0
    private const val PRIOR_WIDTH = 42.0
    private const val HARMONIC_WEIGHT = 0.35
    private const val MIN_ENVELOPE_SECONDS = 2.0

    /** 对起音包络做自相关并返回节拍网格；静音或过短返回空网格。 */
    fun analyzeEnvelope(envelope: FloatArray, framesPerSecond: Double): BeatGridResult {
        if (envelope.size < (framesPerSecond * MIN_ENVELOPE_SECONDS).toInt() || framesPerSecond <= 0.0) {
            return emptyResult()
        }
        val mean = envelope.average().toFloat()
        val centered = FloatArray(envelope.size) { envelope[it] - mean }
        var maxAbs = 0f
        for (value in centered) maxAbs = max(maxAbs, abs(value))
        if (maxAbs <= 0.00001f) return emptyResult()
        val scale = 1f / maxAbs
        for (index in centered.indices) centered[index] *= scale

        val minLag = max((framesPerSecond * 60.0 / MAX_BPM).roundToInt(), 1)
        val maxLag = min((framesPerSecond * 60.0 / 55.0).roundToInt(), centered.size / 2)
        if (maxLag <= minLag + 2) return emptyResult()

        var bestLag = 0
        var bestScore = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            var score = 0.0
            val overlap = centered.size - lag
            for (i in 0 until overlap) {
                score += (centered[i] * centered[i + lag]).toDouble()
            }
            score /= overlap

            val doubleLag = lag * 2
            if (doubleLag < centered.size) {
                var harmonic = 0.0
                val harmonicOverlap = centered.size - doubleLag
                for (i in 0 until harmonicOverlap) {
                    harmonic += (centered[i] * centered[i + doubleLag]).toDouble()
                }
                score += (harmonic / harmonicOverlap) * HARMONIC_WEIGHT
            }

            val bpm = 60.0 * framesPerSecond / lag
            val prior = exp(-0.5 * ((bpm - PRIOR_BPM) / PRIOR_WIDTH).pow(2))
            score *= 0.55 + 0.45 * prior
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }
        if (bestLag <= 0) return emptyResult()

        var bpm = 60.0 * framesPerSecond / bestLag
        while (bpm > FOLD_HIGH_BPM) bpm /= 2.0
        while (bpm < FOLD_LOW_BPM) bpm *= 2.0
        if (bpm < MIN_BPM || bpm > MAX_BPM) return emptyResult()

        val periodSeconds = 60.0 / bpm
        val steps = max((periodSeconds * framesPerSecond).roundToInt(), 1)
        var bestPhaseFrames = 0
        var bestPhaseScore = Float.NEGATIVE_INFINITY
        val phaseWindow = max((framesPerSecond * 0.03).roundToInt(), 1)
        for (step in 0 until steps) {
            var score = 0f
            var t = step.toDouble()
            var count = 0
            while (t < centered.size.toDouble() && count < 512) {
                val index = t.roundToInt()
                if (index in centered.indices) {
                    var local = 0f
                    val end = min(index + phaseWindow, centered.size)
                    for (j in index until end) local = max(local, centered[j])
                    score += local
                }
                t += periodSeconds * framesPerSecond
                count++
            }
            if (score > bestPhaseScore) {
                bestPhaseScore = score
                bestPhaseFrames = step
            }
        }

        var firstBeatFrames = bestPhaseFrames.toDouble()
        val onsetLimit = min((framesPerSecond * 1.2).roundToInt(), centered.size)
        var onsetIndex = -1
        var onsetValue = 0f
        for (i in 0 until onsetLimit) {
            if (centered[i] > onsetValue) {
                onsetValue = centered[i]
                onsetIndex = i
            }
        }
        if (onsetIndex >= 0 && onsetValue > 0.25f && onsetIndex / framesPerSecond < 0.45) {
            firstBeatFrames = onsetIndex.toDouble()
        }
        val periodFrames = periodSeconds * framesPerSecond
        var phaseFrames = firstBeatFrames % periodFrames
        if (phaseFrames < 0.0) phaseFrames += periodFrames

        val beatIntervalMs = 60_000.0 / bpm
        return BeatGridResult(
            bpm = bpm,
            firstBeatMs = (phaseFrames / framesPerSecond * 1000.0).roundToLong(),
            beatIntervalMs = beatIntervalMs,
            barMs = beatIntervalMs * 4.0,
        )
    }

    /** 一拍时长（毫秒）；BPM 无效时返回 0。 */
    fun beatIntervalMs(bpm: Double?): Double {
        if (bpm == null || bpm < 40.0 || bpm > 240.0) return 0.0
        return 60_000.0 / bpm
    }

    /** 一小节时长（毫秒）；BPM 无效时返回 0。 */
    fun barMs(bpm: Double?, barBeats: Int = 4): Double =
        beatIntervalMs(bpm) * barBeats.coerceAtLeast(1)

    /** 不早于 `timeMs` 的下一拍时间；已经落在拍上（±20ms）时原样返回。 */
    fun nextBeatMs(firstBeatMs: Long, beatIntervalMs: Double, timeMs: Long): Long {
        if (beatIntervalMs <= 1.0) return timeMs
        var raw = (timeMs - firstBeatMs) % beatIntervalMs
        if (raw < 0) raw += beatIntervalMs
        if (raw < 20.0 || beatIntervalMs - raw < 20.0) return timeMs
        return timeMs + (beatIntervalMs - raw).roundToLong()
    }

    /** 不早于 `timeMs` 的下一小节线；已经落在线上（±20ms）时原样返回。 */
    fun nextBarMs(firstBeatMs: Long, barMs: Double, timeMs: Long): Long {
        if (barMs <= 1.0) return timeMs
        var raw = (timeMs - firstBeatMs) % barMs
        if (raw < 0) raw += barMs
        if (raw < 20.0 || barMs - raw < 20.0) return timeMs
        return timeMs + (barMs - raw).roundToLong()
    }

    /** 距离 `timeMs` 最近的拍点。 */
    fun nearestBeatMs(firstBeatMs: Long, beatIntervalMs: Double, timeMs: Long): Long {
        if (beatIntervalMs <= 1.0) return timeMs
        val raw = (timeMs - firstBeatMs) % beatIntervalMs
        val phase = if (raw < 0) raw + beatIntervalMs else raw
        return if (phase <= beatIntervalMs / 2.0) {
            timeMs - phase.roundToLong()
        } else {
            timeMs + (beatIntervalMs - phase).roundToLong()
        }
    }

    private fun emptyResult(): BeatGridResult =
        BeatGridResult(bpm = null, firstBeatMs = null, beatIntervalMs = 0.0, barMs = 0.0)
}
