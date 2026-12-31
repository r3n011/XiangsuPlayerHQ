package com.theveloper.pixelplay.data.ai.ondevice.separation

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 解码出来的 PCM：双声道 float（单声道已复制到左右两路），保持原始采样率 */
data class DecodedPcm(
    val left: FloatArray,
    val right: FloatArray,
    val sampleRate: Int,
)

/**
 * 把本地音频文件解码成 PCM。
 *
 * 走「MediaExtractor 拆流 → MediaCodec 平台解码器」的循环（与 MediaFileHttpServerService 的转码同一套路），
 * 只输出 float PCM，不做任何重采样。平台解不了的格式（如 DSD）在这里直接失败，由上层提示。
 */
object PcmExtractor {

    fun decode(context: Context, path: String, uriString: String?): DecodedPcm {
        val extractor = MediaExtractor()
        try {
            val opened = runCatching {
                if (uriString?.startsWith("content://") == true) {
                    extractor.setDataSource(context, Uri.parse(uriString), null)
                } else {
                    extractor.setDataSource(path)
                }
            }.isSuccess
            if (!opened) {
                extractor.setDataSource(path)
            }

            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) {
                throw IllegalStateException("no audio track")
            }
            extractor.selectTrack(trackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(format, null, null, 0)
                codec.start()

                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                val leftChunks = ArrayList<FloatArray>()
                val rightChunks = ArrayList<FloatArray>()
                var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

                while (!outputDone) {
                    if (!inputDone) {
                        val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (inIndex >= 0) {
                            val inputBuffer = codec.getInputBuffer(inIndex)!!
                            val size = extractor.readSampleData(inputBuffer, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                    when {
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFormat = codec.outputFormat
                            sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                // ENCODING_PCM_FLOAT = 4（部分解码器只吐 float）
                                pcmEncoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                        outIndex >= 0 -> {
                            if (info.size > 0) {
                                val outBuffer = codec.getOutputBuffer(outIndex)!!
                                outBuffer.position(info.offset)
                                outBuffer.limit(info.offset + info.size)
                                val (l, r) = splitChannels(outBuffer, info.size, channels, pcmEncoding)
                                if (l.isNotEmpty()) {
                                    leftChunks += l
                                    rightChunks += r
                                }
                            }
                            codec.releaseOutputBuffer(outIndex, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                        }
                    }
                }

                return DecodedPcm(
                    left = concat(leftChunks),
                    right = concat(rightChunks),
                    sampleRate = sampleRate,
                )
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
        } finally {
            runCatching { extractor.release() }
        }
    }

    private const val TIMEOUT_US = 10_000L

    /** 把一块解码输出拆成左右两路 float（单声道 → 左右相同；多于双声道只取前两路） */
    private fun splitChannels(buffer: ByteBuffer, byteCount: Int, channels: Int, encoding: Int): Pair<FloatArray, FloatArray> {
        buffer.order(ByteOrder.nativeOrder())
        val bytesPerSample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
        val totalSamples = byteCount / bytesPerSample
        val frames = totalSamples / channels
        val left = FloatArray(frames)
        val right = FloatArray(frames)
        for (f in 0 until frames) {
            val base = f * channels
            val l = readSample(buffer, base, encoding)
            val r = if (channels > 1) readSample(buffer, base + 1, encoding) else l
            left[f] = l
            right[f] = r
        }
        return left to right
    }

    private fun readSample(buffer: ByteBuffer, index: Int, encoding: Int): Float = when (encoding) {
        AudioFormat.ENCODING_PCM_FLOAT -> buffer.getFloat(index * 4)
        else -> buffer.getShort(index * 2) / 32768f
    }

    private fun concat(chunks: List<FloatArray>): FloatArray {
        if (chunks.isEmpty()) return FloatArray(0)
        if (chunks.size == 1) return chunks[0]
        val total = chunks.sumOf { it.size }
        val out = FloatArray(total)
        var pos = 0
        for (c in chunks) {
            c.copyInto(out, pos)
            pos += c.size
        }
        return out
    }
}
