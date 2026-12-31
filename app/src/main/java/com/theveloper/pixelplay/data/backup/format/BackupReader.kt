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
import java.io.InputStream
import java.io.Reader
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupReader @Inject constructor(
    @ApplicationContext private val context: Context,
    @BackupGson private val gson: Gson,
    private val formatDetector: BackupFormatDetector,
    private val legacyAdapter: LegacyPayloadAdapter,
    private val externalBackupAdapter: ExternalBackupAdapter,
    private val legacyPayloadMapper: LegacyPayloadMapper = LegacyPayloadMapper()
) {
    companion object {
        const val MAX_MANIFEST_BYTES = 512 * 1024
        const val MAX_MODULE_PAYLOAD_BYTES = 64 * 1024 * 1024
        const val MAX_LEGACY_BACKUP_BYTES = 64 * 1024 * 1024
        const val ASSETS_PREFIX = "assets/"
    }

    /**
     * Reads only the manifest from a backup file (efficient for inspection/preview).
     */
    suspend fun readManifest(uri: Uri): Result<BackupManifest> = withContext(Dispatchers.IO) {
        runCatching {
            val format = detectFormatInternal(uri)

            when (format) {
                BackupFormatDetector.Format.PXPL_V3_ZIP -> {
                    val manifest = readManifestFromZip(uri)
                    if (manifest.schemaVersion < BackupManifest.CURRENT_SCHEMA_VERSION) {
                        // 旧 v3：把旧模块 key 映射成 v4，manifest 的 modules 也重建
                        val mapped = legacyPayloadMapper.mapToV4(gson, readAllEntriesFromZip(uri, MAX_MODULE_PAYLOAD_BYTES))
                        manifest.copy(modules = buildModuleInfo(mapped))
                    } else {
                        manifest
                    }
                }
                BackupFormatDetector.Format.PXPL_V2_GZIP,
                BackupFormatDetector.Format.LEGACY_GZIP,
                BackupFormatDetector.Format.LEGACY_RAW -> {
                    val json = decompressLegacy(uri, format)
                    val (manifest, modules) = legacyAdapter.adapt(json, gson)
                    manifest.copy(modules = buildModuleInfo(legacyPayloadMapper.mapToV4(gson, modules)))
                }
                BackupFormatDetector.Format.EXTERNAL_PXPDAT -> {
                    val json = readRawJson(uri)
                    val (manifest, modules) = externalBackupAdapter.adapt(json, gson)
                    manifest.copy(modules = buildModuleInfo(legacyPayloadMapper.mapToV4(gson, modules)))
                }
                BackupFormatDetector.Format.UNKNOWN -> {
                    throw IllegalArgumentException("Unrecognized backup file format")
                }
            }
        }
    }

    /**
     * Reads a specific module's JSON payload from the backup (already mapped to v4 keys).
     */
    suspend fun readModulePayload(uri: Uri, moduleKey: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val modules = readAllModulePayloads(uri).getOrThrow()
            modules[moduleKey]
                ?: throw IllegalArgumentException("Module '$moduleKey' not found in backup")
        }
    }

    /**
     * Reads all module payloads from the backup (already mapped to v4 keys).
     */
    suspend fun readAllModulePayloads(uri: Uri): Result<Map<String, String>> =
        readModulePayloadsInternal(uri, wanted = null)

    /**
     * 一次读取多个模块（已映射为 v4 key），整个包只解压一遍。
     *
     * [readModulePayload] 每次都会把整包从头解压一遍再挑出一个模块，恢复 / 预览要读十几个模块时
     * 就是十几遍全量解压。这里不在 [moduleKeys] 里的条目直接跳过，不读进内存。
     */
    suspend fun readModulePayloads(
        uri: Uri,
        moduleKeys: Collection<String>
    ): Result<Map<String, String>> = readModulePayloadsInternal(uri, wanted = moduleKeys.toSet())

    private suspend fun readModulePayloadsInternal(
        uri: Uri,
        wanted: Set<String>?
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val format = detectFormatInternal(uri)

            when (format) {
                BackupFormatDetector.Format.PXPL_V3_ZIP -> {
                    val manifest = readManifestFromZip(uri)
                    if (manifest.schemaVersion < BackupManifest.CURRENT_SCHEMA_VERSION) {
                        // 旧 v3：条目名还是旧 key，必须先全部读出、映射成 v4 之后再筛
                        val mapped = legacyPayloadMapper.mapToV4(
                            gson,
                            readAllEntriesFromZip(uri, MAX_MODULE_PAYLOAD_BYTES)
                        )
                        filterWanted(mapped, wanted)
                    } else {
                        // v4：条目名就是模块 key，解压时直接跳过不要的条目
                        readAllEntriesFromZip(uri, MAX_MODULE_PAYLOAD_BYTES, wanted)
                    }
                }
                BackupFormatDetector.Format.PXPL_V2_GZIP,
                BackupFormatDetector.Format.LEGACY_GZIP,
                BackupFormatDetector.Format.LEGACY_RAW -> {
                    val json = decompressLegacy(uri, format)
                    val (_, modules) = legacyAdapter.adapt(json, gson)
                    filterWanted(legacyPayloadMapper.mapToV4(gson, modules), wanted)
                }
                BackupFormatDetector.Format.EXTERNAL_PXPDAT -> {
                    val json = readRawJson(uri)
                    val (_, modules) = externalBackupAdapter.adapt(json, gson)
                    filterWanted(legacyPayloadMapper.mapToV4(gson, modules), wanted)
                }
                BackupFormatDetector.Format.UNKNOWN -> {
                    throw IllegalArgumentException("Unrecognized backup file format")
                }
            }
        }
    }

    private fun filterWanted(modules: Map<String, String>, wanted: Set<String>?): Map<String, String> =
        if (wanted == null) modules else modules.filterKeys { it in wanted }

    /**
     * 读取 assets/<relativePath> 二进制（v4）。旧格式没有 assets，返回空。
     */
    suspend fun readAssetBinaries(uri: Uri): Result<Map<String, ByteArray>> = withContext(Dispatchers.IO) {
        runCatching {
            val format = detectFormatInternal(uri)
            if (format != BackupFormatDetector.Format.PXPL_V3_ZIP) return@runCatching emptyMap()

            val assets = mutableMapOf<String, ByteArray>()
            context.contentResolver.openInputStream(uri)?.use { raw ->
                skipFully(raw, BackupFormatDetector.PXPL_MAGIC_SIZE)
                ZipInputStream(raw).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.name.startsWith(ASSETS_PREFIX) && !entry.isDirectory) {
                            assets[entry.name.removePrefix(ASSETS_PREFIX)] = zip.readBytes()
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } ?: throw IllegalStateException("Unable to open backup file")
            assets
        }
    }

    /**
     * Detects the format of the backup file.
     */
    suspend fun detectFormat(uri: Uri): Result<BackupFormatDetector.Format> = withContext(Dispatchers.IO) {
        runCatching {
            detectFormatInternal(uri)
        }
    }

    private fun detectFormatInternal(uri: Uri): BackupFormatDetector.Format {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val header = formatDetector.readHeader(input)
            formatDetector.detect(header)
        }
            ?: throw IllegalStateException("Unable to open backup file")
    }

    private fun readManifestFromZip(uri: Uri): BackupManifest {
        val json = readEntryFromZip(
            uri = uri,
            entryName = BackupManifest.MANIFEST_FILENAME,
            maxChars = MAX_MANIFEST_BYTES
        )
            ?: throw IllegalArgumentException("Manifest not found in backup archive")
        return gson.fromJson(json, BackupManifest::class.java)
    }

    private fun readEntryFromZip(uri: Uri, entryName: String, maxChars: Int): String? {
        context.contentResolver.openInputStream(uri)?.use { raw ->
            skipFully(raw, BackupFormatDetector.PXPL_MAGIC_SIZE)
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == entryName) {
                        // 不要用 use 关闭 reader：它会连带关闭 ZipInputStream，
                        // 外层 closeEntry() 将抛 "Stream closed"。
                        return readTextLimited(
                            reader = zip.bufferedReader(Charsets.UTF_8),
                            maxChars = maxChars,
                            sourceLabel = "Backup entry '$entryName'"
                        )
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        return null
    }

    /**
     * 顺序读出 ZIP 里的模块条目。[wanted] 非空时只读这些 key（v4 包的条目名就是模块 key），
     * 其余条目跳过不进内存；为 null 时全部读出。
     */
    private fun readAllEntriesFromZip(uri: Uri, maxChars: Int, wanted: Set<String>? = null): Map<String, String> {
        val entries = mutableMapOf<String, String>()
        context.contentResolver.openInputStream(uri)?.use { raw ->
            skipFully(raw, BackupFormatDetector.PXPL_MAGIC_SIZE)
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    val key = name.removeSuffix(".json")
                    val isModulePayload = name != BackupManifest.MANIFEST_FILENAME &&
                        name.endsWith(".json") &&
                        !name.startsWith(ASSETS_PREFIX)
                    if (isModulePayload && (wanted == null || key in wanted)) {
                        // 同上：reader 一旦关闭会把 ZipInputStream 一起关掉。
                        entries[key] = readTextLimited(
                            reader = zip.bufferedReader(Charsets.UTF_8),
                            maxChars = maxChars,
                            sourceLabel = "Backup entry '$name'"
                        )
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } ?: throw IllegalStateException("Unable to open backup file")
        return entries
    }

    private fun buildModuleInfo(modules: Map<String, String>): Map<String, BackupModuleInfo> {
        return modules.mapValues { (key, json) ->
            val bytes = json.toByteArray(Charsets.UTF_8)
            BackupModuleInfo(
                checksum = "sha256:${sha256(bytes)}",
                entryCount = countEntries(json),
                sizeBytes = bytes.size.toLong(),
                sensitive = BackupSection.fromKey(key)?.sensitive == true
            )
        }
    }

    private fun decompressLegacy(uri: Uri, format: BackupFormatDetector.Format): String {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to open backup file")

        return input.use { raw ->
            val source = when (format) {
                BackupFormatDetector.Format.PXPL_V2_GZIP -> {
                    skipFully(raw, BackupFormatDetector.PXPL_MAGIC_SIZE)
                    GZIPInputStream(raw)
                }
                BackupFormatDetector.Format.LEGACY_GZIP -> {
                    GZIPInputStream(raw)
                }
                BackupFormatDetector.Format.LEGACY_RAW -> raw
                else -> throw IllegalArgumentException("Cannot decompress format: $format")
            }

            source.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).use { reader ->
                    readTextLimited(
                        reader = reader,
                        maxChars = MAX_LEGACY_BACKUP_BYTES,
                        sourceLabel = "Legacy backup payload"
                    )
                }
            }
        }
    }

    private fun readTextLimited(
        reader: Reader,
        maxChars: Int,
        sourceLabel: String
    ): String {
        val buffer = CharArray(DEFAULT_BUFFER_SIZE)
        val builder = StringBuilder(minOf(maxChars, DEFAULT_BUFFER_SIZE))
        var totalChars = 0

        while (true) {
            val read = reader.read(buffer)
            if (read == -1) break

            totalChars += read
            if (totalChars > maxChars) {
                throw IllegalArgumentException(
                    "$sourceLabel exceeds the ${maxChars / (1024 * 1024)}MB in-memory safety limit."
                )
            }

            builder.append(buffer, 0, read)
        }

        return builder.toString()
    }

    private fun skipFully(input: InputStream, byteCount: Int) {
        var remaining = byteCount
        while (remaining > 0) {
            val skipped = input.skip(remaining.toLong())
            if (skipped > 0) {
                remaining -= skipped.toInt()
                continue
            }

            if (input.read() == -1) {
                throw IllegalArgumentException("Backup file is truncated.")
            }
            remaining--
        }
    }

    private fun readRawJson(uri: Uri): String {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).use { reader ->
                readTextLimited(
                    reader = reader,
                    maxChars = MAX_LEGACY_BACKUP_BYTES,
                    sourceLabel = "External backup payload"
                )
            }
        } ?: throw IllegalStateException("Unable to open backup file")
    }

    private fun countEntries(json: String): Int {
        return try {
            val parsed = com.google.gson.JsonParser.parseString(json)
            when {
                parsed.isJsonArray -> parsed.asJsonArray.size()
                parsed.isJsonObject -> parsed.asJsonObject.entrySet()
                    .firstOrNull { it.value?.isJsonArray == true }
                    ?.value?.asJsonArray?.size() ?: 1
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }

    private fun sha256(data: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        return digest.digest(data).joinToString("") { "%02x".format(it) }
    }
}
