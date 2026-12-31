@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.theveloper.pixelplay.presentation.components.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.service.visualizer.LocalVisualizerSignal
import com.theveloper.pixelplay.data.service.visualizer.VisualizerFrame
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.visualizer.VisualizerCanvas
import com.theveloper.pixelplay.presentation.visualizer.VisualizerPalette
import com.theveloper.pixelplay.presentation.visualizer.VisualizerResponse
import com.theveloper.pixelplay.presentation.visualizer.labelRes
import com.theveloper.pixelplay.presentation.visualizer.rememberVisualizerMotion
import com.theveloper.pixelplay.presentation.viewmodel.SpectrumVisualizerViewModel
import kotlinx.coroutines.delay
import coil.size.Size as CoilSize

private const val CONTROLS_TIMEOUT_MS = 4_000L
private const val COVER_SHARE = 0.42f
private val MaxCoverSize = 340.dp
private val ControlsColor = Color.Black.copy(alpha = 0.55f)

/**
 * Upstream-style full-screen visualizer: six procedural styles (bars/wave/ring/aurora/particles/
 * shapes) driven by the live on-device FFT, with the album cover in the middle and auto-hiding
 * playback controls.
 */
@Composable
fun SpectrumVisualizerDialog(
    song: Song?,
    isPlaying: Boolean,
    onDismiss: () -> Unit,
    onPrevious: () -> Unit = {},
    onPlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    viewModel: SpectrumVisualizerViewModel = hiltViewModel(),
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val levels by viewModel.levels.collectAsStateWithLifecycle()
    val appColors = MaterialTheme.colorScheme
    val palette = remember(appColors) { VisualizerPalette.from(appColors) }
    val signal = remember { LocalVisualizerSignal() }
    val response = remember(preferences) { VisualizerResponse(preferences, false) }
    val motion = rememberVisualizerMotion(
        palette = palette,
        response = response,
        isPlaying = isPlaying,
        signal = remember(signal, viewModel) {
            { seconds: Float -> signal.sample(viewModel.levels.value, seconds) }
        }
    )

    var controlsShown by rememberSaveable { mutableStateOf(true) }
    var uses by remember { mutableIntStateOf(0) }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(controlsShown, uses) {
        if (!controlsShown) return@LaunchedEffect
        delay(
            accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = CONTROLS_TIMEOUT_MS,
                containsIcons = true,
                containsText = true,
                containsControls = true
            ) ?: CONTROLS_TIMEOUT_MS
        )
        controlsShown = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        )
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(
                        if (controlsShown) R.string.visualizer_hide_controls else R.string.visualizer_show_controls
                    )
                ) { controlsShown = !controlsShown }
        ) {
            val shownCover = song?.takeIf { preferences.showCover }
            val coverSize = (minOf(maxWidth, maxHeight) * COVER_SHARE).coerceAtMost(MaxCoverSize)

            VisualizerCanvas(
                style = preferences.style,
                motion = motion,
                modifier = Modifier.fillMaxSize(),
                coverRadius = if (shownCover != null) coverSize / 2 else 0.dp
            )

            if (shownCover != null) {
                SmartImage(
                    model = shownCover.albumArtUriString,
                    contentDescription = null,
                    shape = CircleShape,
                    targetSize = CoilSize(1024, 1024),
                    modifier = Modifier
                        .size(coverSize)
                        .graphicsLayer {
                            motion.observe()
                            val scale = 1f + 0.05f * motion.pulse
                            scaleX = scale
                            scaleY = scale
                        }
                )
            }

            val insets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
            AnimatedVisibility(
                visible = controlsShown,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                TopControls(
                    styleLabel = stringResource(preferences.style.labelRes),
                    onBackClick = onDismiss,
                    onStyleClick = {
                        uses++
                        viewModel.setStyle(preferences.style.next)
                    },
                    modifier = Modifier
                        .windowInsetsPadding(insets)
                        .padding(16.dp)
                )
            }

            AnimatedVisibility(
                visible = controlsShown,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                PlaybackControls(
                    song = song,
                    isPlaying = isPlaying,
                    accent = Color(palette.first),
                    onAccent = Color(palette.background),
                    onPrevious = { uses++; onPrevious() },
                    onPlayPause = { uses++; onPlayPause() },
                    onNext = { uses++; onNext() },
                    modifier = Modifier
                        .windowInsetsPadding(insets)
                        .padding(16.dp)
                )
            }

            AnimatedVisibility(
                visible = !controlsShown && preferences.showTitle && song != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                SongTitle(
                    song = song,
                    modifier = Modifier
                        .windowInsetsPadding(insets)
                        .padding(horizontal = 32.dp, vertical = 24.dp)
                )
            }
        }
    }
}

@Composable
private fun TopControls(
    styleLabel: String,
    onBackClick: () -> Unit,
    onStyleClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledIconButton(
            onClick = onBackClick,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = ControlsColor,
                contentColor = Color.White
            ),
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                painterResource(R.drawable.rounded_arrow_back_24),
                stringResource(R.string.auth_cd_back)
            )
        }
        FilledTonalButton(
            onClick = onStyleClick,
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = ControlsColor,
                contentColor = Color.White
            )
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                stringResource(R.string.visualizer_change_style),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(styleLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlaybackControls(
    song: Song?,
    isPlaying: Boolean,
    accent: Color,
    onAccent: Color,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(ControlsColor)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        SongTitle(song)
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkipButton(R.drawable.rounded_skip_previous_24, stringResource(R.string.previous_track), onPrevious)
            FilledIconButton(
                onClick = onPlayPause,
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = accent,
                    contentColor = onAccent
                ),
                modifier = Modifier.size(72.dp)
            ) {
                Icon(
                    painterResource(if (isPlaying) R.drawable.rounded_pause_24 else R.drawable.rounded_play_arrow_24),
                    stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                    modifier = Modifier.size(36.dp)
                )
            }
            SkipButton(R.drawable.rounded_skip_next_24, stringResource(R.string.next_track), onNext)
        }
    }
}

@Composable
private fun SkipButton(iconRes: Int, label: String, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = Color.White.copy(alpha = 0.14f),
            contentColor = Color.White
        ),
        modifier = Modifier.size(56.dp)
    ) {
        Icon(painterResource(iconRes), label, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun SongTitle(song: Song?, modifier: Modifier = Modifier) {
    if (song == null) return
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = song.title,
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = remember(song) { song.displayArtist },
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
