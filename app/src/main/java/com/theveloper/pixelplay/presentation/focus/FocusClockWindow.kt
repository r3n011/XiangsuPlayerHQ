package com.theveloper.pixelplay.presentation.focus

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
 * Global Pomodoro focus timer floating window, rebuilt in pure Material 3 Expressive:
 * tonal surface containers, expressive pill controls, morphing state transitions and
 * responsive sizing for tablets.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FocusClockWindow() {
    val state by FocusClockController.state.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val fontFamily = LocalAppFontFamily.current
    val screenWidth = LocalWindowInfo.current.containerDpSize.width
    val isWide = screenWidth >= 600.dp

    // Position relative to top-end; draggable via the header handle.
    var dragOffset by remember { mutableStateOf(Offset(0f, 0f)) }

    val cardWidth: Dp = if (isWide) 332.dp else 264.dp
    val ringSize: Dp = if (isWide) 176.dp else 144.dp
    val cardShape = RoundedCornerShape(if (isWide) 40.dp else 34.dp)
    val controlGap = if (isWide) 18.dp else 10.dp

    val phaseColor by animateColorAsState(
        targetValue = when (state.phase) {
            FocusClockPhase.FOCUS -> colors.primary
            FocusClockPhase.SHORT_BREAK -> colors.tertiary
            FocusClockPhase.LONG_BREAK -> colors.secondary
        },
        animationSpec = tween(280),
        label = "focusPhaseColor"
    )
    val phaseContainer by animateColorAsState(
        targetValue = when (state.phase) {
            FocusClockPhase.FOCUS -> colors.primaryContainer
            FocusClockPhase.SHORT_BREAK -> colors.tertiaryContainer
            FocusClockPhase.LONG_BREAK -> colors.secondaryContainer
        },
        animationSpec = tween(280),
        label = "focusPhaseContainer"
    )
    val phaseOnContainer by animateColorAsState(
        targetValue = when (state.phase) {
            FocusClockPhase.FOCUS -> colors.onPrimaryContainer
            FocusClockPhase.SHORT_BREAK -> colors.onTertiaryContainer
            FocusClockPhase.LONG_BREAK -> colors.onSecondaryContainer
        },
        animationSpec = tween(280),
        label = "focusPhaseOnContainer"
    )
    val ringStroke = if (isWide) 12.dp else 10.dp

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state.visible,
            enter = fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.72f, stiffness = 380f), initialScale = 0.88f),
            exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = if (isWide) 96.dp else 84.dp, end = if (isWide) 24.dp else 12.dp)
        ) {
            Surface(
                modifier = Modifier
                    .width(cardWidth)
                    .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) },
                shape = cardShape,
                color = colors.surfaceContainerHigh,
                contentColor = colors.onSurface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header: drag handle + settings + close, all M3E tonal pill targets.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 8.dp, top = 10.dp),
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
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                .semantics { contentDescription = "拖动专注钟" },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .background(colors.surfaceContainerHighest, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragIndicator,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "专注钟",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                        }
                        IconButton(
                            onClick = { FocusClockController.toggleSettings() },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (state.showSettings) phaseContainer else colors.surfaceContainerHighest,
                                contentColor = if (state.showSettings) phaseOnContainer else colors.onSurfaceVariant
                            ),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "调整时长",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(2.dp))
                        IconButton(
                            onClick = { FocusClockController.dismiss() },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = colors.surfaceContainerHighest,
                                contentColor = colors.onSurfaceVariant
                            ),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭专注钟",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Large expressive timer ring with animated digits and phase pill.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier.size(ringSize),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = phaseContainer.copy(alpha = 0.45f),
                                modifier = Modifier.size(ringSize)
                            ) {}
                            CircularProgressIndicator(
                                progress = { state.progress },
                                modifier = Modifier.fillMaxSize(),
                                color = phaseColor,
                                trackColor = colors.surfaceContainerHighest,
                                strokeWidth = ringStroke,
                                strokeCap = StrokeCap.Round
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AnimatedContent(
                                    targetState = formatRemaining(state.remainingMillis),
                                    transitionSpec = { (fadeIn(tween(140)) togetherWith fadeOut(tween(120))) },
                                    label = "focusTimerDigits"
                                ) { time ->
                                    Text(
                                        text = time,
                                        style = (if (isWide) MaterialTheme.typography.displaySmall
                                        else MaterialTheme.typography.headlineLarge).copy(
                                            fontFeatureSettings = "tnum",
                                            letterSpacing = (-1).sp
                                        ),
                                        fontFamily = fontFamily,
                                        fontWeight = FontWeight.Black,
                                        color = colors.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = phaseContainer,
                                    contentColor = phaseOnContainer
                                ) {
                                    Text(
                                        text = state.phase.label(),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = fontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Pomodoro progress dots as expressive capsules.
                        val every = state.longBreakEvery.coerceIn(1, 8)
                        val rawFilled = state.completedFocusSessions % every
                        val filledDots = if (state.completedFocusSessions > 0 && rawFilled == 0) every else rawFilled
                        Row(
                            modifier = Modifier.padding(top = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(every) { index ->
                                val filled = index < filledDots
                                val width by animateDpAsState(
                                    targetValue = if (filled) 18.dp else 8.dp,
                                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
                                    label = "focusDotWidth"
                                )
                                Box(
                                    modifier = Modifier
                                        .height(8.dp)
                                        .width(width)
                                        .background(
                                            color = if (filled) phaseColor else colors.outlineVariant,
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }

                    // Phase switcher: expressive segmented pills.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (isWide) 20.dp else 14.dp, vertical = 14.dp)
                            .background(colors.surfaceContainerHighest, CircleShape)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FocusClockPhase.entries.forEach { phase ->
                            val selected = state.phase == phase
                            val segmentColor by animateColorAsState(
                                targetValue = if (selected) phaseContainer else Color.Transparent,
                                animationSpec = tween(220),
                                label = "focusSegmentColor"
                            )
                            val segmentContent by animateColorAsState(
                                targetValue = if (selected) phaseOnContainer else colors.onSurfaceVariant,
                                animationSpec = tween(220),
                                label = "focusSegmentContent"
                            )
                            Surface(
                                onClick = { FocusClockController.selectPhase(phase) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(if (isWide) 38.dp else 34.dp),
                                shape = CircleShape,
                                color = segmentColor,
                                contentColor = segmentContent
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = phase.shortLabel(),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontFamily = fontFamily,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Primary controls: tonal reset/skip + filled expressive play/pause.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (isWide) 28.dp else 18.dp,
                                end = if (isWide) 28.dp else 18.dp,
                                bottom = 16.dp
                            ),
                        horizontalArrangement = Arrangement.spacedBy(controlGap, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = { FocusClockController.reset() },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = phaseContainer,
                                contentColor = phaseOnContainer
                            ),
                            modifier = Modifier.size(if (isWide) 52.dp else 46.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "重置",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        FilledIconButton(
                            onClick = { FocusClockController.toggleRunning() },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = phaseColor,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier.size(if (isWide) 68.dp else 60.dp)
                        ) {
                            Icon(
                                imageVector = if (state.running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.running) "暂停" else "开始",
                                modifier = Modifier.size(if (isWide) 32.dp else 28.dp)
                            )
                        }
                        FilledTonalIconButton(
                            onClick = { FocusClockController.skip() },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = phaseContainer,
                                contentColor = phaseOnContainer
                            ),
                            modifier = Modifier.size(if (isWide) 52.dp else 46.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "下一阶段",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Duration settings in a tonal container.
                    AnimatedVisibility(
                        visible = state.showSettings,
                        enter = fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.96f),
                        exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.96f)
                    ) {
                        Surface(
                            color = colors.surfaceContainerHighest,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                FocusDurationRow(
                                    label = "专注",
                                    minutes = state.focusMinutes,
                                    phaseColor = phaseColor,
                                    container = phaseContainer,
                                    content = phaseOnContainer,
                                    fontFamily = fontFamily,
                                    onMinus = { FocusClockController.adjustDuration(FocusClockPhase.FOCUS, -1) },
                                    onPlus = { FocusClockController.adjustDuration(FocusClockPhase.FOCUS, 1) }
                                )
                                FocusDurationRow(
                                    label = "短休",
                                    minutes = state.shortBreakMinutes,
                                    phaseColor = phaseColor,
                                    container = phaseContainer,
                                    content = phaseOnContainer,
                                    fontFamily = fontFamily,
                                    onMinus = { FocusClockController.adjustDuration(FocusClockPhase.SHORT_BREAK, -1) },
                                    onPlus = { FocusClockController.adjustDuration(FocusClockPhase.SHORT_BREAK, 1) }
                                )
                                FocusDurationRow(
                                    label = "长休",
                                    minutes = state.longBreakMinutes,
                                    phaseColor = phaseColor,
                                    container = phaseContainer,
                                    content = phaseOnContainer,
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
}

@Composable
private fun FocusDurationRow(
    label: String,
    minutes: Int,
    phaseColor: Color,
    container: Color,
    content: Color,
    fontFamily: androidx.compose.ui.text.font.FontFamily?,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontFamily = fontFamily,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        FilledTonalIconButton(
            onClick = onMinus,
            shape = CircleShape,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = container,
                contentColor = content
            ),
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = "减少$label",
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = "${minutes} 分钟",
            style = MaterialTheme.typography.labelLarge,
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(68.dp),
            textAlign = TextAlign.Center
        )
        FilledTonalIconButton(
            onClick = onPlus,
            shape = CircleShape,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = phaseColor,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "增加$label",
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
