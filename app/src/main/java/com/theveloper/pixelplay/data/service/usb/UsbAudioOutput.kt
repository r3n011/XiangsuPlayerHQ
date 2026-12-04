package com.theveloper.pixelplay.data.service.usb

import timber.log.Timber

/**
 * USB 音频输出（libusb 等时 OUT，独占 DAC）。
 *
 * JNI 实现见 app/src/main/cpp/usbaudio_output.c。
 *
 * 数据流：Media3 AudioSink → [writePcm]（只写环形缓冲，立即返回）
 *        → native USB 线程 → 等时 OUT 端点。
 */
object UsbAudioOutput {

    private const val TAG = "UsbAudioOutput"

    @Volatile
    private var active = false

    /** 最近一次 configure 后 native 实际使用的容器字节数（1..4）。 */
    @Volatile
    private var activeSubframeSize = 2

    init {
        try {
            System.loadLibrary("usbaudio_output")
        } catch (e: UnsatisfiedLinkError) {
            Timber.e(e, "$TAG: 加载 usbaudio_output native 库失败")
        }
    }

    private external fun nativeSetup(fd: Int): Boolean
    private external fun nativeConfigure(rate: Int, channels: Int, bytesPerSample: Int): Boolean
    private external fun nativeWritePcm(data: ByteArray): Boolean
    private external fun nativeSetPaused(paused: Boolean): Boolean
    private external fun nativeFlush(): Boolean
    private external fun nativeSetVolume(volume: Float, bitPerfect: Boolean): Boolean
    private external fun nativeGetPlayedFrames(): Long
    private external fun nativeGetBufferedBytes(): Int
    private external fun nativeGetStats(): LongArray
    private external fun nativeGetCapabilities(): IntArray
    private external fun nativeStop(): Boolean
    private external fun nativeClose(): Boolean
    private external fun nativeIsActive(): Boolean
    private external fun nativeGetSampleRate(): Int
    private external fun nativeGetChannels(): Int
    private external fun nativeGetSubframeSize(): Int

    fun isActive(): Boolean = active

    fun getSampleRate(): Int = runCatchingCatching { nativeGetSampleRate() } ?: 0

    fun getChannels(): Int = runCatchingCatching { nativeGetChannels() } ?: 2

    fun getSubframeSize(): Int = runCatchingCatching { nativeGetSubframeSize() } ?: activeSubframeSize

    fun getActiveSubframeSize(): Int = activeSubframeSize

    fun getPlayedFrames(): Long = runCatchingCatching { nativeGetPlayedFrames() } ?: 0L

    /** 环形缓冲中尚未被 DAC 取走的字节数（用于背压与位置锚定）。 */
    fun getBufferedBytes(): Int = runCatchingCatching { nativeGetBufferedBytes() } ?: 0

    fun getStats(): UsbOutputStats {
        val values = runCatchingCatching { nativeGetStats() } ?: return UsbOutputStats()
        return UsbOutputStats(
            underruns = values.getOrNull(0) ?: 0L,
            overruns = values.getOrNull(1) ?: 0L,
            submitErrors = values.getOrNull(2) ?: 0L,
            lastError = values.getOrNull(3) ?: 0L,
        )
    }

    /** 解析 DAC 能力：UAC 版本、位分辨率、支持采样率。 */
    fun getCapabilities(): UsbDacCapabilities? {
        val raw = runCatchingCatching { nativeGetCapabilities() } ?: return null
        if (raw.size < 3) return null
        val rateCount = raw[2].coerceAtMost(raw.size - 3)
        return UsbDacCapabilities(
            isUac2 = raw[0] != 0,
            bitResolution = raw[1],
            sampleRates = (0 until rateCount).map { raw[3 + it] }.filter { it > 0 },
        )
    }

    fun start(fd: Int): Boolean {
        if (fd < 0) {
            Timber.w("$TAG: 无效的 USB 文件描述符 $fd")
            return false
        }
        return try {
            val ok = nativeSetup(fd)
            if (ok) {
                active = true
                activeSubframeSize = getSubframeSize().coerceIn(1, 4)
                Timber.i("$TAG: USB 音频输出已启动 (fd=$fd, rate=${getSampleRate()}, sub=$activeSubframeSize)")
            } else {
                Timber.e("$TAG: USB 音频输出启动失败 (fd=$fd)")
            }
            ok
        } catch (e: Throwable) {
            Timber.e(e, "$TAG: 启动 USB 音频输出异常")
            false
        }
    }

    /**
     * 按当前曲目格式重新协商 DAC。
     *
     * @param sampleRate 源采样率（≤0 表示保持/自动）
     * @param channels 源声道数（≤0 表示保持）
     * @param bytesPerSample 期望的 USB 容器字节数；实际容器由 DAC 的 alt 决定，
     *        调用后应通过 [getActiveSubframeSize] 取实际值再打包，避免超带宽。
     * @return 是否完成协商且输出线程在跑
     */
    fun configure(sampleRate: Int, channels: Int, bytesPerSample: Int): Boolean {
        if (!active) return false
        return try {
            val ok = nativeConfigure(sampleRate, channels, bytesPerSample)
            if (ok) {
                activeSubframeSize = getSubframeSize().coerceIn(1, 4)
            }
            ok
        } catch (e: Throwable) {
            Timber.w(e, "$TAG: configure 失败")
            false
        }
    }

    /** 写入 PCM（立即返回，数据进 native 环形缓冲）。 */
    fun writePcm(data: ByteArray): Boolean {
        if (!active || data.isEmpty()) return false
        return try {
            nativeWritePcm(data)
        } catch (e: Throwable) {
            Timber.w(e, "$TAG: 写入 PCM 失败")
            false
        }
    }

    fun setPaused(paused: Boolean) {
        if (!active) return
        runCatchingCatching { nativeSetPaused(paused) }
    }

    fun flush() {
        if (!active) return
        runCatchingCatching { nativeFlush() }
    }

    /**
     * 软件音量（作用于写入 DAC 的样本）。
     * [bitPerfect] = true 时 native 不做任何缩放，保持位精确。
     */
    fun setVolume(volume: Float, bitPerfect: Boolean) {
        if (!active) return
        runCatchingCatching { nativeSetVolume(volume.coerceIn(0f, 1f), bitPerfect) }
    }

    fun stop() {
        if (!active && !runCatchingCatchingBool { nativeIsActive() }) return
        active = false
        try {
            nativeStop()
            Timber.i("$TAG: USB 音频输出已停止")
        } catch (e: Throwable) {
            Timber.w(e, "$TAG: 停止 USB 音频输出异常")
        }
    }

    private inline fun <T> runCatchingCatching(block: () -> T): T? =
        try {
            block()
        } catch (e: Throwable) {
            Timber.w(e, "$TAG: native 调用异常")
            null
        }

    private inline fun runCatchingCatchingBool(block: () -> Boolean): Boolean =
        try {
            block()
        } catch (_: Throwable) {
            false
        }
}

data class UsbOutputStats(
    val underruns: Long = 0,
    val overruns: Long = 0,
    val submitErrors: Long = 0,
    val lastError: Long = 0,
) {
    val isHealthy: Boolean get() = underruns == 0L && submitErrors == 0L
}

data class UsbDacCapabilities(
    val isUac2: Boolean,
    val bitResolution: Int,
    val sampleRates: List<Int>,
)
