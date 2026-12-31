package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import com.theveloper.pixelplay.data.service.visualizer.AudioVisualizer
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel

/** Exposes the live 25-band FFT from the local audio visualizer to the spectrum UI. */
@HiltViewModel
class SpectrumVisualizerViewModel @Inject constructor(
    audioVisualizer: AudioVisualizer,
) : ViewModel() {
    val levels: StateFlow<FloatArray> = audioVisualizer.levels
}
