package com.theveloper.pixelplay.data.backup.module

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.SearchHistoryEntryV4
import com.theveloper.pixelplay.data.database.SearchHistoryDao
import com.theveloper.pixelplay.data.database.SearchHistoryEntity
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * search_history：搜索词与时间。
 * merge 按 (query, timestampMs) 去重并保留最近 500 条；overwrite 先清空。
 */
@Singleton
class SearchHistoryModuleHandler @Inject constructor(
    private val searchHistoryDao: SearchHistoryDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.SEARCH_HISTORY

    override suspend fun estimateEntryCount(): Int = withContext(Dispatchers.IO) {
        searchHistoryDao.getAll().size
    }

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val entries = searchHistoryDao.getAll().map { entity ->
            SearchHistoryEntryV4(query = entity.query, timestampMs = entity.timestamp)
        }
        gson.toJson(entries)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val type = TypeToken.getParameterized(List::class.java, SearchHistoryEntryV4::class.java).type
            val entries: List<SearchHistoryEntryV4> =
                gson.fromJson<List<SearchHistoryEntryV4>>(payload, type).orEmpty()
                .filter { it.query.isNotBlank() }

            val incoming = entries.associateBy { "${it.query}\u0000${it.timestampMs}" }
            val merged = if (mode == RestoreMode.OVERWRITE) {
                incoming.values.map {
                    SearchHistoryEntity(query = it.query, timestamp = it.timestampMs.coerceAtLeast(0L))
                }
            } else {
                val current = searchHistoryDao.getAll()
                    .associateBy { "${it.query}\u0000${it.timestamp}" }
                    .toMutableMap()
                incoming.forEach { (key, entry) ->
                    current.putIfAbsent(
                        key,
                        SearchHistoryEntity(query = entry.query, timestamp = entry.timestampMs.coerceAtLeast(0L))
                    )
                }
                current.values.toList()
            }
            val trimmed = merged
                .sortedByDescending { it.timestamp }
                .take(MAX_ENTRIES)

            searchHistoryDao.replaceAll(trimmed)

            buildReport(
                section = section,
                restored = trimmed.size,
                skipped = (entries.size - incoming.size).coerceAtLeast(0)
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    companion object {
        const val MAX_ENTRIES = 500
    }
}
