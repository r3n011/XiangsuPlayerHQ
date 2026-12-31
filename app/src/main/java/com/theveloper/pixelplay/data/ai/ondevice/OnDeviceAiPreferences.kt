package com.theveloper.pixelplay.data.ai.ondevice

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * 端侧 AI 功能总开关的进程内镜像（默认开）。
 * 非 Composable / 非协程路径（播放队列构建、分离任务启动）用它同步判断是否需要关闭 AI 功能，
 * 不删已下载模型；真实值由 [OnDeviceAiPreferences.aiFeaturesEnabled] 同步。
 */
object OnDeviceAiFeatureGate {
    @Volatile
    var enabled: Boolean = true
}

// 单独一个 DataStore 文件：端侧 AI 的偏好不进 SettingsViewModel 那组按下标取值的 combine，
// 免得插一项就要同步改一堆下标。
private val Context.onDeviceAiDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "on_device_ai_settings"
)

/** 端侧 AI（离线）相关的偏好 */
@Singleton
class OnDeviceAiPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val dataStore = context.onDeviceAiDataStore

    /** 端侧 AI 功能总开关（封面景深 / 人声分离 / 混音预览等），默认开；关闭不删除已下载模型与结果 */
    val aiFeaturesEnabled: Flow<Boolean> = dataStore.data
        .map { it[AI_FEATURES_ENABLED] ?: true }
        .onEach { OnDeviceAiFeatureGate.enabled = it }

    /** 模型只在 Wi-Fi / 不计费网络下下载，默认开 */
    val wifiOnly: Flow<Boolean> = dataStore.data.map { it[WIFI_ONLY] ?: true }

    /** 封面景深开关，默认关（首次开启才提示下载模型） */
    val coverDepthEnabled: Flow<Boolean> = dataStore.data.map { it[COVER_DEPTH_ENABLED] ?: false }

    /** 景深自动管理：超容量自动淘汰最旧景深、闲置自动释放推理会话，默认开 */
    val depthAutoManage: Flow<Boolean> = dataStore.data.map { it[DEPTH_AUTO_MANAGE] ?: true }

    /** 用户选中的景深模型版本；缺省用清单里的默认版本 */
    val depthVariant: Flow<String> = dataStore.data.map { it[DEPTH_VARIANT] ?: "" }

    /** 在本机试跑失败（建不了会话 / 推理报错）的「模型/版本」键，界面据此提示改用兼容版 */
    val incompatiblePacks: Flow<Set<String>> = dataStore.data.map {
        it[INCOMPATIBLE_PACKS]?.split('|')?.filter { k -> k.isNotBlank() }?.toSet() ?: emptySet()
    }

    suspend fun setAiFeaturesEnabled(enabled: Boolean) {
        OnDeviceAiFeatureGate.enabled = enabled
        dataStore.edit { it[AI_FEATURES_ENABLED] = enabled }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        dataStore.edit { it[WIFI_ONLY] = enabled }
    }

    suspend fun setCoverDepthEnabled(enabled: Boolean) {
        dataStore.edit { it[COVER_DEPTH_ENABLED] = enabled }
    }

    suspend fun setDepthAutoManage(enabled: Boolean) {
        dataStore.edit { it[DEPTH_AUTO_MANAGE] = enabled }
    }

    suspend fun setDepthVariant(variantId: String) {
        dataStore.edit { it[DEPTH_VARIANT] = variantId }
    }

    suspend fun markIncompatible(packKey: String) {
        dataStore.edit { prefs ->
            val current = prefs[INCOMPATIBLE_PACKS]?.split('|')?.filter { k -> k.isNotBlank() }
                ?.toSet() ?: emptySet()
            prefs[INCOMPATIBLE_PACKS] = (current + packKey).joinToString("|")
        }
    }

    suspend fun clearIncompatible(packKey: String) {
        dataStore.edit { prefs ->
            val current = prefs[INCOMPATIBLE_PACKS]?.split('|')?.filter { k -> k.isNotBlank() }
                ?.toSet() ?: emptySet()
            prefs[INCOMPATIBLE_PACKS] = (current - packKey).joinToString("|")
        }
    }

    /** 启动时读一次「仅 Wi-Fi」的当前值 */
    suspend fun wifiOnlyNow(): Boolean = wifiOnly.first()

    private companion object {
        val AI_FEATURES_ENABLED = booleanPreferencesKey("ai_features_enabled")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val COVER_DEPTH_ENABLED = booleanPreferencesKey("cover_depth_enabled")
        val DEPTH_AUTO_MANAGE = booleanPreferencesKey("depth_auto_manage")
        val DEPTH_VARIANT = stringPreferencesKey("depth_variant")
        val INCOMPATIBLE_PACKS = stringPreferencesKey("incompatible_packs")
    }
}
