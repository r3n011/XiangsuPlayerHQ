package com.theveloper.pixelplay.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.theveloper.pixelplay.data.equalizer.AudioDeviceEqProfile
import com.theveloper.pixelplay.data.equalizer.EqualizerPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EqualizerPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json
) {
    private object Keys {
        val EQUALIZER_ENABLED = booleanPreferencesKey("equalizer_enabled")
        val EQUALIZER_PRESET = stringPreferencesKey("equalizer_preset")
        val EQUALIZER_CUSTOM_BANDS = stringPreferencesKey("equalizer_custom_bands")
        val BASS_BOOST_STRENGTH = intPreferencesKey("bass_boost_strength")
        val VIRTUALIZER_STRENGTH = intPreferencesKey("virtualizer_strength")
        val BASS_BOOST_ENABLED = booleanPreferencesKey("bass_boost_enabled")
        val VIRTUALIZER_ENABLED = booleanPreferencesKey("virtualizer_enabled")
        val LOUDNESS_ENHANCER_ENABLED = booleanPreferencesKey("loudness_enhancer_enabled")
        val LOUDNESS_ENHANCER_STRENGTH = intPreferencesKey("loudness_enhancer_strength")
        val BASS_BOOST_DISMISSED = booleanPreferencesKey("bass_boost_dismissed")
        val VIRTUALIZER_DISMISSED = booleanPreferencesKey("virtualizer_dismissed")
        val LOUDNESS_DISMISSED = booleanPreferencesKey("loudness_dismissed")
        val VIEW_MODE = stringPreferencesKey("equalizer_view_mode")
        val CUSTOM_PRESETS = stringPreferencesKey("custom_presets_json")
        val PINNED_PRESETS = stringPreferencesKey("pinned_presets_json")
        val AUTO_EQ_PROFILE = stringPreferencesKey("autoeq_profile")
        val USER_AUDIO_DEVICES = stringPreferencesKey("user_audio_devices")
        val ACTIVE_AUDIO_DEVICE_ID = stringPreferencesKey("active_audio_device_id")
        val DISMISSED_AUTO_EQ_SUGGESTIONS = stringPreferencesKey("dismissed_autoeq_suggestions")
        val PLAYLIST_EQ_ASSIGNMENTS = stringPreferencesKey("playlist_eq_assignments_json")
        val DEVICE_EQ_PROFILES = stringPreferencesKey("device_eq_profiles_json")
    }

    val autoEQProfileFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.AUTO_EQ_PROFILE] ?: ""
    }

    val userAudioDevicesFlow: Flow<String?> = dataStore.data.map { preferences ->
        preferences[Keys.USER_AUDIO_DEVICES]
    }

    val activeAudioDeviceIdFlow: Flow<String?> = dataStore.data.map { preferences ->
        preferences[Keys.ACTIVE_AUDIO_DEVICE_ID]
    }

    val dismissedAutoEQSuggestionsFlow: Flow<String?> = dataStore.data.map { preferences ->
        preferences[Keys.DISMISSED_AUTO_EQ_SUGGESTIONS]
    }

    val equalizerViewModeFlow: Flow<EqualizerViewMode> = dataStore.data.map { preferences ->
        val modeString = preferences[Keys.VIEW_MODE]
        if (modeString != null) {
            try {
                EqualizerViewMode.valueOf(modeString)
            } catch (_: Exception) {
                EqualizerViewMode.SLIDERS
            }
        } else {
            val isGraph = preferences[booleanPreferencesKey("is_graph_view")] ?: false
            if (isGraph) EqualizerViewMode.GRAPH else EqualizerViewMode.SLIDERS
        }
    }

    val equalizerEnabledFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.EQUALIZER_ENABLED] ?: false
    }

    val equalizerPresetFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.EQUALIZER_PRESET] ?: "flat"
    }

    val equalizerCustomBandsFlow: Flow<List<Int>> = dataStore.data.map { preferences ->
        val stored = preferences[Keys.EQUALIZER_CUSTOM_BANDS]
        if (stored != null) {
            try {
                val decoded = json.decodeFromString<List<Int>>(stored)
                when {
                    decoded.size >= 10 -> decoded.take(10)
                    decoded.isEmpty() -> List(10) { 0 }
                    else -> decoded + List(10 - decoded.size) { 0 }
                }
            } catch (_: Exception) {
                List(10) { 0 }
            }
        } else {
            List(10) { 0 }
        }
    }

    val bassBoostStrengthFlow: Flow<Int> = dataStore.data.map { preferences ->
        preferences[Keys.BASS_BOOST_STRENGTH] ?: 0
    }

    val virtualizerStrengthFlow: Flow<Int> = dataStore.data.map { preferences ->
        preferences[Keys.VIRTUALIZER_STRENGTH] ?: 0
    }

    val bassBoostEnabledFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.BASS_BOOST_ENABLED] ?: false
    }

    val virtualizerEnabledFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.VIRTUALIZER_ENABLED] ?: false
    }

    val loudnessEnhancerEnabledFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.LOUDNESS_ENHANCER_ENABLED] ?: false
    }

    val loudnessEnhancerStrengthFlow: Flow<Int> = dataStore.data.map { preferences ->
        (preferences[Keys.LOUDNESS_ENHANCER_STRENGTH] ?: 0).coerceIn(0, 1000)
    }

    val bassBoostDismissedFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.BASS_BOOST_DISMISSED] ?: false
    }

    val virtualizerDismissedFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.VIRTUALIZER_DISMISSED] ?: false
    }

    val loudnessDismissedFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.LOUDNESS_DISMISSED] ?: false
    }

    val customPresetsFlow: Flow<List<EqualizerPreset>> = dataStore.data.map { preferences ->
        val jsonString = preferences[Keys.CUSTOM_PRESETS]
        if (jsonString != null) {
            try {
                json.decodeFromString<List<EqualizerPreset>>(jsonString)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }

    val presetOptionsFlow: Flow<List<EqualizerPreset>> = customPresetsFlow.map { custom ->
        EqualizerPreset.ALL_PRESETS + custom
    }

    val playlistEqAssignmentsFlow: Flow<Map<String, String>> = dataStore.data.map { preferences ->
        val stored = preferences[Keys.PLAYLIST_EQ_ASSIGNMENTS]
        if (stored.isNullOrBlank()) emptyMap() else try {
            json.decodeFromString<Map<String, String>>(stored)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** Automatically recorded audio devices and their per-device EQ preset assignments. */
    val deviceEqProfilesFlow: Flow<List<AudioDeviceEqProfile>> = dataStore.data.map { preferences ->
        decodeDeviceEqProfiles(preferences[Keys.DEVICE_EQ_PROFILES])
    }

    private fun decodeDeviceEqProfiles(raw: String?): List<AudioDeviceEqProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<AudioDeviceEqProfile>>(raw) }
            .getOrDefault(emptyList())
    }

    /**
     * Records the given connected devices, preserving existing preset assignments and
     * auto-switch toggles. The no-device pseudo profile is never touched here.
     */
    suspend fun recordConnectedAudioDevices(devices: List<AudioDeviceEqProfile>) {
        if (devices.isEmpty()) return
        dataStore.edit { preferences ->
            val current = decodeDeviceEqProfiles(preferences[Keys.DEVICE_EQ_PROFILES])
                .associateBy { it.key }
                .toMutableMap()
            val now = System.currentTimeMillis()
            devices.forEach { incoming ->
                if (incoming.isNoDevice || incoming.key.isBlank()) return@forEach
                val existing = current[incoming.key]
                current[incoming.key] = (existing ?: AudioDeviceEqProfile(key = incoming.key)).copy(
                    name = incoming.name.ifBlank { existing?.name.orEmpty() },
                    type = incoming.type,
                    address = incoming.address.ifBlank { existing?.address.orEmpty() },
                    lastConnectedAt = incoming.lastConnectedAt.takeIf { it > 0L } ?: now,
                )
            }
            preferences[Keys.DEVICE_EQ_PROFILES] = json.encodeToString(current.values.toList())
        }
    }

    /** Assigns (or clears, when [presetName] is null) the EQ preset for a recorded device. */
    suspend fun setDeviceEqPreset(profile: AudioDeviceEqProfile, presetName: String?) {
        dataStore.edit { preferences ->
            val current = decodeDeviceEqProfiles(preferences[Keys.DEVICE_EQ_PROFILES])
                .associateBy { it.key }
                .toMutableMap()
            val existing = current[profile.key]
            val base = existing ?: profile
            current[profile.key] = base.copy(
                name = base.name.ifBlank { profile.name },
                type = if (base.type == AudioDeviceEqProfile.NO_DEVICE_TYPE) profile.type else base.type,
                address = base.address.ifBlank { profile.address },
                presetName = presetName?.takeIf { it.isNotBlank() },
            )
            preferences[Keys.DEVICE_EQ_PROFILES] = json.encodeToString(current.values.toList())
        }
    }

    suspend fun setDeviceEqAutoSwitch(deviceKey: String, enabled: Boolean) {
        dataStore.edit { preferences ->
            val current = decodeDeviceEqProfiles(preferences[Keys.DEVICE_EQ_PROFILES])
                .toMutableList()
            val index = current.indexOfFirst { it.key == deviceKey }
            if (index >= 0) {
                current[index] = current[index].copy(autoSwitchEnabled = enabled)
            } else if (deviceKey == AudioDeviceEqProfile.NO_DEVICE_KEY) {
                current.add(AudioDeviceEqProfile.noDevice().copy(autoSwitchEnabled = enabled))
            }
            preferences[Keys.DEVICE_EQ_PROFILES] = json.encodeToString(current.toList())
        }
    }

    suspend fun deleteDeviceEqProfile(deviceKey: String) {
        dataStore.edit { preferences ->
            val current = decodeDeviceEqProfiles(preferences[Keys.DEVICE_EQ_PROFILES])
                .filterNot { it.key == deviceKey }
            preferences[Keys.DEVICE_EQ_PROFILES] = json.encodeToString(current)
        }
    }

    suspend fun setPlaylistEqPreset(playlistId: String, presetName: String?) {
        dataStore.edit { preferences ->
            val current = preferences[Keys.PLAYLIST_EQ_ASSIGNMENTS]
                ?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
                ?.toMutableMap() ?: mutableMapOf()
            if (presetName == null) current.remove(playlistId) else current[playlistId] = presetName
            preferences[Keys.PLAYLIST_EQ_ASSIGNMENTS] = json.encodeToString(current.toMap())
        }
    }

    val pinnedPresetsFlow: Flow<List<String>> = dataStore.data.map { preferences ->
        val jsonString = preferences[Keys.PINNED_PRESETS]
        if (jsonString != null) {
            try {
                json.decodeFromString<List<String>>(jsonString)
            } catch (_: Exception) {
                EqualizerPreset.ALL_PRESETS.map { it.name }
            }
        } else {
            EqualizerPreset.ALL_PRESETS.map { it.name }
        }
    }

    suspend fun setEqualizerViewMode(mode: EqualizerViewMode) =
        dataStore.edit { preferences ->
            preferences[Keys.VIEW_MODE] = mode.name
        }

    suspend fun setEqualizerEnabled(enabled: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.EQUALIZER_ENABLED] = enabled
        }

    suspend fun setEqualizerPreset(preset: String) =
        dataStore.edit { preferences ->
            preferences[Keys.EQUALIZER_PRESET] = preset
        }

    suspend fun setEqualizerCustomBands(bands: List<Int>) =
        dataStore.edit { preferences ->
            val normalized = when {
                bands.size >= 10 -> bands.take(10)
                bands.isEmpty() -> List(10) { 0 }
                else -> bands + List(10 - bands.size) { 0 }
            }
            preferences[Keys.EQUALIZER_CUSTOM_BANDS] = json.encodeToString(normalized)
        }

    suspend fun setBassBoostStrength(strength: Int) =
        dataStore.edit { preferences ->
            preferences[Keys.BASS_BOOST_STRENGTH] = strength.coerceIn(0, 1000)
        }

    suspend fun setVirtualizerStrength(strength: Int) =
        dataStore.edit { preferences ->
            preferences[Keys.VIRTUALIZER_STRENGTH] = strength.coerceIn(0, 1000)
        }

    suspend fun setBassBoostEnabled(enabled: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.BASS_BOOST_ENABLED] = enabled
        }

    suspend fun setVirtualizerEnabled(enabled: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.VIRTUALIZER_ENABLED] = enabled
        }

    suspend fun setLoudnessEnhancerEnabled(enabled: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.LOUDNESS_ENHANCER_ENABLED] = enabled
        }

    suspend fun setLoudnessEnhancerStrength(strength: Int) =
        dataStore.edit { preferences ->
            preferences[Keys.LOUDNESS_ENHANCER_STRENGTH] = strength.coerceIn(0, 1000)
        }

    suspend fun setBassBoostDismissed(dismissed: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.BASS_BOOST_DISMISSED] = dismissed
        }

    suspend fun setVirtualizerDismissed(dismissed: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.VIRTUALIZER_DISMISSED] = dismissed
        }

    suspend fun setLoudnessDismissed(dismissed: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.LOUDNESS_DISMISSED] = dismissed
        }

    suspend fun setAutoEQProfile(profileName: String) =
        dataStore.edit { preferences ->
            preferences[Keys.AUTO_EQ_PROFILE] = profileName
        }

    suspend fun setUserAudioDevices(devicesJson: String?) =
        dataStore.edit { preferences ->
            if (devicesJson != null) {
                preferences[Keys.USER_AUDIO_DEVICES] = devicesJson
            } else {
                preferences.remove(Keys.USER_AUDIO_DEVICES)
            }
        }

    suspend fun setActiveAudioDeviceId(deviceId: String?) =
        dataStore.edit { preferences ->
            if (deviceId != null) {
                preferences[Keys.ACTIVE_AUDIO_DEVICE_ID] = deviceId
            } else {
                preferences.remove(Keys.ACTIVE_AUDIO_DEVICE_ID)
            }
        }

    suspend fun setDismissedAutoEQSuggestions(dismissedDevices: String?) =
        dataStore.edit { preferences ->
            if (dismissedDevices != null) {
                preferences[Keys.DISMISSED_AUTO_EQ_SUGGESTIONS] = dismissedDevices
            } else {
                preferences.remove(Keys.DISMISSED_AUTO_EQ_SUGGESTIONS)
            }
        }

    suspend fun setPinnedPresets(presetNames: List<String>) =
        dataStore.edit { preferences ->
            preferences[Keys.PINNED_PRESETS] = json.encodeToString(presetNames)
        }

    suspend fun saveCustomPreset(preset: EqualizerPreset) {
        val current = customPresetsFlow.first().toMutableList()
        current.removeAll { it.name == preset.name }
        current.add(preset)
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PRESETS] = json.encodeToString(current)
        }
    }

    /**
     * 原子保存自定义预设并立即选为当前预设。
     * 一次 DataStore edit 同时写入 customPresets 与 equalizer_preset，
     * 避免两次独立写入导致调音器 combine 读到旧列表而回落 FLAT 的竞态。
     */
    suspend fun saveCustomPresetAndSelect(preset: EqualizerPreset) {
        val current = customPresetsFlow.first().toMutableList()
        current.removeAll { it.name == preset.name }
        current.add(preset)
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PRESETS] = json.encodeToString(current)
            preferences[Keys.EQUALIZER_PRESET] = preset.name
        }
    }

    suspend fun deleteCustomPreset(presetName: String) {
        val current = customPresetsFlow.first().toMutableList()
        current.removeAll { it.name == presetName }
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PRESETS] = json.encodeToString(current)
        }

        val pinned = pinnedPresetsFlow.first().toMutableList()
        if (pinned.remove(presetName)) {
            setPinnedPresets(pinned)
        }
    }

    suspend fun renameCustomPreset(oldName: String, newName: String) {
        val current = customPresetsFlow.first().toMutableList()
        val index = current.indexOfFirst { it.name == oldName }
        if (index == -1) return

        current[index] = current[index].copy(name = newName, displayName = newName)
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PRESETS] = json.encodeToString(current)
        }

        val pinned = pinnedPresetsFlow.first().toMutableList()
        val pinnedIndex = pinned.indexOf(oldName)
        if (pinnedIndex != -1) {
            pinned[pinnedIndex] = newName
            setPinnedPresets(pinned)
        }

        val activePreset = dataStore.data.first()[Keys.EQUALIZER_PRESET]
        if (activePreset == oldName) {
            dataStore.edit { preferences ->
                preferences[Keys.EQUALIZER_PRESET] = newName
            }
        }
    }

    suspend fun updateCustomPresetBands(presetName: String, bandLevels: List<Int>) {
        val current = customPresetsFlow.first().toMutableList()
        val index = current.indexOfFirst { it.name == presetName }
        if (index == -1) return

        current[index] = current[index].copy(bandLevels = bandLevels)
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PRESETS] = json.encodeToString(current)
        }
    }
}
