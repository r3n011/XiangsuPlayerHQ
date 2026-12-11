package com.theveloper.pixelplay.data.service.transition

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 分析结果磁盘缓存：`filesDir/transition/analysis/<songId>-<size>-<mtime>.json`。 */
@Singleton
class TransitionAnalysisCache @Inject constructor(
    @ApplicationContext context: Context,
    private val json: Json,
) {
    private val directory = File(context.filesDir, "transition/analysis")

    /** 读取缓存；文件缺失或解析失败时返回 null。 */
    fun read(songId: String, size: Long, modifiedAt: Long): TrackAnalysis? {
        val file = fileFor(songId, size, modifiedAt)
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString<TrackAnalysis>(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    /** 原子写入缓存，失败时静默丢弃。 */
    suspend fun write(analysis: TrackAnalysis, size: Long, modifiedAt: Long) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (!directory.exists()) directory.mkdirs()
                val target = fileFor(analysis.songId, size, modifiedAt)
                val temp = File(directory, target.name + ".tmp")
                temp.writeText(json.encodeToString(analysis), Charsets.UTF_8)
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
            }
        }
    }

    private fun fileFor(songId: String, size: Long, modifiedAt: Long): File {
        val safe = buildString {
            for (char in songId) {
                append(if (char.isLetterOrDigit() || char == '-' || char == '_') char else '_')
            }
        }.take(120).ifBlank { "unknown" }
        return File(directory, "$safe-$size-$modifiedAt.json")
    }
}
