package com.theveloper.pixelplay.presentation.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.theveloper.pixelplay.ui.theme.PixelPlayerStatusBarStyle

/** How opaque a bar is that fills in over the first half of its collapse. */
internal val CollapsibleTopBarState.solidAlpha: Float
    get() = (collapseFraction * 2f).coerceIn(0f, 1f)

/**
 * Upstream collapsing top bar used by artist/album pages. Unlike the legacy local bar it:
 * - draws only at [containerAlpha] so the cover image stays visible while the header is open;
 * - hides the bar title until the floating hero title has docked ([titleAlpha]);
 * - hides the bar subtitle until the title has docked ([subtitleAlpha]).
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
    containerAlpha: () -> Float = { state.solidAlpha },
    titleAlpha: () -> Float = { 1f },
    subtitleAlpha: () -> Float = { 1f - state.collapseFraction },
    syncStatusBarWithContainer: Boolean = true,
    @Suppress("UNUSED_PARAMETER") marqueeCollapsedTitle: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    if (syncStatusBarWithContainer) {
        PixelPlayerStatusBarStyle(
            containerColor.copy(alpha = containerColor.alpha * containerAlpha())
                .compositeOver(colors.surface)
        )
    }

    // Read once the actions are laid out, so the collapsed title ends before them.
    var actionsWidthPx by remember { mutableIntStateOf(0) }
    val actionsEndPadding = with(LocalDensity.current) { actionsWidthPx.toDp() } + 8.dp

    Box(
        modifier = modifier
            .zIndex(5f)
            .fillMaxWidth()
            .drawBehind { drawRect(containerColor, alpha = containerAlpha()) }
    ) {
        ScrollsListBehind(state.lazyListState)
        Box(
            modifier = Modifier
                .collapsibleTopBarHeight(state)
                .fillMaxSize()
                .padding(LocalScreenSideMargins.current)
                .statusBarsPadding()
        ) {
            ExpressiveBackButton(
                onClick = onBackClick,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 12.dp, top = 4.dp)
                    .zIndex(1f)
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .onSizeChanged { actionsWidthPx = it.width }
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                actions()
            }

            ExpressiveTopBarContent(
                title = title,
                collapseFraction = state.collapseFraction,
                modifier = Modifier.fillMaxSize(),
                subtitle = subtitle,
                collapsedTitleStartPadding = 68.dp,
                expandedTitleStartPadding = expandedTitleStartPadding,
                collapsedTitleEndPadding = maxOf(collapsedTitleEndPadding, actionsEndPadding),
                expandedTitleEndPadding = expandedTitleEndPadding,
                containerHeightRange = expandedTitleHeight to 56.dp,
                collapsedTitleVerticalBias = 0f,
                titleStyle = titleStyle,
                titleFontSizeRange = titleFontSizeRange,
                maxLines = maxLines,
                collapsedSubtitleMaxLines = expandedSubtitleMaxLines,
                expandedSubtitleMaxLines = expandedSubtitleMaxLines,
                contentColor = colors.onSurface,
                subtitleColor = colors.onSurfaceVariant,
                fadeSubtitleOnCollapse = false,
                titleAlphaOverride = titleAlpha,
                subtitleAlphaOverride = subtitleAlpha
            )
        }
    }
}
