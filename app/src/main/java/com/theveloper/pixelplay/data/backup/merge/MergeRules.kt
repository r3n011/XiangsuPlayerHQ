package com.theveloper.pixelplay.data.backup.merge

/**
 * 备份合并去重规则（纯逻辑，便于 JVM 单测；恢复语义见 docs/backup-format-v4.md §6）。
 */
object MergeRules {

    /** 听歌流水去重键。 */
    data class HistoryKey(
        val songId: String,
        val playedAtMs: Long,
        val durationMs: Long
    )

    /** 听歌统计合并单元。 */
    data class StatEntry(
        val playCount: Int,
        val totalPlayDurationMs: Long,
        val lastPlayedTimestampMs: Long
    )

    /** favorites：按 songId 去重，保留较早 timestamp。 */
    fun mergeFavorites(incoming: Map<String, Long>, existing: Map<String, Long>): Map<String, Long> {
        val result = existing.toMutableMap()
        incoming.forEach { (songId, timestamp) ->
            val current = result[songId]
            result[songId] = if (current == null) timestamp else minOf(current, timestamp)
        }
        return result
    }

    /** listening_stats：按 songId 合并取 max。 */
    fun mergeListeningStats(
        incoming: Map<String, StatEntry>,
        existing: Map<String, StatEntry>
    ): Map<String, StatEntry> {
        val result = existing.toMutableMap()
        incoming.forEach { (songId, stat) ->
            result[songId] = result[songId]?.let { maxOf(it, stat) } ?: stat
        }
        return result
    }

    fun maxOf(a: StatEntry, b: StatEntry): StatEntry = StatEntry(
        playCount = maxOf(a.playCount, b.playCount),
        totalPlayDurationMs = maxOf(a.totalPlayDurationMs, b.totalPlayDurationMs),
        lastPlayedTimestampMs = maxOf(a.lastPlayedTimestampMs, b.lastPlayedTimestampMs)
    )

    /** playback_history：按 (songId, playedAtMs, durationMs) 去重。 */
    fun mergePlaybackHistory(
        incoming: List<HistoryKey>,
        existingKeys: Set<HistoryKey>
    ): List<HistoryKey> = incoming.distinct().filterNot { it in existingKeys }

    /** search_history：按 (query, timestampMs) 去重，保留最近 limit 条。 */
    fun mergeSearchHistory(
        incoming: List<Pair<String, Long>>,
        existing: List<Pair<String, Long>>,
        limit: Int
    ): List<Pair<String, Long>> {
        val merged = (existing + incoming).distinct()
        return merged.sortedByDescending { it.second }.take(limit)
    }
}
