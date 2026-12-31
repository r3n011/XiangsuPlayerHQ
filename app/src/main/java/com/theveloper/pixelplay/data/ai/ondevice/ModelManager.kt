package com.theveloper.pixelplay.data.ai.ondevice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.service.ai.AiTaskService
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/** 下载失败的原因。枚举供界面本地化文案，detail 是补充信息（如 HTTP 状态码） */
enum class ModelFailure {
    /** 完全没有网络 */
    NO_NETWORK,
    /** 开了「仅 Wi-Fi 下载」而当前在移动网络 */
    WIFI_REQUIRED,
    /** 连接 / 读超时、中断、长度不符 */
    NETWORK,
    /** 服务器返回了非成功状态码 */
    HTTP,
    /** 镜像返回了 HTML 错误页而不是文件 */
    HTML_PAGE,
    /** 所有来源下载完都过不了 SHA-256 校验 */
    CHECKSUM,
    /** 传回来的内容比清单里登记的还大 */
    TOO_LARGE,
    UNKNOWN,
}

/** 一个「模型 + 版本」在本机的状态 */
sealed interface ModelPackState {
    data object NotInstalled : ModelPackState

    /** 下载中；总长未知时 progress 为 -1 */
    data class Downloading(
        val progress: Float,
        val doneBytes: Long,
        val totalBytes: Long,
        val currentFile: String,
    ) : ModelPackState

    data object Verifying : ModelPackState
    data object Ready : ModelPackState

    /** 用户暂停；已下载的部分留在 `.part` 里，下次继续 */
    data class Paused(val doneBytes: Long, val totalBytes: Long) : ModelPackState

    data class Failed(
        val failure: ModelFailure,
        val detail: String? = null,
        val doneBytes: Long = 0,
        val totalBytes: Long = 0,
    ) : ModelPackState
}

private class ModelIOException(val failure: ModelFailure, val detail: String? = null) :
    IOException("$failure${detail?.let { ": $it" } ?: ""}")

/**
 * 端侧 AI 模型的下载 / 校验 / 删除。
 *
 * - **只在用户确认后下载**：这里没有任何自动触发，入口只有界面上的「下载」。
 * - **加速镜像优先**：地址经 [AiModelFile.candidates] 展开（国内镜像在前、官方原地址兜底），
 *   某个来源校验失败自动换下一个。
 * - **断点续传**：写 `.part`，带 `Range` 头续传；服务器不理 Range 回 200 就从头重下。
 * - **边下边算 SHA-256**：下完即校验，不额外再读一遍大文件。
 * - 「仅 Wi-Fi」开着时，在移动网络下不会发起任何请求。
 *
 * 任务跑在进程级作用域里，由 [AiTaskService] 的前台通知兜住后台存活。
 */
@Singleton
class ModelManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val manifestHolder: AiModelManifestHolder,
    private val prefs: OnDeviceAiPreferences,
    private val taskCenter: AiTaskCenter,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 每个包最近一次启动的下载任务（已结束的也留着，用来分辨「在下载」和「已结束」） */
    private val jobs = HashMap<String, Job>()
    private val jobsLock = Mutex()
    private val lastPublish = HashMap<String, Long>()

    private val _states = MutableStateFlow<Map<String, ModelPackState>>(emptyMap())
    val states: StateFlow<Map<String, ModelPackState>> = _states.asStateFlow()

    /** 启动时把「磁盘上已完整的包」标成就绪；界面首帧前等它跑完 */
    private val initialScan: Job = scope.launch {
        val models = manifestHolder.manifest.models
        models.forEach { spec ->
            spec.variants.forEach { variant ->
                if (isCompleteOnDisk(spec, variant)) {
                    putState(packKey(spec.id, variant.id), ModelPackState.Ready)
                    DiagLog.log("Model", "scan ready ${spec.id}/${variant.id}")
                }
            }
        }
        if (models.isEmpty()) {
            DiagLog.log("Model", "manifest empty!")
        } else {
            cleanupObsoleteModels(models)
        }
    }

    /** 清理清单里已经不存在的旧模型 / 旧版本目录（例如 V2 景深模型升级到 V3 后释放旧文件占用的空间） */
    private fun cleanupObsoleteModels(models: List<AiModelSpec>) {
        val root = File(File(File(context.filesDir, "ai"), "ondevice"), MODELS_DIR)
        val byId = models.associateBy { it.id }
        root.listFiles()?.forEach { modelDir ->
            if (!modelDir.isDirectory) return@forEach
            val spec = byId[modelDir.name]
            if (spec == null) {
                runCatching { modelDir.deleteRecursively() }
                DiagLog.log("Model", "removed obsolete model ${modelDir.name}")
                return@forEach
            }
            val variantIds = spec.variants.map { it.id }.toSet()
            modelDir.listFiles()?.forEach { variantDir ->
                if (variantDir.isDirectory && variantDir.name !in variantIds) {
                    runCatching { variantDir.deleteRecursively() }
                    DiagLog.log("Model", "removed obsolete variant ${spec.id}/${variantDir.name}")
                }
            }
        }
    }

    suspend fun awaitInitialScan() {
        initialScan.join()
    }

    fun packKey(modelId: String, variantId: String): String = "$modelId/$variantId"

    fun stateOf(modelId: String, variantId: String): ModelPackState =
        _states.value[packKey(modelId, variantId)] ?: ModelPackState.NotInstalled

    /** 版本目录：`filesDir/ai/ondevice/models/<model>/<variant>/` */
    fun variantDir(modelId: String, variantId: String): File =
        File(File(File(File(context.filesDir, "ai"), "ondevice"), MODELS_DIR), "$modelId/$variantId")

    fun file(modelId: String, variantId: String, role: String): File? =
        manifestHolder.manifest.find(modelId)?.findVariant(variantId)
            ?.files?.firstOrNull { it.role == role }
            ?.let { File(variantDir(modelId, variantId), it.name) }

    fun isReady(modelId: String, variantId: String): Boolean =
        stateOf(modelId, variantId) is ModelPackState.Ready

    /** 某个用途的默认版本是否已就绪 */
    fun isModelReadyFor(task: String): Boolean = readyPack(task, "") != null

    /** 某个用途默认版本的体积（字节）；未知返回 0 */
    fun defaultVariantBytes(task: String): Long =
        manifestHolder.manifest.models.firstOrNull { it.task == task }?.defaultVariant?.totalBytes ?: 0L

    /** 某用途下当前可用的版本：优先用户选中的，其次磁盘上任意已就绪的 */
    fun readyPack(task: String, preferredVariantId: String): Pair<AiModelSpec, AiModelVariant>? {
        val spec = manifestHolder.manifest.models.firstOrNull { it.task == task } ?: return null
        val order = listOfNotNull(spec.findVariant(preferredVariantId)) + spec.variants
        return order.firstOrNull { isReady(spec.id, it.id) }?.let { spec to it }
    }

    /** 开始（或继续）下载。已在下载 / 已就绪时什么都不做 */
    fun startDownload(modelId: String, variantId: String) {
        DiagLog.log("Model", "startDownload $modelId/$variantId")
        scope.launch {
            val spec = manifestHolder.manifest.find(modelId) ?: return@launch
            val variant = spec.findVariant(variantId) ?: return@launch
            val key = packKey(modelId, variantId)
            val fresh = jobsLock.withLock {
                val existing = jobs[key]
                when {
                    existing?.isActive == true -> false
                    _states.value[key] is ModelPackState.Ready -> false
                    else -> {
                        jobs[key] = launch { runDownload(spec, variant) }
                        true
                    }
                }
            }
            if (fresh) {
                // 先登记任务再启动前台服务：服务一起来就查登记处，空的话会立刻退出
                taskCenter.upsert(
                    AiTaskInfo(
                        id = key,
                        type = AiTaskType.DOWNLOAD,
                        title = context.getString(R.string.ai_task_download_title),
                        text = context.getString(displayNameRes(spec.task)),
                        progress = 0f,
                    )
                )
                AiTaskService.start(context)
            }
        }
    }

    /** 暂停：取消任务，`.part` 保留给下次续传 */
    fun pauseDownload(modelId: String, variantId: String) {
        scope.launch {
            val key = packKey(modelId, variantId)
            jobsLock.withLock { jobs[key] }?.cancel()
        }
    }

    /** 卸载：先停下任务，再删整个版本目录 */
    suspend fun delete(modelId: String, variantId: String) {
        val key = packKey(modelId, variantId)
        val job = jobsLock.withLock { jobs[key] }?.also { it.cancel() }
        job?.join()
        withContext(Dispatchers.IO) { variantDir(modelId, variantId).deleteRecursively() }
        putState(key, ModelPackState.NotInstalled)
        taskCenter.remove(key)
    }

    // ── 下载主流程 ─────────────────────────────────────────────────────────

    private suspend fun runDownload(spec: AiModelSpec, variant: AiModelVariant) {
        val key = packKey(spec.id, variant.id)
        val dir = variantDir(spec.id, variant.id)
        val displayName = context.getString(displayNameRes(spec.task))
        val thisJob = currentCoroutineContext().job
        try {
            dir.mkdirs()
            val wifiOnly = prefs.wifiOnly.first()
            DiagLog.log("Model", "runDownload $key wifiOnly=$wifiOnly files=${variant.files.size}")

            variant.files.forEach { file ->
                val target = File(dir, file.name)
                val part = File(dir, file.name + PART_SUFFIX)
                // 之前校验通过的文件直接跳过
                if (target.exists() && target.length() == file.size) return@forEach

                val doneBefore = doneBytes(variant, dir)
                publishProgress(key, displayName, doneBefore, variant.totalBytes, file.name, force = true)

                var lastFailure: ModelIOException? = null
                var fetched = false
                for (url in file.candidates()) {
                    try {
                        fetch(url, file, part, wifiOnly) { received ->
                            publishProgress(
                                key, displayName,
                                doneBefore + minOf(received, file.size),
                                variant.totalBytes, file.name,
                                force = false
                            )
                        }
                        fetched = true
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ModelIOException) {
                        lastFailure = e
                        DiagLog.log("Model", "fetch fail ${file.name}: ${e.failure} ${e.detail} <- $url")
                        // 没网 / 需要 Wi-Fi：换源也没用，直接结束
                        if (e.failure == ModelFailure.WIFI_REQUIRED || e.failure == ModelFailure.NO_NETWORK) throw e
                    } catch (e: Exception) {
                        // 超时 / DNS / SSL / 连接重置等：记为网络错误，继续试下一个源
                        lastFailure = ModelIOException(ModelFailure.NETWORK, e.message)
                        DiagLog.log("Model", "fetch exc ${file.name}: ${e.javaClass.simpleName}: ${e.message} <- $url")
                    }
                }
                if (!fetched) throw lastFailure ?: ModelIOException(ModelFailure.UNKNOWN)
            }

            putState(key, ModelPackState.Verifying)
            if (!isCompleteOnDisk(spec, variant)) throw ModelIOException(ModelFailure.CHECKSUM)
            putState(key, ModelPackState.Ready)
            DiagLog.log("Model", "ready $key")
            Timber.tag(TAG).i("模型就绪 %s", key)
        } catch (e: CancellationException) {
            if (isCurrentJob(key, thisJob)) {
                putState(key, ModelPackState.Paused(doneBytes(variant, dir), variant.totalBytes))
            }
            throw e
        } catch (e: ModelIOException) {
            DiagLog.log("Model", "FAILED $key ${e.failure} ${e.detail}")
            putState(key, ModelPackState.Failed(e.failure, e.detail, doneBytes(variant, dir), variant.totalBytes))
        } catch (e: Exception) {
            DiagLog.log("Model", "FAILED(exc) $key ${e.javaClass.simpleName}: ${e.message}")
            Timber.tag(TAG).e(e, "模型下载异常 %s", key)
            putState(
                key,
                ModelPackState.Failed(ModelFailure.UNKNOWN, e.message, doneBytes(variant, dir), variant.totalBytes)
            )
        } finally {
            // 暂停后立刻点「继续」会启动新任务；旧任务收尾时不能动新任务的状态和通知
            if (isCurrentJob(key, thisJob)) taskCenter.remove(key)
        }
    }

    /** 这个包上此刻登记的任务是否就是自己 */
    private suspend fun isCurrentJob(key: String, job: Job): Boolean = jobsLock.withLock { jobs[key] === job }

    /**
     * 从单个地址取一个文件到 [part]。
     * - `.part` 存在就带 `Range` 续传；回 206 追加，回 200 从头写，回 416 且长度刚好则视为已下完；
     * - 边写边喂 SHA-256，写完立即比对清单里的校验值；
     * - 通过后把 `.part` 改名为正式文件。
     */
    private suspend fun fetch(
        url: String,
        file: AiModelFile,
        part: File,
        wifiOnly: Boolean,
        onProgress: (received: Long) -> Unit,
    ) {
        requireNetwork(wifiOnly)

        // 续传起点比清单里的文件还长：多半是换了版本后留下的旧文件，重下
        val resumeFrom = if (part.exists() && part.length() <= file.size) part.length() else 0L
        if (resumeFrom == 0L) part.delete()
        DiagLog.log("Model", "fetch ${file.name} from=$resumeFrom <- $url")

        val digest = MessageDigest.getInstance("SHA-256")
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/octet-stream,*/*")
                // 模型是已压缩的二进制，声明 identity 免得被网关再压一层导致长度 / 校验对不上
                setRequestProperty("Accept-Encoding", "identity")
                if (resumeFrom > 0L) setRequestProperty("Range", "bytes=$resumeFrom-")
                instanceFollowRedirects = true
            }

            val append = when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> true
                HttpURLConnection.HTTP_OK -> false
                HttpURLConnection.HTTP_REQ_TOO_LONG -> {
                    // 416：续传起点已到文件末尾。刚好等于预期大小就交给校验，否则重下
                    if (resumeFrom == file.size) {
                        hashExisting(part, digest)
                        verifyAndPublish(part, file, digest)
                        return
                    }
                    part.delete()
                    throw ModelIOException(ModelFailure.NETWORK, "range not satisfiable")
                }
                else -> throw ModelIOException(ModelFailure.HTTP, code.toString())
            }

            val contentType = connection.contentType.orEmpty()
            if (contentType.contains("text/html", ignoreCase = true)) {
                throw ModelIOException(ModelFailure.HTML_PAGE)
            }

            val startAt = if (append) resumeFrom else 0L
            if (append) {
                hashExisting(part, digest)
            } else {
                part.delete()
            }

            var received = 0L
            connection.inputStream.use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        received += read
                        if (startAt + received > file.size) {
                            // 镜像把别的东西当成文件发回来了，再写下去也没意义
                            throw ModelIOException(ModelFailure.TOO_LARGE)
                        }
                        onProgress(received)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }

            if (part.length() != file.size) {
                throw ModelIOException(ModelFailure.NETWORK, "truncated ${part.length()}/${file.size}")
            }
            verifyAndPublish(part, file, digest)
        } finally {
            connection?.disconnect()
        }
    }

    private fun hashExisting(part: File, digest: MessageDigest) {
        part.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
    }

    private fun verifyAndPublish(part: File, file: AiModelFile, digest: MessageDigest) {
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(file.sha256, ignoreCase = true)) {
            part.delete()
            throw ModelIOException(ModelFailure.CHECKSUM, file.name)
        }
        val target = File(part.parentFile, file.name)
        target.delete()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
    }

    /** 请求前检查网络；不满足直接抛出，不消耗移动数据 */
    private fun requireNetwork(wifiOnly: Boolean) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
        if (capabilities == null ||
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        ) {
            throw ModelIOException(ModelFailure.NO_NETWORK)
        }
        val unmetered = !manager.isActiveNetworkMetered
        val wifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        if (wifiOnly && !unmetered && !wifi) {
            throw ModelIOException(ModelFailure.WIFI_REQUIRED)
        }
    }

    // ── 状态与进度 ─────────────────────────────────────────────────────────

    private fun publishProgress(
        key: String,
        displayName: String,
        done: Long,
        total: Long,
        currentFile: String,
        force: Boolean,
    ) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - (lastPublish[key] ?: 0L) < PROGRESS_INTERVAL_MS && done < total) return
        lastPublish[key] = now
        val progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else -1f
        putState(key, ModelPackState.Downloading(progress, done, total, currentFile))
        taskCenter.upsert(
            AiTaskInfo(
                id = key,
                type = AiTaskType.DOWNLOAD,
                title = context.getString(R.string.ai_task_download_title),
                text = "$displayName · ${(progress * 100).toInt().coerceIn(0, 100)}%",
                progress = progress,
            )
        )
    }

    private fun putState(key: String, state: ModelPackState) {
        _states.update { it + (key to state) }
    }

    /** 已落盘的字节数：正式文件算全部，`.part` 算已下载的部分 */
    private fun doneBytes(variant: AiModelVariant, dir: File): Long =
        variant.files.sumOf { file ->
            val target = File(dir, file.name)
            when {
                target.exists() -> file.size
                else -> File(dir, file.name + PART_SUFFIX).length()
            }
        }

    private fun isCompleteOnDisk(spec: AiModelSpec, variant: AiModelVariant): Boolean {
        val dir = variantDir(spec.id, variant.id)
        return variant.files.all { file ->
            File(dir, file.name).let { it.exists() && it.length() == file.size }
        }
    }

    private fun displayNameRes(task: String): Int = when (task) {
        TASK_SEPARATION -> R.string.ai_ondevice_model_separation
        else -> R.string.ai_ondevice_model_depth
    }

    companion object {
        private const val TAG = "ModelManager"
        private const val MODELS_DIR = "models"
        private const val PART_SUFFIX = ".part"
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 45_000
        private const val PROGRESS_INTERVAL_MS = 300L
        private const val BUFFER_SIZE = 64 * 1024

        /** 用途标识，与 `ai_models.json` 的 task 字段一致 */
        const val TASK_COVER_DEPTH = "cover_depth"
        const val TASK_SEPARATION = "separation"

        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/150.0.0.0 Mobile Safari/537.36"
    }
}
