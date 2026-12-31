package com.theveloper.pixelplay.data.ai.ondevice.separation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpleeterDspTest {

    @Test
    fun `fft round trip reconstructs the signal`() {
        val fft = Fft(4096)
        val n = fft.size
        val originalRe = FloatArray(n) { i -> sin(2.0 * PI * 37 * i / n).toFloat() + 0.5f * cos(2.0 * PI * 311 * i / n).toFloat() }
        val originalIm = FloatArray(n)
        val re = originalRe.copyOf()
        val im = originalIm.copyOf()

        fft.forward(re, im)
        fft.inverse(re, im)

        var maxError = 0f
        for (i in 0 until n) {
            maxError = maxOf(maxError, abs(re[i] - originalRe[i]), abs(im[i] - originalIm[i]))
        }
        assertTrue(maxError < 1e-4f, "round trip error too large: $maxError")
    }

    @Test
    fun `periodic hann window overlap sum of squares is one point five`() {
        // 75% 重叠下任意稳态样本被 4 帧覆盖，每样本 Σw² = 1.5（原版 WINDOW_COMPENSATION_FACTOR = 2/3）
        val n = SpleeterDsp.FRAME_LENGTH
        val hop = SpleeterDsp.FRAME_STEP
        val envelope = DoubleArray(n * 2)
        for (k in 0 until 4) {
            for (i in 0 until n) {
                envelope[k * hop + i] += SpleeterDsp.window[i] * SpleeterDsp.window[i]
            }
        }
        for (i in 3 * hop until 4 * hop) {
            assertEquals(1.5, envelope[i], 1e-3)
        }
    }

    @Test
    fun `frame and split counts match tf stft pad_end math`() {
        // padded = N + 4096，帧数 = ceil(padded / 1024)
        assertEquals(48, SpleeterDsp.totalFrames(44_100))
        assertEquals(650, SpleeterDsp.totalFrames(661_500))
        assertEquals(1, SpleeterDsp.totalSplits(48))
        assertEquals(1, SpleeterDsp.totalSplits(512))
        assertEquals(2, SpleeterDsp.totalSplits(513))
        assertEquals(2, SpleeterDsp.totalSplits(650))
    }

    @Test
    fun `stft and inverse stft with unit mask reconstruct the cropped signal`() {
        val fft = Fft(SpleeterDsp.FRAME_LENGTH)
        val samples = FloatArray(44_100) { i ->
            (0.6 * sin(2.0 * PI * 440 * i / 44100) + 0.25 * sin(2.0 * PI * 1234 * i / 44100) + 0.1 * sin(2.0 * PI * 6000 * i / 44100)).toFloat()
        }
        val frames = SpleeterDsp.totalFrames(samples.size)
        val specRe = Array(frames) { FloatArray(SpleeterDsp.STFT_BINS) }
        val specIm = Array(frames) { FloatArray(SpleeterDsp.STFT_BINS) }
        val scratchRe = FloatArray(SpleeterDsp.FRAME_LENGTH)
        val scratchIm = FloatArray(SpleeterDsp.FRAME_LENGTH)

        for (k in 0 until frames) {
            SpleeterDsp.analyzeFrame(samples, k, fft, scratchRe, scratchIm, specRe[k], specIm[k])
        }

        // 逆变换 + 重叠相加，再 ÷ Σw²（原版 WINDOW_COMPENSATION_FACTOR = 2/3）
        val out = FloatArray(frames * SpleeterDsp.FRAME_STEP + SpleeterDsp.FRAME_LENGTH)
        val frameTime = FloatArray(SpleeterDsp.FRAME_LENGTH)
        for (k in 0 until frames) {
            SpleeterDsp.synthesizeFrame(specRe[k], specIm[k], fft, scratchRe, scratchIm, frameTime)
            val base = k * SpleeterDsp.FRAME_STEP
            for (i in 0 until SpleeterDsp.FRAME_LENGTH) out[base + i] += frameTime[i]
        }
        val crop = SpleeterDsp.FRAME_LENGTH
        var maxError = 0f
        for (i in 0 until samples.size) {
            val reconstructed = out[crop + i] / SpleeterDsp.WINDOW_SUM_SQUARED
            maxError = maxOf(maxError, abs(reconstructed - samples[i]))
        }
        assertTrue(maxError < 1e-3f, "STFT round trip error too large: $maxError")

        // 开头补零之后、裁剪之前的区域本就不在目标区间里；确认裁剪确实生效
        val beforeCrop = out[0] / SpleeterDsp.WINDOW_SUM_SQUARED
        assertTrue(abs(beforeCrop) < 1e-3f, "first sample (zero-padded lead-in) should be near zero")
    }

    @Test
    fun `wiener masks sum to one and favour the louder output`() {
        val vocals = FloatArray(SpleeterDsp.MODEL_BINS) { 3f }
        val accompaniment = FloatArray(SpleeterDsp.MODEL_BINS) { 1f }
        val vocalsMask = FloatArray(SpleeterDsp.MODEL_BINS)
        val accMask = FloatArray(SpleeterDsp.MODEL_BINS)

        SpleeterDsp.computeMasks(vocals, 0, accompaniment, 0, vocalsMask, accMask)

        for (bin in 0 until SpleeterDsp.MODEL_BINS) {
            assertEquals(1f, vocalsMask[bin] + accMask[bin], 1e-5f)
            assertTrue(vocalsMask[bin] > 0.85f, "vocals mask should dominate, got ${vocalsMask[bin]}")
            assertTrue(accMask[bin] < 0.15f, "accompaniment mask should be small, got ${accMask[bin]}")
        }
    }

    @Test
    fun `wiener masks split evenly for silent outputs`() {
        val zeros = FloatArray(SpleeterDsp.MODEL_BINS)
        val vocalsMask = FloatArray(SpleeterDsp.MODEL_BINS)
        val accMask = FloatArray(SpleeterDsp.MODEL_BINS)

        SpleeterDsp.computeMasks(zeros, 0, zeros, 0, vocalsMask, accMask)

        for (bin in 0 until SpleeterDsp.MODEL_BINS) {
            assertEquals(0.5f, vocalsMask[bin], 1e-4f)
            assertEquals(0.5f, accMask[bin], 1e-4f)
        }
    }

    @Test
    fun `extend mask fills upper bins with the mean of the model bins`() {
        val modelMask = FloatArray(SpleeterDsp.MODEL_BINS) { bin -> if (bin % 2 == 0) 1f else 0f }
        val fullMask = FloatArray(SpleeterDsp.STFT_BINS)

        SpleeterDsp.extendMask(modelMask, fullMask)

        for (bin in 0 until SpleeterDsp.MODEL_BINS) {
            assertEquals(modelMask[bin], fullMask[bin])
        }
        for (bin in SpleeterDsp.MODEL_BINS until SpleeterDsp.STFT_BINS) {
            assertEquals(0.5f, fullMask[bin], 1e-5f)
        }
    }
}
