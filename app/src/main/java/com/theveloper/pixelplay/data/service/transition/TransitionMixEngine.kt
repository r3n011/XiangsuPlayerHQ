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
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
    private val analyzer: TransitionAnalyzer,
    private val musicRepository: MusicRepository,
    @param:ApplicationContext private val context: Context,
) : TransitionConnector {

    private companion object {
        private const val TICK_MS = 300L
        private const val FRAME_INTERVAL_MS = 16L
        /** 目标点前 0.45s 启动副播放器，用于解码器 preroll。 */
        private const val START_PREROLL_MS = 450L
        private const val PRELOAD_LEAD_EXTRA_MS = 14_000L
        private const val MIN_PRELOAD_LEAD_MS = 30_000L
        private const val MAX_PRELOAD_LEAD_MS = 40_000L
        private const val NO_PRELOAD_BEFORE_END_MS = 3_000L
        private const val PRELOAD_TIMEOUT_MS = 12_000L
        private const val AUX_BUFFER_FREEZE_MS = 2_500L
        private const val SEEK_BACK_TOLERANCE_MS = 1_500L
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

    private var tickJob: Job? = null
    private var mixJob: Job? = null
    private var watchdogJob: Job? = null

    private var prefs = TransitionPreferences()
    private var preparedTargetId: String? = null
    private var preparedAtMs = 0L
    /** 本曲已经确认预载失败（超时 / 失败），不再重复尝试。 */
    private var preloadTimedOutFor: String? = null
    private var lastMasterId: String? = null
    private var lastMasterPositionMs = 0L
    private var mixFromId: String? = null
    private var mixToId: String? = null
    private var mixWallDurationMs = 0L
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
     * - 按时长模式：只有拿到本地分析数据才接管，否则保留旧简单交叉淡入作为降级路径。
     *
     * 说明：Android 端目前没有 SyncAudio 同步播放通路（全工程无 SyncAudio 实现），
     * 因此「同步播放强制硬切」分支无落点；若后续接入同步播放，应在这里返回 false，
     * 由 SyncAudio 自己按硬切处理，避免主机只广播主轨时远端听不到 B。
     */
    fun shouldHandleTrack(mediaId: String): Boolean {
        val current = preferencesRepository.preferences.value
        if (!current.enabled) return false
        if (current.mode == TransitionPreferences.MODE_SMART) return true
        val analysis = analyses[mediaId] ?: return false
        return analysis.isLocal && (analysis.bpm != null || analysis.energyCurve.isNotEmpty())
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
        }

        ensureAnalysis(mediaId)

        if (_state.value.mixing) {
            monitorMix(player)
            return
        }
        // 旧简单交叉淡入正在跑：让给它，避免双套混音同时改音量。
        if (engine.isTransitionRunning()) return
        // 按时长模式但当前曲没有本地分析：保留旧交叉淡入作为降级路径。
        if (!shouldHandleTrack(mediaId)) {
            clearPreload("legacy fallback")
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

        if (position + SEEK_BACK_TOLERANCE_MS < lastMasterPositionMs) {
            clearPreload("seek")
        } else {
            lastMasterPositionMs = position
        }

        // 单曲循环不预载（repeat one 需要从 0 重播，预载没有意义）。
        if (player.repeatMode == Player.REPEAT_MODE_ONE) {
            clearPreload("repeat one")
            publishIdleState()
            return
        }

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
                if (!started) preloadTimedOutFor = mediaId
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
            // 预载失败 / 12s 超时：走原生切歌。
            clearPreload("preload timeout")
            preloadTimedOutFor = mediaId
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

    /** 混音期间的中断监控：手动暂停 / 切歌 / 回退 seek / B 缓冲冻结。 */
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
        if (position + SEEK_BACK_TOLERANCE_MS < lastMasterPositionMs) {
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
        if (_state.value.mixing) return false
        if (engine.isManagedOverlapRunning()) return false
        val started = withContext(Dispatchers.Main) { engine.startManagedOverlap() }
        if (!started) {
            Timber.tag("TransitionMix").w("startManagedOverlap rejected; falling back to native switch")
            clearPreload("start rejected")
            return false
        }

        mixFromId = fromItem.mediaId
        mixToId = toItem.mediaId
        val speed = engine.desiredPlaybackSpeed.coerceIn(0.5f, 2f)
        mixWallDurationMs = (plan.fadeDurationMs / speed).toLong().coerceAtLeast(300L)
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
        mixJob = scope.launch {
            try {
                runMixLoop(plan, toTitle)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Timber.tag("TransitionMix").e(error, "mix loop failed")
                reset("mix error")
            }
        }
        return true
    }

    private suspend fun runMixLoop(
        plan: TransitionPlan,
        toTitle: String,
    ) {
        val fromAnalysis = mixFromId?.let { analyses[it] }
        val toAnalysis = mixToId?.let { analyses[it] }
        val duration = mixWallDurationMs

        // 精确起播：副播放器已在目标点前 0.45s 启动并静音预热，
        // 这里等主播放器真正到达规划起点（fadeStartMs）再开始增益斜坡。
        val preRollStart = SystemClock.elapsedRealtime()
        while (engine.masterPlayer.currentPosition < plan.fadeStartMs &&
            SystemClock.elapsedRealtime() - preRollStart < START_PREROLL_MS + 1_500L
        ) {
            if (!engine.isManagedOverlapRunning()) return
            if (!engine.masterPlayer.playWhenReady) {
                reset("paused during preroll")
                return
            }
            withContext(Dispatchers.Main.immediate) { engine.applyManagedMixVolumes(1f, 0f) }
            delay(FRAME_INTERVAL_MS)
        }

        val startedAt = SystemClock.elapsedRealtime()
        var finished = false

        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            val progress = if (duration <= 0L) 1f else (elapsed.toFloat() / duration).coerceIn(0f, 1f)

            if (!engine.isManagedOverlapRunning()) return
            val master = engine.masterPlayer
            if (!master.playWhenReady) {
                reset("paused during mix")
                return
            }
            if (master.currentMediaItem?.mediaId != mixFromId) {
                reset("manual skip")
                return
            }
            if (elapsed > duration + MAX_MIX_OVERRUN_MS) {
                reset("mix overrun")
                return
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

            withContext(Dispatchers.Main.immediate) {
                engine.applyManagedMixVolumes(frame.masterGain, frame.auxGain)
                engine.setManagedTransitionDspFrom(frame.fromDsp)
                engine.setManagedTransitionDspTo(frame.toDsp)
            }
            _state.value = _state.value.copy(mixing = true, progress = progress)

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

        if (finished) {
            withContext(Dispatchers.Main.immediate) { engine.completeManagedOverlap() }
        }
        withContext(Dispatchers.Main.immediate) { engine.clearManagedTransitionDsp() }
        _state.value = TransitionMixState()
        preparedTargetId = null
        auxBufferingSinceMs = 0L
        midFreezeProgress = null
        mixFromId = null
        mixToId = null
        mixWallDurationMs = 0L
        if (finished) runTakeoverWatchdog(toTitle)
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

    /** 接管后的音量 / 状态看护：0.6 / 1.2 / 2.0 / 3.0s 各修正一次。 */
    private suspend fun runTakeoverWatchdog(expectedMediaId: String) {
        watchdogJob?.cancel()
        val job = scope.launch {
            var previous = 0L
            for (mark in TAKEOVER_WATCHDOG_MS) {
                delay(mark - previous)
                previous = mark
                val player = runCatching { engine.masterPlayer }.getOrNull() ?: return@launch
                if (player.currentMediaItem?.mediaId != expectedMediaId) return@launch
                engine.normalizeVolumesAfterManagedTakeover()
            }
        }
        watchdogJob = job
        job.join()
    }

    // ─── 复位 / 预载清理 ────────────────────────────────────────────────────

    private fun reset(reason: String) {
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
        mixToId = null
        mixWallDurationMs = 0L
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
        _state.value = _state.value.copy(preloadedReady = false, preloadedTitle = null)
    }

    // ─── 状态发布 ───────────────────────────────────────────────────────────

    private fun publishIdleState() {
        if (_state.value.mixing) return
        _state.value = _state.value.copy(
            preloadedReady = false,
            preloadedTitle = null,
            smart = prefs.mode == TransitionPreferences.MODE_SMART,
        )
    }

    private fun publishState(plan: TransitionPlan, target: DualPlayerEngine.TransitionTarget?) {
        if (_state.value.mixing) return
        val ready = target != null && engine.isAuxiliaryPrepared()
        _state.value = _state.value.copy(
            preloadedReady = ready,
            preloadedTitle = if (ready) titleOf(target?.mediaItem) else null,
            style = plan.style,
            smart = prefs.mode == TransitionPreferences.MODE_SMART,
        )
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

    /** 遵循系统「触感反馈」开关。 */
    private fun hapticFeedbackEnabled(): Boolean {
        return runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        }.getOrDefault(true)
    }
}
