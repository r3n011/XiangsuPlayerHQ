package com.theveloper.pixelplay.data.backup.validation

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import com.theveloper.pixelplay.data.backup.model.Severity
import com.theveloper.pixelplay.data.backup.model.ValidationError
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ModuleSchemaValidator @Inject constructor(
    private val contentSanitizer: ContentSanitizer
) {
    private data class NumericFieldResult(
        val present: Boolean,
        val value: Long?
    )

    companion object {
        const val MAX_STRING_LENGTH = 50_000
        const val MAX_ENTRIES_PER_MODULE = 100_000
        private val VALID_PREF_TYPES = setOf("string", "int", "long", "boolean", "float", "double", "string_set")

        /** 顶层是 JSON 数组的模块。 */
        val ARRAY_MODULES = setOf(
            BackupSection.FAVORITES,
            BackupSection.PLAYBACK_HISTORY,
            BackupSection.LISTENING_STATS,
            BackupSection.LYRICS,
            BackupSection.SEARCH_HISTORY
        )

        /** 顶层是 JSON 对象的模块。 */
        val OBJECT_MODULES = setOf(
            BackupSection.LIBRARY,
            BackupSection.PLAYLISTS,
            BackupSection.SETTINGS,
            BackupSection.AI,
            BackupSection.BIT,
            BackupSection.RESEARCH,
            BackupSection.INTEGRATIONS,
            BackupSection.PLUGINS,
            BackupSection.ASSETS,
            BackupSection.ANNUAL_REPORT,
            BackupSection.ARRAY,
            BackupSection.APP_STATE,
            BackupSection.CREDENTIALS
        )
    }

    fun validate(section: BackupSection, payload: String): BackupValidationResult {
        val errors = mutableListOf<ValidationError>()

        val jsonElement = try {
            JsonParser.parseString(payload)
        } catch (e: Exception) {
            errors.add(ValidationError("INVALID_JSON", "Module '${section.key}' contains invalid JSON.", module = section.key))
            return BackupValidationResult.Invalid(errors)
        }

        if (section in ARRAY_MODULES) {
            if (!jsonElement.isJsonArray) {
                errors.add(ValidationError("NOT_ARRAY", "Module '${section.key}' should be a JSON array.", module = section.key))
                return BackupValidationResult.Invalid(errors)
            }
            val array = jsonElement.asJsonArray
            if (array.size() > MAX_ENTRIES_PER_MODULE) {
                errors.add(ValidationError("TOO_MANY_ENTRIES", "Module '${section.key}' has ${array.size()} entries (max $MAX_ENTRIES_PER_MODULE).", module = section.key))
                return BackupValidationResult.Invalid(errors)
            }
        } else {
            if (!jsonElement.isJsonObject) {
                errors.add(ValidationError("NOT_OBJECT", "Module '${section.key}' should be a JSON object.", module = section.key))
                return BackupValidationResult.Invalid(errors)
            }
        }

        when (section) {
            BackupSection.FAVORITES -> validateFavorites(jsonElement.asJsonArray, errors)
            BackupSection.LYRICS -> validateLyrics(jsonElement.asJsonArray, errors)
            BackupSection.SEARCH_HISTORY -> validateSearchHistory(jsonElement.asJsonArray, errors)
            BackupSection.LISTENING_STATS -> validateListeningStats(jsonElement.asJsonArray, errors)
            BackupSection.PLAYBACK_HISTORY -> validatePlaybackHistory(jsonElement.asJsonArray, errors)
            BackupSection.PLAYLISTS -> validatePlaylists(jsonElement.asJsonObject, errors)
            BackupSection.LIBRARY -> validateCollectionSize(jsonElement.asJsonObject, "songs", errors)
            BackupSection.SETTINGS -> validateSettings(jsonElement.asJsonObject, errors)
            BackupSection.AI -> validateCollectionSize(jsonElement.asJsonObject, "usageLogs", errors)
            BackupSection.RESEARCH -> validateCollectionSize(jsonElement.asJsonObject, "pendingEvents", errors)
            BackupSection.PLUGINS -> validateCollectionSize(jsonElement.asJsonObject, "registry", errors)
            BackupSection.ASSETS -> validateCollectionSize(jsonElement.asJsonObject, "files", errors)
            else -> Unit
        }

        return if (errors.isNotEmpty()) {
            BackupValidationResult.Invalid(errors)
        } else {
            BackupValidationResult.Valid
        }
    }

    private fun validateFavorites(array: JsonArray, errors: MutableList<ValidationError>) {
        array.forEachIndexed { i, element ->
            if (!element.isJsonObject) return@forEachIndexed
            val obj = element.asJsonObject
            val hasSong = readStringField(obj, "songId", "song_id")?.trim()?.isNotEmpty() == true
            if (!hasSong) {
                errors.add(
                    ValidationError(
                        "INVALID_SONG_ID",
                        "Favorites[$i]: invalid songId",
                        module = BackupSection.FAVORITES.key,
                        severity = Severity.WARNING
                    )
                )
            }
        }
    }

    private fun validateLyrics(array: JsonArray, errors: MutableList<ValidationError>) {
        array.forEachIndexed { i, element ->
            if (!element.isJsonObject) return@forEachIndexed
            val content = element.asJsonObject.get("content")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
            if (content.length > MAX_STRING_LENGTH) {
                errors.add(ValidationError("LYRICS_TOO_LONG", "Lyrics[$i]: content exceeds max length", module = BackupSection.LYRICS.key, severity = Severity.WARNING))
            }
        }
    }

    private fun validateSearchHistory(array: JsonArray, errors: MutableList<ValidationError>) {
        array.forEachIndexed { i, element ->
            if (!element.isJsonObject) return@forEachIndexed
            val query = element.asJsonObject.get("query")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
            if (query.length > 500) {
                errors.add(ValidationError("QUERY_TOO_LONG", "SearchHistory[$i]: query exceeds 500 chars", module = BackupSection.SEARCH_HISTORY.key, severity = Severity.WARNING))
            }
        }
    }

    private fun validateListeningStats(array: JsonArray, errors: MutableList<ValidationError>) {
        val seenSongIds = mutableSetOf<String>()
        array.forEachIndexed { i, element ->
            if (!element.isJsonObject) {
                errors.add(ValidationError("INVALID_STAT_ENTRY", "ListeningStats[$i]: entry is not a JSON object", module = BackupSection.LISTENING_STATS.key, severity = Severity.WARNING))
                return@forEachIndexed
            }
            val obj = element.asJsonObject
            val songId = readStringField(obj, "songId", "song_id")?.trim()
            if (songId.isNullOrEmpty()) {
                errors.add(ValidationError("MISSING_SONG_ID", "ListeningStats[$i]: missing songId", module = BackupSection.LISTENING_STATS.key, severity = Severity.WARNING))
            } else if (!seenSongIds.add(songId)) {
                errors.add(ValidationError("DUPLICATE_SONG_ID", "ListeningStats[$i]: duplicate songId '$songId'", module = BackupSection.LISTENING_STATS.key, severity = Severity.WARNING))
            }

            val playCount = readNumericField(obj, "play_count", "playCount", "score", "plays")
            if (playCount.present && (playCount.value == null || playCount.value < 0L)) {
                errors.add(ValidationError("NEGATIVE_PLAY_COUNT", "ListeningStats[$i]: invalid play count", module = BackupSection.LISTENING_STATS.key, severity = Severity.WARNING))
            }
            val totalDuration = readNumericField(obj, "total_play_duration_ms", "totalPlayDurationMs", "totalDuration", "total_duration", "durationMs", "duration_ms")
            if (totalDuration.present && (totalDuration.value == null || totalDuration.value < 0L)) {
                errors.add(ValidationError("NEGATIVE_TOTAL_DURATION", "ListeningStats[$i]: invalid total duration", module = BackupSection.LISTENING_STATS.key, severity = Severity.WARNING))
            }
            val lastPlayed = readNumericField(obj, "last_played_timestamp", "lastPlayedTimestamp", "lastPlayedTimestampMs", "lastPlayedAt", "last_played_at", "timestamp")
            if (lastPlayed.present && (lastPlayed.value == null || lastPlayed.value < 0L)) {
                errors.add(ValidationError("INVALID_LAST_PLAYED_TIMESTAMP", "ListeningStats[$i]: invalid last played timestamp", module = BackupSection.LISTENING_STATS.key, severity = Severity.WARNING))
            }
        }
    }

    private fun validatePlaybackHistory(array: JsonArray, errors: MutableList<ValidationError>) {
        array.forEachIndexed { i, element ->
            if (!element.isJsonObject) return@forEachIndexed
            val obj = element.asJsonObject
            val duration = readNumericField(obj, "durationMs", "duration_ms")
            if (duration.present && (duration.value == null || duration.value < 0L)) {
                errors.add(ValidationError("NEGATIVE_DURATION", "PlaybackHistory[$i]: negative duration", module = BackupSection.PLAYBACK_HISTORY.key, severity = Severity.WARNING))
            }
        }
    }

    private fun validatePlaylists(obj: JsonObject, errors: MutableList<ValidationError>) {
        val playlistsArray = obj.getAsJsonArray("playlists")
        if (playlistsArray != null && playlistsArray.size() > MAX_ENTRIES_PER_MODULE) {
            errors.add(
                ValidationError(
                    "TOO_MANY_ENTRIES",
                    "Module '${BackupSection.PLAYLISTS.key}' has ${playlistsArray.size()} playlists (max $MAX_ENTRIES_PER_MODULE).",
                    module = BackupSection.PLAYLISTS.key
                )
            )
            return
        }
        playlistsArray?.forEachIndexed { index, element ->
            if (!element.isJsonObject) {
                errors.add(ValidationError("INVALID_PLAYLIST_ENTRY", "Playlists[$index] is not a JSON object.", module = BackupSection.PLAYLISTS.key, severity = Severity.WARNING))
                return@forEachIndexed
            }
            val playlistObj = element.asJsonObject
            if (playlistObj.get("id")?.takeIf { it.isJsonPrimitive }?.asString.isNullOrBlank()) {
                errors.add(ValidationError("MISSING_PLAYLIST_ID", "Playlists[$index] is missing id.", module = BackupSection.PLAYLISTS.key, severity = Severity.WARNING))
            }
            if (playlistObj.get("name")?.takeIf { it.isJsonPrimitive }?.asString.isNullOrBlank()) {
                errors.add(ValidationError("MISSING_PLAYLIST_NAME", "Playlists[$index] is missing name.", module = BackupSection.PLAYLISTS.key, severity = Severity.WARNING))
            }
        }
        val sortOption = obj.get("sortOption")?.takeIf { it.isJsonPrimitive }?.asString
        if (sortOption != null && sortOption.length > 200) {
            errors.add(ValidationError("INVALID_SORT_OPTION", "sortOption looks invalid (too long).", module = BackupSection.PLAYLISTS.key, severity = Severity.WARNING))
        }
    }

    private fun validateSettings(obj: JsonObject, errors: MutableList<ValidationError>) {
        val preferences = obj.getAsJsonArray("preferences")
        validatePreferenceEntries(preferences, BackupSection.SETTINGS.key, errors)
        val transitions = obj.getAsJsonArray("transitionRules")
        transitions?.forEachIndexed { i, element ->
            if (!element.isJsonObject) return@forEachIndexed
            val settings = element.asJsonObject.getAsJsonObject("settings") ?: return@forEachIndexed
            val durationMs = settings.get("durationMs")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
            if (durationMs < 0 || durationMs > 30_000) {
                errors.add(ValidationError("INVALID_TRANSITION_DURATION", "TransitionRules[$i]: duration out of range", module = BackupSection.SETTINGS.key, severity = Severity.WARNING))
            }
        }
    }

    private fun validateCollectionSize(obj: JsonObject, arrayKey: String, errors: MutableList<ValidationError>) {
        val array = obj.getAsJsonArray(arrayKey) ?: return
        if (array.size() > MAX_ENTRIES_PER_MODULE) {
            errors.add(
                ValidationError(
                    "TOO_MANY_ENTRIES",
                    "Module array '$arrayKey' has ${array.size()} entries (max $MAX_ENTRIES_PER_MODULE).",
                    module = arrayKey
                )
            )
        }
    }

    private fun validatePreferenceEntries(jsonElement: JsonElement?, moduleKey: String, errors: MutableList<ValidationError>) {
        if (jsonElement == null || !jsonElement.isJsonArray) return
        jsonElement.asJsonArray.forEachIndexed { i, element ->
            if (!element.isJsonObject) return@forEachIndexed
            val obj = element.asJsonObject
            val key = obj.get("key")?.takeIf { it.isJsonPrimitive }?.asString
            val type = obj.get("type")?.takeIf { it.isJsonPrimitive }?.asString
            if (key.isNullOrBlank()) {
                errors.add(ValidationError("MISSING_PREF_KEY", "Preference[$i]: missing key", module = moduleKey, severity = Severity.WARNING))
            }
            if (type == null || type !in VALID_PREF_TYPES) {
                errors.add(ValidationError("INVALID_PREF_TYPE", "Preference[$i]: invalid type '$type'", module = moduleKey, severity = Severity.WARNING))
            }
        }
    }

    private fun readStringField(obj: JsonObject, vararg keys: String): String? {
        return keys.asSequence()
            .mapNotNull { key ->
                obj.get(key)
                    ?.takeIf { it.isJsonPrimitive }
                    ?.asString
            }
            .firstOrNull()
    }

    private fun readNumericField(obj: JsonObject, vararg keys: String): NumericFieldResult {
        keys.forEach { key ->
            val primitive = obj.get(key)
                ?.takeIf { it.isJsonPrimitive }
                ?.asJsonPrimitive
                ?: return@forEach
            return when {
                primitive.isNumber -> NumericFieldResult(present = true, value = primitive.asNumber.toLong())
                primitive.isString -> NumericFieldResult(present = true, value = primitive.asString.toLongOrNull())
                else -> NumericFieldResult(present = true, value = null)
            }
        }
        return NumericFieldResult(present = false, value = null)
    }
}
