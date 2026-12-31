package com.theveloper.pixelplay.data.ai.ondevice.separation

import kotlin.math.PI
import kotlin.math.cos

/**
 * Spleeter 2stems 的数字参数与纯函数（STFT 分帧 / 掩码 / 逆变换），与 deezer/spleeter 的原版实现逐项对齐：
 *
 * - 波形前面补 [FRAME_LENGTH] 个零，按 [FRAME_LENGTH]=4096 / [FRAME_STEP]=1024 / 周期 Hann 做 STFT（末尾补零凑整）；
 * - 帧序列按每 [FRAMES_PER_SPLIT]=512 帧切块喂给网络（网络只取 0..1023 这 1024 个频点）；
 * - 两个网络的输出做平方归一化得到掩码：`mask_i = (out_i² + ε/2) / (out_v² + out_a² + ε)`；
 * - 掩码 1024..2048 频点用 0..1023 的均值延展（原版 `mask_extension = average`）；
 * - 逆变换：重叠相加（帧 × Hann），除以 Σw² = 1.5（原版 `WINDOW_COMPENSATION_FACTOR = 2/3`），再裁掉开头补的零。
 *
 * 期望的分块形状：每个块 [2(声道), N(块数), 512(帧), 1024(频点)]。
 */
internal object SpleeterDsp {
    const val SAMPLE_RATE = 44100
    const val FRAME_LENGTH = 4096
    const val FRAME_STEP = 1024
    const val FRAMES_PER_SPLIT = 512
    const val MODEL_BINS = 1024
    const val STFT_BINS = FRAME_LENGTH / 2 + 1
    const val SEPARATION_EPSILON = 1e-10f

    /** 周期 Hann 窗的 Σw²（75% 重叠）：1.5 */
    const val WINDOW_SUM_SQUARED = 1.5f

    val window: FloatArray = FloatArray(FRAME_LENGTH) {
        (0.5 - 0.5 * cos(2.0 * PI * it / FRAME_LENGTH)).toFloat()
    }

    /** 补零后的信号长度（前面多了 [FRAME_LENGTH] 个零） */
    fun paddedLength(samples: Int): Int = samples + FRAME_LENGTH

    /** 补零后的帧数：`tf.signal.stft(pad_end=True)` 是 ceil(长度 / 步长) */
    fun totalFrames(samples: Int): Int = (paddedLength(samples) + FRAME_STEP - 1) / FRAME_STEP

    fun totalSplits(frames: Int): Int = (frames + FRAMES_PER_SPLIT - 1) / FRAMES_PER_SPLIT

    /**
     * 单帧正变换：把第 [frameIndex] 帧（在补零后的信号坐标里）加窗后做 FFT，
     * 输出 0..2048 的实部 / 虚部（写入 [dstRe]、[dstIm] 的前 [STFT_BINS] 项）。
     */
    fun analyzeFrame(
        signal: FloatArray,
        frameIndex: Int,
        fft: Fft,
        scratchRe: FloatArray,
        scratchIm: FloatArray,
        dstRe: FloatArray,
        dstIm: FloatArray,
    ) {
        val start = frameIndex * FRAME_STEP - FRAME_LENGTH
        val window = window
        for (i in 0 until FRAME_LENGTH) {
            val index = start + i
            scratchRe[i] = (if (index in signal.indices) signal[index] else 0f) * window[i]
            scratchIm[i] = 0f
        }
        fft.forward(scratchRe, scratchIm)
        System.arraycopy(scratchRe, 0, dstRe, 0, STFT_BINS)
        System.arraycopy(scratchIm, 0, dstIm, 0, STFT_BINS)
    }

    /**
     * 单帧逆变换：由 0..2048 的复频谱（[specRe]、[specIm]）还原 4096 点实信号（加窗），写入 [dstTime]。
     * 调用方负责重叠相加与除以 Σw²。
     */
    fun synthesizeFrame(
        specRe: FloatArray,
        specIm: FloatArray,
        fft: Fft,
        scratchRe: FloatArray,
        scratchIm: FloatArray,
        dstTime: FloatArray,
    ) {
        System.arraycopy(specRe, 0, scratchRe, 0, STFT_BINS)
        System.arraycopy(specIm, 0, scratchIm, 0, STFT_BINS)
        // 共轭对称部分：X[N-k] = conj(X[k])，k = 1..N/2-1
        for (k in 1 until STFT_BINS - 1) {
            scratchRe[FRAME_LENGTH - k] = specRe[k]
            scratchIm[FRAME_LENGTH - k] = -specIm[k]
        }
        fft.inverse(scratchRe, scratchIm)
        val window = window
        for (i in 0 until FRAME_LENGTH) {
            dstTime[i] = scratchRe[i] * window[i]
        }
    }

    /**
     * 由两个网络的输出（各 [MODEL_BINS] 个频点的比值掩码）算平方归一化掩码，和为 1。
     * 输出写入 [vocalsMask]、[accompanimentMask] 的前 [MODEL_BINS] 项。
     */
    fun computeMasks(
        vocalsOut: FloatArray,
        vocalsOffset: Int,
        accompanimentOut: FloatArray,
        accompanimentOffset: Int,
        vocalsMask: FloatArray,
        accompanimentMask: FloatArray,
    ) {
        val halfEps = SEPARATION_EPSILON / 2f
        for (bin in 0 until MODEL_BINS) {
            val v = vocalsOut[vocalsOffset + bin]
            val a = accompanimentOut[accompanimentOffset + bin]
            val v2 = v * v
            val a2 = a * a
            val denom = v2 + a2 + SEPARATION_EPSILON
            vocalsMask[bin] = (v2 + halfEps) / denom
            accompanimentMask[bin] = (a2 + halfEps) / denom
        }
    }

    /**
     * 把 1024 个频点的掩码延展到 2049：1024..2048 填 0..1023 的均值（原版 average）。
     */
    fun extendMask(modelMask: FloatArray, fullMask: FloatArray) {
        var sum = 0f
        for (bin in 0 until MODEL_BINS) {
            fullMask[bin] = modelMask[bin]
            sum += modelMask[bin]
        }
        val mean = sum / MODEL_BINS
        for (bin in MODEL_BINS until STFT_BINS) {
            fullMask[bin] = mean
        }
    }
}
