package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.theveloper.pixelplay.data.backup.model.AnnualReportPayload
import com.theveloper.pixelplay.data.backup.model.AnnualYearEntry
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.database.AiCacheDao
import com.theveloper.pixelplay.data.database.AiCacheEntity
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** annual_report：Room ai_cache 中年报相关记录 + 相关偏好。 */
@Singleton
class AnnualReportModuleHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val aiCacheDao: AiCacheDao,
    private val dataStore: DataStore<Preferences>,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.ANNUAL_REPORT

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val byYear = linkedMapOf<String, MutableMap<String, Any?>>()
        aiCacheDao.getAllCache().forEach { cache ->
            val year = Instant.ofEpochMilli(cache.timestamp).atZone(zone).year.toString()
            byYear.getOrPut(year) { linkedMapOf() }[cache.promptHash] = cache.responseJson
        }
        val prefs = dataStore.data.first()
        val payload = AnnualReportPayload(
            settings = mapOf(
                "aiEnabled" to (prefs[booleanPreferencesKey("annual_report_ai_enabled")] ?: true)
            ),
            years = byYear.mapValues { (_, aiCopy) ->
                AnnualYearEntry(aiCopy = aiCopy, songMoods = emptyMap())
            }
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, AnnualReportPayload::class.java) }
                .getOrNull() ?: AnnualReportPayload()

            if (mode == RestoreMode.OVERWRITE) {
                aiCacheDao.clearAllCache()
            }
            var restored = 0
            parsed.years.forEach { (year, entry) ->
                val timestamp = runCatching {
                    LocalDate.of(year.toInt(), 1, 1)
                        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.getOrDefault(System.currentTimeMillis())
                entry.aiCopy.forEach { (promptHash, responseJson) ->
                    val text = responseJson?.toString() ?: return@forEach
                    runCatching {
                        aiCacheDao.insert(AiCacheEntity(promptHash, text, timestamp))
                        restored++
                    }
                }
            }

            (parsed.settings["aiEnabled"] as? Boolean)?.let { enabled ->
                dataStore.edit { it[booleanPreferencesKey("annual_report_ai_enabled")] = enabled }
            }

            buildReport(section = section, restored = restored)
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }
}
