package com.theveloper.pixelplay.data.backup.format

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.theveloper.pixelplay.data.backup.model.BackupSection
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 把 v1/v2/v3 备份的旧模块 key 映射为 v4 的 18 模块视图。
 *
 * - global_settings / quick_fill / equalizer → settings.preferences
 * - transitions → settings.transitionRules
 * - engagement_stats → listening_stats
 * - artist_images → library.artists
 * - ai_usage_logs → ai.usageLogs
 * - cookies → credentials
 *
 * 已是 v4 的模块原样保留。无法解析的旧模块会被丢弃（而非让整包失败）。
 */
@Singleton
class LegacyPayloadMapper @Inject constructor() {

    fun mapToV4(gson: Gson, rawModules: Map<String, String>): Map<String, String> {
        val result = rawModules.toMutableMap()

        // settings：合并 global_settings / quick_fill / equalizer，并带上 transitions
        val settingArrays = listOfNotNull(
            parseArray(rawModules[LEGACY_GLOBAL_SETTINGS]),
            parseArray(rawModules[LEGACY_QUICK_FILL]),
            parseArray(rawModules[LEGACY_EQUALIZER])
        )
        val transitions = parseArray(rawModules[LEGACY_TRANSITIONS])
        if (settingArrays.isNotEmpty() || transitions != null) {
            val settings = JsonObject()
            val preferences = JsonArray()
            settingArrays.forEach { array -> array.forEach { preferences.add(it) } }
            settings.add("preferences", preferences)
            if (transitions != null) {
                settings.add("transitionRules", transitions)
            } else {
                settings.add("transitionRules", JsonArray())
            }
            result[BackupSection.SETTINGS.key] = gson.toJson(settings)
        }

        // listening_stats ← engagement_stats
        if (rawModules[LEGACY_ENGAGEMENT_STATS] != null) {
            result[BackupSection.LISTENING_STATS.key] = rawModules.getValue(LEGACY_ENGAGEMENT_STATS)
        }

        // ai ← ai_usage_logs
        val usageLogs = parseArray(rawModules[LEGACY_AI_USAGE_LOGS])
        if (usageLogs != null) {
            val ai = JsonObject()
            ai.add("usageLogs", usageLogs.mapNotNull { toAiUsage(it) }.let { array ->
                val a = JsonArray(); array.forEach(a::add); a
            })
            result[BackupSection.AI.key] = gson.toJson(ai)
        }

        // library ← artist_images
        val artistImages = parseArray(rawModules[LEGACY_ARTIST_IMAGES])
        if (artistImages != null) {
            val library = JsonObject()
            library.add("artists", artistImages.map(::toArtistEntry).let { array ->
                val a = JsonArray(); array.forEach(a::add); a
            })
            result[BackupSection.LIBRARY.key] = gson.toJson(library)
        }

        // credentials ← cookies
        val cookies = rawModules[LEGACY_COOKIES]
        if (cookies != null) {
            result[BackupSection.CREDENTIALS.key] = mapCookies(gson, cookies)
        }

        // 删除旧 key，避免 RestorePlanner 把它们当成未知模块
        result.keys.removeAll(LEGACY_KEYS)
        return result
    }

    private fun mapCookies(gson: Gson, cookies: String): String {
        val root = runCatching { JsonParser.parseString(cookies) }.getOrNull()
        val credentials = JsonObject()
        if (root != null && root.isJsonObject) {
            root.asJsonObject.entrySet().forEach { (source, value) ->
                if (source !in COOKIE_SOURCES || !value.isJsonObject) return@forEach
                val cookieString = value.asJsonObject.entrySet()
                    .filter { it.value.isJsonPrimitive }
                    .joinToString("; ") { (k, v) -> "$k=${v.asString}" }
                if (cookieString.isNotBlank()) {
                    credentials.add(source, JsonObject().apply { addProperty("cookies", cookieString) })
                }
            }
        }
        return gson.toJson(credentials)
    }

    private fun toAiUsage(element: JsonElement): JsonObject? {
        if (!element.isJsonObject) return null
        val src = element.asJsonObject
        return JsonObject().apply {
            addProperty("timestampMs", src.longOf("timestamp", "timestampMs"))
            addProperty("provider", src.stringOf("provider") ?: "")
            addProperty("model", src.stringOf("model") ?: "")
            addProperty("promptType", src.stringOf("promptType", "prompt_type") ?: "")
            addProperty("promptTokens", src.intOf("promptTokens", "prompt_tokens"))
            addProperty("outputTokens", src.intOf("outputTokens", "output_tokens"))
            addProperty("thoughtTokens", src.intOf("thoughtTokens", "thought_tokens"))
        }
    }

    private fun toArtistEntry(element: JsonElement): JsonObject? {
        if (!element.isJsonObject) return null
        val src = element.asJsonObject
        return JsonObject().apply {
            addProperty("artistId", src.stringOf("artistId", "artist_id", "artistName", "artist_name") ?: "")
            addProperty("name", src.stringOf("name", "artistName", "artist_name") ?: "")
            addProperty("imageUrl", src.stringOf("imageUrl", "image_url") ?: "")
            val custom = src.stringOf("customImageBase64", "custom_image_base64")
            if (custom != null) addProperty("customImageBase64", custom) else add("customImageBase64", null)
        }
    }

    private fun parseArray(raw: String?): JsonArray? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val parsed = JsonParser.parseString(raw)
            if (parsed.isJsonArray) parsed.asJsonArray else null
        }.getOrNull()
    }

    private fun JsonObject.stringOf(vararg keys: String): String? =
        keys.asSequence().mapNotNull { key ->
            get(key)?.takeIf { it.isJsonPrimitive }?.asString
        }.firstOrNull()

    private fun JsonObject.longOf(vararg keys: String): Long =
        keys.asSequence().mapNotNull { key ->
            get(key)?.takeIf { it.isJsonPrimitive }?.let {
                runCatching { it.asLong }.getOrNull()
            }
        }.firstOrNull() ?: 0L

    private fun JsonObject.intOf(vararg keys: String): Int =
        keys.asSequence().mapNotNull { key ->
            get(key)?.takeIf { it.isJsonPrimitive }?.let {
                runCatching { it.asInt }.getOrNull()
            }
        }.firstOrNull() ?: 0

    companion object {
        const val LEGACY_GLOBAL_SETTINGS = "global_settings"
        const val LEGACY_QUICK_FILL = "quick_fill"
        const val LEGACY_EQUALIZER = "equalizer"
        const val LEGACY_TRANSITIONS = "transitions"
        const val LEGACY_ENGAGEMENT_STATS = "engagement_stats"
        const val LEGACY_ARTIST_IMAGES = "artist_images"
        const val LEGACY_AI_USAGE_LOGS = "ai_usage_logs"
        const val LEGACY_COOKIES = "cookies"

        val LEGACY_KEYS = setOf(
            LEGACY_GLOBAL_SETTINGS,
            LEGACY_QUICK_FILL,
            LEGACY_EQUALIZER,
            LEGACY_TRANSITIONS,
            LEGACY_ENGAGEMENT_STATS,
            LEGACY_ARTIST_IMAGES,
            LEGACY_AI_USAGE_LOGS,
            LEGACY_COOKIES
        )

        private val COOKIE_SOURCES = setOf("netease", "qqmusic", "bilibili", "kugou")
    }
}
