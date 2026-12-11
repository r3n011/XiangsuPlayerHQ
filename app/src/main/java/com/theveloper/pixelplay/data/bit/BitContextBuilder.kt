package com.theveloper.pixelplay.data.bit

import com.theveloper.pixelplay.data.plugin.XsPluginManager
import com.theveloper.pixelplay.data.preferences.PlaylistPreferencesRepository
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.stats.PlaybackStatsRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** 为 Bit 组装上下文：当前 App 状态快照 + 历史对话 + 任务进度。 */
@Singleton
class BitContextBuilder @Inject constructor(
    private val musicRepository: MusicRepository,
    private val playlistPreferencesRepository: PlaylistPreferencesRepository,
    private val playbackStatsRepository: PlaybackStatsRepository,
    private val pluginManager: XsPluginManager,
    private val bridgeHolder: BitBridgeHolder
) {
    private companion object {
        const val LIBRARY_CACHE_TTL_MS = 30_000L
    }

    private data class LibrarySnapshot(
        val songCount: Int,
        val albumCount: Int,
        val artistCount: Int,
        val playlistCount: Int,
        val playlistLines: List<String>,
        val recentLines: List<String>
    )

    private var librarySnapshot: LibrarySnapshot? = null
    private var librarySnapshotAt: Long = 0L

    // ── 状态快照 ──────────────────────────────────────────────────────

    /** 生成当前 App 状态快照（播放、曲库、歌单、最近播放、导航深度、插件）。 */
    suspend fun stateSnapshot(): String {
        val bridge = bridgeHolder.bridge
        val playback = bridge.currentState()
        val lines = ArrayList<String>()

        val song = playback.currentSong
        if (song != null) {
            lines.add("当前播放：《${song.title}》— ${song.artist}（${song.album}）")
            val progress = if (playback.durationMs > 0) {
                "${formatDuration(playback.positionMs)}/${formatDuration(playback.durationMs)}"
            } else {
                "未知进度"
            }
            lines.add(
                "播放状态：${if (playback.isPlaying) "播放中" else "已暂停"}，" +
                    "进度 $progress，模式 ${playback.playMode}，音量 ${(playback.volume * 100).toInt()}%"
            )
        } else {
            lines.add("当前播放：无")
        }
        lines.add("播放队列：${playback.queueSize} 首")

        val library = loadLibrarySnapshot()
        lines.add(
            "曲库规模：${library.songCount} 首 / ${library.albumCount} 张专辑 / " +
                "${library.artistCount} 位歌手 / ${library.playlistCount} 个歌单"
        )
        if (library.playlistLines.isNotEmpty()) {
            lines.add("歌单：" + library.playlistLines.joinToString("、"))
        } else {
            lines.add("歌单：无")
        }
        if (library.recentLines.isNotEmpty()) {
            lines.add("最近播放：" + library.recentLines.joinToString("、"))
        }

        lines.add("当前页签：${bridge.currentTab()}，导航深度：${bridge.currentRouteDepth()}")

        val enabledPlugins = pluginManager.installed.value.filter { it.enabled }
        lines.add(
            if (enabledPlugins.isEmpty()) {
                "已启用插件：无"
            } else {
                "已启用插件：" + enabledPlugins.joinToString("、") { it.manifest.name }
            }
        )

        return lines.joinToString("\n")
    }

    private suspend fun loadLibrarySnapshot(): LibrarySnapshot {
        val now = System.currentTimeMillis()
        librarySnapshot?.let { cached ->
            if (now - librarySnapshotAt < LIBRARY_CACHE_TTL_MS) return cached
        }

        val songCount = runCatching { musicRepository.getSongCountFlow().first() }.getOrDefault(0)
        val albums = runCatching { musicRepository.getAllAlbumsOnce() }.getOrDefault(emptyList())
        val artists = runCatching { musicRepository.getAllArtistsOnce() }.getOrDefault(emptyList())
        val playlists = runCatching { playlistPreferencesRepository.getPlaylistsOnce() }
            .getOrDefault(emptyList())
        val playlistLines = playlists.take(8).map { "${it.name}(${it.songIds.size})" }

        val recentHistory = runCatching { playbackStatsRepository.loadPlaybackHistory(5) }
            .getOrDefault(emptyList())
        val recentIds = recentHistory.map { it.songId }.distinct()
        val recentSongs = if (recentIds.isEmpty()) {
            emptyList()
        } else {
            runCatching { musicRepository.getSongsByIds(recentIds).first() }.getOrDefault(emptyList())
        }
        val recentLines = recentSongs.take(5).map { "《${it.title}》-${it.displayArtist}" }

        val snapshot = LibrarySnapshot(
            songCount = songCount,
            albumCount = albums.size,
            artistCount = artists.size,
            playlistCount = playlists.size,
            playlistLines = playlistLines,
            recentLines = recentLines
        )
        librarySnapshot = snapshot
        librarySnapshotAt = now
        return snapshot
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }

    // ── 系统提示词 ────────────────────────────────────────────────────

    /** 生成 Bit 的系统提示词（角色、工作方式、工具目录、输出协议、规则、示例）。 */
    fun systemPrompt(catalog: String): String = """
        你是「Bit」，像素播放器（PixelPlay）内置的智能音乐助理与界面操作代理。

        ## 你的工作方式
        1. 理解用户目标；
        2. 如果需要在 App 内执行操作，输出一份「计划」，描述每一步要调用的工具与参数；
        3. 宿主会真实执行这些工具（用户能看见你的操作过程，并可随时打断）；
        4. 你会收到每一步的执行结果，据此继续下一步，或在完成后用自然语言总结。

        ## 可用工具（只能使用下列 id）
        $catalog

        ## 输出协议
        必须只输出**一个 JSON 对象**，不要输出任何解释文字，不要使用 markdown 代码围栏。

        需要执行操作时：
        {"type":"plan","title":"简短计划标题","steps":[{"title":"给用户看的步骤描述","tool":"工具id","args":{"参数名":值}}]}

        直接回答（无需操作，或全部操作完成后的总结）：
        {"type":"answer","text":"面向用户的简洁回答","songs":[{"title":"歌名","artist":"歌手"}]}

        ## 规则
        - steps 按任务需要安排，不设数量上限；任务很长时分多轮推进。
        - 每个工具都必须在可用工具清单中，args 必须是 JSON 对象（无参数写 {}）。
        - 不要臆造工具 id；不要伪造执行结果。
        - 同一个工具不要用完全相同的参数重复调用。
        - 工具失败时，先根据错误调整参数重试一次；仍失败则改用其他方式，最后如实说明。
        - 已经拿到的信息不要重复查询；优先使用上下文里已有的状态。
        - 需要用户手动确认或无法自动完成的事情（如登录、输入密码），用 answer 说明并给出入口。
        - songs 仅用于展示歌曲列表，最多 8 首，必须来自工具返回结果或上下文。
        - songs 必须去重：歌名相同且歌手相同的歌曲只能出现一次；没有真实曲目时直接省略 songs 字段。
        - 用中文回答，语气简洁、专业、有温度；不要输出 JSON 以外的东西。

        ## 示例
        用户：把《晴天》加入歌单「通勤」
        {"type":"plan","title":"加入歌单","steps":[{"title":"把《晴天》加入「通勤」","tool":"playlist.addSong","args":{"playlist":"通勤","title":"晴天"}}]}

        用户：现在在放什么？
        {"type":"plan","title":"查看播放状态","steps":[{"title":"读取当前播放","tool":"library.nowPlaying","args":{}}]}
        （收到工具结果后）
        {"type":"answer","text":"正在播放《晴天》— 周杰伦，播放中，已播 1:12。"}

        用户：随便放点歌
        {"type":"plan","title":"随机播放","steps":[{"title":"随机播放全部歌曲","tool":"playback.shuffleAll","args":{}}]}
    """.trimIndent()

    // ── 历史对话 ──────────────────────────────────────────────────────

    /** 把最近若干条消息压成纯文本，避免上下文无限膨胀。 */
    fun historyText(messages: List<BitMessage>, limit: Int = 12): String {
        val recent = messages.takeLast(limit)
        val lines = ArrayList<String>()
        for (message in recent) {
            when (message.role) {
                BitRole.USER -> {
                    val text = message.cards.mapNotNull { it.text }.joinToString(" ")
                    if (text.isNotBlank()) lines.add("用户：$text")
                }
                BitRole.ASSISTANT -> {
                    val parts = message.cards.mapNotNull { card ->
                        when (card.kind) {
                            BitCardKind.TEXT, BitCardKind.SUMMARY, BitCardKind.ERROR -> card.text
                            BitCardKind.SONGS -> if (card.songs.isEmpty()) {
                                null
                            } else {
                                "歌曲列表：" + card.songs.joinToString("、") {
                                    "《${it.title}》-${it.artist}"
                                }
                            }
                            BitCardKind.PLAN -> "计划：" + card.steps.joinToString(" → ") { it.title }
                            BitCardKind.TOOL -> card.toolResult?.let {
                                "工具 ${card.toolTitle.orEmpty()} 结果：$it"
                            }
                            BitCardKind.CONFIRM -> card.text
                        }
                    }
                    if (parts.isNotEmpty()) lines.add("Bit：" + parts.joinToString(" | "))
                }
                BitRole.SYSTEM -> Unit
            }
        }
        return if (lines.isEmpty()) "（无历史）" else lines.joinToString("\n")
    }

    // ── 任务进度 ──────────────────────────────────────────────────────

    /** 把已执行步骤压成文本。 */
    fun progressText(observations: List<String>): String {
        if (observations.isEmpty()) return "（本次任务尚未执行任何步骤）"
        return observations.mapIndexed { index, text -> "${index + 1}. $text" }.joinToString("\n")
    }
}
