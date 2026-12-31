package com.theveloper.pixelplay.data.ai.ondevice.depth

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.theveloper.pixelplay.data.ai.ondevice.AiModelSpec
import com.theveloper.pixelplay.data.ai.ondevice.AiModelVariant
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.data.ai.ondevice.ModelManager
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiEngine
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiPreferences
import com.theveloper.pixelplay.data.ai.ondevice.firstTensorAsFloats
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/** 一张封面的景深图：[DEPTH_MAP_SIZE]×[DEPTH_MAP_SIZE]，行主序，0 = 最远，1 = 最近 */
data class DepthFrame(val key: String, val map: FloatArray)

const val DEPTH_MAP_SIZE = 256

/**
 * 封面景深推理：封面 → 518×518 → Depth Anything V2 Small（ONNX）→ 归一化 → 256×256 的景深图。
 *
 * - **只在被要求时才算**：什么时候算由 [decideDepth] 决定，这里不监听任何状态。
 * - 结果落盘到 `filesDir/ai/ondevice/depth/{key}.bin`（每像素 1 字节），同一张封面只算一次；
 *   内存里留最近 8 张。算失败的封面进负缓存，不反复重试。
 * - 模型在本机跑不起来（建不了会话 / 推理报错）时把这个「模型/版本」记为不兼容，界面据此提示换版本。
 */
@Singleton
class DepthEstimator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelManager: ModelManager,
    private val prefs: OnDeviceAiPreferences,
) {
    private val depthDir: File get() = File(File(File(context.filesDir, "ai"), "ondevice"), "depth")

    /** ORT 环境；引擎不可用时为 null（只初始化一次） */
    private val ortEnv: OrtEnvironment? by lazy {
        OnDeviceAiEngine.guard { OrtEnvironment.getEnvironment() }
            .onFailure { Timber.tag(TAG).w(it, "ONNX Runtime 初始化失败，封面景深不可用") }
            .getOrNull()
    }

    /** 已建好的会话：模型图路径 → 会话。换版本时关掉旧的 */
    @Volatile
    private var session: Pair<String, OrtSession>? = null
    private val inferenceLock = Mutex()

    private val memoryCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, DepthFrame>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DepthFrame>?): Boolean =
                size > MEMORY_CACHE_ENTRIES
        }
    )
    private val failedKeys = Collections.synchronizedSet(LinkedHashSet<String>())

    /** 自动管理（默认开）：超容量自动淘汰最旧景深 + 闲置自动释放推理会话；关闭后全部保留到手动静止清理 */
    @Volatile
    private var autoManage = true

    fun setAutoManage(enabled: Boolean) {
        autoManage = enabled
        if (enabled) runCatching { trimDiskCache() }
    }

    /** 内存里有没有这张封面的景深（不算磁盘、不推理） */
    fun peek(key: String): DepthFrame? = memoryCache[key]

    /** 内存或磁盘里有这张封面的景深（不推理） */
    fun hasCache(key: String): Boolean =
        memoryCache.containsKey(key) || (key !in failedKeys && fileFor(key).exists())

    /** 取已有的景深（内存 → 磁盘），不推理 */
    suspend fun cachedFrame(key: String): DepthFrame? {
        memoryCache[key]?.let { return it }
        return loadFromDisk(key)?.also { memoryCache[key] = it }
    }

    /**
     * 取某张封面的景深图：内存 → 磁盘 → 推理。拿不到（没封面、推理失败、引擎不可用）返回 null。
     *
     * @param key 封面的缓存键（见 [coverCacheKey]）
     * @param pack 已就绪的模型包；null 表示模型还没下载
     */
    suspend fun depthFor(key: String, coverUri: String?, pack: Pair<AiModelSpec, AiModelVariant>?): DepthFrame? {
        memoryCache[key]?.let { return it }
        if (key in failedKeys) return null
        loadFromDisk(key)?.let { frame ->
            memoryCache[key] = frame
            return frame
        }
        if (coverUri.isNullOrBlank()) return null
        val (spec, variant) = pack ?: return null
        val graphFile = modelManager.file(spec.id, variant.id, ROLE_GRAPH) ?: return null
        DiagLog.log(
            "Depth",
            "depthFor key=${key.take(8)} uri=${coverUri.take(48)} model=${variant.id} graph=${graphFile.name} exists=${graphFile.exists()} env=${ortEnv != null}"
        )
        if (!graphFile.exists()) return null

        val inputShape = spec.inputShape?.takeIf { it.isNotEmpty() }?.toLongArray()
            ?: DEFAULT_INPUT_SHAPE
        val result = runCatching { infer(graphFile, coverUri, inputShape, spec.invertDepth) }
            .recoverCatching { error ->
                // 新版本第一次加载时旧会话可能已经失效，关掉重建一次
                if (error !is Exception) throw error
                closeSession()
                infer(graphFile, coverUri, inputShape, spec.invertDepth)
            }
        val error = result.exceptionOrNull()
        if (error != null) {
            DiagLog.log("Depth", "infer FAILED ${error.javaClass.simpleName}: ${error.message}")
            Timber.tag(TAG).w(error, "封面景深推理失败 key=%s", key)
            markFailed(key, "${spec.id}/${variant.id}", error)
            return null
        }
        val map = result.getOrThrow()
        DiagLog.log("Depth", "infer OK key=${key.take(8)}")
        failedKeys.remove(key)
        val frame = DepthFrame(key, map)
        memoryCache[key] = frame
        runCatching { saveToDisk(key, map) }
            .onFailure { Timber.tag(TAG).w(it, "景深图写盘失败（不影响使用）") }
        return frame
    }

    /** 景深缓存目录占用的字节数 */
    fun cacheBytes(): Long =
        depthDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    fun clearCache() {
        memoryCache.clear()
        failedKeys.clear()
        depthDir.listFiles()?.forEach { it.delete() }
    }

    /** 关掉推理会话，释放模型占用的内存；下次需要时自动重建。失败负缓存一并清掉，给重试机会 */
    fun releaseEngine() {
        closeSession()
        failedKeys.clear()
    }

    // ── 推理 ───────────────────────────────────────────────────────────────

    private suspend fun infer(
        graphFile: File,
        coverUri: String,
        inputShape: LongArray,
        invertDepth: Boolean,
    ): FloatArray {
        val bitmap = loadBitmap(coverUri) ?: throw IllegalStateException("cover not loadable: $coverUri")
        return inferenceLock.withLock {
            withContext(Dispatchers.Default) {
                val env = ortEnv ?: throw IllegalStateException("ONNX Runtime unavailable")
                val ortSession = sessionFor(env, graphFile)
                OnnxTensor.createTensor(
                    env,
                    preprocess(bitmap),
                    inputShape
                ).use { input ->
                    ortSession.run(mapOf(INPUT_NAME to input)).use { outputs ->
                        val (raw, shape) = outputs.firstTensorAsFloats()
                        val height = shape[shape.size - 2].toInt()
                        val width = shape[shape.size - 1].toInt()
                        normalizeAndDownsample(raw, height, width, invertDepth)
                    }
                }
            }
        }
    }

    private fun sessionFor(env: OrtEnvironment, graphFile: File): OrtSession {
        session?.let { (path, existing) -> if (path == graphFile.absolutePath) return existing }
        closeSession()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(INTRA_OP_THREADS)
            // 外置权重文件（model_fp16.onnx_data）与图同目录，ORT 按图的路径解析
        }
        val created = env.createSession(graphFile.absolutePath, options)
        options.close()
        session = graphFile.absolutePath to created
        return created
    }

    private fun closeSession() {
        session?.let { (_, existing) -> runCatching { existing.close() } }
        session = null
    }

    private suspend fun loadBitmap(coverUri: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(coverUri)
                .size(INPUT_SIZE)
                .allowHardware(false)
                .build()
            (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
        }.onFailure { Timber.tag(TAG).w(it, "封面读取失败 %s", coverUri) }.getOrNull()
    }

    /** HWC 像素 → CHW float，按 ImageNet 均值 / 标准差归一化（Depth Anything 的预处理） */
    private fun preprocess(bitmap: Bitmap): FloatBuffer {
        val scaled = if (bitmap.width == INPUT_SIZE && bitmap.height == INPUT_SIZE) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        }
        val plane = INPUT_SIZE * INPUT_SIZE
        val pixels = IntArray(plane)
        scaled.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        val out = FloatBuffer.allocate(3 * plane)
        for (i in 0 until plane) {
            val p = pixels[i]
            out.put(i, ((p shr 16 and 0xFF) / 255f - IMAGENET_MEAN_R) / IMAGENET_STD_R)
            out.put(plane + i, ((p shr 8 and 0xFF) / 255f - IMAGENET_MEAN_G) / IMAGENET_STD_G)
            out.put(2 * plane + i, ((p and 0xFF) / 255f - IMAGENET_MEAN_B) / IMAGENET_STD_B)
        }
        return out
    }

    /**
     * 整图 min-max 归一化到 0..1（大 = 近），再按区域平均缩到 256×256。
     * [invert] = true 用于输出「距离」的模型（Depth Anything V3：大 = 远，取反后统一成大 = 近）。
     */
    internal fun normalizeAndDownsample(
        raw: FloatArray,
        height: Int,
        width: Int,
        invert: Boolean = false,
    ): FloatArray {
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        for (v in raw) {
            if (v.isNaN()) continue
            if (v < min) min = v
            if (v > max) max = v
        }
        val range = (max - min).takeIf { it > 1e-6f } ?: 1f
        val out = FloatArray(DEPTH_MAP_SIZE * DEPTH_MAP_SIZE)
        for (y in 0 until DEPTH_MAP_SIZE) {
            val y0 = y * height / DEPTH_MAP_SIZE
            val y1 = maxOf(y0 + 1, (y + 1) * height / DEPTH_MAP_SIZE)
            for (x in 0 until DEPTH_MAP_SIZE) {
                val x0 = x * width / DEPTH_MAP_SIZE
                val x1 = maxOf(x0 + 1, (x + 1) * width / DEPTH_MAP_SIZE)
                var sum = 0f
                var count = 0
                var index = y0 * width + x0
                for (yy in y0 until y1) {
                    for (xx in x0 until x1) {
                        sum += raw[index++]
                        count++
                    }
                    index += width - (x1 - x0)
                }
                val normalized = ((sum / count) - min) / range
                out[y * DEPTH_MAP_SIZE + x] = if (invert) 1f - normalized else normalized
            }
        }
        return out
    }

    // ── 磁盘缓存 ───────────────────────────────────────────────────────────

    private fun fileFor(key: String) = File(depthDir, "$key.bin")

    private fun loadFromDisk(key: String): DepthFrame? {
        val file = fileFor(key)
        if (!file.exists() || file.length() != (DEPTH_MAP_SIZE * DEPTH_MAP_SIZE).toLong()) return null
        return runCatching {
            val bytes = file.readBytes()
            DepthFrame(key, FloatArray(bytes.size) { (bytes[it].toInt() and 0xFF) / 255f })
        }.getOrNull()
    }

    private fun saveToDisk(key: String, map: FloatArray) {
        depthDir.mkdirs()
        val bytes = ByteArray(map.size) { ((map[it].coerceIn(0f, 1f)) * 255f + 0.5f).toInt().toByte() }
        fileFor(key).writeBytes(bytes)
        trimDiskCache()
    }

    /** 磁盘缓存上限：超出时删最旧的（自动管理关闭时跳过，全部保留） */
    private fun trimDiskCache() {
        if (!autoManage) return
        val files = depthDir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= DISK_CACHE_MAX_BYTES) return
        files.sortedBy { it.lastModified() }.forEach { file ->
            if (total <= DISK_CACHE_MAX_BYTES) return
            total -= file.length()
            file.delete()
        }
    }

    private suspend fun markFailed(key: String, packKey: String, error: Throwable) {
        if (failedKeys.size >= FAILED_CACHE_MAX) {
            synchronized(failedKeys) { failedKeys.remove(failedKeys.first()) }
        }
        failedKeys += key
        // 建不了会话 / 推理直接报错：多半是这个版本在本机跑不了（半精度不支持等）
        val incompatible = error is ai.onnxruntime.OrtException ||
            error is LinkageError ||
            error.cause is ai.onnxruntime.OrtException
        if (incompatible) prefs.markIncompatible(packKey)
    }

    companion object {
        private const val TAG = "DepthEstimator"
        const val INPUT_SIZE = 518
        const val INPUT_NAME = "pixel_values"
        val DEFAULT_INPUT_SHAPE = longArrayOf(1L, 3L, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        const val ROLE_GRAPH = "graph"
        private const val INTRA_OP_THREADS = 4
        private const val MEMORY_CACHE_ENTRIES = 8
        private const val DISK_CACHE_MAX_BYTES = 16L * 1024 * 1024      // 256 张
        private const val FAILED_CACHE_MAX = 64
        private const val IMAGENET_MEAN_R = 0.485f
        private const val IMAGENET_MEAN_G = 0.456f
        private const val IMAGENET_MEAN_B = 0.406f
        private const val IMAGENET_STD_R = 0.229f
        private const val IMAGENET_STD_G = 0.224f
        private const val IMAGENET_STD_B = 0.225f

        /** 封面缓存键：歌曲 id + 封面地址 + 修改时间的 SHA-256。不读封面字节，开销恒定 */
        fun coverCacheKey(songId: String, artUri: String?, dateModified: Long): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$songId|$artUri|$dateModified".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
