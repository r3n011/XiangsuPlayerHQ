package com.theveloper.pixelplay.data.service.audioengine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.theveloper.pixelplay.data.equalizer.AudioEffectsSettings
import com.theveloper.pixelplay.data.equalizer.EqualizerDsp
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Media3 AudioProcessor 桥接器
 *
 * 将自定义 AudioPipeline（Float32 DSP 处理链）集成到 Media3 的音频处理管线中。
 * 作为 DefaultAudioProcessorChain 的最后一个处理器，接收上游的 PCM 数据，
 * 转换为 Float32 后依次通过 ReplayGain → EQ → Crossfeed → Limiter 等 DSP，
 * 再转换回原始格式输出给 AudioSink。
 *
 * 设计原则：
 * - 不修改 Media3 播放架构
 * - 不修改播放器生命周期
 * - 仅在 PCM 输出阶段插入 DSP 处理
 */
@UnstableApi
class HiFiEngineAudioProcessor(
    private val advancedSettingsProvider: (() -> AudioEffectsSettings)? = null,
) : AudioProcessor {

    companion object {
        private const val TAG = "HiFiEngineProcessor"
        /** Normal audio chunks are far smaller; drop larger buffers after flush/reset. */
        private const val MAX_RETAINED_BUFFER_BYTES = 4 * 1024 * 1024
    }

    private var inputFormat: AudioFormat = AudioFormat.NOT_SET
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var pendingBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    // ⚡ 可复用工作缓冲（渲染线程串行调用，单线程安全）。
    //    消除 DSP 启用时每块 4-5 次临时分配（FloatArray/ByteArray/allocateDirect），
    //    避免持续 GC 压力导致音频渲染线程周期性停顿 → 解码器输入堆积（queueInputBuffer
    //    间隔拉大）与 AudioFlinger pipeline 帧堆积（"too many frames in pipeline"）。
    private var cachedFloatWork: FloatArray? = null
    private var cachedByteWork: ByteArray? = null
    private var cachedDirectOutput: ByteBuffer? = null

    // 自定义 DSP 处理器实例
    private val replayGainProcessor = ReplayGainProcessor()
    private val parametricEQ = ParametricEQ()
    private val crossfeedProcessor = CrossfeedProcessor()
    private val limiterProcessor = LimiterProcessor()
    private val advancedEqualizer = EqualizerDsp()
    private var cachedDoubleWork: DoubleArray? = null

    // DSP Pipeline（纯 Float32 处理链）
    private val pipeline = AudioPipeline()

    // 当前音频格式参数
    private var sampleRate = 44100
    private var channelCount = 2
    private var isFloat = false
    private var bytesPerSample = 2

    private var configured = false

    init {
        // 按照架构设计书的处理器顺序添加
        pipeline.addProcessor(replayGainProcessor)
        pipeline.addProcessor(parametricEQ)
        pipeline.addProcessor(limiterProcessor)
    }

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        inputFormat = inputAudioFormat
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        bytesPerSample = if (isFloat) Float.SIZE_BYTES else Short.SIZE_BYTES

        pipeline.configure(sampleRate, channelCount, if (isFloat) 32 else 16)
        advancedEqualizer.useNativeBackend = false
        advancedEqualizer.configure(sampleRate, channelCount)
        configured = true

        Timber.d(TAG, "Configured: %dHz, %dch, %s",
            sampleRate, channelCount, if (isFloat) "FLOAT" else "PCM16")

        // 输出格式与输入格式一致（DSP 就地处理，不改变格式）
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        if (!configured) return false
        // Keep the bridge active when advanced effects are available so enabling them during
        // playback takes effect immediately without rebuilding the audio sink.
        return advancedSettingsProvider != null || pipeline.hasActiveProcessor()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!configured || inputFormat == AudioFormat.NOT_SET) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val remaining = inputBuffer.remaining()
        if (remaining == 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val advancedSettings = advancedSettingsProvider?.invoke()
        if (advancedSettings != null) {
            advancedEqualizer.update(advancedSettings)
        }
        val legacyActive = pipeline.hasActiveProcessor()
        val advancedActive = advancedSettings != null && !advancedEqualizer.isBypassed
        // All DSPs neutral: pass through the decoder buffer untouched.
        if (!legacyActive && !advancedActive) {
            outputBuffer = inputBuffer.duplicate()
            inputBuffer.position(inputBuffer.limit())
            return
        }

        // 输入数据先进入待处理缓冲区；它始终以写模式维护，position = 尚未处理的字节数。
        ensurePendingCapacity(remaining)
        pendingBuffer.put(inputBuffer)
        inputBuffer.position(inputBuffer.limit())
        pendingBuffer.flip()

        // 处理完整帧；不足一帧的尾部留到下次
        val bytesPerFrame = channelCount * bytesPerSample
        val pendingBytes = pendingBuffer.remaining()
        val completeFrames = pendingBytes / bytesPerFrame
        if (completeFrames == 0) {
            pendingBuffer.compact()
            outputBuffer = AudioProcessor.EMPTY_BUFFER
            return
        }

        val processBytes = completeFrames * bytesPerFrame
        val processData = ensureByteWork(processBytes)
        pendingBuffer.get(processData, 0, processBytes)
        pendingBuffer.compact()

        // 转换为 Float32 并处理（复用工作缓冲，零临时分配）
        val sampleCount = completeFrames * channelCount
        val floatData = ensureFloatWork(sampleCount)
        toFloatArray(processData, floatData, sampleCount)

        // Legacy HiFi processors (replay gain etc.)
        if (legacyActive) {
            pipeline.process(floatData, 0, sampleCount)
        }

        // Upstream software advanced audio DSP (parametric EQ, headphone correction,
        // crossfeed, night mode).
        if (advancedSettings != null) {
            val advancedNeeded = !advancedEqualizer.isBypassed
            if (advancedNeeded || advancedActive) {
                val doubleWork = ensureDoubleWork(sampleCount)
                for (i in 0 until sampleCount) doubleWork[i] = floatData[i].toDouble()
                advancedEqualizer.process(doubleWork, sampleCount / channelCount)
                for (i in 0 until sampleCount) floatData[i] = doubleWork[i].toFloat()
            }
        }

        // 转换回原始格式（复用工作数组，只处理本次实际长度）
        val outputData = ensureByteWork(processBytes)
        toByteArray(floatData, outputData, sampleCount)

        // 存入输出缓冲区（复用 direct buffer，容量不足才重新分配）
        setOutputBuffer(outputData, processBytes)
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean {
        return inputEnded && pendingBuffer.position() == 0 && outputBuffer === AudioProcessor.EMPTY_BUFFER
    }

    override fun queueEndOfStream() {
        // 透传模式下无残留数据，直接标记结束
        if (!pipeline.hasActiveProcessor()) {
            outputBuffer = AudioProcessor.EMPTY_BUFFER
            inputEnded = true
            return
        }

        // 处理 pending buffer 中剩余的数据（写模式 position = 有效字节数）
        val remaining = pendingBuffer.position()
        val bytesPerFrame = channelCount * bytesPerSample
        val processBytes = (remaining / bytesPerFrame) * bytesPerFrame
        if (processBytes > 0) {
            pendingBuffer.flip()
            val processData = ensureByteWork(processBytes)
            pendingBuffer.get(processData, 0, processBytes)
            pendingBuffer.clear()

            val sampleCount = processBytes / bytesPerSample
            val floatData = ensureFloatWork(sampleCount)
            toFloatArray(processData, floatData, sampleCount)

            if (pipeline.hasActiveProcessor()) {
                pipeline.process(floatData, 0, sampleCount)
            }
            val advancedSettings = advancedSettingsProvider?.invoke()
            if (advancedSettings != null) {
                advancedEqualizer.update(advancedSettings)
                val doubleWork = ensureDoubleWork(sampleCount)
                for (i in 0 until sampleCount) doubleWork[i] = floatData[i].toDouble()
                advancedEqualizer.process(doubleWork, sampleCount / channelCount)
                for (i in 0 until sampleCount) floatData[i] = doubleWork[i].toFloat()
            }

            val outputData = ensureByteWork(processBytes)
            toByteArray(floatData, outputData, sampleCount)

            setOutputBuffer(outputData, processBytes)
        } else {
            pendingBuffer.clear()
            outputBuffer = AudioProcessor.EMPTY_BUFFER
        }
        inputEnded = true
    }

    @Deprecated("Media3 AudioProcessor now prefers flush(StreamMetadata)")
    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        trimLargeBuffers()
        pendingBuffer.clear()
        inputEnded = false
        pipeline.flush()
        advancedEqualizer.reset()
    }

    override fun reset() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        trimLargeBuffers()
        pendingBuffer.clear()
        inputEnded = false
        inputFormat = AudioFormat.NOT_SET
        configured = false
        pipeline.reset()
        advancedEqualizer.reset()
    }

    /** Drops abnormally grown buffers so a single peak does not stay resident in direct/heap memory. */
    private fun trimLargeBuffers() {
        if (pendingBuffer.capacity() > MAX_RETAINED_BUFFER_BYTES) {
            pendingBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        }
        if ((cachedByteWork?.size ?: 0) > MAX_RETAINED_BUFFER_BYTES) cachedByteWork = null
        if ((cachedFloatWork?.size ?: 0) * Float.SIZE_BYTES > MAX_RETAINED_BUFFER_BYTES) cachedFloatWork = null
        if ((cachedDoubleWork?.size ?: 0) * Double.SIZE_BYTES > MAX_RETAINED_BUFFER_BYTES) cachedDoubleWork = null
        if ((cachedDirectOutput?.capacity() ?: 0) > MAX_RETAINED_BUFFER_BYTES) cachedDirectOutput = null
    }

    // ── DSP 处理器访问器（供 ViewModel / Settings 层调用） ──

    fun getReplayGainProcessor(): ReplayGainProcessor = replayGainProcessor
    fun getParametricEQ(): ParametricEQ = parametricEQ
    fun getCrossfeedProcessor(): CrossfeedProcessor = crossfeedProcessor
    fun getLimiterProcessor(): LimiterProcessor = limiterProcessor

    /** Applies the advanced audio crossfeed settings from [AudioEngineSettings]. */
    fun applyCrossfeed(enabled: Boolean, level: Float, mode: CrossfeedMode) {
        // Crossfeed is now handled by the shared upstream software advanced-audio DSP.
        crossfeedProcessor.setEnabled(false)
    }

    // ── ByteBuffer 管理 ──

    private fun ensurePendingCapacity(required: Int) {
        val pendingBytes = pendingBuffer.position()
        if (pendingBytes + required > pendingBuffer.capacity()) {
            val newCapacity = maxOf(
                pendingBuffer.capacity().coerceAtLeast(16 * 1024) * 2,
                pendingBytes + required
            ).coerceAtMost(MAX_RETAINED_BUFFER_BYTES * 2)
            val newBuffer = ByteBuffer.allocateDirect(newCapacity).order(ByteOrder.nativeOrder())
            val snapshot = pendingBuffer.duplicate()
            snapshot.flip()
            newBuffer.put(snapshot)
            pendingBuffer = newBuffer
        }
    }

    // ── 格式转换（复用工作缓冲，避免热路径临时分配） ──

    private fun ensureFloatWork(sampleCount: Int): FloatArray {
        val existing = cachedFloatWork
        if (existing == null || existing.size < sampleCount) {
            val work = FloatArray(sampleCount)
            cachedFloatWork = work
            return work
        }
        return existing
    }

    private fun ensureDoubleWork(sampleCount: Int): DoubleArray {
        val existing = cachedDoubleWork
        if (existing == null || existing.size < sampleCount) {
            val work = DoubleArray(sampleCount)
            cachedDoubleWork = work
            return work
        }
        return existing
    }

    private fun ensureByteWork(byteCount: Int): ByteArray {
        val existing = cachedByteWork
        if (existing == null || existing.size < byteCount) {
            val work = ByteArray(byteCount)
            cachedByteWork = work
            return work
        }
        return existing
    }

    /** 写入复用输出缓冲：容量不足才重新分配（大多数情况零分配） */
    private fun setOutputBuffer(outputData: ByteArray, length: Int) {
        var direct = cachedDirectOutput
        if (direct == null || direct.capacity() < length) {
            direct = ByteBuffer.allocateDirect(length).order(ByteOrder.nativeOrder())
            cachedDirectOutput = direct
        }
        direct.clear()
        direct.put(outputData, 0, length)
        direct.flip()
        outputBuffer = direct
    }

    /** PCM 字节 → Float32，只读取前 [sampleCount] 个样本（复用） */
    private fun toFloatArray(data: ByteArray, target: FloatArray, sampleCount: Int) {
        val bb = ByteBuffer.wrap(data).order(ByteOrder.nativeOrder())
        if (isFloat) {
            for (i in 0 until sampleCount) target[i] = bb.float
        } else {
            for (i in 0 until sampleCount) target[i] = bb.short.toFloat() / Short.MAX_VALUE.toFloat()
        }
    }

    /** Float32 → PCM 字节，只写入前 [sampleCount] 个样本（复用） */
    private fun toByteArray(data: FloatArray, target: ByteArray, sampleCount: Int) {
        val bb = ByteBuffer.wrap(target).order(ByteOrder.nativeOrder())
        if (isFloat) {
            for (i in 0 until sampleCount) bb.putFloat(data[i])
        } else {
            for (i in 0 until sampleCount) {
                val clamped = data[i].coerceIn(-1f, 1f)
                bb.putShort(
                    (clamped * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                )
            }
        }
    }
}