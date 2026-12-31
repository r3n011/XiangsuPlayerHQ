package com.theveloper.pixelplay.data.ai.ondevice.separation

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * 把一次分离任务的两路 WAV（人声 / 伴奏）实时混合成一条标准 16-bit PCM WAV 流，交给 Media3 播放。
 *
 * URI：`stimmix://{jobId}`。每次 [read] 都重新读取 [StemMixRegistry.volumesFor]，所以混音面板的
 * 人声 / 伴奏音量滑杆会立刻作用到正在播放的声音上。
 *
 * 支持随机访问（ExoPlayer 拖动进度条 / WavExtractor 解析数据块长度）：WAV 头是固定 44 字节的
 * 标准 PCM 头，数据区按字节位置对齐读取（奇数字节偏移单独处理高 / 低字节）。
 */
@UnstableApi
class StemMixDataSource(
    private val jobId: String,
) : DataSource {

    private var vocals: RandomAccessFile? = null
    private var accompaniment: RandomAccessFile? = null
    private var uri: Uri? = null
    private var header: ByteArray = ByteArray(HEADER_SIZE.toInt())
    private var dataBytes: Long = 0L
    private var readPosition: Long = 0L
    private var countedAsOpen = false

    override fun addTransferListener(transferListener: TransferListener) = Unit

    override fun open(dataSpec: DataSpec): Long {
        close()
        uri = dataSpec.uri
        val files = StemMixRegistry.filesFor(jobId) ?: throw IOException("stem files missing for $jobId")
        val vLen = files.first.length()
        val aLen = files.second.length()
        var bytes = (minOf(vLen, aLen) - HEADER_SIZE).coerceAtLeast(0L)
        bytes -= bytes % FRAME_BYTES
        dataBytes = bytes
        header = WavWriter.header(SAMPLE_RATE, CHANNELS, (bytes / FRAME_BYTES).toInt())
        vocals = RandomAccessFile(files.first, "r")
        accompaniment = RandomAccessFile(files.second, "r")
        val total = HEADER_SIZE + dataBytes
        val start = dataSpec.position.coerceAtLeast(0L).coerceAtMost(total)
        readPosition = start
        val end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            (start + dataSpec.length).coerceAtMost(total)
        } else {
            total
        }
        StemMixRegistry.onStemMixSourceOpened()
        countedAsOpen = true
        val (volV, volA) = StemMixRegistry.volumesFor(jobId)
        com.theveloper.pixelplay.data.ai.ondevice.DiagLog.log(
            "StemMix",
            "open job=$jobId dataBytes=$dataBytes pos=$start volV=$volV volA=$volA"
        )
        return (end - start).coerceAtLeast(0L)
    }

    override fun read(buffer: ByteArray, offset: Int, readLength: Int): Int {
        if (readLength <= 0) return 0
        val total = HEADER_SIZE + dataBytes
        if (readPosition >= total) return C.RESULT_END_OF_INPUT
        val vRaf = vocals ?: return C.RESULT_END_OF_INPUT
        val aRaf = accompaniment ?: return C.RESULT_END_OF_INPUT
        var outPos = offset
        var remaining = minOf(readLength.toLong(), total - readPosition).toInt()
        var written = 0

        // 44 字节 WAV 头
        if (readPosition < HEADER_SIZE) {
            val n = minOf(remaining.toLong(), HEADER_SIZE - readPosition).toInt()
            System.arraycopy(header, readPosition.toInt(), buffer, outPos, n)
            outPos += n
            readPosition += n
            written += n
            remaining -= n
            if (remaining <= 0) return written
        }

        val (volV, volA) = StemMixRegistry.volumesFor(jobId)
        var dataPos = readPosition - HEADER_SIZE

        // 奇数字节偏移：先输出前一个采样（16-bit）的高字节，之后从偶数采样边界继续
        if (dataPos % 2L != 0L && remaining > 0) {
            val sample = mixedSampleAt(vRaf, aRaf, (dataPos - 1) / 2, volV, volA)
            buffer[outPos++] = (sample shr 8).toByte()
            dataPos += 1
            readPosition += 1
            written += 1
            remaining -= 1
        }

        val samples = remaining / 2
        if (samples > 0) {
            val byteCount = samples * 2
            val vBuf = ByteArray(byteCount)
            val aBuf = ByteArray(byteCount)
            val fileOffset = HEADER_SIZE + (dataPos / 2) * 2
            vRaf.seek(fileOffset)
            aRaf.seek(fileOffset)
            vRaf.readFully(vBuf)
            aRaf.readFully(aBuf)
            val outBuf = ByteArray(byteCount)
            val vBb = ByteBuffer.wrap(vBuf).order(ByteOrder.LITTLE_ENDIAN)
            val aBb = ByteBuffer.wrap(aBuf).order(ByteOrder.LITTLE_ENDIAN)
            val oBb = ByteBuffer.wrap(outBuf).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until samples) {
                val v = vBb.getShort(i * 2).toInt()
                val a = aBb.getShort(i * 2).toInt()
                val mixed = (v * volV + a * volA).roundToInt().coerceIn(MIN_SAMPLE, MAX_SAMPLE)
                oBb.putShort(i * 2, mixed.toShort())
            }
            System.arraycopy(outBuf, 0, buffer, outPos, byteCount)
            outPos += byteCount
            dataPos += byteCount
            readPosition += byteCount
            written += byteCount
            remaining -= byteCount
        }

        // 结尾剩 1 个字节（下一次 read 从这里继续）
        if (remaining == 1) {
            val sample = mixedSampleAt(vRaf, aRaf, dataPos / 2, volV, volA)
            buffer[outPos] = (sample and 0xFF).toByte()
            readPosition += 1
            written += 1
        }
        return written
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        runCatching { vocals?.close() }
        runCatching { accompaniment?.close() }
        vocals = null
        accompaniment = null
        if (countedAsOpen) {
            countedAsOpen = false
            StemMixRegistry.onStemMixSourceClosed()
        }
    }

    private fun mixedSampleAt(
        vRaf: RandomAccessFile,
        aRaf: RandomAccessFile,
        sampleIndex: Long,
        volV: Float,
        volA: Float,
    ): Int {
        val offset = HEADER_SIZE + sampleIndex * 2
        if (offset + 2 > HEADER_SIZE + dataBytes) return 0
        val vb = ByteArray(2)
        val ab = ByteArray(2)
        vRaf.seek(offset)
        vRaf.readFully(vb)
        aRaf.seek(offset)
        aRaf.readFully(ab)
        val v = ((vb[0].toInt() and 0xFF) or (vb[1].toInt() shl 8)).toShort().toInt()
        val a = ((ab[0].toInt() and 0xFF) or (ab[1].toInt() shl 8)).toShort().toInt()
        return (v * volV + a * volA).roundToInt().coerceIn(MIN_SAMPLE, MAX_SAMPLE)
    }

    /** DataSource.Factory：每个加载任务新建一个数据源，jobId 从 `stimmix://{jobId}` 解析 */
    class Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = StemMixDataSourceProxy()
    }

    /** 工厂需要按 URI 里的 jobId 创建：用代理数据源在 open 时解析 */
    private class StemMixDataSourceProxy : DataSource {
        private var delegate: StemMixDataSource? = null
        private var currentUri: Uri? = null

        override fun addTransferListener(transferListener: TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long {
            delegate?.close()
            val jobId = dataSpec.uri.host ?: dataSpec.uri.path?.trimStart('/')
                ?: throw IOException("missing jobId in ${dataSpec.uri}")
            val source = StemMixDataSource(jobId)
            delegate = source
            currentUri = dataSpec.uri
            return source.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

        override fun getUri(): Uri? = currentUri

        override fun close() {
            delegate?.close()
            delegate = null
        }
    }

    companion object {
        const val SAMPLE_RATE = 44100
        const val CHANNELS = 2
        private const val HEADER_SIZE = 44L
        private const val FRAME_BYTES = 4L // 2 channels * 16-bit
        private const val MIN_SAMPLE = -32768
        private const val MAX_SAMPLE = 32767
    }
}

/**
 * 把 `stimmix://` 交给 [StemMixDataSource]，其余 URI 交给原有数据源链（本地文件 / content / http / 自定义 scheme）。
 */
@UnstableApi
class StemMixRoutingDataSourceFactory(
    private val defaultFactory: DataSource.Factory,
    private val stemMixFactory: DataSource.Factory = StemMixDataSource.Factory(),
) : DataSource.Factory {
    override fun createDataSource(): DataSource =
        StemMixRoutingDataSource(defaultFactory.createDataSource(), stemMixFactory.createDataSource())
}

@UnstableApi
private class StemMixRoutingDataSource(
    private val defaultSource: DataSource,
    private val stemMixSource: DataSource,
) : DataSource {
    private var current: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        defaultSource.addTransferListener(transferListener)
        stemMixSource.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val useStemMix = dataSpec.uri.scheme == StemMixRegistry.SCHEME
        current?.close()
        val target = if (useStemMix) stemMixSource else defaultSource
        current = target
        return target.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        current?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = current?.uri

    override fun close() {
        current?.close()
        current = null
    }
}
