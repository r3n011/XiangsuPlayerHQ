package com.theveloper.pixelplay.data.backup.restore

import android.net.Uri
import com.theveloper.pixelplay.data.backup.format.BackupReader
import com.theveloper.pixelplay.data.backup.model.BackupManifest
import com.theveloper.pixelplay.data.backup.model.BackupModuleInfo
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import com.theveloper.pixelplay.data.backup.model.DeviceInfo
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreDetail
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestorePlan
import com.theveloper.pixelplay.data.backup.model.RestoreResult
import com.theveloper.pixelplay.data.backup.model.ValidationError
import com.theveloper.pixelplay.data.backup.module.BackupModuleHandler
import com.theveloper.pixelplay.data.backup.validation.ValidationPipeline
import com.theveloper.pixelplay.utils.AppLocaleManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RestoreExecutorTest {

    private val backupReader: BackupReader = mockk()
    private val validationPipeline: ValidationPipeline = mockk()
    private val favoritesHandler: BackupModuleHandler = mockk(relaxed = true)
    private val playbackHistoryHandler: BackupModuleHandler = mockk(relaxed = true)
    private val assetsHandler: BackupModuleHandler = mockk(relaxed = true)

    private val executor = RestoreExecutor(
        backupReader = backupReader,
        validationPipeline = validationPipeline,
        handlers = mapOf(
            BackupSection.FAVORITES to favoritesHandler,
            BackupSection.PLAYBACK_HISTORY to playbackHistoryHandler,
            BackupSection.ASSETS to assetsHandler
        )
    )

    private val backupUri: Uri = mockk(relaxed = true)

    @BeforeEach
    fun stubLocaleStrings() {
        mockkObject(AppLocaleManager)
        every { AppLocaleManager.getString(any(), *anyVararg()) } answers {
            val flattened = args.flatMap { arg ->
                if (arg is Array<*>) arg.toList() else listOf(arg)
            }
            if (flattened.firstOrNull() == com.theveloper.pixelplay.R.string.backup_progress_restore_failed) {
                "Restore failed at ${flattened[1]}: ${flattened[2]}. All applied changes were rolled back."
            } else {
                "progress"
            }
        }
    }

    @AfterEach
    fun restoreLocaleStrings() {
        unmockkObject(AppLocaleManager)
    }

    @Test
    fun `execute returns per module reports on success`() = runTest {
        val plan = restorePlan(
            selectedModules = setOf(BackupSection.FAVORITES, BackupSection.PLAYBACK_HISTORY)
        )

        coEvery { favoritesHandler.snapshot() } returns "favorites-snapshot"
        coEvery { playbackHistoryHandler.snapshot() } returns "history-snapshot"
        coEvery { backupReader.readModulePayloads(backupUri, any()) } returns
            Result.success(
                mapOf(
                    BackupSection.FAVORITES.key to "favorites-payload",
                    BackupSection.PLAYBACK_HISTORY.key to "history-payload"
                )
            )
        every { validationPipeline.validateModulePayload(any(), any(), any()) } returns
            BackupValidationResult.Valid
        coEvery { favoritesHandler.restore("favorites-payload", any(), any()) } returns
            ModuleRestoreReport(key = "favorites", restored = 2)
        coEvery { playbackHistoryHandler.restore("history-payload", any(), any()) } returns
            ModuleRestoreReport(key = "playback_history", restored = 5)

        val result = executor.execute(backupUri, plan) { }

        val success = assertInstanceOf(RestoreResult.Success::class.java, result)
        assertEquals(
            listOf("favorites" to 2, "playback_history" to 5),
            success.reports.map { it.key to it.restored }
        )
        coVerify(exactly = 0) { favoritesHandler.rollback(any()) }
        // 整个包只解压一遍，而不是每个模块各读一遍
        coVerify(exactly = 1) { backupReader.readModulePayloads(backupUri, any()) }
        coVerify(exactly = 0) { backupReader.readModulePayload(any(), any()) }
    }

    @Test
    fun `execute rolls back the module that fails during restore`() = runTest {
        val plan = restorePlan(
            selectedModules = setOf(BackupSection.FAVORITES, BackupSection.PLAYBACK_HISTORY)
        )

        coEvery { favoritesHandler.snapshot() } returns "favorites-snapshot"
        coEvery { playbackHistoryHandler.snapshot() } returns "history-snapshot"
        coEvery { backupReader.readModulePayloads(backupUri, any()) } returns
            Result.success(
                mapOf(
                    BackupSection.FAVORITES.key to "favorites-payload",
                    BackupSection.PLAYBACK_HISTORY.key to "history-payload"
                )
            )
        every {
            validationPipeline.validateModulePayload(any(), any(), any())
        } returns BackupValidationResult.Valid
        coEvery { favoritesHandler.restore("favorites-payload", any(), any()) } returns
            ModuleRestoreReport(key = "favorites", restored = 1)
        coEvery { playbackHistoryHandler.restore("history-payload", any(), any()) } throws
            IllegalStateException("boom")
        coEvery { favoritesHandler.rollback("favorites-snapshot") } returns Unit
        coEvery { playbackHistoryHandler.rollback("history-snapshot") } returns Unit

        val result = executor.execute(backupUri, plan) { }

        val failure = assertInstanceOf(RestoreResult.TotalFailure::class.java, result)
        assertTrue(failure.error.contains("boom"))
        coVerify(exactly = 1) { favoritesHandler.rollback("favorites-snapshot") }
        coVerify(exactly = 1) { playbackHistoryHandler.rollback("history-snapshot") }
    }

    @Test
    fun `execute fails when a selected module payload is missing`() = runTest {
        val plan = restorePlan(selectedModules = setOf(BackupSection.FAVORITES))

        coEvery { favoritesHandler.snapshot() } returns "favorites-snapshot"
        coEvery { backupReader.readModulePayloads(backupUri, any()) } returns
            Result.success(emptyMap())

        val result = executor.execute(backupUri, plan) { }

        val failure = assertInstanceOf(RestoreResult.TotalFailure::class.java, result)
        assertTrue(failure.error.contains("Module 'favorites' not found in backup"))
        coVerify(exactly = 1) { favoritesHandler.rollback("favorites-snapshot") }
        coVerify(exactly = 0) { favoritesHandler.restore(any(), any(), any()) }
    }

    @Test
    fun `execute fails before loading oversized module payload`() = runTest {
        val plan = restorePlan(
            selectedModules = setOf(BackupSection.PLAYBACK_HISTORY),
            moduleSizeBytes = BackupReader.MAX_MODULE_PAYLOAD_BYTES + 1L
        )

        coEvery { playbackHistoryHandler.snapshot() } returns "history-snapshot"

        val result = executor.execute(backupUri, plan) { }

        val failure = assertInstanceOf(RestoreResult.TotalFailure::class.java, result)
        assertTrue(failure.error.contains("restore safety limit"))
        coVerify(exactly = 0) { backupReader.readModulePayloads(any(), any()) }
        coVerify(exactly = 0) { backupReader.readModulePayload(any(), any()) }
        coVerify(exactly = 0) { playbackHistoryHandler.restore(any(), any(), any()) }
    }

    @Test
    fun `execute skips only assets when the binary aggregate checksum does not match`() = runTest {
        val plan = restorePlan(
            selectedModules = setOf(BackupSection.FAVORITES, BackupSection.ASSETS)
        )

        coEvery { favoritesHandler.snapshot() } returns "favorites-snapshot"
        coEvery { assetsHandler.snapshot() } returns "assets-snapshot"
        coEvery { backupReader.readAssetBinaries(backupUri) } returns
            Result.success(mapOf("fonts/x.ttf" to byteArrayOf(1, 2, 3)))
        every { validationPipeline.validateAssetBinaries(any(), any()) } returns
            BackupValidationResult.Invalid(
                listOf(
                    ValidationError(
                        code = "CHECKSUM_MISMATCH",
                        message = "Checksum mismatch for module 'assets'. The backup may be corrupted.",
                        module = BackupSection.ASSETS.key
                    )
                )
            )
        coEvery { backupReader.readModulePayloads(backupUri, any()) } returns
            Result.success(
                mapOf(
                    BackupSection.FAVORITES.key to "favorites-payload",
                    BackupSection.ASSETS.key to "assets-payload"
                )
            )
        every { validationPipeline.validateModulePayload(any(), any(), any()) } returns
            BackupValidationResult.Valid
        coEvery { favoritesHandler.restore("favorites-payload", any(), any()) } returns
            ModuleRestoreReport(key = "favorites", restored = 2)

        val result = executor.execute(backupUri, plan) { }

        val success = assertInstanceOf(RestoreResult.Success::class.java, result)
        assertEquals(listOf("assets", "favorites"), success.reports.map { it.key })
        assertEquals("Checksum mismatch for module 'assets'. The backup may be corrupted.", success.reports.first().error)
        coVerify(exactly = 0) { assetsHandler.restore(any(), any(), any()) }
        coVerify(exactly = 1) { favoritesHandler.restore("favorites-payload", any(), any()) }
    }

    private fun restorePlan(
        selectedModules: Set<BackupSection>,
        moduleSizeBytes: Long = 32
    ): RestorePlan {
        val modules = selectedModules.associate { section ->
            section.key to BackupModuleInfo(
                checksum = "sha256:test",
                entryCount = 1,
                sizeBytes = moduleSizeBytes,
                sensitive = section.sensitive
            )
        }
        return RestorePlan(
            manifest = BackupManifest(
                schemaVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
                minReaderVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
                appVersion = "test",
                createdAt = 1_700_000_000_000,
                createdAtIso = "2023-11-14T22:13:20Z",
                deviceInfo = DeviceInfo(),
                modules = modules
            ),
            backupUri = backupUri.toString(),
            availableModules = selectedModules,
            selectedModules = selectedModules,
            moduleDetails = selectedModules.associateWith {
                ModuleRestoreDetail(
                    entryCount = 1,
                    sizeBytes = moduleSizeBytes,
                    willOverwrite = true
                )
            }
        )
    }
}
