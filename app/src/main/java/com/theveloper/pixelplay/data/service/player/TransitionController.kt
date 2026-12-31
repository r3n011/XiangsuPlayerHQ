package com.theveloper.pixelplay.data.service.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import com.theveloper.pixelplay.data.model.TransitionMode
import com.theveloper.pixelplay.data.model.TransitionResolution
import com.theveloper.pixelplay.data.model.TransitionSource
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.repository.TransitionRepository
import com.theveloper.pixelplay.data.service.transition.TransitionMixEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates song transitions by observing the player state and
 * commanding the DualPlayerEngine.
 */
@OptIn(UnstableApi::class)
@Singleton
class TransitionController @Inject constructor(
    private val engine: DualPlayerEngine,
    private val transitionRepository: TransitionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val mixEngine: TransitionMixEngine,
) {
    // ⚡ 必须是 var：release() 会 scope.cancel()，而本类是 @Singleton，服务重启后
    //    initialize() 若不重建 scope，之后所有 scope.launch 都落在已取消的作用域上静默不执行
    //    —— 旧交叉淡入在进程内永久失效。
    private var scope: CoroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var transitionListener: Player.Listener? = null
    private var transitionSchedulerJob: Job? = null
    private var currentObservedPlayer: Player? = null

    private val swapListener: (Player) -> Unit = { newPlayer ->
        Timber.tag("TransitionDebug").d("Controller detected player swap. Moving listener.")
        transitionListener?.let { listener ->
            currentObservedPlayer?.removeListener(listener)
            currentObservedPlayer = newPlayer
            newPlayer.addListener(listener)

            // Delay before scheduling so the incoming track's duration has time to resolve
            // and currentPosition stabilizes. Without this, scheduleTransitionFor reads
            // C.TIME_UNSET for duration, waits, then finds currentPosition already past
            // transitionPoint and fires another crossfade immediately on the new track.
            if (newPlayer.isPlaying) {
                val item = newPlayer.currentMediaItem
                if (item != null) {
                    scope.launch {
                        delay(1_000L)
                        // Re-check both that this is still the observed player AND that the
                        // track hasn't changed during the delay. If the user skipped while
                        // we were waiting, currentMediaItem will differ from the captured
                        // item and we must not schedule a transition for the stale track.
                        // onMediaItemTransition will have already fired for the new track,
                        // so we can safely drop this work.
                        if (currentObservedPlayer === newPlayer &&
                            newPlayer.currentMediaItem?.mediaId == item.mediaId
                        ) {
                            scheduleTransitionFor(item)
                        }
                    }
                }
            }
        }
    }

    /**
     * Attaches the controller to the player engine to start listening for state changes.
     */
    fun initialize() {
        if (transitionListener != null) return // Already initialized

        scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

        Timber.tag("TransitionDebug").d("Initializing TransitionController...")

        transitionListener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                Timber.tag("TransitionDebug").d("onMediaItemTransition: %s (reason=%d)", mediaItem?.mediaId, reason)
                // When we naturally move to a new song, ensure pauseAtEnd is OFF by default.
                engine.setPauseAtEndOfMediaItems(shouldPause = false)

                mediaItem?.let { scheduleTransitionFor(it) }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val job = transitionSchedulerJob
                if (isPlaying && (job == null || job.isCompleted)) {
                    // If playback resumes and no transition is scheduled, schedule one.
                    Timber.tag("TransitionDebug").d("Playback resumed. Checking if transition needs scheduling.")
                    engine.masterPlayer.currentMediaItem?.let { scheduleTransitionFor(it) }
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                    // The queue has changed (e.g., reordered, item removed).
                    Timber.tag("TransitionDebug").d("Timeline changed (reason=%d). Cancelling pending transition.", reason)
                    transitionSchedulerJob?.cancel()
                    engine.cancelNext()

                    // Try to reschedule for the current item
                     engine.masterPlayer.currentMediaItem?.let { scheduleTransitionFor(it) }
                }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                Timber.tag("TransitionDebug").d("Repeat mode changed to %d. Rescheduling transition.", repeatMode)
                transitionSchedulerJob?.cancel()
                engine.cancelNext()
                engine.masterPlayer.currentMediaItem?.let { scheduleTransitionFor(it) }
            }
        }

        // Initial setup
        currentObservedPlayer = engine.masterPlayer
        currentObservedPlayer?.addListener(transitionListener!!)
        engine.addPlayerSwapListener(swapListener)

        // 智能过渡混音引擎接管「有分析数据」的曲目；这里只启动它的进度订阅。
        mixEngine.start()

        // ⚡ 混音降级回调：副播放器预载失败/超时（在线流、云歌曲常见）时，
        //    本曲交给旧交叉淡入兜底 —— 否则两套调度都沉默，表现为直接硬切歌。
        mixEngine.onLegacyFallbackNeeded = { mediaId ->
            val item = engine.masterPlayer.currentMediaItem
            if (item?.mediaId == mediaId && !engine.isManagedOverlapRunning()) {
                Timber.tag("TransitionDebug").i(
                    "Mix engine declined track %s (preload failed) — falling back to legacy crossfade",
                    mediaId
                )
                scheduleTransitionFor(item, forceLegacy = true)
            }
        }
    }

    private fun scheduleTransitionFor(currentMediaItem: MediaItem, forceLegacy: Boolean = false) {
        // Cancel any existing job first and reset pauseAtEnd so a stale `true`
        // from the previous job doesn't cause an unexpected pause.
        transitionSchedulerJob?.cancel()
        engine.setPauseAtEndOfMediaItems(shouldPause = false)

        transitionSchedulerJob = scope.launch {
            // If a transition is currently running, cancel it immediately.
            // We are on a new track (or starting fresh), so the old crossfade is stale.
            if (engine.isTransitionRunning()) {
                Timber.tag("TransitionDebug").d("Cancelling active transition to schedule next...")
                engine.cancelNext()
            }

            // Debounce preparing the next track during rapid skips
            delay(1500)

            // 智能混音接管：避免旧的简单交叉淡入与 60Hz 双轨混音同时改写音量。
            // 不要 cancelNext()：混音引擎可能已经为本曲预载了副播放器。
            // forceLegacy=true 表示混音引擎已声明本曲无法混音（预载失败），必须走旧路径。
            if (!forceLegacy && mixEngine.shouldHandleTrack(currentMediaItem.mediaId)) {
                engine.setPauseAtEndOfMediaItems(shouldPause = false)
                return@launch
            }

            val player = engine.masterPlayer
            val repeatMode = player.repeatMode
            val transitionTarget = engine.getNextTransitionTarget(currentMediaItem, repeatMode)

            // If there is no next track and we're not looping, cancel any pending transition and stop.
            if (transitionTarget == null) {
                Timber.tag("TransitionDebug").d(
                    "No next track (currentIndex=%d, count=%d, repeatMode=%d). No transition.",
                    player.currentMediaItemIndex,
                    player.mediaItemCount,
                    repeatMode,
                )
                engine.cancelNext()
                return@launch
            }

            val nextMediaItem = transitionTarget.mediaItem

            val playlistId = currentMediaItem.mediaMetadata.extras?.getString("playlistId")
            val fromTrackId = currentMediaItem.mediaId
            val toTrackId = nextMediaItem.mediaId

            Timber.tag("TransitionDebug").d("Resolving settings for playlistId=%s, %s -> %s", playlistId, fromTrackId, toTrackId)

            // Check global crossfade toggle first
            val isCrossfadeEnabledFlow = userPreferencesRepository.isCrossfadeEnabledFlow

            // Use collectLatest to automatically cancel and restart the logic if settings change.
            val settingsFlow = if (playlistId != null) {
                transitionRepository.resolveTransitionSettings(playlistId, fromTrackId, toTrackId)
            } else {
                Timber.tag("TransitionDebug").d("Missing playlistId. Using global settings.")
                transitionRepository.getGlobalSettings().map {
                    TransitionResolution(
                        settings = it,
                        source = TransitionSource.GLOBAL_DEFAULT
                    )
                }
            }

            combine(settingsFlow, isCrossfadeEnabledFlow) { resolution, isEnabled ->
                Pair(resolution, isEnabled)
            }.distinctUntilChanged() // Crucial: prevents restarting the job if the same settings are emitted again
            .collectLatest { (resolution, isEnabled) ->

                val settings = resolution.settings
                Timber.tag("TransitionDebug").d(
                    "Settings resolved: Mode=%s, Duration=%dms, GlobalEnabled=%s, Source=%s",
                    settings.mode, settings.durationMs, isEnabled, resolution.source
                )

                val isGloballyDisabled = resolution.source == TransitionSource.GLOBAL_DEFAULT && !isEnabled

                // If globally disabled and we are using the global defaults, use no transition.
                if (isGloballyDisabled) {
                    Timber.tag("TransitionDebug").d("Crossfade globally disabled. Using default gap.")
                    engine.cancelNext()
                    engine.setPauseAtEndOfMediaItems(shouldPause = false)
                    return@collectLatest
                }

                // If transition is disabled or has no duration, do nothing.
                if (settings.mode == TransitionMode.NONE || settings.durationMs <= 0) {
                    Timber.tag("TransitionDebug").d("Transition disabled or zero duration.")
                    engine.cancelNext()
                    engine.setPauseAtEndOfMediaItems(shouldPause = false)
                    return@collectLatest
                }

                Timber.tag("TransitionDebug").d("Preparing next track for overlap: %s", nextMediaItem.mediaId)
                engine.prepareNext(transitionTarget)

                // Wait for the player to report a valid duration.
                // ⚡ 修复"无法自动下一首"：代理/边下边播流（上游无 Content-Length → chunked）
                // 的 duration 可能永远是 -1，此前 while 会无限等待 → crossfade 永远不触发、
                // job 永不结束。改为有限等待（10s），超时即放弃 crossfade 并确保
                // pauseAtEndOfMediaItems=false，把切歌交还给 ExoPlayer 原生 EOS 自动切换。
                var duration = player.duration
                var durationWaitMs = 0L
                val DURATION_WAIT_TIMEOUT_MS = 10_000L
                while ((duration == C.TIME_UNSET || duration <= 0) &&
                    isActive && durationWaitMs < DURATION_WAIT_TIMEOUT_MS
                ) {
                    delay(500)
                    durationWaitMs += 500L
                    duration = player.duration
                    Timber.tag("TransitionDebug").v("Waiting for duration... (%d)", duration)
                }

                if (!isActive) return@collectLatest

                if (duration == C.TIME_UNSET || duration <= 0) {
                    // 时长未知：无法做 crossfade 时间点规划，放弃手动过渡，
                    // 交还给播放器原生 EOS 自动切歌（并确保不 pauseAtEnd）。
                    Timber.tag("TransitionDebug").w(
                        "Duration still unknown after ${DURATION_WAIT_TIMEOUT_MS}ms — skipping crossfade, relying on native EOS auto-advance."
                    )
                    engine.cancelNext()
                    engine.setPauseAtEndOfMediaItems(false)
                    return@collectLatest
                }

                val minFade = 500L
                val guardWindow = 150L

                if (duration < minFade + guardWindow) {
                    Timber.tag("TransitionDebug").w("Track too short for crossfade (duration=%d).", duration)
                    engine.cancelNext()
                    engine.setPauseAtEndOfMediaItems(false)
                    return@collectLatest
                }

                val maxFadeDuration = (duration - guardWindow).coerceAtLeast(minFade)
                val effectiveDuration = settings.durationMs.toLong()
                    .coerceAtLeast(minFade)
                    .coerceAtMost(maxFadeDuration)

                val transitionPoint = duration - effectiveDuration

                Timber.tag("TransitionDebug").d(
                    "Scheduled %s at %d ms (SongDur: %d). Fade duration: %d ms",
                    settings.mode, transitionPoint, duration, effectiveDuration
                )

                // --- CRITICAL FIX: Enable Pause At End ---
                // We want to control the transition manually, so we prevent auto-advance.
                engine.setPauseAtEndOfMediaItems(shouldPause = true)
                Timber.tag("TransitionDebug").d("Enabled pauseAtEndOfMediaItems to prevent auto-skip.")

                if (transitionPoint <= player.currentPosition) {
                    val remaining = (duration - player.currentPosition).coerceAtLeast(0L)
                    if (remaining > 0L) {
                        val adjustedDuration = remaining.coerceAtMost(effectiveDuration)
                        Timber.tag("TransitionDebug").w("Already past transition point! Triggering immediately.")
                        engine.performTransition(settings.copy(durationMs = adjustedDuration.toInt()))
                    } else {
                        // 🔍 兜底：已播完暂停（pauseAtEnd），剩余 0 → 直接模拟自然播完切歌
                        Timber.tag("TransitionDebug").w("Already at track end (0 ms left) — simulating natural track end.")
                        engine.setPauseAtEndOfMediaItems(shouldPause = false)
                        engine.simulateNaturalTrackEnd()
                    }
                    return@collectLatest
                }

                // Wait loop with adaptive sleep. 250ms near-end cadence still lands the crossfade
                // within ±125ms of the target — imperceptible for a multi-second overlap, and 5×
                // fewer wakeups in the last second of every track.
                while (player.currentPosition < transitionPoint && isActive) {
                    // 🔍 兜底修复"播完暂停不切歌"：pauseAtEndOfMediaItems=true 时，播放器
                    // 播完会暂停在曲尾等 crossfade 手动触发。若 crossfade 因故未及时触发
                    // （调度 job 被重复取消 / 播放器提前播完），立即恢复 pauseAtEnd 并按
                    // repeatMode 手动切歌，杜绝"isPlaying=false 卡在曲尾"。
                    // 判据用 playWhenReady=true + !isPlaying 区分"pauseAtEnd 播完暂停"
                    // 与"用户手动暂停"（手动暂停时 playWhenReady=false），避免误切歌。
                    if (!player.isPlaying && player.playWhenReady &&
                        player.playbackState == Player.STATE_READY &&
                        player.duration > 0 && player.currentPosition >= player.duration - 200L
                    ) {
                        Timber.tag("TransitionDebug").w(
                            "Player paused at track end (pauseAtEnd) before transition fired — " +
                                "simulating natural track end (repeatMode=${player.repeatMode})."
                        )
                        engine.setPauseAtEndOfMediaItems(false)
                        engine.simulateNaturalTrackEnd()
                        return@collectLatest
                    }
                    val remaining = transitionPoint - player.currentPosition
                    val sleep = when {
                        // 用户暂停在曲尾时不该 50ms 空转到天荒地老
                        !player.isPlaying -> 500L
                        remaining > 5000 -> 1000L
                        remaining > 1000 -> 250L
                        else -> 50L
                    }.coerceAtMost(remaining).coerceAtLeast(1L)
                    if (remaining < 2000 && remaining % 500 < 50) {
                        Timber.tag("TransitionDebug").v("Countdown: %d ms to transition", remaining)
                    }
                    delay(sleep)
                }

                // Final check to ensure the job wasn't cancelled while waiting.
                if (isActive) {
                    val remaining = (duration - player.currentPosition).coerceAtLeast(0L)
                    if (remaining > 0L) {
                        val adjustedDuration = remaining.coerceAtMost(effectiveDuration)
                        Timber.tag("TransitionDebug").d("FIRING TRANSITION NOW!")
                        engine.performTransition(settings.copy(durationMs = adjustedDuration.toInt()))
                    } else {
                        // 🔍 兜底：已播完暂停（pauseAtEnd），剩余 0 → 直接模拟自然播完切歌，
                        // 不再依赖原生 EOS（可能不达），杜绝"播完暂停不切歌"。
                        Timber.tag("TransitionDebug").w("Already at track end (%d ms left) — simulating natural track end.", remaining)
                        engine.setPauseAtEndOfMediaItems(shouldPause = false)
                        engine.simulateNaturalTrackEnd()
                    }
                } else {
                    Timber.tag("TransitionDebug").d("Job cancelled before firing.")
                    engine.setPauseAtEndOfMediaItems(shouldPause = false)
                }
            }
        }
    }

    /**
     * Cleans up resources and listeners.
     */
    fun release() {
        Timber.tag("TransitionDebug").d("Releasing controller.")
        mixEngine.stop()
        transitionSchedulerJob?.cancel()
        engine.removePlayerSwapListener(swapListener)
        transitionListener?.let { currentObservedPlayer?.removeListener(it) }
        transitionListener = null
        currentObservedPlayer = null
        scope.cancel()
    }
}
