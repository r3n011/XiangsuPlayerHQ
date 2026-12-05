package com.theveloper.pixelplay.presentation.components.sheet

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.data.preferences.dataStore
import kotlinx.coroutines.flow.map

/**
 * 全 App 统一的**底部弹窗**入口。
 *
 * 在 [ModalBottomSheet] 之上只加两件事，其它参数原样透传：
 *  1. **背景模糊**：`DialogWindowBlurEffect`。底部弹窗跑在独立 Window 里，Haze 跨窗口采样不到，
 *     只能用系统 `Window.setBackgroundBlurRadius`（API 31+，低版本自动跳过）。
 *  2. **入场小回弹**：整张 sheet 从底部中心 0.96 → 1.0，spring `MediumBouncy`，同时淡入。
 *     挂在 sheet 自己的 modifier 上（不是包一层 Column），所以不会破坏 `ColumnScope` 里
 *     `Modifier.weight` 之类的布局。
 *
 * 两者都跟随全局 `disable_blur_all_over` / 命中测试：禁用模糊时半径归 0，回弹仍然保留。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    val blurDisabledFlow = remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("disable_blur_all_over")] ?: false }
    }
    val blurDisabled by blurDisabledFlow.collectAsStateWithLifecycle(initialValue = false)

    val scale = rememberCardBounceScale(from = 0.96f)
    val alpha = rememberCardBounceAlpha()

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        sheetMaxWidth = sheetMaxWidth,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        scrimColor = scrimColor,
        dragHandle = dragHandle,
        contentWindowInsets = contentWindowInsets,
    ) {
        DialogWindowBlurEffect(enabled = !blurDisabled)
        // ⚡ 回弹只能作用于内容，不能作用于 ModalBottomSheet 的外层布局节点。
        //    外层节点还参与 sheet 的窗口测量/定位，给它做 scale/alpha 会让部分
        //    系统版本把整张 sheet 定位到屏幕外，表现为「点了但弹不出来」。
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
                transformOrigin = TransformOrigin(0.5f, 1f)
            },
            content = content
        )
    }
}
