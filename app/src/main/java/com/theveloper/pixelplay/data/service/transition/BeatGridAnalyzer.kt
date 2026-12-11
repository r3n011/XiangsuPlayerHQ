package com.theveloper.pixelplay.data.service.transition

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** 解码本地文件前 26s、构建 10ms 起音包络并检测 BPM 的离线分析器。 */
object BeatGridAnalyzer {
    const val TARGET_SAMPLE_RATE = 22_050
    const val ANALYSIS_SECONDS = 26.0
    const val ENVELOPE_HOP_MS = 10

    private const val INPUT_TIMEOUT_US = 10_000L
    private const val OUTPUT_TIMEOUT_US = 10_000L
    private const val MAX_SOURCE_SAMPLE_RATE = 192_000

    /** 解码可访问的本地文件 / content URI，输出 22.05kHz 单声道样本。 */
    suspend fun decodeAudio(
        context: Context,
        path: String?,
        uri: Uri?,
        maxSeconds: Double = ANALYSIS_SECONDS,
    ): FloatArray = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (path != null) {
                extractor.setDataSource(path)
            } else if (uri != null) {
                extractor.setDataSource(context, uri, null)
            } else {
                return@withContext FloatArray(0)
            }
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index)
                    .getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: return@withContext FloatArray(0)
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext FloatArray(0)
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            val sink = FloatSink()
            val maxSamples = (maxSeconds * MAX_SOURCE_SAMPLE_RATE).toInt()
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            var inputDone = false
            var outputDone = false

            while (!outputDone && sink.size < maxSamples) {
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(INPUT_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inputIndex)
                        if (buffer == null) {
                            decoder.queueInputBuffer(
                                inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            buffer.clear()
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(
                                    inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                when (val outputIndex = decoder.dequeueOutputBuffer(info, OUTPUT_TIMEOUT_US)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outputFormat = decoder.outputFormat
                        sampleRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        pcmEncoding = readPcmEncoding(outputFormat)
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outputIndex >= 0) {
                        if (info.size > 0) {
                            decoder.getOutputBuffer(outputIndex)?.let { buffer ->
                                buffer.order(ByteOrder.LITTLE_ENDIAN)
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                sink.appendPcm(buffer, channels, pcmEncoding, maxSamples)
                            }
                        }
                        decoder.releaseOutputBuffer(outputIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (sink.size == 0) return@withContext FloatArray(0)
            val sourceLimit = min((maxSeconds * sampleRate).toInt(), sink.size)
            resampleLinear(sink.toArray(sourceLimit), sampleRate, TARGET_SAMPLE_RATE)
        } catch (error: Throwable) {
            Timber.w(error, "Transition analysis decode failed for %s", path ?: uri)
            FloatArray(0)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** 低通 + 半波整流差分包络后做自相关，返回节拍网格。 */
    fun analyze(samples: FloatArray, sampleRate: Int = TARGET_SAMPLE_RATE): BeatGridResult {
        if (samples.isEmpty() || sampleRate <= 0) {
            return BeatGridResult(null, null, 0.0, 0.0)
        }
        val hop = max(sampleRate * ENVELOPE_HOP_MS / 1000, 1)
        val frameCount = samples.size / hop
        if (frameCount < 60) return BeatGridResult(null, null, 0.0, 0.0)

        val lowCoef = exp(-2.0 * Math.PI * 160.0 / sampleRate).toFloat()
        var lowState = 0f
        var previousRms = 0f
        val envelope = FloatArray(frameCount) { frame ->
            val start = frame * hop
            var sum = 0f
            for (i in 0 until hop) {
                val x = samples[start + i]
                lowState = lowState * lowCoef + x * (1f - lowCoef)
                sum += lowState * lowState
            }
            val rms = sqrt(sum / hop.toFloat())
            val rise = max(rms - previousRms, 0f)
            previousRms = rms
            rise
        }
        val framesPerSecond = sampleRate.toDouble() / hop
        return BeatGridMath.analyzeEnvelope(envelope, framesPerSecond)
    }

    private fun readPcmEncoding(format: MediaFormat): Int =
        if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }

    private fun resampleLinear(input: FloatArray, sourceRate: Int, targetRate: Int): FloatArray {
        if (input.isEmpty() || sourceRate <= 0 || targetRate <= 0) return FloatArray(0)
        if (sourceRate == targetRate) return input
        val outputSize = (input.size.toDouble() * targetRate / sourceRate).toInt().coerceAtLeast(1)
        val output = FloatArray(outputSize)
        val step = sourceRate.toDouble() / targetRate
        var position = 0.0
        for (index in 0 until outputSize) {
            val base = position.toInt().coerceIn(0, input.lastIndex)
            val next = (base + 1).coerceAtMost(input.lastIndex)
            val fraction = (position - base).toFloat()
            output[index] = input[base] * (1f - fraction) + input[next] * fraction
            position += step
        }
        return output
    }

    private class FloatSink {
        private var buffer = FloatArray(1 shl 16)
        var size = 0
            private set

        fun appendPcm(
            source: java.nio.ByteBuffer,
            channels: Int,
            encoding: Int,
            maxSamples: Int,
        ) {
            val bytesPerSample = when (encoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> 4
                AudioFormat.ENCODING_PCM_8BIT -> 1
                else -> 2
            }
            val frameSize = bytesPerSample * channels
            if (frameSize <= 0) return
            val base = source.position()
            val frames = min(source.remaining() / frameSize, maxSamples - size)
            for (frame in 0 until frames) {
                var sum = 0f
                for (channel in 0 until channels) {
                    val offset = base + frame * frameSize + channel * bytesPerSample
                    sum += when (encoding) {
                        AudioFormat.ENCODING_PCM_FLOAT -> source.getFloat(offset)
                        AudioFormat.ENCODING_PCM_8BIT -> (source.get(offset).toInt() and 0xFF) / 128f - 1f
                        else -> source.getShort(offset) / 32768f
                    }
                }
                add(sum / channels)
            }
        }

        private fun add(value: Float) {
            if (size == buffer.size) buffer = buffer.copyOf(buffer.size * 2)
            buffer[size++] = value
        }

        fun toArray(length: Int): FloatArray = buffer.copyOf(length.coerceAtMost(size))
    }
}
