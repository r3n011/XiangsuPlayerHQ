package com.theveloper.pixelplay.data.ai.ondevice.separation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ResamplerTest {

    @Test
    fun `same sample rate returns a copy`() {
        val input = floatArrayOf(0.1f, -0.2f, 0.3f)
        val output = Resampler.resample(input, 44100, 44100)
        assertNotSame(input, output)
        assertTrue(input.contentEquals(output))
    }

    @Test
    fun `48k to 44 point 1k keeps length frequency and amplitude`() {
        val inRate = 48000
        val outRate = 44100
        val freq = 1000.0
        val frames = 48000
        val input = FloatArray(frames) { i -> (0.5 * sin(2.0 * PI * freq * i / inRate)).toFloat() }

        val output = Resampler.resample(input, inRate, outRate)

        assertEquals(ceil(frames.toDouble() * outRate / inRate).toInt(), output.size)

        // 幅度：中间段 RMS 应与输入一致（0.5 振幅 → RMS ≈ 0.3536）
        val rms = rms(output, output.size / 4, output.size * 3 / 4)
        assertEquals(0.5 / sqrt(2.0), rms, 0.02)

        // 频率：过零次数 ≈ 2 * freq * 时长
        val crossings = zeroCrossings(output, output.size / 4, output.size * 3 / 4)
        val seconds = (output.size * 3 / 4 - output.size / 4).toDouble() / outRate
        assertEquals(2 * freq * seconds, crossings.toDouble(), 6.0)
    }

    @Test
    fun `22k to 44k upsamples to double length without changing the tone`() {
        val input = FloatArray(22050) { i -> (0.4 * sin(2.0 * PI * 440 * i / 22050.0)).toFloat() }
        val output = Resampler.resample(input, 22050, 44100)

        assertEquals(44100, output.size)
        val rms = rms(output, output.size / 4, output.size * 3 / 4)
        assertEquals(0.4 / sqrt(2.0), rms, 0.02)
        var maxDiff = 0f
        for (i in output.size / 4 until output.size * 3 / 4) {
            val expected = (0.4 * sin(2.0 * PI * 440 * i / 44100.0)).toFloat()
            maxDiff = maxOf(maxDiff, abs(output[i] - expected))
        }
        assertTrue(maxDiff < 0.05f, "resampled tone drifted: $maxDiff")
    }

    @Test
    fun `empty input stays empty`() {
        assertEquals(0, Resampler.resample(FloatArray(0), 48000, 44100).size)
    }

    private fun rms(samples: FloatArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += samples[i].toDouble() * samples[i]
        return sqrt(sum / (to - from))
    }

    private fun zeroCrossings(samples: FloatArray, from: Int, to: Int): Int {
        var count = 0
        for (i in from + 1 until to) {
            if ((samples[i - 1] >= 0f) != (samples[i] >= 0f)) count++
        }
        return count
    }
}
