package com.theveloper.pixelplay.presentation.transition

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.service.transition.TransitionPreferences
import com.theveloper.pixelplay.data.service.transition.TransitionToggle
import com.theveloper.pixelplay.presentation.screens.SettingsSubsection
import com.theveloper.pixelplay.presentation.screens.SwitchSettingItem

/** 智能过渡设置页：状态、模式、时长与 12 个混音开关。 */
@Composable
fun TransitionSettingsScreen(
    viewModel: TransitionSettingsViewModel = hiltViewModel(),
    onBackClick: () -> Unit,
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            Surface(color = scheme.background) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledIconButton(
                        onClick = onBackClick,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = scheme.surfaceContainerLow,
                            contentColor = scheme.onSurface,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.transition_back),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.transition_settings_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusCard(preferences)

            SettingsSubsection(title = stringResource(R.string.transition_enable_section)) {
                SwitchSettingItem(
                    title = stringResource(R.string.transition_enable_title),
                    subtitle = stringResource(R.string.transition_enable_subtitle),
                    checked = preferences.enabled,
                    onCheckedChange = { enabled ->
                        viewModel.setMode(
                            if (enabled) {
                                TransitionPreferences.MODE_SMART
                            } else {
                                TransitionPreferences.MODE_OFF
                            },
                        )
                    },
                )
                SwitchSettingItem(
                    title = stringResource(R.string.transition_haptics_title),
                    subtitle = stringResource(R.string.transition_haptics_subtitle),
                    checked = preferences.transitionHaptics,
                    onCheckedChange = viewModel::setTransitionHaptics,
                )
            }

            ModeSection(
                preferences = preferences,
                onModeChange = viewModel::setMode,
                onDurationChange = viewModel::setDurationSeconds,
            )

            SettingsSubsection(title = stringResource(R.string.transition_mixing_section)) {
                ToggleItem(TransitionToggle.BASS_SWAP, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.LOUDNESS_MATCH, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.LIMITER, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.BEAT_SYNC, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.SPECTRAL_BLEND, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.VOICE_HOLD, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.VOCAL_DUCK, preferences, viewModel::setToggle)
            }

            SettingsSubsection(title = stringResource(R.string.transition_effects_section)) {
                ToggleItem(TransitionToggle.DJ_FX, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.BEAT_REPEAT, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.ECHO_OUT, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.FILTER_SWEEP, preferences, viewModel::setToggle)
                ToggleItem(TransitionToggle.DSP_ENABLED, preferences, viewModel::setToggle)
            }

            Text(
                text = stringResource(R.string.transition_footer),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Spacer(
                modifier = Modifier.height(
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 8.dp,
                ),
            )
        }
    }
}

@Composable
private fun StatusCard(preferences: TransitionPreferences) {
    val scheme = MaterialTheme.colorScheme
    val modeName = modeLabel(preferences.mode)
    val enabledCount = TransitionToggle.entries.count { preferences.isToggleOn(it) }
    val status = if (preferences.enabled) {
        stringResource(R.string.transition_status_summary, modeName, enabledCount)
    } else {
        stringResource(R.string.transition_status_disabled)
    }
    val accent = if (preferences.enabled) scheme.primary else scheme.onSurfaceVariant

    Surface(
        color = scheme.surfaceContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(accent.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapVert,
                    contentDescription = null,
                    tint = accent,
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.transition_settings_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            StatusChip(
                text = stringResource(
                    if (preferences.enabled) R.string.transition_status_enabled else R.string.transition_status_disabled,
                ),
                color = accent,
            )
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun ModeSection(
    preferences: TransitionPreferences,
    onModeChange: (Int) -> Unit,
    onDurationChange: (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val modes = listOf(
        TransitionPreferences.MODE_OFF to stringResource(R.string.transition_mode_off),
        TransitionPreferences.MODE_FIXED to stringResource(R.string.transition_mode_fixed),
        TransitionPreferences.MODE_SMART to stringResource(R.string.transition_mode_smart),
    )
    var durationDraft by remember(preferences.durationSeconds) {
        mutableFloatStateOf(preferences.durationSeconds)
    }

    SettingsSubsection(title = stringResource(R.string.transition_mode_section)) {
        Surface(
            color = scheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = preferences.mode == mode,
                            onClick = { onModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                            label = { Text(text = label) },
                        )
                    }
                }

                if (preferences.mode == TransitionPreferences.MODE_FIXED) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.transition_duration),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.transition_duration_value, durationDraft),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.primary,
                        )
                    }
                    Slider(
                        value = durationDraft,
                        onValueChange = { durationDraft = it },
                        onValueChangeFinished = { onDurationChange(durationDraft) },
                        valueRange = TransitionPreferences.MIN_DURATION_SECONDS..TransitionPreferences.MAX_DURATION_SECONDS,
                        steps = 35,
                    )
                }

                Text(
                    text = stringResource(R.string.transition_mode_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ToggleItem(
    toggle: TransitionToggle,
    preferences: TransitionPreferences,
    onToggle: (TransitionToggle, Boolean) -> Unit,
) {
    SwitchSettingItem(
        title = stringResource(toggleTitle(toggle)),
        subtitle = stringResource(toggleSubtitle(toggle)),
        checked = preferences.isToggleOn(toggle),
        onCheckedChange = { onToggle(toggle, it) },
    )
}

@Composable
private fun modeLabel(mode: Int): String = stringResource(
    when (mode) {
        TransitionPreferences.MODE_OFF -> R.string.transition_mode_off
        TransitionPreferences.MODE_FIXED -> R.string.transition_mode_fixed
        else -> R.string.transition_mode_smart
    },
)

private fun toggleTitle(toggle: TransitionToggle): Int = when (toggle) {
    TransitionToggle.BASS_SWAP -> R.string.transition_bass_swap_title
    TransitionToggle.LOUDNESS_MATCH -> R.string.transition_loudness_match_title
    TransitionToggle.LIMITER -> R.string.transition_limiter_title
    TransitionToggle.BEAT_SYNC -> R.string.transition_beat_sync_title
    TransitionToggle.SPECTRAL_BLEND -> R.string.transition_spectral_blend_title
    TransitionToggle.VOICE_HOLD -> R.string.transition_voice_hold_title
    TransitionToggle.VOCAL_DUCK -> R.string.transition_vocal_duck_title
    TransitionToggle.DJ_FX -> R.string.transition_dj_fx_title
    TransitionToggle.BEAT_REPEAT -> R.string.transition_beat_repeat_title
    TransitionToggle.ECHO_OUT -> R.string.transition_echo_out_title
    TransitionToggle.FILTER_SWEEP -> R.string.transition_filter_sweep_title
    TransitionToggle.DSP_ENABLED -> R.string.transition_dsp_title
}

private fun toggleSubtitle(toggle: TransitionToggle): Int = when (toggle) {
    TransitionToggle.BASS_SWAP -> R.string.transition_bass_swap_subtitle
    TransitionToggle.LOUDNESS_MATCH -> R.string.transition_loudness_match_subtitle
    TransitionToggle.LIMITER -> R.string.transition_limiter_subtitle
    TransitionToggle.BEAT_SYNC -> R.string.transition_beat_sync_subtitle
    TransitionToggle.SPECTRAL_BLEND -> R.string.transition_spectral_blend_subtitle
    TransitionToggle.VOICE_HOLD -> R.string.transition_voice_hold_subtitle
    TransitionToggle.VOCAL_DUCK -> R.string.transition_vocal_duck_subtitle
    TransitionToggle.DJ_FX -> R.string.transition_dj_fx_subtitle
    TransitionToggle.BEAT_REPEAT -> R.string.transition_beat_repeat_subtitle
    TransitionToggle.ECHO_OUT -> R.string.transition_echo_out_subtitle
    TransitionToggle.FILTER_SWEEP -> R.string.transition_filter_sweep_subtitle
    TransitionToggle.DSP_ENABLED -> R.string.transition_dsp_subtitle
}
