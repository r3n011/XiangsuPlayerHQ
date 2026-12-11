package com.theveloper.pixelplay.data.backup.validation

import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModuleSchemaValidatorTest {

    private val sanitizer = ContentSanitizer()
    private val validator = ModuleSchemaValidator(sanitizer)

    @Test
    fun `valid favorites array passes validation`() {
        val payload = """[{"songId": "123", "timestampMs": 1700000000000, "song": null}]"""
        val result = validator.validate(BackupSection.FAVORITES, payload)
        assertTrue(result.isValid())
    }

    @Test
    fun `invalid JSON fails validation`() {
        val payload = "not valid json{"
        val result = validator.validate(BackupSection.FAVORITES, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val errors = (result as BackupValidationResult.Invalid).fatalErrors
        assertTrue(errors.any { it.code == "INVALID_JSON" })
    }

    @Test
    fun `non-array module fails validation`() {
        val payload = """{"key": "value"}"""
        val result = validator.validate(BackupSection.FAVORITES, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        assertTrue((result as BackupValidationResult.Invalid).fatalErrors.any { it.code == "NOT_ARRAY" })
    }

    @Test
    fun `object module rejects an array payload`() {
        val result = validator.validate(BackupSection.LIBRARY, "[]")
        assertTrue(result is BackupValidationResult.Invalid)
        assertTrue((result as BackupValidationResult.Invalid).fatalErrors.any { it.code == "NOT_OBJECT" })
    }

    @Test
    fun `favorites with invalid songId emits warning`() {
        val payload = """[{"songId": "", "timestampMs": 1700000000000}]"""
        val result = validator.validate(BackupSection.FAVORITES, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "INVALID_SONG_ID" })
    }

    @Test
    fun `favorites with snake case song id pass validation`() {
        val payload = """[{"song_id": "123", "timestampMs": 1700000000000}]"""
        val result = validator.validate(BackupSection.FAVORITES, payload)
        assertTrue(result.isValid())
    }

    @Test
    fun `library object with songs array passes validation`() {
        val payload = """{"songs": [{"songId": "1"}], "albums": [], "artists": []}"""
        val result = validator.validate(BackupSection.LIBRARY, payload)
        assertTrue(result.isValid())
    }

    @Test
    fun `playback history with negative duration emits warning`() {
        val payload = """[{"songId": "123", "playedAtMs": 1700000000000, "durationMs": -500}]"""
        val result = validator.validate(BackupSection.PLAYBACK_HISTORY, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "NEGATIVE_DURATION" })
    }

    @Test
    fun `search history with over long query emits warning`() {
        val payload = """[{"query": "${"a".repeat(501)}", "timestampMs": 1}]"""
        val result = validator.validate(BackupSection.SEARCH_HISTORY, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "QUERY_TOO_LONG" })
    }

    @Test
    fun `settings preference entries with valid types pass`() {
        val payload = """{
            "preferences": [
                {"key": "app_theme_mode", "type": "string", "stringValue": "dark"},
                {"key": "crossfade_duration", "type": "int", "intValue": 5},
                {"key": "haptics_enabled", "type": "boolean", "booleanValue": true}
            ],
            "transitionRules": []
        }"""
        val result = validator.validate(BackupSection.SETTINGS, payload)
        assertTrue(result.isValid())
    }

    @Test
    fun `settings preference entries with invalid type emit warning`() {
        val payload = """{"preferences": [{"key": "app_theme_mode", "type": "invalid_type", "stringValue": "dark"}]}"""
        val result = validator.validate(BackupSection.SETTINGS, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "INVALID_PREF_TYPE" })
    }

    @Test
    fun `settings transition rules with out-of-range duration emit warning`() {
        val payload = """{
            "preferences": [],
            "transitionRules": [{"id": 1, "playlistId": "p1", "settings": {"durationMs": 50000}}]
        }"""
        val result = validator.validate(BackupSection.SETTINGS, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "INVALID_TRANSITION_DURATION" })
    }

    @Test
    fun `listening stats with negative play count emit warning`() {
        val payload = """[{"songId": "123", "playCount": -1, "totalPlayDurationMs": 0}]"""
        val result = validator.validate(BackupSection.LISTENING_STATS, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "NEGATIVE_PLAY_COUNT" })
    }

    @Test
    fun `listening stats with missing song id and invalid numbers emit warnings`() {
        val payload = """[{"playCount": "oops", "totalDuration": -5, "lastPlayedTimestamp": "bad"}]"""
        val result = validator.validate(BackupSection.LISTENING_STATS, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "MISSING_SONG_ID" })
        assertTrue(warnings.any { it.code == "NEGATIVE_PLAY_COUNT" })
        assertTrue(warnings.any { it.code == "NEGATIVE_TOTAL_DURATION" })
        assertTrue(warnings.any { it.code == "INVALID_LAST_PLAYED_TIMESTAMP" })
    }

    @Test
    fun `listening stats with duplicate song ids emit warning`() {
        val payload = """[
            {"songId": "123", "playCount": 1},
            {"songId": "123", "playCount": 2}
        ]"""
        val result = validator.validate(BackupSection.LISTENING_STATS, payload)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "DUPLICATE_SONG_ID" })
    }

    @Test
    fun `credentials object payload passes schema validation`() {
        val payload = """{"aiKeys": {}, "netease": {"cookies": ""}}"""
        val result = validator.validate(BackupSection.CREDENTIALS, payload)
        assertTrue(result.isValid())
    }

    @Test
    fun `empty array passes validation`() {
        val payload = "[]"
        val result = validator.validate(BackupSection.FAVORITES, payload)
        assertTrue(result.isValid())
    }
}
