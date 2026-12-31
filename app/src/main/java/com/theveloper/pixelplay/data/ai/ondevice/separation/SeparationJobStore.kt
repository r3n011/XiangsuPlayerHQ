package com.theveloper.pixelplay.data.ai.ondevice.separation

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber

/** 一次人声分离任务。存 `filesDir/ai/jobs/{id}/meta.json`，产物是同目录的 vocals.wav / accompaniment.wav */
@Serializable
data class SeparationJob(
    val id: String,
    val songId: String,
    val title: String,
    val artist: String = "",
    val albumArtUri: String? = null,
    /** 源音频位置（本地曲库的 path / content URI），续跑时用 */
    val sourcePath: String = "",
    val sourceUri: String? = null,
    val createdAt: Long,
    val updatedAt: Long = 0,
    val status: String = STATUS_RUNNING,
    /** 0..1 */
    val progress: Float = 0f,
    val error: String? = null,
    val durationMs: Long = 0,
    /** 来源是在线歌曲（未下载到本机）：运行时先解析直链下载到临时文件，结束自动删除 */
    val isOnline: Boolean = false,
    val contentUri: String? = null,
    val neteaseId: Long? = null,
    val qqMusicMid: String? = null,
    val navidromeId: String? = null,
    /** 混音预览音量倍率（0..2），默认 1；在混音面板调整后记住 */
    val mixVocalVolume: Float = 1f,
    val mixAccompanimentVolume: Float = 1f,
) {
    val isRunning: Boolean get() = status == STATUS_RUNNING
    val isCompleted: Boolean get() = status == STATUS_COMPLETED
    val isInterrupted: Boolean get() = status == STATUS_INTERRUPTED

    companion object {
        const val STATUS_RUNNING = "running"
        const val STATUS_COMPLETED = "completed"
        const val STATUS_FAILED = "failed"
        const val STATUS_INTERRUPTED = "interrupted"
        const val STATUS_CANCELLED = "cancelled"
    }
}

/**
 * 分离任务的持久化：每个任务一个目录 `filesDir/ai/jobs/{id}/`，状态写 `meta.json`。
 *
 * 不建 Room 表（工作区有未提交的库改动，不往上叠迁移）。进程启动时把上次没跑完（status=running）
 * 的任务标成「已中断」——**不自动恢复**，要用户在结果页点「继续」。
 */
@Singleton
class SeparationJobStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val jobsRoot: File get() = File(File(context.filesDir, "ai"), "jobs")

    private val _jobs = MutableStateFlow<List<SeparationJob>>(emptyList())
    val jobs: StateFlow<List<SeparationJob>> = _jobs.asStateFlow()

    init {
        val restored = readAll().map { job ->
            if (job.status == SeparationJob.STATUS_RUNNING) {
                job.copy(status = SeparationJob.STATUS_INTERRUPTED, error = null)
                    .also { save(it) }
            } else {
                job
            }
        }
        _jobs.value = restored
    }

    fun jobDir(id: String): File = File(jobsRoot, id).apply { mkdirs() }
    fun vocalsFile(id: String): File = File(jobDir(id), VOCALS_FILE)
    fun accompanimentFile(id: String): File = File(jobDir(id), ACCOMPANIMENT_FILE)
    /** 在线歌曲分离时下载的临时源文件；运行结束（成功 / 失败 / 取消）一律删除 */
    fun sourceCacheFile(id: String): File = File(jobDir(id), SOURCE_CACHE_FILE)

    fun get(id: String): SeparationJob? = _jobs.value.firstOrNull { it.id == id }

    /** 某个任务在本机的产物占用（字节） */
    fun outputBytes(id: String): Long =
        listOf(vocalsFile(id), accompanimentFile(id)).sumOf { if (it.exists()) it.length() else 0L }

    /** 所有任务目录里残留的临时源文件总大小 */
    fun tempCacheBytes(): Long {
        val dirs = jobsRoot.listFiles()?.filter { it.isDirectory } ?: return 0L
        return dirs.sumOf { dir ->
            File(dir, SOURCE_CACHE_FILE).let { if (it.exists()) it.length() else 0L }
        }
    }

    /** 删除所有残留的临时源文件，返回释放的字节数 */
    fun clearTempFiles(): Long {
        val dirs = jobsRoot.listFiles()?.filter { it.isDirectory } ?: return 0L
        var freed = 0L
        dirs.forEach { dir ->
            val tmp = File(dir, SOURCE_CACHE_FILE)
            if (tmp.exists()) {
                freed += tmp.length()
                runCatching { tmp.delete() }
            }
        }
        return freed
    }

    /** 更新某次任务的混音音量并持久化 */
    @Synchronized
    fun updateMix(id: String, vocalVolume: Float, accompanimentVolume: Float) {
        update(id) {
            it.copy(
                mixVocalVolume = vocalVolume.coerceIn(0f, 2f),
                mixAccompanimentVolume = accompanimentVolume.coerceIn(0f, 2f)
            )
        }
    }

    @Synchronized
    fun save(job: SeparationJob) {
        runCatching {
            File(jobDir(job.id), META_FILE).writeText(json.encodeToString(SeparationJob.serializer(), job))
        }.onFailure { Timber.tag(TAG).w(it, "写入分离任务信息失败 %s", job.id) }
        _jobs.update { list -> (list.filterNot { it.id == job.id } + job).sortedByDescending { it.createdAt } }
    }

    @Synchronized
    fun update(id: String, transform: (SeparationJob) -> SeparationJob) {
        val current = _jobs.value.firstOrNull { it.id == id } ?: return
        save(transform(current))
    }

    @Synchronized
    fun delete(id: String) {
        runCatching { File(jobsRoot, id).deleteRecursively() }
        _jobs.update { list -> list.filterNot { it.id == id } }
    }

    private fun readAll(): List<SeparationJob> {
        val dirs = jobsRoot.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val meta = File(dir, META_FILE)
            if (!meta.exists()) return@mapNotNull null
            runCatching { json.decodeFromString(SeparationJob.serializer(), meta.readText()) }.getOrNull()
        }.sortedByDescending { it.createdAt }
    }

    private companion object {
        const val TAG = "SeparationJobStore"
        const val META_FILE = "meta.json"
        const val VOCALS_FILE = "vocals.wav"
        const val ACCOMPANIMENT_FILE = "accompaniment.wav"
        const val SOURCE_CACHE_FILE = "source.cache"
    }
}
