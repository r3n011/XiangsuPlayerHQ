package com.theveloper.pixelplay.presentation.viewmodel

import android.content.Context
import androidx.core.content.ContextCompat
import android.content.IntentFilter
import android.content.Intent
import android.content.BroadcastReceiver
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.media3.session.MediaController
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import com.theveloper.pixelplay.data.preferences.AiPreferencesRepository
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.service.cast.CastRemotePlaybackState
import com.theveloper.pixelplay.data.service.visualizer.AudioVisualizer
import timber.log.Timber
import com.theveloper.pixelplay.presentation.components.PlayerProgressStyle
import com.theveloper.pixelplay.utils.AudioDecoder
import com.theveloper.pixelplay.utils.QueueUtils
import com.theveloper.pixelplay.utils.MediaItemBuilder
import com.theveloper.pixelplay.utils.TranscodeProgressManager
import kotlin.math.abs

// ⚡ 与 play-services-cast MediaStatus.REPEAT_MODE_* 数值对齐（javap 实测 0/1/2/3）；
// 本地常量化避免 lite（no-gms）下访问 MediaStatus 静态字段触发类加载（NoClassDefFoundError）。
private const val CAST_REPEAT_OFF = 0
private const val CAST_REPEAT_ALL = 1
private const val CAST_REPEAT_SINGLE = 2
private const val CAST_REPEAT_ALL_AND_SHUFFLE = 3

// ⚠️ @Singleton 必须紧贴 class：上面这组 const 顶到注解和类之间过一次，注解就落到
// const 上、类变成非 scoped —— 每个注入点各拿一个新实例，只有 PlayerViewModel
// initialize 过的那个才有状态，AI 助手 / MCP 读到的永远是空的「没有正在播放的歌曲」。
@Singleton
class PlaybackStateHolder @Inject constructor(
    private val dualPlayerEngine: DualPlayerEngine,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiPreferencesRepository: AiPreferencesRepository,
    private val castStateHolder: CastStateHolder,
    private val queueStateHolder: QueueStateHolder,
    private val audioVisualizer: AudioVisualizer,
    @param:ApplicationContext private val appContext: Context
) {
    /**
     * 是否需要本地歌曲的整轨波形分析。
     *
     * ⚡ 整轨分析会把整首歌用 MediaCodec 完整解码一遍（一首 4 分钟的歌就是几秒钟的
     * 满负载解码），而波形只有两个消费者：播放器的「波形」进度条样式、Web 远控页面。
     * 两者都没开时完全不做分析 —— 那纯属白烧 CPU / 电量。
     */
    @Volatile
    private var waveformAnalysisNeeded: Boolean = false

    companion object {
        private const val TAG = "PlaybackStateHolder"
        private const val DURATION_MISMATCH_TOLERANCE_MS = 1500L
        // Cap how long we trust a pending seek override against an out-of-date player position.
        // The override exists to mask the few ticks between seekTo() and the player actually
        // reporting the new position. If we never see drift converge within this window we
        // assume the seek will not land and fall back to the reported position rather than
        // pinning the UI on a stale value forever.
        private const val PAUSED_OVERRIDE_MAX_AGE_MS = 4_000L
        // Tick rates:
        //  - SLIDER_TICK_MS (250): keeps the player sheet's slider/time display visibly smooth.
        //    We tried 500 ms once to lower Compose recomposition pressure, but the smooth-progress
        //    sampler polls instead of interpolating, so a 500 ms source made the slider stutter
        //    in half-second jumps. Used only when the player sheet is open (slider visible).
        //  - MINIPLAYER_TICK_MS (1000): mini-player + lock screen / notification only need
        //    second-level precision. Drops position-polling-driven CPU wakes 4x → 1x per second.
        //  - BACKGROUND_TICK_MS (1000): screen off, no slider visible.
        private const val SLIDER_TICK_MS = 250L
        private const val MINIPLAYER_TICK_MS = 1000L
        private const val BACKGROUND_TICK_MS = 1000L

        /** ⚡ 省电：暂停时位置不会自行变化，降频采样（播放恢复自动回到高精度档）。 */
        private const val PAUSED_TICK_MS = 2000L
        /**
         * Threshold above which we skip per-item moveMediaItem calls and use
         * a single setMediaItems call instead. moveMediaItem triggers an IPC
         * round-trip for each call, which freezes the UI on large queues.
         */
        private const val BULK_REPLACE_THRESHOLD = 80
        private const val SHUFFLE_TOGGLE_COOLDOWN_MS = 400L
        private const val CAST_SEEK_BLOCKED_TOAST_COOLDOWN_MS = 2500L
        // UI 的 currentSong 与播放器当前媒体错位容忍窗口：交叉淡化/预加载期间
        // 短暂错位属正常，超过该窗口仍未恢复则强制触发上层重同步，防止进度条冻结。
        private const val MEDIA_MISMATCH_RESYNC_MS = 1500L
        /** 错位持续超过该窗口且重同步无效时，放弃阻塞、按播放器实际位置采样 */
        private const val MEDIA_MISMATCH_OVERRIDE_MS = 2L * MEDIA_MISMATCH_RESYNC_MS
    }

    /**
     * 本类是 @Singleton，但 [PlayerViewModel] 是 @HiltViewModel：主界面与
     * ExternalPlayerActivity 会各自创建一个实例，并分别调用 [initialize]。
     * 若直接复用传入的 viewModelScope，任一 ViewModel 销毁时 [onCleared] 都会把
     * scope 置空，之后 [startProgressUpdates] 的 `scope?.launch` 永远为 null，
     * 导致全 App 进度更新永久失效 —— 这是「文件管理器拉起播放器后进度条不对 / 拖不动」
     * 的根因。因此本类改为持有独立的长生命周期 scope，与 ViewModel 生命周期解耦。
     */
    private var scope: CoroutineScope? = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        scope?.launch {
            combine(
                userPreferencesRepository.playerProgressStyleFlow,
                aiPreferencesRepository.isWebRemoteEnabled
            ) { style, webRemoteEnabled ->
                webRemoteEnabled ||
                    PlayerProgressStyle.fromStorage(style) == PlayerProgressStyle.WAVEFORM
            }
                .distinctUntilChanged()
                .collect { needed ->
                    waveformAnalysisNeeded = needed
                    // 开关变化时清掉"已分析过的歌"，让当前这首歌按新状态重新判断
                    waveformAnalysisJob?.cancel()
                    waveformAnalysisJob = null
                    waveformAnalysisSongId = null
                }
        }
    }

    private var onCastSeekBlocked: (() -> Unit)? = null
    
    // MediaController
    var mediaController: MediaController? = null
        private set
    private val mediaControllerStack = mutableListOf<MediaController>()

    // Player State
    private val _stablePlayerState = MutableStateFlow(StablePlayerState())
    val stablePlayerState: StateFlow<StablePlayerState> = _stablePlayerState.asStateFlow()
    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    /**
     * 「整库队列批量回填」进行中。
     *
     * 回填时每批 `addMediaItems` 都会触发一次 PLAYLIST_CHANGED，而「按时间线重建队列」
     * 是 O(n) 的（遍历算签名 + 逐项解析 + persistent list 转换）。n 首歌分多批写入时，
     * 累计开销接近 O(n²) —— 这正是「入队太多就卡」的主因。
     *
     * 回填期间置 true 抑制重建；回填结束时 PlayerViewModel 会直接把最终队列一次性写入
     * UI 状态，因此不会残留中间态。
     */
    @Volatile
    var isQueueFillInProgress: Boolean = false

    private var _isWebRemoteActive = false
    fun setWebRemoteActive(active: Boolean) {
        _isWebRemoteActive = active
        if (active) {
            startProgressUpdates()
        }
    }
    // True while the full player sheet (slider visible) is mounted. Set by the
    // sheet via DisposableEffect. Controls whether the position ticker runs at
    // slider-smooth resolution (250 ms) or mini-player resolution (1 s).
    private val _sliderUiMounted = MutableStateFlow(false)
    fun setSliderUiMounted(mounted: Boolean) {
        _sliderUiMounted.value = mounted
    }

    // Internal State
    private var isSeeking = false
    private var remoteSeekUnlockJob: Job? = null
    private var activePositionOccurrenceMediaId: String? = null
    private var activePositionOccurrenceToken: Long = 0L
    private var nextPositionOccurrenceToken: Long = 1L
    private var pausedPositionOverrideMediaId: String? = null
    private var pausedPositionOverrideToken: Long? = null
    private var pausedPositionOverrideMs: Long? = null
    private var pausedPositionOverrideSetAtMs: Long = 0L
    private var coldStartSnapshotMediaId: String? = null
    private var coldStartSnapshotToken: Long? = null
    private var coldStartSnapshotPositionMs: Long? = null

    // 本地波形整轨分析：同一首歌只触发一次，避免重复解码整条音轨
    private var waveformAnalysisJob: Job? = null
    private var waveformAnalysisSongId: String? = null
    private var shuffleToggleJob: Job? = null
    private var lastShuffleToggleFinishedAtMs: Long = 0L
    private var lastCastSeekBlockedToastAtMs: Long = 0L
    // 进度自愈：UI 的 currentSong 与播放器当前媒体长时间错位时，触发上层
    // syncDisplayedMediaItemIfChanged 重新对齐，避免进度条因 media mismatch 永久冻结。
    private var mediaMismatchSinceMs = 0L
    private var mediaMismatchResyncRequested = false
    private var onUiMediaDesync: (() -> Unit)? = null

    fun setUiMediaDesyncHandler(handler: (() -> Unit)?) {
        onUiMediaDesync = handler
    }
    private val powerManager: PowerManager by lazy(LazyThreadSafetyMode.NONE) {
        appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    }

    /**
     * ⚡ 「屏幕是否亮着」用广播缓存（与 IsolationBackground 的 isPowerSaveMode 同款模式）：
     * `powerManager.isInteractive` 是到 system_server 的同步 Binder 调用，
     * 位置轮询最高 4Hz、每 tick 打一次太浪费。亮/灭屏时刻由广播更新缓存。
     */
    @Volatile
    private var screenInteractive = true
    @Volatile
    private var screenStateReceiverRegistered = false
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            screenInteractive = intent?.action == Intent.ACTION_SCREEN_ON
        }
    }
    private fun ensureScreenStateReceiver() {
        if (screenStateReceiverRegistered) return
        screenStateReceiverRegistered = true
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                screenStateReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.onFailure {
            // 注册失败（极少）：退回直接查询，行为与旧实现一致
            screenStateReceiverRegistered = false
            screenInteractive = powerManager.isInteractive
        }
    }

    private fun clearColdStartSnapshot() {
        coldStartSnapshotMediaId = null
        coldStartSnapshotToken = null
        coldStartSnapshotPositionMs = null
    }

    /**
     * Binds a restored snapshot to the active playback occurrence when possible.
     *
     * If the first occurrence was already activated before the snapshot finished loading, we
     * attach the snapshot to that token so resume still works. If playback has already advanced
     * past the first occurrence, the snapshot is stale and must be discarded.
     */
    private fun rememberColdStartSnapshot(mediaId: String, positionMs: Long): Boolean {
        coldStartSnapshotMediaId = mediaId
        coldStartSnapshotToken = null
        coldStartSnapshotPositionMs = positionMs

        if (nextPositionOccurrenceToken == 1L) {
            return true
        }

        if (
            activePositionOccurrenceToken == 1L &&
            nextPositionOccurrenceToken == 2L &&
            activePositionOccurrenceMediaId == mediaId
        ) {
            coldStartSnapshotToken = activePositionOccurrenceToken
            return true
        }

        clearColdStartSnapshot()
        return false
    }

    fun initialize(
        coroutineScope: CoroutineScope,
        onCastSeekBlocked: (() -> Unit)? = null
    ) {
        // 注意：不覆盖 scope（见 scope 字段注释），只记录回调。
        this.onCastSeekBlocked = onCastSeekBlocked

        // ⚡ 进度轮询必须在这里就启动。
        //    原来只有 Web 远控 / 投屏 / PlayerViewModel 的某条播放路径会调它，
        //    「从文件管理器拉起」这种冷启动场景谁都没调 → _currentPosition 永远不动，
        //    外部播放器的进度条就卡在某个百分比上一动不动（拖回去又被拉回同一个值）。
        //    startProgressUpdates 内部有 `if (progressJob?.isActive == true) return`，重复调用安全。
        startProgressUpdates()

        // ⚡ initialize() 每个 PlayerViewModel 都会调一次（主 Activity + 外部播放器），
        //    这两个收集器只需挂一次，否则每多一个 Activity 就多一份转码进度收集和一次冷启动快照解析。
        if (!sharedCollectorsStarted) {
            sharedCollectorsStarted = true

            // Observe transcoding progress and update player state
            scope?.launch {
                TranscodeProgressManager.progress.collect { progress ->
                    _stablePlayerState.update { state ->
                        state.copy(
                            isTranscoding = progress.isTranscoding,
                            transcodeProgressPercent = progress.progressPercent,
                            transcodeStage = progress.stage,
                            transcodeFileName = progress.fileName
                        )
                    }
                }
            }

            scope?.launch {
                val snapshot = runCatching {
                    userPreferencesRepository.getPlaybackQueueSnapshotOnce()
                }.getOrNull() ?: return@launch

                val snapshotMediaId = snapshot.currentMediaId
                    ?: snapshot.items.getOrNull(snapshot.currentIndex)?.mediaId
                    ?: return@launch
                val snapshotPositionMs = snapshot.currentPositionMs.coerceAtLeast(0L)
                if (snapshotPositionMs <= 0L) return@launch
                if (!rememberColdStartSnapshot(snapshotMediaId, snapshotPositionMs)) {
                    return@launch
                }

                val controller = mediaController
                if (
                    controller != null &&
                    !controller.isPlaying &&
                    controller.currentMediaItem?.mediaId == snapshotMediaId &&
                    _currentPosition.value == 0L
                ) {
                    _currentPosition.value = snapshotPositionMs
                }
            }
        }
    }

    fun setMediaController(controller: MediaController?) {
        if (controller == null) {
            mediaControllerStack.clear()
            mediaController = null
            return
        }

        mediaControllerStack.removeAll { it === controller }
        mediaControllerStack.add(controller)
        mediaController = controller
    }

    fun clearMediaController(controller: MediaController?) {
        if (controller == null) return

        mediaControllerStack.removeAll { it === controller }
        if (mediaController === controller) {
            mediaController = mediaControllerStack.lastOrNull()
        }
    }

    private fun notifyCastSeekBlocked() {
        val nowMs = SystemClock.elapsedRealtime()
        if (
            lastCastSeekBlockedToastAtMs > 0L &&
            nowMs - lastCastSeekBlockedToastAtMs < CAST_SEEK_BLOCKED_TOAST_COOLDOWN_MS
        ) {
            return
        }

        lastCastSeekBlockedToastAtMs = nowMs
        onCastSeekBlocked?.invoke()
    }

    private fun activeLocalPlayer(): Player {
        val controller = mediaController
        return if (controller?.isConnected == true) {
            controller
        } else {
            dualPlayerEngine.masterPlayer
        }
    }

    /**
     * 本地播放器时间线快照：(mediaItemCount, currentMediaItemIndex)。
     * 用于「上下曲失灵自愈」判断：Cast 活跃或播放器不可用时返回 null（跳过修复逻辑）。
     */
    fun localTimelineSnapshot(): Pair<Int, Int>? {
        if (castStateHolder.castSession.value?.remoteMediaClient != null) return null
        return try {
            val player = activeLocalPlayer()
            val count = player.mediaItemCount
            if (count >= 0) Pair(count, player.currentMediaItemIndex) else null
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Update player state. The update lambda receives the current state and returns a new state.
     * Uses MutableStateFlow.update for atomic, thread-safe updates.
     */
    fun updateStablePlayerState(update: (StablePlayerState) -> StablePlayerState) {
        _stablePlayerState.update { current ->
            val updated = update(current)

            if (updated.currentMediaItemIndex == -1) {
                if (dualPlayerEngine.isUsingWindowedQueue()) {
                    updated.copy(currentMediaItemIndex = dualPlayerEngine.getCurrentAbsoluteIndex())
                } else {
                    mediaController?.let { controller ->
                        updated.copy(currentMediaItemIndex = controller.currentMediaItemIndex)
                    } ?: updated
                }
            } else {
                updated
            }
        }
    }

    fun updateStablePlayerStateIfChanged(update: (StablePlayerState) -> StablePlayerState?) {
        val current = _stablePlayerState.value
        val newState = update(current)
        if (newState != null && newState != current) {
            updateStablePlayerState { newState }
        }
    }

    fun setCurrentPosition(positionMs: Long) {
        _currentPosition.value = positionMs.coerceAtLeast(0L)
    }

    fun syncCurrentPositionFromPlayer(mediaId: String?, reportedPositionMs: Long) {
        _currentPosition.value = resolveUiPosition(mediaId, reportedPositionMs)
    }

    fun ensureCurrentPlaybackOccurrence(mediaId: String?) {
        activatePlaybackOccurrence(mediaId, forceNewOccurrence = false)
    }

    fun onPlaybackOccurrenceTransition(mediaId: String?) {
        activatePlaybackOccurrence(mediaId, forceNewOccurrence = true)
    }

    fun rememberPausedPositionOverride(mediaId: String?, positionMs: Long) {
        val safeMediaId = mediaId?.takeIf { it.isNotBlank() } ?: return
        val activeToken = activatePlaybackOccurrence(safeMediaId, forceNewOccurrence = false) ?: return
        val safePosition = positionMs.coerceAtLeast(0L)
        pausedPositionOverrideMediaId = safeMediaId
        pausedPositionOverrideToken = activeToken
        pausedPositionOverrideMs = safePosition
        pausedPositionOverrideSetAtMs = SystemClock.elapsedRealtime()
        _currentPosition.value = safePosition
    }

    fun clearCurrentPositionHints(mediaId: String? = null) {
        if (mediaId == null || pausedPositionOverrideMediaId == mediaId) {
            pausedPositionOverrideMediaId = null
            pausedPositionOverrideToken = null
            pausedPositionOverrideMs = null
            pausedPositionOverrideSetAtMs = 0L
        }
        if (mediaId == null || coldStartSnapshotMediaId == mediaId) {
            clearColdStartSnapshot()
        }
    }

    private fun resolveUiPosition(mediaId: String?, reportedPositionMs: Long): Long {
        val safeReportedPosition = reportedPositionMs.coerceAtLeast(0L)
        val safeMediaId = mediaId?.takeIf { it.isNotBlank() }
        if (safeMediaId == null) {
            return safeReportedPosition
        }

        val activeToken = activatePlaybackOccurrence(safeMediaId, forceNewOccurrence = false)
            ?: return safeReportedPosition

        val pausedOverride = pausedPositionOverrideMs
            ?.takeIf {
                pausedPositionOverrideMediaId == safeMediaId &&
                    pausedPositionOverrideToken == activeToken
            }
        val coldStartSeed = coldStartSnapshotPositionMs
            ?.takeIf {
                coldStartSnapshotMediaId == safeMediaId &&
                    coldStartSnapshotToken == activeToken
            }
        val preferredPosition = pausedOverride ?: coldStartSeed

        if (preferredPosition == null) {
            return safeReportedPosition
        }

        if (safeReportedPosition <= 0L) {
            return preferredPosition
        }

        val drift = abs(safeReportedPosition - preferredPosition)
        val pausedOverrideOwnsThisToken =
            pausedPositionOverrideMediaId == safeMediaId &&
                pausedPositionOverrideToken == activeToken
        val pausedOverrideActive = pausedOverride != null
        // Stale override fallback: if the player never converges on a freshly-issued seek
        // we don't want to pin the UI on the requested position forever. After this window
        // we trust the reported position again.
        val overrideIsStale = pausedOverrideActive &&
            pausedPositionOverrideSetAtMs > 0L &&
            SystemClock.elapsedRealtime() - pausedPositionOverrideSetAtMs > PAUSED_OVERRIDE_MAX_AGE_MS
        // The `reported >= preferred` shortcut is only safe for the cold-start seed (where
        // preferred represents "where playback should start" and the player passing it means
        // the seed has served its purpose). Applying the same shortcut to an active paused
        // override broke backward seeks — the player still reports the pre-seek (larger)
        // position for a tick or two after seekTo(), wiping the override before the seek
        // had landed and snapping the UI back to the old position.
        val coldStartPassed = !pausedOverrideActive && safeReportedPosition >= preferredPosition
        if (drift <= DURATION_MISMATCH_TOLERANCE_MS || overrideIsStale || coldStartPassed) {
            if (pausedOverrideOwnsThisToken) {
                pausedPositionOverrideMediaId = null
                pausedPositionOverrideToken = null
                pausedPositionOverrideMs = null
                pausedPositionOverrideSetAtMs = 0L
            }
            if (coldStartSnapshotMediaId == safeMediaId && coldStartSnapshotToken == activeToken) {
                clearColdStartSnapshot()
            }
            return safeReportedPosition
        }

        return preferredPosition
    }

    private fun activatePlaybackOccurrence(
        mediaId: String?,
        forceNewOccurrence: Boolean
    ): Long? {
        val safeMediaId = mediaId?.takeIf { it.isNotBlank() } ?: run {
            activePositionOccurrenceMediaId = null
            activePositionOccurrenceToken = 0L
            if (forceNewOccurrence) {
                pausedPositionOverrideMediaId = null
                pausedPositionOverrideToken = null
                pausedPositionOverrideMs = null
                pausedPositionOverrideSetAtMs = 0L
            }
            return null
        }

        val shouldAdvance =
            forceNewOccurrence ||
                activePositionOccurrenceToken == 0L ||
                activePositionOccurrenceMediaId != safeMediaId

        if (!shouldAdvance) {
            return activePositionOccurrenceToken
        }

        activePositionOccurrenceMediaId = safeMediaId
        activePositionOccurrenceToken = nextPositionOccurrenceToken++

        pausedPositionOverrideMediaId = null
        pausedPositionOverrideToken = null
        pausedPositionOverrideMs = null
        pausedPositionOverrideSetAtMs = 0L

        if (coldStartSnapshotToken != null) {
            clearColdStartSnapshot()
        } else if (coldStartSnapshotMediaId == safeMediaId && coldStartSnapshotPositionMs != null) {
            coldStartSnapshotToken = activePositionOccurrenceToken
        } else if (coldStartSnapshotMediaId != null) {
            clearColdStartSnapshot()
        }

        return activePositionOccurrenceToken
    }
    
    /* -------------------------------------------------------------------------- */
    /*                               Playback Controls                            */
    /* -------------------------------------------------------------------------- */

    fun playPause() {
        val castSession = castStateHolder.castSession.value
        val remoteMediaClient = castSession?.remoteMediaClient

        if (castSession != null && remoteMediaClient != null) {
            val remotePlayback = remoteMediaClient.mediaStatus?.let { mediaStatus ->
                CastRemotePlaybackState.project(
                    mediaStatus = mediaStatus,
                    previousPlayIntent = _stablePlayerState.value.playWhenReady
                )
            }
            if (remoteMediaClient.isPlaying || remotePlayback?.playWhenReady == true) {
                castStateHolder.castPlayer?.pause()
                _stablePlayerState.update {
                    it.copy(
                        isPlaying = false,
                        playWhenReady = false,
                        isBuffering = false
                    )
                }
            } else {
                if (remoteMediaClient.mediaQueue.itemCount > 0) {
                    castStateHolder.castPlayer?.play()
                    _stablePlayerState.update {
                        it.copy(
                            isPlaying = true,
                            playWhenReady = true
                        )
                    }
                } else {
                    Timber.w("Remote queue empty, cannot resume.")
                }
            }
        } else {
            val controller = activeLocalPlayer()
            if (controller.isPlaying) {
                controller.pause()
            } else {
                if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                    controller.prepare()
                }
                controller.play()
            }
        }
    }

    /**
     * 有效时长：优先用稳定状态里的 totalDuration；为 0 时直接问引擎当前的 player。
     *
     * 从文件管理器冷启动播放器时，MediaController 还没连上、状态同步器没跑起来，
     * `stablePlayerState.totalDuration` 会一直是 0 —— 外部播放器的进度条分母为 0，
     * 滑条就永远贴 0、拖了也弹回去。引擎的 `masterPlayer.duration` 在 prepare 后
     * 总是有效的，用它兜底即可。
     */
    fun effectiveDurationMs(): Long {
        val stable = _stablePlayerState.value.totalDuration
        if (stable > 0L) return stable
        val engineDuration = runCatching { dualPlayerEngine.masterPlayer.duration }.getOrDefault(0L)
        return engineDuration.coerceAtLeast(0L)
    }

    fun seekTo(position: Long) {
        val castSession = castStateHolder.castSession.value
        if (castSession != null && castSession.remoteMediaClient != null) {
            val targetPosition = position.coerceAtLeast(0L)
            val castPlayer = castStateHolder.castPlayer
            if (castPlayer?.canSeekCurrentItem() == false) {
                remoteSeekUnlockJob?.cancel()
                castStateHolder.setRemotelySeeking(false)
                castSession.remoteMediaClient?.requestStatus()
                notifyCastSeekBlocked()
                Timber.tag(TAG).w("Ignoring Cast seek for current item because receiver-side Ogg seeking is unstable.")
                return
            }
            castStateHolder.setRemotelySeeking(true)
            castStateHolder.setRemotePosition(targetPosition)
            setCurrentPosition(targetPosition)
            if (castPlayer?.seek(targetPosition) != true) {
                castStateHolder.setRemotelySeeking(false)
                castSession.remoteMediaClient?.requestStatus()
                if (castPlayer != null) {
                    notifyCastSeekBlocked()
                }
                return
            }

            remoteSeekUnlockJob?.cancel()
            remoteSeekUnlockJob = scope?.launch {
                // Fail-safe: never keep remote seeking lock indefinitely.
                delay(1800)
                castStateHolder.setRemotelySeeking(false)
                castSession.remoteMediaClient?.requestStatus()
            }
        } else {
            remoteSeekUnlockJob?.cancel()
            castStateHolder.setRemotelySeeking(false)
            val targetPosition = position.coerceAtLeast(0L)
            val player = activeLocalPlayer()
            val currentMediaId = player.currentMediaItem?.mediaId
            rememberPausedPositionOverride(currentMediaId, targetPosition)
            // Mark the seek before dispatching so the engine's HAL-reset heuristic does
            // not misinterpret the resulting STATE_BUFFERING as an audio HAL underflow and
            // rebuild the players (which would race with the in-flight seek command).
            dualPlayerEngine.notifyExternalSeekInitiated()
            player.seekTo(targetPosition)
            // 波形帧游标立即跟随，避免 seek 到下一次位置轮询之间峰值写进错误的桶
            audioVisualizer.syncWaveform(currentMediaId, targetPosition, player.duration)
        }
    }

    fun previousSong(alwaysPrevious: Boolean = false) {
        val castSession = castStateHolder.castSession.value
        if (castSession != null && castSession.remoteMediaClient != null) {
            castStateHolder.castPlayer?.previous()
        } else {
            val controller = activeLocalPlayer()
            if (!alwaysPrevious && controller.currentPosition > 10000) {
                controller.seekTo(0)
            } else if (alwaysPrevious && controller.hasPreviousMediaItem()) {
                controller.seekToPreviousMediaItem()
            } else {
                controller.seekToPrevious()
            }
        }
    }

    fun nextSong() {
        val castSession = castStateHolder.castSession.value
        if (castSession != null && castSession.remoteMediaClient != null) {
            castStateHolder.castPlayer?.next()
        } else {
             activeLocalPlayer().seekToNext()
        }
    }

    fun cycleRepeatMode() {
        val castSession = castStateHolder.castSession.value
        val remoteMediaClient = castSession?.remoteMediaClient

        if (castSession != null && remoteMediaClient != null) {
            val currentRepeatMode = remoteMediaClient.mediaStatus?.getQueueRepeatMode() ?: CAST_REPEAT_OFF
            val newMode = when (currentRepeatMode) {
                CAST_REPEAT_OFF -> CAST_REPEAT_ALL
                CAST_REPEAT_ALL -> CAST_REPEAT_SINGLE
                CAST_REPEAT_SINGLE -> CAST_REPEAT_OFF
                CAST_REPEAT_ALL_AND_SHUFFLE -> CAST_REPEAT_OFF
                else -> CAST_REPEAT_OFF
            }
            castStateHolder.castPlayer?.setRepeatMode(newMode)
            
            // Map remote mode back to local constant for persistence/UI
            val mappedLocalMode = when (newMode) {
                CAST_REPEAT_SINGLE -> Player.REPEAT_MODE_ONE
                CAST_REPEAT_ALL, CAST_REPEAT_ALL_AND_SHUFFLE -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
            scope?.launch { userPreferencesRepository.setRepeatMode(mappedLocalMode) }
            _stablePlayerState.update { it.copy(repeatMode = mappedLocalMode) }
        } else {
            val currentMode = _stablePlayerState.value.repeatMode
            val newMode = when (currentMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_OFF
                else -> Player.REPEAT_MODE_OFF
            }
            mediaController?.repeatMode = newMode
            scope?.launch { userPreferencesRepository.setRepeatMode(newMode) }
            _stablePlayerState.update { it.copy(repeatMode = newMode) }
        }
    }

    fun setRepeatMode(mode: Int) {
        val castSession = castStateHolder.castSession.value
        val remoteMediaClient = castSession?.remoteMediaClient

        if (castSession != null && remoteMediaClient != null) {
            val remoteMode = when (mode) {
                Player.REPEAT_MODE_ONE -> CAST_REPEAT_SINGLE
                Player.REPEAT_MODE_ALL -> CAST_REPEAT_ALL
                else -> CAST_REPEAT_OFF
            }
            castStateHolder.castPlayer?.setRepeatMode(remoteMode)
        } else {
             mediaController?.repeatMode = mode
        }
        
        scope?.launch { userPreferencesRepository.setRepeatMode(mode) }
        _stablePlayerState.update { it.copy(repeatMode = mode) }
    }

    /* -------------------------------------------------------------------------- */
    /*                               Progress Updates                             */
    /* -------------------------------------------------------------------------- */
    
    private var progressJob: kotlinx.coroutines.Job? = null
    private var sharedCollectorsStarted = false

    /**
     * Reconciles duration reported by the player with the current song metadata duration.
     *
     * Why:
     * - During some transitions (notably crossfade player swaps), the reported duration can lag
     *   behind the currently visible track for a short period.
     * - Relying only on one source can make progress run too slow/fast.
     */
    private fun resolveEffectiveDuration(
        reportedDurationMs: Long,
        songDurationHintMs: Long,
        currentPositionMs: Long
    ): Long {
        val reported = when {
            reportedDurationMs == C.TIME_UNSET -> 0L
            reportedDurationMs < 0L -> 0L
            else -> reportedDurationMs
        }
        val hint = songDurationHintMs.coerceAtLeast(0L)
        val position = currentPositionMs.coerceAtLeast(0L)

        if (reported <= 0L) return hint
        if (hint <= 0L) return reported

        val diff = abs(reported - hint)
        if (diff <= DURATION_MISMATCH_TOLERANCE_MS) return reported

        // If playback already passed the metadata hint, trust the reported duration to avoid clipping.
        if (position > hint + DURATION_MISMATCH_TOLERANCE_MS && reported >= position) {
            return reported
        }

        // Otherwise prefer the shorter duration to avoid stale longer values after swaps.
        val resolved = minOf(reported, hint)
        if (diff > 10_000L) {
            Timber.tag(TAG).w(
                "Duration mismatch resolved (reported=%dms, hint=%dms, pos=%dms, resolved=%dms)",
                reported, hint, position, resolved
            )
        }
        return resolved
    }

    fun resolveDurationForPlaybackState(
        reportedDurationMs: Long,
        songDurationHintMs: Long,
        currentPositionMs: Long
    ): Long = resolveEffectiveDuration(
        reportedDurationMs = reportedDurationMs,
        songDurationHintMs = songDurationHintMs,
        currentPositionMs = currentPositionMs
    )

    fun startProgressUpdates() {
        // ⚡ 自愈式进度轮询（治本）：启动后不再依赖外部反复 start/stop 的时序，
        // 循环每 tick 实时读取订阅者数量：
        //   - 无订阅者（全屏/迷你播放器都未组合）→ 低开销轮询等待，订阅出现即自动恢复；
        //   - 有订阅者 → 持续采样并推进 _currentPosition。
        // 这消除了 subscriptionCount.collectLatest 捕获旧值导致的"进度条偶发不动"竞态。
        if (progressJob?.isActive == true) return
        stopProgressUpdates()
        progressJob = scope?.launch {
            while (isActive) {
                // ⚡ 位置始终推进：原实现当 _currentPosition 无订阅者（全屏/迷你播放器
                // 都未组合）时只空转 delay 不采样，一旦订阅因生命周期时序/竞态未恢复，
                // 位置永久冻结 → 进度条有概率完全卡住、退出重进才恢复。
                // 现在无订阅者时也以低速 tick 持续推进位置（订阅恢复自动回到高精度）。
                val tickMs = currentProgressTickMs()
                val castSession = castStateHolder.castSession.value
                val remoteClient = castSession?.remoteMediaClient
                val isRemote = remoteClient != null

                if (isRemote) {
                    val activeRemoteClient = checkNotNull(remoteClient)
                    val previousPlayIntent = _stablePlayerState.value.playWhenReady
                    val remotePlayback = activeRemoteClient.mediaStatus?.let { mediaStatus ->
                        CastRemotePlaybackState.project(
                            mediaStatus = mediaStatus,
                            previousPlayIntent = previousPlayIntent
                        )
                    }
                    val isRemotePlaying = remotePlayback?.isPlaying ?: activeRemoteClient.isPlaying
                    val remotePlayWhenReady = remotePlayback?.playWhenReady ?: activeRemoteClient.isPlaying
                    val currentPosition = activeRemoteClient.approximateStreamPosition.coerceAtLeast(0L)
                    val songDurationHint = _stablePlayerState.value.currentSong?.duration ?: 0L
                    val duration = resolveEffectiveDuration(
                        reportedDurationMs = activeRemoteClient.streamDuration,
                        songDurationHintMs = songDurationHint,
                        currentPositionMs = currentPosition
                    )
                    val isRemotelySeeking = castStateHolder.isRemotelySeeking.value
                    if (!isRemotelySeeking) {
                        castStateHolder.setRemotePosition(currentPosition)
                    }

                    val nextPosition = if (isRemotelySeeking) _currentPosition.value else currentPosition
                    if (_currentPosition.value != nextPosition) {
                        _currentPosition.value = nextPosition
                    }

                    _stablePlayerState.update { state ->
                        if (
                            state.totalDuration == duration &&
                            state.isPlaying == isRemotePlaying &&
                            state.playWhenReady == remotePlayWhenReady &&
                            state.isBuffering == (remotePlayback?.isBuffering ?: false)
                        ) {
                            state
                        } else {
                            state.copy(
                                totalDuration = duration,
                                isPlaying = isRemotePlaying,
                                playWhenReady = remotePlayWhenReady,
                                isBuffering = remotePlayback?.isBuffering ?: false
                            )
                        }
                    }
                } else {
                    val controller = activeLocalPlayer()
                    if (shouldSampleLocalProgress(controller)) {
                        val visibleSong = _stablePlayerState.value.currentSong
                        val currentMediaId = controller.currentMediaItem?.mediaId
                        val hasMediaMismatch = visibleSong?.id != null &&
                            currentMediaId != null &&
                            visibleSong.id != currentMediaId

                        if (hasMediaMismatch) {
                            // ⚡ 有界错位：短暂错位（交叉淡化/预加载窗口）跳过该 tick；
                            // 超过 RESYNC 窗口触发一次 UI 重同步；再超过 OVERRIDE 窗口
                            // 仍错位则按播放器实际位置采样（宁可短暂歌名不一致也不冻结）。
                            // ⚠️ 2026-12-06 真机反馈：直接放开采样后两个进度条都冻住 ——
                            //    错位时 resolveUiPosition 走外部 mediaId 的 occurrence 解析
                            //    可能把位置钉死。这里恢复有界阻塞（迷你条正常的状态），
                            //    全屏滑块的位置来源另行排查（docs/known-issues.md）。
                            val nowMs = SystemClock.elapsedRealtime()
                            if (mediaMismatchSinceMs == 0L) {
                                mediaMismatchSinceMs = nowMs
                                mediaMismatchResyncRequested = false
                            }
                            if (!mediaMismatchResyncRequested &&
                                nowMs - mediaMismatchSinceMs >= MEDIA_MISMATCH_RESYNC_MS
                            ) {
                                mediaMismatchResyncRequested = true
                                Timber.tag(TAG).w(
                                    "Media mismatch persisted (%s vs %s), requesting UI re-sync",
                                    visibleSong?.id,
                                    currentMediaId
                                )
                                onUiMediaDesync?.invoke()
                            }
                            if (nowMs - mediaMismatchSinceMs < MEDIA_MISMATCH_OVERRIDE_MS) {
                                delay(tickMs)
                                continue
                            }
                            // fall through：按播放器实际位置采样
                        } else {
                            mediaMismatchSinceMs = 0L
                            mediaMismatchResyncRequested = false
                        }

                        val currentPosition = controller.currentPosition.coerceAtLeast(0L)
                        val songDurationHint = visibleSong?.duration ?: 0L
                        val duration = resolveEffectiveDuration(
                            reportedDurationMs = controller.duration,
                            songDurationHintMs = songDurationHint,
                            currentPositionMs = currentPosition
                        )

                        val resolvedPosition = resolveUiPosition(currentMediaId, currentPosition)
                        if (_currentPosition.value != resolvedPosition) {
                            _currentPosition.value = resolvedPosition
                        }

                        // ⚡ 波形进度条：周期性把帧游标钉回当前播放位置，seek / 变速 /
                        //   解码时钟漂移都会被自然吸收；本地文件额外触发一次整轨提前分析。
                        audioVisualizer.syncWaveform(currentMediaId, resolvedPosition, duration)
                        val waveformSong = visibleSong?.takeIf { it.id == currentMediaId }
                        if (waveformSong != null) {
                            maybeStartLocalWaveformAnalysis(waveformSong, duration)
                        }

                        _stablePlayerState.update { state ->
                            if (state.totalDuration == duration) {
                                state
                            } else {
                                state.copy(totalDuration = duration)
                            }
                        }
                    }
                }
                delay(tickMs)
            }
        }?.also { job ->
            // ⚡ 循环体里任何一次采样抛异常都会让协程悄悄结束、进度永久冻结（退出重进才恢复）。
            //    这里兜底：非取消原因结束时记日志并在 1s 后重启循环。
            job.invokeOnCompletion { cause ->
                if (cause != null && cause !is kotlinx.coroutines.CancellationException) {
                    Timber.tag(TAG).w(cause, "Progress loop died — restarting in 1s")
                    scope?.launch {
                        delay(1_000L)
                        startProgressUpdates()
                    }
                }
            }
        }
    }

    private fun shouldSampleLocalProgress(controller: Player): Boolean {
        if (isSeeking) return false
        if (controller.mediaItemCount <= 0) return false
        if (controller.isPlaying) return true

        // 未在播放时也保持采样：playWhenReady 为 true 但处于缓冲/准备阶段的
        // 状态也要持续推进位置（订阅恢复后进度条不会卡住）。
        return controller.playWhenReady &&
            controller.playbackState != Player.STATE_IDLE
    }

    /**
     * 本地文件（content/file scheme）整轨解码一次，生成真实波形。
     *
     * 在线音源不做整轨分析（那等于把整首歌下载一遍），改由
     * [AudioVisualizer] 边播边累积；本地文件则一次性算完整首并写入其进程内缓存。
     * 同一首歌只分析一次；时长未知时等下一次轮询。
     */
    private fun maybeStartLocalWaveformAnalysis(song: Song, durationMs: Long) {
        // ⚡ 没有消费者（「波形」进度条样式 / Web 远控都没开）就不做整轨解码
        if (!waveformAnalysisNeeded) return
        if (durationMs <= 0L) return
        if (waveformAnalysisSongId == song.id) return

        val uri = runCatching { MediaItemBuilder.playbackUri(song) }.getOrNull() ?: return
        val scheme = uri.scheme
        if (scheme != "content" && scheme != "file") return

        waveformAnalysisSongId = song.id
        waveformAnalysisJob?.cancel()
        waveformAnalysisJob = scope?.launch {
            AudioDecoder.decodeWaveformPeaks(
                context = appContext,
                uri = uri,
                bucketCount = AudioVisualizer.WAVE_BUCKETS,
                durationMs = durationMs
            ).onSuccess { peaks ->
                audioVisualizer.submitLocalWaveform(song.id, peaks)
            }.onFailure { error ->
                Timber.tag(TAG).w(error, "Local waveform analysis failed for %s", song.id)
            }
        }
    }

    private fun currentProgressTickMs(): Long {
        ensureScreenStateReceiver()
        if (!screenInteractive) return BACKGROUND_TICK_MS
        // ⚡ 省电：暂停时位置不会自行变化 → 2s 低频采样（代替 250ms/1s 常转）。
        //    播放恢复后自动回到高精度档位；seek 修正最迟 2s 内可见。
        if (!_stablePlayerState.value.isPlaying) return PAUSED_TICK_MS
        // Interactive but the slider isn't mounted (mini-player / lock-screen
        // notification only) — second-level precision is enough.
        return if (_sliderUiMounted.value) SLIDER_TICK_MS else MINIPLAYER_TICK_MS
    }

    fun stopProgressUpdates() {
        progressJob?.cancel()
        progressJob = null
    }

    /* -------------------------------------------------------------------------- */
    /*                               Shuffle & Repeat                             */
    /* -------------------------------------------------------------------------- */

    private data class PreparedQueueReplacement(
        val mediaItems: List<MediaItem>,
        val targetIndex: Int
    )

    private data class PreparedQueueSegments(
        val beforeCurrent: List<MediaItem>,
        val afterCurrent: List<MediaItem>
    )

    private fun reorderQueueInPlace(player: Player, desiredQueue: List<Song>): Boolean {
        if (desiredQueue.isEmpty()) return false

        val currentCount = player.mediaItemCount
        if (currentCount != desiredQueue.size) {
            Timber.tag(TAG).w(
                "Cannot reorder queue in place: size mismatch (player=%d, desired=%d)",
                currentCount,
                desiredQueue.size
            )
            return false
        }

        val currentIds = MutableList(currentCount) { index ->
            player.getMediaItemAt(index).mediaId
        }
        val desiredIds = desiredQueue.map { it.id }

        val currentCounts = currentIds.groupingBy { it }.eachCount()
        val desiredCounts = desiredIds.groupingBy { it }.eachCount()
        if (currentCounts != desiredCounts) {
            Timber.tag(TAG).w("Cannot reorder queue in place: mediaId mismatch")
            return false
        }

        for (targetIndex in desiredIds.indices) {
            val desiredId = desiredIds[targetIndex]
            if (currentIds[targetIndex] == desiredId) continue

            var fromIndex = -1
            for (searchIndex in targetIndex + 1 until currentIds.size) {
                if (currentIds[searchIndex] == desiredId) {
                    fromIndex = searchIndex
                    break
                }
            }

            if (fromIndex == -1) {
                Timber.tag(TAG).w(
                    "Cannot reorder queue in place: target mediaId '%s' not found",
                    desiredId
                )
                return false
            }

            player.moveMediaItem(fromIndex, targetIndex)
            val movedId = currentIds.removeAt(fromIndex)
            currentIds.add(targetIndex, movedId)
        }

        return true
    }

    /**
     * Replaces the player timeline with [newQueue] in a single setMediaItems call,
     * preserving the currently playing song and its position. This is O(1) IPC calls
     * versus O(n) for reorderQueueInPlace, making it suitable for large queue shuffles.
     */
    private suspend fun buildQueueReplacement(
        newQueue: List<Song>,
        targetIndex: Int,
        currentMediaItem: MediaItem?
    ): PreparedQueueReplacement = withContext(Dispatchers.Default) {
        val safeTargetIndex = targetIndex.coerceIn(0, (newQueue.size - 1).coerceAtLeast(0))
        val mediaItems = List(newQueue.size) { index ->
            currentMediaItem
                ?.takeIf { index == safeTargetIndex && it.mediaId == newQueue[safeTargetIndex].id }
                ?: MediaItemBuilder.build(newQueue[index])
        }

        PreparedQueueReplacement(
            mediaItems = mediaItems,
            targetIndex = safeTargetIndex
        )
    }

    private suspend fun buildQueueSegments(
        newQueue: List<Song>,
        currentIndex: Int,
        currentMediaItem: MediaItem?
    ): PreparedQueueSegments? = withContext(Dispatchers.Default) {
        val safeCurrentIndex = currentIndex.coerceIn(0, (newQueue.size - 1).coerceAtLeast(0))
        val currentQueueSong = newQueue.getOrNull(safeCurrentIndex) ?: return@withContext null
        if (currentMediaItem?.mediaId != currentQueueSong.id) {
            return@withContext null
        }

        val beforeCurrent = List(safeCurrentIndex) { index ->
            MediaItemBuilder.build(newQueue[index])
        }
        val afterStartIndex = safeCurrentIndex + 1
        val afterCurrent = List((newQueue.size - afterStartIndex).coerceAtLeast(0)) { offset ->
            MediaItemBuilder.build(newQueue[afterStartIndex + offset])
        }

        PreparedQueueSegments(
            beforeCurrent = beforeCurrent,
            afterCurrent = afterCurrent
        )
    }

    private fun replacePlayerQueuePreservingCurrent(
        currentIndex: Int,
        preparedSegments: PreparedQueueSegments
    ): Boolean {
        val masterPlayer = dualPlayerEngine.masterPlayer
        val mediaItemCount = masterPlayer.mediaItemCount
        if (currentIndex !in 0 until mediaItemCount) {
            return false
        }

        val afterStartIndex = currentIndex + 1
        if (preparedSegments.beforeCurrent.size != currentIndex) {
            return false
        }
        if (preparedSegments.afterCurrent.size != (mediaItemCount - afterStartIndex)) {
            return false
        }

        if (currentIndex > 0) {
            masterPlayer.replaceMediaItems(0, currentIndex, preparedSegments.beforeCurrent)
        }
        masterPlayer.replaceMediaItems(afterStartIndex, mediaItemCount, preparedSegments.afterCurrent)
        return masterPlayer.currentMediaItemIndex == currentIndex
    }

    private fun replacePlayerQueue(
        player: Player,
        preparedQueue: PreparedQueueReplacement,
        currentPosition: Long
    ) {
        val shouldResumePlayback = player.playWhenReady || player.isPlaying
        val masterPlayer = dualPlayerEngine.masterPlayer

        masterPlayer.setMediaItems(
            preparedQueue.mediaItems,
            preparedQueue.targetIndex,
            currentPosition
        )

        if (shouldResumePlayback) {
            masterPlayer.playWhenReady = true
            if (!masterPlayer.isPlaying) {
                masterPlayer.play()
            }
        }
    }

    fun toggleShuffle(
        currentSongs: List<Song>,
        currentSong: Song?,
        currentQueueSourceName: String,
        updateQueueCallback: (List<Song>) -> Unit
    ) {
        val nowMs = SystemClock.elapsedRealtime()
        if (shuffleToggleJob?.isActive == true) return
        if ((nowMs - lastShuffleToggleFinishedAtMs) < SHUFFLE_TOGGLE_COOLDOWN_MS) return

        val coroutineScope = scope ?: return
        val castSession = castStateHolder.castSession.value
        if (castSession != null && castSession.remoteMediaClient != null) {
            shuffleToggleJob = coroutineScope.launch {
                _stablePlayerState.update { it.copy(isShuffleTransitionInProgress = true) }
                try {
                    val remoteMediaClient = castSession.remoteMediaClient
                    val newRepeatMode = if (remoteMediaClient?.mediaStatus?.getQueueRepeatMode() == CAST_REPEAT_ALL_AND_SHUFFLE) {
                        CAST_REPEAT_ALL
                    } else {
                        CAST_REPEAT_ALL_AND_SHUFFLE
                    }
                    castStateHolder.castPlayer?.setRepeatMode(newRepeatMode)
                } finally {
                    lastShuffleToggleFinishedAtMs = SystemClock.elapsedRealtime()
                    _stablePlayerState.update { it.copy(isShuffleTransitionInProgress = false) }
                    shuffleToggleJob = null
                }
            }
         } else {
            shuffleToggleJob = coroutineScope.launch {
                _stablePlayerState.update { it.copy(isShuffleTransitionInProgress = true) }
                try {
                    val player = mediaController ?: return@launch
                    if (currentSongs.isEmpty()) return@launch

                    val isCurrentlyShuffled = _stablePlayerState.value.isShuffleEnabled

                    if (!isCurrentlyShuffled) {
                        // Enable Shuffle
                        if (!queueStateHolder.hasOriginalQueue()) {
                            queueStateHolder.setOriginalQueueOrder(currentSongs)
                            queueStateHolder.saveOriginalQueueState(currentSongs, currentQueueSourceName)
                        }

                        val currentMediaId = player.currentMediaItem?.mediaId ?: currentSong?.id
                        val playerCurrentIndex = player.currentMediaItemIndex
                            .takeIf { it in currentSongs.indices }
                        val currentIndex = when {
                            playerCurrentIndex != null && currentMediaId != null &&
                                currentSongs.getOrNull(playerCurrentIndex)?.id == currentMediaId -> playerCurrentIndex
                            playerCurrentIndex != null && currentMediaId == null -> playerCurrentIndex
                            currentMediaId != null ->
                                currentSongs.indexOfFirst { it.id == currentMediaId }.takeIf { it >= 0 }
                            else -> null
                        } ?: 0
                        val currentPosition = player.currentPosition
                        val wasPlaying = player.isPlaying
                        val currentMediaItem = player.currentMediaItem

                        // Run heavy shuffle work off main to keep UI and playback responsive.
                        val shuffledQueue = withContext(Dispatchers.Default) {
                            QueueUtils.buildAnchoredShuffleQueueSuspending(currentSongs, currentIndex)
                        }

                        // For large queues, use bulk replace (1 IPC call) instead of
                        // per-item moveMediaItem (n IPC calls) which freezes the UI.
                        if (currentSongs.size > BULK_REPLACE_THRESHOLD) {
                            val preservedReplacement = buildQueueSegments(
                                newQueue = shuffledQueue,
                                currentIndex = currentIndex,
                                currentMediaItem = currentMediaItem
                            )
                            val replacedInPlace = preservedReplacement?.let { preparedSegments ->
                                replacePlayerQueuePreservingCurrent(currentIndex, preparedSegments)
                            } == true

                            if (!replacedInPlace) {
                                val preparedQueue = buildQueueReplacement(
                                    newQueue = shuffledQueue,
                                    targetIndex = currentIndex,
                                    currentMediaItem = currentMediaItem
                                )
                                replacePlayerQueue(player, preparedQueue, currentPosition)
                            }
                        } else {
                            val reordered = reorderQueueInPlace(player, shuffledQueue)
                            if (!reordered) {
                                val preservedReplacement = buildQueueSegments(
                                    newQueue = shuffledQueue,
                                    currentIndex = currentIndex,
                                    currentMediaItem = currentMediaItem
                                )
                                val replacedInPlace = preservedReplacement?.let { preparedSegments ->
                                    replacePlayerQueuePreservingCurrent(currentIndex, preparedSegments)
                                } == true

                                if (!replacedInPlace) {
                                    val preparedQueue = buildQueueReplacement(
                                        newQueue = shuffledQueue,
                                        targetIndex = currentIndex,
                                        currentMediaItem = currentMediaItem
                                    )
                                    replacePlayerQueue(player, preparedQueue, currentPosition)
                                }
                            }
                        }

                        updateQueueCallback(shuffledQueue)
                        _stablePlayerState.update { it.copy(isShuffleEnabled = true) }
                        if (wasPlaying && !player.isPlaying) {
                            player.play()
                        }

                        scope?.launch {
                            if (userPreferencesRepository.persistentShuffleEnabledFlow.first()) {
                                userPreferencesRepository.setShuffleOn(true)
                            }
                        }
                    } else {
                        // Disable Shuffle
                        scope?.launch {
                            if (userPreferencesRepository.persistentShuffleEnabledFlow.first()) {
                                userPreferencesRepository.setShuffleOn(false)
                            }
                        }

                        if (!queueStateHolder.hasOriginalQueue()) {
                            _stablePlayerState.update { it.copy(isShuffleEnabled = false) }
                            return@launch
                        }

                        val originalQueue = queueStateHolder.originalQueueOrder
                        val wasPlaying = player.isPlaying
                        val currentPosition = player.currentPosition
                        val currentSongId = currentSong?.id ?: player.currentMediaItem?.mediaId
                        val currentMediaItem = player.currentMediaItem
                        val originalIndex = originalQueue.indexOfFirst { it.id == currentSongId }.takeIf { it >= 0 }

                        if (originalIndex == null) {
                            _stablePlayerState.update { it.copy(isShuffleEnabled = false) }
                            return@launch
                        }

                        // Use bulk replace for large queues to avoid UI freeze
                        if (originalQueue.size > BULK_REPLACE_THRESHOLD) {
                            val preservedReplacement = buildQueueSegments(
                                newQueue = originalQueue,
                                currentIndex = originalIndex,
                                currentMediaItem = currentMediaItem
                            )
                            val replacedInPlace = preservedReplacement?.let { preparedSegments ->
                                replacePlayerQueuePreservingCurrent(originalIndex, preparedSegments)
                            } == true

                            if (!replacedInPlace) {
                                val preparedQueue = buildQueueReplacement(
                                    newQueue = originalQueue,
                                    targetIndex = originalIndex,
                                    currentMediaItem = currentMediaItem
                                )
                                replacePlayerQueue(player, preparedQueue, currentPosition)
                            }
                        } else {
                            val reordered = reorderQueueInPlace(player, originalQueue)
                            if (!reordered) {
                                val preservedReplacement = buildQueueSegments(
                                    newQueue = originalQueue,
                                    currentIndex = originalIndex,
                                    currentMediaItem = currentMediaItem
                                )
                                val replacedInPlace = preservedReplacement?.let { preparedSegments ->
                                    replacePlayerQueuePreservingCurrent(originalIndex, preparedSegments)
                                } == true

                                if (!replacedInPlace) {
                                    val preparedQueue = buildQueueReplacement(
                                        newQueue = originalQueue,
                                        targetIndex = originalIndex,
                                        currentMediaItem = currentMediaItem
                                    )
                                    replacePlayerQueue(player, preparedQueue, currentPosition)
                                }
                            }
                        }

                        updateQueueCallback(originalQueue)
                        _stablePlayerState.update { it.copy(isShuffleEnabled = false) }
                        if (wasPlaying && !player.isPlaying) {
                            player.play()
                        }
                    }
                } finally {
                    lastShuffleToggleFinishedAtMs = SystemClock.elapsedRealtime()
                    _stablePlayerState.update { it.copy(isShuffleTransitionInProgress = false) }
                    shuffleToggleJob = null
                }
            }
        }
    }

    fun onCleared() {
        stopProgressUpdates()
        remoteSeekUnlockJob?.cancel()
        remoteSeekUnlockJob = null
        shuffleToggleJob?.cancel()
        shuffleToggleJob = null
        // scope 为长生命周期自持有，不随单个 ViewModel 销毁而置空（见 scope 字段注释）。
        onCastSeekBlocked = null
    }

}
