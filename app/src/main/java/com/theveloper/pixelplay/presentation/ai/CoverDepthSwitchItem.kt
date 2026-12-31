package com.theveloper.pixelplay.presentation.ai

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.ondevice.ModelManager
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiEngine
import com.theveloper.pixelplay.presentation.screens.SwitchSettingItem
import kotlinx.coroutines.launch

/**
 * 「封面景深」开关（放在播放器外观里、动态封面开关的下方）。
 *
 * 首次开启前要求模型已下载：没下载就弹窗说明并给去下载的入口，不会静默地开了却什么都不发生。
 * 动态封面命中时景深自动让位（由 CoverDepthStateHolder 调度），这里不重复判断。
 */
@Composable
fun CoverDepthSwitchItem(onOpenAiSettings: () -> Unit) {
    val ai = rememberOnDeviceAi()
    val prefs = ai.onDeviceAiPreferences()
    val modelManager = ai.modelManager()
    val depthEnabled by prefs.coverDepthEnabled.collectAsStateWithLifecycle(initialValue = false)
    val depthVariant by prefs.depthVariant.collectAsStateWithLifecycle(initialValue = "")
    val aiFeaturesEnabled by prefs.aiFeaturesEnabled
        .collectAsStateWithLifecycle(initialValue = com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiFeatureGate.enabled)
    val packStates by modelManager.states.collectAsStateWithLifecycle()
    // 让「模型是否就绪」跟着下载状态刷新
    val modelReady = remember(packStates, depthVariant) {
        modelManager.readyPack(ModelManager.TASK_COVER_DEPTH, depthVariant) != null
    }
    val engineSupported = remember { OnDeviceAiEngine.isSupported() }
    val scope = rememberCoroutineScope()
    var showNeedModel by remember { mutableStateOf(false) }

    SwitchSettingItem(
        title = stringResource(R.string.ai_depth_switch_title),
        subtitle = when {
            !engineSupported -> stringResource(R.string.ai_ondevice_needs_android7)
            !aiFeaturesEnabled -> stringResource(R.string.ai_ondevice_master_off_hint)
            modelReady -> stringResource(R.string.ai_depth_switch_subtitle)
            else -> stringResource(R.string.ai_depth_switch_needs_model)
        },
        checked = depthEnabled && engineSupported,
        enabled = engineSupported,
        onCheckedChange = { checked ->
            if (checked && !modelReady) {
                showNeedModel = true
            } else {
                scope.launch { prefs.setCoverDepthEnabled(checked) }
            }
        },
        leadingIcon = { Icon(Icons.Rounded.Layers, null, tint = MaterialTheme.colorScheme.secondary) }
    )

    if (showNeedModel) {
        AlertDialog(
            onDismissRequest = { showNeedModel = false },
            title = { Text(stringResource(R.string.ai_depth_need_model_title)) },
            text = { Text(stringResource(R.string.ai_depth_need_model_body)) },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        showNeedModel = false
                        onOpenAiSettings()
                    }
                ) {
                    Text(stringResource(R.string.ai_depth_need_model_go))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNeedModel = false }) {
                    Text(stringResource(R.string.ai_ondevice_cancel))
                }
            }
        )
    }
}
