package com.theveloper.pixelplay.presentation.viewmodel

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import com.theveloper.pixelplay.data.ai.ondevice.separation.SeparationJob
import com.theveloper.pixelplay.data.ai.ondevice.separation.SeparationJobStore
import com.theveloper.pixelplay.data.ai.ondevice.separation.SeparationRunner
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** 人声分离结果页的状态与操作 */
@HiltViewModel
class AiSeparationsViewModel @Inject constructor(
    private val jobStore: SeparationJobStore,
    private val runner: SeparationRunner,
) : ViewModel() {

    val jobs: StateFlow<List<SeparationJob>> = jobStore.jobs

    fun resume(jobId: String) = runner.resume(jobId)
    fun cancel(jobId: String) = runner.cancel(jobId)
    fun delete(jobId: String) = runner.delete(jobId)

    fun fileFor(jobId: String, stem: String): File =
        if (stem == STEM_VOCALS) jobStore.vocalsFile(jobId) else jobStore.accompanimentFile(jobId)

    fun outputBytes(jobId: String): Long = jobStore.outputBytes(jobId)

    /**
     * 导出到公共音乐目录 `Music/像素播放器/`（Android 10+ 走 MediaStore，不需要存储权限）。
     * Android 9 及以下由界面用 SAF 让用户选位置（[copyToUri]）。
     */
    fun exportToMediaStore(context: Context, jobId: String, stem: String): Result<Uri> = runCatching {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) { "MediaStore export needs Android 10+" }
        val source = fileFor(jobId, stem)
        require(source.exists()) { "file missing" }
        val job = jobStore.get(jobId)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, exportFileName(job, stem))
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-wav")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/像素播放器")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: error("MediaStore insert failed")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: error("open output stream failed")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        runCatching { resolver.update(uri, done, null, null) }
        uri
    }

    /** Android 9 及以下：把产物写到用户通过 SAF 选定的位置 */
    fun copyToUri(context: Context, jobId: String, stem: String, target: Uri): Result<Unit> = runCatching {
        val source = fileFor(jobId, stem)
        require(source.exists()) { "file missing" }
        context.contentResolver.openOutputStream(target)?.use { out ->
            source.inputStream().use { it.copyTo(out) }
        } ?: error("open output stream failed")
    }

    fun exportFileName(job: SeparationJob?, stem: String): String {
        val base = (job?.title ?: "song").replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").take(60)
        val label = if (stem == STEM_VOCALS) "人声" else "伴奏"
        return "${base}_${label}.wav"
    }

    fun shareUri(context: Context, jobId: String, stem: String): Uri? {
        val file = fileFor(jobId, stem)
        if (!file.exists()) return null
        return runCatching {
            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        }.getOrNull()
    }

    companion object {
        const val STEM_VOCALS = "vocals"
        const val STEM_ACCOMPANIMENT = "accompaniment"
    }
}
