package com.theveloper.pixelplay.presentation.appicon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.utils.AppShortcutManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** Reads and changes which [AppIcon] alias is the app's real launcher entry. */
@Singleton
class AppIconSwitcher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appShortcutManager: AppShortcutManager,
    private val userPreferencesRepository: UserPreferencesRepository,
) {
    private val packageManager: PackageManager get() = context.packageManager

    suspend fun current(): AppIcon = withContext(Dispatchers.IO) {
        resolveAppIcon { icon -> packageManager.getComponentEnabledSetting(componentOf(icon)) }
    }

    suspend fun apply(icon: AppIcon) {
        val states = appIconComponentStates(icon)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.setComponentEnabledSettings(
                states.map { (alias, state) ->
                    PackageManager.ComponentEnabledSetting(
                        componentOf(alias),
                        state,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            )
        } else {
            // Selected alias first, so there is always at least one launcher entry.
            states.forEach { (alias, state) ->
                packageManager.setComponentEnabledSetting(
                    componentOf(alias),
                    state,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
        Timber.d("App icon switched to %s", icon)
        republishDynamicShortcuts()
    }

    /**
     * A dynamic shortcut published without an explicit activity is bound to the alias that was
     * enabled at that moment and gets removed when that alias is disabled; publish it again.
     */
    private suspend fun republishDynamicShortcuts() {
        val playlistId = userPreferencesRepository.lastPlaylistIdFlow.first() ?: return
        val playlistName = userPreferencesRepository.lastPlaylistNameFlow.first() ?: return
        appShortcutManager.updateLastPlaylistShortcut(playlistId, playlistName)
    }

    private fun componentOf(icon: AppIcon) = ComponentName(context.packageName, icon.className)
}
