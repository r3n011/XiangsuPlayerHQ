package com.theveloper.pixelplay.presentation.ai

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.ondevice.ModelManager
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiEngine
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import androidx.compose.ui.layout.ContentScale

/**
 * 这首歌能不能分离：本地歌曲直接用本地文件；在线歌曲运行时先解析直链下载到临时缓存再分离
 * （需要联网，下载的临时文件在任务结束时自动删除）。
 */
fun Song.canRunSeparation(): Boolean = true

/**
 * 歌曲信息「选项」页里的入口（药丸按钮，与该页其它操作同一套样式）。
 * 引擎不支持（Android 7.0 以下）时不显示。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SeparationEntryButton(song: Song) {
    if (!song.canRunSeparation() || !OnDeviceAiEngine.isSupported()) return
    var showSheet by remember { mutableStateOf(false) }
    val ai = rememberOnDeviceAi()
    val aiFeaturesEnabled by ai.onDeviceAiPreferences().aiFeaturesEnabled
        .collectAsStateWithLifecycle(initialValue = com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiFeatureGate.enabled)
    if (!aiFeaturesEnabled) return
    val jobs by ai.separationJobStore().jobs.collectAsStateWithLifecycle()
    val runningJob = jobs.firstOrNull { it.songId == song.id && it.isRunning }
    Column(modifier = Modifier.fillMaxWidth()) {
        FilledTonalButton(
            onClick = { showSheet = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.ai_sep_entry_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        // 分离进行中：进度直接显示在按钮下面（不用去别处看）
        if (runningJob != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(
                            R.string.ai_sep_status_running,
                            (runningJob.progress * 100).toInt().coerceIn(0, 100)
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { ai.separationRunner().cancel(runningJob.id) }) {
                        Text(stringResource(R.string.ai_sep_action_cancel))
                    }
                }
                LinearProgressIndicator(
                    progress = { runningJob.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round
                )
            }
        }
    }
    if (showSheet) {
        SeparationRequestSheet(song = song, onDismiss = { showSheet = false })
    }
}

/**
 * 观察当前是否有可用网络（在线歌曲分离前需要下载音频）。
 * 首次取值直接读 activeNetwork；Android 7.0+ 注册默认网络回调实时更新。
 */
@Composable
private fun rememberNetworkOnline(): Boolean {
    val context = LocalContext.current
    val cm = remember(context) { context.getSystemService(android.net.ConnectivityManager::class.java) }
    fun readNow(): Boolean = runCatching {
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)
    var online by remember { mutableStateOf(readNow()) }
    DisposableEffect(cm) {
        if (cm == null || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) {
            onDispose { }
        } else {
            val callback = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    online = true
                }

                override fun onLost(network: android.net.Network) {
                    online = readNow()
                }

                override fun onCapabilitiesChanged(
                    network: android.net.Network,
                    networkCapabilities: android.net.NetworkCapabilities
                ) {
                    online = networkCapabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            }
            runCatching { cm.registerDefaultNetworkCallback(callback) }
            onDispose { runCatching { cm.unregisterNetworkCallback(callback) } }
        }
    }
    return online
}

/**
 * 人声分离的确认弹层 —— **唯一**的启动入口：说清楚模型、耗时，用户点「开始分离」才真正开跑。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SeparationRequestSheet(song: Song, onDismiss: () -> Unit) {
    val ai = rememberOnDeviceAi()
    val modelManager = ai.modelManager()
    val runner = ai.separationRunner()
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val modelBytes = remember { modelManager.defaultVariantBytes(ModelManager.TASK_SEPARATION) }
    val modelReady = remember { modelManager.isModelReadyFor(ModelManager.TASK_SEPARATION) }
    val engineReady = remember { OnDeviceAiEngine.isSupported() }
    val needsOnlineDownload = song.isOnline && song.localFilePath.isNullOrBlank()
    val networkOnline = rememberNetworkOnline()
    val canStart = song.canRunSeparation() && modelReady && engineReady &&
        (!needsOnlineDownload || networkOnline)

    AppBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = scheme.surfaceContainerLow,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp)
        ) {
            Text(
                text = stringResource(R.string.ai_sep_sheet_title),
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
                    model = song.albumArtUriString,
                    contentDescription = null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(52.dp),
                    contentScale = ContentScale.Crop
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.displayArtist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 说明
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainer)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.ai_sep_sheet_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface
                )
                Text(
                    text = stringResource(
                        R.string.ai_sep_sheet_model_line,
                        Formatter.formatShortFileSize(context, modelBytes)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.ai_sep_sheet_time_line),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                if (needsOnlineDownload && engineReady && modelReady) {
                    Text(
                        text = stringResource(R.string.ai_sep_sheet_online_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                }
                if (!engineReady) {
                    Text(
                        text = stringResource(R.string.ai_ondevice_needs_android7),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error
                    )
                } else if (needsOnlineDownload && !networkOnline) {
                    Text(
                        text = stringResource(R.string.ai_sep_sheet_offline_msg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error
                    )
                } else if (!modelReady) {
                    Text(
                        text = stringResource(R.string.ai_sep_sheet_need_model),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.ai_ondevice_cancel))
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = {
                        val jobId = runner.startSeparation(song)
                        Toast.makeText(
                            context,
                            context.getString(
                                if (jobId != null) R.string.ai_sep_started_toast
                                else R.string.ai_sep_start_failed_toast
                            ),
                            Toast.LENGTH_LONG
                        ).show()
                        onDismiss()
                    },
                    enabled = canStart,
                    shape = CircleShape
                ) {
                    Text(stringResource(R.string.ai_sep_sheet_start))
                }
            }
        }
    }
}
