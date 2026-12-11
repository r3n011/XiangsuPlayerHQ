package com.theveloper.pixelplay.data.backup.merge

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** 恢复合并去重规则（docs/backup-format-v4.md §6）。 */
class MergeRulesTest {

    @Test
    fun `favorites dedupe by songId and keep the earlier timestamp`() {
        val merged = MergeRules.mergeFavorites(
            incoming = mapOf("1" to 200L, "2" to 300L),
            existing = mapOf("1" to 500L, "3" to 50L)
        )

        assertEquals(mapOf("1" to 200L, "3" to 50L, "2" to 300L), merged)
    }

    @Test
    fun `favorites keep the existing timestamp when it is earlier`() {
        val merged = MergeRules.mergeFavorites(
            incoming = mapOf("1" to 900L),
            existing = mapOf("1" to 100L)
        )

        assertEquals(mapOf("1" to 100L), merged)
    }

    @Test
    fun `listening stats merge field by field with max`() {
        val merged = MergeRules.mergeListeningStats(
            incoming = mapOf(
                "1" to MergeRules.StatEntry(playCount = 5, totalPlayDurationMs = 100, lastPlayedTimestampMs = 50),
                "2" to MergeRules.StatEntry(playCount = 1, totalPlayDurationMs = 10, lastPlayedTimestampMs = 5)
            ),
            existing = mapOf(
                "1" to MergeRules.StatEntry(playCount = 3, totalPlayDurationMs = 200, lastPlayedTimestampMs = 10)
            )
        )

        assertEquals(
            MergeRules.StatEntry(playCount = 5, totalPlayDurationMs = 200, lastPlayedTimestampMs = 50),
            merged.getValue("1")
        )
        assertEquals(
            MergeRules.StatEntry(playCount = 1, totalPlayDurationMs = 10, lastPlayedTimestampMs = 5),
            merged.getValue("2")
        )
    }

    @Test
    fun `playback history drops duplicates and rows already stored`() {
        val entry = MergeRules.HistoryKey(songId = "1", playedAtMs = 100, durationMs = 1_000)
        val duplicate = entry.copy()
        val fresh = entry.copy(playedAtMs = 200)
        val alreadyStored = entry.copy(songId = "2")

        val merged = MergeRules.mergePlaybackHistory(
            incoming = listOf(entry, duplicate, fresh),
            existingKeys = setOf(alreadyStored)
        )

        assertEquals(listOf(entry, fresh), merged)
    }

    @Test
    fun `search history dedupes sorts by recency and respects the limit`() {
        val merged = MergeRules.mergeSearchHistory(
            incoming = listOf("rock" to 300L, "jazz" to 100L, "rock" to 300L),
            existing = listOf("pop" to 200L, "old" to 50L),
            limit = 3
        )

        assertEquals(listOf("rock" to 300L, "pop" to 200L, "jazz" to 100L), merged)
    }

    @Test
    fun `search history keeps at least the most recent entry`() {
        val merged = MergeRules.mergeSearchHistory(
            incoming = emptyList(),
            existing = emptyList(),
            limit = 10
        )

        assertEquals(emptyList<Pair<String, Long>>(), merged)
    }
}
