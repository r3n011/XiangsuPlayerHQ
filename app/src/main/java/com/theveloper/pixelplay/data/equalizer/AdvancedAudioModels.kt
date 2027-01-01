package com.theveloper.pixelplay.data.equalizer

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
enum class ParametricFilterType {
    @SerialName("peaking") PEAKING,
    @SerialName("low_shelf") LOW_SHELF,
    @SerialName("high_shelf") HIGH_SHELF,
}

@Immutable
@Serializable
data class ParametricFilter(
    val type: ParametricFilterType = ParametricFilterType.PEAKING,
    val frequencyHz: Double = 1_000.0,
    val gainDb: Double = 0.0,
    val q: Double = DEFAULT_Q,
) {
    fun sanitized(): ParametricFilter = copy(
        frequencyHz = frequencyHz.finiteOr(1_000.0).coerceIn(MIN_FREQUENCY_HZ, MAX_FREQUENCY_HZ),
        gainDb = gainDb.finiteOr(0.0).coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB),
        q = q.finiteOr(DEFAULT_Q).coerceIn(MIN_Q, MAX_Q),
    )

    companion object {
        const val MIN_FREQUENCY_HZ = 20.0
        const val MAX_FREQUENCY_HZ = 20_000.0
        const val MAX_GAIN_DB = 24.0
        const val MIN_Q = 0.1
        const val MAX_Q = 10.0
        const val DEFAULT_Q = 0.707
    }
}

@Immutable
@Serializable
data class ParametricEq(
    val enabled: Boolean = false,
    val preampDb: Double = 0.0,
    val filters: List<ParametricFilter> = emptyList(),
) {
    val isActive: Boolean
        get() = enabled && (preampDb != 0.0 || filters.any { it.gainDb != 0.0 })

    fun sanitized(): ParametricEq = copy(
        preampDb = preampDb.finiteOr(0.0).coerceIn(-MAX_PREAMP_DB, 0.0),
        filters = filters.take(MAX_FILTERS).map { it.sanitized() },
    )

    companion object {
        const val MAX_FILTERS = 16
        const val MAX_PREAMP_DB = 24.0
    }
}

@Immutable
@Serializable
data class HeadphoneProfile(
    val name: String,
    val source: String,
    val rig: String,
    val preampDb: Double,
    val filters: List<ParametricFilter>,
    val recommended: Boolean = false,
) {
    val id: String get() = "$source/$rig/$name"

    fun sanitized(): HeadphoneProfile = copy(
        preampDb = preampDb.finiteOr(0.0).coerceIn(-ParametricEq.MAX_PREAMP_DB, 0.0),
        filters = filters.take(EqualizerDspConstants.MAX_CORRECTION_FILTERS).map { it.sanitized() },
    )
}

@Immutable
@Serializable
data class HeadphoneCorrection(
    val enabled: Boolean = false,
    val profile: HeadphoneProfile? = null,
) {
    val isActive: Boolean get() = enabled && profile != null
    fun sanitized(): HeadphoneCorrection = copy(profile = profile?.sanitized())
}

object EqualizerDspConstants {
    const val MAX_CORRECTION_FILTERS = 16
}

enum class CrossfeedLevel(val storageKey: String, val cutoffHz: Double, val feedDb: Double) {
    LIGHT("light", 650.0, 9.5),
    MEDIUM("medium", 700.0, 6.0),
    STRONG("strong", 700.0, 4.5);

    companion object {
        val DEFAULT = LIGHT
        fun fromStorageKey(key: String?): CrossfeedLevel = entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}

enum class NightModePreset(
    val storageKey: String,
    val thresholdDb: Double,
    val ratio: Double,
    val makeupDb: Double,
) {
    LIGHT("light", -18.0, 2.0, 3.0),
    MEDIUM("medium", -24.0, 3.0, 6.0),
    STRONG("strong", -30.0, 4.0, 10.0);

    companion object {
        val DEFAULT = MEDIUM
        fun fromStorageKey(key: String?): NightModePreset = entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}

private fun Double.finiteOr(fallback: Double): Double = if (isFinite()) this else fallback

private fun ParametricFilterType.biquadType(): Int = when (this) {
    ParametricFilterType.PEAKING -> Biquad.PEAKING
    ParametricFilterType.LOW_SHELF -> Biquad.LOW_SHELF
    ParametricFilterType.HIGH_SHELF -> Biquad.HIGH_SHELF
}

internal object Biquad {
    const val PEAKING = 0
    const val LOW_SHELF = 1
    const val HIGH_SHELF = 2

    fun identity(out: DoubleArray, o: Int) {
        out[o] = 1.0; out[o + 1] = 0.0; out[o + 2] = 0.0; out[o + 3] = 0.0; out[o + 4] = 0.0
    }

    fun design(type: Int, sampleRate: Int, hz: Double, gainDb: Double, q: Double, out: DoubleArray, o: Int) {
        if (gainDb == 0.0 || sampleRate <= 0) {
            identity(out, o)
            return
        }
        val a = 10.0.pow(gainDb / 40)
        val w0 = 2 * PI * hz / sampleRate
        val cosW = cos(w0)
        val alpha = sin(w0) / (2 * q)
        when (type) {
            LOW_SHELF -> {
                val twoSqrtAAlpha = 2 * sqrt(a) * alpha
                val a0 = (a + 1) + (a - 1) * cosW + twoSqrtAAlpha
                out[o] = a * ((a + 1) - (a - 1) * cosW + twoSqrtAAlpha) / a0
                out[o + 1] = 2 * a * ((a - 1) - (a + 1) * cosW) / a0
                out[o + 2] = a * ((a + 1) - (a - 1) * cosW - twoSqrtAAlpha) / a0
                out[o + 3] = -2 * ((a - 1) + (a + 1) * cosW) / a0
                out[o + 4] = ((a + 1) + (a - 1) * cosW - twoSqrtAAlpha) / a0
            }
            HIGH_SHELF -> {
                val twoSqrtAAlpha = 2 * sqrt(a) * alpha
                val a0 = (a + 1) - (a - 1) * cosW + twoSqrtAAlpha
                out[o] = a * ((a + 1) + (a - 1) * cosW + twoSqrtAAlpha) / a0
                out[o + 1] = -2 * a * ((a - 1) + (a + 1) * cosW) / a0
                out[o + 2] = a * ((a + 1) + (a - 1) * cosW - twoSqrtAAlpha) / a0
                out[o + 3] = 2 * ((a - 1) - (a + 1) * cosW) / a0
                out[o + 4] = ((a + 1) - (a - 1) * cosW - twoSqrtAAlpha) / a0
            }
            else -> {
                val a0 = 1 + alpha / a
                out[o] = (1 + alpha * a) / a0
                out[o + 1] = -2 * cosW / a0
                out[o + 2] = (1 - alpha * a) / a0
                out[o + 3] = -2 * cosW / a0
                out[o + 4] = (1 - alpha / a) / a0
            }
        }
    }

    fun powerGain(c: DoubleArray, o: Int, cos1: Double, sin1: Double, cos2: Double, sin2: Double): Double {
        val b0 = c[o]; val b1 = c[o + 1]; val b2 = c[o + 2]
        val a1 = c[o + 3]; val a2 = c[o + 4]
        val numRe = b0 + b1 * cos1 + b2 * cos2
        val numIm = b1 * sin1 + b2 * sin2
        val denRe = 1 + a1 * cos1 + a2 * cos2
        val denIm = a1 * sin1 + a2 * sin2
        return (numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm)
    }
}

fun parametricResponseDb(
    filters: List<ParametricFilter>,
    preampDb: Double,
    frequenciesHz: DoubleArray,
    sampleRate: Int = 48_000,
): DoubleArray {
    val coefficients = DoubleArray(filters.size * 5)
    filters.forEachIndexed { i, filter ->
        val f = filter.sanitized()
        Biquad.design(f.type.biquadType(), sampleRate, f.frequencyHz, f.gainDb, f.q, coefficients, i * 5)
    }
    return DoubleArray(frequenciesHz.size) { p ->
        val w = 2 * PI * frequenciesHz[p] / sampleRate
        val cos1 = cos(w)
        val sin1 = sin(w)
        val cos2 = cos(2 * w)
        val sin2 = sin(2 * w)
        var power = 1.0
        for (i in filters.indices) power *= Biquad.powerGain(coefficients, i * 5, cos1, sin1, cos2, sin2)
        preampDb + 10 * log10(power)
    }
}
