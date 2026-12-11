package com.theveloper.pixelplay.data.service.transition

/** 过渡风格：决定交叉方式与推荐小节数，而不是直接决定秒数。 */
enum class TransitionStyle(
    val label: String,
    val preferredBars: Int,
) {
    BEAT("BEAT", 8),
    FILTER("FILTER", 4),
    CUT("CUT", 1),
    AMBIENT("AMBIENT", 8);

    companion object {
        private const val LOW_ENERGY = 0.30
        private const val HIGH_ENERGY = 0.55
        private const val CLOSE_BPM = 10.0
        private const val CUT_BPM = 45.0

        /** 按两首曲目的 BPM 与能量挑选风格。 */
        fun decide(
            bpmA: Double?,
            bpmB: Double?,
            energyA: Double,
            energyB: Double,
        ): TransitionStyle {
            val a = bpmA ?: 0.0
            val b = bpmB ?: 0.0
            val hasTempo = bpmA != null && bpmB != null && a >= 55.0 && b >= 55.0
            val bpmDiff = if (hasTempo) kotlin.math.abs(a - b) else 999.0
            val highEnergy = energyA > HIGH_ENERGY && energyB > HIGH_ENERGY
            val lowEnergy = energyA < LOW_ENERGY && energyB < LOW_ENERGY

            if (hasTempo && bpmDiff <= CLOSE_BPM) return BEAT
            if (highEnergy && bpmDiff >= CUT_BPM) return CUT
            if (lowEnergy) return AMBIENT
            return FILTER
        }
    }
}
