package com.theveloper.pixelplay.data.backup

import android.content.Context
import android.net.Uri
import com.theveloper.pixelplay.data.backup.format.BackupReader
import com.theveloper.pixelplay.data.backup.format.BackupWriter
import com.theveloper.pixelplay.data.backup.history.BackupHistoryRepository
import com.theveloper.pixelplay.data.backup.model.BackupManifest
import com.theveloper.pixelplay.data.backup.model.BackupModuleInfo
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupValidationResult
import com.theveloper.pixelplay.data.backup.model.DeviceInfo
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreDetail
import com.theveloper.pixelplay.data.backup.model.RestorePlan
import com.theveloper.pixelplay.data.backup.model.ValidationError
import com.theveloper.pixelplay.data.backup.module.BackupModuleHandler
import com.theveloper.pixelplay.data.backup.restore.RestoreExecutor
import com.theveloper.pixelplay.data.backup.restore.RestorePlanner
import com.theveloper.pixelplay.data.backup.validation.ValidationPipeline
import com.theveloper.pixelplay.utils.AppLocaleManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupManagerTest {

    private val context: Context = mockk(relaxed = true)
    private val backupWriter: BackupWriter = mockk()
    private val backupReader: BackupReader = mockk()
    private val restorePlanner: RestorePlanner = mockk()
    private val restoreExecutor: RestoreExecutor = mockk()
    private val validationPipeline: ValidationPipeline = mockk()
    private val backupHistoryRepository: BackupHistoryRepository = mockk(relaxed = true)

    private val manager = BackupManager(
        context = context,
        backupWriter = backupWriter,
        backupReader = backupReader,
        restorePlanner = restorePlanner,
        restoreExecutor = restoreExecutor,
        validationPipeline = validationPipeline,
        backupHistoryRepository = backupHistoryRepository,
        handlers = emptyMap<BackupSection, BackupModuleHandler>()
    )

    private val backupUri: Uri = mockk(relaxed = true)

    @BeforeEach
    fun stubLocaleStrings() {
        // section.label / 进度文案依赖 Android 资源，JVM 单测里用固定占位字符串替身。
        mockkObject(AppLocaleManager)
        every { AppLocaleManager.getString(any(), *anyVararg()) } answers { "res-${firstArg<Int>()}" }
    }

    @AfterEach
    fun restoreLocaleStrings() {
        unmockkObject(AppLocaleManager)
    }

    @Test
    fun `inspectBackup surfaces file and module warnings in the restore plan`() = runTest {
        val plan = restorePlan(selectedModules = setOf(BackupSection.LISTENING_STATS))

        every { validationPipeline.validateFile(backupUri) } returns BackupValidationResult.Invalid(
            listOf(
                ValidationError(
                    code = "FILE_EXTENSION",
                    message = "File extension is not .pxpl.",
                    severity = com.theveloper.pixelplay.data.backup.model.Severity.WARNING
                )
            )
        )
        coEvery { restorePlanner.buildRestorePlan(backupUri) } returns Result.success(plan)
        every { validationPipeline.validateManifest(plan.manifest) } returns BackupValidationResult.Valid
        coEvery {
            backupReader.readModulePayloads(backupUri, any())
        } returns Result.success(
            mapOf(BackupSection.LISTENING_STATS.key to """[{"playCount": 1}]""")
        )
        every {
            validationPipeline.validateModulePayload(
                BackupSection.LISTENING_STATS,
                """[{"playCount": 1}]""",
                plan.manifest
            )
        } returns BackupValidationResult.Invalid(
            listOf(
                ValidationError(
                    code = "MISSING_SONG_ID",
                    message = "ListeningStats[0]: missing songId",
                    module = BackupSection.LISTENING_STATS.key,
                    severity = com.theveloper.pixelplay.data.backup.model.Severity.WARNING
                )
            )
        )

        val result = manager.inspectBackup(backupUri).getOrThrow()

        assertEquals(
            listOf(
                "File extension is not .pxpl.",
                "${BackupSection.LISTENING_STATS.label}: ListeningStats[0]: missing songId"
            ),
            result.warnings
        )
    }

    @Test
    fun `inspectBackup fails when the manifest lists a module without payload`() = runTest {
        val plan = restorePlan(selectedModules = setOf(BackupSection.FAVORITES))

        every { validationPipeline.validateFile(backupUri) } returns BackupValidationResult.Valid
        coEvery { restorePlanner.buildRestorePlan(backupUri) } returns Result.success(plan)
        every { validationPipeline.validateManifest(plan.manifest) } returns BackupValidationResult.Valid
        coEvery {
            backupReader.readModulePayloads(backupUri, any())
        } returns Result.failure(IllegalArgumentException("Module 'favorites' not found in backup"))

        val result = manager.inspectBackup(backupUri)

        assertTrue(result.isFailure)
        assertEquals(
            "Module 'favorites' not found in backup",
            result.exceptionOrNull()?.message
        )
    }

    @Test
    fun `inspectBackup skips a module whose checksum fails instead of rejecting the whole backup`() = runTest {
        val plan = restorePlan(selectedModules = setOf(BackupSection.FAVORITES, BackupSection.ASSETS))

        every { validationPipeline.validateFile(backupUri) } returns BackupValidationResult.Valid
        coEvery { restorePlanner.buildRestorePlan(backupUri) } returns Result.success(plan)
        every { validationPipeline.validateManifest(plan.manifest) } returns BackupValidationResult.Valid
        coEvery { backupReader.readModulePayloads(backupUri, any()) } returns Result.success(
            mapOf(
                BackupSection.FAVORITES.key to "[]",
                BackupSection.ASSETS.key to """{"files":[]}"""
            )
        )
        every {
            validationPipeline.validateModulePayload(BackupSection.FAVORITES, any(), any())
        } returns BackupValidationResult.Invalid(
            listOf(
                ValidationError(
                    code = "CHECKSUM_MISMATCH",
                    message = "Checksum mismatch for module 'favorites'. The backup may be corrupted.",
                    module = BackupSection.FAVORITES.key
                )
            )
        )
        every {
            validationPipeline.validateModulePayload(BackupSection.ASSETS, any(), any())
        } returns BackupValidationResult.Valid

        val result = manager.inspectBackup(backupUri).getOrThrow()

        assertEquals(setOf(BackupSection.ASSETS), result.availableModules)
        assertEquals(setOf(BackupSection.ASSETS), result.selectedModules)
        assertEquals(setOf(BackupSection.ASSETS), result.moduleDetails.keys)
        assertTrue(result.warnings.any { it.contains("Checksum mismatch for module 'favorites'") })
    }

    @Test
    fun `inspectBackup fails when every module fails validation`() = runTest {
        val plan = restorePlan(selectedModules = setOf(BackupSection.FAVORITES))

        every { validationPipeline.validateFile(backupUri) } returns BackupValidationResult.Valid
        coEvery { restorePlanner.buildRestorePlan(backupUri) } returns Result.success(plan)
        every { validationPipeline.validateManifest(plan.manifest) } returns BackupValidationResult.Valid
        coEvery { backupReader.readModulePayloads(backupUri, any()) } returns Result.success(
            mapOf(BackupSection.FAVORITES.key to "[]")
        )
        every {
            validationPipeline.validateModulePayload(BackupSection.FAVORITES, any(), any())
        } returns BackupValidationResult.Invalid(
            listOf(ValidationError(code = "CHECKSUM_MISMATCH", message = "Checksum mismatch for module 'favorites'."))
        )

        val result = manager.inspectBackup(backupUri)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Checksum mismatch"))
    }

    @Test
    fun `inspectBackup skips oversized module preview validation`() = runTest {
        val oversizedModule = BackupReader.MAX_MODULE_PAYLOAD_BYTES + 1L
        val plan = restorePlan(
            selectedModules = setOf(BackupSection.PLAYBACK_HISTORY),
            moduleSizeBytes = oversizedModule
        )

        every { validationPipeline.validateFile(backupUri) } returns BackupValidationResult.Valid
        coEvery { restorePlanner.buildRestorePlan(backupUri) } returns Result.success(plan)
        every { validationPipeline.validateManifest(plan.manifest) } returns BackupValidationResult.Valid

        val result = manager.inspectBackup(backupUri).getOrThrow()

        assertTrue(
            result.warnings.any { it.contains("preview validation was skipped", ignoreCase = true) }
        )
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
                platform = BackupManifest.PLATFORM_ANDROID,
                createdAt = 1_700_000_000_000,
                createdAtIso = "2023-11-14T22:13:20Z",
                deviceInfo = DeviceInfo(),
                modules = modules
            ),
            backupUri = "content://pixelplay/test-backup",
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
