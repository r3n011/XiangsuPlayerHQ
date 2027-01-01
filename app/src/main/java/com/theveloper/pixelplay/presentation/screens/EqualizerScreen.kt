@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.theveloper.pixelplay.presentation.screens

import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.equalizer.EqualizerPreset
import com.theveloper.pixelplay.presentation.components.MiniPlayerHeight
import com.theveloper.pixelplay.presentation.components.PixelAlertDialog
import com.theveloper.pixelplay.presentation.components.autoeq.AutoEQPresetPickerBottomSheet
import com.theveloper.pixelplay.presentation.components.autoeq.DeviceConfigurationBottomSheet
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import com.theveloper.pixelplay.presentation.equalizer.AdvancedEffect
import com.theveloper.pixelplay.presentation.equalizer.BandListSheet
import com.theveloper.pixelplay.presentation.equalizer.CurveCard
import com.theveloper.pixelplay.presentation.equalizer.EqSliderSettingsItem
import com.theveloper.pixelplay.presentation.equalizer.EqSwitchSettingItem
import com.theveloper.pixelplay.presentation.equalizer.EqualizerSettingsGroup
import com.theveloper.pixelplay.presentation.equalizer.EqualizerUiState
import com.theveloper.pixelplay.presentation.equalizer.ExpressiveBackButton
import com.theveloper.pixelplay.presentation.equalizer.PresetsSheet
import com.theveloper.pixelplay.presentation.equalizer.SegmentedRowGap
import com.theveloper.pixelplay.presentation.equalizer.SoundState
import com.theveloper.pixelplay.presentation.equalizer.label
import com.theveloper.pixelplay.presentation.equalizer.pressMorphClip
import com.theveloper.pixelplay.ui.theme.GoogleSansRounded
import com.theveloper.pixelplay.presentation.viewmodel.AutoEqViewModel
import com.theveloper.pixelplay.presentation.viewmodel.EqualizerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.EqualizerUiState as VmEqualizerUiState
import kotlin.math.roundToInt

private enum class OpenSheet { PRESETS, BANDS, ADVANCED }

/**
 * Upstream-style equalizer: one curve with its presets and the enable switch, with rarer
 * controls (AutoEQ, surround/crossfeed, loudness, virtualizer, volume) in the advanced sheet.
 */
@Composable
fun EqualizerScreen(
    navController: NavController,
    playerViewModel: PlayerViewModel = hiltViewModel(),
    equalizerViewModel: EqualizerViewModel = hiltViewModel(),
    autoEqViewModel: AutoEqViewModel = hiltViewModel(),
) {
    val vmState by equalizerViewModel.uiState.collectAsStateWithLifecycle()
    val crossfeedEnabled by equalizerViewModel.crossfeedEnabled.collectAsStateWithLifecycle()
    val crossfeedLevel by equalizerViewModel.crossfeedLevel.collectAsStateWithLifecycle()
    val crossfeedMode by equalizerViewModel.crossfeedMode.collectAsStateWithLifecycle()
    val systemVolume by equalizerViewModel.systemVolume.collectAsStateWithLifecycle()
    val currentAutoEQProfile by autoEqViewModel.autoEQProfile.collectAsStateWithLifecycle()

    val levels = remember { derivedStateOf { vmState.bandLevels } }
    val autoEqActive = currentAutoEQProfile.isNotBlank() && currentAutoEQProfile != "None"
    val state = remember(vmState, crossfeedEnabled, autoEqActive) {
        vmState.toScreenState(crossfeedEnabled, autoEqActive)
    }

    var openSheet by rememberSaveable { mutableStateOf<OpenSheet?>(null) }
    var isNaming by rememberSaveable { mutableStateOf(false) }
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAutoEQSelector by remember { mutableStateOf(false) }
    var showDeviceConfiguration by remember { mutableStateOf(false) }
    var showAdvancedAudio by rememberSaveable { mutableStateOf(false) }
    var showHeadphoneCorrection by rememberSaveable { mutableStateOf(false) }
    var showDeviceEq by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(equalizerViewModel) {
        onPauseOrDispose {
            equalizerViewModel.setComparing(false)
        }
    }

    if (!showAdvancedAudio && !showHeadphoneCorrection && !showDeviceEq) {
    Box(Modifier.fillMaxSize()) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_category_equalizer_title),
                        fontFamily = GoogleSansRounded,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    ExpressiveBackButton(
                        onClick = { navController.popBackStack() },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(
                    top = 8.dp,
                    bottom = MiniPlayerHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
                ),
        ) {
            EqualizerSettingsGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                EqSwitchSettingItem(
                    title = stringResource(R.string.settings_category_equalizer_title),
                    subtitle = null,
                    checked = state.sound.isOn,
                    onCheckedChange = equalizerViewModel::setEnabled,
                )
                Spacer(Modifier.height(SegmentedRowGap))
                CurveCard(
                    state = state,
                    levels = levels,
                    onOpenPresets = { openSheet = OpenSheet.PRESETS },
                    onSaveAs = { isNaming = true },
                    onUpdate = equalizerViewModel::updateEditedPreset,
                    onOpenBands = { openSheet = OpenSheet.BANDS },
                    onUsePersonalSettings = {},
                    viewModel = equalizerViewModel,
                )
            }
            Spacer(Modifier.height(12.dp))
            PresetChips(
                state = state,
                onSelect = equalizerViewModel::selectPreset,
                onSelectCustom = equalizerViewModel::selectCustom,
            )
            Spacer(Modifier.height(12.dp))
            EqualizerSettingsGroup(modifier = Modifier.padding(horizontal = 16.dp)) {
                BassBoostRow(
                    vmState = vmState,
                    onStrengthChange = { strength ->
                        if (strength > 0 && !vmState.bassBoostEnabled) equalizerViewModel.setBassBoostEnabled(true)
                        if (strength == 0 && vmState.bassBoostEnabled) equalizerViewModel.setBassBoostEnabled(false)
                        equalizerViewModel.setBassBoostStrength(strength)
                    },
                )
                Spacer(Modifier.height(SegmentedRowGap))
                AdvancedAudioRow(
                    active = state.sound.advanced,
                    onClick = { showAdvancedAudio = true },
                )
                Spacer(Modifier.height(SegmentedRowGap))
                DeviceEqRow(onClick = { showDeviceEq = true })
            }
        }
    }

    when (openSheet) {
        OpenSheet.PRESETS -> PresetsSheet(
            state = state,
            onSelect = equalizerViewModel::selectPreset,
            onPinnedOrderChange = equalizerViewModel::updatePinnedPresetsOrder,
            onPinnedChange = { id, _ -> equalizerViewModel.togglePinPreset(id) },
            onRename = { preset -> renamingId = preset.name },
            onDelete = { preset -> deletingId = preset.name },
            onDismiss = { openSheet = null },
        )
        OpenSheet.BANDS -> BandListSheet(
            levels = levels,
            onBandChange = equalizerViewModel::setBand,
            onBandChangeFinished = equalizerViewModel::endGesture,
            onDismiss = { openSheet = null },
        )
        OpenSheet.ADVANCED, null -> Unit
    }
    }
    }

    if (showAutoEQSelector) {
        AutoEQPresetPickerBottomSheet(
            autoEqViewModel = autoEqViewModel,
            currentProfileName = currentAutoEQProfile,
            onDismissRequest = { showAutoEQSelector = false },
            onProfileSelected = { profile ->
                autoEqViewModel.applyAutoEQProfile(profile)
                showAutoEQSelector = false
            },
        )
    }
    if (showDeviceConfiguration) {
        DeviceConfigurationBottomSheet(
            autoEqViewModel = autoEqViewModel,
            onDismiss = { showDeviceConfiguration = false },
        )
    }
    if (isNaming) {
        com.theveloper.pixelplay.presentation.equalizer.EqSavePresetDialog(
            isNameTaken = { name -> state.savedPresets.any { it.displayName.equals(name, ignoreCase = true) } },
            onDismiss = { isNaming = false },
            onSave = { equalizerViewModel.saveAs(it) },
        )
    }
    renamingId?.let { id -> state.savedPresets.find { it.name == id } }?.let { preset ->
        com.theveloper.pixelplay.presentation.equalizer.EqRenamePresetDialog(
            currentName = preset.displayNameRes?.let { stringResource(it) } ?: preset.displayName,
            isNameTaken = { name ->
                state.savedPresets.any { it.name != preset.name && it.displayName.equals(name, ignoreCase = true) }
            },
            onDismiss = { renamingId = null },
            onRename = { equalizerViewModel.renamePreset(preset.name, it) },
        )
    }
    deletingId?.let { id -> state.savedPresets.find { it.name == id } }?.let { preset ->
        com.theveloper.pixelplay.presentation.equalizer.EqDeletePresetDialog(
            name = preset.displayName,
            onDismiss = { deletingId = null },
            onDelete = { equalizerViewModel.deletePreset(preset.name) },
        )
    }
    if (showAdvancedAudio) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            com.theveloper.pixelplay.presentation.equalizer.AdvancedAudioScreen(
                onBack = { showAdvancedAudio = false },
                onOpenHeadphoneCorrection = { showHeadphoneCorrection = true },
            )
        }
    }
    if (showHeadphoneCorrection) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            com.theveloper.pixelplay.presentation.equalizer.HeadphoneCorrectionScreen(
                onBack = { showHeadphoneCorrection = false },
            )
        }
    }
    if (showDeviceEq) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            DeviceEqScreen(onBack = { showDeviceEq = false })
        }
    }

}

private fun VmEqualizerUiState.toScreenState(crossfeedEnabled: Boolean, autoEqActive: Boolean): EqualizerUiState {
    val activeId = when {
        currentPreset.name == "custom" && currentPreset.isCustom -> EqualizerPreset.CUSTOM_ID
        else -> currentPreset.name
    }
    val effectiveBass = if (bassBoostEnabled) bassBoostStrength.roundToInt() else 0
    val advanced = buildList {
        if (autoEqActive) add(AdvancedEffect.HEADPHONE_CORRECTION)
        if (virtualizerEnabled && virtualizerStrength > 0f) add(AdvancedEffect.VIRTUALIZER)
        if (loudnessEnhancerEnabled && loudnessEnhancerStrength > 0f) add(AdvancedEffect.LOUDNESS)
        if (crossfeedEnabled) add(AdvancedEffect.CROSSFEED)
    }
    val anyEffect = isEnabled || advanced.isNotEmpty()
    return EqualizerUiState(
        sound = SoundState(
            isOn = isEnabled,
            isUnchanged = bandLevels.all { it == 0 } && effectiveBass == 0 && advanced.isEmpty(),
            isComparing = isComparing,
            anyEffectOn = anyEffect,
            advanced = advanced,
        ),
        activePresetId = activeId,
        editingPresetId = editingPresetName,
        canUndo = canUndo,
        hasCustomCurve = bandLevels.any { it != 0 },
        savedPresets = customPresets,
        pinnedPresetIds = pinnedPresetsNames,
    )
}

@Composable
private fun PresetChips(
    state: EqualizerUiState,
    onSelect: (EqualizerPreset) -> Unit,
    onSelectCustom: () -> Unit,
) {
    val showsCustom = state.hasCustomCurve || state.isCustomActive
    val listState = rememberLazyListState()
    val leading = if (showsCustom) 1 else 0
    val selectedIndex = when {
        state.isCustomActive -> 0
        else -> state.chipPresets.indexOfFirst { it.name == state.activePresetId }
            .takeIf { it >= 0 }
            ?.let { it + leading }
    }
    LaunchedEffect(state.activePresetId, selectedIndex) {
        if (selectedIndex == null) return@LaunchedEffect
        withFrameNanos {}
        val layout = listState.layoutInfo
        val isVisible = layout.visibleItemsInfo.any {
            it.index == selectedIndex && it.offset >= 0 &&
                it.offset + it.size <= layout.viewportEndOffset - layout.afterContentPadding
        }
        if (!isVisible) listState.animateScrollToItem(selectedIndex)
    }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (showsCustom) {
            item(key = EqualizerPreset.CUSTOM_ID, contentType = "chip") {
                PresetChip(
                    label = stringResource(R.string.eq_preset_custom),
                    selected = state.isCustomActive,
                    onClick = onSelectCustom,
                )
            }
        }
        items(state.chipPresets, key = { it.name }, contentType = { "chip" }) { preset ->
            PresetChip(
                label = preset.label(),
                selected = preset.name == state.activePresetId,
                onClick = { onSelect(preset) },
            )
        }
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontWeight = if (selected) FontWeight.Bold else null) },
        shape = if (selected) CircleShape else FilterChipDefaults.shape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@Composable
private fun BassBoostRow(vmState: VmEqualizerUiState, onStrengthChange: (Int) -> Unit) {
    val strength by remember(vmState.bassBoostStrength, vmState.bassBoostEnabled) {
        derivedStateOf { if (vmState.bassBoostEnabled) vmState.bassBoostStrength.roundToInt() else 0 }
    }
    val off = stringResource(R.string.label_off)
    val db = stringResource(
        R.string.audio_value_db,
        com.theveloper.pixelplay.presentation.equalizer.signedDb(
            (strength / 1000.0 * 12.0).roundToInt().coerceAtLeast(1)
        ),
    )
    EqSliderSettingsItem(
        label = stringResource(R.string.presentation_batch_d_eq_bass_boost),
        value = strength.toFloat(),
        valueRange = 0f..1000f,
        steps = 0,
        onValueChange = { onStrengthChange(it.roundToInt()) },
        valueText = { if (it == 0f) off else db },
    )
}

@Composable
private fun AdvancedAudioRow(
    active: List<AdvancedEffect>,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val subtitle = if (active.isEmpty()) {
        stringResource(R.string.advanced_audio_entry_subtitle)
    } else {
        val names = active.map { stringResource(it.labelRes) }
        stringResource(R.string.eq_advanced_active, names.joinToString())
    }
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainer,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .pressMorphClip(interactionSource),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = stringResource(R.string.advanced_audio_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceEqRow(onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainer,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .pressMorphClip(interactionSource),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.device_eq_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.device_eq_entry_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AdvancedAudioSheet(
    vmState: VmEqualizerUiState,
    crossfeedEnabled: Boolean,
    crossfeedLevel: Float,
    crossfeedMode: com.theveloper.pixelplay.data.service.audioengine.CrossfeedMode,
    systemVolume: Float,
    autoEqProfile: String,
    onCrossfeedEnabledChange: (Boolean) -> Unit,
    onCrossfeedLevelChange: (Float) -> Unit,
    onCrossfeedModeChange: (com.theveloper.pixelplay.data.service.audioengine.CrossfeedMode) -> Unit,
    onSystemVolumeChange: (Float) -> Unit,
    onVirtualizerEnabledChange: (Boolean) -> Unit,
    onVirtualizerStrengthChange: (Float) -> Unit,
    onLoudnessEnabledChange: (Boolean) -> Unit,
    onLoudnessStrengthChange: (Float) -> Unit,
    onOpenAutoEQ: () -> Unit,
    onOpenDeviceConfig: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.advanced_audio_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
            Surface(
                onClick = onOpenAutoEQ,
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(16.dp),
                ) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.equalizerscreen_autoeq_profiles), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = autoEqProfile.ifBlank { "None" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }
            Surface(
                onClick = onOpenDeviceConfig,
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(16.dp),
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = stringResource(R.string.eq_manage_device),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }
            AdvancedSwitchRow(
                title = stringResource(R.string.crossfeed_title),
                checked = crossfeedEnabled,
                onCheckedChange = onCrossfeedEnabledChange,
            )
            if (crossfeedEnabled) {
                AdvancedSliderRow(
                    title = stringResource(R.string.crossfeed_title),
                    value = crossfeedLevel,
                    range = 0f..1f,
                    valueText = { "${(it * 100).roundToInt()}%" },
                    onValueChange = onCrossfeedLevelChange,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    com.theveloper.pixelplay.data.service.audioengine.CrossfeedMode.entries.forEach { mode ->
                        FilterChip(
                            selected = mode == crossfeedMode,
                            onClick = { onCrossfeedModeChange(mode) },
                            label = { Text(mode.name) },
                        )
                    }
                }
            }
            AdvancedSwitchRow(
                title = stringResource(R.string.equalizer_virtualizer),
                checked = vmState.virtualizerEnabled,
                enabled = vmState.isVirtualizerSupported,
                onCheckedChange = onVirtualizerEnabledChange,
            )
            if (vmState.virtualizerEnabled && vmState.isVirtualizerSupported) {
                AdvancedSliderRow(
                    title = stringResource(R.string.equalizer_virtualizer),
                    value = vmState.virtualizerStrength,
                    range = 0f..1000f,
                    valueText = { "${(it / 10f).roundToInt()}%" },
                    onValueChange = onVirtualizerStrengthChange,
                )
            }
            AdvancedSwitchRow(
                title = stringResource(R.string.equalizer_loudness),
                checked = vmState.loudnessEnhancerEnabled,
                enabled = vmState.isLoudnessEnhancerSupported,
                onCheckedChange = onLoudnessEnabledChange,
            )
            if (vmState.loudnessEnhancerEnabled && vmState.isLoudnessEnhancerSupported) {
                AdvancedSliderRow(
                    title = stringResource(R.string.equalizer_loudness),
                    value = vmState.loudnessEnhancerStrength,
                    range = 0f..1000f,
                    valueText = { "${(it / 10f).roundToInt()}%" },
                    onValueChange = onLoudnessStrengthChange,
                )
            }
            AdvancedSliderRow(
                title = stringResource(R.string.equalizer_volume),
                value = systemVolume,
                range = 0f..1f,
                valueText = { "${(it * 100).roundToInt()}%" },
                onValueChange = onSystemVolumeChange,
            )
        }
    }
}

@Composable
private fun AdvancedSwitchRow(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(24.dp),
        onClick = { if (enabled) onCheckedChange(!checked) },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    }
}

@Composable
private fun AdvancedSliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: (Float) -> String,
    onValueChange: (Float) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(valueText(value), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
