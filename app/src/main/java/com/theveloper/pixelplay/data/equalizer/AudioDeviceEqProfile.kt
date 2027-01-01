package com.theveloper.pixelplay.data.equalizer

import android.media.AudioDeviceInfo
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.theveloper.pixelplay.R
import kotlinx.serialization.Serializable

/**
 * One audio output device the phone has connected to, together with the EQ preset that should
 * be switched to whenever it becomes the active output.
 *
 * [key] is derived from the Android audio device identity (type + Bluetooth address or product
 * name), so reconnecting the same headset finds the same profile. The special [NO_DEVICE_KEY]
 * entry represents "no external audio device connected" (phone speaker / earpiece).
 */
@Immutable
@Serializable
data class AudioDeviceEqProfile(
    val key: String,
    val name: String = "",
    val type: Int = NO_DEVICE_TYPE,
    val address: String = "",
    val lastConnectedAt: Long = 0L,
    /** Id of an [EqualizerPreset] (built-in or saved custom); null means no auto switch. */
    val presetName: String? = null,
    /** Whether connecting to this device should automatically apply [presetName]. */
    val autoSwitchEnabled: Boolean = true,
) {
    val isNoDevice: Boolean get() = key == NO_DEVICE_KEY

    companion object {
        const val NO_DEVICE_KEY = "__no_device__"
        const val NO_DEVICE_TYPE = -1

        fun noDevice() = AudioDeviceEqProfile(
            key = NO_DEVICE_KEY,
            name = "",
            type = NO_DEVICE_TYPE,
            autoSwitchEnabled = true,
        )
    }
}

/** Human-readable fallback label for an Android audio device type. */
@StringRes
fun audioDeviceTypeNameRes(type: Int): Int = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_BROADCAST -> R.string.device_eq_type_bluetooth

    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_LINE_ANALOG -> R.string.device_eq_type_wired

    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_ACCESSORY,
    AudioDeviceInfo.TYPE_DOCK -> R.string.device_eq_type_usb

    AudioDeviceInfo.TYPE_HEARING_AID -> R.string.device_eq_type_hearing_aid

    AudioDeviceInfo.TYPE_HDMI,
    AudioDeviceInfo.TYPE_HDMI_ARC,
    AudioDeviceInfo.TYPE_HDMI_EARC,
    AudioDeviceInfo.TYPE_LINE_DIGITAL -> R.string.device_eq_type_digital

    AudioDeviceEqProfile.NO_DEVICE_TYPE -> R.string.device_eq_no_device
    else -> R.string.device_eq_type_other
}
