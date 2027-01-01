package com.theveloper.pixelplay.presentation.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.theveloper.pixelplay.ui.theme.LocalShowScrollbar
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private data class ScrollMetrics(
    val progress: Float,
    val totalItemsCount: Int,
    val maxScrollIndex: Int,
    val scrollableHeight: Float
)

private data class VisibleGridLineMetrics(
    val index: Int,
    val offsetPx: Int,
    val sizePx: Int
)

private fun estimateListFallbackStridePx(
    visibleItems: List<LazyListItemInfo>,
    spacingPx: Int
): Float {
    val strideSamples = visibleItems
        .zipWithNext()
        .mapNotNull { (current, next) ->
            (next.offset - current.offset)
                .takeIf { next.index == current.index + 1 && it > 0 }
                ?.toFloat()
        }

    return medianOrNull(strideSamples)
        ?: medianOrNull(visibleItems.map { it.size.toFloat() + spacingPx })
        ?: 1f
}

private fun observeListLayoutMetrics(
    layoutInfo: LazyListLayoutInfo,
    tracker: AxisObservationTracker
) {
    tracker.resetIfNeeded(
        totalItemsCount = layoutInfo.totalItemsCount,
        spacingPx = layoutInfo.mainAxisItemSpacing
    )

    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return

    tracker.observeRepresentativeSample(
        strideSamplePx = estimateListFallbackStridePx(
            visibleItems = visibleItems,
            spacingPx = layoutInfo.mainAxisItemSpacing
        ),
        itemSizeSamplePx = medianOrNull(visibleItems.map { it.size.toFloat() })
    )

    visibleItems.forEach { item ->
        tracker.observeItemSize(index = item.index, sizePx = item.size.toFloat())
    }

    visibleItems
        .zipWithNext()
        .forEach { (current, next) ->
            if (next.index == current.index + 1) {
                tracker.observeStride(
                    index = current.index,
                    stridePx = (next.offset - current.offset).toFloat()
                )
            }
        }

    val lastVisibleItem = visibleItems.last()
    if (lastVisibleItem.index < layoutInfo.totalItemsCount - 1) {
        tracker.observeStride(
            index = lastVisibleItem.index,
            stridePx = (lastVisibleItem.size + layoutInfo.mainAxisItemSpacing).toFloat()
        )
    }
}

private fun buildVisibleGridLines(layoutInfo: LazyGridLayoutInfo): List<VisibleGridLineMetrics> {
    val isVertical =
        layoutInfo.orientation == androidx.compose.foundation.gestures.Orientation.Vertical
    val groupedLines = linkedMapOf<Int, MutableList<LazyGridItemInfo>>()

    layoutInfo.visibleItemsInfo.forEach { item ->
        val lineIndex = if (isVertical) item.row else item.column
        if (lineIndex >= 0) {
            groupedLines.getOrPut(lineIndex) { mutableListOf() }.add(item)
        }
    }

    return groupedLines
        .entries
        .map { (lineIndex, itemsInLine) ->
            VisibleGridLineMetrics(
                index = lineIndex,
                offsetPx = itemsInLine.minOf { if (isVertical) it.offset.y else it.offset.x },
                sizePx = itemsInLine.maxOf { if (isVertical) it.size.height else it.size.width }
            )
        }
        .sortedBy { it.index }
}

private fun estimateGridFallbackStridePx(
    visibleLines: List<VisibleGridLineMetrics>,
    spacingPx: Int
): Float {
    val strideSamples = visibleLines
        .zipWithNext()
        .mapNotNull { (current, next) ->
            (next.offsetPx - current.offsetPx)
                .takeIf { next.index == current.index + 1 && it > 0 }
                ?.toFloat()
        }

    return medianOrNull(strideSamples)
        ?: medianOrNull(visibleLines.map { it.sizePx.toFloat() + spacingPx })
        ?: 1f
}

private fun observeGridLayoutMetrics(
    layoutInfo: LazyGridLayoutInfo,
    tracker: AxisObservationTracker
): List<VisibleGridLineMetrics> {
    tracker.resetIfNeeded(
        totalItemsCount = layoutInfo.totalItemsCount,
        spacingPx = layoutInfo.mainAxisItemSpacing
    )

    val visibleLines = buildVisibleGridLines(layoutInfo)
    if (visibleLines.isEmpty()) return visibleLines

    tracker.observeRepresentativeSample(
        strideSamplePx = estimateGridFallbackStridePx(
            visibleLines = visibleLines,
            spacingPx = layoutInfo.mainAxisItemSpacing
        ),
        itemSizeSamplePx = medianOrNull(visibleLines.map { it.sizePx.toFloat() })
    )

    visibleLines.forEach { line ->
        tracker.observeItemSize(index = line.index, sizePx = line.sizePx.toFloat())
    }

    visibleLines
        .zipWithNext()
        .forEach { (current, next) ->
            if (next.index == current.index + 1) {
                tracker.observeStride(
                    index = current.index,
                    stridePx = (next.offsetPx - current.offsetPx).toFloat()
                )
            }
        }

    val totalLines = ((layoutInfo.totalItemsCount + layoutInfo.maxSpan - 1) / layoutInfo.maxSpan)
        .coerceAtLeast(1)
    val lastVisibleLine = visibleLines.last()
    if (lastVisibleLine.index < totalLines - 1) {
        tracker.observeStride(
            index = lastVisibleLine.index,
            stridePx = (lastVisibleLine.sizePx + layoutInfo.mainAxisItemSpacing).toFloat()
        )
    }

    return visibleLines
}

data class QuickJumpTarget(val label: String, val itemIndex: Int)

private fun buildQuickJumpTargets(
    totalItemsCount: Int,
    labelProvider: (Int) -> String?
): List<QuickJumpTarget> {
    if (totalItemsCount <= 0) return emptyList()
    val targets = ArrayList<QuickJumpTarget>()
    val seen = HashSet<String>()
    val limit = minOf(totalItemsCount, 20_000)
    for (i in 0 until limit) {
        val label = runCatching { labelProvider(i) }.getOrNull()?.trim().orEmpty()
        if (label.isNotEmpty() && seen.add(label)) {
            targets.add(QuickJumpTarget(label, i))
        }
    }
    return targets
}

private fun quickJumpPanelHeight(count: Int, maxHeight: Dp): Dp {
    val desired = Dp((26f * count.coerceAtLeast(1)).coerceIn(140f, 560f))
    val cap = (maxHeight - Dp(24f)).coerceAtLeast(Dp(120f))
    return desired.coerceAtMost(cap)
}

/** Less than the height of any row [rememberScrollbarInset] is used with. */
private val ScrollbarInsetRowHeight = 48.dp

/**
 * More columns than any window gives the adaptive grids of playlists and folders. Dividing by it
 * gives the least number of lines [rememberScrollbarInset] can count on.
 */
internal const val AdaptiveGridMaxColumns = 20

/**
 * Room at the end of a list for [ExpressiveScrollBar]. The bar only exists once the list can scroll,
 * which is known a frame after the first layout. With so many rows that they cannot fit the window
 * the room is there from the first frame; otherwise the rows slide when it turns out to be needed.
 *
 * @param rowCount the lines of a grid, or fewer when their number isn't known yet.
 */
@Composable
fun rememberScrollbarInset(
    listState: ScrollableState,
    rowCount: Int,
    shown: Dp,
    hidden: Dp = 0.dp
): PaddingValues {
    val canScroll by remember(listState) {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    val cannotFit = ScrollbarInsetRowHeight * rowCount > LocalWindowInfo.current.containerDpSize.height
    val inset = animateDpAsState(
        targetValue = if (LocalShowScrollbar.current && (cannotFit || canScroll)) shown else hidden,
        label = "scrollbarInset"
    )
    return remember(inset) { DeferredPaddingValues(end = { inset.value }) }
}

@Composable
fun ExpressiveScrollBar(
    modifier: Modifier = Modifier,
    listState: LazyListState? = null,
    gridState: LazyGridState? = null,
    minHeight: Dp = 48.dp,
    thickness: Dp = 8.dp,
    indicatorExpandedWidth: Dp = 24.dp,
    indicatorExpandedWidthBoost: Dp = 4.dp,
    indicatorRightCornerRadius: Dp = 6.dp,
    paddingEnd: Dp = 4.dp,
    trackGap: Dp = 8.dp,
    dragLabelProvider: ((Int) -> String?)? = null,
    /** 长按滑块时显示的首字快速跳转索引（默认从 dragLabelProvider 推导拼音首字母） */
    quickJumpLabelProvider: ((Int) -> String?)? = null,
    dragLabelSize: Dp = 40.dp,
    dragLabelGap: Dp = 10.dp
) {
    if (!LocalShowScrollbar.current) return

    val canScrollForward by remember(listState, gridState) { derivedStateOf { listState?.canScrollForward ?: gridState?.canScrollForward ?: false } }
    val canScrollBackward by remember(listState, gridState) { derivedStateOf { listState?.canScrollBackward ?: gridState?.canScrollBackward ?: false } }
    val canScroll = canScrollForward || canScrollBackward

    val resolvedQuickJumpLabelProvider: ((Int) -> String?)? = remember(quickJumpLabelProvider, dragLabelProvider) {
        quickJumpLabelProvider ?: dragLabelProvider?.let { provider ->
            { index: Int -> fastScrollInitial(provider(index)) }
        }
    }

    val listMetricsTracker = remember(listState) { AxisObservationTracker() }
    val gridMetricsTracker = remember(gridState) { AxisObservationTracker() }
    val expandedIndicatorWidth = (indicatorExpandedWidth + indicatorExpandedWidthBoost).coerceAtLeast(thickness)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(if (canScroll) expandedIndicatorWidth + paddingEnd else 0.dp)
    ) {
        if (!canScroll) return@BoxWithConstraints

        var isPressed by remember(listState, gridState) { mutableStateOf(false) }
        var isDragging by remember(listState, gridState) { mutableStateOf(false) }
        var dragProgress by remember(listState, gridState) { mutableFloatStateOf(-1f) }
        var pendingScrollIndex by remember(listState, gridState) { mutableIntStateOf(-1) }
        var retainedDragLabel by remember(listState, gridState) { mutableStateOf<String?>(null) }
        var quickJumpActive by remember(listState, gridState) { mutableStateOf(false) }
        var quickJumpTargets by remember(listState, gridState) { mutableStateOf<List<QuickJumpTarget>>(emptyList()) }
        var quickJumpSelected by remember(listState, gridState) { mutableIntStateOf(-1) }
        val quickJumpHaptics = LocalHapticFeedback.current
        val displayedProgress = remember(listState, gridState) { Animatable(0f) }

        val primaryColor = MaterialTheme.colorScheme.primary
        val surfaceVariantColor = MaterialTheme.colorScheme.secondaryContainer
        val innerIcon = Icons.Rounded.UnfoldMore
        val indicatorRightCornerRadiusPx = with(LocalDensity.current) { indicatorRightCornerRadius.toPx() }

        val isInteracting = isPressed || isDragging
        
        val animatedWidth by animateDpAsState(
            targetValue = if (isInteracting) expandedIndicatorWidth else thickness,
            animationSpec = tween(durationMillis = 200),
            label = "WidthAnimation"
        )
        
        val iconAlpha by animateFloatAsState(
            targetValue = if (isInteracting) 1f else 0f,
            animationSpec = tween(durationMillis = 200),
            label = "IconAlpha"
        )
        val density = LocalDensity.current
        val constraintsMaxWidth = maxWidth
        val constraintsMaxHeight = maxHeight

        fun getScrollStats(): ScrollMetrics {
            val totalItemsCount: Int
            val currentScrollPx: Float
            val totalScrollableContentPx: Float
            val approximateMaxScrollIndex: Int

            if (listState != null) {
                val layoutInfo = listState.layoutInfo
                val visibleItems = layoutInfo.visibleItemsInfo
                totalItemsCount = layoutInfo.totalItemsCount

                if (visibleItems.isEmpty()) {
                    return ScrollMetrics(
                        progress = 0f,
                        totalItemsCount = totalItemsCount,
                        maxScrollIndex = 1,
                        scrollableHeight = 1f
                    )
                }

                observeListLayoutMetrics(layoutInfo, listMetricsTracker)

                val viewportHeightPx =
                    (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
                        .coerceAtLeast(1f)
                val itemStridePx = listMetricsTracker.representativeStridePx(
                    fallbackStridePx = estimateListFallbackStridePx(
                        visibleItems = visibleItems,
                        spacingPx = layoutInfo.mainAxisItemSpacing
                    )
                )
                val representativeItemSizePx = listMetricsTracker.representativeItemSizePx(
                    fallbackItemSizePx = medianOrNull(visibleItems.map { it.size.toFloat() }) ?: 1f
                )
                val estimatedVisibleItems = (viewportHeightPx / itemStridePx).coerceAtLeast(1f)
                val lastItemIndex = (totalItemsCount - 1).coerceAtLeast(0)

                currentScrollPx = (
                    listMetricsTracker.distanceBeforeIndex(
                        index = listState.firstVisibleItemIndex,
                        representativeStridePx = itemStridePx
                    ) + listState.firstVisibleItemScrollOffset
                    ).coerceAtLeast(0f)
                totalScrollableContentPx = (
                    layoutInfo.beforeContentPadding +
                        layoutInfo.afterContentPadding
                    ).toFloat()
                    .plus(
                        listMetricsTracker.distanceBeforeIndex(
                            index = lastItemIndex,
                            representativeStridePx = itemStridePx
                        ) + listMetricsTracker.itemSizePx(
                            index = lastItemIndex,
                            representativeItemSizePx = representativeItemSizePx
                        ) - viewportHeightPx
                    )
                    .coerceAtLeast(1f)
                approximateMaxScrollIndex =
                    (totalItemsCount - estimatedVisibleItems).toInt().coerceAtLeast(1)
            } else if (gridState != null) {
                val layoutInfo = gridState.layoutInfo
                totalItemsCount = layoutInfo.totalItemsCount

                val visibleLines = observeGridLayoutMetrics(layoutInfo, gridMetricsTracker)
                val viewportHeightPx =
                    (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
                        .coerceAtLeast(1f)
                val itemsPerRow = layoutInfo.maxSpan.coerceAtLeast(1)
                val totalRows = ((totalItemsCount + itemsPerRow - 1) / itemsPerRow).coerceAtLeast(1)
                val rowStridePx = gridMetricsTracker.representativeStridePx(
                    fallbackStridePx = estimateGridFallbackStridePx(
                        visibleLines = visibleLines,
                        spacingPx = layoutInfo.mainAxisItemSpacing
                    )
                )
                val representativeRowSizePx = gridMetricsTracker.representativeItemSizePx(
                    fallbackItemSizePx = medianOrNull(visibleLines.map { it.sizePx.toFloat() }) ?: 1f
                )
                val estimatedVisibleRows = (viewportHeightPx / rowStridePx).coerceAtLeast(1f)
                val currentRow = visibleLines.firstOrNull()?.index ?: 0
                val lastRowIndex = (totalRows - 1).coerceAtLeast(0)

                currentScrollPx = (
                    gridMetricsTracker.distanceBeforeIndex(
                        index = currentRow,
                        representativeStridePx = rowStridePx
                    ) + gridState.firstVisibleItemScrollOffset
                    ).coerceAtLeast(0f)
                totalScrollableContentPx = (
                    layoutInfo.beforeContentPadding +
                        layoutInfo.afterContentPadding
                    ).toFloat()
                    .plus(
                        gridMetricsTracker.distanceBeforeIndex(
                            index = lastRowIndex,
                            representativeStridePx = rowStridePx
                        ) + gridMetricsTracker.itemSizePx(
                            index = lastRowIndex,
                            representativeItemSizePx = representativeRowSizePx
                        ) - viewportHeightPx
                    )
                    .coerceAtLeast(1f)
                approximateMaxScrollIndex =
                    (((totalRows - estimatedVisibleRows).toInt().coerceAtLeast(1)) * itemsPerRow)
                        .coerceAtMost((totalItemsCount - 1).coerceAtLeast(1))
            } else {
                return ScrollMetrics(
                    progress = 0f,
                    totalItemsCount = 0,
                    maxScrollIndex = 1,
                    scrollableHeight = 1f
                )
            }

            if (totalItemsCount == 0) {
                return ScrollMetrics(
                    progress = 0f,
                    totalItemsCount = 0,
                    maxScrollIndex = 1,
                    scrollableHeight = 1f
                )
            }

            val forward = listState?.canScrollForward ?: gridState?.canScrollForward ?: false
            val backward = listState?.canScrollBackward ?: gridState?.canScrollBackward ?: false

            val boundedScrollPx = currentScrollPx.coerceIn(0f, totalScrollableContentPx)
            val realProgress = if (!forward && totalItemsCount > 0) {
                1f
            } else if (!backward) {
                0f
            } else {
                (boundedScrollPx / totalScrollableContentPx).coerceIn(0f, 0.999f)
            }

            val availableHeight = with(density) { constraintsMaxHeight.toPx() }
            val handleHeightPx = with(density) { minHeight.toPx() }
            val scrollableHeight = (availableHeight - handleHeightPx).coerceAtLeast(1f)

            return ScrollMetrics(
                progress = realProgress,
                totalItemsCount = totalItemsCount,
                maxScrollIndex = approximateMaxScrollIndex,
                scrollableHeight = scrollableHeight
            )
        }

        fun updateProgressFromTouch(touchY: Float, grabOffset: Float) {
            val stats = getScrollStats()
            val scrollableHeight = stats.scrollableHeight

            val targetHandleTop = touchY - grabOffset
            val newProgress = (targetHandleTop / scrollableHeight).coerceIn(0f, 1f)

            dragProgress = newProgress
            pendingScrollIndex = resolveDragTargetIndex(
                progress = newProgress,
                maxScrollIndex = stats.maxScrollIndex,
                totalItemsCount = stats.totalItemsCount
            )
        }

        fun selectQuickJumpAt(y: Float) {
            val targets = quickJumpTargets
            if (targets.isEmpty()) return
            val panelHeightPx = with(density) { quickJumpPanelHeight(targets.size, constraintsMaxHeight).toPx() }
                .coerceAtLeast(1f)
            val top = (with(density) { constraintsMaxHeight.toPx() } - panelHeightPx) / 2f
            val ratio = ((y - top) / panelHeightPx).coerceIn(0f, 0.9999f)
            val index = (ratio * targets.size).toInt().coerceIn(0, targets.size - 1)
            if (index != quickJumpSelected) {
                quickJumpSelected = index
                pendingScrollIndex = targets[index].itemIndex
                runCatching { quickJumpHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            }
        }

        LaunchedEffect(listState, gridState) {
            snapshotFlow { pendingScrollIndex }
                .distinctUntilChanged()
                .collectLatest { index ->
                    if (index >= 0) {
                        listState?.scrollToItem(index)
                        gridState?.scrollToItem(index)
                    }
                }
        }

        LaunchedEffect(listState, gridState, constraintsMaxHeight, minHeight, isDragging) {
            if (isDragging) return@LaunchedEffect

            // 直接跟随：每次布局/滚动状态变化都立即把指示器吸附到目标进度。
            // 不使用 distinctUntilChanged + animateTo 的平滑跳转，避免在快速/连续滚动时
            // 出现右侧进度条“卡住不跟随”的问题（动画竞态导致状态同步中断/被丢弃）
            snapshotFlow { getScrollStats() }
                .collect { stats ->
                    displayedProgress.snapTo(stats.progress)
                }
        }

        LaunchedEffect(isDragging, dragProgress) {
            if (isDragging && dragProgress >= 0f) {
                displayedProgress.snapTo(dragProgress)
            }
        }

        val dragLabelTargetIndex = when {
            pendingScrollIndex >= 0 -> pendingScrollIndex
            listState != null -> listState.firstVisibleItemIndex
            gridState != null -> gridState.firstVisibleItemIndex
            else -> -1
        }
        val activeDragLabel =
            if (isDragging && dragLabelProvider != null && dragLabelTargetIndex >= 0) {
                dragLabelProvider(dragLabelTargetIndex)
            } else {
                null
            }
        val showDragLabel = isDragging && !activeDragLabel.isNullOrBlank()

        LaunchedEffect(activeDragLabel) {
            if (!activeDragLabel.isNullOrBlank()) {
                retainedDragLabel = activeDragLabel
            }
        }

        val dragLabelAlpha by animateFloatAsState(
            targetValue = if (showDragLabel) 1f else 0f,
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            label = "DragLabelAlpha"
        )
        val dragLabelScale by animateFloatAsState(
            targetValue = if (showDragLabel) 1f else 0.82f,
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            label = "DragLabelScale"
        )
        val dragLabelSlide by animateDpAsState(
            targetValue = if (showDragLabel) 0.dp else 8.dp,
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            label = "DragLabelSlide"
        )

        val indicatorPath = remember { Path() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isPressed = true
                            try {
                                awaitRelease()
                            } finally {
                                isPressed = false
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    var grabOffset = 0f

                    detectDragGestures(
                        onDragStart = { offset ->
                            if (quickJumpActive) return@detectDragGestures
                            isDragging = true

                            val stats = getScrollStats()
                            val scrollableHeight = stats.scrollableHeight
                            val handleHeightPx = with(density) { minHeight.toPx() }

                            val visualProgress = displayedProgress.value
                            val handleY = visualProgress * scrollableHeight

                            val isTouchOnHandle = offset.y >= handleY && offset.y <= (handleY + handleHeightPx)

                            if (isTouchOnHandle) {
                                grabOffset = offset.y - handleY
                                dragProgress = visualProgress
                                pendingScrollIndex =
                                    listState?.firstVisibleItemIndex
                                        ?: gridState?.firstVisibleItemIndex
                                        ?: 0
                            } else {
                                grabOffset = handleHeightPx / 2f
                                updateProgressFromTouch(offset.y, grabOffset)
                            }
                        },
                        onDragEnd = {
                            isDragging = false
                            dragProgress = -1f
                            pendingScrollIndex = -1
                        },
                        onDragCancel = {
                            isDragging = false
                            dragProgress = -1f
                            pendingScrollIndex = -1
                        },
                        onDrag = { change, _ ->
                            if (!quickJumpActive) {
                                change.consume()
                                updateProgressFromTouch(change.position.y, grabOffset)
                            }
                        }
                    )
                }
                .pointerInput(resolvedQuickJumpLabelProvider, listState, gridState) {
                    if (resolvedQuickJumpLabelProvider == null) return@pointerInput
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset ->
                            val stats = getScrollStats()
                            val handleY = displayedProgress.value * stats.scrollableHeight
                            val handleHeightPx = with(density) { minHeight.toPx() }
                            if (offset.y >= handleY && offset.y <= handleY + handleHeightPx * 1.35f) {
                                val total = listState?.layoutInfo?.totalItemsCount
                                    ?: gridState?.layoutInfo?.totalItemsCount
                                    ?: 0
                                val targets = buildQuickJumpTargets(total, resolvedQuickJumpLabelProvider)
                                if (targets.isNotEmpty()) {
                                    quickJumpTargets = targets
                                    quickJumpSelected = -1
                                    quickJumpActive = true
                                    isDragging = false
                                    selectQuickJumpAt(offset.y)
                                }
                            }
                        },
                        onDrag = { change, _ ->
                            if (quickJumpActive) {
                                change.consume()
                                selectQuickJumpAt(change.position.y)
                            }
                        },
                        onDragEnd = {
                            quickJumpActive = false
                            quickJumpSelected = -1
                        },
                        onDragCancel = {
                            quickJumpActive = false
                            quickJumpSelected = -1
                        }
                    )
                }
        ) {
            val rightAnchorX = with(density) { (constraintsMaxWidth - paddingEnd).toPx() }
            val trackX = rightAnchorX - with(density) { thickness.toPx() / 2 }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val stats = getScrollStats()
                val scrollableHeight = stats.scrollableHeight

                val visualProgress = displayedProgress.value
                val displayProgress = if (isDragging && dragProgress >= 0f) dragProgress else visualProgress
                val handleY = displayProgress * scrollableHeight
                val handleHeightPx = minHeight.toPx()

                val trackStrokeWidth = thickness.toPx()
                val indicatorWidthPx = animatedWidth.toPx()
                val gapPx = trackGap.toPx()
                val indicatorLeftCornerRadius = indicatorWidthPx / 2f
                val maxAllowedRightCornerRadius = minOf(indicatorWidthPx / 2f, handleHeightPx / 2f)
                val resolvedRightCornerRadius = indicatorRightCornerRadiusPx
                    .coerceIn(0f, maxAllowedRightCornerRadius)

                val currentIndicatorX = rightAnchorX - indicatorWidthPx

                if (handleY > gapPx) {
                    drawLine(
                        color = surfaceVariantColor,
                        start = Offset(trackX, 0f),
                        end = Offset(trackX, handleY - gapPx),
                        strokeWidth = trackStrokeWidth,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                }

                if (handleY + handleHeightPx + gapPx < size.height) {
                    drawLine(
                        color = surfaceVariantColor,
                        start = Offset(trackX, handleY + handleHeightPx + gapPx),
                        end = Offset(trackX, size.height),
                        strokeWidth = trackStrokeWidth,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                }

                indicatorPath.reset()
                indicatorPath.addRoundRect(
                    RoundRect(
                        rect = Rect(
                            offset = Offset(currentIndicatorX, handleY),
                            size = Size(indicatorWidthPx, handleHeightPx)
                        ),
                        topLeft = CornerRadius(indicatorLeftCornerRadius, indicatorLeftCornerRadius),
                        topRight = CornerRadius(resolvedRightCornerRadius, resolvedRightCornerRadius),
                        bottomRight = CornerRadius(resolvedRightCornerRadius, resolvedRightCornerRadius),
                        bottomLeft = CornerRadius(indicatorLeftCornerRadius, indicatorLeftCornerRadius)
                    )
                )
                drawPath(
                    path = indicatorPath,
                    color = primaryColor
                )
            }
            
            if (iconAlpha > 0f) {
               Box(
                   modifier = Modifier
                       .offset {
                           val stats = getScrollStats()
                           val scrollableHeight = stats.scrollableHeight
                           val visualProgress = displayedProgress.value
                           val displayProgress = if (isDragging && dragProgress >= 0f) dragProgress else visualProgress
                           val handleY = displayProgress * scrollableHeight
                           val handleHeightPx = with(density) { minHeight.toPx() }
                           
                           val iconSizePx = with(density) { 24.dp.toPx() }
                           val paddingEndPx = with(density) { paddingEnd.toPx() }
                           val animatedWidthPx = with(density) { animatedWidth.toPx() }
                           val maxWidthPx = with(density) { constraintsMaxWidth.toPx() }
                           
                           val x = maxWidthPx - paddingEndPx - (animatedWidthPx / 2) - (iconSizePx / 2)
                           val y = handleY + (handleHeightPx / 2) - (iconSizePx / 2)
                           
                           androidx.compose.ui.unit.IntOffset(x.toInt(), y.toInt())
                       }
                       .size(24.dp)
                       .graphicsLayer { 
                           alpha = iconAlpha 
                           scaleX = iconAlpha
                           scaleY = iconAlpha
                       }
               ) {
                   Icon(
                       imageVector = innerIcon,
                       contentDescription = null,
                       tint = MaterialTheme.colorScheme.onPrimary,
                       modifier = Modifier.fillMaxSize()
                   )
               }
            }

            if (quickJumpActive && quickJumpTargets.isNotEmpty()) {
                val panelHeight = quickJumpPanelHeight(quickJumpTargets.size, constraintsMaxHeight)
                Surface(
                    modifier = Modifier
                        .align(androidx.compose.ui.Alignment.CenterEnd)
                        .offset(x = -(expandedIndicatorWidth + 8.dp))
                        .requiredWidth(58.dp)
                        .height(panelHeight),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    tonalElevation = 6.dp,
                    shadowElevation = 4.dp
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                    ) {
                        quickJumpTargets.forEachIndexed { index, target ->
                            val selected = index == quickJumpSelected
                            Text(
                                text = target.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
                                modifier = if (selected) {
                                    Modifier
                                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                } else {
                                    Modifier.padding(vertical = 2.dp)
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            val displayedDragLabel = activeDragLabel ?: retainedDragLabel
            if (dragLabelAlpha > 0f && !displayedDragLabel.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .offset {
                            val stats = getScrollStats()
                            val scrollableHeight = stats.scrollableHeight
                            val visualProgress = displayedProgress.value
                            val displayProgress = if (isDragging && dragProgress >= 0f) dragProgress else visualProgress
                            val handleY = displayProgress * scrollableHeight
                            val handleHeightPx = with(density) { minHeight.toPx() }
                            val dragLabelSizePx = with(density) { dragLabelSize.toPx() }
                            val dragLabelGapPx = with(density) { dragLabelGap.toPx() }
                            val dragLabelSlidePx = with(density) { dragLabelSlide.toPx() }
                            val paddingEndPx = with(density) { paddingEnd.toPx() }
                            val animatedWidthPx = with(density) { animatedWidth.toPx() }
                            val maxWidthPx = with(density) { constraintsMaxWidth.toPx() }

                            val indicatorX = maxWidthPx - paddingEndPx - animatedWidthPx
                            val x = indicatorX - dragLabelSizePx - dragLabelGapPx - dragLabelSlidePx
                            val y = handleY + (handleHeightPx / 2f) - (dragLabelSizePx / 2f)

                            androidx.compose.ui.unit.IntOffset(x.toInt(), y.toInt())
                        }
                        .size(dragLabelSize)
                        .graphicsLayer {
                            alpha = dragLabelAlpha
                            scaleX = dragLabelScale
                            scaleY = dragLabelScale
                        },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    tonalElevation = 6.dp,
                    shadowElevation = 2.dp
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        Text(
                            text = displayedDragLabel,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
