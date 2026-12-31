package com.theveloper.pixelplay.presentation.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.ondevice.separation.StemMixRegistry
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet

/**
 * 人声 / 伴奏混音面板：**只**调音量，播放由播放器控制。
 *
 * 已分离的歌曲在播放器里播放的是实时混音流（人声 + 伴奏按当前音量混合），
 * 这里拖动滑杆会立刻写回任务音量，播放器下一次读取采样就按新音量混音。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StemMixerSheet(
    jobId: String,
    title: String,
    artist: String,
    coverUri: String?,
    onDismiss: () -> Unit,
) {
    val ai = rememberOnDeviceAi()
    val store = ai.separationJobStore()
    val jobs by store.jobs.collectAsStateWithLifecycle()
    val job = jobs.firstOrNull { it.id == jobId }
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var vocalVolume by remember(jobId) {
        mutableFloatStateOf((job?.mixVocalVolume ?: 1f).coerceIn(0f, MAX_MIX_VOLUME))
    }
    var accompanimentVolume by remember(jobId) {
        mutableFloatStateOf((job?.mixAccompanimentVolume ?: 1f).coerceIn(0f, MAX_MIX_VOLUME))
    }

    // 任务不存在或还没分离完（被删 / 被重跑）：不显示混音面板
    if (job == null || !job.isCompleted) return

    fun persistMix() {
        store.updateMix(jobId, vocalVolume, accompanimentVolume)
        StemMixRegistry.setLiveVolumes(jobId, vocalVolume, accompanimentVolume)
        // 播放器可能已经按旧音量预缓冲了一整段：让当前正在播的这首歌从原位置重新读取混音流
        StemMixRegistry.notifyVolumesChanged(jobId)
        com.theveloper.pixelplay.data.ai.ondevice.DiagLog.log(
            "StemMix",
            "mix job=$jobId vocal=$vocalVolume accomp=$accompanimentVolume active=${StemMixRegistry.isStemMixActive()}"
        )
    }

    AppBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = scheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp)
        ) {
            Text(
                text = stringResource(R.string.ai_sep_mixer_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 12.dp)
            )

            // 歌曲行
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainer)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SmartImage(
                    model = coverUri,
                    contentDescription = null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(52.dp),
                    contentScale = ContentScale.Crop
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 音量控制卡（播放控制留在播放器上）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                MixerVolumeRow(
                    label = stringResource(R.string.ai_sep_stem_vocals),
                    volume = vocalVolume,
                    onVolumeChange = { value ->
                        vocalVolume = value
                        StemMixRegistry.setLiveVolumes(jobId, vocalVolume, accompanimentVolume)
                    },
                    onVolumeChangeFinished = { persistMix() }
                )
                MixerVolumeRow(
                    label = stringResource(R.string.ai_sep_stem_accompaniment),
                    volume = accompanimentVolume,
                    onVolumeChange = { value ->
                        accompanimentVolume = value
                        StemMixRegistry.setLiveVolumes(jobId, vocalVolume, accompanimentVolume)
                    },
                    onVolumeChangeFinished = { persistMix() }
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.ai_sep_mixer_note),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    vocalVolume = 1f
                    accompanimentVolume = 1f
                    StemMixRegistry.setLiveVolumes(jobId, 1f, 1f)
                    persistMix()
                }) {
                    Text(stringResource(R.string.ai_sep_mixer_reset))
                }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.ai_sep_mixer_close))
                }
            }
        }
    }
}

/** 与人声/伴奏滑杆上限保持一致（与 StemMixDataSource 读取的音量范围一致） */
private const val MAX_MIX_VOLUME = 2f

@Composable
private fun MixerVolumeRow(
    label: String,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${(volume * 100).toInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = volume,
            onValueChange = onVolumeChange,
            valueRange = 0f..MAX_MIX_VOLUME,
            onValueChangeFinished = onVolumeChangeFinished
        )
    }
}
