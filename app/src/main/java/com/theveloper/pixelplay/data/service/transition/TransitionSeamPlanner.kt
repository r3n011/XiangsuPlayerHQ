package com.theveloper.pixelplay.data.service.transition

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** 一次过渡的执行计划：风格、起止时间、下一首偏移与各效果开关。 */
data class TransitionPlan(
    val style: TransitionStyle,
    val fadeStartMs: Long,
    val fadeDurationMs: Long,
    val nextStartOffsetMs: Long,
    val useBassSwap: Boolean,
    val useVocalDuck: Boolean,
    val useEcho: Boolean,
    val useFilterSweep: Boolean,
    val useBeatRepeat: Boolean,
    val useLimiter: Boolean,
    val useLoudnessMatch: Boolean,
    val reason: String,
)

/** 纯函数接缝规划器：先找接缝，再定风格、量化时长并吸附节拍网格。 */
object TransitionSeamPlanner {
    private const val ATTACK_HOLDOUT_MS = 600L
    private const val MIN_DECLINE_MS = 1200L
    private const val MIN_SCENE_MS = 800L
    private const val MIN_FADE_MS = 800L
    private const val MAX_FADE_MS = 22_000L
    private const val STYLE_CUT_CAP_MS = 3_000L
    private const val STYLE_FILTER_CAP_MS = 12_000L
    private const val STYLE_LONG_CAP_MS = 22_000L
    private const val NO_BPM_CAP_MS = 8_000L
    private const val CLOSE_CAP_MS = 22_000L
    private const val BALANCED_CAP_MS = 10_000L
    private const val APART_CAP_MS = 4_500L
    private const val MIN_ONSET_RISE = 0.15f
    private const val RISING_RATIO = 1.15
    private const val SCENE_DROP_RATIO = 0.82

    /** 计算过渡计划；模式为「关闭」时返回 null。 */
    fun plan(
        current: TrackAnalysis?,
        next: TrackAnalysis?,
        currentPositionMs: Long,
        durationMs: Long,
        preferences: TransitionPreferences,
    ): TransitionPlan? {
        if (preferences.mode == TransitionPreferences.MODE_OFF) return null
        val duration = durationMs.coerceAtLeast(1_000L)
        val position = currentPositionMs.coerceIn(0L, duration)
        val maxFade = (duration - 1_000L).coerceAtLeast(MIN_FADE_MS)

        if (preferences.mode == TransitionPreferences.MODE_FIXED) {
            val requested = (preferences.durationSeconds * 1_000f).roundToLong()
                .coerceIn(2_000L, 20_000L)
            val fade = requested.coerceAtMost(maxFade)
            val start = max(position, duration - fade)
            val finalFade = min(fade, (duration - start).coerceAtLeast(1L))
            return buildPlan(
                preferences = preferences,
                style = TransitionStyle.FILTER,
                startMs = start,
                fadeMs = finalFade,
                next = next,
                reason = "按时长",
            )
        }

        val analysis = current
        if (analysis == null ||
            !analysis.isLocal ||
            (analysis.bpm == null && analysis.energyCurve.isEmpty())
        ) {
            val fade = (preferences.durationSeconds * 1_000f).roundToLong()
                .coerceIn(2_000L, NO_BPM_CAP_MS)
                .coerceAtMost(maxFade)
            val start = max(position, duration - fade)
            val finalFade = min(fade, (duration - start).coerceAtLeast(1L))
            return buildPlan(
                preferences = preferences,
                style = TransitionStyle.FILTER,
                startMs = start,
                fadeMs = finalFade,
                next = next,
                reason = "无分析",
            )
        }

        val bpmA = analysis.bpm
        val bpmB = next?.bpm
        val energyA = analysis.averageEnergy
        val energyB = next?.averageEnergy ?: 0.0
        val style = TransitionStyle.decide(bpmA, bpmB, energyA, energyB)
        val bpmDiff = if (bpmA != null && bpmB != null) abs(bpmA - bpmB) else null
        val energyDb = if (energyA > 0.001 && energyB > 0.001) {
            20.0 * log10(energyA / energyB)
        } else {
            null
        }

        val cap = min(
            min(styleCapMs(style), compatibilityCapMs(bpmDiff, energyDb)),
            maxFade,
        ).let { if (bpmA == null) min(it, NO_BPM_CAP_MS) else it }

        val seam = findSeam(analysis, position, duration)
        var reason = seam?.reason ?: "尾奏"
        val requestedFade = if (seam != null) {
            min(max(duration - seam.startMs, 4_000L), cap)
        } else {
            (duration * 0.14).roundToLong().coerceIn(8_000L, MAX_FADE_MS)
        }
        val remaining = duration - (seam?.startMs ?: (duration - requestedFade)).coerceAtLeast(position)
        var fade = quantizeFadeMs(requestedFade, style, analysis, cap, remaining)
        fade = fade.coerceAtMost(maxFade)

        var start = seam?.startMs ?: (duration - fade)
        start = alignedStart(start, analysis, duration, minRemaining = max(fade, 2_000L))

        val vocalHold = applyVocalHold(start, analysis, fade, preferences.voiceHold)
        start = vocalHold.first
        if (vocalHold.second) reason = "人声保持"
        val latestStart = (duration - MIN_FADE_MS).coerceAtLeast(position)
        start = start.coerceIn(position, latestStart)
        fade = fade.coerceAtMost((duration - start).coerceAtLeast(1L))

        return buildPlan(
            preferences = preferences,
            style = style,
            startMs = start,
            fadeMs = fade,
            next = next,
            reason = reason,
        )
    }

    private data class Seam(val startMs: Long, val reason: String)

    private fun findSeam(analysis: TrackAnalysis, position: Long, duration: Long): Seam? {
        pickRange(
            ranges = analysis.silenceRanges,
            position = position,
            duration = duration,
            minLengthMs = 1_200L,
            minPlayedRatio = 0.55,
            minRemainingMs = 3_000L,
            maxRemainingFraction = 0.40,
            analysis = analysis,
            requireSafe = false,
        )?.let { return Seam(it, "尾段留白") }

        pickRange(
            ranges = analysis.lowEnergyRanges,
            position = position,
            duration = duration,
            minLengthMs = 2_000L,
            minPlayedRatio = 0.60,
            minRemainingMs = 4_000L,
            maxRemainingFraction = 0.35,
            analysis = analysis,
            requireSafe = true,
        )?.let { return Seam(it, "音频尾段") }

        pickRange(
            ranges = analysis.declineRanges.filter { it.durationMs >= MIN_DECLINE_MS },
            position = position,
            duration = duration,
            minLengthMs = MIN_DECLINE_MS,
            minPlayedRatio = 0.55,
            minRemainingMs = 4_000L,
            maxRemainingFraction = 0.40,
            analysis = analysis,
            requireSafe = true,
        )?.let { return Seam(it, "能量下降") }

        pickRange(
            ranges = sceneChangeRanges(analysis.energyCurve),
            position = position,
            duration = duration,
            minLengthMs = MIN_SCENE_MS,
            minPlayedRatio = 0.60,
            minRemainingMs = 5_000L,
            maxRemainingFraction = 0.40,
            analysis = analysis,
            requireSafe = true,
        )?.let { return Seam(it, "场景变化") }

        return null
    }

    private fun pickRange(
        ranges: List<TimeRange>,
        position: Long,
        duration: Long,
        minLengthMs: Long,
        minPlayedRatio: Double,
        minRemainingMs: Long,
        maxRemainingFraction: Double,
        analysis: TrackAnalysis,
        requireSafe: Boolean,
    ): Long? {
        for (range in ranges) {
            if (range.durationMs < minLengthMs) continue
            val start = max(range.startMs, position)
            val remaining = duration - start
            if (start.toDouble() / duration < minPlayedRatio) continue
            if (remaining < minRemainingMs || remaining > duration * maxRemainingFraction) continue
            if (requireSafe && !isSeamSafe(analysis, start)) continue
            return start
        }
        return null
    }

    private fun isSeamSafe(analysis: TrackAnalysis, startMs: Long): Boolean {
        if (analysis.vocalRanges.any { startMs >= it.startMs && startMs < it.endMs }) return false

        val curve = analysis.energyCurve
        if (curve.isNotEmpty()) {
            val attackFrom = energyIndex(analysis, startMs - ATTACK_HOLDOUT_MS)
            val attackTo = energyIndex(analysis, startMs)
            for (index in max(attackFrom, 1)..attackTo) {
                if (curve[index] - curve[index - 1] >= MIN_ONSET_RISE) return false
            }

            val before = averageEnergy(analysis, startMs - 1_500L, startMs - 500L)
            val after = averageEnergy(analysis, startMs, startMs + 500L)
            if (before > 0.01 && after > before * RISING_RATIO) return false
        }
        return true
    }

    private fun sceneChangeRanges(curve: FloatArray): List<TimeRange> {
        if (curve.size < 100) return emptyList()
        val beforeFrames = 50
        val afterFrames = 40
        val flags = BooleanArray(curve.size)
        for (index in beforeFrames until curve.size - afterFrames) {
            val before = average(curve, index - beforeFrames, index)
            val after = average(curve, index, index + afterFrames)
            flags[index] = before > 0.02 && after < before * SCENE_DROP_RATIO
        }
        val ranges = mutableListOf<TimeRange>()
        var start = -1
        var last = -1
        for (index in flags.indices) {
            if (flags[index]) {
                if (start < 0) start = index
                last = index
            } else if (start >= 0 && index - last > 2) {
                if ((last - start + 1) * TrackAnalysis.ENERGY_WINDOW_MS >= MIN_SCENE_MS) {
                    ranges += TimeRange(
                        start * TrackAnalysis.ENERGY_WINDOW_MS,
                        (last + 1) * TrackAnalysis.ENERGY_WINDOW_MS,
                    )
                }
                start = -1
                last = -1
            }
        }
        if (start >= 0) {
            ranges += TimeRange(
                start * TrackAnalysis.ENERGY_WINDOW_MS,
                (last + 1) * TrackAnalysis.ENERGY_WINDOW_MS,
            )
        }
        return ranges
    }

    private fun quantizeFadeMs(
        requestedMs: Long,
        style: TransitionStyle,
        analysis: TrackAnalysis,
        capMs: Long,
        remainingMs: Long,
    ): Long {
        val cap = capMs.coerceAtMost(remainingMs.coerceAtLeast(1L))
        if (cap < MIN_FADE_MS) return cap
        val bar = analysis.barMs
        if (analysis.bpm == null || bar < 200.0) {
            return requestedMs.coerceIn(MIN_FADE_MS, cap)
        }
        val maxBars = (cap / bar).toInt().coerceAtLeast(1)
        var bestBars = 1
        var bestDiff = Int.MAX_VALUE
        for (bars in 1..maxBars) {
            val diff = abs(bars - style.preferredBars)
            if (diff < bestDiff) {
                bestDiff = diff
                bestBars = bars
            }
        }
        var candidate = (bestBars * bar).roundToLong()
        if (style == TransitionStyle.CUT) candidate = min(candidate, STYLE_CUT_CAP_MS)
        return candidate.coerceIn(MIN_FADE_MS, cap)
    }

    private fun alignedStart(
        desiredMs: Long,
        analysis: TrackAnalysis,
        durationMs: Long,
        minRemaining: Long,
    ): Long {
        val firstBeat = analysis.firstBeatMs ?: return desiredMs
        val bar = analysis.barMs
        if (bar <= 0.0) return desiredMs
        val snapped = BeatGridMath.nextBarMs(firstBeat, bar, desiredMs)
        if (snapped <= durationMs - max(minRemaining, 2_000L) &&
            snapped - desiredMs <= bar * 1.5
        ) {
            return snapped
        }
        return desiredMs
    }

    private fun applyVocalHold(
        startMs: Long,
        analysis: TrackAnalysis,
        fadeMs: Long,
        voiceHold: Boolean,
    ): Pair<Long, Boolean> {
        if (!voiceHold) return startMs to false
        val range = analysis.vocalRanges.firstOrNull {
            startMs >= it.startMs && startMs < it.endMs
        } ?: return startMs to false
        val budget = (fadeMs * 0.6).roundToLong().coerceIn(2_500L, 8_000L)
        var target = range.endMs
        val firstBeat = analysis.firstBeatMs
        if (firstBeat != null && analysis.bpm != null) {
            val nextBar = BeatGridMath.nextBarMs(firstBeat, analysis.barMs, range.endMs)
            target = if (nextBar - range.endMs <= 1_000L) {
                nextBar
            } else {
                BeatGridMath.nextBeatMs(firstBeat, analysis.beatIntervalMs, range.endMs)
            }
        }
        if (target - startMs > budget) return startMs to false
        return target to (target > startMs)
    }

    private fun styleCapMs(style: TransitionStyle): Long = when (style) {
        TransitionStyle.CUT -> STYLE_CUT_CAP_MS
        TransitionStyle.FILTER -> STYLE_FILTER_CAP_MS
        TransitionStyle.BEAT, TransitionStyle.AMBIENT -> STYLE_LONG_CAP_MS
    }

    private fun compatibilityCapMs(bpmDiff: Double?, energyDb: Double?): Long {
        val energyGap = abs(energyDb ?: 0.0)
        if (bpmDiff != null && bpmDiff <= 8.0 && energyGap <= 4.0) return CLOSE_CAP_MS
        if ((bpmDiff != null && bpmDiff >= 35.0) || energyGap >= 9.0) return APART_CAP_MS
        return BALANCED_CAP_MS
    }

    private fun buildPlan(
        preferences: TransitionPreferences,
        style: TransitionStyle,
        startMs: Long,
        fadeMs: Long,
        next: TrackAnalysis?,
        reason: String,
    ): TransitionPlan {
        val nextOffset = if (preferences.beatSync) next?.firstBeatMs ?: 0L else 0L
        return TransitionPlan(
            style = style,
            fadeStartMs = startMs,
            fadeDurationMs = fadeMs,
            nextStartOffsetMs = nextOffset,
            useBassSwap = preferences.bassSwap,
            useVocalDuck = preferences.vocalDuck,
            useEcho = preferences.echoOut,
            useFilterSweep = preferences.filterSweep,
            useBeatRepeat = preferences.beatRepeat,
            useLimiter = preferences.limiter,
            useLoudnessMatch = preferences.loudnessMatch,
            reason = reason,
        )
    }

    private fun energyIndex(analysis: TrackAnalysis, timeMs: Long): Int {
        if (analysis.energyCurve.isEmpty()) return 0
        return (timeMs / TrackAnalysis.ENERGY_WINDOW_MS).toInt()
            .coerceIn(analysis.energyCurve.indices)
    }

    private fun averageEnergy(analysis: TrackAnalysis, fromMs: Long, toMs: Long): Double {
        val curve = analysis.energyCurve
        if (curve.isEmpty()) return 0.0
        val from = energyIndex(analysis, fromMs)
        val to = energyIndex(analysis, toMs)
        if (to <= from) return curve[from].toDouble()
        return average(curve, from, to + 1)
    }

    private fun average(values: FloatArray, fromExclusive: Int, toExclusive: Int): Double {
        val from = fromExclusive.coerceIn(0, values.size)
        val to = toExclusive.coerceIn(from, values.size)
        if (to <= from) return 0.0
        var sum = 0.0
        for (index in from until to) sum += values[index]
        return sum / (to - from)
    }
}
