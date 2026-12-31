package com.theveloper.pixelplay.presentation.components.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.subcomps.PlayingEqIcon
import com.theveloper.pixelplay.presentation.viewmodel.SpectrumVisualizerViewModel
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import coil.size.Size as CoilSize

/**
 * Full-screen live spectrum visualizer, driven by the on-device FFT in AudioVisualizer.
 * Supports classic mirrored bars and a circular spectrum; no network or extra permissions.
 */
@Composable
fun SpectrumVisualizerDialog(
    song: Song?,
    isPlaying: Boolean,
    onDismiss: () -> Unit,
    viewModel: SpectrumVisualizerViewModel = hiltViewModel(),
) {
    val levels by viewModel.levels.collectAsStateWithLifecycle()
    var radial by rememberSaveable { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    val surface = MaterialTheme.colorScheme.surface

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black, Color(0xFF090B12), Color.Black)
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "频谱可视化",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "实时本地 FFT · 无需联网",
                            color = Color.White.copy(alpha = 0.55f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
                    }
                }

                if (song != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SmartImage(
                            model = song.albumArtUriString,
                            contentDescription = song.title,
                            shape = RoundedCornerShape(14.dp),
                            targetSize = CoilSize(160, 160),
                            modifier = Modifier.size(56.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = song.displayArtist,
                                color = Color.White.copy(alpha = 0.6f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isPlaying) {
                            PlayingEqIcon(
                                modifier = Modifier.size(width = 20.dp, height = 18.dp),
                                color = accent,
                                isPlaying = true
                            )
                        }
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (radial) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val baseRadius = size.minDimension * 0.22f
                        val maxLen = size.minDimension * 0.26f
                        val count = 64
                        for (i in 0 until count) {
                            val level = levels[i % levels.size].coerceIn(0f, 1f)
                            val rising = levels[(i + 7) % levels.size].coerceIn(0f, 1f)
                            val len = (0.08f + (level * 0.7f + rising * 0.3f) * 0.92f) * maxLen
                            val angle = (i.toFloat() / count) * 2f * Math.PI.toFloat() - (Math.PI / 2).toFloat()
                            val dir = Offset(cos(angle), sin(angle))
                            val start = center + dir * baseRadius
                            val end = center + dir * (baseRadius + len)
                            drawLine(
                                brush = Brush.linearGradient(
                                    colors = listOf(accent, secondary),
                                    start = start,
                                    end = end
                                ),
                                start = start,
                                end = end,
                                strokeWidth = max(3f, size.minDimension * 0.012f),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                        }
                        drawCircle(
                            color = Color.White.copy(alpha = 0.14f),
                            radius = baseRadius,
                            center = center,
                            style = Stroke(width = 2f)
                        )
                    } else {
                        val count = levels.size
                        val gap = size.width * 0.012f
                        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                        val maxBar = size.height * 0.82f
                        for (i in 0 until count) {
                            val level = levels[i].coerceIn(0f, 1f)
                            val barHeight = max(size.height * 0.025f, maxBar * level)
                            val left = i * (barWidth + gap)
                            val top = size.height - barHeight
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    listOf(accent, secondary),
                                    startY = top,
                                    endY = size.height
                                ),
                                topLeft = Offset(left, top),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            )
                            // 顶部反射微光
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.25f),
                                topLeft = Offset(left, top),
                                size = Size(barWidth, minOf(barHeight, barWidth * 0.45f)),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !radial,
                        onClick = { radial = false },
                        label = { Text("柱状频谱") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent.copy(alpha = 0.28f),
                            selectedLabelColor = Color.White,
                            labelColor = Color.White.copy(alpha = 0.7f)
                        )
                    )
                    Spacer(Modifier.size(10.dp))
                    FilterChip(
                        selected = radial,
                        onClick = { radial = true },
                        label = { Text("环形频谱") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = secondary.copy(alpha = 0.28f),
                            selectedLabelColor = Color.White,
                            labelColor = Color.White.copy(alpha = 0.7f)
                        )
                    )
                }
            }
        }
    }
}
