package com.theveloper.pixelplay.data.haptics

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.HapticGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import com.theveloper.pixelplay.data.preferences.PlaybackExtrasPreferences
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rhythm haptics（音乐触感）。
 *
 * 首选 Android 12+ 的 HapticGenerator：把当前播放音频会话转成与音乐同步的震动；
 * 但大量机型没有硬件/系统实现（isAvailable=false、create 返回失败或 ROM 阉割），
 * 此时自动降级为软件节拍震动：监听播放 PCM 的实时低频能量，检测到节拍起音后
 * 用系统 Vibrator 触发短脉冲。两条路径都跟随「节奏触感」开关与当前输出路由。
 */
@Singleton
class RhythmHapticsController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: DualPlayerEngine,
    private val preferences: PlaybackExtrasPreferences,
) {
    private val audioManager: AudioManager? by lazy { context.getSystemService(AudioManager::class.java) }
    private val vibrator: Vibrator? by lazy { resolveVibrator() }
    private var job: Job? = null
    private var generator: AutoCloseable? = null
    private var attachedSessionId = 0
    private val routeGeneration = MutableStateFlow(0)
    private var audioDeviceCallback: AudioDeviceCallback? = null

    fun attach(scope: CoroutineScope) {
        if (job != null) return
        job = scope.launch {
            preferences.rhythmHapticsEnabled.collectLatest { enabled ->
                if (!enabled) {
                    turnOff()
                    return@collectLatest
                }
                registerRouteCallback()
                if (canTryPlatformGenerator()) {
                    combine(engine.activeAudioSessionId, routeGeneration, ::Pair).collectLatest { (sessionId, _) ->
                        val created = followPlatform(sessionId)
                        if (created == null) {
                            // HapticGenerator 不可用或创建失败：软件震动兜底
                            runSoftwareFallback()
                        }
                    }
                } else {
                    // Android 12 以下或设备没有 HapticGenerator：直接用软件节拍震动
                    runSoftwareFallback()
                }
            }
        }
    }

    fun detach() {
        job?.cancel()
        job = null
        turnOff()
    }

    private fun turnOff() {
        unregisterRouteCallback()
        releaseGenerator()
    }

    private suspend fun followPlatform(sessionId: Int): AutoCloseable? {
        if (sessionId <= 0) {
            releaseGenerator()
            return null
        }
        if (sessionId == attachedSessionId && generator != null) return generator
        releaseGenerator()
        var created = createPlatformGenerator(sessionId)
        if (created == null) {
            delay(600L)
            created = createPlatformGenerator(sessionId)
        }
        if (created != null) {
            generator = created
            attachedSessionId = sessionId
        }
        return created
    }

    /**
     * 软件兜底：实时低频能量（0..1，约 60Hz）本身已经是平滑曲线，用慢速基线做
     * onset 检测；每次节拍起音触发 12–34ms 短震动，振幅随能量变化。
     */
    private suspend fun runSoftwareFallback() {
        val device = vibrator ?: return
        if (!runCatching { device.hasVibrator() }.getOrDefault(false)) return
        var baseline = 0f
        var lastPulseAt = 0L
        engine.bitDanceEnergy.collect { raw ->
            val energy = raw.coerceIn(0f, 1f)
            baseline = baseline * 0.94f + energy * 0.06f
            val now = SystemClock.elapsedRealtime()
            val onset = energy - baseline
            if (energy >= 0.25f && onset >= 0.035f && now - lastPulseAt >= 140L) {
                lastPulseAt = now
                val strength = (0.30f + energy * 0.60f).coerceIn(0.25f, 0.95f)
                val durationMs = (14L + (energy * 20f).toLong()).coerceIn(12L, 34L)
                pulse(device, durationMs, strength)
            }
        }
    }

    private fun pulse(device: Vibrator, durationMs: Long, strength: Float) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amplitude = if (device.hasAmplitudeControl()) {
                    (strength * 255f).toInt().coerceIn(1, 255)
                } else {
                    VibrationEffect.DEFAULT_AMPLITUDE
                }
                device.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                @Suppress("DEPRECATION")
                device.vibrate(durationMs)
            }
        }
    }

    private fun resolveVibrator(): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    private fun releaseGenerator() {
        generator?.let { runCatching { it.close() } }
        generator = null
        attachedSessionId = 0
    }

    private fun registerRouteCallback() {
        val manager = audioManager ?: return
        if (audioDeviceCallback != null) return
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                routeGeneration.value += 1
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                routeGeneration.value += 1
            }
        }
        audioDeviceCallback = callback
        runCatching { manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper())) }
    }

    private fun unregisterRouteCallback() {
        val callback = audioDeviceCallback ?: return
        audioDeviceCallback = null
        runCatching { audioManager?.unregisterAudioDeviceCallback(callback) }
    }

    companion object {
        fun isSupported(): Boolean = true

        private fun canTryPlatformGenerator(): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && runCatching {
                HapticGenerator.isAvailable()
            }.getOrDefault(false)

        @RequiresApi(Build.VERSION_CODES.S)
        private fun createPlatformGenerator(sessionId: Int): AutoCloseable? = try {
            val instance = HapticGenerator.create(sessionId)
            val status = instance.setEnabled(true)
            if (status == AudioEffect.SUCCESS) {
                AutoCloseable {
                    runCatching { instance.setEnabled(false) }
                    runCatching { instance.release() }
                }
            } else {
                runCatching { instance.release() }
                null
            }
        } catch (_: Throwable) {
            // 部分 ROM 在 isAvailable 为 true 时仍会抛 UnsatisfiedLinkError/Exception
            null
        }

        private fun createGenerator(sessionId: Int): AutoCloseable? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) createPlatformGenerator(sessionId) else null
    }
}
