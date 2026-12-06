package com.theveloper.pixelplay.presentation.annual

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.annual.AnnualReportEngine
import com.theveloper.pixelplay.data.annual.AnnualReportPayload
import com.theveloper.pixelplay.data.annual.AnnualReportRecord
import com.theveloper.pixelplay.data.database.NeteaseDao
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.stats.PlaybackStatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class AnnualReportViewModel @Inject constructor(
    private val playbackStatsRepository: PlaybackStatsRepository,
    private val musicRepository: MusicRepository,
    private val neteaseDao: NeteaseDao
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val payload: AnnualReportPayload? = null,
        val json: String = "{}",
        val error: String? = null
    )

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var loadedYear: Int? = null

    fun load(year: Int, force: Boolean = false) {
        if (!force && loadedYear == year) return
        loadedYear = year
        _state.value = UiState(loading = true, payload = _state.value.payload)
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val events = playbackStatsRepository.exportEventsForBackup()
                    val meta = loadSongMeta()
                    val records = events.mapNotNull { event ->
                        val playedSeconds = event.durationMs / 1000.0
                        if (playedSeconds <= 1.0) return@mapNotNull null
                        val song = meta[event.songId]
                        val durationSeconds = song?.durationSeconds ?: 0.0
                        val completed = if (durationSeconds > 0) {
                            playedSeconds >= durationSeconds * 0.9
                        } else {
                            playedSeconds >= 30.0
                        }
                        AnnualReportRecord(
                            songId = event.songId,
                            title = song?.title ?: "",
                            artist = song?.artist ?: "",
                            album = song?.album ?: "",
                            artworkUrl = song?.artworkUrl ?: "",
                            durationSeconds = durationSeconds,
                            playedSeconds = playedSeconds,
                            playedAtMillis = event.startTimestamp ?: event.timestamp,
                            completed = completed
                        )
                    }
                    val payload = AnnualReportEngine.build(records, year, ZoneId.systemDefault())
                    payload to json.encodeToString(AnnualReportPayload.serializer(), payload)
                }
            }
            result.onSuccess { (payload, encoded) ->
                _state.value = UiState(
                    loading = false,
                    payload = payload,
                    json = encoded,
                    error = null
                )
            }.onFailure { throwable ->
                Timber.e(throwable, "Failed to build annual report for %s", year)
                _state.value = UiState(
                    loading = false,
                    payload = null,
                    json = "{}",
                    error = throwable.message ?: "报告生成失败"
                )
            }
        }
    }

    private data class SongMeta(
        val title: String,
        val artist: String,
        val album: String,
        val artworkUrl: String,
        val durationSeconds: Double
    )

    private suspend fun loadSongMeta(): Map<String, SongMeta> {
        val meta = HashMap<String, SongMeta>()
        runCatching { musicRepository.getAllSongsOnce() }
            .getOrDefault(emptyList())
            .forEach { song ->
                meta[song.id] = SongMeta(
                    title = song.title,
                    artist = song.displayArtist.ifBlank { song.artist },
                    album = song.album,
                    artworkUrl = song.albumArtUriString.orEmpty(),
                    durationSeconds = song.duration.coerceAtLeast(0L) / 1000.0
                )
            }
        runCatching { neteaseDao.getAllNeteaseSongsList() }
            .getOrDefault(emptyList())
            .forEach { song ->
                meta["netease_${song.id}"] = SongMeta(
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    artworkUrl = song.albumArtUrl.orEmpty(),
                    durationSeconds = song.duration.coerceAtLeast(0L) / 1000.0
                )
            }
        return meta
    }
}
