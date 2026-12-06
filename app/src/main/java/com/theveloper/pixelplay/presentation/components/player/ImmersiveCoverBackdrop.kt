/*
 * 沉浸式封面背景（播放器主题 =「沉浸式封面」）。
 *
 * 参考播放器的 ambient 效果分层（自底向上）：
 *  ① 主题色底：primaryContainer 铺满；
 *  ② 模糊延伸层：同一张封面一次性预渲染 StackBlur（256px、每首歌仅一次，运行期零 GPU 模糊）；
 *  ③ 融合遮罩：主题色自上而下渐显；
 *  ④ 清晰封面层：从播放器真实封面所在矩形**等比放大**到上半屏，收起时再缩回封面位置。
 *
 * [contentFraction] 由播放/暂停动画驱动：1 = 完整展开（清晰层放大并铺满上半屏），
 * 0 = 缩回封面矩形并完全淡出。过渡使用缩放 + 淡入淡出，不做上下高度抽拉。
 */
package com.theveloper.pixelplay.presentation.components.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.theveloper.pixelplay.presentation.components.blur.BlurryBackdrop
import kotlin.math.roundToInt

@Composable
fun ImmersiveCoverBackdrop(
    albumArtUri: String?,
    scheme: ColorScheme,
    modifier: Modifier = Modifier,
    /** 清晰封面层的展开比例（1 = 放大铺满上半屏；0 = 缩回封面矩形；由播放/暂停动画驱动） */
    contentFraction: Float = 1f,
    /** 真实封面槽在窗口中的位置；用于让清晰层从封面位置放大 / 缩回封面 */
    coverBoundsInWindow: Rect? = null,
    /**
     * 底层已经在画「绚丽背景」（流体）时为 true：
     * 这时**不能**再铺不透明主题色底，融合遮罩也要收在半透明，
     * 否则沉浸式封面一展开就会把下面的绚丽流体整块盖成一层「取色背景」。
     */
    vibrantUnderlay: Boolean = false,
    /** Expressive 图形 ID：按它做异形 → 全屏的连续轮廓 Morph。 */
    expressiveCoverShapeId: String? = null,
    /** Apple Music 动态封面：命中时清晰层播视频而不是静态图 */
    canvasArtwork: com.theveloper.pixelplay.data.canvas.CanvasArtwork? = null,
    /** 动态封面是否播放（跟随播放/暂停） */
    canvasIsPlaying: () -> Boolean = { true }
) {
    val fraction = contentFraction.coerceIn(0f, 1f)
    var rootBoundsInWindow by remember { mutableStateOf(Rect.Zero) }

    BoxWithConstraints(
        modifier = modifier
            .clipToBounds()
            .onGloballyPositioned { rootBoundsInWindow = it.boundsInWindow() }
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val root = rootBoundsInWindow

        // 把封面窗口坐标转换成背景层局部坐标
        val coverRect = coverBoundsInWindow?.let { bounds ->
            if (root.width > 0f && root.height > 0f) {
                Rect(
                    left = bounds.left - root.left,
                    top = bounds.top - root.top,
                    right = bounds.right - root.left,
                    bottom = bounds.bottom - root.top
                )
            } else {
                null
            }
        } ?: run {
            // 首帧兜底：按屏幕宽度估算封面位置，避免从错误位置忽然跳变
            val fallbackSide = widthPx * 0.8f
            Rect(
                left = (widthPx - fallbackSide) / 2f,
                top = heightPx * 0.22f,
                right = (widthPx + fallbackSide) / 2f,
                bottom = heightPx * 0.22f + fallbackSide
            )
        }

        // 展开态覆盖上半屏（宽 × 52% 高）；收起时矩形插值到真实封面位置
        val expandedLeft = 0f
        val expandedTop = 0f
        val expandedRight = widthPx
        val expandedBottom = heightPx * 0.52f
        val targetLeft = mix(coverRect.left, expandedLeft, fraction)
        val targetTop = mix(coverRect.top, expandedTop, fraction)
        val targetRight = mix(coverRect.right, expandedRight, fraction)
        val targetBottom = mix(coverRect.bottom, expandedBottom, fraction)
        val targetWidth = (targetRight - targetLeft).coerceAtLeast(0f)
        val targetHeight = (targetBottom - targetTop).coerceAtLeast(0f)

        // ① 主题色底 —— 绚丽背景下必须让位，交给底层的流体
        if (!vibrantUnderlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.primaryContainer)
            )
        }

        if (albumArtUri.isNullOrBlank()) {
            // 无封面兜底：主题色 → 压暗主题色的纵向渐变（绚丽背景下同样让位）
            if (vibrantUnderlay) return@BoxWithConstraints
            val dark = Color(
                scheme.primaryContainer.red * 0.35f,
                scheme.primaryContainer.green * 0.35f,
                scheme.primaryContainer.blue * 0.35f
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(scheme.primaryContainer, dark)))
            )
            return@BoxWithConstraints
        }

        // ⚡ 仅亮色模式：沉浸背景 = 封面整张高斯模糊铺满，深色封面在亮色主题下
        //    会显得整屏发闷 —— 模糊层统一轻微提亮（乘 1.0 + 各通道加 26/255），
        //    只抬升阴影、不冲淡色彩。深色模式不做任何处理（保持原样）。
        val isDarkTheme = com.theveloper.pixelplay.ui.theme.LocalPixelPlayDarkTheme.current
        val blurColorFilter = remember(isDarkTheme) {
            if (isDarkTheme) null else android.graphics.LightingColorFilter(-1, 0x001A1A1A)
        }

        AnimatedContent(
            targetState = albumArtUri,
            transitionSpec = { fadeIn(tween(700)) togetherWith fadeOut(tween(450)) },
            label = "immersiveCoverBackdrop"
        ) { uri ->
            Box(modifier = Modifier.fillMaxSize()) {
                // ② 模糊延伸层（一次性预渲染；放大裁切避免露边）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.12f
                            scaleY = 1.12f
                        }
                ) {
                    BlurryBackdrop(
                        model = uri,
                        modifier = Modifier.fillMaxSize(),
                        radius = 25,
                        sampling = 2,
                        decodeSizePx = 256,
                        colorFilter = blurColorFilter
                    )
                }
                // ③ 融合遮罩：已移除。
                //    旧实现在 72% 高度处用 alpha=1.0 的 primaryContainer，等于把播放器
                //    下半屏整块盖成一层纯取色 —— 这正是「沉浸封面下面被叠了一层取色」的
                //    根源，也会把同时开启的绚丽背景压没。清晰封面层底部的溶解已由上面的
                //    DstIn 渐变完成，这里不需要任何主题色蒙层。
                // ⚡ 浅色模式可读性蒙层（仅浅色）：亮色主题的文字/控件是深色角色色，
                //    而封面模糊层常偏暗（深色照片 / 红绿色调），直接压字看不清。
                //    这里在模糊层之上、清晰封面层之下加白色纵向渐变 —— 下半屏逐步
                //    提亮到接近白色，标题/按钮/时间轴清晰可读；上半屏被清晰封面盖住，
                //    封面本身不会被洗白。深色模式完全不加（保持原样）。
                if (!isDarkTheme) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.00f to Color.White.copy(alpha = 0.06f),
                                    0.42f to Color.White.copy(alpha = 0.45f),
                                    0.60f to Color.White.copy(alpha = 0.80f),
                                    1.00f to Color.White.copy(alpha = 0.94f)
                                )
                            )
                    )
                }

                // ④ 清晰封面层：矩形随 fraction 从真实封面平滑放大到上半屏，收起时缩回封面。
                //    只改变绘制区域并使用 ContentScale.Crop，图片不会被拉伸变形；
                //    动画期间的重测量只持续 650ms，播放中不做任何逐帧布局。
                if (targetWidth > 0.5f && targetHeight > 0.5f) {
                    // ⚡ Morph 轮廓按 1/32 档位重建：morphingCoverShape 的 createOutline
                    //    每次调用都会新建 Morph + 测量路径（重计算），逐帧重建就是
                    //    Expressive 过渡「中间卡一下」的元凶（经典播放器无 morph，所以不卡）。
                    //    分档后整个动画最多重建 32 次，档间隔 ~20ms，轮廓变化肉眼平滑。
                    val morphFraction = (fraction * 32f).toInt() / 32f
                    val morphClip = remember(expressiveCoverShapeId, morphFraction) {
                        expressiveCoverShapeId?.let {
                            com.theveloper.pixelplay.presentation.components.ExpressiveShapes
                                .morphingCoverShape(it, morphFraction)
                        }
                    }
                    val context = LocalContext.current
                    val request = remember(uri) {
                        ImageRequest.Builder(context)
                            .data(uri)
                            .size(1024)
                            .build()
                    }
                    val targetWidthDp = with(density) { targetWidth.toDp() }
                    val targetHeightDp = with(density) { targetHeight.toDp() }

                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    targetLeft.roundToInt(),
                                    targetTop.roundToInt()
                                )
                            }
                            .size(targetWidthDp, targetHeightDp)
                            .then(
                                if (morphClip != null) Modifier.clip(morphClip)
                                else Modifier.clipToBounds()
                            )
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                // 底部溶解进模糊层，避免清晰区出现硬边
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.00f to Color.Black,
                                        0.70f to Color.Black,
                                        0.86f to Color.Black.copy(alpha = 0.55f),
                                        1.00f to Color.Transparent
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                    ) {
                        // ⚡ 动态封面优先：命中 Apple Music Canvas 时，沉浸清晰层
                        //    播放动态视频（跟随播放/暂停），而不是静态图 —— 否则
                        //    动态封面只在下面淡出的小封面槽里播、沉浸层看不到。
                        val canvas = canvasArtwork
                        if (canvas?.preferredAnimationUrl != null) {
                            com.theveloper.pixelplay.presentation.components.player.CanvasArtworkPlayer(
                                primaryUrl = canvas.animated,
                                fallbackUrl = canvas.videoUrl,
                                isPlaying = canvasIsPlaying(),
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AsyncImage(
                                model = request,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun mix(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction
