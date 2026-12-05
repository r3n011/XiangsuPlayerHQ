package com.theveloper.pixelplay.presentation.components.sheet

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider

/**
 * 弹出卡片（底部弹窗 / 居中对话框）的公共「外观」件。
 *
 * ⚠️ 背景模糊为什么不用 Haze：
 * `ModalBottomSheet` 和 `Dialog` 都跑在**独立的 Window** 里，而 Haze 只能采样同一个
 * Compose 窗口内的 `hazeSource`，跨窗口拿不到背后的画面。所以这里用系统提供的
 * `Window.setBackgroundBlurRadius`（Android 12 / API 31+），它是唯一能真正糊到
 * "弹窗背后那个窗口"的官方手段；低版本自动跳过（不糊，也不报错）。
 *
 * `disableBlurAllOver` 关闭时直接传 0 半径并把 FLAG_BLUR_BEHIND 清掉 —— 和歌词页、
 * 播放器背景那套「全局禁用模糊」保持同一个语义。
 */

/** 弹窗背后模糊的默认半径；和播放器/歌词那套（40dp 左右）视觉量级对齐。 */
val DefaultSheetBlurRadius: Dp = 24.dp

/**
 * 把这个 Composable 放在弹窗内容的最外层（`Dialog` / `ModalBottomSheet` 的 content 里），
 * 它会顺着 Compose 的 View 父链找到承载弹窗的那个 Window 并设置背景模糊。
 */
@Composable
fun DialogWindowBlurEffect(
    enabled: Boolean,
    radius: Dp = DefaultSheetBlurRadius,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    LaunchedEffect(enabled, radius, density) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@LaunchedEffect
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        runCatching {
            val radiusPx = if (enabled) with(density) { radius.roundToPx() } else 0
            // 真正的「弹窗背后内容」模糊；仅设 blurBehindRadius 在不少 ROM 上不会有可见效果。
            window.setBackgroundBlurRadius(radiusPx)
            val attrs = window.attributes
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attrs.blurBehindRadius = radiusPx
            } else {
                attrs.blurBehindRadius = 0
                window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            }
            window.attributes = attrs
        }
    }
}

/**
 * 弹窗卡片的「小小回弹」：入场时从 0.90 弹到 1.0（轻微过冲），同时淡入。
 * 只用 spring，退场不额外做动画（交给系统 dialog 自身的淡出），避免拖沓。
 */
@Composable
fun rememberCardBounceScale(from: Float = 0.90f): Animatable<Float, *> {
    val scale = remember { Animatable(from) }
    LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        )
    }
    return scale
}

/** 弹窗卡片的淡入透明度（和 [rememberCardBounceScale] 配套使用）。 */
@Composable
fun rememberCardBounceAlpha(): Animatable<Float, *> {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, androidx.compose.animation.core.tween(durationMillis = 120))
    }
    return alpha
}
