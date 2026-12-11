package com.theveloper.pixelplay.data.backup.module

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.backup.model.AiMcpEntry
import com.theveloper.pixelplay.data.backup.model.AiPayload
import com.theveloper.pixelplay.data.backup.model.AiProviderEntry
import com.theveloper.pixelplay.data.backup.model.AiUsageEntry
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.database.AiUsageDao
import com.theveloper.pixelplay.data.database.AiUsageEntity
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ai：Provider/模型/BaseUrl/systemPrompt、AI 聊天历史、MCP clients/deviceId、ai_usage 用量。
 * AI Key 不在此模块（归 credentials）。
 */
@Singleton
class AiModuleHandler @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val aiUsageDao: AiUsageDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.AI

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val prefs = dataStore.data.first()
        val provider = prefs[stringPreferencesKey("ai_provider")].orEmpty()

        val providerEntries = AiProvider.entries.mapNotNull { p ->
            val key = p.name.lowercase()
            val model = prefs[stringPreferencesKey("${key}_model")].orEmpty()
            val baseUrl = prefs[stringPreferencesKey("${key}_base_url")]?.takeIf { it.isNotBlank() }
            val prompt = prefs[stringPreferencesKey("${key}_system_prompt")]?.takeIf { it.isNotBlank() }
            if (model.isBlank() && baseUrl == null && prompt == null) null
            else key to AiProviderEntry(model = model, baseUrl = baseUrl, systemPrompt = prompt)
        }.toMap()

        val currentKey = provider.lowercase()
        val payload = AiPayload(
            provider = provider,
            model = prefs[stringPreferencesKey("${currentKey}_model")].orEmpty(),
            baseUrl = prefs[stringPreferencesKey("${currentKey}_base_url")]?.takeIf { it.isNotBlank() },
            systemPrompt = prefs[stringPreferencesKey("${currentKey}_system_prompt")]?.takeIf { it.isNotBlank() },
            providers = providerEntries,
            chatHistory = jsonArrayToList(prefs[stringPreferencesKey("ai_assistant_chat_history")]),
            mcp = AiMcpEntry(
                clients = jsonArrayToList(prefs[stringPreferencesKey("mcp_clients_json")]),
                deviceId = prefs[stringPreferencesKey("mcp_device_id")]?.takeIf { it.isNotBlank() }
            ),
            usageLogs = aiUsageDao.getAllUsagesOnce().map { usage ->
                AiUsageEntry(
                    timestampMs = usage.timestamp,
                    provider = usage.provider,
                    model = usage.model,
                    promptType = usage.promptType,
                    promptTokens = usage.promptTokens,
                    outputTokens = usage.outputTokens,
                    thoughtTokens = usage.thoughtTokens
                )
            }
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, AiPayload::class.java) }
                .getOrNull() ?: AiPayload()

            dataStore.edit { prefs ->
                if (parsed.provider.isNotBlank()) {
                    prefs[stringPreferencesKey("ai_provider")] = parsed.provider
                }
                parsed.providers.forEach { (provider, entry) ->
                    val key = provider.lowercase()
                    prefs[stringPreferencesKey("${key}_model")] = entry.model
                    entry.baseUrl?.let { prefs[stringPreferencesKey("${key}_base_url")] = it }
                    entry.systemPrompt?.let { prefs[stringPreferencesKey("${key}_system_prompt")] = it }
                }
                listToJsonArray(parsed.chatHistory)?.let {
                    prefs[stringPreferencesKey("ai_assistant_chat_history")] = it
                }
                listToJsonArray(parsed.mcp.clients)?.let {
                    prefs[stringPreferencesKey("mcp_clients_json")] = it
                }
                parsed.mcp.deviceId?.let { prefs[stringPreferencesKey("mcp_device_id")] = it }
            }

            val usageEntities = parsed.usageLogs.map { usage ->
                AiUsageEntity(
                    timestamp = usage.timestampMs,
                    provider = usage.provider,
                    model = usage.model,
                    promptType = usage.promptType,
                    promptTokens = usage.promptTokens,
                    outputTokens = usage.outputTokens,
                    thoughtTokens = usage.thoughtTokens
                )
            }
            if (mode == RestoreMode.OVERWRITE) {
                aiUsageDao.clearAll()
                if (usageEntities.isNotEmpty()) aiUsageDao.insertAll(usageEntities)
            } else if (usageEntities.isNotEmpty()) {
                val existing = aiUsageDao.getAllUsagesOnce()
                    .map { "${it.timestamp}:${it.provider}:${it.model}:${it.promptType}" }
                    .toSet()
                val fresh = usageEntities.filter {
                    "${it.timestamp}:${it.provider}:${it.model}:${it.promptType}" !in existing
                }
                if (fresh.isNotEmpty()) aiUsageDao.insertAll(fresh)
            }

            buildReport(
                section = section,
                restored = parsed.providers.size + usageEntities.size,
                skipped = (parsed.usageLogs.size - usageEntities.size).coerceAtLeast(0)
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun jsonArrayToList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val parsed = JsonParser.parseString(raw)
            if (!parsed.isJsonArray) return listOf(raw)
            parsed.asJsonArray.mapNotNull { element -> element.takeIf { !it.isJsonNull }?.toString() }
        }.getOrDefault(emptyList())
    }

    private fun listToJsonArray(values: List<String>): String? {
        if (values.isEmpty()) return null
        return runCatching {
            val array = com.google.gson.JsonArray()
            values.forEach { value ->
                val element: JsonElement = runCatching { JsonParser.parseString(value) }
                    .getOrElse { com.google.gson.JsonPrimitive(value) }
                array.add(element)
            }
            gson.toJson(array)
        }.getOrNull()
    }
}
