package com.theveloper.pixelplay.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.service.transition.TransitionMixState
import kotlinx.coroutines.flow.StateFlow

/**
 * 过渡视觉语言（迷你播放条 / 全屏播放器共用）：
 * - 细胶囊轨道 + primary → tertiary 水平渐变填充 + 进度头部小光点；
 * - 只在真实混音（`mixing`）期间展示，不做任何预测。
 */

// ⚡ 扁平化常量：避免每次重组重新创建 Shape / Brush 对象
private val RibbonShape = RoundedCornerShape(17.dp)
private val ReadyStripShape = RoundedCornerShape(10.dp)
private val CapsuleStyleShape = RoundedCornerShape(8.dp)
private val MiniTrackHeight = 5.dp
private val FullTrackHeight = 4.dp

/**
 * 迷你播放条上方的过渡丝带 + 下方「下一首已就绪」状态条。
 *
 * `mixing` 为 true 时显示 A → B 与实时进度；预载完成且未混音时显示就绪提示；
 * 两者都不满足时整块不占位（AnimatedVisibility 直接离场）。
 */
@Composable
fun TransitionRibbonHost(
    state: TransitionMixState,
    modifier: Modifier = Modifier,
    /**
     * ⚡ 迷你播放条已把过渡进度改为行内 M3E 波浪进度条（歌名→播放键之间），
     *    此处不再叠画顶部丝带；只保留「下一首已就绪」状态条。
     */
    showMixingRibbon: Boolean = true,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = showMixingRibbon && state.mixing,
            enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TransitionRibbon(state)
        }
        AnimatedVisibility(
            visible = !state.mixing && state.preloadedReady,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TransitionReadyStrip(state.preloadedTitle)
        }
    }
}

/**
 * 全屏播放器内的过渡进度条：仅在 `mixing` 时出现，高度 ≤ 28dp，
 * 直接读 StateFlow（重组范围锁在本组件内，不牵连整个全屏播放器）。
 */
@Composable
internal fun FullPlayerTransitionBar(
    stateFlow: StateFlow<TransitionMixState>,
    onBaseColor: Color,
    modifier: Modifier = Modifier,
) {
    val state by stateFlow.collectAsStateWithLifecycle()
    val scheme = LocalMaterialTheme.current
    // ⚡ Brush 只随 scheme 重建（此前混音期 10Hz 重组每 100ms 分配 2 个 Brush）
    val bgBrush = remember(scheme) {
        Brush.verticalGradient(
            listOf(
                scheme.surface.copy(alpha = 0.98f),
                scheme.surface.copy(alpha = 0.88f)
            )
        )
    }
    val borderBrush = remember(scheme) {
        Brush.horizontalGradient(
            listOf(
                scheme.primary.copy(alpha = 0.32f),
                scheme.tertiary.copy(alpha = 0.18f)
            )
        )
    }
    // ⚡ 语义描述只在歌名变化时重拼（progress 每 100ms 变一次，不能绑它重组）
    val descriptionTemplate = stringResource(R.string.transition_mixing_section)
    val mixingDescription = remember(state.fromTitle, state.toTitle) {
        descriptionTemplate + " " + state.fromTitle + " → " + state.toTitle
    }
    // ⚡ 语义进度用「目标值」而不是动画值：避免动画期间每帧触发重组
    val targetProgress = state.progress.coerceIn(0f, 1f)

    AnimatedVisibility(
        visible = state.mixing,
        // 纵向 expand/shrink 让占位高度平滑变化，不产生瞬间布局跳动
        enter = fadeIn(tween(200)) +
            expandVertically(
                animationSpec = tween(240, easing = FastOutSlowInEasing),
                expandFrom = Alignment.Top
            ) +
            slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 4 },
        exit = fadeOut(tween(140)) +
            shrinkVertically(
                animationSpec = tween(200, easing = FastOutSlowInEasing),
                shrinkTowards = Alignment.Top
            ),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(onBaseColor.copy(alpha = 0.07f))
                .padding(horizontal = 10.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = mixingDescription
                    progressBarRangeInfo = ProgressBarRangeInfo(targetProgress, 0f..1f)
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 左侧小圆点：与迷你条同一套语言
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(scheme.primary)
            )
            Text(
                text = state.fromTitle,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                color = onBaseColor.copy(alpha = 0.70f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 76.dp),
            )
            // ⚡ 改用 Material 3 进度条组件（替换自定义 Canvas 轨道）：
            //    圆头、无 gap、去掉默认末端小圆点；颜色取主题 primary，
            //    轨道底仍是当前前景色 16%，深浅主题下与其它元素同一套对比度。
            LinearProgressIndicator(
                progress = { targetProgress },
                modifier = Modifier
                    .weight(1f)
                    .height(FullTrackHeight),
                color = scheme.primary,
                trackColor = onBaseColor.copy(alpha = 0.16f),
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Text(
                text = state.toTitle,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                color = onBaseColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 76.dp),
            )
        }
    }
}

@Composable
private fun TransitionRibbon(state: TransitionMixState) {
    val scheme = LocalMaterialTheme.current
    // ⚡ Brush 只随 scheme 重建（此前混音期 10Hz 重组每 100ms 分配 2 个 Brush）
    val bgBrush = remember(scheme) {
        Brush.verticalGradient(
            listOf(
                scheme.surface.copy(alpha = 0.98f),
                scheme.surface.copy(alpha = 0.88f)
            )
        )
    }
    val borderBrush = remember(scheme) {
        Brush.horizontalGradient(
            listOf(
                scheme.primary.copy(alpha = 0.32f),
                scheme.tertiary.copy(alpha = 0.18f)
            )
        )
    }
    val styleLabel = state.style?.label ?: "MIX"
    // ⚡ 语义进度取目标值，动画值只在 Canvas draw 阶段读取（不触发重组）
    val targetProgress = state.progress.coerceIn(0f, 1f)
    // ⚡ 语义描述只在歌名变化时重拼（progress 每 100ms 变一次，不能绑它重组）
    val descriptionTemplate = stringResource(R.string.transition_mixing_section)
    val mixingDescription = remember(state.fromTitle, state.toTitle) {
        descriptionTemplate + " " + state.fromTitle + " → " + state.toTitle
    }

    Row(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(34.dp)
            .clip(RibbonShape)
            .background(bgBrush)
            .border(
                width = 1.dp,
                brush = borderBrush,
                shape = RibbonShape
            )
            .semantics(mergeDescendants = true) {
                contentDescription = mixingDescription
                progressBarRangeInfo = ProgressBarRangeInfo(targetProgress, 0f..1f)
            }
            .padding(start = 12.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 左侧小圆点（带柔和光晕）
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(scheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(scheme.primary)
            )
        }
        Text(
            text = state.fromTitle,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 74.dp),
        )
        TransitionProgressTrack(
            progress = state.progress,
            trackColor = scheme.onSurface.copy(alpha = 0.10f),
            gradientStart = scheme.primary,
            gradientEnd = scheme.tertiary,
            modifier = Modifier.weight(1f),
            trackHeight = MiniTrackHeight,
        )
        Text(
            text = state.toTitle,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 74.dp),
        )
        StyleCapsule(state.smart, styleLabel)
    }
}

@Composable
private fun TransitionReadyStrip(title: String?) {
    val scheme = LocalMaterialTheme.current
    // ⚡ Brush 只随 scheme 重建（此前混音期 10Hz 重组每 100ms 分配 2 个 Brush）
    val bgBrush = remember(scheme) {
        Brush.verticalGradient(
            listOf(
                scheme.surface.copy(alpha = 0.98f),
                scheme.surface.copy(alpha = 0.88f)
            )
        )
    }
    val borderBrush = remember(scheme) {
        Brush.horizontalGradient(
            listOf(
                scheme.primary.copy(alpha = 0.32f),
                scheme.tertiary.copy(alpha = 0.18f)
            )
        )
    }
    // ⚡ 呼吸动效：只有 alpha / scale 变化（graphicsLayer 读取，不触发重组）
    val breath = rememberInfiniteTransition(label = "TransitionReadyBreath")
    val breathScale by breath.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "TransitionReadyDotScale"
    )
    val breathAlpha by breath.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "TransitionReadyDotAlpha"
    )

    Row(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(20.dp)
            .clip(ReadyStripShape)
            .background(scheme.surface.copy(alpha = 0.92f))
            .border(1.dp, scheme.primary.copy(alpha = 0.10f), ReadyStripShape)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .graphicsLayer {
                    scaleX = breathScale
                    scaleY = breathScale
                    alpha = breathAlpha
                }
                .clip(CircleShape)
                .background(scheme.primary)
        )
        Text(
            text = if (title.isNullOrBlank()) {
                stringResource(R.string.transition_mix_ready_generic)
            } else {
                stringResource(R.string.transition_mix_ready_title, title)
            },
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(scheme.primary.copy(alpha = 0.12f))
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.transition_mix_ready_badge),
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.primary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StyleCapsule(smart: Boolean, label: String) {
    val scheme = LocalMaterialTheme.current
    // ⚡ Brush 只随 scheme 重建（此前混音期 10Hz 重组每 100ms 分配 2 个 Brush）
    val bgBrush = remember(scheme) {
        Brush.verticalGradient(
            listOf(
                scheme.surface.copy(alpha = 0.98f),
                scheme.surface.copy(alpha = 0.88f)
            )
        )
    }
    val borderBrush = remember(scheme) {
        Brush.horizontalGradient(
            listOf(
                scheme.primary.copy(alpha = 0.32f),
                scheme.tertiary.copy(alpha = 0.18f)
            )
        )
    }
    Box(
        modifier = Modifier
            .height(16.dp)
            .clip(CapsuleStyleShape)
            .background(
                if (smart) {
                    scheme.primary.copy(alpha = 0.12f)
                } else {
                    scheme.onSurface.copy(alpha = 0.06f)
                }
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (smart) stringResource(R.string.transition_mix_style_smart) else label,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = if (smart) scheme.primary else scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/**
 * 共用的过渡进度轨道（细胶囊）：
 * - 渐变填充 = primary → tertiary；
 * - 填充头部一个小光点（光晕 + 实心点）；
 * - 动画进度只在 draw 阶段读取，动画期间只重绘不重组。
 */
@Composable
internal fun TransitionProgressTrack(
    progress: Float,
    trackColor: Color,
    gradientStart: Color,
    gradientEnd: Color,
    modifier: Modifier = Modifier,
    trackHeight: Dp = FullTrackHeight,
    showHeadDot: Boolean = true,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 420, easing = LinearEasing),
        label = "TransitionProgress"
    )
    // ⚡ Brush 与颜色只在参数变化时重建，不随动画帧重建
    val gradientColors = remember(gradientStart, gradientEnd) {
        listOf(gradientStart, gradientEnd)
    }
    val headDotColor = remember(gradientEnd) { gradientEnd }

    // ⚡ drawWithCache：Brush 随 size 缓存，动画帧不再逐帧分配 horizontalGradient
    Spacer(
        modifier = modifier
            .height(trackHeight)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val fillBrush = Brush.horizontalGradient(
                    colors = gradientColors,
                    startX = 0f,
                    endX = w
                )
                onDrawBehind {
                    if (w <= 0f || h <= 0f) return@onDrawBehind
                    val radius = h / 2f
                    // 轨道底
                    drawRoundRect(
                        color = trackColor,
                        cornerRadius = CornerRadius(radius, radius)
                    )
                    val filled = (w * animatedProgress).coerceIn(0f, w)
                    if (filled > 0f) {
                        drawRoundRect(
                            brush = fillBrush,
                            size = Size(width = filled.coerceAtLeast(h), height = h),
                            cornerRadius = CornerRadius(radius, radius)
                        )
                    }
                    if (showHeadDot && filled > radius) {
                        val centerX = filled.coerceIn(radius, w - radius)
                        val center = Offset(centerX, h / 2f)
                        // 光晕 → 实心点
                        drawCircle(
                            color = headDotColor.copy(alpha = 0.22f),
                            radius = radius * 3.2f,
                            center = center
                        )
                        drawCircle(
                            color = headDotColor,
                            radius = radius * 1.5f,
                            center = center
                        )
                    }
                }
            }
    )
}
