package com.theveloper.pixelplay.data.offline

import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.service.http.MusicDownloadService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local adapter over the fork's MusicDownloadService for the upstream detail pages.
 * Cloud songs are the fork's online songs that do not yet have a local file.
 */
@Singleton
class CloudOfflineRepository @Inject constructor(
    private val downloadService: MusicDownloadService,
) {
    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    /** Starts downloading each candidate. Returns the number newly queued. */
    suspend fun enqueueAll(songs: Collection<Song>): Int {
        var count = 0
        downloadCandidates(songs).forEach { song ->
            if (!downloadService.isDownloading(song.id)) {
                downloadService.startDownload(song)
                count++
            }
        }
        return count
    }

    /** Removes/cancels downloads matching [matches]. */
    suspend fun removeAll(matches: (sourceUri: String) -> Boolean) {
        downloadService.downloads.value
            .filter { matches(it.songId) }
            .forEach { info -> downloadService.removeDownload(info.songId) }
    }

    fun observeDownloaded(sourceUris: Collection<String>): Flow<Set<String>> {
        if (sourceUris.isEmpty()) return flowOf(emptySet())
        val completed = downloadService.downloads.value
            .filter { it.status == MusicDownloadService.DownloadStatus.Completed }
            .map { it.songId }
            .toSet()
        return MutableStateFlow(sourceUris.filterTo(HashSet()) { it in completed })
    }

    companion object {
        fun isCloudSong(song: Song): Boolean = song.isOnline

        fun downloadCandidates(songs: Iterable<Song>): List<Song> = songs.asSequence()
            .filter { isCloudSong(it) && it.localFilePath.isNullOrBlank() }
            .distinctBy(Song::contentUriString)
            .toList()
    }
}
