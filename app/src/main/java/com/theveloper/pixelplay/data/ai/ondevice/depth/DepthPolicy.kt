package com.theveloper.pixelplay.data.ai.ondevice.depth

/** 动态封面（Apple Music Canvas）的检索状态 */
enum class CanvasLookup {
    /** 动态封面开关关闭，或当前没有在检索 */
    DISABLED,
    /** 正在检索，还不知道命中与否 */
    PENDING,
    /** 命中：当前歌曲有动态视频封面 */
    HIT,
    /** 检索完，没有动态封面 */
    MISS,
}

/**
 * 景深决策的输入。全部是外部给出的**事实**，这里不做任何推断。
 *
 * @property depthEnabled 用户打开的「封面景深」开关
 * @property canvasEnabled 用户打开的「动态封面」开关
 * @property canvas 动态封面检索状态
 * @property hasStaticCover 当前歌曲有静态封面可算
 * @property modelReady 景深模型已下载并校验通过
 * @property depthCached 这张封面的景深图已经有了（内存或磁盘）
 * @property computing 这张封面的景深正在算
 */
data class DepthInputs(
    val depthEnabled: Boolean,
    val canvasEnabled: Boolean,
    val canvas: CanvasLookup,
    val hasStaticCover: Boolean,
    val modelReady: Boolean,
    val depthCached: Boolean = false,
    val computing: Boolean = false,
)

/** 景深决策结果 */
enum class DepthDecision {
    /** 先等动态封面的检索结果，免得等会儿命中了白算 */
    WAIT,

    /** 不算（开关关、没封面、动态封面命中、模型没下载、正在算） */
    SKIP,

    /** 可以开始推理 */
    COMPUTE,

    /** 已经有这张封面的景深，直接用 */
    USE_CACHE,
}

/**
 * 决定要不要为当前封面计算景深。
 *
 * 规则只有一条：
 * **允许计算 = 景深开 && 有静态封面 && !(动态封面开 && 命中动态封面)**
 *
 * 动态封面开着且还在检索时先返回 [DepthDecision.WAIT]：检索有结果后调用方会用新输入再问一次。
 * 这个函数是纯函数，不依赖任何 Android / 协程设施，方便单测覆盖全部组合。
 */
fun decideDepth(input: DepthInputs): DepthDecision {
    if (!input.depthEnabled || !input.hasStaticCover) return DepthDecision.SKIP

    if (input.canvasEnabled) {
        when (input.canvas) {
            CanvasLookup.PENDING -> return DepthDecision.WAIT
            CanvasLookup.HIT -> return DepthDecision.SKIP
            CanvasLookup.DISABLED, CanvasLookup.MISS -> Unit
        }
    }

    if (input.depthCached) return DepthDecision.USE_CACHE
    if (!input.modelReady || input.computing) return DepthDecision.SKIP
    return DepthDecision.COMPUTE
}
