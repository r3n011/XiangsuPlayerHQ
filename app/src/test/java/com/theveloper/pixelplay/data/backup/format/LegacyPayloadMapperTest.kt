package com.theveloper.pixelplay.data.backup.format

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** v3 旧模块 key → v4 18 模块映射（只做 key/payload 变换，不落库）。 */
class LegacyPayloadMapperTest {

    private val mapper = LegacyPayloadMapper()
    private val gson = GsonBuilder().serializeNulls().create()

    @Test
    fun `merges global_settings quick_fill equalizer and transitions into settings`() {
        val mapped = mapper.mapToV4(
            gson,
            mapOf(
                "global_settings" to """[{"key":"app_theme_mode","type":"string","stringValue":"dark"}]""",
                "quick_fill" to """[{"key":"quick_fill_enabled","type":"boolean","booleanValue":true}]""",
                "equalizer" to """[{"key":"equalizer_enabled","type":"boolean","booleanValue":true}]""",
                "transitions" to """[{"id":1,"playlistId":"p1","settings":{"mode":"CROSSFADE","durationMs":2000}}]"""
            )
        )

        assertFalse("global_settings" in mapped)
        assertFalse("quick_fill" in mapped)
        assertFalse("equalizer" in mapped)
        assertFalse("transitions" in mapped)

        val settings = JsonParser.parseString(mapped.getValue("settings")).asJsonObject
        val keys = settings.getAsJsonArray("preferences").map { it.asJsonObject.get("key").asString }
        assertEquals(listOf("app_theme_mode", "quick_fill_enabled", "equalizer_enabled"), keys)
        assertEquals(1, settings.getAsJsonArray("transitionRules").size())
    }

    @Test
    fun `settings always carries a transitionRules array`() {
        val mapped = mapper.mapToV4(
            gson,
            mapOf("global_settings" to """[{"key":"app_theme_mode","type":"string","stringValue":"dark"}]""")
        )

        val settings = JsonParser.parseString(mapped.getValue("settings")).asJsonObject
        assertEquals(0, settings.getAsJsonArray("transitionRules").size())
    }

    @Test
    fun `engagement_stats becomes listening_stats with the same payload`() {
        val payload = """[{"songId":"song-1","playCount":3,"totalPlayDurationMs":1200,"lastPlayedTimestamp":100}]"""
        val mapped = mapper.mapToV4(gson, mapOf("engagement_stats" to payload))

        assertFalse("engagement_stats" in mapped)
        assertEquals(payload, mapped.getValue("listening_stats"))
    }

    @Test
    fun `artist_images becomes library artists`() {
        val mapped = mapper.mapToV4(
            gson,
            mapOf(
                "artist_images" to """[{"artistName":"Nayina","imageUrl":"https://cdn.example.com/a.jpg"}]"""
            )
        )

        assertFalse("artist_images" in mapped)
        val artists = JsonParser.parseString(mapped.getValue("library"))
            .asJsonObject.getAsJsonArray("artists")
        assertEquals(1, artists.size())
        val artist = artists[0].asJsonObject
        assertEquals("Nayina", artist.get("name").asString)
        assertEquals("https://cdn.example.com/a.jpg", artist.get("imageUrl").asString)
    }

    @Test
    fun `ai_usage_logs becomes ai usageLogs with canonical fields`() {
        val mapped = mapper.mapToV4(
            gson,
            mapOf(
                "ai_usage_logs" to """[{"timestamp":100,"provider":"openai","model":"gpt","prompt_type":"chat","promptTokens":5,"output_tokens":6,"thoughtTokens":7}]"""
            )
        )

        assertFalse("ai_usage_logs" in mapped)
        val usage = JsonParser.parseString(mapped.getValue("ai"))
            .asJsonObject.getAsJsonArray("usageLogs")
        assertEquals(1, usage.size())
        val entry = usage[0].asJsonObject
        assertEquals(100L, entry.get("timestampMs").asLong)
        assertEquals("openai", entry.get("provider").asString)
        assertEquals("chat", entry.get("promptType").asString)
        assertEquals(5, entry.get("promptTokens").asInt)
        assertEquals(6, entry.get("outputTokens").asInt)
        assertEquals(7, entry.get("thoughtTokens").asInt)
    }

    @Test
    fun `cookies become credentials cookie strings`() {
        val mapped = mapper.mapToV4(
            gson,
            mapOf(
                "cookies" to """{"netease":{"MUSIC_U":"abc","__csrf":"xyz"},"kugou":{"token":"t"},"unknown":{"a":"b"}}"""
            )
        )

        assertFalse("cookies" in mapped)
        val credentials = JsonParser.parseString(mapped.getValue("credentials")).asJsonObject
        assertEquals("MUSIC_U=abc; __csrf=xyz", credentials.getAsJsonObject("netease").get("cookies").asString)
        assertEquals("token=t", credentials.getAsJsonObject("kugou").get("cookies").asString)
        assertFalse(credentials.has("unknown"))
    }

    @Test
    fun `v4 modules pass through untouched`() {
        val favorites = """[{"songId":"song-1","timestampMs":1,"song":null}]"""
        val assets = """{"files":[]}"""
        val mapped = mapper.mapToV4(
            gson,
            mapOf(
                "favorites" to favorites,
                "assets" to assets,
                "global_settings" to """[{"key":"app_theme_mode","type":"string","stringValue":"dark"}]"""
            )
        )

        assertEquals(favorites, mapped.getValue("favorites"))
        assertEquals(assets, mapped.getValue("assets"))
        assertTrue("settings" in mapped)
    }

    @Test
    fun `empty legacy backup stays empty`() {
        assertTrue(mapper.mapToV4(gson, emptyMap()).isEmpty())
    }
}
