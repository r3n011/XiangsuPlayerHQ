package com.theveloper.pixelplay.data.backup.module

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.match.SongMatcher
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.LyricEntry
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.SongRef
import com.theveloper.pixelplay.data.database.LyricsDao
import com.theveloper.pixelplay.data.database.LyricsEntity
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** lyrics：每首歌歌词内容。merge 按 songId upsert；overwrite 先清空。 */
@Singleton
class LyricsModuleHandler @Inject constructor(
    private val lyricsDao: LyricsDao,
    private val musicDao: MusicDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.LYRICS

    override suspend fun estimateEntryCount(): Int = withContext(Dispatchers.IO) {
        lyricsDao.getAll().size
    }

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val refs = musicDao.loadLocalSongIndex().refsById
        val entries = lyricsDao.getAll().map { lyrics ->
            val id = lyrics.songId.toString()
            LyricEntry(
                songId = id,
                song = refs[id],
                content = lyrics.content,
                isSynced = lyrics.isSynced,
                source = lyrics.source
            )
        }
        gson.toJson(entries)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val type = TypeToken.getParameterized(List::class.java, LyricEntry::class.java).type
            val entries: List<LyricEntry> = gson.fromJson<List<LyricEntry>>(payload, type).orEmpty()
            val index = musicDao.loadLocalSongIndex()

            var unmatched = 0
            val resolved = linkedMapOf<Long, LyricsEntity>()
            entries.forEach { entry ->
                val ref = entry.song ?: index.refsById[entry.songId] ?: SongRef(songId = entry.songId)
                val candidate = SongMatcher.match(ref, index.candidates)
                    ?: index.candidates.firstOrNull { it.songId == entry.songId }
                if (candidate == null) {
                    unmatched++
                } else {
                    resolved[candidate.id] = LyricsEntity(
                        songId = candidate.id,
                        content = entry.content,
                        isSynced = entry.isSynced,
                        source = entry.source
                    )
                }
            }

            if (mode == RestoreMode.OVERWRITE) {
                lyricsDao.replaceAll(resolved.values.toList())
            } else if (resolved.isNotEmpty()) {
                lyricsDao.insertAll(resolved.values.toList())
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
}
