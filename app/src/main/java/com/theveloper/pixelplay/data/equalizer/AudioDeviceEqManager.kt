package com.theveloper.pixelplay.data.equalizer

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.preferences.EqualizerPreferencesRepository
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import com.theveloper.pixelplay.di.AppScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Records every external audio output the phone connects to and automatically switches the
 * equalizer to that device's assigned preset when it becomes active (including a special
 * profile for "no external device connected").
 */
@Singleton
class AudioDeviceEqManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: EqualizerPreferencesRepository,
    private val equalizerManager: EqualizerManager,
    private val dualPlayerEngine: DualPlayerEngine,
    @AppScope private val appScope: CoroutineScope,
) {
    private data class DeviceSnapshot(
        val key: String,
        val name: String,
        val type: Int,
        val address: String,
    )

    companion object {
        private const val TAG = "AudioDeviceEqManager"
        const val NOTIFICATION_CHANNEL_ID = "pixelplay_device_eq_channel"
        private const val NOTIFICATION_ID = 0x4551
    }

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _activeDeviceKey = MutableStateFlow(AudioDeviceEqProfile.NO_DEVICE_KEY)
    val activeDeviceKey: StateFlow<String> = _activeDeviceKey.asStateFlow()

    private val _activeDeviceName = MutableStateFlow("")
    val activeDeviceName: StateFlow<String> = _activeDeviceName.asStateFlow()

    @Volatile
    private var started = false
    private var callback: AudioDeviceCallback? = null
    private val syncMutex = Mutex()
    private var lastActiveKey: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cancelNotificationRunnable = Runnable {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    /** Idempotent; registers the audio-device callback and records current outputs. */
    fun start() {
        synchronized(this) {
            if (started) return
            started = true
        }
        createNotificationChannel()
        _activeDeviceName.value = context.getString(R.string.device_eq_no_device)
        try {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    val added = addedDevices?.mapNotNull(::snapshotOf).orEmpty()
                    appScope.launch {
                        if (added.isNotEmpty()) {
                            runCatching {
                                repository.recordConnectedAudioDevices(
                                    added.map { it.toProfile(System.currentTimeMillis()) }
                                )
                            }
                        }
                        // Give the system a moment to finish switching the active route.
                        delay(150L)
                        syncDevices(notifyOnChange = true, forceApply = false)
                    }
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    appScope.launch {
                        delay(150L)
                        syncDevices(notifyOnChange = true, forceApply = false)
                    }
                }
            }
            callback = cb
            audioManager?.registerAudioDeviceCallback(cb, mainHandler)
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Could not register audio device callback")
        }
        appScope.launch {
            syncDevices(notifyOnChange = false, forceApply = true)
        }
    }

    /** Re-evaluates the active device after the user edits an assignment. */
    fun refreshForAssignmentChange() {
        appScope.launch {
            syncDevices(notifyOnChange = false, forceApply = true)
        }
    }

    /** Re-scans and records all currently connected external outputs. */
    fun refreshConnectedDevices() {
        appScope.launch {
            syncDevices(notifyOnChange = false, forceApply = true)
        }
    }

    private suspend fun syncDevices(notifyOnChange: Boolean, forceApply: Boolean) {
        syncMutex.withLock {
            runCatching {
                val connected = connectedExternalDevices()
                if (connected.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    repository.recordConnectedAudioDevices(connected.map { it.toProfile(now) })
                }
            }.onFailure { Timber.tag(TAG).w(it, "Failed to record connected audio devices") }

            val active = runCatching { detectActiveDevice() }.getOrNull()
            val activeKey = active?.key ?: AudioDeviceEqProfile.NO_DEVICE_KEY
            val activeName = active?.name?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.device_eq_no_device)
            val previousKey = lastActiveKey
            val changed = previousKey != null && previousKey != activeKey
            val initial = previousKey == null
            lastActiveKey = activeKey
            _activeDeviceKey.value = activeKey
            _activeDeviceName.value = activeName

            if (!(changed || initial || forceApply)) return@withLock

            val profile = runCatching {
                repository.deviceEqProfilesFlow.first().firstOrNull { it.key == activeKey }
            }.getOrNull() ?: return@withLock
            if (!profile.autoSwitchEnabled || profile.presetName.isNullOrBlank()) return@withLock

            val presetLabel = runCatching { applyPreset(profile.presetName) }.getOrNull() ?: return@withLock
            if (notifyOnChange && changed) {
                showAutoSwitchNotification(
                    deviceName = activeName,
                    presetLabel = presetLabel,
                    noDevice = active == null,
                )
            }
        }
    }

    private suspend fun applyPreset(presetName: String): String? {
        val presets = repository.presetOptionsFlow.first()
        val preset = presets.firstOrNull { it.name == presetName }
            ?: presets.firstOrNull { it.name.equals(presetName, ignoreCase = true) }
            ?: return null

        equalizerManager.applyPreset(preset)
        if (!equalizerManager.isEnabled.value) {
            equalizerManager.setEnabled(true)
        }
        val sessionId = runCatching { dualPlayerEngine.getAudioSessionId() }.getOrDefault(0)
        if (sessionId != 0) {
            equalizerManager.attachToAudioSessionIfNeeded(sessionId)
        }
        repository.setEqualizerEnabled(true)
        repository.setEqualizerPreset(preset.name)
        repository.setEqualizerCustomBands(preset.bandLevels)
        return preset.displayNameRes?.let { runCatching { context.getString(it) }.getOrNull() }
            ?: preset.displayName
    }

    private fun connectedExternalDevices(): List<DeviceSnapshot> {
        val devices = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: emptyArray()
        }.getOrDefault(emptyArray())
        return devices.mapNotNull(::snapshotOf).distinctBy { it.key }
    }

    private fun detectActiveDevice(): DeviceSnapshot? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val routed = runCatching {
                audioManager?.getAudioDevicesForAttributes(attributes)
            }.getOrNull()
            if (!routed.isNullOrEmpty()) {
                return routed.mapNotNull(::snapshotOf).firstOrNull()
            }
        }
        return connectedExternalDevices().maxByOrNull { routePriority(it.type) }
    }

    private fun snapshotOf(device: AudioDeviceInfo): DeviceSnapshot? {
        if (!isExternalAudioDevice(device.type)) return null
        val product = runCatching { device.productName?.toString() }
            .getOrNull()
            ?.trim()
            .orEmpty()
        val name = product.ifEmpty { context.getString(audioDeviceTypeNameRes(device.type)) }
        val address = runCatching { device.address }
            .getOrNull()
            ?.trim()
            .orEmpty()
            .takeUnless { it == "00:00:00:00:00:00" }
            .orEmpty()
        val identity = when {
            address.isNotBlank() -> address
            product.isNotBlank() -> product.lowercase()
            else -> "default"
        }
        return DeviceSnapshot(
            key = "${device.type}|$identity",
            name = name,
            type = device.type,
            address = address,
        )
    }

    private fun DeviceSnapshot.toProfile(now: Long) = AudioDeviceEqProfile(
        key = key,
        name = name,
        type = type,
        address = address,
        lastConnectedAt = now,
    )

    private fun isExternalAudioDevice(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_DOCK,
        AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC -> true
        else -> false
    }

    private fun routePriority(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> 6

        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_DOCK -> 5

        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_LINE_ANALOG -> 4

        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC,
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> 3

        AudioDeviceInfo.TYPE_HEARING_AID -> 2
        else -> 1
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                context.getString(R.string.device_eq_notification_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.device_eq_notification_channel_desc)
                setShowBadge(false)
            }
            context.getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }.onFailure { Timber.tag(TAG).w(it, "Could not create device EQ notification channel") }
    }

    private fun showAutoSwitchNotification(
        deviceName: String,
        presetLabel: String,
        noDevice: Boolean,
    ) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            createNotificationChannel()
            val title = if (noDevice) {
                context.getString(R.string.device_eq_notification_title_no_device)
            } else {
                context.getString(R.string.device_eq_notification_title, deviceName)
            }
            val text = context.getString(R.string.device_eq_notification_text, presetLabel)
            val builder = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.monochrome_player)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (launchIntent != null) {
                builder.setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        NOTIFICATION_ID,
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                )
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
            mainHandler.removeCallbacks(cancelNotificationRunnable)
            mainHandler.postDelayed(cancelNotificationRunnable, 5_000L)
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Failed to show device EQ notification")
        }
    }
}
