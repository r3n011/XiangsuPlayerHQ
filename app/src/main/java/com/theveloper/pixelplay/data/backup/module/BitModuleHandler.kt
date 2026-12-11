package com.theveloper.pixelplay.data.backup.module

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BitConsentEntry
import com.theveloper.pixelplay.data.backup.model.BitPayload
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.bit.BitConsentStore
import com.theveloper.pixelplay.data.bit.BitSessionSnapshot
import com.theveloper.pixelplay.data.bit.BitSessionStore
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** bit：Bit 会话快照 + 授权状态 + bit_* 设置。 */
@Singleton
class BitModuleHandler @Inject constructor(
    private val bitConsentStore: BitConsentStore,
    private val bitSessionStore: BitSessionStore,
    private val dataStore: DataStore<Preferences>,
    @BackupGson private val gson: Gson,
    private val json: Json
) : BackupModuleHandler {

    override val section = BackupSection.BIT

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val consent = bitConsentStore.snapshot()
        val session = bitSessionStore.load()?.let { snapshot ->
            runCatching { json.encodeToString(BitSessionSnapshot.serializer(), snapshot) }.getOrNull()
        }
        val settings = dataStore.data.first().asMap()
            .filterKeys { it.name.startsWith("bit_") && it.name !in CONSENT_KEYS }
            .mapNotNull { (key, value) -> (value as? String)?.let { key.name to it } }
            .toMap()

        gson.toJson(
            BitPayload(
                consent = BitConsentEntry(
                    agentGranted = consent.agentGranted,
                    aiGranted = consent.aiGranted,
                    grantedAt = consent.grantedAt ?: 0L,
                    agreementVersion = consent.agreementVersion.toString()
                ),
                session = session,
                settings = settings
            )
        )
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, BitPayload::class.java) }
                .getOrNull() ?: BitPayload()

            if (parsed.consent.agentGranted || parsed.consent.aiGranted) {
                bitConsentStore.grantAll()
            } else {
                bitConsentStore.revokeAll()
            }

            parsed.session?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { json.decodeFromString(BitSessionSnapshot.serializer(), raw) }
                    .getOrNull()?.let { bitSessionStore.save(it) }
            }

            if (parsed.settings.isNotEmpty()) {
                dataStore.edit { prefs ->
                    parsed.settings.forEach { (key, value) ->
                        prefs[stringPreferencesKey(key)] = value
                    }
                }
            }

            buildReport(section = section, restored = 1 + parsed.settings.size)
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private companion object {
        val CONSENT_KEYS = setOf(
            "bit_agent_granted", "bit_ai_granted", "bit_granted_at", "bit_agreement_version"
        )
    }
}
