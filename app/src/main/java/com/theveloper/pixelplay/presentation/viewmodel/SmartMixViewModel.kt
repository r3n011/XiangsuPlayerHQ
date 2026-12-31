package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Screen access to the shared [SmartMixStateHolder]. */
@HiltViewModel
class SmartMixViewModel @Inject constructor(
    private val holder: SmartMixStateHolder,
) : ViewModel() {
    val target = holder.target
    val isGenerating = holder.isGenerating
    val error = holder.error
    val mixPreview = holder.mixPreview
    val mixActionInProgress = holder.mixActionInProgress
    val mixSuggestions = holder.mixSuggestions
    val messages = holder.messages

    fun open() = holder.open()
    fun dismiss() = holder.dismiss()
    fun editMixRequest() = holder.editMixRequest()
    fun clearError() = holder.clearError()
    fun generate(prompt: String, maxSongs: Int) = holder.generate(prompt, maxSongs)
    fun saveMixPreview(name: String) = holder.saveMixPreview(name)
    fun mixPreviewForPlayback(): MixPreview? = holder.mixPreviewForPlayback()
    fun applyMixPreviewForToday() = holder.applyMixPreviewForToday()

    fun clearHistory(onCleared: () -> Unit) {
        viewModelScope.launch { onCleared() }
    }
}
