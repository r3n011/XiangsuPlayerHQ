package com.theveloper.pixelplay.data.service.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.theveloper.pixelplay.data.service.player.visualizer.PcmTap
import java.nio.ByteBuffer

/**
 * Feeds a copy of the PCM going to the real output sink into the visualizer's per-player tap.
 * The wrapped sink still receives exactly the same buffers.
 */
@OptIn(UnstableApi::class)
internal class VisualizerAudioSink(
    delegate: AudioSink,
    private val tap: PcmTap,
) : ForwardingAudioSink(delegate) {

    private var encoding = C.ENCODING_INVALID
    private var pendingInput: ByteBuffer? = null

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        val isRaw = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW && inputFormat.channelCount > 0
        encoding = if (isRaw) inputFormat.pcmEncoding ?: C.ENCODING_INVALID else C.ENCODING_INVALID
        tap.configure(
            inputFormat.sampleRate.coerceAtLeast(0),
            inputFormat.channelCount.coerceAtLeast(1),
            encoding,
        )
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (buffer !== pendingInput && buffer.hasRemaining()) {
            tap.write(buffer.duplicate(), presentationTimeUs)
        }
        pendingInput = buffer
        val accepted = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (accepted) pendingInput = null
        return accepted
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val positionUs = super.getCurrentPositionUs(sourceEnded)
        tap.onPosition(positionUs)
        return positionUs
    }

    override fun flush() {
        super.flush()
        pendingInput = null
        tap.flush()
    }

    override fun reset() {
        super.reset()
        pendingInput = null
        tap.flush()
    }

    override fun release() {
        super.release()
        tap.release()
    }
}
