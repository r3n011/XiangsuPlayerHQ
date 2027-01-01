package com.theveloper.pixelplay.data.service.transition

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.Vibrator
import android.os.VibrationEffect
import android.provider.Settings
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/** 过渡丝带 / 状态条直接观察的状态（只反映真实混音，不做预测）。 */
data class TransitionMixState(
    val mixing: Boolean = false,
    val fromTitle: String = "",
    val toTitle: String = "",
    val progress: Float = 0f,
    val style: TransitionStyle? = null,
    val preloadedReady: Boolean = false,
    val preloadedTitle: String? = null,
    val smart: Boolean = true,
)

/** 过渡曲线 / 增益的纯函数部分，便于 JVM 单测。 */
object TransitionMixMath {
    /** 两路增益之和的近似上限：-1 dBFS。 */
    const val LIMIT_SUM = 0.891f

    /** 判定「向后 seek」的容差：位置回退超过该值即视为用户 seek。 */
    const val SEEK_BACK_TOLERANCE_MS = 1_500L

    /** 判定「向前跳变」的容差：300ms 采样一次，2× 倍速下正常推进也仅 ~600ms。 */
    const val SEEK_FORWARD_TOLERANCE_MS = 3_000L

    /** 混音墙钟时长的下限：极短过渡也至少给足一帧以上的斜坡。 */
    const val MIN_MIX_WALL_MS = 300L

    /** 混音墙钟时长的上限：防御异常计划值把一次交叉拖到几十秒。 */
    const val MAX_MIX_WALL_MS = 60_000L

    fun smoothstep(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 等功率出场增益。 */
    fun equalPowerOut(progress: Float): Float = cos(smoothstep(progress) * (PI / 2.0)).toFloat()

    /** 等功率入场增益。 */
    fun equalPowerIn(progress: Float): Float = sin(smoothstep(progress) * (PI / 2.0)).toFloat()

    /** 软限幅近似：两路增益之和压到 [LIMIT_SUM] 以内。 */
    fun limitPair(outGain: Float, inGain: Float, cap: Float = LIMIT_SUM): Pair<Float, Float> {
        val sum = outGain + inGain
        if (sum <= cap || sum <= 0f) return outGain to inGain
        val scale = cap / sum
        return outGain * scale to inGain * scale
    }

    fun dBToGain(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

    /** 响度匹配增益（B 相对 A），限制在 ±3 dB。 */
    fun loudnessGain(fromEnergy: Double, toEnergy: Double): Float {
        if (fromEnergy <= 0.001 || toEnergy <= 0.001) return 1f
        val db = 20.0 * log10(fromEnergy / toEnergy)
        return dBToGain(db.coerceIn(-3.0, 3.0).toFloat())
    }

    /** 分层交接进度：在 [start]..[end] 之间用 smoothstep 过渡。 */
    fun bandProgress(progress: Float, start: Float, end: Float): Float {
        if (end <= start) return if (progress >= end) 1f else 0f
        return smoothstep((progress - start) / (end - start))
    }

    /**
     * 混音墙钟时长：按播放速度把「音频时长」折算成真实时间。
     *
     * 倍速播放时 8s 的过渡只占用 8/speed 秒墙钟，否则进度曲线会比音频慢/快，
     * 导致出场轨已经播完而增益还没走完。
     */
    fun mixWallDurationMs(fadeDurationMs: Long, speed: Float): Long {
        val safeSpeed = if (speed.isFinite()) speed.coerceIn(0.5f, 2f) else 1f
        return (fadeDurationMs / safeSpeed).toLong().coerceIn(MIN_MIX_WALL_MS, MAX_MIX_WALL_MS)
    }

    /** 帧进度：按墙钟推进并夹到 [0,1]；时长非法（0 / 负数）时直接视为完成。 */
    fun mixProgress(elapsedMs: Long, wallDurationMs: Long): Float {
        if (wallDurationMs <= 0L) return 1f
        if (elapsedMs <= 0L) return 0f
        return (elapsedMs.toFloat() / wallDurationMs).coerceIn(0f, 1f)
    }

    /** 进度只允许单调前进：状态条不能因为采样抖动回跳。 */
    fun monotonicProgress(previous: Float, next: Float): Float =
        next.coerceAtLeast(previous.coerceIn(0f, 1f)).coerceIn(0f, 1f)

    /** 相对上一次采样是否向后 seek。 */
    fun isBackwardSeek(
        positionMs: Long,
        lastPositionMs: Long,
        toleranceMs: Long = SEEK_BACK_TOLERANCE_MS,
    ): Boolean = positionMs + toleranceMs < lastPositionMs

    /** 相对上一次采样是否向前跳变（seek 到后面 / 定位进过渡区间）。 */
    fun isForwardJump(
        positionMs: Long,
        lastPositionMs: Long,
        toleranceMs: Long = SEEK_FORWARD_TOLERANCE_MS,
    ): Boolean = positionMs - lastPositionMs > toleranceMs
}

/**
 * 智能过渡混音引擎：订阅播放进度，预载下一首，按 [TransitionPlan] 执行 60Hz 双轨混音，
 * 完成后由 [DualPlayerEngine] 的接管接口完成主/备对调。
 *
 * 旧版「按时长且无分析数据」的简单交叉淡入仍由 TransitionController 负责；
 * 本引擎只在 [shouldHandleTrack] 为 true 的曲目上接管。
 */
@Singleton
class TransitionMixEngine @Inject constructor(
    private val engine: DualPlayerEngine,
    private val preferencesRepository: TransitionPreferencesRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val analyzer: TransitionAnalyzer,
    private val musicRepository: MusicRepository,
    @param:ApplicationContext private val context: Context,
) : TransitionConnector {
    /** 跟随设置里的「触感反馈」开关；关闭后连两首歌之间的过渡节拍振动一起静音。 */
    @Volatile
    private var appHapticsEnabled: Boolean = true

    private companion object {
        private const val TICK_MS = 300L
        // ⚡ 30Hz 而非 60Hz：混音每帧要做最多两次 dispatcher 切换 + 3 次 DSP 写 + 状态发布，
        //    60Hz 在真机上表现为「过渡时一卡一卡」。30Hz 音量斜坡依然平滑，主线程压力减半。
        private const val FRAME_INTERVAL_MS = 33L
        /** 目标点前 0.45s 启动副播放器，用于解码器 preroll。 */
        private const val START_PREROLL_MS = 450L
        /** 混音期间 UI 状态发布间隔（~10Hz 节流）。 */
        private const val UI_PUBLISH_INTERVAL_MS = 100L
        private const val PRELOAD_LEAD_EXTRA_MS = 14_000L
        private const val MIN_PRELOAD_LEAD_MS = 30_000L
        private const val MAX_PRELOAD_LEAD_MS = 40_000L
        private const val NO_PRELOAD_BEFORE_END_MS = 3_000L
        private const val PRELOAD_TIMEOUT_MS = 12_000L
        private const val AUX_BUFFER_FREEZE_MS = 2_500L
        private const val MAX_MIX_OVERRUN_MS = 2_000L
        private const val VOCAL_DUCK_GAIN = 0.355f
        /** 接管后 watchdog 时间点（累计 ms）。 */
        private val TAKEOVER_WATCHDOG_MS = longArrayOf(600L, 1_200L, 2_000L, 3_000L)
        /** Loop Roll 的重复长度取 1/8 拍。 */
        private const val ROLL_BEAT_FRACTION = 0.125
    }

    private var scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val _state = MutableStateFlow(TransitionMixState())
    val state: StateFlow<TransitionMixState> = _state.asStateFlow()

    private val analyses = ConcurrentHashMap<String, TrackAnalysis>()
    private val analysisInFlight: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    /** 已尝试过的曲目：避免在线曲 / 查不到的曲目被 300ms 轮询反复重试。 */
    private val analysisAttempted: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /**
     * 混音降级回调：副播放器预载失败 / 超时导致本曲无法混音时触发一次，
     * 由 TransitionController 接管并回落到旧交叉淡入 —— 否则在线流/云歌曲
     * 会「既没有混音、也没有交叉淡化」，表现为直接硬切歌。
     */
    @Volatile
    var onLegacyFallbackNeeded: ((String) -> Unit)? = null

    /** 本曲已通知过降级，避免每 300ms 重复触发。 */
    private val legacyFallbackNotified: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    private var tickJob: Job? = null
    private var mixJob: Job? = null
    private var watchdogJob: Job? = null

    /** 混音循环里 UI 状态发布的节流时间戳（~10Hz），音频 ramp 仍按帧推进。 */
    private var lastUiPublishMs = 0L

    /**
     * 混音世代号：每次 startMix / reset 自增。
     *
     * 协程取消只是打标记，旧的混音协程可能还会跑到下一个挂起点。所有对播放器音量、
     * DSP 与 [state] 的写入都必须校验世代号，否则「stop / abort 之后旧任务仍写状态」，
     * 表现为复位完成后又被拉回 mixing，或主路音量被旧帧写成 0。
     */
    private var mixGeneration = 0

    /** startMix 挂起窗口内的互斥标记：避免 tick 与外部调用重复启动同一次混音。 */
    private var mixStarting = false

    private var prefs = TransitionPreferences()
    private var preparedTargetId: String? = null
    private var preparedAtMs = 0L
    /** 本曲已经确认预载失败（超时 / 失败），不再重复尝试。 */
    private var preloadTimedOutFor: String? = null
    private var lastMasterId: String? = null
    private var lastMasterPositionMs = 0L
    private var mixFromId: String? = null
    private var auxBufferingSinceMs = 0L
    private var midFreezeProgress: Float? = null
    private var lastBeatIndex = -1
    private val vibrator: Vibrator? =
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    /** 启动 300ms 进度订阅（由 TransitionController 在服务启动时调用）。 */
    fun start() {
        if (tickJob?.isActive == true) return
        if (scope.coroutineContext[Job]?.isActive != true) {
            scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        }
        scope.launch {
            runCatching {
                userPreferencesRepository.hapticsEnabledFlow.collect { enabled ->
                    appHapticsEnabled = enabled
                }
            }
        }
        tickJob = scope.launch {
            while (isActive) {
                try {
                    tick()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Timber.tag("TransitionMix").w(error, "tick failed")
                }
                delay(TICK_MS)
            }
        }
    }

    /** 服务销毁时释放（复位任何进行中的交叉，避免残留双声）。 */
    fun stop() {
        reset("service stopped")
        tickJob?.cancel()
        tickJob = null
        scope.cancel()
    }

    /**
     * 本曲是否由混音引擎接管。
     *
     * - 智能模式：总是接管（无分析时规划器会给出「无分析」短交叉）；
     * - 按时长模式：不接管，交给旧交叉淡入（用户熟悉且稳定的路径）。
     *
     * 说明：Android 端目前没有 SyncAudio 同步播放通路（全工程无 SyncAudio 实现），
     * 因此「同步播放强制硬切」分支无落点；若后续接入同步播放，应在这里返回 false，
     * 由 SyncAudio 自己按硬切处理，避免主机只广播主轨时远端听不到 B。
     */
    /** 本曲混音不可用时通知一次控制器（回落旧交叉淡入）。 */
    private fun notifyLegacyFallback(mediaId: String) {
        if (!legacyFallbackNotified.add(mediaId)) return
        runCatching { onLegacyFallbackNeeded?.invoke(mediaId) }
    }

    fun shouldHandleTrack(mediaId: String): Boolean {
        val current = preferencesRepository.preferences.value
        if (!current.enabled) return false
        // ⚡ 只有「智能」模式才接管。旧「按时长」模式一律走原交叉淡入路径：
        //    混音引擎在真机上仍不稳定，不能再把它插在用户设置的普通渐入渐出前面。
        return current.mode == TransitionPreferences.MODE_SMART
    }

    // ─── TransitionConnector ────────────────────────────────────────────────

    override suspend fun prepareNextTrack(mediaId: String, startOffsetMs: Long): Boolean {
        val target = engine.getPendingTransitionTarget() ?: return false
        if (target.mediaItem.mediaId != mediaId) return false
        return withContext(Dispatchers.Main) {
            runCatching { engine.prepareNext(target, startOffsetMs) }.isSuccess
        }
    }

    override fun isNextTrackReady(): Boolean = engine.isAuxiliaryPrepared()

    override suspend fun startTransition(plan: TransitionPlan, currentPositionMs: Long): Boolean {
        val fromItem = engine.masterPlayer.currentMediaItem ?: return false
        val toItem = engine.getPendingTransitionTarget()?.mediaItem ?: return false
        return startMix(plan, fromItem, toItem)
    }

    override fun abortTransition(reason: String) {
        reset(reason)
    }

    // ─── 300ms 调度 ─────────────────────────────────────────────────────────

    private suspend fun tick() {
        prefs = preferencesRepository.preferences.value
        if (!prefs.enabled) {
            reset("disabled")
            return
        }

        val player = engine.masterPlayer
        val item = player.currentMediaItem
        if (item == null) {
            if (_state.value.mixing) reset("no media item")
            return
        }
        val mediaId = item.mediaId

        if (mediaId != lastMasterId) {
            if (_state.value.mixing) reset("track changed")
            else if (preparedTargetId != null) clearPreload("track changed")
            lastMasterId = mediaId
            lastMasterPositionMs = 0L
            preloadTimedOutFor = null
            midFreezeProgress = null
            // 只保留当前曲的降级通知记录，避免集合无限增长
            legacyFallbackNotified.clear()
        }

        ensureAnalysis(mediaId)

        if (_state.value.mixing) {
            // 兜底：混音协程已经不在跑但状态仍是 mixing（协程异常 / 被外部取消），
            // 必须立刻复位，否则丝带永远停在混音中、之后再也不会触发下一次过渡。
            val loopAlive = mixJob?.isActive == true
            if (loopAlive && engine.isManagedOverlapRunning()) {
                monitorMix(player)
            } else {
                reset("mix state lost")
            }
            return
        }
        // 旧简单交叉淡入正在跑：让给它，避免双套混音同时改音量。
        if (engine.isTransitionRunning()) return
        // 按时长模式但当前曲没有本地分析：保留旧交叉淡入作为降级路径。
        // 注意不要调用 clearPreload()：旧路径已经准备好副播放器，混音引擎的 tick 把副播放器清掉
        // 会让旧交叉淡入在 FIXED 模式下永远无法起播（单曲循环/普通切歌都受影响）。
        if (!shouldHandleTrack(mediaId)) {
            if (_state.value.mixing) reset("legacy mode")
            publishIdleState()
            return
        }
        // pauseAtEndOfMediaItems = true 说明旧调度器已接管本曲的收尾。
        if (engine.isPauseAtEndOfMediaItems()) {
            publishIdleState()
            return
        }

        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return
        val position = player.currentPosition

        val jumpedBack = TransitionMixMath.isBackwardSeek(position, lastMasterPositionMs)
        val jumpedForward = !jumpedBack &&
            TransitionMixMath.isForwardJump(position, lastMasterPositionMs)
        // ⚡ 位置跳变后必须先更新采样基准再决定是否清预载：旧实现只清预载不更新
        //    lastMasterPositionMs，导致一次 seek 之后每个 tick 都判定为「向后 seek」，
        //    预载被反复清掉又重建（副播放器反复 stop/prepare）。
        lastMasterPositionMs = position
        if (jumpedBack || jumpedForward) {
            clearPreload("seek")
            if (jumpedBack) {
                publishIdleState()
                return
            }
        }

        // 单曲循环也允许过渡：副播放器预载的是同一首歌（从 0 开始），在曲尾与曲首之间做交叉淡入。
        // 原实现直接跳过 repeat-one，导致单曲循环时根本没有淡入淡出。

        if (!player.playWhenReady || player.playbackState != Player.STATE_READY) {
            publishIdleState()
            return
        }

        val target = engine.getPendingTransitionTarget()
        if (target == null) {
            clearPreload("no next")
            publishIdleState()
            return
        }
        val nextId = target.mediaItem.mediaId
        ensureAnalysis(nextId)

        val plan = TransitionSeamPlanner.plan(
            current = analyses[mediaId],
            next = analyses[nextId],
            currentPositionMs = position,
            durationMs = duration,
            preferences = prefs,
        )
        if (plan == null) {
            clearPreload("no plan")
            publishIdleState()
            return
        }

        val remaining = duration - position
        val lead = (plan.fadeDurationMs + PRELOAD_LEAD_EXTRA_MS)
            .coerceIn(MIN_PRELOAD_LEAD_MS, MAX_PRELOAD_LEAD_MS)

        // 曲末 3s 内不再预载：来不及准备，交还 ExoPlayer 原生 EOS 切歌。
        if (remaining <= NO_PRELOAD_BEFORE_END_MS) {
            clearPreload("near end")
            publishState(plan, null)
            return
        }

        if (remaining <= lead) {
            if (preparedTargetId != nextId && preloadTimedOutFor != mediaId) {
                val speed = engine.desiredPlaybackSpeed.coerceIn(0.5f, 2f)
                val startOffset = (plan.nextStartOffsetMs - (START_PREROLL_MS * speed).toLong())
                    .coerceAtLeast(0L)
                val started = prepareNextTrack(nextId, startOffset)
                preparedTargetId = if (started) nextId else null
                preparedAtMs = SystemClock.elapsedRealtime()
                if (!started) {
                    preloadTimedOutFor = mediaId
                    notifyLegacyFallback(mediaId)
                }
            }
        } else if (preparedTargetId != null && preparedTargetId != nextId) {
            clearPreload("target changed")
        }

        // 外部（队列变更 / 旧调度器）清掉了副播放器：允许重新预载。
        if (preparedTargetId != null && !engine.auxiliaryHasItems()) {
            preparedTargetId = null
        }

        if (preparedTargetId != null && !engine.isAuxiliaryPrepared() &&
            SystemClock.elapsedRealtime() - preparedAtMs > PRELOAD_TIMEOUT_MS
        ) {
            // 预载失败 / 12s 超时：本曲无法混音 → 通知控制器回落旧交叉淡入，
            // 而不是让两套调度都沉默（旧实现在这里直接硬切）。
            clearPreload("preload timeout")
            preloadTimedOutFor = mediaId
            notifyLegacyFallback(mediaId)
        }

        publishState(plan, target)

        val startPoint = plan.fadeStartMs - START_PREROLL_MS
        if (position >= startPoint &&
            preparedTargetId == nextId &&
            engine.isAuxiliaryPrepared() &&
            player.playWhenReady
        ) {
            startMix(plan, item, target.mediaItem)
        }
    }

    /** 混音期间的中断监控：手动暂停 / 切歌 / seek 跳变 / B 缓冲冻结。 */
    private fun monitorMix(player: Player) {
        val now = SystemClock.elapsedRealtime()
        if (!player.playWhenReady || player.playbackState == Player.STATE_IDLE) {
            reset("playback stopped")
            return
        }
        if (player.currentMediaItem?.mediaId != mixFromId) {
            reset("manual skip")
            return
        }
        val position = player.currentPosition
        if (TransitionMixMath.isBackwardSeek(position, lastMasterPositionMs) ||
            TransitionMixMath.isForwardJump(position, lastMasterPositionMs)
        ) {
            // 混音进度按墙钟推进，位置跳变后曲线与音频已错位，直接复位由下一次 tick 重新规划。
            lastMasterPositionMs = position
            reset("seek")
            return
        }
        lastMasterPositionMs = position

        if (engine.auxiliaryPlaybackState() == Player.STATE_BUFFERING) {
            if (auxBufferingSinceMs == 0L) {
                auxBufferingSinceMs = now
            } else if (now - auxBufferingSinceMs > AUX_BUFFER_FREEZE_MS) {
                reset("aux buffering frozen")
            }
        } else {
            auxBufferingSinceMs = 0L
        }
    }

    // ─── 混音主循环 ─────────────────────────────────────────────────────────

    private suspend fun startMix(
        plan: TransitionPlan,
        fromItem: MediaItem,
        toItem: MediaItem,
    ): Boolean {
        // mixStarting 覆盖 startManagedOverlap 的挂起窗口：tick 与外部 startTransition
        // 若在同一窗口内各调一次，第二次会拿到 startManagedOverlap=false，
        // 旧实现随即 clearPreload() —— 把第一次刚起好的混音副播放器清掉。
        if (_state.value.mixing || mixStarting) return false
        if (engine.isManagedOverlapRunning()) return false
        mixStarting = true
        val generation = ++mixGeneration
        try {
            val started = withContext(Dispatchers.Main.immediate) { engine.startManagedOverlap() }
            if (!started) {
                Timber.tag("TransitionMix").w("startManagedOverlap rejected; falling back to native switch")
                if (generation == mixGeneration) clearPreload("start rejected")
                return false
            }
            if (generation != mixGeneration) {
                // 挂起期间被 reset / 服务销毁：本次混音作废，否则会留下「副播放器已起播
                // 但没有任何循环驱动」的僵尸接管（mixing 永远 true、双路抢音频）。
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    runCatching { engine.abortManagedOverlap("start superseded") }
                }
                return false
            }

            val fromId = fromItem.mediaId
            val toId = toItem.mediaId
            val speed = engine.desiredPlaybackSpeed.coerceIn(0.5f, 2f)
            val wallDurationMs = TransitionMixMath.mixWallDurationMs(plan.fadeDurationMs, speed)
            mixFromId = fromId
            auxBufferingSinceMs = 0L
            midFreezeProgress = null
            lastBeatIndex = -1

            val fromTitle = titleOf(fromItem)
            val toTitle = titleOf(toItem)
            _state.value = TransitionMixState(
                mixing = true,
                fromTitle = fromTitle,
                toTitle = toTitle,
                progress = 0f,
                style = plan.style,
                preloadedReady = true,
                preloadedTitle = toTitle,
                smart = prefs.mode == TransitionPreferences.MODE_SMART,
            )

            // CUT 是重拍交接；其它风格在 slam 中段触发（见循环内）。
            if (plan.style == TransitionStyle.CUT) vibrateBeat(28)

            mixJob?.cancel()
            val job = scope.launch {
                try {
                    runMixLoop(plan, generation, fromId, toId, wallDurationMs)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Timber.tag("TransitionMix").e(error, "mix loop failed")
                    if (generation == mixGeneration) reset("mix error")
                }
            }
            mixJob = job
            return true
        } finally {
            mixStarting = false
        }
    }

    /** 当前世代号仍是本次混音、且状态未被复位。 */
    private fun isCurrentMix(generation: Int): Boolean =
        generation == mixGeneration && _state.value.mixing

    private suspend fun runMixLoop(
        plan: TransitionPlan,
        generation: Int,
        fromId: String,
        toId: String,
        duration: Long,
    ) {
        val fromAnalysis = analyses[fromId]
        val toAnalysis = analyses[toId]
        var finished = false

        try {
            // 精确起播：副播放器已在目标点前 0.45s 启动并静音预热，
            // 这里等主播放器真正到达规划起点（fadeStartMs）再开始增益斜坡。
            val preRollStart = SystemClock.elapsedRealtime()
            while (engine.masterPlayer.currentPosition < plan.fadeStartMs &&
                SystemClock.elapsedRealtime() - preRollStart < START_PREROLL_MS + 1_500L
            ) {
                if (!isCurrentMix(generation)) return
                if (!engine.isManagedOverlapRunning()) {
                    // 副播放器/接管已被外部结束：必须复位，不能裸 return 留下 mixing=true。
                    reset("overlap lost during preroll")
                    return
                }
                if (!engine.masterPlayer.playWhenReady) {
                    reset("paused during preroll")
                    return
                }
                withContext(Dispatchers.Main.immediate) { engine.applyManagedMixVolumes(1f, 0f) }
                delay(FRAME_INTERVAL_MS)
            }

            val startedAt = SystemClock.elapsedRealtime()

            while (true) {
                if (!isCurrentMix(generation)) return
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                val progress = TransitionMixMath.mixProgress(elapsed, duration)

                if (!engine.isManagedOverlapRunning()) {
                    reset("overlap lost during mix")
                    return
                }
                if (!engine.auxiliaryHasItems()) {
                    // 副播放器被外部清空（队列变更 / cancelNext）：没有 B 可混，直接复位。
                    reset("aux cleared during mix")
                    return
                }
                val master = engine.masterPlayer
                if (master.currentMediaItem?.mediaId != fromId) {
                    reset("manual skip")
                    return
                }
                // ⚡ 出场轨在过渡中提前播完（用户 seek 到末尾 / 曲长不足 / pauseAtEnd 生效）：
                //    此时不能 abort —— abort 会清掉副播放器，播放停在曲尾不再前进。
                //    直接把已经就绪的 B 接管过来，等同于「快速完成」这次交叉。
                if (master.playbackState == Player.STATE_ENDED) {
                    Timber.tag("TransitionMix").w("master ended during mix; taking over")
                    finished = true
                    break
                }
                if (!master.playWhenReady) {
                    reset("paused during mix")
                    return
                }
                if (elapsed > duration + MAX_MIX_OVERRUN_MS) {
                    // 主线程卡顿导致进度越过终点：斜坡已经走完，完成接管而不是中止。
                    finished = true
                    break
                }

                val positionMs = master.currentPosition
                val inVocal = plan.useVocalDuck &&
                    isVocalActive(fromAnalysis, positionMs) &&
                    prefs.vocalDuck
                // 人声保持：句子进行中冻结中频交接进度。
                if (plan.useVocalDuck && prefs.voiceHold && isVocalActive(fromAnalysis, positionMs)) {
                    if (midFreezeProgress == null) midFreezeProgress = TransitionMixMath.smoothstep(progress)
                } else {
                    midFreezeProgress = null
                }

                val beatMs = fromAnalysis?.beatIntervalMs?.takeIf { it > 1.0 } ?: 0.0
                val frame = withContext(Dispatchers.Default) {
                    computeFrame(
                        plan = plan,
                        progress = progress,
                        fromAnalysis = fromAnalysis,
                        toAnalysis = toAnalysis,
                        positionMs = positionMs,
                        midFreeze = midFreezeProgress,
                        inVocal = inVocal,
                        beatMs = beatMs,
                    )
                }
                // 计算期间可能已被 reset / 新混音取代：过期帧不允许再写播放器与状态。
                if (!isCurrentMix(generation)) return

                withContext(Dispatchers.Main.immediate) {
                    engine.applyManagedMixVolumes(frame.masterGain, frame.auxGain)
                    engine.setManagedTransitionDspFrom(frame.fromDsp)
                    engine.setManagedTransitionDspTo(frame.toDsp)
                }
                // ⚡ UI 状态节流到 ~10Hz：进度条/丝带只需要视觉平滑，30Hz 的 Compose 状态
                //    发布会让全屏播放器/迷你条持续重组，叠加音频 ramp 就是「一卡一卡」的来源。
                val nowMs = SystemClock.elapsedRealtime()
                if (nowMs - lastUiPublishMs >= UI_PUBLISH_INTERVAL_MS) {
                    lastUiPublishMs = nowMs
                    _state.update { current ->
                        if (!current.mixing) {
                            current
                        } else {
                            current.copy(
                                progress = TransitionMixMath.monotonicProgress(current.progress, progress),
                            )
                        }
                    }
                }

                // 拍点触感：CUT 在起播/接管各一次；SLAM 窗口按拍点触发。
                if (beatMs > 0.0 || plan.style == TransitionStyle.CUT) {
                    val beatIndex = if (beatMs > 0.0) (positionMs / beatMs).toInt() else -1
                    if (beatIndex != lastBeatIndex && beatIndex >= 0) {
                        lastBeatIndex = beatIndex
                        if (plan.style == TransitionStyle.CUT || (prefs.djFx && prefs.dspEnabled)) {
                            vibrateBeat(18)
                        }
                    }
                }

                if (progress >= 1f) {
                    finished = true
                    break
                }
                delay(FRAME_INTERVAL_MS)
            }
        } finally {
            // NonCancellable：被 reset / 服务销毁取消时也要把播放器从「半混音」里拖回来，
            // 但只在世代号仍新鲜时写 —— 过期协程绝不能覆盖新一轮过渡的状态与音量。
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                if (isCurrentMix(generation)) completeMix(finished)
            }
        }

        // 注意：watchdog 比对的是曲目 id，之前误传了标题，导致它从未真正生效。
        if (finished) scheduleTakeoverWatchdog(toId)
    }

    /** 混音收尾：完成接管或回滚，并复位所有混音期状态（只允许当前世代调用）。 */
    private fun completeMix(finished: Boolean) {
        val completed = finished &&
            runCatching { engine.completeManagedOverlap() }.isSuccess &&
            !engine.isManagedOverlapRunning()
        if (!completed) {
            runCatching { engine.abortManagedOverlap("mix aborted") }
        }
        runCatching { engine.clearManagedTransitionDsp() }
        preparedTargetId = null
        auxBufferingSinceMs = 0L
        midFreezeProgress = null
        mixFromId = null
        lastBeatIndex = -1
        _state.value = TransitionMixState()
    }

    private data class MixFrame(
        val masterGain: Float,
        val auxGain: Float,
        val fromDsp: TransitionDspSnapshot,
        val toDsp: TransitionDspSnapshot,
    )

    private fun computeFrame(
        plan: TransitionPlan,
        progress: Float,
        fromAnalysis: TrackAnalysis?,
        toAnalysis: TrackAnalysis?,
        positionMs: Long,
        midFreeze: Float?,
        inVocal: Boolean,
        beatMs: Double,
    ): MixFrame {
        val equalPowerOut = TransitionMixMath.equalPowerOut(progress)
        val equalPowerIn = TransitionMixMath.equalPowerIn(progress)

        // 响度匹配：按分析能量差给出 ±3dB（无数据时 0dB）。
        val loudness = if (plan.useLoudnessMatch && fromAnalysis != null && toAnalysis != null) {
            TransitionMixMath.loudnessGain(fromAnalysis.averageEnergy, toAnalysis.averageEnergy)
        } else {
            1f
        }
        var masterGain = equalPowerOut
        var auxGain = (equalPowerIn * loudness).coerceIn(0f, 1f)

        // Slam：入场轨瞬时重击（+2dB），随后由限幅压回。
        if (prefs.dspEnabled && prefs.djFx && progress in 0.48f..0.56f) {
            auxGain = (auxGain * 1.26f).coerceIn(0f, 1f)
        }

        // 软限幅：两路合成的近似上限 -1dBFS（DSP 内还有 tanh 软膝）。
        if (plan.useLimiter) {
            val (limitedOut, limitedIn) = TransitionMixMath.limitPair(masterGain, auxGain)
            masterGain = limitedOut
            auxGain = limitedIn
        }

        // 三层分频：高频 →62%、中频 10–85%、低频 28–100%（低频可提前让位给 kick）。
        var fromHigh: Float
        var toHigh: Float
        var fromMid: Float
        var toMid: Float
        var fromLow: Float
        var toLow: Float
        if (prefs.spectralBlend) {
            val highT = TransitionMixMath.bandProgress(progress, 0f, 0.62f)
            var midT = TransitionMixMath.bandProgress(progress, 0.10f, 0.85f)
            val lowStart = if (plan.useBassSwap) 0.20f else 0.28f
            val lowEnd = if (plan.useBassSwap) 0.95f else 1f
            val lowT = TransitionMixMath.bandProgress(progress, lowStart, lowEnd)
            // 人声保持：中频进度冻结在句子开始的进度。
            if (midFreeze != null) midT = midFreeze.coerceIn(0f, 1f)
            fromHigh = 1f - highT
            toHigh = highT
            fromMid = 1f - midT
            toMid = midT
            fromLow = 1f - lowT
            toLow = lowT
        } else {
            fromHigh = equalPowerOut
            toHigh = equalPowerIn
            fromMid = equalPowerOut
            toMid = equalPowerIn
            fromLow = equalPowerOut
            toLow = equalPowerIn
        }
        // 人声回避：A 还在唱时 B 的中频再压 -9dB。
        if (inVocal) toMid *= VOCAL_DUCK_GAIN

        // 侧链：B 起拍时压低 A 的低频（按 B 的拍相位做快速衰减包络）。
        val sidechain = if (plan.useBassSwap && prefs.dspEnabled) {
            val phase = if (beatMs > 1.0) (positionMs % beatMs.toLong()).toDouble() / beatMs else 0.0
            (1.0 - 0.45 * exp(-phase * 6.0)).toFloat().coerceIn(0.55f, 1f)
        } else {
            1f
        }

        val dspEnabled = prefs.dspEnabled
        val fromDsp = TransitionDspSnapshot(
            active = dspEnabled,
            role = TransitionDspRole.FROM,
            progress = progress,
            lowGain = fromLow,
            midGain = fromMid,
            highGain = fromHigh,
            filterSweep = plan.useFilterSweep && prefs.filterSweep && dspEnabled,
            echo = plan.useEcho && prefs.echoOut && progress >= 0.55f && dspEnabled,
            echoDelayMs = (beatMs * 0.25).toFloat().coerceIn(60f, 1000f),
            echoFeedback = 0.32f,
            loopRoll = plan.useBeatRepeat && prefs.beatRepeat && progress >= 0.86f && prefs.djFx && dspEnabled,
            rollLengthSamples = rollLengthSamples(beatMs),
            slam = false,
            limiter = plan.useLimiter && prefs.limiter,
            sidechainDuck = sidechain,
        )
        val toDsp = TransitionDspSnapshot(
            active = dspEnabled,
            role = TransitionDspRole.TO,
            progress = progress,
            lowGain = toLow,
            midGain = toMid,
            highGain = toHigh,
            filterSweep = plan.useFilterSweep && prefs.filterSweep && dspEnabled,
            echo = false,
            loopRoll = false,
            slam = false,
            limiter = plan.useLimiter && prefs.limiter,
            sidechainDuck = 1f,
        )
        return MixFrame(masterGain, auxGain, fromDsp, toDsp)
    }

    private fun rollLengthSamples(beatMs: Double): Int {
        if (beatMs <= 1.0) return 0
        // 以 44.1kHz 估算长度；处理器按自身采样率直接使用（误差 < 10%，听感无影响）。
        return (beatMs * ROLL_BEAT_FRACTION * 44.1).toInt().coerceIn(64, 8_192)
    }

    /**
     * 接管后的音量看护：0.6 / 1.2 / 2.0 / 3.0s 各校正一次。
     *
     * 不能 join：watchdog 原本挂在上一个混音协程里，导致该协程额外存活 3s，
     * reset / 新混音都要先取消它，取消窗口里旧协程仍可能写状态。现在只登记 Job。
     */
    private fun scheduleTakeoverWatchdog(expectedMediaId: String) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            var previous = 0L
            for (mark in TAKEOVER_WATCHDOG_MS) {
                delay(mark - previous)
                previous = mark
                val player = runCatching { engine.masterPlayer }.getOrNull() ?: return@launch
                if (player.currentMediaItem?.mediaId != expectedMediaId) return@launch
                // 下一轮混音已经接管音量：watchdog 再写就会把交叉曲线拉回满音量。
                if (_state.value.mixing || engine.isManagedOverlapRunning()) return@launch
                runCatching { engine.normalizeVolumesAfterManagedTakeover() }
            }
        }
    }

    // ─── 复位 / 预载清理 ────────────────────────────────────────────────────

    private fun reset(reason: String) {
        // 先作废世代号：任何在飞的混音协程此后都不允许再写音量 / 状态。
        mixGeneration++
        mixStarting = false
        if (_state.value.mixing) Timber.tag("TransitionMix").w("reset: %s", reason)
        mixJob?.cancel()
        mixJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        val wasMixing = runCatching { engine.isManagedOverlapRunning() }.getOrDefault(false)
        if (wasMixing) {
            runCatching { engine.abortManagedOverlap(reason) }
        } else if (preparedTargetId != null || runCatching { engine.auxiliaryHasItems() }.getOrDefault(false)) {
            runCatching { engine.cancelNext() }
        }
        runCatching { engine.clearManagedTransitionDsp() }
        preparedTargetId = null
        preloadTimedOutFor = null
        mixFromId = null
        auxBufferingSinceMs = 0L
        midFreezeProgress = null
        lastBeatIndex = -1
        _state.value = TransitionMixState()
    }

    private fun clearPreload(reason: String) {
        if (preparedTargetId == null && !engine.auxiliaryHasItems()) return
        if (_state.value.mixing || engine.isManagedOverlapRunning()) return
        Timber.tag("TransitionMix").d("clear preload: %s", reason)
        preparedTargetId = null
        engine.cancelNext()
        _state.update { it.copy(preloadedReady = false, preloadedTitle = null) }
    }

    // ─── 状态发布 ───────────────────────────────────────────────────────────

    private fun publishIdleState() {
        _state.update { current ->
            if (current.mixing) {
                current
            } else {
                current.copy(
                    preloadedReady = false,
                    preloadedTitle = null,
                    smart = prefs.mode == TransitionPreferences.MODE_SMART,
                )
            }
        }
    }

    private fun publishState(plan: TransitionPlan, target: DualPlayerEngine.TransitionTarget?) {
        val ready = target != null && engine.isAuxiliaryPrepared()
        _state.update { current ->
            if (current.mixing) {
                current
            } else {
                current.copy(
                    preloadedReady = ready,
                    preloadedTitle = if (ready) titleOf(target?.mediaItem) else null,
                    style = plan.style,
                    smart = prefs.mode == TransitionPreferences.MODE_SMART,
                )
            }
        }
    }

    // ─── 分析 ───────────────────────────────────────────────────────────────

    private fun ensureAnalysis(mediaId: String) {
        if (analyses.containsKey(mediaId)) return
        if (!analysisAttempted.add(mediaId)) return
        if (!analysisInFlight.add(mediaId)) return
        scope.launch {
            try {
                val song = runCatching { musicRepository.getSong(mediaId).first() }.getOrNull()
                if (song != null) {
                    analyses[mediaId] = analyzer.analyze(song)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                // 异常允许后续再试；查不到的歌（在线占位 id）不再重试。
                analysisAttempted.remove(mediaId)
                Timber.tag("TransitionMix").w(error, "analysis failed for %s", mediaId)
            } finally {
                analysisInFlight.remove(mediaId)
            }
        }
    }

    private fun isVocalActive(analysis: TrackAnalysis?, positionMs: Long): Boolean {
        val ranges = analysis?.vocalRanges ?: return false
        return ranges.any { positionMs >= it.startMs && positionMs < it.endMs }
    }

    private fun titleOf(item: MediaItem?): String =
        item?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() } ?: ""

    // ─── 节拍触感 ───────────────────────────────────────────────────────────

    private fun vibrateBeat(durationMs: Long) {
        if (!hapticFeedbackEnabled()) return
        val device = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                device.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                device.vibrate(durationMs)
            }
        }
    }

    /** 遵循系统「触感反馈」开关 + 应用内「触感反馈」设置（关闭后过渡振动也一起关闭）。 */
    private fun hapticFeedbackEnabled(): Boolean {
        if (!appHapticsEnabled) return false
        if (!prefs.transitionHaptics) return false
        return runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        }.getOrDefault(true)
    }
}
