package com.theveloper.pixelplay.data.backup.validation

import android.net.Uri
import com.theveloper.pixelplay.data.backup.model.BackupManifest
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import com.theveloper.pixelplay.data.backup.model.Severity
import com.theveloper.pixelplay.data.backup.model.ValidationError
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ValidationPipeline @Inject constructor(
    private val fileValidator: BackupFileValidator,
    private val manifestValidator: ManifestValidator,
    private val moduleSchemaValidator: ModuleSchemaValidator
) {
    /**
     * Full validation: file → manifest → checksums → per-module schemas.
     */
    fun validateFile(uri: Uri): BackupValidationResult {
        return fileValidator.validate(uri)
    }

    fun validateManifest(manifest: BackupManifest): BackupValidationResult {
        return manifestValidator.validate(manifest)
    }

    fun validateModulePayload(
        section: BackupSection,
        payload: String,
        manifest: BackupManifest? = null
    ): BackupValidationResult {
        val errors = mutableListOf<ValidationError>()

        // Checksum verification (if manifest available)
        // assets 例外：它的 checksum 是二进制条目的聚合哈希（docs/backup-format-v4.md），
        // 不是 assets.json 正文的哈希。以前拿它去比正文，任何带 assets 的备份导入都必然报「校验不匹配」。
        // 二进制的聚合校验在 [validateAssetBinaries] 里做。
        if (manifest != null && section != BackupSection.ASSETS &&
            !manifestValidator.verifyChecksum(section.key, payload, manifest)
        ) {
            errors.add(ValidationError(
                "CHECKSUM_MISMATCH",
                "Checksum mismatch for module '${section.label}'. The backup may be corrupted.",
                module = section.key
            ))
            return BackupValidationResult.Invalid(errors)
        }

        // Schema validation
        val schemaResult = moduleSchemaValidator.validate(section, payload)
        if (schemaResult is BackupValidationResult.Invalid) {
            errors.addAll(schemaResult.errors)
        }

        return if (errors.any { it.severity == Severity.ERROR }) {
            BackupValidationResult.Invalid(errors)
        } else if (errors.isNotEmpty()) {
            BackupValidationResult.Invalid(errors)
        } else {
            BackupValidationResult.Valid
        }
    }

    /**
     * assets 二进制条目的聚合校验（清单里的 assets.checksum 只对应二进制，不对应 JSON 正文）。
     * 清单没有 assets 记录或记录的不是 sha256 时视为通过。
     */
    fun validateAssetBinaries(
        files: Map<String, ByteArray>,
        manifest: BackupManifest
    ): BackupValidationResult {
        if (!manifest.modules.containsKey(BackupSection.ASSETS.key)) return BackupValidationResult.Valid
        return if (manifestValidator.verifyAssetChecksum(files, manifest)) {
            BackupValidationResult.Valid
        } else {
            BackupValidationResult.Invalid(
                listOf(
                    ValidationError(
                        "CHECKSUM_MISMATCH",
                        "Checksum mismatch for module '${BackupSection.ASSETS.key}'. The backup may be corrupted.",
                        module = BackupSection.ASSETS.key
                    )
                )
            )
        }
    }

    /**
     * Collect all warnings from validation results (non-fatal).
     */
    fun collectWarnings(vararg results: BackupValidationResult): List<ValidationError> {
        return results.flatMap { result ->
            when (result) {
                is BackupValidationResult.Invalid -> result.warnings
                is BackupValidationResult.Valid -> emptyList()
            }
        }
    }
}
