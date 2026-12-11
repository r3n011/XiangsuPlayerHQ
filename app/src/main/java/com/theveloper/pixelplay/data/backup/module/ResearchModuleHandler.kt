package com.theveloper.pixelplay.data.backup.module

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.ResearchAgreementsEntry
import com.theveloper.pixelplay.data.backup.model.ResearchPayload
import com.theveloper.pixelplay.data.backup.model.ResearchQuotaEntry
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.database.ListenEventEntity
import com.theveloper.pixelplay.data.database.ResearchEventDao
import com.theveloper.pixelplay.data.research.ResearchAuthStore
import com.theveloper.pixelplay.data.research.ResearchRepository
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * research：设备码、邮箱、额度状态、已接受协议版本、待上传事件队列、lastSyncedPlayedAt。
 * licenseKey / signKey 归 credentials。
 */
@Singleton
class ResearchModuleHandler @Inject constructor(
    private val researchEventDao: ResearchEventDao,
    private val researchAuthStore: ResearchAuthStore,
    private val researchRepository: ResearchRepository,
    private val dataStore: DataStore<Preferences>,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.RESEARCH

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val prefs = dataStore.data.first()
        val state = researchRepository.uiState.value
        val pending = researchEventDao.pendingBatch(MAX_PENDING_EXPORT).map { event ->
            gson.toJson(event)
        }
        val payload = ResearchPayload(
            deviceCode = researchAuthStore.deviceCode,
            email = researchAuthStore.email,
            quota = ResearchQuotaEntry(
                limit = state.quotaLimitTokens.toInt(),
                used = state.quotaUsedTokens.toInt(),
                resetAtMs = state.quotaResetAt,
                updatedAtMs = researchAuthStore.quotaUpdatedAt
            ),
            agreements = ResearchAgreementsEntry(
                activity = prefs[stringPreferencesKey(KEY_AGREEMENT)] ?: "",
                privacy = prefs[stringPreferencesKey(KEY_PRIVACY)] ?: ""
            ),
            lastSyncedPlayedAtMs = prefs[longPreferencesKey(KEY_LAST_UPLOAD_AT)] ?: 0L,
            pendingEvents = pending
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, ResearchPayload::class.java) }
                .getOrNull() ?: ResearchPayload()

            parsed.deviceCode?.takeIf { it.isNotBlank() }?.let { researchAuthStore.deviceCode = it }
            parsed.email?.let { researchAuthStore.email = it }

            dataStore.edit { prefs ->
                if (parsed.agreements.activity.isNotBlank()) {
                    prefs[stringPreferencesKey(KEY_AGREEMENT)] = parsed.agreements.activity
                }
                if (parsed.agreements.privacy.isNotBlank()) {
                    prefs[stringPreferencesKey(KEY_PRIVACY)] = parsed.agreements.privacy
                }
                if (parsed.lastSyncedPlayedAtMs > 0) {
                    prefs[longPreferencesKey(KEY_LAST_UPLOAD_AT)] = parsed.lastSyncedPlayedAtMs
                }
            }

            val type = TypeToken.getParameterized(List::class.java, ListenEventEntity::class.java).type
            val events = parsed.pendingEvents.mapNotNull { raw ->
                runCatching { gson.fromJson<ListenEventEntity>(raw, type) }.getOrNull()
            }

            if (mode == RestoreMode.OVERWRITE) {
                val existingIds = researchEventDao.pendingBatch(MAX_PENDING_EXPORT).map { it.id }
                if (existingIds.isNotEmpty()) researchEventDao.deleteByIds(existingIds)
            }
            var restored = 0
            events.forEach { event ->
                runCatching {
                    researchEventDao.insert(event.copy(id = 0L))
                    restored++
                }
            }

            buildReport(
                section = section,
                restored = restored,
                skipped = (parsed.pendingEvents.size - restored).coerceAtLeast(0)
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private companion object {
        const val MAX_PENDING_EXPORT = 10_000
        const val KEY_AGREEMENT = "research_consent_agreement_version"
        const val KEY_PRIVACY = "research_consent_privacy_version"
        const val KEY_LAST_UPLOAD_AT = "research_last_upload_at"
    }
}
