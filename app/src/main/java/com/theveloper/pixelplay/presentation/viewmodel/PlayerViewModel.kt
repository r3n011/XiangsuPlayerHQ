package com.theveloper.pixelplay.presentation.viewmodel

import com.theveloper.pixelplay.utils.AppLocaleManager

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.os.Trace
import android.os.SystemClock
import android.media.MediaMetadataRetriever
import android.util.Log
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import androidx.compose.animation.core.Animatable
import androidx.core.content.ContextCompat
import com.theveloper.pixelplay.data.model.LibraryTabId
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.Timeline
import com.theveloper.pixelplay.data.netease.DailyRecommendSong
import com.theveloper.pixelplay.data.netease.NeteaseRepository
import com.theveloper.pixelplay.data.netease.PersonalFmApi
import com.theveloper.pixelplay.data.netease.PersonalFmSongDetail
import com.theveloper.pixelplay.data.lx.LxSongInfo
import com.theveloper.pixelplay.data.lx.toLxMusicInfoMap
import com.theveloper.pixelplay.data.playback.OnlineSourceOption
import com.theveloper.pixelplay.data.radio.RadioRepository
import com.theveloper.pixelplay.data.radio.RadioStation
import com.theveloper.pixelplay.data.radio.RadioStationMedia
import com.theveloper.pixelplay.data.soulseek.SoulseekStreamProxy
import com.theveloper.pixelplay.data.kugou.KugouAudiobookChapter
import com.theveloper.pixelplay.data.kugou.toKugouAudioUri
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.mediarouter.media.MediaControlIntent
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.SessionManager
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.EotStateHolder
import com.theveloper.pixelplay.data.ai.SongMetadata
import com.theveloper.pixelplay.data.media.CoverArtUpdate
import com.theveloper.pixelplay.data.model.Album
import com.theveloper.pixelplay.data.model.Artist
import com.theveloper.pixelplay.data.model.FolderSource
import com.theveloper.pixelplay.data.model.Genre
import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.data.model.LyricsSourcePreference
import com.theveloper.pixelplay.data.model.SearchFilterType
import com.theveloper.pixelplay.data.listentogether.isNeteaseTogetherSong
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.model.SortOption
import com.theveloper.pixelplay.data.model.toLibraryTabIdOrNull
import com.theveloper.pixelplay.data.provider.SharedArtworkContentProvider
import com.theveloper.pixelplay.data.preferences.BackgroundStyle
import com.theveloper.pixelplay.data.preferences.CarouselStyle
import com.theveloper.pixelplay.data.preferences.LibraryManualOrderType
import com.theveloper.pixelplay.data.preferences.LibraryNavigationMode
import com.theveloper.pixelplay.data.preferences.NavBarStyle
import com.theveloper.pixelplay.data.preferences.NavRailStyle
import com.theveloper.pixelplay.data.preferences.FullPlayerLoadingTweaks
import com.theveloper.pixelplay.data.preferences.AiPreferencesRepository
import com.theveloper.pixelplay.data.preferences.AlbumArtPaletteStyle
import com.theveloper.pixelplay.data.preferences.PlayerBackgroundMode
import com.theveloper.pixelplay.data.preferences.TabletPlayerLayout
import com.theveloper.pixelplay.data.preferences.PlayerStyle
import com.theveloper.pixelplay.data.preferences.RoamingMode
import com.theveloper.pixelplay.presentation.components.PlayerProgressStyle
import com.theveloper.pixelplay.presentation.components.PlayerThumbStyle
import com.theveloper.pixelplay.data.preferences.ThemePreferencesRepository
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.preferences.AlbumArtQuality
import com.theveloper.pixelplay.data.preferences.ThemePreference
import com.theveloper.pixelplay.data.repository.LyricsSearchResult
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.service.MusicNotificationProvider
import com.theveloper.pixelplay.data.service.MusicService
import com.theveloper.pixelplay.data.service.cast.CastRemotePlaybackState
import com.theveloper.pixelplay.data.service.player.CastPlayer
import com.theveloper.pixelplay.data.service.http.MediaFileHttpServerService
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import com.theveloper.pixelplay.data.worker.SyncManager
import com.theveloper.pixelplay.presentation.model.collectRecentlyPlayedSongIds
import com.theveloper.pixelplay.utils.AppShortcutManager
import com.theveloper.pixelplay.utils.ValidatedLyricsImport
import com.theveloper.pixelplay.utils.QueueUtils
import com.theveloper.pixelplay.utils.MediaItemBuilder
import com.theveloper.pixelplay.utils.LocalArtworkUri
import com.theveloper.pixelplay.utils.KuromojiEngine
import com.theveloper.pixelplay.utils.LyricsUtils
import com.theveloper.pixelplay.utils.StorageType
import com.theveloper.pixelplay.utils.StorageUtils
import com.theveloper.pixelplay.utils.ZipShareHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.util.Locale
import javax.inject.Inject
import androidx.paging.PagingData
import androidx.paging.cachedIn
import coil.imageLoader
import coil.memory.MemoryCache
import dagger.Lazy

private const val CAST_LOG_TAG = "PlayerCastTransfer"
private const val ENABLE_FOLDERS_SOURCE_SWITCHING = true
private const val MAX_ALBUM_BATCH_SELECTION = 6
private const val SONG_ID_QUERY_CHUNK_SIZE = 900
private const val HOME_MIX_PREVIEW_LIMIT = 48
private const val EXTERNAL_SONG_ID_PREFIX = "external:"
private val LOCAL_PLAYBACK_SCHEMES = setOf("content", "file", "android.resource")

internal fun List<Song>.toPlaybackQueue(): ImmutableList<Song> = when (this) {
    is PersistentList<Song> -> this
    is ImmutableList<Song> -> this
    else -> this.toPersistentList()
}

internal fun ImmutableList<Song>.asPersistentPlaybackQueue(): PersistentList<Song> =
    this as? PersistentList<Song> ?: this.toPersistentList()

internal fun ImmutableList<Song>.replaceSong(updatedSong: Song): ImmutableList<Song> {
    val index = indexOfFirst { it.id == updatedSong.id }
    if (index == -1) return this
    return asPersistentPlaybackQueue().set(index, updatedSong)
}

private fun ImmutableList<Song>.removeSongById(songId: String): ImmutableList<Song> {
    val index = indexOfFirst { it.id == songId }
    if (index == -1) return this
    return asPersistentPlaybackQueue().removeAt(index)
}

private fun ImmutableList<Song>.moveSong(fromIndex: Int, toIndex: Int): ImmutableList<Song> {
    if (fromIndex == toIndex || fromIndex !in indices || toIndex !in indices) return this
    val movedSong = this[fromIndex]
    return asPersistentPlaybackQueue()
        .removeAt(fromIndex)
        .add(toIndex, movedSong)
}

private fun moveQueueIndex(index: Int, fromIndex: Int, toIndex: Int): Int {
    if (index == C.INDEX_UNSET || fromIndex == toIndex) return index
    return when {
        index == fromIndex -> toIndex
        fromIndex < toIndex && index in (fromIndex + 1)..toIndex -> index - 1
        toIndex < fromIndex && index in toIndex until fromIndex -> index + 1
        else -> index
    }
}

internal data class QueueTimelineSignature(
    val count: Int,
    val orderHash: Long,
    val firstMediaId: String?,
    val lastMediaId: String?
)

data class PlaybackAudioMetadata(
    val mediaId: String? = null,
    val mimeType: String? = null,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val channelCount: Int? = null,
    val bitDepth: Int? = null,
    /**
     * 已确定的音质标签（如 "320 kbps • MP3 · 44.1 kHz"）。
     *
     * 保存在 ViewModel 层，UI 直接读取：FullPlayer 内容因展开/折叠被回收再重组时，
     * 本地 remember 状态会丢失导致音质标签消失，此字段可跨 UI 重组存活。
     * 采用"不降级"规则：完整标签（带码率/采样率）一旦出现，后续不完整标签不覆盖。
     */
    val displayLabel: String? = null
)

private data class SortOptionsSnapshot(
    val songSort: SortOption,
    val albumSort: SortOption,
    val artistSort: SortOption,
    val folderSort: SortOption,
    val favoriteSort: SortOption,
)

private data class AiUiSnapshot(
    val showAiPlaylistSheet: Boolean,
    val isGeneratingAiPlaylist: Boolean,
    val aiStatus: String?,
    val aiError: String?,
    val isGeneratingAiMetadata: Boolean,
)

internal data class PreparedPlaybackQueueSegments(
    val beforeCurrent: List<MediaItem>,
    val afterCurrent: List<MediaItem>,
    val currentIndex: Int
)

private data class ResolvedAlbumSelection(
    val albums: List<Album>,
    val songs: List<Song>,
    val wasTrimmed: Boolean
)

@UnstableApi
@SuppressLint("LogNotTimber")
@OptIn(coil.annotation.ExperimentalCoilApi::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val radioRepository: RadioRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiPreferencesRepository: AiPreferencesRepository,
    private val shareLinkHandler: com.theveloper.pixelplay.data.share.ShareLinkHandler,
    private val themePreferencesRepository: ThemePreferencesRepository,
    val syncManager: SyncManager, // Inyectar SyncManager

    private val dualPlayerEngine: DualPlayerEngine,
    private val appShortcutManager: AppShortcutManager,
    private val telegramCacheManagerProvider: Lazy<com.theveloper.pixelplay.data.telegram.TelegramCacheManager>,
    private val listeningStatsTracker: ListeningStatsTracker,
    private val dailyMixStateHolder: DailyMixStateHolder,
    private val lyricsStateHolder: LyricsStateHolder,
    private val castStateHolder: CastStateHolder,
    private val castRouteStateHolder: CastRouteStateHolder,
    private val queueStateHolder: QueueStateHolder,
    private val queueUndoStateHolder: QueueUndoStateHolder,
    private val playlistDismissUndoStateHolder: PlaylistDismissUndoStateHolder,
    private val playbackStateHolder: PlaybackStateHolder,
    private val connectivityStateHolder: ConnectivityStateHolder,
    private val sleepTimerStateHolder: SleepTimerStateHolder,
    private val searchStateHolder: SearchStateHolder,
    private val aiStateHolder: AiStateHolder,
    private val libraryStateHolder: LibraryStateHolder,
    private val folderNavigationStateHolder: FolderNavigationStateHolder,
    private val libraryTabsStateHolder: LibraryTabsStateHolder,
    private val castTransferStateHolder: CastTransferStateHolder,
    private val metadataEditStateHolder: MetadataEditStateHolder,
    private val songRemovalStateHolder: SongRemovalStateHolder,
    private val externalMediaStateHolder: ExternalMediaStateHolder,
    val themeStateHolder: ThemeStateHolder,
    val multiSelectionStateHolder: MultiSelectionStateHolder,
    val playlistSelectionStateHolder: PlaylistSelectionStateHolder,
    private val sessionToken: SessionToken,
    private val mediaControllerFactory: com.theveloper.pixelplay.data.media.MediaControllerFactory,
    val lxSearchApi: com.theveloper.pixelplay.data.lx.LxSearchApi,
    private val lxJsEngine: com.theveloper.pixelplay.data.lx.LxJsEngine,
    private val neteaseRepository: com.theveloper.pixelplay.data.netease.NeteaseRepository,
    val personalFmApi: com.theveloper.pixelplay.data.netease.PersonalFmApi,
    private val songRecognitionRepository: com.theveloper.pixelplay.data.recognition.SongRecognitionRepository,
    private val kugouFmApi: com.theveloper.pixelplay.data.kugou.KugouFmApi,
    private val builtInSourceSearchApi: com.theveloper.pixelplay.data.cloudsearch.BuiltInSourceSearchApi,
    private val neteaseRecommendApi: com.theveloper.pixelplay.data.netease.NeteaseRecommendApi,
    private val homeFeedRepository: com.theveloper.pixelplay.data.netease.HomeFeedRepository,
    private val neteaseSongInfoRepository: com.theveloper.pixelplay.data.netease.info.NeteaseSongInfoRepository,
    private val bluetoothLyricsManager: com.theveloper.pixelplay.data.service.bluetooth.BluetoothLyricsManager,
    private val dotImageRepositoryProvider: Lazy<com.theveloper.pixelplay.data.repository.DotImageRepository>,
    private val neteaseDownloadService: com.theveloper.pixelplay.data.service.http.NeteaseDownloadService,
    private val musicDownloadServiceProvider: Lazy<com.theveloper.pixelplay.data.service.http.MusicDownloadService>,
    val listenTogetherCoordinator: com.theveloper.pixelplay.data.listentogether.ListenTogetherCoordinator,
    private val aiCompanionManager: com.theveloper.pixelplay.data.ai.AiCompanionManager,
    private val glyphMatrixController: com.theveloper.pixelplay.data.service.glyph.GlyphMatrixController,
    private val audioVisualizer: com.theveloper.pixelplay.data.service.visualizer.AudioVisualizer,
    private val playbackSourceStatusHolder: com.theveloper.pixelplay.data.playback.PlaybackSourceStatusHolder,
    private val onlineSourceResolver: com.theveloper.pixelplay.data.playback.OnlineSourceResolver,
    private val transitionMixEngine: com.theveloper.pixelplay.data.service.transition.TransitionMixEngine,
    private val longAudioResumeStore: com.theveloper.pixelplay.data.preferences.LongAudioResumeStore,
    private val playbackExtrasPreferences: com.theveloper.pixelplay.data.preferences.PlaybackExtrasPreferences,
    private val startupGate: com.theveloper.pixelplay.utils.StartupGate,
) : ViewModel() {

    @Volatile
    private var longAudioSettings: com.theveloper.pixelplay.data.preferences.LongAudioResumeSettings =
        com.theveloper.pixelplay.data.preferences.LongAudioResumeSettings()

    @Volatile
    private var previousButtonBehavior: com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior =
        com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior.DEFAULT

    private val _miniPlayerSwipeToSkip = MutableStateFlow(true)
    val miniPlayerSwipeToSkip: StateFlow<Boolean> = _miniPlayerSwipeToSkip

    @Volatile
    private var autoplayOnSkip: Boolean = false

    // 这些 StateFlow 会被 init 里的 playbackExtrasPreferences.playbackSpeed.collect 立即访问，
    // 必须声明在 init 之前；否则 DataStore 同步首发时字段还是 null，启动即 NPE。
    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    /** ⚡ 独立变调（PlaybackParameters.pitch，1f = 原调）；联动开关开启时跟随倍速。 */
    private val _playbackPitch = MutableStateFlow(1f)
    val playbackPitch: StateFlow<Float> = _playbackPitch.asStateFlow()

    data class LongAudioResumeSuggestion(
        val songId: String,
        val title: String,
        val positionMs: Long,
        val durationMs: Long,
    )

    private val _longAudioResumeSuggestion = MutableStateFlow<LongAudioResumeSuggestion?>(null)
    val longAudioResumeSuggestion: StateFlow<LongAudioResumeSuggestion?> =
        _longAudioResumeSuggestion.asStateFlow()

    private fun isLongAudio(songId: String?, title: String, durationMs: Long): Boolean =
        !songId.isNullOrBlank() &&
            longAudioSettings.mode != com.theveloper.pixelplay.data.preferences.LongAudioResumeMode.OFF &&
            durationMs >= longAudioSettings.minMinutes * 60_000L

    private fun saveLongAudioPosition() {
        if (longAudioSettings.mode == com.theveloper.pixelplay.data.preferences.LongAudioResumeMode.OFF) return
        val state = playbackStateHolder.stablePlayerState.value
        val song = state.currentSong ?: return
        val duration = state.totalDuration.takeIf { it > 0 } ?: song.duration
        if (!isLongAudio(song.id, song.title, duration)) return
        val position = playbackStateHolder.currentPosition.value.coerceAtLeast(0L)
        if (position >= duration - 15_000L) {
            longAudioResumeStore.clear(song.id)
            if (_longAudioResumeSuggestion.value?.songId == song.id) _longAudioResumeSuggestion.value = null
        } else if (position > 5_000L) {
            longAudioResumeStore.save(song.id, position)
        }
    }

    fun acceptLongAudioResume() {
        val suggestion = _longAudioResumeSuggestion.value ?: return
        _longAudioResumeSuggestion.value = null
        seekTo(suggestion.positionMs)
    }

    fun dismissLongAudioResume() {
        val suggestion = _longAudioResumeSuggestion.value ?: return
        longAudioResumeStore.clear(suggestion.songId)
        _longAudioResumeSuggestion.value = null
    }

    /** 智能过渡丝带 / 「下一首已就绪」状态条观察的状态。 */
    val transitionMixState: StateFlow<com.theveloper.pixelplay.data.service.transition.TransitionMixState> =
        transitionMixEngine.state

    // ─── 网易云账户相关 ────────────────────────────────────────────────────
    val neteaseCookie: String
        get() = neteaseRepository.getCookieString()
    val neteaseUserId: Long
        get() = neteaseRepository.userId
    val isNeteaseLoggedIn: Boolean
        get() = neteaseRepository.isLoggedIn
    val neteaseLoggedInFlow: StateFlow<Boolean>
        get() = neteaseRepository.isLoggedInFlow

    // ─── 网易云每日推荐 ──────────────────────────────────────────────────
    private val _dailyRecommendState =
        MutableStateFlow<DailyRecommendUiState>(DailyRecommendUiState.Hidden)
    val dailyRecommendState: StateFlow<DailyRecommendUiState> = _dailyRecommendState.asStateFlow()

    // 每日推荐播放时批量解析播放链接的进度（与搜索页"获取播放链接"动画一致）
    private val _dailyResolveProgress = MutableStateFlow<Float?>(null)
    val dailyResolveProgress: StateFlow<Float?> = _dailyResolveProgress.asStateFlow()
    private val _dailyResolveLabel = MutableStateFlow<String?>(null)
    val dailyResolveLabel: StateFlow<String?> = _dailyResolveLabel.asStateFlow()

    // ⚡ 当前正在逐首解析播放链接的每日推荐歌曲 id：
    // 在每日推荐列表的歌曲标题右侧显示"获取播放链接…"加载提示（与搜索页 loadingSongId 一致）
    private val _dailyResolvingSongId = MutableStateFlow<String?>(null)
    val dailyResolvingSongId: StateFlow<String?> = _dailyResolvingSongId.asStateFlow()

    // ⚡ 每日推荐逐首懒加载状态（听那首加载哪首）：
    // dailyQueueDetails: songId -> 网易云歌曲详情（用于解析播放链接）
    // dailyResolvedSongIds: 已解析出真实播放 URL 的 songId
    // dailyResolveJobs: 正在解析中的 songId（防止并发重复解析）
    private val dailyQueueDetails = java.util.concurrent.ConcurrentHashMap<String, PersonalFmSongDetail>()
    private val dailyResolvedSongIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val dailyResolveJobs = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** 上一次每日推荐解析失败的时间戳：连续失败时放慢跳过节奏，避免"马上一首一首跳到最后一首" */
    private var lastDailyResolveFailureAtMs = 0L

    /** 已加载的每日推荐日期（yyyy-MM-dd），跨天自动失效重新拉取 */
    private var loadedDailyRecommendDate: String? = null

    /** 漫游歌曲 URL 失效连续重试次数（songId -> count），超过上限顺延下一首 */
    private val roamingErrorRetryCounts = mutableMapOf<String, Int>()

    // ─── 下载进度相关 ────────────────────────────────────────────────────
    val downloads: StateFlow<List<com.theveloper.pixelplay.data.service.http.MusicDownloadService.DownloadInfo>>
        get() = musicDownloadServiceProvider.get().downloads

    fun getDownloadInfo(songId: String): com.theveloper.pixelplay.data.service.http.MusicDownloadService.DownloadInfo? {
        return musicDownloadServiceProvider.get().getDownloadInfo(songId)
    }

    fun isOnlineSong(song: Song): Boolean {
        return musicDownloadServiceProvider.get().isOnlineSong(song)
    }

    /** 换源/解析状态（UI 可订阅显示“正在获取播放链接/已切换音源”）。 */
    val playbackSourceStatus = playbackSourceStatusHolder.status

    /**
     * 手动换源可选音源列表：内置官方源 + 已安装 JS 脚本注册的源。
     * 内置源即使没装 JS 也可用；仅 JS 提供的源在脚本未加载时显示为不可用。
     */
    fun availableOnlineSources(): List<OnlineSourceOption> {
        val pluginSources = runCatching { lxJsEngine.getSources() }.getOrDefault(emptyMap())
        val currentSource = playbackStateHolder.stablePlayerState.value.currentSong
            ?.contentUriString
            ?.let { decodeLxSongInfoFromPlaceholderUri(it)?.source }
            ?.takeIf { it.isNotBlank() }

        // ⚡ 播放取链只由落雪 JS 音源提供：这里只列已注册脚本的源
        val ids = pluginSources.keys
            .distinct()
            .filter { it.isNotBlank() }
        return ids.map { id ->
            OnlineSourceOption(
                id = id,
                displayName = sourceDisplayName(id),
                available = pluginSources.containsKey(id),
                isCurrent = id == currentSource,
            )
        }
    }

    private fun sourceDisplayName(id: String): String = when (id) {
        "wy" -> "网易云音乐"
        "tx" -> "QQ 音乐"
        "kg" -> "酷狗音乐"
        "kw" -> "酷我音乐"
        "mg" -> "咪咕音乐"
        "qsvip" -> "QQ 音乐 SVIP"
        else -> id
    }

    // ─── 漫游模式 VIP 歌曲检测 ──────────────────────────────────────────────
    // 已被检测为 VIP 试听并尝试过 lx 引擎替换的歌曲 ID 集合，避免重复处理
    private val roamingVipSongHandledIds = mutableSetOf<String>()
    // 正在进行 lx URL 获取的歌曲 ID（避免同一首歌被多次并发请求）
    private val roamingVipSongInProgressIds = mutableSetOf<String>()
    // VIP 歌曲后台预加载任务：songId -> Job
    private val vipPreloadJobs = mutableMapOf<String, Job>()
    // VIP 歌曲预加载结果缓存：songId -> fullUrl（已经获取到但还没替换的完整 URL）
    private val vipPendingFullUrls = mutableMapOf<String, String>()

    private val _playerUiState = MutableStateFlow(PlayerUiState())
    val playerUiState: StateFlow<PlayerUiState> = _playerUiState.asStateFlow()

    /** Name and source page of the current queue ("Playing from" header). */
    val queueOrigin: StateFlow<QueueOrigin> = queueStateHolder.queueOrigin

    // Dedicated queue flow so the player sheet's MiniPlayer branch does not
    // recompose whenever the queue changes. Consumers that actually need the
    // queue (FullPlayer carousel, queue sheet) collect this narrower flow
    // directly, keeping the unrelated subtree stable.
    val queueFlow: StateFlow<ImmutableList<Song>> = _playerUiState
        .map { it.currentPlaybackQueue }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = persistentListOf()
        )

    private val _showNoInternetDialog = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val showNoInternetDialog: SharedFlow<Unit> = _showNoInternetDialog.asSharedFlow()

    // ─── 漫游模式状态 ───────────────────────────────────────────────────
    private val _isRoamingMode = MutableStateFlow(false)
    val isRoamingMode: StateFlow<Boolean> = _isRoamingMode.asStateFlow()
    /** 本轮漫游使用的模式（后续续拉推荐沿用，避免熟悉/探索混用） */
    private var activeRoamingMode: RoamingMode = RoamingMode.default

    // ─── 酷狗私人FM ────────────────────────────────────────────────────
    // ⚡ 移植自 md3Music 的酷狗私人FM：档位（红心/探索/小众）+ 游标续拉 + 队列去重。
    private val _isKugouFmMode = MutableStateFlow(false)
    val isKugouFmMode: StateFlow<Boolean> = _isKugouFmMode.asStateFlow()
    private var kugouFmStation: com.theveloper.pixelplay.data.kugou.KugouFmApi.Station =
        com.theveloper.pixelplay.data.kugou.KugouFmApi.Station.FAMILIAR
    @Volatile private var kugouFmCursorHash: String? = null
    @Volatile private var kugouFmCursorSongId: String? = null

    // ⚡ 心动模式（网易云「智能播放列表」）：与漫游类似但种子是"当前正在播放的那首歌"，
    //    切歌后用新歌继续续拉，形成"永远接着听"的心动队列。
    private val _isHeartMode = MutableStateFlow(false)
    val isHeartMode: StateFlow<Boolean> = _isHeartMode.asStateFlow()
    /** 心动模式的推荐来源歌单（「我喜欢的音乐」），首次使用时解析并缓存。 */
    @Volatile
    private var heartModePlaylistId: Long? = null

    private val _isRoamingLoading = MutableStateFlow(false)
    val isRoamingLoading: StateFlow<Boolean> = _isRoamingLoading.asStateFlow()

    val stablePlayerState: StateFlow<StablePlayerState> = playbackStateHolder.stablePlayerState

    val playbackHighlightState: StateFlow<PlaybackHighlightState> = playbackStateHolder.stablePlayerState
        .map { state ->
            PlaybackHighlightState(
                currentSongId = state.currentSong?.id,
                isPlaying = state.isPlaying,
                showPauseButton = state.showPauseButton
            )
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlaybackHighlightState(
                currentSongId = playbackStateHolder.stablePlayerState.value.currentSong?.id,
                isPlaying = playbackStateHolder.stablePlayerState.value.isPlaying,
                showPauseButton = playbackStateHolder.stablePlayerState.value.showPauseButton
            )
        )

    internal val playerSheetBackCoordinator =
        com.theveloper.pixelplay.presentation.navigation.PlayerSheetBackCoordinator()

    val swipeToQueueAction: StateFlow<com.theveloper.pixelplay.data.preferences.SwipeToQueueAction> =
        playbackExtrasPreferences.swipeToQueueAction.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.DEFAULT
        )

    val hasCurrentSongState: StateFlow<Boolean> = playbackStateHolder.stablePlayerState
        .map { it.currentSong != null && it.currentSong != Song.emptySong() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = playbackStateHolder.stablePlayerState.value.let {
                it.currentSong != null && it.currentSong != Song.emptySong()
            }
        )

    val albumArtPaletteStyle: StateFlow<AlbumArtPaletteStyle> = themePreferencesRepository
        .albumArtPaletteStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AlbumArtPaletteStyle.default
        )
    // ⚡ 自定义播放器背景（应用到播放器界面与歌词界面）
    val customPlayerBackgroundEnabled: StateFlow<Boolean> = themePreferencesRepository
        .customPlayerBackgroundEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = false
        )
    val customPlayerBackgroundUri: StateFlow<String?> = themePreferencesRepository
        .customPlayerBackgroundUriFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )
    val customPlayerBackgroundMode: StateFlow<PlayerBackgroundMode> = themePreferencesRepository
        .customPlayerBackgroundModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = PlayerBackgroundMode.Cover
        )
    val customPlayerBackgroundBlurRadius: StateFlow<Int> = themePreferencesRepository
        .customPlayerBackgroundBlurRadiusFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = 0
        )
    // ⚡ 播放器控键透明度（百分比，应用到播放器界面与歌词界面）
    val customPlayerControlsOpacity: StateFlow<Int> = themePreferencesRepository
        .customPlayerControlsOpacityFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = 100
        )
    // ⚡ 歌词界面上下两侧渐变遮罩开关
    val lyricsGradientOverlayEnabled: StateFlow<Boolean> = themePreferencesRepository
        .lyricsGradientOverlayEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true
        )
    // ⚡ 歌词界面纯色遮罩透明度（0~1）
    val lyricsSolidOverlayAlpha: StateFlow<Float> = themePreferencesRepository
        .lyricsSolidOverlayAlphaFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = 0f
        )
    // ⚡ 迷你播放条样式（CLASSIC / RHYTHM）
    val miniPlayerStyle: StateFlow<String> = userPreferencesRepository
        .miniPlayerStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = com.theveloper.pixelplay.data.preferences.MiniPlayerStyle.CLASSIC.name
        )

    fun setMiniPlayerStyle(style: String) {
        viewModelScope.launch {
            userPreferencesRepository.setMiniPlayerStyle(style)
        }
    }

    /** ⚡ 网易云漫游模式（熟悉 / 探索）：首页「漫游」入口弹出选择，记住上次选择 */
    val roamingMode: StateFlow<RoamingMode> = userPreferencesRepository
        .roamingModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = RoamingMode.default
        )

    /** 滚动时隐藏底部 chrome（底栏移出屏幕 + mini player 下移），默认开启 */
    val scrollHideChrome: StateFlow<Boolean> = userPreferencesRepository
        .scrollHideChromeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true
        )

    fun setScrollHideChrome(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setScrollHideChrome(enabled)
        }
    }

    /** 平板/横屏左侧导航栏形态：悬浮（默认）或贴边停靠 */
    val navRailStyle: StateFlow<String> = userPreferencesRepository
        .navRailStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = NavRailStyle.FLOATING
        )

    fun setNavRailStyle(style: String) {
        viewModelScope.launch {
            userPreferencesRepository.setNavRailStyle(style)
        }
    }

    // ⚡ 主页面列表是否停在顶部：各页面自行上报，用于「滚回顶部时自动恢复底部 chrome」
    //   初值 false，未上报时不影响现有行为
    private val _isListAtTop = MutableStateFlow(false)
    val isListAtTop: StateFlow<Boolean> = _isListAtTop.asStateFlow()

    fun reportListAtTop(atTop: Boolean) {
        if (_isListAtTop.value != atTop) _isListAtTop.value = atTop
    }

    // ⚡ 迷你播放条圆角（独立于导航栏圆角，此前错误地绑到了导航栏圆角设置上）
    val miniPlayerCornerRadius: StateFlow<Int> = userPreferencesRepository
        .miniPlayerCornerRadiusFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UserPreferencesRepository.DEFAULT_MINI_PLAYER_CORNER_RADIUS
        )

    fun setMiniPlayerCornerRadius(radiusDp: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setMiniPlayerCornerRadius(radiusDp)
        }
    }

    // ⚡ 歌词绚丽背景开关
    val lyricsVibrantBackgroundEnabled: StateFlow<Boolean> = userPreferencesRepository
        .lyricsVibrantBackgroundEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true
        )
    // ⚡ 播放器绚丽背景开关（与歌词背景分离，默认启用）
    val playerVibrantBackgroundEnabled: StateFlow<Boolean> = userPreferencesRepository
        .playerVibrantBackgroundEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true
        )
    // ⚡ 背景样式（三选一：绚丽 / 取色 / 纯色），播放器与歌词页分开
    val playerBackgroundStyle: StateFlow<BackgroundStyle> = userPreferencesRepository
        .playerBackgroundStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = BackgroundStyle.VIBRANT
        )
    val lyricsBackgroundStyle: StateFlow<BackgroundStyle> = userPreferencesRepository
        .lyricsBackgroundStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = BackgroundStyle.VIBRANT
        )
    // ⚡ 按钮 / 文字强制黑白（跟随主题明暗：暗色白色、亮色黑色），默认关闭
    val playerMonoContentColors: StateFlow<Boolean> = userPreferencesRepository
        .playerMonoContentColorsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = false
        )
    val lyricsMonoContentColors: StateFlow<Boolean> = userPreferencesRepository
        .lyricsMonoContentColorsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = false
        )
    /**
     * High-frequency playback position should not force global UI recomposition.
     * Keep a dedicated position flow for real-time UI elements (seek bars, lyrics timing).
     */
    val currentPlaybackPosition: StateFlow<Long> = playbackStateHolder.currentPosition
    val playbackHistory = listeningStatsTracker.playbackHistory

    // Removed: _masterAllSongs was a duplicate of libraryStateHolder.allSongs
    // All reads now delegate to libraryStateHolder.allSongs

    // Lyrics load callback for LyricsStateHolder
    private val lyricsLoadCallback = object : LyricsLoadCallback {
        override fun onLoadingStarted(songId: String) {
            playbackStateHolder.updateStablePlayerState { state ->
                if (state.currentSong?.id != songId) state
                else state.copy(isLoadingLyrics = true, lyrics = null)
            }
        }

        override fun onLyricsLoaded(songId: String, lyrics: Lyrics?) {
            playbackStateHolder.updateStablePlayerState { state ->
                if (state.currentSong?.id != songId) state
                else state.copy(isLoadingLyrics = false, lyrics = lyrics)
            }
        }

        // ⚡ 关键修复：加载结束但未获取到歌词时，不清除已存在的歌词
        // 这防止了以下竞态：歌曲A成功获取歌词 → 同歌曲被重新加载（如 hydration）→
        // 第二次获取失败 → onLyricsLoaded(null) 覆盖了好的歌词
        override fun onLyricsLoadFinished(songId: String, lyrics: Lyrics?) {
            playbackStateHolder.updateStablePlayerState { state ->
                if (state.currentSong?.id != songId) state
                else if (lyrics != null) state.copy(isLoadingLyrics = false, lyrics = lyrics)
                else if (state.lyrics != null) state.copy(isLoadingLyrics = false)
                else state.copy(isLoadingLyrics = false, lyrics = null)
            }
        }
    }



    private val _playlistPickerStorageFilter = MutableStateFlow(com.theveloper.pixelplay.data.model.StorageFilter.OFFLINE)
    val playlistPickerStorageFilter: StateFlow<com.theveloper.pixelplay.data.model.StorageFilter> = _playlistPickerStorageFilter.asStateFlow()

    /**
     * Paginated songs for efficient display in LibraryScreen.
     * Uses Paging 3 for memory-efficient loading of large libraries.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val paginatedSongs: Flow<PagingData<Song>> = libraryStateHolder.songsPagingFlow
        .cachedIn(viewModelScope)

    @OptIn(ExperimentalCoroutinesApi::class)
    val playlistPickerFavoriteSongs: Flow<PagingData<Song>> = combine(
        libraryStateHolder.currentSongSortOption,
        _playlistPickerStorageFilter
    ) { sortOption, storageFilter ->
        sortOption to storageFilter
    }
        .flatMapLatest { (sortOption, storageFilter) ->
            musicRepository.getPaginatedFavoriteSongs(
                sortOption = sortOption,
                storageFilter = storageFilter
            )
        }
        .cachedIn(viewModelScope)

    @OptIn(ExperimentalCoroutinesApi::class)
    val playlistPickerSongs: Flow<PagingData<Song>> = combine(
        libraryStateHolder.currentSongSortOption,
        _playlistPickerStorageFilter
    ) { sortOption, storageFilter ->
        sortOption to storageFilter
    }
        .flatMapLatest { (sortOption, storageFilter) ->
            musicRepository.getPaginatedSongs(
                sortOption = sortOption,
                storageFilter = storageFilter
            )
        }
        .cachedIn(viewModelScope)

    private val offlinePlaybackObserverJob = viewModelScope.launch {
        connectivityStateHolder.offlinePlaybackBlocked.collect {
            Timber.w("Received offline blocked event. Showing dialog.")
            _showNoInternetDialog.emit(Unit)
        }
    }

    private var telegramPlaybackObserversStarted = false

    private fun ensureTelegramPlaybackObserversStarted() {
        if (telegramPlaybackObserversStarted) return
        telegramPlaybackObserversStarted = true

        val telegramCacheManager = telegramCacheManagerProvider.get()
        val telegramRepository = musicRepository.telegramRepository

        viewModelScope.launch {
            // 恢复漫游模式状态：如果当前播放的是漫游歌曲，标记为漫游模式
            launch {
                stablePlayerState
                    .map { it.currentSong?.id }
                    .distinctUntilChanged()
                    .collect { currentSongId ->
                        val isRoamingSong = currentSongId?.startsWith("roaming_") == true
                        if (isRoamingSong) {
                            _isRoamingMode.compareAndSet(expect = false, update = true)
                        }
                    }
            }

            launch {
                telegramCacheManager.embeddedArtUpdated.collect { updatedArtUri ->
                    refreshArtwork(updatedArtUri)
                }
            }

            launch {
                telegramRepository.downloadCompleted.collect {
                    val currentSong = playbackStateHolder.stablePlayerState.value.currentSong
                    if (currentSong != null && currentSong.contentUriString.startsWith("telegram:")) {
                        val uri = Uri.parse(currentSong.contentUriString)
                        val chatId = uri.host?.toLongOrNull()
                        val messageId = uri.pathSegments.firstOrNull()?.toLongOrNull()

                        if (chatId != null && messageId != null) {
                            refreshArtwork("telegram_art://$chatId/$messageId")
                        }
                    }
                }
            }
        }
    }

    private suspend fun refreshArtwork(updatedArtUri: String) {
        val currentState = playbackStateHolder.stablePlayerState.value
        val currentSong = currentState.currentSong
        // Check if it matches, ignoring query params for comparison
        val currentUriClean = currentSong?.albumArtUriString?.substringBefore('?')
        val updatedUriClean = updatedArtUri.substringBefore('?')
        
        if (currentUriClean == updatedUriClean) {
            Timber.d("PlayerViewModel: Embedded art updated for current song, forcing refresh")
            
            // 1. Invalidate Coil cache for the BASE uri (without params)
            // This ensures next time we load it without params, it's fresh too.
            val baseUri = currentUriClean
            
            // Remove from Memory Cache
            context.imageLoader.memoryCache?.keys?.forEach { key ->
                if (key.toString().contains(baseUri)) {
                    context.imageLoader.memoryCache?.remove(key)
                }
            }
            // Remove from Disk Cache
            context.imageLoader.diskCache?.remove(baseUri)

            // 2. Extract Colors (using base URI)
            themeStateHolder.extractAndGenerateColorScheme(updatedArtUri.toUri(), updatedArtUri, isPreload = false)
            
            // 3. FORCE UI REFRESH by updating the URI with a version timestamp
            // This forces SmartImage to see a "new" model and reload.
            // We keep the quality param if it exists, or add a version param.
            val newUri = if (updatedArtUri.contains("?")) {
                "$updatedArtUri&v=${System.currentTimeMillis()}"
            } else {
                "$updatedArtUri?v=${System.currentTimeMillis()}"
            }
            
            val updatedSong = currentSong.copy(albumArtUriString = newUri)
            
            // Update State
            playbackStateHolder.updateStablePlayerState { state ->
                state.copy(currentSong = updatedSong)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val currentSongArtists: StateFlow<List<Artist>> = stablePlayerState
        .map { it.currentSong?.id }
        .distinctUntilChanged()
        .flatMapLatest { songId ->
            val idLong = songId?.toLongOrNull()
            if (idLong == null) flowOf(emptyList())
            else musicRepository.getArtistsForSong(idLong)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _sheetState = MutableStateFlow(PlayerSheetState.COLLAPSED)
    val sheetState: StateFlow<PlayerSheetState> = _sheetState.asStateFlow()
    private val _isSheetVisible = MutableStateFlow(false)
    val isSheetVisible: StateFlow<Boolean> = _isSheetVisible.asStateFlow()
    private val _bottomBarHeight = MutableStateFlow(0)
    val bottomBarHeight: StateFlow<Int> = _bottomBarHeight.asStateFlow()
    private val _predictiveBackCollapseFraction = MutableStateFlow(0f)
    val predictiveBackCollapseFraction: StateFlow<Float> = _predictiveBackCollapseFraction.asStateFlow()
    private val _predictiveBackSwipeEdge = MutableStateFlow<Int?>(null)
    val predictiveBackSwipeEdge: StateFlow<Int?> = _predictiveBackSwipeEdge.asStateFlow()
    private val _isQueueSheetVisible = MutableStateFlow(false)
    val isQueueSheetVisible: StateFlow<Boolean> = _isQueueSheetVisible.asStateFlow()
    private val _isCastSheetVisible = MutableStateFlow(false)
    val isCastSheetVisible: StateFlow<Boolean> = _isCastSheetVisible.asStateFlow()

    val playerContentExpansionFraction = Animatable(0f)

    private val _isMiniPlayerDismissing = MutableStateFlow(false)
    val isMiniPlayerDismissing: StateFlow<Boolean> = _isMiniPlayerDismissing.asStateFlow()

    fun setMiniPlayerDismissing(dismissing: Boolean) {
        _isMiniPlayerDismissing.value = dismissing
    }

    /** Bit 全屏任务执行期间隐藏 Mini Player，让出底部无边框执行舞台。 */
    private val _isBitExecutionActive = MutableStateFlow(false)
    val isBitExecutionActive: StateFlow<Boolean> = _isBitExecutionActive.asStateFlow()

    fun setBitExecutionActive(active: Boolean) {
        _isBitExecutionActive.value = active
    }

    // AI Ecosystem: States delegated to AiStateHolder for centralized management
    val showAiPlaylistSheet: StateFlow<Boolean> = aiStateHolder.showAiPlaylistSheet
    val isGeneratingAiPlaylist: StateFlow<Boolean> = aiStateHolder.isGeneratingAiPlaylist
    val isEvaluatingPlaylist: StateFlow<Boolean> = aiStateHolder.isEvaluatingPlaylist
    val playlistEvaluation: StateFlow<com.theveloper.pixelplay.data.ai.PlaylistEvaluation?> = aiStateHolder.playlistEvaluation
    val isExplainingLyrics: StateFlow<Boolean> = aiStateHolder.isExplainingLyrics
    val lyricsExplanation: StateFlow<String?> = aiStateHolder.lyricsExplanation
    val isLyricsExplanationSessionEnabled: StateFlow<Boolean> = aiStateHolder.isLyricsExplanationSessionEnabled
    val isLyricsExplanationGloballyEnabled: StateFlow<Boolean> = aiPreferencesRepository.isLyricsExplanationEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val aiSuccess: StateFlow<Boolean> = aiStateHolder.aiSuccess
    val aiStatus: StateFlow<String?> = aiStateHolder.aiStatus
    val aiError: StateFlow<String?> = aiStateHolder.aiError
    val generatedPlaylistSongs: StateFlow<List<Song>> = aiStateHolder.generatedPlaylistSongs

    // AI Companion
    val isCompanionPlaying: StateFlow<Boolean> = aiCompanionManager.isPlaying
    val companionComment: StateFlow<String?> = aiCompanionManager.currentComment
    val isCompanionEnabled: StateFlow<Boolean> = aiPreferencesRepository.isCompanionEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // AI Metadata Generation States
    val isGeneratingAiMetadata: StateFlow<Boolean> = aiStateHolder.isGeneratingMetadata
    val aiMetadataSuccess: StateFlow<Boolean> = aiStateHolder.aiMetadataSuccess

    private val _selectedSongForInfo = MutableStateFlow<Song?>(null)
    val selectedSongForInfo: StateFlow<Song?> = _selectedSongForInfo.asStateFlow()

    // Theme & Colors - delegated to ThemeStateHolder
    // ⚡ 单一的、原子的主题状态容器：activeColorSchemePair, colorSchemePair, albumArtUri 始终一致
    val albumArtThemeState: StateFlow<AlbumArtThemeState> = themeStateHolder.albumArtThemeState
    val currentAlbumArtColorSchemePair: StateFlow<ColorSchemePair?> = themeStateHolder.currentAlbumArtColorSchemePair
    val activePlayerColorSchemePair: StateFlow<ColorSchemePair?> = themeStateHolder.activePlayerColorSchemePair
    val currentThemedAlbumArtUri: StateFlow<String?> = themeStateHolder.currentAlbumArtUri

    val playerThemePreference: StateFlow<String> = themePreferencesRepository.playerThemePreferenceFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ThemePreference.ALBUM_ART
        )

    val navBarCornerRadius: StateFlow<Int> = userPreferencesRepository.navBarCornerRadiusFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 32)

    val navBarStyle: StateFlow<String> = userPreferencesRepository.navBarStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = NavBarStyle.DEFAULT
        )

    val navBarCompactMode: StateFlow<Boolean> = userPreferencesRepository.navBarCompactModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val libraryNavigationMode: StateFlow<String> = userPreferencesRepository.libraryNavigationModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LibraryNavigationMode.TAB_ROW
        )

    val carouselStyle: StateFlow<String> = userPreferencesRepository.carouselStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = CarouselStyle.NO_PEEK
        )

    val playerProgressStyle: StateFlow<String> = userPreferencesRepository.playerProgressStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PlayerProgressStyle.default.storageKey
        )

    /**
     * WAVEFORM 进度条的真实波形（直接来自歌曲音频的桶峰值）。
     * 在线音源边播边累积、本地文件整轨提前分析；未分析到的段落由 UI 回退到合成波形。
     */
    val waveformPeaks: StateFlow<com.theveloper.pixelplay.data.service.visualizer.WaveformPeaks?> =
        audioVisualizer.waveform

    val playerProgressThumbStyle: StateFlow<String> = userPreferencesRepository.playerProgressThumbStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PlayerThumbStyle.default.storageKey
        )

    val playerProgressThumbRotate: StateFlow<Boolean> = userPreferencesRepository.playerProgressThumbRotateFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val hasActiveAiProviderApiKey: StateFlow<Boolean> = combine(
        aiPreferencesRepository.aiProvider,
        aiPreferencesRepository.geminiApiKey,
        aiPreferencesRepository.deepseekApiKey,
        aiPreferencesRepository.groqApiKey,
        aiPreferencesRepository.mistralApiKey,
        aiPreferencesRepository.nvidiaApiKey,
        aiPreferencesRepository.kimiApiKey,
        aiPreferencesRepository.glmApiKey,
        aiPreferencesRepository.openaiApiKey,
        aiPreferencesRepository.ollamaApiKey,
        aiPreferencesRepository.customApiKey,
        aiPreferencesRepository.openrouterApiKey
    ) { values ->
        val provider = values[0]
        val gemini = values[1]
        val deepseek = values[2]
        val groq = values[3]
        val mistral = values[4]
        val nvidia = values[5]
        val kimi = values[6]
        val glm = values[7]
        val openai = values[8]
        val ollama = values[9]
        val custom = values[10]
        val openrouter = values[11]
        when (provider) {
            "GEMINI" -> gemini.isNotBlank()
            "DEEPSEEK" -> deepseek.isNotBlank()
            "GROQ" -> groq.isNotBlank()
            "MISTRAL" -> mistral.isNotBlank()
            "NVIDIA" -> nvidia.isNotBlank()
            "KIMI" -> kimi.isNotBlank()
            "GLM" -> glm.isNotBlank()
            "OPENAI" -> openai.isNotBlank()
            "OPENROUTER" -> openrouter.isNotBlank()
            "OLLAMA" -> ollama.isNotBlank()
            "CUSTOM" -> custom.isNotBlank()
            else -> false
        }
    }.distinctUntilChanged()
        .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    val hasGeminiApiKey: StateFlow<Boolean> = aiPreferencesRepository.geminiApiKey
        .map { it.isNotBlank() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val fullPlayerLoadingTweaks: StateFlow<FullPlayerLoadingTweaks> = userPreferencesRepository.fullPlayerLoadingTweaksFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = FullPlayerLoadingTweaks()
        )

    val showPlayerFileInfo: StateFlow<Boolean> = userPreferencesRepository.showPlayerFileInfoFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    /** 播放器底部控制栏是否显示倍速按钮。 */
    val showPlaybackSpeedButton: StateFlow<Boolean> = userPreferencesRepository.showPlaybackSpeedButtonFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    /** 倍速变调：开启后音高随倍速自动变调（pitch == speed）。 */
    val pitchFollowSpeed: StateFlow<Boolean> = userPreferencesRepository.pitchFollowSpeedFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    /** ⚡ 手动切歌短淡入淡出：开关（默认开），避免切歌硬切突兀。 */
    val manualSkipFadeEnabled: StateFlow<Boolean> = userPreferencesRepository.manualSkipFadeEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    /** 切换倍速变调开关，并立即按当前倍速重新应用音高。 */
    fun setPitchFollowSpeed(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPitchFollowSpeed(enabled)
            // 直接用入参计算音高，避免依赖 StateFlow 异步更新造成的延迟
            // ⚡ 关闭联动时保留用户独立设置的音调（不再强制回 1f）
            val pitch = if (enabled) _playbackSpeed.value else _playbackPitch.value
            try {
                dualPlayerEngine.setPlaybackSpeed(_playbackSpeed.value, pitch)
            } catch (_: Exception) {}
        }
    }

    /**
     * ⚡ 独立变调：直接设置 PlaybackParameters.pitch（不变速）。
     * 联动开关开启时由 [setPlaybackSpeed] 接管音高，这里的设置会被联动覆盖。
     */
    fun setPlaybackPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 2f)
        _playbackPitch.value = clamped
        try {
            dualPlayerEngine.setPlaybackSpeed(_playbackSpeed.value, clamped)
        } catch (_: Exception) {}
        // 同步到 MediaSession（通知/蓝牙倍速显示）
        mediaController?.let { controller ->
            val args = Bundle().apply {
                putFloat(MusicNotificationProvider.EXTRA_PLAYBACK_SPEED, _playbackSpeed.value)
                putFloat(MusicNotificationProvider.EXTRA_PLAYBACK_PITCH, clamped)
            }
            controller.sendCustomCommand(
                SessionCommand(MusicNotificationProvider.CUSTOM_COMMAND_SET_PLAYBACK_SPEED, Bundle.EMPTY),
                args
            )
        }
    }

    /**
     * Whether tapping the background of the player sheet toggles its state.
     * When disabled, users must use gestures or buttons to expand/collapse.
     */
    val tapBackgroundClosesPlayer: StateFlow<Boolean> = userPreferencesRepository.tapBackgroundClosesPlayerFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val hapticsEnabled: StateFlow<Boolean> = userPreferencesRepository.hapticsEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    // Lyrics font size preference
    val lyricsFontSize: StateFlow<String> = userPreferencesRepository.lyricsFontSizeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "DEFAULT"
        )

    fun setLyricsFontSize(size: String) {
        viewModelScope.launch {
            userPreferencesRepository.setLyricsFontSize(size)
        }
    }

    // Lyrics font family preference
    val lyricsFontFamily: StateFlow<String> = userPreferencesRepository.lyricsFontFamilyFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "DEFAULT"
        )

    fun setLyricsFontFamily(family: String) {
        viewModelScope.launch {
            userPreferencesRepository.setLyricsFontFamily(family)
        }
    }

    // Tablet player layout preference
    val tabletPlayerLayout: StateFlow<TabletPlayerLayout> = userPreferencesRepository.tabletPlayerLayoutFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = TabletPlayerLayout.VERTICAL
        )

    /**
     * 沉浸式封面在暂停时是否缩回封面。
     * 默认 true（播放展开 / 暂停收回）；关闭后暂停保持沉浸背景。
     */
    val immersivePauseShrinkToCover: StateFlow<Boolean> =
        themePreferencesRepository.immersivePauseShrinkToCoverFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = true
            )

    /**
     * 车机模式：开启时播放器**强制**走平行布局（左播放器 / 右歌词），
     * 不再看屏幕方向与「平板播放器布局」偏好。
     */
    val carModeEnabled: StateFlow<Boolean> = userPreferencesRepository.carModeEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    fun setTabletPlayerLayout(layout: TabletPlayerLayout) {
        viewModelScope.launch {
            userPreferencesRepository.setTabletPlayerLayout(layout)
        }
    }

    // 全屏播放器样式（经典 / Expressive）
    val playerStyle: StateFlow<PlayerStyle> = userPreferencesRepository.playerStyleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PlayerStyle.CLASSIC
        )

    // ⚡ Apple Music 动态封面（Canvas）开关
    val appleCanvasEnabled: StateFlow<Boolean> = userPreferencesRepository.appleCanvasEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    // ⚡ 控制按钮玻璃模糊背景开关
    val playerGlassControls: StateFlow<Boolean> = userPreferencesRepository.playerGlassControlsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    fun setPlayerStyle(style: PlayerStyle) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerStyle(style)
        }
    }

    val playerAccentBackground: StateFlow<Boolean> = userPreferencesRepository.playerAccentBackgroundFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val playerMergeControls: StateFlow<Boolean> = userPreferencesRepository.playerMergeControlsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    // ⚡ Expressive 图形库：播放器封面 / 控制按钮 / 迷你播放器封面
    val expressivePlayerArtShape: StateFlow<String> =
        userPreferencesRepository.expressivePlayerArtShapeFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = com.theveloper.pixelplay.presentation.components.ExpressiveShapes.DEFAULT_PLAYER_ART
            )

    val expressivePlayerControlsShape: StateFlow<String> =
        userPreferencesRepository.expressivePlayerControlsShapeFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = com.theveloper.pixelplay.presentation.components.ExpressiveShapes.DEFAULT_PLAYER_CONTROLS
            )

    val expressiveMiniPlayerShape: StateFlow<String> =
        userPreferencesRepository.expressiveMiniPlayerShapeFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = com.theveloper.pixelplay.presentation.components.ExpressiveShapes.DEFAULT_MINI_PLAYER
            )

    // Lyrics sync offset - now managed by LyricsStateHolder
    val currentSongLyricsSyncOffset: StateFlow<Int> = lyricsStateHolder.currentSongSyncOffset

    // Lyrics source preference (API_FIRST, EMBEDDED_FIRST, LOCAL_FIRST)
    val lyricsSourcePreference: StateFlow<LyricsSourcePreference> = userPreferencesRepository.lyricsSourcePreferenceFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LyricsSourcePreference.EMBEDDED_FIRST
        )

    val immersiveLyricsEnabled: StateFlow<Boolean> = userPreferencesRepository.immersiveLyricsEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val showLyricsTrackInfo: StateFlow<Boolean> = userPreferencesRepository.showLyricsTrackInfoFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val immersiveLyricsTimeout: StateFlow<Long> = userPreferencesRepository.immersiveLyricsTimeoutFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 4000L
        )

    private val _isImmersiveTemporarilyDisabled = MutableStateFlow(false)
    val isImmersiveTemporarilyDisabled: StateFlow<Boolean> = _isImmersiveTemporarilyDisabled.asStateFlow()

    fun setImmersiveTemporarilyDisabled(disabled: Boolean) {
        _isImmersiveTemporarilyDisabled.value = disabled
    }

    // ─── 蓝牙歌词（Bluetooth Lyrics） ──────────────────────────────────────
    val bluetoothLyricsEnabled: StateFlow<Boolean> =
        userPreferencesRepository.bluetoothLyricsEnabledFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = false
            )

    val hasBluetoothOutput: StateFlow<Boolean> = bluetoothLyricsManager.hasBluetoothOutput

    val currentBluetoothLyricLine: StateFlow<String?> = bluetoothLyricsManager.currentLine

    fun setBluetoothLyricsEnabled(enabled: Boolean) {
        bluetoothLyricsManager.setFeatureEnabled(enabled)
        viewModelScope.launch {
            userPreferencesRepository.setBluetoothLyricsEnabled(enabled)
        }
    }

    fun toggleBluetoothLyrics() {
        setBluetoothLyricsEnabled(!bluetoothLyricsEnabled.value)
    }

    // ─── 对外广播歌词（External Lyrics Broadcast） ──────────────────────────
    val externalLyricsBroadcastEnabled: StateFlow<Boolean> =
        userPreferencesRepository.externalLyricsBroadcastEnabledFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = false
            )

    fun setExternalLyricsBroadcastEnabled(enabled: Boolean) {
        bluetoothLyricsManager.setExternalBroadcastEnabled(enabled)
        viewModelScope.launch {
            userPreferencesRepository.setExternalLyricsBroadcastEnabled(enabled)
        }
    }

    val albumArtQuality: StateFlow<AlbumArtQuality> = userPreferencesRepository.albumArtQualityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AlbumArtQuality.MEDIUM)

    fun setLyricsSyncOffset(songId: String, offsetMs: Int) {
        lyricsStateHolder.setSyncOffset(songId, offsetMs)
    }

    val useSmoothCorners: StateFlow<Boolean> = userPreferencesRepository.useSmoothCornersFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val disableBlurAllOver: StateFlow<Boolean> = userPreferencesRepository.disableBlurAllOverFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    /** 新版顶栏（渐进模糊遮罩 + 收起标题胶囊）开关 */
    val useNewTopBar: StateFlow<Boolean> = userPreferencesRepository.useNewTopBarFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val navBarBlurEnabled: StateFlow<Boolean> = userPreferencesRepository.navBarBlurEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    /** 播放器控制按钮无色块样式（纯图标） */
    val transportControlsFlatStyle: StateFlow<Boolean> =
        userPreferencesRepository.transportControlsFlatStyleFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = false
            )

    /** ⚡ 经典模式大播放/暂停胶囊圆角（按钮半高的百分比，100 = 完整胶囊旧行为）。 */
    val classicPlayButtonCornerPercent: StateFlow<Int> =
        userPreferencesRepository.classicPlayButtonCornerPercentFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = 100
            )
    fun setClassicPlayButtonCornerPercent(percent: Int) {
        viewModelScope.launch { userPreferencesRepository.setClassicPlayButtonCornerPercent(percent) }
    }

    /** ⚡ 无色块样式：中间播放/暂停胶囊恢复强调色背景（默认关 = 透明无色块）。 */
    val flatPlayButtonBackground: StateFlow<Boolean> =
        userPreferencesRepository.flatPlayButtonBackgroundFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = false
            )
    fun setFlatPlayButtonBackground(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setFlatPlayButtonBackground(enabled) }
    }

    /** ⚡ 无色块样式：下方喜欢/随机一排改为纯图标（默认关 = 保持原状）。 */
    val flatFunctionRowIconOnly: StateFlow<Boolean> =
        userPreferencesRepository.flatFunctionRowIconOnlyFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = false
            )
    fun setFlatFunctionRowIconOnly(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setFlatFunctionRowIconOnly(enabled) }
    }

    /** ⚡ 请求打开播放列表（队列）界面：在线歌单点击后入队播放时触发 */
    private val _openQueueRequest = MutableStateFlow(0L)
    val openQueueRequest: StateFlow<Long> = _openQueueRequest.asStateFlow()
    fun requestOpenQueueSheet() {
        _openQueueRequest.value += 1L
    }

    /** Bit 请求打开歌词全屏页。 */
    private val _openLyricsSheetRequest = MutableStateFlow(0L)
    val openLyricsSheetRequest: StateFlow<Long> = _openLyricsSheetRequest.asStateFlow()
    fun requestOpenLyricsSheet() {
        _openLyricsSheetRequest.value += 1L
    }
    fun consumeOpenLyricsSheetRequest() {
        _openLyricsSheetRequest.value = 0L
    }

    /** Bit 请求在队列面板中展开睡眠定时选项。 */
    private val _openSleepTimerPanelRequest = MutableStateFlow(0L)
    val openSleepTimerPanelRequest: StateFlow<Long> = _openSleepTimerPanelRequest.asStateFlow()
    fun requestOpenSleepTimerPanel() {
        _openSleepTimerPanelRequest.value += 1L
    }
    fun consumeOpenSleepTimerPanelRequest() {
        _openSleepTimerPanelRequest.value = 0L
    }

    /** Bit 请求打开投送面板。 */
    private val _openCastSheetRequest = MutableStateFlow(0L)
    val openCastSheetRequest: StateFlow<Long> = _openCastSheetRequest.asStateFlow()
    fun requestOpenCastSheet() {
        _openCastSheetRequest.value += 1L
    }
    fun consumeOpenCastSheetRequest() {
        _openCastSheetRequest.value = 0L
    }

    /** 请求切换到音乐库的指定页签（如 LIKED）。 */
    data class LibraryTabRequest(val id: Long = 0L, val tabKey: String = "")

    private val _openLibraryTabRequest = MutableStateFlow(LibraryTabRequest())
    val openLibraryTabRequest: StateFlow<LibraryTabRequest> = _openLibraryTabRequest.asStateFlow()
    fun requestOpenLibraryTab(tabKey: String) {
        _openLibraryTabRequest.value =
            LibraryTabRequest(_openLibraryTabRequest.value.id + 1L, tabKey)
    }



    private val _isInitialThemePreloadComplete = MutableStateFlow(false)

    val isEndOfTrackTimerActive: StateFlow<Boolean> = sleepTimerStateHolder.isEndOfTrackTimerActive
    val activeTimerValueDisplay: StateFlow<String?> = sleepTimerStateHolder.activeTimerValueDisplay
    val activeTimerDurationMinutes: StateFlow<Int?> = sleepTimerStateHolder.activeTimerDurationMinutes
    val playCount: StateFlow<Float> = sleepTimerStateHolder.playCount

    // Lyrics search UI state - managed by LyricsStateHolder
    val lyricsSearchUiState: StateFlow<LyricsSearchUiState> = lyricsStateHolder.searchUiState

    private var bufferingDebounceJob: Job? = null



    // Toast Events
    private val _toastEvents = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val toastEvents = _toastEvents.asSharedFlow()

    // MediaStore write-permission request (needed for metadata editing without MANAGE_EXTERNAL_STORAGE).
    // Owned by MetadataEditStateHolder (the only producer/consumer); re-exposed here for the UI.
    val writePermissionRequest: SharedFlow<android.content.IntentSender> = metadataEditStateHolder.writePermissionRequest

    // MediaStore delete-permission request (for deletion without MANAGE_EXTERNAL_STORAGE).
    // Owned by SongRemovalStateHolder (the only producer/consumer); re-exposed here for the UI.
    val deletePermissionRequest: SharedFlow<android.content.IntentSender> = songRemovalStateHolder.deletePermissionRequest

    private val _albumNavigationRequests = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val albumNavigationRequests = _albumNavigationRequests.asSharedFlow()
    private val _artistNavigationRequests = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val artistNavigationRequests = _artistNavigationRequests.asSharedFlow()

    private val _neteaseArtistNavigationRequests = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val neteaseArtistNavigationRequests = _neteaseArtistNavigationRequests.asSharedFlow()

    // ⚡ 播放器内"去登录"：播放器自己拿不到 NavController，统一由
    //    PlayerArtistNavigationEffect 收掉请求、收起面板并跳转账户设置。
    private val _accountSettingsRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val accountSettingsRequests = _accountSettingsRequests.asSharedFlow()
    private val _searchNavDoubleTapEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val searchNavDoubleTapEvents = _searchNavDoubleTapEvents.asSharedFlow()
    
    // Locate-current-song events carry the tab whose list should scroll to the index.
    private val _scrollToIndexEvent = MutableSharedFlow<LocateScrollRequest>(extraBufferCapacity = 1)
    val scrollToIndexEvent = _scrollToIndexEvent.asSharedFlow()
    
    private var albumNavigationJob: Job? = null
    private var artistNavigationJob: Job? = null
    private var fullQueuePlaybackJob: Job? = null
    private var fullQueuePlaybackToken: Long = 0L
    private var fullQueueFillJob: Job? = null
    private var directPlaybackJob: Job? = null
    private var directPlaybackToken: Long = 0L
    private var pendingQueueSegmentsJob: Job? = null
    /**
     * ⚡ 首屏队列仍在后台回填（[pendingQueueSegmentsJob] 运行中）时，暂存"待追加"的媒体项。
     * 回填采用「先只放起始曲 → 就绪后再批量 addMediaItems 补齐其余曲目」的两阶段写法，
     * 若在其补齐前直接往播放器追加，会让 [attachPreparedQueueSegmentsIfCurrent] 的
     * `mediaItemCount == 1` 前置校验失败，导致首屏曲目整批丢失。故此处先缓冲，回填完成后再统一追加。
     */
    private val pendingQueueAppendBuffer = mutableListOf<MediaItem>()

    fun requestLocateCurrentSong(tab: LibraryTabId = LibraryTabId.SONGS) {
        val currentSong = stablePlayerState.value.currentSong ?: return

        viewModelScope.launch {
            try {
                val state = playerUiState.value
                val baseFilter = state.currentStorageFilter
                val hideLocal = playerUiState.value.hideLocalMedia
                val storageFilter = if (hideLocal) {
                    com.theveloper.pixelplay.data.model.StorageFilter.ONLINE
                } else {
                    baseFilter
                }

                val sortedIds = if (tab == LibraryTabId.LIKED) {
                    musicRepository.getFavoriteSongIdsSorted(state.currentFavoriteSortOption, storageFilter)
                } else {
                    musicRepository.getSongIdsSorted(state.currentSongSortOption, storageFilter)
                }

                val unifiedId = currentSong.id.toLongOrNull()
                    ?: currentSong.contentUriString
                        .takeIf { it.isNotBlank() }
                        ?.let { musicRepository.getSongIdByContentUri(it) }

                val index = unifiedId?.let { sortedIds.indexOf(it) } ?: -1
                if (index != -1) {
                    _scrollToIndexEvent.emit(LocateScrollRequest(tab = tab, index = index))
                } else {
                    sendToast(context.getString(R.string.player_song_not_found_in_list))
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to locate current song")
                sendToast(context.getString(R.string.player_could_not_locate_song))
            }
        }
    }

    /** 与 LibraryStateHolder.effectiveStorageFilter 同口径：隐藏本地时强制 ONLINE。 */
    private fun currentEffectiveStorageFilter(): com.theveloper.pixelplay.data.model.StorageFilter =
        libraryStateHolder.resolveEffectiveFilter(
            playerUiState.value.currentStorageFilter,
            playerUiState.value.hideLocalMedia
        )

    fun showAndPlaySongFromLibrary(
        song: Song,
        queueName: String = "Library",
        isVoluntaryPlay: Boolean = true
    ) {
        launchLatestFullQueuePlayback(
            song = song,
            queueName = queueName,
            isVoluntaryPlay = isVoluntaryPlay,
            failureMessage = "Failed to build full library queue for songId=%s"
        ) {
            val sortOption = playerUiState.value.currentSongSortOption
            musicRepository.getSongIdsSorted(sortOption, currentEffectiveStorageFilter())
        }
    }

    fun showAndPlaySongFromFavorites(
        song: Song,
        queueName: String = "Liked Songs",
        isVoluntaryPlay: Boolean = true
    ) {
        launchLatestFullQueuePlayback(
            song = song,
            queueName = queueName,
            isVoluntaryPlay = isVoluntaryPlay,
            failureMessage = "Failed to build favorites queue for songId=%s"
        ) {
            val sortOption = playerUiState.value.currentFavoriteSortOption
            musicRepository.getFavoriteSongIdsSorted(sortOption, currentEffectiveStorageFilter())
        }
    }

    suspend fun getSongsForCurrentLibrarySelection(): List<Song> {
        val sortOption = playerUiState.value.currentSongSortOption
        val sortedIds = musicRepository.getSongIdsSorted(sortOption, currentEffectiveStorageFilter())
        return resolvePlaybackQueueFromSortedIds(sortedIds)
    }

    suspend fun getSongsForCurrentFavoriteSelection(): List<Song> {
        val sortOption = playerUiState.value.currentFavoriteSortOption
        val sortedIds = musicRepository.getFavoriteSongIdsSorted(sortOption, currentEffectiveStorageFilter())
        return resolvePlaybackQueueFromSortedIds(sortedIds)
    }

    private fun launchLatestFullQueuePlayback(
        song: Song,
        queueName: String,
        isVoluntaryPlay: Boolean,
        failureMessage: String,
        sortedIdsProvider: suspend () -> List<Long>
    ) {
        // ⚡ 一起听门禁：媒体库/收藏等"整库队列"播放入口同样只允许网易云歌曲
        if (blockedByListenTogether(song)) return
        cancelPendingFullQueuePlayback()
        cancelPendingDirectPlayback()

        // Cast 投屏需要一次性把完整队列交给远端，保留「先建队列再播放」的单阶段逻辑。
        if ((if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null)?.remoteMediaClient != null) {
            val requestToken = fullQueuePlaybackToken
            fullQueuePlaybackJob = viewModelScope.launch {
                try {
                    val sortedIds = sortedIdsProvider()
                    throwIfFullQueuePlaybackRequestIsStale(requestToken)

                    val fullQueue = resolvePlaybackQueueFromSortedIds(sortedIds)
                    throwIfFullQueuePlaybackRequestIsStale(requestToken)

                    showAndPlaySong(
                        song = song,
                        contextSongs = fullQueue.ifEmpty { listOf(song) },
                        queueName = queueName,
                        isVoluntaryPlay = isVoluntaryPlay,
                        cancelPendingQueueBuild = false
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (requestToken != fullQueuePlaybackToken) {
                        return@launch
                    }

                    Timber.e(error, failureMessage, song.id)
                    val fallbackQueue = libraryStateHolder.allSongs.value.takeIf { songs ->
                        songs.isNotEmpty() && songs.any { it.id == song.id }
                    } ?: listOf(song)
                    showAndPlaySong(
                        song = song,
                        contextSongs = fallbackQueue,
                        queueName = queueName,
                        isVoluntaryPlay = isVoluntaryPlay,
                        cancelPendingQueueBuild = false
                    )
                }
            }
            return
        }

        // ⚡ 本地播放两阶段（大媒体库优化）：
        //    阶段 1 —— 只带点击的那首歌立即起播，不做任何全库查询/解析，点击即出声；
        //    阶段 2 —— 在独立协程里解析全库队列并分段回填播放器（见 fillPlaybackQueueInBackground）。
        showAndPlaySong(
            song = song,
            contextSongs = listOf(song),
            queueName = queueName,
            isVoluntaryPlay = isVoluntaryPlay,
            cancelPendingQueueBuild = false
        )

        // ⚡ token 必须在 showAndPlaySong 之后取：playSongs 内部会调用
        //    cancelPendingFullQueuePlayback() 自增 token。回填也必须挂在独立协程
        //    （fullQueueFillJob）上，否则会被该调用连带取消 —— 历史 bug：点击单曲后队列只剩一首。
        val fillToken = fullQueuePlaybackToken
        fullQueueFillJob?.cancel()
        fullQueueFillJob = viewModelScope.launch {
            try {
                val sortedIds = sortedIdsProvider()
                if (fillToken != fullQueuePlaybackToken) return@launch

                val resolvedQueue = resolvePlaybackQueueFromSortedIds(sortedIds)
                if (fillToken != fullQueuePlaybackToken) return@launch

                val fullQueue = hydrateSongsIfNeeded(resolvedQueue)
                if (fillToken != fullQueuePlaybackToken) return@launch

                fillPlaybackQueueInBackground(
                    fullQueue = fullQueue,
                    startSongId = song.id,
                    queueName = queueName
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (fillToken != fullQueuePlaybackToken) return@launch

                Timber.e(error, failureMessage, song.id)
                val fallbackQueue = libraryStateHolder.allSongs.value.takeIf { songs ->
                    songs.isNotEmpty() && songs.any { it.id == song.id }
                } ?: return@launch

                // 首曲若尚未真正起播（阶段 1 失败），用兜底队列重试播放；已起播则只回填队列。
                if (playbackStateHolder.stablePlayerState.value.currentSong?.id == song.id) {
                    fillPlaybackQueueInBackground(
                        fullQueue = fallbackQueue,
                        startSongId = song.id,
                        queueName = queueName
                    )
                } else {
                    showAndPlaySong(
                        song = song,
                        contextSongs = fallbackQueue,
                        queueName = queueName,
                        isVoluntaryPlay = isVoluntaryPlay,
                        cancelPendingQueueBuild = false
                    )
                }
            }
        }
    }

    private fun cancelPendingFullQueuePlayback() {
        fullQueuePlaybackToken += 1L
        fullQueuePlaybackJob?.cancel()
        fullQueuePlaybackJob = null
        fullQueueFillJob?.cancel()
        fullQueueFillJob = null
    }

    /**
     * 阶段 2：后台把全库队列分段回填到播放器。
     * 等首曲真正成为播放器当前媒体项（且时间线尚未回填）后再构建 MediaItem 并分批
     * addMediaItems，把队列构建的重活挪出首曲初始化窗口，消除大媒体库放歌前的卡顿。
     * 仅在播放器仍停留在 [startSongId] 时生效；用户已切走则静默放弃。
     */
    private fun fillPlaybackQueueInBackground(
        fullQueue: List<Song>,
        startSongId: String,
        queueName: String
    ) {
        if (fullQueue.size <= 1) return

        fullQueueFillJob?.cancel()
        fullQueueFillJob = viewModelScope.launch {
            val player = dualPlayerEngine.masterPlayer
            if (!awaitStartSongBecameCurrent(player, startSongId, timeoutMs = 5_000L)) return@launch

            // 与 playSongs 的持久化随机播放语义保持一致：开启时以点击歌曲为锚点打乱队列。
            val queueToAttach = buildQueueToAttachForLargeLibrary(fullQueue, startSongId)

            val (segments, persistentQueue) = withContext(Dispatchers.Default) {
                preparePlaybackQueueSegments(
                    songsToPlay = queueToAttach,
                    startSongId = startSongId,
                    playlistId = null
                ) to queueToAttach.toPlaybackQueue()
            }

            // ⚡ 批量写入播放器期间抑制「按时间线全量重建队列」：
            //    每批 addMediaItems 都会触发 PLAYLIST_CHANGED，而重建是 O(n) 的
            //    （算签名 + 逐项解析 + persistent list 转换），n 首分多批累计接近 O(n²)。
            //    下面的代码会把最终队列一次性写入 UI 状态，所以不会残留中间态。
            playbackStateHolder.isQueueFillInProgress = true
            try {
                withContext(Dispatchers.Main.immediate) {
                    val attached = attachPreparedQueueSegmentsIfCurrent(
                        player = player,
                        startSongId = startSongId,
                        preparedSegments = segments
                    )
                    // ⚡ 队列未真正写入播放器时（守卫条件不满足而静默跳过）不同步 UI 队列：
                    //    否则 UI 显示完整队列而播放器时间线只有 1 首，seekToNext/seekToPrevious
                    //    会因「无下一/上一窗口」被 Media3 静默忽略 → 上下曲按钮失灵（偶发）。
                    if (attached && playbackStateHolder.stablePlayerState.value.currentSong?.id == startSongId) {
                        queueStateHolder.saveOriginalQueueState(fullQueue, queueName)
                        _playerUiState.update {
                            it.copy(
                                currentPlaybackQueue = persistentQueue,
                                currentQueueSourceName = queueName
                            )
                        }
                    }
                }
            } finally {
                // 无论成功、失败还是被取消都要复位，避免永久抑制队列同步
                playbackStateHolder.isQueueFillInProgress = false
            }
        }
    }

    /** 与 playSongs 的持久化随机逻辑一致：开启时以 [startSongId] 为锚点打乱整库队列。 */
    private suspend fun buildQueueToAttachForLargeLibrary(
        fullQueue: List<Song>,
        startSongId: String
    ): List<Song> {
        val isPersistent = userPreferencesRepository.persistentShuffleEnabledFlow.first()
        if (!isPersistent) return fullQueue

        val isShuffleOn = playbackStateHolder.stablePlayerState.value.isShuffleEnabled
        if (!isShuffleOn) return fullQueue

        val anchorIndex = fullQueue.indexOfFirst { it.id == startSongId }.coerceAtLeast(0)
        return QueueUtils.buildAnchoredShuffleQueueSuspending(fullQueue, anchorIndex)
    }

    private fun throwIfFullQueuePlaybackRequestIsStale(requestToken: Long) {
        if (requestToken != fullQueuePlaybackToken) {
            throw CancellationException("Stale full-queue playback request")
        }
    }

    private fun beginDirectPlaybackRequest(): Long {
        directPlaybackToken += 1L
        directPlaybackJob?.cancel()
        directPlaybackJob = null
        pendingQueueSegmentsJob?.cancel()
        pendingQueueSegmentsJob = null
        return directPlaybackToken
    }

    private fun cancelPendingDirectPlayback() {
        cancelPendingDirectPlaybackBuild()
        pendingQueueSegmentsJob?.cancel()
        pendingQueueSegmentsJob = null
    }

    private fun cancelPendingDirectPlaybackBuild() {
        directPlaybackToken += 1L
        directPlaybackJob?.cancel()
        directPlaybackJob = null
    }

    private fun throwIfDirectPlaybackRequestIsStale(requestToken: Long) {
        if (requestToken != directPlaybackToken) {
            throw CancellationException("Stale direct playback request")
        }
    }

    private suspend fun resolvePlaybackQueueFromSortedIds(sortedIds: List<Long>): List<Song> {
        if (sortedIds.isEmpty()) return emptyList()

        val orderedIds = sortedIds.map(Long::toString)
        val cachedSongsById = libraryStateHolder.allSongsById.value
        val missingIds = ArrayList<String>()
        val cachedQueue = ArrayList<Song>(orderedIds.size)

        withContext(Dispatchers.Default) {
            orderedIds.forEach { songId ->
                val cachedSong = cachedSongsById[songId]
                if (cachedSong != null) {
                    cachedQueue.add(cachedSong)
                } else {
                    missingIds.add(songId)
                }
            }
        }

        if (missingIds.isEmpty()) {
            return cachedQueue
        }

        val missingSongsById = getSongsByIdsChunked(missingIds).associateBy { it.id }
        return withContext(Dispatchers.Default) {
            val finalQueue = ArrayList<Song>(orderedIds.size)
            orderedIds.forEach { songId ->
                val resolvedSong = cachedSongsById[songId] ?: missingSongsById[songId]
                if (resolvedSong != null) {
                    finalQueue.add(resolvedSong)
                }
            }
            finalQueue
        }
    }

    private suspend fun getSongsByIdsChunked(songIds: List<String>): List<Song> {
        if (songIds.isEmpty()) return emptyList()
        if (songIds.size <= SONG_ID_QUERY_CHUNK_SIZE) {
            return musicRepository.getSongsByIds(songIds).first()
        }

        return withContext(Dispatchers.IO) {
            buildList(songIds.size) {
                songIds.chunked(SONG_ID_QUERY_CHUNK_SIZE).forEach { chunk ->
                    addAll(musicRepository.getSongsByIds(chunk).first())
                }
            }
        }
    }

    val castRoutes: StateFlow<List<MediaRouter.RouteInfo>> = castStateHolder.castRoutes
    val selectedRoute: StateFlow<MediaRouter.RouteInfo?> = castStateHolder.selectedRoute
    /** Pre-mapped so UI composables don't create a new Flow on every recomposition. */
    val selectedRouteName: StateFlow<String?> = castStateHolder.selectedRoute
        .map { it?.name }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val routeVolume: StateFlow<Int> = castStateHolder.routeVolume
    val isRefreshingRoutes: StateFlow<Boolean> = castStateHolder.isRefreshingRoutes

    // Connectivity state delegated to ConnectivityStateHolder
    val isWifiEnabled: StateFlow<Boolean> = connectivityStateHolder.isWifiEnabled
    val isWifiRadioOn: StateFlow<Boolean> = connectivityStateHolder.isWifiRadioOn
    val wifiName: StateFlow<String?> = connectivityStateHolder.wifiName
    val isBluetoothEnabled: StateFlow<Boolean> = connectivityStateHolder.isBluetoothEnabled
    val bluetoothName: StateFlow<String?> = connectivityStateHolder.bluetoothName
    val bluetoothAudioDeviceStates: StateFlow<List<BluetoothAudioDeviceState>> = connectivityStateHolder.bluetoothAudioDeviceStates
    val bluetoothAudioDevices: StateFlow<List<String>> = connectivityStateHolder.bluetoothAudioDevices



    // Connectivity is now managed by ConnectivityStateHolder

    // Cast state is now managed by CastStateHolder
    private val sessionManager: SessionManager? get() = castStateHolder.sessionManager

    val isRemotePlaybackActive: StateFlow<Boolean> = castStateHolder.isRemotePlaybackActive
    val isCastConnecting: StateFlow<Boolean> = castStateHolder.isCastConnecting
    val remotePosition: StateFlow<Long> = castStateHolder.remotePosition

    private val _trackVolume = MutableStateFlow(1.0f)
    val trackVolume: StateFlow<Float> = _trackVolume.asStateFlow()


    @Inject
    lateinit var mediaMapper: com.theveloper.pixelplay.data.media.MediaMapper

    init {
        viewModelScope.launch {
            playbackExtrasPreferences.longAudioResumeSettings.collect { settings ->
                longAudioSettings = settings
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.previousButtonBehavior.collect { behavior ->
                previousButtonBehavior = behavior
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.miniPlayerSwipeToSkip.collect { enabled ->
                _miniPlayerSwipeToSkip.value = enabled
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.autoplayOnSkip.collect { enabled ->
                autoplayOnSkip = enabled
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.playbackSpeed.collect { speed ->
                if (kotlin.math.abs(_playbackSpeed.value - speed) > 0.001f) {
                    _playbackSpeed.value = speed
                    val pitch = if (pitchFollowSpeed.value) speed else _playbackPitch.value
                    runCatching { dualPlayerEngine.setPlaybackSpeed(speed, pitch) }
                }
            }
        }
        // 长音频续播：周期保存进度；切到长音频时提示从上次位置继续
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(5_000L)
                runCatching { saveLongAudioPosition() }
            }
        }
        viewModelScope.launch {
            playbackStateHolder.stablePlayerState
                .map { it.currentSong }
                .map { song -> song?.id }
                .distinctUntilChanged()
                .collect { songId ->
                    _longAudioResumeSuggestion.value = null
                    if (songId.isNullOrBlank()) return@collect
                    val song = playbackStateHolder.stablePlayerState.value.currentSong ?: return@collect
                    val duration = playbackStateHolder.stablePlayerState.value.totalDuration
                        .takeIf { it > 0 } ?: song.duration
                    if (!isLongAudio(song.id, song.title, duration)) return@collect
                    val saved = longAudioResumeStore.positionFor(song.id)
                    if (saved > 30_000L && saved < duration - 15_000L) {
                        val settings = longAudioSettings
                        val target = (saved - settings.rewindSeconds * 1000L).coerceAtLeast(0L)
                        when (settings.mode) {
                            com.theveloper.pixelplay.data.preferences.LongAudioResumeMode.ASK -> {
                                _longAudioResumeSuggestion.value = LongAudioResumeSuggestion(
                                    songId = song.id,
                                    title = song.title,
                                    positionMs = target,
                                    durationMs = duration,
                                )
                            }
                            com.theveloper.pixelplay.data.preferences.LongAudioResumeMode.AUTOMATIC -> {
                                seekTo(target)
                            }
                            com.theveloper.pixelplay.data.preferences.LongAudioResumeMode.OFF -> Unit
                        }
                    }
                }
        }
        // 混音音量变化：让正在播放的这首歌重新从当前位置读取混音流（丢弃按旧音量缓冲的音频）
        runCatching {
            com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.setVolumeReloadHook { jobId ->
                reloadCurrentStemMixForVolumes(jobId)
            }
        }
        // Initialize helper classes with our coroutine scope
        listeningStatsTracker.initialize(viewModelScope)
        dailyMixStateHolder.initialize(viewModelScope)
        lyricsStateHolder.initialize(viewModelScope, lyricsLoadCallback, playbackStateHolder.stablePlayerState)
        playbackStateHolder.initialize(
            coroutineScope = viewModelScope,
            onCastSeekBlocked = {
                sendToast(context.getString(R.string.cast_seek_unavailable_for_format))
            }
        )
        themeStateHolder.initialize(viewModelScope)

        // 换源状态提示：与 lx-music 的 setStatusText 对齐，解析/换源/失败都通过 Toast 告知用户
        viewModelScope.launch {
            playbackSourceStatusHolder.status.collect { status ->
                val message = status.message ?: return@collect
                when (status.phase) {
                    // “正在获取播放链接…”只保留播放器顶栏状态，不再弹系统底部 Toast，
                    // 否则每次解析/预解析都会频繁弹出。
                    com.theveloper.pixelplay.data.playback.SourceResolvePhase.RESOLVING -> Unit
                    com.theveloper.pixelplay.data.playback.SourceResolvePhase.SWITCHED,
                    com.theveloper.pixelplay.data.playback.SourceResolvePhase.FAILED -> {
                        _toastEvents.emit(message)
                    }
                    com.theveloper.pixelplay.data.playback.SourceResolvePhase.IDLE -> Unit
                }
                // 成功/失败状态只保留几秒，避免顶栏一直停留在“已切换音源”。
                if (status.phase == com.theveloper.pixelplay.data.playback.SourceResolvePhase.SWITCHED ||
                    status.phase == com.theveloper.pixelplay.data.playback.SourceResolvePhase.FAILED
                ) {
                    delay(4_000)
                    if (playbackSourceStatusHolder.status.value.updatedAtMs == status.updatedAtMs) {
                        playbackSourceStatusHolder.clear()
                    }
                }
            }
        }

        // 日语注音引擎：启动时只做一次完整性自检（不触发下载），并监听引擎就绪后补算罗马音。
        // 单元测试环境没有 Application 实例，这里做保护，避免 ViewModel 构造直接崩溃。
        runCatching { KuromojiEngine.verifyInstalledAsync() }
        runCatching { observeKuromojiEngineForRomanization() }

        // On cold start, the MediaController connects asynchronously, leaving stablePlayerState.currentSong
        // null until that happens. Pre-load the palette from the persisted snapshot so the mini player
        // has the correct colors immediately on first render, before the controller is ready.
        viewModelScope.launch {
            val snapshot = runCatching {
                userPreferencesRepository.getPlaybackQueueSnapshotOnce()
            }.getOrNull() ?: return@launch

            val currentItem = if (snapshot.currentMediaId != null) {
                snapshot.items.find { it.mediaId == snapshot.currentMediaId }
            } else {
                snapshot.items.getOrNull(snapshot.currentIndex)
            } ?: return@launch

            val artworkUri = currentItem.artworkUri?.takeIf { it.isNotBlank() } ?: return@launch

            themeStateHolder.extractAndGenerateColorScheme(
                albumArtUriAsUri = artworkUri.toUri(),
                currentSongUriString = artworkUri,
                isPreload = false
            )
        }

        // ⚡ Glyph Matrix：接入真实播放器（背部按钮暂停/继续、歌名滚动、播放进度）
        glyphMatrixController.onTogglePlayback = { playPause() }
        glyphMatrixController.initialize()
        viewModelScope.launch {
            // 开关 + 显示模式：启用 → 连服务并用所选模式激活；关闭 → 关闭矩阵
            combine(
                userPreferencesRepository.glyphMatrixEnabledFlow,
                userPreferencesRepository.glyphMatrixDisplayModeFlow
            ) { enabled, mode -> enabled to mode }.collect { (enabled, mode) ->
                if (enabled) {
                    runCatching { glyphMatrixController.initialize() }
                    glyphMatrixController.activate(mode)
                } else {
                    glyphMatrixController.deactivate()
                }
            }
        }
        viewModelScope.launch {
            // 播放状态：切歌 / 播放暂停 → 喂给矩阵
            playbackStateHolder.stablePlayerState.collect { s ->
                glyphMatrixController.updateNowPlaying(s.currentSong)
                glyphMatrixController.updatePlayState(s.isPlaying)
                glyphMatrixController.updateProgress(
                    playbackStateHolder.currentPosition.value,
                    s.totalDuration
                )
            }
        }
        viewModelScope.launch {
            // 播放进度（高频）→ PROGRESS/TITLE 模式实时刷新
            playbackStateHolder.currentPosition.collect { pos ->
                val dur = playbackStateHolder.stablePlayerState.value.totalDuration
                glyphMatrixController.updateProgress(pos, dur)
            }
        }

        // ⚡ 颜色提取由 syncDisplayedMediaItemIfChanged 等显式路径负责（onMediaItemTransition 等）。
        //   移除了 stablePlayerState 的 mapLatest 观察者，避免与显式路径形成竞态条件导致背景颜色闪烁。
        //   快速切歌时的颜色提取和去重由 ThemeStateHolder 的 updateAlbumArtThemeState 负责。

        // Preload neighbor album-art palettes so a skip lands on an already-cached color scheme
        // (instant memory-cache hit) and the color animation starts in step with the carousel
        // instead of trailing it. ensureAlbumColorScheme runs off-thread (IO -> Default) and
        // dedups in-flight work, so this adds no main-thread cost. Bounded to ±radius neighbors.
        combine(
            stablePlayerState.map { it.currentMediaItemIndex }.distinctUntilChanged(),
            queueFlow
        ) { index, queue -> index to queue }
            // Collapse rapid skip bursts: mapLatest cancels the pending delay whenever the index
            // changes again within the window, so we only quantize neighbor palettes once the user
            // settles on a song — never for every intermediate song flicked past. Keeps the heavy
            // Celebi work off the critical path during a burst.
            .mapLatest { pair ->
                kotlinx.coroutines.delay(220)
                pair
            }
            .onEach { (index, queue) ->
                if (index !in queue.indices) return@onEach
                val radius = 1
                for (offset in -radius..radius) {
                    if (offset == 0) continue
                    queue.getOrNull(index + offset)
                        ?.albumArtUriString
                        ?.takeIf { it.isNotBlank() }
                        ?.let { themeStateHolder.ensureAlbumColorScheme(it) }
                }
            }
            .launchIn(viewModelScope)

        // ⚡ 兜底取色观察者：显式路径（onMediaItemTransition）万一遗漏（后台恢复播放、
        //   窗口队列等场景），这里 600ms 后校验当前颜色 URI 是否与歌曲一致，
        //   不一致则补一次取色。低优先级：已命中时直接跳过，不与显式路径竞争。
        viewModelScope.launch {
            stablePlayerState
                .map { it.currentSong?.albumArtUriString }
                .distinctUntilChanged()
                .collectLatest { uriString ->
                    if (uriString.isNullOrBlank()) return@collectLatest
                    kotlinx.coroutines.delay(600)
                    val appliedUri = themeStateHolder.currentAlbumArtUri.value
                    if (appliedUri != uriString) {
                        Timber.d("ColorFallback: 兜底取色 uri=${uriString.take(30)}")
                        themeStateHolder.extractAndGenerateColorScheme(uriString.toUri(), uriString)
                    }
                }
        }

        // ── 漫游模式：歌曲切换时自动追加 1 首歌曲
        // 每播放完一首歌曲（或手动切歌），触发加载 1 首新歌到队列末尾
        // 这样播放列表会保持稳定增长，用户不会遇到"歌荒"
        stablePlayerState
            .map { it.currentMediaItemIndex }
            .distinctUntilChanged()
            .onEach { index ->
                // 跳过初始值（-1 表示没有歌曲）
                if (index < 0) return@onEach
                // 仅在漫游模式下触发
                if (!_isRoamingMode.value) return@onEach
                // 延迟 300ms（跳过快速连切）
                kotlinx.coroutines.delay(300)
                // 再次确认当前仍然是漫游模式（防止期间被切换）
                if (!_isRoamingMode.value) return@onEach
                Timber.d("RoamingQueue: song changed to index=$index, appending 1 more song")
                loadMoreRoamingSongs(1)
            }
            .launchIn(viewModelScope)

        // ── 酷狗私人FM：切歌后按游标续拉，保持队列永远有下一首
        stablePlayerState
            .map { it.currentSong?.id }
            .distinctUntilChanged()
            .onEach { songId ->
                if (songId == null) return@onEach
                if (!_isKugouFmMode.value) return@onEach
                kotlinx.coroutines.delay(500)
                if (!_isKugouFmMode.value) return@onEach
                loadMoreKugouFmSongs()
            }
            .launchIn(viewModelScope)

        // ── 心动模式：切歌后以"刚刚开始播的这首歌"为种子继续续拉，
        //    保证队列里永远有下一首（网易云心动模式就是这么滚动的）
        stablePlayerState
            .map { it.currentSong?.id }
            .distinctUntilChanged()
            .onEach { songId ->
                if (songId == null) return@onEach
                if (!_isHeartMode.value) return@onEach
                kotlinx.coroutines.delay(500)
                if (!_isHeartMode.value) return@onEach
                loadMoreHeartModeSongs(songId)
            }
            .launchIn(viewModelScope)

        viewModelScope.launch {
            lyricsStateHolder.songUpdates.collect { update: Pair<com.theveloper.pixelplay.data.model.Song, com.theveloper.pixelplay.data.model.Lyrics?> ->
                val song = update.first
                val lyrics = update.second
                Log.w("PixelPlay_Debug", "[lyricsStateHolder.songUpdates] 收到歌词更新: song=${song.title.take(15)}, lyrics=${lyrics != null}")
                // Check if this update is relevant to the currently playing song OR the selected song
                if (playbackStateHolder.stablePlayerState.value.currentSong?.id == song.id) {
                    Log.w("PixelPlay_Debug", "  → ✅ 歌曲匹配，更新 state")
                    // MERGE FIX: if song comes back empty (e.g. from reset), preserve current metadata
                    val currentSong = playbackStateHolder.stablePlayerState.value.currentSong
                    val safeSong = if (song.title.isEmpty() && currentSong != null) {
                        currentSong.copy(lyrics = "")
                    } else {
                        song
                    }
                    // ⚡ 歌词到手就顺手把「加载中」清掉：
                    //    走 _songUpdates 的获取/搜索/导入链路不会调用 onLyricsLoaded，
                    //    而它取消掉的后台加载又不会回调 onLyricsLoadFinished，
                    //    于是 isLoadingLyrics 会一直停在 true —— 歌词页因此永远显示空白
                    //    （表现为"歌词下载好了却没有自动重载"）。
                    updateSongInStates(
                        safeSong,
                        lyrics,
                        isLoadingLyrics = if (lyrics != null) false else null
                    )
                    // ⚡ 对外广播歌词：应用内手动获取/搜索到歌词后同步给广播管理器，
                    //    使系统媒体标题歌词推送立即生效（无需等待切歌）。
                    if (lyrics != null) {
                        bluetoothLyricsManager.setLyrics(lyrics)
                    }
                }
                if (_selectedSongForInfo.value?.id == song.id) {
                    val currentSelected = _selectedSongForInfo.value
                    if (song.title.isEmpty() && currentSelected != null) {
                        _selectedSongForInfo.value = currentSelected.copy(lyrics = "")
                    } else {
                        _selectedSongForInfo.value = song
                    }
                }
            }
        }

        lyricsStateHolder.messageEvents
            .onEach { msg: String -> _toastEvents.emit(msg) }
            .launchIn(viewModelScope)

        viewModelScope.launch {
            stablePlayerState
                .map { it.currentSong?.id }
                .distinctUntilChanged()
                .flatMapLatest { songId ->
                    Log.w("PixelPlay_Debug", "[RepositoryHydration] songId 变化: ${songId?.take(8)}, 开始从 repository 拉取")
                    if (songId.isNullOrBlank()) flowOf(null)
                    else musicRepository.getSong(songId)
                }
                .collect { repositorySong ->
                    val currentState = playbackStateHolder.stablePlayerState.value
                    val currentSong = currentState.currentSong ?: return@collect
                    if (repositorySong == null || repositorySong.id != currentSong.id) {
                        Log.w("PixelPlay_Debug", "  → ⏭️  repositorySong 不匹配当前歌曲，跳过")
                        return@collect
                    }

                    val hydratedSong = currentSong.withRepositoryHydration(repositorySong)
                    // ⚡ 网易云歌曲：不信任数据库中缓存的歌词，因为可能是另一首歌的
                    // （相同的 hash song.id 可能缓存了不同 netease ID 的歌词）
                    val neteaseOrCloud =
                        hydratedSong.neteaseId != null ||
                            hydratedSong.contentUriString.startsWith("netease://", ignoreCase = true) ||
                            hydratedSong.contentUriString.startsWith("cloud://lx/", ignoreCase = true)
                    val persistedLyrics = if (neteaseOrCloud) null else parsePersistedLyrics(hydratedSong.lyrics)
                    val shouldApplyPersistedLyrics = currentState.lyrics == null && persistedLyrics != null
                    val shouldRefreshSong = hydratedSong != currentSong
                    val shouldReloadLyrics =
                        !shouldApplyPersistedLyrics &&
                            currentState.lyrics == null &&
                            hydratedSong.improvesLyricsLookupComparedTo(currentSong)

                    Log.w("PixelPlay_Debug", "  → [RepositoryHydration] 分析: " +
                        "shouldRefreshSong=$shouldRefreshSong, " +
                        "shouldApplyPersistedLyrics=$shouldApplyPersistedLyrics, " +
                        "shouldReloadLyrics=$shouldReloadLyrics")

                    // ⚡ 同一首歌已有歌词加载在跑时不打断：cancelLoading 会把进行中的请求作废、
                    //   把 UI 置为"无歌词"，随后 loadLyricsForSong 又从头拉取，网络差时更容易
                    //   整体失败（表现为"实际有歌词却显示暂无歌词"）
                    val sameLoadInFlight = lyricsStateHolder.isLoadingFor(hydratedSong.id)
                    if (shouldApplyPersistedLyrics || (shouldReloadLyrics && !sameLoadInFlight)) {
                        lyricsStateHolder.cancelLoading()
                    }

                    if (shouldRefreshSong || shouldApplyPersistedLyrics) {
                        Log.w("PixelPlay_Debug", "  → ✅ 调用 updateSongInStates (⚠️ 可能导致第二次重组)")
                        updateSongInStates(
                            updatedSong = hydratedSong,
                            newLyrics = if (shouldApplyPersistedLyrics) persistedLyrics else null,
                            isLoadingLyrics = if (shouldApplyPersistedLyrics) false else null
                        )

                        if (_selectedSongForInfo.value?.id == hydratedSong.id) {
                            _selectedSongForInfo.value = hydratedSong
                        }
                    }

                    if (shouldReloadLyrics && !sameLoadInFlight) {
                        lyricsStateHolder.loadLyricsForSong(hydratedSong, lyricsSourcePreference.value)
                    }
                }
        }

        // ⚡ 库加载后重新解析当前曲目（续播修复）
        //   - 冷启动时 MediaController 先于库数据就绪，此时 resolveSongFromMediaItem
        //     只能依赖 mediaMapper 的 fallback
        //   - 当 libraryStateHolder.allSongsById 从空 → 非空时，说明库已加载，
        //     此时用完整库数据重新解析当前曲目
        viewModelScope.launch {
            var libraryWasEmpty = libraryStateHolder.allSongsById.value.isEmpty()
            libraryStateHolder.allSongsById.collect { songsById ->
                val isNowEmpty = songsById.isEmpty()
                if (libraryWasEmpty && !isNowEmpty) {
                    // 库刚刚从空加载完毕 → 重新解析当前播放的曲目
                    val currentMediaItem = mediaController?.currentMediaItem
                    if (currentMediaItem != null) {
                        val reResolvedSong = resolveSongFromMediaItem(currentMediaItem)
                        if (reResolvedSong != null) {
                            val currentState = playbackStateHolder.stablePlayerState.value
                            val existingSong = currentState.currentSong
                            // 只有当新解析出的 song 与当前 state 中的 song 不同时，
                            // 才更新（避免不必要的重组）
                            val shouldUpdate = existingSong == null ||
                                existingSong.id != reResolvedSong.id ||
                                existingSong.contentUriString != reResolvedSong.contentUriString ||
                                existingSong.albumArtUriString != reResolvedSong.albumArtUriString
                            if (shouldUpdate) {
                                playbackStateHolder.updateStablePlayerState {
                                    it.copy(
                                        currentSong = reResolvedSong,
                                        totalDuration = if (reResolvedSong.duration > 0L) reResolvedSong.duration else it.totalDuration,
                                        lyrics = null,
                                        isLoadingLyrics = false
                                    )
                                }
                                viewModelScope.launch {
                                    reResolvedSong.albumArtUriString?.let { uriString ->
                                        themeStateHolder.extractAndGenerateColorScheme(
                                            albumArtUriAsUri = uriString.toUri(),
                                            currentSongUriString = uriString
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                libraryWasEmpty = isNowEmpty
            }
        }
    }

    fun setTrackVolume(volume: Float) {
        mediaController?.let {
            val clampedVolume = volume.coerceIn(0f, 1f)
            it.volume = clampedVolume
            _trackVolume.value = clampedVolume
        }
    }

    fun sendToast(message: String) {
        viewModelScope.launch {
            _toastEvents.emit(message)
        }
    }

    /**
     * Bundles the ViewModel-owned state accessors that [MetadataEditStateHolder] needs to drive
     * UI updates for the metadata-edit cluster, without that holder depending on this ViewModel.
     */
    private fun metadataEditCallbacks() = MetadataEditCallbacks(
        scope = viewModelScope,
        getUiState = { _playerUiState.value },
        updateUiState = { mutation -> _playerUiState.update(mutation) },
        getSelectedSongForInfo = { _selectedSongForInfo.value },
        setSelectedSongForInfo = { _selectedSongForInfo.value = it },
        sendToast = ::sendToast,
        reloadLyricsForCurrentSong = ::loadLyricsForCurrentSong,
    )

    /**
     * Bundles the ViewModel-owned collaborators that [SongRemovalStateHolder]'s device-deletion
     * entry points need (toasts, media-controller queue cleanup, and the full library+player
     * removal routine), without that holder depending on this ViewModel.
     */
    private fun songRemovalCallbacks() = SongRemovalCallbacks(
        scope = viewModelScope,
        sendToast = ::sendToast,
        removeFromMediaControllerQueue = ::removeFromMediaControllerQueue,
        removeSong = ::removeSong,
    )

    /**
     * Bundles the ViewModel-owned collaborators that [QueueStateHolder]'s shuffle entry points
     * need (source resolution + shuffled-playback dispatch), without that holder depending on
     * this ViewModel.
     */
    private fun shufflePlaybackCallbacks() = ShufflePlaybackCallbacks(
        scope = viewModelScope,
        currentStorageFilter = { currentEffectiveStorageFilter() },
        albums = { libraryStateHolder.albums.value },
        artists = { libraryStateHolder.artists.value },
        playShuffled = { songs, queueName -> playSongsShuffled(songs, queueName, startAtZero = true) },
    )

    /**
     * Bundles the ViewModel collaborators that [QueueStateHolder]'s album/artist play entry
     * points need to dispatch sequential playback and reveal the player sheet.
     */
    private fun playbackSourceCallbacks() = PlaybackSourceCallbacks(
        scope = viewModelScope,
        playSongs = { songs, startSong, queueName, playlistId, source ->
            playSongs(songs, startSong, queueName, playlistId, source = source)
        },
        showSheet = { _isSheetVisible.value = true },
    )

    fun onSearchNavIconDoubleTapped() {
        _searchNavDoubleTapEvents.tryEmit(Unit)
    }


    // Last Library Tab Index
    val lastLibraryTabIndexFlow: StateFlow<Int> =
        userPreferencesRepository.lastLibraryTabIndexFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0 // Default to Songs tab
        )

    val libraryTabsFlow: StateFlow<List<String>> = userPreferencesRepository.libraryTabsOrderFlow
        .map { orderJson ->
            val stored = if (orderJson != null) {
                try {
                    Json.decodeFromString<List<String>>(orderJson)
                } catch (e: Exception) {
                    defaultLibraryTabKeys
                }
            } else {
                defaultLibraryTabKeys
            }
            // 历史 tab 始终展示：老用户已保存的 tab 顺序若缺少 HISTORY 则自动追加到末尾。
            if ("HISTORY" in stored) stored else stored + "HISTORY"
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            defaultLibraryTabKeys + "HISTORY"
        )

    private val _loadedTabs = MutableStateFlow(emptySet<String>())
    private var lastBlockedDirectories: Set<String>? = null

    private val _currentLibraryTabId = MutableStateFlow(LibraryTabId.SONGS)
    val currentLibraryTabId: StateFlow<LibraryTabId> = _currentLibraryTabId.asStateFlow()

    private val _isSortingSheetVisible = MutableStateFlow(false)
    val isSortingSheetVisible: StateFlow<Boolean> = _isSortingSheetVisible.asStateFlow()

    val availableSortOptions: StateFlow<List<SortOption>> =
        currentLibraryTabId.map { tabId ->
            Trace.beginSection("PlayerViewModel.availableSortOptionsMapping")
            try {
                when (tabId) {
                    LibraryTabId.SONGS -> SortOption.SONGS
                    LibraryTabId.ALBUMS -> SortOption.ALBUMS
                    LibraryTabId.ARTISTS -> SortOption.ARTISTS
                    LibraryTabId.PLAYLISTS -> SortOption.PLAYLISTS
                    LibraryTabId.FOLDERS -> SortOption.FOLDERS
                    LibraryTabId.LIKED -> SortOption.LIKED
                    LibraryTabId.HISTORY -> emptyList()
                }
            } finally {
                Trace.endSection()
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SortOption.SONGS
        )

    val isSyncingStateFlow: StateFlow<Boolean> = syncManager.isSyncing
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    /** 新手引导媒体库扫描：立即全量重扫本地媒体库 */
    fun rescanLibrary() {
        viewModelScope.launch {
            syncManager.fullSync()
        }
    }

    private val _isInitialDataLoaded = MutableStateFlow(false)

    // Public read-only access to all songs (using _masterAllSongs declared at class level)
    // Library State - delegated to LibraryStateHolder
    val allSongsFlow: StateFlow<ImmutableList<Song>> = libraryStateHolder.allSongs

    /** 最近添加的 20 首（后台算好）。首页只需这个，不必订阅整库再在主线程排序。 */
    val recentlyAddedSongsFlow: StateFlow<List<Song>> = libraryStateHolder.recentlyAddedSongs

    // Genres StateFlow - delegated to LibraryStateHolder
    val genres: StateFlow<ImmutableList<Genre>> = libraryStateHolder.genres
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = persistentListOf()
        )

    val paletteRegenerationTargets: StateFlow<List<Song>> = musicRepository.getDistinctAlbumArtSongs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val homeMixPreviewSongs: StateFlow<ImmutableList<Song>> = musicRepository.getHomeMixPreviewSongs(
        limit = HOME_MIX_PREVIEW_LIMIT
    ).map { it.toImmutableList() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = persistentListOf()
        )

    val songCountFlow: StateFlow<Int> = musicRepository.getSongCountFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val hasCloudSongsFlow: StateFlow<Boolean?> = musicRepository.getCloudSongCountFlow()
        .map<Int, Boolean?> { it > 0 }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val albumsFlow: StateFlow<ImmutableList<Album>> = libraryStateHolder.albums
    val artistsFlow: StateFlow<ImmutableList<Artist>> = libraryStateHolder.artists

    var searchQuery by mutableStateOf("")
        private set

    fun updateSearchQuery(query: String) {
        searchQuery = query
    }

    private var mediaController: MediaController? = null
    // All Player.Listener instances registered by the decomposed setup*Listeners()
    // helpers. Tracked together so they can be removed in one pass on re-setup and
    // in onCleared().
    private val mediaControllerPlaybackListeners = mutableListOf<Player.Listener>()
    private val _isMediaControllerReady = MutableStateFlow(false)
    val isMediaControllerReady: StateFlow<Boolean> = _isMediaControllerReady.asStateFlow()
    // SessionToken injected via constructor
    private val mediaControllerListener = object : MediaController.Listener {
        override fun onCustomCommand(
            controller: MediaController,
            command: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (command.customAction == MusicNotificationProvider.CUSTOM_COMMAND_SET_SHUFFLE_STATE) {
                val enabled = args.getBoolean(
                    MusicNotificationProvider.EXTRA_SHUFFLE_ENABLED,
                    false
                )
                viewModelScope.launch {
                    if (enabled != playbackStateHolder.stablePlayerState.value.isShuffleEnabled) {
                        toggleShuffle()
                    }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
    }
    private val mediaControllerFuture: ListenableFuture<MediaController> =
        mediaControllerFactory.create(context, sessionToken, mediaControllerListener)
    private var pendingRepeatMode: Int? = null

    private var pendingPlaybackAction: (() -> Unit)? = null
    private var metadataProbeJob: Job? = null
    private var metadataProbeMediaId: String? = null
    private var soulseekErrorNoticeJob: Job? = null

    private val _playbackAudioMetadata = MutableStateFlow(PlaybackAudioMetadata())
    val playbackAudioMetadata: StateFlow<PlaybackAudioMetadata> = _playbackAudioMetadata.asStateFlow()

    val favoriteSongIds: StateFlow<Set<String>> = musicRepository
        .getFavoriteSongIdsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    /** 收藏电台只保存在 RadioLibraryStore（DataStore），不写入媒体库数据库。 */
    private val radioFavoriteStations: StateFlow<List<RadioStation>> = radioRepository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // 防止用户快速双击收藏按钮导致状态反复切换
    private val favoriteToggleMutex = Mutex()

    val isCurrentSongFavorite: StateFlow<Boolean> = combine(
        stablePlayerState
            .map { it.currentSong }
            .distinctUntilChanged { old, new ->
                old?.id == new?.id &&
                    old?.contentUriString == new?.contentUriString &&
                    old?.path == new?.path
            },
        favoriteSongIds,
        radioFavoriteStations
    ) { song, ids, radioFavorites ->
        Triple(song, ids, radioFavorites)
    }.flatMapLatest { (song, ids, radioFavorites) ->
        kotlinx.coroutines.flow.flow {
            val stationUuid = RadioStationMedia.stationUuid(song?.id)
            if (stationUuid != null) {
                val streamUrl = song?.contentUriString.orEmpty()
                emit(radioFavorites.any { favorite ->
                    favorite.uuid == stationUuid ||
                        (streamUrl.isNotBlank() && favorite.streamUrl == streamUrl)
                })
                return@flow
            }
            // 每次 currentSong 或 favoriteSongIds 变化时，都重新查询数据库 ID
            // 这样在漫游模式下，用户点击红心后歌曲被持久化，favoriteSongIds 变化，
            // 会重新进入此 block，正确检测收藏状态
            val favoriteSongId = resolveFavoriteSongId(song)
            emit(favoriteSongId?.let { ids.contains(it) } ?: false)
        }
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun observeSongFavoriteStatus(song: Song?): Flow<Boolean> {
        if (song == null) return flowOf(false)
        val stationUuid = RadioStationMedia.stationUuid(song.id)
        if (stationUuid != null) {
            val streamUrl = song.contentUriString
            return radioFavoriteStations
                .map { favorites ->
                    favorites.any { favorite ->
                        favorite.uuid == stationUuid ||
                            (streamUrl.isNotBlank() && favorite.streamUrl == streamUrl)
                    }
                }
                .distinctUntilChanged()
        }
        return flow {
            emit(resolveFavoriteSongId(song))
        }.flatMapLatest { favoriteId ->
            favoriteSongIds.map { ids ->
                favoriteId?.let { ids.contains(it) } ?: false
            }
        }.distinctUntilChanged()
            .flowOn(Dispatchers.IO)
    }

    // ---------------------------------------------------------------------------
    // FullPlayerSlice — consolidates 11 independent flows into ONE subscription.
    // Previously FullPlayerContent had ~13 separate collectAsStateWithLifecycle()
    // calls. Each emission from any of them caused a recompose of the entire 2k-line
    // composable. Now a single collect + distinctUntilChanged batches all settings.
    // ---------------------------------------------------------------------------
    data class FullPlayerSlice(
        val currentSongArtists: List<Artist> = emptyList(),
        val lyricsSyncOffset: Int = 0,
        val lyricsFontSize: String = "DEFAULT",
        val albumArtQuality: AlbumArtQuality = AlbumArtQuality.MEDIUM,
        val audioMetadata: PlaybackAudioMetadata = PlaybackAudioMetadata(),
        val showPlayerFileInfo: Boolean = true,
        val immersiveLyricsEnabled: Boolean = false,
        val immersiveLyricsTimeout: Long = 4000L,
        val isImmersiveTemporarilyDisabled: Boolean = false,
        val isRemotePlaybackActive: Boolean = false,
        val selectedRouteName: String? = null,
        val isBluetoothEnabled: Boolean = false,
        val bluetoothName: String? = null,
        val showLyricsTrackInfo: Boolean = true
    )

    private data class LyricsConfigSlice(val syncOffset: Int, val fontSize: String)

    private val lyricsConfigSlice = combine(currentSongLyricsSyncOffset, lyricsFontSize) { syncOffset, fontSize ->
        LyricsConfigSlice(syncOffset, fontSize)
    }

    // Intermediate combine #1: settings flows
    private val fullPlayerSlicePart1 = combine(
        currentSongArtists,
        lyricsConfigSlice,
        albumArtQuality,
        playbackAudioMetadata,
        showPlayerFileInfo
    ) { artists: List<Artist>, lyrics: LyricsConfigSlice, artQuality: AlbumArtQuality,
        audioMeta: PlaybackAudioMetadata, showFileInfo: Boolean ->
        FullPlayerSlicePart1(artists, lyrics.syncOffset, lyrics.fontSize, artQuality, audioMeta, showFileInfo)
    }

    private data class BluetoothSlice(val enabled: Boolean, val name: String?)

    private val bluetoothSlice = combine(isBluetoothEnabled, bluetoothName) { bt, btName ->
        BluetoothSlice(bt, btName)
    }

    // Intermediate combine #2: remaining flows (≤5 for Kotlin type inference)
    private val fullPlayerSlicePart2 = combine(
        immersiveLyricsEnabled,
        immersiveLyricsTimeout,
        isImmersiveTemporarilyDisabled,
        isRemotePlaybackActive,
        combine(selectedRouteName, bluetoothSlice, showLyricsTrackInfo) { route, bt, showTrackInfo ->
            Triple(route, bt, showTrackInfo)
        }
    ) { immersive: Boolean, immersiveTimeout: Long, immersiveDisabled: Boolean,
        remotePb: Boolean, routeBtTrackInfo ->
        FullPlayerSlicePart2(immersive, immersiveTimeout, immersiveDisabled, remotePb, routeBtTrackInfo.first, routeBtTrackInfo.second.enabled, routeBtTrackInfo.second.name, routeBtTrackInfo.third)
    }

    private data class FullPlayerSlicePart1(
        val currentSongArtists: List<Artist>,
        val lyricsSyncOffset: Int,
        val lyricsFontSize: String,
        val albumArtQuality: AlbumArtQuality,
        val audioMetadata: PlaybackAudioMetadata,
        val showPlayerFileInfo: Boolean
    )

    private data class FullPlayerSlicePart2(
        val immersiveLyricsEnabled: Boolean,
        val immersiveLyricsTimeout: Long,
        val isImmersiveTemporarilyDisabled: Boolean,
        val isRemotePlaybackActive: Boolean,
        val selectedRouteName: String?,
        val isBluetoothEnabled: Boolean,
        val bluetoothName: String?,
        val showLyricsTrackInfo: Boolean
    )

    val fullPlayerSlice: StateFlow<FullPlayerSlice> = combine(
        fullPlayerSlicePart1,
        fullPlayerSlicePart2
    ) { p1, p2 ->
        FullPlayerSlice(
            currentSongArtists = p1.currentSongArtists,
            lyricsSyncOffset = p1.lyricsSyncOffset,
            lyricsFontSize = p1.lyricsFontSize,
            albumArtQuality = p1.albumArtQuality,
            audioMetadata = p1.audioMetadata,
            showPlayerFileInfo = p1.showPlayerFileInfo,
            immersiveLyricsEnabled = p2.immersiveLyricsEnabled,
            immersiveLyricsTimeout = p2.immersiveLyricsTimeout,
            isImmersiveTemporarilyDisabled = p2.isImmersiveTemporarilyDisabled,
            isRemotePlaybackActive = p2.isRemotePlaybackActive,
            selectedRouteName = p2.selectedRouteName,
            isBluetoothEnabled = p2.isBluetoothEnabled,
            bluetoothName = p2.bluetoothName,
            showLyricsTrackInfo = p2.showLyricsTrackInfo
        )
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FullPlayerSlice())

    // ---------------------------------------------------------------------------
    // PlayerConfigSlice — consolidates 7 infrequently-changing preference flows
    // into ONE subscription. Previously the player sheet had 7 separate
    // collectAsStateWithLifecycle() calls for config values, each causing a full
    // sheet recomposition when any preference changed.
    // ---------------------------------------------------------------------------
    data class PlayerConfigSlice(
        val navBarCornerRadius: Int = 32,
        val navBarStyle: String = NavBarStyle.DEFAULT,
        val carouselStyle: String = CarouselStyle.NO_PEEK,
        val fullPlayerLoadingTweaks: FullPlayerLoadingTweaks = FullPlayerLoadingTweaks(),
        val tapBackgroundClosesPlayer: Boolean = false,
        val useSmoothCorners: Boolean = true,
        val playerThemePreference: String = ThemePreference.ALBUM_ART
    )

    private val playerConfigSlicePart1 = combine(
        navBarCornerRadius,
        navBarStyle,
        carouselStyle,
        fullPlayerLoadingTweaks,
        tapBackgroundClosesPlayer
    ) { radius, style, carousel, tweaks, tapClose ->
        PlayerConfigSlicePart1(radius, style, carousel, tweaks, tapClose)
    }

    private data class PlayerConfigSlicePart1(
        val navBarCornerRadius: Int,
        val navBarStyle: String,
        val carouselStyle: String,
        val fullPlayerLoadingTweaks: FullPlayerLoadingTweaks,
        val tapBackgroundClosesPlayer: Boolean
    )

    val playerConfigSlice: StateFlow<PlayerConfigSlice> = combine(
        playerConfigSlicePart1,
        useSmoothCorners,
        playerThemePreference
    ) { p1, smoothCorners, themePref ->
        PlayerConfigSlice(
            navBarCornerRadius = p1.navBarCornerRadius,
            navBarStyle = p1.navBarStyle,
            carouselStyle = p1.carouselStyle,
            fullPlayerLoadingTweaks = p1.fullPlayerLoadingTweaks,
            tapBackgroundClosesPlayer = p1.tapBackgroundClosesPlayer,
            useSmoothCorners = smoothCorners,
            playerThemePreference = themePref
        )
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerConfigSlice())

    // Library State - delegated to LibraryStateHolder
    // Favorites now use paginated flow from LibraryStateHolder (DB-level sort & filter)
    val favoritesPagingFlow = libraryStateHolder.favoritesPagingFlow

    // Custom-order (non-paged) flows used when the current sort option is a Custom Order.
    val customSongsFlow = libraryStateHolder.customSongsFlow
    val customAlbumsFlow = libraryStateHolder.customAlbumsFlow
    val customArtistsFlow = libraryStateHolder.customArtistsFlow
    val customFavoritesFlow = libraryStateHolder.customFavoritesFlow
    val customFoldersFlow = libraryStateHolder.customFoldersFlow

    // Daily mix state is now managed by DailyMixStateHolder
    val dailyMixSongs: StateFlow<ImmutableList<Song>> = dailyMixStateHolder.dailyMixSongs
    val yourMixSongs: StateFlow<ImmutableList<Song>> = dailyMixStateHolder.yourMixSongs

    fun removeFromDailyMix(songId: String) {
        dailyMixStateHolder.removeFromDailyMix(songId)
    }

    /**
     * Observes a song by ID from Room DB, combined with the latest favorite status.
     * Uses direct Room query instead of scanning the full in-memory list.
     */
    fun observeSong(songId: String?): Flow<Song?> {
        if (songId == null) return flowOf(null)
        return combine(
            musicRepository.getSong(songId),
            favoriteSongIds
        ) { song, favorites ->
            song?.copy(isFavorite = favorites.contains(songId))
        }.distinctUntilChanged()
    }



    private fun updateDailyMix() {
        // Delegate to DailyMixStateHolder
        dailyMixStateHolder.updateDailyMix(
            favoriteSongIdsFlow = favoriteSongIds
        )
    }

    fun shuffleAllSongs(queueName: String = "All Songs (Shuffled)") =
        queueStateHolder.shuffleAll(queueName, shufflePlaybackCallbacks())

    /**
     * Called from Quick Settings tile. Unlike shuffleAllSongs(), this always starts
     * fresh playback regardless of current state, and correctly handles the case
     * where the MediaController isn't ready yet (cold start from tile).
     *
     * Queries a bounded random sample directly from the repository so the tile does
     * not depend on the eager in-memory song cache being populated first.
     */
    fun triggerShuffleAllFromTile() {
        Timber.d("[TileDebug] triggerShuffleAllFromTile called. mediaController=${mediaController != null}")
        val action: () -> Unit = {
            Timber.d("[TileDebug] action() invoked")
            viewModelScope.launch {
                var songs = musicRepository.getRandomSongs(limit = 500)
                Timber.d("[TileDebug] Repository returned ${songs.size} random songs immediately")

                if (songs.isEmpty()) {
                    // Cold start or stale DB state: trigger a sync and retry the bounded query.
                    Timber.d("[TileDebug] No songs available yet, triggering sync and retrying repository sample")
                    syncManager.sync()
                    songs = withTimeoutOrNull(30_000L) {
                        var refreshedSongs = emptyList<Song>()
                        while (refreshedSongs.isEmpty()) {
                            refreshedSongs = musicRepository.getRandomSongs(limit = 500)
                            if (refreshedSongs.isEmpty()) {
                                delay(500L)
                            }
                        }
                        refreshedSongs
                    }
                        ?: emptyList()
                    Timber.d("[TileDebug] After retry, repository returned ${songs.size} songs")
                }

                if (songs.isNotEmpty()) {
                    Timber.d("[TileDebug] Calling playSongsShuffled with ${songs.size} songs")
                    playSongsShuffled(songs, "All Songs (Shuffled)", startAtZero = true)
                } else {
                    Timber.w("[TileDebug] No songs found even after sync - library may be empty")
                    sendToast(context.getString(R.string.player_no_songs_in_library_toast))
                }
            }
        }

        // ⚡ 不依赖 MediaController 是否已连接：取随机歌曲 + 构建队列由 action 自己完成，
        //    internalPlaySongs 内部会直接走 DualPlayerEngine（Controller 未就绪时会自行排队）。
        //    这样磁贴冷启动时不会因为 Controller 还没连上就丢掉整个随机播放请求。
        Timber.d("[TileDebug] calling action immediately (mediaController=${mediaController != null})")
        action()
    }

    fun playRandomSong() =
        queueStateHolder.playRandom(shufflePlaybackCallbacks())

    fun shuffleFavoriteSongs() =
        queueStateHolder.shuffleFavorites(shufflePlaybackCallbacks())

    /**
     * 媒体库「历史」tab 的随机播放：取最近播放歌曲（去重、按时间倒序）随机播放。
     */
    fun shuffleHistorySongs() {
        val historySongIds = collectRecentlyPlayedSongIds(
            playbackHistory = playbackHistory.value,
            maxItems = MAX_PLAYBACK_HISTORY_LIMIT
        )
        if (historySongIds.isEmpty()) return
        viewModelScope.launch {
            val songs = observeSongs(historySongIds).first()
            if (songs.isNotEmpty()) {
                playSongsShuffled(
                    songsToPlay = songs,
                    queueName = "History (Shuffled)",
                    startAtZero = true
                )
            }
        }
    }

    fun shuffleRandomAlbum() =
        queueStateHolder.shuffleRandomAlbum(shufflePlaybackCallbacks())

    fun shuffleRandomArtist() =
        queueStateHolder.shuffleRandomArtist(shufflePlaybackCallbacks())


    private fun loadPersistedDailyMix() {
        // Delegate to DailyMixStateHolder
        dailyMixStateHolder.loadPersistedDailyMix()
    }

    fun forceUpdateDailyMix() {
        // Delegate to DailyMixStateHolder
        dailyMixStateHolder.forceUpdate(
            favoriteSongIdsFlow = favoriteSongIds
        )
    }

    private var transitionSchedulerJob: Job? = null
    private var remoteQueueLoadJob: Job? = null
    private var castSongUiSyncJob: Job? = null
    private var lastCastSongUiSyncedId: String? = null

    private fun incrementSongScore(song: Song) {
        listeningStatsTracker.onVoluntarySelection(song.id)
    }

    // MIN_SESSION_LISTEN_MS, currentSession, and ListeningStatsTracker class
    // have been moved to ListeningStatsTracker.kt for better modularity


    fun updatePredictiveBackCollapseFraction(fraction: Float) {
        _predictiveBackCollapseFraction.value = fraction.coerceIn(0f, 1f)
    }

    fun updatePredictiveBackSwipeEdge(edge: Int?) {
        _predictiveBackSwipeEdge.value = edge
    }

    fun resetPredictiveBackState() {
        _predictiveBackCollapseFraction.value = 0f
        _predictiveBackSwipeEdge.value = null
    }

    fun updateQueueSheetVisibility(visible: Boolean) {
        _isQueueSheetVisible.value = visible
    }

    fun updateCastSheetVisibility(visible: Boolean) {
        _isCastSheetVisible.value = visible
    }

    // Helper to resolve stored sort keys against the allowed group
    private fun resolveSortOption(
        optionKey: String?,
        allowed: Collection<SortOption>,
        fallback: SortOption
    ): SortOption {
        return SortOption.fromStorageKey(optionKey, allowed, fallback)
    }

    private data class FolderSourceState(
        val source: FolderSource,
        val rootPath: String,
        val isSdCardAvailable: Boolean
    )

    private fun resolveFolderSourceState(preferredSource: FolderSource): FolderSourceState {
        val storages = StorageUtils.getAvailableStorages(context)
        val internalPath = storages
            .firstOrNull { it.storageType == StorageType.INTERNAL }
            ?.path
            ?.path
            ?: android.os.Environment.getExternalStorageDirectory().path
        val sdPath = StorageUtils.getSdCardStorage(context)
            ?.path
            ?.path

        val effectiveSource = if (!ENABLE_FOLDERS_SOURCE_SWITCHING) {
            FolderSource.INTERNAL
        } else if (preferredSource == FolderSource.SD_CARD && sdPath == null) {
            FolderSource.INTERNAL
        } else {
            preferredSource
        }

        val resolvedRootPath = if (effectiveSource == FolderSource.SD_CARD) sdPath!! else internalPath
        return FolderSourceState(
            source = effectiveSource,
            rootPath = resolvedRootPath,
            isSdCardAvailable = sdPath != null
        )
    }

    // Connectivity refresh delegated to ConnectivityStateHolder
    fun refreshLocalConnectionInfo(refreshBluetoothDevices: Boolean = false) {
        connectivityStateHolder.refreshLocalConnectionInfo(refreshBluetoothDevices)
    }

    init {
        Log.i("PlayerViewModel", "init started.")
        Log.w("PixelPlay_Debug", "=== PlayerViewModel INIT STARTED ===")

        // ⚡ 拉起一起听协调器：启动轮询循环（账号在其它设备被拉进房间时，
        //   本端 60s 内自动恢复会话，播放门禁也随之生效）
        listenTogetherCoordinator.ensureStarted()
        // 一起听事件（激活提示等）转发为全局 Toast
        viewModelScope.launch {
            listenTogetherCoordinator.messageEvents.collect { message ->
                _toastEvents.emit(message)
            }
        }

        // Cast initialization if already connected
        // ⚡ lite（no-gms）：sessionManager getter 签名含 SessionManager，调用即触发类解析
        //    NoClassDefFoundError（ART 在方法解析时校验签名），必须门控
        // ⚡ getSharedInstance 会实例化整个 Cast 框架（几十到上百毫秒），官方建议首帧之后再做；
        //    这里进一步推迟到品牌启动动画播完，别在 PlayerViewModel 构造时卡主线程。
        if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) {
            viewModelScope.launch {
                startupGate.await()
                val currentSession = sessionManager?.currentCastSession
                if (currentSession != null) {
                    castStateHolder.setCastPlayer(CastPlayer(currentSession, context.contentResolver))
                    castStateHolder.setRemotePlaybackActive(true)
                }
            }
        }

        // TDLib（约 20MB 原生库）不再随 DualPlayerEngine 构造在主线程加载；
        // 启动动画播完后在 IO 线程预热，用户第一次用到 Telegram 功能时通常已经就绪。
        viewModelScope.launch {
            startupGate.await()
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching {
                    Class.forName("com.theveloper.pixelplay.data.telegram.TelegramClientManager", true, javaClass.classLoader)
                }
            }
        }

        // 迁移旧版误入库的收藏电台：移到电台收藏 DataStore，并从媒体库删除。
        viewModelScope.launch {
            startupGate.await()
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { migrateLegacyRadioLibrarySongs() }
            }
        }



        viewModelScope.launch {
            userPreferencesRepository.migrateTabOrder()
        }

        viewModelScope.launch {
            userPreferencesRepository.ensureLibrarySortDefaults()
        }

        viewModelScope.launch {
            val legacyFavoriteIds = userPreferencesRepository.favoriteSongIdsFlow.first()
            if (legacyFavoriteIds.isNotEmpty()) {
                val roomFavoriteIds = musicRepository.getFavoriteSongIdsOnce()
                if (roomFavoriteIds.isEmpty()) {
                    legacyFavoriteIds.forEach { songId ->
                        musicRepository.setFavoriteStatus(songId, true)
                    }
                }
                userPreferencesRepository.clearFavoriteSongIds()
            }
        }

        // AI 陪伴：切歌时触发衔接语（放在 init 保证始终运行）
        viewModelScope.launch {
            var previousSong: Song? = null
            stablePlayerState
                .map { it.currentSong }
                .distinctUntilChangedBy { it?.id }
                .collect { currentSong ->
                    if (currentSong != null) {
                        aiCompanionManager.onSongTransition(previousSong, currentSong)
                        // 提前 ~20s 预生成下一首衔接文本（手动切歌会取消上一首的预生成）
                        val state = stablePlayerState.value
                        val queue = _playerUiState.value.currentPlaybackQueue
                        val nextSong = if (!state.isShuffleEnabled && state.repeatMode != Player.REPEAT_MODE_ONE) {
                            queue.getOrNull(state.currentMediaItemIndex + 1)
                        } else null
                        aiCompanionManager.schedulePrefetch(currentSong, state.totalDuration, nextSong)
                        // 上一首自然播完前 5s 提前开播 AI，AI 剩 8s 时渐入下一首
                        aiCompanionManager.scheduleCompanionAhead(currentSong, nextSong, state.totalDuration)
                        previousSong = currentSong
                    }
                }
        }

        viewModelScope.launch {
            userPreferencesRepository.isFoldersPlaylistViewFlow.collect { isPlaylistView ->
                folderNavigationStateHolder.setFoldersPlaylistViewState(
                    isPlaylistView = isPlaylistView,
                    updateUiState = { mutation -> _playerUiState.update(mutation) }
                )
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.foldersSourceFlow.collect { preferredSource ->
                val resolved = resolveFolderSourceState(preferredSource)
                if (resolved.source != preferredSource) {
                    userPreferencesRepository.setFoldersSource(resolved.source)
                }

                _playerUiState.update { currentState ->
                    val sourceChanged = currentState.folderSource != resolved.source ||
                            currentState.folderSourceRootPath != resolved.rootPath
                    currentState.copy(
                        folderSource = resolved.source,
                        folderSourceRootPath = resolved.rootPath,
                        isSdCardAvailable = resolved.isSdCardAvailable,
                        currentFolderPath = if (sourceChanged) null else currentState.currentFolderPath,
                        currentFolder = if (sourceChanged) null else currentState.currentFolder
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                userPreferencesRepository.folderBackGestureNavigationFlow,
                userPreferencesRepository.isAlbumsListViewFlow,
            ) { gestureNav, albumsList ->
                Pair(gestureNav, albumsList)
            }.collect { (gestureNav, albumsList) ->
                _playerUiState.update {
                    it.copy(
                        folderBackGestureNavigationEnabled = gestureNav,
                        isAlbumsListView = albumsList,
                    )
                }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.blockedDirectoriesFlow
                .distinctUntilChanged()
                .collect { blocked ->
                    if (lastBlockedDirectories == null) {
                        lastBlockedDirectories = blocked
                        return@collect
                    }

                    if (blocked != lastBlockedDirectories) {
                        lastBlockedDirectories = blocked
                        onBlockedDirectoriesChanged()
                    }
                }
        }

        // ⚡ 下载完成自动切换本地播放：正在播放（或当前选中）的歌曲下载完成后，
        // 立即把播放器当前媒体项换成本地文件，避免继续走已过期的网络 URL。
        viewModelScope.launch {
            var seenCompleteDownloadIds = emptySet<String>()
            musicDownloadServiceProvider.get().downloads.collect { downloads ->
                    val completeIds = downloads.filter { it.isComplete }.map { it.songId }.toSet()
                    val newlyCompleted = completeIds - seenCompleteDownloadIds
                    seenCompleteDownloadIds = completeIds
                    newlyCompleted.forEach { songId ->
                        val currentSong = playbackStateHolder.stablePlayerState.value.currentSong
                        if (currentSong?.id == songId) {
                            viewModelScope.launch {
                                switchCurrentSongToLocalFileIfNeeded(currentSong)
                            }
                        }
                    }
                }
        }

        viewModelScope.launch {
            combine(libraryTabsFlow, lastLibraryTabIndexFlow) { tabs, index ->
                tabs.getOrNull(index)?.toLibraryTabIdOrNull() ?: LibraryTabId.SONGS
            }.collect { tabId ->
                _currentLibraryTabId.value = tabId
            }
        }

        // Load initial sort options ONCE at startup.
        viewModelScope.launch {
            val initialSongSort = resolveSortOption(
                userPreferencesRepository.songsSortOptionFlow.first(),
                SortOption.SONGS,
                SortOption.SongTitleAZ
            )
            val initialAlbumSort = resolveSortOption(
                userPreferencesRepository.albumsSortOptionFlow.first(),
                SortOption.ALBUMS,
                SortOption.AlbumTitleAZ
            )
            val initialArtistSort = resolveSortOption(
                userPreferencesRepository.artistsSortOptionFlow.first(),
                SortOption.ARTISTS,
                SortOption.ArtistNameAZ
            )
            val initialFolderSort = resolveSortOption(
                userPreferencesRepository.foldersSortOptionFlow.first(),
                SortOption.FOLDERS,
                SortOption.FolderNameAZ
            )
            val initialLikedSort = resolveSortOption(
                userPreferencesRepository.likedSongsSortOptionFlow.first(),
                SortOption.LIKED,
                SortOption.LikedSongDateLiked
            )

            _playerUiState.update {
                it.copy(
                    currentSongSortOption = initialSongSort,
                    currentAlbumSortOption = initialAlbumSort,
                    currentArtistSortOption = initialArtistSort,
                    currentFolderSortOption = initialFolderSort,
                    currentFavoriteSortOption = initialLikedSort
                )
            }
            // Also update the dedicated flow for favorites to ensure consistency
            // _currentFavoriteSortOptionStateFlow.value = initialLikedSort // Delegated to LibraryStateHolder

            sortSongs(initialSongSort, persist = false)
            sortAlbums(initialAlbumSort, persist = false)
            sortArtists(initialArtistSort, persist = false)
            sortFolders(initialFolderSort, persist = false)
            sortFavoriteSongs(initialLikedSort, persist = false)
        }

        viewModelScope.launch {
            val isPersistent = userPreferencesRepository.persistentShuffleEnabledFlow.first()
            if (isPersistent) {
                // If persistent shuffle is on, read the last used shuffle state (On/Off)
                val savedShuffle = userPreferencesRepository.isShuffleOnFlow.first()
                // Update the UI state so the shuffle button reflects the saved setting immediately
                playbackStateHolder.updateStablePlayerState { it.copy(isShuffleEnabled = savedShuffle) }
            }
        }

        // launchColorSchemeProcessor() - Handled by ThemeStateHolder and on-demand calls

        loadPersistedDailyMix()
        loadSearchHistory()

        viewModelScope.launch {
            isSyncingStateFlow.collect { isSyncing ->
                val oldSyncingLibraryState = _playerUiState.value.isSyncingLibrary
                _playerUiState.update { it.copy(isSyncingLibrary = isSyncing) }

                if (oldSyncingLibraryState && !isSyncing) {
                    Log.i("PlayerViewModel", "Sync completed. Calling resetAndLoadInitialData from isSyncingStateFlow observer.")
                    resetAndLoadInitialData("isSyncingStateFlow observer")
                }
            }
        }

        viewModelScope.launch {
            if (!isSyncingStateFlow.value && !_isInitialDataLoaded.value && libraryStateHolder.allSongs.value.isEmpty()) {
                Log.i("PlayerViewModel", "Initial check: Sync not active and initial data not loaded. Calling resetAndLoadInitialData.")
                resetAndLoadInitialData("Initial Check")
            }
        }

        mediaControllerFuture.addListener({
            try {
                mediaController = mediaControllerFuture.get()
                Log.w("PixelPlay_Debug", "=== MediaController CONNECTED, calling setupMediaControllerListeners ===")
                // Pass controller to PlaybackStateHolder
                playbackStateHolder.setMediaController(mediaController)
                _isMediaControllerReady.value = true


                setupMediaControllerListeners()
                Log.w("PixelPlay_Debug", "=== setupMediaControllerListeners DONE ===")
                flushPendingRepeatMode()
                syncShuffleStateWithSession(playbackStateHolder.stablePlayerState.value.isShuffleEnabled)
                // 同步倍速到 MediaSession
                val currentSpeed = _playbackSpeed.value
                if (currentSpeed != 1f) {
                    setPlaybackSpeed(currentSpeed)
                }
                // Execute any pending action that was queued while the controller was connecting
                pendingPlaybackAction?.invoke()
                pendingPlaybackAction = null
            } catch (e: Exception) {
                _playerUiState.update { it.copy(isLoadingInitialSongs = false, isLoadingLibraryCategories = false) }
                Log.e("PlayerViewModel", "Error setting up MediaController", e)
                Log.w("PixelPlay_Debug", "=== MediaController FAILED: ${e.message} ===")
            }
        }, ContextCompat.getMainExecutor(context))


        // Start Cast discovery
        castStateHolder.startDiscovery()

        // Observe selection for HTTP server management
        viewModelScope.launch {
            castStateHolder.selectedRoute.collect { route ->
                if (route != null && !route.isDefault && route.supportsControlCategory(MediaControlIntent.CATEGORY_REMOTE_PLAYBACK)) {
                    castTransferStateHolder.primeHttpServerStart()
                } else if (route?.isDefault == true) {
                    val hasActiveRemoteSession = (if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null)?.remoteMediaClient != null ||
                            castStateHolder.isRemotePlaybackActive.value ||
                            castStateHolder.isCastConnecting.value
                    if (hasActiveRemoteSession) {
                        return@collect
                    }
                    context.stopService(Intent(context, MediaFileHttpServerService::class.java))
                }
            }
        }

        // Initialize connectivity monitoring (WiFi/Bluetooth)
        connectivityStateHolder.initialize()

        // Initialize sleep timer state holder
        sleepTimerStateHolder.initialize(
            scope = viewModelScope,
            toastEmitter = { msg -> _toastEvents.emit(msg) },
            mediaControllerProvider = { mediaController },
            currentSongIdProvider = { stablePlayerState.map { it.currentSong?.id }.stateIn(viewModelScope, SharingStarted.Eagerly, null) },
            songTitleResolver = { songId -> libraryStateHolder.allSongsById.value[songId]?.title ?: "Unknown" }
        )

        // Initialize SearchStateHolder
        searchStateHolder.initialize(viewModelScope)

        // Collect SearchStateHolder flows
        viewModelScope.launch {
            combine(
                searchStateHolder.searchResults,
                searchStateHolder.selectedSearchFilter,
                searchStateHolder.searchHistory,
            ) { results, filter, history ->
                Triple(results, filter, history)
            }.collect { (results, filter, history) ->
                _playerUiState.update {
                    it.copy(
                        searchResults = results,
                        selectedSearchFilter = filter,
                        searchHistory = history,
                    )
                }
            }
        }

        // Initialize AiStateHolder
        aiStateHolder.initialize(
            scope = viewModelScope,
            allSongsProvider = { musicRepository.getAllSongsOnce() },
            favoriteSongIdsProvider = { favoriteSongIds.value },
            toastEmitter = { msg -> viewModelScope.launch { _toastEvents.emit(msg) } },
            playSongsCallback = { songs, startSong, queueName -> playSongs(songs, startSong, queueName) },
            openPlayerSheetCallback = { _isSheetVisible.value = true }
        )

        // Collect AiStateHolder flows
        viewModelScope.launch {
            combine(
                aiStateHolder.showAiPlaylistSheet,
                aiStateHolder.isGeneratingAiPlaylist,
                aiStateHolder.aiStatus,
                aiStateHolder.aiError,
                aiStateHolder.isGeneratingMetadata,
            ) { show, generating, status, error, generatingMetadata ->
                AiUiSnapshot(
                    showAiPlaylistSheet = show,
                    isGeneratingAiPlaylist = generating,
                    aiStatus = status,
                    aiError = error,
                    isGeneratingAiMetadata = generatingMetadata
                )
            }.collect { snapshot ->
                _playerUiState.update {
                    it.copy(isGeneratingAiMetadata = snapshot.isGeneratingAiMetadata)
                }
            }
        }

        // Initialize LibraryStateHolder
        libraryStateHolder.initialize(viewModelScope)

        // Sync library folders and loading states
        viewModelScope.launch {
            combine(
                libraryStateHolder.musicFolders,
                libraryStateHolder.isLoadingLibrary,
                libraryStateHolder.isLoadingCategories,
            ) { folders, loadingLibrary, loadingCategories ->
                Triple(folders, loadingLibrary, loadingCategories)
            }.collect { (folders, loadingLibrary, loadingCategories) ->
                _playerUiState.update {
                    it.copy(
                        musicFolders = folders,
                        isLoadingInitialSongs = loadingLibrary,
                        isLoadingLibraryCategories = loadingCategories,
                    )
                }
            }
        }

        // Sync sort options and storage filter
        viewModelScope.launch {
            combine(
                libraryStateHolder.currentSongSortOption,
                libraryStateHolder.currentAlbumSortOption,
                libraryStateHolder.currentArtistSortOption,
                libraryStateHolder.currentFolderSortOption,
                libraryStateHolder.currentFavoriteSortOption,
            ) { songSort, albumSort, artistSort, folderSort, favoriteSort ->
                SortOptionsSnapshot(songSort, albumSort, artistSort, folderSort, favoriteSort)
            }.collect { snapshot ->
                _playerUiState.update {
                    it.copy(
                        currentSongSortOption = snapshot.songSort,
                        currentAlbumSortOption = snapshot.albumSort,
                        currentArtistSortOption = snapshot.artistSort,
                        currentFolderSortOption = snapshot.folderSort,
                        currentFavoriteSortOption = snapshot.favoriteSort,
                    )
                }
            }
        }
        viewModelScope.launch {
            libraryStateHolder.currentStorageFilter.collect { filter ->
                _playerUiState.update { it.copy(currentStorageFilter = filter) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.hideLocalMediaFlow.collect { hide ->
                _playerUiState.update { it.copy(hideLocalMedia = hide) }
            }
        }


        castTransferStateHolder.initialize(
            scope = viewModelScope,
            getCurrentQueue = { _playerUiState.value.currentPlaybackQueue },
            updateQueue = { newQueue ->
                _playerUiState.update {
                    it.copy(currentPlaybackQueue = newQueue.toPlaybackQueue())
                }
            },
            getSongsByIdMap = { libraryStateHolder.allSongsById.value },
            onTransferBackComplete = { startProgressUpdates() },
            onSheetVisible = { _isSheetVisible.value = true },
            onDisconnect = { disconnect() },
            onCastError = { message ->
                viewModelScope.launch { _toastEvents.emit(message) }
            },
            onSongChanged = { uriString ->
                castSongUiSyncJob?.cancel()
                castSongUiSyncJob = viewModelScope.launch {
                    delay(220)
                    val currentSongId = stablePlayerState.value.currentSong?.id
                    if (currentSongId != null && currentSongId == lastCastSongUiSyncedId) {
                        return@launch
                    }
                    loadLyricsForCurrentSong()
                    uriString?.toUri()?.let { uri ->
                        themeStateHolder.extractAndGenerateColorScheme(uri, uriString)
                    }
                    if (currentSongId != null) {
                        lastCastSongUiSyncedId = currentSongId
                    }
                }
            }
        )



        viewModelScope.launch {
            // Repeat preference is only a startup restore value.
            // Keeping a live collector here creates a feedback path:
            // player -> DataStore -> collector -> player, which can cause
            // repeat mode oscillation if a transient player state is persisted.
            val savedRepeatMode = userPreferencesRepository.repeatModeFlow.first()
            applyPreferredRepeatMode(savedRepeatMode)
        }

        viewModelScope.launch {
            stablePlayerState
                .map { it.isShuffleEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    syncShuffleStateWithSession(enabled)
                }
        }

        // Auto-hide undo bar when a new song starts playing
        playlistDismissUndoStateHolder.observeUndoStateAgainstPlayback(
            scope = viewModelScope,
            currentSongIdFlow = stablePlayerState.map { it.currentSong?.id },
            getUiState = { _playerUiState.value },
            onHideDismissUndoBar = { hideDismissUndoBar() }
        )

        // ─── 漫游模式 VIP 歌曲：先跳过，后台取链接，等合适时机再插入 ──────
        // 原始逻辑（保留 30 秒试听然后切换）会造成：VIP歌曲→30秒→下一曲→又跳回VIP歌曲，
        // 播放节奏被来回打断。新逻辑：
        //   1) 当检测到当前歌曲是 VIP 试听（时长 ~30 秒），立即 skipToNext 跳过去；
        //   2) 后台继续用 lx 引擎取完整播放链接；
        //   3) 取到后，把它插入到 "当前歌曲之后 / 下一首" 的位置，
        //      并在当前歌曲播放完成后无缝续播它；
        //   4) 若 lx 引擎也拿不到，则永久放弃该歌曲。
        //
        // 为了避免重复处理：roamingVipSongHandledIds 记一次，
        // 已加入等待队列的：vipPendingFullUrls 记 songId -> fullUrl。
        viewModelScope.launch {
            stablePlayerState
                .distinctUntilChanged { old, new ->
                    old.currentSong?.id == new.currentSong?.id &&
                        old.totalDuration == new.totalDuration
                }
                .collect { state ->
                    val song = state.currentSong ?: return@collect
                    val mediaId = song.id
                    if (!mediaId.startsWith("roaming_")) return@collect
                    if (song.neteaseId == null) return@collect

                    val reportedDuration = state.totalDuration
                    if (reportedDuration <= 0L) return@collect
                    val hintDuration = song.duration.coerceAtLeast(0L)
                    val isVipPreview = reportedDuration in 20000L..40000L &&
                        hintDuration > reportedDuration * 2

                    if (!isVipPreview) return@collect

                    synchronized(roamingVipSongHandledIds) {
                        if (mediaId in roamingVipSongHandledIds) return@collect
                        if (mediaId in roamingVipSongInProgressIds) return@collect
                        roamingVipSongInProgressIds.add(mediaId)
                    }

                    Timber.d(
                        "RoamingVIP: detected 30s preview for '$mediaId' " +
                            "(reported=${reportedDuration}ms, hint=${hintDuration}ms), skipping"
                    )

                    // ① 在主线程读取当前 player 状态（只读），并立刻在主线程触发 skipToNext
                    val controller = mediaController ?: dualPlayerEngine.masterPlayer
                    val vipIndex = controller.currentMediaItemIndex
                    val totalCount = controller.mediaItemCount
                    val onlyOne = totalCount <= 1
                    // ⚠️ Media3 要求所有 player 调用在主线程，这里用 Handler.post 确保；
                    //    同时 launch { ... } 也是为了把"跳过"和"后台取链接"解耦，
                    //    避免因为 seekToNext 自身的异步特性阻塞当前协程。
                    val mainHandler = Handler(Looper.getMainLooper())
                    if (!onlyOne) {
                        mainHandler.post {
                            runCatching {
                                val c = mediaController ?: dualPlayerEngine.masterPlayer
                                if (c.currentMediaItemIndex == vipIndex) {
                                    c.seekToNextMediaItem()
                                }
                            }
                        }
                    }

                    // ② 后台异步获取完整播放链接（IO 线程，不碰 player）
                    val lxUrl: String? = try {
                        withContext(Dispatchers.IO) {
                            val songIdStr = song.neteaseId.toString()
                            val songTitle = song.title
                            val songArtist = song.displayArtist
                            val songAlbum = song.album
                            val songCover = song.albumArtUriString
                            val songInfo = mapOf<String, Any?>(
                                "id" to songIdStr,
                                "vid" to songIdStr,
                                "songmid" to songIdStr,
                                "hash" to songIdStr,
                                "name" to songTitle,
                                "singer" to songArtist,
                                "artists" to songArtist,
                                "album" to songAlbum,
                                "albumName" to songAlbum,
                                "duration" to hintDuration,
                                "pic" to songCover,
                                "cover" to songCover
                            )
                            lxJsEngine.getPlayUrl("wy", songInfo, preferredLxQuality())
                                ?: lxJsEngine.getPlayUrl("wy", songInfo, "320k")
                                ?: lxJsEngine.getPlayUrl("wy", songInfo, "128k")
                        }
                    } catch (t: Throwable) {
                        Timber.w(t, "RoamingVIP: lxJsEngine.getPlayUrl failed for '$mediaId'")
                        null
                    }

                    synchronized(roamingVipSongHandledIds) {
                        roamingVipSongInProgressIds.remove(mediaId)
                        roamingVipSongHandledIds.add(mediaId)
                    }

                    if (lxUrl.isNullOrBlank()) {
                        Timber.w("RoamingVIP: lxJsEngine returned null for '$mediaId', giving up")
                        return@collect
                    }

                    Timber.d("RoamingVIP: resolved full URL for '$mediaId' -> ${lxUrl.take(60)}…")

                    // ③ 构造完整播放链接的 Song / MediaItem（纯数据，线程安全）
                    val updatedSong = song.copy(path = lxUrl, contentUriString = lxUrl)
                    val newMediaItem =
                        com.theveloper.pixelplay.utils.MediaItemBuilder.build(updatedSong)

                    // ④ 在主线程做队列修改（插入/替换），确保 player 调用都在主线程
                    mainHandler.post {
                        runCatching {
                            val c = mediaController ?: dualPlayerEngine.masterPlayer
                            val currentIdx = c.currentMediaItemIndex
                            val mediaItemCountNow = c.mediaItemCount

                            // 边界：VIP 歌曲是队列中唯一一首 → 原地替换并重播
                            if (onlyOne) {
                                val replaced = vipIndex.coerceAtLeast(0)
                                    .coerceAtMost(mediaItemCountNow - 1)
                                if (replaced in 0 until mediaItemCountNow) {
                                    c.replaceMediaItem(replaced, newMediaItem)
                                } else {
                                    c.addMediaItem(0, newMediaItem)
                                }
                                c.seekTo(0, 0L)
                                c.prepare()
                                c.play()

                                Timber.d(
                                    "RoamingVIP: replaced the only queue item '$mediaId' " +
                                        "at index=0 and resumed playback from 0"
                                )

                                viewModelScope.launch(Dispatchers.Main) {
                                    playbackStateHolder.updateStablePlayerState { s ->
                                        if (s.currentSong?.id == mediaId) {
                                            s.copy(currentSong = updatedSong)
                                        } else s
                                    }
                                    val queueSnapshot0 = _playerUiState.value.currentPlaybackQueue
                                    if (queueSnapshot0.isNotEmpty()) {
                                        val updatedQueue0 = queueSnapshot0.map { q ->
                                            if (q.id == mediaId) updatedSong else q
                                        }
                                        _playerUiState.update {
                                            it.copy(currentPlaybackQueue = updatedQueue0.toPlaybackQueue())
                                        }
                                    }
                                }
                                return@runCatching
                            }

                            // 常规：vipSong 之前已被跳过 → 插到"当前正在播放的这首之后"
                            val insertionIndex =
                                if (vipIndex in 0 until mediaItemCountNow && currentIdx >= vipIndex) {
                                    (currentIdx + 1).coerceAtLeast(vipIndex)
                                } else {
                                    vipIndex.coerceAtLeast(0).coerceAtMost(mediaItemCountNow)
                                }

                            if (vipIndex in 0 until mediaItemCountNow &&
                                c.getMediaItemAt(vipIndex).mediaId == mediaId
                            ) {
                                c.removeMediaItem(vipIndex)
                            }

                            val countAfterRemove = c.mediaItemCount
                            val realInsertIndex = insertionIndex
                                .coerceAtMost(countAfterRemove)
                                .coerceAtLeast(0)
                            c.addMediaItem(realInsertIndex, newMediaItem)

                            Timber.d(
                                "RoamingVIP: queued '$mediaId' at index=$realInsertIndex " +
                                    "(original=$vipIndex, current=$currentIdx, total=${c.mediaItemCount})"
                            )

                            // 同步 UI 状态
                            viewModelScope.launch(Dispatchers.Main) {
                                val queueSnapshot = _playerUiState.value.currentPlaybackQueue
                                if (queueSnapshot.isNotEmpty()) {
                                    val updatedQueue = queueSnapshot.toMutableList()
                                    val removeAt = updatedQueue.indexOfFirst { it.id == mediaId }
                                    if (removeAt in updatedQueue.indices) updatedQueue.removeAt(removeAt)
                                    val insertAt = realInsertIndex.coerceAtMost(updatedQueue.size)
                                    updatedQueue.add(insertAt, updatedSong)
                                    _playerUiState.update {
                                        it.copy(currentPlaybackQueue = updatedQueue.toPlaybackQueue())
                                    }
                                }
                            }

                            if (c.playbackState == Player.STATE_IDLE ||
                                c.playbackState == Player.STATE_ENDED
                            ) {
                                val targetIdx =
                                    realInsertIndex.coerceAtMost(c.mediaItemCount - 1)
                                c.seekToDefaultPosition(targetIdx)
                                c.prepare()
                                c.play()
                            }
                        }.onFailure { t ->
                            Timber.w(t, "RoamingVIP: insert full-url failed for '$mediaId'")
                        }
                    }
                }
        }

        Trace.endSection() // End PlayerViewModel.init
    }

    fun onMainActivityStart() {
        Trace.beginSection("PlayerViewModel.onMainActivityStart")
        try {
            preloadThemesAndInitialData()
            checkAndUpdateDailyMixIfNeeded()
        } finally {
            Trace.endSection()
        }
    }


    private fun checkAndUpdateDailyMixIfNeeded() {
        // Delegate to DailyMixStateHolder
        dailyMixStateHolder.checkAndUpdateIfNeeded(
            favoriteSongIdsFlow = favoriteSongIds
        )
    }

    private fun preloadThemesAndInitialData() {
        Trace.beginSection("PlayerViewModel.preloadThemesAndInitialData")
        try {
            viewModelScope.launch {
                _isInitialThemePreloadComplete.value = false
                if (isSyncingStateFlow.value && !_isInitialDataLoaded.value) {
                    // Sync is active - defer to sync completion handler
                } else if (!_isInitialDataLoaded.value && libraryStateHolder.allSongs.value.isEmpty()) {
                    resetAndLoadInitialData("preloadThemesAndInitialData")
                }
                _isInitialThemePreloadComplete.value = true
            }
        } finally {
            Trace.endSection()
        }
    }

    private fun loadInitialLibraryDataParallel() {
        // 冷启动优化：媒体库(歌曲/专辑/艺术家/文件夹)的全量加载不在首屏渲染期间执行，
        // 避免与首屏布局、MediaStore 扫描、播放器初始化同时争抢 CPU，导致每次打开软件卡顿。
        // updateDailyMix 等不依赖这些 collector 的逻辑仍即时执行，不影响功能。
        // 原先是固定延时 350ms —— 正好落在品牌启动动画中间；现在等启动动画播完（闸门）再加载。
        viewModelScope.launch {
            startupGate.await()
            libraryStateHolder.loadSongsFromRepository()
            libraryStateHolder.loadAlbumsFromRepository()
            libraryStateHolder.loadArtistsFromRepository()
            libraryStateHolder.loadFoldersFromRepository()
        }
    }

    private fun resetAndLoadInitialData(caller: String = "Unknown") {
        Trace.beginSection("PlayerViewModel.resetAndLoadInitialData")
        try {
            Log.d("PlayerViewModel", "resetAndLoadInitialData called by $caller")
            loadInitialLibraryDataParallel()
            updateDailyMix()
        } finally {
            Trace.endSection()
        }
    }

    fun loadSongsIfNeeded() = libraryStateHolder.loadSongsIfNeeded()
    fun loadAlbumsIfNeeded() = libraryStateHolder.loadAlbumsIfNeeded()
    fun loadArtistsIfNeeded() = libraryStateHolder.loadArtistsIfNeeded()
    fun loadFoldersFromRepository() = libraryStateHolder.loadFoldersFromRepository()

    fun setStorageFilter(filter: com.theveloper.pixelplay.data.model.StorageFilter) {
        libraryStateHolder.setStorageFilter(filter)
    }

    fun setPlaylistPickerStorageFilter(filter: com.theveloper.pixelplay.data.model.StorageFilter) {
        _playlistPickerStorageFilter.value = filter
    }

    fun setHideLocalMedia(hide: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setHideLocalMedia(hide)
            libraryStateHolder.refreshActiveStorageFilter()
        }
    }

    fun toggleStorageFilter() {
        val current = _playerUiState.value.currentStorageFilter
        val next = when (current) {
            com.theveloper.pixelplay.data.model.StorageFilter.ALL -> com.theveloper.pixelplay.data.model.StorageFilter.ONLINE
            com.theveloper.pixelplay.data.model.StorageFilter.ONLINE -> com.theveloper.pixelplay.data.model.StorageFilter.OFFLINE
            com.theveloper.pixelplay.data.model.StorageFilter.OFFLINE -> com.theveloper.pixelplay.data.model.StorageFilter.ALL
        }
        setStorageFilter(next)
    }

    /**
     * ⚡ 主页「最多播放」卡片：按歌曲 id 直接播放（先查库再播）。
     */
    fun playSongById(songId: String) {
        viewModelScope.launch {
            val song = runCatching { musicRepository.getSong(songId).first() }.getOrNull() ?: return@launch
            showAndPlaySong(
                song = song,
                contextSongs = listOf(song),
                queueName = "Most listened",
                isVoluntaryPlay = true
            )
        }
    }

    /** ⚡ 主页「最多播放」卡片：按专辑名解析 id 后回调（用于跳转专辑页）。 */
    fun resolveAlbumIdByName(albumName: String, onResolved: (Long) -> Unit) {
        viewModelScope.launch {
            runCatching { musicRepository.getAlbumIdByName(albumName) }.getOrNull()?.let(onResolved)
        }
    }

    /**
     * AI 聊天里的专辑点击：先按专辑名查本地库，查不到再用网易云歌曲 id 反查真实专辑 id。
     *
     * 聊天消息带的是 `LxSongInfo`，只有 `albumName` 字符串、没有 `albumId`，
     * 所以在线歌曲只能走这条「本地名 → 在线 id」的链，否则点专辑必然落空。
     *
     * @param neteaseSongId 网易云歌曲 id（非网易云来源传 null）
     * @param onResolved 解析出的专辑 id；彻底查不到回 null，由调用方提示「未找到专辑」
     */
    fun resolveChatAlbumId(
        albumName: String,
        neteaseSongId: Long?,
        onResolved: (Long?) -> Unit
    ) {
        viewModelScope.launch {
            val local = if (albumName.isBlank()) null else {
                runCatching { musicRepository.getAlbumIdByName(albumName) }.getOrNull()
            }
            if (local != null && local > 0L) {
                onResolved(local)
                return@launch
            }
            val remote = neteaseSongId
                ?.takeIf { it > 0L }
                ?.let { id -> runCatching { neteaseSongInfoRepository.load(id)?.album?.id }.getOrNull() }
            onResolved(remote?.takeIf { it > 0L })
        }
    }

    /** ⚡ 主页「最多播放」卡片：按歌手名解析 id 后回调（用于跳转歌手页）。 */
    fun resolveArtistIdByName(artistName: String, onResolved: (Long) -> Unit) {
        viewModelScope.launch {
            runCatching { musicRepository.getArtistIdByName(artistName) }.getOrNull()?.let(onResolved)
        }
    }

    fun showAndPlaySong(
        song: Song,
        contextSongs: List<Song>,
        queueName: String = "Current Context",
        isVoluntaryPlay: Boolean = true,
        cancelPendingQueueBuild: Boolean = true,
        playlistId: String? = null,
        indexInQueue: Int? = null,
        source: PlaybackQueueSource? = null,
        startUnshuffled: Boolean = false
    ) {
        // 广播电台（含收藏中持久化的电台）：实时流无法进普通队列，直接走 playUrl。
        // 漫游歌曲（id 以 roaming_ 开头）是普通歌曲，不走此分支，避免误判为电台播放器。
        if (song.isRadioStation && !song.id.startsWith("roaming_")) {
            playUrl(
                url = song.contentUriString,
                title = song.title,
                artist = song.artist,
                cover = song.albumArtUriString.orEmpty(),
                songId = song.id,
                mimeType = song.mimeType
            )
            return
        }
        if (cancelPendingQueueBuild) {
            cancelPendingFullQueuePlayback()
        }
        val playbackContext =
            if (contextSongs.any { it.id == song.id }) contextSongs else listOf(song)
        val castSession = (if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null)
        if (castSession != null && castSession.remoteMediaClient != null) {
            val remoteMediaClient = castSession.remoteMediaClient!!
            val mediaStatus = remoteMediaClient.mediaStatus
            val desiredQueue = playbackContext
            val lastRemoteQueue = castTransferStateHolder.lastRemoteQueue
            val contextMatchesRemoteSnapshot = lastRemoteQueue.matchesSongOrder(desiredQueue)
            val targetIndexInDesiredQueue = desiredQueue.indexOfFirst { it.id == song.id }

            val currentRemoteId = mediaStatus
                ?.let { status ->
                    status.getQueueItemById(status.getCurrentItemId())
                        ?.customData?.optString("songId")
                        ?.takeIf { it.isNotBlank() }
                } ?: castTransferStateHolder.lastRemoteSongId

            val itemIdFromStatus = mediaStatus
                ?.queueItems
                ?.firstOrNull { it.customData?.optString("songId") == song.id }
                ?.itemId

            val targetItemId = itemIdFromStatus?.takeIf { it > 0 }
            val canJumpInCurrentRemoteQueue = contextMatchesRemoteSnapshot && targetIndexInDesiredQueue >= 0 && targetItemId != null

            when {
                canJumpInCurrentRemoteQueue -> {
                    // Same queue context: jump directly for immediate, deterministic song changes.
                    remoteQueueLoadJob?.cancel()
                    castTransferStateHolder.markPendingRemoteSong(song)
                    val itemId = requireNotNull(targetItemId)
                    castStateHolder.castPlayer?.jumpToItem(itemId, 0L)
                }
                contextMatchesRemoteSnapshot && currentRemoteId == song.id -> {
                    // Already on target.
                    remoteQueueLoadJob?.cancel()
                    castTransferStateHolder.markPendingRemoteSong(song)
                }
                else -> {
                    // Queue context changed: perform a single remote queue load.
                    remoteQueueLoadJob?.cancel()
                    remoteQueueLoadJob = viewModelScope.launch {
                        val hydratedQueue = hydrateSongsIfNeeded(desiredQueue)
                        if (hydratedQueue.isEmpty()) return@launch
                        val hydratedStartSong =
                            hydratedQueue.firstOrNull { it.id == song.id } ?: hydratedQueue.first()
                        val loaded = castTransferStateHolder.playRemoteQueue(
                            songsToPlay = hydratedQueue,
                            startSong = hydratedStartSong,
                            isShuffleEnabled = playbackStateHolder.stablePlayerState.value.isShuffleEnabled
                        )
                        if (!loaded) {
                            Timber.tag(CAST_LOG_TAG).w(
                                "Failed to load requested remote queue (songId=%s size=%d).",
                                song.id,
                                desiredQueue.size
                            )
                        }
                    }
                }
            }

            if (isVoluntaryPlay) {
                incrementSongScore(song)
                if (playlistId != null && queueName != "None") {
                    appShortcutManager.updateLastPlaylistShortcut(playlistId, queueName)
                }
            }
            return
        }    // Local playback logic
        val controller = mediaController
        val currentQueue = _playerUiState.value.currentPlaybackQueue
        val songIndexInQueue = indexInQueue ?: currentQueue.indexOfFirst { it.id == song.id }
        val queueMatchesContext = currentQueue.matchesSongOrder(playbackContext)
        val reusableTargetIndex = if (
            controller != null &&
            controller.isConnected &&
            !dualPlayerEngine.isTransitionRunning() &&
            songIndexInQueue != -1 &&
            queueMatchesContext
        ) {
            controller.resolveReusablePlaybackTargetIndex(
                songIndexInQueue = songIndexInQueue,
                songId = song.id,
                isExplicitQueueTarget = indexInQueue != null
            )
        } else {
            null
        }

        if (controller != null && reusableTargetIndex != null) {
            cancelPendingDirectPlaybackBuild()
            queueStateHolder.updateQueueOrigin { QueueOrigin(queueName, source) }
            playLoadedControllerItem(controller, reusableTargetIndex)
            if (isVoluntaryPlay) {
                incrementSongScore(song)
                if (playlistId != null && queueName != "None") {
                    appShortcutManager.updateLastPlaylistShortcut(playlistId, queueName)
                }
            }
        } else {
            if (isVoluntaryPlay) incrementSongScore(song)
            playSongs(
                playbackContext, song, queueName, playlistId,
                source = source,
                startUnshuffled = startUnshuffled,
                startIndex = indexInQueue
            )
        }
        resetPredictiveBackState()
    }

    fun showAndPlaySong(song: Song) {
        Log.d("ShuffleDebug", "showAndPlaySong (single song overload) called for '${song.title}'")
        val castSession = (if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null)
        val contextSongs = if (castSession != null && castSession.remoteMediaClient != null) {
            libraryStateHolder.allSongs.value.takeIf { songs ->
                songs.isNotEmpty() && songs.any { it.id == song.id }
            } ?: listOf(song)
        } else {
            listOf(song)
        }
        showAndPlaySong(song, contextSongs, "Library")
    }

    private fun List<Song>.matchesSongOrder(contextSongs: List<Song>): Boolean {
        if (size != contextSongs.size) return false
        return indices.all { this[it].id == contextSongs[it].id }
    }

    private fun MediaController.resolveReusablePlaybackTargetIndex(
        songIndexInQueue: Int,
        songId: String,
        isExplicitQueueTarget: Boolean = false
    ): Int? {
        if (!isExplicitQueueTarget) {
            currentMediaItem?.takeIf { it.mediaId == songId }?.let {
                return currentMediaItemIndex.takeIf { index -> index != C.INDEX_UNSET } ?: 0
            }
        }

        if (songIndexInQueue !in 0 until mediaItemCount) return null

        val mediaIdAtTarget = runCatching { getMediaItemAt(songIndexInQueue).mediaId }.getOrNull()
        return songIndexInQueue.takeIf { mediaIdAtTarget == songId }
    }

    private fun playLoadedControllerItem(controller: MediaController, targetIndex: Int) {
        val shouldSeekToStart =
            controller.currentMediaItemIndex != targetIndex ||
                controller.playbackState == Player.STATE_ENDED

        if (shouldSeekToStart) {
            controller.seekTo(targetIndex, 0L)
        }
        if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
            controller.prepare()
        }
        controller.play()
    }

    private fun Song.requiresHydration(): Boolean {
        return contentUriString.isBlank()
    }

    private suspend fun hydrateSongsIfNeeded(songs: List<Song>): List<Song> {
        if (songs.isEmpty() || songs.none { it.requiresHydration() }) return songs
        val hydratedSongs = getSongsByIdsChunked(songs.map { it.id })
        if (hydratedSongs.isEmpty()) return songs
        val hydratedById = hydratedSongs.associateBy { it.id }
        return songs.mapNotNull { original ->
            hydratedById[original.id] ?: original.takeIf { !original.requiresHydration() }
        }
    }

    fun playAlbum(album: Album) =
        queueStateHolder.playAlbum(album, playbackSourceCallbacks())

    fun playArtist(artist: Artist) =
        queueStateHolder.playArtist(artist, playbackSourceCallbacks())

    fun removeSongFromQueue(songId: String) {
        queueUndoStateHolder.removeSongFromQueue(
            scope = viewModelScope,
            mediaController = mediaController,
            songId = songId,
            getUiState = { _playerUiState.value },
            updateUiState = { mutation -> _playerUiState.update(mutation) }
        )
    }

    fun undoRemoveSongFromQueue() {
        queueUndoStateHolder.undoRemoveSongFromQueue(
            mediaController = mediaController,
            getUiState = { _playerUiState.value },
            updateUiState = { mutation -> _playerUiState.update(mutation) }
        )
    }

    fun hideQueueItemUndoBar() {
        queueUndoStateHolder.hideQueueItemUndoBar { mutation ->
            _playerUiState.update(mutation)
        }
    }

    fun reorderQueueItem(fromIndex: Int, toIndex: Int) {
        mediaController?.let { controller ->
            if (fromIndex >= 0 && fromIndex < controller.mediaItemCount &&
                toIndex >= 0 && toIndex < controller.mediaItemCount) {
                val currentIndexBeforeMove = controller.currentMediaItemIndex
                    .takeIf { it != C.INDEX_UNSET }
                    ?: playbackStateHolder.stablePlayerState.value.currentMediaItemIndex
                val updatedCurrentIndex = moveQueueIndex(currentIndexBeforeMove, fromIndex, toIndex)

                // Move the item in the MediaController's timeline.
                // This is the source of truth for playback.
                controller.moveMediaItem(fromIndex, toIndex)

                // Optimistically mirror the committed move in UI state. The drag preview stays
                // local while dragging, so this single state update does not add per-frame work.
                _playerUiState.update { state ->
                    val updatedQueue = state.currentPlaybackQueue.moveSong(fromIndex, toIndex)
                    if (updatedQueue === state.currentPlaybackQueue) {
                        state
                    } else {
                        state.copy(currentPlaybackQueue = updatedQueue)
                    }
                }

                playbackStateHolder.updateStablePlayerState { state ->
                    if (updatedCurrentIndex == C.INDEX_UNSET ||
                        state.currentMediaItemIndex == updatedCurrentIndex
                    ) {
                        state
                    } else {
                        state.copy(currentMediaItemIndex = updatedCurrentIndex)
                    }
                }
            }
        }
    }

    fun togglePlayerSheetState(resetPredictiveState: Boolean = true) {
        _sheetState.value = if (_sheetState.value == PlayerSheetState.COLLAPSED) {
            PlayerSheetState.EXPANDED
        } else {
            PlayerSheetState.COLLAPSED
        }
        if (resetPredictiveState) {
            resetPredictiveBackState()
        }
    }

    fun expandPlayerSheet(resetPredictiveState: Boolean = true) {
        _sheetState.value = PlayerSheetState.EXPANDED
        if (resetPredictiveState) {
            resetPredictiveBackState()
        }
    }

    fun collapsePlayerSheet(resetPredictiveState: Boolean = true) {
        _sheetState.value = PlayerSheetState.COLLAPSED
        if (resetPredictiveState) {
            resetPredictiveBackState()
        }
    }

    /**
     * 从歌曲对象跳转专辑：网易云在线歌曲的 `albumId` 是本地/占位 id，
     * 必须先用歌曲详情接口解析出真正的网易云专辑 id，否则会显示「未找到专辑」。
     */
    fun triggerAlbumNavigationFromPlayer(song: Song) {
        val neteaseSongId = song.neteaseId
            ?.takeIf { it > 0L }
            ?: if (song.contentUriString.startsWith("netease://")) {
                song.contentUriString.removePrefix("netease://")
                    .substringBefore('/')
                    .toLongOrNull()
                    ?.takeIf { it > 0L }
            } else if (song.contentUriString.startsWith("cloud://lx/")) {
                runCatching {
                    val tail = song.contentUriString.removePrefix("cloud://lx/")
                    val json = org.json.JSONObject(java.net.URLDecoder.decode(tail, "UTF-8"))
                    val source = json.optString("source")
                    if (source.isBlank() || source.equals("wy", ignoreCase = true)) {
                        json.optString("id").toLongOrNull()?.takeIf { it > 0L }
                    } else {
                        null
                    }
                }.getOrNull()
            } else {
                null
            }

        if (neteaseSongId == null) {
            triggerAlbumNavigationFromPlayer(song.albumId)
            return
        }

        viewModelScope.launch {
            val albumId = runCatching {
                neteaseSongInfoRepository.load(neteaseSongId)?.album?.id
            }.getOrNull()
            if (albumId != null && albumId > 0L) {
                triggerAlbumNavigationFromPlayer(albumId)
            } else {
                sendToast(context.getString(R.string.album_not_found))
            }
        }
    }

    fun triggerAlbumNavigationFromPlayer(albumId: Long) {
        if (albumId == -1L) {
            Log.d("AlbumDebug", "triggerAlbumNavigationFromPlayer ignored invalid albumId=$albumId")
            return
        }

        val existingJob = albumNavigationJob
        if (existingJob != null && existingJob.isActive) {
            Log.d("AlbumDebug", "triggerAlbumNavigationFromPlayer ignored; navigation already in progress for albumId=$albumId")
            return
        }

        albumNavigationJob?.cancel()
        albumNavigationJob = viewModelScope.launch {
            val currentSong = playbackStateHolder.stablePlayerState.value.currentSong
            Log.d(
                "AlbumDebug",
                "triggerAlbumNavigationFromPlayer: albumId=$albumId, songId=${currentSong?.id}, title=${currentSong?.title}"
            )
            collapsePlayerSheet()

            withTimeoutOrNull(900) {
                awaitSheetState(PlayerSheetState.COLLAPSED)
                awaitPlayerCollapse()
            }

            _albumNavigationRequests.emit(albumId)
        }
    }

    /**
     * 从播放器点击歌手触发导航。
     * @param artistId 本地/数据库歌手 ID（非网易云歌曲用）
     * @param songNeteaseId 网易云歌曲 ID（非空时走网易云艺人主页导航）
     * @param neteaseArtistId 点击的具体网易云歌手 ID（多位歌手时，点击哪个就进哪个的主页；
     *                        为空或 <=0 时回退到按歌曲详情解析）
     * @param neteaseArtistIndex 点击歌手在网易云返回歌手列表中的下标。统一媒体库歌曲的歌手
     *                           ID 是名字 hash（负数），用它从歌曲详情真实 artistIds 里取对应 ID，
     *                           避免"第二歌手永远跳到第一歌手"。
     */
    /** 请求打开「设置 → 账户」页（未登录时的一起听等入口用）。 */
    fun requestOpenAccountSettings() {
        _accountSettingsRequests.tryEmit(Unit)
    }

    fun triggerArtistNavigationFromPlayer(
        artistId: Long,
        songNeteaseId: Long? = null,
        neteaseArtistId: Long? = null,
        neteaseArtistIndex: Int? = null
    ) {
        if (artistId == 0L && songNeteaseId == null) {
            Log.d("ArtistDebug", "triggerArtistNavigationFromPlayer ignored invalid artistId=$artistId songNeteaseId=$songNeteaseId")
            return
        }

        val existingJob = artistNavigationJob
        if (existingJob != null && existingJob.isActive) {
            Log.d("ArtistDebug", "triggerArtistNavigationFromPlayer ignored; navigation already in progress for artistId=$artistId")
            return
        }

        artistNavigationJob?.cancel()
        artistNavigationJob = viewModelScope.launch {
            val currentSong = playbackStateHolder.stablePlayerState.value.currentSong

            if (songNeteaseId != null && songNeteaseId > 0L) {
                // 多歌手时优先使用点击的具体歌手 ID，避免总是跳到主歌手主页
                val artistIdFromNetease = if (neteaseArtistId != null && neteaseArtistId > 0L) {
                    neteaseArtistId
                } else {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        try {
                            // 统一媒体库歌曲歌手 ID 是名字 hash（<=0）：按点击下标从歌曲详情
                            // 的真实 artistIds 中取对应歌手，而不是只查主歌手。
                            if (neteaseArtistIndex != null && neteaseArtistIndex >= 0) {
                                val ids = personalFmApi.fetchNeteaseArtistIds(songNeteaseId, neteaseCookie)
                                    .getOrNull().orEmpty()
                                ids.getOrNull(neteaseArtistIndex)?.takeIf { it > 0L }
                            } else {
                                val result = personalFmApi.fetchNeteaseArtistId(songNeteaseId, neteaseCookie)
                                result.getOrNull()
                            }
                        } catch (t: Throwable) {
                            Timber.e(t, "ArtistDebug: fetchNeteaseArtistId failed for songId=$songNeteaseId")
                            null
                        }
                    }
                }
                if (artistIdFromNetease != null && artistIdFromNetease > 0L) {
                    Log.d(
                        "ArtistDebug",
                        "triggerArtistNavigationFromPlayer: netease artistId=$artistIdFromNetease, songId=${currentSong?.id}, title=${currentSong?.title}"
                    )
                    collapsePlayerSheet()
                    withTimeoutOrNull(900) {
                        awaitSheetState(PlayerSheetState.COLLAPSED)
                        awaitPlayerCollapse()
                    }
                    _neteaseArtistNavigationRequests.emit(artistIdFromNetease)
                    return@launch
                } else {
                    Log.d("ArtistDebug", "triggerArtistNavigationFromPlayer: fetchNeteaseArtistId returned no id, falling back to local")
                }
            }

            var resolvedId = artistId
            if (resolvedId == -1L && currentSong != null) {
                val idFromName = musicRepository.getArtistIdByName(currentSong.artist)
                if (idFromName != null) {
                    resolvedId = idFromName
                }
            }

            if (resolvedId == 0L || resolvedId == -1L) {
                Log.d("ArtistDebug", "triggerArtistNavigationFromPlayer: could not resolve artistId for name=${currentSong?.artist}")
                return@launch
            }

            Log.d(
                "ArtistDebug",
                "triggerArtistNavigationFromPlayer: artistId=$resolvedId, songId=${currentSong?.id}, title=${currentSong?.title}"
            )
            collapsePlayerSheet()

            withTimeoutOrNull(900) {
                awaitSheetState(PlayerSheetState.COLLAPSED)
                awaitPlayerCollapse()
            }

            _artistNavigationRequests.emit(resolvedId)
        }
    }

    /** 按艺人名字查数据库艺人 ID（本地多艺人拆分出名字但没有 ID 时使用）。 */
    suspend fun resolveLocalArtistIdByName(name: String): Long? =
        withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                musicRepository.getArtistIdByName(name)
            } catch (t: Throwable) {
                Timber.e(t, "resolveLocalArtistIdByName failed: $name")
                null
            }
        }

    suspend fun awaitSheetState(target: PlayerSheetState) {
        sheetState.first { it == target }
    }

    suspend fun awaitPlayerCollapse(threshold: Float = 0.1f, timeoutMillis: Long = 800L) {
        withTimeoutOrNull(timeoutMillis) {
            snapshotFlow { playerContentExpansionFraction.value }
                .first { it <= threshold }
        }
    }

    private fun resolveSongFromMediaItem(
        mediaItem: MediaItem,
        allSongsById: Map<String, Song>? = null
    ): Song? {
        val resolvedSong =
            allSongsById?.get(mediaItem.mediaId)
                ?: libraryStateHolder.allSongsById.value[mediaItem.mediaId]
                ?: _playerUiState.value.currentPlaybackQueue.find { it.id == mediaItem.mediaId }
                ?: mediaMapper.resolveSongFromMediaItem(mediaItem)

        return resolvedSong?.let { normalizeArtworkAndMergeNeteaseInfo(it, mediaItem) }
    }

    /**
     * Merges netease-specific info from MediaItem extras into the resolved song.
     * The MediaItem may carry EXTERNAL_EXTRA_NETEASE_ID and EXTERNAL_EXTRA_CONTENT_URI
     * set by MediaItemBuilder, but library lookups can return songs that lost this info
     * (e.g., stored with a non-"netease://" contentUri). Preserving this info ensures
     * lyrics can be fetched through the correct API.
     */
    private fun normalizeArtworkAndMergeNeteaseInfo(song: Song, mediaItem: MediaItem): Song {
        val extras = mediaItem.mediaMetadata.extras
        val mediaItemNeteaseId = extras
            ?.getLong(MediaItemBuilder.EXTERNAL_EXTRA_NETEASE_ID, -1L)
            ?.takeIf { it > 0L }
        val mediaItemContentUri = extras
            ?.getString(MediaItemBuilder.EXTERNAL_EXTRA_CONTENT_URI)
            ?.takeIf { it.isNotBlank() }

        // Prefer netease:// contentUri and neteaseId from MediaItem extras when the
        // resolved song doesn't already have them (e.g., came from a library lookup
        // with a different stored contentUri).
        val mergedNeteaseId = song.neteaseId
            ?: mediaItemNeteaseId
        val mergedContentUri = if (mediaItemContentUri != null &&
            mediaItemContentUri.startsWith("netease://", ignoreCase = true) &&
            !song.contentUriString.startsWith("netease://", ignoreCase = true)) {
            mediaItemContentUri
        } else {
            song.contentUriString
        }

        val partlyMerged = if (mergedNeteaseId != song.neteaseId ||
            mergedContentUri != song.contentUriString) {
            song.copy(neteaseId = mergedNeteaseId, contentUriString = mergedContentUri)
        } else song

        // Then apply artwork normalization (which also uses MediaItem.extras).
        val metadataArtwork =
            mediaItem.mediaMetadata.artworkUri?.toString()?.takeIf { it.isNotBlank() }
                ?: extras?.getString(MediaItemBuilder.EXTERNAL_EXTRA_ALBUM_ART)
                    ?.takeIf { it.isNotBlank() }

        return when {
            metadataArtwork == null && partlyMerged.albumArtUriString != null ->
                partlyMerged.copy(albumArtUriString = null)
            metadataArtwork != null && partlyMerged.albumArtUriString != metadataArtwork ->
                partlyMerged.copy(albumArtUriString = metadataArtwork)
            else -> partlyMerged
        }
    }

    private var lastQueueUpdateRequestId = 0L
    private var lastQueueSignature: QueueTimelineSignature? = null
    private var lastQueueUpdateJob: Job? = null

    private fun updateCurrentPlaybackQueueFromPlayer(playerCtrl: MediaController?) {
        val currentMediaController = playerCtrl ?: mediaController ?: return
        val requestId = ++lastQueueUpdateRequestId
        lastQueueUpdateJob?.cancel()
        lastQueueUpdateJob = viewModelScope.launch {
            // Debounce slightly to handle rapid-fire timeline events
            delay(100)
            
            val isWindowed = dualPlayerEngine.isUsingWindowedQueue()
            val mediaItems = if (isWindowed) {
                dualPlayerEngine.getFullQueue()
            } else {
                val timeline = currentMediaController.currentTimeline
                val windowCount = timeline.windowCount
                val list = ArrayList<MediaItem>(windowCount)
                val window = Timeline.Window()
                for (i in 0 until windowCount) {
                    list.add(timeline.getWindow(i, window).mediaItem)
                }
                list
            }

            val count = mediaItems.size
            if (count == 0) {
                if (requestId != lastQueueUpdateRequestId) return@launch
                val emptySignature = QueueTimelineSignature(
                    count = 0,
                    orderHash = 0L,
                    firstMediaId = null,
                    lastMediaId = null
                )
                if (lastQueueSignature != emptySignature) {
                    lastQueueSignature = emptySignature
                    _playerUiState.update { it.copy(currentPlaybackQueue = persistentListOf()) }
                }
                return@launch
            }

            var orderHash = 1125899906842597L
            var firstMediaId: String? = null
            var lastMediaId: String? = null

            for (i in 0 until count) {
                val mediaItem = mediaItems[i]
                val mediaId = mediaItem.mediaId
                if (i == 0) firstMediaId = mediaId
                if (i == count - 1) lastMediaId = mediaId
                orderHash = (orderHash * 31) + mediaId.hashCode()
                if (i % 500 == 0) kotlinx.coroutines.yield()
            }

            val signature = QueueTimelineSignature(
                count = count,
                orderHash = orderHash,
                firstMediaId = firstMediaId,
                lastMediaId = lastMediaId
            )
            if (requestId != lastQueueUpdateRequestId) return@launch
            if (signature == lastQueueSignature) return@launch

            val allSongsById = libraryStateHolder.allSongsById.value
            
            val queue = withContext(Dispatchers.Default) {
                mediaItems.mapNotNull { mediaItem ->
                    resolveSongFromMediaItem(mediaItem, allSongsById)
                }
            }

            if (requestId != lastQueueUpdateRequestId) return@launch

            lastQueueSignature = signature
            _playerUiState.update { it.copy(currentPlaybackQueue = queue.toPlaybackQueue()) }
            if (queue.isNotEmpty()) {
                _isSheetVisible.value = true
            }
        }
    }

    private fun applyPreferredRepeatMode(@Player.RepeatMode mode: Int) {
        playbackStateHolder.updateStablePlayerState { it.copy(repeatMode = mode) }

        val castSession = (if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null)
        if (castSession != null && castSession.remoteMediaClient != null) {
            pendingRepeatMode = mode
            return
        }

        val controller = mediaController
        if (controller == null) {
            pendingRepeatMode = mode
            return
        }

        if (controller.repeatMode != mode) {
            controller.repeatMode = mode
        }
        pendingRepeatMode = null
    }

    private fun flushPendingRepeatMode() {
        pendingRepeatMode?.let { applyPreferredRepeatMode(it) }
    }

    private fun resetPlaybackAudioMetadata() {
        metadataProbeJob?.cancel()
        metadataProbeJob = null
        metadataProbeMediaId = null
        // 保留已确定的音质标签：IDLE/空队列时 currentSong 仍保留在界面上，
        // 标签应跨元数据重置与 UI 重组存活，避免打开歌词/切界面后标签消失。
        _playbackAudioMetadata.value = PlaybackAudioMetadata(
            displayLabel = _playbackAudioMetadata.value.displayLabel
        )
    }

    private fun preparePlaybackAudioMetadataForMedia(mediaId: String?) {
        metadataProbeJob?.cancel()
        metadataProbeJob = null
        metadataProbeMediaId = null
        // 用歌曲自身已知的真实格式预填（本地文件由 MediaStore 扫描提供 FLAC/WAV/APE 等 MIME），
        // 避免播放开始瞬间 ExoPlayer 尚未就绪时出现"猜测的 MP3"标签一闪而过。
        // 注意：只在歌曲明确是高保真格式时才预填；在线歌曲（如漫游/每日推荐）Song.mimeType
        // 写死为 audio/mpeg，忽略预填，交给 ExoPlayer/probe 探测真实格式。
        val currentSong = playbackStateHolder.stablePlayerState.value.currentSong
        val knownHiFiMime = currentSong?.mimeType?.takeIf { mime ->
            mime.contains("flac", ignoreCase = true) || mime.contains("wav", ignoreCase = true) ||
                mime.contains("ape", ignoreCase = true) || mime.contains("ogg", ignoreCase = true) ||
                mime.contains("aac", ignoreCase = true) || mime.contains("opus", ignoreCase = true) ||
                mime.contains("m4a", ignoreCase = true) || mime.contains("alac", ignoreCase = true) ||
                mime.contains("dsf", ignoreCase = true) || mime.contains("dff", ignoreCase = true) ||
                mime.contains("dsd", ignoreCase = true)
        }
        val prev = _playbackAudioMetadata.value
        _playbackAudioMetadata.value = PlaybackAudioMetadata(
            mediaId = mediaId,
            mimeType = knownHiFiMime,
            bitrate = if (knownHiFiMime != null) currentSong?.bitrate?.takeIf { it > 0 } else null,
            sampleRate = if (knownHiFiMime != null) currentSong?.sampleRate?.takeIf { it > 0 } else null,
            bitDepth = if (knownHiFiMime != null) currentSong?.let { songBitDepthOf(it) } else null,
            // 同一首歌（URL 刷新/播放重试等重复 prepare）保留已确定的标签，避免标签断链消失；
            // 真正切歌时 mediaId 变化，清空旧标签防止串歌。
            displayLabel = if (prev.mediaId == mediaId) prev.displayLabel else null
        )
    }

    /** 从歌曲对象推断位深：按常见无损编码兜底，高采样率视为 Hi-Res 常见 24bit。 */
    private fun songBitDepthOf(song: Song): Int? = when {
        song.mimeType?.contains("dsd", ignoreCase = true) == true ||
            song.mimeType?.contains("dsf", ignoreCase = true) == true ||
            song.mimeType?.contains("dff", ignoreCase = true) == true -> 32
        song.sampleRate != null && song.sampleRate > 48_000 -> 24
        song.mimeType?.contains("flac", ignoreCase = true) == true ||
            song.mimeType?.contains("wav", ignoreCase = true) == true ||
            song.mimeType?.contains("alac", ignoreCase = true) == true -> 16
        else -> null
    }

    private fun extractBitDepthFromPcmEncoding(pcmEncoding: Int): Int? {
        return when (pcmEncoding) {
            C.ENCODING_PCM_8BIT -> 8
            C.ENCODING_PCM_16BIT -> 16
            C.ENCODING_PCM_24BIT -> 24
            C.ENCODING_PCM_32BIT -> 32
            C.ENCODING_PCM_FLOAT -> 32
            else -> null
        }
    }

    /**
     * 由 mimeType/码率/采样率构建音质标签，与 FullPlayerContent.formatAudioMetaLabel 保持一致。
     */
    private fun buildPlaybackMetaLabel(mimeType: String?, bitrate: Int?, sampleRate: Int?): String? {
        val formatLabel = com.theveloper.pixelplay.utils.AudioMetaUtils.mimeTypeToFormat(mimeType)
            .takeIf { it != "-" }
            ?.uppercase(Locale.getDefault())
        val parts = buildList {
            sampleRate?.takeIf { it > 0 }?.let {
                add(String.format(Locale.US, "%.1f kHz", it / 1000.0))
            }
            bitrate?.takeIf { it > 0 }?.let { bitrateValue ->
                val kbpsLabel = "${bitrateValue / 1000} kbps"
                if (formatLabel != null) {
                    add("$kbpsLabel \u2022 $formatLabel")
                } else {
                    add(kbpsLabel)
                }
            } ?: formatLabel?.let { add(it) }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" \u2022 ")
    }

    /**
     * 按"不降级"规则决定最终展示的音质标签：
     * 带码率/采样率的完整标签一旦出现即固定；不完整标签只在尚无标签时使用，
     * 避免探针完成前的过渡标签（如裸 "MP3"）覆盖已确定的完整标签。
     */
    private fun decidePlaybackMetaDisplayLabel(
        rawLabel: String?,
        metadata: PlaybackAudioMetadata,
        previousLabel: String?
    ): String? = when {
        rawLabel.isNullOrBlank() -> previousLabel
        // ⚡ 格式回退保护：新标签来自 MP3 猜测（mimeType=audio/mpeg）而此前已确定
        // 更高保真格式（FLAC/WAV/APE 等，标签中含非 MP3 格式名）时，不降级覆盖。
        metadata.mimeType?.contains("mpeg", ignoreCase = true) == true &&
            !previousLabel.isNullOrBlank() &&
            !previousLabel.contains("MP3", ignoreCase = true) &&
            Regex("[A-Z]{2,}").containsMatchIn(previousLabel) -> previousLabel
        metadata.bitrate != null || metadata.sampleRate != null -> rawLabel
        previousLabel == null -> rawLabel
        else -> previousLabel
    }

    private fun refreshPlaybackAudioMetadata(player: Player, tracks: Tracks = player.currentTracks) {
        runCatching {
            val mediaId = player.currentMediaItem?.mediaId
            if (mediaId == null) {
                resetPlaybackAudioMetadata()
                return@runCatching
            }

            val selectedAudioFormat = tracks.groups
                .asSequence()
                .filter { it.type == C.TRACK_TYPE_AUDIO }
                .flatMap { group ->
                    (0 until group.length)
                        .asSequence()
                        .filter { index -> group.isTrackSelected(index) }
                        .map { index -> group.getTrackFormat(index) }
                }
                .firstOrNull()

            // 解码器输出的当前音频格式：MP3 等网络流在 tracks 里可能缺 bitrate/sampleRate，
            // 从解码输出回退补全，保证音质标签始终有采样率/位深
            val decoderFormat = runCatching { (player as? ExoPlayer)?.audioFormat }.getOrNull()

            val current = _playbackAudioMetadata.value.takeIf { it.mediaId == mediaId }
            val metadata = PlaybackAudioMetadata(
                mediaId = mediaId,
                mimeType = selectedAudioFormat?.sampleMimeType
                    ?: selectedAudioFormat?.containerMimeType
                    ?: current?.mimeType,
                bitrate = selectedAudioFormat?.bitrate?.takeIf { it > 0 }
                    ?: current?.bitrate,
                sampleRate = selectedAudioFormat?.sampleRate?.takeIf { it > 0 }
                    ?: decoderFormat?.sampleRate?.takeIf { it > 0 }
                    ?: current?.sampleRate,
                channelCount = selectedAudioFormat?.channelCount?.takeIf { it > 0 }
                    ?: decoderFormat?.channelCount?.takeIf { it > 0 }
                    ?: current?.channelCount,
                bitDepth = selectedAudioFormat?.pcmEncoding?.let(::extractBitDepthFromPcmEncoding)
                    ?: decoderFormat?.pcmEncoding?.let(::extractBitDepthFromPcmEncoding)
                    ?: current?.bitDepth
            )

            // 计算并持久化音质标签（"不降级"规则），跨 UI 重组存活
            val resolvedMetadata = metadata.copy(
                displayLabel = decidePlaybackMetaDisplayLabel(
                    rawLabel = buildPlaybackMetaLabel(metadata.mimeType, metadata.bitrate, metadata.sampleRate),
                    metadata = metadata,
                    previousLabel = current?.displayLabel
                )
            )

            _playbackAudioMetadata.value = resolvedMetadata
            maybeProbeMissingPlaybackAudioMetadata(player, resolvedMetadata)
        }.onFailure { throwable ->
            Timber.w(throwable, "Failed to refresh playback audio metadata")
        }
    }

    private fun maybeProbeMissingPlaybackAudioMetadata(
        player: Player,
        metadata: PlaybackAudioMetadata
    ) {
        val shouldProbe = metadata.mimeType.isNullOrBlank() || metadata.bitrate == null || metadata.sampleRate == null
        if (!shouldProbe) return

        val mediaItem = player.currentMediaItem ?: return
        val mediaId = mediaItem.mediaId
        val rawUri = mediaItem.localConfiguration?.uri ?: return
        val scheme = rawUri.scheme?.lowercase()

        // Soulseek 流：格式/码率已由搜索结果经 playUrl 写进 Song，无需探测；
        // 而且 MediaMetadataRetriever + 流头解析会对刚起步的 P2P 传输再开两条连接抢带宽。
        if (SoulseekStreamProxy.isSoulseekUrl(rawUri.toString())) return

        if (metadataProbeMediaId == mediaId && metadataProbeJob?.isActive == true) return

        metadataProbeJob?.cancel()
        metadataProbeMediaId = mediaId
        // 时长需在主线程读取（Player 只能在主线程访问），供"总大小÷时长"估算码率
        val durationMs = runCatching { player.duration }.getOrDefault(0L).takeIf { it > 0 }
        metadataProbeJob = viewModelScope.launch(Dispatchers.IO) {
            // mediaItem 的 URI 是 netease:// 等自定义 scheme，MediaMetadataRetriever 和
            // 流头解析都打不到真实流。从 DualPlayerEngine 缓存取已解析的真实 http(s) URL；
            // 播放刚开始时可能还没解析完成，等待重试。本地文件直接交给 MediaMetadataRetriever。
            val isCloudScheme = scheme in setOf(
                "netease", "cloud", "qqmusic", "navidrome", "jellyfin", "gdrive", "telegram", "bilibili"
            )
            var uri = rawUri
            if (isCloudScheme) {
                var resolved: android.net.Uri? = null
                repeat(3) {
                    resolved = dualPlayerEngine.getResolvedStreamUri(rawUri)
                    if (resolved != null) return@repeat
                    delay(1000)
                }
                if (resolved == null && scheme == "netease") {
                    // 播放链路缓存里没有（如进程重启后队列尚未加载），直接走落雪取新链接探测
                    resolved = resolveFreshNeteaseUriForProbe(rawUri)
                }
                uri = resolved ?: return@launch
            }

            // 1) MediaMetadataRetriever 探测（本地/网络均可）
            var probedMetadata = runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val mimeType = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                        ?.takeIf { it.isNotBlank() }
                        ?: context.contentResolver.getType(uri)
                    val bitrate = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
                    val sampleRate = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                            ?.toIntOrNull()
                            ?.takeIf { it > 0 }
                    } else null
                    PlaybackAudioMetadata(
                        mediaId = mediaId,
                        mimeType = mimeType,
                        bitrate = bitrate,
                        sampleRate = sampleRate
                    )
                } finally {
                    retriever.release()
                }
            }.getOrNull()

            // 2) 网络流兜底：一次 Range 请求解析 MP3 帧头（精确码率/采样率），
            //    无 MP3 帧时用 Content-Range 总大小÷时长估算码率（FLAC/WAV 等同样适用）
            if ((probedMetadata?.bitrate == null || probedMetadata?.sampleRate == null) &&
                probedMetadata?.mimeType?.contains("mpeg", ignoreCase = true) != false
            ) {
                val info = probeStreamInfo(uri)
                if (info != null) {
                    val fallbackBitrate = info.bitrate ?: durationMs?.let { dur ->
                        info.totalBytes?.takeIf { it > 0 }?.let { size ->
                            (size * 8_000L / dur).toInt().takeIf { it > 0 }
                        }
                    }
                    val fallbackSampleRate = info.sampleRate
                    if (fallbackBitrate != null || fallbackSampleRate != null || info.mimeType != null) {
                        probedMetadata = probedMetadata?.copy(
                            mimeType = probedMetadata.mimeType ?: info.mimeType,
                            bitrate = probedMetadata.bitrate ?: fallbackBitrate,
                            sampleRate = probedMetadata.sampleRate ?: fallbackSampleRate
                        ) ?: PlaybackAudioMetadata(
                            mediaId = mediaId,
                            mimeType = info.mimeType,
                            bitrate = fallbackBitrate,
                            sampleRate = fallbackSampleRate
                        )
                    }
                }
            }
            if (probedMetadata == null) return@launch

            _playbackAudioMetadata.update { current ->
                val isSameMediaItem = current.mediaId == mediaId
                if (!isSameMediaItem) return@update current
                val merged = current.copy(
                    mimeType = current.mimeType ?: probedMetadata.mimeType,
                    bitrate = current.bitrate ?: probedMetadata.bitrate,
                    sampleRate = current.sampleRate ?: probedMetadata.sampleRate
                )
                // 探针补全后重新计算音质标签（完整标签即可覆盖过渡标签）
                merged.copy(
                    displayLabel = decidePlaybackMetaDisplayLabel(
                        rawLabel = buildPlaybackMetaLabel(merged.mimeType, merged.bitrate, merged.sampleRate),
                        metadata = merged,
                        previousLabel = current.displayLabel
                    )
                )
            }
        }
    }

    /**
     * 播放链路 resolvedUriCache 为空时（进程重启/暂停未加载等），直接用落雪引擎
     * 按音质链取一条新播放链接供探测，保证音质标签在重开播放器后也能拿到采样率/码率。
     */
    private suspend fun resolveFreshNeteaseUriForProbe(rawUri: android.net.Uri): android.net.Uri? {
        val idStr = rawUri.host
            ?: rawUri.toString().removePrefix("netease://").substringBefore('?')
        val numericId = idStr.toLongOrNull() ?: return null
        return try {
            val songMap = mapOf<String, Any?>(
                "id" to idStr,
                "vid" to idStr,
                "songmid" to idStr,
                "hash" to idStr,
                "source" to "wy"
            )
            val quality = preferredLxQuality()
            val chain = when (quality) {
                "24bit" -> listOf("24bit", "flac", "320k", "128k")
                "flac" -> listOf("flac", "24bit", "320k", "128k")
                "320k" -> listOf("320k", "128k")
                "128k" -> listOf("128k")
                else -> listOf(quality, "320k", "128k")
            }
            var url: String? = null
            for (q in chain) {
                if (!url.isNullOrBlank()) break
                url = lxJsEngine.getPlayUrl("wy", songMap, q)
            }
            url?.takeIf { it.startsWith("http") }?.let { android.net.Uri.parse(it) }
        } catch (t: Throwable) {
            Timber.w(t, "resolveFreshNeteaseUriForProbe 失败")
            null
        }
    }

    /** 单次流探测结果：MP3 帧头精确码率/采样率 + Content-Range 总大小 + 魔数嗅探 mimeType */
    private class StreamProbeInfo(
        val mimeType: String?,
        val totalBytes: Long?,
        val bitrate: Int?,
        val sampleRate: Int?
    )

    /**
     * 抓取网络流头部（Range 请求前 4KB），解析 MP3 帧同步字拿精确码率/采样率；
     * 同时从 Content-Range 头部拿流总大小（供总大小÷时长估算码率），并嗅探容器魔数。
     * 返回 null 仅表示网络请求失败；拿不到 MP3 帧时 bitrate/sampleRate 为 null 但 totalBytes 有效。
     */
    private fun probeStreamInfo(uri: android.net.Uri): StreamProbeInfo? {
        return try {
            val scheme = uri.scheme
            if (scheme != "http" && scheme != "https") return null
            val conn = (java.net.URL(uri.toString()).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("Range", "bytes=0-4095")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                setRequestProperty("Referer", "https://music.163.com/")
                setRequestProperty("Accept", "*/*")
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            var totalBytes: Long? = null
            if (code == 206) {
                // Content-Range: bytes 0-4095/12345678 → 总大小（未知时为 *）
                conn.getHeaderField("Content-Range")?.let { cr ->
                    val slash = cr.lastIndexOf('/')
                    if (slash >= 0) {
                        totalBytes = cr.substring(slash + 1).trim().toLongOrNull()?.takeIf { it > 0 }
                    }
                }
            } else if (code == 200) {
                conn.getHeaderField("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }?.let {
                    totalBytes = it
                }
            }
            val head = if (code == 200 || code == 206) {
                ByteArray(4096).let { buf ->
                    var total = 0
                    try {
                        conn.inputStream.use { ins ->
                            while (total < buf.size) {
                                val n = ins.read(buf, total, buf.size - total)
                                if (n < 0) break
                                total += n
                            }
                        }
                    } catch (_: Throwable) {}
                    buf.copyOf(total)
                }
            } else {
                null
            }
            conn.disconnect()
            if (head == null || head.size < 4) {
                return StreamProbeInfo(null, totalBytes, null, null)
            }

            val sniffedMime = when {
                (head[0].toInt() and 0xFF) == 0x66 && (head[1].toInt() and 0xFF) == 0x4C &&
                    (head[2].toInt() and 0xFF) == 0x61 && (head[3].toInt() and 0xFF) == 0x43 -> "audio/flac"
                (head[0].toInt() and 0xFF) == 0x52 && (head[1].toInt() and 0xFF) == 0x49 &&
                    (head[2].toInt() and 0xFF) == 0x46 && (head[3].toInt() and 0xFF) == 0x46 -> "audio/wav"
                head.size >= 4 && (head[0].toInt() and 0xFF) == 0x4F && (head[1].toInt() and 0xFF) == 0x67 &&
                    (head[2].toInt() and 0xFF) == 0x67 && (head[3].toInt() and 0xFF) == 0x53 -> "audio/ogg"
                head.size >= 4 && (head[0].toInt() and 0xFF) == 0x1A && (head[1].toInt() and 0xFF) == 0x45 &&
                    (head[2].toInt() and 0xFF) == 0xDF && (head[3].toInt() and 0xFF) == 0xA3 -> "video/x-matroska"
                else -> null
            }

            // ⚡ 高保真格式一旦被精确识别，直接返回，不再做 MP3 帧扫描。
            // FLAC/WAV/Ogg 等二进制数据中可能包含看似 MP3 帧头的伪同步字（FF Ex），
            // 若继续扫描会把真实格式误判为 MP3，导致音质标签闪成 MP3。
            if (sniffedMime != null) {
                return StreamProbeInfo(sniffedMime, totalBytes, null, null)
            }

            // 跳过 ID3v2 标签头（其内部数据可能包含伪帧同步字）
            var scanStart = 0
            if (head.size >= 10 && (head[0].toInt() and 0xFF) == 0x49 &&
                (head[1].toInt() and 0xFF) == 0x44 && (head[2].toInt() and 0xFF) == 0x33
            ) {
                val tagSize = ((head[6].toInt() and 0x7F) shl 21) or
                    ((head[7].toInt() and 0x7F) shl 14) or
                    ((head[8].toInt() and 0x7F) shl 7) or
                    (head[9].toInt() and 0x7F)
                scanStart = tagSize + 10
            }

            // MP3 帧头：FF Ex（sync）version(2b) layer(2b) 保护(1b) bitrateIdx(4b) sampleIdx(2b) ...
            for (i in scanStart until head.size - 4) {
                val b0 = head[i].toInt() and 0xFF
                val b1 = head[i + 1].toInt() and 0xFF
                if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) continue
                val version = (b1 ushr 3) and 0x03 // 3=MPEG1 2=MPEG2 0=MPEG2.5
                val layer = (b1 ushr 1) and 0x03    // 1=Layer III (MP3)
                val b2 = head[i + 2].toInt() and 0xFF
                val bitrateIdx = (b2 ushr 4) and 0x0F
                val sampleIdx = (b2 ushr 2) and 0x03
                if (version == 1 || layer != 1 || bitrateIdx == 0 || bitrateIdx == 15 || sampleIdx == 3) continue

                val kbpsTable = if (version == 3) {
                    intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
                } else {
                    intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
                }
                val rateTable = when (version) {
                    3 -> intArrayOf(44100, 48000, 32000)
                    2 -> intArrayOf(22050, 24000, 16000)
                    else -> intArrayOf(11025, 12000, 8000)
                }
                val bitrateKbps = kbpsTable[bitrateIdx]
                if (bitrateKbps <= 0) return StreamProbeInfo("audio/mpeg", totalBytes, null, null)
                Timber.d("probeStreamInfo: %d kbps @ %d Hz (totalBytes=%s)", bitrateKbps, rateTable[sampleIdx], totalBytes)
                return StreamProbeInfo("audio/mpeg", totalBytes, bitrateKbps * 1000, rateTable[sampleIdx])
            }
            StreamProbeInfo(sniffedMime, totalBytes, null, null)
        } catch (t: Throwable) {
            Timber.w(t, "probeStreamInfo 失败")
            null
        }
    }

    private fun isRemoteSessionControllingPlayback(): Boolean {
        val remoteClient = (if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null)?.remoteMediaClient
        return remoteClient != null &&
                (castStateHolder.isRemotePlaybackActive.value || castStateHolder.isCastConnecting.value)
    }

    private fun syncPlaybackPositionFromPlayer(
        mediaId: String?,
        reportedPositionMs: Long
    ): Long {
        playbackStateHolder.syncCurrentPositionFromPlayer(mediaId, reportedPositionMs)
        return playbackStateHolder.currentPosition.value
    }

    private fun syncDisplayedMediaItemIfChanged(player: Player, fromTransition: Boolean = false) {
        if (isRemoteSessionControllingPlayback()) return

        val mediaItem = player.currentMediaItem ?: return
        val currentSongId = playbackStateHolder.stablePlayerState.value.currentSong?.id
        val currentIndex = playbackStateHolder.stablePlayerState.value.currentMediaItemIndex
        val expectedIndex = if (dualPlayerEngine.isUsingWindowedQueue()) {
            dualPlayerEngine.getCurrentAbsoluteIndex()
        } else {
            player.currentMediaItemIndex
        }
        val caller = Exception().stackTrace.getOrNull(2)?.methodName ?: "unknown"

        // ⚡ 核心修复：切歌后 500ms 内，只有 onMediaItemTransition 触发的调用
        //   才允许更新 currentSong，其他监听器在此期间可能读到不一致的
        //   player.currentMediaItem，会导致 currentSong 在新旧之间回跳
        val nowMs = SystemClock.elapsedRealtime()
        val elapsedSinceTransition = nowMs - lastSongTransitionAtMs
        val isInTransitionLockout = lastSongTransitionAtMs > 0 && elapsedSinceTransition < songTransitionLockMs
        if (isInTransitionLockout && !fromTransition) {
            Log.w("PixelPlay_Debug", "[syncDisplayedMediaItemIfChanged] 被 $caller 调用: " +
                "⏭️  切歌锁定期内(${elapsedSinceTransition}ms)，忽略非 transition 调用，避免 currentSong 回跳")
            return
        }

        Log.w("PixelPlay_Debug", "[syncDisplayedMediaItemIfChanged] 被 $caller(从${if (fromTransition) "Transition" else "Other"} 调用: " +
            "currentSongId=${currentSongId?.take(8)}, mediaItem.mediaId=${mediaItem.mediaId.take(8)}, " +
            "currentIndex=$currentIndex, expectedIndex=$expectedIndex")
        // ⚡ 关键优化：如果 song id 和 index 都没变，直接 return，避免
        // 多次回调（onPlaybackStateChanged × onMediaMetadataChanged × onTimelineChanged）
        // 都来尝试更新 state —— 每次 update 即使值相同也会产生新对象导致 UI 重组
        if (currentSongId == mediaItem.mediaId && currentIndex == expectedIndex) {
            Log.w("PixelPlay_Debug", "  → ⏭️  songId 和 index 都没变，跳过 (避免重复重组)")
            return
        }

        val song = resolveSongFromMediaItem(mediaItem)

        // ⚡ 防闪烁：当 song 为 null 时不解更新 currentSong，
        // 避免 metadata 还没准备好时 UI 短暂消失
        if (song == null) {
            Log.w("PixelPlay_Debug", "  → ⏭️  song == null (metadata 未就绪)，跳过")
            return
        }

        Log.w("PixelPlay_Debug", "  → ✅ 准备更新 state: 新歌曲=${song.title.take(20)}, 旧=${playbackStateHolder.stablePlayerState.value.currentSong?.title?.take(20) ?: "null"}")

        playbackStateHolder.onPlaybackOccurrenceTransition(mediaItem.mediaId)
        preparePlaybackAudioMetadataForMedia(mediaItem.mediaId)
        transitionSchedulerJob?.cancel()
        lyricsStateHolder.cancelLoading()
        resetLyricsSearchState()

        val currentPosition = player.currentPosition.coerceAtLeast(0L)
        val resolvedDuration = playbackStateHolder.resolveDurationForPlaybackState(
            reportedDurationMs = player.duration,
            songDurationHintMs = song.duration.coerceAtLeast(0L),
            currentPositionMs = currentPosition
        )

        // ⚡ 使用 updateStablePlayerStateIfChanged：只有值真的变化才产生新 state，
        // 避免不必要的 UI 重组导致的闪烁
        playbackStateHolder.updateStablePlayerStateIfChanged { previous ->
            val songChanged = previous.currentSong?.id != song.id
            // 保留前一帧的 isPlaying / playWhenReady，避免 player 过渡期间
            // 短暂变 false 导致播放按钮和 sheet 闪一下。真正的播放状态
            // 由 setupPlaybackListeners 的 onIsPlayingChanged 负责更新。
            val safeIsPlaying = if (songChanged) previous.isPlaying else player.isPlaying
            val safePlayWhenReady = if (songChanged) previous.playWhenReady else player.playWhenReady
            previous.copy(
                currentSong = song,
                currentMediaItemIndex = expectedIndex,
                totalDuration = resolvedDuration,
                // 关键修复：歌曲变化时必须清空 lyrics，避免打开另一首歌时显示
                // 上一首歌的歌词。旧歌词的闪烁风险远小于显示错误歌词的问题。
                // loadLyricsForCurrentSong 随后会异步加载新歌词。
                lyrics = null,
                isLoadingLyrics = true,
                isPlaying = safeIsPlaying,
                playWhenReady = safePlayWhenReady
            )
        }
        syncPlaybackPositionFromPlayer(mediaItem.mediaId, currentPosition)

        // ⚡ 切歌必取色：不再要求 albumArtUri 必须变化。
        //   URI 相同（同封面专辑）时走缓存命中 + updateAlbumArtThemeState 同 URI 去重，
        //   几乎零成本且不触发重组；确保任何切歌路径（含快速连切/窗口队列/后台切歌）
        //   都进入取色链路，避免"切歌后根本不取色"。
        val newSongUri = song.albumArtUriString
        Log.w("PixelPlay_Debug", "  → 🎨 切歌必取色: newSongUri=${newSongUri?.take(20) ?: "null"}")
        viewModelScope.launch {
            val uri = newSongUri?.toUri()
            // ⚡ 关键修复：第二个参数必须是 newSongUri（当前歌曲 uri），不是 oldSongUri
            // extractAndGenerateColorScheme 内部会用它验证 "currentSongUriString == uriString"
            // 只有匹配才会设置 _currentAlbumArtColorSchemePair
            themeStateHolder.extractAndGenerateColorScheme(uri, newSongUri)
        }
        // ⚡ 无论 albumArtUri 是否变化都必须加载歌词，否则同一专辑的歌曲切歌后
        // isLoadingLyrics=true 但永远不会触发实际加载，导致歌词永远卡在加载状态
        Log.w("PixelPlay_Debug", "  → 📝 调用 loadLyricsForCurrentSong (切歌必加载)")
        loadLyricsForCurrentSong()

        viewModelScope.launch {
            pushAlbumArtToDotDevice(song)
        }
    }

    private suspend fun pushAlbumArtToDotDevice(song: Song) {
        try {
            val dotImageRepository = dotImageRepositoryProvider.get()
            if (!dotImageRepository.isDotConfigured()) return
            if (!dotImageRepository.isAutoPushEnabled()) return

            dotImageRepository.updateCredentials()
            
            val displayMode = dotImageRepository.getDisplayMode()
            val result = when (displayMode) {
                com.theveloper.pixelplay.data.dot.DotDisplayMode.NOW_PLAYING -> {
                    val progressPercent = if (song.duration > 0) {
                        (playbackStateHolder.currentPosition.value.toFloat() / song.duration.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val isPlaying = playbackStateHolder.stablePlayerState.value.isPlaying
                    dotImageRepository.pushNowPlayingToDot(song, progressPercent, isPlaying)
                }
                else -> dotImageRepository.pushStatsToDot(displayMode)
            }
            
            if (result.isSuccess) {
                Timber.d("DotImage: Data pushed successfully for mode: $displayMode")
            } else {
                Timber.w("DotImage: Failed to push data: ${result.exceptionOrNull()?.message}")
            }
        } catch (e: Exception) {
            Timber.e(e, "DotImage: Error pushing data")
        }
    }

    /**
     * Wires the [MediaController] into the ViewModel. Decomposed from a single
     * ~300-line block into a one-time state sync plus a set of focused, structured
     * sub-listener registrations so each playback concern reads in isolation:
     *  - [applyInitialControllerState]: snapshot the controller's current state on attach
     *  - [setupVolumeListeners]: track volume changes
     *  - [setupPlaybackListeners]: play/pause, playWhenReady, playback-state transitions
     *  - [setupTransitionListeners]: media-item and timeline transitions
     *  - [setupMetadataListeners]: tracks, metadata, shuffle and repeat mode
     */
    private fun setupMediaControllerListeners() {
        Trace.beginSection("PlayerViewModel.setupMediaControllerListeners")
        Log.w("PixelPlay_Debug", "=== setupMediaControllerListeners STARTED ===")
        val playerCtrl = mediaController ?: return Trace.endSection().also {
            Log.w("PixelPlay_Debug", "=== playerCtrl is NULL, returning early ===")
        }
        Log.w("PixelPlay_Debug", "  - applyInitialControllerState")
        applyInitialControllerState(playerCtrl)
        Log.w("PixelPlay_Debug", "  - clearMediaControllerPlaybackListeners")
        clearMediaControllerPlaybackListeners(playerCtrl)
        Log.w("PixelPlay_Debug", "  - setupVolumeListeners")
        setupVolumeListeners(playerCtrl)
        Log.w("PixelPlay_Debug", "  - setupPlaybackListeners")
        setupPlaybackListeners(playerCtrl)
        Log.w("PixelPlay_Debug", "  - setupTransitionListeners")
        setupTransitionListeners(playerCtrl)
        Log.w("PixelPlay_Debug", "  - setupMetadataListeners")
        setupMetadataListeners(playerCtrl)
        Log.w("PixelPlay_Debug", "=== setupMediaControllerListeners FINISHED ===")
        Trace.endSection()
    }

    /** Registers [listener] on [playerCtrl] and tracks it for later removal. */
    private fun registerMediaControllerListener(playerCtrl: MediaController, listener: Player.Listener) {
        mediaControllerPlaybackListeners.add(listener)
        playerCtrl.addListener(listener)
    }

    /** Removes and forgets every listener registered via [registerMediaControllerListener]. */
    private fun clearMediaControllerPlaybackListeners(controller: MediaController?) {
        mediaControllerPlaybackListeners.forEach { listener ->
            controller?.removeListener(listener)
        }
        mediaControllerPlaybackListeners.clear()
    }

    /** One-time snapshot of the controller's current state when it first attaches. */
    private fun applyInitialControllerState(playerCtrl: MediaController) {
        _trackVolume.value = playerCtrl.volume
        playbackStateHolder.updateStablePlayerState {
            it.copy(
                isShuffleEnabled = it.isShuffleEnabled,
                repeatMode = playerCtrl.repeatMode,
                isPlaying = playerCtrl.isPlaying,
                playWhenReady = playerCtrl.playWhenReady
            )
        }
        preparePlaybackAudioMetadataForMedia(playerCtrl.currentMediaItem?.mediaId)
        refreshPlaybackAudioMetadata(playerCtrl)

        updateCurrentPlaybackQueueFromPlayer(playerCtrl)

        // ─── 漫游模式恢复（App 重启后检测） ────────────────────────
        // 直接检查 MediaController 的 MediaItem，不依赖异步的队列更新
        val mediaItemCount = try {
            playerCtrl.currentTimeline.windowCount
        } catch (_: Exception) { 0 }
        var hasRoamingItems = false
        var firstRoamingMediaId: String? = null
        if (mediaItemCount > 0) {
            try {
                val timeline = playerCtrl.currentTimeline
                val window = Timeline.Window()
                for (i in 0 until minOf(mediaItemCount, 5)) {
                    val mediaId = timeline.getWindow(i, window).mediaItem.mediaId
                    if (mediaId.startsWith("roaming_")) {
                        hasRoamingItems = true
                        firstRoamingMediaId = mediaId
                        break
                    }
                }
            } catch (_: Exception) { }
        }
        if (hasRoamingItems) {
            Timber.d("RoamingRestore: detected roaming songs in MediaSession (first=$firstRoamingMediaId), _isRoamingMode=true")
            _isRoamingMode.value = true
        }

        playerCtrl.currentMediaItem?.let { mediaItem ->
            playbackStateHolder.ensureCurrentPlaybackOccurrence(mediaItem.mediaId)
            val song = resolveSongFromMediaItem(mediaItem)

            if (song != null) {
                val initialPosition = playerCtrl.currentPosition.coerceAtLeast(0L)
                val resolvedDuration = playbackStateHolder.resolveDurationForPlaybackState(
                    reportedDurationMs = playerCtrl.duration,
                    songDurationHintMs = song.duration.coerceAtLeast(0L),
                    currentPositionMs = initialPosition
                )
                playbackStateHolder.updateStablePlayerState {
                    it.copy(
                        currentSong = song,
                        totalDuration = resolvedDuration,
                        lyrics = null,
                        isLoadingLyrics = false
                    )
                }
                syncPlaybackPositionFromPlayer(mediaItem.mediaId, initialPosition)
                viewModelScope.launch {
                    val uri = song.albumArtUriString?.toUri()
                    // ⚡ 直接传 song.albumArtUriString 作为第二个参数，避免读取 state 的竞态条件
                    themeStateHolder.extractAndGenerateColorScheme(uri, song.albumArtUriString)
                }
                loadLyricsForCurrentSong()
                if (playerCtrl.isPlaying) {
                    _isSheetVisible.value = true
                    startProgressUpdates()
                }

                // 漫游歌曲：检查 VIP 预加载缓存，有则立即替换为完整 URL。
                // ⚡ 不再在此调用 refreshRoamingSongUrl 将 netease:// 替换为 HTTP 直链
                //    ——DualPlayerEngine 的 ResolvingDataSource 会在播放时自动解析 netease://，
                //    提前替换会导致 HTTP 直链过期后重播失败（"放着放着就没歌了"的根因）。
                if (song.id.startsWith("roaming_") && song.neteaseId != null) {
                    val currentIndex = mediaController?.currentMediaItemIndex
                        ?: playbackStateHolder.stablePlayerState.value.currentMediaItemIndex
                    if (currentIndex >= 0) {
                        applyPendingVipFullUrlIfAvailable(song.id, currentIndex)
                    }
                }
            } else {
                // ⚡ 核心修复：即使 resolveSongFromMediaItem 返回 null，也不要立即清空
                //    currentSong。我们保留播放状态（isPlaying / playWhenReady / position）
                //    并通过 MediaItem 的 mediaMetadata 提取一个最小可用的 Song 对象，
                //    等待库数据或异步解析完成后由 re-resolve 观察者补充完整信息。
                val fallbackTitle = mediaItem.mediaMetadata.title?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.unknown_song_title)
                val fallbackArtist = mediaItem.mediaMetadata.artist?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.unknown_artist)
                val fallbackSong = Song(
                    id = mediaItem.mediaId,
                    title = fallbackTitle,
                    artist = fallbackArtist,
                    artistId = -1L,
                    album = mediaItem.mediaMetadata.albumTitle?.toString()
                        ?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.unknown_album),
                    albumId = -1L,
                    path = "",
                    contentUriString = "unknown://${mediaItem.mediaId}",
                    albumArtUriString = mediaItem.mediaMetadata.artworkUri?.toString(),
                    duration = if (playerCtrl.duration > 0L) playerCtrl.duration else 0L,
                    dateAdded = System.currentTimeMillis(),
                    mimeType = null,
                    bitrate = null,
                    sampleRate = null,
                    neteaseId = null
                )
                val initialPosition = playerCtrl.currentPosition.coerceAtLeast(0L)
                playbackStateHolder.updateStablePlayerState {
                    it.copy(
                        currentSong = fallbackSong,
                        totalDuration = if (playerCtrl.duration > 0L) playerCtrl.duration else 0L,
                        isPlaying = playerCtrl.isPlaying,
                        playWhenReady = playerCtrl.playWhenReady,
                        lyrics = null,
                        isLoadingLyrics = false
                    )
                }
                syncPlaybackPositionFromPlayer(mediaItem.mediaId, initialPosition)
                val artwork = mediaItem.mediaMetadata.artworkUri?.toString()
                if (artwork != null) {
                    viewModelScope.launch {
                        themeStateHolder.extractAndGenerateColorScheme(artwork.toUri(), artwork)
                    }
                }
                if (playerCtrl.isPlaying) {
                    _isSheetVisible.value = true
                    startProgressUpdates()
                }
            }
        }
    }

    // ─── 漫游歌曲 URL 刷新 ────────────────────────────────────────
    // 尝试为漫游歌曲获取最新的播放 URL。成功后替换播放队列中对应
    // MediaItem，并更新 UI state 中的 Song 对象。失败时静默忽略
    // （当前 URL 可能仍然有效，或等到播放时再由错误处理逻辑介入）。
    private suspend fun preferredNeteaseQuality(): String = try {
        com.theveloper.pixelplay.data.preferences.MusicQualityCatalog
            .neteaseLevelFor(userPreferencesRepository.musicQualityValueFlow.first())
    } catch (_: Exception) {
        "exhigh"
    }

    /** 用户选择的音质（落雪 JS 引擎用值，如 24bit/flac/320k/128k/flac24bit），读取失败回退 320k */
    private suspend fun preferredLxQuality(): String = try {
        userPreferencesRepository.musicQualityValueFlow.first()
    } catch (_: Exception) {
        "320k"
    }

    private suspend fun refreshRoamingSongUrl(song: Song) {
        val neteaseId = song.neteaseId ?: return
        val currentIndex = mediaController?.currentMediaItemIndex
            ?: playbackStateHolder.stablePlayerState.value.currentMediaItemIndex
        if (currentIndex < 0) return

        val newUrl = try {
            // 网易云在线歌曲：落雪引擎优先（音质更高），官方 API 仅作兜底
            val lxUrl = try {
                lxJsEngine.ready()
                val songIdStr = neteaseId.toString()
                val songTitle = song.title
                val songArtist = song.displayArtist
                val songAlbum = song.album
                val songCover = song.albumArtUriString
                val songInfo = mapOf<String, Any?>(
                    "id" to songIdStr,
                    "vid" to songIdStr,
                    "songmid" to songIdStr,
                    "hash" to songIdStr,
                    "name" to songTitle,
                    "singer" to songArtist,
                    "artists" to songArtist,
                    "album" to songAlbum,
                    "albumName" to songAlbum,
                    "duration" to song.duration,
                    "pic" to songCover,
                    "cover" to songCover
                )
                lxJsEngine.getPlayUrl("wy", songInfo, preferredLxQuality())
                    ?: lxJsEngine.getPlayUrl("wy", songInfo, "320k")
                    ?: lxJsEngine.getPlayUrl("wy", songInfo, "128k")
            } catch (t: Throwable) {
                Timber.w(t, "RoamingRestore: lxJsEngine failed for song=${song.title}")
                null
            }
            // ⚡ 取链只由落雪 JS 音源提供（不再兜底官方接口）
            lxUrl
        } catch (t: Throwable) {
            Timber.w(t, "RoamingRestore: refresh url failed for song=${song.title}")
            null
        }

        if (newUrl.isNullOrBlank()) {
            Timber.w("RoamingRestore: could not refresh url for song=${song.title}, keeping existing one")
            return
        }

        // 更新播放队列中的 Song
        val updatedSong = song.copy(path = newUrl, contentUriString = newUrl)
        val newMediaItem = MediaItemBuilder.build(updatedSong)

        // 1) 更新 MediaController 的 MediaItem
        val currentPlayer = mediaController ?: dualPlayerEngine.masterPlayer
        if (currentIndex < currentPlayer.mediaItemCount) {
            try {
                currentPlayer.replaceMediaItem(currentIndex, newMediaItem)
                Timber.d("RoamingRestore: replaced MediaItem at index=$currentIndex for song=${song.title}")
            } catch (t: Throwable) {
                Timber.w(t, "RoamingRestore: replaceMediaItem failed")
            }
        }

        // 2) 更新 UI state 中的 Song
        if (playbackStateHolder.stablePlayerState.value.currentSong?.id == song.id) {
            playbackStateHolder.updateStablePlayerState { state ->
                state.copy(currentSong = updatedSong)
            }
        }

        // 3) 更新 _playerUiState.currentPlaybackQueue 中的 Song
        val currentQueueSnapshot = _playerUiState.value.currentPlaybackQueue
        if (currentQueueSnapshot.isNotEmpty()) {
            val updatedQueue = currentQueueSnapshot.map { q ->
                if (q.id == song.id) updatedSong else q
            }
            _playerUiState.update {
                it.copy(currentPlaybackQueue = updatedQueue.toPlaybackQueue())
            }
        }
    }

    /** Volume changes coming back from the player/session. */
    private fun setupVolumeListeners(playerCtrl: MediaController) {
        registerMediaControllerListener(playerCtrl, object : Player.Listener {
            override fun onVolumeChanged(volume: Float) {
                _trackVolume.value = volume
            }
        })
    }

    // ⚡ 核心防闪烁机制：切歌后 500ms 内锁定 isPlaying/playWhenReady
    // Media3 在 seekToNext 时会短暂把 isPlaying 变成 false，然后又变成 true
    // 这几百毫秒的抖动就是"按钮消失再出现"的根本原因
    @Volatile
    private var lastSongTransitionAtMs = 0L
    private val songTransitionLockMs = 500L

    /**
     * ⚡ 发起显式切歌/播放动作时立即开启切歌锁定期。
     *
     * onMediaItemTransition 之前在 setMediaItem → onTimelineChanged 的窗口期里，
     * MediaController 可能仍读到旧的 currentMediaItem（低性能设备回调乱序/延迟时更明显），
     * 若此时 syncDisplayedMediaItemIfChanged 用旧 mediaItem 更新 state，
     * 会把 currentSong 回跳到上一曲，随后真正的 transition 回调又把它纠正到下一曲，
     * 表现就是"切歌时跳回上一曲又跳到下一曲"。
     * 提前开启锁定期后，这段窗口内的非 transition 调用全部被忽略，
     * 只有最终的 onMediaItemTransition(fromTransition=true) 才允许更新 state。
     */
    private var transitionLockReleaseJob: Job? = null

    private fun beginSongTransitionLock() {
        lastSongTransitionAtMs = SystemClock.elapsedRealtime()
        scheduleTransitionLockRelease()
    }

    /**
     * 切歌锁定期结束后按播放器真实状态校正 UI。
     * 此前锁定期会把 isPlaying 强制写成 true；如果搜索队列下一首解析失败/卡在缓冲，
     * onIsPlayingChanged(false) 在锁定期内被丢弃且之后再无回调，UI 就会永久显示“正在播放”
     * 而实际没有声音。
     */
    private fun scheduleTransitionLockRelease() {
        transitionLockReleaseJob?.cancel()
        transitionLockReleaseJob = viewModelScope.launch {
            delay(songTransitionLockMs + 100L)
            val ctrl = mediaController ?: return@launch
            if (isRemoteSessionControllingPlayback()) return@launch
            val actualIsPlaying = ctrl.isPlaying
            val actualPlayWhenReady = ctrl.playWhenReady
            playbackStateHolder.updateStablePlayerStateIfChanged { state ->
                if (state.isPlaying == actualIsPlaying && state.playWhenReady == actualPlayWhenReady) {
                    state
                } else {
                    state.copy(
                        isPlaying = actualIsPlaying,
                        playWhenReady = actualPlayWhenReady
                    )
                }
            }
            if (actualIsPlaying) {
                startProgressUpdates()
            } else if (actualPlayWhenReady &&
                ctrl.playbackState != Player.STATE_IDLE &&
                ctrl.playbackState != Player.STATE_ENDED
            ) {
                // 缓冲中（playWhenReady 仍为 true）：保持进度采样但不伪装成正在播放
                startProgressUpdates()
            } else {
                stopProgressUpdates()
                val pausedPosition = ctrl.currentPosition.coerceAtLeast(0L)
                syncPlaybackPositionFromPlayer(ctrl.currentMediaItem?.mediaId, pausedPosition)
            }
        }
    }

    // ⚡ 防闪烁：isPlaying/playWhenReady 延迟更新 job
    private var isPlayingDebounceJob: Job? = null
    private var playWhenReadyDebounceJob: Job? = null
    // ⚡ 用户主动暂停时间戳：用于跳过去抖，立即更新 UI
    private var userPausedAtMs = 0L
    private val userPauseBypassWindowMs = 800L

    /** Play/pause, playWhenReady and playback-state lifecycle. */
    private fun setupPlaybackListeners(playerCtrl: MediaController) {
        registerMediaControllerListener(playerCtrl, object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isRemoteSessionControllingPlayback()) return
                val currentState = playbackStateHolder.stablePlayerState.value
                Log.w("PixelPlay_Debug", "[onIsPlayingChanged] isPlaying=$isPlaying, currentState.isPlaying=${currentState.isPlaying}")

                // ⚡ 用户主动暂停：跳过所有去抖和锁定，立即更新 UI
                val now = SystemClock.elapsedRealtime()
                val isUserPause = !isPlaying && (now - userPausedAtMs) < userPauseBypassWindowMs
                if (isUserPause) {
                    Log.w("PixelPlay_Debug", "  → 用户主动暂停(${now - userPausedAtMs}ms前)，立即更新")
                    isPlayingDebounceJob?.cancel()
                    playbackStateHolder.updateStablePlayerStateIfChanged {
                        it.copy(
                            isPlaying = false,
                            playWhenReady = playerCtrl.playWhenReady
                        )
                    }
                    stopProgressUpdates()
                    val pausedPosition = playerCtrl.currentPosition.coerceAtLeast(0L)
                    syncPlaybackPositionFromPlayer(playerCtrl.currentMediaItem?.mediaId, pausedPosition)
                    return
                }

                // ⚡ 核心防闪烁：切歌后 500ms 内忽略短暂的 isPlaying=false 抖动；
                //    但绝不能把 false 反向强制成 true（否则解析失败/无音频时 UI 会假装在播放）。
                //    锁定期结束后由 scheduleTransitionLockRelease 按真实状态校正一次。
                val elapsedMs = now - lastSongTransitionAtMs
                if (lastSongTransitionAtMs > 0 && elapsedMs < songTransitionLockMs) {
                    Log.w("PixelPlay_Debug", "  → ⏭️  切歌锁定期内(${elapsedMs}ms < ${songTransitionLockMs}ms)，忽略 isPlaying=$isPlaying 短暂抖动")
                    if (isPlaying) {
                        playbackStateHolder.updateStablePlayerStateIfChanged {
                            if (it.isPlaying) it
                            else it.copy(isPlaying = true, playWhenReady = playerCtrl.playWhenReady)
                        }
                        startProgressUpdates()
                    }
                    return
                }

                // ⚡ 防闪烁：isPlaying 从 true → false 时延迟 300ms 再更新
                // 如果期间恢复为 true（切歌过渡），则完全跳过更新，避免按钮闪
                if (!isPlaying && currentState.isPlaying) {
                    Log.w("PixelPlay_Debug", "  → isPlaying true→false: 延迟 300ms 去抖")
                    isPlayingDebounceJob?.cancel()
                    isPlayingDebounceJob = viewModelScope.launch {
                        delay(300)
                        // 300ms 后仍为 false，才真正更新 UI
                        if (!playerCtrl.isPlaying) {
                            Log.w("PixelPlay_Debug", "  → 300ms 后 isPlaying 仍为 false: 更新 state")
                            playbackStateHolder.updateStablePlayerStateIfChanged {
                                it.copy(
                                    isPlaying = false,
                                    playWhenReady = playerCtrl.playWhenReady
                                )
                            }
                            val shouldKeepSampling = playerCtrl.playWhenReady &&
                                playerCtrl.playbackState != Player.STATE_IDLE &&
                                playerCtrl.playbackState != Player.STATE_ENDED
                            if (shouldKeepSampling) {
                                _isSheetVisible.value = true
                                startProgressUpdates()
                            } else {
                                stopProgressUpdates()
                                val pausedPosition = playerCtrl.currentPosition.coerceAtLeast(0L)
                                syncPlaybackPositionFromPlayer(playerCtrl.currentMediaItem?.mediaId, pausedPosition)
                            }
                        } else {
                            Log.w("PixelPlay_Debug", "  → 300ms 后 isPlaying 恢复为 true: 跳过 (避免闪烁)")
                        }
                    }
                    return  // 立即返回，不直接更新
                }

                // isPlaying 从 false → true 或其他情况：立即更新
                isPlayingDebounceJob?.cancel()
                Log.w("PixelPlay_Debug", "  → isPlaying false→true 或其他: 立即更新")
                playbackStateHolder.updateStablePlayerStateIfChanged {
                    it.copy(
                        isPlaying = isPlaying,
                        playWhenReady = playerCtrl.playWhenReady
                    )
                }
                val shouldKeepSampling = playerCtrl.playWhenReady &&
                    playerCtrl.playbackState != Player.STATE_IDLE &&
                    playerCtrl.playbackState != Player.STATE_ENDED
                if (isPlaying || shouldKeepSampling) {
                    _isSheetVisible.value = true
                    if (isPlaying) {
                        clearPreparingSongIfMatching(playerCtrl.currentMediaItem?.mediaId)
                    }
                    startProgressUpdates()
                } else {
                    stopProgressUpdates()
                    val pausedPosition = playerCtrl.currentPosition.coerceAtLeast(0L)
                    syncPlaybackPositionFromPlayer(playerCtrl.currentMediaItem?.mediaId, pausedPosition)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (isRemoteSessionControllingPlayback()) return
                val currentState = playbackStateHolder.stablePlayerState.value
                Log.w("PixelPlay_Debug", "[onPlayWhenReadyChanged] playWhenReady=$playWhenReady, reason=$reason, current=${currentState.playWhenReady}")

                // ⚡ 切歌锁定期检查：忽略 playWhenReady 的变化
                val now = SystemClock.elapsedRealtime()
                val elapsedMs = now - lastSongTransitionAtMs
                if (lastSongTransitionAtMs > 0 && elapsedMs < songTransitionLockMs) {
                    // 用户主动暂停时，不强制保持 playWhenReady=true
                    val isUserPause = (now - userPausedAtMs) < userPauseBypassWindowMs
                    if (isUserPause) {
                        Log.w("PixelPlay_Debug", "  → 切歌锁定期内但用户主动暂停，不强制保持 playWhenReady")
                        playWhenReadyDebounceJob?.cancel()
                        playbackStateHolder.updateStablePlayerStateIfChanged { it.copy(playWhenReady = false) }
                        return
                    }
                    Log.w("PixelPlay_Debug", "  → ⏭️  切歌锁定期内(${elapsedMs}ms < ${songTransitionLockMs}ms)，忽略 playWhenReady=$playWhenReady 短暂抖动")
                    if (playWhenReady) {
                        playbackStateHolder.updateStablePlayerStateIfChanged {
                            if (it.playWhenReady) it else it.copy(playWhenReady = true)
                        }
                    }
                    return
                }

                // ⚡ 防闪烁：playWhenReady 从 true → false 时延迟 300ms 再更新
                if (!playWhenReady && currentState.playWhenReady) {
                    Log.w("PixelPlay_Debug", "  → playWhenReady true→false: 延迟 300ms 去抖")
                    playWhenReadyDebounceJob?.cancel()
                    playWhenReadyDebounceJob = viewModelScope.launch {
                        delay(300)
                        if (!playerCtrl.playWhenReady) {
                            Log.w("PixelPlay_Debug", "  → 300ms 后 playWhenReady 仍为 false: 更新 state")
                            playbackStateHolder.updateStablePlayerStateIfChanged { it.copy(playWhenReady = false) }
                        }
                    }
                    return  // 立即返回，不直接更新
                }

                // playWhenReady 从 false → true：立即更新
                playWhenReadyDebounceJob?.cancel()
                Log.w("PixelPlay_Debug", "  → playWhenReady false→true 或其他: 立即更新")
                playbackStateHolder.updateStablePlayerStateIfChanged { it.copy(playWhenReady = playWhenReady) }
                if (
                    playWhenReady &&
                    playerCtrl.playbackState != Player.STATE_IDLE &&
                    playerCtrl.playbackState != Player.STATE_ENDED
                ) {
                    startProgressUpdates()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (isRemoteSessionControllingPlayback()) return
                val stateName = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "UNKNOWN($playbackState)"
                }
                Log.w("PixelPlay_Debug", "[onPlaybackStateChanged] state=$stateName")
                refreshPlaybackAudioMetadata(playerCtrl)
                // ⚡ syncDisplayedMediaItemIfChanged 内部有 currentSongId == mediaItem.mediaId 检查
                // 如果 song 没变就直接 return，所以可以安全地在每个状态变化时调用
                syncDisplayedMediaItemIfChanged(playerCtrl)

                // Debounce buffering state to avoid flickering
                bufferingDebounceJob?.cancel()
                if (playbackState == Player.STATE_BUFFERING) {
                    Log.w("PixelPlay_Debug", "  → BUFFERING: 延迟 500ms 显示 buffering")
                    bufferingDebounceJob = viewModelScope.launch {
                        delay(500) // Wait 500ms before showing buffering indicator
                        playbackStateHolder.updateStablePlayerStateIfChanged {
                            it.copy(isBuffering = true)
                        }
                    }
                } else {
                    // Immediately hide buffering when not buffering
                    playbackStateHolder.updateStablePlayerStateIfChanged {
                        it.copy(isBuffering = false)
                    }
                }

                if (playbackState == Player.STATE_READY) {
                    Log.w("PixelPlay_Debug", "  → READY: 更新 totalDuration + 启动进度更新")
                    clearPreparingSongIfMatching(playerCtrl.currentMediaItem?.mediaId)
                    val readyPosition = playerCtrl.currentPosition.coerceAtLeast(0L)
                    val songDurationHint = playbackStateHolder.stablePlayerState.value.currentSong?.duration ?: 0L
                    val resolvedDuration = playbackStateHolder.resolveDurationForPlaybackState(
                        reportedDurationMs = playerCtrl.duration,
                        songDurationHintMs = songDurationHint,
                        currentPositionMs = readyPosition
                    )
                    syncPlaybackPositionFromPlayer(playerCtrl.currentMediaItem?.mediaId, readyPosition)
                    // ⚡ 使用 updateStablePlayerStateIfChanged：如果 totalDuration 和当前值相同
                    // 就不解更新，避免产生新 state 对象导致 UI 重组
                    playbackStateHolder.updateStablePlayerStateIfChanged {
                        it.copy(totalDuration = resolvedDuration)
                    }
                    startProgressUpdates()
                }
                // ⚡ 播放完成（单曲 / 队列末尾）自动暂停：
                // playUrl / playStreaming 播完单曲后 ExoPlayer 进入 STATE_ENDED，但 playWhenReady
                // 仍为 true，播放器会在无内容可播的状态下继续尝试推进，进而触发网络/代理错误，
                // 最终走到 onMediaItemTransition(null) 清空 currentSong → mini player 消失。
                // 队列末尾无条件 pause() 并保留 currentSong——此时没有下一曲可切，
                // isTransitionRunning 即使是残留 true 也不该挡住暂停，否则会一直卡在"播放完"状态。
                if (playbackState == Player.STATE_ENDED) {
                    if (!playerCtrl.hasNextMediaItem()) {
                        Log.w("PixelPlay_Debug", "  → ENDED: 队列末尾无下一曲，自动暂停（保留 currentSong 防止 mini player 消失）")
                        playerCtrl.pause()
                        playbackStateHolder.updateStablePlayerStateIfChanged {
                            it.copy(
                                isPlaying = false,
                                playWhenReady = false
                            )
                        }
                        stopProgressUpdates()
                    }
                }
                if (playbackState == Player.STATE_IDLE && playerCtrl.mediaItemCount == 0) {
                    Log.w("PixelPlay_Debug", "  → IDLE+empty: 清空播放状态（保留 currentSong 防止竞态导致播放器消失）")
                    clearPreparingSongIfMatching()
                    if (!isCastConnecting.value && !isRemotePlaybackActive.value) {
                        lyricsStateHolder.cancelLoading()
                        // ⚠️ 不清空 currentSong：MediaController 短暂断开重连时 mediaItemCount
                        // 可能暂时报告 0，清空 currentSong 会导致播放器消失。
                        // currentSong 的清空仅由明确的用户操作（dismiss、removeFromLibrary）触发。
                        playbackStateHolder.updateStablePlayerStateIfChanged {
                            it.copy(
                                isPlaying = false,
                                playWhenReady = false,
                                lyrics = null,
                                isLoadingLyrics = false,
                                totalDuration = 0L
                            )
                        }
                        playbackStateHolder.clearCurrentPositionHints()
                        playbackStateHolder.setCurrentPosition(0L)
                        resetPlaybackAudioMetadata()
                    }
                }
            }

            // 漫游歌曲 URL 过期/播放失败：自动刷新 URL 并重试
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val currentMediaItem = playerCtrl.currentMediaItem ?: return
                val currentSongId = currentMediaItem.mediaId
                if (currentSongId.startsWith("radio://")) {
                    // 电台流断线由 DualPlayerEngine 退避重连：期间保持当前电台与播放意图，
                    // 只显示缓冲中，避免一次瞬时网络抖动把 UI 误切成已暂停。
                    Timber.w("PlayerError(radio): song=$currentSongId, code=${error.errorCodeName}: ${error.message}")
                    playbackStateHolder.updateStablePlayerStateIfChanged {
                        if (it.isBuffering) it else it.copy(isBuffering = true)
                    }
                    return
                }
                if (!currentSongId.startsWith("roaming_")) {
                    // ⚡ 非漫游歌曲（搜索/在线单曲播放等）：不吞掉错误——
                    // 同步 UI 为暂停状态并保留 currentSong，防止播放器异常后
                    // onMediaItemTransition(null) 清空 currentSong → mini player 消失。
                    // 实际的恢复/重试由 DualPlayerEngine.tryRecoverFromError 负责。
                    Timber.w("PlayerError(non-roaming): song=$currentSongId, code=${error.errorCodeName}: ${error.message}")
                    val currentUri = currentMediaItem.localConfiguration?.uri?.toString().orEmpty()
                    if (SoulseekStreamProxy.isSoulseekUrl(currentUri)) {
                        scheduleSoulseekErrorNotice(currentSongId)
                    }
                    playbackStateHolder.updateStablePlayerStateIfChanged {
                        if (it.isPlaying || it.playWhenReady) {
                            it.copy(isPlaying = false, playWhenReady = false)
                        } else it
                    }
                    stopProgressUpdates()
                    return
                }

                // ⚡ 修复漫游切歌错乱：以 playerCtrl 当前媒体项为准解析当前歌曲。
                // AUTO 自动切歌后 onMediaItemTransition 先于 StablePlayerState 更新，
                // 若用 stablePlayerState.currentSong（仍是上一首）去刷新 URL，
                // replaceMediaItem(currentIndex, 旧歌) 会把上一首换到新歌位置，
                // 造成"跳到下一首再跳回来/队列错位/一放就暂停"。
                val currentSongObj = _playerUiState.value.currentPlaybackQueue.find { it.id == currentSongId }
                    ?: resolveSongFromMediaItem(currentMediaItem)
                    ?: playbackStateHolder.stablePlayerState.value.currentSong
                    ?: return
                if (currentSongObj.neteaseId == null) return

                val currentIndex = playerCtrl.currentMediaItemIndex
                val currentPos = playerCtrl.currentPosition.coerceAtLeast(0L)

                // ⚡ 同一首歌连续失败超过 2 次（URL 反复过期/版权失效）：不再重试，顺延下一首，
                // 避免漫游播放"卡死"或反复重试导致的异常跳歌观感。
                val retryCount = roamingErrorRetryCounts[currentSongId] ?: 0
                roamingErrorRetryCounts[currentSongId] = retryCount + 1
                if (retryCount >= 2) {
                    Timber.w("RoamingError: giving up on '${currentSongObj.title}' after repeated failures, skipping to next")
                    roamingErrorRetryCounts.remove(currentSongId)
                    viewModelScope.launch {
                        runCatching {
                            playerCtrl.seekToNextMediaItem()
                            playerCtrl.prepare()
                            playerCtrl.play()
                        }
                    }
                    return
                }

                Timber.w("RoamingError: playback failed for song=${currentSongObj.title}, attempting URL refresh")
                viewModelScope.launch {
                    val neteaseId = currentSongObj.neteaseId
                    val newUrl = try {
                        // 网易云在线歌曲：落雪引擎优先，官方 API 仅作兜底
                        val lxUrl = try {
                            lxJsEngine.ready()
                            val songIdStr = neteaseId.toString()
                            val songTitle = currentSongObj.title
                            val songArtist = currentSongObj.displayArtist
                            val songAlbum = currentSongObj.album
                            val songCover = currentSongObj.albumArtUriString
                            val songInfo = mapOf<String, Any?>(
                                "id" to songIdStr,
                                "vid" to songIdStr,
                                "songmid" to songIdStr,
                                "hash" to songIdStr,
                                "name" to songTitle,
                                "singer" to songArtist,
                                "artists" to songArtist,
                                "album" to songAlbum,
                                "albumName" to songAlbum,
                                "duration" to currentSongObj.duration,
                                "pic" to songCover,
                                "cover" to songCover
                            )
                            lxJsEngine.getPlayUrl("wy", songInfo, preferredLxQuality())
                                ?: lxJsEngine.getPlayUrl("wy", songInfo, "320k")
                                ?: lxJsEngine.getPlayUrl("wy", songInfo, "128k")
                        } catch (_: Throwable) { null }
                        // ⚡ 取链只由落雪 JS 音源提供（不再兜底官方接口）
                        lxUrl
                    } catch (_: Throwable) { null }

                    if (newUrl.isNullOrBlank()) {
                        Timber.w("RoamingError: URL refresh failed, skipping to next song")
                        // ⚡ 刷新失败：顺延下一首，不再停死在失效歌曲上
                        roamingErrorRetryCounts.remove(currentSongId)
                        runCatching {
                            playerCtrl.seekToNextMediaItem()
                            playerCtrl.prepare()
                            playerCtrl.play()
                        }
                        return@launch
                    }

                    // 刷新成功，重置失败计数
                    roamingErrorRetryCounts.remove(currentSongId)

                    val updatedSong = currentSongObj.copy(path = newUrl, contentUriString = newUrl)
                    val newMediaItem = MediaItemBuilder.build(updatedSong)

                    // 1) 更新 MediaItem + 从当前位置重试
                    if (currentIndex >= 0 && currentIndex < playerCtrl.mediaItemCount) {
                        try {
                            playerCtrl.replaceMediaItem(currentIndex, newMediaItem)
                            playerCtrl.prepare()
                            if (currentPos > 0) {
                                playerCtrl.seekTo(currentIndex, currentPos)
                            }
                            playerCtrl.play()
                            Timber.d("RoamingError: URL refreshed for song=${currentSongObj.title}, retry at pos=$currentPos")
                        } catch (t: Throwable) {
                            Timber.w(t, "RoamingError: retry failed")
                        }
                    }

                    // 2) 更新 UI state
                    playbackStateHolder.updateStablePlayerState { state ->
                        if (state.currentSong?.id == currentSongId) {
                            state.copy(currentSong = updatedSong)
                        } else state
                    }
                    val queueSnapshot = _playerUiState.value.currentPlaybackQueue
                    if (queueSnapshot.isNotEmpty()) {
                        val updatedQueue = queueSnapshot.map { q ->
                            if (q.id == currentSongId) updatedSong else q
                        }
                        _playerUiState.update {
                            it.copy(currentPlaybackQueue = updatedQueue.toPlaybackQueue())
                        }
                    }
                }
            }
        })
    }

    /** Media-item and timeline transitions (incl. EOT timer + Telegram offline guard). */
    private fun setupTransitionListeners(playerCtrl: MediaController) {
        registerMediaControllerListener(playerCtrl, object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (isRemoteSessionControllingPlayback()) return
                val reasonName = when (reason) {
                    Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "PLAYLIST_CHANGED"
                    Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "REPEAT"
                    Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "SEEK"
                    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "AUTO"
                    else -> "UNKNOWN($reason)"
                }
                Log.w("PixelPlay_Debug", "[onMediaItemTransition] mediaItem=${mediaItem?.mediaId?.take(8)}, reason=$reasonName")

                // ⚡ 漫游模式下的重复歌曲检测：如果是自动切歌（AUTO），
                // 比较"队列中上一首歌"与"当前首歌"是否相同，相同则跳过当前首。
                // 修复：不再使用 stablePlayerState.currentSong 作为"刚播完的歌"——
                // playUrl/切歌流程会先更新 StablePlayerState 再 setMediaItem，transition
                // 回调时 currentSong 可能已变成新歌，导致"上一首 == 当前首"误判、无故跳歌。
                if (_isRoamingMode.value && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && mediaItem != null) {
                    val player = dualPlayerEngine.masterPlayer
                    val currentIdx = player.currentMediaItemIndex
                    if (currentIdx > 0) {
                        val prevMedia = player.getMediaItemAt(currentIdx - 1)
                        val currentQueue = _playerUiState.value.currentPlaybackQueue
                        val prevSong = currentQueue.find { it.id == prevMedia.mediaId }
                            ?: resolveSongFromMediaItem(prevMedia)
                        val newSong = currentQueue.find { it.id == mediaItem.mediaId }
                            ?: resolveSongFromMediaItem(mediaItem)
                        if (prevSong != null && newSong != null) {
                            val prevKey = "${prevSong.title.trim().lowercase()}|${prevSong.displayArtist.trim().lowercase()}"
                            val newKey = "${newSong.title.trim().lowercase()}|${newSong.displayArtist.trim().lowercase()}"
                            if (prevKey == newKey && prevKey.isNotBlank()) {
                                Timber.d("onMediaItemTransition: Auto-skip duplicate song '${newSong.title}' by '${newSong.displayArtist}' in roaming mode")
                                // 找到接下来第一首不同的歌曲
                                var targetIdx = currentIdx + 1
                                var found = false
                                val maxSkip = 3
                                var skipped = 0
                                while (skipped < maxSkip && targetIdx < player.mediaItemCount) {
                                    val nextMedia = player.getMediaItemAt(targetIdx)
                                    val nextSong = currentQueue.find { it.id == nextMedia.mediaId }
                                    if (nextSong != null) {
                                        val nextKey = "${nextSong.title.trim().lowercase()}|${nextSong.displayArtist.trim().lowercase()}"
                                        if (nextKey != prevKey) {
                                            found = true
                                            break
                                        } else {
                                            targetIdx++
                                            skipped++
                                        }
                                    } else {
                                        break
                                    }
                                }
                                if (found && targetIdx < player.mediaItemCount) {
                                    // 直接跳到目标位置
                                    player.seekToDefaultPosition(targetIdx)
                                    if (!player.isPlaying) player.play()
                                    return // 跳过后续正常处理
                                }
                            }
                        }
                    }
                }

                // ⚡ Song Filter (Fuck Something): 如果是自动切歌，检查是否需要跳过匹配的歌曲
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && mediaItem != null) {
                    viewModelScope.launch {
                        val isFilterEnabled = userPreferencesRepository.songFilterEnabledFlow.first()
                        if (isFilterEnabled) {
                            val filterKeywords = userPreferencesRepository.getSongFilterKeywords()
                            val enabledKeywords = filterKeywords.filter { it.enabled }
                            if (enabledKeywords.isNotEmpty()) {
                                val currentQueue = _playerUiState.value.currentPlaybackQueue
                                val newSong = currentQueue.find { it.id == mediaItem.mediaId }
                                    ?: resolveSongFromMediaItem(mediaItem)
                                if (newSong != null) {
                                    val shouldSkip = enabledKeywords.any { filterKeyword ->
                                        val lowerKeyword = filterKeyword.keyword.trim().lowercase()
                                        val lowerArtist = newSong.displayArtist.trim().lowercase()
                                        val lowerTitle = newSong.title.trim().lowercase()

                                        when (filterKeyword.matchMode) {
                                            UserPreferencesRepository.SongFilterMatchMode.ARTIST -> lowerArtist.contains(lowerKeyword)
                                            UserPreferencesRepository.SongFilterMatchMode.TITLE -> lowerTitle.contains(lowerKeyword)
                                            UserPreferencesRepository.SongFilterMatchMode.BOTH -> lowerArtist.contains(lowerKeyword) && lowerTitle.contains(lowerKeyword)
                                            UserPreferencesRepository.SongFilterMatchMode.ANY -> lowerArtist.contains(lowerKeyword) || lowerTitle.contains(lowerKeyword)
                                        }
                                    }
                                    if (shouldSkip) {
                                        Timber.d("onMediaItemTransition: Auto-skip filtered song '${newSong.title}' by '${newSong.displayArtist}'")
                                        nextSong()
                                    }
                                }
                            }
                        }
                    }
                }

                // ⚡ 每日推荐逐首懒加载：切到尚未解析出真实 URL 的每日推荐歌曲时，
                // 暂停并实时走落雪音质链解析（听那首加载哪首），与搜索页一致。
                // 解析失败不跳歌：netease:// 占位仍可播放（engine 兜底），
                // 彻底避免"一首一首跳到最后一首"。
                if (mediaItem != null && mediaItem.mediaId.startsWith("daily_") &&
                    mediaItem.mediaId !in dailyResolvedSongIds
                ) {
                    val player = dualPlayerEngine.masterPlayer
                    val songId = mediaItem.mediaId
                    // 已有解析任务（如 preload 预解析）在跑时不重复暂停/解析，避免"暂停后无人接管"
                    if (dailyResolveJobs.add(songId)) {
                        player.pause()
                        viewModelScope.launch {
                            try {
                                // 在列表歌曲标题右侧显示"获取播放链接…"（与搜索页一致）
                                _dailyResolvingSongId.value = songId
                                _dailyResolveProgress.value = 0.2f
                                _dailyResolveLabel.value = AppLocaleManager.getString(R.string.ui_getting_playback_url_4203dd3)
                                val queue = _playerUiState.value.currentPlaybackQueue
                                val indexInQueue = queue.indexOfFirst { it.id == songId }
                                val detail = dailyQueueDetails[songId]
                                val url = if (detail != null) resolveDailySongUrl(detail) else null
                                if (!url.isNullOrBlank()) {
                                    applyDailyResolvedUrl(songId, url, indexInQueue, restartPlayback = true)
                                } else {
                                    // ⚡ 彻底修复：解析失败不再顺延下一首（原逻辑会一首一首
                                    // seekToNextMediaItem 跳到最后一首）。占位链接仍可播放，
                                    // 保持这首继续播，质量留待下次切换时再尝试。
                                    Timber.w("DailyRecommend: resolve failed for '$songId', keeping placeholder playback (no skip)")
                                    if (!player.playWhenReady) player.play()
                                }
                            } finally {
                                if (_dailyResolvingSongId.value == songId) _dailyResolvingSongId.value = null
                                dailyResolveJobs.remove(songId)
                                _dailyResolveProgress.value = null
                                _dailyResolveLabel.value = null
                            }
                        }
                    }
                } else if (mediaItem != null && mediaItem.mediaId.startsWith("daily_")) {
                    // 已解析过的每日推荐歌曲：若因并发/重复 transition 被 pause，恢复播放
                    // （占位 URL 也由 DualPlayerEngine 的 netease:// 兜底解析，不会空 URI 崩溃）
                    val player = dualPlayerEngine.masterPlayer
                    if (player.playbackState == Player.STATE_READY && !player.playWhenReady) {
                        player.play()
                    }
                }

                // ⚡ 核心防闪烁：标记切歌时间点 - 之后 500ms 内忽略 isPlaying/playWhenReady 的变化
                // 这是防止按钮消失再出现的关键！
                beginSongTransitionLock()
                Log.w("PixelPlay_Debug", "  → 🔒 切歌锁定期开启 ($lastSongTransitionAtMs)，接下来 ${songTransitionLockMs}ms 内忽略短暂抖动，结束后按真实状态校正")

                playbackStateHolder.onPlaybackOccurrenceTransition(mediaItem?.mediaId)
                preparePlaybackAudioMetadataForMedia(mediaItem?.mediaId)
                transitionSchedulerJob?.cancel()
                // ⚡ 仅当歌曲确实发生变化时才取消歌词加载。
                // playUrl 会先更新 StablePlayerState 再调用 setMediaItem，导致
                // onMediaItemTransition 触发时 currentSongId 已等于 mediaItem.mediaId。
                // 如果无条件 cancelLoading，会取消 playUrl 刚启动的歌词加载，
                // 而 syncDisplayedMediaItemIfChanged 又因 songId 匹配而跳过，导致歌词永远不加载。
                val currentSongIdForLyricsCheck = playbackStateHolder.stablePlayerState.value.currentSong?.id
                val isSameSong = currentSongIdForLyricsCheck != null &&
                    currentSongIdForLyricsCheck == mediaItem?.mediaId
                if (!isSameSong) {
                    lyricsStateHolder.cancelLoading()
                }

                // ⚡ 关键修复：对于 mediaItem != null 的切歌，立即调用
                // syncDisplayedMediaItemIfChanged 来更新 state（同步执行，不协程）。
                // 这样做的好处：
                // 1. 避免了和 onPlaybackStateChanged 中 syncDisplayedMediaItemIfChanged 的竞争
                // 2. theme 提取和歌词加载只做一次（在 syncDisplayedMediaItemIfChanged 内）
                // 3. 同步执行保证 state 立即更新，避免协程调度造成的延迟闪烁
                if (mediaItem != null) {
                    // Telegram offline check - async part (isFileCached is suspend)
                    val songForTelegramCheck = resolveSongFromMediaItem(mediaItem)
                    if (songForTelegramCheck?.contentUriString?.startsWith("telegram:") == true) {
                        ensureTelegramPlaybackObserversStarted()
                        val isOnline = connectivityStateHolder.isOnline.value
                        if (!isOnline) {
                            val fileId = songForTelegramCheck.telegramFileId
                            if (fileId != null) {
                                // ⚡ isFileCached 是 suspend function，必须在协程中调用
                                viewModelScope.launch {
                                    val isCached = musicRepository.telegramRepository.isFileCached(fileId)
                                    if (!isCached) {
                                        playerCtrl.pause()
                                        _showNoInternetDialog.emit(Unit)
                                    }
                                }
                            }
                        }
                    }
                    // ⚡ 同步更新 state：让 syncDisplayedMediaItemIfChanged 成为唯一的
                    // 切歌更新路径，避免和其他监听器竞争导致重复更新
                    syncDisplayedMediaItemIfChanged(playerCtrl, fromTransition = true)
                } else {
                    Log.w("PixelPlay_Debug", "  → mediaItem == null: 延迟 250ms 检查是否清理")
                    // mediaItem == null：延迟 250ms 再检查，如果已有新歌曲就不解清理
                    transitionSchedulerJob = viewModelScope.launch {
                        val clearDelayMs = 250L
                        delay(clearDelayMs)
                        if (playerCtrl.currentMediaItem != null) {
                            Log.w("PixelPlay_Debug", "  → 250ms 后已有新歌曲，不解清理 (避免闪烁)")
                            return@launch
                        }
                        Log.w("PixelPlay_Debug", "  → 250ms 后仍无歌曲，检查是否为自然播放完成")
                        // ⚡ 播放器发生错误（播放失败/URL 失效/卡死恢复清空了时间线）：
                        // 保留 currentSong，仅清空动态状态，避免错误后 mini player 消失。
                        // currentSong 的清空只由明确的用户操作（dismiss/removeFromLibrary）触发。
                        if (playerCtrl.playerError != null) {
                            Log.w("PixelPlay_Debug", "  → 播放器错误：保留 currentSong，仅清空动态状态")
                            if (!isCastConnecting.value && !isRemotePlaybackActive.value) {
                                lyricsStateHolder.cancelLoading()
                                playbackStateHolder.updateStablePlayerStateIfChanged {
                                    it.copy(
                                        isPlaying = false,
                                        playWhenReady = false,
                                        lyrics = null,
                                        isLoadingLyrics = false
                                    )
                                }
                                playbackStateHolder.clearCurrentPositionHints()
                                resetPlaybackAudioMetadata()
                            }
                            return@launch
                        }
                        // ⚡ 自然播放完成（STATE_ENDED + 已暂停）：保留 currentSong，
                        // 仅清空播放中的动态状态，避免"播放完 mini player 消失"。
                        if (playerCtrl.playbackState == Player.STATE_ENDED && !playerCtrl.playWhenReady) {
                            Log.w("PixelPlay_Debug", "  → 自然播放完成：保留 currentSong，仅清空动态状态")
                            if (!isCastConnecting.value && !isRemotePlaybackActive.value) {
                                lyricsStateHolder.cancelLoading()
                                playbackStateHolder.updateStablePlayerStateIfChanged {
                                    it.copy(
                                        isPlaying = false,
                                        playWhenReady = false,
                                        lyrics = null,
                                        isLoadingLyrics = false
                                    )
                                }
                                playbackStateHolder.clearCurrentPositionHints()
                                resetPlaybackAudioMetadata()
                            }
                            return@launch
                        }
                        Log.w("PixelPlay_Debug", "  → 非自然完成，清空 state")
                        if (!isCastConnecting.value && !isRemotePlaybackActive.value) {
                            lyricsStateHolder.cancelLoading()
                            playbackStateHolder.updateStablePlayerStateIfChanged {
                                it.copy(
                                    currentSong = null,
                                    isPlaying = false,
                                    playWhenReady = false,
                                    lyrics = null,
                                    isLoadingLyrics = false,
                                    totalDuration = 0L
                                )
                            }
                            playbackStateHolder.clearCurrentPositionHints()
                            resetPlaybackAudioMetadata()
                        }
                    }
                }

                // ⚡ EOT（End of Track）逻辑：在协程中执行，不影响主 state 更新路径
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    viewModelScope.launch {
                        val activeEotSongId = EotStateHolder.eotTargetSongId.value
                        val previousSongId = playerCtrl.run {
                            if (previousMediaItemIndex != C.INDEX_UNSET) getMediaItemAt(previousMediaItemIndex).mediaId else null
                        }

                        if (isEndOfTrackTimerActive.value && activeEotSongId != null && previousSongId != null && previousSongId == activeEotSongId) {
                            playerCtrl.seekTo(0L)
                            playerCtrl.pause()

                            val finishedSongTitle = libraryStateHolder.allSongsById.value[previousSongId]?.title
                                ?: context.getString(R.string.player_default_track_title)

                            _toastEvents.emit(
                                context.getString(R.string.player_playback_stopped_eot, finishedSongTitle),
                            )
                            cancelSleepTimer(suppressDefaultToast = true)
                        }
                    }
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (isRemoteSessionControllingPlayback()) return
                syncDisplayedMediaItemIfChanged(playerCtrl)
                // Skip updates during crossfade transitions to prevent UI freeze and jumpy state.
                if (dualPlayerEngine.isTransitionRunning()) return

                transitionSchedulerJob?.cancel()

                // Only refresh full queue on structural changes or source updates (metadata)
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED ||
                    reason == Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE) {
                    updateCurrentPlaybackQueueFromPlayer(mediaController)
                    dualPlayerEngine.triggerAdjacentPreResolution()
                }
            }
        })
    }

    /** Track/metadata changes plus shuffle and repeat-mode reconciliation. */
    private fun setupMetadataListeners(playerCtrl: MediaController) {
        registerMediaControllerListener(playerCtrl, object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (isRemoteSessionControllingPlayback()) return
                refreshPlaybackAudioMetadata(playerCtrl, tracks)
            }
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                syncDisplayedMediaItemIfChanged(playerCtrl)
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                // IMPORTANT: We don't use ExoPlayer's shuffle mode anymore
                // Instead, we manually shuffle the queue to fix crossfade issues
                // If ExoPlayer's shuffle gets enabled (e.g., from media button), turn it off and use our toggle
                if (shuffleModeEnabled) {
                    playerCtrl.shuffleModeEnabled = false
                    // Trigger our manual shuffle instead
                    if (!playbackStateHolder.stablePlayerState.value.isShuffleEnabled) {
                        toggleShuffle()
                    }
                }
            }
            override fun onRepeatModeChanged(repeatMode: Int) {
                playbackStateHolder.updateStablePlayerState { it.copy(repeatMode = repeatMode) }
                viewModelScope.launch { userPreferencesRepository.setRepeatMode(repeatMode) }
            }
        })
    }


    val searchContinuousPlayback: StateFlow<Boolean> = playbackExtrasPreferences
        .searchContinuousPlayback
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setSearchContinuousPlayback(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setSearchContinuousPlayback(enabled) }
    }

    /**
     * 播放搜索结果：开启「从搜索结果连续播放」时，把曲库其余歌曲（去重）接在搜索结果后面；
     * 未开启时只播放搜索结果队列。
     */
    fun showAndPlaySearchSong(song: Song, results: List<Song>, queueName: String) {
        playSongs(results, song, queueName, searchPlayback = true)
    }

    // rebuildPlayerQueue functionality moved to PlaybackStateHolder (simplified)
    fun playSongs(
        songsToPlay: List<Song>,
        startSong: Song,
        queueName: String = "None",
        playlistId: String? = null,
        searchPlayback: Boolean = false,
        source: PlaybackQueueSource? = null,
        startPositionMs: Long? = null,
        startUnshuffled: Boolean = false,
        mixWithLibrary: Boolean = true,
        startIndex: Int? = null
    ) {
        if (blockedByListenTogether(songsToPlay)) return
        if (startUnshuffled) {
            playbackStateHolder.updateStablePlayerState { it.copy(isShuffleEnabled = false) }
            viewModelScope.launch { userPreferencesRepository.setShuffleOn(false) }
        }
        _isRoamingMode.value = false
        _isHeartMode.value = false
        _isKugouFmMode.value = false
        cancelPendingFullQueuePlayback()
        // 广播电台：实时流不能进普通队列，直接走 playUrl（流式播放器）。
        // 漫游歌曲（id 以 roaming_ 开头）是普通歌曲，不走此分支，避免误判为电台。
        if (startSong.isRadioStation && !startSong.id.startsWith("roaming_")) {
            playUrl(
                url = startSong.contentUriString,
                title = startSong.title,
                artist = startSong.artist,
                cover = startSong.albumArtUriString.orEmpty(),
                songId = startSong.id
            )
            return
        }
        val requestToken = beginDirectPlaybackRequest()
        directPlaybackJob = viewModelScope.launch {
            transitionSchedulerJob?.cancel()

            val hydratedSongs = hydrateSongsIfNeeded(songsToPlay)
            throwIfDirectPlaybackRequestIsStale(requestToken)

            val continueIntoLibrary = searchPlayback &&
                playbackExtrasPreferences.searchContinuousPlayback.first()
            throwIfDirectPlaybackRequestIsStale(requestToken)
            val validSongs = if (searchPlayback && continueIntoLibrary) {
                val librarySongs = try {
                    val state = playerUiState.value
                    val sortedIds = musicRepository.getSongIdsSorted(
                        state.currentSongSortOption,
                        currentEffectiveStorageFilter()
                    )
                    throwIfDirectPlaybackRequestIsStale(requestToken)
                    resolvePlaybackQueueFromSortedIds(sortedIds)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.e(error, "Failed to load library for continuous search playback")
                    _toastEvents.emit(context.getString(R.string.search_continuous_playback_unavailable))
                    emptyList()
                }
                throwIfDirectPlaybackRequestIsStale(requestToken)
                val seenIds = HashSet<String>(hydratedSongs.size + librarySongs.size)
                buildList {
                    hydratedSongs.forEach { if (seenIds.add(it.id)) add(it) }
                    librarySongs.forEach { if (seenIds.add(it.id)) add(it) }
                }
            } else {
                hydratedSongs
            }
            throwIfDirectPlaybackRequestIsStale(requestToken)

            if (validSongs.isEmpty()) {
                _toastEvents.emit(context.getString(R.string.no_valid_songs))
                return@launch
            }

            // Adjust startSong if it was filtered out
            val validStartSong =
                validSongs.firstOrNull { it.id == startSong.id } ?: validSongs.first()

            // Offline check for the starting song if it is a Telegram song
            if (validStartSong.contentUriString.startsWith("telegram:")) {
                ensureTelegramPlaybackObserversStarted()
                val isOnline = connectivityStateHolder.isOnline.value
                val fileId = validStartSong.telegramFileId
                
                Timber.d("Offline Check: fileId=$fileId, contentUri=${validStartSong.contentUriString}, isOnline=$isOnline")

                if (!isOnline) {
                     if (fileId != null) {
                         val isCached = musicRepository.telegramRepository.isFileCached(fileId)
                         Timber.d("Offline Check: isCached=$isCached")
                         throwIfDirectPlaybackRequestIsStale(requestToken)
                         if (!isCached) {
                             Timber.w("Blocked playback: Offline and not cached.")
                             _showNoInternetDialog.tryEmit(Unit)
                             return@launch
                         }
                     }
                }
            }

            // Store the original order so we can "unshuffle" later if the user turns shuffle off
            queueStateHolder.setOriginalQueueOrder(validSongs)
            queueStateHolder.saveOriginalQueueState(validSongs, queueName)

            // Check if the user wants shuffle to be persistent across different albums
            val isPersistent = userPreferencesRepository.persistentShuffleEnabledFlow.first()
            throwIfDirectPlaybackRequestIsStale(requestToken)
            // Check if shuffle is currently active in the player
            val isShuffleOn = playbackStateHolder.stablePlayerState.value.isShuffleEnabled

            // If Persistent Shuffle is OFF, we reset shuffle to "false" every time a new album starts
            if (!isPersistent) {
                playbackStateHolder.updateStablePlayerState { it.copy(isShuffleEnabled = false) }
            }

            // Search playback keeps the search order (results first, then the library).
            val finalSongsToPlay = if (!searchPlayback && isPersistent && isShuffleOn) {
                // Shuffle the list but make sure the song you clicked stays at its current index or starts first
                withContext(Dispatchers.Default) {
                    QueueUtils.buildAnchoredShuffleQueueSuspending(
                        validSongs,
                        validSongs.indexOfFirst { it.id == validStartSong.id }.coerceAtLeast(0)
                    )
                }
            } else {
                // Otherwise, just use the normal sequential order
                validSongs
            }
            throwIfDirectPlaybackRequestIsStale(requestToken)

            // Send the final list (shuffled or not) to the player engine
            queueStateHolder.updateQueueOrigin { QueueOrigin(queueName, source) }
            internalPlaySongs(finalSongsToPlay, validStartSong, queueName, playlistId)
            if (requestToken == directPlaybackToken) {
                directPlaybackJob = null
            }
        }
    }

    // Start playback with shuffle enabled in one coroutine to avoid racing queue updates
    fun playSongsShuffled(
        songsToPlay: List<Song>, 
        queueName: String = "None", 
        playlistId: String? = null,
        startAtZero: Boolean = false,
        source: PlaybackQueueSource? = null
    ) {
        if (blockedByListenTogether(songsToPlay)) return
        cancelPendingFullQueuePlayback()
        val requestToken = beginDirectPlaybackRequest()
        directPlaybackJob = viewModelScope.launch {
            val result = queueStateHolder.prepareShuffledQueueSuspending(songsToPlay, queueName, startAtZero)
            throwIfDirectPlaybackRequestIsStale(requestToken)
            if (result == null) {
                sendToast(context.getString(R.string.player_no_songs_to_shuffle))
                return@launch
            }

            val (shuffledQueue, startSong) = result
            transitionSchedulerJob?.cancel()

            // Optimistically update shuffle state
            playbackStateHolder.updateStablePlayerState { it.copy(isShuffleEnabled = true) }
            launch { userPreferencesRepository.setShuffleOn(true) }

            queueStateHolder.updateQueueOrigin { QueueOrigin(queueName, source) }
            internalPlaySongs(shuffledQueue, startSong, queueName, playlistId)
            if (requestToken == directPlaybackToken) {
                directPlaybackJob = null
            }
        }
    }

    fun playExternalUri(uri: Uri) {
        viewModelScope.launch {
            val externalResult = externalMediaStateHolder.buildExternalSongFromUri(uri)
            if (externalResult == null) {
                sendToast(context.getString(R.string.external_playback_error))
                return@launch
            }

            transitionSchedulerJob?.cancel()

            val queueSongs = externalMediaStateHolder.buildExternalQueue(externalResult, uri)
            val immutableQueue = queueSongs.toPlaybackQueue()

            val externalQueueLabel = context.getString(R.string.external_queue_label)
            queueStateHolder.updateQueueOrigin { QueueOrigin(externalQueueLabel, null) }
            _playerUiState.update { state ->
                state.copy(
                    currentPlaybackQueue = immutableQueue,
                    currentQueueSourceName = externalQueueLabel,
                    showDismissUndoBar = false,
                    dismissedSong = null,
                    dismissedQueue = persistentListOf(),
                    dismissedQueueName = "",
                    dismissedPosition = 0L
                )
            }
            playbackStateHolder.setCurrentPosition(0L)

            playbackStateHolder.updateStablePlayerState { state ->
                state.copy(
                    currentSong = externalResult.song,
                    isPlaying = true,
                    playWhenReady = true,
                    totalDuration = externalResult.song.duration,
                    lyrics = null,
                    isLoadingLyrics = false
                )
            }

            _sheetState.value = PlayerSheetState.COLLAPSED
            _isSheetVisible.value = true

            internalPlaySongs(queueSongs, externalResult.song, context.getString(R.string.external_queue_label), null)
            showPlayer()
        }
    }

    /**
     * 从 AI 助手 / 聊天卡片等场景直接播放一组在线歌曲（[LxSongInfo]）：
     * 逐个写入统一媒体库得到可播放的 Song（netease:// 或 cloud://lx/ 直链），再以第一首开头播放。
     *
     * @param onFailure 落库或回查失败时的原因回调（此前整条链路静默 return，
     *                  用户点了没有任何反应、也拿不到原因）。
     */
    fun playCloudSongs(
        songs: List<LxSongInfo>,
        queueName: String = AppLocaleManager.getString(R.string.ui_ai_assistant),
        onFailure: ((String) -> Unit)? = null
    ) {
        if (songs.isEmpty()) {
            onFailure?.invoke(AppLocaleManager.getString(R.string.ui_no_playable_songs))
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            var lastError: String? = null
            val ids = songs.mapNotNull { info ->
                runCatching { musicRepository.saveCloudSong(info) }
                    .onFailure { lastError = it.message }
                    .getOrNull()
            }.map(Long::toString).distinct()
            if (ids.isEmpty()) {
                withContext(Dispatchers.Main) {
                    onFailure?.invoke(lastError ?: AppLocaleManager.getString(R.string.ui_could_not_save_song_information_playback_unavailable))
                }
                return@launch
            }
            val playable = musicRepository.getSongsByIds(ids).first()
            if (playable.isEmpty()) {
                Timber.w("playCloudSongs: saved ids=%s but none found in library", ids)
                withContext(Dispatchers.Main) {
                    onFailure?.invoke(AppLocaleManager.getString(R.string.ui_song_saved_but_could_not_be_read_playback_unavailable))
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                showAndPlaySong(playable.first(), playable, queueName, isVoluntaryPlay = false)
            }
        }
    }

    fun showPlayer() {
        if (stablePlayerState.value.currentSong != null) {
            _isSheetVisible.value = true
        }
    }

    private fun setPreparingSong(songId: String?) {
        _playerUiState.update { state ->
            if (state.preparingSongId == songId) state else state.copy(preparingSongId = songId)
        }
    }

    private fun beginPreparingSong(song: Song) {
        // Skip the "Preparing playback…" pill for local files: they reach STATE_READY
        // in milliseconds, and transient STATE_BUFFERING from audio HAL/offload init
        // (or a re-tap of an already-loaded song) can otherwise leave the pill stuck.
        // Always write the new value (null for local, song.id for remote) so a stale
        // preparingSongId from a previous remote song cannot outlive a local track switch.
        if (!isLocalPlaybackSong(song)) {
            setPreparingSong(song.id)
        } else {
            setPreparingSong(null)
        }
        // ⚡ 颜色提取由 syncDisplayedMediaItemIfChanged / loadAndPlaySong 等显式路径负责，
        //   不在此重复调用 extractAndGenerateColorScheme，避免竞态条件导致背景色闪烁。
    }

    private fun isLocalPlaybackSong(song: Song): Boolean {
        val scheme = MediaItemBuilder.playbackUri(song).scheme?.lowercase()
        return scheme == null || scheme in LOCAL_PLAYBACK_SCHEMES
    }

    private fun clearPreparingSongIfMatching(mediaId: String? = null) {
        val preparingSongId = _playerUiState.value.preparingSongId ?: return
        if (mediaId == null || preparingSongId == mediaId) {
            setPreparingSong(null)
        }
    }

    /**
     * ⚡ 等待播放器进入 STATE_READY（当前歌曲已可播放），带超时兜底。
     * 低性能设备上用于把"队列准备 + 回填"这类重活推迟到首曲初始化完成之后，
     * 避免与音频解码/首帧渲染争抢 CPU 造成放歌前 3 秒卡顿。
     */
    private suspend fun awaitPlaybackReady(player: Player, timeoutMs: Long) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (player.playbackState != Player.STATE_READY && SystemClock.elapsedRealtime() < deadline) {
            delay(50)
        }
    }

    /**
     * ⚡ 等待 [startSongId] 真正成为播放器当前媒体项、且时间线仍是「只有这一首」的状态。
     * 比只等 STATE_READY 更严格：上一首仍在播放时 STATE_READY 已为 true，
     * 只看状态会在 setMediaItem 之前提前返回 → 回填守卫不通过而静默失败（队列停在 1 首）。
     */
    private suspend fun awaitStartSongBecameCurrent(
        player: Player,
        startSongId: String,
        timeoutMs: Long
    ): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (player.currentMediaItem?.mediaId == startSongId && player.mediaItemCount == 1) {
                return true
            }
            if (!currentCoroutineContext().isActive) return false
            delay(50)
        }
        return false
    }

    private suspend fun preparePlaybackQueueSegments(
        songsToPlay: List<Song>,
        startSongId: String,
        playlistId: String?
    ): PreparedPlaybackQueueSegments = withContext(Dispatchers.Default) {
        val currentIndex = songsToPlay
            .indexOfFirst { it.id == startSongId }
            .takeIf { it >= 0 }
            ?: 0

        val beforeCurrent = List(currentIndex) { index ->
            buildPlaybackMediaItem(songsToPlay[index], playlistId)
        }
        val afterStartIndex = currentIndex + 1
        val afterCurrent = List((songsToPlay.size - afterStartIndex).coerceAtLeast(0)) { offset ->
            buildPlaybackMediaItem(songsToPlay[afterStartIndex + offset], playlistId)
        }

        PreparedPlaybackQueueSegments(
            beforeCurrent = beforeCurrent,
            afterCurrent = afterCurrent,
            currentIndex = currentIndex
        )
    }

    private suspend fun attachPreparedQueueSegmentsIfCurrent(
        player: Player,
        startSongId: String,
        preparedSegments: PreparedPlaybackQueueSegments
    ): Boolean {
        if (player.currentMediaItem?.mediaId != startSongId) return false
        if (player.mediaItemCount != 1) return false
        if (player.getMediaItemAt(0).mediaId != startSongId) return false

        val batchSize = 200

        if (preparedSegments.beforeCurrent.isNotEmpty()) {
            var insertedCount = 0
            while (insertedCount < preparedSegments.beforeCurrent.size) {
                val end = (insertedCount + batchSize).coerceAtMost(preparedSegments.beforeCurrent.size)
                val batch = preparedSegments.beforeCurrent.subList(insertedCount, end)
                player.addMediaItems(insertedCount, batch)
                insertedCount = end
                yield()
            }
        }

        if (preparedSegments.afterCurrent.isNotEmpty()) {
            var insertedCount = 0
            while (insertedCount < preparedSegments.afterCurrent.size) {
                val end = (insertedCount + batchSize).coerceAtMost(preparedSegments.afterCurrent.size)
                val batch = preparedSegments.afterCurrent.subList(insertedCount, end)
                player.addMediaItems(preparedSegments.beforeCurrent.size + 1 + insertedCount, batch)
                insertedCount = end
                yield()
            }
        }

        // ⚡ 回填期间被缓冲的「待追加」媒体项（在线搜索后台补拉分页）在此统一补到队尾。
        //    必须放在补齐首屏曲目**之后**，否则会被上面 `mediaItemCount == 1` 守卫挡下，
        //    连带首屏曲目整批丢失。
        if (pendingQueueAppendBuffer.isNotEmpty()) {
            val pending = pendingQueueAppendBuffer.toList()
            pendingQueueAppendBuffer.clear()
            var appended = 0
            while (appended < pending.size) {
                val end = (appended + batchSize).coerceAtMost(pending.size)
                player.addMediaItems(pending.subList(appended, end))
                appended = end
                yield()
            }
        }

        playbackStateHolder.updateStablePlayerState {
            it.copy(currentMediaItemIndex = preparedSegments.currentIndex)
        }
        return true
    }



    private suspend fun internalPlaySongs(songsToPlay: List<Song>, startSong: Song, queueName: String = "None", playlistId: String? = null) {
        if (songsToPlay.isEmpty()) {
            clearPreparingSongIfMatching()
            return
        }
        // ⚡ 新一轮播放：丢弃上一轮遗留的"待追加"缓冲（属于已过期的队列）
        pendingQueueAppendBuffer.clear()
        val effectiveStartSong = songsToPlay.firstOrNull { it.id == startSong.id } ?: songsToPlay.first()

        // ⚡ 提前开启切歌锁定期：internalPlaySongs 会先更新 currentSong 再 setMediaItem，
        // 锁定期让中间 onTimelineChanged/onMediaMetadataChanged 读到的陈旧 mediaItem
        // 不会把 currentSong 回跳（见 beginSongTransitionLock 注释）。
        beginSongTransitionLock()

        // Update dynamic shortcut for last played playlist
        if (playlistId != null && queueName != "None") {
            appShortcutManager.updateLastPlaylistShortcut(playlistId, queueName)
        }

        val castSession = (if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null)
        if (castSession != null && castSession.remoteMediaClient != null) {
            clearPreparingSongIfMatching()
            val remoteLoaded = castTransferStateHolder.playRemoteQueue(
                songsToPlay = songsToPlay,
                startSong = effectiveStartSong,
                isShuffleEnabled = playbackStateHolder.stablePlayerState.value.isShuffleEnabled
            )

            if (!remoteLoaded) {
                Timber.tag(CAST_LOG_TAG).w(
                    "Remote queue load failed in internalPlaySongs (songId=%s queueSize=%d).",
                    effectiveStartSong.id,
                    songsToPlay.size
                )
                castSession.remoteMediaClient?.requestStatus()
                return
            }

            _playerUiState.update { it.copy(currentPlaybackQueue = songsToPlay.toPlaybackQueue(), currentQueueSourceName = queueName) }
            playbackStateHolder.updateStablePlayerState {
                it.copy(
                    currentSong = effectiveStartSong,
                    currentMediaItemIndex = 0,
                    isPlaying = true,
                    playWhenReady = true,
                    totalDuration = effectiveStartSong.duration.coerceAtLeast(0L),
                    lyrics = null,
                    isLoadingLyrics = false
                )
            }
        } else {
            beginPreparingSong(effectiveStartSong)
            _playerUiState.update {
                it.copy(
                    currentPlaybackQueue = songsToPlay.toPlaybackQueue(),
                    currentQueueSourceName = queueName
                )
            }
            playbackStateHolder.updateStablePlayerState {
                it.copy(
                    currentSong = effectiveStartSong,
                    currentMediaItemIndex = 0,
                    isPlaying = true,
                    playWhenReady = true,
                    totalDuration = effectiveStartSong.duration.coerceAtLeast(0L),
                    lyrics = null,
                    isLoadingLyrics = true
                )
            }
            _isSheetVisible.value = true

            // ⚡ 显式触发颜色提取和歌词加载。
            // internalPlaySongs 在 setMediaItem 之前就更新了 StablePlayerState.currentSong，
            // 导致 onMediaItemTransition → syncDisplayedMediaItemIfChanged 检测到 songId
            // 已匹配而提前返回，跳过颜色提取和歌词加载。因此必须在此显式触发。
            val artUriForColor = effectiveStartSong.albumArtUriString
            if (!artUriForColor.isNullOrBlank()) {
                viewModelScope.launch {
                    themeStateHolder.extractAndGenerateColorScheme(
                        artUriForColor.toUri(),
                        artUriForColor
                    )
                }
            }
            loadLyricsForCurrentSong()

            val startMediaItem = buildResolvedPlaybackMediaItem(effectiveStartSong)

            val playSongsAction: () -> Unit = {
                try {
                    // Use Direct Engine Access to avoid TransactionTooLargeException on Binder
                    dualPlayerEngine.cancelNext()
                    // ⚡ 紧贴 setMediaItem 再刷新一次锁定期：URI 解析可能耗时数秒，
                    // 保证 onTimelineChanged/onMediaMetadataChanged 的陈旧读取窗口始终被覆盖。
                    beginSongTransitionLock()
                    val enginePlayer = dualPlayerEngine.masterPlayer

                    enginePlayer.setMediaItem(startMediaItem, 0L)
                    enginePlayer.prepare()
                    enginePlayer.play()
                    _playerUiState.update { it.copy(isLoadingInitialSongs = false) }

                    if (songsToPlay.size > 1) {
                        pendingQueueSegmentsJob?.cancel()
                        pendingQueueSegmentsJob = viewModelScope.launch {
                            // ⚡ 低性能优化：先等当前歌曲真正进入播放（STATE_READY）再准备并
                            // 回填队列，避免"逐首构建 MediaItem + 批量 addMediaItems + 多次
                            // onTimelineChanged 队列重建"与首曲初始化争抢 CPU/主线程，
                            // 消除媒体库放歌前 3 秒的卡顿。
                            awaitPlaybackReady(dualPlayerEngine.masterPlayer, timeoutMs = 4_000L)
                            val preparedSegments = preparePlaybackQueueSegments(
                                songsToPlay = songsToPlay,
                                startSongId = effectiveStartSong.id,
                                playlistId = playlistId
                            )
                            withContext(Dispatchers.Main.immediate) {
                                attachPreparedQueueSegmentsIfCurrent(
                                    player = dualPlayerEngine.masterPlayer,
                                    startSongId = effectiveStartSong.id,
                                    preparedSegments = preparedSegments
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    Timber.e(e, "playSongsAction failed for song '${effectiveStartSong.title}'")
                    _playerUiState.update { it.copy(isLoadingInitialSongs = false) }
                    viewModelScope.launch {
                        _toastEvents.emit(
                            context.getString(
                                R.string.player_playback_error,
                                "${(effectiveStartSong.title ?: context.getString(R.string.unknown)).take(24)} · ${e.message?.take(40) ?: "播放失败"}"
                            )
                        )
                    }
                    // Fallback: 回退到使用 mediaController 播放
                    mediaController?.let { controller ->
                        try {
                            controller.setMediaItem(startMediaItem, 0L)
                            controller.prepare()
                            controller.play()
                        } catch (e2: Exception) {
                            Timber.e(e2, "Fallback mediaController play also failed")
                        }
                    }
                }
                Unit
            }

            // We still check for mediaController to ensure the Service is bound and active
            // even though we aren't using it for the heavy lifting anymore.
            if (mediaController == null) {
                Timber.w("MediaController not available. Queuing playback action.")
                pendingPlaybackAction = playSongsAction
            } else {
                playSongsAction()
            }
        }
    }

    /**
     * ⚡ 已下载歌曲的本地播放 URI：命中下载记录时优先返回本地文件，
     * 支持公共目录（/storage/...，校验文件存在）与 SAF（content://，由应用创建可直接播放）。
     * 进程重启后由 MusicDownloadService 从 DataStore 恢复下载索引，仍可命中。
     */
    private fun localDownloadPlaybackUri(song: Song): android.net.Uri? {
        // 优先统一行的 local_file_path（下载完成后写回，重启后仍有效），再回退下载索引
        val candidates = listOfNotNull(
            song.localFilePath?.takeIf { it.isNotBlank() },
            getDownloadInfo(song.id)?.filePath?.takeIf { it.isNotBlank() }
        )
        for (filePath in candidates) {
            val uri = when {
                filePath.startsWith("content://", ignoreCase = true) ->
                    android.net.Uri.parse(filePath)
                filePath.startsWith("/") -> {
                    val file = java.io.File(filePath)
                    if (file.exists()) android.net.Uri.fromFile(file) else null
                }
                else -> null
            }
            if (uri != null) return uri
        }
        return null
    }

    private suspend fun buildResolvedPlaybackMediaItem(song: Song, preferredSource: String? = null): MediaItem {
        // ⚡ 已下载歌曲优先播放本地文件：下载完成后数据库里 path 不会自动更新，
        // 若仍按网络源解析，URL 过期/下架/限流时会出现"下载后无法播放"。
        // 命中已下载记录时直接用本地文件 URI 播放（含 SAF content:// 路径），绕过网络解析。
        localDownloadPlaybackUri(song)?.let { localUri ->
            val built = MediaItemBuilder.build(song)
            // 已分离的歌曲播放实时混音流（stimmix://），不能被本地文件 URI 覆盖
            if (built.localConfiguration?.uri?.scheme ==
                com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME
            ) {
                return built
            }
            com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry
                .registerSongUri(localUri.toString(), song.id)
            return built.buildUpon()
                .setUri(localUri)
                .build()
        }

        val mediaItem = MediaItemBuilder.build(song)
        val builtUri = mediaItem.localConfiguration?.uri ?: return mediaItem
        if (builtUri.scheme ==
            com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME
        ) {
            // 混音流的取链由 StemMixDataSource 完成，不走在线音源解析
            return mediaItem
        }
        // 手动选源时，netease://、qqmusic:// 专用 URI 也要能强制走指定音源：
        // 转成 cloud://lx 占位，让统一解析器按 preferredSource 重新解析。
        val originalUri = if (!preferredSource.isNullOrBlank() &&
            (builtUri.scheme == "netease" || builtUri.scheme == "qqmusic")
        ) {
            val rawId = when (builtUri.scheme) {
                "netease" -> builtUri.toString().removePrefix("netease://").substringBefore('?')
                "qqmusic" -> builtUri.toString().removePrefix("qqmusic://").substringBefore('?')
                else -> ""
            }
            if (rawId.isBlank()) {
                builtUri
            } else {
                val lxInfo = LxSongInfo(
                    id = rawId,
                    songmid = rawId,
                    hash = rawId,
                    name = song.title,
                    singer = song.displayArtist,
                    albumName = song.album,
                    duration = song.duration,
                    pic = song.albumArtUriString.orEmpty(),
                    source = preferredSource,
                )
                Uri.parse(lxInfo.toLxPlaceholderUri(preferredSource))
            }
        } else {
            builtUri
        }
        val scheme = originalUri.scheme
        if (
            scheme != "telegram" &&
            scheme != "netease" &&
            scheme != "qqmusic" &&
            scheme != "navidrome" &&
            scheme != "jellyfin" &&
            scheme != "gdrive" &&
            scheme != "cloud" &&
            scheme != "kgaudio" &&
            scheme != "bilibili"
        ) {
            return mediaItem
        }

        if (scheme == "telegram") {
            ensureTelegramPlaybackObserversStarted()
        }

        val resolvedUri = dualPlayerEngine.resolveCloudUri(originalUri, preferredSource)
        val resolvedStr = resolvedUri.toString().trim()

        if (resolvedUri == originalUri || resolvedStr.isBlank()) {
            Timber.w(
                "buildResolvedPlaybackMediaItem: Failed to resolve $scheme URI for song '${song.title}' " +
                    "(neteaseId=${song.neteaseId}, id=${song.id}). The audio proxy may not be ready."
            )
            _toastEvents.emit(
                context.getString(R.string.failed_to_play_song_url_resolve, song.title ?: context.getString(R.string.unknown))
            )
            return mediaItem
        }

        return mediaItem.buildUpon().setUri(resolvedUri).build()
    }

    /**
     * ⚡ 下载完成后把当前正在播放的歌曲切换为本地文件播放：
     * 保留当前位置与播放状态，交叉淡化/预加载期间跳过，避免打断过渡。
     */
    private suspend fun switchCurrentSongToLocalFileIfNeeded(song: Song) {
        val controller = mediaController ?: return
        if (dualPlayerEngine.isTransitionRunning()) return
        val localUri = localDownloadPlaybackUri(song) ?: return
        if (controller.currentMediaItem?.mediaId != song.id) return
        val currentUri = controller.currentMediaItem?.localConfiguration?.uri
        if (currentUri != null && currentUri.toString() == localUri.toString()) return

        val position = controller.currentPosition.coerceAtLeast(0L)
        val wasPlaying = controller.isPlaying
        val built = MediaItemBuilder.build(song)
        if (built.localConfiguration?.uri?.scheme ==
            com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME
        ) {
            return
        }
        val mediaItem = built.buildUpon().setUri(localUri).build()
        Timber.w(
            "PlayerViewModel: switching current song '${song.title}' (${song.id}) to local file ${localUri}"
        )
        controller.setMediaItem(mediaItem, position)
        controller.prepare()
        if (wasPlaying) controller.play()
    }


    /**
     * 当前播放的歌曲刚有人声分离完成：原地换成实时混音流（保持进度与播放状态）。
     * 这样分离完成后不用重新点歌，混音滑杆就能直接作用在正在播放的声音上。
     */
    fun switchToStemMixIfNeeded(song: Song) {
        val controller = mediaController ?: runCatching { dualPlayerEngine.masterPlayer }.getOrNull() ?: return
        val currentItem = controller.currentMediaItem ?: return
        if (currentItem.mediaId != song.id) return
        val mixUri = com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry
            .mixUriForSong(song.id) ?: return
        if (currentItem.localConfiguration?.uri?.toString() == mixUri) return
        val position = controller.currentPosition.coerceAtLeast(0L)
        val wasPlaying = controller.isPlaying
        val item = MediaItemBuilder.build(song)
        if (item.localConfiguration?.uri?.scheme !=
            com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME
        ) {
            return
        }
        runCatching {
            controller.replaceMediaItem(controller.currentMediaItemIndex, item)
            controller.seekTo(position)
            controller.prepare()
            if (wasPlaying) controller.play()
            com.theveloper.pixelplay.data.ai.ondevice.DiagLog.log(
                "StemMix",
                "switch current song=${song.id} to $mixUri at ${position}ms"
            )
            Timber.i("PlayerViewModel: switched current song '%s' to stem mix at %dms", song.title, position)
        }.onFailure {
            Timber.w(it, "PlayerViewModel: switchToStemMixIfNeeded failed for %s", song.id)
        }
    }

    /** 混音音量变更后：如果正在播放的是该任务的混音流，从当前位置重新准备一次 */
    private fun reloadCurrentStemMixForVolumes(jobId: String) {
        val controller = mediaController ?: runCatching { dualPlayerEngine.masterPlayer }.getOrNull() ?: return
        val uri = controller.currentMediaItem?.localConfiguration?.uri ?: return
        val hostMatches = uri.host == jobId || uri.path?.trimStart('/') == jobId
        if (uri.scheme !=
            com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME || !hostMatches
        ) {
            return
        }
        val song = playbackStateHolder.stablePlayerState.value.currentSong ?: return
        val position = controller.currentPosition.coerceAtLeast(0L)
        val wasPlaying = controller.isPlaying
        val item = MediaItemBuilder.build(song)
        if (item.localConfiguration?.uri?.scheme !=
            com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME
        ) {
            return
        }
        runCatching {
            controller.replaceMediaItem(controller.currentMediaItemIndex, item)
            controller.seekTo(position)
            controller.prepare()
            if (wasPlaying) controller.play()
            com.theveloper.pixelplay.data.ai.ondevice.DiagLog.log(
                "StemMix",
                "reload buffer job=$jobId at ${position}ms"
            )
        }.onFailure {
            Timber.w(it, "PlayerViewModel: reloadCurrentStemMixForVolumes failed job=%s", jobId)
        }
    }

    /** 端侧 AI 总开关关闭：当前若在播混音流，原地换回原始音频（保持进度/播放状态） */
    fun switchToOriginalIfStemMix(song: Song) {
        val controller = mediaController ?: runCatching { dualPlayerEngine.masterPlayer }.getOrNull() ?: return
        val uri = controller.currentMediaItem?.localConfiguration?.uri ?: return
        if (uri.scheme != com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME) return
        val position = controller.currentPosition.coerceAtLeast(0L)
        val wasPlaying = controller.isPlaying
        val item = MediaItemBuilder.build(song, allowStemMix = false)
        runCatching {
            controller.replaceMediaItem(controller.currentMediaItemIndex, item)
            controller.seekTo(position)
            controller.prepare()
            if (wasPlaying) controller.play()
            com.theveloper.pixelplay.data.ai.ondevice.DiagLog.log(
                "StemMix",
                "master off: switch back to original song=${song.id} at ${position}ms"
            )
        }.onFailure {
            Timber.w(it, "PlayerViewModel: switchToOriginalIfStemMix failed for %s", song.id)
        }
    }

    /**
     * 手动「换源 / 重新解析」当前在线歌曲。
     *
     * 清掉 DualPlayerEngine 的解析缓存后重新走完整链路：
     * 当前源 JS 插件 → 内置官方接口 → 按元信息跨源搜索候选 → 网易云代理兜底。
     * 解析成功后用 [MediaController.replaceMediaItem] 原地替换，保留播放队列和进度。
     */
    fun refreshCurrentSongSource(preferredSource: String? = null) {
        val song = playbackStateHolder.stablePlayerState.value.currentSong ?: return
        val controller = mediaController ?: return
        if (!isOnlineSong(song)) return
        if (controller.currentMediaItem?.mediaId != song.id) return

        viewModelScope.launch {
            _toastEvents.emit(context.getString(R.string.player_refresh_source_started))
            val position = controller.currentPosition.coerceAtLeast(0L)
            val wasPlaying = controller.isPlaying || controller.playWhenReady
            dualPlayerEngine.invalidateResolvedCaches()

            val mediaItem = try {
                buildResolvedPlaybackMediaItem(song, preferredSource)
            } catch (t: Throwable) {
                Timber.w(t, "refreshCurrentSongSource failed for '${song.title}'")
                _toastEvents.emit(context.getString(R.string.player_refresh_source_failed))
                return@launch
            }

            val resolvedUri = mediaItem.localConfiguration?.uri
            val stillNeedsResolution = resolvedUri == null || resolvedUri.scheme in setOf(
                "cloud", "netease", "qqmusic", "telegram", "navidrome",
                "jellyfin", "gdrive", "kgaudio", "bilibili"
            )
            if (stillNeedsResolution) {
                _toastEvents.emit(context.getString(R.string.player_refresh_source_failed))
                return@launch
            }
            if (controller.currentMediaItem?.mediaId != song.id) return@launch

            try {
                beginSongTransitionLock()
                controller.replaceMediaItem(controller.currentMediaItemIndex, mediaItem)
                controller.seekTo(position)
                controller.prepare()
                if (wasPlaying) controller.play()
            } catch (t: Throwable) {
                Timber.w(t, "refreshCurrentSongSource apply failed for '${song.title}'")
                _toastEvents.emit(context.getString(R.string.player_refresh_source_failed))
            }
        }
    }

    /** 手动选择一个音源并重新解析当前歌曲。 */
    fun switchCurrentSongSource(source: String) {
        if (source.isBlank()) return
        refreshCurrentSongSource(preferredSource = source)
    }

    private fun loadAndPlaySong(song: Song) {
        cancelPendingFullQueuePlayback()
        beginSongTransitionLock()
        beginPreparingSong(song)
        playbackStateHolder.updateStablePlayerState {
            it.copy(
                currentSong = song,
                isPlaying = true,
                playWhenReady = true,
                lyrics = null,
                isLoadingLyrics = false
            )
        }
        _isSheetVisible.value = true

        // ⚡ 核心修复：手动触发颜色提取。
        // loadAndPlaySong 会立即更新 StablePlayerState，导致后续 player 监听器回调时
        // oldSongUri == newSongUri 而跳过提取。
        val artUri = song.albumArtUriString
        if (!artUri.isNullOrBlank()) {
            viewModelScope.launch {
                themeStateHolder.extractAndGenerateColorScheme(artUri.toUri(), artUri)
            }
        }

        val controller = mediaController
        if (controller == null) {
            pendingPlaybackAction = {
                loadAndPlaySong(song)
            }
            return
        }

        viewModelScope.launch {
            try {
                val mediaItem = buildResolvedPlaybackMediaItem(song)
                if (controller.currentMediaItem?.mediaId == song.id) {
                    if (!controller.isPlaying) controller.play()
                } else {
                    // ⚡ 紧贴 setMediaItem 刷新锁定期，覆盖 URI 解析耗时造成的锁过期窗口
                    beginSongTransitionLock()
                    controller.setMediaItem(mediaItem)
                    controller.prepare()
                    controller.play()
                }
            } catch (e: Exception) {
                Timber.e(e, "loadAndPlaySong failed for '${song.title}'")
                clearPreparingSongIfMatching(song.id)
                _toastEvents.emit(
                    context.getString(
                        R.string.player_playback_error,
                        "${song.title.take(24)} · ${e.message?.take(40) ?: "播放失败"}"
                    )
                )
            }
        }
    }

// buildMediaMetadataForSong moved to MediaItemBuilder

    private fun syncShuffleStateWithSession(enabled: Boolean) {
        val controller = mediaController ?: return
        val args = Bundle().apply {
            putBoolean(MusicNotificationProvider.EXTRA_SHUFFLE_ENABLED, enabled)
        }
        controller.sendCustomCommand(
            SessionCommand(MusicNotificationProvider.CUSTOM_COMMAND_SET_SHUFFLE_STATE, Bundle()),
            args
        )
    }

    fun toggleShuffle(currentSongOverride: Song? = null) {
        cancelPendingFullQueuePlayback()
        val currentQueue = _playerUiState.value.currentPlaybackQueue.toList()
        val currentSong = currentSongOverride
            ?: playbackStateHolder.stablePlayerState.value.currentSong
            ?: mediaController?.currentMediaItem?.let { resolveSongFromMediaItem(it) }
            ?: currentQueue.firstOrNull()

        playbackStateHolder.toggleShuffle(
            currentSongs = currentQueue,
            currentSong = currentSong,
            currentQueueSourceName = _playerUiState.value.currentQueueSourceName,
            updateQueueCallback = { newQueue ->
                _playerUiState.update { it.copy(currentPlaybackQueue = newQueue.toPlaybackQueue()) }
            }
        )
    }

    fun cycleRepeatMode() {
        playbackStateHolder.cycleRepeatMode()
    }

    /** 快速切换预设倍速 */
    fun cyclePlaybackSpeed() {
        val speeds = listOf(0.5f, 0.8f, 1f, 1.2f, 1.5f)
        val currentIndex = speeds.indexOf(_playbackSpeed.value).coerceAtLeast(0)
        val nextSpeed = speeds[(currentIndex + 1) % speeds.size]
        setPlaybackSpeed(nextSpeed)
    }

    /** 精确设置倍速（详细调节界面用） */
    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2f)
        val previousSpeed = _playbackSpeed.value
        _playbackSpeed.value = clamped
        // ⚡ 变速归变速、变调归变调：联动开启时音高跟随倍速；关闭时保留用户
        //    独立设置的音调（此前关闭联动会强制回到原调，独立变调会被吃掉）。
        val pitch = if (pitchFollowSpeed.value) clamped else _playbackPitch.value
        // 直接作用于播放引擎（记住倍速并在在线流就绪时自动恢复）
        try {
            dualPlayerEngine.setPlaybackSpeed(clamped, pitch)
        } catch (_: Exception) {}
        viewModelScope.launch { playbackExtrasPreferences.setPlaybackSpeed(clamped) }
        // ⚡ Hi-Fi 的浮点输出路径不应用 PlaybackParameters：倍速 ≠ 1.0× 时引擎会自动
        //    临时关闭浮点输出（Hi-Fi 其它处理链保留），回到原速自动恢复。这里给一次轻提示，
        //    避免用户误以为 Hi-Fi 失效。
        if (previousSpeed == 1f && clamped != 1f && dualPlayerEngine.hiFiSuspendedBySpeed) {
            viewModelScope.launch {
                _toastEvents.emit(context.getString(R.string.player_hifi_suspended_by_speed))
            }
        }
        // 同步到 MediaSession（通知/蓝牙倍速显示）
        mediaController?.let { controller ->
            val args = Bundle().apply {
                putFloat(MusicNotificationProvider.EXTRA_PLAYBACK_SPEED, clamped)
                putFloat(MusicNotificationProvider.EXTRA_PLAYBACK_PITCH, pitch)
            }
            controller.sendCustomCommand(
                SessionCommand(MusicNotificationProvider.CUSTOM_COMMAND_SET_PLAYBACK_SPEED, Bundle.EMPTY),
                args
            )
        }
    }

    private suspend fun setFavoriteStatusEverywhere(songId: String, isFavorite: Boolean) {
        musicRepository.setFavoriteStatus(songId, isFavorite)
    }

    /**
     * 同步网易云红心状态（已登录且歌曲有 neteaseId 时生效）
     */
    private suspend fun syncNeteaseLike(song: Song, isFavorite: Boolean) {
        val neteaseId = song.neteaseId ?: return
        // 登录态：设置页登录（NeteaseApiService）或内置 SDK 会话（NcmSession）任一即认为已登录
        val sessionLogin = net.moriafly.ncm.NcmSession.INSTANCE?.isLogin == true
        if (!neteaseRepository.isLoggedIn && !sessionLogin) {
            _toastEvents.emit(AppLocaleManager.getString(R.string.ui_sign_in_to_netease_in_settings_to_sync_liked_songs))
            return
        }
        // cookie 优先取设置页登录的完整 cookie；没有则用内置 SDK 会话拼接兜底
        var cookie = neteaseRepository.getCookieString()
        if (cookie.isBlank()) {
            cookie = net.moriafly.ncm.NcmSession.INSTANCE?.cookies?.entries
                ?.joinToString("; ") { "${it.key}=${it.value}" } ?: ""
        }
        if (cookie.isBlank()) {
            _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_get_cookie_please_sign_in_again))
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val result = personalFmApi.likeSong(
                neteaseSongId = neteaseId,
                like = isFavorite,
                cookie = cookie
            )
            result.onSuccess { ok ->
                if (!ok) {
                    _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_sync_netease_likes_check_your_sign_in))
                }
            }.onFailure { err ->
                Timber.e(err, "syncNeteaseLike: failed for song=$neteaseId isFavorite=$isFavorite")
                _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_sync_netease_likes, (err.message).toString()))
            }
        }
    }

    fun toggleFavorite() {
        val currentSong = playbackStateHolder.stablePlayerState.value.currentSong ?: return
        val stationUuid = RadioStationMedia.stationUuid(currentSong.id)
        if (stationUuid != null) {
            viewModelScope.launch {
                runCatching { setRadioFavorite(currentSong, stationUuid, target = null) }
            }
            return
        }
        viewModelScope.launch {
            var favoriteSongId = resolveFavoriteSongId(currentSong)
            var cloudRecordJustCreated = false

            // ── Cloud / URL songs: persist first if needed ──────
            if (favoriteSongId == null && isCloudPlaybackSong(currentSong)) {
                persistCloudSongIfNeeded(currentSong)?.let { (id, created) ->
                    favoriteSongId = id
                    cloudRecordJustCreated = created
                }
            }

            if (favoriteSongId == null) return@launch

            val currentlyFavorite = favoriteSongIds.value.contains(favoriteSongId)
            // ⚡ 刚落库且存在修复前误写的「幻影收藏行」（favorites 有 id 但歌曲不在库）：
            //    视为用户当初已收藏，本次点击保持收藏态（红心此前显示为未收藏）
            val targetFavoriteState =
                if (cloudRecordJustCreated && currentlyFavorite) true else !currentlyFavorite
            setFavoriteStatusEverywhere(favoriteSongId, targetFavoriteState)

            // ── 同步网易云红心 ──────
            syncNeteaseLike(currentSong, targetFavoriteState)
        }
    }

    fun toggleFavoriteSpecificSong(song: Song, removing: Boolean = false) {
        val stationUuid = RadioStationMedia.stationUuid(song.id)
        if (stationUuid != null) {
            viewModelScope.launch {
                runCatching {
                    setRadioFavorite(song, stationUuid, target = if (removing) false else null)
                }
            }
            return
        }
        viewModelScope.launch {
            var favoriteSongId = resolveFavoriteSongId(song)
            var cloudRecordJustCreated = false

            if (favoriteSongId == null && isCloudPlaybackSong(song)) {
                persistCloudSongIfNeeded(song)?.let { (id, created) ->
                    favoriteSongId = id
                    cloudRecordJustCreated = created
                }
            }

            if (favoriteSongId == null) return@launch

            val currentlyFavorite = favoriteSongIds.value.contains(favoriteSongId)
            val targetFavoriteState = when {
                removing -> false
                cloudRecordJustCreated && currentlyFavorite -> true
                else -> !currentlyFavorite
            }
            setFavoriteStatusEverywhere(favoriteSongId, targetFavoriteState)

            // ── 同步网易云红心 ──────
            syncNeteaseLike(song, targetFavoriteState)
        }
    }

    /** 切换/设置电台收藏；只更新 DataStore，不触碰媒体库数据库。 */
    private suspend fun setRadioFavorite(song: Song, stationUuid: String, target: Boolean?) {
        val known = runCatching { radioRepository.knownStation(stationUuid) }.getOrNull()
        val fallback = RadioStationMedia.toStation(stationUuid, song).let { station ->
            if (station.name.isBlank()) station.copy(name = song.title.ifBlank { "Radio" }) else station
        }
        val base = known?.takeIf { it.streamUrl.isNotBlank() } ?: fallback
        val station = if (base.streamUrl.isBlank()) base.copy(streamUrl = song.contentUriString) else base
        if (station.streamUrl.isBlank()) return
        if (target == null) {
            radioRepository.toggleFavorite(station)
        } else {
            radioRepository.setFavorite(station, target)
        }
    }

    /**
     * 旧版本曾把收藏的电台以云端歌曲形式写进媒体库（parent_directory_path/cloud_source=radio）。
     * 启动后把这些条目迁移到 RadioLibraryStore 收藏并从媒体库删除，电台只显示在电台首页顶部。
     */
    private suspend fun migrateLegacyRadioLibrarySongs() {
        val legacySongs = runCatching { musicRepository.getLegacyRadioLibrarySongs() }.getOrNull().orEmpty()
        if (legacySongs.isEmpty()) return
        legacySongs.forEach { song ->
            val streamUrl = song.contentUriString.trim()
            if (!streamUrl.startsWith("http://", ignoreCase = true) &&
                !streamUrl.startsWith("https://", ignoreCase = true)
            ) {
                return@forEach
            }
            val station = RadioStation(
                uuid = "legacy-" + java.lang.Integer.toHexString(streamUrl.hashCode()),
                name = song.title.ifBlank { song.album.ifBlank { "Radio" } },
                streamUrl = streamUrl,
                favicon = song.albumArtUriString,
                tags = listOfNotNull(song.genre?.takeIf { it.isNotBlank() }),
                bitrateKbps = (song.bitrate ?: 0) / 1000,
                isHls = song.mimeType == androidx.media3.common.MimeTypes.APPLICATION_M3U8
            )
            runCatching { radioRepository.setFavorite(station, true) }
        }
        runCatching { musicRepository.removeLegacyRadioLibrarySongs() }
    }

    fun downloadSong(song: Song) {
        // 优先复用播放链路已解析的真实流 URL（正在播放/刚播过的歌曲）：
        // 完全绕过网易云 API 限速锁与落雪 JS 引擎，下载不抢占播放资源。
        // 无缓存时回落官方 API + 落雪引擎正常解析。
        val cachedUrl = runCatching {
            val contentUri = song.contentUriString
            if (contentUri.isBlank()) null
            else {
                val uri = android.net.Uri.parse(contentUri)
                when (uri.scheme?.lowercase()) {
                    "http", "https" -> uri.toString()
                    "netease", "cloud", "qqmusic", "navidrome", "jellyfin", "gdrive", "telegram", "bilibili" ->
                        dualPlayerEngine.getResolvedStreamUri(uri)?.toString()
                    else -> null
                }
            }
        }.getOrNull()

        musicDownloadServiceProvider.get().startDownload(song, cachedUrl) { success ->
            _toastEvents.tryEmit(
                if (success) AppLocaleManager.getString(R.string.ui_download_complete, (song.title).toString()) else AppLocaleManager.getString(R.string.ui_download_failed, (song.title).toString())
            )
        }
    }

    /** 暂停下载（已下载的部分保留，继续时会断点续传） */
    fun pauseDownload(songId: String) {
        musicDownloadServiceProvider.get().pauseDownload(songId)
    }

    /** 继续被暂停 / 重试失败的下载 */
    fun resumeDownload(songId: String) {
        musicDownloadServiceProvider.get().resumeDownload(songId)
    }

    /** 取消下载并清理临时文件 */
    fun cancelDownload(songId: String) {
        musicDownloadServiceProvider.get().cancelDownload(songId)
    }

    /** 仅移除「已下载」记录（不删文件，用于下载管理里的「清除已完成」） */
    fun removeDownload(songId: String) {
        musicDownloadServiceProvider.get().removeDownload(songId)
    }

    /**
     * 批量下载（媒体库 / 队列多选）：只把**在线歌曲**加入下载队列，
     * 本地歌曲直接跳过并在提示里说明数量（本地歌本来就在设备上，无需下载）。
     */
    fun downloadSongs(songs: List<Song>) {
        val service = musicDownloadServiceProvider.get()
        val online = songs.filter { service.isOnlineSong(it) }
        val skippedLocal = songs.size - online.size
        if (online.isEmpty()) {
            _toastEvents.tryEmit(AppLocaleManager.getString(R.string.ui_the_selected_songs_are_local_and_do_not_need_downloading))
            return
        }
        online.forEach { song -> service.startDownload(song, preferredUrl = null, onFinished = null) }
        _toastEvents.tryEmit(
            buildString {
                append(AppLocaleManager.getString(R.string.ui_added_to_download_queue_songs, (online.size).toString()))
                if (skippedLocal > 0) append(AppLocaleManager.getString(R.string.ui_skipped_local_songs, (skippedLocal).toString()))
            }
        )
    }

    private suspend fun resolveFavoriteSongId(song: Song?): String? {
        song ?: return null
        // 电台收藏写入 RadioLibraryStore，绝不进入媒体库 favorites/songs 表。
        if (RadioStationMedia.isStation(song.id)) return null
        if (song.id.toLongOrNull() != null) {
            // ⚡ 数值 id 不能直接返回：在线搜索歌曲的 id 是 19 位稳定哈希（纯数字但不在
            //    媒体库中），直接返回会导致收藏只写 favorites 表、歌曲永远不入库。
            //    先确认库中真实存在；不存在则继续走下方云端歌曲判定链路。
            val existsInLibrary = runCatching {
                musicRepository.getSong(song.id).first() != null
            }.getOrDefault(false)
            if (existsInLibrary) {
                return song.id
            }
        }

        // ── Cloud / JS-engine songs ─────────────────────────────────────
        // ⚡ 同样识别 netease:// 占位与 daily_ 前缀（每日推荐未解析歌曲），否则判为
        //    本地路径查找，永远找不到 id，收藏按钮静默无反应。
        val isCloudSong = song.id.startsWith("cloud://", ignoreCase = true) ||
            song.id.startsWith("netease://", ignoreCase = true) ||
            song.id.startsWith("daily_", ignoreCase = true) ||
            song.neteaseId != null ||
            song.contentUriString.startsWith("http://", ignoreCase = true) ||
            song.contentUriString.startsWith("https://", ignoreCase = true) ||
            song.contentUriString.startsWith("netease://", ignoreCase = true) ||
            // ⚡ cloud://lx/{json} 占位（在线搜索/歌单整队入列的歌曲）：id 是纯数字哈希、
            //    neteaseId 为空，必须靠 contentUri 的 cloud:// 前缀识别为云端歌曲
            song.contentUriString.startsWith("cloud://", ignoreCase = true)

        if (isCloudSong) {
            // Try title+artist match against cloud song table (source_type = 7)
            val cloudId = musicRepository.getCloudSongIdByTitleArtist(
                title = song.title.ifBlank { "" },
                artist = song.artist.ifBlank { "" }
            )
            if (cloudId != null) return cloudId

            // Try the legacy content-uri path (in case a cloud://lx/{json} uri was already tracked)
            for (candidate in listOfNotNull(song.contentUriString).filter { it.isNotBlank() }) {
                musicRepository.getSongIdByContentUri(candidate)?.let { return it.toString() }
            }

            // Not persisted yet — we still return a deterministic "would-be" ID so callers
            // can create the record first, then toggle favorite status.
            // But since the resolver contract is "only return an ID that actually exists",
            // we return null here and let toggleFavorite handle the create-before-toggle path.
            return null
        }

        val contentUriCandidates = buildList {
            if (song.id.startsWith(EXTERNAL_SONG_ID_PREFIX)) {
                add(song.id.removePrefix(EXTERNAL_SONG_ID_PREFIX))
            }
            add(song.contentUriString)
        }.filter { it.isNotBlank() }.distinct()

        for (candidate in contentUriCandidates) {
            musicRepository.getSongIdByContentUri(candidate)?.let { return it.toString() }
            parseMediaStoreAudioId(candidate)?.let { return it.toString() }
        }

        val pathCandidates = buildList {
            add(song.path)
            contentUriCandidates.forEach { candidate ->
                parseFileUriPath(candidate)?.let(::add)
            }
        }.filter { it.isNotBlank() }.distinct()

        for (candidate in pathCandidates) {
            musicRepository.getSongByPath(candidate)?.id?.takeIf { it.toLongOrNull() != null }?.let {
                return it
            }
        }

        return null
    }

    /**
     * Returns true if the song looks like a cloud/JS-engine song (played via URL,
     * not from local storage). Used to decide whether we need to persist the song
     * before toggling its favorite status.
     * ⚡ 必须识别 netease:// 占位与 daily_ 前缀：每日推荐队列中未解析的歌曲
     *    用 netease://{id} 占位（播放到那首才解析成 http URL），否则收藏会静默无反应。
     */
    private fun isCloudPlaybackSong(song: Song): Boolean {
        if (RadioStationMedia.isStation(song.id)) return false
        return song.id.toLongOrNull() == null && (
            song.id.startsWith("cloud://", ignoreCase = true) ||
                song.id.startsWith("netease://", ignoreCase = true) ||
                song.id.startsWith("daily_", ignoreCase = true) ||
                song.neteaseId != null ||
                song.contentUriString.startsWith("http://", ignoreCase = true) ||
                song.contentUriString.startsWith("https://", ignoreCase = true) ||
                song.contentUriString.startsWith("netease://", ignoreCase = true) ||
                song.contentUriString.startsWith("cloud://", ignoreCase = true)
            ) || (
            // ⚡ 数值 id 但不在媒体库中的云端歌曲（在线搜索的 19 位稳定哈希 id）：
            //    contentUri 是 http 直链或 cloud://lx 占位，而非本地 content://media/ 路径。
            //    这类歌曲收藏前同样需要先落库。
            song.id.toLongOrNull() != null && (
                song.contentUriString.startsWith("http://", ignoreCase = true) ||
                    song.contentUriString.startsWith("https://", ignoreCase = true) ||
                    song.contentUriString.startsWith("cloud://", ignoreCase = true)
                )
            )
    }

    /**
     * Persists basic metadata of a currently-playing cloud song so it can be favorited.
     * 返回 (歌曲 id, 是否本次新建记录)；null 表示不适用/落库失败。
     */
    private suspend fun persistCloudSongIfNeeded(song: Song): Pair<String, Boolean>? {
        // 电台不再入库到媒体库。
        if (RadioStationMedia.isStation(song.id)) return null
        if (!isCloudPlaybackSong(song)) return null
        val title = song.title.ifBlank { return null }
        val artist = song.artist.ifBlank { "" }

        // Already persisted?
        musicRepository.getCloudSongIdByTitleArtist(title, artist)?.let { return Pair(it, false) }

        val isRadio = song.id.startsWith("radio://")

        // 提取可直接播放的 http(s) URL 作为 directPlayUrl
        val directPlayUrl = if (
            song.contentUriString.startsWith("http://", ignoreCase = true) ||
            song.contentUriString.startsWith("https://", ignoreCase = true)
        ) {
            song.contentUriString
        } else {
            null
        }

        // ⚡ cloud://lx/{json} 占位歌曲（在线搜索/歌单入列）：解码出完整 LxSongInfo 走
        //    saveCloudSong —— 落库 id 用与搜索队列一致的稳定哈希（"lx_song_"+平台id|歌名|歌手），
        //    且保留真实音源 source，之后从媒体库播放能按原音源重新解析。
        if (!isRadio && song.contentUriString.startsWith("cloud://lx/", ignoreCase = true)) {
            val lxInfo = runCatching { decodeLxSongInfoFromPlaceholderUri(song.contentUriString) }.getOrNull()
            if (lxInfo != null && lxInfo.name.isNotBlank()) {
                val savedId = runCatching { musicRepository.saveCloudSong(lxInfo) }.getOrNull()
                if (savedId != null && savedId > 0L) {
                    return Pair(savedId.toString(), true)
                }
            }
        }

        // ⚡ 网易云直链点播歌曲（wy 音源）：合成 LxSongInfo 走 saveCloudSong，
        //    落库 id 同样与队列稳定哈希对齐（saveCloudSong 内部用相同哈希算法），
        //    contentUri 落为 netease://{id} 官方可解析格式。
        val neteaseId = song.neteaseId
        if (!isRadio && neteaseId != null && neteaseId > 0L) {
            val lxInfo = LxSongInfo(
                id = neteaseId.toString(),
                name = title,
                singer = artist,
                albumName = song.album,
                duration = song.duration,
                pic = song.albumArtUriString.orEmpty(),
                source = "wy"
            )
            val savedId = runCatching { musicRepository.saveCloudSong(lxInfo) }.getOrNull()
            if (savedId != null && savedId > 0L) {
                return Pair(savedId.toString(), true)
            }
        }

        // Not yet saved — create the minimal record
        val songId = musicRepository.saveCloudSongBasic(
            title = title,
            artist = artist,
            album = if (song.album.isNotBlank()) song.album else title,
            albumArt = song.albumArtUriString,
            duration = song.duration,
            directPlayUrl = directPlayUrl,
            neteaseIdRaw = neteaseId,
            isRadio = isRadio
        )
        return Pair(songId.toString(), true)
    }

    /**
     * 解码 cloud://lx/{urlEncoded JSON} 占位 URI 为 [LxSongInfo]。
     * JSON 键与 [LxMusicViewModel.buildLxPlaceholderUri] / saveCloudSong 的
     * buildCloudContentUri 保持一致（id/songmid/hash/name/singer/artistIds/album/pic/duration/source）。
     */
    private fun decodeLxSongInfoFromPlaceholderUri(uri: String): LxSongInfo? {
        if (!uri.startsWith("cloud://lx/", ignoreCase = true)) return null
        val jsonText = runCatching {
            java.net.URLDecoder.decode(uri.removePrefix("cloud://lx/"), "UTF-8")
        }.getOrNull() ?: return null
        val json = runCatching { org.json.JSONObject(jsonText) }.getOrNull() ?: return null
        return LxSongInfo(
            id = json.optString("id"),
            songmid = json.optString("songmid"),
            hash = json.optString("hash"),
            name = json.optString("name"),
            singer = json.optString("singer"),
            artistIds = json.optString("artistIds"),
            albumName = json.optString("album"),
            duration = json.optLong("duration", 0L),
            pic = json.optString("pic"),
            source = json.optString("source")
        )
    }

    /**
     * 构造 cloud://lx/{urlEncoded JSON} 占位 URI（[decodeLxSongInfoFromPlaceholderUri] 的逆运算）。
     * JSON 键与 [LxMusicViewModel.buildLxPlaceholderUri] 完全一致，播放时由 JS 音源引擎
     * 统一解析新鲜直链（用户导入的 JS 源优先，官方内置源兜底）。
     */
    private fun LxSongInfo.toLxPlaceholderUri(targetSource: String): String {
        val songJson = org.json.JSONObject().apply {
            put("id", id)
            put("songmid", songmid)
            put("hash", hash)
            put("name", name)
            put("singer", singer)
            put("artistIds", artistIds)
            put("album", albumName)
            put("pic", pic)
            put("duration", duration)
            put("source", targetSource)
        }
        val encoded = java.net.URLEncoder.encode(songJson.toString(), "UTF-8")
            .replace("+", "%20")
        return "cloud://lx/$encoded"
    }

    private fun parseMediaStoreAudioId(uriString: String): Long? {
        val normalizedUri = uriString.substringBefore('?').substringBefore('#')
        if (
            !normalizedUri.startsWith("content://media/", ignoreCase = true) ||
            !normalizedUri.contains("/audio/media/", ignoreCase = true)
        ) {
            return null
        }

        return normalizedUri.substringAfterLast('/').toLongOrNull()?.takeIf { it > 0L }
    }

    private fun parseFileUriPath(uriString: String): String? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return uri.takeIf { it.scheme == "file" }?.path?.takeIf { it.isNotBlank() }
    }

    /** Queues [song] the way the swipe-to-queue setting says. */
    fun queueSongFromSwipe(song: Song) {
        when (swipeToQueueAction.value) {
            com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.OFF -> return
            com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.ADD_TO_QUEUE ->
                addSongToQueue(song)
            com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.PLAY_NEXT ->
                addSongNextToQueue(song)
            com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.PLAY_LAST ->
                appendCloudSongsToQueue(listOf(song))
        }
    }

    fun addSongToQueue(song: Song) {
        if (blockedByListenTogether(song)) return
        val mediaItem = buildPlaybackMediaItem(song)
        // ⚡ 首屏队列仍在后台回填时先缓冲，避免破坏 `mediaItemCount == 1` 守卫（详见 pendingQueueAppendBuffer）
        if (isQueueStillBuilding()) {
            pendingQueueAppendBuffer.add(mediaItem)
            return
        }
        mediaController?.let { controller ->
            controller.addMediaItem(mediaItem)
            // Queue UI is synced via onTimelineChanged listener
        }
    }

    /**
     * ⚡ 批量追加在线歌曲到播放队列尾部（供「在线搜索 → 后台补拉后续分页」使用）。
     * 一次提交整批，减少时间线变更次数；若首屏队列仍在后台回填，则先缓冲、
     * 待回填完成后统一追加（详见 [pendingQueueAppendBuffer]）。
     */
    fun appendCloudSongsToQueue(songs: List<Song>) {
        if (songs.isEmpty() || blockedByListenTogether(songs)) return
        val items = songs.map { buildPlaybackMediaItem(it) }
        val controller = mediaController
        if (isQueueStillBuilding() || controller == null) {
            pendingQueueAppendBuffer.addAll(items)
            return
        }
        controller.addMediaItems(items)
        // Queue UI is synced via onTimelineChanged listener
    }

    /** 两阶段队列构建（秒起播 + 后台回填）是否仍在进行中 */
    private fun isQueueStillBuilding(): Boolean =
        pendingQueueSegmentsJob?.isActive == true || fullQueueFillJob?.isActive == true

    /**
     * 把已解析出直链的在线歌曲追加到当前播放队列（不打断当前播放）。
     * 供在线搜索"整队播放"使用：点击某首搜索结果后，其余结果解析完成后逐个入队。
     * 与 [playUrl] 保持相同的 Song 构造逻辑（netease:// 走 id、其余走直链）。
     */
    fun enqueueCloudSong(
        url: String,
        title: String,
        artist: String = "",
        cover: String = "",
        songId: String? = null,
        bilibiliBvid: String? = null
    ) {
        val song = buildCloudSong(url, title, artist, cover, songId, bilibiliBvid) ?: return
        addSongToQueue(song)
    }

    /**
     * 由云端/在线播放参数构造队列用 Song，供 [enqueueCloudSong] 与「搜索结果整列播放」
     * 的原子建队共用。占位/自定义 scheme（cloud://lx/{json}、netease://、bilibili:// 等）
     * 原样保留，由 DualPlayerEngine 懒解析新鲜直链。
     * 返回 null 表示参数无效（url 为空）。
     */
    fun buildCloudSong(
        url: String,
        title: String,
        artist: String = "",
        cover: String = "",
        songId: String? = null,
        bilibiliBvid: String? = null,
        lxSource: String? = null,
        platformSongId: String? = null,
        durationMs: Long = 0L
    ): Song? {
        val sanitizedUrl = url.trim()
            .replace("[\\x00-\\x1F\\x7F]".toRegex(), "")
        if (sanitizedUrl.isBlank()) return null
        val id = songId.takeIf { !it.isNullOrBlank() } ?: "cloud://${System.currentTimeMillis()}"
        val parsedNeteaseId = id.toLongOrNull()
        // ⚡ 真实直链（http/https）优先保留：搜索点播传入的 songId 是 getStableSongId()/
        //    stablePositiveHash() 生成的 19 位纯数字哈希，会被 toLongOrNull() 误判成网易云 id。
        //    若此时用哈希覆盖掉已解析好的可播放直链（改写成 netease://{哈希}），代理会拿哈希
        //    去请求网易云官方 API → 404 → ExoPlayer ERROR_CODE_IO_BAD_HTTP_STATUS 跳歌。
        val isDirectPlayableUrl = sanitizedUrl.startsWith("http://", ignoreCase = true) ||
            sanitizedUrl.startsWith("https://", ignoreCase = true)
        // ⚡ 占位/自定义 scheme（cloud://lx/{json}、netease://、bilibili://、qq:// 等）
        //    必须原样保留，由 DualPlayerEngine 懒解析。否则 stableId（hash 数字串）会被
        //    toLongOrNull 误判成网易云 id，把占位覆盖成 netease://{hash} → 播放时解析失败跳歌。
        val contentUri = when {
            sanitizedUrl.startsWith("netease://", ignoreCase = true) ||
                sanitizedUrl.startsWith("cloud://", ignoreCase = true) ||
                sanitizedUrl.startsWith("kgaudio://", ignoreCase = true) ||
                sanitizedUrl.startsWith("qqmusic://", ignoreCase = true) ||
                sanitizedUrl.startsWith("qq://", ignoreCase = true) ||
                sanitizedUrl.startsWith("kw://", ignoreCase = true) ||
                sanitizedUrl.startsWith("bilibili://", ignoreCase = true) -> sanitizedUrl
            !isDirectPlayableUrl && parsedNeteaseId != null && parsedNeteaseId > 0 -> "netease://$parsedNeteaseId"
            else -> sanitizedUrl
        }
        // neteaseId 只从最终 contentUri 提取（hash 不等于真实网易云 id）
        var effectiveNeteaseId = contentUri.removePrefix("netease://").toLongOrNull()?.takeIf { it > 0 }
        // ⚡ 搜索点播保留真实直链时会丢失平台信息：wy 音源时把平台歌曲 id 透传为
        //    neteaseId，播放器才能识别网易云平台（评论按钮 / 红心同步 / 下载链路）。
        if (effectiveNeteaseId == null && lxSource == "wy") {
            effectiveNeteaseId = platformSongId?.toLongOrNull()?.takeIf { it > 0 }
        }
        val normalizedLxSource = lxSource?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        val resolvedCloudSource = normalizedLxSource ?: when {
            !bilibiliBvid.isNullOrBlank() -> "bilibili"
            effectiveNeteaseId != null -> "wy"
            contentUri.startsWith("kgaudio://") -> "kg"
            contentUri.startsWith("kw://") -> "kw"
            contentUri.startsWith("qq://") || contentUri.startsWith("qqmusic://") -> "tx"
            contentUri.startsWith("bilibili://") -> "bilibili"
            contentUri.startsWith("netease://") -> "wy"
            contentUri.startsWith("cloud://lx/") -> runCatching {
                val raw = contentUri.removePrefix("cloud://lx/")
                val decoded = java.net.URLDecoder.decode(raw, "UTF-8")
                org.json.JSONObject(decoded).optString("source").takeIf { it.isNotBlank() }
            }.getOrNull()
            else -> null
        }
        val resolvedSourceType = when (resolvedCloudSource) {
            "wy", "netease" -> com.theveloper.pixelplay.data.database.SourceType.NETEASE
            "tx", "qq", "qqmusic" -> com.theveloper.pixelplay.data.database.SourceType.QQMUSIC
            "bilibili" -> com.theveloper.pixelplay.data.database.SourceType.BILIBILI
            null -> com.theveloper.pixelplay.data.database.SourceType.fromContentUri(contentUri)
            else -> com.theveloper.pixelplay.data.database.SourceType.CLOUD_LX
        }
        val resolvedCloudId = platformSongId?.takeIf { it.isNotBlank() }
            ?: effectiveNeteaseId?.toString()
            ?: id.takeIf { it.isNotBlank() && !it.startsWith("cloud://") }
        return Song(
            id = id,
            title = title.ifBlank { "Cloud Track" },
            artist = artist.ifBlank { "Unknown Artist" },
            artistId = 0L,
            album = "",
            albumId = 0L,
            path = "",
            contentUriString = contentUri,
            albumArtUriString = cover.takeIf { it.isNotBlank() },
            duration = durationMs,
            mimeType = null,
            bitrate = null,
            sampleRate = null,
            neteaseId = effectiveNeteaseId,
            bilibiliBvid = bilibiliBvid?.takeIf { it.isNotBlank() },
            sourceType = resolvedSourceType,
            cloudSource = resolvedCloudSource,
            cloudId = resolvedCloudId
        )
    }

    fun addSongNextToQueue(song: Song) {
        mediaController?.let { controller ->
            val mediaItem = buildPlaybackMediaItem(song)

            val insertionIndex = if (controller.currentMediaItemIndex != C.INDEX_UNSET) {
                (controller.currentMediaItemIndex + 1).coerceAtMost(controller.mediaItemCount)
            } else {
                controller.mediaItemCount
            }

            controller.addMediaItem(insertionIndex, mediaItem)
            // Queue UI is synced via onTimelineChanged listener
        }
    }

    private fun buildPlaybackMediaItem(song: Song, playlistId: String? = null): MediaItem {
        // ⚡ 队列项同样优先本地已下载文件：避免自动切到下一首已下载歌曲时
        // 仍走已过期的网络 URL 导致"下载后无法播放"。
        val baseItem = localDownloadPlaybackUri(song)?.let { localUri ->
            val built = MediaItemBuilder.build(song)
            if (built.localConfiguration?.uri?.scheme ==
                com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry.SCHEME
            ) {
                built
            } else {
                com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry
                    .registerSongUri(localUri.toString(), song.id)
                built.buildUpon().setUri(localUri).build()
            }
        } ?: MediaItemBuilder.build(song)
        if (playlistId == null) {
            return baseItem
        }

        val mergedExtras = Bundle(baseItem.mediaMetadata.extras ?: Bundle()).apply {
            putString("playlistId", playlistId)
        }

        return baseItem.buildUpon()
            .setMediaMetadata(
                baseItem.mediaMetadata.buildUpon()
                    .setExtras(mergedExtras)
                    .build()
            )
            .build()
    }

    // =====================================================
    // Multi-Selection Batch Operations
    // =====================================================

    /**
     * Plays all selected songs, preserving their selection order.
     * Clears selection after starting playback.
     */
    fun onSongListTap(
        song: Song,
        contextSongs: List<Song>,
        queueName: String = "Current Context",
        isVoluntaryPlay: Boolean = true,
        playlistId: String? = null,
        source: PlaybackQueueSource? = null
    ) {
        showAndPlaySong(
            song = song,
            contextSongs = contextSongs,
            queueName = queueName,
            isVoluntaryPlay = isVoluntaryPlay,
            playlistId = playlistId,
            source = source
        )
    }

    /** Library list tap: keeps the library order queue behaviour. */
    fun onSongListTapFromLibrary(
        song: Song,
        queueName: String = "Library",
        isVoluntaryPlay: Boolean = true
    ) {
        showAndPlaySongFromLibrary(song, queueName, isVoluntaryPlay)
    }

    /** Favorites list tap: keeps the favorites order queue behaviour. */
    fun onSongListTapFromFavorites(
        song: Song,
        queueName: String = "Liked Songs",
        isVoluntaryPlay: Boolean = true
    ) {
        showAndPlaySongFromFavorites(song, queueName, isVoluntaryPlay)
    }

    fun onSongListTapPlaySongs(
        songsToPlay: List<Song>,
        startSong: Song,
        queueName: String = "None",
        playlistId: String? = null,
        startIndex: Int? = null,
        source: PlaybackQueueSource? = null
    ) {
        playSongs(songsToPlay, startSong, queueName, playlistId, startIndex = startIndex, source = source)
    }

    fun hideSongs(
        songs: List<Song>,
        onSelectionFinished: () -> Unit = { multiSelectionStateHolder.clearSelection() }
    ) {
        onSelectionFinished()
    }

    fun playSelectedSongs(
        songs: List<Song>,
        onSelectionFinished: () -> Unit = { multiSelectionStateHolder.clearSelection() }
    ) {
        if (songs.isEmpty()) return
        playSongs(songs, songs.first(), "Selected Songs")
        onSelectionFinished()
    }

    /**
     * Adds all selected songs to the end of the queue.
     * Clears selection after adding.
     */
    fun addSelectedToQueue(
        songs: List<Song>,
        onSelectionFinished: () -> Unit = { multiSelectionStateHolder.clearSelection() }
    ) {
        songs.forEach { addSongToQueue(it) }
        viewModelScope.launch {
            val n = songs.size
            _toastEvents.emit(
                context.resources.getQuantityString(R.plurals.n_songs_added_to_queue, n, n),
            )
        }
        onSelectionFinished()
    }

    /** Adds all selected songs to the end of the queue. */
    fun addSelectedLast(
        songs: List<Song>,
        onSelectionFinished: () -> Unit = { multiSelectionStateHolder.clearSelection() }
    ) {
        songs.forEach { addSongToQueue(it) }
        viewModelScope.launch {
            val n = songs.size
            _toastEvents.emit(
                context.resources.getQuantityString(R.plurals.n_songs_added_to_queue, n, n),
            )
        }
        onSelectionFinished()
    }

    /**
     * Adds all selected songs to play next, preserving selection order.
     * Songs are inserted in reverse order so they play in the correct sequence.
     * Clears selection after adding.
     */
    fun addSelectedAsNext(
        songs: List<Song>,
        onSelectionFinished: () -> Unit = { multiSelectionStateHolder.clearSelection() }
    ) {
        songs.reversed().forEach { addSongNextToQueue(it) }
        viewModelScope.launch {
            val n = songs.size
            _toastEvents.emit(
                context.resources.getQuantityString(R.plurals.n_songs_will_play_next, n, n),
            )
        }
        onSelectionFinished()
    }

    fun playSelectedAlbums(albums: List<Album>) {
        if (albums.isEmpty()) return
        viewModelScope.launch {
            try {
                val resolvedSelection = resolveSelectedAlbumSongs(albums)
                if (resolvedSelection.songs.isEmpty()) {
                    _toastEvents.emit(context.getString(R.string.player_no_playable_songs_in_albums))
                    return@launch
                }

                val queueName = if (resolvedSelection.albums.size == 1) {
                    resolvedSelection.albums.first().title
                } else {
                    context.getString(R.string.player_queue_name_selected_albums)
                }

                playSongs(resolvedSelection.songs, resolvedSelection.songs.first(), queueName, null)
                _isSheetVisible.value = true

                if (resolvedSelection.wasTrimmed) {
                    _toastEvents.emit(
                        context.getString(R.string.player_only_first_n_albums_queued, MAX_ALBUM_BATCH_SELECTION),
                    )
                } else {
                    _toastEvents.emit(
                        context.getString(
                            R.string.player_albums_queued_format,
                            resolvedSelection.albums.size,
                            resolvedSelection.songs.size,
                        ),
                    )
                }
            } catch (e: Exception) {
                Log.e("PlayerViewModel", "Error playing selected albums", e)
                _toastEvents.emit(context.getString(R.string.player_could_not_queue_albums))
            }
        }
    }

    fun addSelectedAlbumsAsNext(albums: List<Album>) {
        if (albums.isEmpty()) return

        viewModelScope.launch {
            try {
                val resolvedSelection = resolveSelectedAlbumSongs(albums)
                if (resolvedSelection.songs.isEmpty()) {
                    _toastEvents.emit("No playable songs found in selected albums")
                    return@launch
                }

                resolvedSelection.songs
                    .asReversed()
                    .forEach(::addSongNextToQueue)

                if (resolvedSelection.wasTrimmed) {
                    _toastEvents.emit("Only the first $MAX_ALBUM_BATCH_SELECTION albums were added as next")
                } else {
                    _toastEvents.emit("${resolvedSelection.albums.size} albums will play next")
                }
            } catch (e: Exception) {
                Log.e("PlayerViewModel", "Error adding selected albums as next", e)
                _toastEvents.emit("Could not add selected albums as next")
            }
        }
    }

    fun addSelectedAlbumsToQueue(albums: List<Album>) {
        if (albums.isEmpty()) return

        viewModelScope.launch {
            try {
                val resolvedSelection = resolveSelectedAlbumSongs(albums)
                if (resolvedSelection.songs.isEmpty()) {
                    _toastEvents.emit("No playable songs found in selected albums")
                    return@launch
                }

                resolvedSelection.songs.forEach(::addSongToQueue)

                if (resolvedSelection.wasTrimmed) {
                    _toastEvents.emit("Only the first $MAX_ALBUM_BATCH_SELECTION albums were added to queue")
                } else {
                    _toastEvents.emit("${resolvedSelection.albums.size} albums added to queue")
                }
            } catch (e: Exception) {
                Log.e("PlayerViewModel", "Error adding selected albums to queue", e)
                _toastEvents.emit("Could not add selected albums to queue")
            }
        }
    }

    fun queueAndPlaySelectedAlbums(albums: List<Album>) {
        playSelectedAlbums(albums)
    }

    /**
     * Adds all selected songs to favorites.
     * Clears selection after liking.
     */
    fun likeSelectedSongs(
        songs: List<Song>,
        onSelectionFinished: () -> Unit = { multiSelectionStateHolder.clearSelection() }
    ) {
        viewModelScope.launch {
            val favIds = favoriteSongIds.value.toMutableSet()
            var likedCount = 0
            songs.forEach { song ->
                if (!favIds.contains(song.id)) {
                    setFavoriteStatusEverywhere(song.id, true)
                    favIds.add(song.id)
                    likedCount++
                }
            }
            if (likedCount > 0) {
                _toastEvents.emit(
                    context.resources.getQuantityString(R.plurals.n_songs_added_to_favorites, likedCount, likedCount),
                )
            } else {
                _toastEvents.emit(context.getString(R.string.player_all_songs_already_in_favorites))
            }
            onSelectionFinished()
        }
    }

    /**
     * Removes all selected songs from favorites.
     * Clears selection after unliking.
     */
    fun unlikeSelectedSongs(
        songs: List<Song>,
        onSelectionFinished: () -> Unit = { multiSelectionStateHolder.clearSelection() }
    ) {
        viewModelScope.launch {
            val favIds = favoriteSongIds.value.toMutableSet()
            var unlikedCount = 0
            songs.forEach { song ->
                if (favIds.contains(song.id)) {
                    setFavoriteStatusEverywhere(song.id, false)
                    favIds.remove(song.id)
                    unlikedCount++
                }
            }
            if (unlikedCount > 0) {
                _toastEvents.emit(
                    context.resources.getQuantityString(
                        R.plurals.n_songs_removed_from_favorites,
                        unlikedCount,
                        unlikedCount,
                    ),
                )
            } else {
                _toastEvents.emit(context.getString(R.string.player_no_songs_were_in_favorites))
            }
            onSelectionFinished()
        }
    }

    /**
     * Shares all selected songs as a ZIP file.
     * Clears selection after initiating share.
     */
    fun shareSelectedAsZip(
        songs: List<Song>,
        onSelectionFinished: () -> Unit = { multiSelectionStateHolder.clearSelection() }
    ) {
        viewModelScope.launch {
            _toastEvents.emit(context.getString(R.string.player_creating_zip))

            val result = ZipShareHelper.createAndShareZip(context, songs)

            result.onSuccess {
                onSelectionFinished()
            }.onFailure { error ->
                _toastEvents.emit(
                    context.getString(R.string.player_share_zip_failed_format, error.localizedMessage ?: ""),
                )
                println(
                    "Failed to share: ${error.localizedMessage}"
                )
            }
        }
    }

    private suspend fun resolveSelectedAlbumSongs(albums: List<Album>): ResolvedAlbumSelection {
        val albumsToProcess = albums.take(MAX_ALBUM_BATCH_SELECTION)
        val wasTrimmed = albums.size > albumsToProcess.size

        val songs = withContext(Dispatchers.IO) {
            buildList {
                albumsToProcess.forEach { album ->
                    val albumSongs = musicRepository.getSongsForAlbum(album.id).first()
                    if (albumSongs.isNotEmpty()) {
                        addAll(sortSongsForAlbumSelection(albumSongs))
                    }
                }
            }
        }

        return ResolvedAlbumSelection(
            albums = albumsToProcess,
            songs = songs,
            wasTrimmed = wasTrimmed
        )
    }

    private fun sortSongsForAlbumSelection(songs: List<Song>): List<Song> {
        return songs.sortedWith(
            compareBy<Song> { it.discNumber ?: 1 }
                .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                .thenBy { it.title.lowercase(Locale.getDefault()) }
        )
    }

    /**
     * Deletes all selected songs from device with confirmation.
     * Delegated to [SongRemovalStateHolder]; the ViewModel only supplies the
     * UI-state collaborators via [songRemovalCallbacks].
     */
    fun deleteSelectedFromDevice(activity: Activity, songs: List<Song>, onComplete: () -> Unit) {
        songRemovalStateHolder.deleteSelectedFromDevice(activity, songs, onComplete, songRemovalCallbacks())
    }

    fun deleteFromDevice(activity: Activity, song: Song, onResult: (Boolean) -> Unit = {}) {
        songRemovalStateHolder.deleteFromDevice(activity, song, onResult, songRemovalCallbacks())
    }

    /** Called from the UI after the user approves or denies the MediaStore delete request. */
    fun onDeletePermissionResult(granted: Boolean) {
        songRemovalStateHolder.onDeletePermissionResult(granted, songRemovalCallbacks())
    }

    suspend fun removeSong(song: Song) {
        toggleFavoriteSpecificSong(song, true)
        playbackStateHolder.setCurrentPosition(0L)
        _playerUiState.update { currentState ->
            currentState.copy(
                currentPlaybackQueue = currentState.currentPlaybackQueue.removeSongById(song.id),
                currentQueueSourceName = ""
            )
        }
        _isSheetVisible.value = false
        songRemovalStateHolder.removeSongFromLibrary(song)
    }

    private fun removeFromMediaControllerQueue(songId: String) {
        val controller = mediaController ?: return

        try {
            // Get the current timeline and media item count
            val timeline = controller.currentTimeline
            val mediaItemCount = timeline.windowCount

            // Find the media item to remove by iterating through windows
            for (i in 0 until mediaItemCount) {
                val window = timeline.getWindow(i, Timeline.Window())
                if (window.mediaItem.mediaId == songId) {
                    // Remove the media item by index
                    controller.removeMediaItem(i)
                    break
                }
            }
        } catch (e: Exception) {
            Log.e("MediaController", "Error removing from queue: ${e.message}")
        }
    }

    private fun hasRemoteQueueItems(remoteMediaClient: RemoteMediaClient): Boolean {
        val mediaQueueCount = remoteMediaClient.mediaQueue.itemCount
        val statusQueueCount = remoteMediaClient.mediaStatus?.queueItems?.size ?: 0
        val snapshotQueueCount = castTransferStateHolder.lastRemoteQueue.size
        return mediaQueueCount > 0 || statusQueueCount > 0 || snapshotQueueCount > 0
    }

    private fun remoteQueueMatchesLocalQueue(
        remoteMediaClient: RemoteMediaClient,
        localQueue: List<Song>,
        localStartSong: Song?
    ): Boolean {
        if (localQueue.isEmpty()) return true

        val localQueueIds = localQueue.map { it.id }
        val status = remoteMediaClient.mediaStatus
        val remoteQueueIdsFromStatus = status
            ?.queueItems
            ?.mapNotNull { item ->
                item.customData
                    ?.optString("songId")
                    ?.takeIf { it.isNotBlank() }
            }
            .orEmpty()
        val remoteQueueIdsFromSnapshot = castTransferStateHolder.lastRemoteQueue.map { it.id }

        val queueMatches = when {
            remoteQueueIdsFromStatus.size == localQueueIds.size ->
                remoteQueueIdsFromStatus == localQueueIds
            remoteQueueIdsFromSnapshot.size == localQueueIds.size ->
                remoteQueueIdsFromSnapshot == localQueueIds
            remoteQueueIdsFromStatus.isNotEmpty() -> false
            remoteQueueIdsFromSnapshot.isNotEmpty() -> false
            else -> false
        }

        if (!queueMatches) return false

        val expectedSongId = localStartSong?.id ?: return true
        val remoteCurrentSongId = status
            ?.let { mediaStatus ->
                mediaStatus.getQueueItemById(mediaStatus.getCurrentItemId())
                    ?.customData
                    ?.optString("songId")
                    ?.takeIf { it.isNotBlank() }
            }
            ?: castTransferStateHolder.lastRemoteSongId

        return remoteCurrentSongId == null || remoteCurrentSongId == expectedSongId
    }

    /**
     * Signal from the player sheet whether the slider-bearing UI is currently
     * rendered. Drives the position-ticker's resolution (250 ms vs 1 s).
     */
    fun setSliderUiMounted(mounted: Boolean) {
        playbackStateHolder.setSliderUiMounted(mounted)
    }

    fun playPause() {
        val castSession = (if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null)
        if (castSession != null && castSession.remoteMediaClient != null) {
            val remoteMediaClient = castSession.remoteMediaClient!!
            val remotePlayback = remoteMediaClient.mediaStatus?.let { mediaStatus ->
                CastRemotePlaybackState.project(
                    mediaStatus = mediaStatus,
                    previousPlayIntent = playbackStateHolder.stablePlayerState.value.playWhenReady
                )
            }
            if (remoteMediaClient.isPlaying || remotePlayback?.playWhenReady == true) {
                castStateHolder.castPlayer?.pause()
                playbackStateHolder.updateStablePlayerState {
                    it.copy(
                        isPlaying = false,
                        playWhenReady = false,
                        isBuffering = false
                    )
                }
            } else {
                val localQueue = _playerUiState.value.currentPlaybackQueue.toList()
                val startSong = playbackStateHolder.stablePlayerState.value.currentSong ?: localQueue.firstOrNull()
                val remoteHasQueue = hasRemoteQueueItems(remoteMediaClient)
                val remoteQueueAligned = remoteQueueMatchesLocalQueue(remoteMediaClient, localQueue, startSong)
                val shouldResumeRemoteQueue = remoteHasQueue && (localQueue.isEmpty() || remoteQueueAligned)

                if (shouldResumeRemoteQueue) {
                    castStateHolder.castPlayer?.play()
                    playbackStateHolder.updateStablePlayerState {
                        it.copy(
                            isPlaying = true,
                            playWhenReady = true
                        )
                    }
                } else if (localQueue.isNotEmpty() && startSong != null) {
                    Timber.tag(CAST_LOG_TAG).i(
                        "Remote queue out of sync. Reloading remote queue (local=%d status=%d snapshot=%d).",
                        localQueue.size,
                        remoteMediaClient.mediaStatus?.queueItems?.size ?: 0,
                        castTransferStateHolder.lastRemoteQueue.size
                    )
                    viewModelScope.launch {
                        internalPlaySongs(localQueue, startSong, _playerUiState.value.currentQueueSourceName)
                    }
                } else if (remoteHasQueue) {
                    // No local queue available to reconcile; fallback to resuming remote queue.
                    castStateHolder.castPlayer?.play()
                    playbackStateHolder.updateStablePlayerState {
                        it.copy(
                            isPlaying = true,
                            playWhenReady = true
                        )
                    }
                } else {
                    Timber.tag(CAST_LOG_TAG).w("Cannot resume Cast playback: both local and remote queues are empty.")
                }
            }
        } else {
            val controller = mediaController
            if (controller == null || !controller.isConnected) {
                playbackStateHolder.playPause()
                return
            }

            if (controller.isPlaying) {
                userPausedAtMs = SystemClock.elapsedRealtime()
                controller.pause()
            } else {
                if (controller.currentMediaItem == null) {
                    val currentQueue = _playerUiState.value.currentPlaybackQueue
                    val currentSong = playbackStateHolder.stablePlayerState.value.currentSong
                    when {
                        currentQueue.isNotEmpty() && currentSong != null -> {
                            viewModelScope.launch {
                                transitionSchedulerJob?.cancel()
                                internalPlaySongs(
                                    currentQueue.toList(),
                                    currentSong,
                                    _playerUiState.value.currentQueueSourceName
                                )
                            }
                        }
                        currentSong != null -> {
                            loadAndPlaySong(currentSong)
                        }
                        else -> {
                            viewModelScope.launch {
                                val fallbackSong = musicRepository.getFirstPlayableSong()
                                if (fallbackSong != null) {
                                    loadAndPlaySong(fallbackSong)
                                } else {
                                    controller.play()
                                }
                            }
                        }
                    }
                } else {
                    if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                        controller.prepare()
                    }
                    // ⚡ 播放完成（ENDED + 已自动暂停）后再次点击播放：从头恢复
                    if (controller.playbackState == Player.STATE_ENDED) {
                        controller.seekTo(0L)
                        controller.prepare()
                    }
                    controller.play()
                }
            }
        }
    }


    fun playUrl(
        url: String,
        title: String,
        artist: String = "",
        cover: String = "",
        songId: String? = null,
        bilibiliBvid: String? = null,
        mimeType: String? = null,
        bitrate: Int? = null,
        sampleRate: Int? = null,
    ) {
        _isRoamingMode.value = false
        _isHeartMode.value = false
        _isKugouFmMode.value = false
        android.util.Log.d("LxPlayUrl", "=== playUrl called ===")
        android.util.Log.d("LxPlayUrl", "URL: $url")
        android.util.Log.d("LxPlayUrl", "Title: $title, Artist: $artist, Cover: $cover")
        android.util.Log.d("LxPlayUrl", "URL length: ${url.length}")

        val sanitizedUrl = url.trim()
            .replace("[\\x00-\\x1F\\x7F]".toRegex(), "")
        android.util.Log.d("LxPlayUrl", "Sanitized URL: $sanitizedUrl")

        try {
            val parsedUri = android.net.Uri.parse(sanitizedUrl)
            if (parsedUri.scheme == null || parsedUri.host == null) {
                android.util.Log.e("LxPlayUrl", "Invalid URL - no scheme or host!")
                viewModelScope.launch { _toastEvents.emit(AppLocaleManager.getString(R.string.ui_invalid_playback_url)) }
                return
            }
        } catch (e: Exception) {
            android.util.Log.e("LxPlayUrl", "Uri.parse failed: ${e.message}", e)
            viewModelScope.launch { _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_parse_playback_url)) }
            return
        }

        val id = songId.takeIf { !it.isNullOrBlank() } ?: "cloud://${System.currentTimeMillis()}"

        val isQQMusicSong = id.startsWith("qq_")
        // 播放器不显示 B 站来源标签（B站仅在歌曲列表中显示文字徽标）
        val isRadioSong = RadioStationMedia.isStation(id)
        val sourceName = when {
            isRadioSong -> AppLocaleManager.getString(R.string.radio_title)
            isQQMusicSong -> AppLocaleManager.getString(R.string.ui_qq_music)
            else -> "Cloud Play"
        }

        viewModelScope.launch {
            try {
                val storedSong = id.toLongOrNull()?.let { musicRepository.getSong(it.toString()).first() }

                var tempSong: com.theveloper.pixelplay.data.model.Song
                if (storedSong != null) {
                    // 如果数据库中保存的歌曲缺少封面，但本次播放传入的 cover 有效，则补上；
                    // B 站源每次播放都带上 bvid，确保即使历史保存的歌曲没有该字段也能查看评论
                    tempSong = if (storedSong.albumArtUriString.isNullOrBlank() && cover.isNotBlank()) {
                        storedSong.copy(
                            albumArtUriString = cover,
                            bilibiliBvid = bilibiliBvid?.takeIf { it.isNotBlank() } ?: storedSong.bilibiliBvid
                        )
                    } else {
                        storedSong.copy(
                            bilibiliBvid = bilibiliBvid?.takeIf { it.isNotBlank() } ?: storedSong.bilibiliBvid
                        )
                    }
                } else {
                    val parsedNeteaseId = id.toLongOrNull()
                    // ⚡ 占位/自定义 scheme 必须保留（懒解析），不能被 stableId(hash) 覆盖成 netease://{hash}；
                    //    真实直链（http/https）同样必须优先保留，理由见 buildCloudSong。
                    val isDirectPlayableUrl = sanitizedUrl.startsWith("http://", ignoreCase = true) ||
                        sanitizedUrl.startsWith("https://", ignoreCase = true)
                    val contentUri = when {
                        sanitizedUrl.startsWith("netease://", ignoreCase = true) ||
                            sanitizedUrl.startsWith("cloud://", ignoreCase = true) ||
                            sanitizedUrl.startsWith("qq://", ignoreCase = true) ||
                            sanitizedUrl.startsWith("kw://", ignoreCase = true) ||
                            sanitizedUrl.startsWith("bilibili://", ignoreCase = true) -> sanitizedUrl
                        !isDirectPlayableUrl && parsedNeteaseId != null && parsedNeteaseId > 0 -> "netease://$parsedNeteaseId"
                        else -> sanitizedUrl
                    }
                    // neteaseId 只从最终 contentUri 提取（hash 不等于真实网易云 id）
                    val effectiveNeteaseId = contentUri.removePrefix("netease://").toLongOrNull()?.takeIf { it > 0 }
                    tempSong = com.theveloper.pixelplay.data.model.Song(
                        id = id,
                        title = title.ifBlank { "Cloud Track" },
                        artist = artist.ifBlank { "Unknown Artist" },
                        artistId = 0L,
                        album = if (isRadioSong) title.ifBlank { "Radio" } else "",
                        albumId = 0L,
                        path = "",
                        contentUriString = contentUri,
                        albumArtUriString = cover.takeIf { it.isNotBlank() },
                        duration = 0L,
                        // 来源已知格式时直接写入（Soulseek 搜索结果带码率/采样率），
                        // 音质标签立即正确，省掉对播放地址的额外探测
                        mimeType = mimeType,
                        bitrate = bitrate,
                        sampleRate = sampleRate,
                        neteaseId = effectiveNeteaseId,
                        bilibiliBvid = bilibiliBvid?.takeIf { it.isNotBlank() }
                    )
                }

                android.util.Log.d("LxPlayUrl", "Using stored song: ${storedSong != null}, neteaseId: ${tempSong.neteaseId}, contentUri: ${tempSong.contentUriString}")

                cancelPendingFullQueuePlayback()
                beginSongTransitionLock()

                beginPreparingSong(tempSong)

                _playerUiState.update {
                    it.copy(
                        // ⚡ 电台是实时流，不允许进入播放器列表（播放队列）：
                        //    播放电台时队列置空，防止电台出现在播放列表中。
                        currentPlaybackQueue = if (tempSong.isRadioStation) {
                            persistentListOf()
                        } else {
                            listOf(tempSong).toPlaybackQueue()
                        },
                        currentQueueSourceName = sourceName
                    )
                }

                playbackStateHolder.updateStablePlayerState {
                    it.copy(
                        currentSong = tempSong,
                        currentMediaItemIndex = 0,
                        isPlaying = true,
                        playWhenReady = true,
                        totalDuration = 0L,
                        lyrics = null,
                        isLoadingLyrics = true
                    )
                }

                // ⚡ 核心修复：手动触发颜色提取。
                // 因为 playUrl 会立即更新 StablePlayerState，导致后续 player 监听器回调时
                // oldSongUri == newSongUri 而跳过提取。
                val artUri = tempSong.albumArtUriString
                if (!artUri.isNullOrBlank()) {
                    viewModelScope.launch {
                        themeStateHolder.extractAndGenerateColorScheme(artUri.toUri(), artUri)
                    }
                }

                loadLyricsForCurrentSong()

                _isSheetVisible.value = true

                val mediaMetadata = MediaMetadata.Builder()
                    .setTitle(tempSong.title)
                    .setArtist(tempSong.artist)
                    .apply {
                        tempSong.albumArtUriString?.let { artUri ->
                            val trimmed = artUri.trim()
                            if (trimmed.isNotBlank() &&
                                (trimmed.startsWith("http://") ||
                                        trimmed.startsWith("https://") ||
                                        trimmed.startsWith("content://"))
                            ) {
                                setArtworkUri(android.net.Uri.parse(trimmed))
                            }
                        }
                    }
                    .build()

                val mediaItem = MediaItem.Builder()
                    .setMediaId(id)
                    .setUri(sanitizedUrl)
                    .apply {
                        if (!mimeType.isNullOrBlank()) setMimeType(mimeType)
                    }
                    .setMediaMetadata(mediaMetadata)
                    .build()

                val playAction = {
                    dualPlayerEngine.cancelNext()
                    // 广播电台：提前进入流式模式（禁用 audio offload，规避 HAL 杂音）
                    // 启动时音量淡入，消除 AudioTrack 创建/切换瞬间的爆音
                    dualPlayerEngine.playStreaming(mediaItem, id)
                    _playerUiState.update { it.copy(isLoadingInitialSongs = false) }
                }

                if (mediaController == null) {
                    Timber.w("MediaController not available. Queuing playback action.")
                    pendingPlaybackAction = playAction
                } else {
                    playAction()
                }
            } catch (t: Throwable) {
                Timber.e(t, "playUrl failed")
                _toastEvents.emit(AppLocaleManager.getString(R.string.ui_playback_failed, (t.message ?: t.javaClass.simpleName).toString()))
            }
        }
    }
    fun seekTo(position: Long) {
        playbackStateHolder.seekTo(position)
    }

    fun playSongAtPosition(songId: String, startPositionMs: Long) {
        viewModelScope.launch {
            val song = runCatching { musicRepository.getSong(songId).first() }.getOrNull()
            if (song == null) {
                sendToast(context.getString(R.string.audio_bookmarks_file_not_found))
                return@launch
            }
            playSongs(listOf(song), song)
            _sheetState.value = PlayerSheetState.EXPANDED
            if (startPositionMs > 0L) {
                delay(350)
                seekTo(startPositionMs)
            }
        }
    }

    /**
     * P2P 流出错的提示延迟发出：引擎若在这段时间内重连成功（会话仍在、位置可续）就不再打扰用户。
     */
    private fun scheduleSoulseekErrorNotice(mediaId: String) {
        soulseekErrorNoticeJob?.cancel()
        soulseekErrorNoticeJob = viewModelScope.launch {
            delay(SOULSEEK_ERROR_NOTICE_DELAY_MS)
            val controller = mediaController ?: return@launch
            val stillFailing = runCatching {
                controller.currentMediaItem?.mediaId == mediaId && !controller.isPlaying
            }.getOrDefault(false)
            if (stillFailing) {
                _toastEvents.emit(AppLocaleManager.getString(R.string.soulseek_playback_interrupted))
            }
        }
    }

    /** 有效时长（外部拉起冷启动时 StateFlow 可能为 0，内部会回落到引擎 player）。 */
    fun currentEffectiveDurationMs(): Long = playbackStateHolder.effectiveDurationMs()

    // ─── 漫游模式方法 ───────────────────────────────────────────────────
    companion object {
        // 播放历史上限（与 PlaybackStatsRepository.MAX_PLAYBACK_HISTORY_LIMIT 保持一致）
        private const val MAX_PLAYBACK_HISTORY_LIMIT = 5_000

        /** 长音频续播阈值：10 分钟以上视为播客 / 有声书 / 长混音。 */
        private const val LONG_AUDIO_MIN_DURATION_MS = 10 * 60 * 1000L
        private const val SOULSEEK_ERROR_NOTICE_DELAY_MS = 1_500L

        // 媒体库默认 tab 顺序（历史 tab 会始终追加展示）
        private val defaultLibraryTabKeys =
            listOf("SONGS", "ALBUMS", "ARTIST", "PLAYLISTS", "FOLDERS", "LIKED")

        // 初始加载：1 首正在播放 + 4 首预加载 = 5 首
        private const val ROAMING_PRELOAD_COUNT = 5
        // ⚡ 增大阈值：队列剩余 ≤4 首时就开始补充，避免来不及加载导致断流
        private const val ROAMING_REFRESH_THRESHOLD = 4
    }

    // ─── 网易云每日推荐 ────────────────────────────────────────────────────

    /** 今日日期（yyyy-MM-dd），用于每日推荐跨天失效判断 */
    private fun todayDateString(): String {
        val cal = java.util.Calendar.getInstance()
        return String.format(
            java.util.Locale.US,
            "%04d-%02d-%02d",
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }

    /**
     * 刷新网易云每日推荐（仅登录后有效；同一天不会重复请求）。
     * 媒体库播放列表 tab 每次进入时调用即可，跨天后自动重新拉取。
     *
     * @param force 强制重新拉取（忽略当天缓存）
     */
    fun refreshDailyRecommend(force: Boolean = false) {
        if (!neteaseRepository.isLoggedIn) {
            _dailyRecommendState.value = DailyRecommendUiState.Hidden
            return
        }
        val today = todayDateString()
        val current = _dailyRecommendState.value
        if (!force && loadedDailyRecommendDate == today && current is DailyRecommendUiState.Ready) {
            return
        }
        viewModelScope.launch {
            _dailyRecommendState.value = DailyRecommendUiState.Loading
            val cookie = neteaseRepository.getCookieString()
            val result = neteaseRecommendApi.fetchTodayDailyRecommend(cookie)
            result.onSuccess { daily ->
                loadedDailyRecommendDate = daily.date.ifBlank { today }
                _dailyRecommendState.value = DailyRecommendUiState.Ready(
                    date = daily.date,
                    songs = daily.songs,
                    reasons = daily.songs.associate { it.song.id to it.reason }
                )
                Timber.d("dailyRecommend: loaded ${daily.songs.size} songs for ${daily.date}")
            }.onFailure { e ->
                Timber.e(e, "dailyRecommend: refresh failed")
                _dailyRecommendState.value = DailyRecommendUiState.Error(
                    message = e.message ?: AppLocaleManager.getString(R.string.ui_could_not_get_daily_recommendations)
                )
            }
        }
    }

    /**
     * 播放每日推荐歌曲：解析每首歌的播放地址（落雪音源优先、网易云官方兜底），
     * 过滤无地址的歌曲后按推荐顺序入队播放，并打开全屏播放器。
     */
    // ─── 主页推荐卡片（为你推荐 / 今日云村热播 / 今日热门）──────────────────

    private val _homeFeedSections =
        MutableStateFlow<com.theveloper.pixelplay.data.netease.HomeFeedSections?>(null)
    val homeFeedSections: StateFlow<com.theveloper.pixelplay.data.netease.HomeFeedSections?> =
        _homeFeedSections.asStateFlow()

    /**
     * 拉取主页在线推荐卡片的数据。
     *
     * 与每日推荐不同：这些接口**匿名也能用**（只有 server blocks 的个性化栏目需要登录），
     * 所以未登录也会走一遍，让「为你推荐 / 今日热门」仍然有内容。
     * 仓库内部按天缓存，[force] 为 true 时忽略缓存（下拉刷新）。
     */
    fun refreshHomeFeed(force: Boolean = false) {
        viewModelScope.launch {
            runCatching {
                homeFeedRepository.loadSections(forceRefresh = force, area = AppLocaleManager.getString(R.string.ui_residue_radio_all))
            }.onSuccess { sections ->
                _homeFeedSections.value = sections
            }.onFailure { error ->
                Timber.w(error, "homeFeed: refresh failed")
            }
        }
    }

    /**
     * 播放主页推荐卡片里的第 [startIndex] 首。
     * 复用每日推荐的「占位入队 + 播到哪首解析哪首」链路。
     */
    fun playHomeFeedTracks(
        tracks: List<com.theveloper.pixelplay.data.netease.HomeFeedTrack>,
        startIndex: Int = 0,
        queueName: String = AppLocaleManager.getString(R.string.ui_online_recommendations),
        shuffled: Boolean = false,
    ) {
        val entries = tracks.asSequence()
            .filter { it.isPlayable }
            .map { DailyRecommendSong(song = it.toPersonalFmDetail(), reason = it.reason.orEmpty()) }
            .toList()
        if (entries.isEmpty()) return
        playOnlineRecommendQueue(entries, startIndex = startIndex, shuffled = shuffled, queueName = queueName)
    }

    fun playDailyRecommend(startIndex: Int = 0, shuffled: Boolean = false) {
        val state = _dailyRecommendState.value
        val dailySongs = (state as? DailyRecommendUiState.Ready)?.songs ?: return
        playOnlineRecommendQueue(dailySongs, startIndex, shuffled, queueName = AppLocaleManager.getString(R.string.ui_residue_home_card_daily_recommend))
    }

    /**
     * 播放一组「网易云在线歌曲」：**占位入队 + 播到哪首解析哪首**。
     *
     * 每日推荐与主页的推荐卡片（为你推荐 / 今日云村热播 / 今日热门）共用这条链路；
     * 原来是 `playDailyRecommend` 的内联实现，抽出来避免复制一份解析/队列逻辑。
     */
    fun playOnlineRecommendQueue(
        dailySongs: List<DailyRecommendSong>,
        startIndex: Int = 0,
        shuffled: Boolean = false,
        queueName: String = AppLocaleManager.getString(R.string.ui_online_recommendations),
    ) {
        if (dailySongs.isEmpty()) return

        viewModelScope.launch {
            _isRoamingMode.value = false
            _isHeartMode.value = false
            cancelPendingFullQueuePlayback()
            dualPlayerEngine.cancelNext()

            val cookie = neteaseRepository.getCookieString()
            if (cookie.isBlank()) {
                _toastEvents.emit(AppLocaleManager.getString(R.string.ui_netease_session_expired_please_sign_in_again))
                return@launch
            }

            Timber.d("playDailyRecommend: lazy-resolving ${dailySongs.size} songs")

            // ⚡ 逐首懒加载：不再批量解析全部 URL。
            // 所有歌曲先以 netease:// 占位入队（engine 兜底，避免空 URI 崩溃），
            // 播放到哪首才实时解析哪首（听那首加载哪首），与搜索页一致：落雪音质链解析成功才播放。
            dailyQueueDetails.clear()
            dailyResolvedSongIds.clear()
            dailyResolveJobs.clear()

            val orderedSongs = if (shuffled) dailySongs.shuffled() else dailySongs
            val playStartIndex = if (shuffled) 0 else startIndex.coerceIn(0, orderedSongs.lastIndex)

            val songsToPlay = orderedSongs.map { entry ->
                buildDailySong(entry.song).also { dailyQueueDetails[it.id] = entry.song }
            }.toMutableList()

            // ⚡ 彻底修复"打开时跳到队列最后一首"：不再顺延下一首找起点。
            // 只解析用户点的那首；解析失败就用 netease:// 占位（engine 兜底可播放），
            // 始终从用户点的那首开始播放，绝不跳过其它歌曲。
            var resolvedStartIndex = playStartIndex
            _dailyResolvingSongId.value = songsToPlay[playStartIndex].id
            _dailyResolveProgress.value = 0.2f
            _dailyResolveLabel.value = AppLocaleManager.getString(R.string.ui_getting_playback_url_4203dd3)
            val startUrl = runCatching {
                resolveDailySongUrl(orderedSongs[playStartIndex].song)
            }.getOrNull()
            if (!startUrl.isNullOrBlank()) {
                songsToPlay[playStartIndex] = songsToPlay[playStartIndex].copy(
                    path = startUrl,
                    contentUriString = startUrl
                )
                dailyResolvedSongIds.add(songsToPlay[playStartIndex].id)
            } else {
                Timber.w("playDailyRecommend: start song resolve failed, playing placeholder instead of skipping")
            }
            _dailyResolvingSongId.value = null
            _dailyResolveProgress.value = null
            _dailyResolveLabel.value = null

            val startSong = songsToPlay[resolvedStartIndex]

            // 先为第一首歌准备颜色方案（避免闪烁）
            beginPreparingSong(startSong)

            // 用标准 MediaItemBuilder 构建完整队列，一次性设置到 masterPlayer
            val mediaItems = songsToPlay.map { song ->
                com.theveloper.pixelplay.utils.MediaItemBuilder.build(song)
            }

            val playAction = {
                val enginePlayer = dualPlayerEngine.masterPlayer
                enginePlayer.setMediaItems(mediaItems, resolvedStartIndex, 0L)
                enginePlayer.prepare()
                enginePlayer.play()
            }

            // 如果 mediaController 已就绪，通过它播放（确保状态同步）
            if (mediaController == null) {
                pendingPlaybackAction = playAction
            } else {
                playAction()
            }

            // 更新所有状态持有者
            _playerUiState.update {
                it.copy(
                    currentPlaybackQueue = songsToPlay.toPlaybackQueue(),
                    currentQueueSourceName = queueName,
                    isLoadingInitialSongs = false
                )
            }
            playbackStateHolder.updateStablePlayerState {
                it.copy(
                    currentSong = startSong,
                    currentMediaItemIndex = resolvedStartIndex,
                    isPlaying = true,
                    playWhenReady = true,
                    totalDuration = startSong.duration.coerceAtLeast(0L),
                    lyrics = null,
                    isLoadingLyrics = false
                )
            }
            // ⚡ 与漫游模式同理：先同步设置 currentSong 会让后续 onMediaItemTransition
            // 的歌词加载被 syncDisplayedMediaItemIfChanged 跳过，需显式加载第一首歌词。
            loadLyricsForCurrentSong()

            // ⚡ 第一首歌的取色：currentSong 已提前同步设置，transition 回调里
            // oldSongUri == newSongUri 短路跳过，必须显式提取一次，否则第一首不刷新取色。
            // 校验参数用 uri.toString()，避免 URL 特殊字符编码导致 currentSongUriString != uriString。
            startSong.albumArtUriString?.takeIf { it.isNotBlank() }?.let { artUri ->
                val uri = artUri.toUri()
                themeStateHolder.extractAndGenerateColorScheme(uri, uri.toString())
            }

            // ⚡ 预解析下一首（听那首加载哪首：当前播放期间后台解析下一首，切歌时无缝）
            preloadNextDailySong(resolvedStartIndex, songsToPlay)

            _isSheetVisible.value = true
            _toastEvents.emit(AppLocaleManager.getString(R.string.ui_playing_songs, (queueName).toString(), (songsToPlay.size).toString()))
        }
    }

    /**
     * 构造每日推荐 Song：真实播放 URL 由逐首懒加载动态解析，未解析时以 netease:// 占位
     * （DualPlayerEngine 能解析 netease:// 兜底，避免空 URI 导致 ExoPlayer 崩溃）。
     */
    private fun buildDailySong(detail: PersonalFmSongDetail): Song {
        val placeholder = "netease://${detail.id}"
        return Song(
            id = "daily_${detail.id}",
            title = detail.name,
            artist = detail.artistString,
            artistId = 0L,
            artists = emptyList(),
            album = detail.albumName,
            albumId = 0L,
            path = placeholder,
            contentUriString = placeholder,
            albumArtUriString = detail.albumPic.takeIf { it.isNotBlank() },
            duration = detail.duration,
            genre = null,
            lyrics = null,
            isFavorite = false,
            trackNumber = 0,
            discNumber = null,
            year = 0,
            dateAdded = System.currentTimeMillis(),
            dateModified = 0L,
            mimeType = null,
            bitrate = null,
            sampleRate = null,
            telegramFileId = null,
            telegramChatId = null,
            neteaseId = detail.id,
            gdriveFileId = null,
            qqMusicMid = null,
            navidromeId = null,
            jellyfinId = null
        )
    }

    /**
     * 解析单首每日推荐歌曲播放 URL：优先走落雪引擎音质链（与搜索页一致），
     * 落雪失败时用官方网易云接口兜底，最大限度避免"解析失败→链式跳歌"。
     */
    private suspend fun resolveDailySongUrl(detail: PersonalFmSongDetail): String? {
        // 1. 落雪音质链优先（听那首加载哪首，与搜索页一致）
        if (lxJsEngine.ready()) {
            val songIdStr = detail.id.toString()
            val songInfo = mapOf<String, Any?>(
                "id" to songIdStr,
                "vid" to songIdStr,
                "songmid" to songIdStr,
                "hash" to songIdStr,
                "name" to detail.name,
                "singer" to detail.artistString,
                "artists" to detail.artistString,
                "album" to detail.albumName,
                "albumName" to detail.albumName,
                "duration" to detail.duration,
                "pic" to detail.albumPic,
                "cover" to detail.albumPic
            )
            val lxUrl = try {
                lxJsEngine.getPlayUrl("wy", songInfo, preferredLxQuality())
                    ?: lxJsEngine.getPlayUrl("wy", songInfo, "flac")
                    ?: lxJsEngine.getPlayUrl("wy", songInfo, "320k")
                    ?: lxJsEngine.getPlayUrl("wy", songInfo, "128k")
            } catch (t: Throwable) {
                Timber.w(t, "resolveDailySongUrl lx failed for ${detail.id}")
                null
            }
            if (!lxUrl.isNullOrBlank()) return lxUrl
        } else {
            Timber.w("resolveDailySongUrl: lx engine not ready for ${detail.id}")
        }

        // ⚡ 取链只由落雪 JS 音源提供（不再兜底官方接口）
        return null
    }

    /**
     * 预解析每日推荐队列中"当前播放索引的下一首"（听那首加载哪首）。
     * 解析成功后静默替换 MediaItem，不打断当前播放；若解析完成时用户已切到该首则无缝接管。
     */
    private fun preloadNextDailySong(currentIndex: Int, songsToPlay: List<Song>) {
        val nextIndex = currentIndex + 1
        if (nextIndex >= songsToPlay.size) return
        val nextSong = songsToPlay[nextIndex]
        if (nextSong.id in dailyResolvedSongIds) return
        if (!dailyResolveJobs.add(nextSong.id)) return  // 已在解析中
        val detail = dailyQueueDetails[nextSong.id] ?: return

        viewModelScope.launch {
            try {
                // 在列表歌曲标题右侧显示"获取播放链接…"（与搜索页一致）
                _dailyResolvingSongId.value = nextSong.id
                val url = resolveDailySongUrl(detail)
                if (!url.isNullOrBlank()) {
                    applyDailyResolvedUrl(nextSong.id, url, nextIndex, restartPlayback = false)
                }
            } finally {
                if (_dailyResolvingSongId.value == nextSong.id) _dailyResolvingSongId.value = null
                dailyResolveJobs.remove(nextSong.id)
            }
        }
    }

    /**
     * 将每日推荐歌曲的占位链接替换为真实播放 URL。
     * @param restartPlayback true=当前正在播放这首（切歌拦截），替换后从头播放；false=后台预加载，只替换队列项
     */
    private fun applyDailyResolvedUrl(songId: String, url: String, indexInQueue: Int, restartPlayback: Boolean) {
        val controller = mediaController ?: dualPlayerEngine.masterPlayer
        val targetIndex = if (indexInQueue in 0 until controller.mediaItemCount) indexInQueue else controller.currentMediaItemIndex

        // 更新 UI 队列中的 Song
        _playerUiState.update {
            it.copy(currentPlaybackQueue = it.currentPlaybackQueue.map { s ->
                if (s.id == songId) s.copy(path = url, contentUriString = url) else s
            }.toImmutableList())
        }
        dailyResolvedSongIds.add(songId)

        val updatedSong = _playerUiState.value.currentPlaybackQueue.firstOrNull { it.id == songId } ?: return
        val newMediaItem = com.theveloper.pixelplay.utils.MediaItemBuilder.build(updatedSong)
        runCatching {
            controller.replaceMediaItem(targetIndex, newMediaItem)
            // 若当前正好播放到这首（用户已切过来/切歌拦截），从头播放真实链接
            val isCurrent = controller.currentMediaItemIndex == targetIndex
            if (restartPlayback || isCurrent) {
                controller.seekTo(targetIndex, 0L)
                controller.play()
            }
        }
    }

    // ─── 听歌识曲 ───────────────────────────────────────────────────────
    private val _songRecognitionState = MutableStateFlow<SongRecognitionState>(SongRecognitionState.Idle)
    val songRecognitionState: StateFlow<SongRecognitionState> = _songRecognitionState.asStateFlow()

    /**
     * 开始一次听歌识曲：录一段（默认 6 秒）→ **同时**用网易云指纹与酷狗指纹识别 → 合并结果。
     * ⚠️ 调用前需要已经拿到 RECORD_AUDIO 权限（由 UI 侧申请）。
     */
    fun startSongRecognition(
        durationSeconds: Int = com.theveloper.pixelplay.data.netease.SongRecognitionClient.DEFAULT_SECONDS
    ) {
        if (_songRecognitionState.value is SongRecognitionState.Listening) return
        viewModelScope.launch {
            _songRecognitionState.value = SongRecognitionState.Listening
            runCatching {
                val songs = songRecognitionRepository.recognize(durationSeconds)
                _songRecognitionState.value = if (songs.isEmpty()) {
                    SongRecognitionState.Failed(AppLocaleManager.getString(R.string.ui_no_song_recognized_try_again_somewhere_quieter))
                } else {
                    SongRecognitionState.Success(songs)
                }
            }.onFailure { error ->
                Timber.w(error, "SongRecognition failed")
                _songRecognitionState.value =
                    SongRecognitionState.Failed(error.message ?: AppLocaleManager.getString(R.string.ui_song_recognition_failed_please_try_again_later))
            }
        }
    }

    /** 点击识别结果：以识别到的整批歌曲作为队列播放。 */
    fun playRecognizedSongs(songs: List<Song>, startSong: Song) {
        if (songs.isEmpty()) return
        _songRecognitionState.value = SongRecognitionState.Idle
        playSongs(songs, startSong, AppLocaleManager.getString(R.string.ui_identify_song))
    }

    /** 收起识曲面板/重新开始前重置状态。 */
    fun resetSongRecognition() {
        _songRecognitionState.value = SongRecognitionState.Idle
    }

    /**
     * ⚡ 酷狗私人FM：拉一批「私人推荐」直接开播（不需要登录，匿名可用），
     * 播放途中按参考项目的方式**以队列最后一首为游标续拉**，保持永远有下一首。
     */
    fun startKugouFm(
        station: com.theveloper.pixelplay.data.kugou.KugouFmApi.Station =
            com.theveloper.pixelplay.data.kugou.KugouFmApi.Station.FAMILIAR
    ) {
        viewModelScope.launch {
            if (_isKugouFmMode.value) {
                sendToast(AppLocaleManager.getString(R.string.ui_personal_fm_is_already_playing))
                return@launch
            }
            sendToast(AppLocaleManager.getString(R.string.ui_starting_personal_fm))
            val batch = kugouFmApi.fetchNextBatch(station).getOrElse { error ->
                sendToast(AppLocaleManager.getString(R.string.ui_could_not_load_personal_fm, (error.message).toString()))
                return@launch
            }
            val songs = buildKugouFmSongs(batch)
            if (songs.isEmpty()) {
                sendToast(AppLocaleManager.getString(R.string.ui_no_playable_personal_fm_songs_please_try_again_later))
                return@launch
            }
            kugouFmStation = station
            kugouFmCursorHash = batch.lastOrNull()?.hash
            kugouFmCursorSongId = batch.lastOrNull()?.songmid ?: batch.lastOrNull()?.id
            playSongs(songs, songs.first(), AppLocaleManager.getString(R.string.ui_personal_fm_kugou))
            // playSongs 会清掉模式标记，之后再置位
            _isKugouFmMode.value = true
        }
    }

    /** 退出私人FM（不打断当前播放，只是不再续拉）。 */
    fun stopKugouFm() {
        _isKugouFmMode.value = false
    }

    /**
     * 播放听书章节（酷狗长音频）：章节打成 `kgaudio://` 占位入队，播放时由 DualPlayerEngine
     * **直接**调酷狗官方 `/v5/url`（trackercdn）解析直链 —— 不走落雪 JS 音源链
     * （长音频在 JS 音源里没有对应实现）；相邻章节由引擎自动预解析，切章无感。
     */
    fun playKugouAudiobookChapters(
        chapters: List<KugouAudiobookChapter>,
        startIndex: Int,
        albumId: String,
        albumAuthor: String?,
        albumCoverUrl: String?,
        queueName: String = AppLocaleManager.getString(R.string.ui_residue_audiobook_title),
    ) {
        if (chapters.isEmpty() || albumId.isBlank()) return
        val built = chapters.mapNotNull { chapter ->
            buildCloudSong(
                url = chapter.toKugouAudioUri(albumId),
                title = chapter.name,
                artist = chapter.author?.takeIf { it.isNotBlank() } ?: albumAuthor.orEmpty(),
                cover = chapter.coverUrl?.takeIf { it.isNotBlank() } ?: albumCoverUrl.orEmpty(),
                songId = "kgaudio_${chapter.hash}",
                lxSource = "kg",
                platformSongId = chapter.hash,
                durationMs = chapter.durationMs,
            )
        }
        if (built.isEmpty()) return
        val start = built.getOrNull(startIndex.coerceIn(0, built.lastIndex)) ?: built.first()
        playSongs(built, start, queueName)
    }

    /** 把一批 FM 推荐解析成可播的 Song。
     *  ⚡ 不再预先走官方接口取直链：改用 `cloud://lx/{json}` 占位 URI，与网易云歌一样
     *     在播放时统一解析 —— 用户导入的 JS 音源（插件）优先，官方内置源只做兜底。
     */
    private suspend fun buildKugouFmSongs(
        batch: List<com.theveloper.pixelplay.data.lx.LxSongInfo>
    ): List<Song> = batch.mapNotNull { info ->
        buildCloudSong(
            url = info.toLxPlaceholderUri(info.source.ifBlank { "kg" }),
            title = info.name,
            artist = info.singer,
            cover = info.pic,
            songId = "kugou_fm_${info.hash}",
            lxSource = "kg",
            platformSongId = info.songmid.takeIf { it.isNotBlank() },
        )
    }

    /** FM 续拉：以队列最后一首为游标再拉一批，按 hash 去重后追加到队尾。 */
    private suspend fun loadMoreKugouFmSongs() {
        val batch = kugouFmApi
            .fetchNextBatch(kugouFmStation, kugouFmCursorHash, kugouFmCursorSongId)
            .getOrNull()
            ?: return
        val existingIds = _playerUiState.value.currentPlaybackQueue.mapTo(HashSet()) { it.id }
        val fresh = batch.filterNot { "kugou_fm_${it.hash}" in existingIds }
        if (fresh.isEmpty()) return
        val songs = buildKugouFmSongs(fresh)
        if (songs.isEmpty()) return
        kugouFmCursorHash = batch.lastOrNull()?.hash
        kugouFmCursorSongId = batch.lastOrNull()?.songmid ?: batch.lastOrNull()?.id
        appendCloudSongsToQueue(songs)
        Timber.d("KugouFm: appended ${songs.size} songs (cursor=%s)", kugouFmCursorHash)
    }

    /** 当前正在播放的网易云歌曲 id（心动模式 / 相似歌曲的种子）。 */
    private fun currentNeteaseSeedSongId(): Long? {
        val song = stablePlayerState.value.currentSong ?: return null
        song.neteaseId?.takeIf { it > 0L }?.let { return it }
        return song.id.removePrefix("netease_").toLongOrNull()?.takeIf { it > 0L }
    }

    /**
     * ⚡ 心动模式：以当前播放的网易云歌曲为种子，用网易云「智能播放列表」续出一串歌，
     * 并从第一首开始播；之后每次切歌都会以新的当前歌为种子继续续拉（见 init 里的 collector）。
     */
    fun startHeartMode() {
        viewModelScope.launch {
            if (!neteaseRepository.isLoggedIn) {
                sendToast(AppLocaleManager.getString(R.string.ui_sign_in_to_netease_in_settings_first))
                return@launch
            }
            val seed = currentNeteaseSeedSongId()
            if (seed == null) {
                sendToast(AppLocaleManager.getString(R.string.ui_play_a_netease_song_before_starting_heartbeat_mode))
                return@launch
            }
            sendToast(AppLocaleManager.getString(R.string.ui_starting_heartbeat_mode))
            val cookie = neteaseRepository.getCookieString()
            val playlistId = heartModePlaylistId
                ?: personalFmApi.fetchLikedPlaylistId(cookie)
                ?: run {
                    sendToast(AppLocaleManager.getString(R.string.ui_could_not_find_your_liked_songs_playlist_sync_your_account))
                    return@launch
                }
            heartModePlaylistId = playlistId

            val ids = personalFmApi.fetchHeartModeRecommendations(seed, playlistId, cookie)
                .getOrElse { error ->
                    sendToast(AppLocaleManager.getString(R.string.ui_could_not_load_heartbeat_mode, (error.message).toString()))
                    return@launch
                }
            val songs = neteaseRepository.getNeteaseSongsByIds(ids)
            if (songs.isEmpty()) {
                sendToast(AppLocaleManager.getString(R.string.ui_no_playable_songs_in_heartbeat_mode))
                return@launch
            }
            playSongs(songs, songs.first(), AppLocaleManager.getString(R.string.ui_heartbeat_mode))
            // playSongs 会清掉模式标记，所以在它之后再置位
            _isHeartMode.value = true
        }
    }

    /** 退出心动模式（不改变当前播放，只是不再继续续流）。 */
    fun stopHeartMode() {
        _isHeartMode.value = false
    }

    /**
     * 心动模式续流：以 [currentSongId]（"netease_xxx"）为种子再拉一批，去重后追加到队尾。
     */
    private suspend fun loadMoreHeartModeSongs(currentSongId: String) {
        val seed = currentSongId.removePrefix("netease_").toLongOrNull()?.takeIf { it > 0L } ?: return
        val playlistId = heartModePlaylistId ?: return
        val ids = personalFmApi
            .fetchHeartModeRecommendations(seed, playlistId, neteaseRepository.getCookieString())
            .getOrNull()
            ?: return
        val existingIds = _playerUiState.value.currentPlaybackQueue.mapTo(HashSet()) { it.id }
        val newIds = ids.filterNot { "netease_$it" in existingIds }
        if (newIds.isEmpty()) return
        val songs = neteaseRepository.getNeteaseSongsByIds(newIds)
        if (songs.isNotEmpty()) {
            appendCloudSongsToQueue(songs)
            Timber.d("HeartMode: appended ${songs.size} songs (seed=$seed)")
        }
    }

    /**
     * ⚡ 相似歌曲：以当前播放的网易云歌曲为种子，直接播一串相似歌曲（对齐 MeloX 的入口行为）。
     */
    fun startSimilarSongsMode() {
        viewModelScope.launch {
            if (!neteaseRepository.isLoggedIn) {
                sendToast(AppLocaleManager.getString(R.string.ui_sign_in_to_netease_in_settings_first))
                return@launch
            }
            val seed = resolveSimilarSongsSeed()
            if (seed == null) {
                sendToast(AppLocaleManager.getString(R.string.ui_play_a_netease_song_before_requesting_similar_songs))
                return@launch
            }
            sendToast(AppLocaleManager.getString(R.string.ui_getting_similar_songs))
            val ids = personalFmApi
                .fetchSimilarSongIds(seed, limit = 30, cookie = neteaseRepository.getCookieString())
                .getOrElse { error ->
                    sendToast(AppLocaleManager.getString(R.string.ui_could_not_get_similar_songs, (error.message).toString()))
                    return@launch
                }
            val songs = neteaseRepository.getNeteaseSongsByIds(ids)
            if (songs.isEmpty()) {
                sendToast(AppLocaleManager.getString(R.string.ui_no_similar_songs_found))
                return@launch
            }
            playSongs(songs, songs.first(), AppLocaleManager.getString(R.string.ui_residue_home_discover_similar_songs))
        }
    }

    /**
     * 相似歌曲的种子：当前播放的网易云歌 → 播放队列里的网易云歌 → 媒体库里已同步的网易云歌。
     * （当前歌不是网易云时不再直接失败，对齐 MeloX 用「喜欢的歌」当种子的兜底行为。）
     */
    private suspend fun resolveSimilarSongsSeed(): Long? {
        currentNeteaseSeedSongId()?.let { return it }
        _playerUiState.value.currentPlaybackQueue
            .firstOrNull { (it.neteaseId ?: 0L) > 0L }
            ?.neteaseId
            ?.takeIf { it > 0L }
            ?.let { return it }
        return runCatching {
            neteaseRepository.getAllSongs().first()
                .firstOrNull { (it.neteaseId ?: 0L) > 0L }
                ?.neteaseId
        }.getOrNull()?.takeIf { it > 0L }
    }

    /**
     * 启动私人漫游模式
     * 获取推荐 → 批量获取详情和URL → 构造Song对象 → 用队列播放 → 打开全屏播放器
     *
     * @param mode 漫游模式（熟悉 / 探索）。传 null 时用上次记住的模式。
     */
    fun startRoamingMode(mode: RoamingMode? = null) {
        viewModelScope.launch {
            if (!neteaseRepository.isLoggedIn) {
                _toastEvents.emit(AppLocaleManager.getString(R.string.ui_sign_in_to_netease_in_settings_first))
                return@launch
            }

            if (_isRoamingLoading.value) return@launch

            _isRoamingLoading.value = true
            _isRoamingMode.value = true
            // ⚡ 漫游、酷狗私人FM、心动模式三者互斥，且各自的续拉逻辑只认自己的标记。
            //    这里必须把另外两个清掉：漫游是自己组装队列、**不走 playSongs**（playSongs 才会
            //    清这些标记），否则先开酷狗FM再开漫游时 FM 标记仍为 true —— 点「私人FM」
            //    会误报「已在播放中」，而且 FM 的续拉会继续往漫游队列里追加酷狗的歌。
            _isKugouFmMode.value = false
            _isHeartMode.value = false

            // 先打开播放器显示加载状态，提供即时视觉反馈
            val loadingSong = Song(
                id = "roaming_loading",
                title = AppLocaleManager.getString(R.string.ui_loading_recommended_songs),
                artist = "",
                artistId = 0L,
                artists = emptyList(),
                album = "",
                albumId = 0L,
                path = "",
                contentUriString = "",
                albumArtUriString = null,
                duration = 0L,
                genre = null,
                lyrics = null,
                isFavorite = false,
                trackNumber = 0,
                discNumber = null,
                year = 0,
                dateAdded = System.currentTimeMillis(),
                dateModified = 0L,
                mimeType = null,
                bitrate = null,
                sampleRate = null,
                telegramFileId = null,
                telegramChatId = null,
                neteaseId = null,
                gdriveFileId = null,
                qqMusicMid = null,
                navidromeId = null,
                jellyfinId = null
            )
            // 设置 currentSong = loadingSong，确保 isPreparingPlayback = true
            playbackStateHolder.updateStablePlayerState {
                it.copy(
                    currentSong = loadingSong,
                    lyrics = null,
                    isLoadingLyrics = false
                )
            }
            beginPreparingSong(loadingSong)
            cancelPendingFullQueuePlayback()
            dualPlayerEngine.cancelNext()

            _isSheetVisible.value = true

            try {
                val cookie = neteaseRepository.getCookieString()
                if (cookie.isBlank()) {
                    _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_get_cookie_please_sign_in_again))
                    return@launch
                }

                // 1. 获取私人 FM 推荐（一次性取较多，提高命中有 URL 歌曲的概率）
                //    漫游模式：显式传入则记住，否则沿用上次选择
                val effectiveRoamingMode = mode
                    ?: userPreferencesRepository.roamingModeFlow.first()
                if (mode != null) {
                    userPreferencesRepository.setRoamingMode(mode)
                }
                activeRoamingMode = effectiveRoamingMode
                val songIds = personalFmApi.fetchPersonalFmRecommendations(
                    cookie,
                    effectiveRoamingMode.apiMode
                ).getOrElse { err ->
                    Timber.e(err, "startRoamingMode: fetchPersonalFmRecommendations failed")
                    _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_get_recommendations, (err.message).toString()))
                    return@launch
                }

                if (songIds.isEmpty()) {
                    _toastEvents.emit(AppLocaleManager.getString(R.string.ui_no_recommended_songs))
                    return@launch
                }

                Timber.d("startRoamingMode: Got ${songIds.size} recommendations")

                // 取更多歌曲详情（VIP 歌曲只有试听地址，免费歌曲有完整地址）
                // 抓取更多以确保至少有 ROAMING_PRELOAD_COUNT 首有可用 URL
                val targetIds = songIds.take(ROAMING_PRELOAD_COUNT * 4)

                // 2. 批量获取歌曲详情（带 cookie，确保用户身份识别）
                val details = personalFmApi.fetchSongDetails(targetIds, cookie).getOrElse { err ->
                    Timber.e(err, "startRoamingMode: fetchSongDetails failed")
                    _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_get_song_details, (err.message).toString()))
                    return@launch
                }

                if (details.isEmpty()) {
                    _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_get_song_information))
                    return@launch
                }

                Timber.d("startRoamingMode: Got ${details.size} details, VIP=${details.count { it.isVip }}")

                // ⚡ 3. 不再立即解析 HTTP 直链（会过期），改为 netease:// 占位 URI。
                //    DualPlayerEngine 的 ResolvingDataSource 在歌曲实际播放时才解析新鲜直链。
                //    这样队列中的歌曲永远不会因 URL 过期而无法播放。

                // 4. 直接使用所有详情（无需 URL 过滤），按原始推荐顺序播放
                val orderedDetails = details
                if (orderedDetails.isEmpty()) {
                    Timber.e("startRoamingMode: No song details available")
                    _toastEvents.emit(AppLocaleManager.getString(R.string.ui_no_recommended_songs))
                    return@launch
                }

                Timber.d("startRoamingMode: Using ${orderedDetails.size} songs with netease:// lazy resolution")

                // ⚡ 修复：增加"标题+歌手"去重，防止同一首歌（不同专辑/不同版本）重复出现
                // 同时检查：相邻歌曲不能完全相同
                val seenKeys = mutableSetOf<String>()
                val deduplicatedDetails = orderedDetails.filter { detail ->
                    val key = "${detail.name.trim().lowercase()}|${detail.artistString.trim().lowercase()}"
                    if (key in seenKeys) {
                        Timber.d("startRoamingMode: Deduplicated - skipping '${detail.name}' by '${detail.artistString}'")
                        false
                    } else {
                        seenKeys.add(key)
                        true
                    }
                }

                // 6. 构造 Song 对象列表（取前 ROAMING_PRELOAD_COUNT 首）
                // ⚡ 使用 netease:// 占位 URI，由 DualPlayerEngine 在播放时才解析真实直链
                val finalDetails = deduplicatedDetails.take(ROAMING_PRELOAD_COUNT)
                val songsToPlay = finalDetails.mapIndexed { index, detail ->
                    val neteaseUri = "netease://${detail.id}"
                    Song(
                        id = "roaming_${detail.id}",
                        title = detail.name,
                        artist = detail.artistString,
                        artistId = 0L,
                        artists = emptyList(),
                        album = detail.albumName,
                        albumId = 0L,
                        path = "",
                        contentUriString = neteaseUri,
                        albumArtUriString = detail.albumPic.takeIf { it.isNotBlank() },
                        duration = detail.duration,
                        genre = null,
                        lyrics = null,
                        isFavorite = false,
                        trackNumber = 0,
                        discNumber = null,
                        year = 0,
                        dateAdded = System.currentTimeMillis(),
                        dateModified = 0L,
                        mimeType = null,
                        bitrate = null,
                        sampleRate = null,
                        telegramFileId = null,
                        telegramChatId = null,
                        neteaseId = detail.id,
                        gdriveFileId = null,
                        qqMusicMid = null,
                        navidromeId = null,
                        jellyfinId = null
                    ) to detail.isVip  // 同时记录是否是 VIP 歌曲
                }

                // 分离歌曲列表和 VIP 标记
                val songList = songsToPlay.map { it.first }
                val vipInfo = songsToPlay.map { (song, isVip) -> song.id to isVip }.toMap()

                // 7. 对 VIP 歌曲启动后台预加载完整音源（不阻塞播放启动）
                val vipCount = vipInfo.count { it.value }
                if (vipCount > 0) {
                    Timber.d("startRoamingMode: Starting background preload for $vipCount VIP songs")
                    songList.forEachIndexed { index, song ->
                        if (vipInfo[song.id] == true) {
                            preloadVipSongFullUrl(
                                songId = song.id,
                                neteaseId = song.neteaseId ?: return@forEachIndexed,
                                title = song.title,
                                artist = song.displayArtist,
                                album = song.album,
                                hintDuration = song.duration,
                                albumPic = song.albumArtUriString,
                                indexInQueue = index
                            )
                        }
                    }
                }

                val startSong = songList.first()

                // 7. 先为第一首歌准备颜色方案（避免闪烁）
                beginPreparingSong(startSong)

                // 8. 用标准 MediaItemBuilder 构建完整队列，一次性设置到 masterPlayer
                val mediaItems = songList.map { song ->
                    com.theveloper.pixelplay.utils.MediaItemBuilder.build(song)
                }

                val playAction = {
                    val enginePlayer = dualPlayerEngine.masterPlayer
                    enginePlayer.setMediaItems(mediaItems, 0, 0L)
                    enginePlayer.prepare()
                    enginePlayer.play()
                }

                // 如果 mediaController 已就绪，通过它播放（确保状态同步）
                if (mediaController == null) {
                    pendingPlaybackAction = playAction
                } else {
                    playAction()
                }

                // 9. 更新所有状态持有者
                _playerUiState.update {
                    it.copy(
                        currentPlaybackQueue = songList.toPlaybackQueue(),
                        currentQueueSourceName = AppLocaleManager.getString(R.string.ui_residue_roaming_mode_title),
                        isLoadingInitialSongs = false
                    )
                }
                playbackStateHolder.updateStablePlayerState {
                    it.copy(
                        currentSong = startSong,
                        currentMediaItemIndex = 0,
                        isPlaying = true,
                        playWhenReady = true,
                        totalDuration = startSong.duration.coerceAtLeast(0L),
                        lyrics = null,
                        isLoadingLyrics = false
                    )
                }
                // ⚡ 修复"漫游第一首歌没有歌词"：这里先同步设置了 currentSong，
                // 之后 MediaController 收到的 onMediaItemTransition 因 songId 与 index
                // 均未变化会被 syncDisplayedMediaItemIfChanged 跳过（防重复重组），
                // 导致第一首歌的歌词永远不会触发加载。因此必须显式加载一次。
                loadLyricsForCurrentSong()

            } catch (t: Throwable) {
                Timber.e(t, "startRoamingMode failed")
                _toastEvents.emit(AppLocaleManager.getString(R.string.ui_could_not_start_roaming, (t.message).toString()))
            } finally {
                _isRoamingLoading.value = false
            }
        }
    }

    // ─── VIP 歌曲后台预加载与无缝切换 ─────────────────────────────────────────────
    /**
     * 为 VIP 歌曲启动后台预加载完整音源（落雪 lxJsEngine）。
     * 获取成功后，如果正在播放这首歌，立即替换 MediaItem 并从当前位置继续播放；
     * 如果还没播放到这首歌，缓存起来等待播放时使用。
     */
    private fun preloadVipSongFullUrl(
        songId: String,
        neteaseId: Long,
        title: String,
        artist: String,
        album: String,
        hintDuration: Long,
        albumPic: String?,
        indexInQueue: Int
    ) {
        // 避免重复启动
        synchronized(vipPreloadJobs) {
            if (songId in vipPreloadJobs) return
        }

        val job = viewModelScope.launch {
            try {
                Timber.d("RoamingVIP: preloading full URL for song '$songId' (queueIndex=$indexInQueue)")

                // 先检查 lxJsEngine 是否可用
                val lxReady = try {
                    lxJsEngine.ready()
                } catch (t: Throwable) {
                    Timber.w(t, "RoamingVIP: lxJsEngine.ready() failed for '$songId'")
                    return@launch
                }

                if (!lxReady) {
                    Timber.w("RoamingVIP: lxJsEngine not ready for '$songId'")
                    return@launch
                }

                // 调用 lxJsEngine 获取完整 URL（可能是耗时操作）
                val songIdStr = neteaseId.toString()
                val songInfo = mapOf<String, Any?>(
                    "id" to songIdStr,
                    "vid" to songIdStr,
                    "songmid" to songIdStr,
                    "hash" to songIdStr,
                    "name" to title,
                    "singer" to artist,
                    "artists" to artist,
                    "album" to album,
                    "albumName" to album,
                    "duration" to hintDuration,
                    "pic" to albumPic,
                    "cover" to albumPic
                )

                val fullUrl: String? = try {
                    lxJsEngine.getPlayUrl("wy", songInfo, preferredLxQuality())
                        ?: lxJsEngine.getPlayUrl("wy", songInfo, "320k")
                        ?: lxJsEngine.getPlayUrl("wy", songInfo, "128k")
                } catch (t: Throwable) {
                    Timber.w(t, "RoamingVIP: lxJsEngine.getPlayUrl failed for '$songId'")
                    null
                }

                if (fullUrl.isNullOrBlank()) {
                    Timber.w("RoamingVIP: lxJsEngine returned null for '$songId'")
                    return@launch
                }

                Timber.d("RoamingVIP: preloaded full URL for '$songId' -> ${fullUrl.take(60)}…")

                // 缓存获取到的完整 URL
                synchronized(vipPendingFullUrls) {
                    vipPendingFullUrls[songId] = fullUrl
                }

                // 检查当前是否正在播放这首歌，如果是，立即切换
                val currentSongId = playbackStateHolder.stablePlayerState.value.currentSong?.id
                if (currentSongId == songId) {
                    Timber.d("RoamingVIP: song '$songId' is currently playing, switching to full URL now")
                    switchToFullUrl(songId, fullUrl, indexInQueue)
                } else {
                    Timber.d("RoamingVIP: cached full URL for '$songId', will apply when song starts playing")
                }

            } finally {
                synchronized(vipPreloadJobs) {
                    vipPreloadJobs.remove(songId)
                }
            }
        }

        synchronized(vipPreloadJobs) {
            vipPreloadJobs[songId] = job
        }
    }

    /**
     * 将当前播放的歌曲从 netease 30s 试听切换到完整 URL，保持播放位置。
     */
    private fun switchToFullUrl(songId: String, fullUrl: String, indexInQueue: Int) {
        val controller = mediaController ?: dualPlayerEngine.masterPlayer
        val currentIndex = controller.currentMediaItemIndex

        // 验证索引是否匹配（队列可能已变化）
        val targetIndex = if (indexInQueue >= 0 && indexInQueue < controller.mediaItemCount) indexInQueue else currentIndex

        // 只在当前播放这首歌时才切换
        if (currentIndex != targetIndex) {
            Timber.w("RoamingVIP: index mismatch for '$songId' (current=$currentIndex, target=$targetIndex), skip switch")
            return
        }

        val currentPos = controller.currentPosition.coerceAtLeast(0L)
        val wasPlaying = controller.isPlaying

        Timber.d("RoamingVIP: switching '$songId' at pos=${currentPos}ms, wasPlaying=$wasPlaying")

        // 构造新 Song 和 MediaItem
        val currentSong = playbackStateHolder.stablePlayerState.value.currentSong ?: return
        val updatedSong = currentSong.copy(path = fullUrl, contentUriString = fullUrl)
        val newMediaItem = com.theveloper.pixelplay.utils.MediaItemBuilder.build(updatedSong)

        runCatching {
            controller.replaceMediaItem(targetIndex, newMediaItem)
            controller.seekTo(targetIndex, currentPos)
            if (wasPlaying) controller.play()
        }.onFailure { t ->
            Timber.w(t, "RoamingVIP: switchToFullUrl failed for '$songId'")
        }.onSuccess {
            Timber.d("RoamingVIP: switched to full URL for '$songId'")

            // 同步更新 UI 状态
            playbackStateHolder.updateStablePlayerState { s ->
                if (s.currentSong?.id == songId) s.copy(currentSong = updatedSong) else s
            }
            val queueSnapshot = _playerUiState.value.currentPlaybackQueue
            if (queueSnapshot.isNotEmpty()) {
                val updatedQueue = queueSnapshot.mapIndexed { idx, q ->
                    if (idx == targetIndex && q.id == songId) updatedSong else q
                }
                _playerUiState.update { it.copy(currentPlaybackQueue = updatedQueue.toPlaybackQueue()) }
            }

            // 标记为已处理，避免现有 RoamingVIP 监听逻辑再次处理
            synchronized(roamingVipSongHandledIds) {
                roamingVipSongHandledIds.add(songId)
            }
        }
    }

    /**
     * 当歌曲开始播放时，检查是否有预加载好的完整 URL，如果有则立即应用。
     * 这个函数在 currentSong 变化时被调用。
     */
    private fun applyPendingVipFullUrlIfAvailable(songId: String, indexInQueue: Int) {
        val cachedUrl = synchronized(vipPendingFullUrls) {
            vipPendingFullUrls.remove(songId)
        } ?: return

        Timber.d("RoamingVIP: found pending full URL for '$songId', applying immediately")
        switchToFullUrl(songId, cachedUrl, indexInQueue)
    }

    /**
     * 加载更多漫游歌曲追加到队列（后台加载，不影响当前播放）
     * @param count 尝试加载的歌曲数量（最终成功的数量可能更少，取决于 URL 解析）
     */
    private fun loadMoreRoamingSongs(count: Int = ROAMING_PRELOAD_COUNT) {
        viewModelScope.launch {
            if (_isRoamingLoading.value) return@launch

            if (count <= 0) return@launch

            _isRoamingLoading.value = true
            try {
                val cookie = neteaseRepository.getCookieString()
                if (cookie.isBlank()) return@launch

                val songIds = personalFmApi.fetchPersonalFmRecommendations(
                    cookie,
                    activeRoamingMode.apiMode
                ).getOrNull()
                    ?: return@launch

                if (songIds.isEmpty()) return@launch

                // 获取当前播放队列中已有的 songId 和"标题+歌手"，避免重复
                val existingQueue = _playerUiState.value.currentPlaybackQueue
                val existingNeteaseIds = existingQueue
                    .mapNotNull { it.neteaseId }
                    .toSet()
                val existingTitleArtistKeys = existingQueue.map { song ->
                    "${song.title.trim().lowercase()}|${song.displayArtist.trim().lowercase()}"
                }.toSet()

                // 根据 count 动态计算抓取倍数：加载 1 首时多取一些提高命中率
                val fetchMultiplier = if (count >= ROAMING_PRELOAD_COUNT) 4 else 8
                val newIds = songIds.filter { it !in existingNeteaseIds }.take(count * fetchMultiplier)
                if (newIds.isEmpty()) return@launch

                // 批量获取详情（带 cookie，确保用户身份识别）
                val details = personalFmApi.fetchSongDetails(newIds, cookie).getOrNull() ?: return@launch
                if (details.isEmpty()) return@launch

                Timber.d("loadMoreRoamingSongs: Got ${details.size} new details, VIP=${details.count { it.isVip }}")

                // ⚡ 额外去重：对本次新加载的歌曲也进行"标题+歌手"去重
                val seenKeysInBatch = mutableSetOf<String>()
                val uniqueDetails = details.filter { detail ->
                    val key = "${detail.name.trim().lowercase()}|${detail.artistString.trim().lowercase()}"
                    if (key in existingTitleArtistKeys || key in seenKeysInBatch) {
                        Timber.d("loadMoreRoamingSongs: Deduplicated - skipping '${detail.name}' by '${detail.artistString}'")
                        false
                    } else {
                        seenKeysInBatch.add(key)
                        true
                    }
                }

                // ⚡ 不再立即解析 HTTP 直链（会过期），改为 netease:// 占位 URI。
                //    DualPlayerEngine 的 ResolvingDataSource 在歌曲实际播放时才解析新鲜直链。

                // 2. 直接使用所有详情（无需 URL 过滤），按原始推荐顺序取前 count 首
                val orderedDetails = uniqueDetails.take(count)
                if (orderedDetails.isEmpty()) {
                    Timber.w("loadMoreRoamingSongs: No unique songs available")
                    return@launch
                }

                Timber.d("loadMoreRoamingSongs: Adding ${orderedDetails.size} songs with netease:// lazy resolution")

                // 构造 Song 对象并追加到队列
                // ⚡ 使用 netease:// 占位 URI，由 DualPlayerEngine 在播放时才解析真实直链
                val existingQueueSize = _playerUiState.value.currentPlaybackQueue.size
                val newSongsWithVip = orderedDetails.mapIndexed { localIndex, detail ->
                    val neteaseUri = "netease://${detail.id}"
                    val song = Song(
                        id = "roaming_${detail.id}",
                        title = detail.name,
                        artist = detail.artistString,
                        artistId = 0L,
                        artists = emptyList(),
                        album = detail.albumName,
                        albumId = 0L,
                        path = "",
                        contentUriString = neteaseUri,
                        albumArtUriString = detail.albumPic.takeIf { it.isNotBlank() },
                        duration = detail.duration,
                        genre = null,
                        lyrics = null,
                        isFavorite = false,
                        trackNumber = 0,
                        discNumber = null,
                        year = 0,
                        dateAdded = System.currentTimeMillis(),
                        dateModified = 0L,
                        mimeType = null,
                        bitrate = null,
                        sampleRate = null,
                        telegramFileId = null,
                        telegramChatId = null,
                        neteaseId = detail.id,
                        gdriveFileId = null,
                        qqMusicMid = null,
                        navidromeId = null,
                        jellyfinId = null
                    )
                    Triple(song, detail.isVip, existingQueueSize + localIndex)  // song, isVip, absoluteIndex
                }

                val newSongs = newSongsWithVip.map { it.first }

                // 对 VIP 歌曲启动后台预加载
                val vipSongs = newSongsWithVip.filter { it.second }
                if (vipSongs.isNotEmpty()) {
                    Timber.d("loadMoreRoamingSongs: Starting background preload for ${vipSongs.size} VIP songs")
                    vipSongs.forEach { (song, _, absIndex) ->
                        preloadVipSongFullUrl(
                            songId = song.id,
                            neteaseId = song.neteaseId ?: return@forEach,
                            title = song.title,
                            artist = song.displayArtist,
                            album = song.album,
                            hintDuration = song.duration,
                            albumPic = song.albumArtUriString,
                            indexInQueue = absIndex
                        )
                    }
                }

                // 后台为新歌曲预加载颜色方案（缓存到 ColorSchemeProcessor，不更新当前UI）
                launch(Dispatchers.IO) {
                    for (song in newSongs) {
                        val albumArtUri = song.albumArtUriString
                        if (!albumArtUri.isNullOrBlank()) {
                            val uri = runCatching { android.net.Uri.parse(albumArtUri) }.getOrNull()
                            if (uri != null) {
                                themeStateHolder.extractAndGenerateColorScheme(
                                    albumArtUriAsUri = uri,
                                    currentSongUriString = null,
                                    isPreload = true
                                )
                            }
                        }
                    }
                }

                // 用标准 MediaItemBuilder 构造 MediaItem 列表并批量追加到 enginePlayer
                val newMediaItems = newSongs.map { song ->
                    com.theveloper.pixelplay.utils.MediaItemBuilder.build(song)
                }

                // 追加到播放队列（UI状态）
                val combinedQueue = existingQueue + newSongs
                _playerUiState.update {
                    it.copy(currentPlaybackQueue = combinedQueue.toPlaybackQueue())
                }

                // 批量追加到 enginePlayer 的播放队列
                val enginePlayer = dualPlayerEngine.masterPlayer
                enginePlayer.addMediaItems(newMediaItems)

            } catch (t: Throwable) {
                Timber.e(t, "loadMoreRoamingSongs failed, retrying in 3s")
                // ⚡ 失败后延迟重试一次，避免因网络波动导致队列耗尽
                try {
                    kotlinx.coroutines.delay(3000)
                    loadMoreRoamingSongsInternal(count)
                } catch (t2: Throwable) {
                    Timber.e(t2, "loadMoreRoamingSongs retry also failed")
                }
            } finally {
                _isRoamingLoading.value = false
            }
        }
    }

    /** loadMoreRoamingSongs 的内部实现（供重试调用，不检查 _isRoamingLoading 互斥锁） */
    private suspend fun loadMoreRoamingSongsInternal(count: Int) {
        val cookie = neteaseRepository.getCookieString()
        if (cookie.isBlank()) return
        val songIds = personalFmApi.fetchPersonalFmRecommendations(
            cookie,
            activeRoamingMode.apiMode
        ).getOrNull() ?: return
        if (songIds.isEmpty()) return

        val existingQueue = _playerUiState.value.currentPlaybackQueue
        val existingNeteaseIds = existingQueue.mapNotNull { it.neteaseId }.toSet()
        val existingTitleArtistKeys = existingQueue.map { song ->
            "${song.title.trim().lowercase()}|${song.displayArtist.trim().lowercase()}"
        }.toSet()

        val newIds = songIds.filter { it !in existingNeteaseIds }.take(count * 8)
        if (newIds.isEmpty()) return

        val details = personalFmApi.fetchSongDetails(newIds, cookie).getOrNull() ?: return
        if (details.isEmpty()) return

        val seenKeysInBatch = mutableSetOf<String>()
        val uniqueDetails = details.filter { detail ->
            val key = "${detail.name.trim().lowercase()}|${detail.artistString.trim().lowercase()}"
            if (key in existingTitleArtistKeys || key in seenKeysInBatch) false
            else { seenKeysInBatch.add(key); true }
        }

        val orderedDetails = uniqueDetails.take(count)
        if (orderedDetails.isEmpty()) return

        val existingQueueSize = _playerUiState.value.currentPlaybackQueue.size
        val newSongs = orderedDetails.mapIndexed { localIndex, detail ->
            Song(
                id = "roaming_${detail.id}",
                title = detail.name,
                artist = detail.artistString,
                artistId = 0L,
                artists = emptyList(),
                album = detail.albumName,
                albumId = 0L,
                path = "",
                contentUriString = "netease://${detail.id}",
                albumArtUriString = detail.albumPic.takeIf { it.isNotBlank() },
                duration = detail.duration,
                genre = null,
                lyrics = null,
                isFavorite = false,
                trackNumber = 0,
                discNumber = null,
                year = 0,
                dateAdded = System.currentTimeMillis(),
                dateModified = 0L,
                mimeType = null,
                bitrate = null,
                sampleRate = null,
                telegramFileId = null,
                telegramChatId = null,
                neteaseId = detail.id,
                gdriveFileId = null,
                qqMusicMid = null,
                navidromeId = null,
                jellyfinId = null
            )
        }

        val combinedQueue = _playerUiState.value.currentPlaybackQueue + newSongs
        _playerUiState.update { it.copy(currentPlaybackQueue = combinedQueue.toPlaybackQueue()) }

        val enginePlayer = dualPlayerEngine.masterPlayer
        val newMediaItems = newSongs.map { com.theveloper.pixelplay.utils.MediaItemBuilder.build(it) }
        enginePlayer.addMediaItems(newMediaItems)
        Timber.d("loadMoreRoamingSongsInternal: Added ${newSongs.size} songs on retry")
    }

    /**
     * 退出漫游模式
     */
    fun stopRoamingMode() {
        _isRoamingMode.value = false
    }

    /**
     * 下一曲：漫游模式下先尝试从队列切歌，队列快耗尽时后台加载更多
     * ⚡ 关键优化：漫游模式下如果下一首与当前歌曲相同，则自动跳过
     */
    fun nextSong() {
        // ⚡ 提前开启切歌锁定期：覆盖 seekToNext → onMediaItemTransition 之间的
        // 陈旧读取窗口，避免 currentSong 被回跳到上一曲（见 beginSongTransitionLock 注释）。
        beginSongTransitionLock()
        fun skipNext() {
            if (_isRoamingMode.value) {
                val currentQueue = _playerUiState.value.currentPlaybackQueue
                val currentSongId = stablePlayerState.value.currentSong?.id
                val currentIndex = currentQueue.indexOfFirst { it.id == currentSongId }
                val remaining = if (currentIndex >= 0) currentQueue.size - currentIndex - 1 else currentQueue.size

                // 如果队列快耗尽了，触发后台加载更多
                if (remaining <= ROAMING_REFRESH_THRESHOLD) {
                    loadMoreRoamingSongs()
                }

                // ⚡ 关键修复：检查下一首是否与当前歌曲相同（标题+歌手），相同则自动跳过
                if (currentIndex >= 0 && currentIndex + 1 < currentQueue.size) {
                    val currentSong = currentQueue[currentIndex]
                    val currentKey = "${currentSong.title.trim().lowercase()}|${currentSong.displayArtist.trim().lowercase()}"

                    // 检查最多后面 3 首，找到第一首不同的歌曲
                    val player = dualPlayerEngine.masterPlayer
                    val playerIndex = player.currentMediaItemIndex
                    var nextIndexToPlay = playerIndex + 1
                    var skipCount = 0
                    val maxSkip = 3
                    while (skipCount < maxSkip && nextIndexToPlay < player.mediaItemCount) {
                        val nextMediaItem = player.getMediaItemAt(nextIndexToPlay)
                        val nextSong = currentQueue.find { it.id == nextMediaItem.mediaId }
                        if (nextSong != null) {
                            val nextKey = "${nextSong.title.trim().lowercase()}|${nextSong.displayArtist.trim().lowercase()}"
                            if (nextKey != currentKey) {
                                break // 找到不同的歌曲
                            } else {
                                Timber.d("nextSong: Skipping duplicate song '${nextSong.title}' by '${nextSong.displayArtist}'")
                                nextIndexToPlay++
                                skipCount++
                            }
                        } else {
                            break
                        }
                    }

                    // 如果需要跳过，则直接跳到找到的位置
                    if (skipCount > 0 && nextIndexToPlay < player.mediaItemCount) {
                        player.seekToDefaultPosition(nextIndexToPlay)
                        if (!player.isPlaying) player.play()
                        return
                    }
                }

                // 直接用 playbackStateHolder 切歌（队列内切歌，无缝）
                playbackStateHolder.nextSong()
            } else {
                // ⚡ 上下曲失灵自愈：全库后台队列回填失败/未完成时，播放器时间线可能仍只有
                //    单曲而 UI 队列已显示多首 —— seekToNext 会因「无下一窗口」被 Media3 静默
                //    忽略，表现为点击下一曲无反应（媒体库偶发问题）。检测到失步即以 UI 队列
                //    重建播放器并直接跳到目标曲。
                if (repairQueueIfNeededAndSkip(forward = true)) return
                playbackStateHolder.nextSong()
            }
        }
        val wasPlayingBeforeSkip = playbackStateHolder.stablePlayerState.value.isPlaying
        performManualSkipFadeIfNeeded { skipNext() }
        if (autoplayOnSkip && !wasPlayingBeforeSkip) playPause()
    }

    fun previousSong() {
        beginSongTransitionLock()
        fun skipPrevious() {
            // ⚡ 同 nextSong：时间线与 UI 队列失步时自愈（见 repairQueueIfNeededAndSkip 注释）
            if (!repairQueueIfNeededAndSkip(forward = false)) {
                playbackStateHolder.previousSong(
                    alwaysPrevious = previousButtonBehavior ==
                        com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior.PREVIOUS_TRACK
                )
            }
        }
        val wasPlayingBeforeSkip = playbackStateHolder.stablePlayerState.value.isPlaying
        performManualSkipFadeIfNeeded { skipPrevious() }
        if (autoplayOnSkip && !wasPlayingBeforeSkip) playPause()
    }

    /**
     * ⚡ 手动切歌短淡入淡出：开关开启且引擎空闲时，把切歌包进 ~280ms 的半余弦
     * 淡出/淡入，避免硬切突兀。引擎忙（旧交叉淡入 / 智能混音 / 已在淡出）或
     * 没在播放时，引擎会直接执行 [skipAction]，行为与关闭开关一致。
     */
    private fun performManualSkipFadeIfNeeded(skipAction: () -> Unit) {
        if (manualSkipFadeEnabled.value) {
            dualPlayerEngine.performManualSkipFade(skipAction)
        } else {
            skipAction()
        }
    }

    /**
     * 队列失步自愈：播放器时间线 ≤1 首而 UI 队列 >1 首时，以 UI 队列重建播放器并跳到
     * 目标曲。返回 true 表示已处理，调用方无需再走常规切歌路径。
     */
    private fun repairQueueIfNeededAndSkip(forward: Boolean): Boolean {
        val timeline = playbackStateHolder.localTimelineSnapshot() ?: return false
        val queue = _playerUiState.value.currentPlaybackQueue
        if (timeline.first > 1 || queue.size <= 1) return false

        val current = playbackStateHolder.stablePlayerState.value.currentSong
        val currentIndex = current?.let { song -> queue.indexOfFirst { it.id == song.id } } ?: -1
        val target = if (forward) {
            queue.getOrNull(currentIndex + 1)
                ?: queue.firstOrNull()?.takeIf {
                    playbackStateHolder.stablePlayerState.value.repeatMode == Player.REPEAT_MODE_ALL
                }
        } else {
            queue.getOrNull(currentIndex - 1) ?: queue.lastOrNull()
        } ?: return false

        Timber.w(
            "QueueRepair: 播放器时间线(%d首)与UI队列(%d首)失步，重建队列并跳转 forward=%s",
            timeline.first, queue.size, forward
        )
        // 取消仍在进行的分段回填，避免与重建过程交错写入同一播放器
        pendingQueueSegmentsJob?.cancel()
        playSongs(queue.toList(), target, _playerUiState.value.currentQueueSourceName)
        return true
    }

    private fun startProgressUpdates() {
        playbackStateHolder.startProgressUpdates()
    }

    private fun stopProgressUpdates() {
        playbackStateHolder.stopProgressUpdates()
    }

    fun observeSongs(songIds: List<String>): Flow<List<Song>> {
        return musicRepository.getSongsByIds(songIds)
            .map { songs -> fillMissingCloudCovers(fillMissingNeteaseCovers(songs)) }
    }

    // 已尝试过补全封面的网易云 song id（避免每次 observe 都重复请求歌曲详情）
    private val neteaseCoverFillAttempted = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * 与网易云搜索页同款"通过歌曲详情 API 逐个补全封面"逻辑：
     * 数据库中的网易云歌曲若缺失封面（albumArtUriString 为空/空白），
     * 批量调用歌曲详情接口补齐 https 封面 URL，并统一清洗。
     */
    suspend fun fillMissingNeteaseCovers(songs: List<Song>): List<Song> = withContext(Dispatchers.IO) {
        if (songs.isEmpty()) return@withContext songs
        val missing = songs.filter { song ->
            song.neteaseId != null &&
                song.albumArtUriString.isNullOrBlank() &&
                song.neteaseId.toString() !in neteaseCoverFillAttempted
        }
        if (missing.isEmpty()) return@withContext songs
        val ids = missing.mapNotNull { it.neteaseId?.toString() }
        neteaseCoverFillAttempted.addAll(ids)
        val covers = runCatching {
            lxSearchApi.batchGetSongCovers(ids)
        }.getOrDefault(emptyMap())
        if (covers.isEmpty()) return@withContext songs
        songs.map { song ->
            val id = song.neteaseId?.toString()
            if (id != null && song.albumArtUriString.isNullOrBlank() && covers.containsKey(id)) {
                song.copy(albumArtUriString = covers[id])
            } else song
        }
    }

    private val cloudCoverFillAttempted = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * 非网易云的 cloud://lx 歌曲封面兜底：走 JS 音源的 `pic` 动作。
     * 网易云已经在 [fillMissingNeteaseCovers] 里用 NCM 详情接口补过，这里跳过 wy。
     */
    private suspend fun fillMissingCloudCovers(songs: List<Song>): List<Song> = withContext(Dispatchers.IO) {
        if (songs.isEmpty() || !lxJsEngine.isReady()) return@withContext songs
        val missing = songs.filter { song ->
            song.albumArtUriString.isNullOrBlank() &&
                song.contentUriString.startsWith("cloud://lx/", ignoreCase = true) &&
                song.id !in cloudCoverFillAttempted
        }
        if (missing.isEmpty()) return@withContext songs

        val resolved = LinkedHashMap<String, String>()
        for (song in missing) {
            cloudCoverFillAttempted.add(song.id)
            val info = decodeLxSongInfoFromPlaceholderUri(song.contentUriString) ?: continue
            val source = info.source
            if (source.isBlank() || source.equals("wy", ignoreCase = true)) continue
            if (!lxJsEngine.getSources().containsKey(source)) continue
            val pic = runCatching {
                lxJsEngine.getPic(source, info.toLxMusicInfoMap())
            }.getOrNull()
            if (!pic.isNullOrBlank()) resolved[song.id] = pic
        }
        if (resolved.isEmpty()) return@withContext songs
        songs.map { song ->
            resolved[song.id]?.let { song.copy(albumArtUriString = it) } ?: song
        }
    }

    fun searchSongs(query: String): Flow<List<Song>> {
        return musicRepository.searchSongs(query)
    }

    suspend fun getSongs(songIds: List<String>) : List<Song>{
        return musicRepository.getSongsByIds(songIds).first()
    }

    //Sorting
    fun sortSongs(sortOption: SortOption, persist: Boolean = true) {
        libraryStateHolder.sortSongs(sortOption, persist)
    }

    fun sortAlbums(sortOption: SortOption, persist: Boolean = true) {
        libraryStateHolder.sortAlbums(sortOption, persist)
    }

    fun sortArtists(sortOption: SortOption, persist: Boolean = true) {
        libraryStateHolder.sortArtists(sortOption, persist)
    }

    fun sortFavoriteSongs(sortOption: SortOption, persist: Boolean = true) {
        libraryStateHolder.sortFavoriteSongs(sortOption, persist)
    }

    fun sortFolders(sortOption: SortOption, persist: Boolean = true) {
        libraryStateHolder.sortFolders(sortOption, persist)
    }

    fun setLibraryManualOrder(listType: LibraryManualOrderType, order: List<String>) {
        libraryStateHolder.setManualOrder(listType, order)
    }

    fun setFoldersPlaylistView(isPlaylistView: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFoldersPlaylistView(isPlaylistView)
            folderNavigationStateHolder.setFoldersPlaylistViewState(
                isPlaylistView = isPlaylistView,
                updateUiState = { mutation -> _playerUiState.update(mutation) }
            )
        }
    }

    fun setFoldersSource(source: FolderSource) {
        if (!ENABLE_FOLDERS_SOURCE_SWITCHING) return
        viewModelScope.launch {
            userPreferencesRepository.setFoldersSource(source)
        }
    }

    fun navigateToFolder(path: String) {
        folderNavigationStateHolder.navigateToFolder(
            path = path,
            getUiState = { _playerUiState.value },
            updateUiState = { mutation -> _playerUiState.update(mutation) },
            onFolderChanged = { folderPath ->
                folderNavigationStateHolder.hydrateCurrentFolderSongsIfNeeded(
                    scope = viewModelScope,
                    folderPath = folderPath,
                    getUiState = { _playerUiState.value },
                    updateUiState = { mutation -> _playerUiState.update(mutation) },
                    requiresHydration = { song -> song.requiresHydration() },
                    hydrateSongs = { songs -> hydrateSongsIfNeeded(songs) }
                )
            }
        )
    }

    fun navigateBackFolder() {
        folderNavigationStateHolder.navigateBackFolder(
            getUiState = { _playerUiState.value },
            updateUiState = { mutation -> _playerUiState.update(mutation) },
            onFolderChanged = { folderPath ->
                folderNavigationStateHolder.hydrateCurrentFolderSongsIfNeeded(
                    scope = viewModelScope,
                    folderPath = folderPath,
                    getUiState = { _playerUiState.value },
                    updateUiState = { mutation -> _playerUiState.update(mutation) },
                    requiresHydration = { song -> song.requiresHydration() },
                    hydrateSongs = { songs -> hydrateSongsIfNeeded(songs) }
                )
            }
        )
    }

    fun setAlbumsListView(isList: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setAlbumsListView(isList)
        }
    }

    fun updateSearchFilter(filterType: SearchFilterType) {
        searchStateHolder.updateSearchFilter(filterType)
    }

    fun loadSearchHistory(limit: Int = 15) {
        searchStateHolder.loadSearchHistory(limit)
    }

    fun onSearchQuerySubmitted(query: String) {
        searchStateHolder.onSearchQuerySubmitted(query)
    }

    fun performSearch(query: String) {
        searchStateHolder.performSearch(query)
    }

    fun deleteSearchHistoryItem(query: String) {
        searchStateHolder.deleteSearchHistoryItem(query)
    }

    fun clearSearchHistory() {
        searchStateHolder.clearSearchHistory()
    }

    // --- AI Playlist Generation ---

    // --- AI Playlist Generation ---

    fun showAiPlaylistSheet() {
        aiStateHolder.showAiPlaylistSheet()
    }

    fun dismissAiPlaylistSheet() {
        aiStateHolder.dismissAiPlaylistSheet()
    }

    fun clearAiPlaylistError() {
        aiStateHolder.clearAiPlaylistError()
    }

    fun generateAiPlaylist(
        prompt: String,
        minLength: Int,
        maxLength: Int,
        saveAsPlaylist: Boolean = false,
        playlistName: String? = null,
        force: Boolean = false
    ) {
        aiStateHolder.generateAiPlaylist(
            prompt = prompt,
            minLength = minLength,
            maxLength = maxLength,
            saveAsPlaylist = saveAsPlaylist,
            playlistName = playlistName,
            force = force
        )
    }

    fun regenerateDailyMixWithPrompt(prompt: String) {
        aiStateHolder.regenerateDailyMixWithPrompt(prompt)
    }

    fun retryLastPlaylistGeneration() {
        aiStateHolder.retryLastPlaylistGeneration()
    }

    fun retryLastMetadataGeneration() {
        aiStateHolder.retryLastMetadataGeneration()
    }

    fun evaluatePlaylist(playlistId: String, playlistName: String, songs: List<Song>, userPrompt: String = "", force: Boolean = false) {
        aiStateHolder.evaluatePlaylist(playlistId, playlistName, songs, userPrompt, force)
    }

    fun setCurrentPlaylistId(playlistId: String?) {
        aiStateHolder.setCurrentPlaylistId(playlistId)
    }

    fun clearPlaylistEvaluation() {
        aiStateHolder.clearPlaylistEvaluation()
    }

    fun explainCurrentLyrics(force: Boolean = true) {
        val currentSong = stablePlayerState.value.currentSong ?: return
        // 在线歌曲的歌词可能只存在于已加载的 Lyrics 对象中（Song.lyrics 字段为空），
        // 因此需要回退到 stablePlayerState.lyrics 重建纯文本。
        val rawLyrics = currentSong.lyrics
            ?.takeIf { it.isNotBlank() }
            ?: stablePlayerState.value.lyrics?.let { lyricsObj ->
                lyricsObj.synced?.takeIf { it.isNotEmpty() }
                    ?.joinToString("\n") { it.line }
                    ?: lyricsObj.plain?.takeIf { it.isNotEmpty() }
                        ?.joinToString("\n")
            }
        if (rawLyrics.isNullOrBlank()) {
            viewModelScope.launch {
                _toastEvents.emit(context.getString(R.string.lyrics_not_found))
            }
            return
        }
        aiStateHolder.explainLyrics(
            lyricsText = rawLyrics,
            songTitle = currentSong.title,
            artistName = currentSong.artist,
            songId = currentSong.id,
            force = force
        )
    }

    fun clearLyricsExplanation() {
        aiStateHolder.clearLyricsExplanation()
    }

    fun onSongChangedForLyricsExplanation(newSongId: String?) {
        aiStateHolder.onSongChangedForLyricsExplanation(newSongId)
    }

    fun setCompanionEnabled(enabled: Boolean) {
        viewModelScope.launch { aiPreferencesRepository.setCompanionEnabled(enabled) }
    }

    fun setCompanionVoice(voiceId: String) {
        viewModelScope.launch { aiPreferencesRepository.setCompanionVoice(voiceId) }
    }

    fun stopCompanion() {
        aiCompanionManager.stop()
    }

    suspend fun previewCompanionVoice(voiceId: String): ByteArray? {
        val mimoKey = aiPreferencesRepository.mimoApiKey.first()
        if (mimoKey.isBlank()) return null
        return aiCompanionManager.previewVoice(mimoKey, voiceId)
    }

    fun playCompanionPreview(audioData: ByteArray) {
        viewModelScope.launch { aiCompanionManager.playPreviewAudio(audioData) }
    }

    suspend fun resolveShareLink(url: String): com.theveloper.pixelplay.data.share.ShareResult {
        return shareLinkHandler.resolve(url)
    }

    fun clearQueueExceptCurrent() {
        mediaController?.let { controller ->
            val currentSongIndex = controller.currentMediaItemIndex
            if (currentSongIndex == C.INDEX_UNSET) return@let
            val indicesToRemove = (0 until controller.mediaItemCount)
                .filter { it != currentSongIndex }
                .sortedDescending()

            for (index in indicesToRemove) {
                controller.removeMediaItem(index)
            }
        }
    }

    fun selectRoute(route: MediaRouter.RouteInfo) {
        castRouteStateHolder.selectRoute(route) { message ->
            viewModelScope.launch { _toastEvents.emit(message) }
        }
    }

    fun disconnect(resetConnecting: Boolean = true) {
        castRouteStateHolder.disconnect(resetConnecting = resetConnecting)
    }

    fun setRouteVolume(volume: Int) {
        castRouteStateHolder.setRouteVolume(volume)
    }

    fun refreshCastRoutes() {
        castRouteStateHolder.refreshCastRoutes(viewModelScope)
    }



    override fun onCleared() {
        val controllerToRelease = mediaController
        clearMediaControllerPlaybackListeners(controllerToRelease)
        playbackStateHolder.clearMediaController(controllerToRelease)
        controllerToRelease?.release()
        mediaController = null
        mediaControllerFuture.cancel(true)
        super.onCleared()
        remoteQueueLoadJob?.cancel()
        castSongUiSyncJob?.cancel()
        stopProgressUpdates()
        playbackStateHolder.onCleared()
        listeningStatsTracker.onCleared()
        dailyMixStateHolder.onCleared()
        lyricsStateHolder.onCleared()
        themeStateHolder.onCleared()
        castTransferStateHolder.onCleared()
        castStateHolder.onCleared()
        searchStateHolder.onCleared()
        aiStateHolder.onCleared()
        libraryStateHolder.onCleared()
        sleepTimerStateHolder.onCleared()
        connectivityStateHolder.onCleared()
        queueUndoStateHolder.onCleared()
        playlistDismissUndoStateHolder.onCleared()
    }

    // Sleep Timer Control Functions - delegated to SleepTimerStateHolder
    fun setSleepTimer(durationMinutes: Int) {
        sleepTimerStateHolder.setSleepTimer(durationMinutes)
    }

    fun playCounted(count: Int) {
        sleepTimerStateHolder.playCounted(count)
    }

    fun cancelCountedPlay() {
        sleepTimerStateHolder.cancelCountedPlay()
    }

    fun setEndOfTrackTimer(enable: Boolean) {
        val currentSongId = stablePlayerState.value.currentSong?.id
        sleepTimerStateHolder.setEndOfTrackTimer(enable, currentSongId)
    }

    fun cancelSleepTimer(overrideToastMessage: String? = null, suppressDefaultToast: Boolean = false) {
        sleepTimerStateHolder.cancelSleepTimer(overrideToastMessage, suppressDefaultToast)
    }

    fun dismissPlaylistAndShowUndo() {
        setMiniPlayerDismissing(false)
        playlistDismissUndoStateHolder.dismissPlaylistAndShowUndo(
            scope = viewModelScope,
            currentSong = playbackStateHolder.stablePlayerState.value.currentSong,
            queue = _playerUiState.value.currentPlaybackQueue,
            queueName = _playerUiState.value.currentQueueSourceName,
            position = playbackStateHolder.currentPosition.value,
            getUiState = { _playerUiState.value },
            updateUiState = { mutation -> _playerUiState.update(mutation) },
            disconnectRemoteIfNeeded = {
                val hasCastSession = (if (com.theveloper.pixelplay.BuildConfig.GMS_ENABLED) castStateHolder.castSession.value else null) != null
                val shouldDisconnectRemote = hasCastSession ||
                    castStateHolder.isRemotePlaybackActive.value ||
                    castStateHolder.isCastConnecting.value
                if (shouldDisconnectRemote) {
                    if (hasCastSession) {
                        castTransferStateHolder.skipNextTransferBack()
                    }
                    disconnect()
                }
            },
            clearPlayback = {
                mediaController?.stop()
                mediaController?.clearMediaItems()
            },
            clearStablePlaybackState = {
                playbackStateHolder.updateStablePlayerState {
                    it.copy(
                        currentSong = null,
                        isPlaying = false,
                        playWhenReady = false,
                        totalDuration = 0L
                    )
                }
            },
            setCurrentPosition = { playbackStateHolder.setCurrentPosition(it) },
            setSheetVisible = { _isSheetVisible.value = it }
        )
    }

    fun hideDismissUndoBar() {
        playlistDismissUndoStateHolder.hideDismissUndoBar { mutation ->
            _playerUiState.update(mutation)
        }
    }

    fun undoDismissPlaylist() {
        setMiniPlayerDismissing(false)
        playlistDismissUndoStateHolder.undoDismissPlaylist(
            scope = viewModelScope,
            getUiState = { _playerUiState.value },
            updateUiState = { mutation -> _playerUiState.update(mutation) },
            playSongs = { songs, startSong, queueName ->
                playSongs(songs, startSong, queueName)
            },
            seekTo = { position -> mediaController?.seekTo(position) },
            setSheetVisible = { _isSheetVisible.value = it },
            setSheetCollapsed = { _sheetState.value = PlayerSheetState.COLLAPSED },
            emitToast = { message -> _toastEvents.emit(message) }
        )
    }

    fun getSongUrisForGenre(genreId: String): Flow<List<String>> {
        return musicRepository.getMusicByGenre(genreId).map { songs ->
            songs.take(4).mapNotNull { it.albumArtUriString?.takeIf { uri -> uri.isNotBlank() } }
        }
    }

    fun saveLastLibraryTabIndex(tabIndex: Int) {
        viewModelScope.launch {
            userPreferencesRepository.saveLastLibraryTabIndex(tabIndex)
        }
    }

    fun showSortingSheet() {
        libraryTabsStateHolder.showSortingSheet(_isSortingSheetVisible)
    }

    fun hideSortingSheet() {
        libraryTabsStateHolder.hideSortingSheet(_isSortingSheetVisible)
    }

    fun onLibraryTabSelected(tabIndex: Int) {
        libraryTabsStateHolder.onLibraryTabSelected(
            tabIndex = tabIndex,
            libraryTabs = libraryTabsFlow.value,
            loadedTabs = _loadedTabs,
            currentLibraryTabId = _currentLibraryTabId,
            saveLastTabIndex = { index -> userPreferencesRepository.saveLastLibraryTabIndex(index) },
            scope = viewModelScope,
            loadSongs = { loadSongsIfNeeded() },
            loadAlbums = { loadAlbumsIfNeeded() },
            loadArtists = { loadArtistsIfNeeded() },
            loadFolders = { loadFoldersFromRepository() }
        )
    }

    fun saveLibraryTabsOrder(tabs: List<String>) {
        viewModelScope.launch {
            val orderJson = Json.encodeToString(tabs)
            userPreferencesRepository.saveLibraryTabsOrder(orderJson)
        }
    }

    fun resetLibraryTabsOrder() {
        viewModelScope.launch {
            userPreferencesRepository.resetLibraryTabsOrder()
        }
    }

    fun selectSongForInfo(song: Song) {
        _selectedSongForInfo.value = song
        viewModelScope.launch {
            val hydrated = withContext(Dispatchers.IO) {
                musicRepository.getSong(song.id).first()
            } ?: return@launch
            if (_selectedSongForInfo.value?.id == song.id) {
                _selectedSongForInfo.value = hydrated
            }
        }
    }

    /**
     * 异步获取网易云歌曲的主歌手 ID
     * @param neteaseSongId 网易云歌曲 ID
     * @param onResult 回调：返回成功获取的歌手 ID 或 null（失败时）
     */
    fun fetchNeteaseArtistId(neteaseSongId: Long, onResult: (Long?) -> Unit) {
        viewModelScope.launch {
            // ⚡ 网络请求走 IO，但回调必须切回主线程：
            //    调用方（SheetActionHandlers）会在回调里直接 navController.navigate，
            //    在 IO 线程调用会抛 "Method setCurrentState must be called on the main thread"。
            val artistId = withContext(Dispatchers.IO) {
                // 先走登录态通道；失败/未登录时改用公开歌曲详情接口解析
                val cookieArtistId = personalFmApi.fetchNeteaseArtistId(neteaseSongId, neteaseCookie)
                    .getOrNull()
                cookieArtistId ?: neteaseRepository.getNeteaseArtistId(neteaseSongId)
            }
            // ⚡ 即使用户在 IO 上下文里调用本方法，也要强制切回主线程再回调：
            //    调用方会在回调里直接 navController.navigate，非主线程会抛
            //    "Method setCurrentState must be called on the main thread"。
            withContext(Dispatchers.Main.immediate) {
                onResult(artistId)
            }
        }
    }


    private fun loadLyricsForCurrentSong() {
        val currentSong = playbackStateHolder.stablePlayerState.value.currentSong ?: return
        // Delegate to LyricsStateHolder
        lyricsStateHolder.loadLyricsForSong(currentSong, lyricsSourcePreference.value)
    }

    fun saveBatchMetadata(
        songs: List<Song>,
        title: String?,
        artist: String?,
        album: String?,
        albumArtist: String?,
        composer: String?,
        genre: String?,
        lyrics: String?,
        trackNumber: Int?,
        discNumber: Int?,
        replayGainTrackGainDb: String?,
        replayGainAlbumGainDb: String?,
        coverArtUpdate: CoverArtUpdate?
    ) = metadataEditStateHolder.saveBatchMetadata(
        songs, title, artist, album, albumArtist, composer, genre, lyrics,
        trackNumber, discNumber, replayGainTrackGainDb, replayGainAlbumGainDb, coverArtUpdate,
        metadataEditCallbacks()
    )

    fun editSongMetadata(
        song: Song,
        newTitle: String,
        newArtist: String,
        newAlbum: String,
        newAlbumArtist: String,
        newComposer: String,
        newGenre: String,
        newLyrics: String,
        newTrackNumber: Int,
        newDiscNumber: Int?,
        newReplayGainTrackGainDb: String? = null,
        newReplayGainAlbumGainDb: String? = null,
        coverArtUpdate: CoverArtUpdate?,
    ) = metadataEditStateHolder.editSongMetadata(
        song, newTitle, newArtist, newAlbum, newAlbumArtist, newComposer, newGenre, newLyrics,
        newTrackNumber, newDiscNumber, newReplayGainTrackGainDb, newReplayGainAlbumGainDb, coverArtUpdate,
        metadataEditCallbacks()
    )

    /** Called from the UI after the user approves or denies the MediaStore write permission. */
    fun onWritePermissionResult(granted: Boolean) =
        metadataEditStateHolder.onWritePermissionResult(granted, metadataEditCallbacks())

    fun saveLyricsToFile(song: Song, lyrics: Lyrics, preferSynced: Boolean) =
        metadataEditStateHolder.saveLyricsToFile(song, lyrics, preferSynced, metadataEditCallbacks())

    suspend fun forceRegenerateAlbumPaletteForSong(song: Song): Boolean {
        val albumArtUri = song.albumArtUriString?.takeIf { it.isNotBlank() } ?: return false
        return runCatching {
            // Full reset: clear all cached variants for this URI and recreate every style from scratch.
            themeStateHolder.forceRegenerateColorScheme(
                uriString = albumArtUri,
                regenerateAllStyles = true
            )
            true
        }.getOrDefault(false)
    }

    suspend fun generateAiMetadata(song: Song, fields: List<String>): Result<SongMetadata> {
        return aiStateHolder.generateAiMetadata(song, fields)
    }

    /**
     * 日语注音引擎是按需下载的：第一次遇到日语歌词时引擎还没装好，那一轮解析出来的
     * `Lyrics` 里 romanization 全是 null，并会被一直持有（不会因为引擎装好而重算）。
     * 这里在引擎变为就绪后补算一次当前歌词的罗马音并刷新界面，
     * 避免"下载完了依然没有罗马音，非得切歌重进才行"。
     */
    private fun observeKuromojiEngineForRomanization() {
        viewModelScope.launch {
            // 监听"分词器真正加载成功"的信号，而不是 state == Ready：
            // state 是 StateFlow，已就绪后再次加载成功不会产生新值，收不到通知。
            KuromojiEngine.readyEvents.collect { refreshRomanizationForCurrentLyrics() }
        }
    }

    private fun refreshRomanizationForCurrentLyrics() {
        val current = playbackStateHolder.stablePlayerState.value
        val song = current.currentSong ?: return
        val rawLyrics = song.lyrics?.takeIf { it.isNotBlank() } ?: return
        val currentLyrics = current.lyrics ?: return
        val reparsed = parsePersistedLyrics(rawLyrics) ?: return
        if (reparsed == currentLyrics) return
        updateSongInStates(song, reparsed)
        bluetoothLyricsManager.setLyrics(reparsed)
    }

    private fun updateSongInStates(
        updatedSong: Song,
        newLyrics: Lyrics? = null,
        isLoadingLyrics: Boolean? = null
    ) {
        // Update the queue first
        val currentQueue = _playerUiState.value.currentPlaybackQueue
        val updatedQueue = currentQueue.replaceSong(updatedSong)

        if (updatedQueue !== currentQueue) {
            _playerUiState.update { it.copy(currentPlaybackQueue = updatedQueue) }
        }

        // Then, update the stable state (防抖动: 只有真正变化才更新)
        val currentStateBefore = playbackStateHolder.stablePlayerState.value
        val currentSongId = currentStateBefore.currentSong?.id
        Log.w("PixelPlay_Debug", "[updateSongInStates] song=${updatedSong.title.take(15)}, " +
            "currentSongId=$currentSongId, songMatch=${currentSongId == updatedSong.id}, " +
            "newLyrics=${newLyrics != null}, isLoadingLyrics=$isLoadingLyrics")

        playbackStateHolder.updateStablePlayerStateIfChanged { state ->
            // Only update lyrics if they are explicitly passed
            val finalLyrics = newLyrics ?: state.lyrics
            state.copy(
                currentSong = updatedSong,
                lyrics = if (state.currentSong?.id == updatedSong.id) finalLyrics else state.lyrics,
                isLoadingLyrics = isLoadingLyrics ?: state.isLoadingLyrics
            )
        }
    }

    /**
     * Busca la letra de la canción actual en el servicio remoto.
     */
    /**
     * Busca la letra de la canción actual en el servicio remoto.
     */
    fun fetchLyricsForCurrentSong(forcePickResults: Boolean = false) {
        val currentSong = stablePlayerState.value.currentSong ?: return
        lyricsStateHolder.fetchLyricsForSong(currentSong, forcePickResults, lyricsSourcePreference.value) { resId ->
            context.getString(resId)
        }
    }

    /**
     * Manual search lyrics using query provided by user (title and artist)
     */
    fun searchLyricsManually(title: String, artist: String? = null) {
        lyricsStateHolder.searchLyricsManually(title, artist)
    }

    fun acceptLyricsSearchResultForCurrentSong(result: LyricsSearchResult) {
        val currentSong = stablePlayerState.value.currentSong ?: return
        lyricsStateHolder.acceptLyricsSearchResult(result, currentSong)
    }

    fun resetLyricsForCurrentSong() {
        val songId = stablePlayerState.value.currentSong?.id?.toLongOrNull() ?: return
        lyricsStateHolder.resetLyrics(songId)
        playbackStateHolder.updateStablePlayerState { state -> state.copy(lyrics = null) }
    }

    fun resetAllLyrics() {
        lyricsStateHolder.resetAllLyrics()
        playbackStateHolder.updateStablePlayerState { state -> state.copy(lyrics = null) }
    }

    /**
     * Procesa la letra importada de un archivo, la guarda y actualiza la UI.
     * @param songId El ID de la canción para la que se importa la letra.
     * @param lyricsContent El contenido de la letra como String.
     */
    fun importLyricsFromFile(songId: Long, validatedImport: ValidatedLyricsImport) {
        val currentSong = stablePlayerState.value.currentSong
        lyricsStateHolder.importLyricsFromFile(songId, validatedImport, currentSong)
    }

    fun translateLyricsViaAi() {
        val currentSong = stablePlayerState.value.currentSong ?: return
        lyricsStateHolder.translateLyricsViaAi(
            currentSong = currentSong,
            lyricsObj = stablePlayerState.value.lyrics,
            cb = LyricsTranslationCallbacks(
                translate = { rawLyrics -> aiStateHolder.translateLyrics(rawLyrics) },
                getString = { resId -> context.getString(resId) },
                getErrorString = { detail -> context.getString(R.string.ai_error_generic, detail) }
            )
        )
    }

    /**
     * Resetea el estado de la búsqueda de letras a Idle.
     */
    fun resetLyricsSearchState() {
        lyricsStateHolder.resetSearchState()
    }

    private fun onBlockedDirectoriesChanged() {
        viewModelScope.launch {
            musicRepository.invalidateCachesDependentOnAllowedDirectories()
            resetAndLoadInitialData("Blocked directories changed")
        }
    }

    /**
     * ⚡ 一起听门禁：一起听激活期间只允许播放网易云歌曲。
     * 列表里混有非网易云歌曲时，整个播放/入队动作都会被拦截并提示。
     */
    private fun blockedByListenTogether(songs: List<Song>): Boolean {
        if (!listenTogetherCoordinator.state.value.active) return false
        if (songs.all { it.isNeteaseTogetherSong() }) return false
        viewModelScope.launch {
            _toastEvents.emit(context.getString(R.string.listen_together_netease_only))
        }
        return true
    }

    private fun blockedByListenTogether(song: Song): Boolean =
        blockedByListenTogether(listOf(song))

    fun playSong(song: Song) {
        if (blockedByListenTogether(song)) return
        _isRoamingMode.value = false
        _isHeartMode.value = false
        _isKugouFmMode.value = false
        viewModelScope.launch {
            val controller = mediaController ?: return@launch
            val mediaItem = buildResolvedPlaybackMediaItem(song)

            controller.setMediaItem(mediaItem)
            controller.prepare()
            controller.play()

            _isSheetVisible.value = true
        }
    }

    fun prepareBenchmarkPlayerFromLibrary() {
        viewModelScope.launch {
            repeat(90) { attempt ->
                val controllerReady = mediaController != null
                val songs = withContext(Dispatchers.IO) {
                    musicRepository.getAllSongsOnce()
                }
                Log.i(
                    "PixelPlayBenchmark",
                    "prepare player attempt=$attempt controllerReady=$controllerReady songs=${songs.size}"
                )
                if (controllerReady && songs.isNotEmpty()) {
                    playSongs(songs, songs.first(), "Benchmark Player")
                    delay(700L)
                    collapsePlayerSheet()
                    Log.i("PixelPlayBenchmark", "Benchmark player prepared with ${songs.first().title}")
                    return@launch
                }
                delay(500L)
            }
            Log.w("PixelPlayBenchmark", "Unable to prepare benchmark player from library")
        }
    }

    fun batchEditGenre(songs: List<Song>, newGenre: String) =
        metadataEditStateHolder.batchEditGenre(songs, newGenre, metadataEditCallbacks())

    // Custom Genres Names
    val customGenres: StateFlow<Set<String>> = userPreferencesRepository.customGenresFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val customGenreIcons: StateFlow<Map<String, Int>> = userPreferencesRepository.customGenreIconsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    val isGenreGridView: StateFlow<Boolean> = userPreferencesRepository.isGenreGridViewFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    fun toggleGenreViewMode() {
        viewModelScope.launch {
            userPreferencesRepository.setGenreGridView(!isGenreGridView.value)
        }
    }

    fun addCustomGenre(genre: String, iconResId: Int? = null) {
        viewModelScope.launch {
            userPreferencesRepository.addCustomGenre(genre, iconResId)
        }
    }
}

internal fun Song.withRepositoryHydration(repositorySong: Song): Song {
    if (id != repositorySong.id) return this

    val hydratedArtworkUri = when {
        repositorySong.albumArtUriString.isNullOrBlank() -> albumArtUriString
        albumArtUriString.isNullOrBlank() -> repositorySong.albumArtUriString
        areEquivalentArtworkUrisForSong(id, albumArtUriString, repositorySong.albumArtUriString) ->
            albumArtUriString
        else -> repositorySong.albumArtUriString
    }

    val thisIsNetease = neteaseId != null ||
        contentUriString.startsWith("netease://", ignoreCase = true)
    val repoIsNetease = repositorySong.neteaseId != null ||
        repositorySong.contentUriString.startsWith("netease://", ignoreCase = true)

    // ⚡ 网易云歌曲：如果原歌曲（从 MediaItem 解析）有 netease 信息但 repository 版本没有，
    // 保留原歌曲的 neteaseId 和 contentUriString，确保歌词能通过正确的 API 获取
    val finalContentUri = if (thisIsNetease && !repoIsNetease) {
        contentUriString
    } else {
        repositorySong.contentUriString.ifBlank { contentUriString }
    }
    val finalNeteaseId = if (thisIsNetease && repositorySong.neteaseId == null) {
        neteaseId
    } else {
        repositorySong.neteaseId
    }

    return repositorySong.copy(
        contentUriString = finalContentUri,
        albumArtUriString = hydratedArtworkUri,
        duration = repositorySong.duration.takeIf { it > 0L } ?: duration,
        lyrics = repositorySong.lyrics ?: lyrics,
        neteaseId = finalNeteaseId
    )
}

internal fun areEquivalentArtworkUrisForSong(
    songId: String,
    firstUri: String?,
    secondUri: String?
): Boolean {
    if (firstUri == secondUri) return true
    if (firstUri.isNullOrBlank() || secondUri.isNullOrBlank()) return false

    val targetSongId = songId.toLongOrNull() ?: return false

    fun resolveUriSongId(uri: String): Long? {
        return LocalArtworkUri.parseSongId(uri)
            ?: SharedArtworkContentProvider.parseSongId(uri)
    }

    val firstSongId = resolveUriSongId(firstUri)
    val secondSongId = resolveUriSongId(secondUri)
    return firstSongId == targetSongId && secondSongId == targetSongId
}

internal fun Song.improvesLyricsLookupComparedTo(previousSong: Song): Boolean {
    return (previousSong.lyrics.isNullOrBlank() && !lyrics.isNullOrBlank()) ||
        (previousSong.path.isBlank() && path.isNotBlank()) ||
        (previousSong.contentUriString.isBlank() && contentUriString.isNotBlank())
}

internal fun parsePersistedLyrics(rawLyrics: String?): Lyrics? {
    val normalizedLyrics = rawLyrics?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val parsedLyrics = LyricsUtils.parseLyrics(normalizedLyrics)
    return parsedLyrics.takeIf {
        !it.synced.isNullOrEmpty() || !it.plain.isNullOrEmpty()
    }
}

// ─── 网易云每日推荐 UI 状态 ──────────────────────────────────────────────

sealed interface DailyRecommendUiState {
    /** 未登录或不可用：不展示每日推荐入口 */
    data object Hidden : DailyRecommendUiState

    /** 正在拉取每日推荐 */
    data object Loading : DailyRecommendUiState

    /** 每日推荐已就绪 */
    data class Ready(
        val date: String,
        val songs: List<DailyRecommendSong>,
        val reasons: Map<Long, String> = emptyMap()
    ) : DailyRecommendUiState

    /** 拉取失败 */
    data class Error(val message: String) : DailyRecommendUiState
}

/** 「听歌识曲」面板的 UI 状态。 */
sealed interface SongRecognitionState {
    /** 空闲：等待用户点「开始识别」。 */
    data object Idle : SongRecognitionState

    /** 正在录音 + 生成指纹 + 匹配。 */
    data object Listening : SongRecognitionState

    /** 识别成功（可能不止一首，网易云会返回多个候选）。 */
    data class Success(val songs: List<Song>) : SongRecognitionState

    /** 识别失败（权限、环境太吵、服务异常等）。 */
    data class Failed(val message: String) : SongRecognitionState
}

data class LocateScrollRequest(
    val tab: LibraryTabId,
    val index: Int
)
