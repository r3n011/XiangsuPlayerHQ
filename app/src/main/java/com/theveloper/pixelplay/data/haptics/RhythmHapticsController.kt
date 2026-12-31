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
import androidx.annotation.RequiresApi
import com.theveloper.pixelplay.data.preferences.PlaybackExtrasPreferences
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rhythm haptics: Android's HapticGenerator turns the active audio session into vibration on
 * devices with haptic-coupled audio output. The effect follows the engine's audio session and
 * re-attaches when the output route changes.
 */
@Singleton
class RhythmHapticsController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: DualPlayerEngine,
    private val preferences: PlaybackExtrasPreferences,
) {
    private val audioManager: AudioManager? by lazy { context.getSystemService(AudioManager::class.java) }
    private var job: Job? = null
    private var generator: AutoCloseable? = null
    private var attachedSessionId = 0
    private val routeGeneration = MutableStateFlow(0)
    private var audioDeviceCallback: AudioDeviceCallback? = null

    fun attach(scope: CoroutineScope) {
        if (job != null) return
        job = scope.launch {
            preferences.rhythmHapticsEnabled.collectLatest { enabled ->
                if (!enabled || !isSupported()) {
                    turnOff()
                    return@collectLatest
                }
                registerRouteCallback()
                combine(engine.activeAudioSessionId, routeGeneration, ::Pair).collectLatest { (sessionId, _) ->
                    follow(sessionId)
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

    private suspend fun follow(sessionId: Int) {
        if (sessionId <= 0) {
            releaseGenerator()
            return
        }
        if (sessionId == attachedSessionId && generator != null) return
        releaseGenerator()
        var created = createGenerator(sessionId)
        if (created == null) {
            delay(1_000L)
            created = createGenerator(sessionId)
        }
        if (created != null) {
            generator = created
            attachedSessionId = sessionId
        }
    }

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
        fun isSupported(): Boolean = runCatching {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && HapticGenerator.isAvailable()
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
        } catch (_: Exception) {
            null
        }

        private fun createGenerator(sessionId: Int): AutoCloseable? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) createPlatformGenerator(sessionId) else null
    }
}
