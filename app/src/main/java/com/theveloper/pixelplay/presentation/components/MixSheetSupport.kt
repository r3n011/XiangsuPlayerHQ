@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.theveloper.pixelplay.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import android.view.WindowManager
import androidx.core.view.WindowCompat
import com.theveloper.pixelplay.presentation.utils.LocalAppHapticsConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Shape read at draw/layout time so animated corners never recompose the caller. */
@Stable
internal class DeferredShape(private val current: () -> Shape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        current().createOutline(size, layoutDirection, density)
}

internal enum class MixHapticLevel(val type: HapticFeedbackType) {
    Strong(HapticFeedbackType.LongPress),
    Medium(HapticFeedbackType.TextHandleMove),
    Light(HapticFeedbackType.TextHandleMove),
    Tick(HapticFeedbackType.TextHandleMove),
    Threshold(HapticFeedbackType.LongPress),
}

@Stable
internal class MixHaptics(private val feedback: HapticFeedback, private val enabled: Boolean) {
    fun perform(level: MixHapticLevel) {
        if (enabled) runCatching { feedback.performHapticFeedback(level.type) }
    }
}

@Composable
internal fun rememberMixHaptics(): MixHaptics {
    val feedback = LocalHapticFeedback.current
    val enabled = LocalAppHapticsConfig.current.enabled
    return remember(feedback, enabled) { MixHaptics(feedback, enabled) }
}

@Composable
internal fun <Item> StaggeredPillRows(
    rows: List<List<Item>>,
    itemWidth: ((Item) -> Dp)?,
    itemKey: (Item) -> Any,
    modifier: Modifier = Modifier,
    rowHeight: Dp = 58.dp,
    spacing: Dp = 8.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp),
    rowOffsets: List<Dp> = emptyList(),
    content: @Composable (Item, Modifier) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val start = contentPadding.calculateLeftPadding(direction)
    val end = contentPadding.calculateRightPadding(direction)
    val height = rowHeight * rows.size + spacing * (rows.size - 1).coerceAtLeast(0)
    if (itemWidth == null) {
        Column(
            modifier.fillMaxWidth().height(height).horizontalScroll(rememberScrollState())
                .padding(start = start, end = end),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            rows.forEachIndexed { index, items ->
                Row(
                    Modifier.height(rowHeight),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rowOffsets.getOrNull(index)?.takeIf { it > 0.dp }?.let { Spacer(Modifier.width((it - spacing).coerceAtLeast(0.dp))) }
                    items.forEach { item -> key(itemKey(item)) { content(item, Modifier.height(rowHeight)) } }
                }
            }
        }
        return
    }
    val widths = rows.mapIndexed { index, items ->
        items.fold(start + end + rowOffsets.getOrElse(index) { 0.dp }) { width, item -> width + itemWidth(item) } +
            spacing * (items.size - 1).coerceAtLeast(0)
    }
    val contentWidth = widths.maxOrNull() ?: 0.dp
    Column(
        modifier.fillMaxWidth().height(height).horizontalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        rows.forEachIndexed { index, items ->
            Row(Modifier.width(contentWidth).height(rowHeight), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(start + rowOffsets.getOrElse(index) { 0.dp }))
                items.forEachIndexed { itemIndex, item ->
                    if (itemIndex > 0) Spacer(Modifier.width(spacing))
                    key(itemKey(item)) { content(item, Modifier.width(itemWidth(item)).height(rowHeight)) }
                }
                Spacer(Modifier.width(end + (contentWidth - widths[index]).coerceAtLeast(0.dp)))
            }
        }
    }
}

internal object FloatingSurfaceMotion {
    const val CornerRadiusDp = 26f
    const val SwipeTravelDp = 20f
    fun scale(reveal: Float, backProgress: Float): Float = .94f + .06f * reveal - .08f * backProgress
    fun verticalTravel(reveal: Float, backProgress: Float): Float = .4f * (1f - reveal) + .12f * backProgress
}

val LocalBottomFloatingCardDragModifier = compositionLocalOf<Modifier> { Modifier }

/**
 * Bottom-anchored floating card with a dim scrim, rounded corners and full-screen expansion.
 * The API mirrors the upstream composer so the page code can stay 1:1.
 */
@Composable
internal fun <Page : Any> BottomFloatingCard(
    page: Page,
    parentPage: Page?,
    pageOrder: (Page) -> Int,
    title: String,
    onNavigateBack: () -> Unit,
    onDismissRequest: () -> Unit,
    dismissEnabled: Boolean = true,
    swipeDismissEnabled: Boolean = true,
    expansion: () -> Float = { 0f },
    restingHeight: (() -> Int)? = null,
    modifier: Modifier = Modifier,
    content: @Composable (Page, onBack: () -> Unit, onClose: () -> Unit) -> Unit,
) {
    val motion = remember { MotionScheme.expressive() }
    val reveal = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    val haptics = rememberMixHaptics()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val density = LocalDensity.current
    var swipeY by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    val collapsedHeight = remember { IntArray(1) }
    val dismissAllowed = rememberUpdatedState(dismissEnabled)
    val dismissCallback = rememberUpdatedState(onDismissRequest)
    val navigateBack = rememberUpdatedState(onNavigateBack)
    val currentExpansion = rememberUpdatedState(expansion)
    val currentRestingHeight = rememberUpdatedState(restingHeight)
    val savedPages = rememberSaveableStateHolder()

    LaunchedEffect(page) {
        if (closing) return@LaunchedEffect
        haptics.perform(MixHapticLevel.Medium)
        launch { fade.animateTo(1f, motion.defaultEffectsSpec()) }
        reveal.animateTo(1f, motion.defaultSpatialSpec())
    }

    val close: () -> Unit = {
        if (dismissAllowed.value && !closing) {
            closing = true
            haptics.perform(MixHapticLevel.Medium)
            scope.launch {
                launch { fade.animateTo(0f, motion.slowEffectsSpec()) }
                reveal.animateTo(0f, motion.defaultSpatialSpec())
                dismissCallback.value()
            }
        }
    }
    val back: () -> Unit = {
        if (dismissAllowed.value && !closing) {
            if (parentPage != null) navigateBack.value() else close()
        }
    }
    val dragModifier = if (swipeDismissEnabled) {
        Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = {
                    if (swipeY > 96.dp.toPx()) close()
                    else swipeY = 0f
                },
                onDragCancel = { swipeY = 0f },
                onVerticalDrag = { _, dragAmount ->
                    if (dragAmount > 0f || swipeY > 0f) swipeY = (swipeY + dragAmount).coerceAtLeast(0f)
                }
            )
        }
    } else Modifier

    Dialog(
        onDismissRequest = { if (parentPage != null) navigateBack.value() else close() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        )
    ) {
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val ime = WindowInsets.ime
        val dialogView = LocalView.current
        val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
        LaunchedEffect(dialogWindow) {
            dialogWindow?.let { window ->
                WindowCompat.setDecorFitsSystemWindows(window, false)
                @Suppress("DEPRECATION")
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                window.setDimAmount(0f)
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setWindowAnimations(0)
                @Suppress("DEPRECATION")
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    window.isNavigationBarContrastEnforced = false
                }
            }
        }
        val dragFadePx = with(density) { 320.dp.toPx() }
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = .32f * fade.value.coerceIn(0f, 1f) * (1f - swipeY / dragFadePx).coerceIn(0f, 1f)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = dismissEnabled && !closing,
                        onClick = close
                    )
            )
            Box(
                modifier = Modifier.fillMaxSize().layout { measurable, constraints ->
                    val keep = 1f - currentExpansion.value().coerceIn(0f, 1f)
                    val side = (12.dp.toPx() * keep).roundToInt()
                    val above = (statusTop.toPx() * keep).roundToInt()
                    val imeBottom = ime.getBottom(this)
                    val keyboardGap = if (imeBottom > 0) imeBottom + 12.dp.toPx() else 0f
                    val below = (maxOf(navBottom.toPx(), keyboardGap, 8.dp.toPx()) * keep).roundToInt()
                    val placeable = measurable.measure(constraints.offset(-2 * side, -(above + below)))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(side, above)
                    }
                },
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    modifier = modifier.fillMaxWidth()
                        .layout { measurable, constraints ->
                            val e = currentExpansion.value().coerceIn(0f, 1f)
                            if (e <= 0f) {
                                val placeable = measurable.measure(constraints)
                                collapsedHeight[0] = placeable.height
                                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                            } else {
                                val base = currentRestingHeight.value?.invoke()?.takeIf { it > 0 } ?: collapsedHeight[0]
                                val height = (base + (constraints.maxHeight - base) * e).roundToInt()
                                    .coerceIn(constraints.minHeight, constraints.maxHeight)
                                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                            }
                        }
                        .graphicsLayer {
                            val r = reveal.value
                            val keep = 1f - currentExpansion.value().coerceIn(0f, 1f)
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
                            val scale = FloatingSurfaceMotion.scale(r, 0f)
                            scaleX = scale
                            scaleY = scale
                            translationY = size.height * FloatingSurfaceMotion.verticalTravel(r, 0f) + swipeY
                            alpha = fade.value.coerceIn(0f, 1f) * (1f - swipeY / dragFadePx).coerceIn(0f, 1f)
                            shape = RoundedCornerShape(FloatingSurfaceMotion.CornerRadiusDp.dp.toPx() * keep)
                            clip = true
                            shadowElevation = 6.dp.toPx() * keep
                        },
                    shape = RoundedCornerShape(0.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalBottomFloatingCardDragModifier provides dragModifier
                    ) {
                        AnimatedContent(
                            targetState = page,
                            modifier = Modifier.fillMaxWidth(),
                            transitionSpec = {
                                val returning = pageOrder(targetState) < pageOrder(initialState)
                                val enterSlide = slideInHorizontally(motion.defaultSpatialSpec()) { if (returning) -it / 4 else it / 4 }
                                val exitSlide = slideOutHorizontally(motion.defaultSpatialSpec()) { if (returning) it / 4 else -it / 4 }
                                (enterSlide + fadeIn(motion.defaultEffectsSpec())).togetherWith(
                                    exitSlide + fadeOut(motion.fastEffectsSpec())
                                )
                            },
                            contentAlignment = Alignment.BottomCenter,
                        ) { current ->
                            savedPages.SaveableStateProvider(current) { content(current, back, close) }
                        }
                    }
                }
            }
        }
    }
}
