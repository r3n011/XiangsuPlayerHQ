package com.theveloper.pixelplay.presentation.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Artist
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.offline.CloudOfflineRepository
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.repository.ArtistImageRepository
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.utils.GenreParser
import com.theveloper.pixelplay.utils.LocalArtworkUri
import com.theveloper.pixelplay.utils.foldedNameOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Holds the full UI state for ArtistDetailScreen.
 */
data class ArtistDetailUiState(
    val artist: Artist? = null,
    val songs: List<Song> = emptyList(),
    val albumSections: List<ArtistAlbumSection> = emptyList(),
    val albumsCollapsedByDefault: Boolean = false,
    val effectiveImageUrl: String? = null,
    val isLoading: Boolean = false,
    val isRemoved: Boolean = false,
    val error: String? = null
)

@Immutable
data class ArtistAlbumSection(
    val albumId: Long,
    val title: String,
    val year: Int?,
    val albumArtUriString: String?,
    val songs: List<Song>,
    val genre: String? = null
) {
    val hasTrackNumbers: Boolean get() = songs.any { it.trackNumber > 0 }
}

@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val artistImageRepository: ArtistImageRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val cloudOfflineRepository: CloudOfflineRepository,
    val themeStateHolder: ThemeStateHolder,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(ArtistDetailUiState())
    val uiState: StateFlow<ArtistDetailUiState> = _uiState.asStateFlow()

    /** Offline status derived from the loaded songs' local file paths. */
    val completedOfflineUris: StateFlow<Set<String>> = uiState
        .map { state ->
            state.songs.asSequence()
                .filter { !it.localFilePath.isNullOrBlank() }
                .map { it.contentUriString }
                .toSet()
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _artistColorScheme = MutableStateFlow<ColorSchemePair?>(null)
    val artistColorScheme: StateFlow<ColorSchemePair?> = _artistColorScheme.asStateFlow()

    private val _albumExpansionOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val albumExpansionOverrides: StateFlow<Map<String, Boolean>> = _albumExpansionOverrides.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var currentLoadJob: Job? = null
    private var loadedArtistId: Long? = null

    init {
        savedStateHandle.getStateFlow<String?>("artistId", null)
            .onEach { idString ->
                if (idString != null) {
                    val artistId = idString.toLongOrNull()
                    if (artistId != null) {
                        loadArtistData(artistId)
                    } else {
                        _uiState.update { it.copy(error = context.getString(R.string.invalid_artist_id), isLoading = false) }
                    }
                } else {
                    _uiState.update { it.copy(error = context.getString(R.string.artist_id_not_found), isLoading = false) }
                }
            }
            .launchIn(viewModelScope)

        viewModelScope.launch {
            _uiState.map { it.artist }.distinctUntilChanged().collectLatest { artist ->
                if (artist != null) completeImage(artist)
            }
        }
    }

    private fun loadArtistData(id: Long) {
        loadedArtistId = id
        currentLoadJob?.cancel()
        currentLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val albumsCollapsedByDefault =
                    userPreferencesRepository.artistAlbumsCollapsedByDefaultFlow.first()

                combine(
                    musicRepository.getArtistById(id),
                    combine(
                        musicRepository.getSongsForArtist(id).distinctUntilChanged(),
                        userPreferencesRepository.groupLocalAlbumsByTitleFlow
                    ) { songs, groupLocalAlbumsByTitle ->
                        songs to buildAlbumSections(songs, groupLocalAlbumsByTitle)
                    },
                    ::Pair
                ).collect { (artist, songsWithSections) ->
                    val (songs, albumSections) = songsWithSections
                    if (artist == null) {
                        _uiState.update {
                            it.copy(error = context.getString(R.string.could_not_find_artist), isLoading = false)
                        }
                        return@collect
                    }
                    val orderedSongs = albumSections.flatMap { it.songs }
                    showCachedColors(artist)
                    pruneAlbumExpansionOverrides(albumSections)
                    _uiState.update { state ->
                        ArtistDetailUiState(
                            artist = artist,
                            songs = orderedSongs,
                            albumSections = albumSections,
                            albumsCollapsedByDefault = albumsCollapsedByDefault,
                            effectiveImageUrl = artist.effectiveImageUrl
                                ?: state.effectiveImageUrl.takeIf { state.artist == artist },
                            isLoading = false
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ArtistDebug", "Failed to load artist $id: ${e.message}")
                _uiState.update {
                    it.copy(
                        error = context.getString(R.string.error_loading_artist, e.localizedMessage ?: ""),
                        isLoading = false
                    )
                }
            }
        }
    }

    private suspend fun showCachedColors(artist: Artist) {
        val imageUrl = artist.effectiveImageUrl
        if (imageUrl == _uiState.value.effectiveImageUrl) return
        if (imageUrl == null) {
            if (artist != _uiState.value.artist) _artistColorScheme.value = null
        }
    }

    private suspend fun completeImage(artist: Artist) {
        try {
            val imageUrl = artist.effectiveImageUrl
                ?: runCatching {
                    artistImageRepository.getEffectiveArtistImageUrl(artist.id, artist.name)
                }.getOrNull()
                ?: return
            _uiState.update { if (it.artist == artist) it.copy(effectiveImageUrl = imageUrl) else it }
            val colorScheme = runCatching { themeStateHolder.getOrGenerateColorScheme(imageUrl) }.getOrNull()
            if (_uiState.value.artist == artist && colorScheme != null) {
                _artistColorScheme.value = colorScheme
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ArtistDebug", "Failed to load the image of artist ${artist.id}: ${e.message}")
        }
    }

    fun retry() {
        loadedArtistId?.let { loadArtistData(it) }
    }

    fun setCustomImage(sourceUri: Uri) {
        val artistId = loadedArtistId ?: _uiState.value.artist?.id ?: return
        viewModelScope.launch {
            try {
                val internalPath = artistImageRepository.setCustomArtistImage(context, artistId, sourceUri)
                if (!internalPath.isNullOrBlank()) {
                    val oldEffectiveUrl = _uiState.value.effectiveImageUrl
                    if (!oldEffectiveUrl.isNullOrBlank() && oldEffectiveUrl != internalPath) {
                        themeStateHolder.forceRegenerateColorScheme(oldEffectiveUrl)
                    }
                    val newScheme = try {
                        themeStateHolder.forceRegenerateColorScheme(internalPath)
                        themeStateHolder.getOrGenerateColorScheme(internalPath)
                    } catch (e: Exception) {
                        Log.w("ArtistDebug", "Failed to regenerate color scheme for custom image: ${e.message}")
                        null
                    }
                    _artistColorScheme.value = newScheme
                    _uiState.update { state ->
                        val effectiveUrlWithBust = "$internalPath?t=${System.currentTimeMillis()}"
                        state.copy(
                            effectiveImageUrl = effectiveUrlWithBust,
                            artist = state.artist?.copy(customImageUri = internalPath)
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("ArtistDebug", "Failed to set custom image: ${e.message}")
            }
        }
    }

    fun clearCustomImage() {
        val artist = _uiState.value.artist ?: return
        viewModelScope.launch {
            try {
                val oldEffectiveUrl = _uiState.value.effectiveImageUrl
                artistImageRepository.clearCustomArtistImage(context, artist.id)
                val deezerUrl = runCatching {
                    artistImageRepository.getArtistImageUrl(artist.name, artist.id)
                }.getOrNull().takeIf { !it.isNullOrBlank() }
                if (!oldEffectiveUrl.isNullOrBlank()) {
                    themeStateHolder.forceRegenerateColorScheme(oldEffectiveUrl)
                }
                val newScheme = if (!deezerUrl.isNullOrBlank()) {
                    try {
                        themeStateHolder.getOrGenerateColorScheme(deezerUrl)
                    } catch (e: Exception) {
                        Log.w("ArtistDebug", "Failed to regenerate palette after clear: ${e.message}")
                        null
                    }
                } else null
                _artistColorScheme.value = newScheme
                _uiState.update { state ->
                    state.copy(
                        effectiveImageUrl = deezerUrl,
                        artist = state.artist?.copy(customImageUri = null, imageUrl = deezerUrl)
                    )
                }
            } catch (e: Exception) {
                Log.e("ArtistDebug", "Failed to clear custom image: ${e.message}")
            }
        }
    }

    fun downloadSongs(songs: List<Song>) {
        viewModelScope.launch {
            val cloudSongs = CloudOfflineRepository.downloadCandidates(songs)
            if (cloudSongs.isEmpty()) return@launch
            try {
                val count = cloudOfflineRepository.enqueueAll(cloudSongs)
                if (count > 0 && cloudOfflineRepository.isPaused.first()) {
                    _messages.send(
                        context.resources.getQuantityString(R.plurals.download_queued_while_paused, count, count)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ArtistDebug", "Failed to enqueue downloads: ${e.message}")
            }
        }
    }

    fun removeDownloads(songs: List<Song>) {
        val sourceUris = songs.filter(CloudOfflineRepository::isCloudSong)
            .mapTo(HashSet()) { it.contentUriString }
        viewModelScope.launch {
            runCatching { cloudOfflineRepository.removeAll(sourceUris::contains) }
        }
    }

    fun removeSongFromAlbumSection(songId: String) {
        val updatedState = _uiState.updateAndGet { currentState ->
            val updatedAlbumSections = currentState.albumSections.map { section ->
                val updatedSongs = section.songs.filterNot { it.id == songId }
                section.copy(songs = updatedSongs)
            }.filter { it.songs.isNotEmpty() }

            currentState.copy(
                albumSections = updatedAlbumSections,
                songs = currentState.songs.filterNot { it.id == songId }
            )
        }
        pruneAlbumExpansionOverrides(updatedState.albumSections)
    }

    fun setAlbumSectionExpanded(sectionKey: String, expanded: Boolean) {
        _albumExpansionOverrides.update { it + (sectionKey to expanded) }
    }

    fun setAllAlbumSectionsExpanded(expanded: Boolean) {
        _albumExpansionOverrides.value = _uiState.value.albumSections
            .filter { it.songs.isNotEmpty() }
            .associate { it.collapseKey() to expanded }
    }

    private fun pruneAlbumExpansionOverrides(sections: List<ArtistAlbumSection>) {
        val currentKeys = sections.mapTo(HashSet()) { it.collapseKey() }
        _albumExpansionOverrides.update { overrides -> overrides.filterKeys { it in currentKeys } }
    }
}

private val songDisplayComparator = compareBy<Song> { it.discNumber ?: 1 }
    .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
    .thenBy { it.title.lowercase() }

internal fun buildAlbumSections(
    songs: List<Song>,
    groupLocalAlbumsByTitle: Boolean = false
): List<ArtistAlbumSection> {
    if (songs.isEmpty()) return emptyList()

    val sections = songs
        .groupBy { song ->
            val title = if (groupLocalAlbumsByTitle && LocalArtworkUri.isLikelyLocalMedia(song.contentUriString)) {
                song.album.trim().lowercase()
            } else {
                song.album
            }
            song.albumId to title
        }
        .map { (key, albumSongs) ->
            val sortedSongs = albumSongs.sortedWith(songDisplayComparator)
            val albumYear = albumSongs.mapNotNull { song -> song.year.takeIf { it > 0 } }.maxOrNull()
            val albumArtUri = albumSongs.firstNotNullOfOrNull { it.albumArtUriString }
            ArtistAlbumSection(
                albumId = key.first,
                title = albumSongs.first().album.ifBlank { "Unknown Album" },
                year = albumYear,
                albumArtUriString = albumArtUri,
                songs = sortedSongs,
                genre = GenreParser.dominantGenre(sortedSongs.map { it.genre })
            )
        }

    val (withYear, withoutYear) = sections.partition { it.year != null }
    val byTitle = compareBy<ArtistAlbumSection, String>(foldedNameOrder()) { it.title }
    val withYearSorted = withYear.sortedWith(
        compareByDescending<ArtistAlbumSection> { it.year ?: Int.MIN_VALUE }.then(byTitle)
    )
    val withoutYearSorted = withoutYear.sortedWith(byTitle)

    return withYearSorted + withoutYearSorted
}
