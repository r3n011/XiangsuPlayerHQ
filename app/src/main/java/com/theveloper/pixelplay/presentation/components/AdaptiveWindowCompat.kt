package com.theveloper.pixelplay.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/** Local stand-in for androidx.window.core.layout.WindowSizeClass so tablet layouts stay identical. */
internal class WindowSizeClass(val widthDp: Float, val heightDp: Float) {
    fun isWidthAtLeastBreakpoint(breakpointDp: Int): Boolean = widthDp >= breakpointDp
    fun isHeightAtLeastBreakpoint(breakpointDp: Int): Boolean = heightDp >= breakpointDp

    companion object {
        const val WIDTH_DP_MEDIUM_LOWER_BOUND = 600
        const val WIDTH_DP_EXPANDED_LOWER_BOUND = 840
        const val HEIGHT_DP_MEDIUM_LOWER_BOUND = 480
    }
}

internal data class WindowAdaptiveInfoCompat(val windowSizeClass: WindowSizeClass)

@Composable
internal fun currentWindowAdaptiveInfoV2(): WindowAdaptiveInfoCompat {
    val size = LocalWindowInfo.current.containerDpSize
    return WindowAdaptiveInfoCompat(WindowSizeClass(size.width.value, size.height.value))
}

/** Upstream queue row spacing. */
internal val QueueRowGap = 4.dp
