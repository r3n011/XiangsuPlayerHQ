package com.theveloper.pixelplay.presentation.components.player

import android.content.Context
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.R

/** A rough, read-only description of the audio output currently used by the system. */
internal data class ApproximateAudioOutput(
    val label: String,
    val icon: ImageVector,
    val isExternal: Boolean,
)

/**
 * Best-effort output source for the full player top bar. Android 13+ exposes the exact media
 * route; older versions fall back to the highest-priority connected media output. Bluetooth and
 * cast state still override this in the player when available.
 */
@Composable
internal fun rememberApproximateAudioOutput(): ApproximateAudioOutput {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    fun detect(): ApproximateAudioOutput = detectApproximateAudioOutput(audioManager, context, configuration)
    var output by remember(audioManager, configuration) { mutableStateOf(detect()) }

    DisposableEffect(audioManager) {
        if (audioManager == null) return@DisposableEffect onDispose { }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                output = detect()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                output = detect()
            }
        }
        runCatching { audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper())) }
        onDispose {
            runCatching { audioManager.unregisterAudioDeviceCallback(callback) }
        }
    }
    return output
}

private fun detectApproximateAudioOutput(
    audioManager: AudioManager?,
    context: Context,
    configuration: Configuration,
): ApproximateAudioOutput {
    val isTablet = configuration.smallestScreenWidthDp >= 600
    val builtInLabel = context.getString(
        if (isTablet) R.string.player_audio_output_this_tablet
        else R.string.player_audio_output_this_phone
    )
    if (audioManager == null) {
        return ApproximateAudioOutput(builtInLabel, Icons.Rounded.PhoneAndroid, isExternal = false)
    }
    val outputs = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
        .getOrDefault(emptyArray())
    val route: AudioDeviceInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        runCatching { audioManager.getAudioDevicesForAttributes(attributes).firstOrNull() }
            .getOrNull()
            ?: outputs.maxByOrNull { it.outputPriority() }
    } else {
        outputs.maxByOrNull { it.outputPriority() }
    }
    val device = route ?: return ApproximateAudioOutput(
        builtInLabel, Icons.Rounded.PhoneAndroid, isExternal = false
    )
    val productName = device.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    return when (device.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> ApproximateAudioOutput(
            productName ?: context.getString(R.string.player_audio_output_bluetooth),
            Icons.Rounded.Bluetooth,
            isExternal = true,
        )

        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_LINE_ANALOG -> ApproximateAudioOutput(
            productName ?: context.getString(R.string.player_audio_output_wired),
            Icons.Rounded.Headphones,
            isExternal = true,
        )

        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_DOCK -> ApproximateAudioOutput(
            productName ?: context.getString(R.string.player_audio_output_usb),
            Icons.Rounded.Usb,
            isExternal = true,
        )

        AudioDeviceInfo.TYPE_HEARING_AID -> ApproximateAudioOutput(
            productName ?: context.getString(R.string.player_audio_output_hearing_aid),
            Icons.Rounded.Hearing,
            isExternal = true,
        )

        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> ApproximateAudioOutput(
            builtInLabel,
            Icons.Rounded.PhoneAndroid,
            isExternal = false,
        )

        else -> ApproximateAudioOutput(
            productName ?: context.getString(R.string.player_audio_output_unknown_device),
            Icons.Rounded.Speaker,
            isExternal = true,
        )
    }
}

private fun AudioDeviceInfo.outputPriority(): Int = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_HEARING_AID -> 4

    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_ACCESSORY,
    AudioDeviceInfo.TYPE_LINE_DIGITAL,
    AudioDeviceInfo.TYPE_DOCK -> 3

    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_LINE_ANALOG -> 2

    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 0
    else -> 1
}

/**
 * Upstream "Playing from" title for the full player's top bar. Falls back to [fallbackTitle]
 * when the queue has no nameable source; tappable when [onClick] is set.
 */
@Composable
internal fun PlayingFromHeader(
    source: QueueSource,
    fallbackTitle: String,
    contentColor: Color,
    secondaryContentColor: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val label = source.label
    if (label == null) {
        Text(
            text = fallbackTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLargeEmphasized,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = modifier.padding(horizontal = 8.dp),
        )
        return
    }
    val openLabel = stringResource(R.string.player_playing_from_open_cd, label)
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = openLabel, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = stringResource(R.string.player_playing_from),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall,
            color = secondaryContentColor,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLargeEmphasized,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (onClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = secondaryContentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Small non-interactive output pill used when the GMS cast button is unavailable. */
@Composable
internal fun ApproximateOutputChip(
    output: ApproximateAudioOutput,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = output.icon,
            contentDescription = stringResource(R.string.player_audio_output_title),
            tint = contentColor,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = output.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}
