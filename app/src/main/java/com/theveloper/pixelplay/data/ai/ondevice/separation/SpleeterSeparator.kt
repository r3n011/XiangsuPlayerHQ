package com.theveloper.pixelplay.data.ai.ondevice.separation

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.theveloper.pixelplay.data.ai.ondevice.firstTensorAsFloats
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.sqrt

/**
 * Spleeter 2stems 推理器：把 44.1kHz 双声道 PCM 分离成「人声」和「伴奏」两路 WAV。
 *
 * 按块（split = 512 帧 ≈ 11.9 秒）流式处理，内存占用与歌曲长度基本无关：
 * 每块 STFT → 两个 ONNX 网络 → 平方归一化掩码 → 逆 STFT 重叠相加 → 已确定的样本立刻写盘，
 * 跨块只保留 [SpleeterDsp.FRAME_LENGTH] 个样本的尾巴。
 *
 * 任务结束（或出错）必须调用 [close] 释放两个 ONNX 会话。
 */
class SpleeterSeparator private constructor(
    private val env: OrtEnvironment,
    private val vocalsSession: OrtSession,
    private val accompanimentSession: OrtSession,
) : AutoCloseable {

    /**
     * @param left / right 44.1kHz 双声道 float PCM（等长）
     * @param vocalsOut / accompanimentOut 结果写出目标；两个 WAV 的帧数应为 `left.size`
     * @param splitsPerRun 一次喂给网络几块（越大越快、内存越高）
     * @param checkCancelled 每块开始前调用，抛 CancellationException 即可中止
     * @param onProgress (已完成块数, 总块数)
     */
    fun separate(
        left: FloatArray,
        right: FloatArray,
        vocalsOut: WavWriter,
        accompanimentOut: WavWriter,
        splitsPerRun: Int = DEFAULT_SPLITS_PER_RUN,
        checkCancelled: () -> Unit = {},
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) {
        require(left.size == right.size) { "left/right length mismatch" }
        val samples = left.size
        val frames = SpleeterDsp.totalFrames(samples)
        val totalSplits = SpleeterDsp.totalSplits(frames)
        val fft = Fft(SpleeterDsp.FRAME_LENGTH)
        val groupLimit = splitsPerRun.coerceAtLeast(1) * SpleeterDsp.FRAMES_PER_SPLIT

        val specRe = Array(2) { Array(groupLimit) { FloatArray(SpleeterDsp.STFT_BINS) } }
        val specIm = Array(2) { Array(groupLimit) { FloatArray(SpleeterDsp.STFT_BINS) } }
        val scratchRe = FloatArray(SpleeterDsp.FRAME_LENGTH)
        val scratchIm = FloatArray(SpleeterDsp.FRAME_LENGTH)
        val maskMidV = FloatArray(SpleeterDsp.MODEL_BINS)
        val maskMidA = FloatArray(SpleeterDsp.MODEL_BINS)
        val maskFull = FloatArray(SpleeterDsp.STFT_BINS)
        val maskedRe = FloatArray(SpleeterDsp.STFT_BINS)
        val maskedIm = FloatArray(SpleeterDsp.STFT_BINS)
        val ifftTime = FloatArray(SpleeterDsp.FRAME_LENGTH)
        // 每个「乐器 × 声道」保留的尾巴（补零信号坐标里下一组开头 FRAME_LENGTH 个样本的部分累加）
        val carry = Array(2) { Array(2) { FloatArray(SpleeterDsp.FRAME_LENGTH) } }

        var groupStartFrame = 0
        var flushedSamples = 0L
        var splitsDone = 0

        while (groupStartFrame < frames) {
            checkCancelled()
            val groupFrames = minOf(groupLimit, frames - groupStartFrame)
            val groupSplits = (groupFrames + SpleeterDsp.FRAMES_PER_SPLIT - 1) / SpleeterDsp.FRAMES_PER_SPLIT
            val splitFrames = groupSplits * SpleeterDsp.FRAMES_PER_SPLIT

            // 1) STFT（不足整块的尾部帧按零处理）
            for (c in 0..1) {
                val signal = if (c == 0) left else right
                for (j in 0 until groupFrames) {
                    SpleeterDsp.analyzeFrame(
                        signal, groupStartFrame + j, fft, scratchRe, scratchIm, specRe[c][j], specIm[c][j]
                    )
                }
                for (j in groupFrames until splitFrames) {
                    specRe[c][j].fill(0f)
                    specIm[c][j].fill(0f)
                }
            }

            // 2) 幅度谱 → 模型输入 [2(声道), splits, 512, 1024]
            val inputSize = 2 * splitFrames * SpleeterDsp.MODEL_BINS
            val modelInput = FloatArray(inputSize)
            for (c in 0..1) {
                for (j in 0 until splitFrames) {
                    val re = specRe[c][j]
                    val im = specIm[c][j]
                    val base = (c * splitFrames + j) * SpleeterDsp.MODEL_BINS
                    for (bin in 0 until SpleeterDsp.MODEL_BINS) {
                        val r = re[bin]
                        val i = im[bin]
                        modelInput[base + bin] = sqrt(r * r + i * i)
                    }
                }
            }

            // 3) 两个网络各跑一遍
            val vocalsOutArr = runSession(vocalsSession, modelInput, groupSplits)
            val accOutArr = runSession(accompanimentSession, modelInput, groupSplits)

            // 4) 本组可确定的样本数（补零信号坐标）。样本 p 只被帧 k ≤ p/1024 覆盖，
            //    所以处理完 [.. F1) 帧后，[.. F1*1024) 都齐了。
            val flushFrames = groupFrames
            val flushCount = flushFrames * SpleeterDsp.FRAME_STEP
            val localLength = splitFrames * SpleeterDsp.FRAME_STEP + SpleeterDsp.FRAME_LENGTH
            val invWindow = 1f / SpleeterDsp.WINDOW_SUM_SQUARED

            for (instrument in 0..1) {
                val flushed = Array(2) { FloatArray(flushCount) }
                for (c in 0..1) {
                    val local = FloatArray(localLength)
                    carry[instrument][c].copyInto(local, 0, 0, SpleeterDsp.FRAME_LENGTH)
                    for (j in 0 until splitFrames) {
                        val offset = (c * splitFrames + j) * SpleeterDsp.MODEL_BINS
                        SpleeterDsp.computeMasks(vocalsOutArr, offset, accOutArr, offset, maskMidV, maskMidA)
                        SpleeterDsp.extendMask(if (instrument == 0) maskMidV else maskMidA, maskFull)
                        val re = specRe[c][j]
                        val im = specIm[c][j]
                        for (bin in 0 until SpleeterDsp.STFT_BINS) {
                            val mask = maskFull[bin]
                            maskedRe[bin] = mask * re[bin]
                            maskedIm[bin] = mask * im[bin]
                        }
                        SpleeterDsp.synthesizeFrame(maskedRe, maskedIm, fft, scratchRe, scratchIm, ifftTime)
                        val base = j * SpleeterDsp.FRAME_STEP
                        for (i in 0 until SpleeterDsp.FRAME_LENGTH) {
                            local[base + i] += ifftTime[i]
                        }
                    }
                    val out = flushed[c]
                    val nextCarry = carry[instrument][c]
                    for (i in 0 until flushCount) out[i] = local[i] * invWindow
                    for (i in 0 until SpleeterDsp.FRAME_LENGTH) nextCarry[i] = local[flushCount + i] * invWindow
                }
                writeCropped(
                    left = flushed[0],
                    right = flushed[1],
                    startSample = flushedSamples,
                    sampleCount = flushCount,
                    totalSamples = samples,
                    writer = if (instrument == 0) vocalsOut else accompanimentOut,
                )
            }

            flushedSamples += flushCount
            groupStartFrame += flushFrames
            splitsDone += groupSplits
            onProgress(minOf(splitsDone, totalSplits), totalSplits)
        }
    }

    /** 把本组算好的样本与目标区间 [FRAME_LENGTH, FRAME_LENGTH + totalSamples) 求交，交错写出到 WAV */
    private fun writeCropped(
        left: FloatArray,
        right: FloatArray,
        startSample: Long,
        sampleCount: Int,
        totalSamples: Int,
        writer: WavWriter,
    ) {
        val targetStart = SpleeterDsp.FRAME_LENGTH.toLong()
        val targetEnd = targetStart + totalSamples
        val from = maxOf(startSample, targetStart)
        val to = minOf(startSample + sampleCount, targetEnd)
        if (to <= from) return
        val count = (to - from).toInt()
        val offset = (from - startSample).toInt()
        val interleaved = FloatArray(count * 2)
        for (i in 0 until count) {
            interleaved[2 * i] = left[offset + i]
            interleaved[2 * i + 1] = right[offset + i]
        }
        writer.appendInterleaved(interleaved, count)
    }

    /** 跑一个网络：输入 [2, splits, 512, 1024]，输出同形状的掩码值 */
    private fun runSession(session: OrtSession, input: FloatArray, splits: Int): FloatArray {
        val shape = longArrayOf(
            2L,
            splits.toLong(),
            SpleeterDsp.FRAMES_PER_SPLIT.toLong(),
            SpleeterDsp.MODEL_BINS.toLong(),
        )
        val expected = 2 * splits * SpleeterDsp.FRAMES_PER_SPLIT * SpleeterDsp.MODEL_BINS
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input, 0, expected), shape).use { tensor ->
            session.run(mapOf(INPUT_NAME to tensor)).use { result ->
                val (values, outputShape) = result.firstTensorAsFloats()
                check(values.size == expected) {
                    "unexpected Spleeter output shape ${outputShape.contentToString()} (expected $expected values)"
                }
                return values
            }
        }
    }

    override fun close() {
        runCatching { vocalsSession.close() }
        runCatching { accompanimentSession.close() }
    }

    companion object {
        /** 一次喂几块：2 块在旗舰机上吞吐更好，内存吃紧的机器由调用方降到 1 */
        const val DEFAULT_SPLITS_PER_RUN = 2
        private const val INPUT_NAME = "x"
        private const val INTRA_OP_THREADS = 4

        /** 打开两个模型的会话。建会话失败（引擎不可用 / 模型版本不兼容）会抛出 */
        fun open(vocalsFile: File, accompanimentFile: File): SpleeterSeparator {
            val env = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(INTRA_OP_THREADS)
            }
            try {
                val vocals = env.createSession(vocalsFile.absolutePath, options)
                val accompaniment = env.createSession(accompanimentFile.absolutePath, options)
                return SpleeterSeparator(env, vocals, accompaniment)
            } finally {
                runCatching { options.close() }
            }
        }
    }
}
