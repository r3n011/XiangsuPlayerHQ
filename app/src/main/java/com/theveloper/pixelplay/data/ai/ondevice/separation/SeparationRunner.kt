package com.theveloper.pixelplay.data.ai.ondevice.separation

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.ai.ondevice.AiModelSpec
import com.theveloper.pixelplay.data.ai.ondevice.AiModelVariant
import com.theveloper.pixelplay.data.ai.ondevice.AiTaskCenter
import com.theveloper.pixelplay.data.ai.ondevice.AiTaskInfo
import com.theveloper.pixelplay.data.ai.ondevice.AiTaskType
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.data.ai.ondevice.ModelManager
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiEngine
import com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiPreferences
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.navidrome.NavidromeRepository
import com.theveloper.pixelplay.data.netease.NeteaseRepository
import com.theveloper.pixelplay.data.preferences.MusicQualityCatalog
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.qqmusic.QqMusicRepository
import com.theveloper.pixelplay.data.service.ai.AiTaskService
import com.theveloper.pixelplay.data.service.player.DualPlayerEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber

/**
 * 人声分离的执行器：解码 → 重采样到 44.1kHz → Spleeter 2stems → 写 `vocals.wav` / `accompaniment.wav`。
 *
 * - **只由用户手动启动**：唯一入口是确认弹层里点「开始分离」（[startSeparation]），没有任何队列或预热；
 * - 跑在进程级作用域里，由 [AiTaskService] 的前台通知兜住后台存活，进度写回 [SeparationJobStore]；
 * - 任务结束（成功 / 失败 / 取消）即关闭两个 ONNX 会话；
 * - 被杀掉的进程留下的「运行中」任务在下次启动时是「已中断」，由用户点「继续」才会重跑。
 */
@Singleton
class SeparationRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelManager: ModelManager,
    private val jobStore: SeparationJobStore,
    private val taskCenter: AiTaskCenter,
    private val prefs: OnDeviceAiPreferences,
    // 在线音源：解析直链的依赖与 MusicDownloadService 同一套（自定义 scheme 走播放引擎，其余走各平台仓库）
    private val neteaseRepository: Provider<NeteaseRepository>,
    private val qqMusicRepository: Provider<QqMusicRepository>,
    private val navidromeRepository: Provider<NavidromeRepository>,
    private val playerEngine: Provider<DualPlayerEngine>,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val okHttpClient: OkHttpClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val active = ConcurrentHashMap<String, Job>()
    private val lastProgressAt = ConcurrentHashMap<String, Long>()

    /** 当前可用的分离模型（未下载返回 null） */
    fun readyModel(): Pair<AiModelSpec, AiModelVariant>? =
        modelManager.readyPack(ModelManager.TASK_SEPARATION, "")

    /** 这套歌曲是不是已经有在跑的任务 */
    fun activeJobForSong(songId: String): String? =
        active.entries.firstOrNull { (id, job) ->
            job.isActive && jobStore.get(id)?.songId == songId
        }?.key

    /**
     * 唯一的启动入口：确认弹层里点「开始分离」时调用。
     * 返回任务 id；引擎不可用 / 模型未下载 / 正在跑同一首歌时返回已有任务 id 或 null。
     */
    fun startSeparation(song: Song): String? {
        DiagLog.log(
            "Sep",
            "start song=${song.id} online=${song.isOnline} localPath=${song.localFilePath?.take(40)} path=${song.path.take(40)} engine=${OnDeviceAiEngine.isSupported()} model=${readyModel()?.second?.id}"
        )
        if (!OnDeviceAiEngine.isSupported()) return null
        if (!com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiFeatureGate.enabled) return null
        if (readyModel() == null) return null
        activeJobForSong(song.id)?.let { return it }
        val now = System.currentTimeMillis()
        val needsOnlineDownload = song.isOnline && song.localFilePath.isNullOrBlank()
        // 同一首歌之前调过的混音音量接着用，不因为重新分离又回到默认 1.0
        val previous = jobStore.jobs.value.firstOrNull { it.songId == song.id && it.isCompleted }
        val job = SeparationJob(
            id = "sep_" + UUID.randomUUID().toString().take(13),
            songId = song.id,
            title = song.title,
            artist = song.displayArtist,
            albumArtUri = song.albumArtUriString,
            sourcePath = if (needsOnlineDownload) "" else (song.localFilePath?.takeIf { it.isNotBlank() } ?: song.path),
            sourceUri = if (needsOnlineDownload) null else song.contentUriString,
            isOnline = needsOnlineDownload,
            contentUri = song.contentUriString,
            neteaseId = song.neteaseId,
            qqMusicMid = song.qqMusicMid,
            navidromeId = song.navidromeId,
            mixVocalVolume = previous?.mixVocalVolume ?: 1f,
            mixAccompanimentVolume = previous?.mixAccompanimentVolume ?: 1f,
            createdAt = now,
            updatedAt = now,
            status = SeparationJob.STATUS_RUNNING,
            progress = 0f,
        )
        jobStore.save(job)
        launch(job)
        return job.id
    }

    /** 「继续」一个已中断的任务（用户手动点）：重新跑一遍 */
    fun resume(jobId: String) {
        val job = jobStore.get(jobId) ?: return
        if (active[jobId]?.isActive == true) return
        val resumed = job.copy(
            status = SeparationJob.STATUS_RUNNING,
            progress = 0f,
            error = null,
            updatedAt = System.currentTimeMillis(),
        )
        jobStore.save(resumed)
        launch(resumed)
    }

    fun cancel(jobId: String) {
        active[jobId]?.cancel()
    }

    /** 删除任务及其实物文件；在跑的先取消并等它收尾 */
    fun delete(jobId: String) {
        active[jobId]?.cancel()
        val job = active[jobId]
        scope.launch {
            runCatching { job?.join() }
            jobStore.delete(jobId)
            taskCenter.remove(jobId)
        }
    }

    private fun launch(job: SeparationJob) {
        taskCenter.upsert(
            AiTaskInfo(
                id = job.id,
                type = AiTaskType.SEPARATION,
                title = context.getString(R.string.ai_sep_task_title),
                text = job.title,
                progress = 0f,
            )
        )
        AiTaskService.start(context)
        active[job.id] = scope.launch { run(job) }
    }

    private suspend fun run(initial: SeparationJob) {
        val jobId = initial.id
        val dir = jobStore.jobDir(jobId)
        val vocalsFile = File(dir, "vocals.wav")
        val accFile = File(dir, "accompaniment.wav")
        val coroutineJob = currentCoroutineContext().job
        var separator: SpleeterSeparator? = null
        val pack = readyModel()
        try {
            if (pack == null) throw IllegalStateException(context.getString(R.string.ai_sep_error_no_model))
            val (spec, variant) = pack
            val vocalsModel = modelManager.file(spec.id, variant.id, "vocals")
                ?: throw IllegalStateException(context.getString(R.string.ai_sep_error_no_model))
            val accModel = modelManager.file(spec.id, variant.id, "accompaniment")
                ?: throw IllegalStateException(context.getString(R.string.ai_sep_error_no_model))

            updateProgress(jobId, 0.01f, force = true)
            val decoded = withContext(Dispatchers.IO) {
                val decodePath: String
                val decodeUri: String?
                if (initial.isOnline) {
                    // 在线音源：解析直链 → 下载到任务目录的临时文件（source.cache）→ 解码；结束在 finally 删除
                    val url = resolveOnlineStreamUrl(initial)
                        ?: throw IllegalStateException(context.getString(R.string.ai_sep_error_online_resolve))
                    DiagLog.log("Sep", "online resolve job=$jobId ok=${url.take(48)}…")
                    val cache = jobStore.sourceCacheFile(jobId)
                    try {
                        downloadSourceFile(url, cache, coroutineJob) { fraction ->
                            updateProgress(jobId, 0.01f + 0.05f * fraction, force = false)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        throw IllegalStateException(
                            context.getString(R.string.ai_sep_error_online_download, e.message ?: e.javaClass.simpleName)
                        )
                    }
                    decodePath = cache.absolutePath
                    decodeUri = null
                } else {
                    decodePath = initial.sourcePath
                    decodeUri = initial.sourceUri
                }
                coroutineJob.ensureActive()
                PcmExtractor.decode(context, decodePath, decodeUri)
            }
            DiagLog.log("Sep", "decoded job=$jobId rate=${decoded.sampleRate} samples=${decoded.left.size}")
            coroutineJob.ensureActive()
            if (decoded.left.isEmpty()) throw IllegalStateException(context.getString(R.string.ai_sep_error_decode))

            updateProgress(jobId, 0.07f, force = true)
            val left: FloatArray
            val right: FloatArray
            if (decoded.sampleRate == SpleeterDsp.SAMPLE_RATE) {
                left = decoded.left
                right = decoded.right
            } else {
                left = Resampler.resample(decoded.left, decoded.sampleRate, SpleeterDsp.SAMPLE_RATE)
                right = Resampler.resample(decoded.right, decoded.sampleRate, SpleeterDsp.SAMPLE_RATE)
            }
            coroutineJob.ensureActive()
            if (left.isEmpty()) throw IllegalStateException(context.getString(R.string.ai_sep_error_decode))
            val durationMs = left.size * 1000L / SpleeterDsp.SAMPLE_RATE

            updateProgress(jobId, 0.08f, force = true)
            separator = SpleeterSeparator.open(vocalsModel, accModel)
            DiagLog.log("Sep", "sessions open job=$jobId splits=${splitsPerRun()}")
            val vocalsWriter = WavWriter(vocalsFile, SpleeterDsp.SAMPLE_RATE, 2, left.size)
            val accWriter = WavWriter(accFile, SpleeterDsp.SAMPLE_RATE, 2, left.size)
            try {
                separator.separate(
                    left = left,
                    right = right,
                    vocalsOut = vocalsWriter,
                    accompanimentOut = accWriter,
                    splitsPerRun = splitsPerRun(),
                    checkCancelled = {
                        if (!coroutineJob.isActive) throw CancellationException("separation cancelled")
                    },
                    onProgress = { done, total ->
                        val fraction = 0.08f + 0.92f * (done.toFloat() / total.coerceAtLeast(1))
                        updateProgress(jobId, fraction, force = false)
                    },
                )
            } finally {
                vocalsWriter.close()
                accWriter.close()
            }

            jobStore.update(jobId) {
                it.copy(
                    status = SeparationJob.STATUS_COMPLETED,
                    progress = 1f,
                    durationMs = durationMs,
                    error = null,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            DiagLog.log("Sep", "done job=$jobId durationMs=$durationMs")
            Timber.tag(TAG).i("人声分离完成 %s（%d ms）", jobId, durationMs)
        } catch (e: CancellationException) {
            vocalsFile.delete()
            accFile.delete()
            jobStore.update(jobId) {
                it.copy(
                    status = SeparationJob.STATUS_CANCELLED,
                    progress = 0f,
                    error = null,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            throw e
        } catch (e: Throwable) {
            DiagLog.log("Sep", "FAILED job=$jobId ${e.javaClass.simpleName}: ${e.message}")
            Timber.tag(TAG).e(e, "人声分离失败 %s", jobId)
            vocalsFile.delete()
            accFile.delete()
            jobStore.update(jobId) {
                it.copy(
                    status = SeparationJob.STATUS_FAILED,
                    error = e.message ?: e.javaClass.simpleName,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            if (pack != null && (e is ai.onnxruntime.OrtException || e is LinkageError)) {
                val (spec, variant) = pack
                prefs.markIncompatible("${spec.id}/${variant.id}")
            }
        } finally {
            runCatching { separator?.close() }
            // 在线歌曲下载的临时源文件无论如何都删掉，不留缓存垃圾
            if (initial.isOnline) runCatching { jobStore.sourceCacheFile(jobId).delete() }
            active.remove(jobId)
            lastProgressAt.remove(jobId)
            taskCenter.remove(jobId)
        }
    }

    /** 更新某次已完成任务的混音音量（人声 / 伴奏 0..2）并持久化 */
    fun setMix(jobId: String, vocalVolume: Float, accompanimentVolume: Float) {
        jobStore.updateMix(jobId, vocalVolume, accompanimentVolume)
    }

    /**
     * 解析在线歌曲的音频直链，顺序与 MusicDownloadService 一致：
     * 1. contentUri 本身就是 http(s) 直链 → 直接用；
     * 2. 自定义 scheme（netease://、qqmusic://、cloud://、kgaudio://、bilibili:// …）→ 播放引擎解析；
     * 3. 各平台官方 API（网易云 / QQ / Navidrome），按用户音质档位向下回退。
     */
    private suspend fun resolveOnlineStreamUrl(job: SeparationJob): String? {
        val contentUri = job.contentUri
        if (!contentUri.isNullOrBlank()) {
            if (contentUri.startsWith("http://", ignoreCase = true) ||
                contentUri.startsWith("https://", ignoreCase = true)
            ) {
                return contentUri
            }
            if (ONLINE_CUSTOM_SCHEMES.any { contentUri.startsWith(it, ignoreCase = true) }) {
                runCatching {
                    playerEngine.get().resolveCloudUri(Uri.parse(contentUri))
                        .toString().takeIf { it.startsWith("http", ignoreCase = true) }
                }.onSuccess { if (it != null) return it }
                    .onFailure { Timber.tag(TAG).w(it, "在线源直链解析失败 %s", contentUri) }
            }
        }
        val quality = readQualityPreference()
        return when {
            job.neteaseId != null -> neteaseRepository.get()
                .getSongUrl(job.neteaseId, MusicQualityCatalog.neteaseLevelFor(quality)).getOrNull()
            job.qqMusicMid != null -> qqMusicRepository.get().getSongUrl(job.qqMusicMid, quality).getOrNull()
            job.navidromeId != null -> navidromeRepository.get().getStreamUrl(job.navidromeId)
            else -> null
        }
    }

    private suspend fun readQualityPreference(): String {
        val downloadQuality = runCatching { userPreferencesRepository.downloadQualityValueFlow.first() }
            .getOrDefault(MusicQualityCatalog.FOLLOW_PLAYBACK)
        if (downloadQuality.isNotBlank() && downloadQuality != MusicQualityCatalog.FOLLOW_PLAYBACK) {
            return downloadQuality
        }
        return runCatching { userPreferencesRepository.musicQualityValueFlow.first() }.getOrDefault("320k")
    }

    /** 把在线音频流下载到 [target]；下载进度 0..1 回调，过程检查协程取消 */
    private suspend fun downloadSourceFile(
        url: String,
        target: File,
        coroutineJob: Job,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        target.delete()
        val request = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").get().build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("empty body")
                val total = body.contentLength()
                var written = 0L
                var lastReported = -1
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineJob.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            written += read
                            if (total > 0) {
                                val pct = ((written * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct / 100f)
                                }
                            }
                        }
                    }
                }
                if (written <= 0L) throw IOException("empty stream")
                onProgress(1f)
            }
        } catch (e: Throwable) {
            runCatching { target.delete() }
            throw e
        }
    }

    private fun updateProgress(jobId: String, progress: Float, force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val last = lastProgressAt[jobId] ?: 0L
        if (!force && now - last < PROGRESS_INTERVAL_MS) {
            // 写盘节流，但通知里的进度每次都刷新（纯内存操作）
            taskCenter.update(jobId) { it?.copy(progress = progress) }
            return
        }
        lastProgressAt[jobId] = now
        val job = jobStore.get(jobId) ?: return
        jobStore.save(job.copy(progress = progress, updatedAt = System.currentTimeMillis()))
        taskCenter.update(jobId) { it?.copy(progress = progress) }
    }

    /** 内存宽的机器一次跑 2 块更快，内存紧的降到 1 块 */
    private fun splitsPerRun(): Int {
        val maxMemory = Runtime.getRuntime().maxMemory()
        return if (maxMemory >= 384L * 1024 * 1024) 2 else 1
    }

    private companion object {
        const val TAG = "SeparationRunner"
        const val PROGRESS_INTERVAL_MS = 900L
        val ONLINE_CUSTOM_SCHEMES = listOf(
            "cloud://", "netease://", "qqmusic://", "qq://", "kw://", "kg://", "mg://",
            "kgaudio://", "bilibili://", "navidrome://", "jellyfin://", "gdrive://", "telegram://"
        )
    }
}
