package com.theveloper.pixelplay.data.dsd

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import java.io.IOException

/**
 * DSD over PCM（DoP）提取器。
 *
 * Media3 没有原生 DSD 解码；DoP 的方式是把 DSD 位流按 16 bit 一块装进
 * 24-bit PCM 样本：高 8 位是交替的 0x05 / 0xFA 标记，低 16 位是 DSD 数据。
 * DAC 识别标记后还原成 DSD。
 *
 * 输出格式：24-bit PCM，采样率 = DSD 位率 / 16
 *   DSD64 2.8224 MHz → 176.4 kHz
 *   DSD128 5.6448 MHz → 352.8 kHz
 *
 * 仅在 USB 直写独占时启用；未启用时仍走现有的 DSD→PCM 解码路径。
 */
@UnstableApi
object DsdDopExtractors {

    /** 把 DoP 提取器排在默认提取器之前；非 DSD 文件会被 sniff 拒绝并继续尝试默认链。 */
    fun factory(delegate: ExtractorsFactory): ExtractorsFactory = object : ExtractorsFactory {
        override fun createExtractors(): Array<Extractor> =
            arrayOf(DsfDopExtractor(), DffDopExtractor()) + delegate.createExtractors()

        override fun createExtractors(
            uri: android.net.Uri,
            responseHeaders: Map<String, List<String>>,
        ): Array<Extractor> =
            arrayOf(DsfDopExtractor(), DffDopExtractor()) + delegate.createExtractors(uri, responseHeaders)
    }
}

/** DSF（Sony 容器）：分块、LSB-first、按声道分块存储。 */
@UnstableApi
private class DsfDopExtractor : Extractor {

    private var trackOutput: TrackOutput? = null
    private var channelCount = 2
    private var dsdRate = 2_822_400
    private var blockSizePerChannel = 4096
    private var sampleCount = 0L
    private var dataStart = 0L
    private var dataEnd = 0L
    private var dopRate = 176_400L
    private var blockIndex = 0L
    private var pendingSeekPosition = -1L
    private var outputBytes = ByteArray(0)
    private var blockBuffer = ByteArray(0)

    override fun sniff(input: ExtractorInput): Boolean {
        val header = ByteArray(4)
        input.peekFully(header, 0, 4)
        if (String(header, Charsets.US_ASCII) != "DSD ") return false

        // DSD chunk：4 字节 ID + 8 字节 size + 8 字节 file size + 8 字节 metadata pointer
        input.skipFully(4)
        val dsChunk = ByteArray(24)
        input.readFully(dsChunk, 0, 24)

        // fmt chunk
        val id = ByteArray(4)
        input.readFully(id, 0, 4)
        if (String(id, Charsets.US_ASCII) != "fmt ") return false
        val sizeBytes = ByteArray(8)
        input.readFully(sizeBytes, 0, 8)
        val fmtSize = readLeLong(sizeBytes, 0).toInt().coerceAtMost(128)
        val fmt = ByteArray(fmtSize)
        input.readFully(fmt, 0, fmtSize)
        if (fmtSize < 40) return false

        channelCount = readLeInt(fmt, 12).coerceIn(1, 8)
        dsdRate = readLeInt(fmt, 16).coerceAtLeast(2_822_400)
        sampleCount = readLeLong(fmt, 24)
        blockSizePerChannel = readLeInt(fmt, 32).let { if (it in 8..(1 shl 20)) it else 4096 }
        dopRate = (dsdRate / 16L).coerceAtLeast(44_100L)

        // 找到 data chunk
        while (true) {
            val chunkId = ByteArray(4)
            input.readFully(chunkId, 0, 4)
            val chunkSize = ByteArray(8)
            input.readFully(chunkSize, 0, 8)
            val size = readLeLong(chunkSize, 0)
            val chunkName = String(chunkId, Charsets.US_ASCII)
            if (chunkName == "data") {
                dataStart = input.position
                dataEnd = if (size > 0) dataStart + size else Long.MAX_VALUE
                break
            }
            if (size <= 0) return false
            if (size > Int.MAX_VALUE) return false
            input.skipFully(size.toInt())
        }

        outputBytes = ByteArray((blockSizePerChannel / 2) * channelCount * 3)
        blockBuffer = ByteArray(blockSizePerChannel * channelCount)
        return true
    }

    override fun init(output: ExtractorOutput) {
        val track = output.track(0, C.TRACK_TYPE_AUDIO)
        trackOutput = track
        val durationUs = if (sampleCount > 0 && dsdRate > 0) {
            (sampleCount / 16L) * 1_000_000L / dopRate
        } else {
            C.TIME_UNSET
        }
        track.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(C.ENCODING_PCM_24BIT)
                .setChannelCount(channelCount)
                .setSampleRate(dopRate.toInt())
                .build()
        )
        output.seekMap(DopSeekMap(dataStart, blockSizePerChannel * channelCount, blockSizePerChannel / 2, dopRate, durationUs, sampleCount))
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val track = trackOutput ?: return Extractor.RESULT_END_OF_INPUT

        if (pendingSeekPosition >= 0) {
            val target = pendingSeekPosition
            pendingSeekPosition = -1
            if (target < dataStart) return Extractor.RESULT_END_OF_INPUT
            val blockBytes = (blockSizePerChannel * channelCount).toLong()
            val targetBlock = (target - dataStart) / blockBytes
            blockIndex = targetBlock
            val desiredPosition = dataStart + targetBlock * blockBytes
            if (desiredPosition < input.position) {
                seekPosition.position = desiredPosition
                return Extractor.RESULT_SEEK
            }
            input.skipFully((desiredPosition - input.position).toInt())
        }

        if (dataEnd != Long.MAX_VALUE && input.position + blockBuffer.size > dataEnd) {
            return Extractor.RESULT_END_OF_INPUT
        }

        try {
            input.readFully(blockBuffer, 0, blockBuffer.size)
        } catch (e: IOException) {
            return Extractor.RESULT_END_OF_INPUT
        }

        val samplesPerChannel = blockSizePerChannel / 2
        var out = 0
        var markerToggle = ((blockIndex * samplesPerChannel / 16) % 2L).toInt()
        for (i in 0 until samplesPerChannel) {
            val marker = if (markerToggle == 0) 0x05 else 0xFA
            for (ch in 0 until channelCount) {
                val offset = ch * blockSizePerChannel + i * 2
                val b0 = blockBuffer[offset].toInt() and 0xFF
                val b1 = blockBuffer[offset + 1].toInt() and 0xFF
                val dsd = (reverseBits(b0) shl 8) or reverseBits(b1)
                val sample = (marker shl 16) or dsd
                out = writeLe24(outputBytes, out, sample)
            }
            if (i % 16 == 15) markerToggle = 1 - markerToggle
        }

        track.sampleData(ParsableByteArray(outputBytes, out), out)
        val timeUs = blockIndex * samplesPerChannel * 1_000_000L / dopRate
        track.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, out, 0, null)

        blockIndex++
        seekPosition.position = input.position
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        pendingSeekPosition = position
    }

    override fun release() {
        // no-op
    }
}

/** DFF（DSDIFF）：字节按声道交错、MSB-first。 */
@UnstableApi
private class DffDopExtractor : Extractor {

    private var trackOutput: TrackOutput? = null
    private var channelCount = 2
    private var dsdRate = 2_822_400
    private var dataStart = 0L
    private var dataEnd = 0L
    private var dopRate = 176_400L
    private var pendingSeekPosition = -1L
    private var outputBytes = ByteArray(0)
    private var sampleBuffer = ByteArray(0)

    override fun sniff(input: ExtractorInput): Boolean {
        val magic = ByteArray(4)
        input.peekFully(magic, 0, 4)
        if (String(magic, Charsets.US_ASCII) != "FRM8") return false

        input.skipFully(4)
        val sizeBytes = ByteArray(8)
        input.readFully(sizeBytes, 0, 8)
        val formType = ByteArray(4)
        input.readFully(formType, 0, 4)
        if (String(formType, Charsets.US_ASCII) != "DSD ") return false

        // 遍历顶层 chunk，PROP 里取采样率/声道，DSD 是音频数据
        while (true) {
            val id = ByteArray(4)
            try {
                input.readFully(id, 0, 4)
            } catch (_: IOException) {
                return false
            }
            val idName = String(id, Charsets.US_ASCII)
            val sizeRaw = ByteArray(8)
            input.readFully(sizeRaw, 0, 8)
            val size = readBeLong(sizeRaw, 0)
            if (size < 0) return false

            if (idName == "PROP") {
                val prop = ByteArray(size.toInt().coerceAtMost(1 shl 20))
                input.readFully(prop, 0, prop.size)
                parseProp(prop)
            } else if (idName == "DSD ") {
                dataStart = input.position
                dataEnd = if (input.length > 0) minOf(input.length, dataStart + size) else Long.MAX_VALUE
                break
            } else {
                input.skipFully(size.toInt())
                if ((size and 1L) == 1L) input.skipFully(1)
            }
        }

        sampleBuffer = ByteArray(channelCount * 2)
        outputBytes = ByteArray(channelCount * 3)
        return true
    }

    private fun parseProp(prop: ByteArray) {
        if (prop.size < 4) return
        var pos = 4 // 跳过 "SND "
        while (pos + 12 <= prop.size) {
            val id = String(prop, pos, 4, Charsets.US_ASCII)
            val size = readBeLong(prop, pos + 4)
            if (size < 0 || pos + 12 + size > prop.size) break
            val body = pos + 12
            when (id) {
                "FS  " -> if (size >= 4) {
                    dsdRate = readBeInt(prop, body).coerceAtLeast(2_822_400)
                    dopRate = (dsdRate / 16L).coerceAtLeast(44_100L)
                }
                "CHNL" -> if (size >= 2) {
                    channelCount = readBeShort(prop, body).coerceIn(1, 8)
                }
            }
            pos = body + size.toInt()
            if ((size and 1L) == 1L) pos++
        }
    }

    override fun init(output: ExtractorOutput) {
        val track = output.track(0, C.TRACK_TYPE_AUDIO)
        trackOutput = track
        track.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(C.ENCODING_PCM_24BIT)
                .setChannelCount(channelCount)
                .setSampleRate(dopRate.toInt())
                .build()
        )
        val durationUs = if (dataEnd != Long.MAX_VALUE && dopRate > 0) {
            val bytes = dataEnd - dataStart
            val samples = bytes / (channelCount * 2)
            samples * 1_000_000L / dopRate
        } else C.TIME_UNSET
        output.seekMap(DopSeekMap(dataStart, channelCount * 2, 1, dopRate, durationUs, 0))
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val track = trackOutput ?: return Extractor.RESULT_END_OF_INPUT

        if (pendingSeekPosition >= 0) {
            val target = pendingSeekPosition
            pendingSeekPosition = -1
            val frameBytes = (channelCount * 2).toLong()
            val targetFrame = (target - dataStart) / frameBytes
            val desired = dataStart + targetFrame * frameBytes
            if (desired < input.position) {
                seekPosition.position = desired
                return Extractor.RESULT_SEEK
            }
            input.skipFully((desired - input.position).toInt())
        }

        if (dataEnd != Long.MAX_VALUE && input.position + sampleBuffer.size > dataEnd) {
            return Extractor.RESULT_END_OF_INPUT
        }

        try {
            input.readFully(sampleBuffer, 0, sampleBuffer.size)
        } catch (_: IOException) {
            return Extractor.RESULT_END_OF_INPUT
        }

        val position = input.position
        val sampleIndex = ((position - dataStart) / (channelCount * 2))
        val marker = if ((sampleIndex / 16) % 2 == 0L) 0x05 else 0xFA
        var out = 0
        for (ch in 0 until channelCount) {
            // DSDIFF：字节按声道交错（ch0 b0, ch1 b0, ch0 b1, ch1 b1 …）
            val hi = sampleBuffer[ch].toInt() and 0xFF
            val lo = sampleBuffer[ch + channelCount].toInt() and 0xFF
            val dsd = (hi shl 8) or lo
            out = writeLe24(outputBytes, out, (marker shl 16) or dsd)
        }

        track.sampleData(ParsableByteArray(outputBytes, out), out)
        val timeUs = sampleIndex * 1_000_000L / dopRate
        track.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, out, 0, null)

        seekPosition.position = input.position
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        pendingSeekPosition = position
    }

    override fun release() = Unit
}

@UnstableApi
private class DopSeekMap(
    private val dataStart: Long,
    private val bytesPerBlock: Int,
    private val samplesPerBlock: Int,
    private val dopRate: Long,
    private val durationUs: Long,
    sampleCount: Long,
) : SeekMap {

    override fun isSeekable(): Boolean = true

    override fun getDurationUs(): Long = durationUs

    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        val clamped = if (durationUs > 0) timeUs.coerceIn(0, durationUs) else timeUs.coerceAtLeast(0)
        val sampleIndex = clamped * dopRate / 1_000_000L
        val blockIndex = if (samplesPerBlock > 0) sampleIndex / samplesPerBlock else 0L
        val position = dataStart + blockIndex * bytesPerBlock
        val time = if (samplesPerBlock > 0) {
            blockIndex * samplesPerBlock * 1_000_000L / dopRate
        } else clamped
        return SeekMap.SeekPoints(SeekPoint(position, time))
    }
}

private fun reverseBits(value: Int): Int {
    var x = value and 0xFF
    x = ((x and 0xF0) ushr 4) or ((x and 0x0F) shl 4)
    x = ((x and 0xCC) ushr 2) or ((x and 0x33) shl 2)
    x = ((x and 0xAA) ushr 1) or ((x and 0x55) shl 1)
    return x
}

private fun writeLe24(buffer: ByteArray, offset: Int, sample: Int): Int {
    buffer[offset] = (sample and 0xFF).toByte()
    buffer[offset + 1] = ((sample ushr 8) and 0xFF).toByte()
    buffer[offset + 2] = ((sample ushr 16) and 0xFF).toByte()
    return offset + 3
}

private fun readLeInt(buffer: ByteArray, offset: Int): Int =
    (buffer[offset].toInt() and 0xFF) or
        ((buffer[offset + 1].toInt() and 0xFF) shl 8) or
        ((buffer[offset + 2].toInt() and 0xFF) shl 16) or
        ((buffer[offset + 3].toInt() and 0xFF) shl 24)

private fun readLeLong(buffer: ByteArray, offset: Int): Long =
    (readLeInt(buffer, offset).toLong() and 0xFFFF_FFFFL) or
        (readLeInt(buffer, offset + 4).toLong() shl 32)

private fun readBeInt(buffer: ByteArray, offset: Int): Int =
    ((buffer[offset].toInt() and 0xFF) shl 24) or
        ((buffer[offset + 1].toInt() and 0xFF) shl 16) or
        ((buffer[offset + 2].toInt() and 0xFF) shl 8) or
        (buffer[offset + 3].toInt() and 0xFF)

private fun readBeLong(buffer: ByteArray, offset: Int): Long =
    ((readBeInt(buffer, offset).toLong() and 0xFFFF_FFFFL) shl 32) or
        (readBeInt(buffer, offset + 4).toLong() and 0xFFFF_FFFFL)

private fun readBeShort(buffer: ByteArray, offset: Int): Int =
    ((buffer[offset].toInt() and 0xFF) shl 8) or (buffer[offset + 1].toInt() and 0xFF)
