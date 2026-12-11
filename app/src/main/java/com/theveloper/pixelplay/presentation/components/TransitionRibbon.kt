package com.theveloper.pixelplay.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.service.transition.TransitionMixState

/**
 * 迷你播放条上方的过渡丝带 + 下方 18dp「下一首已就绪」状态条。
 *
 * 只展示真实状态：`mixing` 为 true 时显示 A → B 与实时进度，预载完成且未混音时
 * 显示就绪提示；两者都不满足时整块不占位（AnimatedVisibility 直接离场）。
 */
@Composable
fun TransitionRibbonHost(
    state: TransitionMixState,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = state.mixing,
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

@Composable
private fun TransitionRibbon(state: TransitionMixState) {
    val scheme = LocalMaterialTheme.current
    val styleLabel = state.style?.label ?: "MIX"
    val progress = state.progress.coerceIn(0f, 1f)

    Row(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surface.copy(alpha = 0.96f))
            .border(1.dp, scheme.primary.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = state.fromTitle,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 82.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(3.dp)
                .clip(CircleShape)
                .background(scheme.onSurface.copy(alpha = 0.10f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(scheme.primary.copy(alpha = 0.75f), scheme.tertiary)
                        )
                    ),
            )
        }
        Text(
            text = state.toTitle,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 82.dp),
        )
        StyleCapsule(state.smart, styleLabel)
    }
}

@Composable
private fun TransitionReadyStrip(title: String?) {
    val scheme = LocalMaterialTheme.current
    Row(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(18.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(scheme.surface.copy(alpha = 0.90f))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(6.dp)
                .height(6.dp)
                .clip(CircleShape)
                .background(scheme.primary),
        )
        Text(
            text = if (title.isNullOrBlank()) {
                stringResource(R.string.transition_mix_ready_generic)
            } else {
                stringResource(R.string.transition_mix_ready_title, title ?: "")
            },
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = stringResource(R.string.transition_mix_ready_badge),
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.primary,
        )
    }
}

@Composable
private fun StyleCapsule(smart: Boolean, label: String) {
    val scheme = LocalMaterialTheme.current
    Box(
        modifier = Modifier
            .height(18.dp)
            .clip(RoundedCornerShape(9.dp))
            .then(
                if (smart) {
                    Modifier.background(
                        Brush.horizontalGradient(listOf(scheme.primary, scheme.tertiary))
                    )
                } else {
                    Modifier.background(scheme.primary.copy(alpha = 0.14f))
                }
            )
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (smart) stringResource(R.string.transition_mix_style_smart) else label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (smart) scheme.onPrimary else scheme.primary,
            maxLines = 1,
        )
    }
}
