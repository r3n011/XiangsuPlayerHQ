package com.theveloper.pixelplay.presentation.screens

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.presentation.viewmodel.CacheManagementViewModel

/**
 * 设置 → 缓存管理：集中查看 / 清理软件各项缓存（景深缓存、分离临时文件、分离结果、
 * 封面图片缓存、歌词缓存、诊断日志）。
 */
@Composable
fun CacheManagementScreen(
    onBack: () -> Unit,
    viewModel: CacheManagementViewModel = hiltViewModel(),
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmClearResults by remember { mutableStateOf(false) }
    val fmt = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }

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
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.cache_management_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.cache_management_total, fmt(snapshot.totalBytes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            SettingsSubsection(title = stringResource(R.string.setcat_storage_diagnostics)) {
                CacheRow(
                    icon = Icons.Rounded.BlurOn,
                    title = stringResource(R.string.cache_depth_title),
                    subtitle = stringResource(R.string.cache_depth_subtitle, fmt(snapshot.depthBytes)),
                    clearLabel = stringResource(R.string.cache_action_clear),
                    enabled = snapshot.depthBytes > 0L,
                    onClear = { viewModel.clearDepthCache() }
                )
                CacheRow(
                    icon = Icons.Rounded.Storage,
                    title = stringResource(R.string.cache_sep_temp_title),
                    subtitle = stringResource(R.string.cache_sep_temp_subtitle, fmt(snapshot.separationTempBytes)),
                    clearLabel = stringResource(R.string.cache_action_clear),
                    enabled = snapshot.separationTempBytes > 0L,
                    onClear = { viewModel.clearSeparationTemp() }
                )
                CacheRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.cache_sep_results_title),
                    subtitle = stringResource(
                        R.string.cache_sep_results_subtitle,
                        snapshot.separationResultsCount,
                        fmt(snapshot.separationResultsBytes)
                    ),
                    clearLabel = stringResource(R.string.cache_action_clear),
                    enabled = snapshot.separationResultsCount > 0,
                    onClear = { confirmClearResults = true }
                )
                CacheRow(
                    icon = Icons.Rounded.Image,
                    title = stringResource(R.string.cache_image_title),
                    subtitle = stringResource(R.string.cache_image_subtitle, fmt(snapshot.imageCacheBytes)),
                    clearLabel = stringResource(R.string.cache_action_clear),
                    enabled = snapshot.imageCacheBytes > 0L,
                    onClear = { viewModel.clearImageCache() }
                )
                CacheRow(
                    icon = Icons.Rounded.Lyrics,
                    title = stringResource(R.string.cache_lyrics_title),
                    subtitle = stringResource(R.string.cache_lyrics_subtitle, fmt(snapshot.lyricsCacheBytes)),
                    clearLabel = stringResource(R.string.cache_action_clear),
                    enabled = snapshot.lyricsCacheBytes > 0L,
                    onClear = { viewModel.clearLyricsCache() }
                )
                CacheRow(
                    icon = Icons.Rounded.Article,
                    title = stringResource(R.string.cache_logs_title),
                    subtitle = stringResource(R.string.cache_logs_subtitle, fmt(snapshot.logBytes)),
                    clearLabel = stringResource(R.string.cache_action_clear),
                    enabled = snapshot.logBytes > 0L,
                    onClear = {
                        viewModel.clearLogs()
                        Toast.makeText(context, R.string.cache_cleared, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    if (confirmClearResults) {
        AlertDialog(
            onDismissRequest = { confirmClearResults = false },
            title = { Text(stringResource(R.string.cache_sep_results_confirm_title)) },
            text = { Text(stringResource(R.string.cache_sep_results_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearResults = false
                        viewModel.clearSeparationResults()
                        Toast.makeText(context, R.string.cache_cleared, Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.cache_action_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearResults = false }) {
                    Text(stringResource(R.string.ai_ondevice_cancel))
                }
            }
        )
    }
}

@Composable
private fun CacheRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    clearLabel: String,
    enabled: Boolean,
    onClear: () -> Unit,
) {
    SettingsItem(
        title = title,
        subtitle = subtitle,
        leadingIcon = {
            Icon(icon, null, tint = MaterialTheme.colorScheme.secondary)
        },
        trailingIcon = {
            TextButton(onClick = onClear, enabled = enabled) {
                Text(clearLabel)
            }
        },
        onClick = { if (enabled) onClear() }
    )
}
