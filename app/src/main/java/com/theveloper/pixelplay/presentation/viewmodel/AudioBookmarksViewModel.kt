package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.database.AudioBookmarkEntity
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.repository.AudioBookmarkRepositoryImpl
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.presentation.components.player.BookmarkDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Audio bookmarks: timestamped moments in songs, kept locally in Room. */
@HiltViewModel
class AudioBookmarksViewModel @Inject constructor(
    private val bookmarkRepository: AudioBookmarkRepositoryImpl,
    private val musicRepository: MusicRepository,
) : ViewModel() {

    val allBookmarks: StateFlow<List<AudioBookmarkEntity>> = bookmarkRepository.getAllBookmarksFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun addBookmark(
        song: Song,
        timestampMs: Long,
        title: String,
    ) {
        val cleanTitle = title.trim().ifEmpty { "书签 ${formatBookmarkTime(timestampMs)}" }
        viewModelScope.launch(Dispatchers.IO) {
            bookmarkRepository.insertBookmark(
                AudioBookmarkEntity(
                    songId = song.id,
                    songTitle = song.title,
                    artistName = song.displayArtist,
                    albumArtUri = song.albumArtUriString,
                    title = cleanTitle,
                    timestampMs = timestampMs.coerceAtLeast(0L),
                )
            )
        }
    }

    fun addBookmark(draft: BookmarkDraft, title: String) {
        viewModelScope.launch(Dispatchers.IO) {
            bookmarkRepository.insertBookmark(
                AudioBookmarkEntity(
                    songId = draft.songId,
                    songTitle = draft.songTitle,
                    artistName = draft.artistName,
                    albumArtUri = draft.albumArtUri,
                    title = title.trim().ifEmpty { "书签 ${formatBookmarkTime(draft.timestampMs)}" },
                    timestampMs = draft.timestampMs.coerceAtLeast(0L),
                )
            )
        }
    }

    fun renameBookmark(id: Long, title: String) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            bookmarkRepository.getBookmarkById(id)?.let {
                bookmarkRepository.insertBookmark(it.copy(title = cleanTitle))
            }
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { bookmarkRepository.deleteBookmark(id) }
    }

    fun deleteBookmarks(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) { bookmarkRepository.deleteBookmarks(ids) }
    }

    fun observeSongs(songIds: List<String>): Flow<List<Song>> =
        musicRepository.getSongsByIds(songIds)

    fun relinkOrphanedBookmarks() = Unit

    suspend fun findSong(songId: String): Song? = withContext(Dispatchers.IO) {
        runCatching { musicRepository.getSongsByIds(listOf(songId)).first().firstOrNull() }
            .getOrNull()
            ?: runCatching { musicRepository.getAllSongsOnce().firstOrNull { it.id == songId } }.getOrNull()
    }
}

fun formatBookmarkTime(timestampMs: Long): String {
    val totalSeconds = (timestampMs.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%02d:%02d".format(minutes, seconds)
}
