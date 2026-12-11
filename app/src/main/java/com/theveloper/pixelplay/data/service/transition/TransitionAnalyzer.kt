package com.theveloper.pixelplay.data.service.transition

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.theveloper.pixelplay.data.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 对外分析入口：缓存优先，本地文件解码前 26s 后计算节拍与能量区间。 */
@Singleton
class TransitionAnalyzer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cache: TransitionAnalysisCache,
) {
    /** 分析一首歌；在线流或不可读文件返回 `isLocal = false` 的空结果。 */
    suspend fun analyze(track: Song): TrackAnalysis {
        val source = resolveSource(track)
        if (source == null) {
            return TrackAnalysis(
                songId = track.id,
                isLocal = false,
                computedAt = System.currentTimeMillis(),
            )
        }
        cache.read(track.id, source.size, source.modifiedAt)?.let { return it }

        return withContext(Dispatchers.IO) {
            val samples = BeatGridAnalyzer.decodeAudio(context, source.path, source.uri)
            if (samples.isEmpty()) {
                return@withContext TrackAnalysis(
                    songId = track.id,
                    isLocal = true,
                    computedAt = System.currentTimeMillis(),
                )
            }
            val grid = withContext(Dispatchers.Default) {
                BeatGridAnalyzer.analyze(samples, BeatGridAnalyzer.TARGET_SAMPLE_RATE)
            }
            val energy = withContext(Dispatchers.Default) {
                EnergyAnalyzer.analyze(samples, BeatGridAnalyzer.TARGET_SAMPLE_RATE)
            }
            val analysis = TrackAnalysis(
                songId = track.id,
                bpm = grid.bpm,
                firstBeatMs = grid.firstBeatMs,
                barBeats = 4,
                energyCurve = energy.energyCurve,
                silenceRanges = energy.silenceRanges,
                lowEnergyRanges = energy.lowEnergyRanges,
                declineRanges = energy.declineRanges,
                vocalRanges = energy.vocalRanges,
                isLocal = true,
                computedAt = System.currentTimeMillis(),
            )
            cache.write(analysis, source.size, source.modifiedAt)
            analysis
        }
    }

    private data class LocalSource(
        val path: String?,
        val uri: Uri?,
        val size: Long,
        val modifiedAt: Long,
    )

    private fun resolveSource(track: Song): LocalSource? {
        val path = track.path
        if (path.startsWith("http://", ignoreCase = true) ||
            path.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val file = path.takeIf { it.isNotBlank() }?.let(::File)
        if (file != null && file.isFile && file.canRead()) {
            return LocalSource(file.absolutePath, null, file.length(), file.lastModified())
        }
        val uri = sequenceOf(track.path, track.contentUriString)
            .firstOrNull { it.startsWith("content://", ignoreCase = true) }
            ?.let { Uri.parse(it) }
            ?: return null
        val (size, modifiedAt) = queryFingerprint(uri) ?: (0L to 0L)
        return LocalSource(null, uri, size, modifiedAt)
    }

    private fun queryFingerprint(uri: Uri): Pair<Long, Long>? = runCatching {
        val projection = arrayOf(OpenableColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED)
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            val modifiedIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L
            val modified =
                if (modifiedIndex >= 0 && !cursor.isNull(modifiedIndex)) cursor.getLong(modifiedIndex) else 0L
            size to modified
        }
    }.getOrNull()
}
