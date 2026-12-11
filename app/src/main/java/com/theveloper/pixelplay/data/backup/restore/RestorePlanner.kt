package com.theveloper.pixelplay.data.backup.restore

import android.net.Uri
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.backup.format.BackupReader
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreDetail
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.RestorePlan
import com.theveloper.pixelplay.utils.AppLocaleManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RestorePlanner @Inject constructor(
    private val backupReader: BackupReader
) {
    /**
     * Reads the backup manifest and builds a RestorePlan showing what modules
     * are available, their sizes, and whether they are sensitive.
     */
    suspend fun buildRestorePlan(
        uri: Uri,
        restoreMode: RestoreMode = RestoreMode.MERGE
    ): Result<RestorePlan> = withContext(Dispatchers.IO) {
        runCatching {
            val manifest = backupReader.readManifest(uri).getOrThrow()

            val warnings = mutableListOf<String>()
            val availableModules = manifest.modules.keys.mapNotNull { key ->
                val section = BackupSection.fromKey(key)
                if (section == null) {
                    warnings.add(
                        AppLocaleManager.getString(R.string.backup_warning_unknown_module, key)
                    )
                }
                section
            }.toSet()

            val moduleDetails = mutableMapOf<BackupSection, ModuleRestoreDetail>()
            availableModules.forEach { section ->
                val info = manifest.modules[section.key]
                moduleDetails[section] = ModuleRestoreDetail(
                    entryCount = info?.entryCount ?: 0,
                    sizeBytes = info?.sizeBytes ?: 0,
                    willOverwrite = restoreMode == RestoreMode.OVERWRITE,
                    sensitive = info?.sensitive == true || section.sensitive
                )
            }

            if (manifest.isLegacy) {
                warnings.add(
                    AppLocaleManager.getString(
                        R.string.backup_warning_legacy_format,
                        manifest.schemaVersion
                    )
                )
            }

            RestorePlan(
                manifest = manifest,
                backupUri = uri.toString(),
                availableModules = availableModules,
                selectedModules = availableModules,
                moduleDetails = moduleDetails,
                warnings = warnings,
                restoreMode = restoreMode
            )
        }
    }
}
