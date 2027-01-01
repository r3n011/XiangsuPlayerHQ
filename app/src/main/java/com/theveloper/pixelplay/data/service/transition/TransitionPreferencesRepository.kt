package com.theveloper.pixelplay.data.service.transition

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** 智能过渡的全部持久化偏好。 */
data class TransitionPreferences(
    /** ⚡ 默认关闭：智能过渡是实验性功能，不再默认接管所有曲目。 */
    val mode: Int = MODE_OFF,
    val durationSeconds: Float = DEFAULT_DURATION_SECONDS,
    val bassSwap: Boolean = true,
    val loudnessMatch: Boolean = true,
    val limiter: Boolean = true,
    val beatSync: Boolean = true,
    val djFx: Boolean = true,
    val beatRepeat: Boolean = true,
    val spectralBlend: Boolean = true,
    val voiceHold: Boolean = true,
    val vocalDuck: Boolean = true,
    val echoOut: Boolean = true,
    val filterSweep: Boolean = true,
    val dspEnabled: Boolean = true,
    /** 智能过渡节拍震动开关（独立于全局触感反馈）。 */
    val transitionHaptics: Boolean = true,
) {
    val enabled: Boolean get() = mode != MODE_OFF

    fun isToggleOn(toggle: TransitionToggle): Boolean = when (toggle) {
        TransitionToggle.BASS_SWAP -> bassSwap
        TransitionToggle.LOUDNESS_MATCH -> loudnessMatch
        TransitionToggle.LIMITER -> limiter
        TransitionToggle.BEAT_SYNC -> beatSync
        TransitionToggle.DJ_FX -> djFx
        TransitionToggle.BEAT_REPEAT -> beatRepeat
        TransitionToggle.SPECTRAL_BLEND -> spectralBlend
        TransitionToggle.VOICE_HOLD -> voiceHold
        TransitionToggle.VOCAL_DUCK -> vocalDuck
        TransitionToggle.ECHO_OUT -> echoOut
        TransitionToggle.FILTER_SWEEP -> filterSweep
        TransitionToggle.DSP_ENABLED -> dspEnabled
    }

    companion object {
        const val MODE_OFF = 0
        const val MODE_FIXED = 1
        const val MODE_SMART = 2

        const val MIN_DURATION_SECONDS = 2f
        const val MAX_DURATION_SECONDS = 20f
        const val DURATION_STEP_SECONDS = 0.5f
        const val DEFAULT_DURATION_SECONDS = 8f
    }
}

/** 12 个混音 / 效果开关的逻辑标识。 */
enum class TransitionToggle {
    BASS_SWAP,
    LOUDNESS_MATCH,
    LIMITER,
    BEAT_SYNC,
    DJ_FX,
    BEAT_REPEAT,
    SPECTRAL_BLEND,
    VOICE_HOLD,
    VOCAL_DUCK,
    ECHO_OUT,
    FILTER_SWEEP,
    DSP_ENABLED,
}

/** 智能过渡偏好仓库：负责默认值、旧交叉淡入迁移与插件启停 key 双向同步。 */
@Singleton
class TransitionPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    companion object {
        const val PLUGIN_ID = "com.cutedino.xiangsuplayer.transition"
        val PLUGIN_ENABLED_KEY = booleanPreferencesKey("plugin.enabled.$PLUGIN_ID")

        private val KEY_MODE = intPreferencesKey("transition_mode")
        private val KEY_DURATION = floatPreferencesKey("transition_duration_seconds")
        private val KEY_BASS_SWAP = booleanPreferencesKey("bass_swap")
        private val KEY_LOUDNESS_MATCH = booleanPreferencesKey("loudness_match")
        private val KEY_LIMITER = booleanPreferencesKey("limiter")
        private val KEY_BEAT_SYNC = booleanPreferencesKey("beat_sync")
        private val KEY_DJ_FX = booleanPreferencesKey("dj_fx")
        private val KEY_BEAT_REPEAT = booleanPreferencesKey("beat_repeat")
        private val KEY_SPECTRAL_BLEND = booleanPreferencesKey("spectral_blend")
        private val KEY_VOICE_HOLD = booleanPreferencesKey("voice_hold")
        private val KEY_VOCAL_DUCK = booleanPreferencesKey("vocal_duck")
        private val KEY_ECHO_OUT = booleanPreferencesKey("echo_out")
        private val KEY_FILTER_SWEEP = booleanPreferencesKey("filter_sweep")
        private val KEY_DSP_ENABLED = booleanPreferencesKey("dsp_enabled")
        private val KEY_TRANSITION_HAPTICS = booleanPreferencesKey("transition_haptics_enabled")

        private val KEY_MIGRATED = booleanPreferencesKey("transition_migrated_v1")
        /**
         * ⚡ v2 迁移：早期版本把默认 `mode = SMART` 持久化进 DataStore，
         * 升级后「关闭 / 普通交叉淡化」的意图被残留值覆盖 —— 表现为智能过渡
         * 依旧默认接管、旧渐入渐出被跳过。这里一次性按「旧交叉淡化开关」
         * 重新推导；之后的显式选择（setMode）不再被覆盖。
         */
        private val KEY_MIGRATED_V2 = booleanPreferencesKey("transition_migrated_v2")
        private val KEY_LEGACY_CROSSFADE = booleanPreferencesKey("is_crossfade_enabled")
        private val KEY_LEGACY_DURATION = intPreferencesKey("crossfade_duration")

        private val TOGGLE_KEYS = mapOf(
            TransitionToggle.BASS_SWAP to KEY_BASS_SWAP,
            TransitionToggle.LOUDNESS_MATCH to KEY_LOUDNESS_MATCH,
            TransitionToggle.LIMITER to KEY_LIMITER,
            TransitionToggle.BEAT_SYNC to KEY_BEAT_SYNC,
            TransitionToggle.DJ_FX to KEY_DJ_FX,
            TransitionToggle.BEAT_REPEAT to KEY_BEAT_REPEAT,
            TransitionToggle.SPECTRAL_BLEND to KEY_SPECTRAL_BLEND,
            TransitionToggle.VOICE_HOLD to KEY_VOICE_HOLD,
            TransitionToggle.VOCAL_DUCK to KEY_VOCAL_DUCK,
            TransitionToggle.ECHO_OUT to KEY_ECHO_OUT,
            TransitionToggle.FILTER_SWEEP to KEY_FILTER_SWEEP,
            TransitionToggle.DSP_ENABLED to KEY_DSP_ENABLED,
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val preferences: StateFlow<TransitionPreferences> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map(::decode)
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, TransitionPreferences())

    /** 插件启用状态；与 `mode != 0` 同义，供插件中心 / 外部入口订阅。 */
    val pluginEnabled: Flow<Boolean> = preferences.map { it.enabled }.distinctUntilChanged()

    init {
        scope.launch { migrateIfNeeded() }
    }

    suspend fun setMode(mode: Int) {
        val normalized = mode.coerceIn(TransitionPreferences.MODE_OFF, TransitionPreferences.MODE_SMART)
        dataStore.edit { prefs ->
            prefs[KEY_MODE] = normalized
            prefs[PLUGIN_ENABLED_KEY] = normalized != TransitionPreferences.MODE_OFF
            prefs[KEY_MIGRATED] = true
            prefs[KEY_MIGRATED_V2] = true
        }
    }

    suspend fun setDurationSeconds(seconds: Float) {
        dataStore.edit { prefs ->
            prefs[KEY_DURATION] = normalizeDuration(seconds)
            prefs[KEY_MIGRATED] = true
        }
    }

    suspend fun setToggle(toggle: TransitionToggle, enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[TOGGLE_KEYS.getValue(toggle)] = enabled
            prefs[KEY_MIGRATED] = true
        }
    }

    /** 智能过渡节拍震动开关。 */
    suspend fun setTransitionHapticsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_TRANSITION_HAPTICS] = enabled
            prefs[KEY_MIGRATED] = true
        }
    }

    /** 插件中心开关入口：true 恢复智能模式，false 关闭过渡。 */
    suspend fun setPluginEnabled(enabled: Boolean) {
        setMode(if (enabled) TransitionPreferences.MODE_SMART else TransitionPreferences.MODE_OFF)
    }

    private suspend fun migrateIfNeeded() {
        dataStore.edit { prefs ->
            // ⚡ v2 迁移：无条件按「旧交叉淡化开关」重推导一次，覆盖早期版本
            //    误持久化的 mode=SMART。执行过本迁移（或用户此后手动 setMode）
            //    就不再动用户的选择。
            if (prefs[KEY_MIGRATED_V2] != true) {
                val legacyEnabled = prefs[KEY_LEGACY_CROSSFADE] ?: false
                val derivedMode = if (legacyEnabled) {
                    TransitionPreferences.MODE_FIXED
                } else {
                    TransitionPreferences.MODE_OFF
                }
                prefs[KEY_MODE] = derivedMode
                if (!legacyEnabled && prefs[KEY_DURATION] == null) {
                    prefs[KEY_DURATION] = normalizeDuration(TransitionPreferences.DEFAULT_DURATION_SECONDS)
                }
                prefs[PLUGIN_ENABLED_KEY] = derivedMode != TransitionPreferences.MODE_OFF
                prefs[KEY_MIGRATED_V2] = true
                prefs[KEY_MIGRATED] = true
                return@edit
            }
            if (prefs[KEY_MIGRATED] == true) return@edit
            val legacyEnabled = prefs[KEY_LEGACY_CROSSFADE] ?: false
            val legacyDurationMs = prefs[KEY_LEGACY_DURATION] ?: 2000
            val derivedMode = if (legacyEnabled) {
                TransitionPreferences.MODE_FIXED
            } else {
                TransitionPreferences.MODE_SMART
            }
            val derivedDuration = if (legacyEnabled) {
                normalizeDuration(legacyDurationMs / 1000f)
            } else {
                TransitionPreferences.DEFAULT_DURATION_SECONDS
            }
            if (prefs[KEY_MODE] == null) prefs[KEY_MODE] = derivedMode
            if (prefs[KEY_DURATION] == null) prefs[KEY_DURATION] = derivedDuration
            prefs[PLUGIN_ENABLED_KEY] = derivedMode != TransitionPreferences.MODE_OFF
            prefs[KEY_MIGRATED] = true
        }
    }

    private fun decode(prefs: Preferences): TransitionPreferences {
        val migrated = prefs[KEY_MIGRATED] == true
        val legacyEnabled = prefs[KEY_LEGACY_CROSSFADE] ?: false
        val legacyDurationMs = prefs[KEY_LEGACY_DURATION] ?: 2000

        val mode = when {
            migrated -> prefs[KEY_MODE]
            // 旧的「交叉淡化」开关开着 → 沿用按时长交叉；否则默认关闭智能过渡
            legacyEnabled -> TransitionPreferences.MODE_FIXED
            else -> TransitionPreferences.MODE_OFF
        }?.coerceIn(TransitionPreferences.MODE_OFF, TransitionPreferences.MODE_SMART)
            ?: TransitionPreferences.MODE_OFF

        val duration = when {
            migrated -> prefs[KEY_DURATION]
            legacyEnabled -> legacyDurationMs / 1000f
            else -> TransitionPreferences.DEFAULT_DURATION_SECONDS
        }?.let(::normalizeDuration) ?: TransitionPreferences.DEFAULT_DURATION_SECONDS

        return TransitionPreferences(
            mode = mode,
            durationSeconds = duration,
            bassSwap = prefs[KEY_BASS_SWAP] ?: true,
            loudnessMatch = prefs[KEY_LOUDNESS_MATCH] ?: true,
            limiter = prefs[KEY_LIMITER] ?: true,
            beatSync = prefs[KEY_BEAT_SYNC] ?: true,
            djFx = prefs[KEY_DJ_FX] ?: true,
            beatRepeat = prefs[KEY_BEAT_REPEAT] ?: true,
            spectralBlend = prefs[KEY_SPECTRAL_BLEND] ?: true,
            voiceHold = prefs[KEY_VOICE_HOLD] ?: true,
            vocalDuck = prefs[KEY_VOCAL_DUCK] ?: true,
            echoOut = prefs[KEY_ECHO_OUT] ?: true,
            filterSweep = prefs[KEY_FILTER_SWEEP] ?: true,
            dspEnabled = prefs[KEY_DSP_ENABLED] ?: true,
            transitionHaptics = prefs[KEY_TRANSITION_HAPTICS] ?: true,
        )
    }

    private fun normalizeDuration(seconds: Float): Float {
        val clamped = seconds.coerceIn(
            TransitionPreferences.MIN_DURATION_SECONDS,
            TransitionPreferences.MAX_DURATION_SECONDS,
        )
        val steps = (clamped / TransitionPreferences.DURATION_STEP_SECONDS).roundToInt()
        return (steps * TransitionPreferences.DURATION_STEP_SECONDS).coerceIn(
            TransitionPreferences.MIN_DURATION_SECONDS,
            TransitionPreferences.MAX_DURATION_SECONDS,
        )
    }
}
