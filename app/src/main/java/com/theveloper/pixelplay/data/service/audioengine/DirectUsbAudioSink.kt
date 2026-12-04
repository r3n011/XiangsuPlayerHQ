package com.theveloper.pixelplay.data.service.audioengine

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.theveloper.pixelplay.data.service.usb.UsbAudioOutput
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * USB DAC 独占输出 Sink。
 *
 * 包装 Media3 的默认 [AudioSink]：
 *  - 独占激活时，PCM 直接写入 USB DAC（native 环形缓冲 + 等时 OUT），
 *    **不再**同时写系统 AudioTrack（旧实现的「镜像双写」已移除）；
 *  - 未激活时完全委托给系统 sink，行为与改动前一致。
 *
 * 容器位深由 DAC 的 alternate setting 决定：输入 16-bit 会左移补零到
 * 24/32-bit 容器，不增加精度但保证帧长匹配（否则数据会被总线丢弃）。
 */
@UnstableApi
class DirectUsbAudioSink(
    delegate: AudioSink,
    private val preferredOutputBytes: () -> Int = { 3 },
) : ForwardingAudioSink(delegate) {

    private companion object {
        const val TAG = "DirectUsbAudioSink"
    }

    @Volatile
    private var configured = false

    @Volatile
    private var currentEncoding: Int = C.ENCODING_PCM_16BIT

    @Volatile
    private var currentChannels: Int = 2

    @Volatile
    private var currentSampleRate: Int = 48_000

    @Volatile
    private var currentContainerBytes: Int = 2

    @Volatile
    private var directActive = false

    /** 播放位置锚点：把 Media3 的 presentationTime 与 native 已播/已排队帧对齐。 */
    private var anchorPresentationTimeUs: Long = C.TIME_UNSET
    private var anchorFrameIndex: Long = 0L
    private var lastReportedPositionUs: Long = C.TIME_UNSET
    private var needsClockReanchor: Boolean = true

    private var volume: Float = 1.0f
    private var handledEndOfStream = false

    override fun supportsFormat(format: Format): Boolean {
        if (!UsbAudioOutput.isActive()) return super.supportsFormat(format)
        return isSupportedPcm(format) || super.supportsFormat(format)
    }

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport {
        // 独占路径由我们自己写 USB，禁止 offload。
        if (UsbAudioOutput.isActive() && isSupportedPcm(format)) {
            return AudioOffloadSupport.DEFAULT_UNSUPPORTED
        }
        return super.getFormatOffloadSupport(format)
    }

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        currentEncoding = inputFormat.pcmEncoding ?: C.ENCODING_PCM_16BIT
        currentChannels = inputFormat.channelCount.coerceAtLeast(1)
        currentSampleRate = inputFormat.sampleRate.coerceAtLeast(44_100)

        // 独占路径不创建可用的系统 AudioTrack 输出（保持事件/状态机一致即可）。
        runCatching { super.configure(inputFormat, specifiedBufferSize, outputChannels) }
            .onFailure { Timber.tag(TAG).w(it, "base sink configure failed (ignored in USB mode)") }

        directActive = UsbAudioOutput.isActive() && isSupportedPcm(inputFormat)
        if (directActive) {
            // 用户选择的输出位深只是「偏好」，实际容器由 DAC 的 alt 决定；
            // native 会优先挑匹配子帧大小的 alt，失败则回落到设备默认值。
            val requestedBytes = preferredOutputBytes().coerceIn(2, 4)
            val ok = UsbAudioOutput.configure(currentSampleRate, currentChannels, requestedBytes)
            currentContainerBytes = UsbAudioOutput.getActiveSubframeSize().coerceIn(2, 4)
            if (!ok) {
                Timber.tag(TAG).w("USB configure failed, falling back to system output")
                directActive = false
            } else {
                UsbAudioOutput.flush()
                UsbAudioOutput.setPaused(true)
                handledEndOfStream = false
                resetPositionAnchor()
                Timber.tag(TAG).i(
                    "USB direct sink configured: %d Hz, %d ch, in=%d-bit, container=%d bytes",
                    currentSampleRate,
                    currentChannels,
                    bitsForEncoding(currentEncoding),
                    currentContainerBytes,
                )
            }
        }
        configured = true
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (!directActive || !UsbAudioOutput.isActive()) {
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        if (!buffer.hasRemaining()) return true

        // 背压：环形缓冲已积压约 140ms 时不再写入，让 ExoPlayer 稍后重试。
        val outBytesPerFrame = currentChannels * currentContainerBytes
        val maxBufferedBytes = (currentSampleRate.toLong() * outBytesPerFrame * 140L / 1000L)
            .coerceAtLeast(16_384L)
        val queuedBytes = UsbAudioOutput.getBufferedBytes()
        if (queuedBytes >= maxBufferedBytes) return false

        if (needsClockReanchor || anchorPresentationTimeUs == C.TIME_UNSET) {
            val queuedFrames = (queuedBytes / outBytesPerFrame.coerceAtLeast(1)).toLong()
            anchorPresentationTimeUs = presentationTimeUs
            anchorFrameIndex = UsbAudioOutput.getPlayedFrames() + queuedFrames
            needsClockReanchor = false
        }

        val src = buffer.duplicate().order(ByteOrder.nativeOrder())
        val packed = PcmPacker.pack(
            source = src,
            encoding = currentEncoding,
            channels = currentChannels,
            targetBytesPerSample = currentContainerBytes,
        )
        if (packed.isEmpty()) return true

        val written = UsbAudioOutput.writePcm(packed)
        if (!written) {
            // 环形缓冲满：不消费输入，让 ExoPlayer 稍后重试（背压）。
            return false
        }

        buffer.position(buffer.limit())
        needsClockReanchor = true
        return true
    }

    override fun play() {
        if (directActive) UsbAudioOutput.setPaused(false)
        super.play()
    }

    override fun pause() {
        if (directActive) UsbAudioOutput.setPaused(true)
        super.pause()
    }

    override fun flush() {
        if (directActive) {
            UsbAudioOutput.flush()
            handledEndOfStream = false
            resetPositionAnchor()
        }
        super.flush()
    }

    override fun reset() {
        if (directActive) {
            UsbAudioOutput.setPaused(true)
            UsbAudioOutput.flush()
        }
        directActive = false
        configured = false
        super.reset()
    }

    override fun handleDiscontinuity() {
        if (directActive) resetPositionAnchor()
        super.handleDiscontinuity()
    }

    override fun setVolume(volume: Float) {
        this.volume = volume
        // 独占路径：音量在 native 侧缩放（bit-perfect 时 0 dB 直通）。
        if (directActive) {
            UsbAudioOutput.setVolume(volume, bitPerfect = volume >= 0.999f)
        }
        super.setVolume(volume)
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        // 独占路径不支持变速（否则无法位精确）；交给基类只影响系统输出。
        super.setPlaybackParameters(playbackParameters)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        if (!directActive) return super.getCurrentPositionUs(sourceEnded)
        if (anchorPresentationTimeUs == C.TIME_UNSET) return C.TIME_UNSET

        val playedFrames = UsbAudioOutput.getPlayedFrames()
        val deltaFrames = (playedFrames - anchorFrameIndex).coerceAtLeast(0L)
        val deltaUs = deltaFrames * 1_000_000L / currentSampleRate.coerceAtLeast(1)
        val rawPositionUs = (anchorPresentationTimeUs + deltaUs).coerceAtLeast(0L)

        val monotonic = if (lastReportedPositionUs != C.TIME_UNSET) {
            maxOf(lastReportedPositionUs, rawPositionUs)
        } else {
            rawPositionUs
        }
        lastReportedPositionUs = monotonic
        return monotonic
    }

    override fun hasPendingData(): Boolean {
        if (!directActive) return super.hasPendingData()
        return UsbAudioOutput.getBufferedBytes() > 0
    }

    /**
     * 曲尾必须等 native 环形缓冲真正被 DAC 取空，否则 ExoPlayer 会提前判定
     * 播放结束并切歌，听起来就是「最后几百毫秒被吃掉」。
     */
    override fun playToEndOfStream() {
        if (!directActive) {
            super.playToEndOfStream()
            return
        }
        val deadline = android.os.SystemClock.elapsedRealtime() + 2_000L
        while (UsbAudioOutput.getBufferedBytes() > 0 &&
            android.os.SystemClock.elapsedRealtime() < deadline
        ) {
            try {
                Thread.sleep(5L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
        handledEndOfStream = true
        super.playToEndOfStream()
    }

    override fun isEnded(): Boolean {
        if (!directActive) return super.isEnded()
        return handledEndOfStream && UsbAudioOutput.getBufferedBytes() == 0
    }

    private fun resetPositionAnchor() {
        anchorPresentationTimeUs = C.TIME_UNSET
        anchorFrameIndex = UsbAudioOutput.getPlayedFrames()
        lastReportedPositionUs = C.TIME_UNSET
        needsClockReanchor = true
    }

    private fun isSupportedPcm(format: Format): Boolean {
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW) return false
        val encoding = format.pcmEncoding ?: return false
        return encoding == C.ENCODING_PCM_16BIT ||
            encoding == C.ENCODING_PCM_24BIT ||
            encoding == C.ENCODING_PCM_32BIT ||
            encoding == C.ENCODING_PCM_FLOAT
    }

    private fun bytesForEncoding(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT -> 4
        C.ENCODING_PCM_FLOAT -> 3
        else -> 2
    }

    private fun bitsForEncoding(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 16
        C.ENCODING_PCM_24BIT -> 24
        C.ENCODING_PCM_32BIT -> 32
        C.ENCODING_PCM_FLOAT -> 32
        else -> 16
    }
}

/**
 * 把 Media3 交给 Sink 的 PCM 打包成 DAC 需要的容器宽度。
 * 只做位扩展/截断与左对齐，不改变采样数与声道顺序。
 */
internal object PcmPacker {

    fun pack(
        source: ByteBuffer,
        encoding: Int,
        channels: Int,
        targetBytesPerSample: Int,
    ): ByteArray {
        val targetBytes = targetBytesPerSample.coerceIn(2, 4)
        val remaining = source.remaining()
        if (remaining <= 0 || channels <= 0) return ByteArray(0)

        return when (encoding) {
            C.ENCODING_PCM_FLOAT -> packFloat(source, channels, targetBytes)
            C.ENCODING_PCM_16BIT -> packInt(source, 2, channels, targetBytes)
            C.ENCODING_PCM_24BIT -> packInt(source, 3, channels, targetBytes)
            C.ENCODING_PCM_32BIT -> packInt(source, 4, channels, targetBytes)
            else -> ByteArray(0)
        }
    }

    private fun packFloat(source: ByteBuffer, channels: Int, targetBytes: Int): ByteArray {
        val samples = source.remaining() / 4
        val out = ByteArray(samples * targetBytes)
        val floats = source.order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (i in 0 until samples) {
            val value = floats.get(i).coerceIn(-1f, 1f)
            when (targetBytes) {
                2 -> {
                    val v = (value * 32767f).roundToInt().coerceIn(-32768, 32767)
                    out[i * 2] = (v and 0xFF).toByte()
                    out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
                }
                3 -> {
                    val v = (value * 8_388_607f).roundToInt().coerceIn(-8_388_608, 8_388_607)
                    out[i * 3] = (v and 0xFF).toByte()
                    out[i * 3 + 1] = ((v shr 8) and 0xFF).toByte()
                    out[i * 3 + 2] = ((v shr 16) and 0xFF).toByte()
                }
                else -> {
                    val v = (value * Int.MAX_VALUE.toFloat()).roundToInt()
                    out[i * 4] = (v and 0xFF).toByte()
                    out[i * 4 + 1] = ((v shr 8) and 0xFF).toByte()
                    out[i * 4 + 2] = ((v shr 16) and 0xFF).toByte()
                    out[i * 4 + 3] = ((v shr 24) and 0xFF).toByte()
                }
            }
        }
        return out
    }

    private fun packInt(
        source: ByteBuffer,
        srcBytes: Int,
        channels: Int,
        targetBytes: Int,
    ): ByteArray {
        val samples = source.remaining() / srcBytes
        val out = ByteArray(samples * targetBytes)
        val buffer = source.order(ByteOrder.nativeOrder())

        for (i in 0 until samples) {
            val offset = i * srcBytes
            val value: Int = when (srcBytes) {
                2 -> buffer.getShort(offset).toInt()
                3 -> {
                    val b0 = buffer.get(offset).toInt() and 0xFF
                    val b1 = buffer.get(offset + 1).toInt() and 0xFF
                    val b2 = buffer.get(offset + 2).toInt() and 0xFF
                    var v = b0 or (b1 shl 8) or (b2 shl 16)
                    if (v and 0x0080_0000 != 0) v = v or 0xFF00_0000.toInt()
                    v
                }
                else -> buffer.getInt(offset)
            }

            when (targetBytes) {
                2 -> {
                    val scaled = when (srcBytes) {
                        2 -> value
                        3 -> value shr 8
                        else -> value shr 16
                    }
                    out[i * 2] = (scaled and 0xFF).toByte()
                    out[i * 2 + 1] = ((scaled shr 8) and 0xFF).toByte()
                }
                3 -> {
                    val scaled = when (srcBytes) {
                        2 -> value shl 8
                        3 -> value
                        else -> value shr 8
                    }
                    out[i * 3] = (scaled and 0xFF).toByte()
                    out[i * 3 + 1] = ((scaled shr 8) and 0xFF).toByte()
                    out[i * 3 + 2] = ((scaled shr 16) and 0xFF).toByte()
                }
                else -> {
                    val scaled = when (srcBytes) {
                        2 -> value shl 16
                        3 -> value shl 8
                        else -> value
                    }
                    out[i * 4] = (scaled and 0xFF).toByte()
                    out[i * 4 + 1] = ((scaled shr 8) and 0xFF).toByte()
                    out[i * 4 + 2] = ((scaled shr 16) and 0xFF).toByte()
                    out[i * 4 + 3] = ((scaled shr 24) and 0xFF).toByte()
                }
            }
        }
        return out
    }
}
