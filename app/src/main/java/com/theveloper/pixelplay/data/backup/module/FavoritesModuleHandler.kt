package com.theveloper.pixelplay.data.backup.module

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.match.SongMatcher
import com.theveloper.pixelplay.data.backup.merge.MergeRules
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.FavoriteEntry
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.SongRef
import com.theveloper.pixelplay.data.database.FavoritesDao
import com.theveloper.pixelplay.data.database.FavoritesEntity
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * favorites：收藏（songId + timestamp）。
 * 恢复 merge 按 songId 去重并保留较早 timestamp；overwrite 先清空。
 */
@Singleton
class FavoritesModuleHandler @Inject constructor(
    private val favoritesDao: FavoritesDao,
    private val musicDao: MusicDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.FAVORITES

    override suspend fun estimateEntryCount(): Int = withContext(Dispatchers.IO) {
        favoritesDao.getAllFavoritesOnce().count { it.isFavorite }
    }

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val index = musicDao.loadLocalSongIndex()
        val entries = favoritesDao.getAllFavoritesOnce()
            .filter { it.isFavorite }
            .map { favorite ->
                val id = favorite.songId.toString()
                FavoriteEntry(
                    songId = id,
                    timestampMs = favorite.timestamp,
                    song = index.refsById[id]
                )
            }
        gson.toJson(entries)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val type = TypeToken.getParameterized(List::class.java, FavoriteEntry::class.java).type
            val entries: List<FavoriteEntry> = gson.fromJson<List<FavoriteEntry>>(payload, type).orEmpty()
            val index = musicDao.loadLocalSongIndex()

            var unmatched = 0
            val incoming = linkedMapOf<Long, Long>()
            entries.forEach { entry ->
                val ref = entry.song ?: index.refsById[entry.songId] ?: SongRef(songId = entry.songId)
                val candidate = SongMatcher.match(ref, index.candidates)
                    ?: index.candidates.firstOrNull { it.songId == entry.songId }
                if (candidate == null) {
                    unmatched++
                } else {
                    val timestamp = entry.timestampMs.coerceAtLeast(0L)
                    incoming.merge(candidate.id, timestamp) { a, b -> minOf(a, b) }
                }
            }

            val merged = if (mode == RestoreMode.OVERWRITE) {
                incoming
            } else {
                MergeRules.mergeFavorites(
                    incoming = incoming.mapKeys { it.key.toString() },
                    existing = favoritesDao.getAllFavoritesOnce()
                        .filter { it.isFavorite }
                        .associate { it.songId.toString() to it.timestamp }
                ).mapKeys { it.key.toLong() }
            }

            favoritesDao.replaceAll(
                merged.map { (songId, timestamp) ->
                    FavoritesEntity(songId = songId, isFavorite = true, timestamp = timestamp)
                }
            )
            buildReport(
                section = section,
                restored = incoming.size,
                skipped = (entries.size - incoming.size - unmatched).coerceAtLeast(0),
                unmatched = unmatched
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }
}
