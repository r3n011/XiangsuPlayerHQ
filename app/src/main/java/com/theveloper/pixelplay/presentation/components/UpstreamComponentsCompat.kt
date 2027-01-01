package com.theveloper.pixelplay.presentation.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil.size.Size
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet

/** No-op compatibility hook used by upstream screens; local ScreenWrapper paints the page itself. */
@Composable
fun ReportPageColor(@Suppress("UNUSED_PARAMETER") color: Color) = Unit

@Composable
internal fun rememberArtworkTargetSize(drawnSize: Dp, maxPx: Int = 512): Size {
    val density = LocalDensity.current
    val sizePx = with(density) { drawnSize.roundToPx() }.coerceIn(1, maxPx)
    return remember(sizePx) { Size(sizePx, sizePx) }
}

/** Upstream-named modal sheet wrapper over the local Material3 sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalSheetState(),
    @Suppress("UNUSED_PARAMETER") sheetGesturesEnabled: Boolean = true,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    content: @Composable ColumnScope.() -> Unit,
) {
    AppBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        dragHandle = dragHandle,
        contentWindowInsets = contentWindowInsets,
        content = content,
    )
}
