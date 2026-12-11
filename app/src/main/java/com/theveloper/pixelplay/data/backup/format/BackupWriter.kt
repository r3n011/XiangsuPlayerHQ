package com.theveloper.pixelplay.data.backup.format

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.theveloper.pixelplay.data.backup.model.BackupManifest
import com.theveloper.pixelplay.data.backup.model.BackupModuleInfo
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupWriter @Inject constructor(
    @ApplicationContext private val context: Context,
    @BackupGson private val gson: Gson
) {
    suspend fun writeExternalFormat(
        uri: Uri,
        manifest: BackupManifest,
        modulePayloads: Map<String, String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            // .pxpbak 只承载播放历史；之前未勾选「播放历史」时会静默写出空文件
            // 并提示导出成功，这里改成明确失败，避免用户以为备份成功。
            val playbackHistoryJson = modulePayloads[BackupSection.PLAYBACK_HISTORY.key]
                ?: throw IllegalStateException(
                    "External .pxpbak backups only contain play history. " +
                        "Select the \"Playback History\" module before exporting."
                )
            val historyEntries = gson.fromJson(playbackHistoryJson,
                com.google.gson.reflect.TypeToken.getParameterized(
                    List::class.java,
                    com.theveloper.pixelplay.data.backup.model.PlaybackHistoryBackupEntry::class.java
                ).type
            ) as List<com.theveloper.pixelplay.data.backup.model.PlaybackHistoryBackupEntry>

            val externalEntries = historyEntries.map { entry ->
                ExternalPlayHistoryEntry(
                    id = java.util.UUID.randomUUID().toString(),
                    playedDuration = entry.durationMs / 1000.0,
                    completed = entry.durationMs > 0,
                    artistName = "",
                    songTitle = "",
                    sourceType = detectSourceType(entry.songId),
                    albumName = "",
                    playedAt = java.time.Instant.ofEpochMilli(entry.timestamp).toString(),
                    duration = 0,
                    songId = entry.songId
                )
            }

            val externalBackup = ExternalBackup(
                createdAt = java.time.Instant.ofEpochMilli(manifest.createdAt).toString(),
                version = "1.0",
                appVersion = manifest.appVersion,
                deviceInfo = ExternalDeviceInfo(
                    model = manifest.deviceInfo.model,
                    systemVersion = manifest.deviceInfo.systemVersion.ifBlank {
                        manifest.deviceInfo.androidVersion.toString()
                    }
                ),
                data = ExternalBackupData(
                    playHistory = externalEntries
                )
            )

            val json = gson.toJson(externalBackup)
            context.contentResolver.openOutputStream(uri)?.use { output ->
                output.write(json.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Unable to open output stream for backup")
        }
    }

    private fun detectSourceType(songId: String): String {
        return when {
            songId.startsWith("netease_") || songId.startsWith("wy_") -> "netease"
            songId.startsWith("qqmusic_") || songId.startsWith("qq_") -> "qqmusic"
            else -> "local"
        }
    }

    /**
     * 写出 v4 `.pxpl`。
     *
     * @param assetBinaries assets 模块的二进制，key 为相对路径（如 `fonts/x.ttf`），
     *        写入 ZIP 的 `assets/<relativePath>`。即使为空也会写一个空的 assets 模块。
     */
    suspend fun write(
        uri: Uri,
        manifest: BackupManifest,
        modulePayloads: Map<String, String>,
        assetBinaries: Map<String, ByteArray> = emptyMap(),
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val totalSteps = modulePayloads.size + assetBinaries.size + 1
            var currentStep = 0

            // Compute checksums and module info
            val modulesInfo = mutableMapOf<String, BackupModuleInfo>()
            val payloadBytes = mutableMapOf<String, ByteArray>()

            modulePayloads.forEach { (key, jsonPayload) ->
                val bytes = jsonPayload.toByteArray(Charsets.UTF_8)
                payloadBytes[key] = bytes
                val section = BackupSection.fromKey(key)
                modulesInfo[key] = BackupModuleInfo(
                    checksum = "sha256:${sha256(bytes)}",
                    entryCount = countJsonEntries(jsonPayload),
                    sizeBytes = bytes.size.toLong(),
                    sensitive = section?.sensitive == true
                )
            }

            // assets 模块的 checksum 为按路径排序的聚合哈希
            if (BackupSection.ASSETS.key in modulePayloads) {
                val existing = modulesInfo[BackupSection.ASSETS.key]
                modulesInfo[BackupSection.ASSETS.key] = (existing ?: BackupModuleInfo()).copy(
                    checksum = "sha256:${aggregateAssetChecksum(assetBinaries)}",
                    entryCount = assetBinaries.size,
                    sensitive = false
                )
            }

            val finalManifest = manifest.copy(
                modules = modulesInfo,
                minReaderVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
                platform = manifest.platform.ifBlank { BackupManifest.PLATFORM_ANDROID }
            )
            val manifestJson = gson.toJson(finalManifest)

            context.contentResolver.openOutputStream(uri)?.use { rawOutput ->
                // Write PXPL magic bytes first
                rawOutput.write(BackupFormatDetector.PXPL_MAGIC)

                // Write ZIP archive
                ZipOutputStream(rawOutput).use { zip ->
                    // Write manifest
                    zip.putNextEntry(ZipEntry(BackupManifest.MANIFEST_FILENAME))
                    zip.write(manifestJson.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    onProgress(++currentStep, totalSteps)

                    // Write each module payload
                    payloadBytes.forEach { (key, bytes) ->
                        zip.putNextEntry(ZipEntry("$key.json"))
                        zip.write(bytes)
                        zip.closeEntry()
                        onProgress(++currentStep, totalSteps)
                    }

                    // Write asset binaries under assets/<relativePath>
                    assetBinaries.toSortedMap().forEach { (path, bytes) ->
                        zip.putNextEntry(ZipEntry("assets/$path"))
                        zip.write(bytes)
                        zip.closeEntry()
                        onProgress(++currentStep, totalSteps)
                    }
                }
            } ?: throw IllegalStateException("Unable to open output stream for backup")
        }
    }

    private fun sha256(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(data).joinToString("") { "%02x".format(it) }
    }

    /**
     * assets 聚合哈希：按路径字典序排序，对 `路径 + "\n" + sha256(内容) + "\n"` 拼接结果再取 SHA-256。
     */
    private fun aggregateAssetChecksum(assetBinaries: Map<String, ByteArray>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        assetBinaries.toSortedMap().forEach { (path, bytes) ->
            digest.update(path.toByteArray(Charsets.UTF_8))
            digest.update('\n'.code.toByte())
            digest.update(sha256(bytes).toByteArray(Charsets.UTF_8))
            digest.update('\n'.code.toByte())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** entryCount：数组模块取长度，对象模块记 1（与文档一致）。 */
    private fun countJsonEntries(json: String): Int {
        return try {
            val trimmed = json.trim()
            if (trimmed.startsWith("[")) {
                gson.fromJson(trimmed, com.google.gson.JsonArray::class.java)?.size() ?: 0
            } else if (trimmed.startsWith("{")) {
                val obj = gson.fromJson(trimmed, com.google.gson.JsonObject::class.java)
                // 对象模块：优先取主数组长度，否则记 1
                obj?.entrySet()
                    ?.firstOrNull { it.value?.isJsonArray == true }
                    ?.value?.asJsonArray?.size() ?: 1
            } else {
                0
            }
        } catch (_: Exception) {
            0
        }
    }
}
