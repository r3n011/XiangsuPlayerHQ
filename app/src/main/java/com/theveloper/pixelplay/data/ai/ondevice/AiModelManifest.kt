package com.theveloper.pixelplay.data.ai.ondevice

import android.content.Context
import androidx.annotation.WorkerThread
import com.theveloper.pixelplay.data.net.DownloadMirrors
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 端侧 AI 模型清单（`assets/ai_models.json`）。
 *
 * 模型不随安装包分发：包体大、多数用户用不到，所以只内置一份「有哪些模型、多大、校验值、
 * 从哪下」的清单，由用户在设置里确认后才下载。地址写**官方原地址**，加速镜像在下载时展开。
 */
@Serializable
data class AiModelManifest(val models: List<AiModelSpec>) {
    fun find(modelId: String): AiModelSpec? = models.firstOrNull { it.id == modelId }
}

/** 一个模型（一项功能对应的网络），下面有一个或多个可下载的版本 */
@Serializable
data class AiModelSpec(
    /** 稳定标识，同时是 `filesDir/ai/ondevice/models/` 下的目录名 */
    val id: String,
    /** 用途：`cover_depth` 封面景深 / `separation` 人声分离 */
    val task: String,
    /** 上游许可证简称，仅用于展示与合规提示 */
    val license: String,
    val variants: List<AiModelVariant>,
    /** 深度模型的 ONNX 输入张量形状；空 = Depth Anything V2 默认 `[1,3,518,518]`（V3 是 `[1,1,3,518,518]`） */
    val inputShape: List<Long>? = null,
    /** 深度模型输出方向：默认大 = 近（V2 的逆深度）；V3 输出的是距离（大 = 远），需要取反 */
    val invertDepth: Boolean = false,
) {
    val defaultVariant: AiModelVariant get() = variants.first { it.default }
    fun findVariant(variantId: String): AiModelVariant? = variants.firstOrNull { it.id == variantId }
}

/** 模型的一个版本（如 fp16 / fp32）。版本之间不通用，同一模型只保留用户选中的那个 */
@Serializable
data class AiModelVariant(
    val id: String,
    val default: Boolean = false,
    val files: List<AiModelFile>,
) {
    val totalBytes: Long get() = files.sumOf { it.size }
}

/** 版本里的一个文件。深度模型是「图 + 权重」两个文件，分离模型是人声 / 伴奏各一个 */
@Serializable
data class AiModelFile(
    /** `graph` 模型图、`weights` 外置权重、`vocals` / `accompaniment` 分离模型；引擎按它找文件 */
    val role: String = "model",
    val name: String,
    val size: Long,
    val sha256: String,
    /** 官方原地址；下载时按域名套加速镜像，官方地址始终排在最后兜底 */
    val urls: List<String>,
) {
    fun candidates(): List<String> = urls.flatMap { DownloadMirrors.candidates(it) }
}

/** 清单只读一次，进程内缓存；解析失败视为没有可用模型并记录日志，不崩溃 */
@Singleton
class AiModelManifestHolder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val manifest: AiModelManifest by lazy { load() }

    @WorkerThread
    private fun load(): AiModelManifest = runCatching {
        context.assets.open(MANIFEST_ASSET).bufferedReader().use { reader ->
            json.decodeFromString(AiModelManifest.serializer(), reader.readText())
        }
    }.getOrElse { error ->
        timber.log.Timber.tag(TAG).e(error, "端侧 AI 模型清单解析失败")
        AiModelManifest(emptyList())
    }

    private companion object {
        const val TAG = "AiModelManifest"
        const val MANIFEST_ASSET = "ai_models.json"
    }
}
