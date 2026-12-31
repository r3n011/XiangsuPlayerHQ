package com.theveloper.pixelplay.data.preferences

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class VisualizerStyle(val storageKey: String) {
    BARS("bars"),
    WAVE("wave"),
    RING("ring"),
    AURORA("aurora"),
    PARTICLES("particles"),
    SHAPES("shapes");

    val next: VisualizerStyle get() = entries[(ordinal + 1) % entries.size]

    companion object {
        val DEFAULT = RING
        fun fromStorageKey(key: String?): VisualizerStyle = entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}

@Immutable
data class VisualizerPreferences(
    val style: VisualizerStyle = VisualizerStyle.DEFAULT,
    val reactivityPercent: Int = DEFAULT_REACTIVITY,
    val showCover: Boolean = true,
    val showTitle: Boolean = false,
    val reactToBeat: Boolean = true
) {
    companion object {
        const val MIN_REACTIVITY = 50
        const val MAX_REACTIVITY = 150
        const val DEFAULT_REACTIVITY = 100

        internal val STYLE = stringPreferencesKey("visualizer_style")
        internal val REACTIVITY = intPreferencesKey("visualizer_reactivity_percent")
        internal val SHOW_COVER = booleanPreferencesKey("visualizer_show_cover")
        internal val SHOW_TITLE = booleanPreferencesKey("visualizer_show_title")
        internal val REACT_TO_BEAT = booleanPreferencesKey("visualizer_react_to_beat")

        fun from(preferences: Preferences): VisualizerPreferences = VisualizerPreferences(
            style = VisualizerStyle.fromStorageKey(preferences[STYLE]),
            reactivityPercent = (preferences[REACTIVITY] ?: DEFAULT_REACTIVITY)
                .coerceIn(MIN_REACTIVITY, MAX_REACTIVITY),
            showCover = preferences[SHOW_COVER] ?: true,
            showTitle = preferences[SHOW_TITLE] ?: false,
            reactToBeat = preferences[REACT_TO_BEAT] ?: true
        )
    }
}

@javax.inject.Singleton
class VisualizerPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val preferencesFlow: Flow<VisualizerPreferences> =
        context.dataStore.data.map(VisualizerPreferences::from).distinctUntilChanged()

    suspend fun setStyle(style: VisualizerStyle) {
        context.dataStore.edit { it[VisualizerPreferences.STYLE] = style.storageKey }
    }

    suspend fun setReactivityPercent(percent: Int) {
        context.dataStore.edit {
            it[VisualizerPreferences.REACTIVITY] =
                percent.coerceIn(VisualizerPreferences.MIN_REACTIVITY, VisualizerPreferences.MAX_REACTIVITY)
        }
    }

    suspend fun setShowCover(show: Boolean) {
        context.dataStore.edit { it[VisualizerPreferences.SHOW_COVER] = show }
    }

    suspend fun setShowTitle(show: Boolean) {
        context.dataStore.edit { it[VisualizerPreferences.SHOW_TITLE] = show }
    }

    suspend fun setReactToBeat(react: Boolean) {
        context.dataStore.edit { it[VisualizerPreferences.REACT_TO_BEAT] = react }
    }
}
