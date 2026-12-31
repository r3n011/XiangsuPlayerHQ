package com.theveloper.pixelplay.presentation.appicon

import android.app.Activity
import android.app.ActivityManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import com.theveloper.pixelplay.R

/**
 * A launcher icon the user can pick. Each one is an `activity-alias` in AndroidManifest.xml
 * targeting [IconLauncherActivity]; exactly one alias is enabled at a time.
 *
 * Never rename or remove a shipped alias: PackageManager stores its explicit enabled state
 * across updates, so removing the picked alias could leave the app without a launcher entry.
 */
enum class AppIcon(
    val className: String,
    @StringRes val labelRes: Int,
    val iconRes: Int,
    val backgroundRes: Int,
    val foregroundRes: Int,
) {
    ORIGINAL(
        className = "com.theveloper.pixelplay.AppIconOriginal",
        labelRes = R.string.app_icon_original,
        iconRes = R.mipmap.ic_launcher,
        backgroundRes = R.mipmap.ic_launcher_background,
        foregroundRes = R.mipmap.ic_launcher_foreground,
    ),
    GILDED(
        className = "com.theveloper.pixelplay.AppIconGilded",
        labelRes = R.string.app_icon_gilded,
        iconRes = R.mipmap.ic_launcher_gilded,
        backgroundRes = R.drawable.ic_launcher_gilded_background,
        foregroundRes = R.drawable.ic_launcher_gilded_foreground,
    ),
    MONO(
        className = "com.theveloper.pixelplay.AppIconMono",
        labelRes = R.string.app_icon_mono,
        iconRes = R.mipmap.ic_launcher_mono,
        backgroundRes = R.drawable.ic_launcher_mono_background,
        foregroundRes = R.drawable.ic_launcher_mono_foreground,
    );

    val enabledInManifest: Boolean get() = this == ORIGINAL

    /** Recents draws the task root's icon (MainActivity); point it at the selected icon instead. */
    fun showInRecents(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        activity.setTaskDescription(ActivityManager.TaskDescription.Builder().setIcon(iconRes).build())
    }
}

internal fun resolveAppIcon(stateOf: (AppIcon) -> Int): AppIcon {
    fun isEnabled(icon: AppIcon): Boolean = when (stateOf(icon)) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon.enabledInManifest
        else -> false
    }
    return AppIcon.entries.firstOrNull { !it.enabledInManifest && isEnabled(it) } ?: AppIcon.ORIGINAL
}

internal fun appIconComponentStates(selected: AppIcon): List<Pair<AppIcon, Int>> {
    fun stateFor(icon: AppIcon): Int {
        val wantEnabled = icon == selected
        return when {
            wantEnabled == icon.enabledInManifest -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            wantEnabled -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
    }
    return (listOf(selected) + AppIcon.entries.filter { it != selected }).map { it to stateFor(it) }
}
