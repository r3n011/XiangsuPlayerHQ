package com.theveloper.pixelplay.data.service.transition

import kotlinx.serialization.Serializable

/** 毫秒为单位的音频区间。 */
@Serializable
data class TimeRange(
    val startMs: Long,
    val endMs: Long,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

/** 单曲离线分析结果：节拍网格、能量曲线与各类接缝候选区间。 */
@Serializable
data class TrackAnalysis(
    val songId: String,
    val bpm: Double? = null,
    val firstBeatMs: Long? = null,
    val barBeats: Int = 4,
    val energyCurve: FloatArray = FloatArray(0),
    val silenceRanges: List<TimeRange> = emptyList(),
    val lowEnergyRanges: List<TimeRange> = emptyList(),
    val declineRanges: List<TimeRange> = emptyList(),
    val vocalRanges: List<TimeRange> = emptyList(),
    val isLocal: Boolean = false,
    val computedAt: Long = 0L,
) {
    val beatIntervalMs: Double get() = BeatGridMath.beatIntervalMs(bpm)
    val barMs: Double get() = BeatGridMath.barMs(bpm, barBeats)
    val hasBeatGrid: Boolean get() = bpm != null

    /** 整曲平均能量（0..1），用于风格判定。首次访问后缓存：过渡引擎每 tick / 每混音帧都会读它。 */
    val averageEnergy: Double by lazy {
        if (energyCurve.isEmpty()) 0.0 else energyCurve.average()
    }

    companion object {
        const val ENERGY_WINDOW_MS = 20L
    }
}
