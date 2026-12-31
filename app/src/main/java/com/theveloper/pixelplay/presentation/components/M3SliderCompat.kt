package com.theveloper.pixelplay.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * material3 1.5.0 起，自定义 track / thumb 的 Slider 只能使用 SliderState 重载。
 * 这个 helper 让调用方继续用外面的 `value` 单向驱动状态（拖动中不被外部回写覆盖）。
 */
@Composable
fun rememberValueSliderState(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
): SliderState {
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    SideEffect {
        val coerced = value.coerceIn(valueRange.start, valueRange.endInclusive)
        if (!state.isDragging && state.value != coerced) state.value = coerced
    }
    return state
}

/**
 * 加粗轨道：material3 1.5.0 移除了旧 Track 的部分定制参数（trackCornerSize / thumbTrackGapSize 等），
 * 这里用 Box 实现同样的粗轨道外观（滑块仍由 Slider 自带的 thumb 绘制）。
 */
@Composable
fun ThickSliderTrack(
    sliderState: SliderState,
    modifier: Modifier = Modifier,
    trackHeight: Dp = 8.dp,
    cornerRadius: Dp = 4.dp,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val fraction = sliderState.coercedValueAsFraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(trackHeight)
            .clip(RoundedCornerShape(cornerRadius))
            .background(inactiveColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(activeColor)
        )
    }
}
