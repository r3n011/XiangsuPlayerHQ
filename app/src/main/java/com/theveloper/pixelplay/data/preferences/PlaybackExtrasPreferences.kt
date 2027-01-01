package com.theveloper.pixelplay.data.preferences

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.theveloper.pixelplay.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

/** What turning shuffle on mixes. */
enum class ShuffleMode(val storageKey: String) {
    CURRENT_QUEUE("current_queue"),
    WHOLE_LIBRARY("whole_library");

    companion object {
        fun fromStorageKey(key: String?): ShuffleMode =
            entries.firstOrNull { it.storageKey == key } ?: CURRENT_QUEUE
    }
}

/** What Bluetooth auto play and the Play music Quick Settings tile start. */
sealed interface AutoPlaySource {
    val storageKey: String

    data object LastQueue : AutoPlaySource {
        override val storageKey = "last"
    }

    data object ShuffleAll : AutoPlaySource {
        override val storageKey = "shuffle_all"
    }

    data class Playlist(val playlistId: String) : AutoPlaySource {
        override val storageKey: String get() = PLAYLIST_PREFIX + playlistId
    }

    fun fallbackChain(): List<AutoPlaySource> = when (this) {
        LastQueue -> listOf(LastQueue, ShuffleAll)
        ShuffleAll -> listOf(ShuffleAll)
        is Playlist -> listOf(this, LastQueue, ShuffleAll)
    }

    companion object {
        const val PLAYLIST_PREFIX = "playlist:"
        val DEFAULT: AutoPlaySource = LastQueue

        fun fromStorageKey(value: String?): AutoPlaySource = when {
            value == ShuffleAll.storageKey -> ShuffleAll
            value != null && value.startsWith(PLAYLIST_PREFIX) ->
                value.removePrefix(PLAYLIST_PREFIX).takeIf { it.isNotBlank() }?.let(::Playlist) ?: DEFAULT
            else -> DEFAULT
        }
    }
}

enum class LongAudioResumeMode(val storageKey: String) {
    OFF("off"),
    ASK("ask"),
    AUTOMATIC("automatic");

    companion object {
        fun fromStorageKey(key: String?): LongAudioResumeMode = entries.firstOrNull { it.storageKey == key } ?: OFF
    }
}

@Immutable
data class LongAudioResumeSettings(
    val mode: LongAudioResumeMode = LongAudioResumeMode.OFF,
    val minMinutes: Int = DEFAULT_MIN_MINUTES,
    val rewindSeconds: Int = DEFAULT_REWIND_SECONDS,
) {
    val isOn: Boolean get() = mode != LongAudioResumeMode.OFF

    companion object {
        const val MIN_MINUTES_STEP = 10
        const val DEFAULT_MIN_MINUTES = 20
        const val DEFAULT_REWIND_SECONDS = 5
        val MIN_MINUTES_RANGE = 10..180
        val REWIND_SECONDS_OPTIONS = listOf(0, 5, 10, 15, 30)

        fun sanitizeMinMinutes(minutes: Int?): Int =
            minutes?.takeIf { it in MIN_MINUTES_RANGE && it % MIN_MINUTES_STEP == 0 } ?: DEFAULT_MIN_MINUTES

        fun sanitizeRewindSeconds(seconds: Int?): Int =
            seconds?.takeIf { it in REWIND_SECONDS_OPTIONS } ?: DEFAULT_REWIND_SECONDS
    }
}

enum class AudioOutputMode(val storageKey: String) {
    SYSTEM_DEFAULT("system_default"),
    DIRECT("direct"),
    PCM_FLOAT("pcm_float"),
    BIT_PERFECT_USB("bit_perfect_usb");

    val usesFloatOutput: Boolean
        get() = this == PCM_FLOAT || this == BIT_PERFECT_USB

    val keepsSurround: Boolean
        get() = this == DIRECT ||
            (this == BIT_PERFECT_USB && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE)

    companion object {
        fun fromStorageKey(value: String?): AudioOutputMode =
            entries.firstOrNull { it.storageKey == value } ?: SYSTEM_DEFAULT

        fun isBitPerfectUsbAvailable(
            sdkInt: Int = android.os.Build.VERSION.SDK_INT,
            pcmFloatSupported: Boolean,
        ): Boolean = sdkInt >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE && pcmFloatSupported
    }
}

/** How loud 5.1 / 7.1 songs play after downmixing to stereo. */
enum class SurroundDownmixLevel(val storageKey: String, val gainDb: Double) {
    CLIP_SAFE("clip_safe", 0.0),
    BALANCED("balanced", 4.6),
    FULL("full", 7.7);

    val gain: Double = 10.0.pow(gainDb / 20.0)

    companion object {
        fun fromStorageKey(key: String?): SurroundDownmixLevel =
            entries.firstOrNull { it.storageKey == key } ?: CLIP_SAFE
    }
}

@Immutable
data class PlayPauseFadeDurations(
    val playMs: Int = 0,
    val pauseMs: Int = 0,
)

const val MAX_PLAY_PAUSE_FADE_DURATION_MS = 2000

@Singleton
class PlaybackExtrasPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake_while_playing")
        val LOUDNESS_ANALYSIS = booleanPreferencesKey("loudness_analysis_enabled")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence_enabled")
        val RHYTHM_HAPTICS = booleanPreferencesKey("rhythm_haptics_enabled")
        val BLUETOOTH_AUTO_PLAY = booleanPreferencesKey("bluetooth_auto_play")
        val BLUETOOTH_AUTO_PLAY_SOURCE = stringPreferencesKey("bluetooth_auto_play_source")
        val QS_TILE_SOURCE = stringPreferencesKey("qs_tile_play_source")
        val ALLOW_AUTOMATION = booleanPreferencesKey("allow_automation_apps")
        val SMART_CROSSFADE = booleanPreferencesKey("smart_crossfade_enabled")
        val PLAY_FADE_MS = intPreferencesKey("play_fade_duration_ms")
        val PAUSE_FADE_MS = intPreferencesKey("pause_fade_duration_ms")
        val SHUFFLE_MODE = stringPreferencesKey("shuffle_mode")
        val SHUFFLE_FAVOR_LIKED = booleanPreferencesKey("shuffle_favor_liked")
        val SHUFFLE_SPREAD_ARTISTS = booleanPreferencesKey("shuffle_spread_artists")
        val SEARCH_CONTINUOUS = booleanPreferencesKey("search_continuous_playback")
        val CIRCULAR_QUEUE = booleanPreferencesKey("circular_queue_playback")
        val KEEP_PLAYING_SIMILAR = booleanPreferencesKey("keep_playing_similar_songs")
        val AUDIO_OUTPUT_MODE = stringPreferencesKey("audio_output_mode")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val LONG_AUDIO_MODE = stringPreferencesKey("long_audio_resume_mode")
        val LONG_AUDIO_MIN_MINUTES = intPreferencesKey("long_audio_resume_min_minutes")
        val LONG_AUDIO_REWIND = intPreferencesKey("long_audio_resume_rewind_seconds")
        val SURROUND_LEVEL = stringPreferencesKey("surround_downmix_level")
        val MINI_PLAYER_SWIPE_TO_SKIP = booleanPreferencesKey("mini_player_swipe_to_skip")
        val SWIPE_TO_QUEUE_ACTION = stringPreferencesKey("swipe_to_queue_action")
        val SONG_TAP_ACTION = stringPreferencesKey("song_tap_action")
        val SONG_MENU = stringPreferencesKey("song_menu")
        val AUTOPLAY_ON_SKIP = booleanPreferencesKey("autoplay_on_skip")
        val PREVIOUS_BUTTON_BEHAVIOR = stringPreferencesKey("previous_button_behavior")
        val CHAPTER_SKIP = booleanPreferencesKey("chapter_skip_enabled")
        val BIT_DANCE_ENABLED = booleanPreferencesKey("bit_dance_enabled")
        val BIT_DISABLED_CATEGORIES = stringSetPreferencesKey("bit_disabled_categories")
        val BIT_HOLIDAY_PREVIEW = stringPreferencesKey("bit_holiday_preview")
    }

    val miniPlayerSwipeToSkip: Flow<Boolean> = dataStore.data.map { it[Keys.MINI_PLAYER_SWIPE_TO_SKIP] ?: true }
    val swipeToQueueAction: Flow<SwipeToQueueAction> = dataStore.data.map {
        SwipeToQueueAction.fromStorageKey(it[Keys.SWIPE_TO_QUEUE_ACTION])
    }
    val songTapAction: Flow<SongTapAction> = dataStore.data.map {
        SongTapAction.fromStorageKey(it[Keys.SONG_TAP_ACTION])
    }
    val songMenu: Flow<SongMenu> = dataStore.data.map { SongMenu.decode(it[Keys.SONG_MENU]) }
    val autoplayOnSkip: Flow<Boolean> = dataStore.data.map { it[Keys.AUTOPLAY_ON_SKIP] ?: false }
    val previousButtonBehavior: Flow<PreviousButtonBehavior> = dataStore.data.map {
        PreviousButtonBehavior.fromStorageKey(it[Keys.PREVIOUS_BUTTON_BEHAVIOR])
    }
    val chapterSkipEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.CHAPTER_SKIP] ?: true }
    val bitDanceEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.BIT_DANCE_ENABLED] ?: true }
    /** Bit 节日效果开发者预览：auto / off / spring_festival / national_day / mid_autumn / dragon_boat / halloween / christmas / birthday */
    val bitHolidayPreview: Flow<String> = dataStore.data.map { it[Keys.BIT_HOLIDAY_PREVIEW] ?: "auto" }
    val bitDisabledCategories: Flow<Set<String>> = dataStore.data.map {
        it[Keys.BIT_DISABLED_CATEGORIES] ?: emptySet()
    }

    val keepScreenAwakeWhilePlaying: Flow<Boolean> = dataStore.data.map { it[Keys.KEEP_SCREEN_AWAKE] ?: false }
    val loudnessAnalysisEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.LOUDNESS_ANALYSIS] ?: false }
    val skipSilenceEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.SKIP_SILENCE] ?: false }
    val rhythmHapticsEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.RHYTHM_HAPTICS] ?: false }
    val bluetoothAutoPlay: Flow<Boolean> = dataStore.data.map { it[Keys.BLUETOOTH_AUTO_PLAY] ?: false }
    val bluetoothAutoPlaySource: Flow<AutoPlaySource> = dataStore.data.map {
        AutoPlaySource.fromStorageKey(it[Keys.BLUETOOTH_AUTO_PLAY_SOURCE])
    }
    val qsTilePlaySource: Flow<AutoPlaySource> = dataStore.data.map {
        AutoPlaySource.fromStorageKey(it[Keys.QS_TILE_SOURCE])
    }
    val allowAutomationApps: Flow<Boolean> = dataStore.data.map { it[Keys.ALLOW_AUTOMATION] ?: false }
    val smartCrossfadeEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.SMART_CROSSFADE] ?: false }
    val playPauseFadeDurations: Flow<PlayPauseFadeDurations> = dataStore.data.map {
        PlayPauseFadeDurations(
            playMs = (it[Keys.PLAY_FADE_MS] ?: 0).coerceIn(0, MAX_PLAY_PAUSE_FADE_DURATION_MS),
            pauseMs = (it[Keys.PAUSE_FADE_MS] ?: 0).coerceIn(0, MAX_PLAY_PAUSE_FADE_DURATION_MS),
        )
    }
    val shuffleMode: Flow<ShuffleMode> = dataStore.data.map {
        ShuffleMode.fromStorageKey(it[Keys.SHUFFLE_MODE])
    }
    val shuffleFavorLiked: Flow<Boolean> = dataStore.data.map { it[Keys.SHUFFLE_FAVOR_LIKED] ?: false }
    val shuffleSpreadArtists: Flow<Boolean> = dataStore.data.map { it[Keys.SHUFFLE_SPREAD_ARTISTS] ?: false }
    val searchContinuousPlayback: Flow<Boolean> = dataStore.data.map { it[Keys.SEARCH_CONTINUOUS] ?: false }
    val circularQueuePlayback: Flow<Boolean> = dataStore.data.map { it[Keys.CIRCULAR_QUEUE] ?: false }
    val keepPlayingSimilarSongs: Flow<Boolean> = dataStore.data.map { it[Keys.KEEP_PLAYING_SIMILAR] ?: false }
    val audioOutputMode: Flow<AudioOutputMode> = dataStore.data.map {
        AudioOutputMode.fromStorageKey(it[Keys.AUDIO_OUTPUT_MODE])
    }
    val playbackSpeed: Flow<Float> = dataStore.data.map {
        (it[Keys.PLAYBACK_SPEED] ?: 1f).coerceIn(0.5f, 2f)
    }
    val longAudioResumeSettings: Flow<LongAudioResumeSettings> = dataStore.data.map { prefs ->
        LongAudioResumeSettings(
            mode = LongAudioResumeMode.fromStorageKey(prefs[Keys.LONG_AUDIO_MODE]),
            minMinutes = LongAudioResumeSettings.sanitizeMinMinutes(prefs[Keys.LONG_AUDIO_MIN_MINUTES]),
            rewindSeconds = LongAudioResumeSettings.sanitizeRewindSeconds(prefs[Keys.LONG_AUDIO_REWIND]),
        )
    }.distinctUntilChanged()
    val surroundDownmixLevel: Flow<SurroundDownmixLevel> = dataStore.data.map {
        SurroundDownmixLevel.fromStorageKey(it[Keys.SURROUND_LEVEL])
    }

    suspend fun setKeepScreenAwakeWhilePlaying(enabled: Boolean) = put(Keys.KEEP_SCREEN_AWAKE, enabled)
    suspend fun setLoudnessAnalysisEnabled(enabled: Boolean) = put(Keys.LOUDNESS_ANALYSIS, enabled)
    suspend fun setSkipSilenceEnabled(enabled: Boolean) = put(Keys.SKIP_SILENCE, enabled)
    suspend fun setRhythmHapticsEnabled(enabled: Boolean) = put(Keys.RHYTHM_HAPTICS, enabled)
    suspend fun setBitHolidayPreview(value: String) = put(Keys.BIT_HOLIDAY_PREVIEW, value)
    suspend fun setBluetoothAutoPlay(enabled: Boolean) = put(Keys.BLUETOOTH_AUTO_PLAY, enabled)
    suspend fun setBluetoothAutoPlaySource(source: AutoPlaySource) =
        dataStore.edit { it[Keys.BLUETOOTH_AUTO_PLAY_SOURCE] = source.storageKey }
    suspend fun setQsTilePlaySource(source: AutoPlaySource) =
        dataStore.edit { it[Keys.QS_TILE_SOURCE] = source.storageKey }
    suspend fun setAllowAutomationApps(enabled: Boolean) = put(Keys.ALLOW_AUTOMATION, enabled)
    suspend fun setSmartCrossfadeEnabled(enabled: Boolean) = put(Keys.SMART_CROSSFADE, enabled)

    suspend fun setPlayFadeDurationMs(ms: Int) =
        dataStore.edit { it[Keys.PLAY_FADE_MS] = ms.coerceIn(0, MAX_PLAY_PAUSE_FADE_DURATION_MS) }

    suspend fun setPauseFadeDurationMs(ms: Int) =
        dataStore.edit { it[Keys.PAUSE_FADE_MS] = ms.coerceIn(0, MAX_PLAY_PAUSE_FADE_DURATION_MS) }

    suspend fun setShuffleMode(mode: ShuffleMode) = dataStore.edit { it[Keys.SHUFFLE_MODE] = mode.storageKey }
    suspend fun setShuffleFavorLiked(enabled: Boolean) = put(Keys.SHUFFLE_FAVOR_LIKED, enabled)
    suspend fun setShuffleSpreadArtists(enabled: Boolean) = put(Keys.SHUFFLE_SPREAD_ARTISTS, enabled)
    suspend fun setSearchContinuousPlayback(enabled: Boolean) = put(Keys.SEARCH_CONTINUOUS, enabled)
    suspend fun setCircularQueuePlayback(enabled: Boolean) = put(Keys.CIRCULAR_QUEUE, enabled)
    suspend fun setKeepPlayingSimilarSongs(enabled: Boolean) = put(Keys.KEEP_PLAYING_SIMILAR, enabled)
    suspend fun setAudioOutputMode(mode: AudioOutputMode) =
        dataStore.edit { it[Keys.AUDIO_OUTPUT_MODE] = mode.storageKey }
    suspend fun setPlaybackSpeed(speed: Float) =
        dataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2f) }

    suspend fun setLongAudioResumeMode(mode: LongAudioResumeMode) =
        dataStore.edit { it[Keys.LONG_AUDIO_MODE] = mode.storageKey }

    suspend fun setLongAudioResumeMinMinutes(minutes: Int) =
        dataStore.edit { it[Keys.LONG_AUDIO_MIN_MINUTES] = LongAudioResumeSettings.sanitizeMinMinutes(minutes) }

    suspend fun setLongAudioResumeRewindSeconds(seconds: Int) =
        dataStore.edit { it[Keys.LONG_AUDIO_REWIND] = LongAudioResumeSettings.sanitizeRewindSeconds(seconds) }

    suspend fun setSurroundDownmixLevel(level: SurroundDownmixLevel) =
        dataStore.edit { it[Keys.SURROUND_LEVEL] = level.storageKey }

    suspend fun setMiniPlayerSwipeToSkip(enabled: Boolean) = put(Keys.MINI_PLAYER_SWIPE_TO_SKIP, enabled)
    suspend fun setSwipeToQueueAction(action: SwipeToQueueAction) =
        dataStore.edit { it[Keys.SWIPE_TO_QUEUE_ACTION] = action.storageKey }
    suspend fun setSongTapAction(action: SongTapAction) =
        dataStore.edit { it[Keys.SONG_TAP_ACTION] = action.storageKey }
    suspend fun setSongMenu(menu: SongMenu) = dataStore.edit { it[Keys.SONG_MENU] = menu.encode() }
    suspend fun resetSongMenu() = dataStore.edit { it.remove(Keys.SONG_MENU) }
    suspend fun setAutoplayOnSkip(enabled: Boolean) = put(Keys.AUTOPLAY_ON_SKIP, enabled)
    suspend fun setPreviousButtonBehavior(behavior: PreviousButtonBehavior) =
        dataStore.edit { it[Keys.PREVIOUS_BUTTON_BEHAVIOR] = behavior.storageKey }
    suspend fun setChapterSkipEnabled(enabled: Boolean) = put(Keys.CHAPTER_SKIP, enabled)
    suspend fun setBitDanceEnabled(enabled: Boolean) = put(Keys.BIT_DANCE_ENABLED, enabled)
    suspend fun setBitDisabledCategories(categories: Set<String>) = dataStore.edit {
        if (categories.isEmpty()) it.remove(Keys.BIT_DISABLED_CATEGORIES)
        else it[Keys.BIT_DISABLED_CATEGORIES] = categories
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }
}
