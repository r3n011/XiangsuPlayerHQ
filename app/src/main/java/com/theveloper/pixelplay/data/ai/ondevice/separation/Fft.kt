package com.theveloper.pixelplay.data.ai.ondevice.separation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 基 2 复数 FFT，原地运算，纯 Kotlin。
 * 大小必须是 2 的幂；位反转表与旋转因子在构造时一次算好，逐帧调用不再分配。
 */
class Fft(val size: Int) {
    init {
        require(size > 0 && (size and (size - 1)) == 0) { "FFT size must be a power of 2: $size" }
    }

    private val levels = Integer.numberOfTrailingZeros(size)
    private val reverse = IntArray(size) { Integer.reverse(it) ushr (32 - levels) }
    private val cosTable = FloatArray(size / 2) { cos(-2.0 * PI * it / size).toFloat() }
    private val sinTable = FloatArray(size / 2) { sin(-2.0 * PI * it / size).toFloat() }

    /** 正向变换：X[k] = Σ x[n]·e^{-i2πkn/N} */
    fun forward(re: FloatArray, im: FloatArray) = transform(re, im, inverse = false)

    /** 逆向变换（含 1/N 归一化）：x[n] = (1/N)·Σ X[k]·e^{+i2πkn/N} */
    fun inverse(re: FloatArray, im: FloatArray) = transform(re, im, inverse = true)

    private fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        require(re.size >= size && im.size >= size) { "buffers smaller than FFT size" }

        for (i in 0 until size) {
            val j = reverse[i]
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var len = 2
        while (len <= size) {
            val half = len shr 1
            val step = size / len
            var start = 0
            while (start < size) {
                var k = 0
                val end = start + half
                var i = start
                while (i < end) {
                    val wr = cosTable[k]
                    val wi = if (inverse) -sinTable[k] else sinTable[k]
                    val j = i + half
                    val xr = re[j] * wr - im[j] * wi
                    val xi = re[j] * wi + im[j] * wr
                    re[j] = re[i] - xr
                    im[j] = im[i] - xi
                    re[i] += xr
                    im[i] += xi
                    k += step
                    i++
                }
                start += len
            }
            len = len shl 1
        }

        if (inverse) {
            val scale = 1f / size
            for (i in 0 until size) {
                re[i] *= scale
                im[i] *= scale
            }
        }
    }
}
