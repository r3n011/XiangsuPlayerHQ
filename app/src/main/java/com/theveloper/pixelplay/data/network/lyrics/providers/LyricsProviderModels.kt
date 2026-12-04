package com.theveloper.pixelplay.data.network.lyrics.providers

import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.data.model.Song

/**
 * 在线歌词来源的稳定标识。
 *
 * 新增来源时只需在这里加一个枚举值，并在
 * [com.theveloper.pixelplay.data.preferences.ApiProviderPreferences] 与设置页里补上开关，
 * 编排器会自动按用户顺序纳入。
 */
enum class LyricsProviderId(
    val displayName: String,
    val supportsSynced: Boolean,
    val supportsWordSync: Boolean,
    val attributionUrl: String? = null,
) {
    NETEASE("NetEase", supportsSynced = true, supportsWordSync = false, attributionUrl = "https://music.163.com"),
    AMLL("AMLL", supportsSynced = true, supportsWordSync = true, attributionUrl = "https://amll.dev"),
    BUILT_IN("QQ/KuGou/Kuwo/Migu", supportsSynced = true, supportsWordSync = false),
    KUGOU("KuGou", supportsSynced = true, supportsWordSync = true, attributionUrl = "https://www.kugou.com"),
    BILIBILI("Bilibili subtitles", supportsSynced = true, supportsWordSync = false, attributionUrl = "https://www.bilibili.com"),
    LRCLIB("LRCLIB", supportsSynced = true, supportsWordSync = true, attributionUrl = "https://lrclib.net"),
    LRC_RED("lrc.red", supportsSynced = true, supportsWordSync = true, attributionUrl = "https://lrc.red"),
    BETTER_LYRICS("Better Lyrics", supportsSynced = true, supportsWordSync = true, attributionUrl = "https://betterlyrics.org"),
    PAXSENIX("Apple Music", supportsSynced = true, supportsWordSync = true, attributionUrl = "https://lyrics.paxsenix.org"),
    LYRICS_OVH("Lyrics.ovh", supportsSynced = false, supportsWordSync = false, attributionUrl = "https://lyrics.ovh");

    companion object {
        val DEFAULT_ORDER: List<LyricsProviderId> = listOf(
            NETEASE,
            AMLL,
            BUILT_IN,
            KUGOU,
            BILIBILI,
            LRCLIB,
            LRC_RED,
            BETTER_LYRICS,
            PAXSENIX,
            LYRICS_OVH,
        )

        fun fromNameOrNull(name: String?): LyricsProviderId? =
            entries.firstOrNull { it.name == name?.trim() }

        fun parseOrder(raw: String?): List<LyricsProviderId> {
            val parsed = raw.orEmpty()
                .split(',')
                .mapNotNull(::fromNameOrNull)
                .distinct()
            val missing = DEFAULT_ORDER.filterNot { it in parsed }
            return parsed + missing
        }
    }
}

enum class LyricsSearchStrategy(val displayName: String, val storageValue: String) {
    /** 所有来源并发竞速，先返回可用结果者胜出，同步结果有短暂宽限。 */
    AUTO_FASTEST("Auto (fastest)", "AUTO_FASTEST"),

    /** 严格按用户配置的来源顺序逐个尝试。 */
    PRIORITY_ORDER("Priority order", "PRIORITY_ORDER");

    companion object {
        fun fromStorage(raw: String?): LyricsSearchStrategy =
            entries.firstOrNull { it.storageValue == raw?.trim() } ?: AUTO_FASTEST
    }
}

/**
 * 一次歌词查找的查询条件。
 *
 * [song] 只有部分来源需要（网易云 id、lx hash、B 站 bvid 等），
 * 纯关键词来源只使用标题/歌手/专辑/时长。
 */
data class LyricsQuery(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val song: Song? = null,
) {
    val durationSec: Double? get() = durationMs.takeIf { it > 0L }?.div(1000.0)
}

/**
 * 单个来源返回的歌词候选。
 *
 * [rawLyrics] 统一为 enhanced-LRC（逐字用 `<mm:ss.xx>` 标签），
 * TTML / KuGou / VTT 等格式在来源内部转换完成后再返回。
 */
data class LyricsProviderCandidate(
    val externalId: String,
    val providerId: LyricsProviderId,
    val title: String,
    val artistName: String,
    val albumName: String = "",
    val durationSec: Double? = null,
    val rawLyrics: String,
    val hasSyncedContent: Boolean,
    val hasWordSync: Boolean = false,
    val attributionUrl: String? = providerId.attributionUrl,
    /** 内部来源（网易云/AMLL/内置源/B 站）已经解析好，避免二次解析。 */
    val parsedLyrics: Lyrics? = null,
) {
    val compositeId: String get() = "${providerId.name}:$externalId"
}

interface LyricsProvider {
    val id: LyricsProviderId

    /** 该来源的单次搜索超时。平台精确来源（网易云/内置源）允许稍长，关键词来源保持短超时。 */
    val timeoutMs: Long get() = 4_500L

    suspend fun search(query: LyricsQuery): List<LyricsProviderCandidate>
}

/**
 * 把仓库内部已有的取词逻辑（网易云 / AMLL / 内置源 / B 站 / 酷狗 hash）包装成 Provider。
 *
 * [isAvailable] 用于「只有网易云歌才查 AMLL」这类前置判断，避免无意义的并发请求。
 */
class InlineLyricsProvider(
    override val id: LyricsProviderId,
    override val timeoutMs: Long = 4_500L,
    private val isAvailable: (LyricsQuery) -> Boolean = { true },
    private val loader: suspend (LyricsQuery) -> Lyrics?,
) : LyricsProvider {

    override suspend fun search(query: LyricsQuery): List<LyricsProviderCandidate> {
        if (!isAvailable(query)) return emptyList()
        val lyrics = loader(query) ?: return emptyList()
        if (lyrics.synced.isNullOrEmpty() && lyrics.plain.isNullOrEmpty()) return emptyList()
        val raw = LyricsLrcCodec.toEnhancedLrc(lyrics)
        if (raw.isBlank()) return emptyList()
        return listOf(
            LyricsProviderCandidate(
                externalId = buildString {
                    append(id.name.lowercase())
                    append(':')
                    append(query.song?.id ?: query.title)
                    append(':')
                    append(query.durationMs)
                },
                providerId = id,
                title = query.song?.title ?: query.title,
                artistName = query.song?.displayArtist ?: query.artist,
                albumName = query.song?.album ?: query.album,
                durationSec = query.durationSec,
                rawLyrics = raw,
                hasSyncedContent = !lyrics.synced.isNullOrEmpty(),
                hasWordSync = lyrics.synced?.any { !it.words.isNullOrEmpty() } == true,
                parsedLyrics = lyrics,
            )
        )
    }
}

/** 内部来源返回的 [Lyrics] → enhanced LRC，保留逐字/翻译，便于落库与再次解析。 */
object LyricsLrcCodec {

    fun toEnhancedLrc(lyrics: Lyrics): String {
        val synced = lyrics.synced
        if (!synced.isNullOrEmpty()) {
            return synced.sortedBy { it.time }.flatMap { line ->
                val timestamp = formatTimestamp(line.time)
                val main = if (!line.words.isNullOrEmpty()) {
                    line.words.joinToString(separator = "") { word ->
                        "${formatWordTimestamp(word.time)}${word.word}"
                    }
                } else {
                    line.line
                }
                buildList {
                    add("$timestamp$main")
                    if (!line.translation.isNullOrBlank()) {
                        line.translation.lines()
                            .filter { it.isNotBlank() }
                            .forEach { add("$timestamp$it") }
                    }
                }
            }.joinToString("\n")
        }
        return lyrics.plain?.joinToString("\n").orEmpty()
    }

    private fun formatTimestamp(timeMs: Int): String {
        val total = timeMs.coerceAtLeast(0)
        val minutes = total / 60_000
        val seconds = (total % 60_000) / 1_000
        val hundredths = (total % 1_000) / 10
        return "[%02d:%02d.%02d]".format(minutes, seconds, hundredths)
    }

    private fun formatWordTimestamp(timeMs: Int): String {
        val total = timeMs.coerceAtLeast(0)
        val minutes = total / 60_000
        val seconds = (total % 60_000) / 1_000
        val hundredths = (total % 1_000) / 10
        return "<%02d:%02d.%02d>".format(minutes, seconds, hundredths)
    }
}
