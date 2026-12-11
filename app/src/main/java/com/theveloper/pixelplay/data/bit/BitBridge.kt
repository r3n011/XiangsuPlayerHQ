package com.theveloper.pixelplay.data.bit

import androidx.media3.common.Player
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import com.theveloper.pixelplay.presentation.viewmodel.PlaybackStateHolder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** Bit 执行舞台回调；UI 层实现后注入，默认全部空实现。实现内部需自行切回主线程。 */
interface BitStageController {
    /** 任务开始：舞台整体上屏。 */
    fun beginTask() {}

    /** 步骤预告：先把要做什么显示在 HUD 上。 */
    fun previewStep(
        stepIndex: Int,
        stepCount: Int,
        title: String,
        toolId: String,
        anchorId: String?
    ) {}

    /** 进入执行态：聚光灯亮起。 */
    fun beginStep(
        stepIndex: Int,
        stepCount: Int,
        title: String,
        toolId: String,
        anchorId: String?
    ) {}

    /** 单步结束。 */
    fun finishStep(state: BitStepState) {}

    /** 计划执行完、等待模型收口。 */
    fun markSummarizing() {}

    /** 任务结束：舞台整体收起。 */
    fun endTask() {}

    companion object {
        /** 默认空实现。 */
        val Noop: BitStageController = object : BitStageController {}
    }
}

/** UI 意图事件；UI 层收集 [BitUiIntentBus.requests] 后执行真实导航或展示并回填确认。 */
sealed interface BitUiIntent {
    /** 弹出轻提示。 */
    data class Toast(val message: String) : BitUiIntent

    /** 展开全屏播放器。 */
    data object OpenFullPlayer : BitUiIntent

    /** 打开歌词页。 */
    data object OpenLyrics : BitUiIntent

    /** 进入横屏播放。 */
    data object OpenLandscape : BitUiIntent

    /** 分享当前歌曲。 */
    data object OpenShare : BitUiIntent

    /** 打开播放队列。 */
    data object OpenQueue : BitUiIntent

    /** 打开睡眠定时面板；[minutes] 非空时直接设置为该分钟数。 */
    data class OpenSleepTimer(val minutes: Int? = null) : BitUiIntent

    /** 打开投送面板（选择 Chromecast / 远程播放设备）。 */
    data object OpenCastPanel : BitUiIntent

    /** 分享当前播放队列（歌单）。 */
    data object ShareCurrentPlaylist : BitUiIntent

    /** 打开年度听歌报告。 */
    data class OpenAnnualReport(val year: Int) : BitUiIntent

    /** 打开收藏列表。 */
    data object OpenFavorites : BitUiIntent

    /** 打开全源搜索，可携带初始关键词。 */
    data class OpenSearch(val query: String?) : BitUiIntent

    /** 打开歌单详情。 */
    data class OpenPlaylist(val playlistId: String) : BitUiIntent

    /** 打开插件控制面板。 */
    data class OpenPluginCenter(val pluginId: String?) : BitUiIntent

    /** 打开设置分类。 */
    data class OpenSettingsCategory(val categoryId: String) : BitUiIntent

    /** 切换底部页签。 */
    data class SwitchTab(val tab: String) : BitUiIntent

    /** 按 key 打开页面。 */
    data class OpenRoute(val key: String) : BitUiIntent

    /** 打开专辑。 */
    data class OpenAlbum(val albumId: Long) : BitUiIntent

    /** 打开歌手。 */
    data class OpenArtist(val artistId: Long) : BitUiIntent

    /** 返回上一页。 */
    data object Back : BitUiIntent

    /** 回到首页。 */
    data object GoHome : BitUiIntent
}

/** Bit 与 UI 之间的单向意图总线；支持等待界面确认，避免「假成功」。 */
object BitUiIntentBus {

    /** 一条等待界面确认的意图请求。 */
    data class Request(
        val id: Long,
        val intent: BitUiIntent,
        val ack: CompletableDeferred<Boolean>
    )

    /** 界面确认超时（毫秒）。 */
    private const val ACK_TIMEOUT_MS = 2_500L

    private val counter = AtomicLong(0L)

    private val _requests = MutableSharedFlow<Request>(extraBufferCapacity = 32)

    /** 待界面执行的意图请求流。 */
    val requests: SharedFlow<Request> = _requests.asSharedFlow()

    /**
     * 发送意图并等待界面确认。
     *
     * @return true 表示界面已执行；false 表示没有界面订阅、缓冲已满或超时。
     */
    suspend fun dispatch(
        intent: BitUiIntent,
        timeoutMs: Long = ACK_TIMEOUT_MS
    ): Boolean {
        val request = Request(counter.incrementAndGet(), intent, CompletableDeferred())
        if (!_requests.tryEmit(request)) return false
        return withTimeoutOrNull(timeoutMs) { request.ack.await() } ?: false
    }

    /** 界面执行完成后回填结果。 */
    fun complete(request: Request, success: Boolean) {
        if (!request.ack.isCompleted) request.ack.complete(success)
    }
}

/** 当前播放状态快照。 */
data class BitPlaybackState(
    val currentSong: BitSongRef? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val playMode: String = "sequential",
    val queueSize: Int = 0,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleEnabled: Boolean = false
)

/** 当前投送（Chromecast / 远程播放）状态快照。 */
data class BitCastState(
    val active: Boolean = false,
    val connecting: Boolean = false,
    val deviceName: String? = null,
    val availableDevices: Int = 0
)

/**
 * Bit 与宿主界面的聚合桥接。
 *
 * 播放队列操作、导航与界面动作默认走 [BitUiIntentBus] 或降级为空操作；
 * UI 层（PlayerViewModel / 导航）实现该接口并通过 [BitBridgeHolder] 注入后即可真实执行。
 */
interface BitBridge {
    /** 读取当前播放状态。 */
    fun currentState(): BitPlaybackState

    /** 读取当前播放队列。 */
    fun currentQueue(): List<BitSongRef> = emptyList()

    /** 当前页签标识。 */
    fun currentTab(): String = ""

    /** 当前导航深度。 */
    fun currentRouteDepth(): Int = 0

    /** 用给定歌曲重建队列并从 [start] 开始播放。 */
    suspend fun playSongs(songs: List<Song>, start: Song, queueName: String): Boolean = false

    /** 随机播放全部曲库。 */
    suspend fun shuffleAll(): Boolean = false

    /** 随机播放收藏歌曲。 */
    suspend fun shuffleFavorites(): Boolean = false

    /** 把歌曲追加到队列末尾。 */
    suspend fun addToQueue(song: Song): Boolean = false

    /** 把歌曲插到当前播放的下一首。 */
    suspend fun playNext(song: Song): Boolean = false

    /** 按队列序号移除歌曲。 */
    suspend fun removeFromQueue(index: Int): Boolean = false

    /** 跳到队列第 [index] 首。 */
    suspend fun jumpToQueueIndex(index: Int): Boolean = false

    /** 调整队列顺序。 */
    suspend fun reorderQueue(fromIndex: Int, toIndex: Int): Boolean = false

    /** 清空播放队列。 */
    suspend fun clearQueue(): Boolean = false

    /** 设置播放模式：sequential / shuffle / repeatOne / repeatAll。 */
    suspend fun setPlayMode(mode: String): Boolean = false

    /** 收藏 / 取消收藏当前歌曲。 */
    suspend fun toggleFavoriteCurrentSong(): Boolean = false

    /** 用给定歌曲重建播放队列，从 [startIndex] 开始播放。 */
    suspend fun setQueue(songs: List<Song>, startIndex: Int, queueName: String): Boolean = false

    /** 读取投送状态。 */
    fun castState(): BitCastState = BitCastState()

    /** 投送当前播放：已投送返回 true；未投送时打开投送面板并返回 true。 */
    suspend fun castCurrent(): Boolean = false

    /** 停止投送。 */
    suspend fun stopCast(): Boolean = false

    /** 弹出轻提示。 */
    suspend fun showToast(message: String): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.Toast(message))

    /** 展开全屏播放器。 */
    suspend fun openFullPlayer(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenFullPlayer)

    /** 打开歌词页。 */
    suspend fun openLyrics(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenLyrics)

    /** 进入横屏播放。 */
    suspend fun openLandscape(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenLandscape)

    /** 分享当前歌曲。 */
    suspend fun openShare(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenShare)

    /** 打开播放队列。 */
    suspend fun openQueue(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenQueue)

    /** 打开睡眠定时面板。 */
    suspend fun openSleepTimer(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenSleepTimer())

    /** 打开投送面板。 */
    suspend fun openCastPanel(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenCastPanel)

    /** 分享当前歌单。 */
    suspend fun shareCurrentPlaylist(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.ShareCurrentPlaylist)

    /** 打开收藏列表。 */
    suspend fun openFavorites(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenFavorites)

    /** 打开全源搜索。 */
    suspend fun openSearch(query: String? = null): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenSearch(query))

    /** 打开歌单详情。 */
    suspend fun openPlaylist(playlistId: String): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenPlaylist(playlistId))

    /** 打开插件控制面板。 */
    suspend fun openPluginCenter(pluginId: String? = null): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenPluginCenter(pluginId))

    /** 打开设置分类。 */
    suspend fun openSettingsCategory(categoryId: String): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenSettingsCategory(categoryId))

    /** 切换底部页签。 */
    suspend fun switchTab(tab: String): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.SwitchTab(tab))

    /** 按 key 打开页面。 */
    suspend fun openRoute(key: String): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenRoute(key))

    /** 打开专辑详情。 */
    suspend fun openAlbum(albumId: Long): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenAlbum(albumId))

    /** 打开歌手详情。 */
    suspend fun openArtist(artistId: Long): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenArtist(artistId))

    /** 打开年度报告。 */
    suspend fun openAnnualReport(year: Int): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.OpenAnnualReport(year))

    /** 返回上一页。 */
    suspend fun back(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.Back)

    /** 回到首页。 */
    suspend fun goHome(): Boolean =
        BitUiIntentBus.dispatch(BitUiIntent.GoHome)
}

/** 默认桥接：只读播放状态与队列，写操作降级为失败，界面动作走意图总线。 */
@Singleton
class DefaultBitBridge @Inject constructor(
    private val playbackStateHolder: PlaybackStateHolder,
    private val dualPlayerEngine: DualPlayerEngine
) : BitBridge {

    override fun currentState(): BitPlaybackState {
        val stable = playbackStateHolder.stablePlayerState.value
        val song = stable.currentSong
        val mode = when {
            stable.isShuffleEnabled -> "shuffle"
            stable.repeatMode == Player.REPEAT_MODE_ONE -> "repeatOne"
            stable.repeatMode == Player.REPEAT_MODE_ALL -> "repeatAll"
            else -> "sequential"
        }
        return BitPlaybackState(
            currentSong = song?.let { BitSongResolver.toRef(it) },
            isPlaying = stable.isPlaying,
            positionMs = playbackStateHolder.currentPosition.value,
            durationMs = stable.totalDuration,
            volume = runCatching { dualPlayerEngine.currentVolume }.getOrDefault(1f),
            playMode = mode,
            queueSize = runCatching { dualPlayerEngine.masterPlayer.mediaItemCount }.getOrDefault(0),
            repeatMode = stable.repeatMode,
            shuffleEnabled = stable.isShuffleEnabled
        )
    }

    override fun currentQueue(): List<BitSongRef> {
        val player = runCatching { dualPlayerEngine.masterPlayer }.getOrNull() ?: return emptyList()
        val count = runCatching { player.mediaItemCount }.getOrDefault(0)
        return (0 until count).mapNotNull { index ->
            val item = runCatching { player.getMediaItemAt(index) }.getOrNull() ?: return@mapNotNull null
            val metadata = item.mediaMetadata
            val title = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            BitSongRef(
                id = item.mediaId,
                title = title,
                artist = metadata.artist?.toString().orEmpty(),
                album = metadata.albumTitle?.toString().orEmpty(),
                albumArtUri = metadata.artworkUri?.toString()
            )
        }
    }

    override suspend fun setPlayMode(mode: String): Boolean {
        return when (mode) {
            "repeatOne" -> {
                playbackStateHolder.setRepeatMode(Player.REPEAT_MODE_ONE)
                true
            }
            "repeatAll" -> {
                playbackStateHolder.setRepeatMode(Player.REPEAT_MODE_ALL)
                true
            }
            "sequential" -> {
                if (playbackStateHolder.stablePlayerState.value.isShuffleEnabled) {
                    false
                } else {
                    playbackStateHolder.setRepeatMode(Player.REPEAT_MODE_OFF)
                    true
                }
            }
            // 随机模式需要重排队列，必须由界面层注入的实现处理
            else -> false
        }
    }
}

/** 桥接注入点：UI 层把真实实现写入 [bridge]，Bit 工具与上下文立即生效。 */
@Singleton
class BitBridgeHolder @Inject constructor(
    default: DefaultBitBridge
) {
    @Volatile
    var bridge: BitBridge = default
}
