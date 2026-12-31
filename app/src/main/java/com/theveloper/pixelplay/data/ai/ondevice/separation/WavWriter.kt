package com.theveloper.pixelplay.data.ai.ondevice.separation

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 流式 16-bit PCM WAV 写入。
 *
 * 分离一首歌的产物（人声 / 伴奏）采样数在开始前就知道，所以先写好文件头，再按块追加样本；
 * 写出时用交错（L R L R）小端序。可以只写某一段（[skipSamples] / 只取 [frameCount] 个样本），
 * 用于丢弃 STFT 逆变换时开头补零对应的样本。
 */
class WavWriter(
    private val file: File,
    private val sampleRate: Int,
    private val channels: Int,
    private val totalFrames: Int,
) {
    private val output: OutputStream
    private var writtenFrames = 0

    init {
        file.parentFile?.mkdirs()
        output = BufferedOutputStream(FileOutputStream(file), 128 * 1024)
        output.write(header(sampleRate, channels, totalFrames))
    }

    /** 追加交错排列的样本（[samples] 为 L R L R …）。超出 totalFrames 的部分自动丢弃 */
    fun appendInterleaved(samples: FloatArray, frames: Int) {
        val remaining = totalFrames - writtenFrames
        if (remaining <= 0) return
        val count = minOf(frames, remaining)
        val bytes = ByteArray(count * channels * 2)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var index = 0
        for (f in 0 until count) {
            for (c in 0 until channels) {
                val v = (samples[index++].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                buffer.putShort(v)
            }
        }
        output.write(bytes)
        writtenFrames += count
    }

    fun close() {
        runCatching { output.flush() }
        runCatching { output.close() }
    }

    companion object {
        fun header(sampleRate: Int, channels: Int, frames: Int): ByteArray {
            val dataBytes = frames.toLong() * channels * 2
            val buffer = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
            buffer.putInt((36 + dataBytes).toInt())
            buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
            buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
            buffer.putInt(16)                                  // PCM fmt chunk size
            buffer.putShort(1)                                 // PCM format
            buffer.putShort(channels.toShort())
            buffer.putInt(sampleRate)
            buffer.putInt(sampleRate * channels * 2)           // byte rate
            buffer.putShort((channels * 2).toShort())          // block align
            buffer.putShort(16)                                // bits per sample
            buffer.put("data".toByteArray(Charsets.US_ASCII))
            buffer.putInt(dataBytes.toInt())
            return buffer.array()
        }
    }
}
