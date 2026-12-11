package com.theveloper.pixelplay.presentation.bit

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.data.bit.BitStageController
import com.theveloper.pixelplay.data.bit.BitStepState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 执行舞台 HUD 的占位高度：底部安全区需要为它额外让位。 */
val BitStageHudHeight = 104.dp

/** 舞台 HUD 上屏时，页面内容需要在底部额外让出的高度（spring 动画值由导航层提供）。 */
val LocalBitStageBottomInset = compositionLocalOf { 0.dp }

/** 控件在窗口坐标系中的位置注册表。 */
object BitStageAnchors {
    private val anchors = mutableStateMapOf<String, Rect>()

    /** 当前锚点快照。 */
    val snapshot: Map<String, Rect>
        get() = anchors

    /** 上报控件位置；尺寸无效或位置未变化时直接忽略。 */
    fun report(id: String, rect: Rect) {
        if (rect.width <= 1f || rect.height <= 1f) {
            anchors.remove(id)
            return
        }
        val existing = anchors[id]
        if (existing != null &&
            kotlin.math.abs(existing.left - rect.left) < 0.5f &&
            kotlin.math.abs(existing.top - rect.top) < 0.5f &&
            kotlin.math.abs(existing.width - rect.width) < 0.5f &&
            kotlin.math.abs(existing.height - rect.height) < 0.5f
        ) {
            return
        }
        anchors[id] = rect
    }

    /** 清理单个锚点。 */
    fun clear(id: String) {
        anchors.remove(id)
    }

    /** 任务开始 / 结束时清空全部锚点，避免旧页面位置残留。 */
    fun clearAll() {
        anchors.clear()
    }
}

/** 把控件登记为执行舞台可聚焦的目标。 */
fun Modifier.bitFocusable(id: String): Modifier {
    if (id.isBlank()) return this
    return this.onGloballyPositioned { coordinates ->
        BitStageAnchors.report(id, coordinates.boundsInWindow())
    }
}

/** 执行舞台的 UI 状态。 */
data class BitStageUiState(
    val visible: Boolean = false,
    val stepIndex: Int = 0,
    val stepCount: Int = 0,
    val stepTitle: String = "",
    val toolId: String = "",
    val stepState: BitStepState = BitStepState.PENDING,
    val anchorId: String? = null,
    val summarizing: Boolean = false
)

/**
 * 执行舞台控制器：由 [com.theveloper.pixelplay.data.bit.BitEngine] 在后台线程调用，
 * 只写入线程安全的 [MutableStateFlow]，Compose 侧通过 collect 读取。
 */
class BitStageHost : BitStageController {
    private val _state = MutableStateFlow(BitStageUiState())
    val state: StateFlow<BitStageUiState> = _state.asStateFlow()

    override fun beginTask() {
        _state.value = BitStageUiState(
            visible = true,
            stepState = BitStepState.RUNNING
        )
    }

    override fun previewStep(
        stepIndex: Int,
        stepCount: Int,
        title: String,
        toolId: String,
        anchorId: String?
    ) {
        _state.update {
            it.copy(
                visible = true,
                stepIndex = stepIndex,
                stepCount = stepCount,
                stepTitle = title,
                toolId = toolId,
                anchorId = anchorId,
                stepState = BitStepState.PENDING,
                summarizing = false
            )
        }
    }

    override fun beginStep(
        stepIndex: Int,
        stepCount: Int,
        title: String,
        toolId: String,
        anchorId: String?
    ) {
        _state.update {
            it.copy(
                visible = true,
                stepIndex = stepIndex,
                stepCount = stepCount,
                stepTitle = title,
                toolId = toolId,
                anchorId = anchorId,
                stepState = BitStepState.RUNNING,
                summarizing = false
            )
        }
    }

    override fun finishStep(state: BitStepState) {
        _state.update { it.copy(stepState = state) }
    }

    override fun markSummarizing() {
        _state.update {
            if (!it.visible) {
                it
            } else {
                it.copy(
                    stepTitle = "",
                    toolId = "",
                    anchorId = null,
                    stepState = BitStepState.DONE,
                    summarizing = true
                )
            }
        }
    }

    override fun endTask() {
        _state.value = BitStageUiState()
    }
}
