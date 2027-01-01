package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.equalizer.AudioDeviceEqManager
import com.theveloper.pixelplay.data.equalizer.AudioDeviceEqProfile
import com.theveloper.pixelplay.data.equalizer.EqualizerPreset
import com.theveloper.pixelplay.data.preferences.EqualizerPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DeviceEqViewModel @Inject constructor(
    private val manager: AudioDeviceEqManager,
    private val repository: EqualizerPreferencesRepository,
) : ViewModel() {

    val activeDeviceKey: StateFlow<String> = manager.activeDeviceKey
    val activeDeviceName: StateFlow<String> = manager.activeDeviceName

    val profiles: StateFlow<List<AudioDeviceEqProfile>> = repository.deviceEqProfilesFlow
        .map { stored ->
            val noDevice = stored.firstOrNull { it.isNoDevice } ?: AudioDeviceEqProfile.noDevice()
            val devices = stored
                .filterNot { it.isNoDevice }
                .sortedByDescending { it.lastConnectedAt }
            listOf(noDevice) + devices
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            listOf(AudioDeviceEqProfile.noDevice()),
        )

    val presets: StateFlow<List<EqualizerPreset>> = repository.presetOptionsFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            EqualizerPreset.ALL_PRESETS,
        )

    init {
        manager.start()
        manager.refreshConnectedDevices()
    }

    /** Forces a device rescan when the Device EQ screen becomes visible. */
    fun refresh() {
        manager.start()
        manager.refreshConnectedDevices()
    }

    fun setPreset(profile: AudioDeviceEqProfile, presetName: String?) {
        viewModelScope.launch {
            repository.setDeviceEqPreset(profile, presetName)
            manager.refreshForAssignmentChange()
        }
    }

    fun setAutoSwitch(profile: AudioDeviceEqProfile, enabled: Boolean) {
        viewModelScope.launch {
            repository.setDeviceEqAutoSwitch(profile.key, enabled)
            if (enabled) manager.refreshForAssignmentChange()
        }
    }

    fun deleteProfile(profile: AudioDeviceEqProfile) {
        if (profile.isNoDevice) return
        viewModelScope.launch {
            repository.deleteDeviceEqProfile(profile.key)
        }
    }
}
