package com.theveloper.pixelplay.presentation.annual

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.annual.AnnualReportAIService
import com.theveloper.pixelplay.data.annual.AnnualReportEngine
import com.theveloper.pixelplay.data.annual.AnnualReportPayload
import com.theveloper.pixelplay.data.annual.AnnualReportRecord
import com.theveloper.pixelplay.data.annual.AnnualReportSongRef
import com.theveloper.pixelplay.data.database.NeteaseDao
import com.theveloper.pixelplay.data.database.toSong
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.repository.LyricsRepository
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
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class AnnualReportViewModel @Inject constructor(
    private val playbackStatsRepository: PlaybackStatsRepository,
    private val musicRepository: MusicRepository,
    private val neteaseDao: NeteaseDao,
    private val lyricsRepository: LyricsRepository,
    private val annualReportAIService: AnnualReportAIService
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

    /**
     * 重新进入 / 数据变化时都重新构建 payload（不再因「同一年份」提前返回，
     * 否则同一年报第二次进入永远不刷新）。
     */
    fun load(year: Int, @Suppress("UNUSED_PARAMETER") force: Boolean = false) {
        loadedYear = year
        // 保留上一次的 payload/json，加载期间不把已显示的页面清空（避免 "{}" 闪烁）。
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val events = playbackStatsRepository.exportEventsForBackup()
                    val meta = loadSongMeta()
                    val records = events.mapNotNull { event ->
                        // 与 iOS 口径对齐：只保留年份过滤（由 Engine 做），不再额外丢弃 <1s 记录。
                        val playedSeconds = event.durationMs / 1000.0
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
                    val zone = ZoneId.systemDefault()
                    // If the banner asks for a year without any history (e.g. Jan 1 with a stale
                    // default year), fall back to the most recent year that actually has records.
                    val yearsWithRecords = records.mapNotNull { record ->
                        Instant.ofEpochMilli(record.playedAtMillis).atZone(zone).year
                    }.toSet()
                    val effectiveYear = when {
                        year in yearsWithRecords -> year
                        else -> yearsWithRecords.maxOrNull() ?: year
                    }
                    val payload = AnnualReportEngine.build(records, effectiveYear, zone)
                    val songRefs = buildSongRefs(records, effectiveYear)
                    Triple(payload, json.encodeToString(AnnualReportPayload.serializer(), payload), songRefs)
                }
            }
            result.onSuccess { (payload, encoded, songRefs) ->
                if (loadedYear != year) return@onSuccess
                _state.value = UiState(
                    loading = false,
                    payload = payload,
                    json = encoded,
                    error = null
                )
                enhanceWithAi(year, payload, songRefs)
            }.onFailure { throwable ->
                Timber.e(throwable, "Failed to build annual report for %s", year)
                if (loadedYear != year) return@onFailure
                _state.value = UiState(
                    loading = false,
                    payload = null,
                    json = "{}",
                    error = throwable.message ?: "报告生成失败"
                )
            }
        }
    }

    /** AI 文案异步补全：不阻塞首屏，成功后再把新 JSON 推给 WebView 重渲染。 */
    private fun enhanceWithAi(
        year: Int,
        payload: AnnualReportPayload,
        songRefs: List<AnnualReportSongRef>
    ) {
        if (songRefs.isEmpty() || payload.totalPlays <= 0) return
        viewModelScope.launch {
            val lyricSources = runCatching {
                withContext(Dispatchers.IO) { loadLyricSources() }
            }.getOrDefault(emptyMap())
            val ai = annualReportAIService.analyze(payload, songRefs) { ref ->
                lyricSources[ref.songId]?.let { song -> lyricsRepository.getStoredRawLyrics(song) }
            } ?: return@launch
            if (loadedYear != year) return@launch
            val current = _state.value.payload ?: return@launch
            // 只给本次构建的 payload 补 AI，避免覆盖用户已切换到的新年份。
            if (current.generatedAt != payload.generatedAt) return@launch
            val enhanced = current.copy(ai = ai)
            _state.value = _state.value.copy(
                payload = enhanced,
                json = json.encodeToString(AnnualReportPayload.serializer(), enhanced)
            )
        }
    }

    private fun buildSongRefs(records: List<AnnualReportRecord>, year: Int): List<AnnualReportSongRef> {
        val zone = ZoneId.systemDefault()
        val aggregated = LinkedHashMap<String, AnnualReportSongRef>()
        records.forEach { record ->
            if (Instant.ofEpochMilli(record.playedAtMillis).atZone(zone).year != year) return@forEach
            val key = record.songId.ifEmpty { "${record.title}|${record.artist}" }
            val previous = aggregated[key]
            aggregated[key] = AnnualReportSongRef(
                songId = key,
                title = record.title.ifEmpty { previous?.title.orEmpty() },
                artist = record.artist.ifEmpty { previous?.artist.orEmpty() },
                album = record.album.ifEmpty { previous?.album.orEmpty() },
                plays = (previous?.plays ?: 0) + 1,
                seconds = (previous?.seconds ?: 0.0) + record.playedSeconds
            )
        }
        return aggregated.values.sortedByDescending { it.seconds }.take(8)
    }

    private suspend fun loadLyricSources(): Map<String, Song> {
        val map = HashMap<String, Song>()
        runCatching { musicRepository.getAllSongsOnce() }
            .getOrDefault(emptyList())
            .forEach { map[it.id] = it }
        runCatching { neteaseDao.getAllNeteaseSongsList() }
            .getOrDefault(emptyList())
            .forEach { entity ->
                val song = entity.toSong()
                map[song.id] = song
            }
        return map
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
