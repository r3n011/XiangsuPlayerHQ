package com.theveloper.pixelplay.data.backup.match

import com.theveloper.pixelplay.data.backup.model.SongRef
import java.util.Locale

/** 本地歌曲匹配候选（纯数据，方便 JVM 单测）。 */
data class LocalSongCandidate(
    val id: Long,
    val songId: String,
    val externalId: String?,
    val filePath: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long
)

/**
 * 跨端歌曲匹配（docs/backup-format-v4.md §6）：
 *
 * 1. `songId` 完全一致
 * 2. `externalId` 一致
 * 3. `filePath` 相对路径一致
 * 4. `title + artist` 归一化
 * 5. `album + durationMs`（±2000ms）
 *
 * 任一步出现多个候选视为「不唯一」，返回 null 计入 unmatched。
 */
object SongMatcher {

    const val DURATION_TOLERANCE_MS = 2_000L

    fun normalize(text: String): String {
        if (text.isBlank()) return ""
        return text.lowercase(Locale.ROOT)
            .replace(NORMALIZE_REGEX, "")
    }

    fun match(ref: SongRef, candidates: List<LocalSongCandidate>): LocalSongCandidate? {
        if (candidates.isEmpty()) return null

        // Gson 反序列化旧的/跨端 payload 时可能缺字段（字段值实际为 null），
        // 这里统一用 orEmpty() 兜底，避免整个恢复因 NPE 中断。

        // 1. songId
        ref.songId.orEmpty().takeIf { it.isNotBlank() }?.let { id ->
            unique(candidates.filter { it.songId == id })?.let { return it }
            if (candidates.count { it.songId == id } > 1) return null
        }

        // 2. externalId
        ref.externalId?.takeIf { it.isNotBlank() }?.let { externalId ->
            val hits = candidates.filter { it.externalId == externalId }
            unique(hits)?.let { return it }
            if (hits.size > 1) return null
        }

        // 3. 相对 filePath
        val normalizedPath = normalizePath(ref.filePath.orEmpty())
        if (normalizedPath.isNotBlank()) {
            val hits = candidates.filter { normalizePath(it.filePath) == normalizedPath }
            unique(hits)?.let { return it }
            if (hits.size > 1) return null
        }

        // 4. title + artist
        val titleKey = normalize(ref.title.orEmpty())
        val artistKey = normalize(ref.artist.orEmpty())
        if (titleKey.isNotBlank() && artistKey.isNotBlank()) {
            val hits = candidates.filter {
                normalize(it.title) == titleKey && normalize(it.artist) == artistKey
            }
            unique(hits)?.let { return it }
            if (hits.size > 1) return null
        }

        // 5. album + duration（±2000ms）
        val albumKey = normalize(ref.album.orEmpty())
        if (albumKey.isNotBlank() && ref.durationMs > 0) {
            val hits = candidates.filter {
                normalize(it.album) == albumKey &&
                    kotlin.math.abs(it.durationMs - ref.durationMs) <= DURATION_TOLERANCE_MS
            }
            unique(hits)?.let { return it }
        }

        return null
    }

    fun normalizePath(path: String): String {
        if (path.isBlank()) return ""
        var value = path.replace('\\', '/').trim().lowercase(Locale.ROOT)
        ROOT_PREFIXES.forEach { prefix ->
            if (value.startsWith(prefix)) value = value.removePrefix(prefix)
        }
        return value.trimStart('/')
    }

    private fun unique(hits: List<LocalSongCandidate>): LocalSongCandidate? =
        if (hits.size == 1) hits.first() else null

    private val NORMALIZE_REGEX = Regex("[\\s\\p{Punct}\\u3000-\\u303F\\uFF00-\\uFFEF]")

    private val ROOT_PREFIXES = listOf(
        "/storage/emulated/0/",
        "/storage/self/primary/",
        "/sdcard/",
        "/mnt/sdcard/",
        "/data/",
    )
}
