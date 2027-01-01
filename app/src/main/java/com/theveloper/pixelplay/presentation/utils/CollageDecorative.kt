package com.theveloper.pixelplay.presentation.utils

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

/** Whether the app is covered by the full player; decorative motion pauses while it is. */
val LocalCoveredByPlayer = compositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/** Advances on decorative frames (at most 60 fps), like the upstream collage clock. */
suspend fun advanceOnDecorativeFrames(onFrame: (elapsedNanos: Long) -> Boolean) {
    var last = 0L
    while (currentCoroutineContext().isActive) {
        val now = withFrameNanos { it }
        if (last == 0L) {
            last = now
            continue
        }
        if (now - last < 16_000_000L) continue
        val elapsed = now - last
        last = now
        if (!onFrame(elapsed)) break
    }
}

/** False when the user turned system animations off (animator duration scale = 0). */
@Composable
fun rememberSystemAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) != 0f
        }.getOrDefault(true)
    }
}
