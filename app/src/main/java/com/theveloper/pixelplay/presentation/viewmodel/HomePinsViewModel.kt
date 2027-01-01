package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.preferences.HomePin
import com.theveloper.pixelplay.data.preferences.toSong
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.theveloper.pixelplay.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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

    val pinnedSongs: StateFlow<List<Song>> = combine(
        preferences.homePinnedSongIdsFlow,
        preferences.homePinnedSongSnapshotsFlow,
    ) { ids, snapshots -> ids to snapshots }
        .distinctUntilChanged()
        .flatMapLatest { (ids, snapshots) ->
            if (ids.isEmpty()) {
                flowOf(emptyList())
            } else {
                val snapshotById = snapshots.associateBy { it.id }
                val orderedIds = snapshots.map { it.id }.filter { it in ids } +
                    ids.filterNot { it in snapshotById }
                musicRepository.getSongsByIds(orderedIds)
                    .catch { emit(emptyList()) }
                    .map { librarySongs ->
                        val libraryById = librarySongs.associateBy { it.id }
                        orderedIds.mapNotNull { id ->
                            libraryById[id] ?: snapshotById[id]?.toSong()
                        }
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun isPinned(pin: HomePin): Flow<Boolean> = preferences.homePinsFlow
        .map { pin in it }
        .distinctUntilChanged()

    fun setPinned(pin: HomePin, pinned: Boolean) {
        viewModelScope.launch { preferences.setHomePinned(pin, pinned) }
    }

    fun togglePin(song: Song) {
        viewModelScope.launch { preferences.toggleHomePinnedSong(song) }
    }

    fun clearPins() {
        viewModelScope.launch { preferences.setHomePinnedSongIds(emptySet()) }
    }
}
