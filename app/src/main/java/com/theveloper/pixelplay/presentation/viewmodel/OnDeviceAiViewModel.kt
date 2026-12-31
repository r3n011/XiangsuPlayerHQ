package com.theveloper.pixelplay.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.ai.ondevice.AiModelSpec
import com.theveloper.pixelplay.data.ai.ondevice.AiModelManifestHolder
import com.theveloper.pixelplay.data.ai.ondevice.ModelManager
import com.theveloper.pixelplay.data.ai.ondevice.ModelPackState
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 等用户确认的下载：模型 id + 版本 id */
data class PendingModelDownload(val modelId: String, val variantId: String)

/**
 * 设置 → AI 集成 →「端侧 AI（离线）」分区的状态。
 *
 * 模型**只在用户点了确认之后**才开始下载：界面只负责发起请求和弹确认，真正的下载在 [ModelManager]。
 */
@HiltViewModel
class OnDeviceAiViewModel @Inject constructor(
    private val modelManager: ModelManager,
    manifestHolder: AiModelManifestHolder,
    private val prefs: OnDeviceAiPreferences,
    connectivity: ConnectivityStateHolder,
) : ViewModel() {

    val models: List<AiModelSpec> = manifestHolder.manifest.models
    val packStates: StateFlow<Map<String, ModelPackState>> = modelManager.states

    /** 端侧 AI 功能总开关（关闭不删模型与分离结果） */
    val aiFeaturesEnabled: StateFlow<Boolean> = prefs.aiFeaturesEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val wifiOnly: StateFlow<Boolean> = prefs.wifiOnly
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** 用户选中的景深模型版本；空串表示用清单默认 */
    val depthVariant: StateFlow<String> = prefs.depthVariant
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    /** 景深自动管理（默认开）：超容量自动淘汰景深缓存 + 闲置自动释放推理会话 */
    val depthAutoManage: StateFlow<Boolean> = prefs.depthAutoManage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val incompatiblePacks: StateFlow<Set<String>> = prefs.incompatiblePacks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val isOnline: StateFlow<Boolean> = connectivity.isOnline
    val isOnWifi: StateFlow<Boolean> = connectivity.isWifiEnabled

    private val _pendingDownload = MutableStateFlow<PendingModelDownload?>(null)
    val pendingDownload: StateFlow<PendingModelDownload?> = _pendingDownload.asStateFlow()

    private val _pendingDelete = MutableStateFlow<PendingModelDownload?>(null)
    val pendingDelete: StateFlow<PendingModelDownload?> = _pendingDelete.asStateFlow()

    init {
        // 等磁盘扫描完再让界面读状态，否则已下载的模型会先闪一下「未下载」
        viewModelScope.launch { modelManager.awaitInitialScan() }
    }

    /** 点「下载」：先弹确认，不直接下 */
    fun requestDownload(modelId: String, variantId: String) {
        _pendingDownload.value = PendingModelDownload(modelId, variantId)
    }

    fun cancelDownloadRequest() {
        _pendingDownload.value = null
    }

    /** 确认弹层里点「下载」——这是模型下载唯一的启动点 */
    fun confirmDownload() {
        val pending = _pendingDownload.value ?: return
        _pendingDownload.value = null
        modelManager.startDownload(pending.modelId, pending.variantId)
    }

    /** 续传 / 重试：用户之前已经确认过，直接继续 */
    fun resume(modelId: String, variantId: String) {
        modelManager.startDownload(modelId, variantId)
    }

    fun pause(modelId: String, variantId: String) {
        modelManager.pauseDownload(modelId, variantId)
    }

    fun requestDelete(modelId: String, variantId: String) {
        _pendingDelete.value = PendingModelDownload(modelId, variantId)
    }

    fun cancelDelete() {
        _pendingDelete.value = null
    }

    fun confirmDelete() {
        val pending = _pendingDelete.value ?: return
        _pendingDelete.value = null
        viewModelScope.launch { modelManager.delete(pending.modelId, pending.variantId) }
    }

    fun setAiFeaturesEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setAiFeaturesEnabled(enabled) }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch { prefs.setWifiOnly(enabled) }
    }

    fun setDepthAutoManage(enabled: Boolean) {
        viewModelScope.launch { prefs.setDepthAutoManage(enabled) }
    }

    fun selectDepthVariant(variantId: String) {
        viewModelScope.launch { prefs.setDepthVariant(variantId) }
    }

    /** 某个用途下当前能用的版本（已就绪），没有则返回 null */
    fun readyVariantId(modelId: String, preferredVariantId: String): String? {
        val spec = models.firstOrNull { it.id == modelId } ?: return null
        return modelManager.readyPack(spec.task, preferredVariantId)?.second?.id
    }

    companion object {
        /** 清单里景深模型的 id，界面据此决定要不要显示版本选择 */
        const val DEPTH_MODEL_ID = "depth-anything-v3-small"
    }
}
