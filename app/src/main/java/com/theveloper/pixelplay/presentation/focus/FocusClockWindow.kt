package com.theveloper.pixelplay.presentation.focus

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.ui.theme.LocalAppFontFamily
import kotlin.math.roundToInt
import java.util.Locale

private fun formatRemaining(ms: Long): String {
    val totalSeconds = ((ms.coerceAtLeast(0L) + 999L) / 1000L).toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

private fun FocusClockPhase.label(): String = when (this) {
    FocusClockPhase.FOCUS -> "专注"
    FocusClockPhase.SHORT_BREAK -> "短休息"
    FocusClockPhase.LONG_BREAK -> "长休息"
}

private fun FocusClockPhase.shortLabel(): String = when (this) {
    FocusClockPhase.FOCUS -> "专注"
    FocusClockPhase.SHORT_BREAK -> "短休"
    FocusClockPhase.LONG_BREAK -> "长休"
}

/**
 * 全局番茄专注钟悬浮小窗（参考 Tomato 的 Material 3 Expressive 薄荷绿风格 + 大圆环/胶囊按钮）。
 * 入口：播放器省略号菜单 → 「专注钟」；只保留计时与基础番茄钟能力，不含统计/主题/小组件等。
 */
@Composable
fun FocusClockWindow() {
    val state by FocusClockController.state.collectAsStateWithLifecycle()
    val density = LocalDensity.current

    // 默认贴右侧偏上悬浮，可拖动标题区域移动；偏移仅保存在本次组合中。
    var dragOffset by remember { mutableStateOf(Offset(0f, 0f)) }

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val bg = if (isDark) Color(0xFF13221D) else Color(0xFFEAF7F0)
    val bgSoft = if (isDark) Color(0xFF1E332C) else Color(0xFFD8F0E4)
    val accent = if (isDark) Color(0xFF8FE5C8) else Color(0xFF2C7A67)
    val accentSoft = if (isDark) Color(0xFF23483E) else Color(0xFFC9EBDB)
    val onAccent = if (isDark) Color(0xFF06261F) else Color.White
    val textStrong = if (isDark) Color(0xFFE5F4EE) else Color(0xFF17332B)
    val textMuted = if (isDark) Color(0xFF9DB8AE) else Color(0xFF5A746A)
    val fontFamily = LocalAppFontFamily.current

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state.visible,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 86.dp, end = 12.dp)
        ) {
            Surface(
                modifier = Modifier
                    .width(238.dp)
                    .offset {
                        IntOffset(
                            x = dragOffset.x.roundToInt(),
                            y = dragOffset.y.roundToInt()
                        )
                    },
                shape = RoundedCornerShape(32.dp),
                color = bg,
                contentColor = textStrong,
                tonalElevation = 0.dp,
                shadowElevation = 14.dp,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.12f))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 顶部拖动区 + 工具/关闭
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 8.dp, top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        dragOffset += dragAmount
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = "拖动专注钟",
                                tint = textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "专注钟",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.Bold,
                                color = textMuted
                            )
                        }
                        IconButton(
                            onClick = { FocusClockController.toggleSettings() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "调整时长",
                                tint = textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { FocusClockController.dismiss() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭专注钟",
                                tint = textMuted,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // 圆环倒计时
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 2.dp)
                            .size(132.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxSize(),
                            color = accent,
                            trackColor = accentSoft,
                            strokeWidth = 9.dp,
                            strokeCap = StrokeCap.Round
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = formatRemaining(state.remainingMillis),
                                style = MaterialTheme.typography.headlineMedium,
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.Black,
                                color = textStrong,
                                letterSpacing = (-1).sp,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = state.phase.label(),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = textMuted
                            )
                        }
                    }

                    // 完成后的小番茄点（每 4 个一组）
                    val every = state.longBreakEvery.coerceIn(1, 8)
                    val rawFilled = state.completedFocusSessions % every
                    val filledDots = if (state.completedFocusSessions > 0 && rawFilled == 0) every else rawFilled
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        repeat(every) { index ->
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(
                                        color = if (index < filledDots) accent else accentSoft,
                                        shape = CircleShape
                                    )
                            )
                        }
                    }

                    // 阶段切换
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FocusClockPhase.entries.forEach { phase ->
                            val selected = state.phase == phase
                            Surface(
                                onClick = { FocusClockController.selectPhase(phase) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(30.dp),
                                shape = RoundedCornerShape(15.dp),
                                color = if (selected) accentSoft else Color.Transparent,
                                contentColor = if (selected) textStrong else textMuted
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = phase.shortLabel(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = fontFamily,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // 主控制区：重置 / 播放暂停 / 跳过（Tomato 同款胶囊圆形按钮）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FocusControlButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "重置",
                            onClick = { FocusClockController.reset() },
                            size = 42.dp,
                            container = bgSoft,
                            tint = textStrong
                        )
                        FocusControlButton(
                            icon = if (state.running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.running) "暂停" else "开始",
                            onClick = { FocusClockController.toggleRunning() },
                            size = 56.dp,
                            container = accent,
                            tint = onAccent
                        )
                        FocusControlButton(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = "下一阶段",
                            onClick = { FocusClockController.skip() },
                            size = 42.dp,
                            container = bgSoft,
                            tint = textStrong
                        )
                    }

                    // 基础时长设置（可选展开）
                    AnimatedVisibility(visible = state.showSettings) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FocusDurationRow(
                                label = "专注",
                                minutes = state.focusMinutes,
                                accent = accent,
                                bgSoft = bgSoft,
                                textStrong = textStrong,
                                textMuted = textMuted,
                                fontFamily = fontFamily,
                                onMinus = { FocusClockController.adjustDuration(FocusClockPhase.FOCUS, -1) },
                                onPlus = { FocusClockController.adjustDuration(FocusClockPhase.FOCUS, 1) }
                            )
                            FocusDurationRow(
                                label = "短休",
                                minutes = state.shortBreakMinutes,
                                accent = accent,
                                bgSoft = bgSoft,
                                textStrong = textStrong,
                                textMuted = textMuted,
                                fontFamily = fontFamily,
                                onMinus = { FocusClockController.adjustDuration(FocusClockPhase.SHORT_BREAK, -1) },
                                onPlus = { FocusClockController.adjustDuration(FocusClockPhase.SHORT_BREAK, 1) }
                            )
                            FocusDurationRow(
                                label = "长休",
                                minutes = state.longBreakMinutes,
                                accent = accent,
                                bgSoft = bgSoft,
                                textStrong = textStrong,
                                textMuted = textMuted,
                                fontFamily = fontFamily,
                                onMinus = { FocusClockController.adjustDuration(FocusClockPhase.LONG_BREAK, -1) },
                                onPlus = { FocusClockController.adjustDuration(FocusClockPhase.LONG_BREAK, 1) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusControlButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp,
    container: Color,
    tint: Color
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(size),
        shape = CircleShape,
        color = container,
        contentColor = tint,
        tonalElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(if (size > 48.dp) 28.dp else 20.dp)
            )
        }
    }
}

@Composable
private fun FocusDurationRow(
    label: String,
    minutes: Int,
    accent: Color,
    bgSoft: Color,
    textStrong: Color,
    textMuted: Color,
    fontFamily: androidx.compose.ui.text.font.FontFamily?,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = fontFamily,
            color = textMuted,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        FocusMiniStepButton(
            icon = Icons.Rounded.Remove,
            contentDescription = "减少$label",
            accent = accent,
            bgSoft = bgSoft,
            onClick = onMinus
        )
        Text(
            text = "$minutes 分",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            color = textStrong,
            modifier = Modifier.width(52.dp),
            textAlign = TextAlign.Center
        )
        FocusMiniStepButton(
            icon = Icons.Rounded.Add,
            contentDescription = "增加$label",
            accent = accent,
            bgSoft = bgSoft,
            onClick = onPlus
        )
    }
}

@Composable
private fun FocusMiniStepButton(
    icon: ImageVector,
    contentDescription: String,
    accent: Color,
    bgSoft: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(28.dp),
        shape = CircleShape,
        color = bgSoft,
        contentColor = accent,
        tonalElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
