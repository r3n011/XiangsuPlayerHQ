package com.theveloper.pixelplay.presentation.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.theveloper.pixelplay.data.ai.ondevice.ModelManager
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiPreferences
import com.theveloper.pixelplay.data.ai.ondevice.depth.CoverDepthStateHolder
import com.theveloper.pixelplay.data.ai.ondevice.separation.SeparationJobStore
import com.theveloper.pixelplay.data.ai.ondevice.separation.SeparationRunner
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** 端侧 AI 在 UI 层需要的进程级单例（写法同 BitHost）。 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface OnDeviceAiEntryPoint {
    fun coverDepthStateHolder(): CoverDepthStateHolder
    fun onDeviceAiPreferences(): OnDeviceAiPreferences
    fun modelManager(): ModelManager
    fun separationRunner(): SeparationRunner
    fun separationJobStore(): SeparationJobStore
}

@Composable
fun rememberOnDeviceAi(): OnDeviceAiEntryPoint {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        EntryPointAccessors.fromApplication(context, OnDeviceAiEntryPoint::class.java)
    }
}
