package com.theveloper.pixelplay.presentation.bit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.bit.BitStepState
import kotlin.math.max

/**
 * 执行舞台覆盖层：遮罩挖孔 + 聚光灯环 + 底部 HUD。
 *
 * 目标控件没有锚点时只显示顶部指示与 HUD，不压暗界面。
 */
@Composable
fun BitStageOverlay(
    stageState: BitStageUiState,
    onStop: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier
) {
    if (!stageState.visible) return
    BitTheme {
        BitStageOverlayContent(stageState, onStop, bottomInset, modifier)
    }
}

@Composable
private fun BitStageOverlayContent(
    stageState: BitStageUiState,
    onStop: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier
) {
    val visuals = LocalBitVisuals.current
    val anchors = BitStageAnchors.snapshot
    val density = LocalDensity.current
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val focusRect = stageState.anchorId?.let { anchors[it] }?.let { rect ->
        val left = rect.left - overlayOrigin.x
        val top = rect.top - overlayOrigin.y
        Rect(left, top, left + rect.width, top + rect.height)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(10f)
            .onGloballyPositioned { overlayOrigin = it.boundsInWindow().topLeft }
    ) {
        if (focusRect != null) {
            val expanded = with(androidx.compose.ui.platform.LocalDensity.current) {
                Rect(
                    focusRect.left - 9.dp.toPx(),
                    focusRect.top - 9.dp.toPx(),
                    focusRect.right + 9.dp.toPx(),
                    focusRect.bottom + 9.dp.toPx()
                )
            }
            val dim = when (stageState.stepState) {
                BitStepState.PENDING -> 0.55f
                BitStepState.DONE, BitStepState.FAILED, BitStepState.INTERRUPTED -> 0.40f
                else -> 1f
            }
            val scrimColor = visuals.scrim.copy(
                alpha = (visuals.scrim.alpha * dim).coerceIn(0f, 1f)
            )
            Canvas(Modifier.fillMaxSize()) {
                val path = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(0f, 0f, size.width, size.height))
                    addRoundRect(
                        RoundRect(
                            rect = expanded,
                            cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                        )
                    )
                }
                drawPath(path, scrimColor)
            }
            val widthDp = with(density) { expanded.width.toDp() }
            val heightDp = with(density) { expanded.height.toDp() }
            val xDp = with(density) { expanded.left.toDp() }
            val yDp = with(density) { expanded.top.toDp() }
            BitGlowRing(
                modifier = Modifier
                    .offset(x = xDp, y = yDp)
                    .size(width = max(widthDp.value, 24f).dp, height = max(heightDp.value, 24f).dp),
                shape = BitRingShape.RoundedRect(18.dp),
                lineWidth = 2.4.dp,
                glowIntensity = 1.05f,
                isActive = true,
                rotationSpeed = 0.14f
            )
        }

        // 全屏边缘流光：强调 Bit 正在操作这台设备
        BitScreenGlow(
            modifier = Modifier.matchParentSize(),
            isActive = true,
            intensity = 1f
        )

        // 拦截底层点击，HUD 在它上方仍可交互
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) { detectTapGestures { } }
        )

        // ⚡ 操作提示框移到软件顶部：底部会和迷你播放条打架，且顶部不会被通知栏遮挡
        //    （自身让出状态栏 inset）。
        BitStageHud(
            stageState = stageState,
            onStop = onStop,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp)
        )
    }
}

@Composable
private fun BitStageHud(
    stageState: BitStageUiState,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visuals = LocalBitVisuals.current
    val tint = when (stageState.stepState) {
        BitStepState.FAILED -> visuals.error
        BitStepState.INTERRUPTED -> visuals.warning
        BitStepState.DONE -> visuals.success
        else -> visuals.accentText
    }
    val statusIcon: ImageVector = when (stageState.stepState) {
        BitStepState.FAILED -> Icons.Rounded.Warning
        BitStepState.DONE -> Icons.Rounded.Check
        BitStepState.INTERRUPTED -> Icons.Rounded.Stop
        else -> Icons.Rounded.AutoAwesome
    }
    val stepText = if (stageState.stepCount > 0) {
        stringResource(R.string.bit_stage_step, stageState.stepIndex, stageState.stepCount)
    } else {
        stringResource(R.string.bit_stage_running)
    }
    val title = stageState.stepTitle.ifBlank {
        stringResource(
            if (stageState.summarizing) {
                R.string.bit_stage_summarizing
            } else {
                R.string.bit_stage_no_title
            }
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(visuals.hudSurface)
            .border(1.dp, visuals.accent.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(visuals.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = statusIcon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stepText,
                    color = visuals.accentText,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stageState.stepState.displayName,
                    color = tint,
                    fontSize = 9.5.sp
                )
            }
            Text(
                text = title,
                color = visuals.hudText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (stageState.toolId.isNotBlank()) {
                Text(
                    text = stageState.toolId,
                    color = visuals.hudTextSecondary,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (stageState.stepCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(visuals.divider)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(
                                (stageState.stepIndex.toFloat() / stageState.stepCount.coerceAtLeast(1))
                                    .coerceIn(0f, 1f)
                            )
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(visuals.accentGradient))
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(visuals.error)
                .pointerInput(Unit) { detectTapGestures { onStop() } }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = null,
                tint = visuals.onAccent,
                modifier = Modifier.size(10.dp)
            )
            Text(
                text = stringResource(R.string.bit_stop),
                color = visuals.onAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
