package com.theveloper.pixelplay.utils

import com.theveloper.pixelplay.utils.AppLocaleManager
import com.theveloper.pixelplay.R

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sin

object DffDecoder {

    private const val TAG = "DffDecoder"
    private const val DSDIFF_MAGIC = "DSDIFF"
    private const val FRM_CHUNK = "FRM "
    private const val DSD_MAGIC = "DSD "
    private const val DIFF_MAGIC = "DIFF"

    /**
     * 变种快路径采纳阈值：规范配置（正确位序/offset 0）的评分通常 ≥0.85；
     * 错误 offset 的随机位流最大约 0.65（过零率项归零）。0.78 留足安全间隔，
     * 低的（安静/特殊录音）会自然回落全量 16 组搜索。
     */
    private const val EARLY_ACCEPT_SCORE = 0.78

    // Progress callback: (progressPercent, stageDescription)
    @Volatile
    var progressCallback: ((Int, String) -> Unit)? = null

    private data class DffInfo(
        val channels: Int,
        val dsdSampleRate: Long,
        val totalDsdFrames: Long,
        val dataStartPosition: Long,
        val dataSize: Long,
        /** DSF 每声道块大小（通常 4096），块末尾含声道填充；0 = 逐字节交错 */
        val channelBlockBytes: Int = 0
    )

    private data class DecodeConfig(
        val bitLsbFirst: Boolean,
        val bitOffset: Int,
        val decimationFactor: Int
    )

    fun decodeToWav(filePath: String, outputDir: File): File? {
        val file = File(filePath)
        val info = readDffInfo(file) ?: run {
            Timber.tag(TAG).e("Failed to read DFF info: ${file.name}")
            return null
        }

        val originalName = file.nameWithoutExtension
        outputDir.mkdirs()
        val tempFile = File(outputDir, "dff_decoded_$originalName.wav")

        progressCallback?.invoke(0, AppLocaleManager.getString(R.string.ui_starting_conversion, (file.name).toString()))
        TranscodeProgressManager.start(file.name)

        return runCatching {
            val outputSampleRate = selectOutputRate(info.dsdSampleRate)
            val decimationFactor = info.dsdSampleRate / outputSampleRate
            val totalPcmFrames = info.totalDsdFrames / decimationFactor
            val bytesPerSample = 2
            val totalDataBytes = totalPcmFrames * info.channels * bytesPerSample
            val durationSeconds = info.totalDsdFrames.toDouble() / info.dsdSampleRate

            Timber.tag(TAG).i(
                "DFF decode: ${file.name}, ${info.channels}ch, " +
                    "${info.dsdSampleRate}Hz DSD → ${outputSampleRate}Hz PCM, " +
                    "decimation=$decimationFactor, pcmFrames=$totalPcmFrames, " +
                    "duration=%.1fs".format(durationSeconds)
            )

            val header = buildWavHeader(
                outputSampleRate, info.channels, bytesPerSample, totalDataBytes
            )

            // Use 64-tap filter for better performance (was 128)
            val filterTaps = 64
            val filter = designLowpassFilterFloat(decimationFactor.toInt(), filterTaps)
            val filterMid = filterTaps / 2

            RandomAccessFile(file, "r").use { raf ->
                raf.seek(info.dataStartPosition)
                val dsfReader = DsfChunkReader(raf, info.channels, info.channelBlockBytes, info.dataSize)

                RandomAccessFile(tempFile, "rw").use { outRaf ->
                    outRaf.write(header)

                    // Pre-read a chunk for auto-detection
                    val detectPcmFrames = 128
                    val detectDsdFrames = (detectPcmFrames.toLong() * decimationFactor).toInt()
                    val detectDsdBytes = (detectDsdFrames.toLong() * info.channels / 8)
                        .coerceAtMost(2 * 1024 * 1024).toInt()
                    val detectBuffer = ByteArray(detectDsdBytes)
                    val actualFirstRead = dsfReader.read(detectDsdFrames, detectBuffer)

                    if (actualFirstRead <= 0) {
                        Timber.tag(TAG).e("Failed to read DSD data")
                        return@use null
                    }

                    progressCallback?.invoke(5, AppLocaleManager.getString(R.string.ui_detecting_audio_format))
                    TranscodeProgressManager.update(5, AppLocaleManager.getString(R.string.ui_detecting_audio_format))

                    val bestConfig = findBestConfig(
                        detectBuffer, actualFirstRead, info.channels,
                        decimationFactor.toInt(), filterTaps, filter, filterMid,
                        // 变种提示：DSF 规范 LSB-first，DSDIFF/raw 为 MSB-first
                        preferLsbFirst = info.channelBlockBytes > 0
                    )

                    Timber.tag(TAG).i(
                        "DSD config: LSB=${bestConfig.bitLsbFirst}, " +
                            "bitOffset=${bestConfig.bitOffset}, " +
                            "decimation=${bestConfig.decimationFactor}"
                    )

                    progressCallback?.invoke(10, AppLocaleManager.getString(R.string.ui_format_detected_starting_decoding))
                    TranscodeProgressManager.update(10, AppLocaleManager.getString(R.string.ui_format_detected_starting_decoding))

                    // Production decoding：DSF reader 重新从头读取（保留检测配置）。
                    raf.seek(info.dataStartPosition)
                    val productionDsfReader = DsfChunkReader(raf, info.channels, info.channelBlockBytes, info.dataSize)
                    // ⚡ LUT 融合卷积（标准文件比旧「位平面 + 64-tap」快 4~6 倍）
                    val dsdConvolver = DsdByteLutConvolver(info.channels, bestConfig, filter, filterMid)

                    val chunkFrames = 4096
                    val pcmChunkBytes = chunkFrames * info.channels * bytesPerSample
                    val pcmBuffer = ByteArray(pcmChunkBytes)

                    // Need extra DSD frames for filter ring (filterMid on each side)
                    val ringExtraDsd = filterMid + bestConfig.decimationFactor
                    val dsdChunkFrames = (chunkFrames.toLong() * bestConfig.decimationFactor + ringExtraDsd * 2).toInt()
                    val dsdChunkBytes = (dsdChunkFrames.toLong() * info.channels / 8)
                        .coerceAtMost(4L * 1024 * 1024).toInt()
                    val dsdBuffer = ByteArray(dsdChunkBytes)

                    var pcmFramesWritten = 0L
                    var totalBytesWritten = 0L
                    var lastProgress = 10

                    while (pcmFramesWritten < totalPcmFrames) {
                        val pcmFramesInChunk =
                            minOf(chunkFrames.toLong(), totalPcmFrames - pcmFramesWritten)
                        val dsdFramesNeeded =
                            (pcmFramesInChunk * bestConfig.decimationFactor + ringExtraDsd * 2).toInt()
                        val dsdBytesNeeded =
                            (dsdFramesNeeded.toLong() * info.channels / 8)
                                .coerceAtMost(dsdChunkBytes.toLong()).toInt()

                        var dsdBytesRead = 0
                        while (dsdBytesRead < dsdBytesNeeded) {
                            val toRead = minOf(
                                dsdBytesNeeded - dsdBytesRead,
                                dsdChunkBytes - dsdBytesRead
                            )
                            val actualRead = productionDsfReader.read(
                                dsdFramesNeeded, dsdBuffer, dsdBytesRead
                            ).coerceAtMost(toRead)
                            if (actualRead <= 0) break
                            dsdBytesRead += actualRead
                        }

                        if (dsdBytesRead == 0) break

                        // ⚡ LUT 融合卷积：位展开 + 滤波一次完成（不再生成浮点位平面）
                        dsdConvolver.convolve(
                            dsdBuffer, dsdBytesRead, pcmFramesInChunk.toInt(), pcmBuffer, 0
                        )

                        pcmFramesWritten += pcmFramesInChunk

                        val writeBytes =
                            (pcmFramesInChunk * info.channels * bytesPerSample).toInt()
                        outRaf.write(pcmBuffer, 0, writeBytes.coerceAtMost(pcmChunkBytes))
                        totalBytesWritten += writeBytes

                        // Report progress every 10%
                        val progress = 10 + ((pcmFramesWritten * 90) / totalPcmFrames).toInt()
                        if (progress >= lastProgress + 10) {
                            lastProgress = progress
                            progressCallback?.invoke(
                                progress,
                                AppLocaleManager.getString(R.string.ui_converting_frames, (progress).toString(), (pcmFramesWritten).toString(), (totalPcmFrames).toString())
                            )
                            TranscodeProgressManager.update(progress, AppLocaleManager.getString(R.string.ui_converting, (progress).toString()))
                            Timber.tag(TAG).i(
                                "Transcoding progress: $progress% " +
                                    "($pcmFramesWritten/$totalPcmFrames frames)"
                            )
                        }
                    }

                    progressCallback?.invoke(100, AppLocaleManager.getString(R.string.ui_conversion_complete))
                    TranscodeProgressManager.update(100, AppLocaleManager.getString(R.string.ui_conversion_complete))

                    // Fix header
                    val actualDataBytes = totalBytesWritten.toInt()
                    val actualDuration = pcmFramesWritten.toDouble() / outputSampleRate
                    val fixedHeader = buildWavHeader(
                        outputSampleRate, info.channels, bytesPerSample,
                        actualDataBytes.toLong()
                    )
                    outRaf.seek(0)
                    outRaf.write(fixedHeader)

                    Timber.tag(TAG).i(
                        "Decoded ${file.name} → ${tempFile.name} " +
                            "(${tempFile.length()} bytes, $pcmFramesWritten frames, " +
                            "%.1fs)".format(actualDuration)
                    )
                }
            }

            TranscodeProgressManager.complete()
            tempFile
        }.getOrElse { e ->
            Timber.tag(TAG).e(e, "DFF decode failed: ${file.name}")
            TranscodeProgressManager.reset()
            null
        }
    }

    private fun selectOutputRate(dsdSampleRate: Long): Int {
        val candidates = mutableListOf<Int>()

        for (div in listOf(32, 64, 16, 128)) {
            val rate = dsdSampleRate / div
            if (rate > 0 && rate <= 352800 && rate.toInt().toLong() == rate) {
                candidates.add(rate.toInt())
            }
        }

        when (dsdSampleRate) {
            2_822_400L -> candidates.add(88200)
            5_644_800L -> candidates.add(176400)
            1_411_200L -> candidates.add(44100)
            44_100_000L -> candidates.add(352800)
        }

        val validRates = candidates
            .filter { it > 0 && it <= 192000 }
            .distinct()
            .sortedDescending()

        if (validRates.isNotEmpty()) {
            return validRates.first()
        }

        return when {
            dsdSampleRate % 44100 == 0L -> 44100
            dsdSampleRate % 48000 == 0L -> 48000
            else -> 44100
        }
    }

    private fun buildWavHeader(
        sampleRate: Int,
        channels: Int,
        bytesPerSample: Int,
        totalDataBytes: Long
    ): ByteArray {
        val header = ByteArray(44)
        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
        buf.putInt((44 + totalDataBytes - 8).toInt())
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        val byteRate = sampleRate * channels * bytesPerSample
        buf.putInt(byteRate)
        buf.putShort((channels * bytesPerSample).toShort())
        buf.putShort((bytesPerSample * 8).toShort())
        buf.put("data".toByteArray())
        buf.putInt(totalDataBytes.toInt())
        return header
    }

    private fun designLowpassFilter(
        decimationFactor: Int,
        tapCount: Int
    ): DoubleArray {
        val nyquist = 1.0 / (2.0 * decimationFactor)
        val cutoff = nyquist * 0.4

        val taps = DoubleArray(tapCount)
        val mid = tapCount / 2

        for (i in 0 until tapCount) {
            val n = i - mid
            val w = 0.5 * (1.0 - cos(2.0 * PI * i / (tapCount - 1).toDouble()))
            val s = if (n == 0) {
                2.0 * cutoff
            } else {
                sin(2.0 * PI * cutoff * n) / (PI * n)
            }
            taps[i] = s * w
        }

        var sum = 0.0
        for (t in taps) sum += t
        val norm = decimationFactor.toDouble() / sum
        for (i in 0 until tapCount) taps[i] *= norm

        return taps
    }

    /**
     * Design lowpass filter using FloatArray for better performance on Android
     */
    private fun designLowpassFilterFloat(
        decimationFactor: Int,
        tapCount: Int
    ): FloatArray {
        val nyquist = 1.0f / (2.0f * decimationFactor)
        val cutoff = nyquist * 0.4f
        val piF = PI.toFloat()

        val taps = FloatArray(tapCount)
        val mid = tapCount / 2

        for (i in 0 until tapCount) {
            val n = i - mid
            val w = 0.5f * (1.0f - cos(2.0f * piF * i / (tapCount - 1).toFloat()))
            val s = if (n == 0) {
                2.0f * cutoff
            } else {
                sin(2.0f * piF * cutoff * n) / (piF * n)
            }
            taps[i] = s * w
        }

        var sum = 0.0f
        for (t in taps) sum += t
        val norm = decimationFactor.toFloat() / sum
        for (i in 0 until tapCount) taps[i] *= norm

        return taps
    }

    /**
     * Pre-extract all DSD bits from byte buffer into a float array.
     * Output layout: dsdBitPlanes[frame * channels + channel] = ±1.0
     * This eliminates byte/bit extraction from the hot convolution loop.
     */
    private fun extractDsdBits(
        dsdData: ByteArray,
        dsdBytes: Int,
        channels: Int,
        config: DecodeConfig,
        dsdBitPlanes: FloatArray,
        totalDsdFrames: Int
    ) {
        val bitLsbFirst = config.bitLsbFirst
        val bitOffset = config.bitOffset

        for (frame in 0 until totalDsdFrames) {
            for (ch in 0 until channels) {
                val dsdFrameIdx = frame.toLong() + bitOffset

                val byteIdx = ((dsdFrameIdx / 8).toInt() * channels) + ch
                if (byteIdx in 0 until dsdBytes) {
                    val bitIdx = if (bitLsbFirst) {
                        (dsdFrameIdx % 8).toInt()
                    } else {
                        7 - (dsdFrameIdx % 8).toInt()
                    }
                    val bit = (dsdData[byteIdx].toInt() shr bitIdx) and 1
                    dsdBitPlanes[frame * channels + ch] = if (bit == 1) 1.0f else -1.0f
                } else {
                    dsdBitPlanes[frame * channels + ch] = 0.0f
                }
            }
        }
    }

    /**
     * ⚡ 字节 LUT 融合卷积（生产路径专用）。把旧的「位展开成 ±1 浮点平面 +
     *    64-tap 卷积」两步合成按字节查表：
     *
     *      sum = Σ (2·bit − 1) · f = 2 · Σ bit·f − Σ f
     *
     * 每个输出样本 = 8 次查表 + 加法（64 taps = 8 字节），替代原来的 64 次乘加，
     * 且完全不生成每块 ~1MB 的 float 位平面（省内存带宽）。位序（MSB/LSB）在
     * 建表时折算；仅当 bitOffset==0 且 decimation 为 8 的倍数（标准文件 +
     * 16/32/64/128 倍抽取）启用，窗口越过缓冲首尾的少量边界样本回退标量路径，
     * 与旧实现的零填充语义一致。
     */
    private class DsdByteLutConvolver(
        private val channels: Int,
        private val config: DecodeConfig,
        private val filter: FloatArray,
        private val filterMid: Int
    ) {
        private val slots = filter.size / 8
        private val enabled = config.bitOffset == 0 &&
            config.decimationFactor % 8 == 0 &&
            filter.size >= 8 && filter.size % 8 == 0
        private val lut: Array<FloatArray>
        private val onesNormalizer: Float

        init {
            var total = 0f
            for (f in filter) total += f
            onesNormalizer = total
            lut = Array(slots) { FloatArray(256) }
            if (enabled) {
                for (s in 0 until slots) {
                    val base = s * 8
                    val row = lut[s]
                    for (v in 0 until 256) {
                        var acc = 0f
                        for (b in 0 until 8) {
                            val bitPos = if (config.bitLsbFirst) b else 7 - b
                            if (((v shr bitPos) and 1) == 1) acc += filter[base + b]
                        }
                        row[v] = acc
                    }
                }
            }
        }

        fun convolve(
            dsdData: ByteArray,
            dsdBytes: Int,
            pcmFrames: Int,
            pcmOutput: ByteArray,
            pcmOffset: Int
        ) {
            val decim = config.decimationFactor
            val inv = 1f / decim
            val maxSample = Short.MAX_VALUE.toFloat()
            val minSample = Short.MIN_VALUE.toFloat()

            for (frame in 0 until pcmFrames) {
                val center = frame * decim + decim / 2
                val windowStartBit = center - filterMid
                val startByteBase = windowStartBit / 8
                for (ch in 0 until channels) {
                    val sum: Float
                    if (enabled) {
                        var acc = 0f
                        var inRange = true
                        for (s in 0 until slots) {
                            val bitByte = startByteBase + s
                            val byteIdx = bitByte * channels + ch
                            if (bitByte < 0 || byteIdx >= dsdBytes) {
                                inRange = false
                                break
                            }
                            acc += lut[s][dsdData[byteIdx].toInt() and 0xFF]
                        }
                        sum = if (inRange) 2f * acc - onesNormalizer
                        else scalarSum(dsdData, dsdBytes, windowStartBit, ch)
                    } else {
                        sum = scalarSum(dsdData, dsdBytes, windowStartBit, ch)
                    }
                    val pcmValue = (sum * inv * maxSample)
                        .coerceIn(minSample, maxSample)
                        .toInt().toShort()
                    val outPos = pcmOffset + (frame * channels + ch) * 2
                    if (outPos + 1 < pcmOutput.size) {
                        val v = pcmValue.toInt()
                        pcmOutput[outPos] = (v and 0xFF).toByte()
                        pcmOutput[outPos + 1] = ((v shr 8) and 0xFF).toByte()
                    }
                }
            }
        }

        /** 标量回退（边界样本 / 非对齐配置）：与旧实现的零填充语义一致。 */
        private fun scalarSum(
            dsdData: ByteArray,
            dsdBytes: Int,
            windowStartBit: Int,
            ch: Int
        ): Float {
            var sum = 0f
            for (t in filter.indices) {
                val bitFrame = windowStartBit + t
                if (bitFrame < 0) continue
                val byteIdx = (bitFrame / 8) * channels + ch
                if (byteIdx >= dsdBytes) continue
                val bitPos = if (config.bitLsbFirst) bitFrame % 8 else 7 - (bitFrame % 8)
                val bit = (dsdData[byteIdx].toInt() shr bitPos) and 1
                sum += (if (bit == 1) 1f else -1f) * filter[t]
            }
            return sum
        }
    }

    /**
     * Fast convolution: pre-extracted DSD bit planes × filter taps → PCM output
     * Inner loop is just multiply-accumulate on a flat float array.
     * Optimized with float array and reduced bounds checking.
     * （检测阶段使用；生产路径已改用 [DsdByteLutConvolver]）
     */
    private fun convolveDsdToPcm(
        dsdBitPlanes: FloatArray,
        totalDsdFrames: Int,
        channels: Int,
        config: DecodeConfig,
        filter: FloatArray,
        filterMid: Int,
        pcmOutput: ByteArray,
        pcmOffset: Int,
        pcmFrames: Int
    ) {
        val decimationFactor = config.decimationFactor
        val invDecimation = 1.0f / decimationFactor
        val maxSample = Short.MAX_VALUE.toFloat()
        val minSample = Short.MIN_VALUE.toFloat()

        for (frame in 0 until pcmFrames) {
            val centerFrame = (frame.toLong() * decimationFactor + decimationFactor / 2).toInt()

            for (ch in 0 until channels) {
                var sum = 0.0f

                // Convolve: sum of filter[t] * dsdBits[centerFrame + t - filterMid]
                var idx = (centerFrame - filterMid) * channels + ch
                val filterSize = filter.size
                val bitPlanesSize = dsdBitPlanes.size
                
                for (t in 0 until filterSize) {
                    if (idx >= 0 && idx < bitPlanesSize) {
                        sum += dsdBitPlanes[idx] * filter[t]
                    }
                    idx += channels
                }

                val pcmValue = (sum * invDecimation * maxSample)
                    .coerceIn(minSample, maxSample)
                    .toInt().toShort()

                val outPos = pcmOffset + (frame * channels + ch) * 2
                if (outPos + 1 < pcmOutput.size) {
                    val v = pcmValue.toInt()
                    pcmOutput[outPos] = (v and 0xFF).toByte()
                    pcmOutput[outPos + 1] = ((v shr 8) and 0xFF).toByte()
                }
            }
        }
    }

    private fun findBestConfig(
        dsdData: ByteArray,
        dsdBytes: Int,
        channels: Int,
        baseDecimation: Int,
        filterTaps: Int,
        filter: FloatArray,
        filterMid: Int,
        /**
         * ⚡ 容器变种提示：DSF 规范为 LSB-first、DSDIFF/DIFF/raw 为 MSB-first。
         * 先按规范默认（offset 0）测一次，得分足够高直接采纳，跳过 16 组盲测；
         * 不规范转档文件得分低时仍走全量搜索，识别能力不变。
         */
        preferLsbFirst: Boolean = false
    ): DecodeConfig {
        val candidates = mutableListOf<Pair<DecodeConfig, Double>>()
        val pcmBuffer = ByteArray(64 * channels * 2)

        val decim = baseDecimation

        // ── 变种快路径：规范位序 + offset 0 ──────────────────────────────
        run {
            val preferred = DecodeConfig(
                bitLsbFirst = preferLsbFirst,
                bitOffset = 0,
                decimationFactor = decim
            )
            val testFrames = 32
            val dsdFramesNeeded =
                (testFrames.toLong() * decim + filterMid * 2).toInt()
            val safeFrames = dsdFramesNeeded.coerceAtMost(dsdBytes * 8 / channels)
            if (safeFrames >= filterTaps) {
                val bitPlanes = FloatArray(safeFrames * channels)
                extractDsdBits(dsdData, dsdBytes, channels, preferred, bitPlanes, safeFrames)
                convolveDsdToPcm(
                    bitPlanes, safeFrames, channels, preferred, filter, filterMid,
                    pcmBuffer, 0, testFrames
                )
                val score = evaluateAudioQuality(pcmBuffer, 0, testFrames * channels)
                if (score >= EARLY_ACCEPT_SCORE) {
                    Timber.tag(TAG).i(
                        "Config fast-path accepted: LSB=%s offset=0 score=%.2f",
                        preferLsbFirst, score
                    )
                    return preferred
                }
            }
        }

        for (bitOff in 0 until 8) {
            val config = DecodeConfig(
                bitLsbFirst = false,
                bitOffset = bitOff,
                decimationFactor = decim
            )

            val testFrames = 32
            val dsdFramesNeeded = (testFrames.toLong() * decim + filterMid * 2).toInt()
            val dsdFramesNeededSafe = dsdFramesNeeded.coerceAtMost(dsdBytes * 8 / channels)

            // Extract bits
            val bitPlanes = FloatArray(dsdFramesNeededSafe * channels)
            extractDsdBits(
                dsdData, dsdBytes, channels,
                config, bitPlanes, dsdFramesNeededSafe
            )

            // Convolve
            convolveDsdToPcm(
                bitPlanes, dsdFramesNeededSafe, channels,
                config, filter, filterMid,
                pcmBuffer, 0, testFrames
            )

            val score = evaluateAudioQuality(pcmBuffer, 0, testFrames * channels)
            candidates.add(config to score)
        }

        // Also try LSB-first just in case
        for (bitOff in 0 until 8) {
            val config = DecodeConfig(
                bitLsbFirst = true,
                bitOffset = bitOff,
                decimationFactor = decim
            )

            val testFrames = 32
            val dsdFramesNeeded = (testFrames.toLong() * decim + filterMid * 2).toInt()
            val dsdFramesNeededSafe = dsdFramesNeeded.coerceAtMost(dsdBytes * 8 / channels)

            val bitPlanes = FloatArray(dsdFramesNeededSafe * channels)
            extractDsdBits(
                dsdData, dsdBytes, channels,
                config, bitPlanes, dsdFramesNeededSafe
            )

            convolveDsdToPcm(
                bitPlanes, dsdFramesNeededSafe, channels,
                config, filter, filterMid,
                pcmBuffer, 0, testFrames
            )

            val score = evaluateAudioQuality(pcmBuffer, 0, testFrames * channels)
            candidates.add(config to score)
        }

        candidates.sortByDescending { it.second }

        Timber.tag(TAG).d("Top 5 configs:")
        candidates.take(5).forEach { (config, score) ->
            Timber.tag(TAG).d(
                "  LSB=${config.bitLsbFirst}, bitOff=${config.bitOffset}: score=%.1f".format(score)
            )
        }

        return candidates.first().first
    }

    private fun evaluateAudioQuality(buffer: ByteArray, offset: Int, sampleCount: Int): Double {
        if (sampleCount < 4) return 0.0

        var zeroCrossings = 0
        var level = 0.0
        var minVal = Int.MAX_VALUE
        var maxVal = Int.MIN_VALUE

        for (i in 0 until sampleCount) {
            val pos = offset + i * 2
            if (pos + 1 >= buffer.size) break
            val sample = (buffer[pos].toInt() and 0xFF) or
                ((buffer[pos + 1].toInt() and 0xFF) shl 8)
            val signedSample = if (sample > Short.MAX_VALUE.toInt()) {
                sample - 65536
            } else {
                sample
            }
            level += kotlin.math.abs(signedSample)
            if (signedSample < minVal) minVal = signedSample
            if (signedSample > maxVal) maxVal = signedSample

            if (i > 0) {
                val prevPos = offset + (i - 1) * 2
                val prevSample = (buffer[prevPos].toInt() and 0xFF) or
                    ((buffer[prevPos + 1].toInt() and 0xFF) shl 8)
                val prevSigned = if (prevSample > Short.MAX_VALUE.toInt()) {
                    prevSample - 65536
                } else {
                    prevSample
                }
                if ((signedSample >= 0) != (prevSigned >= 0)) {
                    zeroCrossings++
                }
            }
        }

        val actualCount = minOf(sampleCount, (buffer.size - offset) / 2)
        if (actualCount < 4) return 0.0

        val avgLevel = level / actualCount
        val zcRate = zeroCrossings.toDouble() / actualCount
        val range = (maxVal - minVal).toDouble()

        val levelScore = if (avgLevel > 100.0 && avgLevel < 30000.0) {
            1.0
        } else if (avgLevel > 10.0) {
            0.5
        } else {
            0.01
        }

        val zcScore = when {
            zcRate < 0.05 -> 1.0
            zcRate < 0.15 -> 0.7
            zcRate < 0.3 -> 0.3
            else -> 0.0
        }

        val rangeScore = if (range > 1000.0) 1.0 else if (range > 100.0) 0.5 else 0.1

        return levelScore * 0.4 + zcScore * 0.35 + rangeScore * 0.25
    }

    private fun readDffInfo(file: File): DffInfo? {
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(32)
                val headerRead = raf.read(header)
                val headerStr = String(header, 0, headerRead.coerceAtLeast(0))

                Timber.tag(TAG).d(
                    "File header (${file.length()} bytes): " +
                        header.take(32).joinToString(" ") { "%02X".format(it) }
                )

                when {
                    headerStr.startsWith(DSDIFF_MAGIC) || headerStr.startsWith(DIFF_MAGIC) -> {
                        Timber.tag(TAG).i("Detected DSDIFF container")
                        parseDsdiff(raf, file)
                    }
                    headerStr.startsWith(DSD_MAGIC) -> {
                        Timber.tag(TAG).i("Detected DSF container")
                        parseDsf(raf, file, header)
                    }
                    else -> {
                        Timber.tag(TAG).i("Unknown DFF container, trying raw DSD interpretation")
                        tryRawDsd(file, header)
                    }
                }
            }
        }.getOrNull()
    }

    private fun parseDsdiff(raf: RandomAccessFile, file: File): DffInfo? {
        raf.seek(8)

        val programFormat = raf.read()
        val numChannels = raf.read()

        val srBytes = ByteArray(4)
        raf.readFully(srBytes)
        val dsdSampleRate = ByteBuffer.wrap(srBytes).order(ByteOrder.BIG_ENDIAN).int.toLong()

        Timber.tag(TAG).d("DSDIFF: channels=$numChannels, sampleRate=$dsdSampleRate")

        var totalDataSize = 0L
        var dataStart = raf.filePointer
        var foundSoundData = false

        while (true) {
            val chunkIdBytes = ByteArray(4)
            val read = raf.read(chunkIdBytes)
            if (read < 4) break

            val chunkId = String(chunkIdBytes)
            val chunkSizeBytes = ByteArray(4)
            raf.readFully(chunkSizeBytes)
            val chunkSize = ByteBuffer.wrap(chunkSizeBytes).order(ByteOrder.BIG_ENDIAN).int.toLong()

            if (chunkId == FRM_CHUNK) {
                val soundStart = raf.filePointer

                val typeBytes = ByteArray(4)
                raf.readFully(typeBytes)
                val dataType = String(typeBytes)

                if (dataType.startsWith("DSD")) {
                    foundSoundData = true
                    dataStart = raf.filePointer
                    totalDataSize = chunkSize - 4
                    Timber.tag(TAG).d(
                        "Found DSD sound data at $dataStart, size=$totalDataSize"
                    )
                    break
                } else {
                    raf.seek(soundStart + chunkSize - 4)
                }
            } else {
                raf.seek(raf.filePointer + chunkSize)
            }
        }

        if (!foundSoundData) {
            Timber.tag(TAG).e("No DSD sound data found in DSDIFF file")
            return null
        }

        val totalDsdFrames = totalDataSize * 8 / numChannels

        return DffInfo(
            channels = numChannels,
            dsdSampleRate = dsdSampleRate,
            totalDsdFrames = totalDsdFrames,
            dataStartPosition = dataStart,
            dataSize = totalDataSize
        )
    }

    /**
     * 解析标准 DSF 容器。字段均为 little-endian，不能沿用 DFF 的 big-endian。
     *
     * `DSD ` 头 28 字节；`fmt ` 从 28 开始，channels 在 44、sampleRate 在 48、
     * sampleCount 在 56、blockSizePerChannel 在 68。`data` chunk 的 12 字节头
     * 之后才是 DSD 位流，每个声道按 blockSizePerChannel 独立交错。
     */
    private fun parseDsf(raf: RandomAccessFile, file: File, header: ByteArray): DffInfo? {
        fun littleLong(bytes: ByteArray, offset: Int): Long {
            var value = 0L
            for (i in 7 downTo 0) value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
            return value
        }
        fun littleInt(bytes: ByteArray, offset: Int): Int =
            ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int

        val dsdChunkSize = littleLong(header, 4)
        if (dsdChunkSize < 28L || dsdChunkSize > file.length()) return null
        raf.seek(28)
        val chunkId = ByteArray(4)
        if (raf.read(chunkId) != 4 || String(chunkId) != "fmt ") return null
        val fmtSizeBytes = ByteArray(8)
        raf.readFully(fmtSizeBytes)
        val fmtSize = littleLong(fmtSizeBytes, 0)
        // fmt chunk 为 52 字节（含自身 12 字节头），保留兼容更大的扩展头。
        if (fmtSize < 52L) return null
        val fmt = ByteArray((fmtSize - 12L).coerceAtMost(4096L).toInt())
        raf.readFully(fmt)
        val channels = littleInt(fmt, 12)
        val dsdSampleRate = littleInt(fmt, 20).toLong() and 0xFFFFFFFFL
        val bitsPerSample = littleInt(fmt, 24)
        val sampleCount = littleLong(fmt, 28)
        val blockBytes = littleInt(fmt, 40)
        if (channels !in 1..8 || dsdSampleRate <= 0L || sampleCount <= 0L) {
            Timber.tag(TAG).e("Invalid DSF fmt: channels=$channels, rate=$dsdSampleRate, frames=$sampleCount")
            return null
        }

        raf.seek(28L + fmtSize)
        val dataHeader = ByteArray(12)
        raf.readFully(dataHeader)
        if (String(dataHeader, 0, 4) != "data") {
            Timber.tag(TAG).e("DSF data chunk not found")
            return null
        }
        val dataStart = raf.filePointer
        val declaredDataSize = littleLong(dataHeader, 4) - 12L
        val dataSize = declaredDataSize.coerceIn(0L, file.length() - dataStart)
        val usableBlockBytes = if (bitsPerSample == 1 && blockBytes > 0) blockBytes else 0
        val totalFrames = minOf(sampleCount, dataSize * 8L / channels)
        Timber.tag(TAG).i(
            "DSF: channels=$channels, rate=$dsdSampleRate, frames=$totalFrames, " +
                "dataStart=$dataStart, blockBytes=$usableBlockBytes"
        )
        return DffInfo(
            channels = channels,
            dsdSampleRate = dsdSampleRate,
            totalDsdFrames = totalFrames,
            dataStartPosition = dataStart,
            dataSize = dataSize,
            channelBlockBytes = usableBlockBytes
        )
    }

    private class DsfChunkReader(
        private val raf: RandomAccessFile,
        private val channels: Int,
        private val blockBytes: Int,
        private val dataSize: Long
    ) {
        private var rawBytes = ByteArray(0)
        private var interleaved = ByteArray(0)
        private var consumedBytes = 0L      // 文件内已消费的原始字节
        private var consumedOctets = 0L     // 每声道已消费的八位组数（块布局绝对索引）
        private var bufferOctets = 0        // 当前 interleaved 中可读的八位组数
        private var octetCursor = 0

        fun read(frames: Int, destination: ByteArray, offset: Int = 0): Int {
            if (blockBytes <= 0) {
                val length = minOf(
                    destination.size - offset,
                    (dataSize - consumedBytes).coerceAtLeast(0L).toInt()
                )
                if (length <= 0) return 0
                var total = 0
                while (total < length) {
                    val read = raf.read(destination, offset + total, length - total)
                    if (read <= 0) break
                    total += read
                }
                consumedBytes += total
                return total
            }
            // frames = 位帧数 → 需要的字节数（八位组 × 声道）
            val needBytes = minOf(
                (frames.toLong() * channels / 8L).toInt(),
                destination.size - offset
            )
            if (needBytes <= 0) return 0
            var produced = 0
            while (produced < needBytes) {
                if (octetCursor >= bufferOctets) {
                    // 续读原始字节：必须按「整块」对齐（每块 blockBytes*channels 字节），
                    // 否则块布局的块内偏移会错位。
                    val desiredOctets = ((needBytes - produced) / channels).coerceAtLeast(1) + 1
                    val octetsWanted =
                        ((desiredOctets + blockBytes - 1) / blockBytes) * blockBytes
                    val rawWanted = octetsWanted * channels
                    if (rawBytes.size < rawWanted) rawBytes = ByteArray(rawWanted)
                    if (interleaved.size < rawWanted) interleaved = ByteArray(rawWanted)
                    val length = minOf(rawWanted.toLong(), dataSize - consumedBytes)
                        .coerceAtLeast(0L).toInt()
                    if (length < channels) return produced
                    var total = 0
                    while (total < length) {
                        val read = raf.read(rawBytes, total, length - total)
                        if (read <= 0) break
                        total += read
                    }
                    val usable = (total / channels) * channels
                    if (usable <= 0) return produced
                    val outBytes = deinterleaveDsf(
                        rawBytes, usable, channels, blockBytes, interleaved, consumedOctets
                    )
                    consumedBytes += usable
                    consumedOctets += (usable / channels).toLong()
                    bufferOctets = outBytes / channels
                    octetCursor = 0
                    if (bufferOctets <= 0) return produced
                }
                val avail = (bufferOctets - octetCursor) * channels
                val copy = minOf(avail, needBytes - produced)
                System.arraycopy(interleaved, octetCursor * channels, destination, offset + produced, copy)
                produced += copy
                octetCursor += copy / channels
                if (copy % channels != 0) {
                    // 未按声道对齐的残余（needBytes 非整八位组）：丢弃半帧，避免死循环
                    octetCursor = bufferOctets
                }
            }
            return produced
        }
    }

    /**
     * DSF 块重排（八位组单位）：输入 source 为从 [startOctet] 起的连续原始字节，
     * 输出按「每个八位组：ch0 字节, ch1 字节, …」排列。
     *
     * ⚡ 修复：旧实现按「位帧」步进并对每个源字节重复写入 8 份（单位错位），
     *    导致 DSF 变种解出的位数被 8 倍拉伸、音频异常。现在以八位组为最小单位，
     *    逐声道取块内偏移（block*span + ch*blockBytes + inBlock），无逐位取模。
     */
    private fun deinterleaveDsf(
        source: ByteArray,
        sourceBytes: Int,
        channels: Int,
        blockBytes: Int,
        destination: ByteArray,
        startOctet: Long
    ): Int {
        if (blockBytes <= 0) {
            val length = minOf(sourceBytes, destination.size)
            System.arraycopy(source, 0, destination, 0, length)
            return length
        }
        val span = blockBytes.toLong() * channels
        // source 是本轮从 startOctet 起的「整块对齐」窗口：块号要减去起始块，换算成窗口内相对块
        val startBlock = startOctet / blockBytes
        val maxOut = destination.size - channels
        var produced = 0
        var absOctet = startOctet
        while (produced <= maxOut) {
            val block = absOctet / blockBytes
            val inBlock = (absOctet % blockBytes).toInt()
            val localBlockBase = (block - startBlock) * span
            val lastChannelByte = localBlockBase + (channels - 1).toLong() * blockBytes + inBlock
            if (lastChannelByte >= sourceBytes) break
            for (ch in 0 until channels) {
                destination[produced + ch] =
                    source[(localBlockBase + ch.toLong() * blockBytes + inBlock).toInt()]
            }
            produced += channels
            absOctet++
        }
        return produced
    }

    private fun parseRawDsd(raf: RandomAccessFile, file: File, header: ByteArray): DffInfo? {
        val channels = if (header.size >= 17) {
            val ch = header[16].toInt() and 0xFF
            if (ch > 0 && ch <= 8) ch else 2
        } else 2

        val dsdSampleRate = if (header.size >= 21) {
            val sr = ByteBuffer.wrap(header, 17, 4).order(ByteOrder.BIG_ENDIAN).int.toLong()
            if (sr > 0) sr else 2822400L
        } else 2822400L

        val dataStart = raf.filePointer

        val totalDataSize = file.length() - dataStart
        val totalDsdFrames = totalDataSize * 8 / channels

        Timber.tag(TAG).d("Raw DSD: channels=$channels, rate=$dsdSampleRate, dataStart=$dataStart")

        return DffInfo(
            channels = channels,
            dsdSampleRate = dsdSampleRate,
            totalDsdFrames = totalDsdFrames,
            dataStartPosition = dataStart,
            dataSize = totalDataSize
        )
    }

    private fun tryRawDsd(file: File, header: ByteArray): DffInfo? {
        val channels = 2
        val dsdSampleRate = 2822400L

        val totalDataSize = file.length()
        val totalDsdFrames = totalDataSize * 8 / channels

        Timber.tag(TAG).d(
            "Raw DSD (no container): channels=$channels, rate=$dsdSampleRate, " +
                "size=$totalDataSize, frames=$totalDsdFrames"
        )

        return DffInfo(
            channels = channels,
            dsdSampleRate = dsdSampleRate,
            totalDsdFrames = totalDsdFrames,
            dataStartPosition = 0,
            dataSize = totalDataSize
        )
    }

    /**
     * 用 DSD 位流本身算真实时长：`时长 = 每声道帧数 ÷ 位率`。
     *
     * DSF/DFF 交给 TagLib 常常算错 —— DSF 会把 DSD 位率（DSD64 = 2 822 400 Hz）
     * 当成 PCM 采样率去除字节数，算出上百小时。这里用 DffInfo 的帧数与位率重算。
     *
     * @return 毫秒；不是 DSD 文件或解析失败时返回 null
     */
    fun readDsdTimingMs(filePath: String): Long? {
        return runCatching {
            val file = File(filePath)
            if (!file.exists() || file.length() < 32) return@runCatching null
            val info = readDffInfo(file) ?: return@runCatching null
            if (info.dsdSampleRate <= 0L || info.totalDsdFrames <= 0L) return@runCatching null
            (info.totalDsdFrames * 1000.0 / info.dsdSampleRate).toLong()
        }.getOrNull()
    }

    fun isDffFile(filePath: String): Boolean {
        return runCatching {
            val file = File(filePath)
            if (!file.exists() || file.length() < 4) return@runCatching false
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(32)
                raf.read(header)
                val headerStr = String(header)

                val ext = filePath.substringAfterLast('.', "").lowercase()

                headerStr.startsWith(DSDIFF_MAGIC) ||
                    headerStr.startsWith(DIFF_MAGIC) ||
                    headerStr.startsWith(DSD_MAGIC) ||
                    ext in listOf("dff", "dsd", "dif", "dsf")
            }
        }.getOrDefault(false)
    }

    /**
     * 边听边转码：后台线程持续把 DFF/DSD 解码成临时 WAV，ExoPlayer 同时从该文件读取。
     */
    @UnstableApi
    class DffStreamingDataSource internal constructor(
        private val filePath: String,
        private val uri: Uri?,
        private val outputDir: File
    ) : DataSource {

        private val lock = Object()

        @Volatile
        private var running = false

        @Volatile
        private var decoderFinished = false

        @Volatile
        private var decoderError: Throwable? = null

        @Volatile
        private var writePosition: Long = HEADER_SIZE.toLong()

        private var decoderThread: Thread? = null
        private var tempFile: File? = null
        private var readRaf: RandomAccessFile? = null

        private var headerBytes: ByteArray? = null
        private var readPosition: Long = 0
        private var totalBytes: Long = 0

        private lateinit var dffInfo: DffInfo
        private lateinit var decodeConfig: DecodeConfig
        private var outputSampleRate: Int = 0
        private var totalPcmFrames: Long = 0

        private var transferListener: TransferListener? = null
        private var dataSpec: DataSpec? = null

        override fun addTransferListener(transferListener: TransferListener) {
            this.transferListener = transferListener
        }

        override fun open(dataSpec: DataSpec): Long {
            val file = File(filePath)
            val info = readDffInfo(file)
                ?: throw IOException("Failed to read DFF info: $filePath")
            dffInfo = info

            outputSampleRate = selectOutputRate(info.dsdSampleRate)
            val decimationFactor = info.dsdSampleRate / outputSampleRate
            totalPcmFrames = info.totalDsdFrames / decimationFactor
            val totalDataBytes = totalPcmFrames * info.channels * BYTES_PER_SAMPLE
            totalBytes = HEADER_SIZE + totalDataBytes
            headerBytes = buildWavHeader(
                outputSampleRate, info.channels, BYTES_PER_SAMPLE, totalDataBytes
            )

            outputDir.mkdirs()
            tempFile = File.createTempFile("dff_stream_", ".wav", outputDir).apply { deleteOnExit() }
            RandomAccessFile(tempFile!!, "rw").use {
                it.setLength(0)
                it.write(headerBytes)
            }

            readRaf = RandomAccessFile(tempFile!!, "r")
            readPosition = dataSpec.position.coerceAtLeast(0)

            writePosition = HEADER_SIZE.toLong()
            running = true
            decoderFinished = false
            decoderError = null
            this.dataSpec = dataSpec

            startDecoderThread(file, info, outputSampleRate, decimationFactor.toInt(), tempFile!!)

            val length = if (dataSpec.length != C.LENGTH_UNSET.toLong() && dataSpec.length <= totalBytes - readPosition) {
                dataSpec.length
            } else {
                totalBytes - readPosition
            }
            transferListener?.onTransferStart(this, dataSpec, true)
            return length
        }

        override fun read(buffer: ByteArray, offset: Int, readLength: Int): Int {
            val remaining = totalBytes - readPosition
            if (remaining <= 0) return -1
            val bytesToRead = minOf(readLength.toLong(), remaining).toInt()

            if (readPosition < HEADER_SIZE) {
                val header = headerBytes!!
                val headerOffset = readPosition.toInt()
                val headerAvailable = HEADER_SIZE - headerOffset
                val headerToCopy = minOf(bytesToRead, headerAvailable)
                System.arraycopy(header, headerOffset, buffer, offset, headerToCopy)
                readPosition += headerToCopy
                transferListener?.onBytesTransferred(this, dataSpec!!, true, headerToCopy)
                if (headerToCopy >= bytesToRead) return headerToCopy
                val pcmRead = readPcmData(buffer, offset + headerToCopy, bytesToRead - headerToCopy)
                if (pcmRead > 0) {
                    transferListener?.onBytesTransferred(this, dataSpec!!, true, pcmRead)
                }
                return if (pcmRead < 0) headerToCopy else headerToCopy + pcmRead
            }
            val pcmRead = readPcmData(buffer, offset, bytesToRead)
            if (pcmRead > 0) {
                transferListener?.onBytesTransferred(this, dataSpec!!, true, pcmRead)
            }
            return pcmRead
        }

        private fun readPcmData(buffer: ByteArray, offset: Int, readLength: Int): Int {
            if (readLength <= 0) return 0
            var totalRead = 0
            val timeoutMs = 30000L
            val start = SystemClock.elapsedRealtime()

            while (totalRead < readLength) {
                synchronized(lock) {
                    val canRead = minOf(
                        (readLength - totalRead).toLong(),
                        (writePosition - readPosition)
                    ).toInt()
                    if (canRead > 0) {
                        readRaf!!.seek(readPosition)
                        val actual = readRaf!!.read(buffer, offset + totalRead, canRead)
                        if (actual > 0) {
                            readPosition += actual
                            totalRead += actual
                            if (totalRead >= readLength) {
                                lock.notifyAll()
                                return totalRead
                            }
                        }
                    }
                    if (decoderFinished || decoderError != null) {
                        lock.notifyAll()
                        return if (totalRead > 0) totalRead else -1
                    }
                    val elapsed = SystemClock.elapsedRealtime() - start
                    val wait = minOf(100L, timeoutMs - elapsed)
                    if (wait <= 0) {
                        return if (totalRead > 0) totalRead else 0
                    }
                    lock.wait(wait)
                }
            }
            return totalRead
        }

        override fun close() {
            running = false
            decoderThread?.interrupt()
            decoderThread?.join(2000)
            decoderThread = null
            runCatching { readRaf?.close() }
            readRaf = null
            tempFile?.delete()
            tempFile = null
            synchronized(lock) { lock.notifyAll() }
        }

        override fun getUri(): Uri? = uri

        private fun startDecoderThread(
            file: File,
            info: DffInfo,
            outputRate: Int,
            decimation: Int,
            outFile: File
        ) {
            decoderThread = thread(name = "DffStreamDecoder", priority = Thread.MAX_PRIORITY) {
                try {
                    decodeToFile(file, info, outputRate, decimation, outFile)
                } catch (e: Throwable) {
                    decoderError = e
                    Timber.tag(TAG).e(e, "DFF streaming decode error: ${file.name}")
                } finally {
                    decoderFinished = true
                    synchronized(lock) { lock.notifyAll() }
                }
            }
        }

        @Suppress("SameParameterValue")
        private fun decodeToFile(
            file: File,
            info: DffInfo,
            outputRate: Int,
            decimation: Int,
            outFile: File
        ) {
            val filterTaps = 64
            val filter = designLowpassFilterFloat(decimation, filterTaps)
            val filterMid = filterTaps / 2

            RandomAccessFile(file, "r").use { srcRaf ->
                srcRaf.seek(info.dataStartPosition)
                val dsfReader = DsfChunkReader(srcRaf, info.channels, info.channelBlockBytes, info.dataSize)

                // 预读一段做格式自动检测
                val detectPcmFrames = 128
                val detectDsdFrames = (detectPcmFrames.toLong() * decimation).toInt()
                val detectDsdBytes = (detectDsdFrames.toLong() * info.channels / 8)
                    .coerceAtMost(2L * 1024 * 1024).toInt()
                val detectBuffer = ByteArray(detectDsdBytes)
                val actualFirstRead = dsfReader.read(detectDsdFrames, detectBuffer)
                if (actualFirstRead <= 0) {
                    throw IOException("Failed to read DSD data for detection: ${file.name}")
                }
                val bestConfig = findBestConfig(
                    detectBuffer, actualFirstRead, info.channels,
                    decimation, filterTaps, filter, filterMid,
                    preferLsbFirst = info.channelBlockBytes > 0
                )
                decodeConfig = bestConfig
                Timber.tag(TAG).i(
                    "DFF streaming: ${file.name}, ${info.channels}ch, " +
                        "${info.dsdSampleRate}Hz DSD → ${outputRate}Hz PCM, " +
                        "decimation=$decimation, config=$bestConfig"
                )

                srcRaf.seek(info.dataStartPosition)
                val productionDsfReader = DsfChunkReader(srcRaf, info.channels, info.channelBlockBytes, info.dataSize)
                // ⚡ LUT 融合卷积（与整首解码路径同一实现）
                val dsdConvolver = DsdByteLutConvolver(info.channels, bestConfig, filter, filterMid)

                val chunkFrames = 4096
                val pcmChunkBytes = chunkFrames * info.channels * BYTES_PER_SAMPLE
                val pcmBuffer = ByteArray(pcmChunkBytes)
                val ringExtraDsd = filterMid + bestConfig.decimationFactor
                val dsdChunkFrames = (chunkFrames.toLong() * bestConfig.decimationFactor + ringExtraDsd * 2).toInt()
                val dsdChunkBytes = (dsdChunkFrames.toLong() * info.channels / 8)
                    .coerceAtMost(4L * 1024 * 1024).toInt()
                val dsdBuffer = ByteArray(dsdChunkBytes)

                var pcmFramesWritten = 0L
                var totalBytesWritten = 0L

                RandomAccessFile(outFile, "rw").use { outRaf ->
                    while (pcmFramesWritten < totalPcmFrames) {
                        if (!running) break

                        val pcmFramesInChunk = minOf(
                            chunkFrames.toLong(),
                            totalPcmFrames - pcmFramesWritten
                        )
                        val dsdFramesNeeded =
                            (pcmFramesInChunk * bestConfig.decimationFactor + ringExtraDsd * 2).toInt()
                        val dsdBytesNeeded =
                            (dsdFramesNeeded.toLong() * info.channels / 8)
                                .coerceAtMost(dsdChunkBytes.toLong()).toInt()

                        var dsdBytesRead = 0
                        while (dsdBytesRead < dsdBytesNeeded) {
                            val toRead = minOf(
                                dsdBytesNeeded - dsdBytesRead,
                                dsdChunkBytes - dsdBytesRead
                            )
                            val actualRead = productionDsfReader.read(dsdFramesNeeded, dsdBuffer, dsdBytesRead)
                            if (actualRead <= 0) break
                            dsdBytesRead += actualRead
                        }
                        if (dsdBytesRead == 0) break

                        // ⚡ LUT 融合卷积（位展开 + 滤波一次完成）
                        dsdConvolver.convolve(
                            dsdBuffer, dsdBytesRead, pcmFramesInChunk.toInt(), pcmBuffer, 0
                        )

                        val writeBytes =
                            (pcmFramesInChunk * info.channels * BYTES_PER_SAMPLE).toInt()
                        synchronized(lock) {
                            outRaf.seek(HEADER_SIZE + totalBytesWritten)
                            outRaf.write(pcmBuffer, 0, writeBytes.coerceAtMost(pcmChunkBytes))
                            totalBytesWritten += writeBytes
                            writePosition = HEADER_SIZE + totalBytesWritten
                            lock.notifyAll()
                        }
                        pcmFramesWritten += pcmFramesInChunk
                    }

                    // 修正 WAV 文件头
                    val actualDataBytes = totalBytesWritten.toInt()
                    val fixedHeader = buildWavHeader(
                        outputRate, info.channels, BYTES_PER_SAMPLE, actualDataBytes.toLong()
                    )
                    synchronized(lock) {
                        outRaf.seek(0)
                        outRaf.write(fixedHeader)
                        writePosition = HEADER_SIZE + totalBytesWritten
                        lock.notifyAll()
                    }
                    Timber.tag(TAG).i(
                        "DFF streaming finished: ${file.name}, " +
                            "pcmFrames=$pcmFramesWritten, bytes=$actualDataBytes"
                    )
                }
            }
        }

        companion object {
            private const val HEADER_SIZE = 44
            private const val BYTES_PER_SAMPLE = 2
        }
    }
}