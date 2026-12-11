package com.theveloper.pixelplay.data.backup.module

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.match.SongMatcher
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.PlaybackHistoryEntryV4
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.SongRef
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.data.stats.PlaybackStatsRepository
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * playback_history：听歌流水。
 * merge 按 (songId, playedAtMs, durationMs) 去重；overwrite 先清空。
 */
@Singleton
class PlaybackHistoryModuleHandler @Inject constructor(
    private val playbackStatsRepository: PlaybackStatsRepository,
    private val musicDao: MusicDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.PLAYBACK_HISTORY

    override suspend fun estimateEntryCount(): Int = withContext(Dispatchers.IO) {
        playbackStatsRepository.countEventsForBackup()
    }

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val refs = musicDao.loadLocalSongIndex().refsById
        val entries = playbackStatsRepository.exportEventsForBackup().map { event ->
            PlaybackHistoryEntryV4(
                songId = event.songId,
                song = refs[event.songId],
                playedAtMs = event.timestamp,
                durationMs = event.durationMs,
                startedAtMs = event.startTimestamp,
                endedAtMs = event.endTimestamp,
                completed = null
            )
        }
        gson.toJson(entries)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val type = TypeToken.getParameterized(List::class.java, PlaybackHistoryEntryV4::class.java).type
            val entries: List<PlaybackHistoryEntryV4> =
                gson.fromJson<List<PlaybackHistoryEntryV4>>(payload, type).orEmpty()
            val index = musicDao.loadLocalSongIndex()

            var unmatched = 0
            val resolved = linkedMapOf<String, PlaybackStatsRepository.PlaybackEvent>()
            entries.forEach { entry ->
                val ref = entry.song ?: index.refsById[entry.songId] ?: SongRef(songId = entry.songId)
                val candidate = SongMatcher.match(ref, index.candidates)
                    ?: index.candidates.firstOrNull { it.songId == entry.songId }
                if (candidate == null) {
                    unmatched++
                } else {
                    val event = PlaybackStatsRepository.PlaybackEvent(
                        songId = candidate.songId,
                        timestamp = entry.playedAtMs.coerceAtLeast(0L),
                        durationMs = entry.durationMs.coerceAtLeast(0L),
                        startTimestamp = entry.startedAtMs,
                        endTimestamp = entry.endedAtMs
                    )
                    val key = "${event.songId}:${event.timestamp}:${event.durationMs}"
                    resolved.putIfAbsent(key, event)
                }
            }

            val toImport = if (mode == RestoreMode.OVERWRITE) {
                resolved.values.toList()
            } else {
                val existingKeys = playbackStatsRepository.exportEventsForBackup()
                    .map { "${it.songId}:${it.timestamp}:${it.durationMs}" }
                    .toSet()
                resolved.filterKeys { it !in existingKeys }.values.toList()
            }

            playbackStatsRepository.importEventsFromBackup(
                events = toImport,
                clearExisting = mode == RestoreMode.OVERWRITE
            )

            buildReport(
                section = section,
                restored = toImport.size,
                skipped = (entries.size - resolved.size).coerceAtLeast(0),
                unmatched = unmatched
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }
}
