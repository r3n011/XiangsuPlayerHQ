package com.theveloper.pixelplay.data.bit

import com.theveloper.pixelplay.data.ai.AiOrchestrator
import com.theveloper.pixelplay.data.ai.AiSystemPromptType
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.preferences.PlaylistPreferencesRepository
import com.theveloper.pixelplay.data.preferences.ThemePreferencesRepository
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.plugin.XsPluginManager
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import com.theveloper.pixelplay.data.stats.PlaybackStatsRepository
import com.theveloper.pixelplay.data.stats.StatsTimeRange
import com.theveloper.pixelplay.presentation.model.SettingsCategory
import com.theveloper.pixelplay.presentation.viewmodel.PlaybackStateHolder
import com.theveloper.pixelplay.presentation.viewmodel.SleepTimerStateHolder
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** Bit 可打开的固定页面目录（key 由 UI 层解析为真实路由）。 */
object BitRouteCatalog {
    /** 路由条目。 */
    data class Entry(val key: String, val title: String)

    /** 全部可导航页面。 */
    val entries: List<Entry> = listOf(
        Entry("home", "首页"),
        Entry("library", "音乐库"),
        Entry("search", "全源搜索"),
        Entry("settings", "设置首页"),
        Entry("stats", "播放统计"),
        Entry("recentlyPlayed", "最近播放"),
        Entry("dailyRecommend", "每日推荐"),
        Entry("aiMix", "AI Mix"),
        Entry("downloadManager", "下载管理"),
        Entry("pluginCenter", "插件中心"),
        Entry("equalizer", "均衡器"),
        Entry("playback", "播放设置"),
        Entry("appearance", "外观设置"),
        Entry("download", "下载设置"),
        Entry("ai_integration", "AI 集成"),
        Entry("research", "听歌数据研究"),
        Entry("web_remote", "网页远控"),
        Entry("plugins", "插件设置"),
        Entry("behavior", "行为设置"),
        Entry("backup_restore", "备份与恢复"),
        Entry("device_capabilities", "设备能力"),
        Entry("about", "关于"),
        Entry("accounts", "账号管理")
    )

    /** 全部 key。 */
    val keys: List<String> = entries.map { it.key }

    /** 按 key 查标题。 */
    fun title(key: String): String = entries.firstOrNull { it.key == key }?.title ?: key

    /** 生成给模型的枚举说明。 */
    val promptDescription: String
        get() = entries.joinToString("、") { "${it.key}(${it.title})" }
}

/** Bit 可打开的设置分类目录（key 与 [SettingsCategory.id] 一致）。 */
object BitSettingsCatalog {
    private val titles = mapOf(
        "playback" to "播放设置",
        "appearance" to "外观设置",
        "library" to "曲库设置",
        "download" to "下载设置",
        "usb_exclusive" to "USB 独占",
        "soulseek_sharing" to "Soulseek 分享",
        "equalizer" to "均衡器",
        "ai_integration" to "AI 集成",
        "research" to "听歌数据研究",
        "web_remote" to "网页远控",
        "api_management" to "API 管理",
        "plugins" to "插件设置",
        "behavior" to "行为设置",
        "backup_restore" to "备份与恢复",
        "updates" to "检查更新",
        "device_capabilities" to "设备能力",
        "glyph_matrix" to "Glyph 灯带",
        "developer" to "开发者选项",
        "about" to "关于"
    )

    /** 全部设置分类 key。 */
    val keys: List<String> = SettingsCategory.entries.map { it.id }

    /** 按 key 查中文标题。 */
    fun title(key: String): String = titles[key] ?: key

    /** 生成给模型的枚举说明。 */
    val promptDescription: String
        get() = keys.joinToString("、") { "$it(${title(it)})" }
}

/**
 * 像素播放器自身的全部可操作能力。
 *
 * 每个动作都调用与界面按钮相同的服务层方法（播放状态持有者、仓库、偏好仓库、插件管理等），
 * 需要控制器/导航参与的部分通过 [BitBridgeHolder] 注入的实现完成，不另写并行逻辑。
 */
@Singleton
class BitCoreActionProvider @Inject constructor(
    private val playbackStateHolder: PlaybackStateHolder,
    private val sleepTimerStateHolder: SleepTimerStateHolder,
    private val dualPlayerEngine: DualPlayerEngine,
    private val musicRepository: MusicRepository,
    private val playlistPreferencesRepository: PlaylistPreferencesRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val themePreferencesRepository: ThemePreferencesRepository,
    private val playbackStatsRepository: PlaybackStatsRepository,
    private val pluginManager: XsPluginManager,
    private val aiOrchestrator: AiOrchestrator,
    private val bridgeHolder: BitBridgeHolder,
    private val registryProvider: Provider<BitActionRegistry>
) : BitActionProvider {

    private companion object {
        const val RESULT_LIMIT = 12
        const val MAX_SEARCH_FALLBACK = 500
    }

    private val bridge: BitBridge
        get() = bridgeHolder.bridge

    override suspend fun actions(): List<BitAction> =
        playbackActions() + queueActions() + libraryActions() + playlistActions() +
            searchActions() + navigationActions() + uiActions() + settingsActions() +
            castActions() + aiActions() + systemActions()

    // ── 公共辅助 ───────────────────────────────────────────────────────

    private fun songRef(song: Song): BitSongRef = BitSongResolver.toRef(song)

    private fun refs(songs: List<Song>, limit: Int = RESULT_LIMIT): List<BitSongRef> =
        songs.take(limit).map { songRef(it) }

    private fun state(): BitPlaybackState = bridge.currentState()

    private suspend fun allSongs(limit: Int = MAX_SEARCH_FALLBACK): List<Song> =
        runCatching { musicRepository.getSongsPage(limit.coerceAtLeast(1), 0) }
            .getOrDefault(emptyList())

    private suspend fun matchSongs(title: String, artist: String?): List<Song> {
        val keyword = title.trim()
        if (keyword.isEmpty()) return emptyList()
        val pool = runCatching { musicRepository.searchSongs(keyword).first() }
            .getOrDefault(emptyList())
            .ifEmpty { allSongs() }
        val titleKey = keyword.lowercase()
        var hits = pool.filter { it.title.lowercase().contains(titleKey) }
        if (hits.isEmpty()) {
            hits = pool.filter { it.title.lowercase() == titleKey }
        }
        if (hits.isEmpty()) return emptyList()

        val artistKey = artist?.trim()?.lowercase().orEmpty()
        if (artistKey.isNotBlank()) {
            val narrowed = hits.filter { it.displayArtist.lowercase().contains(artistKey) }
            if (narrowed.isNotEmpty()) hits = narrowed
        }
        val exact = hits.filter { it.title.lowercase() == titleKey }
        return if (exact.isNotEmpty()) exact else hits
    }

    private suspend fun playlistByName(name: String) =
        playlistPreferencesRepository.getPlaylistsOnce().firstOrNull {
            it.name.equals(name.trim(), ignoreCase = true)
        } ?: playlistPreferencesRepository.getPlaylistsOnce().firstOrNull {
            it.name.contains(name.trim(), ignoreCase = true)
        }

    private suspend fun songsForPlaylist(playlistId: String): List<Song> {
        val playlist = playlistPreferencesRepository.getPlaylistsOnce()
            .firstOrNull { it.id == playlistId } ?: return emptyList()
        return musicRepository.getSongsByIds(playlist.songIds).first()
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return "%d:%02d".format(minutes, seconds)
    }

    private suspend fun requirePlaySongs(songs: List<Song>, start: Song, queueName: String) {
        if (songs.isEmpty()) throw BitActionError.Failed("没有可播放的歌曲")
        if (!bridge.playSongs(songs, start, queueName)) {
            throw BitActionError.Unavailable("播放队列需要界面层接入 BitBridge 后才能操作")
        }
    }

    /** 界面意图必须被界面确认，否则视为失败，避免「返回成功但界面没变」。 */
    private fun requireIntent(handled: Boolean, action: String) {
        if (!handled) {
            throw BitActionError.Unavailable("界面没有响应「$action」请求，请确认主界面已加载")
        }
    }

    /** 可设置的全局字体（与 [com.theveloper.pixelplay.ui.theme.AppFontDisplayNames] 的内置项一致）。 */
    private val fontOptions = listOf(
        "DEFAULT", "MONTSERRAT", "SYSTEM_DEFAULT", "SANS_SERIF", "SERIF", "MONOSPACE"
    )

    /** 强调色档位 → 应用调色盘预设种子色。 */
    private val accentOptions: Map<String, Int> = mapOf(
        "off" to 0,
        "red" to 0xFFF44336.toInt(),
        "pink" to 0xFFE91E63.toInt(),
        "purple" to 0xFF9C27B0.toInt(),
        "indigo" to 0xFF3F51B5.toInt(),
        "blue" to 0xFF2196F3.toInt(),
        "light_blue" to 0xFF03A9F4.toInt(),
        "cyan" to 0xFF00BCD4.toInt(),
        "teal" to 0xFF009688.toInt(),
        "green" to 0xFF4CAF50.toInt(),
        "yellow" to 0xFFFFEB3B.toInt(),
        "orange" to 0xFFFF9800.toInt(),
        "deep_orange" to 0xFFFF5722.toInt(),
        "brown" to 0xFF795548.toInt(),
        "blue_grey" to 0xFF607D8B.toInt()
    )

    // ── 播放控制（13）───────────────────────────────────────────────

    private fun playbackActions(): List<BitAction> = listOf(
        BitAction(
            id = "playback.toggle",
            title = "播放/暂停",
            detail = "切换当前播放状态。当前没有歌曲时会尝试随机播放全部。",
            category = BitActionCategory.PLAYBACK,
            focusAnchorId = "player.playPause",
            requiresVisibleUi = true
        ) {
            if (state().currentSong == null) {
                if (!bridge.shuffleAll()) {
                    throw BitActionError.Unavailable("曲库或播放器尚未就绪")
                }
                return@BitAction BitActionResult("已开始随机播放全部")
            }
            playbackStateHolder.playPause()
            val playing = playbackStateHolder.stablePlayerState.value.isPlaying
            BitActionResult("${if (playing) "播放中" else "已暂停"}：《${state().currentSong?.title.orEmpty()}》")
        },

        BitAction(
            id = "playback.play",
            title = "开始播放",
            detail = "从暂停状态恢复播放。",
            category = BitActionCategory.PLAYBACK,
            focusAnchorId = "player.playPause",
            requiresVisibleUi = true
        ) {
            val stable = playbackStateHolder.stablePlayerState.value
            if (stable.currentSong == null) throw BitActionError.Unavailable("当前没有正在播放的歌曲")
            if (!stable.isPlaying) playbackStateHolder.playPause()
            BitActionResult("已继续播放")
        },

        BitAction(
            id = "playback.pause",
            title = "暂停播放",
            detail = "暂停当前播放。",
            category = BitActionCategory.PLAYBACK,
            focusAnchorId = "player.playPause",
            requiresVisibleUi = true
        ) {
            val stable = playbackStateHolder.stablePlayerState.value
            if (stable.currentSong == null) throw BitActionError.Unavailable("当前没有正在播放的歌曲")
            if (stable.isPlaying) playbackStateHolder.playPause()
            BitActionResult("已暂停")
        },

        BitAction(
            id = "playback.next",
            title = "下一首",
            detail = "切换到播放队列中的下一首。",
            category = BitActionCategory.PLAYBACK,
            focusAnchorId = "player.next",
            requiresVisibleUi = true
        ) {
            playbackStateHolder.nextSong()
            BitActionResult("已切到下一首：${state().currentSong?.title ?: "无"}")
        },

        BitAction(
            id = "playback.previous",
            title = "上一首",
            detail = "切回播放队列中的上一首。",
            category = BitActionCategory.PLAYBACK,
            focusAnchorId = "player.previous",
            requiresVisibleUi = true
        ) {
            playbackStateHolder.previousSong()
            BitActionResult("已切到上一首：${state().currentSong?.title ?: "无"}")
        },

        BitAction(
            id = "playback.seek",
            title = "跳转播放进度",
            detail = "跳转到当前歌曲的指定秒数。",
            category = BitActionCategory.PLAYBACK,
            params = listOf(
                BitParam("seconds", BitParamType.DOUBLE, true, "目标秒数")
            ),
            focusAnchorId = "player.progress",
            requiresVisibleUi = true
        ) { input ->
            val seconds = input.double("seconds") ?: throw BitActionError.MissingParam("seconds")
            if (state().currentSong == null) throw BitActionError.Unavailable("当前没有正在播放的歌曲")
            playbackStateHolder.seekTo((seconds.coerceAtLeast(0.0) * 1000).toLong())
            BitActionResult("已跳转到 ${seconds.toInt()} 秒")
        },

        BitAction(
            id = "playback.setVolume",
            title = "设置音量",
            detail = "设置播放音量为 0~1 的百分比。",
            category = BitActionCategory.PLAYBACK,
            params = listOf(
                BitParam("value", BitParamType.DOUBLE, true, "0 到 1 之间的音量")
            )
        ) { input ->
            val value = input.double("value") ?: throw BitActionError.MissingParam("value")
            val clamped = value.coerceIn(0.0, 1.0)
            dualPlayerEngine.setVolume(clamped.toFloat())
            BitActionResult("音量已设为 ${(clamped * 100).toInt()}%")
        },

        BitAction(
            id = "playback.setMode",
            title = "设置播放模式",
            detail = "设置播放模式：顺序 / 随机 / 单曲循环 / 列表循环。",
            category = BitActionCategory.PLAYBACK,
            params = listOf(
                BitParam(
                    "mode",
                    BitParamType.OPTION,
                    true,
                    "播放模式",
                    listOf("sequential", "shuffle", "repeatOne", "repeatAll")
                )
            )
        ) { input ->
            val mode = input.requiredString("mode")
            if (!bridge.setPlayMode(mode)) {
                throw BitActionError.Unavailable("播放模式切换需要界面层接入 BitBridge")
            }
            BitActionResult("播放模式已设为 $mode")
        },

        BitAction(
            id = "playback.sleepTimer",
            title = "设置睡眠定时",
            detail = "设置睡眠定时器，或关闭已设置的定时。",
            category = BitActionCategory.PLAYBACK,
            params = listOf(
                BitParam(
                    "minutes",
                    BitParamType.OPTION,
                    true,
                    "分钟数，off 表示关闭",
                    listOf("off", "15", "30", "45", "60", "90")
                )
            ),
            focusAnchorId = "player.sleepTimer"
        ) { input ->
            val raw = input.requiredString("minutes")
            if (raw == "off") {
                sleepTimerStateHolder.cancelSleepTimer()
                return@BitAction BitActionResult("已关闭睡眠定时")
            }
            val minutes = raw.toIntOrNull()?.takeIf { it > 0 }
                ?: throw BitActionError.InvalidParam("minutes", "应为 off/15/30/45/60/90")
            sleepTimerStateHolder.setSleepTimer(minutes)
            BitActionResult("已设置 $minutes 分钟睡眠定时")
        },

        BitAction(
            id = "playback.playSong",
            title = "播放指定歌曲",
            detail = "在本地曲库中按歌名（可附歌手）找到歌曲并播放。适合「播放某某」。",
            category = BitActionCategory.PLAYBACK,
            params = listOf(
                BitParam("title", BitParamType.STRING, true, "歌曲名"),
                BitParam("artist", BitParamType.STRING, false, "歌手名，用于精确匹配")
            ),
            focusAnchorId = "player.playPause",
            requiresVisibleUi = true
        ) { input ->
            val title = input.requiredString("title")
            val hits = matchSongs(title, input.string("artist"))
            val song = hits.firstOrNull()
                ?: throw BitActionError.Failed("本地曲库里没有找到《$title》")
            requirePlaySongs(hits, song, "Bit")
            BitActionResult("正在播放《${song.title}》— ${song.displayArtist}", songs = refs(hits))
        },

        BitAction(
            id = "playback.playPlaylist",
            title = "播放歌单",
            detail = "按歌单名称播放整个歌单。",
            category = BitActionCategory.PLAYBACK,
            params = listOf(
                BitParam("name", BitParamType.STRING, true, "歌单名称")
            ),
            focusAnchorId = "player.playPause",
            requiresVisibleUi = true
        ) { input ->
            val name = input.requiredString("name")
            val playlist = playlistByName(name)
                ?: throw BitActionError.Failed("没有找到歌单「$name」")
            val songs = songsForPlaylist(playlist.id)
            val first = songs.firstOrNull()
                ?: throw BitActionError.Failed("歌单「${playlist.name}」里还没有歌曲")
            requirePlaySongs(songs, first, playlist.name)
            BitActionResult("开始播放歌单「${playlist.name}」，共 ${songs.size} 首", songs = refs(songs))
        },

        BitAction(
            id = "playback.shuffleAll",
            title = "随机播放全部",
            detail = "把整个本地曲库打乱后开始随机播放。",
            category = BitActionCategory.PLAYBACK,
            focusAnchorId = "home.quick.shuffle",
            requiresVisibleUi = true
        ) {
            if (!bridge.shuffleAll()) throw BitActionError.Unavailable("界面层尚未接入 BitBridge")
            BitActionResult("已开始随机播放全部")
        },

        BitAction(
            id = "playback.playFavorites",
            title = "播放收藏歌曲",
            detail = "把收藏的歌曲随机播放。",
            category = BitActionCategory.PLAYBACK,
            focusAnchorId = "player.playPause",
            requiresVisibleUi = true
        ) {
            if (!bridge.shuffleFavorites()) throw BitActionError.Unavailable("界面层尚未接入 BitBridge")
            BitActionResult("已开始随机播放收藏歌曲")
        }
    )

    // ── 播放队列（7）────────────────────────────────────────────────

    private fun queueActions(): List<BitAction> = listOf(
        BitAction(
            id = "queue.add",
            title = "加入播放队列",
            detail = "把本地曲库中的歌曲追加到当前播放队列末尾。",
            category = BitActionCategory.QUEUE,
            params = listOf(
                BitParam("title", BitParamType.STRING, true, "歌曲名"),
                BitParam("artist", BitParamType.STRING, false, "歌手名")
            )
        ) { input ->
            val title = input.requiredString("title")
            val song = matchSongs(title, input.string("artist")).firstOrNull()
                ?: throw BitActionError.Failed("没有找到《$title》")
            if (!bridge.addToQueue(song)) throw BitActionError.Unavailable("界面层尚未接入 BitBridge")
            BitActionResult("已把《${song.title}》加入队列")
        },

        BitAction(
            id = "queue.playNext",
            title = "下一首播放",
            detail = "把歌曲插到当前播放的下一首。",
            category = BitActionCategory.QUEUE,
            params = listOf(
                BitParam("title", BitParamType.STRING, true, "歌曲名"),
                BitParam("artist", BitParamType.STRING, false, "歌手名")
            )
        ) { input ->
            val title = input.requiredString("title")
            val song = matchSongs(title, input.string("artist")).firstOrNull()
                ?: throw BitActionError.Failed("没有找到《$title》")
            if (!bridge.playNext(song)) throw BitActionError.Unavailable("界面层尚未接入 BitBridge")
            BitActionResult("《${song.title}》将作为下一首播放")
        },

        BitAction(
            id = "queue.jump",
            title = "跳到队列第 N 首",
            detail = "按序号（从 0 开始）跳转到播放队列中的歌曲。",
            category = BitActionCategory.QUEUE,
            params = listOf(
                BitParam("index", BitParamType.INT, true, "队列序号，从 0 开始")
            )
        ) { input ->
            val index = input.int("index") ?: throw BitActionError.MissingParam("index")
            val size = state().queueSize
            if (index < 0 || index >= size) {
                throw BitActionError.InvalidParam("index", "超出队列范围 0..${(size - 1).coerceAtLeast(0)}")
            }
            if (!bridge.jumpToQueueIndex(index)) {
                throw BitActionError.Unavailable("界面层尚未接入 BitBridge")
            }
            BitActionResult("已跳到队列第 $index 首：${state().currentSong?.title.orEmpty()}")
        },

        BitAction(
            id = "queue.remove",
            title = "移除队列中的歌曲",
            detail = "按序号（从 0 开始）从播放队列中移除歌曲。",
            category = BitActionCategory.QUEUE,
            params = listOf(
                BitParam("index", BitParamType.INT, true, "队列序号，从 0 开始")
            )
        ) { input ->
            val index = input.int("index") ?: throw BitActionError.MissingParam("index")
            val size = state().queueSize
            if (index < 0 || index >= size) {
                throw BitActionError.InvalidParam("index", "超出队列范围 0..${(size - 1).coerceAtLeast(0)}")
            }
            if (!bridge.removeFromQueue(index)) {
                throw BitActionError.Unavailable("界面层尚未接入 BitBridge")
            }
            BitActionResult("已从队列移除第 $index 首")
        },

        BitAction(
            id = "queue.clear",
            title = "清空播放队列",
            detail = "清空当前播放队列。",
            category = BitActionCategory.QUEUE
        ) {
            if (!bridge.clearQueue()) throw BitActionError.Unavailable("界面层尚未接入 BitBridge")
            BitActionResult("播放队列已清空")
        },

        BitAction(
            id = "queue.set",
            title = "重建播放队列",
            detail = "用一组歌曲（标题数组，可对齐歌手数组）替换当前队列并立即播放第一首或 startIndex 指定的歌曲。",
            category = BitActionCategory.QUEUE,
            params = listOf(
                BitParam("ids", BitParamType.STRING_ARRAY, false, "歌曲 id 数组，优先使用"),
                BitParam("titles", BitParamType.STRING_ARRAY, false, "歌曲标题数组，按播放顺序"),
                BitParam("artists", BitParamType.STRING_ARRAY, false, "与 titles 对齐的歌手数组"),
                BitParam("startIndex", BitParamType.INT, false, "从第几首开始播放，默认 0")
            )
        ) { input ->
            val ids = input.strings("ids").orEmpty()
            val titles = input.strings("titles").orEmpty()
            if (ids.isEmpty() && titles.isEmpty()) {
                throw BitActionError.MissingParam("ids 或 titles")
            }
            val songs = ArrayList<Song>()
            val missing = ArrayList<String>()
            if (ids.isNotEmpty()) {
                val byId = musicRepository.getSongsByIds(ids).first().associateBy { it.id }
                ids.forEach { id ->
                    val hit = byId[id]
                    if (hit == null) missing.add(id) else songs.add(hit)
                }
            } else {
                val artists = input.strings("artists").orEmpty()
                titles.forEachIndexed { index, title ->
                    val artist = artists.getOrNull(index)
                    val hit = matchSongs(title, artist).firstOrNull()
                    if (hit == null) {
                        missing.add(title)
                    } else {
                        songs.add(hit)
                    }
                }
            }
            if (songs.isEmpty()) {
                throw BitActionError.Failed("没有找到任何目标歌曲：${missing.joinToString("、")}")
            }
            val startIndex = (input.int("startIndex") ?: 0).coerceIn(0, songs.size - 1)
            if (!bridge.setQueue(songs, startIndex, "Bit")) {
                throw BitActionError.Unavailable("队列重建需要界面层接入 BitBridge")
            }
            val preview = songs.take(3).joinToString("、") { it.title }
            val missingNote = if (missing.isEmpty()) "" else "；未找到：${missing.joinToString("、")}"
            BitActionResult(
                "队列已重建为 ${songs.size} 首，前 3 首：$preview$missingNote",
                songs = refs(songs, 10)
            )
        },

        BitAction(
            id = "queue.read",
            title = "查看播放队列",
            detail = "读取当前播放队列内容。",
            category = BitActionCategory.QUEUE,
            params = listOf(
                BitParam("limit", BitParamType.INT, false, "最多返回条数，默认 20")
            )
        ) { input ->
            val limit = (input.int("limit") ?: 20).coerceIn(1, 50)
            val queue = bridge.currentQueue()
            val current = state().currentSong?.title ?: "无"
            BitActionResult(
                "当前播放《$current》，队列共 ${queue.size} 首",
                songs = queue.take(limit)
            )
        },

        BitAction(
            id = "queue.reorder",
            title = "调整队列顺序",
            detail = "把队列中的歌曲从 fromIndex 移动到 toIndex（均从 0 开始）。",
            category = BitActionCategory.QUEUE,
            params = listOf(
                BitParam("fromIndex", BitParamType.INT, true, "原位置"),
                BitParam("toIndex", BitParamType.INT, true, "目标位置")
            )
        ) { input ->
            val from = input.int("fromIndex") ?: throw BitActionError.MissingParam("fromIndex")
            val to = input.int("toIndex") ?: throw BitActionError.MissingParam("toIndex")
            val size = state().queueSize
            if (from !in 0 until size || to !in 0 until size) {
                throw BitActionError.InvalidParam("index", "超出队列范围")
            }
            if (!bridge.reorderQueue(from, to)) {
                throw BitActionError.Unavailable("界面层尚未接入 BitBridge")
            }
            BitActionResult("已把队列第 $from 首移动到第 $to 位")
        }
    )

    // ── 曲库（10）───────────────────────────────────────────────────

    private fun libraryActions(): List<BitAction> = listOf(
        BitAction(
            id = "library.search",
            title = "搜索本地曲库",
            detail = "按关键词搜索本地曲库中的歌曲，返回可播放的歌曲列表。",
            category = BitActionCategory.LIBRARY,
            params = listOf(
                BitParam("keyword", BitParamType.STRING, true, "搜索词，可为歌名/歌手/专辑"),
                BitParam("limit", BitParamType.INT, false, "最多返回条数，默认 12")
            )
        ) { input ->
            val keyword = input.requiredString("keyword")
            val limit = (input.int("limit") ?: RESULT_LIMIT).coerceIn(1, 50)
            var hits = runCatching { musicRepository.searchSongs(keyword).first() }
                .getOrDefault(emptyList())
            if (hits.isEmpty()) {
                val key = keyword.lowercase()
                hits = allSongs().filter {
                    it.title.lowercase().contains(key) ||
                        it.displayArtist.lowercase().contains(key) ||
                        it.album.lowercase().contains(key)
                }
            }
            val picked = hits.take(limit)
            if (picked.isEmpty()) {
                return@BitAction BitActionResult("本地曲库里没有匹配「$keyword」的歌曲")
            }
            BitActionResult("找到 ${hits.size} 首匹配「$keyword」的歌曲", songs = refs(picked, limit))
        },

        BitAction(
            id = "library.listSongs",
            title = "列出曲库歌曲",
            detail = "按加入顺序列出本地曲库中的歌曲。",
            category = BitActionCategory.LIBRARY,
            params = listOf(
                BitParam("limit", BitParamType.INT, false, "最多返回条数，默认 20")
            )
        ) { input ->
            val limit = (input.int("limit") ?: 20).coerceIn(1, 50)
            val count = runCatching { musicRepository.getSongCountFlow().first() }.getOrDefault(0)
            val songs = musicRepository.getSongsPage(limit, 0)
            BitActionResult("本地曲库共 $count 首", songs = refs(songs, limit))
        },

        BitAction(
            id = "library.listPlaylists",
            title = "列出歌单",
            detail = "列出本机所有歌单及歌曲数量。",
            category = BitActionCategory.LIBRARY
        ) {
            val lists = playlistPreferencesRepository.getPlaylistsOnce()
            if (lists.isEmpty()) return@BitAction BitActionResult("目前还没有歌单")
            val text = lists.joinToString("、") { "${it.name}（${it.songIds.size} 首）" }
            BitActionResult("共 ${lists.size} 个歌单：$text")
        },

        BitAction(
            id = "library.listAlbums",
            title = "列出专辑",
            detail = "列出本机曲库中的专辑。",
            category = BitActionCategory.LIBRARY
        ) {
            val albums = musicRepository.getAllAlbumsOnce()
            val text = albums.take(30).joinToString("、") { "${it.title} - ${it.artist}" }
            BitActionResult("共 ${albums.size} 张专辑：$text")
        },

        BitAction(
            id = "library.listArtists",
            title = "列出歌手",
            detail = "列出本机曲库中的歌手。",
            category = BitActionCategory.LIBRARY
        ) {
            val artists = musicRepository.getAllArtistsOnce()
            val text = artists.take(30).joinToString("、") { it.name }
            BitActionResult("共 ${artists.size} 位歌手：$text")
        },

        BitAction(
            id = "library.nowPlaying",
            title = "查看当前播放",
            detail = "读取当前播放的歌曲、进度、播放模式与队列长度。",
            category = BitActionCategory.LIBRARY
        ) {
            val snapshot = state()
            val song = snapshot.currentSong
                ?: return@BitAction BitActionResult("当前没有在播放的歌曲")
            val progress = if (snapshot.durationMs > 0) {
                "${formatDuration(snapshot.positionMs)}/${formatDuration(snapshot.durationMs)}"
            } else {
                "未知进度"
            }
            BitActionResult(
                "正在播放《${song.title}》— ${song.artist}，${if (snapshot.isPlaying) "播放中" else "已暂停"}，" +
                    "进度 $progress，模式 ${snapshot.playMode}，队列 ${snapshot.queueSize} 首",
                songs = listOf(song)
            )
        },

        BitAction(
            id = "library.toggleFavorite",
            title = "收藏/取消收藏当前歌曲",
            detail = "切换当前播放歌曲的收藏状态。",
            category = BitActionCategory.LIBRARY,
            focusAnchorId = "player.favorite"
        ) {
            val song = state().currentSong ?: throw BitActionError.Unavailable("当前没有播放中的歌曲")
            if (!bridge.toggleFavoriteCurrentSong()) {
                throw BitActionError.Unavailable("收藏操作需要界面层接入 BitBridge")
            }
            BitActionResult("已切换《${song.title}》的收藏状态")
        },

        BitAction(
            id = "library.favorites",
            title = "列出收藏歌曲",
            detail = "列出已收藏的歌曲，最多 20 首。",
            category = BitActionCategory.LIBRARY
        ) {
            val songs = musicRepository.getFavoriteSongsOnce()
            if (songs.isEmpty()) return@BitAction BitActionResult("还没有收藏的歌曲")
            BitActionResult("共收藏 ${songs.size} 首", songs = refs(songs, 20))
        },

        BitAction(
            id = "library.recent",
            title = "列出最近播放",
            detail = "列出最近播放过的歌曲，最多 15 首。",
            category = BitActionCategory.LIBRARY
        ) {
            val history = playbackStatsRepository.loadPlaybackHistory(15)
            val ids = history.map { it.songId }.distinct()
            if (ids.isEmpty()) return@BitAction BitActionResult("还没有播放记录")
            val songs = musicRepository.getSongsByIds(ids).first()
            BitActionResult("最近播放 ${songs.size} 首", songs = refs(songs, 15))
        },

        BitAction(
            id = "library.stats",
            title = "查看播放统计",
            detail = "读取总播放次数、曲库歌曲数与收藏数。",
            category = BitActionCategory.LIBRARY
        ) {
            val songCount = runCatching { musicRepository.getSongCountFlow().first() }.getOrDefault(0)
            val favoriteCount =
                runCatching { musicRepository.getFavoriteSongCountFlow().first() }.getOrDefault(0)
            val summary = runCatching {
                playbackStatsRepository.loadSummary(StatsTimeRange.ALL, emptyList())
            }.getOrNull()
            val plays = summary?.totalPlayCount ?: 0
            BitActionResult("累计播放 $plays 次 · 曲库 $songCount 首 · 收藏 $favoriteCount 首")
        }
    )

    // ── 歌单（3）────────────────────────────────────────────────────

    private fun playlistActions(): List<BitAction> = listOf(
        BitAction(
            id = "playlist.create",
            title = "创建歌单",
            detail = "创建一个新的空歌单并返回名称。",
            category = BitActionCategory.PLAYLIST,
            params = listOf(
                BitParam("name", BitParamType.STRING, true, "新歌单名称")
            )
        ) { input ->
            val name = input.requiredString("name")
            val existing = playlistPreferencesRepository.getPlaylistsOnce()
                .firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (existing != null) {
                return@BitAction BitActionResult("歌单「${existing.name}」已存在，直接复用它")
            }
            val created = playlistPreferencesRepository.createPlaylist(name = name)
            BitActionResult("已创建歌单「${created.name}」")
        },

        BitAction(
            id = "playlist.addSong",
            title = "把歌曲加入歌单",
            detail = "把本地曲库中的歌曲加入指定歌单，必要时先创建歌单。",
            category = BitActionCategory.PLAYLIST,
            params = listOf(
                BitParam("playlist", BitParamType.STRING, true, "歌单名称"),
                BitParam("title", BitParamType.STRING, true, "歌曲名"),
                BitParam("artist", BitParamType.STRING, false, "歌手名")
            )
        ) { input ->
            val playlistName = input.requiredString("playlist")
            val title = input.requiredString("title")
            val song = matchSongs(title, input.string("artist")).firstOrNull()
                ?: throw BitActionError.Failed("没有找到《$title》")
            val target = playlistPreferencesRepository.getPlaylistsOnce()
                .firstOrNull { it.name.equals(playlistName, ignoreCase = true) }
                ?: playlistPreferencesRepository.createPlaylist(name = playlistName)
            playlistPreferencesRepository.addSongsToPlaylist(target.id, listOf(song.id))
            BitActionResult("已把《${song.title}》加入歌单「${target.name}」")
        },

        BitAction(
            id = "playlist.open",
            title = "打开歌单页面",
            detail = "导航到指定歌单的详情页。",
            category = BitActionCategory.PLAYLIST,
            params = listOf(
                BitParam("name", BitParamType.STRING, true, "歌单名称")
            ),
            focusAnchorId = "tab.library"
        ) { input ->
            val name = input.requiredString("name")
            val playlist = playlistByName(name)
                ?: throw BitActionError.Failed("没有找到歌单「$name」")
            requireIntent(bridge.openPlaylist(playlist.id), "打开歌单")
            BitActionResult("已打开歌单「${playlist.name}」")
        }
    )

    // ── 搜索（1）────────────────────────────────────────────────────

    private fun searchActions(): List<BitAction> = listOf(
        BitAction(
            id = "search.open",
            title = "打开全源搜索",
            detail = "打开全源搜索页面（本地 / NAS / 第三方音源），可携带初始关键词直接搜索。",
            category = BitActionCategory.SEARCH,
            params = listOf(
                BitParam("query", BitParamType.STRING, false, "初始搜索关键词，可为空")
            ),
            focusAnchorId = "home.search"
        ) { input ->
            val query = input.string("query")
            requireIntent(bridge.openSearch(query), "打开搜索")
            if (query.isNullOrBlank()) {
                BitActionResult("已打开全源搜索页")
            } else {
                BitActionResult("已打开全源搜索页并搜索「$query」")
            }
        }
    )

    // ── 导航（6）────────────────────────────────────────────────────

    private fun navigationActions(): List<BitAction> = listOf(
        BitAction(
            id = "nav.switchTab",
            title = "切换底部页签",
            detail = "切换到底部的首页 / 音乐库 / 设置页签。",
            category = BitActionCategory.NAVIGATION,
            params = listOf(
                BitParam(
                    "tab",
                    BitParamType.OPTION,
                    true,
                    "目标页签",
                    listOf("home", "library", "settings")
                )
            )
        ) { input ->
            val tab = input.requiredString("tab")
            requireIntent(bridge.switchTab(tab), "切换页签")
            BitActionResult("已切换到「$tab」")
        },

        BitAction(
            id = "nav.open",
            title = "打开页面",
            detail = "按 key 打开 App 内的固定页面。可用 key：${BitRouteCatalog.promptDescription}。",
            category = BitActionCategory.NAVIGATION,
            params = listOf(
                BitParam(
                    "key",
                    BitParamType.OPTION,
                    true,
                    "页面 key",
                    BitRouteCatalog.keys
                )
            )
        ) { input ->
            val key = input.requiredString("key")
            if (key !in BitRouteCatalog.keys) {
                throw BitActionError.InvalidParam("key", "未知页面 $key")
            }
            requireIntent(bridge.openRoute(key), "打开页面")
            BitActionResult("已打开「${BitRouteCatalog.title(key)}」")
        },

        BitAction(
            id = "nav.openAlbum",
            title = "打开专辑",
            detail = "按专辑名打开专辑详情页。",
            category = BitActionCategory.NAVIGATION,
            params = listOf(
                BitParam("name", BitParamType.STRING, true, "专辑名称")
            )
        ) { input ->
            val name = input.requiredString("name")
            val album = musicRepository.getAllAlbumsOnce().firstOrNull {
                it.title.contains(name, ignoreCase = true)
            } ?: throw BitActionError.Failed("没有找到专辑「$name」")
            requireIntent(bridge.openAlbum(album.id), "打开专辑")
            BitActionResult("已打开专辑「${album.title}」")
        },

        BitAction(
            id = "nav.openArtist",
            title = "打开歌手",
            detail = "按歌手名打开歌手详情页。",
            category = BitActionCategory.NAVIGATION,
            params = listOf(
                BitParam("name", BitParamType.STRING, true, "歌手名称")
            )
        ) { input ->
            val name = input.requiredString("name")
            val artist = musicRepository.getAllArtistsOnce().firstOrNull {
                it.name.contains(name, ignoreCase = true)
            } ?: throw BitActionError.Failed("没有找到歌手「$name」")
            requireIntent(bridge.openArtist(artist.id), "打开歌手")
            BitActionResult("已打开歌手「${artist.name}」")
        },

        BitAction(
            id = "nav.back",
            title = "返回上一页",
            detail = "在当前页签内返回上一级。",
            category = BitActionCategory.NAVIGATION,
            focusAnchorId = "nav.back"
        ) {
            requireIntent(bridge.back(), "返回上一页")
            BitActionResult("已返回上一页")
        },

        BitAction(
            id = "nav.root",
            title = "回到首页",
            detail = "回到首页并清空当前导航栈。",
            category = BitActionCategory.NAVIGATION
        ) {
            requireIntent(bridge.goHome(), "回到首页")
            BitActionResult("已回到首页")
        }
    )

    // ── 界面（16）───────────────────────────────────────────────────

    private fun uiActions(): List<BitAction> = listOf(
        BitAction(
            id = "ui.toast",
            title = "显示提示条",
            detail = "在界面底部弹出一条轻提示。",
            category = BitActionCategory.UI,
            params = listOf(
                BitParam("message", BitParamType.STRING, true, "提示文案")
            )
        ) { input ->
            val message = input.requiredString("message")
            requireIntent(bridge.showToast(message), "显示提示")
            BitActionResult("已显示提示")
        },

        BitAction(
            id = "ui.openFullPlayer",
            title = "展开全屏播放器",
            detail = "把底部迷你播放器展开为全屏播放界面。",
            category = BitActionCategory.UI,
            focusAnchorId = "player.miniBar"
        ) {
            if (state().currentSong == null) throw BitActionError.Unavailable("当前没有播放中的歌曲")
            requireIntent(bridge.openFullPlayer(), "展开全屏播放器")
            BitActionResult("已展开全屏播放器")
        },

        BitAction(
            id = "ui.openLyrics",
            title = "打开歌词页",
            detail = "打开当前歌曲的歌词全屏页。",
            category = BitActionCategory.UI,
            focusAnchorId = "player.lyrics"
        ) {
            if (state().currentSong == null) throw BitActionError.Unavailable("当前没有播放中的歌曲")
            requireIntent(bridge.openLyrics(), "打开歌词页")
            BitActionResult("已请求打开歌词页")
        },

        BitAction(
            id = "ui.openLandscape",
            title = "进入横屏播放",
            detail = "打开全屏播放器并切换到横屏方向。",
            category = BitActionCategory.UI,
            focusAnchorId = "home.quick.landscape"
        ) {
            if (state().currentSong == null) throw BitActionError.Unavailable("当前没有播放中的歌曲")
            requireIntent(bridge.openLandscape(), "进入横屏播放")
            BitActionResult("已请求进入横屏播放")
        },

        BitAction(
            id = "ui.openShare",
            title = "分享当前歌曲",
            detail = "直接拉起系统分享，分享当前播放歌曲的标题、歌手与播放器分享链接。",
            category = BitActionCategory.UI,
            focusAnchorId = "player.share"
        ) {
            if (state().currentSong == null) throw BitActionError.Unavailable("当前没有播放中的歌曲")
            requireIntent(bridge.openShare(), "打开系统分享")
            BitActionResult("已请求打开系统分享")
        },

        BitAction(
            id = "ui.sharePlaylist",
            title = "分享当前歌单",
            detail = "把当前播放队列（歌单）生成分享链接并拉起系统分享。",
            category = BitActionCategory.UI,
            focusAnchorId = "player.queue"
        ) {
            val size = state().queueSize
            if (size <= 0) throw BitActionError.Unavailable("当前播放队列为空，没有可分享的歌单")
            requireIntent(bridge.shareCurrentPlaylist(), "分享当前歌单")
            BitActionResult("已请求分享当前歌单（$size 首）")
        },

        BitAction(
            id = "ui.openQueue",
            title = "打开播放队列",
            detail = "展开播放队列面板。",
            category = BitActionCategory.UI,
            focusAnchorId = "player.queue"
        ) {
            requireIntent(bridge.openQueue(), "打开播放队列")
            BitActionResult("已请求打开播放队列")
        },

        BitAction(
            id = "ui.openSleepTimer",
            title = "打开睡眠定时",
            detail = "打开睡眠定时设置面板；传入 minutes 时直接设置该分钟数并回报剩余时间。",
            category = BitActionCategory.UI,
            params = listOf(
                BitParam(
                    "minutes",
                    BitParamType.INT,
                    false,
                    "直接设置的分钟数；不传则只打开面板"
                )
            ),
            focusAnchorId = "player.sleepTimer"
        ) { input ->
            val minutes = input.int("minutes")
            if (minutes != null) {
                if (minutes <= 0) throw BitActionError.InvalidParam("minutes", "应为大于 0 的整数")
                sleepTimerStateHolder.setSleepTimer(minutes)
                val remaining = sleepTimerStateHolder.activeTimerValueDisplay.value
                return@BitAction BitActionResult(
                    "已设置 $minutes 分钟睡眠定时" + (remaining?.let { "，当前显示：$it" } ?: "")
                )
            }
            requireIntent(bridge.openSleepTimer(), "打开睡眠定时")
            BitActionResult("已请求打开睡眠定时面板")
        },

        BitAction(
            id = "ui.openFavorites",
            title = "打开收藏列表",
            detail = "进入音乐库的「收藏」列表。",
            category = BitActionCategory.UI,
            focusAnchorId = "tab.library"
        ) {
            requireIntent(bridge.openFavorites(), "打开收藏列表")
            BitActionResult("已请求打开收藏列表")
        },

        BitAction(
            id = "ui.openPluginCenter",
            title = "打开插件中心",
            detail = "打开插件中心；可传入 pluginId 以说明目标插件（插件中心暂不支持按 id 深链，会打开列表）。",
            category = BitActionCategory.UI,
            params = listOf(
                BitParam("pluginId", BitParamType.STRING, false, "目标插件 id，可为空")
            )
        ) { input ->
            val pluginId = input.string("pluginId")
            requireIntent(bridge.openPluginCenter(pluginId), "打开插件中心")
            if (pluginId.isNullOrBlank()) {
                BitActionResult("已请求打开插件中心")
            } else {
                BitActionResult("已请求打开插件中心；当前版本插件中心不支持按 pluginId 定位，请在列表中选择「$pluginId」")
            }
        },

        BitAction(
            id = "ui.openAnnualReport",
            title = "打开年度报告",
            detail = "打开年度听歌报告页，默认当前年份。",
            category = BitActionCategory.UI,
            params = listOf(
                BitParam("year", BitParamType.INT, false, "年份，默认当前年")
            )
        ) { input ->
            val year = input.int("year") ?: java.time.Year.now().value
            if (year !in 2000..java.time.Year.now().value) {
                throw BitActionError.InvalidParam("year", "应为 2000 到当前年份")
            }
            requireIntent(bridge.openAnnualReport(year), "打开年度报告")
            BitActionResult("已请求打开 $year 年度报告")
        },

        BitAction(
            id = "ui.setFont",
            title = "设置全局字体",
            detail = "设置应用界面（歌词之外）的全局字体。",
            category = BitActionCategory.UI,
            params = listOf(
                BitParam("font", BitParamType.OPTION, true, "字体", fontOptions)
            )
        ) { input ->
            val font = input.requiredString("font")
            themePreferencesRepository.setAppFontFamily(font)
            BitActionResult("全局字体已设为 $font")
        },

        BitAction(
            id = "ui.setAccent",
            title = "设置强调色",
            detail = "设置应用调色盘的强调色（off 表示关闭调色盘、跟随壁纸取色）。",
            category = BitActionCategory.UI,
            params = listOf(
                BitParam("color", BitParamType.OPTION, true, "强调色", accentOptions.keys.toList())
            )
        ) { input ->
            val color = input.requiredString("color")
            val seed = accentOptions[color]
                ?: throw BitActionError.InvalidParam("color", "未知强调色 $color")
            if (seed == 0) {
                themePreferencesRepository.setAppPaletteEnabled(false)
                BitActionResult("已关闭应用强调色调色盘")
            } else {
                themePreferencesRepository.setCustomPaletteSeedColor(seed)
                themePreferencesRepository.setAppPaletteEnabled(true)
                BitActionResult("强调色已设为 $color")
            }
        },

        BitAction(
            id = "ui.setPlaybackSpeed",
            title = "设置播放速度",
            detail = "设置当前播放倍速，取值 0.5~2.0。",
            category = BitActionCategory.UI,
            params = listOf(
                BitParam("speed", BitParamType.DOUBLE, true, "0.5 到 2.0 之间的倍速")
            )
        ) { input ->
            val speed = input.double("speed") ?: throw BitActionError.MissingParam("speed")
            val clamped = speed.coerceIn(0.5, 2.0)
            dualPlayerEngine.setPlaybackSpeed(clamped.toFloat())
            BitActionResult("播放速度已设为 ${"%.2f".format(clamped)}x")
        },

        BitAction(
            id = "ui.setGlassControls",
            title = "开关玻璃质感控件",
            detail = "切换播放器控件的玻璃质感。",
            category = BitActionCategory.UI,
            params = listOf(
                BitParam("enabled", BitParamType.BOOL, true, "true 开启 / false 关闭")
            )
        ) { input ->
            val enabled = input.bool("enabled") ?: throw BitActionError.MissingParam("enabled")
            userPreferencesRepository.setPlayerGlassControls(enabled)
            BitActionResult(if (enabled) "已开启玻璃质感控件" else "已关闭玻璃质感控件")
        }
    )

    // ── 设置（6）────────────────────────────────────────────────────

    private fun settingsActions(): List<BitAction> = listOf(
        BitAction(
            id = "settings.open",
            title = "打开设置页",
            detail = "打开指定设置分类页面。可用 key：${BitSettingsCatalog.promptDescription}。",
            category = BitActionCategory.SETTINGS,
            params = listOf(
                BitParam(
                    "key",
                    BitParamType.OPTION,
                    true,
                    "设置页 key",
                    BitSettingsCatalog.keys
                )
            ),
            focusAnchorId = "tab.settings"
        ) { input ->
            val key = input.requiredString("key")
            if (key !in BitSettingsCatalog.keys) {
                throw BitActionError.InvalidParam("key", "未知设置页 $key")
            }
            requireIntent(bridge.openSettingsCategory(key), "打开设置页")
            BitActionResult("已打开「${BitSettingsCatalog.title(key)}」")
        },

        BitAction(
            id = "settings.lyricsFontSize",
            title = "设置歌词字号",
            detail = "设置歌词字号档位。",
            category = BitActionCategory.SETTINGS,
            params = listOf(
                BitParam(
                    "size",
                    BitParamType.OPTION,
                    true,
                    "字号档位",
                    listOf("SMALL", "DEFAULT", "LARGE", "EXTRA_LARGE")
                )
            )
        ) { input ->
            val size = input.requiredString("size")
            userPreferencesRepository.setLyricsFontSize(size)
            BitActionResult("歌词字号已设为 $size")
        },

        BitAction(
            id = "settings.lyricsFontFamily",
            title = "切换歌词字体",
            detail = "切换歌词全局字体。",
            category = BitActionCategory.SETTINGS,
            params = listOf(
                BitParam(
                    "family",
                    BitParamType.OPTION,
                    true,
                    "字体",
                    listOf(
                        "DEFAULT", "MONTSERRAT", "SYSTEM_DEFAULT", "SERIF",
                        "SANS_SERIF", "MONOSPACE", "CURSIVE"
                    )
                )
            )
        ) { input ->
            val family = input.requiredString("family")
            userPreferencesRepository.setLyricsFontFamily(family)
            BitActionResult("歌词字体已切换为 $family")
        },

        BitAction(
            id = "settings.glassControls",
            title = "开关玻璃质感控件",
            detail = "切换播放器控件的玻璃质感。",
            category = BitActionCategory.SETTINGS,
            params = listOf(
                BitParam("enabled", BitParamType.BOOL, true, "true 开启 / false 关闭")
            )
        ) { input ->
            val enabled = input.bool("enabled") ?: throw BitActionError.MissingParam("enabled")
            userPreferencesRepository.setPlayerGlassControls(enabled)
            BitActionResult(if (enabled) "已开启玻璃质感控件" else "已关闭玻璃质感控件")
        },

        BitAction(
            id = "settings.accentBackground",
            title = "开关播放器主题强调背景",
            detail = "切换播放器是否使用强调色背景。",
            category = BitActionCategory.SETTINGS,
            params = listOf(
                BitParam("enabled", BitParamType.BOOL, true, "true 开启 / false 关闭")
            )
        ) { input ->
            val enabled = input.bool("enabled") ?: throw BitActionError.MissingParam("enabled")
            userPreferencesRepository.setPlayerAccentBackground(enabled)
            BitActionResult(if (enabled) "已开启强调色背景" else "已关闭强调色背景")
        },

        BitAction(
            id = "settings.playbackSpeed",
            title = "设置播放倍速",
            detail = "设置当前播放倍速，取值 0.5~2.0。",
            category = BitActionCategory.SETTINGS,
            params = listOf(
                BitParam("speed", BitParamType.DOUBLE, true, "0.5 到 2.0 之间的倍速")
            )
        ) { input ->
            val speed = input.double("speed") ?: throw BitActionError.MissingParam("speed")
            val clamped = speed.coerceIn(0.5, 2.0)
            dualPlayerEngine.setPlaybackSpeed(clamped.toFloat())
            BitActionResult("播放倍速已设为 ${"%.2f".format(clamped)}x")
        }
    )

    // ── 投送（3）────────────────────────────────────────────────────

    private fun castActions(): List<BitAction> = listOf(
        BitAction(
            id = "cast.current",
            title = "投送当前歌曲",
            detail = "把当前播放投送到已连接的设备；尚未连接时打开投送面板选择设备。",
            category = BitActionCategory.PLAYBACK
        ) {
            val snapshot = bridge.castState()
            if (snapshot.active) {
                return@BitAction BitActionResult(
                    "已在投送${snapshot.deviceName?.let { "到「$it」" } ?: ""}，继续播放当前歌曲"
                )
            }
            if (!bridge.castCurrent()) {
                throw BitActionError.Unavailable("投送面板没有响应，请重试")
            }
            BitActionResult("已打开投送面板，请选择要投送的设备（当前发现 ${snapshot.availableDevices} 台）")
        },

        BitAction(
            id = "cast.stop",
            title = "停止投送",
            detail = "断开当前投送，声音回到手机播放。",
            category = BitActionCategory.PLAYBACK
        ) {
            if (!bridge.stopCast()) {
                throw BitActionError.Unavailable("当前没有正在进行的投送")
            }
            BitActionResult("已停止投送，播放回到本机")
        },

        BitAction(
            id = "cast.status",
            title = "查看投送状态",
            detail = "读取当前是否在投送、投送设备名称与已发现设备数量。",
            category = BitActionCategory.PLAYBACK
        ) {
            val snapshot = bridge.castState()
            val text = buildString {
                append(if (snapshot.active) "正在投送" else "未在投送")
                snapshot.deviceName?.takeIf { it.isNotBlank() }?.let { append("，设备：$it") }
                if (snapshot.connecting) append("，正在连接")
                append("，发现 ${snapshot.availableDevices} 台设备")
            }
            BitActionResult(text)
        }
    )

    // ── AI（2）───────────────────────────────────────────────────────

    private fun aiActions(): List<BitAction> = listOf(
        BitAction(
            id = "ai.ask",
            title = "向像素播放器 AI 追问",
            detail = "把一段具体问题交给底层 AI 模型单独回答，用于补充知识或做二次判断。",
            category = BitActionCategory.AI,
            params = listOf(
                BitParam("prompt", BitParamType.STRING, true, "要追问的问题")
            )
        ) { input ->
            val prompt = input.requiredString("prompt")
            val answer = aiOrchestrator.generateContent(
                prompt = prompt,
                type = AiSystemPromptType.GENERAL,
                temperature = 0.4f
            )
            BitActionResult(answer)
        },

        BitAction(
            id = "ai.recommend",
            title = "让 AI 从曲库推荐歌曲",
            detail = "结合本地曲库，让像素播放器 AI 推荐 3 首适合现在听的歌，返回可直接播放的歌曲。",
            category = BitActionCategory.AI
        ) {
            val library = allSongs(300)
            if (library.isEmpty()) throw BitActionError.Failed("本地曲库为空，无法推荐")
            val sample = library.take(200).joinToString("\n") { "${it.title} - ${it.displayArtist}" }
            val prompt = """
                你是音乐推荐助手。请从下面的曲库中挑选 3 首适合现在听的歌。
                只输出一个 JSON 数组，元素形如 {"title":"歌名","artist":"歌手"}，不要输出任何解释。
                曲库：
                $sample
            """.trimIndent()
            val answer = aiOrchestrator.generateContent(
                prompt = prompt,
                type = AiSystemPromptType.GENERAL,
                temperature = 0.4f
            )
            val jsonText = extractOutermostJsonArray(answer)
                ?: extractOutermostJsonObject(answer)
                ?: throw BitActionError.Failed("AI 返回的内容无法解析")
            val element = runCatching { Json.parseToJsonElement(fixIncompleteJson(jsonText)) }.getOrNull()
            val matches = ArrayList<Song>()
            val source = (element as? JsonArray)
                ?: ((element as? JsonObject)?.get("songs") as? JsonArray)
            if (source != null) {
                for (item in source) {
                    val obj = item as? JsonObject ?: continue
                    val title = (obj["title"] as? JsonPrimitive)?.content ?: continue
                    val artist = (obj["artist"] as? JsonPrimitive)?.content
                    matchSongs(title, artist).firstOrNull()?.let { song ->
                        if (matches.none { it.id == song.id }) matches.add(song)
                    }
                }
            }
            if (matches.isEmpty()) {
                BitActionResult("AI 推荐没有匹配到曲库歌曲：$answer")
            } else {
                BitActionResult("AI 推荐了 ${matches.size} 首：${matches.joinToString("、") { it.title }}", songs = refs(matches))
            }
        }
    )

    // ── 系统（1）────────────────────────────────────────────────────

    private fun systemActions(): List<BitAction> = listOf(
        BitAction(
            id = "app.capabilities",
            title = "查看 Bit 可调用的能力",
            detail = "列出当前所有可调用动作的分类与数量、已安装插件数量，用于确认能力边界。",
            category = BitActionCategory.SYSTEM
        ) {
            val registry = registryProvider.get()
            val summary = registry.enabledCategorySummary()
                .joinToString("、") { "${it.first.displayName} ${it.second}" }
            val plugins = pluginManager.installed.value
            val enabled = plugins.count { it.enabled }
            BitActionResult(
                "可调用动作 ${registry.enabledActionCount} 个（$summary）；" +
                    "插件 ${plugins.size} 个，其中已启用 $enabled 个。"
            )
        }
    )
}
