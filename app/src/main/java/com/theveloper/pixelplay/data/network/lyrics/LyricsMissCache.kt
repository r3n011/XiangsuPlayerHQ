package com.theveloper.pixelplay.data.network.lyrics

import android.content.Context
import java.io.File
import java.util.Locale

/**
 * 在线歌词「未找到」的短期记忆。
 *
 * 冷门/无版权歌曲每次播放都会把所有来源重新打一遍，既慢又浪费流量。
 * 这里把失败结果按「歌名|歌手|时长|当前启用的来源」记下来，默认 24 小时内
 * 自动加载直接跳过网络；手动搜索与强制刷新不受影响。
 *
 * 用 TSV 文件存储（没有 Room 迁移成本），上限 [maxEntries] 条，写入时按时间裁剪。
 */
internal class LyricsMissCache(
    context: Context,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {

    private val file = File(context.filesDir, "lyrics/lyrics_misses.tsv")

    @Synchronized
    fun shouldSkip(key: String): Boolean {
        val entries = load()
        val timestamp = entries[key] ?: return false
        if (System.currentTimeMillis() - timestamp > ttlMs) {
            entries.remove(key)
            store(entries)
            return false
        }
        return true
    }

    @Synchronized
    fun recordMiss(key: String) {
        if (key.isBlank()) return
        val entries = load()
        entries[key] = System.currentTimeMillis()
        store(entries)
    }

    @Synchronized
    fun recordHit(key: String) {
        if (key.isBlank()) return
        val entries = load()
        if (entries.remove(key) != null) {
            store(entries)
        }
    }

    /** 清理全部失败记忆（设置里「重置歌词」时调用）。 */
    @Synchronized
    fun clear() {
        runCatching { if (file.exists()) file.delete() }
    }

    private fun load(): MutableMap<String, Long> {
        if (!file.exists()) return mutableMapOf()
        return runCatching {
            val now = System.currentTimeMillis()
            file.readLines(Charsets.UTF_8)
                .mapNotNull { line ->
                    val separator = line.lastIndexOf('\t')
                    if (separator <= 0) return@mapNotNull null
                    val key = line.substring(0, separator)
                    val timestamp = line.substring(separator + 1).toLongOrNull() ?: return@mapNotNull null
                    if (now - timestamp > ttlMs) null else key to timestamp
                }
                .toMap(mutableMapOf())
        }.getOrElse { mutableMapOf() }
    }

    private fun store(entries: Map<String, Long>) {
        runCatching {
            file.parentFile?.mkdirs()
            val trimmed = entries.entries
                .sortedByDescending { it.value }
                .take(maxEntries)
            val text = trimmed.joinToString(separator = "\n") { (key, timestamp) -> "$key\t$timestamp" }
            file.writeText(text, Charsets.UTF_8)
        }
    }

    companion object {
        const val DEFAULT_TTL_MS = 24L * 60L * 60L * 1000L
        const val DEFAULT_MAX_ENTRIES = 500

        /** 归一化 key：歌名 / 歌手 / 时长 / 本次启用的来源集合。 */
        fun buildKey(title: String, artist: String, durationMs: Long, enabledProviders: Collection<String>): String {
            val normalizedTitle = title.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
            val normalizedArtist = artist.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
            val durationSec = if (durationMs > 0L) durationMs / 1000L else 0L
            val providerFingerprint = enabledProviders.sorted().joinToString(",")
            return "$normalizedTitle|$normalizedArtist|$durationSec|$providerFingerprint"
        }
    }
}
