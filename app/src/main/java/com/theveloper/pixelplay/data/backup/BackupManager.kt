package com.theveloper.pixelplay.data.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.backup.format.BackupReader
import com.theveloper.pixelplay.data.backup.format.BackupWriter
import com.theveloper.pixelplay.data.backup.history.BackupHistoryRepository
import com.theveloper.pixelplay.data.backup.model.BackupHistoryEntry
import com.theveloper.pixelplay.data.backup.model.BackupManifest
import com.theveloper.pixelplay.data.backup.model.BackupOperationType
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupFormat
import com.theveloper.pixelplay.data.backup.model.BackupTransferProgressUpdate
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import com.theveloper.pixelplay.data.backup.model.DeviceInfo
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.RestorePlan
import com.theveloper.pixelplay.data.backup.model.RestoreResult
import com.theveloper.pixelplay.data.backup.module.BackupModuleHandler
import com.theveloper.pixelplay.data.backup.restore.RestoreExecutor
import com.theveloper.pixelplay.data.backup.restore.RestorePlanner
import com.theveloper.pixelplay.data.backup.validation.ValidationPipeline
import com.theveloper.pixelplay.utils.AppLocaleManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backupWriter: BackupWriter,
    private val backupReader: BackupReader,
    private val restorePlanner: RestorePlanner,
    private val restoreExecutor: RestoreExecutor,
    private val validationPipeline: ValidationPipeline,
    private val backupHistoryRepository: BackupHistoryRepository,
    private val handlers: Map<BackupSection, @JvmSuppressWildcards BackupModuleHandler>
) {
    /**
     * Exports selected modules to a .pxpl file at the given URI.
     */
    suspend fun export(
        uri: Uri,
        sections: Set<BackupSection>,
        format: BackupFormat = BackupFormat.PXPL,
        onProgress: (BackupTransferProgressUpdate) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val selectedSections = sections.toList()
            val totalSteps = selectedSections.size + 3
            var step = 0

            reportProgress(onProgress, BackupOperationType.EXPORT, ++step, totalSteps,
                AppLocaleManager.getString(R.string.backup_progress_preparing_backup),
                AppLocaleManager.getString(R.string.backup_progress_preparing_backup_desc))

            // Collect module payloads
            val modulePayloads = mutableMapOf<String, String>()
            val assetBinaries = mutableMapOf<String, ByteArray>()
            selectedSections.forEach { section ->
                reportProgress(onProgress, BackupOperationType.EXPORT, ++step, totalSteps,
                    AppLocaleManager.getString(R.string.backup_progress_collecting_module, section.label),
                    section.description, section)
                val handler = handlers[section]
                    ?: throw IllegalStateException("No handler for module ${section.key}")
                modulePayloads[section.key] = handler.export()
                if (section == BackupSection.ASSETS) {
                    assetBinaries.putAll(handler.exportAssets())
                }
            }

            // Build manifest
            val packageInfo = try {
                context.packageManager.getPackageInfo(context.packageName, 0)
            } catch (_: Exception) { null }

            val buildNumber = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo?.longVersionCode?.toString() ?: "0"
            } else {
                @Suppress("DEPRECATION")
                packageInfo?.versionCode?.toString() ?: "0"
            }
            val createdAt = System.currentTimeMillis()
            val manifest = BackupManifest(
                schemaVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
                minReaderVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
                appVersion = packageInfo?.versionName ?: "unknown",
                buildNumber = buildNumber,
                platform = BackupManifest.PLATFORM_ANDROID,
                createdAt = createdAt,
                createdAtIso = java.time.Instant.ofEpochMilli(createdAt).toString(),
                deviceInfo = DeviceInfo(
                    manufacturer = Build.MANUFACTURER,
                    model = Build.MODEL,
                    systemVersion = "Android ${Build.VERSION.RELEASE}",
                    androidVersion = Build.VERSION.SDK_INT
                )
            )

            reportProgress(onProgress, BackupOperationType.EXPORT, ++step, totalSteps,
                AppLocaleManager.getString(R.string.backup_progress_packaging),
                AppLocaleManager.getString(
                    if (format == BackupFormat.EXTERNAL_PXPDAT) R.string.backup_progress_packaging_pxpbak
                    else R.string.backup_progress_packaging_pxpl
                ))

            if (format == BackupFormat.EXTERNAL_PXPDAT) {
                backupWriter.writeExternalFormat(uri, manifest, modulePayloads).getOrThrow()
            } else {
                backupWriter.write(uri, manifest, modulePayloads, assetBinaries).getOrThrow()
            }

            reportProgress(onProgress, BackupOperationType.EXPORT, ++step, totalSteps,
                AppLocaleManager.getString(R.string.backup_progress_complete),
                AppLocaleManager.getString(R.string.backup_progress_complete_desc))
        }
    }

    /**
     * 导出前的轻量条目数估算（仅用于 UI 展示，不触发实际导出）。
     * 无法低成本估算的模块不会出现在结果里。
     */
    suspend fun estimateEntryCounts(
        sections: Set<BackupSection> = BackupSection.defaultSelection
    ): Map<BackupSection, Int> = withContext(Dispatchers.IO) {
        val estimates = mutableMapOf<BackupSection, Int>()
        sections.forEach { section ->
            val handler = handlers[section] ?: return@forEach
            val count = runCatching { handler.estimateEntryCount() }.getOrDefault(0)
            if (count > 0) estimates[section] = count
        }
        estimates.toMap()
    }

    /**
     * Inspects a backup file and returns a RestorePlan (without actually restoring).
     */
    suspend fun inspectBackup(
        uri: Uri,
        restoreMode: RestoreMode = RestoreMode.MERGE
    ): Result<RestorePlan> = withContext(Dispatchers.IO) {
        runCatching {
            // Validate file first
            val fileValidation = validationPipeline.validateFile(uri)
            val warnings = mutableListOf<String>()
            if (fileValidation is BackupValidationResult.Invalid && fileValidation.fatalErrors.isNotEmpty()) {
                throw IllegalArgumentException(fileValidation.fatalErrors.first().message)
            }
            if (fileValidation is BackupValidationResult.Invalid) {
                warnings.addAll(fileValidation.warnings.map { it.message })
            }

            // Build restore plan
            val plan = restorePlanner.buildRestorePlan(uri, restoreMode).getOrThrow()

            // Validate manifest
            val manifestValidation = validationPipeline.validateManifest(plan.manifest)
            warnings.addAll(plan.warnings)
            if (manifestValidation is BackupValidationResult.Invalid) {
                if (manifestValidation.fatalErrors.isNotEmpty()) {
                    throw IllegalArgumentException(manifestValidation.fatalErrors.first().message)
                }
                warnings.addAll(manifestValidation.warnings.map { it.message })
            }

            // 单个模块校验不过（校验值对不上等）只跳过该模块并说明原因，
            // 不再让整个备份文件被判「无效」——格式文档约定如此，旧版本在这里是直接抛异常。
            val skippedModules = mutableSetOf<BackupSection>()
            val oversizedModules = plan.availableModules.filter { section ->
                val info = plan.manifest.modules[section.key]
                info != null && info.sizeBytes > BackupReader.MAX_MODULE_PAYLOAD_BYTES
            }
            oversizedModules.forEach { section ->
                val sizeBytes = plan.manifest.modules.getValue(section.key).sizeBytes
                warnings.add(
                    "${section.label}: payload is ${sizeBytes / (1024 * 1024)}MB, " +
                        "so preview validation was skipped to avoid running out of memory."
                )
            }

            // 整个包只解压一次：readModulePayload 每次都会把整包从头读一遍再挑出一个模块，
            // 逐模块调用时 18 个模块就是 18 遍全量解压，大备份预览时像卡死。
            val previewKeys = (plan.availableModules - oversizedModules).map { it.key }
            val previewPayloads = if (previewKeys.isEmpty()) {
                emptyMap()
            } else {
                backupReader.readModulePayloads(uri, previewKeys).getOrThrow()
            }

            (plan.availableModules - oversizedModules).toList().sortedBy { it.key }.forEach { section ->
                val payload = previewPayloads[section.key]
                    ?: throw IllegalArgumentException("Module '${section.key}' not found in backup")

                val moduleValidation = validationPipeline.validateModulePayload(
                    section = section,
                    payload = payload,
                    manifest = plan.manifest
                )
                if (moduleValidation is BackupValidationResult.Invalid) {
                    val fatal = moduleValidation.fatalErrors.firstOrNull()
                    if (fatal != null) {
                        skippedModules += section
                        warnings.add("${section.label}: ${fatal.message}")
                        return@forEach
                    }
                    warnings.addAll(
                        moduleValidation.warnings.map { warning ->
                            "${section.label}: ${warning.message}"
                        }
                    )
                }
            }

            if (skippedModules.isNotEmpty() && plan.availableModules.all { it in skippedModules }) {
                // 没有一个模块是可用的：这时才算备份文件本身无效
                throw IllegalArgumentException(warnings.last())
            }

            plan.copy(
                warnings = warnings,
                availableModules = plan.availableModules - skippedModules,
                selectedModules = plan.selectedModules - skippedModules,
                moduleDetails = plan.moduleDetails.filterKeys { it !in skippedModules }
            )
        }
    }

    /**
     * Executes a restore according to the given plan.
     */
    suspend fun restore(
        uri: Uri,
        plan: RestorePlan,
        onProgress: (BackupTransferProgressUpdate) -> Unit
    ): RestoreResult = withContext(Dispatchers.IO) {
        val result = restoreExecutor.execute(uri, plan, onProgress)

        // Add to backup history on successful inspection/restore
        if (result is RestoreResult.Success) {
            try {
                val docFile = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)
                backupHistoryRepository.addEntry(
                    BackupHistoryEntry(
                        uri = uri.toString(),
                        displayName = docFile?.name ?: "backup.pxpl",
                        createdAt = plan.manifest.createdAt,
                        schemaVersion = plan.manifest.schemaVersion,
                        modules = plan.manifest.modules.keys,
                        sizeBytes = docFile?.length() ?: 0,
                        appVersion = plan.manifest.appVersion
                    )
                )
            } catch (_: Exception) {
                // Non-critical; don't fail restore because of history persistence
            }
        }

        result
    }

    fun getBackupHistory(): Flow<List<BackupHistoryEntry>> {
        return backupHistoryRepository.historyFlow
    }

    suspend fun removeBackupHistoryEntry(uri: String) {
        backupHistoryRepository.removeEntry(uri)
    }

    private fun reportProgress(
        onProgress: (BackupTransferProgressUpdate) -> Unit,
        operation: BackupOperationType,
        step: Int,
        totalSteps: Int,
        title: String,
        detail: String,
        section: BackupSection? = null
    ) {
        onProgress(
            BackupTransferProgressUpdate(
                operation = operation,
                step = step,
                totalSteps = totalSteps,
                title = title,
                detail = detail,
                section = section
            )
        )
    }
}
