package com.theveloper.pixelplay.presentation.bit

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Spatial spring：位移/容器展开带轻回弹。 */
val BitSpatialSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 360f)
val BitSpatialDpSpring = spring<Dp>(dampingRatio = 0.72f, stiffness = 360f)

/** Effects spring：透明度/颜色无回弹。 */
val BitEffectsSpring = spring<Float>(dampingRatio = 1f, stiffness = 420f)

/**
 * 全屏 Bit 聊天页的纯 M3E 色彩令牌。
 * 深色严格采用设计规范的翡翠色阶；浅色跟随 MaterialTheme（含 Material You 动态取色）。
 */
@Composable
fun rememberBitChatVisuals(): BitVisualTokens {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    if (!isDark) {
        return BitVisualTokens(
            isDark = false,
            pageBackground = scheme.background,
            cardBackground = scheme.surfaceContainerLow,
            cardElevated = scheme.surfaceContainerHigh,
            textPrimary = scheme.onSurface,
            textSecondary = scheme.onSurfaceVariant,
            textDisabled = scheme.onSurfaceVariant.copy(alpha = 0.55f),
            stroke = Color.Transparent,
            divider = Color.Transparent,
            accent = scheme.primary,
            accentText = scheme.primary,
            onAccent = scheme.onPrimary,
            success = scheme.primary,
            warning = scheme.tertiary,
            error = scheme.error,
            scrim = Color.Black.copy(alpha = 0.55f),
            hudSurface = scheme.surfaceContainerLow,
            hudText = scheme.onSurface,
            hudTextSecondary = scheme.onSurfaceVariant,
            accentGradient = listOf(scheme.primary, scheme.primary),
            accentDeep = scheme.secondaryContainer,
            ringBase = scheme.surfaceContainerHigh,
            ringHighlight = scheme.primary,
            orbHighlight = scheme.primaryContainer,
        )
    }
    return BitVisualTokens(
        isDark = true,
        pageBackground = Color(0xFF121213),
        cardBackground = Color(0xFF1B1B1D),
        cardElevated = Color(0xFF242427),
        textPrimary = Color(0xFFE8ECEA),
        textSecondary = Color(0xFF9898A2),
        textDisabled = Color(0xFF5F6068),
        stroke = Color.Transparent,
        divider = Color.Transparent,
        accent = Color(0xFF7CEBC6),
        accentText = Color(0xFF7CEBC6),
        onAccent = Color(0xFF073125),
        success = Color(0xFFA6E3C8),
        warning = Color(0xFFFFD18A),
        error = Color(0xFFFF8A8A),
        scrim = Color.Black.copy(alpha = 0.62f),
        hudSurface = Color(0xFF162621),
        hudText = Color(0xFFD9FFF1),
        hudTextSecondary = Color(0xFF9898A2),
        accentGradient = listOf(Color(0xFF7CEBC6), Color(0xFF7CEBC6)),
        accentDeep = Color(0xFF213B33),
        ringBase = Color(0xFF162621),
        ringHighlight = Color(0xFF7CEBC6),
        orbHighlight = Color(0xFFD9FFF1),
    )
}

@Composable
fun BitChatTheme(content: @Composable () -> Unit) {
    val visuals = rememberBitChatVisuals()
    CompositionLocalProvider(LocalBitVisuals provides visuals, content = content)
}

/** 圆形按钮：按下时圆角从全圆瞬态收缩到 12dp，并轻微压缩。 */
@Composable
fun BitPressCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 38.dp,
    containerColor: Color = Color.Transparent,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) 12.dp else size / 2,
        animationSpec = BitSpatialDpSpring,
        label = "bitCircleCorner",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = BitSpatialSpring,
        label = "bitCircleScale",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
            .background(containerColor)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** 胶囊按钮：按下时圆角从全圆收缩到 10dp。 */
@Composable
fun BitPressPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp),
    restCorner: Dp = 20.dp,
    pressedCorner: Dp = 10.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed) pressedCorner else restCorner,
        animationSpec = BitSpatialDpSpring,
        label = "bitPillCorner",
    )
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
            .background(containerColor)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
