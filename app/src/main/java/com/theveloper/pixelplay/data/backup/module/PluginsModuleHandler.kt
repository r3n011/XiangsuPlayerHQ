package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.PluginRegistryEntry
import com.theveloper.pixelplay.data.backup.model.PluginStoreEntry
import com.theveloper.pixelplay.data.backup.model.PluginsPayload
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * plugins：xs_plugin_registry、xs_plugin_kv、xs_plugin_store。
 * merge 按 pluginId upsert；overwrite 覆盖注册表。
 */
@Singleton
class PluginsModuleHandler @Inject constructor(
    @ApplicationContext context: Context,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    private val appContext = context.applicationContext

    override val section = BackupSection.PLUGINS

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val registryPrefs = appContext.getSharedPreferences(REGISTRY_PREFS, Context.MODE_PRIVATE)
        val rawRegistry = registryPrefs.getString(KEY_PLUGINS, null)

        val registry = parseRegistry(rawRegistry)

        val kvPrefs = appContext.getSharedPreferences(KV_PREFS, Context.MODE_PRIVATE)
        val kv = linkedMapOf<String, MutableMap<String, String>>()
        kvPrefs.all.forEach { (key, value) ->
            val stringValue = value as? String ?: return@forEach
            if (!key.startsWith(KV_PREFIX)) return@forEach
            val remainder = key.removePrefix(KV_PREFIX)
            val dot = remainder.indexOf('.')
            if (dot <= 0) return@forEach
            val pluginId = remainder.substring(0, dot)
            val kvKey = remainder.substring(dot + 1)
            kv.getOrPut(pluginId) { linkedMapOf() }[kvKey] = stringValue
        }

        val storePrefs = appContext.getSharedPreferences(STORE_PREFS, Context.MODE_PRIVATE)
        val payload = PluginsPayload(
            registry = registry,
            kv = kv,
            store = PluginStoreEntry(
                baseUrl = storePrefs.getString(KEY_BASE_URL, "").orEmpty(),
                agreed = registryPrefs.getBoolean(KEY_STORE_AGREED, false),
                versions = emptyMap()
            ),
            imported = emptyList()
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, PluginsPayload::class.java) }
                .getOrNull() ?: PluginsPayload()

            val registryPrefs = appContext.getSharedPreferences(REGISTRY_PREFS, Context.MODE_PRIVATE)
            val existing = if (mode == RestoreMode.OVERWRITE) {
                emptyList()
            } else {
                parseRegistry(registryPrefs.getString(KEY_PLUGINS, null))
            }
            val merged = existing.associateBy { it.id }.toMutableMap()
            parsed.registry.forEach { merged[it.id] = it }

            val array = JsonArray()
            merged.values.forEach { entry ->
                val obj = JsonObject()
                obj.add("manifest", gson.toJsonTree(entry.manifest))
                obj.addProperty("enabled", entry.enabled)
                obj.addProperty("agreed", entry.agreed)
                obj.addProperty("installedAt", entry.installedAt)
                obj.addProperty("source", entry.source)
                if (entry.lastError != null) obj.addProperty("lastError", entry.lastError)
                array.add(obj)
            }
            registryPrefs.edit().putString(KEY_PLUGINS, gson.toJson(array)).apply()
            registryPrefs.edit().putBoolean(KEY_STORE_AGREED, parsed.store.agreed).apply()

            val kvPrefs = appContext.getSharedPreferences(KV_PREFS, Context.MODE_PRIVATE)
            val editor = kvPrefs.edit()
            if (mode == RestoreMode.OVERWRITE) editor.clear()
            parsed.kv.forEach { (pluginId, values) ->
                values.forEach { (key, value) ->
                    editor.putString("$KV_PREFIX$pluginId.$key", value)
                }
            }
            editor.apply()

            if (parsed.store.baseUrl.isNotBlank()) {
                appContext.getSharedPreferences(STORE_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_BASE_URL, parsed.store.baseUrl).apply()
            }

            buildReport(
                section = section,
                restored = merged.size,
                skipped = (parsed.registry.size - parsed.registry.distinctBy { it.id }.size).coerceAtLeast(0)
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun parseRegistry(raw: String?): List<PluginRegistryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JsonParser.parseString(raw)
            if (!array.isJsonArray) return emptyList()
            array.asJsonArray.mapNotNull { element ->
                val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                val manifest = obj.get("manifest")?.takeIf { it.isJsonObject }?.asJsonObject
                val id = manifest?.get("id")?.takeIf { it.isJsonPrimitive }?.asString ?: return@mapNotNull null
                val version = manifest.get("version")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                PluginRegistryEntry(
                    id = id,
                    version = version,
                    enabled = obj.get("enabled")?.asBoolean ?: false,
                    agreed = obj.get("agreed")?.asBoolean ?: false,
                    installedAt = obj.get("installedAt")?.asLong ?: 0L,
                    source = obj.get("source")?.asString.orEmpty(),
                    lastError = obj.get("lastError")?.takeIf { it.isJsonPrimitive }?.asString,
                    manifest = gson.fromJson(manifest, Map::class.java) as? Map<String, Any?> ?: emptyMap()
                )
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val REGISTRY_PREFS = "xs_plugin_registry"
        const val KV_PREFS = "xs_plugin_kv"
        const val STORE_PREFS = "xs_plugin_store"
        const val KEY_PLUGINS = "plugins"
        const val KEY_STORE_AGREED = "store_agreed"
        const val KEY_BASE_URL = "base_url"
        const val KV_PREFIX = "xs.plugin."
    }
}
