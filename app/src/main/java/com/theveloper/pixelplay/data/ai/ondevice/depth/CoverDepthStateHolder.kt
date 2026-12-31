package com.theveloper.pixelplay.data.ai.ondevice.depth

import com.theveloper.pixelplay.data.ai.ondevice.AiModelSpec
import com.theveloper.pixelplay.data.ai.ondevice.AiModelVariant
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.data.ai.ondevice.ModelManager
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiEngine
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiPreferences
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/**
 * 正在播放页当前封面的景深状态。
 *
 * 这里是封面景深**唯一**的调度点：把「景深开关 / 动态封面开关 / 动态封面检索状态 / 当前封面 /
 * 播放页是否可见 / 模型是否就绪」汇在一起问 [decideDepth]，再决定不算、等、直接用缓存还是去推理。
 *
 * - 动态封面在检索时先等（最多 [CANVAS_WAIT_TIMEOUT_MS]），命中了就撤下景深、取消在途推理；
 * - 换歌后先等 [COVER_SETTLE_MS] 再算，快速连切时不白算；
 * - 不开着播放页、或开关关掉时不算，并把推理会话延迟释放（[ENGINE_RELEASE_DELAY_MS]）。
 */
@Singleton
class CoverDepthStateHolder @Inject constructor(
    private val estimator: DepthEstimator,
    private val modelManager: ModelManager,
    private val prefs: OnDeviceAiPreferences,
    private val userPreferencesRepository: UserPreferencesRepository,
) {
    private data class CoverRef(val key: String, val uri: String?)

    private data class Base(
        val aiEnabled: Boolean,
        val depthEnabled: Boolean,
        val canvasEnabled: Boolean,
        val cover: CoverRef?,
        val canvas: CanvasLookup,
        val visible: Boolean,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cover = MutableStateFlow<CoverRef?>(null)
    private val canvasLookup = MutableStateFlow(CanvasLookup.DISABLED)
    // ⚡ 播放页可能短暂有两个 FullPlayerContent 实例（过渡/重建时新旧交错 dispose），
    //    单个布尔值会被「旧的 dispose 晚于新的 enter」覆盖成 false → 景深永远看到不可见。
    //    这里用引用计数：来一个 +1、走一个 -1，> 0 即视为可见。
    private val visibleCount = MutableStateFlow(0)
    private val playerVisible: Flow<Boolean> = visibleCount.map { it > 0 }
    private var canvasWaitJob: Job? = null
    private var releaseJob: Job? = null
    @Volatile
    private var depthAutoManage = true

    private val _depth = MutableStateFlow<DepthFrame?>(null)

    /** 当前封面可用的景深图；null 表示不显示效果 */
    val depth: StateFlow<DepthFrame?> = _depth.asStateFlow()

    init {
        val gateFlow = combine(prefs.aiFeaturesEnabled, prefs.coverDepthEnabled) { aiEnabled, depthEnabled ->
            aiEnabled to depthEnabled
        }
        val baseFlow = combine(
            gateFlow,
            userPreferencesRepository.appleCanvasEnabledFlow,
            cover,
            canvasLookup,
            playerVisible,
        ) { (aiEnabled, depthEnabled), canvasEnabled, coverRef, canvas, visible ->
            Base(aiEnabled, depthEnabled, canvasEnabled, coverRef, canvas, visible)
        }
        val packFlow = combine(modelManager.states, prefs.depthVariant) { _, variantId ->
            modelManager.readyPack(ModelManager.TASK_COVER_DEPTH, variantId)
        }
        scope.launch {
            combine(baseFlow, packFlow) { base, pack -> base to pack }
                .distinctUntilChanged()
                .collectLatest { (base, pack) -> evaluate(base, pack) }
        }
        // 景深自动管理开关：同步给 DepthEstimator（容量淘汰）并控制是否闲置后自动释放会话
        scope.launch {
            prefs.depthAutoManage.collect { enabled ->
                depthAutoManage = enabled
                estimator.setAutoManage(enabled)
                if (!enabled) {
                    releaseJob?.cancel()
                }
            }
        }
    }

    /** 当前封面换了（由播放页在歌曲 / 封面变化时调用） */
    fun bind(songId: String?, artUri: String?, dateModified: Long) {
        if (songId.isNullOrBlank()) {
            cover.value = null
            return
        }
        val ref = CoverRef(DepthEstimator.coverCacheKey(songId, artUri, dateModified), artUri)
        if (cover.value != ref) cover.value = ref
    }

    /** 动态封面检索状态（由播放页在检索开始 / 返回时调用） */
    fun onCanvasLookup(state: CanvasLookup) {
        canvasWaitJob?.cancel()
        canvasLookup.value = state
        if (state == CanvasLookup.PENDING) {
            // 检索拖太久就按未命中先算；之后若真的命中，会再进来一次把效果撤掉
            canvasWaitJob = scope.launch {
                delay(CANVAS_WAIT_TIMEOUT_MS)
                if (canvasLookup.value == CanvasLookup.PENDING) canvasLookup.value = CanvasLookup.MISS
            }
        }
    }

    /**
     * 播放页可见性：每个 FullPlayerContent 组合进入时 [visible]=true、销毁时 false。
     * 内部按引用计数（见 [visibleCount]），任何一个实例还在就保持可见。
     * 全部离开时清掉效果并延迟释放推理会话。
     */
    fun onPlayerVisible(visible: Boolean) {
        val count = visibleCount.updateAndGet { c -> if (visible) c + 1 else (c - 1).coerceAtLeast(0) }
        if (count == 0) {
            _depth.value = null
            scheduleEngineRelease()
        }
    }

    private suspend fun evaluate(base: Base, pack: Pair<AiModelSpec, AiModelVariant>?) {
        releaseJob?.cancel()
        val ref = base.cover
        val inputs = DepthInputs(
            depthEnabled = base.aiEnabled && base.depthEnabled && base.visible && OnDeviceAiEngine.isSupported(),
            canvasEnabled = base.canvasEnabled,
            canvas = if (base.canvasEnabled) base.canvas else CanvasLookup.DISABLED,
            hasStaticCover = ref != null && !ref.uri.isNullOrBlank(),
            modelReady = pack != null,
            depthCached = ref != null && estimator.hasCache(ref.key),
        )
        val decision = decideDepth(inputs)
        DiagLog.log(
            "Depth",
            "eval key=${ref?.key?.take(8)} on=${base.depthEnabled} visible=${base.visible} canvasOn=${base.canvasEnabled} canvas=${base.canvas} cover=${inputs.hasStaticCover} model=${inputs.modelReady} cached=${inputs.depthCached} -> $decision"
        )
        when (decision) {
            DepthDecision.SKIP, DepthDecision.WAIT -> {
                _depth.value = null
                if (inputs.depthEnabled) scheduleEngineRelease()
            }

            DepthDecision.USE_CACHE, DepthDecision.COMPUTE -> {
                // 换歌后稍等一下再算：快速连切时不白算（命中内存缓存时不用等）
                estimator.peek(ref!!.key)?.let { frame ->
                    _depth.value = frame
                    return
                }
                delay(COVER_SETTLE_MS)
                val frame = estimator.depthFor(ref.key, ref.uri, pack)
                currentCoroutineContext().ensureActive()
                _depth.value = frame
                if (frame == null) scheduleEngineRelease()
            }
        }
    }

    private fun scheduleEngineRelease() {
        releaseJob?.cancel()
        if (!depthAutoManage) return
        releaseJob = scope.launch {
            delay(ENGINE_RELEASE_DELAY_MS)
            if (depthAutoManage) estimator.releaseEngine()
        }
    }

    private companion object {
        /** 换歌后的等待：足够让动态封面检索先出结果、也让快速连切不触发推理 */
        const val COVER_SETTLE_MS = 350L

        /** 动态封面检索最多等这么久，之后按未命中先算 */
        const val CANVAS_WAIT_TIMEOUT_MS = 4_000L

        /** 不动静多久后关掉推理会话，释放模型内存 */
        const val ENGINE_RELEASE_DELAY_MS = 60_000L
    }
}
