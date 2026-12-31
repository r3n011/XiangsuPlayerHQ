package com.theveloper.pixelplay.presentation.screens

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.ondevice.AiModelSpec
import com.theveloper.pixelplay.data.ai.ondevice.AiModelVariant
import com.theveloper.pixelplay.data.ai.ondevice.ModelFailure
import com.theveloper.pixelplay.data.ai.ondevice.ModelManager
import com.theveloper.pixelplay.data.ai.ondevice.ModelPackState
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiEngine
import com.theveloper.pixelplay.presentation.viewmodel.OnDeviceAiViewModel

/**
 * 设置 → AI 集成 →「端侧 AI（离线）」：模型列表 + 下载 / 暂停 / 删除 + 仅 Wi-Fi 下载。
 *
 * 视觉沿用其它设置页的令牌（SettingsSubsection、10dp 的 surfaceContainer 卡片、SwitchSettingItem）。
 * 下载**只**从这里的确认弹层发起，没有其它入口。
 */
@Composable
fun OnDeviceAiSettingsContent(
    onOpenSeparations: () -> Unit = {},
    viewModel: OnDeviceAiViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val packStates by viewModel.packStates.collectAsStateWithLifecycle()
    val wifiOnly by viewModel.wifiOnly.collectAsStateWithLifecycle()
    val depthVariant by viewModel.depthVariant.collectAsStateWithLifecycle()
    val incompatiblePacks by viewModel.incompatiblePacks.collectAsStateWithLifecycle()
    val isOnWifi by viewModel.isOnWifi.collectAsStateWithLifecycle()
    val pendingDownload by viewModel.pendingDownload.collectAsStateWithLifecycle()
    val pendingDelete by viewModel.pendingDelete.collectAsStateWithLifecycle()
    val depthAutoManage by viewModel.depthAutoManage.collectAsStateWithLifecycle()
    val aiFeaturesEnabled by viewModel.aiFeaturesEnabled.collectAsStateWithLifecycle()

    SettingsSubsection(title = stringResource(R.string.ai_ondevice_section)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.ai_ondevice_section_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ONNX Runtime 要求 Android 7.0（API 24）；更低的系统上引擎加载不了，只说明、不让下模型
        if (!OnDeviceAiEngine.isSupported()) {
            Text(
                text = stringResource(R.string.ai_ondevice_needs_android7),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            return@SettingsSubsection
        }

        // 端侧 AI 总开关：关闭后不再使用景深 / 人声分离 / 混音播放，已下载模型与分离结果保留，随时可重新打开
        SwitchSettingItem(
            title = stringResource(R.string.ai_ondevice_master_switch_title),
            subtitle = stringResource(R.string.ai_ondevice_master_switch_note),
            checked = aiFeaturesEnabled,
            onCheckedChange = { viewModel.setAiFeaturesEnabled(it) },
            leadingIcon = {
                Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary)
            },
        )

        viewModel.models.forEach { spec ->
            // 版本选择：景深有两个版本；没选过时优先显示已就绪的那个，其次清单默认
            val selectedVariantId = depthVariant.ifBlank {
                viewModel.readyVariantId(spec.id, "") ?: spec.defaultVariant.id
            }
            val selectedVariant = spec.findVariant(selectedVariantId) ?: spec.defaultVariant
            val key = "${spec.id}/${selectedVariant.id}"
            ModelPackCard(
                spec = spec,
                variant = selectedVariant,
                state = packStates[key] ?: ModelPackState.NotInstalled,
                incompatible = key in incompatiblePacks,
                onDownload = { viewModel.requestDownload(spec.id, selectedVariant.id) },
                onResume = { viewModel.resume(spec.id, selectedVariant.id) },
                onPause = { viewModel.pause(spec.id, selectedVariant.id) },
                onDelete = { viewModel.requestDelete(spec.id, selectedVariant.id) },
                onSelectVariant = { viewModel.selectDepthVariant(it) },
            )
        }

        SwitchSettingItem(
            title = stringResource(R.string.ai_ondevice_wifi_only),
            subtitle = stringResource(R.string.ai_ondevice_wifi_only_note),
            checked = wifiOnly,
            onCheckedChange = { viewModel.setWifiOnly(it) },
            leadingIcon = {
                Icon(Icons.Rounded.Wifi, null, tint = MaterialTheme.colorScheme.secondary)
            },
        )

        // 景深自动管理：超容量自动淘汰旧景深 + 闲置自动释放推理会话
        SwitchSettingItem(
            title = stringResource(R.string.ai_ondevice_depth_auto_title),
            subtitle = stringResource(R.string.ai_ondevice_depth_auto_note),
            checked = depthAutoManage,
            onCheckedChange = { viewModel.setDepthAutoManage(it) },
            leadingIcon = {
                Icon(Icons.Rounded.BlurOn, null, tint = MaterialTheme.colorScheme.secondary)
            },
        )

        // 分离结果页入口（试听 / 导出 / 分享 / 删除 / 继续被中断的任务）
        SettingsItem(
            title = stringResource(R.string.ai_sep_results_title),
            subtitle = stringResource(R.string.ai_sep_settings_entry_subtitle),
            leadingIcon = {
                Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.secondary)
            },
            trailingIcon = {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            onClick = onOpenSeparations,
        )
    }

    pendingDownload?.let { pending ->
        val spec = viewModel.models.firstOrNull { it.id == pending.modelId }
        val variant = spec?.findVariant(pending.variantId) ?: spec?.defaultVariant
        if (spec != null && variant != null) {
            val blockedByWifi = wifiOnly && !isOnWifi
            AlertDialog(
                onDismissRequest = viewModel::cancelDownloadRequest,
                title = { Text(stringResource(R.string.ai_ondevice_download_confirm_title)) },
                text = {
                    Column {
                        Text(
                            text = stringResource(
                                R.string.ai_ondevice_download_confirm_body,
                                context.getString(modelNameRes(spec.task)),
                                Formatter.formatShortFileSize(context, variant.totalBytes),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (blockedByWifi) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.ai_ondevice_download_confirm_wifi),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                confirmButton = {
                    FilledTonalButton(
                        onClick = viewModel::confirmDownload,
                        enabled = !blockedByWifi,
                    ) {
                        Text(stringResource(R.string.ai_ondevice_action_download))
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::cancelDownloadRequest) {
                        Text(stringResource(R.string.ai_ondevice_cancel))
                    }
                },
            )
        }
    }

    pendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text(stringResource(R.string.ai_ondevice_delete_confirm_title)) },
            text = { Text(stringResource(R.string.ai_ondevice_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmDelete,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.ai_ondevice_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDelete) {
                    Text(stringResource(R.string.ai_ondevice_cancel))
                }
            },
        )
    }
}

/** 一张模型卡：名称 / 状态 / 许可与大小 + 右侧操作，景深模型多一行版本选择 */
@Composable
private fun ModelPackCard(
    spec: AiModelSpec,
    variant: AiModelVariant,
    state: ModelPackState,
    incompatible: Boolean,
    onDownload: () -> Unit,
    onResume: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
    onSelectVariant: (String) -> Unit,
) {
    val context = LocalContext.current
    val status = statusText(context, state)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (spec.task == ModelManager.TASK_SEPARATION) Icons.Rounded.GraphicEq
                    else Icons.Rounded.BlurOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(modelNameRes(spec.task)),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = status.first,
                        style = MaterialTheme.typography.bodyMedium,
                        color = status.second ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (state is ModelPackState.Downloading) FontWeight.Medium else null,
                    )
                    Text(
                        text = stringResource(
                            R.string.ai_ondevice_model_license,
                            "${spec.license} · ${Formatter.formatShortFileSize(context, variant.totalBytes)}",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ModelPackActionButton(state, onDownload, onResume, onPause, onDelete)
            }

            if (state is ModelPackState.Downloading) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { state.progress.coerceAtLeast(0f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                )
            }

            if (incompatible && state is ModelPackState.Ready) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.ai_ondevice_incompatible),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (spec.variants.size > 1 && state !is ModelPackState.Downloading) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    spec.variants.forEach { option ->
                        FilterChip(
                            selected = option.id == variant.id,
                            onClick = { onSelectVariant(option.id) },
                            label = { Text(variantLabel(option)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelPackActionButton(
    state: ModelPackState,
    onDownload: () -> Unit,
    onResume: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
) {
    when (state) {
        is ModelPackState.Downloading, ModelPackState.Verifying ->
            TextButton(onClick = onPause, enabled = state is ModelPackState.Downloading) {
                Text(stringResource(R.string.ai_ondevice_action_pause))
            }

        is ModelPackState.Ready ->
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.ai_ondevice_action_delete))
            }

        is ModelPackState.Paused, is ModelPackState.Failed ->
            FilledTonalButton(onClick = onResume) {
                Text(stringResource(R.string.ai_ondevice_action_resume))
            }

        ModelPackState.NotInstalled ->
            FilledTonalButton(onClick = onDownload) {
                Text(stringResource(R.string.ai_ondevice_action_download))
            }
    }
}

/** 状态文案 + 颜色（null = 次要文字色） */
@Composable
private fun statusText(context: Context, state: ModelPackState): Pair<String, Color?> {
    return when (state) {
        is ModelPackState.Downloading -> {
            val percent = (state.progress.coerceIn(0f, 1f) * 100).toInt()
            stringResource(R.string.ai_ondevice_status_downloading, percent) to MaterialTheme.colorScheme.primary
        }
        is ModelPackState.Paused -> stringResource(
            R.string.ai_ondevice_status_paused,
            Formatter.formatShortFileSize(context, state.doneBytes),
        ) to null
        ModelPackState.Verifying -> stringResource(R.string.ai_ondevice_status_verifying) to MaterialTheme.colorScheme.primary
        ModelPackState.Ready -> stringResource(R.string.ai_ondevice_status_ready) to MaterialTheme.colorScheme.primary
        is ModelPackState.Failed -> stringResource(
            R.string.ai_ondevice_status_failed,
            failureText(context, state.failure, state.detail),
        ) to MaterialTheme.colorScheme.error
        ModelPackState.NotInstalled ->
            stringResource(R.string.ai_ondevice_status_not_downloaded) to null
    }
}

@Composable
private fun failureText(context: Context, failure: ModelFailure, detail: String?): String = when (failure) {
    ModelFailure.NO_NETWORK -> stringResource(R.string.ai_ondevice_fail_no_network)
    ModelFailure.WIFI_REQUIRED -> stringResource(R.string.ai_ondevice_fail_wifi_required)
    ModelFailure.NETWORK -> stringResource(R.string.ai_ondevice_fail_network)
    ModelFailure.HTTP -> stringResource(R.string.ai_ondevice_fail_http, detail ?: "")
    ModelFailure.HTML_PAGE -> stringResource(R.string.ai_ondevice_fail_html_page)
    ModelFailure.CHECKSUM -> stringResource(R.string.ai_ondevice_fail_checksum)
    ModelFailure.TOO_LARGE -> stringResource(R.string.ai_ondevice_fail_too_large)
    ModelFailure.UNKNOWN -> detail?.takeIf { it.isNotBlank() } ?: stringResource(R.string.ai_ondevice_fail_unknown)
}

@Composable
private fun variantLabel(variant: AiModelVariant): String = when (variant.id) {
    "fp16" -> stringResource(R.string.ai_ondevice_variant_fp16)
    "fp32" -> stringResource(R.string.ai_ondevice_variant_fp32)
    else -> variant.id
}

private fun modelNameRes(task: String): Int = when (task) {
    ModelManager.TASK_SEPARATION -> R.string.ai_ondevice_model_separation
    else -> R.string.ai_ondevice_model_depth
}
