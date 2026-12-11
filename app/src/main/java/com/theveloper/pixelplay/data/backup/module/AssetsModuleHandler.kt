package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import com.google.gson.Gson
import com.theveloper.pixelplay.data.backup.model.AssetFileEntry
import com.theveloper.pixelplay.data.backup.model.AssetsPayload
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * assets：files/fonts/、files/xs-plugins/ 等用户资源。二进制写入 ZIP 的 `assets/<path>`。
 */
@Singleton
class AssetsModuleHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.ASSETS

    @Volatile
    private var lastBinaries: Map<String, ByteArray> = emptyMap()

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val binaries = linkedMapOf<String, ByteArray>()
        val files = mutableListOf<AssetFileEntry>()

        ASSET_ROOTS.forEach { rootName ->
            val root = File(context.filesDir, rootName)
            if (!root.exists()) return@forEach
            root.walkTopDown()
                .filter { it.isFile }
                .forEach { file ->
                    val relative = file.relativeTo(context.filesDir).invariantSeparatorsPath
                    val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@forEach
                    binaries[relative] = bytes
                    files += AssetFileEntry(
                        path = relative,
                        sizeBytes = bytes.size.toLong(),
                        sha256 = sha256(bytes)
                    )
                }
        }

        lastBinaries = binaries
        gson.toJson(AssetsPayload(files = files.sortedBy { it.path }))
    }

    override suspend fun exportAssets(): Map<String, ByteArray> = lastBinaries

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        restore(payload, mode, emptyMap())

    override suspend fun restore(
        payload: String,
        mode: RestoreMode,
        assets: Map<String, ByteArray>
    ): ModuleRestoreReport = withContext(Dispatchers.IO) {
        var restored = 0
        var failed = 0
        assets.forEach { (path, bytes) ->
            val relative = path.replace('\\', '/').trimStart('/')
            if (relative.startsWith("..") || relative.contains("../")) {
                failed++
                return@forEach
            }
            runCatching {
                val target = File(context.filesDir, relative)
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
                restored++
            }.onFailure { failed++ }
        }
        buildReport(section = section, restored = restored, failed = failed)
    }

    override suspend fun rollback(snapshot: String) {
        // 资源文件无法从 JSON 快照恢复，保留现有文件不做破坏性回滚。
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        /** 只备份用户资源目录，不碰缓存类目录。 */
        val ASSET_ROOTS = listOf("fonts", "xs-plugins")
    }
}
