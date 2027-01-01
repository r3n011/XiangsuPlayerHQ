@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.theveloper.pixelplay.presentation.screens

import android.media.AudioDeviceInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.equalizer.AudioDeviceEqProfile
import com.theveloper.pixelplay.data.equalizer.EqualizerPreset
import com.theveloper.pixelplay.data.equalizer.audioDeviceTypeNameRes
import com.theveloper.pixelplay.presentation.components.AppModalBottomSheet
import com.theveloper.pixelplay.presentation.components.SegmentedActionGroup
import com.theveloper.pixelplay.presentation.components.SheetChoiceRow
import com.theveloper.pixelplay.presentation.components.SheetTitle
import com.theveloper.pixelplay.presentation.components.label
import com.theveloper.pixelplay.presentation.components.rememberModalSheetState
import com.theveloper.pixelplay.presentation.equalizer.ExpressiveBackButton
import com.theveloper.pixelplay.presentation.viewmodel.DeviceEqViewModel
import com.theveloper.pixelplay.ui.theme.GoogleSansRounded
import java.text.DateFormat
import java.util.Date

/**
 * Per-device equalizer assignments. External audio outputs are recorded automatically by
 * [com.theveloper.pixelplay.data.equalizer.AudioDeviceEqManager]; the user can bind a preset to
 * each recorded device (and to the no-device state).
 */
@Composable
fun DeviceEqScreen(
    onBack: () -> Unit,
    viewModel: DeviceEqViewModel = hiltViewModel(),
) {
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val presets by viewModel.presets.collectAsStateWithLifecycle()
    val activeDeviceKey by viewModel.activeDeviceKey.collectAsStateWithLifecycle()
    val activeDeviceName by viewModel.activeDeviceName.collectAsStateWithLifecycle()
    var pickerProfile by remember { mutableStateOf<AudioDeviceEqProfile?>(null) }
    LaunchedEffect(viewModel) { viewModel.refresh() }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.device_eq_title),
                            fontFamily = GoogleSansRounded,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    navigationIcon = {
                        ExpressiveBackButton(
                            onClick = onBack,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            },
            contentWindowInsets = WindowInsets(0),
        ) { padding ->
            val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = bottomInset + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "device_eq_intro", contentType = "intro") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.device_eq_screen_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Headphones,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.device_eq_current_device,
                                        activeDeviceName.ifBlank {
                                            stringResource(R.string.device_eq_no_device)
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                item(key = "device_eq_section", contentType = "header") {
                    Text(
                        text = stringResource(R.string.device_eq_recorded_devices),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
                    )
                }

                items(profiles, key = { it.key }, contentType = { "device" }) { profile ->
                    DeviceEqCard(
                        profile = profile,
                        presets = presets,
                        isActive = profile.key == activeDeviceKey,
                        onClick = { pickerProfile = profile },
                        onAutoSwitchChange = { enabled -> viewModel.setAutoSwitch(profile, enabled) },
                        onDelete = { viewModel.deleteProfile(profile) },
                    )
                }
            }
        }

        pickerProfile?.let { target ->
            val currentProfile = profiles.firstOrNull { it.key == target.key } ?: target
            DeviceEqPresetSheet(
                profile = currentProfile,
                presets = presets,
                onSelect = { presetName -> viewModel.setPreset(currentProfile, presetName) },
                onDismiss = { pickerProfile = null },
            )
        }
    }
}

@Composable
private fun DeviceEqCard(
    profile: AudioDeviceEqProfile,
    presets: List<EqualizerPreset>,
    isActive: Boolean,
    onClick: () -> Unit,
    onAutoSwitchChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val displayName = deviceDisplayName(profile)
    val assignedPreset = profile.presetName?.let { name -> presets.firstOrNull { it.name == name } }
    val presetText = when {
        assignedPreset != null -> stringResource(
            R.string.device_eq_preset_assigned,
            assignedPreset.label(),
        )
        !profile.presetName.isNullOrBlank() -> stringResource(
            R.string.device_eq_preset_assigned,
            profile.presetName,
        )
        else -> stringResource(R.string.device_eq_preset_none)
    }
    val statusText = when {
        profile.isNoDevice -> stringResource(R.string.device_eq_no_device_desc)
        isActive -> stringResource(R.string.device_eq_connected_now)
        profile.lastConnectedAt > 0L -> stringResource(
            R.string.device_eq_last_connected,
            formatConnectedTime(profile.lastConnectedAt),
        )
        else -> stringResource(audioDeviceTypeNameRes(profile.type))
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = if (isActive) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (isActive) colors.onSecondaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (isActive) colors.primary else colors.surfaceContainerHighest
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = iconForDevice(profile),
                    contentDescription = null,
                    tint = if (isActive) colors.onPrimary else colors.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isActive) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(colors.primary)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.device_eq_connected_now),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isActive) colors.onSecondaryContainer.copy(alpha = 0.78f)
                    else colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = presetText,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (profile.presetName.isNullOrBlank()) FontWeight.Normal else FontWeight.Medium,
                    color = if (profile.presetName.isNullOrBlank()) colors.onSurfaceVariant else colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            if (!profile.isNoDevice) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.device_eq_delete_cd),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Switch(
                checked = profile.autoSwitchEnabled && !profile.presetName.isNullOrBlank(),
                enabled = !profile.presetName.isNullOrBlank(),
                onCheckedChange = onAutoSwitchChange,
            )
        }
    }
}

@Composable
private fun DeviceEqPresetSheet(
    profile: AudioDeviceEqProfile,
    presets: List<EqualizerPreset>,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SheetTitle(
                text = stringResource(R.string.device_eq_picker_title),
                contentPadding = PaddingValues(),
            )
            Text(
                text = deviceDisplayName(profile),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.device_eq_picker_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SegmentedActionGroup(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .selectableGroup()
            ) {
                SheetChoiceRow(
                    label = stringResource(R.string.device_eq_picker_none),
                    selected = profile.presetName.isNullOrBlank(),
                    onClick = { onSelect(null) },
                )
                presets.forEach { preset ->
                    SheetChoiceRow(
                        label = preset.label(),
                        selected = profile.presetName == preset.name,
                        onClick = { onSelect(preset.name) },
                    )
                }
            }
        }
    }
}

@Composable
private fun deviceDisplayName(profile: AudioDeviceEqProfile): String {
    if (profile.isNoDevice) return stringResource(R.string.device_eq_no_device)
    return profile.name.ifBlank { stringResource(audioDeviceTypeNameRes(profile.type)) }
}

private fun formatConnectedTime(timestampMs: Long): String =
    runCatching {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(timestampMs))
    }.getOrDefault("")

private fun iconForDevice(profile: AudioDeviceEqProfile): ImageVector {
    if (profile.isNoDevice) return Icons.Rounded.Speaker
    return when (profile.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> Icons.Rounded.BluetoothAudio

        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_LINE_ANALOG -> Icons.Rounded.Headphones

        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_DOCK -> Icons.Rounded.Usb

        AudioDeviceInfo.TYPE_HEARING_AID -> Icons.Rounded.Hearing

        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC,
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> Icons.Rounded.Tv

        else -> Icons.Rounded.SpeakerGroup
    }
}
