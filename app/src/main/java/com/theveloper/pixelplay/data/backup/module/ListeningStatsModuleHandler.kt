package com.theveloper.pixelplay.data.backup.module

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.match.SongMatcher
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ListeningStatEntry
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.SongRef
import com.theveloper.pixelplay.data.database.EngagementDao
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.data.database.SongEngagementEntity
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * listening_stats：由 Room song_engagements 导出播放次数/累计时长/最后播放。
 * merge 按 songId 合并取 max；overwrite 先清空。
 */
@Singleton
class ListeningStatsModuleHandler @Inject constructor(
    private val engagementDao: EngagementDao,
    private val musicDao: MusicDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.LISTENING_STATS

    override suspend fun estimateEntryCount(): Int = withContext(Dispatchers.IO) {
        engagementDao.getAllEngagements().size
    }

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val refs = musicDao.loadLocalSongIndex().refsById
        val entries = engagementDao.getAllEngagements().map { engagement ->
            ListeningStatEntry(
                songId = engagement.songId,
                song = refs[engagement.songId],
                playCount = engagement.playCount,
                totalPlayDurationMs = engagement.totalPlayDurationMs,
                lastPlayedTimestampMs = engagement.lastPlayedTimestamp
            )
        }
        gson.toJson(entries)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val type = TypeToken.getParameterized(List::class.java, ListeningStatEntry::class.java).type
            val entries: List<ListeningStatEntry> = gson.fromJson<List<ListeningStatEntry>>(payload, type).orEmpty()
            val index = musicDao.loadLocalSongIndex()

            var unmatched = 0
            val resolved = linkedMapOf<String, SongEngagementEntity>()
            entries.forEach { entry ->
                val ref = entry.song ?: index.refsById[entry.songId] ?: SongRef(songId = entry.songId)
                val candidate = SongMatcher.match(ref, index.candidates)
                    ?: index.candidates.firstOrNull { it.songId == entry.songId }
                if (candidate == null) {
                    unmatched++
                } else {
                    val entity = SongEngagementEntity(
                        songId = candidate.songId,
                        playCount = entry.playCount.coerceAtLeast(0),
                        totalPlayDurationMs = entry.totalPlayDurationMs.coerceAtLeast(0L),
                        lastPlayedTimestamp = entry.lastPlayedTimestampMs.coerceAtLeast(0L)
                    )
                    resolved.merge(entity.songId, entity, ::mergeMax)
                }
            }

            if (mode == RestoreMode.OVERWRITE) {
                engagementDao.replaceAll(resolved.values.toList())
            } else {
                val existing = engagementDao.getAllEngagements().associateBy { it.songId }.toMutableMap()
                resolved.forEach { (songId, entity) ->
                    existing[songId] = existing[songId]?.let { mergeMax(it, entity) } ?: entity
                }
                engagementDao.replaceAll(existing.values.toList())
            }

            buildReport(
                section = section,
                restored = resolved.size,
                skipped = (entries.size - resolved.size).coerceAtLeast(0),
                unmatched = unmatched
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun mergeMax(
        existing: SongEngagementEntity,
        incoming: SongEngagementEntity
    ): SongEngagementEntity = SongEngagementEntity(
        songId = existing.songId,
        playCount = maxOf(existing.playCount, incoming.playCount),
        totalPlayDurationMs = maxOf(existing.totalPlayDurationMs, incoming.totalPlayDurationMs),
        lastPlayedTimestamp = maxOf(existing.lastPlayedTimestamp, incoming.lastPlayedTimestamp)
    )
}
