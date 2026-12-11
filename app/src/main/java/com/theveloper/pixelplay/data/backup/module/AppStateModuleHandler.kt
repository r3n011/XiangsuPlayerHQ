package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.theveloper.pixelplay.data.backup.model.AppStatePayload
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * app_state：引导完成、跳过版本、公告已读、提示气泡、彩蛋、小组件状态等零散 SharedPreferences。
 */
@Singleton
class AppStateModuleHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.APP_STATE

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val prefs = dataStore.data.first()

        val hints = linkedMapOf<String, Any?>()
        prefs.asMap().forEach { (key, value) ->
            if (key.name.endsWith("_dismissed") || key.name.endsWith("_shown")) {
                hints[key.name] = value
            }
        }
        SharedPrefsCodec.read(context.getSharedPreferences(HINTS_PREFS, Context.MODE_PRIVATE))
            .forEach { (key, value) -> hints[key] = value }

        val misc = linkedMapOf<String, Any?>()
        SharedPrefsCodec.read(context.getSharedPreferences(LOCALE_PREFS, Context.MODE_PRIVATE))
            .forEach { (key, value) -> misc[key] = value }
        SharedPrefsCodec.read(context.getSharedPreferences(EASTER_EGG_PREFS, Context.MODE_PRIVATE))
            .forEach { (key, value) -> misc[key] = value }

        val payload = AppStatePayload(
            onboardingCompleted = prefs[booleanPreferencesKey("initial_setup_done")] ?: false,
            skippedVersion = prefs[stringPreferencesKey("update_dont_show_again_version")],
            lastAnnouncementId = null,
            hints = hints,
            widget = emptyMap(),
            misc = misc
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, AppStatePayload::class.java) }
                .getOrNull() ?: AppStatePayload()

            dataStore.edit { prefs ->
                prefs[booleanPreferencesKey("initial_setup_done")] = parsed.onboardingCompleted
                parsed.skippedVersion?.let { prefs[stringPreferencesKey("update_dont_show_again_version")] = it }
                parsed.hints.forEach { (key, value) ->
                    (value as? Boolean)?.let { prefs[booleanPreferencesKey(key)] = it }
                }
            }

            writePrefs(HINTS_PREFS, parsed.hints.filterKeys { !it.endsWith("_dismissed") && !it.endsWith("_shown") })
            writePrefs(LOCALE_PREFS, parsed.misc)
            writePrefs(EASTER_EGG_PREFS, parsed.misc)

            buildReport(
                section = section,
                restored = parsed.hints.size + parsed.misc.size + 1
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun writePrefs(name: String, values: Map<String, Any?>) {
        if (values.isEmpty()) return
        SharedPrefsCodec.write(
            context.getSharedPreferences(name, Context.MODE_PRIVATE),
            values,
            overwrite = false
        )
    }

    private companion object {
        const val HINTS_PREFS = "player_hints"
        const val LOCALE_PREFS = "app_locale_preferences"
        const val EASTER_EGG_PREFS = "xiangsuplayer_easter_egg"
    }
}
