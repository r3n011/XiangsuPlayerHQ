package com.theveloper.pixelplay.presentation.screens

import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.ondevice.separation.SeparationJob
import com.theveloper.pixelplay.presentation.ai.StemMixerSheet
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.viewmodel.AiSeparationsViewModel
import com.theveloper.pixelplay.ui.theme.ShapeCache
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 人声分离结果页：列出每次分离任务，可试听（人声 / 伴奏切换）、导出到 `Music/像素播放器/`、
 * 分享、删除；被中断的任务在这里点「继续」重新分离。
 */
@Composable
fun AiSeparationsScreen(
    onBack: () -> Unit,
    viewModel: AiSeparationsViewModel = hiltViewModel()
) {
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 试听：同一时刻只播一路
    var playingKey by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    fun stopPlayback() {
        mediaPlayer?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
        playingKey = null
    }
    DisposableEffect(Unit) {
        onDispose { stopPlayback() }
    }
    fun togglePlay(job: SeparationJob, stem: String) {
        val key = "${job.id}:$stem"
        if (playingKey == key) {
            stopPlayback()
            return
        }
        stopPlayback()
        val file = viewModel.fileFor(job.id, stem)
        if (!file.exists()) return
        runCatching {
            val mp = MediaPlayer()
            mp.setDataSource(file.absolutePath)
            mp.prepare()
            mp.setOnCompletionListener { stopPlayback() }
            mp.start()
            mediaPlayer = mp
            playingKey = key
        }.onFailure { stopPlayback() }
    }

    var pendingLegacyExport by remember { mutableStateOf<Pair<SeparationJob, String>?>(null) }
    val legacyExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-wav")
    ) { uri ->
        val pending = pendingLegacyExport
        pendingLegacyExport = null
        if (uri != null && pending != null) {
            val result = viewModel.copyToUri(context, pending.first.id, pending.second, uri)
            val message = result.fold(
                onSuccess = { context.getString(R.string.ai_sep_export_done) },
                onFailure = { context.getString(R.string.ai_sep_export_failed, it.message ?: "") }
            )
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    fun export(job: SeparationJob, stem: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    viewModel.exportToMediaStore(context, job.id, stem)
                }
                val message = result.fold(
                    onSuccess = { context.getString(R.string.ai_sep_export_done) },
                    onFailure = { context.getString(R.string.ai_sep_export_failed, it.message ?: "") }
                )
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        } else {
            pendingLegacyExport = job to stem
            legacyExportLauncher.launch(viewModel.exportFileName(job, stem))
        }
    }

    fun share(job: SeparationJob, stem: String) {
        val uri = viewModel.shareUri(context, job.id, stem) ?: return
        val stemLabel = context.getString(stemLabelRes(stem))
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/x-wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${job.title} - $stemLabel")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.ai_sep_share_title, stemLabel)))
        }
    }

    var deleteTarget by remember { mutableStateOf<SeparationJob?>(null) }
    var mixerJob by remember { mutableStateOf<SeparationJob?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                stopPlayback()
                onBack()
            }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = stringResource(R.string.ai_sep_results_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (jobs.isEmpty()) {
            Text(
                text = stringResource(R.string.ai_sep_results_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(jobs, key = { it.id }) { job ->
                    SeparationJobCard(
                        job = job,
                        playingKey = playingKey,
                        onPlay = { stem -> togglePlay(job, stem) },
                        onExport = { stem -> export(job, stem) },
                        onShare = { stem -> share(job, stem) },
                        onResume = { viewModel.resume(job.id) },
                        onCancel = {
                            stopPlayback()
                            viewModel.cancel(job.id)
                        },
                        onDelete = { deleteTarget = job },
                        onOpenMixer = {
                            stopPlayback()
                            mixerJob = job
                        }
                    )
                }
            }
        }
    }

    mixerJob?.let { job ->
        StemMixerSheet(
            jobId = job.id,
            title = job.title,
            artist = job.artist,
            coverUri = job.albumArtUri,
            onDismiss = { mixerJob = null }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.ai_sep_delete_confirm_title)) },
            text = { Text(stringResource(R.string.ai_sep_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        stopPlayback()
                        viewModel.delete(target.id)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.ai_sep_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.ai_ondevice_cancel))
                }
            }
        )
    }
}

private fun stemLabelRes(stem: String): Int =
    if (stem == AiSeparationsViewModel.STEM_VOCALS) R.string.ai_sep_stem_vocals
    else R.string.ai_sep_stem_accompaniment

@Composable
private fun SeparationJobCard(
    job: SeparationJob,
    playingKey: String?,
    onPlay: (String) -> Unit,
    onExport: (String) -> Unit,
    onShare: (String) -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onOpenMixer: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surfaceContainerLow,
        shape = ShapeCache.smooth20,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SmartImage(
                    model = job.albumArtUri,
                    contentDescription = null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(48.dp),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildMeta(job),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!job.isRunning) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.ai_sep_action_delete),
                            tint = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            when (job.status) {
                SeparationJob.STATUS_RUNNING -> {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { job.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape),
                        color = scheme.primary,
                        trackColor = scheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.ai_sep_status_running, (job.progress * 100).toInt().coerceIn(0, 100)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onCancel) {
                            Text(stringResource(R.string.ai_sep_action_cancel))
                        }
                    }
                }

                SeparationJob.STATUS_INTERRUPTED, SeparationJob.STATUS_FAILED, "queued" -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (job.status == SeparationJob.STATUS_FAILED) {
                            stringResource(R.string.ai_sep_status_failed, job.error ?: "")
                        } else {
                            stringResource(R.string.ai_sep_status_interrupted)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (job.status == SeparationJob.STATUS_FAILED) scheme.error else scheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(onClick = onResume, shape = CircleShape) {
                        Text(stringResource(R.string.ai_sep_action_resume))
                    }
                }

                SeparationJob.STATUS_CANCELLED -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.ai_sep_status_cancelled),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }

                else -> {
                    // COMPLETED：人声 / 伴奏两路
                    Spacer(Modifier.height(10.dp))
                    SeparationStemRow(
                        stem = AiSeparationsViewModel.STEM_VOCALS,
                        playing = playingKey == "${job.id}:${AiSeparationsViewModel.STEM_VOCALS}",
                        onPlay = { onPlay(AiSeparationsViewModel.STEM_VOCALS) },
                        onExport = { onExport(AiSeparationsViewModel.STEM_VOCALS) },
                        onShare = { onShare(AiSeparationsViewModel.STEM_VOCALS) }
                    )
                    Spacer(Modifier.height(4.dp))
                    SeparationStemRow(
                        stem = AiSeparationsViewModel.STEM_ACCOMPANIMENT,
                        playing = playingKey == "${job.id}:${AiSeparationsViewModel.STEM_ACCOMPANIMENT}",
                        onPlay = { onPlay(AiSeparationsViewModel.STEM_ACCOMPANIMENT) },
                        onExport = { onExport(AiSeparationsViewModel.STEM_ACCOMPANIMENT) },
                        onShare = { onShare(AiSeparationsViewModel.STEM_ACCOMPANIMENT) }
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = onOpenMixer,
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape
                    ) {
                        Text(stringResource(R.string.ai_sep_mixer_title))
                    }
                }
            }
        }
    }
}

@Composable
private fun SeparationStemRow(
    stem: String,
    playing: Boolean,
    onPlay: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(stemLabelRes(stem)),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onPlay) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                    if (playing) R.string.ai_sep_action_pause else R.string.ai_sep_action_play
                ),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        IconButton(onClick = onShare) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = stringResource(R.string.ai_sep_action_share),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = onExport) {
            Text(stringResource(R.string.ai_sep_action_export))
        }
    }
}

private fun buildMeta(job: SeparationJob): String {
    val time = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(job.createdAt))
    return if (job.durationMs > 0) {
        val totalSec = job.durationMs / 1000
        "$time · %d:%02d".format(totalSec / 60, totalSec % 60)
    } else {
        time
    }
}
