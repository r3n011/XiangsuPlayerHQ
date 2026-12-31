package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Songs pinned to Home; the stored ids are resolved against the current library. */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HomePinsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val musicRepository: MusicRepository,
) : ViewModel() {

    val pinnedSongIds: StateFlow<Set<String>> = preferences.homePinnedSongIdsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val pinnedSongs: StateFlow<List<Song>> = preferences.homePinnedSongIdsFlow
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyList())
            else musicRepository.getSongsByIds(ids.toList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun togglePin(song: Song) {
        viewModelScope.launch { preferences.toggleHomePinnedSong(song.id) }
    }

    fun clearPins() {
        viewModelScope.launch { preferences.setHomePinnedSongIds(emptySet()) }
    }
}
