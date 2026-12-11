package com.theveloper.pixelplay.data.backup.module

import com.google.gson.Gson
import com.theveloper.pixelplay.data.backup.model.ArrayPayload
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** array：安卓无 ARRAY 能力，导出空对象、恢复忽略。 */
@Singleton
class ArrayModuleHandler @Inject constructor(
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.ARRAY

    override suspend fun export(): String = gson.toJson(ArrayPayload())

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) { buildReport(section = section) }

    override suspend fun rollback(snapshot: String) = Unit
}
