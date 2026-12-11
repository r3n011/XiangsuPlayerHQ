package com.theveloper.pixelplay.data.backup.validation

import com.theveloper.pixelplay.data.backup.model.BackupManifest
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import com.theveloper.pixelplay.data.backup.model.Severity
import com.theveloper.pixelplay.data.backup.model.ValidationError
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ManifestValidator @Inject constructor() {

    fun validate(manifest: BackupManifest): BackupValidationResult {
        val errors = mutableListOf<ValidationError>()

        // Schema version check
        if (manifest.schemaVersion < BackupManifest.MIN_SUPPORTED_VERSION) {
            errors.add(ValidationError("SCHEMA_TOO_OLD", "Backup schema version ${manifest.schemaVersion} is not supported."))
        }
        if (manifest.schemaVersion > BackupManifest.CURRENT_SCHEMA_VERSION) {
            errors.add(ValidationError(
                "SCHEMA_TOO_NEW",
                "Backup was created with a newer app version (schema v${manifest.schemaVersion}). Some data may not be restored.",
                severity = Severity.WARNING
            ))
        }
        // minReaderVersion：只有 v4 字段可信；旧文件没有该字段，默认等于当前版本
        if (manifest.minReaderVersion > BackupManifest.CURRENT_SCHEMA_VERSION) {
            errors.add(ValidationError(
                "MIN_READER_TOO_NEW",
                "Backup requires reader version ${manifest.minReaderVersion}, newer than this app supports.",
                severity = Severity.ERROR
            ))
        }

        // Timestamp check
        val now = System.currentTimeMillis()
        if (manifest.createdAt > now + 86_400_000) { // 1 day tolerance
            errors.add(ValidationError("TIMESTAMP_FUTURE", "Backup has a timestamp in the future.", severity = Severity.WARNING))
        }
        if (manifest.createdAt < 1_700_000_000_000) { // Before ~Nov 2023
            errors.add(ValidationError("TIMESTAMP_OLD", "Backup has an unusually old timestamp.", severity = Severity.WARNING))
        }

        // Module keys check
        val knownKeys = BackupSection.entries.map { it.key }.toSet()
        manifest.modules.keys.forEach { key ->
            if (key !in knownKeys) {
                errors.add(ValidationError(
                    "UNKNOWN_MODULE",
                    "Unknown module '$key' in backup. It will be skipped.",
                    module = key,
                    severity = Severity.WARNING
                ))
            }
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
     * Verifies the checksum of a module payload against the manifest.
     */
    fun verifyChecksum(moduleKey: String, payload: String, manifest: BackupManifest): Boolean {
        val expectedChecksum = manifest.modules[moduleKey]?.checksum ?: return true
        if (!expectedChecksum.startsWith("sha256:")) return true

        val expectedHash = expectedChecksum.removePrefix("sha256:")
        val actualHash = sha256(payload.toByteArray(Charsets.UTF_8))
        return expectedHash == actualHash
    }

    /**
     * assets 聚合校验：按路径排序，对 `路径 + "\n" + sha256(内容) + "\n"` 再取 SHA-256。
     */
    fun verifyAssetChecksum(files: Map<String, ByteArray>, manifest: BackupManifest): Boolean {
        val expectedChecksum = manifest.modules[BackupSection.ASSETS.key]?.checksum ?: return true
        if (!expectedChecksum.startsWith("sha256:")) return true
        val digest = MessageDigest.getInstance("SHA-256")
        files.toSortedMap().forEach { (path, bytes) ->
            digest.update(path.toByteArray(Charsets.UTF_8))
            digest.update('\n'.code.toByte())
            digest.update(sha256(bytes).toByteArray(Charsets.UTF_8))
            digest.update('\n'.code.toByte())
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        return actual == expectedChecksum.removePrefix("sha256:")
    }

    private fun sha256(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(data).joinToString("") { "%02x".format(it) }
    }
}
