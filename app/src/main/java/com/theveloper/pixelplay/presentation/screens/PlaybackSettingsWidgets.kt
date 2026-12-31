@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.theveloper.pixelplay.presentation.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.HapticGenerator
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.preferences.AudioOutputMode
import com.theveloper.pixelplay.data.preferences.AutoPlaySource
import com.theveloper.pixelplay.data.preferences.LongAudioResumeMode
import com.theveloper.pixelplay.data.preferences.LongAudioResumeSettings
import com.theveloper.pixelplay.data.preferences.MAX_PLAY_PAUSE_FADE_DURATION_MS
import com.theveloper.pixelplay.data.preferences.PlayPauseFadeDurations
import com.theveloper.pixelplay.data.preferences.ShuffleMode
import com.theveloper.pixelplay.data.preferences.SurroundDownmixLevel
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import com.theveloper.pixelplay.presentation.viewmodel.LoudnessScanViewModel
import com.theveloper.pixelplay.presentation.viewmodel.SettingsUiState
import com.theveloper.pixelplay.presentation.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

@Composable
internal fun LongAudioResumeSettingItems(
    settings: LongAudioResumeSettings,
    onModeChange: (LongAudioResumeMode) -> Unit,
    onMinMinutesChange: (Int) -> Unit,
    onRewindSecondsChange: (Int) -> Unit,
) {
    ThemeSelectorItem(
        label = stringResource(R.string.long_audio_resume_title),
        description = stringResource(R.string.long_audio_resume_desc),
        options = mapOf(
            LongAudioResumeMode.OFF.storageKey to stringResource(R.string.long_audio_resume_mode_off),
            LongAudioResumeMode.ASK.storageKey to stringResource(R.string.long_audio_resume_mode_ask),
            LongAudioResumeMode.AUTOMATIC.storageKey to stringResource(R.string.long_audio_resume_mode_automatic),
        ),
        optionDescriptions = mapOf(
            LongAudioResumeMode.OFF.storageKey to stringResource(R.string.long_audio_resume_mode_off_desc),
            LongAudioResumeMode.ASK.storageKey to stringResource(R.string.long_audio_resume_mode_ask_desc),
            LongAudioResumeMode.AUTOMATIC.storageKey to stringResource(R.string.long_audio_resume_mode_automatic_desc),
        ),
        selectedKey = settings.mode.storageKey,
        onSelectionChanged = { onModeChange(LongAudioResumeMode.fromStorageKey(it)) },
        leadingIcon = { Icon(Icons.Rounded.Restore, null, tint = MaterialTheme.colorScheme.secondary) },
    )
    if (!settings.isOn) return

    val resources = LocalResources.current
    val step = LongAudioResumeSettings.MIN_MINUTES_STEP
    val range = LongAudioResumeSettings.MIN_MINUTES_RANGE
    var minutesDraft by remember(settings.minMinutes) { mutableFloatStateOf(settings.minMinutes.toFloat()) }
    SliderSettingsItem(
        label = stringResource(R.string.long_audio_resume_min_length),
        value = minutesDraft,
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = (range.last - range.first) / step - 1,
        onValueChange = { minutesDraft = ((it / step).roundToInt() * step).toFloat() },
        onValueChangeFinished = { onMinMinutesChange(minutesDraft.roundToInt()) },
        valueText = { resources.getString(R.string.long_audio_resume_minutes, it.roundToInt()) },
    )
    ThemeSelectorItem(
        label = stringResource(R.string.long_audio_resume_rewind),
        description = stringResource(R.string.long_audio_resume_rewind_desc),
        options = LongAudioResumeSettings.REWIND_SECONDS_OPTIONS.associate { seconds ->
            seconds.toString() to if (seconds == 0) {
                stringResource(R.string.long_audio_resume_rewind_none)
            } else {
                stringResource(R.string.duration_seconds_medium, seconds)
            }
        },
        selectedKey = settings.rewindSeconds.toString(),
        onSelectionChanged = { onRewindSecondsChange(it.toInt()) },
        leadingIcon = { Icon(Icons.Rounded.FastRewind, null, tint = MaterialTheme.colorScheme.secondary) },
    )
}

@Composable
internal fun SurroundDownmixSettingItem(
    selected: SurroundDownmixLevel,
    onSelected: (SurroundDownmixLevel) -> Unit,
) {
    ThemeSelectorItem(
        label = stringResource(R.string.surround_downmix_title),
        description = stringResource(R.string.surround_downmix_desc),
        options = mapOf(
            SurroundDownmixLevel.CLIP_SAFE.storageKey to stringResource(R.string.surround_downmix_clip_safe),
            SurroundDownmixLevel.BALANCED.storageKey to stringResource(R.string.surround_downmix_balanced),
            SurroundDownmixLevel.FULL.storageKey to stringResource(R.string.surround_downmix_full),
        ),
        optionDescriptions = mapOf(
            SurroundDownmixLevel.CLIP_SAFE.storageKey to stringResource(R.string.surround_downmix_clip_safe_desc),
            SurroundDownmixLevel.BALANCED.storageKey to stringResource(R.string.surround_downmix_balanced_desc),
            SurroundDownmixLevel.FULL.storageKey to stringResource(R.string.surround_downmix_full_desc),
        ),
        selectedKey = selected.storageKey,
        onSelectionChanged = { onSelected(SurroundDownmixLevel.fromStorageKey(it)) },
        leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.secondary) },
    )
}

@Composable
internal fun LoudnessAnalysisSettingItems(
    uiState: SettingsUiState,
    settingsViewModel: SettingsViewModel,
    loudnessViewModel: LoudnessScanViewModel = hiltViewModel(),
) {
    SwitchSettingItem(
        title = stringResource(R.string.engine_loudness_analysis_title),
        subtitle = stringResource(R.string.engine_loudness_analysis_subtitle),
        checked = uiState.loudnessAnalysisEnabled,
        onCheckedChange = settingsViewModel::setLoudnessAnalysisEnabled,
        leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.secondary) },
    )
    AnimatedVisibility(visible = uiState.loudnessAnalysisEnabled) {
        LoudnessScanNowItem(loudnessViewModel)
    }
}

@Composable
private fun LoudnessScanNowItem(viewModel: LoudnessScanViewModel) {
    val running by viewModel.progress.collectAsStateWithLifecycle()
    val measuredCount by viewModel.measuredCount.collectAsStateWithLifecycle()
    val waitingForBattery by viewModel.isWaitingForBattery.collectAsStateWithLifecycle()
    val context = LocalContext.current

    if (running != null) {
        val current = running
        SettingsItem(
            title = stringResource(R.string.engine_loudness_scan_running_title),
            subtitle = pluralStringResource(
                R.plurals.engine_loudness_scan_running_subtitle,
                current?.total ?: 0,
                current?.done ?: 0,
                current?.total ?: 0,
            ),
            leadingIcon = { Icon(Icons.Rounded.Analytics, null, tint = MaterialTheme.colorScheme.secondary) },
            trailingIcon = {
                CircularProgressIndicator(
                    progress = { current?.fraction ?: 0f },
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                )
            },
            onClick = {},
        )
    } else {
        SettingsItem(
            title = stringResource(R.string.engine_loudness_scan_now_title),
            subtitle = if (waitingForBattery) {
                stringResource(R.string.engine_loudness_scan_waiting_battery)
            } else {
                pluralStringResource(R.plurals.engine_loudness_scan_now_subtitle, measuredCount, measuredCount)
            },
            leadingIcon = { Icon(Icons.Rounded.Analytics, null, tint = MaterialTheme.colorScheme.secondary) },
            onClick = {
                val started = viewModel.scanNow()
                Toast.makeText(
                    context,
                    context.getString(
                        if (started) R.string.engine_loudness_scan_started
                        else R.string.engine_loudness_scan_waiting_battery
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            },
        )
    }
}

@Composable
internal fun PlaybackExtrasSettingItems(
    uiState: SettingsUiState,
    settingsViewModel: SettingsViewModel,
) {
    SwitchSettingItem(
        title = stringResource(R.string.engine_skip_silence_title),
        subtitle = stringResource(R.string.engine_skip_silence_subtitle),
        checked = uiState.skipSilenceEnabled,
        onCheckedChange = settingsViewModel::setSkipSilenceEnabled,
        leadingIcon = { Icon(Icons.Rounded.FastForward, null, tint = MaterialTheme.colorScheme.secondary) },
    )
    val supported = remember { rhythmHapticsSupported() }
    SwitchSettingItem(
        title = stringResource(R.string.engine_rhythm_haptics_title),
        subtitle = stringResource(
            if (supported) R.string.engine_rhythm_haptics_subtitle
            else R.string.engine_rhythm_haptics_unsupported
        ),
        checked = supported && uiState.rhythmHapticsEnabled,
        onCheckedChange = settingsViewModel::setRhythmHapticsEnabled,
        enabled = supported,
        leadingIcon = { Icon(Icons.Rounded.Vibration, null, tint = MaterialTheme.colorScheme.secondary) },
    )
}

private fun contextHasBluetoothPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

private fun rhythmHapticsSupported(): Boolean = runCatching {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && HapticGenerator.isAvailable()
}.getOrDefault(false)

@Composable
internal fun BluetoothAutoPlaySettingItems(
    context: Context,
    uiState: SettingsUiState,
    settingsViewModel: SettingsViewModel,
) {
    val permissionMessage = stringResource(R.string.setcat_bluetooth_autoplay_permission_required)
    var hasPermission by remember { mutableStateOf(contextHasBluetoothPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted || contextHasBluetoothPermission(context)
        if (granted) {
            settingsViewModel.setBluetoothAutoPlay(true)
        } else {
            Toast.makeText(context, permissionMessage, Toast.LENGTH_LONG).show()
        }
    }
    val isOn = uiState.bluetoothAutoPlay && hasPermission
    SwitchSettingItem(
        title = stringResource(R.string.setcat_bluetooth_autoplay_title),
        subtitle = stringResource(R.string.setcat_bluetooth_autoplay_subtitle),
        checked = isOn,
        onCheckedChange = { enabled ->
            if (enabled && !hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                launcher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                settingsViewModel.setBluetoothAutoPlay(enabled)
            }
        },
        leadingIcon = { Icon(Icons.Rounded.Restore, null, tint = MaterialTheme.colorScheme.secondary) },
    )
    AnimatedVisibility(visible = isOn) {
        AutoPlaySourceSelector(
            label = stringResource(R.string.setcat_bluetooth_autoplay_source_title),
            description = stringResource(R.string.setcat_bluetooth_autoplay_source_description),
            selected = uiState.bluetoothAutoPlaySource,
            onSelected = settingsViewModel::setBluetoothAutoPlaySource,
            settingsViewModel = settingsViewModel,
        )
    }
}

@Composable
internal fun PlayMusicTileSettingItem(
    uiState: SettingsUiState,
    settingsViewModel: SettingsViewModel,
) {
    AutoPlaySourceSelector(
        label = stringResource(R.string.setcat_qs_tile_source_title),
        description = stringResource(R.string.setcat_qs_tile_hint),
        selected = uiState.qsTilePlaySource,
        onSelected = settingsViewModel::setQsTilePlaySource,
        settingsViewModel = settingsViewModel,
    )
}

@Composable
private fun AutoPlaySourceSelector(
    label: String,
    description: String,
    selected: AutoPlaySource,
    onSelected: (AutoPlaySource) -> Unit,
    settingsViewModel: SettingsViewModel,
) {
    val playlists by settingsViewModel.autoPlayPlaylistOptions.collectAsStateWithLifecycle()
    val options = linkedMapOf(
        AutoPlaySource.LastQueue.storageKey to stringResource(R.string.setcat_bluetooth_autoplay_source_last),
        AutoPlaySource.ShuffleAll.storageKey to stringResource(R.string.setcat_bluetooth_autoplay_source_shuffle),
    )
    playlists.forEach { playlist -> options[AutoPlaySource.Playlist(playlist.id).storageKey] = playlist.name }
    if (selected.storageKey !in options) {
        options[selected.storageKey] = stringResource(R.string.setcat_bluetooth_autoplay_source_missing)
    }
    ThemeSelectorItem(
        label = label,
        description = description,
        options = options,
        selectedKey = selected.storageKey,
        onSelectionChanged = { key -> onSelected(AutoPlaySource.fromStorageKey(key)) },
        leadingIcon = { Icon(Icons.Rounded.Restore, null, tint = MaterialTheme.colorScheme.secondary) },
    )
}

@Composable
internal fun FadeDurationSetting(
    label: String,
    durationMs: Int,
    onDurationChange: (Int) -> Unit,
) {
    val disabledLabel = stringResource(R.string.label_disabled)
    val resources = LocalResources.current
    var draft by remember(durationMs) { mutableStateOf(durationMs) }
    SliderSettingsItem(
        label = label,
        value = draft.toFloat(),
        valueRange = 0f..MAX_PLAY_PAUSE_FADE_DURATION_MS.toFloat(),
        steps = MAX_PLAY_PAUSE_FADE_DURATION_MS / 100 - 1,
        onValueChange = { draft = (it / 100f).roundToInt() * 100 },
        onValueChangeFinished = { onDurationChange(draft) },
        valueText = { value ->
            val roundedMs = value.roundToInt()
            if (roundedMs <= 0) disabledLabel
            else resources.getString(R.string.setcat_play_pause_fade_duration_value, roundedMs)
        },
    )
}

@Composable
internal fun AudioOutputModeSetting(
    selected: AudioOutputMode,
    onSelected: (AudioOutputMode) -> Unit,
) {
    val pcmFloatSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    val usbBitPerfectSupported = AudioOutputMode.isBitPerfectUsbAvailable(pcmFloatSupported = pcmFloatSupported)
    ThemeSelectorItem(
        label = stringResource(R.string.setcat_audio_output_mode_title),
        description = stringResource(R.string.setcat_audio_output_mode_description),
        options = linkedMapOf(
            AudioOutputMode.SYSTEM_DEFAULT.storageKey to stringResource(R.string.setcat_audio_output_mode_system_default),
            AudioOutputMode.DIRECT.storageKey to stringResource(R.string.setcat_audio_output_mode_direct),
            AudioOutputMode.PCM_FLOAT.storageKey to stringResource(R.string.setcat_audio_output_mode_pcm_float),
            AudioOutputMode.BIT_PERFECT_USB.storageKey to stringResource(R.string.setcat_audio_output_mode_bit_perfect_usb),
        ),
        optionDescriptions = mapOf(
            AudioOutputMode.SYSTEM_DEFAULT.storageKey to stringResource(R.string.setcat_audio_output_mode_system_default_description),
            AudioOutputMode.DIRECT.storageKey to stringResource(R.string.setcat_audio_output_mode_direct_description),
            AudioOutputMode.PCM_FLOAT.storageKey to if (pcmFloatSupported) {
                stringResource(R.string.setcat_audio_output_mode_pcm_float_description)
            } else {
                stringResource(R.string.setcat_audio_output_mode_pcm_float_unsupported)
            },
            AudioOutputMode.BIT_PERFECT_USB.storageKey to if (usbBitPerfectSupported) {
                stringResource(R.string.setcat_audio_output_mode_bit_perfect_usb_description)
            } else {
                stringResource(R.string.setcat_audio_output_mode_bit_perfect_usb_unsupported)
            },
        ),
        disabledOptionKeys = buildSet {
            if (!pcmFloatSupported) add(AudioOutputMode.PCM_FLOAT.storageKey)
            if (!usbBitPerfectSupported) add(AudioOutputMode.BIT_PERFECT_USB.storageKey)
        },
        selectedKey = selected.storageKey,
        onSelectionChanged = { key -> onSelected(AudioOutputMode.fromStorageKey(key)) },
        leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.secondary) },
    )
}

internal fun shuffleModeName(mode: ShuffleMode): String = when (mode) {
    ShuffleMode.CURRENT_QUEUE -> "Current queue"
    ShuffleMode.WHOLE_LIBRARY -> "Whole library"
}

@Composable
internal fun PlaybackSpeedControls(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showInput by rememberSaveable { mutableStateOf(false) }
    var input by remember { mutableStateOf(speed.toString()) }
    val normalized = (speed.coerceIn(0.5f, 2f) * 100f).roundToInt() / 100f
    fun commit(value: Float) = onSpeedChange((value.coerceIn(0.5f, 2f) * 100f).roundToInt() / 100f)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.setcat_playback_speed),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { input = normalized.toString(); showInput = true }) {
                Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("${"%.2f".format(normalized).trimEnd('0').trimEnd('.')}×", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            FilledTonalIconButton(
                onClick = { commit(normalized - 0.05f) },
                enabled = normalized > 0.5f,
            ) { Icon(Icons.Rounded.Remove, stringResource(R.string.playback_speed_decrease)) }
            Slider(
                value = normalized,
                onValueChange = { commit(it) },
                valueRange = 0.5f..2f,
                modifier = Modifier.weight(1f),
            )
            FilledTonalIconButton(
                onClick = { commit(normalized + 0.05f) },
                enabled = normalized < 2f,
            ) { Icon(Icons.Rounded.Add, stringResource(R.string.playback_speed_increase)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { preset ->
                FilterChip(
                    selected = kotlin.math.abs(normalized - preset) < 0.005f,
                    onClick = { commit(preset) },
                    label = { Text("${"%.2f".format(preset).trimEnd('0').trimEnd('.')}×") },
                )
            }
        }
        Text(
            text = stringResource(R.string.playback_speed_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showInput) {
        Dialog(
            onDismissRequest = { showInput = false },
            properties = DialogProperties(usePlatformDefaultWidth = true),
        ) {
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.playback_speed_custom_title), style = MaterialTheme.typography.headlineSmall)
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text(stringResource(R.string.playback_speed_custom_field_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.playback_speed_custom_supporting, "0.50", "2.00"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { showInput = false }) { Text(stringResource(R.string.cancel)) }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            input.trim().replace(',', '.').toFloatOrNull()?.let { value ->
                                if (value in 0.5f..2f) {
                                    commit(value)
                                    showInput = false
                                }
                            }
                        }) { Text(stringResource(R.string.action_done)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShuffleModePickerSheet(
    selected: ShuffleMode,
    onSelect: (ShuffleMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AppBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.shuffle_mode_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
            ShuffleMode.entries.forEach { mode ->
                val picked = mode == selected
                Surface(
                    onClick = { onSelect(mode); onDismiss() },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                    color = if (picked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(
                                    if (mode == ShuffleMode.CURRENT_QUEUE) R.string.shuffle_mode_current_queue
                                    else R.string.shuffle_mode_library
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            RadioButton(selected = picked, onClick = null)
                        }
                        Text(
                            text = stringResource(
                                if (mode == ShuffleMode.CURRENT_QUEUE) R.string.shuffle_mode_current_queue_description
                                else R.string.shuffle_mode_library_description
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.shuffle_mode_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}
