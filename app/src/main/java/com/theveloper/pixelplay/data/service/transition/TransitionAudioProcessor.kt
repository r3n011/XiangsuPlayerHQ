package com.theveloper.pixelplay.data.service.transition

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.tanh

/** 过渡中处理器所属的角色：FROM = 出场轨（A），TO = 入场轨（B）。 */
enum class TransitionDspRole { FROM, TO }

/**
 * 无锁参数载体：混音引擎在任意线程写，[TransitionAudioProcessor] 在播放线程读。
 *
 * 所有字段都只是原始 float / boolean，关掉 [active] 时处理器完全直通，
 * 不做任何采样运算（只做一次整块拷贝）。
 */
class TransitionDspParams {
    @Volatile var active: Boolean = false
    @Volatile var role: TransitionDspRole = TransitionDspRole.FROM
    /** 本次交叉进度 0..1。 */
    @Volatile var progress: Float = 0f

    // 三层分频增益（低频 / 中频 / 高频）
    @Volatile var lowGain: Float = 1f
    @Volatile var midGain: Float = 1f
    @Volatile var highGain: Float = 1f

    // 效果开关（由 TransitionPreferencesRepository 对应开关决定，关闭时引擎不会置位）
    @Volatile var filterSweep: Boolean = false
    @Volatile var echo: Boolean = false
    @Volatile var echoDelayMs: Float = 120f
    @Volatile var echoFeedback: Float = 0.35f
    @Volatile var loopRoll: Boolean = false
    @Volatile var slam: Boolean = false
    @Volatile var limiter: Boolean = true
    /** FROM 低频被 B 起拍侧链压低后的系数（1 = 不压低）。 */
    @Volatile var sidechainDuck: Float = 1f
    /** Loop Roll 的重复长度（采样点，0 = 关闭）。 */
    @Volatile var rollLengthSamples: Int = 0

    fun reset() {
        active = false
        role = TransitionDspRole.FROM
        progress = 0f
        lowGain = 1f
        midGain = 1f
        highGain = 1f
        filterSweep = false
        echo = false
        echoDelayMs = 120f
        echoFeedback = 0.35f
        loopRoll = false
        slam = false
        limiter = true
        sidechainDuck = 1f
        rollLengthSamples = 0
    }
}

/** 引擎每帧写给某一路处理器的一整份快照。 */
data class TransitionDspSnapshot(
    val active: Boolean,
    val role: TransitionDspRole,
    val progress: Float,
    val lowGain: Float,
    val midGain: Float,
    val highGain: Float,
    val filterSweep: Boolean = false,
    val echo: Boolean = false,
    val echoDelayMs: Float = 120f,
    val echoFeedback: Float = 0.35f,
    val loopRoll: Boolean = false,
    val rollLengthSamples: Int = 0,
    val slam: Boolean = false,
    val limiter: Boolean = true,
    val sidechainDuck: Float = 1f,
) {
    fun applyTo(target: TransitionDspParams) {
        target.role = role
        target.progress = progress.coerceIn(0f, 1f)
        target.lowGain = lowGain
        target.midGain = midGain
        target.highGain = highGain
        target.filterSweep = filterSweep
        target.echo = echo
        target.echoDelayMs = echoDelayMs
        target.echoFeedback = echoFeedback
        target.loopRoll = loopRoll
        target.rollLengthSamples = rollLengthSamples
        target.slam = slam
        target.limiter = limiter
        target.sidechainDuck = sidechainDuck
        // active 最后写，保证播放线程看到 active=true 时其余参数已经就位。
        target.active = active
    }

    companion object {
        fun idle(role: TransitionDspRole): TransitionDspSnapshot =
            TransitionDspSnapshot(
                active = false,
                role = role,
                progress = 0f,
                lowGain = 1f,
                midGain = 1f,
                highGain = 1f,
            )
    }
}

/**
 * 智能过渡实时 DSP：三层分频 + 人声回避 + 低频交换 + 软限幅 + DJ 效果。
 *
 * 接入方式与 [com.theveloper.pixelplay.data.service.player.HiResSampleRateCapAudioProcessor]
 * 相同：挂在每条播放器自己的 `DefaultAudioSink` 处理器链里（A / B 各一条链）。
 * 参数经 [params] 无锁下发；[TransitionDspParams.active] 为 false 时完全直通。
 */
@UnstableApi
class TransitionAudioProcessor(
    val params: TransitionDspParams = TransitionDspParams(),
) : AudioProcessor {

    private companion object {
        private val NATIVE_ORDER = ByteOrder.nativeOrder()
        /** -1 dBFS，软限幅阈值。 */
        private const val LIMIT_THRESHOLD = 0.891f
        private const val SWEEP_TOP_HZ = 19_000f
        private const val SWEEP_BOTTOM_HZ = 320f
        private const val INCOMING_OPEN_HZ = 700f
        private const val INCOMING_FULL_HZ = 30f
        private const val MAX_ECHO_MS = 1_000f
    }

    private var inputFormat: AudioFormat = AudioFormat.NOT_SET
    private var outputFormat: AudioFormat = AudioFormat.NOT_SET
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false
    private var sampleRate = 44_100
    private var bytesPerFrame = 4

    private val leftChannel = ChannelDsp()
    private val rightChannel = ChannelDsp()
    private val frameScratch = FloatArray(2)

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        val supported = (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) &&
            inputAudioFormat.channelCount == 2 &&
            inputAudioFormat.sampleRate > 0
        if (!supported) {
            inputFormat = AudioFormat.NOT_SET
            outputFormat = AudioFormat.NOT_SET
            return inputAudioFormat
        }
        inputFormat = inputAudioFormat
        outputFormat = inputAudioFormat
        sampleRate = inputAudioFormat.sampleRate
        bytesPerFrame = 2 * if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        leftChannel.configure(sampleRate)
        rightChannel.configure(sampleRate)
        return outputFormat
    }

    override fun isActive(): Boolean = outputFormat != AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!isActive()) return
        val current = params
        if (!current.active) {
            passthrough(inputBuffer)
            return
        }
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount <= 0) {
            inputBuffer.position(inputBuffer.limit())
            outputBuffer = AudioProcessor.EMPTY_BUFFER
            return
        }

        updateFilters(current)

        outputBuffer = ensureOutputBuffer(frameCount * bytesPerFrame)
        val source = inputBuffer.duplicate().order(NATIVE_ORDER)
        val isFloat = inputFormat.encoding == C.ENCODING_PCM_FLOAT
        if (isFloat) {
            val samples = source.asFloatBuffer()
            repeat(frameCount) {
                processStereo(samples.get(), samples.get(), current)
                outputBuffer.putFloat(frameScratch[0].coerceIn(-1f, 1f))
                outputBuffer.putFloat(frameScratch[1].coerceIn(-1f, 1f))
            }
        } else {
            val samples = source.asShortBuffer()
            repeat(frameCount) {
                processStereo(samples.get() / 32768f, samples.get() / 32768f, current)
                outputBuffer.putShort(toPcm16(frameScratch[0]))
                outputBuffer.putShort(toPcm16(frameScratch[1]))
            }
        }
        inputBuffer.position(inputBuffer.limit())
        outputBuffer.flip()
    }

    private fun passthrough(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) {
            inputBuffer.position(inputBuffer.limit())
            outputBuffer = AudioProcessor.EMPTY_BUFFER
            return
        }
        outputBuffer = ensureOutputBuffer(remaining)
        val copy = inputBuffer.duplicate()
        outputBuffer.put(copy)
        inputBuffer.position(inputBuffer.limit())
        outputBuffer.flip()
    }

    private fun processStereo(leftIn: Float, rightIn: Float, p: TransitionDspParams) {
        val lowL = leftChannel.lowFilter.process(leftIn)
        val lowR = rightChannel.lowFilter.process(rightIn)
        val highL = leftChannel.highFilter.process(leftIn)
        val highR = rightChannel.highFilter.process(rightIn)
        val midL = leftIn - lowL - highL
        val midR = rightIn - lowR - highR

        val lowScale = if (p.role == TransitionDspRole.FROM) p.lowGain * p.sidechainDuck else p.lowGain
        var outL = lowL * lowScale + midL * p.midGain + highL * p.highGain
        var outR = lowR * lowScale + midR * p.midGain + highR * p.highGain

        if (p.filterSweep) {
            outL = leftChannel.sweepFilter.process(outL)
            outR = rightChannel.sweepFilter.process(outR)
        }

        if (p.role == TransitionDspRole.FROM && p.echo) {
            val delaySamples = leftChannel.echoDelaySamples
            val dryL = outL
            val dryR = outR
            outL = dryL + leftChannel.readEcho(delaySamples) * p.echoFeedback
            outR = dryR + rightChannel.readEcho(delaySamples) * p.echoFeedback
            leftChannel.writeEcho(dryL)
            rightChannel.writeEcho(dryR)
        }

        if (p.role == TransitionDspRole.FROM && p.loopRoll && p.rollLengthSamples > 0) {
            outL = leftChannel.processRoll(outL, p.rollLengthSamples)
            outR = rightChannel.processRoll(outR, p.rollLengthSamples)
        }

        if (p.role == TransitionDspRole.FROM && p.slam) {
            outL = 0f
            outR = 0f
        }

        frameScratch[0] = if (p.limiter) softLimit(outL) else outL.coerceIn(-1f, 1f)
        frameScratch[1] = if (p.limiter) softLimit(outR) else outR.coerceIn(-1f, 1f)
    }

    /** 每个缓冲区更新一次滤波器系数（对扫、回声延迟、Loop Roll 长度）。 */
    private fun updateFilters(p: TransitionDspParams) {
        if (p.filterSweep) {
            val progress = p.progress.coerceIn(0f, 1f)
            if (p.role == TransitionDspRole.FROM) {
                // 出场轨：低通从 19k 扫到 320Hz，逐渐闷化。
                val ratio = progress * progress
                val logTop = ln(SWEEP_TOP_HZ.toDouble())
                val logBottom = ln(SWEEP_BOTTOM_HZ.toDouble())
                val cutoff = exp(logTop + (logBottom - logTop) * ratio).toFloat()
                leftChannel.sweepFilter.setLowpass(sampleRate, cutoff)
                rightChannel.sweepFilter.setLowpass(sampleRate, cutoff)
            } else if (progress < 0.4f) {
                // 入场轨：高通从 700Hz 打开到 30Hz，前 40% 内完成。
                val t = (progress / 0.4f).coerceIn(0f, 1f)
                val logOpen = ln(INCOMING_OPEN_HZ.toDouble())
                val logFull = ln(INCOMING_FULL_HZ.toDouble())
                val cutoff = exp(logOpen + (logFull - logOpen) * t).toFloat()
                leftChannel.sweepFilter.setHighpass(sampleRate, cutoff)
                rightChannel.sweepFilter.setHighpass(sampleRate, cutoff)
            } else {
                leftChannel.sweepFilter.setBypass()
                rightChannel.sweepFilter.setBypass()
            }
        } else {
            leftChannel.sweepFilter.setBypass()
            rightChannel.sweepFilter.setBypass()
        }

        val echoSamples = (p.echoDelayMs.coerceIn(20f, MAX_ECHO_MS) * sampleRate / 1_000f).toInt()
        leftChannel.echoDelaySamples = echoSamples.coerceAtMost(leftChannel.echoCapacity - 1).coerceAtLeast(1)
        rightChannel.echoDelaySamples = echoSamples.coerceAtMost(rightChannel.echoCapacity - 1).coerceAtLeast(1)
    }

    private fun softLimit(value: Float): Float {
        // tanh 软膝：|x| < 0.3 时近似线性，超过阈值逐渐压到 ±0.891（-1 dBFS）。
        val limited = LIMIT_THRESHOLD * tanh((value / LIMIT_THRESHOLD).toDouble()).toFloat()
        return limited.coerceIn(-LIMIT_THRESHOLD, LIMIT_THRESHOLD)
    }

    private fun toPcm16(value: Float): Short =
        (value.coerceIn(-1f, 1f) * Short.MAX_VALUE)
            .toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()

    private fun ensureOutputBuffer(requiredCapacity: Int): ByteBuffer {
        return if (outputBuffer.capacity() < requiredCapacity) {
            ByteBuffer.allocateDirect(requiredCapacity).order(NATIVE_ORDER).also { outputBuffer = it }
        } else {
            outputBuffer.clear()
            outputBuffer
        }
    }

    override fun getOutput(): ByteBuffer {
        val pending = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return pending
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === AudioProcessor.EMPTY_BUFFER

    override fun queueEndOfStream() {
        inputEnded = true
    }

    @Deprecated("Media3 AudioProcessor now prefers flush(StreamMetadata); kept for interface compatibility")
    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        leftChannel.resetTransient(sampleRate)
        rightChannel.resetTransient(sampleRate)
    }

    override fun reset() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        inputFormat = AudioFormat.NOT_SET
        outputFormat = AudioFormat.NOT_SET
        leftChannel.resetTransient(sampleRate)
        rightChannel.resetTransient(sampleRate)
        params.reset()
    }

    /** 单声道的分频 / 对扫 / 回声 / Loop Roll 状态。 */
    private class ChannelDsp {
        private companion object {
            private const val CROSS_LOW_HZ = 220f
            private const val CROSS_HIGH_HZ = 2_400f
        }

        val lowFilter = BiquadFilter()
        val highFilter = BiquadFilter()
        val sweepFilter = BiquadFilter()

        private var echoBuffer = FloatArray(0)
        private var echoWriteIndex = 0
        var echoDelaySamples: Int = 0
            set(value) {
                field = value
                if (echoBuffer.size < value) {
                    echoBuffer = FloatArray(value)
                    echoWriteIndex = 0
                }
            }

        val echoCapacity: Int get() = echoBuffer.size.coerceAtLeast(1)

        private var rollBuffer = FloatArray(0)
        private var rollWrite = 0
        private var rollPlay = 0
        private var rollArmed = false

        fun configure(sampleRate: Int) {
            lowFilter.setLowpass(sampleRate, CROSS_LOW_HZ)
            highFilter.setHighpass(sampleRate, CROSS_HIGH_HZ)
            sweepFilter.setBypass()
            if (echoBuffer.isEmpty()) echoBuffer = FloatArray((sampleRate * 1.0f).toInt().coerceAtLeast(64))
            resetTransient(sampleRate)
        }

        fun resetTransient(sampleRate: Int) {
            lowFilter.reset()
            highFilter.reset()
            sweepFilter.reset()
            lowFilter.setLowpass(sampleRate, CROSS_LOW_HZ)
            highFilter.setHighpass(sampleRate, CROSS_HIGH_HZ)
            java.util.Arrays.fill(echoBuffer, 0f)
            echoWriteIndex = 0
            rollBuffer = FloatArray(0)
            rollWrite = 0
            rollPlay = 0
            rollArmed = false
        }

        fun readEcho(delaySamples: Int): Float {
            if (echoBuffer.isEmpty() || delaySamples <= 0) return 0f
            var index = echoWriteIndex - delaySamples
            if (index < 0) index += echoBuffer.size
            return echoBuffer[index % echoBuffer.size]
        }

        fun writeEcho(sample: Float) {
            if (echoBuffer.isEmpty()) return
            echoBuffer[echoWriteIndex] = sample
            echoWriteIndex = (echoWriteIndex + 1) % echoBuffer.size
        }

        fun processRoll(input: Float, lengthSamples: Int): Float {
            val length = lengthSamples.coerceIn(8, (echoBuffer.size).coerceAtLeast(8))
            if (rollBuffer.size != length) {
                rollBuffer = FloatArray(length)
                rollWrite = 0
                rollPlay = 0
                rollArmed = false
            }
            if (!rollArmed) {
                rollBuffer[rollWrite] = input
                rollWrite++
                if (rollWrite >= length) {
                    rollArmed = true
                    rollPlay = 0
                }
                return input
            }
            val value = rollBuffer[rollPlay]
            rollPlay = (rollPlay + 1) % length
            return value
        }
    }

    /** 二阶 RBJ biquad，支持低通 / 高通 / 直通。 */
    private class BiquadFilter {
        private var b0 = 1f
        private var b1 = 0f
        private var b2 = 0f
        private var a1 = 0f
        private var a2 = 0f
        private var x1 = 0f
        private var x2 = 0f
        private var y1 = 0f
        private var y2 = 0f

        fun reset() {
            x1 = 0f
            x2 = 0f
            y1 = 0f
            y2 = 0f
        }

        fun setBypass() {
            b0 = 1f
            b1 = 0f
            b2 = 0f
            a1 = 0f
            a2 = 0f
        }

        fun setLowpass(sampleRate: Int, cutoffHz: Float, q: Float = 0.707f) {
            val w0 = 2.0 * PI * (cutoffHz.coerceIn(10f, sampleRate / 2.2f) / sampleRate)
            val cosW = cos(w0).toFloat()
            val alpha = (sin(w0) / (2.0 * q)).toFloat()
            val a0 = 1f + alpha
            b0 = ((1f - cosW) / 2f) / a0
            b1 = (1f - cosW) / a0
            b2 = b0
            a1 = (-2f * cosW) / a0
            a2 = (1f - alpha) / a0
        }

        fun setHighpass(sampleRate: Int, cutoffHz: Float, q: Float = 0.707f) {
            val w0 = 2.0 * PI * (cutoffHz.coerceIn(10f, sampleRate / 2.2f) / sampleRate)
            val cosW = cos(w0).toFloat()
            val alpha = (sin(w0) / (2.0 * q)).toFloat()
            val a0 = 1f + alpha
            b0 = ((1f + cosW) / 2f) / a0
            b1 = (-(1f + cosW)) / a0
            b2 = b0
            a1 = (-2f * cosW) / a0
            a2 = (1f - alpha) / a0
        }

        fun process(input: Float): Float {
            val output = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = input
            y2 = y1
            y1 = output
            return output
        }
    }
}
