package com.theveloper.pixelplay.presentation.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.data.ai.ondevice.depth.DepthEstimator
import com.theveloper.pixelplay.data.ai.ondevice.separation.SeparationJobStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 集中缓存管理页各分类的占用（字节） */
data class CacheSnapshot(
    val depthBytes: Long = 0L,
    val separationTempBytes: Long = 0L,
    val separationResultsBytes: Long = 0L,
    val separationResultsCount: Int = 0,
    val imageCacheBytes: Long = 0L,
    val lyricsCacheBytes: Long = 0L,
    val logBytes: Long = 0L,
) {
    val totalBytes: Long
        get() = depthBytes + separationTempBytes + separationResultsBytes +
            imageCacheBytes + lyricsCacheBytes + logBytes
}

/**
 * 设置 → 缓存管理：集中统计与清理软件各项缓存。
 *
 * - 封面景深缓存（DepthEstimator 磁盘缓存，受「自动管理」约束）
 * - 分离临时源文件（在线歌曲分离时下载的临时文件）
 * - 分离结果（已完成任务的 vocals.wav / accompaniment.wav，用户数据，清理前二次确认）
 * - 封面图片缓存（Coil 磁盘 + 内存缓存）
 * - 歌词缓存（filesDir/lyrics 下的 JSON 缓存）
 * - 诊断日志（diag.log）
 */
@HiltViewModel
class CacheManagementViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val depthEstimator: DepthEstimator,
    private val separationJobStore: SeparationJobStore,
) : ViewModel() {

    private val _snapshot = MutableStateFlow(CacheSnapshot())
    val snapshot: StateFlow<CacheSnapshot> = _snapshot.asStateFlow()

    private val _working = MutableStateFlow(false)
    val working: StateFlow<Boolean> = _working.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _snapshot.value = withContext(Dispatchers.IO) { computeSnapshot() }
        }
    }

    fun clearDepthCache() = mutate { depthEstimator.clearCache() }

    fun clearSeparationTemp() = mutate { separationJobStore.clearTempFiles() }

    /** 删除所有已完成的分离结果（人声 / 伴奏 WAV）；不影响模型与其它缓存 */
    fun clearSeparationResults() = mutate {
        separationJobStore.jobs.value
            .filter { it.isCompleted }
            .forEach { job -> separationJobStore.delete(job.id) }
    }

    fun clearImageCache() {
        mutate {
            runCatching { context.imageLoader.memoryCache?.clear() }
            runCatching { context.imageLoader.diskCache?.clear() }
        }
    }

    fun clearLyricsCache() = mutate {
        val dir = File(context.filesDir, "lyrics")
        dir.listFiles()?.forEach { if (it.isFile) it.delete() }
    }

    fun clearLogs() = mutate { DiagLog.clear() }

    private fun mutate(block: () -> Unit) {
        viewModelScope.launch {
            _working.value = true
            try {
                withContext(Dispatchers.IO) {
                    runCatching(block)
                    _snapshot.value = computeSnapshot()
                }
            } finally {
                _working.value = false
            }
        }
    }

    private fun computeSnapshot(): CacheSnapshot {
        val completedJobs = separationJobStore.jobs.value.filter { it.isCompleted }
        return CacheSnapshot(
            depthBytes = runCatching { depthEstimator.cacheBytes() }.getOrDefault(0L),
            separationTempBytes = runCatching { separationJobStore.tempCacheBytes() }.getOrDefault(0L),
            separationResultsBytes = completedJobs.sumOf { job ->
                runCatching { separationJobStore.outputBytes(job.id) }.getOrDefault(0L)
            },
            separationResultsCount = completedJobs.size,
            imageCacheBytes = runCatching { context.imageLoader.diskCache?.size ?: 0L }.getOrDefault(0L),
            lyricsCacheBytes = lyricsCacheBytes(),
            logBytes = runCatching { DiagLog.totalBytes() }.getOrDefault(0L),
        )
    }

    private fun lyricsCacheBytes(): Long {
        val dir = File(context.filesDir, "lyrics")
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }
}
