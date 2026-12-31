package com.theveloper.pixelplay.data.backup.restore

import android.net.Uri
import android.util.Log
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.backup.format.BackupReader
import com.theveloper.pixelplay.data.backup.model.BackupOperationType
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupTransferProgressUpdate
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestorePlan
import com.theveloper.pixelplay.data.backup.model.RestoreResult
import com.theveloper.pixelplay.data.backup.module.BackupModuleHandler
import com.theveloper.pixelplay.data.backup.validation.ValidationPipeline
import com.theveloper.pixelplay.utils.AppLocaleManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RestoreExecutor @Inject constructor(
    private val backupReader: BackupReader,
    private val validationPipeline: ValidationPipeline,
    private val handlers: Map<BackupSection, @JvmSuppressWildcards BackupModuleHandler>
) {
    companion object {
        private const val TAG = "RestoreExecutor"
    }

    suspend fun execute(
        uri: Uri,
        plan: RestorePlan,
        onProgress: (BackupTransferProgressUpdate) -> Unit
    ): RestoreResult = withContext(Dispatchers.IO) {
        val selectedModules = plan.selectedModules.toList().sortedBy { it.key }
        val totalSteps = selectedModules.size * 2 + 3
        var step = 0

        // ---- PHASE 1: SNAPSHOT ----
        reportProgress(
            onProgress, ++step, totalSteps,
            AppLocaleManager.getString(R.string.backup_progress_snapshot_title),
            AppLocaleManager.getString(R.string.backup_progress_snapshot_desc)
        )

        val snapshots = mutableMapOf<BackupSection, String>()
        try {
            selectedModules.forEach { section ->
                handlers[section]?.let { snapshots[section] = it.snapshot() }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Snapshot phase failed", e)
            return@withContext RestoreResult.TotalFailure("Failed to capture current state: ${e.message}")
        }

        reportProgress(
            onProgress, ++step, totalSteps,
            AppLocaleManager.getString(R.string.backup_progress_preparing_restore),
            AppLocaleManager.getString(R.string.backup_progress_preparing_restore_desc)
        )

        val assetBinaries = if (BackupSection.ASSETS in plan.selectedModules) {
            backupReader.readAssetBinaries(uri).getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val reports = mutableListOf<ModuleRestoreReport>()
        val restoredModules = mutableListOf<BackupSection>()
        var currentSection: BackupSection? = null

        // assets 的二进制单独做聚合校验（清单里的 assets.checksum 对应的是二进制而不是 JSON 正文）；
        // 对不上就只跳过 assets，不把来源不明的文件写到 filesDir，也不影响其它模块。
        val skippedModules = mutableSetOf<BackupSection>()
        if (BackupSection.ASSETS in plan.selectedModules) {
            val assetValidation = validationPipeline.validateAssetBinaries(assetBinaries, plan.manifest)
            if (assetValidation is BackupValidationResult.Invalid && assetValidation.fatalErrors.isNotEmpty()) {
                reports += ModuleRestoreReport(
                    key = BackupSection.ASSETS.key,
                    failed = 1,
                    error = assetValidation.fatalErrors.first().message
                )
                skippedModules += BackupSection.ASSETS
            }
        }

        try {
            // 体积检查放在读包之前：超限的模块还没解压就拒绝，不会被读进内存。
            // currentSection 先记下，失败时和原来一样回滚这个模块的快照。
            selectedModules.forEach { section ->
                val moduleInfo = plan.manifest.modules[section.key]
                if (section !in skippedModules && moduleInfo != null &&
                    moduleInfo.sizeBytes > BackupReader.MAX_MODULE_PAYLOAD_BYTES
                ) {
                    currentSection = section
                    throw IllegalStateException(
                        "Backup payload for ${section.label} is ${moduleInfo.sizeBytes / (1024 * 1024)}MB, " +
                            "which exceeds the ${BackupReader.MAX_MODULE_PAYLOAD_BYTES / (1024 * 1024)}MB restore safety limit."
                    )
                }
            }

            // 要恢复的模块一次性读出：readModulePayload 每次都会把整包从头解压一遍再挑出一个模块，
            // 逐模块调用时 18 个模块就是 18 遍全量解压，大备份看起来像卡死。
            val keysToLoad = selectedModules.filter { it !in skippedModules }.map { it.key }
            val payloadsByModule = if (keysToLoad.isEmpty()) {
                emptyMap()
            } else {
                backupReader.readModulePayloads(uri, keysToLoad).getOrThrow()
            }

            selectedModules.forEach { section ->
                if (section in skippedModules) return@forEach
                currentSection = section
                val handler = handlers[section]
                    ?: throw IllegalStateException("No handler for module ${section.key}")

                val payload = payloadsByModule[section.key]
                    ?: throw IllegalArgumentException("Module '${section.key}' not found in backup")

                val validationResult = validationPipeline.validateModulePayload(section, payload, plan.manifest)
                if (validationResult is BackupValidationResult.Invalid &&
                    validationResult.fatalErrors.isNotEmpty()
                ) {
                    // 单模块校验失败只影响该模块，不中断整包。
                    reports += ModuleRestoreReport(
                        key = section.key,
                        failed = 1,
                        error = validationResult.fatalErrors.first().message
                    )
                    return@forEach
                }

                reportProgress(
                    onProgress, ++step, totalSteps,
                    AppLocaleManager.getString(R.string.backup_progress_validated_module, section.label),
                    section.description,
                    section
                )
                reportProgress(
                    onProgress, ++step, totalSteps,
                    AppLocaleManager.getString(R.string.backup_progress_restoring_module, section.label),
                    section.description,
                    section
                )

                val report = handler.restore(payload, plan.restoreMode, assetBinaries)
                reports += report
                restoredModules.add(section)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Restore failed while processing backup module, rolling back", e)
            var rollbackSuccess = true
            val rollbackOrder = (restoredModules + listOfNotNull(currentSection)).distinct().asReversed()
            rollbackOrder.forEach { section ->
                try {
                    snapshots[section]?.let { handlers[section]?.rollback(it) }
                } catch (rollbackError: Exception) {
                    Log.e(TAG, "Rollback failed for ${section.key}", rollbackError)
                    rollbackSuccess = false
                }
            }

            val failedReason = e.message ?: "Unknown error"
            val failedSection = currentSection

            if (rollbackSuccess) {
                val failedLabel = failedSection?.label ?: "unknown module"
                return@withContext RestoreResult.TotalFailure(
                    AppLocaleManager.getString(
                        R.string.backup_progress_restore_failed,
                        failedLabel,
                        failedReason
                    ),
                    reports
                )
            }

            return@withContext RestoreResult.PartialFailure(
                succeeded = restoredModules.toSet(),
                failed = failedSection?.let { mapOf(it to failedReason) }.orEmpty(),
                rolledBack = false,
                reports = reports
            )
        }

        reportProgress(
            onProgress, ++step, totalSteps,
            AppLocaleManager.getString(R.string.backup_progress_restore_complete),
            AppLocaleManager.getString(R.string.backup_progress_restore_complete_desc)
        )

        RestoreResult.Success(reports)
    }

    private fun reportProgress(
        onProgress: (BackupTransferProgressUpdate) -> Unit,
        step: Int,
        totalSteps: Int,
        title: String,
        detail: String,
        section: BackupSection? = null
    ) {
        onProgress(
            BackupTransferProgressUpdate(
                operation = BackupOperationType.IMPORT,
                step = step,
                totalSteps = totalSteps,
                title = title,
                detail = detail,
                section = section
            )
        )
    }
}
