package com.theveloper.pixelplay.data.ai.ondevice.separation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * 任意采样率之间的正弦重采样（Blackman 窗 sinc 插值）。Spleeter 只吃 44.1kHz，本地文件什么采样率都有。
 *
 * 每个输出样本取附近 [TAPS] 个输入样本与加窗 sinc 核做卷积；缩小采样率时按比例收窄截止频率，
 * 避免混叠。纯函数，方便单测往返看误差。
 */
object Resampler {

    private const val HALF_TAPS = 16
    private const val TAPS = HALF_TAPS * 2

    fun resample(input: FloatArray, inRate: Int, outRate: Int): FloatArray {
        if (inRate == outRate || input.isEmpty()) return input.copyOf()
        val outLength = ceil(input.size.toDouble() * outRate / inRate).toInt()
        val out = FloatArray(outLength)
        val ratio = inRate.toDouble() / outRate
        val cutoff = min(1.0, outRate.toDouble() / inRate) * 0.94
        val halfWidth = HALF_TAPS / cutoff
        val weights = DoubleArray(TAPS)

        for (n in 0 until outLength) {
            val center = n * ratio
            val firstIndex = floor(center - halfWidth).toInt()
            var weightSum = 0.0
            for (t in 0 until TAPS) {
                val pos = firstIndex + t
                val x = (pos - center) * cutoff
                val w = sinc(x) * blackman(t / (TAPS - 1.0))
                weights[t] = w
                weightSum += w
            }
            if (weightSum == 0.0) continue
            var acc = 0.0
            for (t in 0 until TAPS) {
                val pos = firstIndex + t
                if (pos in input.indices) acc += input[pos] * weights[t]
            }
            out[n] = (acc / weightSum).toFloat()
        }
        return out
    }

    private fun sinc(x: Double): Double = if (abs(x) < 1e-9) 1.0 else sin(PI * x) / (PI * x)

    private fun blackman(x: Double): Double =
        0.42 - 0.5 * kotlin.math.cos(2.0 * PI * x) + 0.08 * kotlin.math.cos(4.0 * PI * x)
}
