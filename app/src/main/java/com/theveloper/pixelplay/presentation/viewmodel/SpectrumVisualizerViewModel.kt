package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.preferences.VisualizerPreferences
import com.theveloper.pixelplay.data.preferences.VisualizerPreferencesRepository
import com.theveloper.pixelplay.data.preferences.VisualizerStyle
import com.theveloper.pixelplay.data.service.visualizer.AudioVisualizer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SpectrumVisualizerViewModel @Inject constructor(
    private val preferencesRepository: VisualizerPreferencesRepository,
    audioVisualizer: AudioVisualizer,
) : ViewModel() {
    val levels: StateFlow<FloatArray> = audioVisualizer.levels

    val preferences: StateFlow<VisualizerPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, VisualizerPreferences())

    fun setStyle(style: VisualizerStyle) {
        viewModelScope.launch { preferencesRepository.setStyle(style) }
    }

    fun setReactivityPercent(percent: Int) {
        viewModelScope.launch { preferencesRepository.setReactivityPercent(percent) }
    }

    fun setShowCover(show: Boolean) {
        viewModelScope.launch { preferencesRepository.setShowCover(show) }
    }

    fun setShowTitle(show: Boolean) {
        viewModelScope.launch { preferencesRepository.setShowTitle(show) }
    }

    fun setReactToBeat(react: Boolean) {
        viewModelScope.launch { preferencesRepository.setReactToBeat(react) }
    }
}
