package com.theveloper.pixelplay.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.theveloper.pixelplay.data.equalizer.NightModePreset
import com.theveloper.pixelplay.data.equalizer.ParametricEq
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AdvancedAudioPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) {
    private object Keys {
        val PARAMETRIC_EQ = stringPreferencesKey("advanced_parametric_eq_json")
        val NIGHT_MODE_ENABLED = booleanPreferencesKey("advanced_night_mode_enabled")
        val NIGHT_MODE_PRESET = stringPreferencesKey("advanced_night_mode_preset")
    }

    val parametricEq: Flow<ParametricEq> = dataStore.data.map { prefs ->
        prefs[Keys.PARAMETRIC_EQ]?.let { raw ->
            runCatching { json.decodeFromString<ParametricEq>(raw).sanitized() }.getOrNull()
        } ?: ParametricEq()
    }.distinctUntilChanged()

    val nightModeEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.NIGHT_MODE_ENABLED] ?: false }
    val nightModePreset: Flow<NightModePreset> = dataStore.data.map {
        NightModePreset.fromStorageKey(it[Keys.NIGHT_MODE_PRESET])
    }

    suspend fun setParametricEq(eq: ParametricEq) {
        dataStore.edit { it[Keys.PARAMETRIC_EQ] = json.encodeToString(eq.sanitized()) }
    }

    suspend fun setNightModeEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NIGHT_MODE_ENABLED] = enabled }
    }

    suspend fun setNightModePreset(preset: NightModePreset) {
        dataStore.edit { it[Keys.NIGHT_MODE_PRESET] = preset.storageKey }
    }
}
