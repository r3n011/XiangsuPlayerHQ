package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.equalizer.EqualizerPreset
import com.theveloper.pixelplay.data.preferences.EqualizerPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlaylistEqViewModel @Inject constructor(
    private val equalizerPreferencesRepository: EqualizerPreferencesRepository,
) : ViewModel() {
    val availablePresets: StateFlow<ImmutableList<EqualizerPreset>> =
        equalizerPreferencesRepository.presetOptionsFlow
            .map { it.toImmutableList() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EqualizerPreset.ALL_PRESETS.toImmutableList())

    val presetNames: StateFlow<Map<String, String>> =
        equalizerPreferencesRepository.playlistEqAssignmentsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setPlaylistPreset(playlistId: String, presetName: String?) {
        viewModelScope.launch {
            equalizerPreferencesRepository.setPlaylistEqPreset(playlistId, presetName)
        }
    }
}
