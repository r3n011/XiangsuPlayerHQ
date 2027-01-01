package com.theveloper.pixelplay.data.equalizer

import com.theveloper.pixelplay.data.preferences.AdvancedAudioPreferences
import com.theveloper.pixelplay.data.preferences.EqualizerPreferencesRepository
import com.theveloper.pixelplay.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live settings and persistence for the advanced audio effects (parametric EQ, headphone
 * correction, crossfeed, night mode, virtualizer and loudness).
 *
 * The DSP reads [dspSettings] on the playback thread; it only contains the effects implemented by
 * [EqualizerDsp] so the Android system equalizer / virtualizer / loudness effects stay untouched
 * and never run twice.
 */
@Singleton
class AdvancedEffectsController @Inject constructor(
    private val advancedPreferences: AdvancedAudioPreferences,
    private val equalizerPreferences: EqualizerPreferencesRepository,
    private val equalizerManager: EqualizerManager,
    @param:AppScope private val appScope: CoroutineScope,
) {
    private val persistLock = Mutex()
    private val restoreLock = Mutex()
    private var restored = false

    private val _settings = MutableStateFlow(AudioEffectsSettings())
    val settings: StateFlow<AudioEffectsSettings> = _settings.asStateFlow()

    init {
        // Load persisted advanced effects before playback starts so they apply immediately
        // after an app restart without requiring the settings screen to be opened first.
        appScope.launch { restore() }
    }

    /**
     * What [EqualizerDsp] should process. Graphic EQ, bass boost, virtualizer and loudness are
     * handled by the Android audio effects manager on this fork, so only the advanced layer is
     * passed to the software DSP.
     */
    @Volatile
    var dspSettings: AudioEffectsSettings = advancedOnly(AudioEffectsSettings())
        private set

    @Volatile
    var isBeingEdited: Boolean = false
        private set

    fun beginEditing() {
        isBeingEdited = true
    }

    fun endEditing() {
        isBeingEdited = false
    }

    /** Loads the stored settings once per process. */
    suspend fun restore() = restoreLock.withLock {
        if (!restored) {
            loadFromPreferences()
            restored = true
        }
    }

    /** Reloads after a backup replaced the preference store. */
    suspend fun reload() = restoreLock.withLock { loadFromPreferences() }

    private suspend fun loadFromPreferences() {
        val presetName = equalizerPreferences.equalizerPresetFlow.first()
        val bands = when (presetName) {
            EqualizerPreset.CUSTOM_ID -> equalizerPreferences.equalizerCustomBandsFlow.first()
            else -> equalizerPreferences.customPresetsFlow.first()
                .find { it.name == presetName }?.bandLevels
                ?: EqualizerPreset.fromName(presetName).bandLevels
        }
        val loaded = AudioEffectsSettings(
            equalizerEnabled = equalizerPreferences.equalizerEnabledFlow.first(),
            bandLevelsDb = bands.toTenBands(),
            bassBoostEnabled = equalizerPreferences.bassBoostEnabledFlow.first(),
            bassBoostStrength = equalizerPreferences.bassBoostStrengthFlow.first(),
            virtualizerEnabled = equalizerPreferences.virtualizerEnabledFlow.first(),
            virtualizerStrength = equalizerPreferences.virtualizerStrengthFlow.first(),
            loudnessEnabled = equalizerPreferences.loudnessEnhancerEnabledFlow.first(),
            loudnessGainMb = equalizerPreferences.loudnessEnhancerStrengthFlow.first(),
            parametricEq = advancedPreferences.parametricEq.first(),
            headphoneCorrection = advancedPreferences.headphoneCorrection.first(),
            crossfeedEnabled = advancedPreferences.crossfeedEnabled.first(),
            crossfeedLevel = advancedPreferences.crossfeedLevel.first(),
            nightModeEnabled = advancedPreferences.nightModeEnabled.first(),
            nightModePreset = advancedPreferences.nightModePreset.first(),
        )
        publish(loaded)
    }

    private fun publish(next: AudioEffectsSettings) {
        _settings.value = next
        dspSettings = advancedOnly(next)
    }

    private fun advancedOnly(settings: AudioEffectsSettings): AudioEffectsSettings = settings.copy(
        equalizerEnabled = false,
        bandLevelsDb = List(EqualizerDsp.BAND_COUNT) { 0 },
        bassBoostEnabled = false,
        bassBoostStrength = 0,
        virtualizerEnabled = false,
        virtualizerStrength = 0,
        loudnessEnabled = false,
        loudnessGainMb = 0,
        comparingOriginal = false,
    )

    fun setParametricEq(eq: ParametricEq, persist: Boolean = true) {
        publish(_settings.value.copy(parametricEq = eq.sanitized()))
        if (persist) persistParametricEq()
    }

    fun persistParametricEq() {
        val eq = _settings.value.parametricEq
        persist { advancedPreferences.setParametricEq(eq) }
    }

    fun setHeadphoneCorrection(correction: HeadphoneCorrection) {
        publish(_settings.value.copy(headphoneCorrection = correction.sanitized()))
        persist { advancedPreferences.setHeadphoneCorrection(correction.sanitized()) }
    }

    fun setCrossfeed(enabled: Boolean, level: CrossfeedLevel) {
        publish(_settings.value.copy(crossfeedEnabled = enabled, crossfeedLevel = level))
        persist { advancedPreferences.setCrossfeed(enabled, level) }
    }

    fun setNightMode(enabled: Boolean, preset: NightModePreset) {
        publish(_settings.value.copy(nightModeEnabled = enabled, nightModePreset = preset))
        persist { advancedPreferences.setNightModeEnabled(enabled); advancedPreferences.setNightModePreset(preset) }
    }

    /** Live while dragging the virtualizer slider. */
    fun previewVirtualizer(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        equalizerManager.setVirtualizerEnabled(clamped > 0)
        equalizerManager.setVirtualizerStrength(clamped)
        publish(_settings.value.copy(virtualizerEnabled = clamped > 0, virtualizerStrength = clamped))
    }

    fun persistVirtualizer() {
        val current = _settings.value
        persist {
            equalizerPreferences.setVirtualizerEnabled(current.virtualizerEnabled)
            equalizerPreferences.setVirtualizerStrength(current.virtualizerStrength)
        }
    }

    /** Live while dragging the loudness slider. */
    fun previewLoudness(gainMb: Int) {
        val clamped = gainMb.coerceIn(0, 1000)
        equalizerManager.setLoudnessEnhancerEnabled(clamped > 0)
        equalizerManager.setLoudnessEnhancerStrength(clamped)
        publish(_settings.value.copy(loudnessEnabled = clamped > 0, loudnessGainMb = clamped))
    }

    fun persistLoudness() {
        val current = _settings.value
        persist {
            equalizerPreferences.setLoudnessEnhancerEnabled(current.loudnessEnabled)
            equalizerPreferences.setLoudnessEnhancerStrength(current.loudnessGainMb)
        }
    }

    private fun persist(write: suspend () -> Unit) {
        appScope.launch { persistLock.withLock { write() } }
    }
}

private fun List<Int>.toTenBands(): List<Int> =
    if (size == EqualizerDsp.BAND_COUNT) this else List(EqualizerDsp.BAND_COUNT) { getOrElse(it) { 0 } }
