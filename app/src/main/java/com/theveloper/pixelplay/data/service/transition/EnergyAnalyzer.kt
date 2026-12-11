package com.theveloper.pixelplay.data.service.transition

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 一次能量分析的结果：归一化曲线与四类接缝候选区间。 */
data class EnergyAnalysis(
    val energyCurve: FloatArray,
    val silenceRanges: List<TimeRange>,
    val lowEnergyRanges: List<TimeRange>,
    val declineRanges: List<TimeRange>,
    val vocalRanges: List<TimeRange>,
)

/** 20ms 窗能量 / 静音 / 低能量 / 能量下降 / 人声活跃区间分析器。 */
object EnergyAnalyzer {
    private const val WINDOW_MS = 20
    private const val FFT_SIZE = 512
    private const val SILENCE_ENTER = 0.02f
    private const val SILENCE_EXIT = 0.05f
    private const val LOW_ENTER = 0.18f
    private const val LOW_EXIT = 0.24f
    private const val SHORT_WINDOW_FRAMES = 50
    private const val LONG_WINDOW_FRAMES = 200
    private const val DECLINE_ENTER = 0.55
    private const val DECLINE_EXIT = 0.65
    private const val MIN_DECLINE_FRAMES = 60
    private const val VOICE_RATIO = 0.55f
    private const val VOICE_MIN_ENERGY = 0.05f
    private const val VOICE_MAX_GAP_FRAMES = 20

    /** 对 22.05kHz 单声道样本做逐窗统计。 */
    fun analyze(samples: FloatArray, sampleRate: Int): EnergyAnalysis {
        if (samples.isEmpty() || sampleRate <= 0) return empty()
        val window = max(sampleRate * WINDOW_MS / 1000, 1)
        val frameCount = samples.size / window
        if (frameCount <= 0) return empty()

        val rms = FloatArray(frameCount)
        for (frame in 0 until frameCount) {
            val start = frame * window
            var sum = 0.0
            for (i in 0 until window) {
                val value = samples[start + i].toDouble()
                sum += value * value
            }
            rms[frame] = sqrt(sum / window).toFloat()
        }

        val reference = percentile(rms, 0.95f)
        val curve = if (reference <= 0.000001f) {
            FloatArray(frameCount)
        } else {
            FloatArray(frameCount) { (rms[it] / reference).coerceIn(0f, 1f) }
        }

        val silence = hysteresisRanges(curve, SILENCE_ENTER, SILENCE_EXIT, minFrames = 10)
        val lowEnergy = hysteresisRanges(curve, LOW_ENTER, LOW_EXIT, minFrames = 15)
        val decline = declineRanges(curve)
        val vocal = vocalRanges(samples, sampleRate, window, frameCount, curve)

        return EnergyAnalysis(
            energyCurve = curve,
            silenceRanges = silence,
            lowEnergyRanges = lowEnergy,
            declineRanges = decline,
            vocalRanges = vocal,
        )
    }

    private fun hysteresisRanges(
        values: FloatArray,
        enterBelow: Float,
        exitAbove: Float,
        minFrames: Int,
    ): List<TimeRange> {
        val ranges = mutableListOf<TimeRange>()
        var start = -1
        for (index in values.indices) {
            val value = values[index]
            if (start < 0 && value < enterBelow) {
                start = index
            } else if (start >= 0 && value > exitAbove) {
                if (index - start >= minFrames) ranges += frameRange(start, index - 1)
                start = -1
            }
        }
        if (start >= 0 && values.size - start >= minFrames) ranges += frameRange(start, values.lastIndex)
        return ranges
    }

    private fun declineRanges(curve: FloatArray): List<TimeRange> {
        if (curve.size <= LONG_WINDOW_FRAMES) return emptyList()
        val prefix = DoubleArray(curve.size + 1)
        for (index in curve.indices) prefix[index + 1] = prefix[index] + curve[index]

        fun average(from: Int, toExclusive: Int): Double =
            (prefix[toExclusive] - prefix[from]) / (toExclusive - from)

        val ranges = mutableListOf<TimeRange>()
        var start = -1
        for (index in LONG_WINDOW_FRAMES until curve.size) {
            val shortAvg = average(index + 1 - SHORT_WINDOW_FRAMES, index + 1)
            val longAvg = average(index + 1 - LONG_WINDOW_FRAMES, index + 1)
            val active = longAvg > 0.015 && shortAvg < longAvg * DECLINE_ENTER
            val release = longAvg <= 0.015 || shortAvg >= longAvg * DECLINE_EXIT
            if (start < 0 && active) {
                start = index
            } else if (start >= 0 && release) {
                if (index - start >= MIN_DECLINE_FRAMES) ranges += frameRange(start, index - 1)
                start = -1
            }
        }
        if (start >= 0 && curve.size - start >= MIN_DECLINE_FRAMES) {
            ranges += frameRange(start, curve.lastIndex)
        }
        return ranges
    }

    private fun vocalRanges(
        samples: FloatArray,
        sampleRate: Int,
        window: Int,
        frameCount: Int,
        curve: FloatArray,
    ): List<TimeRange> {
        val re = FloatArray(FFT_SIZE)
        val im = FloatArray(FFT_SIZE)
        val hann = FloatArray(FFT_SIZE) {
            0.5f - 0.5f * cos(2.0 * PI * it / (FFT_SIZE - 1)).toFloat()
        }
        val flags = BooleanArray(frameCount)
        val minBin = max((150.0 * FFT_SIZE / sampleRate).roundToInt(), 1)
        val voiceLowBin = max((300.0 * FFT_SIZE / sampleRate).roundToInt(), 1)
        val voiceHighBin = min((3000.0 * FFT_SIZE / sampleRate).roundToInt(), FFT_SIZE / 2 - 1)
        val maxBin = min((8000.0 * FFT_SIZE / sampleRate).roundToInt(), FFT_SIZE / 2 - 1)

        for (frame in 0 until frameCount) {
            val start = frame * window
            for (i in 0 until FFT_SIZE) {
                val sampleIndex = start + i
                re[i] = if (sampleIndex < samples.size) samples[sampleIndex] * hann[i] else 0f
                im[i] = 0f
            }
            fft(re, im)
            var total = 0.0
            var mid = 0.0
            for (bin in minBin..maxBin) {
                val power = re[bin].toDouble() * re[bin] + im[bin].toDouble() * im[bin]
                total += power
                if (bin in voiceLowBin..voiceHighBin) mid += power
            }
            val ratio = if (total <= 0.0) 0f else (mid / total).toFloat()
            flags[frame] = ratio >= VOICE_RATIO && curve[frame] > VOICE_MIN_ENERGY
        }
        return groupFlags(flags, VOICE_MAX_GAP_FRAMES)
    }

    private fun groupFlags(flags: BooleanArray, maxGapFrames: Int): List<TimeRange> {
        val ranges = mutableListOf<TimeRange>()
        var start = -1
        var last = -1
        for (index in flags.indices) {
            if (flags[index]) {
                if (start < 0) start = index
                last = index
            } else if (start >= 0 && index - last > maxGapFrames) {
                ranges += frameRange(start, last)
                start = -1
                last = -1
            }
        }
        if (start >= 0) ranges += frameRange(start, last)
        return ranges
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var length = 2
        while (length <= n) {
            val angle = -2.0 * PI / length
            val wLenRe = cos(angle).toFloat()
            val wLenIm = kotlin.math.sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                for (k in 0 until length / 2) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + length / 2] * wRe - im[i + k + length / 2] * wIm
                    val vIm = re[i + k + length / 2] * wIm + im[i + k + length / 2] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + length / 2] = uRe - vRe
                    im[i + k + length / 2] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += length
            }
            length = length shl 1
        }
    }

    private fun percentile(values: FloatArray, fraction: Float): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.copyOf()
        sorted.sort()
        val index = ((sorted.size - 1) * fraction).roundToInt().coerceIn(sorted.indices)
        return sorted[index]
    }

    private fun frameRange(startFrame: Int, endFrame: Int): TimeRange =
        TimeRange(startFrame.toLong() * WINDOW_MS, (endFrame.toLong() + 1L) * WINDOW_MS)

    private fun empty(): EnergyAnalysis =
        EnergyAnalysis(FloatArray(0), emptyList(), emptyList(), emptyList(), emptyList())
}
