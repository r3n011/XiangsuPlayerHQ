package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.playlist.nlp.MixReason
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/** Compatibility ViewModel for the upstream collection radio entry points. */
@HiltViewModel
class KeepPlayingViewModel @Inject constructor() : ViewModel() {
    private val _addedMediaIds = MutableStateFlow<Set<String>>(emptySet())
    val addedMediaIds: StateFlow<Set<String>> = _addedMediaIds.asStateFlow()

    fun reasonsFor(songId: String): List<MixReason>? = null

    fun beginRadio(song: Song) = Unit

    fun clearAddedSongs() {
        _addedMediaIds.value = emptySet()
    }
}
