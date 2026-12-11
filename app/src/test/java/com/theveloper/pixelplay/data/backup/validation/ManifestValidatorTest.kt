package com.theveloper.pixelplay.data.backup.validation

import com.theveloper.pixelplay.data.backup.model.BackupManifest
import com.theveloper.pixelplay.data.backup.model.BackupModuleInfo
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.MessageDigest

class ManifestValidatorTest {

    private val validator = ManifestValidator()

    @Test
    fun `valid v4 manifest passes validation`() {
        val manifest = BackupManifest(
            schemaVersion = 4,
            minReaderVersion = 4,
            appVersion = "1.0.0",
            buildNumber = "100",
            platform = BackupManifest.PLATFORM_ANDROID,
            createdAt = System.currentTimeMillis(),
            modules = mapOf(
                "playlists" to BackupModuleInfo(checksum = "sha256:abc", entryCount = 5, sizeBytes = 1024)
            )
        )
        val result = validator.validate(manifest)
        assertTrue(result.isValid())
    }

    @Test
    fun `schema version 0 fails with error`() {
        val manifest = BackupManifest(schemaVersion = 0, createdAt = System.currentTimeMillis())
        val result = validator.validate(manifest)
        assertTrue(result is BackupValidationResult.Invalid)
        val errors = (result as BackupValidationResult.Invalid).fatalErrors
        assertTrue(errors.any { it.code == "SCHEMA_TOO_OLD" })
    }

    @Test
    fun `future schema version emits warning`() {
        val manifest = BackupManifest(schemaVersion = 99, createdAt = System.currentTimeMillis())
        val result = validator.validate(manifest)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "SCHEMA_TOO_NEW" })
    }

    @Test
    fun `min reader version newer than supported is a fatal error`() {
        val manifest = BackupManifest(
            schemaVersion = 4,
            minReaderVersion = 5,
            createdAt = System.currentTimeMillis()
        )
        val result = validator.validate(manifest)
        assertTrue(result is BackupValidationResult.Invalid)
        val errors = (result as BackupValidationResult.Invalid).fatalErrors
        assertTrue(errors.any { it.code == "MIN_READER_TOO_NEW" })
        assertFalse(result.isValid())
    }

    @Test
    fun `timestamp far in the future emits warning`() {
        val manifest = BackupManifest(
            schemaVersion = 4,
            createdAt = System.currentTimeMillis() + 86_400_000 * 2 // 2 days ahead
        )
        val result = validator.validate(manifest)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "TIMESTAMP_FUTURE" })
    }

    @Test
    fun `old timestamp emits warning`() {
        val manifest = BackupManifest(
            schemaVersion = 4,
            createdAt = 1_000_000_000_000 // ~2001
        )
        val result = validator.validate(manifest)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "TIMESTAMP_OLD" })
    }

    @Test
    fun `unknown module key emits warning`() {
        val manifest = BackupManifest(
            schemaVersion = 4,
            createdAt = System.currentTimeMillis(),
            modules = mapOf(
                "unknown_module_xyz" to BackupModuleInfo(checksum = "", entryCount = 0, sizeBytes = 0)
            )
        )
        val result = validator.validate(manifest)
        assertTrue(result is BackupValidationResult.Invalid)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertTrue(warnings.any { it.code == "UNKNOWN_MODULE" })
    }

    @Test
    fun `legacy v3 module keys are reported as unknown and skipped`() {
        val manifest = BackupManifest(
            schemaVersion = 4,
            createdAt = System.currentTimeMillis(),
            modules = mapOf(
                "engagement_stats" to BackupModuleInfo(checksum = "", entryCount = 1, sizeBytes = 2),
                "favorites" to BackupModuleInfo(checksum = "", entryCount = 1, sizeBytes = 2)
            )
        )
        val result = validator.validate(manifest)
        val warnings = (result as BackupValidationResult.Invalid).warnings
        assertEquals(1, warnings.count { it.code == "UNKNOWN_MODULE" })
        assertEquals("engagement_stats", warnings.first { it.code == "UNKNOWN_MODULE" }.module)
    }

    @Test
    fun `verifyChecksum returns true for matching payload`() {
        val payload = """[{"songId": 123}]"""
        val hash = sha256(payload.toByteArray(Charsets.UTF_8))
        val manifest = BackupManifest(
            modules = mapOf(
                "favorites" to BackupModuleInfo(checksum = "sha256:$hash", entryCount = 1, sizeBytes = payload.length.toLong())
            )
        )
        assertTrue(validator.verifyChecksum("favorites", payload, manifest))
    }

    @Test
    fun `verifyChecksum returns false for mismatched payload`() {
        val manifest = BackupManifest(
            modules = mapOf(
                "favorites" to BackupModuleInfo(checksum = "sha256:0000000000000000000000000000000000000000000000000000000000000000", entryCount = 1, sizeBytes = 10)
            )
        )
        assertFalse(validator.verifyChecksum("favorites", """[{"songId": 999}]""", manifest))
    }

    @Test
    fun `verifyChecksum returns true when no checksum in manifest`() {
        val manifest = BackupManifest(modules = emptyMap())
        assertTrue(validator.verifyChecksum("favorites", "any payload", manifest))
    }

    @Test
    fun `verifyAssetChecksum aggregates sorted path and content hashes`() {
        val files = mapOf(
            "images/cover.jpg" to byteArrayOf(9, 8),
            "fonts/x.ttf" to byteArrayOf(1, 2, 3)
        )
        val manifest = BackupManifest(
            modules = mapOf(
                "assets" to BackupModuleInfo(checksum = "sha256:${aggregate(files)}", entryCount = 2, sizeBytes = 5)
            )
        )
        assertTrue(validator.verifyAssetChecksum(files, manifest))
        assertTrue(validator.verifyAssetChecksum(files.toList().reversed().toMap(), manifest))
        assertFalse(
            validator.verifyAssetChecksum(
                mapOf("fonts/x.ttf" to byteArrayOf(1, 2, 4)),
                manifest
            )
        )
    }

    @Test
    fun `verifyAssetChecksum returns true when manifest has no assets checksum`() {
        assertTrue(validator.verifyAssetChecksum(mapOf("a" to byteArrayOf(1)), BackupManifest()))
    }

    private fun aggregate(files: Map<String, ByteArray>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        files.toSortedMap().forEach { (path, bytes) ->
            digest.update(path.toByteArray(Charsets.UTF_8))
            digest.update('\n'.code.toByte())
            digest.update(sha256(bytes).toByteArray(Charsets.UTF_8))
            digest.update('\n'.code.toByte())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(data).joinToString("") { "%02x".format(it) }
    }
}
