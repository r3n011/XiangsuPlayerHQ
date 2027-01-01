package com.theveloper.pixelplay.presentation.bit

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theveloper.pixelplay.ui.components.BitAction
import com.theveloper.pixelplay.ui.components.BitController
import com.theveloper.pixelplay.ui.components.BitMascotCanvas
import com.theveloper.pixelplay.ui.components.BitMood
import com.theveloper.pixelplay.ui.components.rememberBitController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ============================================================================
// 1. 任务执行与中断状态机
// ============================================================================

sealed interface BitExecutionState {
    data object Idle : BitExecutionState

    data class Running(
        val stepText: String,
        val mood: BitMood,
        val isWriteOp: Boolean = false
    ) : BitExecutionState

    /** 写操作防误触二次确认（1.8s 内再点一次即确认中断） */
    data class ConfirmCancel(
        val previousStepText: String,
        val previousMood: BitMood
    ) : BitExecutionState

    /** 中断收尾状态（停留 900ms 展示刹车反馈后平滑退场） */
    data class Cancelled(
        val message: String = "已停止执行"
    ) : BitExecutionState

    /** 执行完成（短暂开心庆祝后自动收起） */
    data class Done(
        val message: String = "已完成全部操作"
    ) : BitExecutionState
}

@Stable
class BitExecutionController(
    private val scope: CoroutineScope,
    val bitController: BitController,
    private val onBrakeHaptic: () -> Unit,
    private val onTickHaptic: () -> Unit
) {
    var state by mutableStateOf<BitExecutionState>(BitExecutionState.Idle)
        private set

    val isActive: Boolean
        get() = state !is BitExecutionState.Idle

    private var executionJob: Job? = null
    private var confirmTimeoutJob: Job? = null
    private var dismissJob: Job? = null
    private var pendingRollback: (suspend () -> Unit)? = null
    private var externalStop: (() -> Unit)? = null

    /** 外部真实 Bit 任务（BitEngine 执行）的中断回调。 */
    fun setExternalStop(action: (() -> Unit)?) {
        externalStop = action
    }

    /**
     * 启动一段可安全中断的 Bit 任务。
     * 在 block 中通过 controller.updateStep(...) 驱动上方无边框文案与下方大 Bit 动作。
     */
    fun launchTask(
        initialStepText: String,
        initialMood: BitMood = BitMood.SEARCHING,
        isWriteOp: Boolean = false,
        onRollback: (suspend () -> Unit)? = null,
        block: suspend BitExecutionController.() -> Unit
    ) {
        cancelInternalJobs()
        pendingRollback = onRollback
        state = BitExecutionState.Running(initialStepText, initialMood, isWriteOp)
        onTickHaptic()

        executionJob = scope.launch {
            try {
                block()
                if (state is BitExecutionState.Running || state is BitExecutionState.ConfirmCancel) {
                    finish("已完成全部操作")
                }
            } catch (_: CancellationException) {
                // 正常用户中断，已由 executeCancel() 处理 UI 与回滚
            } catch (_: Throwable) {
                state = BitExecutionState.Cancelled("已停止执行")
                onBrakeHaptic()
                scheduleDismiss(1100L)
            }
        }
    }

    /** 更新当前步骤文案与大 Bit 动作（SEARCHING / SCANNING / TYPING / THINKING） */
    fun updateStep(
        stepText: String,
        mood: BitMood,
        isWriteOp: Boolean = false
    ) {
        confirmTimeoutJob?.cancel()
        dismissJob?.cancel()
        val next = BitExecutionState.Running(stepText, mood, isWriteOp)
        if (state != next) {
            state = next
            onTickHaptic()
        }
    }

    /** 同步外部 BitEngine 当前步骤。 */
    fun syncExternalStep(stepText: String, mood: BitMood, isWriteOp: Boolean) {
        if (state is BitExecutionState.ConfirmCancel || state is BitExecutionState.Cancelled) return
        updateStep(stepText, mood, isWriteOp)
    }

    /** 外部任务自然完成。 */
    fun syncExternalDone(message: String = "已完成全部操作") {
        if (state is BitExecutionState.Done) return
        finish(message)
    }

    /** 外部任务被停止/失败（若尚未由本地中断状态机接管）。 */
    fun syncExternalCancelled(message: String = "已停止执行") {
        if (state is BitExecutionState.Cancelled) return
        confirmTimeoutJob?.cancel()
        executionJob?.cancel()
        executionJob = null
        pendingRollback = null
        state = BitExecutionState.Cancelled(message)
        bitController.perform(BitAction.NOD)
        onBrakeHaptic()
        scheduleDismiss(900L)
    }

    /** 外部任务待机（无任务）时清理残余 Running 状态。 */
    fun resetExternalIdle() {
        if (state is BitExecutionState.Running || state is BitExecutionState.ConfirmCancel) {
            confirmTimeoutJob?.cancel()
            state = BitExecutionState.Idle
            pendingRollback = null
        }
    }

    /** 标记任务完成，大 Bit 开心庆祝并在 2s 后自动收起 */
    fun finish(message: String = "已完成全部操作") {
        confirmTimeoutJob?.cancel()
        pendingRollback = null
        state = BitExecutionState.Done(message)
        bitController.perform(BitAction.CELEBRATE)
        onTickHaptic()
        scheduleDismiss(2000L)
    }

    /**
     * 用户轻点空白遮罩或触发系统返回手势时调用：
     * - 只读步骤：单点立即中断
     * - 写入步骤：单点切为二次确认（1.8s 超时恢复），再点即确认中断并触发回滚
     * - 完成态：直接收起
     */
    fun requestInterrupt() {
        when (val cur = state) {
            is BitExecutionState.Idle,
            is BitExecutionState.Cancelled -> Unit

            is BitExecutionState.Done -> {
                cancelInternalJobs()
                state = BitExecutionState.Idle
            }

            is BitExecutionState.Running -> {
                if (!cur.isWriteOp) {
                    executeCancel(wasWriteOp = false)
                } else {
                    state = BitExecutionState.ConfirmCancel(cur.stepText, cur.mood)
                    bitController.perform(BitAction.PEEK)
                    onTickHaptic()
                    confirmTimeoutJob?.cancel()
                    confirmTimeoutJob = scope.launch {
                        delay(1800L)
                        val latest = state
                        if (latest is BitExecutionState.ConfirmCancel) {
                            state = BitExecutionState.Running(
                                stepText = latest.previousStepText,
                                mood = latest.previousMood,
                                isWriteOp = true
                            )
                        }
                    }
                }
            }

            is BitExecutionState.ConfirmCancel -> {
                executeCancel(wasWriteOp = true)
            }
        }
    }

    private fun executeCancel(wasWriteOp: Boolean) {
        confirmTimeoutJob?.cancel()
        executionJob?.cancel()
        executionJob = null

        val rollback = pendingRollback
        pendingRollback = null
        if (wasWriteOp && rollback != null) {
            scope.launch { runCatching { rollback() } }
        }
        // 真实 Bit 任务：通知引擎取消
        externalStop?.invoke()

        state = BitExecutionState.Cancelled("已停止执行")
        bitController.perform(BitAction.NOD)
        onBrakeHaptic()
        scheduleDismiss(900L)
    }

    private fun scheduleDismiss(delayMs: Long) {
        dismissJob?.cancel()
        dismissJob = scope.launch {
            delay(delayMs)
            state = BitExecutionState.Idle
        }
    }

    private fun cancelInternalJobs() {
        confirmTimeoutJob?.cancel()
        dismissJob?.cancel()
        executionJob?.cancel()
        executionJob = null
    }
}

@Composable
fun rememberBitExecutionController(
    bitController: BitController = rememberBitController()
): BitExecutionController {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptics = remember(context) { ExecutionHaptics(context) }
    return remember(scope, bitController, haptics) {
        BitExecutionController(
            scope = scope,
            bitController = bitController,
            onBrakeHaptic = { haptics.playBrake() },
            onTickHaptic = { haptics.playTick() }
        )
    }
}

private class ExecutionHaptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun playBrake() = vibrateSafely { v ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0, 14, 30, 10),
                    intArrayOf(0, 110, 0, 70),
                    -1
                )
            )
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(14)
        }
    }

    fun playTick() = vibrateSafely { v ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(10, 115))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(10)
        }
    }

    private inline fun vibrateSafely(action: (Vibrator) -> Unit) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        try {
            action(v)
        } catch (_: SecurityException) {
            // 静默降级
        }
    }
}

// ============================================================================
// 2. 底层页面联动缩放 Modifier（执行时轻柔退后，退场时弹性回位）
// ============================================================================

fun Modifier.bitExecutionBackdropScale(isExecuting: Boolean): Modifier = composed {
    val scale by animateFloatAsState(
        targetValue = if (isExecuting) 0.975f else 1f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bitBackdropScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isExecuting) 0.62f else 1f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "bitBackdropAlpha"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }
}

// ============================================================================
// 3. M3E 全屏执行特效 + 无边框底部执行层（上方无边框字 + 下方大 Bit）
// ============================================================================

@Composable
fun BitExecutionOverlay(
    controller: BitExecutionController,
    modifier: Modifier = Modifier
) {
    val state = controller.state
    val visible = state !is BitExecutionState.Idle
    val isGlowing = state is BitExecutionState.Running || state is BitExecutionState.ConfirmCancel

    // 拦截系统返回手势以触发中断流程
    BackHandler(enabled = visible) {
        controller.requestInterrupt()
    }

    // 边缘呼吸光晕强度（中断后 280ms 平滑熄灭）
    val edgeAlpha by animateFloatAsState(
        targetValue = if (isGlowing) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "edgeGlowAlpha"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "edgeBreathe")
    val breathe by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "edgeBreathePhase"
    )

    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxSize(),
        enter = fadeIn(tween(260)),
        exit = fadeOut(tween(240))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 1) 底部渐变暗色遮罩（点击空白处触发中断 / 二次确认 / 关闭）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xFF0E1311).copy(alpha = 0.04f),
                            0.52f to Color(0xFF0E1311).copy(alpha = 0.18f),
                            0.82f to Color(0xFF0E1311).copy(alpha = 0.88f),
                            1.0f to Color(0xFF0E1311).copy(alpha = 0.96f)
                        )
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        controller.requestInterrupt()
                    }
            )

            // 2) 全屏柔和薄荷绿呼吸内边缘光晕（无硬边霓虹线）
            if (edgeAlpha > 0.01f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val mint = Color(0xFF7CEBC6)
                    val strength = (0.16f + breathe * 0.14f) * edgeAlpha
                    val edgeThickness = (34.dp.toPx() + breathe * 14.dp.toPx())

                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(mint.copy(alpha = strength * 1.15f), Color.Transparent),
                            startY = 0f,
                            endY = edgeThickness * 1.8f
                        ),
                        size = Size(size.width, edgeThickness * 1.8f)
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(mint.copy(alpha = strength), Color.Transparent),
                            startX = 0f,
                            endX = edgeThickness
                        ),
                        size = Size(edgeThickness, size.height)
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, mint.copy(alpha = strength)),
                            startX = size.width - edgeThickness,
                            endX = size.width
                        ),
                        topLeft = Offset(size.width - edgeThickness, 0f),
                        size = Size(edgeThickness, size.height)
                    )
                }
            }

            // 3) 底部无边框执行舞台：上方纯文字 + 下方大号软体 Bit（零卡片、零边框、零按钮）
            val displayText = when (state) {
                is BitExecutionState.Running -> state.stepText
                is BitExecutionState.ConfirmCancel -> "再点一次停止执行"
                is BitExecutionState.Cancelled -> state.message
                is BitExecutionState.Done -> state.message
                BitExecutionState.Idle -> ""
            }

            val activeMood = when (state) {
                is BitExecutionState.Running -> state.mood
                is BitExecutionState.ConfirmCancel -> BitMood.IDLE
                is BitExecutionState.Cancelled -> BitMood.IDLE
                is BitExecutionState.Done -> BitMood.HAPPY
                BitExecutionState.Idle -> BitMood.IDLE
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // 上方：纯无边框操作文案
                AnimatedContent(
                    targetState = displayText,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically { it / 3 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically { -it / 4 })
                    },
                    label = "execStatusText"
                ) { text ->
                    Text(
                        text = text,
                        modifier = Modifier.padding(horizontal = 24.dp),
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            color = Color(0xFFE8FFF6),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.65f),
                                offset = Offset(0f, 4f),
                                blurRadius = 14f
                            )
                        )
                    )
                }

                // 下方：大号软体 Bit（直接复用 BitMascotCanvas 整套动作：放大镜 / 正面打字 / 扫描 / 思考 / 庆祝）
                Box(
                    modifier = Modifier
                        .size(width = 210.dp, height = 176.dp)
                        // 拦截大 Bit 区域点击，避免揉搓互动时误触遮罩中断（完成态除外）
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (state is BitExecutionState.Done) {
                                controller.requestInterrupt()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    BitMascotCanvas(
                        modifier = Modifier.fillMaxSize(),
                        mood = activeMood,
                        controller = controller.bitController,
                        radiusFactor = 0.32f,
                        bodyColor = Color(0xFF7CEBC6),
                        faceColor = Color(0xFF063024),
                        accentColor = Color(0xFFD9FFF1),
                        enableSensors = true
                    )
                }
            }
        }
    }
}
