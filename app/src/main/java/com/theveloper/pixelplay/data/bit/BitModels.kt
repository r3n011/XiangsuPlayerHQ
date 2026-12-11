package com.theveloper.pixelplay.data.bit

import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.repository.MusicRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import java.util.UUID

/** Bit 消息的角色。 */
enum class BitRole {
    USER,
    ASSISTANT,
    SYSTEM
}

/** Bit 计划步骤的执行状态。 */
enum class BitStepState(val displayName: String) {
    PENDING("待执行"),
    RUNNING("执行中"),
    DONE("已完成"),
    FAILED("失败"),
    INTERRUPTED("已中断");

    /** 步骤是否已经结束（成功、失败或中断）。 */
    val isExecuted: Boolean
        get() = this == DONE || this == FAILED || this == INTERRUPTED
}

/** Bit 卡片类型。 */
enum class BitCardKind {
    TEXT,
    SUMMARY,
    PLAN,
    TOOL,
    SONGS,
    CONFIRM,
    ERROR
}

/** Bit 消息状态。 */
enum class BitMessageState {
    STREAMING,
    DONE,
    FAILED,
    STOPPED
}

/** Bit 任务级状态。 */
enum class BitTaskState(val displayName: String) {
    IDLE("空闲"),
    THINKING("思考中"),
    RUNNING("执行中"),
    FINISHED("已完成"),
    STOPPED("已停止"),
    FAILED("失败");

    /** 任务是否正在占用 Bit。 */
    val isBusy: Boolean
        get() = this == THINKING || this == RUNNING
}

/** 计划中的一个步骤。 */
@Serializable
data class BitPlanStep(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val toolId: String,
    val argsSummary: String = "无参数",
    val state: BitStepState = BitStepState.PENDING,
    val error: String? = null
)

/** 卡片内可点击的歌曲引用。 */
@Serializable
data class BitSongRef(
    val id: String = "",
    val title: String,
    val artist: String = "",
    val album: String = "",
    /** 远程音源 provider id（本地歌为空）。 */
    val sourceId: String = "",
    val externalId: String = "",
    /** 本地歌曲时长（毫秒）。 */
    val durationMs: Long = 0L,
    /** 封面 URI（本地 content:// 或远程 http(s)），可为空。 */
    val albumArtUri: String? = null,
    /** 内嵌歌词文本，可为空。 */
    val lyrics: String? = null
) {
    /** 是否为远程音源歌曲。 */
    val isRemote: Boolean
        get() = sourceId.isNotBlank()
}

/** 卡片上的按钮（confirm 卡使用）。 */
@Serializable
data class BitCardAction(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    /** 跳转目标 key，为空表示不可跳转。 */
    val routeKey: String? = null
)

/**
 * 统一卡片模型。
 *
 * 使用「类型 + 可空字段」而不是带关联值的密封类，便于流式增量更新与 Compose 差量渲染。
 */
@Serializable
data class BitCard(
    val id: String = UUID.randomUUID().toString(),
    val kind: BitCardKind,
    val title: String? = null,
    val text: String? = null,
    val steps: List<BitPlanStep> = emptyList(),
    val toolId: String? = null,
    val toolTitle: String? = null,
    val toolArgs: String? = null,
    val toolResult: String? = null,
    val toolState: BitStepState = BitStepState.PENDING,
    val songs: List<BitSongRef> = emptyList(),
    val actions: List<BitCardAction> = emptyList(),
    /** 文本卡正在流式输出。 */
    val isStreaming: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        /** 构造文本卡。 */
        fun text(content: String, streaming: Boolean = false): BitCard =
            BitCard(kind = BitCardKind.TEXT, text = content, isStreaming = streaming)

        /** 构造计划卡。 */
        fun plan(steps: List<BitPlanStep>, title: String = "执行计划"): BitCard =
            BitCard(kind = BitCardKind.PLAN, title = title, steps = steps)

        /** 由计划步骤构造工具卡。 */
        fun tool(step: BitPlanStep): BitCard = BitCard(
            kind = BitCardKind.TOOL,
            title = step.title,
            toolId = step.toolId,
            toolTitle = step.title,
            toolArgs = step.argsSummary,
            toolState = step.state
        )

        /** 构造歌曲卡。 */
        fun songs(refs: List<BitSongRef>, title: String = "找到这些歌曲"): BitCard =
            BitCard(kind = BitCardKind.SONGS, title = title, songs = refs)

        /** 构造确认卡。 */
        fun confirm(content: String, actions: List<BitCardAction>): BitCard =
            BitCard(kind = BitCardKind.CONFIRM, text = content, actions = actions)

        /** 构造错误卡。 */
        fun error(content: String): BitCard =
            BitCard(kind = BitCardKind.ERROR, text = content)

        /** 构造上下文摘要卡。 */
        fun summary(content: String): BitCard =
            BitCard(kind = BitCardKind.SUMMARY, title = "上下文摘要", text = content)
    }
}

/** 一条对话消息。 */
@Serializable
data class BitMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: BitRole,
    val cards: List<BitCard> = emptyList(),
    val state: BitMessageState = BitMessageState.DONE,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        /** 构造用户消息。 */
        fun user(text: String): BitMessage =
            BitMessage(role = BitRole.USER, cards = listOf(BitCard.text(text)))

        /** 构造助手消息。 */
        fun assistant(
            cards: List<BitCard>,
            state: BitMessageState = BitMessageState.DONE
        ): BitMessage = BitMessage(role = BitRole.ASSISTANT, cards = cards, state = state)
    }
}

/** Bit 专属视觉令牌（青绿主色 + 深色底），色值以十六进制字符串提供，UI 层自行转换。 */
object BitPalette {
    /** 主青绿。 */
    const val TEAL = "#2FE3B0"

    /** 亮青绿（光斑高光）。 */
    const val TEAL_BRIGHT = "#7DFCD6"

    /** 深青绿（外圈过渡）。 */
    const val TEAL_DEEP = "#0E8F7A"

    /** 卡片底色。 */
    const val CARD_BACKGROUND = "#121A1B"

    /** 主青绿 ARGB（0xFF2FE3B0）。 */
    const val TEAL_ARGB = 0xFF2FE3B0L

    /** 亮青绿 ARGB（0xFF7DFCD6）。 */
    const val TEAL_BRIGHT_ARGB = 0xFF7DFCD6L

    /** 深青绿 ARGB（0xFF0E8F7A）。 */
    const val TEAL_DEEP_ARGB = 0xFF0E8F7AL

    /** 卡片底色 ARGB（0xFF121A1B）。 */
    const val CARD_BACKGROUND_ARGB = 0xFF121A1BL
}

/** 把模型返回的歌曲引用对齐到本地曲库，并补齐封面、时长与来源信息。 */
object BitSongResolver {

    /** 归一化并去重（最多 [limit] 首）；曲库可用时丢弃定位不到的条目。 */
    suspend fun normalized(
        refs: List<BitSongRef>,
        repository: MusicRepository,
        limit: Int = 20
    ): List<BitSongRef> {
        if (refs.isEmpty()) return emptyList()
        val hasLibrary = runCatching { repository.getSongCountFlow().first() > 0 }.getOrDefault(false)
        val seen = HashSet<String>()
        val result = ArrayList<BitSongRef>()

        for (raw in refs) {
            val title = clean(raw.title)
            if (title.isBlank()) continue
            val artist = clean(raw.artist)
            val resolved = resolve(raw.copy(title = title, artist = artist), repository)
            val ref = resolved ?: if (hasLibrary) continue else raw.copy(
                title = title,
                artist = artist.ifBlank { "未知艺术家" }
            )

            val key = if (ref.id.isBlank()) {
                "${ref.title.lowercase()}|${ref.artist.lowercase()}"
            } else {
                ref.id
            }
            if (!seen.add(key)) continue
            result.add(ref)
            if (result.size >= limit) break
        }
        return result
    }

    /** 单首解析：优先按 id，其次按歌名 + 歌手模糊匹配。 */
    suspend fun resolve(ref: BitSongRef, repository: MusicRepository): BitSongRef? {
        if (ref.id.isNotBlank()) {
            val byId = runCatching { repository.getSong(ref.id).first() }.getOrNull()
            if (byId != null) return toRef(byId)
        }
        val keyword = clean(ref.title)
        if (keyword.isBlank()) return null
        val pool = runCatching { repository.searchSongs(keyword).first() }.getOrDefault(emptyList())
        if (pool.isEmpty()) return null

        val titleKey = keyword.lowercase()
        var hits = pool.filter { it.title.lowercase() == titleKey }
        if (hits.isEmpty()) {
            hits = pool.filter {
                it.title.lowercase().contains(titleKey) || titleKey.contains(it.title.lowercase())
            }
        }
        if (hits.isEmpty()) return null

        val artistKey = clean(ref.artist).lowercase()
        if (artistKey.isNotBlank()) {
            hits.firstOrNull {
                it.displayArtist.lowercase().contains(artistKey) ||
                    artistKey.contains(it.displayArtist.lowercase())
            }?.let { return toRef(it) }
        }
        return toRef(hits.first())
    }

    /** 把本地歌曲模型转换为卡片引用。 */
    fun toRef(song: Song): BitSongRef = BitSongRef(
        id = song.id,
        title = song.title,
        artist = song.displayArtist,
        album = song.album,
        sourceId = sourceIdOf(song),
        externalId = externalIdOf(song),
        durationMs = song.duration,
        albumArtUri = song.albumArtUriString,
        lyrics = song.lyrics
    )

    private fun sourceIdOf(song: Song): String = when {
        song.neteaseId != null -> "netease"
        song.qqMusicMid != null -> "qq"
        song.navidromeId != null -> "navidrome"
        song.jellyfinId != null -> "jellyfin"
        song.gdriveFileId != null -> "gdrive"
        song.telegramFileId != null -> "telegram"
        song.bilibiliBvid != null -> "bilibili"
        else -> ""
    }

    private fun externalIdOf(song: Song): String = when {
        song.neteaseId != null -> song.neteaseId.toString()
        song.qqMusicMid != null -> song.qqMusicMid
        song.navidromeId != null -> song.navidromeId
        song.jellyfinId != null -> song.jellyfinId
        song.gdriveFileId != null -> song.gdriveFileId
        song.bilibiliBvid != null -> song.bilibiliBvid
        else -> ""
    }

    /** 去掉模型偶尔带上的书名号 / 引号。 */
    private fun clean(text: String): String {
        var value = text.trim()
        val wrappers = listOf("《" to "》", "「" to "」", "“" to "”", "\"" to "\"")
        for ((left, right) in wrappers) {
            if (value.startsWith(left) && value.endsWith(right) &&
                value.length > left.length + right.length
            ) {
                value = value.removePrefix(left).removeSuffix(right)
            }
        }
        return value.trim()
    }
}
