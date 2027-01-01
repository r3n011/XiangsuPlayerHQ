package com.theveloper.pixelplay.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.theveloper.pixelplay.data.equalizer.CrossfeedLevel
import com.theveloper.pixelplay.data.equalizer.HeadphoneCorrection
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
        val HEADPHONE_CORRECTION = stringPreferencesKey("advanced_headphone_correction_json")
        val CROSSFEED_ENABLED = booleanPreferencesKey("advanced_crossfeed_enabled")
        val CROSSFEED_LEVEL = stringPreferencesKey("advanced_crossfeed_level")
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

    val headphoneCorrection: Flow<HeadphoneCorrection> = dataStore.data.map { prefs ->
        prefs[Keys.HEADPHONE_CORRECTION]?.let { raw ->
            runCatching { json.decodeFromString<HeadphoneCorrection>(raw).sanitized() }.getOrNull()
        } ?: HeadphoneCorrection()
    }.distinctUntilChanged()

    val crossfeedEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.CROSSFEED_ENABLED] ?: false }

    val crossfeedLevel: Flow<CrossfeedLevel> = dataStore.data.map {
        CrossfeedLevel.fromStorageKey(it[Keys.CROSSFEED_LEVEL])
    }.distinctUntilChanged()

    suspend fun setParametricEq(eq: ParametricEq) {
        dataStore.edit { it[Keys.PARAMETRIC_EQ] = json.encodeToString(eq.sanitized()) }
    }

    suspend fun setNightModeEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NIGHT_MODE_ENABLED] = enabled }
    }

    suspend fun setNightModePreset(preset: NightModePreset) {
        dataStore.edit { it[Keys.NIGHT_MODE_PRESET] = preset.storageKey }
    }

    suspend fun setHeadphoneCorrection(correction: HeadphoneCorrection) {
        dataStore.edit { it[Keys.HEADPHONE_CORRECTION] = json.encodeToString(correction.sanitized()) }
    }

    suspend fun setCrossfeed(enabled: Boolean, level: CrossfeedLevel) {
        dataStore.edit {
            it[Keys.CROSSFEED_ENABLED] = enabled
            it[Keys.CROSSFEED_LEVEL] = level.storageKey
        }
    }
}
