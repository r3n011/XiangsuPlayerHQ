package com.theveloper.pixelplay.presentation.components

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/** How opaque a bar is that fills in over the first half of its collapse. */
internal val CollapsibleTopBarState.solidAlpha: Float
    get() = (collapseFraction * 2f).coerceIn(0f, 1f)

/**
 * Upstream-signature overload for the collapsing top bar, backed by the local
 * [CollapsibleCommonTopBar] implementation so both upstream and local screens share one bar.
 */
@Composable
fun CollapsibleCommonTopBar(
    title: String,
    state: CollapsibleTopBarState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    expandedTitleStartPadding: Dp = 20.dp,
    collapsedTitleEndPadding: Dp = 24.dp,
    expandedTitleEndPadding: Dp = 24.dp,
    expandedTitleHeight: Dp = 88.dp,
    titleStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    titleFontSizeRange: Pair<TextUnit, TextUnit> = titleStyle.fontSize * 1.2f to titleStyle.fontSize * 0.8f,
    maxLines: Int = 2,
    collapsedMaxLines: Int = 1,
    expandedSubtitleMaxLines: Int = 1,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    @Suppress("UNUSED_PARAMETER") containerAlpha: () -> Float = { state.solidAlpha },
    @Suppress("UNUSED_PARAMETER") titleAlpha: () -> Float = { 1f },
    @Suppress("UNUSED_PARAMETER") subtitleAlpha: () -> Float = { 1f - state.collapseFraction },
    syncStatusBarWithContainer: Boolean = true,
    @Suppress("UNUSED_PARAMETER") marqueeCollapsedTitle: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val density = LocalDensity.current
    val headerHeight = with(density) { (state.heightPx / density.density).dp }
    CollapsibleCommonTopBar(
        title = title,
        collapseFraction = state.collapseFraction,
        headerHeight = headerHeight,
        onBackClick = onBackClick,
        modifier = modifier,
        subtitle = subtitle,
        expandedTitleStartPadding = expandedTitleStartPadding,
        collapsedTitleEndPadding = collapsedTitleEndPadding,
        expandedTitleEndPadding = expandedTitleEndPadding,
        titleStyle = titleStyle,
        titleFontSizeRange = titleFontSizeRange,
        maxLines = maxLines,
        expandedSubtitleMaxLines = expandedSubtitleMaxLines,
        containerColor = containerColor,
        syncStatusBarWithContainer = syncStatusBarWithContainer,
        actions = actions
    )
}
