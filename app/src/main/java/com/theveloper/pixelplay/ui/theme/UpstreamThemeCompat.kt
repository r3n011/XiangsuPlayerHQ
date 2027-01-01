package com.theveloper.pixelplay.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.runtime.remember
import com.theveloper.pixelplay.R

/** Alias for upstream naming used by the ported screens/components. */
val LocalPixelPlayerDarkTheme = LocalPixelPlayDarkTheme

val LocalPixelPlayerAmoledTheme = staticCompositionLocalOf { false }

/** Upstream status-bar hook; local screens already provide the same behaviour via PixelPlayStatusBarStyle. */
@Composable
fun PixelPlayerStatusBarStyle(color: Color) {
    PixelPlayStatusBarStyle(color = color)
}

@Composable
fun PixelPlayerStatusBarStyle(color: () -> Color) {
    PixelPlayStatusBarStyle(color = color())
}

val androidx.compose.material3.ColorScheme.songGroupContainer: Color
    @Composable get() = surfaceContainerLow.copy(alpha = 0.5f)

@Composable
fun androidx.compose.material3.ColorScheme.withPresetSurfaces(): androidx.compose.material3.ColorScheme = this

/** Default rounded interface font used by the ported upstream screens. */
val RoundedSans: FontFamily
    @Composable @ReadOnlyComposable
    get() = GoogleSansRounded

@Composable
internal fun rememberDisplayFont(vararg keys: Any, bundledFont: () -> FontFamily): FontFamily =
    remember(*keys) { bundledFont() }

@Composable
internal fun androidx.compose.ui.text.TextStyle.withTitleFont(): androidx.compose.ui.text.TextStyle =
    copy(fontFamily = GoogleSansRounded)

@Composable
internal fun androidx.compose.ui.text.TextStyle.withInterfaceFont(): androidx.compose.ui.text.TextStyle =
    copy(fontFamily = GoogleSansRounded)

@OptIn(ExperimentalTextApi::class)
internal fun cachedGenreFont(weight: Int, width: Float = 100f, grade: Int = 0): FontFamily {
    val clampedWidth = width.coerceIn(25f, 151f)
    return FontFamily(
        Font(
            resId = R.font.genre_variable,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(weight),
                FontVariation.width(clampedWidth),
                FontVariation.grade(grade)
            )
        )
    )
}
