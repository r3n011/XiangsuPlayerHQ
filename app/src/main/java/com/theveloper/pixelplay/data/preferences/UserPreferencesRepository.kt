package com.theveloper.pixelplay.data.preferences

import android.content.Context
import android.os.Environment
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.common.Player
import com.theveloper.pixelplay.data.equalizer.EqualizerPreset
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.diagnostics.AdvancedPerformanceDiagnostics
import com.theveloper.pixelplay.data.lx.LxSourceInfo
import com.theveloper.pixelplay.data.model.FolderSource
import com.theveloper.pixelplay.data.model.LyricsSourcePreference
import com.theveloper.pixelplay.data.model.PlaybackQueueSnapshot
import com.theveloper.pixelplay.data.model.Playlist
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.model.SortOption
import com.theveloper.pixelplay.data.model.StorageFilter
import com.theveloper.pixelplay.data.model.TransitionSettings
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

object ThemePreference {
    const val DEFAULT = "default"
    const val DYNAMIC = "dynamic"
    const val ALBUM_ART = "album_art"
    const val GLOBAL = "global"
    const val CUSTOM_PALETTE = "custom_palette"
    // ⚡ 沉浸式封面：封面延伸模糊 + 封面主题色深色渐变（使用封面取色方案）
    const val IMMERSIVE = "immersive"
}

object AppThemeMode {
    const val FOLLOW_SYSTEM = "follow_system"
    const val LIGHT = "light"
    const val DARK = "dark"
}

const val MIN_NAV_BAR_CORNER_RADIUS = 0
const val MAX_NAV_BAR_CORNER_RADIUS = 60

internal fun sanitizeNavBarCornerRadius(radius: Int): Int =
    radius.coerceIn(MIN_NAV_BAR_CORNER_RADIUS, MAX_NAV_BAR_CORNER_RADIUS)

/**
 * Album art quality settings for developer options.
 * Controls maximum resolution for album artwork in player view.
 * Thumbnails in lists always use low resolution for performance.
 *
 * @property maxSize Maximum size in pixels (0 = original size)
 * @property label Human-readable label for UI
 */
enum class AlbumArtQuality(val maxSize: Int, val label: String) {
    LOW(256, "Low (256px) - Better performance"),
    MEDIUM(512, "Medium (512px) - Balanced"),
    HIGH(800, "High (800px) - Best quality"),
    ORIGINAL(0, "Original - Maximum quality")
}

enum class MusicQuality(val lxValue: String, val neteaseLevel: String, val labelResId: Int) {
    // lxValue 与内置音源脚本（全豆要）注册的 qualitys 约定保持一致：Hi-Res 为 "24bit"。
    // 程序按脚本约定传值，脚本内部自行完成音质解析/降级，程序侧不擅自改脚本。
    HIRES("24bit", "hires", R.string.music_quality_hires),
    FLAC("flac", "lossless", R.string.music_quality_flac),
    HIGH("320k", "exhigh", R.string.music_quality_high),
    STANDARD("128k", "standard", R.string.music_quality_standard)
}

/**
 * 平板播放器布局模式。
 * - [VERTICAL]：传统垂直布局（封面在上，控制在下）
 * - [PARALLEL]：平行布局（左侧播放器，右侧歌词）
 */
enum class TabletPlayerLayout(val storageKey: String) {
    VERTICAL("vertical"),
    PARALLEL("parallel");

    companion object {
        fun fromStorageKey(key: String?): TabletPlayerLayout =
            entries.firstOrNull { it.storageKey == key } ?: VERTICAL
    }
}

/** 主页顶部样式（见 [UserPreferencesRepository.homeTopStyleFlow]） */
const val HOME_TOP_STYLE_COLLAGE = "collage"
const val HOME_TOP_STYLE_FEATURED = "featured"

/** 播放器封面样式（见 [UserPreferencesRepository.playerCoverStyleFlow]） */
const val PLAYER_COVER_STYLE_DEFAULT = "default"
const val PLAYER_COVER_STYLE_FEATURED = "featured"

/**
 * 全屏播放器样式。
 * - [CLASSIC]：软件现有经典样式（轮播封面 + 三键控制 + 底部功能行）
 * - [EXPRESSIVE]：移植自 Rhythm 的 Expressive 样式（大封面 + 超大标题 + 控制卡片两行布局）
 */
enum class PlayerStyle(val storageKey: String) {
    CLASSIC("classic"),
    EXPRESSIVE("expressive");

    companion object {
        fun fromStorageKey(key: String?): PlayerStyle =
            entries.firstOrNull { it.storageKey == key } ?: CLASSIC
    }
}

/**
 * 在线音源音质目录：识别音源脚本注册的 qualitys（音源实际支持的音质），
 * 而不是硬编码固定档位。用于音质设置选项动态化 + 播放时按音源向下匹配。
 */
object MusicQualityCatalog {
    /** 下载音质「跟随播放音质」的哨兵值 */
    const val FOLLOW_PLAYBACK = "follow"

    // 音质优先级（高 → 低）。覆盖内置/自定义脚本常见 qualitys 值，含网易云 VIP 音质。
    private val QUALITY_ORDER = listOf(
        "jymaster", "sky", "jyeffect", "atmos", "master",
        "24bit", "flac24bit", "hires", "flac",
        "320k", "192k", "128k"
    )

    /** 引擎未就绪 / 无脚本时的兜底音质（与旧 MusicQuality 枚举保持一致）。 */
    val FALLBACK: List<String> = listOf("24bit", "flac", "320k", "128k")

    /** 去重并按音质从高到低排序。未知值排最后。 */
    fun sort(values: Collection<String>): List<String> {
        val order = QUALITY_ORDER
        return values.filter { it.isNotBlank() }
            .distinct()
            .sortedBy { v -> order.indexOf(v).let { if (it >= 0) it else Int.MAX_VALUE } }
    }

    /** 合并所有音源注册的 qualitys 并集（去重 + 排序）。 */
    fun mergeFromSources(sources: Map<String, LxSourceInfo>): List<String> =
        sort(sources.values.flatMap { it.qualitys })

    /** 音质选项的可读标签（音质值本身在播放器语境下即国际通用，仅个别值做友好映射）。 */
    fun labelFor(value: String): String = when (value) {
        "24bit" -> "24bit / Hi-Res"
        "flac" -> "FLAC"
        else -> value
    }

    /** 动态音质值 → 网易云官方接口等级（standard/higher/exhigh/lossless/hires/...）。 */
    fun neteaseLevelFor(value: String): String = when (value) {
        "24bit", "flac24bit", "hires" -> "hires"
        "flac" -> "lossless"
        "320k" -> "exhigh"
        "192k" -> "higher"
        "128k" -> "standard"
        "jymaster" -> "jymaster"
        "sky" -> "sky"
        "jyeffect" -> "jyeffect"
        else -> "exhigh"
    }

    /**
     * 根据音源实际支持的音质，生成"目标优先、向下兼容"的降级尝试链。
     * 目标不在可用列表时，从目标之后的较低可用音质开始；128k 恒为最后兜底。
     */
    fun resolveChain(target: String, available: Collection<String>): List<String> {
        val sorted = sort(available)
        if (sorted.isEmpty()) return listOf(target, "320k", "128k").distinct()

        val idx = sorted.indexOf(target)
        val result = if (idx >= 0) {
            sorted.subList(idx, sorted.size).toMutableList()
        } else {
            val targetOrder = QUALITY_ORDER.indexOf(target)
            val startOrder = if (targetOrder >= 0) targetOrder else 0
            QUALITY_ORDER.drop(startOrder).filter { sorted.contains(it) }.toMutableList()
                .ifEmpty { sorted.toMutableList() }
        }
        if (result.none { it == "128k" }) result.add("128k")
        return result.distinct()
    }
}

data class AdvancedPerformanceDiagnosticsSettings(
    val enabled: Boolean,
    val sessionStartedEpochMs: Long?,
    val expiresAtEpochMs: Long?
) {
    fun isActive(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        enabled && expiresAtEpochMs?.let { nowEpochMs < it } == true
}

/**
 * 已下载歌曲的持久化索引：进程重启后仍能命中"已下载 → 本地播放"，
 * 避免下载过的歌曲因内存态丢失而回落到已过期的网络 URL 导致无法播放。
 */
@Serializable
data class PersistedDownloadEntry(
    val songId: String,
    val title: String = "",
    val artist: String = "",
    val filePath: String = ""
)

/**
 * 播放器 / 歌词页的背景样式（三选一）。
 *
 * - [VIBRANT] 绚丽背景：AMLL 流体渐变（低版本 / 着色器不可用时自动降级为 Cloudy 模糊封面）；
 * - [PALETTE] 取色背景：静态的封面主色纯色（封面色调氛围，不流动）；
 * - [SOLID] 纯色背景：不绘制任何背景层，直接跟随主题表面色（此前的「关闭绚丽背景」观感）。
 */
enum class BackgroundStyle {
    VIBRANT,
    PALETTE,
    SOLID;

    companion object {
        fun fromName(raw: String?): BackgroundStyle =
            entries.firstOrNull { it.name == raw } ?: VIBRANT
    }
}

/**
 * ⚡ 手动切歌短淡入淡出的 DataStore key（公开给设置页直接读写，
 * 与 [UserPreferencesRepository] 内部的 [PreferencesKeys] 同名同值）。
 */
val MANUAL_SKIP_FADE_PREF_KEY = booleanPreferencesKey("manual_skip_fade_enabled")

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json
) {

    private val backupExcludedKeyNames = setOf(
        PreferencesKeys.INITIAL_SETUP_DONE.name
    )

    // ─── Preference keys ────────────────────────────────────────────────────

    private object PreferencesKeys {
        val APP_REBRAND_DIALOG_SHOWN = booleanPreferencesKey("app_rebrand_dialog_shown")
        val BETA_05_CLEAN_INSTALL_DISCLAIMER_DISMISSED =
            booleanPreferencesKey("beta_05_clean_install_disclaimer_dismissed")
        val ALLOWED_DIRECTORIES = stringSetPreferencesKey("allowed_directories")
        val BLOCKED_DIRECTORIES = stringSetPreferencesKey("blocked_directories")
        val INITIAL_SETUP_DONE = booleanPreferencesKey("initial_setup_done")
        val HOME_CARD_ORDER = stringPreferencesKey("home_card_order")
        val HOME_CARD_HIDDEN = stringSetPreferencesKey("home_card_hidden")
        val HOME_PINNED_SONG_IDS = stringSetPreferencesKey("home_pinned_song_ids")
        val HOME_PINNED_SONG_SNAPSHOTS = stringPreferencesKey("home_pinned_song_snapshots")
        val HOME_PINS = stringSetPreferencesKey("home_pins")
        val ARTIST_ALBUMS_COLLAPSED_BY_DEFAULT = booleanPreferencesKey("artist_albums_collapsed_by_default")
        val GROUP_LOCAL_ALBUMS_BY_TITLE = booleanPreferencesKey("group_local_albums_by_title")
        val PLAYLIST_SEARCH_ENABLED = booleanPreferencesKey("playlist_search_enabled")
        val HOME_TOP_STYLE = stringPreferencesKey("home_top_style")
        val PLAYER_COVER_STYLE = stringPreferencesKey("player_cover_style")
        val PLAYER_THEME_PREFERENCE = stringPreferencesKey("player_theme_preference_v2")
        val ALBUM_ART_PALETTE_STYLE = stringPreferencesKey("album_art_palette_style_v1")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val FAVORITE_SONG_IDS = stringSetPreferencesKey("favorite_song_ids")
        val USER_PLAYLISTS = stringPreferencesKey("user_playlists_json_v1")
        val PLAYLIST_SONG_ORDER_MODES = stringPreferencesKey("playlist_song_order_modes")
        val ALBUM_SONG_ORDER_MODES = stringPreferencesKey("album_song_order_modes")
        val ALBUM_SONG_MANUAL_ORDERS = stringPreferencesKey("album_song_manual_orders")

        // Sort options
        val SONGS_SORT_OPTION = stringPreferencesKey("songs_sort_option")
        val SONGS_SORT_OPTION_MIGRATED = booleanPreferencesKey("songs_sort_option_migrated_v2")
        val ALBUMS_SORT_OPTION = stringPreferencesKey("albums_sort_option")
        val ARTISTS_SORT_OPTION = stringPreferencesKey("artists_sort_option")
        val PLAYLISTS_SORT_OPTION = stringPreferencesKey("playlists_sort_option")
        val FOLDERS_SORT_OPTION = stringPreferencesKey("folders_sort_option")
        val LIKED_SONGS_SORT_OPTION = stringPreferencesKey("liked_songs_sort_option")

        // Manual order (custom sort)
        val SONGS_MANUAL_ORDER = stringPreferencesKey("songs_manual_order")
        val ALBUMS_MANUAL_ORDER = stringPreferencesKey("albums_manual_order")
        val ARTISTS_MANUAL_ORDER = stringPreferencesKey("artists_manual_order")
        val PLAYLISTS_MANUAL_ORDER = stringPreferencesKey("playlists_manual_order")
        val FOLDERS_MANUAL_ORDER = stringPreferencesKey("folders_manual_order")
        val LIKED_SONGS_MANUAL_ORDER = stringPreferencesKey("liked_songs_manual_order")

        // UI state
        val LAST_LIBRARY_TAB_INDEX = intPreferencesKey("last_library_tab_index")
        val LAST_STORAGE_FILTER = stringPreferencesKey("last_storage_filter")
        val MOCK_GENRES_ENABLED = booleanPreferencesKey("mock_genres_enabled")
        val LAST_DAILY_MIX_UPDATE = longPreferencesKey("last_daily_mix_update")
        val DAILY_MIX_SONG_IDS = stringPreferencesKey("daily_mix_song_ids")
        val YOUR_MIX_SONG_IDS = stringPreferencesKey("your_mix_song_ids")
        val NAV_BAR_CORNER_RADIUS = intPreferencesKey("nav_bar_corner_radius")
        val HOME_TOP_WHITESPACE_DP = intPreferencesKey("home_top_whitespace_dp")
        val NAV_BAR_STYLE = stringPreferencesKey("nav_bar_style")
        val NAV_RAIL_STYLE = stringPreferencesKey("nav_rail_style")
        val NAV_BAR_COMPACT_MODE = booleanPreferencesKey("nav_bar_compact_mode")
        val CAROUSEL_STYLE = stringPreferencesKey("carousel_style")
        val PLAYER_PROGRESS_STYLE = stringPreferencesKey("player_progress_style")
        val PLAYER_PROGRESS_THUMB_STYLE = stringPreferencesKey("player_progress_thumb_style")
        val PLAYER_PROGRESS_THUMB_ROTATE = booleanPreferencesKey("player_progress_thumb_rotate")
        val LIBRARY_NAVIGATION_MODE = stringPreferencesKey("library_navigation_mode")
        val LAUNCH_TAB = stringPreferencesKey("launch_tab")

        // Transition
        val GLOBAL_TRANSITION_SETTINGS = stringPreferencesKey("global_transition_settings_json")
        val LIBRARY_TABS_ORDER = stringPreferencesKey("library_tabs_order")
        val IS_FOLDER_FILTER_ACTIVE = booleanPreferencesKey("is_folder_filter_active")
        val IS_FOLDERS_PLAYLIST_VIEW = booleanPreferencesKey("is_folders_playlist_view")
        val SHOW_TELEGRAM_CLOUD_PLAYLISTS = booleanPreferencesKey("show_telegram_cloud_playlists")
        val HIDE_LOCAL_MEDIA = booleanPreferencesKey("hide_local_media")
        val TELEGRAM_TOPIC_DISPLAY_MODE = stringPreferencesKey("telegram_topic_display_mode")
        val FOLDERS_SOURCE = stringPreferencesKey("folders_source")
        val FOLDER_BACK_GESTURE_NAVIGATION = booleanPreferencesKey("folder_back_gesture_navigation")
        val USE_SMOOTH_CORNERS = booleanPreferencesKey("use_smooth_corners")
        val KEEP_PLAYING_IN_BACKGROUND = booleanPreferencesKey("keep_playing_in_background")
        val IS_CROSSFADE_ENABLED = booleanPreferencesKey("is_crossfade_enabled")
        /** ⚡ 手动切歌短淡入淡出的 DataStore key（公开给设置页直接读写，
         * 与 [PreferencesKeys.MANUAL_SKIP_FADE_ENABLED] 同名同值）。 */
        val MANUAL_SKIP_FADE_ENABLED = MANUAL_SKIP_FADE_PREF_KEY
        val HI_FI_MODE_ENABLED = booleanPreferencesKey("hi_fi_mode_enabled")
        val HOME_TOP_LIST_ENABLED = booleanPreferencesKey("home_top_list_enabled")
        val MUSIC_QUALITY = stringPreferencesKey("music_quality")
        val MUSIC_QUALITY_VALUE = stringPreferencesKey("music_quality_value")
        val CROSSFADE_DURATION = intPreferencesKey("crossfade_duration")
        val CUSTOM_GENRES = stringSetPreferencesKey("custom_genres")
        val CUSTOM_GENRE_ICONS = stringPreferencesKey("custom_genre_icons")
        val REPEAT_MODE = intPreferencesKey("repeat_mode")
        val IS_SHUFFLE_ON = booleanPreferencesKey("is_shuffle_on")
        val PERSISTENT_SHUFFLE_ENABLED = booleanPreferencesKey("persistent_shuffle_enabled")
        val DISABLE_CAST_AUTOPLAY = booleanPreferencesKey("disable_cast_autoplay")
        val RESUME_ON_HEADSET_RECONNECT = booleanPreferencesKey("resume_on_headset_reconnect")
        // Audio focus
        val FOCUS_PAUSE_ON_TRANSIENT_LOSS = booleanPreferencesKey("focus_pause_on_transient_loss")
        val FOCUS_PAUSE_ON_PERMANENT_LOSS = booleanPreferencesKey("focus_pause_on_permanent_loss")
        val FOCUS_RESUME_AFTER_GAIN = booleanPreferencesKey("focus_resume_after_gain")
        val FOCUS_DUCK_ON_TRANSIENT_LOSS = booleanPreferencesKey("focus_duck_on_transient_loss")
        val FOCUS_RESUME_AFTER_CALL = booleanPreferencesKey("focus_resume_after_call")
        val SHOW_QUEUE_HISTORY = booleanPreferencesKey("show_queue_history")
        val PLAYBACK_QUEUE_SNAPSHOT = stringPreferencesKey("playback_queue_snapshot_v1")
        val FULL_PLAYER_SHOW_FILE_INFO = booleanPreferencesKey("full_player_show_file_info")
        val FULL_PLAYER_SHOW_SPEED_BUTTON = booleanPreferencesKey("full_player_show_speed_button")
        val PLAYER_PITCH_FOLLOW_SPEED = booleanPreferencesKey("player_pitch_follow_speed")
        val FULL_PLAYER_DELAY_ALBUM = booleanPreferencesKey("full_player_delay_album")
        val FULL_PLAYER_DELAY_METADATA = booleanPreferencesKey("full_player_delay_metadata")
        val FULL_PLAYER_DELAY_PROGRESS = booleanPreferencesKey("full_player_delay_progress")
        val FULL_PLAYER_DELAY_CONTROLS = booleanPreferencesKey("full_player_delay_controls")
        val FULL_PLAYER_PLACEHOLDERS = booleanPreferencesKey("full_player_placeholders")
        val FULL_PLAYER_PLACEHOLDER_TRANSPARENT =
            booleanPreferencesKey("full_player_placeholder_transparent")
        val FULL_PLAYER_PLACEHOLDERS_ON_CLOSE =
            booleanPreferencesKey("full_player_placeholders_on_close")
        val FULL_PLAYER_SWITCH_ON_DRAG_RELEASE =
            booleanPreferencesKey("full_player_switch_on_drag_release")
        val FULL_PLAYER_DELAY_THRESHOLD = intPreferencesKey("full_player_delay_threshold_percent")
        val FULL_PLAYER_CLOSE_THRESHOLD = intPreferencesKey("full_player_close_threshold_percent")
        // Kept only for one-time cleanup after removing the legacy player sheet.
        val USE_PLAYER_SHEET_V2 = booleanPreferencesKey("use_player_sheet_v2")

        // Multi-artist
        val ARTIST_DELIMITERS = stringPreferencesKey("artist_delimiters")
        val ARTIST_WORD_DELIMITERS = stringPreferencesKey("artist_word_delimiters")
        val ARTIST_SPLIT_WHITELIST = stringPreferencesKey("artist_split_whitelist")
        val EXTRACT_ARTISTS_FROM_TITLE = booleanPreferencesKey("extract_artists_from_title")
        val GROUP_BY_ALBUM_ARTIST = booleanPreferencesKey("group_by_album_artist")
        val ARTIST_SETTINGS_RESCAN_REQUIRED =
            booleanPreferencesKey("artist_settings_rescan_required")

        // Equalizer
        val EQUALIZER_ENABLED = booleanPreferencesKey("equalizer_enabled")
        val EQUALIZER_PRESET = stringPreferencesKey("equalizer_preset")
        val EQUALIZER_CUSTOM_BANDS = stringPreferencesKey("equalizer_custom_bands")
        val BASS_BOOST_STRENGTH = intPreferencesKey("bass_boost_strength")
        val VIRTUALIZER_STRENGTH = intPreferencesKey("virtualizer_strength")
        val BASS_BOOST_ENABLED = booleanPreferencesKey("bass_boost_enabled")
        val VIRTUALIZER_ENABLED = booleanPreferencesKey("virtualizer_enabled")
        val LOUDNESS_ENHANCER_ENABLED = booleanPreferencesKey("loudness_enhancer_enabled")
        val LOUDNESS_ENHANCER_STRENGTH = intPreferencesKey("loudness_enhancer_strength")

        // Dismissed warning states
        val BASS_BOOST_DISMISSED = booleanPreferencesKey("bass_boost_dismissed")
        val VIRTUALIZER_DISMISSED = booleanPreferencesKey("virtualizer_dismissed")
        val LOUDNESS_DISMISSED = booleanPreferencesKey("loudness_dismissed")
        val BACKUP_INFO_DISMISSED = booleanPreferencesKey("backup_info_dismissed")

        // Update check
        val AUTO_UPDATE_CHECK_ENABLED = booleanPreferencesKey("auto_update_check_enabled")
        val UPDATE_DONT_SHOW_AGAIN_VERSION = stringPreferencesKey("update_dont_show_again_version")
        val LAST_UPDATE_CHECK_TIMESTAMP = longPreferencesKey("last_update_check_timestamp")
        val UPDATE_CHECK_FREQUENCY = stringPreferencesKey("update_check_frequency") // "daily" / "weekly"
        val BACKGROUND_UPDATE_DOWNLOAD = booleanPreferencesKey("background_update_download")
        val UPDATE_WIFI_CHARGING_ONLY = booleanPreferencesKey("update_wifi_charging_only")

        // 听歌数据研究计划（非敏感偏好；凭据在 ResearchAuthStore 加密库）
        val RESEARCH_AUTO_DAILY = booleanPreferencesKey("research_auto_daily")
        val RESEARCH_WIFI_ONLY = booleanPreferencesKey("research_wifi_only")
        val RESEARCH_PLAINTEXT_ENABLED = booleanPreferencesKey("research_plaintext_enabled")
        val RESEARCH_CONSENT_AGREEMENT_VERSION = stringPreferencesKey("research_consent_agreement_version")
        val RESEARCH_CONSENT_PRIVACY_VERSION = stringPreferencesKey("research_consent_privacy_version")
        val RESEARCH_CONSENT_ACCEPTED_AT = longPreferencesKey("research_consent_accepted_at")
        val RESEARCH_LAST_READ_NOTICE_ID = stringPreferencesKey("research_last_read_notice_id")
        val RESEARCH_LAST_UPLOAD_AT = longPreferencesKey("research_last_upload_at")
        val RESEARCH_LAST_UPLOAD_COUNT = intPreferencesKey("research_last_upload_count")
        val RESEARCH_PENDING_WITHDRAW = booleanPreferencesKey("research_pending_withdraw")
        val RESEARCH_COOLDOWN_UNTIL = longPreferencesKey("research_cooldown_until")
        val RESEARCH_HISTORY_IMPORTED = booleanPreferencesKey("research_history_imported")

        // Equalizer view
        val VIEW_MODE = stringPreferencesKey("equalizer_view_mode")
        val CUSTOM_PRESETS = stringPreferencesKey("custom_presets_json")
        val PINNED_PRESETS = stringPreferencesKey("pinned_presets_json")

        // Library sync
        val LAST_SYNC_TIMESTAMP = longPreferencesKey("last_sync_timestamp")
        val DIRECTORY_RULES_VERSION = intPreferencesKey("directory_rules_version")
        val LAST_APPLIED_DIRECTORY_RULES_VERSION =
            intPreferencesKey("last_applied_directory_rules_version")

        // Lyrics
        val LYRICS_SYNC_OFFSETS = stringPreferencesKey("lyrics_sync_offsets_json")
        val LYRICS_SOURCE_PREFERENCE = stringPreferencesKey("lyrics_source_preference")
        val AUTO_SCAN_LRC_FILES = booleanPreferencesKey("auto_scan_lrc_files")
        val LYRICS_FONT_SIZE = stringPreferencesKey("lyrics_font_size")
        val LYRICS_FONT_FAMILY = stringPreferencesKey("lyrics_font_family")

        // 启动动画
        val STARTUP_ANIMATION_STYLE = STARTUP_ANIMATION_STYLE_PREF_KEY

        // 迷你播放条样式
        val MINI_PLAYER_STYLE = MINI_PLAYER_STYLE_PREF_KEY
        // 迷你播放条圆角（独立于导航栏圆角）
        val MINI_PLAYER_CORNER_RADIUS = intPreferencesKey("mini_player_corner_radius")
        // 滚动时隐藏底部 chrome（底部导航栏 + mini player 下移）
        val SCROLL_HIDE_CHROME = booleanPreferencesKey("scroll_hide_chrome")

        // Developer options
        val ALBUM_ART_QUALITY = stringPreferencesKey("album_art_quality")
        val ALBUM_ART_CACHE_LIMIT_MB = intPreferencesKey("album_art_cache_limit_mb")

        // Transcode cache
        val TRANSCODE_STRATEGY = stringPreferencesKey("transcode_strategy")
        val TRANSCODE_CACHE_SIZE_LIMIT_MB = intPreferencesKey("transcode_cache_size_limit_mb")
        val TRANSCODE_AUTO_CLEANUP_ENABLED = booleanPreferencesKey("transcode_auto_cleanup_enabled")
        val TRANSCODE_CLEANUP_THRESHOLD_PERCENT = intPreferencesKey("transcode_cleanup_threshold_percent")
        val TAP_BACKGROUND_CLOSES_PLAYER = booleanPreferencesKey("tap_background_closes_player")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val ADVANCED_PERFORMANCE_DIAGNOSTICS_ENABLED =
            booleanPreferencesKey("advanced_performance_diagnostics_enabled")
        val ADVANCED_PERFORMANCE_DIAGNOSTICS_STARTED_AT =
            longPreferencesKey("advanced_performance_diagnostics_started_at_epoch_ms")
        val ADVANCED_PERFORMANCE_DIAGNOSTICS_EXPIRES_AT =
            longPreferencesKey("advanced_performance_diagnostics_expires_at_epoch_ms")
        val IMMERSIVE_LYRICS_ENABLED = booleanPreferencesKey("immersive_lyrics_enabled")
        val IMMERSIVE_LYRICS_TIMEOUT = longPreferencesKey("immersive_lyrics_timeout")
        // ⚡ 歌词界面自动沉浸后「不放大歌词字体」开关：默认 false = 沿用现状（沉浸时字号 ×1.25）
        val IMMERSIVE_LYRICS_KEEP_FONT_SIZE = booleanPreferencesKey("immersive_lyrics_keep_font_size")
        // ⚡ Apple Music 动态封面（Canvas）：默认关闭（会产生少量在线请求）
        val APPLE_CANVAS_ENABLED = booleanPreferencesKey("apple_canvas_enabled")
        // ⚡ 控制按钮玻璃模糊背景（半透明 + 背景模糊，可与任意主题/背景组合）
        val PLAYER_GLASS_CONTROLS = booleanPreferencesKey("player_glass_controls")
        val USE_ANIMATED_LYRICS = booleanPreferencesKey("use_animated_lyrics")
        val ANIMATED_LYRICS_BLUR_ENABLED = booleanPreferencesKey("animated_lyrics_blur_enabled")
        val ANIMATED_LYRICS_BLUR_STRENGTH = androidx.datastore.preferences.core.floatPreferencesKey("animated_lyrics_blur_strength")

        // Bluetooth lyrics (把歌词推送到已连接的蓝牙 A2DP 设备屏幕上)
        val BLUETOOTH_LYRICS_ENABLED = booleanPreferencesKey("bluetooth_lyrics_enabled")
        // 对外广播歌词：把系统媒体歌名刷新为当前歌词（应用外显示歌词）
        val EXTERNAL_LYRICS_BROADCAST_ENABLED = booleanPreferencesKey("external_lyrics_broadcast_enabled")
        val DISABLE_BLUR_ALL_OVER = booleanPreferencesKey("disable_blur_all_over")
        // 新版顶栏样式：渐进模糊遮罩 + 收起标题胶囊（首页与各页面通用）
        val USE_NEW_TOP_BAR = booleanPreferencesKey("use_new_top_bar")
        val NAV_BAR_BLUR_ENABLED = booleanPreferencesKey("nav_bar_blur_enabled")
        // 悬浮歌词（桌面歌词）
        val FLOATING_LYRICS_ENABLED = booleanPreferencesKey("floating_lyrics_enabled")
        val FLOATING_LYRICS_LINE_MODE = stringPreferencesKey("floating_lyrics_line_mode")
        val FLOATING_LYRICS_LOCKED = booleanPreferencesKey("floating_lyrics_locked")
        val FLOATING_LYRICS_EDGE_SNAP = booleanPreferencesKey("floating_lyrics_edge_snap")
        val FLOATING_LYRICS_ANIMATIONS = booleanPreferencesKey("floating_lyrics_animations")
        val FLOATING_LYRICS_POS_X = intPreferencesKey("floating_lyrics_pos_x")
        val FLOATING_LYRICS_POS_Y = intPreferencesKey("floating_lyrics_pos_y")
        val FLOATING_LYRICS_SCALE = intPreferencesKey("floating_lyrics_scale")
        val FLOATING_LYRICS_BACKGROUND_ALPHA =
            intPreferencesKey("floating_lyrics_background_alpha")
        // 播放器控制按钮无色块样式：上一曲/播放/下一曲显示为纯图标（无色块背景）
        val TRANSPORT_CONTROLS_FLAT_STYLE = booleanPreferencesKey("transport_controls_flat_style")
        // 经典模式大播放胶囊圆角（相对按钮半高的百分比，0 = 方角，100 = 完整胶囊）
        val CLASSIC_PLAY_BUTTON_CORNER_PERCENT = intPreferencesKey("classic_play_button_corner_percent")
        // 无色块样式扩展：播放胶囊恢复强调色背景 / 功能排图标化
        val FLAT_PLAY_BUTTON_BACKGROUND = booleanPreferencesKey("flat_play_button_background")
        val FLAT_FUNCTION_ROW_ICON_ONLY = booleanPreferencesKey("flat_function_row_icon_only")
        // View preferences
        val IS_GENRE_GRID_VIEW = booleanPreferencesKey("is_genre_grid_view")
        val IS_ALBUMS_LIST_VIEW = booleanPreferencesKey("is_albums_list_view")

        // Collage
        val COLLAGE_PATTERN = stringPreferencesKey("collage_pattern")
        val COLLAGE_AUTO_ROTATE = booleanPreferencesKey("collage_auto_rotate")

        // Quick settings / last playlist
        val LAST_PLAYLIST_ID = stringPreferencesKey("last_playlist_id")
        val LAST_PLAYLIST_NAME = stringPreferencesKey("last_playlist_name")

        // Filtering
        val MIN_SONG_DURATION = intPreferencesKey("min_song_duration_ms")
        val MIN_TRACKS_PER_ALBUM = intPreferencesKey("min_tracks_per_album")

        // Song filter (fuck something)
        val SONG_FILTER_KEYWORDS_JSON = stringPreferencesKey("song_filter_keywords_json")
        val SONG_FILTER_ENABLED = booleanPreferencesKey("song_filter_enabled")

        // ReplayGain
        val REPLAYGAIN_ENABLED = booleanPreferencesKey("replaygain_enabled")
        val REPLAYGAIN_USE_ALBUM_GAIN = booleanPreferencesKey("replaygain_use_album_gain")
        val PAUSE_ON_VOLUME_ZERO = booleanPreferencesKey("pause_on_volume_zero")
        val SHOW_SCROLLBAR = booleanPreferencesKey("show_scrollbar")
        val SHOW_LYRICS_TRACK_INFO = booleanPreferencesKey("show_lyrics_track_info")

        // Dot device
        val DOT_API_KEY = stringPreferencesKey("dot_api_key")
        val DOT_DEVICE_ID = stringPreferencesKey("dot_device_id")
        val DOT_AUTO_PUSH_ENABLED = booleanPreferencesKey("dot_auto_push_enabled")
        val DOT_DISPLAY_MODE = stringPreferencesKey("dot_display_mode")

        // Car mode
        val CAR_MODE_ENABLED = booleanPreferencesKey("car_mode_enabled")
        /** 竖屏强制平板布局：竖屏下也按平板/横屏那套外壳与内容布局渲染。 */
        val FORCE_TABLET_LAYOUT = booleanPreferencesKey("force_tablet_layout")
        /** 「软件缩放」百分比（只影响本 App 的排版尺寸，不动系统 DPI）。 */
        val UI_SCALE = intPreferencesKey("ui_scale")

        // Navigation bar
        val CENTER_NAV_BUTTON_MODE = stringPreferencesKey("center_nav_button_mode")
        val DISCOVER_SHOW_ROAMING = booleanPreferencesKey("discover_show_roaming")
        val DISCOVER_SHOW_RADIO = booleanPreferencesKey("discover_show_radio")
        val DISCOVER_SHOW_AI = booleanPreferencesKey("discover_show_ai")
        /** 网易云漫游（私人 FM）模式：熟悉 / 探索（记住上次选择） */
        val ROAMING_MODE = stringPreferencesKey("roaming_mode")
        /** 下载文件名模板（见 [DownloadFileNameTemplate]） */
        val DOWNLOAD_FILE_NAME_TEMPLATE = stringPreferencesKey("download_file_name_template")
        /** 目标目录已有同名文件时跳过下载 */
        val DOWNLOAD_SKIP_EXISTING = booleanPreferencesKey("download_skip_existing")
        /** 下载时内嵌封面 */
        val DOWNLOAD_EMBED_COVER = booleanPreferencesKey("download_embed_cover")
        /** 下载时内嵌歌词标签 */
        val DOWNLOAD_EMBED_LYRICS = booleanPreferencesKey("download_embed_lyrics")
        /** 下载时同时写同名 .lrc 歌词文件 */
        val DOWNLOAD_WRITE_LRC = booleanPreferencesKey("download_write_lrc")
        /** 下载音质：follow = 跟随播放音质，其余为 MusicQualityCatalog 里的音质值 */
        val DOWNLOAD_QUALITY_VALUE = stringPreferencesKey("download_quality_value")
        /** 首次打开时「还没导入 JS 音源」的提示是否已经提示过 */
        val LX_SOURCE_PROMPT_DISMISSED = booleanPreferencesKey("lx_source_prompt_dismissed")
        /** 开发者选项：强制使用低版本（软件/位图）模糊，便于在高版本设备上验证 */
        val FORCE_SOFTWARE_BLUR = booleanPreferencesKey("force_software_blur")

        // Glyph Matrix
        val GLYPH_MATRIX_ENABLED = booleanPreferencesKey("glyph_matrix_enabled")
        val GLYPH_MATRIX_DISPLAY_MODE = stringPreferencesKey("glyph_matrix_display_mode")

        // AI Mix 历史记录（JSON）
        val AI_MIX_HISTORY = stringPreferencesKey("ai_mix_history_v1")

        // Lyrics vibrant background
        val LYRICS_VIBRANT_BACKGROUND_ENABLED = booleanPreferencesKey("lyrics_vibrant_background_enabled")
        // Player vibrant (album rotating blurred) background
        val PLAYER_VIBRANT_BACKGROUND_ENABLED = booleanPreferencesKey("player_vibrant_background_enabled")
        // 背景样式三选一（绚丽 / 取色 / 纯色）；旧布尔开关仅用于读取迁移
        val LYRICS_BACKGROUND_STYLE = stringPreferencesKey("lyrics_background_style")
        val PLAYER_BACKGROUND_STYLE = stringPreferencesKey("player_background_style")
        // 按钮 / 文字强制黑白（跟随主题明暗：暗色模式白色、亮色模式黑色），默认关闭
        val PLAYER_MONO_CONTENT_COLORS = booleanPreferencesKey("player_mono_content_colors")
        val LYRICS_MONO_CONTENT_COLORS = booleanPreferencesKey("lyrics_mono_content_colors")

        // Download settings
        val DOWNLOAD_PATH = stringPreferencesKey("download_path")
        val DOWNLOADS_INDEX_JSON = stringPreferencesKey("downloads_index_json_v1")

        // Tablet player layout
        val TABLET_PLAYER_LAYOUT = stringPreferencesKey("tablet_player_layout")

        // Full player style (classic / expressive)
        val PLAYER_STYLE = stringPreferencesKey("player_style")
        val PLAYER_ACCENT_BACKGROUND = booleanPreferencesKey("player_accent_background")
        val PLAYER_MERGE_CONTROLS = booleanPreferencesKey("player_merge_controls")

        // ⚡ Expressive 图形库：MaterialShapes ID（默认 Rhythm 同款）
        val EXPRESSIVE_PLAYER_ART_SHAPE = stringPreferencesKey("expressive_player_art_shape")
        val EXPRESSIVE_PLAYER_CONTROLS_SHAPE = stringPreferencesKey("expressive_player_controls_shape")
        val EXPRESSIVE_MINI_PLAYER_SHAPE = stringPreferencesKey("expressive_mini_player_shape")
    }

    // ─── Private helpers ─────────────────────────────────────────────────────

    /**
     * Shorthand to map a single value out of the DataStore.
     *
     * transform 固定在 IO 线程执行：调用方几乎都在 viewModelScope / 组合里收集（主线程），
     * 而 settings 文件很大且含大量 JSON 偏好（播放队列快照、歌词偏移表、手动排序…），
     * 原先每个收集者都在主线程各自解码一遍。flowOn 只影响上游，收集方仍在自己的线程收到值。
     */
    private fun <T> pref(transform: (Preferences) -> T): Flow<T> =
        dataStore.data.map(transform).flowOn(Dispatchers.IO)

    /** Decode a JSON string preference, returning [default] on missing or malformed data. */
    private inline fun <reified T> decodeJsonPref(
        preferences: Preferences,
        key: Preferences.Key<String>,
        default: T
    ): T = preferences[key]
        ?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }
        ?: default

    /** Read the current JSON map stored at [key], apply [block], and persist the result. */
    private suspend inline fun <reified V> editJsonMap(
        key: Preferences.Key<String>,
        crossinline block: MutableMap<String, V>.() -> Unit
    ) {
        dataStore.edit { preferences ->
            val current = decodeJsonPref(preferences, key, emptyMap<String, V>()).toMutableMap()
            current.block()
            preferences[key] = json.encodeToString(current)
        }
    }

    // ─── Onboarding / dialogs ─────────────────────────────────────────────────

    val appRebrandDialogShownFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.APP_REBRAND_DIALOG_SHOWN] ?: false }

    suspend fun setAppRebrandDialogShown(wasShown: Boolean) {
        dataStore.edit { it[PreferencesKeys.APP_REBRAND_DIALOG_SHOWN] = wasShown }
    }

    val beta05CleanInstallDisclaimerDismissedFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.BETA_05_CLEAN_INSTALL_DISCLAIMER_DISMISSED] ?: false }

    suspend fun setBeta05CleanInstallDisclaimerDismissed(dismissed: Boolean) {
        dataStore.edit { it[PreferencesKeys.BETA_05_CLEAN_INSTALL_DISCLAIMER_DISMISSED] = dismissed }
    }

    val backupInfoDismissedFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.BACKUP_INFO_DISMISSED] ?: false }

    suspend fun setBackupInfoDismissed(dismissed: Boolean) {
        dataStore.edit { it[PreferencesKeys.BACKUP_INFO_DISMISSED] = dismissed }
    }

    // ─── Update check ──────────────────────────────────────────────────────────

    val autoUpdateCheckEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.AUTO_UPDATE_CHECK_ENABLED] ?: true }

    suspend fun setAutoUpdateCheckEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.AUTO_UPDATE_CHECK_ENABLED] = enabled }
    }

    val updateDontShowAgainVersionFlow: Flow<String?> =
        pref { it[PreferencesKeys.UPDATE_DONT_SHOW_AGAIN_VERSION] }

    suspend fun setUpdateDontShowAgainVersion(version: String?) {
        dataStore.edit { 
            if (version != null) {
                it[PreferencesKeys.UPDATE_DONT_SHOW_AGAIN_VERSION] = version
            } else {
                it.remove(PreferencesKeys.UPDATE_DONT_SHOW_AGAIN_VERSION)
            }
        }
    }

    val lastUpdateCheckTimestampFlow: Flow<Long> =
        pref { it[PreferencesKeys.LAST_UPDATE_CHECK_TIMESTAMP] ?: 0L }

    suspend fun setLastUpdateCheckTimestamp(timestamp: Long) {
        dataStore.edit { it[PreferencesKeys.LAST_UPDATE_CHECK_TIMESTAMP] = timestamp }
    }

    /** 更新检查频率："daily"（默认）或 "weekly" */
    val updateCheckFrequencyFlow: Flow<String> =
        pref { it[PreferencesKeys.UPDATE_CHECK_FREQUENCY] ?: "daily" }

    suspend fun setUpdateCheckFrequency(frequency: String) {
        dataStore.edit { it[PreferencesKeys.UPDATE_CHECK_FREQUENCY] = frequency }
    }

    /** 后台静默下载最新版 APK（默认开启） */
    val backgroundUpdateDownloadFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.BACKGROUND_UPDATE_DOWNLOAD] ?: true }

    suspend fun setBackgroundUpdateDownload(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.BACKGROUND_UPDATE_DOWNLOAD] = enabled }
    }

    /** 仅 WiFi + 充电时后台下载（默认开启） */
    val updateWifiChargingOnlyFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.UPDATE_WIFI_CHARGING_ONLY] ?: true }

    suspend fun setUpdateWifiChargingOnly(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.UPDATE_WIFI_CHARGING_ONLY] = enabled }
    }

    val initialSetupDoneFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.INITIAL_SETUP_DONE] ?: false }

    suspend fun setInitialSetupDone(isDone: Boolean) {
        dataStore.edit { it[PreferencesKeys.INITIAL_SETUP_DONE] = isDone }
    }

    // ─── 听歌数据研究计划（非敏感偏好；凭据在 ResearchAuthStore 加密库）─────────

    val researchAutoDailyFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.RESEARCH_AUTO_DAILY] ?: false }

    suspend fun setResearchAutoDaily(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.RESEARCH_AUTO_DAILY] = enabled }
    }

    val researchWifiOnlyFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.RESEARCH_WIFI_ONLY] ?: true }

    suspend fun setResearchWifiOnly(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.RESEARCH_WIFI_ONLY] = enabled }
    }

    val researchPlaintextEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.RESEARCH_PLAINTEXT_ENABLED] ?: false }

    suspend fun setResearchPlaintextEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.RESEARCH_PLAINTEXT_ENABLED] = enabled }
    }

    val researchConsentAgreementVersionFlow: Flow<String> =
        pref { it[PreferencesKeys.RESEARCH_CONSENT_AGREEMENT_VERSION] ?: "" }

    val researchConsentPrivacyVersionFlow: Flow<String> =
        pref { it[PreferencesKeys.RESEARCH_CONSENT_PRIVACY_VERSION] ?: "" }

    val researchConsentAcceptedAtFlow: Flow<Long> =
        pref { it[PreferencesKeys.RESEARCH_CONSENT_ACCEPTED_AT] ?: 0L }

    suspend fun setResearchConsent(
        agreementVersion: String,
        privacyVersion: String,
        acceptedAt: Long
    ) {
        dataStore.edit {
            it[PreferencesKeys.RESEARCH_CONSENT_AGREEMENT_VERSION] = agreementVersion
            it[PreferencesKeys.RESEARCH_CONSENT_PRIVACY_VERSION] = privacyVersion
            it[PreferencesKeys.RESEARCH_CONSENT_ACCEPTED_AT] = acceptedAt
        }
    }

    val researchLastReadNoticeIdFlow: Flow<String> =
        pref { it[PreferencesKeys.RESEARCH_LAST_READ_NOTICE_ID] ?: "" }

    suspend fun setResearchLastReadNoticeId(noticeId: String) {
        dataStore.edit { it[PreferencesKeys.RESEARCH_LAST_READ_NOTICE_ID] = noticeId }
    }

    val researchLastUploadAtFlow: Flow<Long> =
        pref { it[PreferencesKeys.RESEARCH_LAST_UPLOAD_AT] ?: 0L }

    val researchLastUploadCountFlow: Flow<Int> =
        pref { it[PreferencesKeys.RESEARCH_LAST_UPLOAD_COUNT] ?: 0 }

    suspend fun setResearchLastUpload(timestampSec: Long, count: Int) {
        dataStore.edit {
            it[PreferencesKeys.RESEARCH_LAST_UPLOAD_AT] = timestampSec
            it[PreferencesKeys.RESEARCH_LAST_UPLOAD_COUNT] = count
        }
    }

    /** 退出请求未送达时置位；下次联网自动重试 DELETE /me（规范 05 §5.1 失败处理） */
    val researchPendingWithdrawFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.RESEARCH_PENDING_WITHDRAW] ?: false }

    suspend fun setResearchPendingWithdraw(pending: Boolean) {
        dataStore.edit { it[PreferencesKeys.RESEARCH_PENDING_WITHDRAW] = pending }
    }

    /** 退出冷却截止（Unix 秒）；期内 enroll 返回 COOLDOWN（规范 03 §6.1） */
    val researchCooldownUntilFlow: Flow<Long> =
        pref { it[PreferencesKeys.RESEARCH_COOLDOWN_UNTIL] ?: 0L }

    suspend fun setResearchCooldownUntil(epochSec: Long) {
        dataStore.edit { it[PreferencesKeys.RESEARCH_COOLDOWN_UNTIL] = epochSec }
    }

    /** 参与前历史听歌记录是否已导入事件队列（只导入一次） */
    val researchHistoryImportedFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.RESEARCH_HISTORY_IMPORTED] ?: false }

    suspend fun setResearchHistoryImported(imported: Boolean) {
        dataStore.edit { it[PreferencesKeys.RESEARCH_HISTORY_IMPORTED] = imported }
    }

    // ─── 首页卡片顺序（逗号分隔保序）─────────────────────────────────────────

    val homeCardOrderFlow: Flow<List<String>> =
        pref { it[PreferencesKeys.HOME_CARD_ORDER] ?: "" }
            .map { raw ->
                if (raw.isBlank()) emptyList()
                else raw.split(",").filter { it.isNotBlank() }
            }

    suspend fun setHomeCardOrder(order: List<String>) {
        dataStore.edit { it[PreferencesKeys.HOME_CARD_ORDER] = order.joinToString(",") }
    }

    // ─── 首页卡片显隐（隐藏卡片的 id 集合；不在集合内 = 显示，新卡片默认显示）───────

    val homeCardHiddenCardsFlow: Flow<Set<String>> =
        pref { it[PreferencesKeys.HOME_CARD_HIDDEN] ?: emptySet() }

    suspend fun setHomeCardHiddenCards(hidden: Set<String>) {
        dataStore.edit { it[PreferencesKeys.HOME_CARD_HIDDEN] = hidden }
    }

    // ─── 首页置顶歌曲（media pins）──────────────────────────────────────────

    val playlistSearchEnabledFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesKeys.PLAYLIST_SEARCH_ENABLED] ?: true
    }

    suspend fun setPlaylistSearchEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[PreferencesKeys.PLAYLIST_SEARCH_ENABLED] = enabled }
    }

    val homePinsFlow: Flow<Set<HomePin>> = dataStore.data.map { prefs ->
        prefs[PreferencesKeys.HOME_PINS].orEmpty().mapNotNull { encoded ->
            val sep = encoded.indexOf(':')
            if (sep <= 0) return@mapNotNull null
            val id = encoded.substring(sep + 1)
            when (encoded.substring(0, sep)) {
                "song" -> HomePin.Song(id)
                "album" -> id.toLongOrNull()?.let(HomePin::Album)
                "playlist" -> HomePin.Playlist(id)
                else -> null
            }
        }.toSet()
    }

    suspend fun setHomePinned(pin: HomePin, pinned: Boolean) {
        val encoded = when (pin) {
            is HomePin.Song -> "song:" + pin.id
            is HomePin.Album -> "album:" + pin.id
            is HomePin.Playlist -> "playlist:" + pin.id
        }
        dataStore.edit { prefs ->
            val current = prefs[PreferencesKeys.HOME_PINS].orEmpty().toMutableSet()
            if (pinned) current.add(encoded) else current.remove(encoded)
            if (current.isEmpty()) prefs.remove(PreferencesKeys.HOME_PINS)
            else prefs[PreferencesKeys.HOME_PINS] = current

            // Keep the legacy song-id pin store in sync when the unified HomePin API is used.
            if (pin is HomePin.Song) {
                val ids = prefs[PreferencesKeys.HOME_PINNED_SONG_IDS].orEmpty().toMutableSet()
                if (pinned) ids.add(pin.id) else ids.remove(pin.id)
                if (ids.isEmpty()) prefs.remove(PreferencesKeys.HOME_PINNED_SONG_IDS)
                else prefs[PreferencesKeys.HOME_PINNED_SONG_IDS] = ids
                if (!pinned) {
                    val snapshots = decodeHomePinnedSnapshots(prefs[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS])
                        .filterNot { it.id == pin.id }
                    if (snapshots.isEmpty()) prefs.remove(PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS)
                    else prefs[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS] = json.encodeToString(snapshots)
                }
            }
        }
    }

    val artistAlbumsCollapsedByDefaultFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesKeys.ARTIST_ALBUMS_COLLAPSED_BY_DEFAULT] ?: false
    }

    suspend fun setArtistAlbumsCollapsedByDefault(collapsed: Boolean) {
        dataStore.edit { prefs -> prefs[PreferencesKeys.ARTIST_ALBUMS_COLLAPSED_BY_DEFAULT] = collapsed }
    }

    val groupLocalAlbumsByTitleFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[PreferencesKeys.GROUP_LOCAL_ALBUMS_BY_TITLE] ?: false
    }

    suspend fun setGroupLocalAlbumsByTitle(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[PreferencesKeys.GROUP_LOCAL_ALBUMS_BY_TITLE] = enabled }
    }

    val homePinnedSongIdsFlow: Flow<Set<String>> =
        pref { it[PreferencesKeys.HOME_PINNED_SONG_IDS] ?: emptySet() }

    val homePinnedSongSnapshotsFlow: Flow<List<HomePinnedSongSnapshot>> =
        pref { it[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS]?.let(::decodeHomePinnedSnapshots).orEmpty() }

    private fun decodeHomePinnedSnapshots(raw: String?): List<HomePinnedSongSnapshot> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<HomePinnedSongSnapshot>>(raw) }
            .getOrDefault(emptyList())
    }

    suspend fun setHomePinnedSongIds(ids: Set<String>) {
        dataStore.edit { preferences ->
            if (ids.isEmpty()) {
                preferences.remove(PreferencesKeys.HOME_PINNED_SONG_IDS)
                preferences.remove(PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS)
            } else {
                preferences[PreferencesKeys.HOME_PINNED_SONG_IDS] = ids
                val snapshots = decodeHomePinnedSnapshots(preferences[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS])
                    .filter { it.id in ids }
                if (snapshots.isEmpty()) preferences.remove(PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS)
                else preferences[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS] = json.encodeToString(snapshots)
            }
        }
    }

    suspend fun toggleHomePinnedSong(song: Song) {
        dataStore.edit { preferences ->
            val currentIds = preferences[PreferencesKeys.HOME_PINNED_SONG_IDS] ?: emptySet()
            val currentSnapshots = decodeHomePinnedSnapshots(
                preferences[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS]
            )
            val isRemoving = song.id in currentIds
            val newIds = if (isRemoving) currentIds - song.id else currentIds + song.id
            val newSnapshots = if (isRemoving) {
                currentSnapshots.filterNot { it.id == song.id }
            } else {
                currentSnapshots.filterNot { it.id == song.id } + song.toHomePinnedSnapshot()
            }
            if (newIds.isEmpty()) preferences.remove(PreferencesKeys.HOME_PINNED_SONG_IDS)
            else preferences[PreferencesKeys.HOME_PINNED_SONG_IDS] = newIds
            if (newSnapshots.isEmpty()) preferences.remove(PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS)
            else preferences[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS] = json.encodeToString(newSnapshots)
        }
    }

    suspend fun toggleHomePinnedSong(songId: String) {
        dataStore.edit { preferences ->
            val current = preferences[PreferencesKeys.HOME_PINNED_SONG_IDS] ?: emptySet()
            val isRemoving = songId in current
            preferences[PreferencesKeys.HOME_PINNED_SONG_IDS] =
                if (isRemoving) current - songId else current + songId
            if (isRemoving) {
                val snapshots = decodeHomePinnedSnapshots(
                    preferences[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS]
                ).filterNot { it.id == songId }
                if (snapshots.isEmpty()) preferences.remove(PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS)
                else preferences[PreferencesKeys.HOME_PINNED_SONG_SNAPSHOTS] = json.encodeToString(snapshots)
            }
        }
    }

    // ─── Playback ─────────────────────────────────────────────────────────────

    val repeatModeFlow: Flow<Int> =
        pref { it[PreferencesKeys.REPEAT_MODE] ?: Player.REPEAT_MODE_OFF }

    suspend fun setRepeatMode(@Player.RepeatMode mode: Int) {
        dataStore.edit { it[PreferencesKeys.REPEAT_MODE] = mode }
    }

    val isShuffleOnFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.IS_SHUFFLE_ON] ?: false }

    suspend fun setShuffleOn(on: Boolean) {
        dataStore.edit { it[PreferencesKeys.IS_SHUFFLE_ON] = on }
    }

    val persistentShuffleEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PERSISTENT_SHUFFLE_ENABLED] ?: false }

    suspend fun setPersistentShuffleEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PERSISTENT_SHUFFLE_ENABLED] = enabled }
    }

    val isCrossfadeEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.IS_CROSSFADE_ENABLED] ?: false }

    suspend fun setCrossfadeEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.IS_CROSSFADE_ENABLED] = enabled }
    }

    val crossfadeDurationFlow: Flow<Int> =
        pref { (it[PreferencesKeys.CROSSFADE_DURATION] ?: 2000).coerceIn(1000, 12000) }

    suspend fun setCrossfadeDuration(duration: Int) {
        dataStore.edit { it[PreferencesKeys.CROSSFADE_DURATION] = duration.coerceIn(1000, 12000) }
    }

    /** ⚡ 手动切歌短淡入淡出：默认开启（280ms 半余弦淡出/淡入），可关闭恢复硬切。 */
    val manualSkipFadeEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.MANUAL_SKIP_FADE_ENABLED] ?: true }

    suspend fun setManualSkipFadeEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.MANUAL_SKIP_FADE_ENABLED] = enabled }
    }

    val hiFiModeEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.HI_FI_MODE_ENABLED] ?: false }

    suspend fun setHiFiModeEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.HI_FI_MODE_ENABLED] = enabled }
    }

    // ─── 首页排行榜显示开关 ────────────────────────────────────────────
    val homeTopListEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.HOME_TOP_LIST_ENABLED] ?: true }

    suspend fun setHomeTopListEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.HOME_TOP_LIST_ENABLED] = enabled }
    }

    /**
     * 动态音质值（来自音源脚本注册的 qualitys），如 "320k" / "flac" / "24bit" / "flac24bit"。
     * 旧版存的是 MusicQuality 枚举名（如 HIGH），此处自动迁移为对应 lxValue。
     */
    val musicQualityValueFlow: Flow<String> =
        pref { preferences ->
            val explicit = preferences[PreferencesKeys.MUSIC_QUALITY_VALUE]
            if (!explicit.isNullOrBlank()) {
                explicit
            } else {
                val legacyName = preferences[PreferencesKeys.MUSIC_QUALITY]
                runCatching { MusicQuality.valueOf(legacyName ?: "").lxValue }
                    .getOrDefault(MusicQuality.HIGH.lxValue)
            }
        }

    suspend fun setMusicQualityValue(value: String) {
        dataStore.edit { it[PreferencesKeys.MUSIC_QUALITY_VALUE] = value }
    }

    val keepPlayingInBackgroundFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.KEEP_PLAYING_IN_BACKGROUND] ?: true }

    suspend fun setKeepPlayingInBackground(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.KEEP_PLAYING_IN_BACKGROUND] = enabled }
    }

    val disableCastAutoplayFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DISABLE_CAST_AUTOPLAY] ?: false }

    suspend fun setDisableCastAutoplay(disabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DISABLE_CAST_AUTOPLAY] = disabled }
    }

    val resumeOnHeadsetReconnectFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.RESUME_ON_HEADSET_RECONNECT] ?: false }

    suspend fun setResumeOnHeadsetReconnect(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.RESUME_ON_HEADSET_RECONNECT] = enabled }
    }

    // ─── Pause on volume zero ─────────────────────────────────────────────────

    val pauseOnVolumeZeroFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PAUSE_ON_VOLUME_ZERO] ?: false }

    suspend fun setPauseOnVolumeZero(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PAUSE_ON_VOLUME_ZERO] = enabled }
    }

    /**
     * 短暂音频焦点变化（通话/通知/导航等）时是否暂停播放。
     */
    val focusPauseOnTransientLossFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FOCUS_PAUSE_ON_TRANSIENT_LOSS] ?: true }

    suspend fun setFocusPauseOnTransientLoss(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FOCUS_PAUSE_ON_TRANSIENT_LOSS] = enabled }
    }

    /**
     * 永久音频焦点变化（其它播放器/游戏播放音乐）时是否暂停播放。
     */
    val focusPauseOnPermanentLossFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FOCUS_PAUSE_ON_PERMANENT_LOSS] ?: false }

    suspend fun setFocusPauseOnPermanentLoss(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FOCUS_PAUSE_ON_PERMANENT_LOSS] = enabled }
    }

    /**
     * 重新获得音频焦点后是否自动恢复播放。
     */
    val focusResumeAfterGainFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FOCUS_RESUME_AFTER_GAIN] ?: false }

    suspend fun setFocusResumeAfterGain(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FOCUS_RESUME_AFTER_GAIN] = enabled }
    }

    /**
     * 短暂音频焦点变化时是否降低音量（闪避）而非暂停。
     */
    val focusDuckOnTransientLossFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FOCUS_DUCK_ON_TRANSIENT_LOSS] ?: false }

    suspend fun setFocusDuckOnTransientLoss(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FOCUS_DUCK_ON_TRANSIENT_LOSS] = enabled }
    }

    /**
     * 通话结束后是否继续播放（若因来电而暂停）。
     */
    val focusResumeAfterCallFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FOCUS_RESUME_AFTER_CALL] ?: true }

    suspend fun setFocusResumeAfterCall(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FOCUS_RESUME_AFTER_CALL] = enabled }
    }

    val showQueueHistoryFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.SHOW_QUEUE_HISTORY] ?: false }

    suspend fun setShowQueueHistory(show: Boolean) {
        dataStore.edit { it[PreferencesKeys.SHOW_QUEUE_HISTORY] = show }
    }

    val playbackQueueSnapshotFlow: Flow<PlaybackQueueSnapshot?> =
        pref { preferences ->
            preferences[PreferencesKeys.PLAYBACK_QUEUE_SNAPSHOT]?.let { raw ->
                runCatching { json.decodeFromString<PlaybackQueueSnapshot>(raw) }.getOrNull()
            }
        }

    suspend fun getPlaybackQueueSnapshotOnce(): PlaybackQueueSnapshot? =
        playbackQueueSnapshotFlow.first()

    suspend fun setPlaybackQueueSnapshot(snapshot: PlaybackQueueSnapshot?) {
        dataStore.edit { preferences ->
            if (snapshot == null || snapshot.items.isEmpty()) {
                preferences.remove(PreferencesKeys.PLAYBACK_QUEUE_SNAPSHOT)
            } else {
                preferences[PreferencesKeys.PLAYBACK_QUEUE_SNAPSHOT] = json.encodeToString(snapshot)
            }
        }
    }

    // ─── Full player loading tweaks ───────────────────────────────────────────

    val showPlayerFileInfoFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FULL_PLAYER_SHOW_FILE_INFO] ?: true }

    suspend fun setShowPlayerFileInfo(show: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_SHOW_FILE_INFO] = show }
    }

    // ─── 播放器界面：倍速按钮显示开关 ──────────────────────────────────────────

    val showPlaybackSpeedButtonFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FULL_PLAYER_SHOW_SPEED_BUTTON] ?: true }

    suspend fun setShowPlaybackSpeedButton(show: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_SHOW_SPEED_BUTTON] = show }
    }

    // ─── 播放器界面：倍速变调开关（开启后音高随倍速自动变调） ────────────────────

    val pitchFollowSpeedFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PLAYER_PITCH_FOLLOW_SPEED] ?: true }

    suspend fun setPitchFollowSpeed(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PLAYER_PITCH_FOLLOW_SPEED] = enabled }
    }

    val fullPlayerLoadingTweaksFlow: Flow<FullPlayerLoadingTweaks> =
        pref { preferences ->
            val delayAlbum = preferences[PreferencesKeys.FULL_PLAYER_DELAY_ALBUM] ?: true
            val delayMetadata = preferences[PreferencesKeys.FULL_PLAYER_DELAY_METADATA] ?: true
            val delayProgress = preferences[PreferencesKeys.FULL_PLAYER_DELAY_PROGRESS] ?: true
            val delayControls = preferences[PreferencesKeys.FULL_PLAYER_DELAY_CONTROLS] ?: true
            FullPlayerLoadingTweaks(
                delayAll = delayAlbum && delayMetadata && delayProgress && delayControls,
                delayAlbumCarousel = delayAlbum,
                delaySongMetadata = delayMetadata,
                delayProgressBar = delayProgress,
                delayControls = delayControls,
                showPlaceholders = preferences[PreferencesKeys.FULL_PLAYER_PLACEHOLDERS] ?: true,
                transparentPlaceholders =
                    preferences[PreferencesKeys.FULL_PLAYER_PLACEHOLDER_TRANSPARENT] ?: false,
                applyPlaceholdersOnClose =
                    preferences[PreferencesKeys.FULL_PLAYER_PLACEHOLDERS_ON_CLOSE] ?: false,
                switchOnDragRelease =
                    preferences[PreferencesKeys.FULL_PLAYER_SWITCH_ON_DRAG_RELEASE] ?: true,
                contentAppearThresholdPercent =
                    preferences[PreferencesKeys.FULL_PLAYER_DELAY_THRESHOLD] ?: 98,
                contentCloseThresholdPercent =
                    preferences[PreferencesKeys.FULL_PLAYER_CLOSE_THRESHOLD] ?: 0
            )
        }

    /** Sets all four delay flags to [enabled] atomically. */
    suspend fun setDelayAllFullPlayerContent(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.FULL_PLAYER_DELAY_ALBUM] = enabled
            preferences[PreferencesKeys.FULL_PLAYER_DELAY_METADATA] = enabled
            preferences[PreferencesKeys.FULL_PLAYER_DELAY_PROGRESS] = enabled
            preferences[PreferencesKeys.FULL_PLAYER_DELAY_CONTROLS] = enabled
        }
    }

    suspend fun setDelayAlbumCarousel(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_DELAY_ALBUM] = enabled }
    }

    suspend fun setDelaySongMetadata(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_DELAY_METADATA] = enabled }
    }

    suspend fun setDelayProgressBar(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_DELAY_PROGRESS] = enabled }
    }

    suspend fun setDelayControls(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_DELAY_CONTROLS] = enabled }
    }

    suspend fun setFullPlayerPlaceholders(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.FULL_PLAYER_PLACEHOLDERS] = enabled
            if (!enabled) preferences[PreferencesKeys.FULL_PLAYER_PLACEHOLDER_TRANSPARENT] = false
        }
    }

    suspend fun setTransparentPlaceholders(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_PLACEHOLDER_TRANSPARENT] = enabled }
    }

    suspend fun setFullPlayerPlaceholdersOnClose(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_PLACEHOLDERS_ON_CLOSE] = enabled }
    }

    suspend fun setFullPlayerSwitchOnDragRelease(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FULL_PLAYER_SWITCH_ON_DRAG_RELEASE] = enabled }
    }

    /** 首页顶部留白高度（dp），默认 64（对应原顶部栏高度，保持默认观感一致）。 */
    val homeTopWhitespaceDp: Flow<Int> =
        pref { it[PreferencesKeys.HOME_TOP_WHITESPACE_DP] ?: 64 }

    suspend fun setHomeTopWhitespaceDp(dp: Int) {
        dataStore.edit { it[PreferencesKeys.HOME_TOP_WHITESPACE_DP] = dp.coerceIn(0, 200) }
    }

    suspend fun setFullPlayerAppearThreshold(thresholdPercent: Int) {
        dataStore.edit {
            it[PreferencesKeys.FULL_PLAYER_DELAY_THRESHOLD] = thresholdPercent.coerceIn(0, 100)
        }
    }

    suspend fun setFullPlayerCloseThreshold(thresholdPercent: Int) {
        dataStore.edit {
            it[PreferencesKeys.FULL_PLAYER_CLOSE_THRESHOLD] = thresholdPercent.coerceIn(0, 100)
        }
    }

    /** Removes the deprecated player sheet V2 preference key. */
    suspend fun clearDeprecatedPlayerSheetPreference() {
        dataStore.edit { it.remove(PreferencesKeys.USE_PLAYER_SHEET_V2) }
    }

    // ─── Tablet player layout ─────────────────────────────────────────────────

    val tabletPlayerLayoutFlow: Flow<TabletPlayerLayout> =
        pref { TabletPlayerLayout.fromStorageKey(it[PreferencesKeys.TABLET_PLAYER_LAYOUT]) }

    suspend fun setTabletPlayerLayout(layout: TabletPlayerLayout) {
        dataStore.edit { it[PreferencesKeys.TABLET_PLAYER_LAYOUT] = layout.storageKey }
    }

    // ─── Full player style ────────────────────────────────────────────────────

    val playerStyleFlow: Flow<PlayerStyle> =
        pref { PlayerStyle.fromStorageKey(it[PreferencesKeys.PLAYER_STYLE]) }

    suspend fun setPlayerStyle(style: PlayerStyle) {
        dataStore.edit { it[PreferencesKeys.PLAYER_STYLE] = style.storageKey }
    }

    // ─── Expressive 图形库 ────────────────────────────────────────────────────
    // MaterialShapes ID 存在 DataStore；非法/旧值在读取时回落到默认形状。

    val expressivePlayerArtShapeFlow: Flow<String> =
        pref { it[PreferencesKeys.EXPRESSIVE_PLAYER_ART_SHAPE] ?: "BUN" }

    val expressivePlayerControlsShapeFlow: Flow<String> =
        pref { it[PreferencesKeys.EXPRESSIVE_PLAYER_CONTROLS_SHAPE] ?: "COOKIE_12" }

    val expressiveMiniPlayerShapeFlow: Flow<String> =
        pref { it[PreferencesKeys.EXPRESSIVE_MINI_PLAYER_SHAPE] ?: "COOKIE_4" }

    suspend fun setExpressivePlayerArtShape(shapeId: String) {
        dataStore.edit { it[PreferencesKeys.EXPRESSIVE_PLAYER_ART_SHAPE] = shapeId }
    }

    suspend fun setExpressivePlayerControlsShape(shapeId: String) {
        dataStore.edit { it[PreferencesKeys.EXPRESSIVE_PLAYER_CONTROLS_SHAPE] = shapeId }
    }

    suspend fun setExpressiveMiniPlayerShape(shapeId: String) {
        dataStore.edit { it[PreferencesKeys.EXPRESSIVE_MINI_PLAYER_SHAPE] = shapeId }
    }

    /** 一次性应用整套图形预设（播放器封面 / 控制按钮 / 迷你播放器封面）。 */
    suspend fun applyExpressiveShapePreset(
        playerArtShape: String,
        playerControlsShape: String,
        miniPlayerShape: String
    ) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.EXPRESSIVE_PLAYER_ART_SHAPE] = playerArtShape
            prefs[PreferencesKeys.EXPRESSIVE_PLAYER_CONTROLS_SHAPE] = playerControlsShape
            prefs[PreferencesKeys.EXPRESSIVE_MINI_PLAYER_SHAPE] = miniPlayerShape
        }
    }

    // ⚡ Apple Music 动态封面（Canvas）：开启后按 歌名+歌手(+专辑) 在线检索动态视频封面；
    //    本地封面方案始终优先 —— 未命中 / 关闭时保持现有静态封面
    val appleCanvasEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.APPLE_CANVAS_ENABLED] ?: true }

    suspend fun setAppleCanvasEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.APPLE_CANVAS_ENABLED] = enabled }
    }

    // ⚡ 控制按钮玻璃模糊背景：中性控件容器改半透明 + 背景模糊（Haze），
    //    播放 / 暂停键仍保留强调色 —— 与任意主题、背景样式自由组合
    val playerGlassControlsFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PLAYER_GLASS_CONTROLS] ?: false }

    suspend fun setPlayerGlassControls(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PLAYER_GLASS_CONTROLS] = enabled }
    }

    // ─── Expressive player options（移植自 Rhythm 的样式专属设置项） ──────────

    val playerAccentBackgroundFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PLAYER_ACCENT_BACKGROUND] ?: false }

    suspend fun setPlayerAccentBackground(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PLAYER_ACCENT_BACKGROUND] = enabled }
    }

    val playerMergeControlsFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PLAYER_MERGE_CONTROLS] ?: false }

    suspend fun setPlayerMergeControls(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PLAYER_MERGE_CONTROLS] = enabled }
    }

    // ─── Transitions ──────────────────────────────────────────────────────────

    val globalTransitionSettingsFlow: Flow<TransitionSettings> =
        pref { preferences ->
            val duration = (preferences[PreferencesKeys.CROSSFADE_DURATION] ?: 2000).coerceIn(1000, 12000)
            val settings = decodeJsonPref(preferences, PreferencesKeys.GLOBAL_TRANSITION_SETTINGS, TransitionSettings())
            settings.copy(durationMs = duration)
        }

    suspend fun saveGlobalTransitionSettings(settings: TransitionSettings) {
        dataStore.edit { it[PreferencesKeys.GLOBAL_TRANSITION_SETTINGS] = json.encodeToString(settings) }
    }

    // ─── Favorites ────────────────────────────────────────────────────────────

    val favoriteSongIdsFlow: Flow<Set<String>> =
        pref { it[PreferencesKeys.FAVORITE_SONG_IDS] ?: emptySet() }

    /**
     * Adds or removes [songId] from favorites depending on [isFavorite].
     * Prefer this over [toggleFavoriteSong] when the desired state is known.
     */
    suspend fun setFavoriteSong(songId: String, isFavorite: Boolean) {
        dataStore.edit { preferences ->
            val current = preferences[PreferencesKeys.FAVORITE_SONG_IDS] ?: emptySet()
            preferences[PreferencesKeys.FAVORITE_SONG_IDS] =
                if (isFavorite) current + songId else current - songId
        }
    }

    /** Toggles [songId] in the favorites set. */
    suspend fun toggleFavoriteSong(songId: String) {
        dataStore.edit { preferences ->
            val current = preferences[PreferencesKeys.FAVORITE_SONG_IDS] ?: emptySet()
            preferences[PreferencesKeys.FAVORITE_SONG_IDS] =
                if (songId in current) current - songId else current + songId
        }
    }

    suspend fun clearFavoriteSongIds() {
        dataStore.edit { it[PreferencesKeys.FAVORITE_SONG_IDS] = emptySet() }
    }

    // ─── Playlists ────────────────────────────────────────────────────────────

    val playlistSongOrderModesFlow: Flow<Map<String, String>> =
        pref { preferences ->
            decodeJsonPref(preferences, PreferencesKeys.PLAYLIST_SONG_ORDER_MODES, emptyMap())
        }

    suspend fun setPlaylistSongOrderMode(playlistId: String, modeValue: String) {
        editJsonMap<String>(PreferencesKeys.PLAYLIST_SONG_ORDER_MODES) { put(playlistId, modeValue) }
    }

    suspend fun setPlaylistSongOrderModes(modes: Map<String, String>) {
        dataStore.edit { preferences ->
            if (modes.isEmpty()) {
                preferences.remove(PreferencesKeys.PLAYLIST_SONG_ORDER_MODES)
            } else {
                preferences[PreferencesKeys.PLAYLIST_SONG_ORDER_MODES] = json.encodeToString(modes)
            }
        }
    }

    suspend fun clearPlaylistSongOrderMode(playlistId: String) {
        editJsonMap<String>(PreferencesKeys.PLAYLIST_SONG_ORDER_MODES) { remove(playlistId) }
    }

    // ─── Album song order modes ─────────────────────────────────────────────

    val albumSongOrderModesFlow: Flow<Map<String, String>> =
        pref { preferences ->
            decodeJsonPref(preferences, PreferencesKeys.ALBUM_SONG_ORDER_MODES, emptyMap())
        }

    suspend fun setAlbumSongOrderMode(albumId: String, modeValue: String) {
        editJsonMap<String>(PreferencesKeys.ALBUM_SONG_ORDER_MODES) { put(albumId, modeValue) }
    }

    suspend fun clearAlbumSongOrderMode(albumId: String) {
        editJsonMap<String>(PreferencesKeys.ALBUM_SONG_ORDER_MODES) { remove(albumId) }
    }

    val albumSongManualOrdersFlow: Flow<Map<String, List<String>>> =
        pref { preferences ->
            decodeJsonPref(preferences, PreferencesKeys.ALBUM_SONG_MANUAL_ORDERS, emptyMap())
        }

    suspend fun setAlbumSongManualOrder(albumId: String, songOrderIds: List<String>) {
        editJsonMap<List<String>>(PreferencesKeys.ALBUM_SONG_MANUAL_ORDERS) { put(albumId, songOrderIds) }
    }

    suspend fun clearAlbumSongManualOrder(albumId: String) {
        editJsonMap<List<String>>(PreferencesKeys.ALBUM_SONG_MANUAL_ORDERS) { remove(albumId) }
    }

    // Legacy DataStore playlist payload kept only for one-time migration and old backup compatibility.
    val legacyUserPlaylistsFlow: Flow<List<Playlist>> =
        pref { preferences ->
            decodeJsonPref(preferences, PreferencesKeys.USER_PLAYLISTS, emptyList())
        }

    suspend fun getLegacyUserPlaylistsOnce(): List<Playlist> = legacyUserPlaylistsFlow.first()

    suspend fun clearLegacyUserPlaylists() {
        dataStore.edit { it.remove(PreferencesKeys.USER_PLAYLISTS) }
    }

    // ─── Directories ──────────────────────────────────────────────────────────

    val allowedDirectoriesFlow: Flow<Set<String>> =
        pref { it[PreferencesKeys.ALLOWED_DIRECTORIES] ?: emptySet() }.distinctUntilChanged()

    val blockedDirectoriesFlow: Flow<Set<String>> =
        pref { it[PreferencesKeys.BLOCKED_DIRECTORIES] ?: emptySet() }.distinctUntilChanged()

    suspend fun updateAllowedDirectories(allowedPaths: Set<String>) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.ALLOWED_DIRECTORIES] = allowedPaths
            preferences[PreferencesKeys.LAST_SYNC_TIMESTAMP] = 0L
            preferences[PreferencesKeys.DIRECTORY_RULES_VERSION] =
                incrementWrapped(preferences[PreferencesKeys.DIRECTORY_RULES_VERSION])
        }
    }

    suspend fun updateDirectorySelections(allowedPaths: Set<String>, blockedPaths: Set<String>) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.ALLOWED_DIRECTORIES] = allowedPaths
            preferences[PreferencesKeys.BLOCKED_DIRECTORIES] = blockedPaths
            preferences[PreferencesKeys.LAST_SYNC_TIMESTAMP] = 0L
            preferences[PreferencesKeys.DIRECTORY_RULES_VERSION] =
                incrementWrapped(preferences[PreferencesKeys.DIRECTORY_RULES_VERSION])
        }
    }

    // ─── Library sync ─────────────────────────────────────────────────────────

    val lastSyncTimestampFlow: Flow<Long> =
        pref { it[PreferencesKeys.LAST_SYNC_TIMESTAMP] ?: 0L }

    val directoryRulesVersionFlow: Flow<Int> =
        pref { it[PreferencesKeys.DIRECTORY_RULES_VERSION] ?: 0 }

    val lastAppliedDirectoryRulesVersionFlow: Flow<Int> =
        pref { it[PreferencesKeys.LAST_APPLIED_DIRECTORY_RULES_VERSION] ?: 0 }

    suspend fun getLastSyncTimestamp(): Long = lastSyncTimestampFlow.first()
    suspend fun getDirectoryRulesVersion(): Int = directoryRulesVersionFlow.first()
    suspend fun getLastAppliedDirectoryRulesVersion(): Int =
        lastAppliedDirectoryRulesVersionFlow.first()

    suspend fun setLastSyncTimestamp(timestamp: Long) {
        dataStore.edit { it[PreferencesKeys.LAST_SYNC_TIMESTAMP] = timestamp }
    }

suspend fun markDirectoryRulesVersionApplied(version: Int) {
        dataStore.edit { it[PreferencesKeys.LAST_APPLIED_DIRECTORY_RULES_VERSION] = version }
    }

    val dailyMixSongIdsFlow: Flow<List<String>> =
            dataStore.data.map { preferences ->
                val jsonString = preferences[PreferencesKeys.DAILY_MIX_SONG_IDS]
                if (jsonString != null) {
                    try {
                        json.decodeFromString<List<String>>(jsonString)
                    } catch (e: Exception) {
                        emptyList()
                    }
                } else {
                    emptyList()
                }
            }

    suspend fun saveDailyMixSongIds(songIds: List<String>) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.DAILY_MIX_SONG_IDS] = json.encodeToString(songIds)
        }
    }

    val yourMixSongIdsFlow: Flow<List<String>> =
            dataStore.data.map { preferences ->
                val jsonString = preferences[PreferencesKeys.YOUR_MIX_SONG_IDS]
                if (jsonString != null) {
                    try {
                        json.decodeFromString<List<String>>(jsonString)
                    } catch (e: Exception) {
                        emptyList()
                    }
                } else {
                    emptyList()
                }
            }

    suspend fun saveYourMixSongIds(songIds: List<String>) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.YOUR_MIX_SONG_IDS] = json.encodeToString(songIds)
        }
    }

    val isGenreGridViewFlow: Flow<Boolean> =
        dataStore.data.map { preferences ->
            preferences[PreferencesKeys.IS_GENRE_GRID_VIEW] ?: true
        }

    suspend fun setGenreGridView(isGrid: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_GENRE_GRID_VIEW] = isGrid
        }
    }

    val isAlbumsListViewFlow: Flow<Boolean> =
        dataStore.data.map { preferences ->
            preferences[PreferencesKeys.IS_ALBUMS_LIST_VIEW] ?: false
        }

    suspend fun setAlbumsListView(isList: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_ALBUMS_LIST_VIEW] = isList
        }
    }

    val lastDailyMixUpdateFlow: Flow<Long> =
            dataStore.data.map { preferences ->
                preferences[PreferencesKeys.LAST_DAILY_MIX_UPDATE] ?: 0L
            }

    suspend fun saveLastDailyMixUpdateTimestamp(timestamp: Long) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.LAST_DAILY_MIX_UPDATE] = timestamp
        }
    }

    val minSongDurationFlow: Flow<Int> =
        dataStore.data.map { preferences ->
            (preferences[PreferencesKeys.MIN_SONG_DURATION] ?: 10000).coerceIn(0, 120000)
        }

    suspend fun setMinSongDuration(durationMs: Int) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.MIN_SONG_DURATION] = durationMs.coerceIn(0, 120000)
        }
    }

    suspend fun getMinSongDuration(): Int {
        return minSongDurationFlow.first()
    }

    val minTracksPerAlbumFlow: Flow<Int> =
        dataStore.data.map { preferences ->
            preferences[PreferencesKeys.MIN_TRACKS_PER_ALBUM] ?: 1
        }

    suspend fun setMinTracksPerAlbum(minTracks: Int) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.MIN_TRACKS_PER_ALBUM] = minTracks
        }
    }

    val replayGainEnabledFlow: Flow<Boolean> =
        dataStore.data.map { preferences ->
            preferences[PreferencesKeys.REPLAYGAIN_ENABLED] ?: false
        }

    val replayGainUseAlbumGainFlow: Flow<Boolean> =
        dataStore.data.map { preferences ->
            preferences[PreferencesKeys.REPLAYGAIN_USE_ALBUM_GAIN] ?: false
        }

    suspend fun setReplayGainEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.REPLAYGAIN_ENABLED] = enabled
        }
    }

    suspend fun setReplayGainUseAlbumGain(useAlbumGain: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.REPLAYGAIN_USE_ALBUM_GAIN] = useAlbumGain
        }
    }

    val showScrollbarFlow: Flow<Boolean> =
        dataStore.data.map { preferences ->
            preferences[PreferencesKeys.SHOW_SCROLLBAR] ?: true
        }

    suspend fun setShowScrollbar(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_SCROLLBAR] = enabled
        }
    }

    val showLyricsTrackInfoFlow: Flow<Boolean> =
        dataStore.data.map { preferences ->
            preferences[PreferencesKeys.SHOW_LYRICS_TRACK_INFO] ?: true
        }

    suspend fun setShowLyricsTrackInfo(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_LYRICS_TRACK_INFO] = enabled
        }
    }

    // ─── Sort options ─────────────────────────────────────────────────────────

    val songsSortOptionFlow: Flow<String> =
        pref { SortOption.fromStorageKey(it[PreferencesKeys.SONGS_SORT_OPTION], SortOption.SONGS, SortOption.SongTitleAZ).storageKey }

    val albumsSortOptionFlow: Flow<String> =
        pref { SortOption.fromStorageKey(it[PreferencesKeys.ALBUMS_SORT_OPTION], SortOption.ALBUMS, SortOption.AlbumTitleAZ).storageKey }

    val artistsSortOptionFlow: Flow<String> =
        pref { SortOption.fromStorageKey(it[PreferencesKeys.ARTISTS_SORT_OPTION], SortOption.ARTISTS, SortOption.ArtistNameAZ).storageKey }

    val playlistsSortOptionFlow: Flow<String> =
        pref { SortOption.fromStorageKey(it[PreferencesKeys.PLAYLISTS_SORT_OPTION], SortOption.PLAYLISTS, SortOption.PlaylistNameAZ).storageKey }

    val foldersSortOptionFlow: Flow<String> =
        pref { SortOption.fromStorageKey(it[PreferencesKeys.FOLDERS_SORT_OPTION], SortOption.FOLDERS, SortOption.FolderNameAZ).storageKey }

    val likedSongsSortOptionFlow: Flow<String> =
        pref { SortOption.fromStorageKey(it[PreferencesKeys.LIKED_SONGS_SORT_OPTION], SortOption.LIKED, SortOption.LikedSongDateLiked).storageKey }

    suspend fun setSongsSortOption(optionKey: String) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.SONGS_SORT_OPTION] = optionKey
            preferences[PreferencesKeys.SONGS_SORT_OPTION_MIGRATED] = true
        }
    }

    suspend fun setAlbumsSortOption(optionKey: String) {
        dataStore.edit { it[PreferencesKeys.ALBUMS_SORT_OPTION] = optionKey }
    }

    suspend fun setArtistsSortOption(optionKey: String) {
        dataStore.edit { it[PreferencesKeys.ARTISTS_SORT_OPTION] = optionKey }
    }

    suspend fun setPlaylistsSortOption(optionKey: String) {
        dataStore.edit { it[PreferencesKeys.PLAYLISTS_SORT_OPTION] = optionKey }
    }

    suspend fun setFoldersSortOption(optionKey: String) {
        dataStore.edit { it[PreferencesKeys.FOLDERS_SORT_OPTION] = optionKey }
    }

    suspend fun setLikedSongsSortOption(optionKey: String) {
        dataStore.edit { it[PreferencesKeys.LIKED_SONGS_SORT_OPTION] = optionKey }
    }

    // ─── Library manual order (custom sort) ───────────────────────────────────

    private fun manualOrderKey(listType: LibraryManualOrderType): Preferences.Key<String> =
        when (listType) {
            LibraryManualOrderType.SONGS -> PreferencesKeys.SONGS_MANUAL_ORDER
            LibraryManualOrderType.ALBUMS -> PreferencesKeys.ALBUMS_MANUAL_ORDER
            LibraryManualOrderType.ARTISTS -> PreferencesKeys.ARTISTS_MANUAL_ORDER
            LibraryManualOrderType.PLAYLISTS -> PreferencesKeys.PLAYLISTS_MANUAL_ORDER
            LibraryManualOrderType.FOLDERS -> PreferencesKeys.FOLDERS_MANUAL_ORDER
            LibraryManualOrderType.LIKED_SONGS -> PreferencesKeys.LIKED_SONGS_MANUAL_ORDER
        }

    fun libraryManualOrderFlow(listType: LibraryManualOrderType): Flow<List<String>> =
        pref { preferences ->
            decodeJsonPref(preferences, manualOrderKey(listType), emptyList())
        }

    suspend fun setLibraryManualOrder(listType: LibraryManualOrderType, order: List<String>) {
        dataStore.edit { preferences ->
            preferences[manualOrderKey(listType)] = json.encodeToString(order)
        }
    }

    suspend fun clearLibraryManualOrder(listType: LibraryManualOrderType) {
        dataStore.edit { preferences ->
            preferences.remove(manualOrderKey(listType))
        }
    }

    suspend fun ensureLibrarySortDefaults() {
        dataStore.edit { preferences ->
            val songsMigrated = preferences[PreferencesKeys.SONGS_SORT_OPTION_MIGRATED] ?: false
            val rawSongSort = preferences[PreferencesKeys.SONGS_SORT_OPTION]
            val shouldForceSongDefault = !songsMigrated &&
                (rawSongSort.isNullOrBlank() ||
                    rawSongSort == SortOption.SongTitleZA.storageKey ||
                    rawSongSort == SortOption.SongTitleZA.displayName)

            preferences[PreferencesKeys.SONGS_SORT_OPTION] =
                if (shouldForceSongDefault) SortOption.SongTitleAZ.storageKey
                else SortOption.fromStorageKey(rawSongSort, SortOption.SONGS, SortOption.SongTitleAZ).storageKey

            if (!songsMigrated) preferences[PreferencesKeys.SONGS_SORT_OPTION_MIGRATED] = true

            migrateSortPreference(preferences, PreferencesKeys.SONGS_SORT_OPTION, SortOption.SONGS, SortOption.SongTitleAZ)
            migrateSortPreference(preferences, PreferencesKeys.ALBUMS_SORT_OPTION, SortOption.ALBUMS, SortOption.AlbumTitleAZ)
            migrateSortPreference(preferences, PreferencesKeys.ARTISTS_SORT_OPTION, SortOption.ARTISTS, SortOption.ArtistNameAZ)
            migrateSortPreference(preferences, PreferencesKeys.PLAYLISTS_SORT_OPTION, SortOption.PLAYLISTS, SortOption.PlaylistNameAZ)
            migrateSortPreference(preferences, PreferencesKeys.FOLDERS_SORT_OPTION, SortOption.FOLDERS, SortOption.FolderNameAZ)
            migrateSortPreference(preferences, PreferencesKeys.LIKED_SONGS_SORT_OPTION, SortOption.LIKED, SortOption.LikedSongDateLiked)
        }
    }

    private fun migrateSortPreference(
        preferences: MutablePreferences,
        key: Preferences.Key<String>,
        allowed: Collection<SortOption>,
        fallback: SortOption
    ) {
        val resolved = SortOption.fromStorageKey(preferences[key], allowed, fallback)
        if (preferences[key] != resolved.storageKey) preferences[key] = resolved.storageKey
    }

    // ─── Library UI state ─────────────────────────────────────────────────────

    val lastLibraryTabIndexFlow: Flow<Int> =
        pref { it[PreferencesKeys.LAST_LIBRARY_TAB_INDEX] ?: 0 }

    suspend fun saveLastLibraryTabIndex(tabIndex: Int) {
        dataStore.edit { it[PreferencesKeys.LAST_LIBRARY_TAB_INDEX] = tabIndex }
    }

    val lastStorageFilterFlow: Flow<StorageFilter> =
        pref { preferences ->
            when (preferences[PreferencesKeys.LAST_STORAGE_FILTER]) {
                "ONLINE"  -> StorageFilter.ONLINE
                "OFFLINE" -> StorageFilter.OFFLINE
                else      -> StorageFilter.ALL
            }
        }

    suspend fun saveLastStorageFilter(filter: StorageFilter) {
        dataStore.edit { it[PreferencesKeys.LAST_STORAGE_FILTER] = filter.name }
    }

    val mockGenresEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.MOCK_GENRES_ENABLED] ?: false }

    suspend fun setMockGenresEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.MOCK_GENRES_ENABLED] = enabled }
    }

    val libraryTabsOrderFlow: Flow<String?> =
        pref { it[PreferencesKeys.LIBRARY_TABS_ORDER] }

    suspend fun saveLibraryTabsOrder(order: String) {
        dataStore.edit { it[PreferencesKeys.LIBRARY_TABS_ORDER] = order }
    }

    suspend fun resetLibraryTabsOrder() {
        dataStore.edit { it.remove(PreferencesKeys.LIBRARY_TABS_ORDER) }
    }

    suspend fun migrateTabOrder() {
        dataStore.edit { preferences ->
            val orderJson = preferences[PreferencesKeys.LIBRARY_TABS_ORDER] ?: return@edit
            val order = runCatching {
                json.decodeFromString<MutableList<String>>(orderJson)
            }.getOrNull() ?: return@edit  // Abort on malformed data; don't overwrite user data.

            if ("FOLDERS" !in order) {
                val insertAfter = order.indexOf("LIKED").takeIf { it != -1 } ?: order.lastIndex
                order.add(insertAfter + 1, "FOLDERS")
                preferences[PreferencesKeys.LIBRARY_TABS_ORDER] = json.encodeToString(order)
            }
        }
    }

    val isFolderFilterActiveFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.IS_FOLDER_FILTER_ACTIVE] ?: false }

    suspend fun setFolderFilterActive(isActive: Boolean) {
        dataStore.edit { it[PreferencesKeys.IS_FOLDER_FILTER_ACTIVE] = isActive }
    }

    val isFoldersPlaylistViewFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.IS_FOLDERS_PLAYLIST_VIEW] ?: false }

    suspend fun setFoldersPlaylistView(isPlaylistView: Boolean) {
        dataStore.edit { it[PreferencesKeys.IS_FOLDERS_PLAYLIST_VIEW] = isPlaylistView }
    }

    val showTelegramCloudPlaylistsFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.SHOW_TELEGRAM_CLOUD_PLAYLISTS] ?: true }

    suspend fun setShowTelegramCloudPlaylists(show: Boolean) {
        dataStore.edit { it[PreferencesKeys.SHOW_TELEGRAM_CLOUD_PLAYLISTS] = show }
    }

    val hideLocalMediaFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.HIDE_LOCAL_MEDIA] ?: false }.distinctUntilChanged()

    suspend fun setHideLocalMedia(hide: Boolean) {
        dataStore.edit { it[PreferencesKeys.HIDE_LOCAL_MEDIA] = hide }
    }

    val telegramTopicDisplayModeFlow: Flow<TelegramTopicDisplayMode> =
        pref { TelegramTopicDisplayMode.fromStorageKey(it[PreferencesKeys.TELEGRAM_TOPIC_DISPLAY_MODE]) }

    suspend fun setTelegramTopicDisplayMode(mode: TelegramTopicDisplayMode) {
        dataStore.edit { it[PreferencesKeys.TELEGRAM_TOPIC_DISPLAY_MODE] = mode.storageKey }
    }

    val foldersSourceFlow: Flow<FolderSource> =
        pref { FolderSource.fromStorageKey(it[PreferencesKeys.FOLDERS_SOURCE]) }

    suspend fun setFoldersSource(source: FolderSource) {
        dataStore.edit { it[PreferencesKeys.FOLDERS_SOURCE] = source.storageKey }
    }

    val folderBackGestureNavigationFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FOLDER_BACK_GESTURE_NAVIGATION] ?: true }

    suspend fun setFolderBackGestureNavigation(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FOLDER_BACK_GESTURE_NAVIGATION] = enabled }
    }

    // ─── Navigation bar ───────────────────────────────────────────────────────

    val navBarCornerRadiusFlow: Flow<Int> =
        pref { sanitizeNavBarCornerRadius(it[PreferencesKeys.NAV_BAR_CORNER_RADIUS] ?: 32) }

    suspend fun setNavBarCornerRadius(radius: Int) {
        dataStore.edit { it[PreferencesKeys.NAV_BAR_CORNER_RADIUS] = sanitizeNavBarCornerRadius(radius) }
    }

    val navBarStyleFlow: Flow<String> =
        pref { it[PreferencesKeys.NAV_BAR_STYLE] ?: NavBarStyle.DEFAULT }

    suspend fun setNavBarStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.NAV_BAR_STYLE] = style }
    }

    val navRailStyleFlow: Flow<String> =
        pref { it[PreferencesKeys.NAV_RAIL_STYLE] ?: NavRailStyle.FLOATING }

    suspend fun setNavRailStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.NAV_RAIL_STYLE] = style }
    }

    val navBarCompactModeFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.NAV_BAR_COMPACT_MODE] ?: false }

    suspend fun setNavBarCompactMode(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.NAV_BAR_COMPACT_MODE] = enabled }
    }

    val libraryNavigationModeFlow: Flow<String> =
        pref { it[PreferencesKeys.LIBRARY_NAVIGATION_MODE] ?: LibraryNavigationMode.TAB_ROW }

    suspend fun setLibraryNavigationMode(mode: String) {
        dataStore.edit { it[PreferencesKeys.LIBRARY_NAVIGATION_MODE] = mode }
    }

    /**
     * 播放器封面轮播样式：封面预览功能已移除，固定使用旧版单张封面。
     */
    val carouselStyleFlow: Flow<String> =
        pref { CarouselStyle.NO_PEEK }

    suspend fun setCarouselStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.CAROUSEL_STYLE] = style }
    }

    // ─── 主页顶部样式：拼贴墙（默认）/ 精选轮播（参照 Rhythm Featured）──────────

    val homeTopStyleFlow: Flow<String> =
        pref { it[PreferencesKeys.HOME_TOP_STYLE] ?: HOME_TOP_STYLE_COLLAGE }

    suspend fun setHomeTopStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.HOME_TOP_STYLE] = style }
    }

    // ─── 播放器封面样式：默认（多浏览封面轮播）/ 精选轮播卡片 ──────────────────

    val playerCoverStyleFlow: Flow<String> =
        pref { it[PreferencesKeys.PLAYER_COVER_STYLE] ?: PLAYER_COVER_STYLE_DEFAULT }

    suspend fun setPlayerCoverStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.PLAYER_COVER_STYLE] = style }
    }

    // 默认值与 PlayerProgressStyle/WAVY、PlayerThumbStyle/DEFAULT 保持一致
    val playerProgressStyleFlow: Flow<String> =
        pref { it[PreferencesKeys.PLAYER_PROGRESS_STYLE] ?: "WAVY" }

    suspend fun setPlayerProgressStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.PLAYER_PROGRESS_STYLE] = style }
    }

    val playerProgressThumbStyleFlow: Flow<String> =
        pref { it[PreferencesKeys.PLAYER_PROGRESS_THUMB_STYLE] ?: "DEFAULT" }

    suspend fun setPlayerProgressThumbStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.PLAYER_PROGRESS_THUMB_STYLE] = style }
    }

    val playerProgressThumbRotateFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PLAYER_PROGRESS_THUMB_ROTATE] ?: false }

    suspend fun setPlayerProgressThumbRotate(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PLAYER_PROGRESS_THUMB_ROTATE] = enabled }
    }

    /**
     * 原子保存整组进度条外观，避免真实播放器短暂读到“新轨道 + 旧滑块”的混合状态。
     */
    suspend fun setPlayerProgressPreferences(style: String, thumbStyle: String, rotateThumb: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.PLAYER_PROGRESS_STYLE] = style
            preferences[PreferencesKeys.PLAYER_PROGRESS_THUMB_STYLE] = thumbStyle
            preferences[PreferencesKeys.PLAYER_PROGRESS_THUMB_ROTATE] = rotateThumb
        }
    }

    val launchTabFlow: Flow<String> =
        pref { it[PreferencesKeys.LAUNCH_TAB] ?: LaunchTab.HOME }

    suspend fun setLaunchTab(tab: String) {
        dataStore.edit { it[PreferencesKeys.LAUNCH_TAB] = tab }
    }

    val useSmoothCornersFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.USE_SMOOTH_CORNERS] ?: false }

    suspend fun setUseSmoothCorners(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.USE_SMOOTH_CORNERS] = enabled }
    }

    // ─── Multi-artist settings ────────────────────────────────────────────────

    val artistDelimitersFlow: Flow<List<String>> =
        pref { decodeJsonPref(it, PreferencesKeys.ARTIST_DELIMITERS, DEFAULT_ARTIST_DELIMITERS) }

    suspend fun setArtistDelimiters(delimiters: List<String>) {
        if (delimiters.isEmpty()) return
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.ARTIST_DELIMITERS] = json.encodeToString(delimiters)
            preferences[PreferencesKeys.ARTIST_SETTINGS_RESCAN_REQUIRED] = true
        }
    }

    suspend fun resetArtistDelimitersToDefault() = setArtistDelimiters(DEFAULT_ARTIST_DELIMITERS)

    val artistWordDelimitersFlow: Flow<List<String>> =
        pref { decodeJsonPref(it, PreferencesKeys.ARTIST_WORD_DELIMITERS, DEFAULT_ARTIST_WORD_DELIMITERS) }

    suspend fun setArtistWordDelimiters(delimiters: List<String>) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.ARTIST_WORD_DELIMITERS] = json.encodeToString(delimiters)
            preferences[PreferencesKeys.ARTIST_SETTINGS_RESCAN_REQUIRED] = true
        }
    }

    suspend fun resetArtistWordDelimitersToDefault() = setArtistWordDelimiters(DEFAULT_ARTIST_WORD_DELIMITERS)

    // ⚡ 歌手拆分白名单：名单内的歌手名在拆分时整体保留，不会被分隔符误拆
    //    （例如 "AC/DC"、"Tones & I" 这类自带分隔符的歌手名）。
    val artistSplitWhitelistFlow: Flow<List<String>> =
        pref { decodeJsonPref(it, PreferencesKeys.ARTIST_SPLIT_WHITELIST, DEFAULT_ARTIST_SPLIT_WHITELIST) }

    suspend fun setArtistSplitWhitelist(names: List<String>) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.ARTIST_SPLIT_WHITELIST] = json.encodeToString(names)
            preferences[PreferencesKeys.ARTIST_SETTINGS_RESCAN_REQUIRED] = true
        }
    }

    suspend fun addArtistSplitWhitelist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val current = artistSplitWhitelistFlow.first()
        if (current.any { it.equals(trimmed, ignoreCase = true) }) return
        setArtistSplitWhitelist(current + trimmed)
    }

    suspend fun removeArtistSplitWhitelist(name: String) {
        val current = artistSplitWhitelistFlow.first()
        setArtistSplitWhitelist(current.filterNot { it.equals(name, ignoreCase = true) })
    }

    val extractArtistsFromTitleFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.EXTRACT_ARTISTS_FROM_TITLE] ?: true }

    suspend fun setExtractArtistsFromTitle(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXTRACT_ARTISTS_FROM_TITLE] = enabled
            preferences[PreferencesKeys.ARTIST_SETTINGS_RESCAN_REQUIRED] = true
        }
    }

    val groupByAlbumArtistFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.GROUP_BY_ALBUM_ARTIST] ?: false }

    suspend fun setGroupByAlbumArtist(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.GROUP_BY_ALBUM_ARTIST] = enabled
            preferences[PreferencesKeys.ARTIST_SETTINGS_RESCAN_REQUIRED] = true
        }
    }

    val artistSettingsRescanRequiredFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.ARTIST_SETTINGS_RESCAN_REQUIRED] ?: false }

    suspend fun clearArtistSettingsRescanRequired() {
        dataStore.edit { it[PreferencesKeys.ARTIST_SETTINGS_RESCAN_REQUIRED] = false }
    }

    // ─── Lyrics ───────────────────────────────────────────────────────────────

    /**
     * Per-song lyrics sync offsets in milliseconds, stored as a JSON map.
     * Positive = lyrics appear later; negative = lyrics appear earlier.
     */
    private val lyricsSyncOffsetsFlow: Flow<Map<String, Int>> =
        pref { decodeJsonPref(it, PreferencesKeys.LYRICS_SYNC_OFFSETS, emptyMap()) }

    fun getLyricsSyncOffsetFlow(songId: String): Flow<Int> =
        lyricsSyncOffsetsFlow.map { it[songId] ?: 0 }

    suspend fun getLyricsSyncOffset(songId: String): Int =
        getLyricsSyncOffsetFlow(songId).first()

    suspend fun setLyricsSyncOffset(songId: String, offsetMs: Int) {
        editJsonMap<Int>(PreferencesKeys.LYRICS_SYNC_OFFSETS) {
            if (offsetMs == 0) remove(songId) else put(songId, offsetMs)
        }
    }

    val lyricsSourcePreferenceFlow: Flow<LyricsSourcePreference> =
        pref { LyricsSourcePreference.fromName(it[PreferencesKeys.LYRICS_SOURCE_PREFERENCE]) }

    suspend fun setLyricsSourcePreference(preference: LyricsSourcePreference) {
        dataStore.edit { it[PreferencesKeys.LYRICS_SOURCE_PREFERENCE] = preference.name }
    }

    val lyricsFontSizeFlow: Flow<String> =
        pref { it[PreferencesKeys.LYRICS_FONT_SIZE] ?: "DEFAULT" }

    suspend fun setLyricsFontSize(size: String) {
        dataStore.edit { it[PreferencesKeys.LYRICS_FONT_SIZE] = size }
    }

    val lyricsFontFamilyFlow: Flow<String> =
        pref { it[PreferencesKeys.LYRICS_FONT_FAMILY] ?: "DEFAULT" }

    suspend fun setLyricsFontFamily(family: String) {
        dataStore.edit { it[PreferencesKeys.LYRICS_FONT_FAMILY] = family }
    }

    val autoScanLrcFilesFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.AUTO_SCAN_LRC_FILES] ?: false }

    suspend fun setAutoScanLrcFiles(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.AUTO_SCAN_LRC_FILES] = enabled }
    }

    /** 启动动画样式（EMERGE / SCALE / NONE） */
    val startupAnimationStyleFlow: Flow<String> =
        pref { it[PreferencesKeys.STARTUP_ANIMATION_STYLE] ?: StartupAnimationStyle.DEFAULT.name }

    suspend fun setStartupAnimationStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.STARTUP_ANIMATION_STYLE] = style }
    }

    /** 迷你播放条样式（CLASSIC / RHYTHM） */
    val miniPlayerStyleFlow: Flow<String> =
        pref { it[PreferencesKeys.MINI_PLAYER_STYLE] ?: MiniPlayerStyle.CLASSIC.name }

    suspend fun setMiniPlayerStyle(style: String) {
        dataStore.edit { it[PreferencesKeys.MINI_PLAYER_STYLE] = style }
    }

    /** 滚动时隐藏底部 chrome（底栏移出屏幕 + mini player 下移），默认开启 */
    val scrollHideChromeFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.SCROLL_HIDE_CHROME] ?: true }

    suspend fun setScrollHideChrome(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.SCROLL_HIDE_CHROME] = enabled }
    }

    /**
     * 迷你播放条圆角（dp）。
     * ⚡ 独立于导航栏圆角：此前迷你条错误地复用了“导航栏圆角”设置，
     *    调整导航栏圆角会连带改变迷你条形状。
     */
    val miniPlayerCornerRadiusFlow: Flow<Int> =
        pref { it[PreferencesKeys.MINI_PLAYER_CORNER_RADIUS] ?: DEFAULT_MINI_PLAYER_CORNER_RADIUS }

    suspend fun setMiniPlayerCornerRadius(radiusDp: Int) {
        dataStore.edit {
            it[PreferencesKeys.MINI_PLAYER_CORNER_RADIUS] =
                radiusDp.coerceIn(MIN_MINI_PLAYER_CORNER_RADIUS, MAX_MINI_PLAYER_CORNER_RADIUS)
        }
    }

    val immersiveLyricsEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.IMMERSIVE_LYRICS_ENABLED] ?: false }

    suspend fun setImmersiveLyricsEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.IMMERSIVE_LYRICS_ENABLED] = enabled }
    }

    val immersiveLyricsTimeoutFlow: Flow<Long> =
        pref { it[PreferencesKeys.IMMERSIVE_LYRICS_TIMEOUT] ?: 4000L }

    suspend fun setImmersiveLyricsTimeout(timeout: Long) {
        dataStore.edit { it[PreferencesKeys.IMMERSIVE_LYRICS_TIMEOUT] = timeout }
    }

    /**
     * 歌词界面自动沉浸后**不**放大歌词字体。
     * 默认 false = 保持现状（沉浸时字号动画放大到 1.25 倍）；
     * 置 true 后沉浸只隐藏控件，字号保持用户所选档位不变。
     */
    val immersiveLyricsKeepFontSizeFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.IMMERSIVE_LYRICS_KEEP_FONT_SIZE] ?: false }

    suspend fun setImmersiveLyricsKeepFontSize(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.IMMERSIVE_LYRICS_KEEP_FONT_SIZE] = enabled }
    }

    val useAnimatedLyricsFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.USE_ANIMATED_LYRICS] ?: true }

    suspend fun setUseAnimatedLyrics(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.USE_ANIMATED_LYRICS] = enabled }
    }

    val animatedLyricsBlurEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.ANIMATED_LYRICS_BLUR_ENABLED] ?: true }

    suspend fun setAnimatedLyricsBlurEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.ANIMATED_LYRICS_BLUR_ENABLED] = enabled }
    }

    /* -------------------------------------------------------------------------- */
    /*                                 悬浮歌词（桌面歌词）                          */
    /* -------------------------------------------------------------------------- */

    val floatingLyricsEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FLOATING_LYRICS_ENABLED] ?: false }

    suspend fun setFloatingLyricsEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FLOATING_LYRICS_ENABLED] = enabled }
    }

    val floatingLyricsLineModeFlow: Flow<String> =
        pref { it[PreferencesKeys.FLOATING_LYRICS_LINE_MODE] ?: FLOATING_LYRICS_LINE_MODE_DOUBLE }

    suspend fun setFloatingLyricsLineMode(mode: String) {
        val safe = mode.takeIf { it in FLOATING_LYRICS_LINE_MODES } ?: FLOATING_LYRICS_LINE_MODE_DOUBLE
        dataStore.edit { it[PreferencesKeys.FLOATING_LYRICS_LINE_MODE] = safe }
    }

    val floatingLyricsLockedFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FLOATING_LYRICS_LOCKED] ?: false }

    suspend fun setFloatingLyricsLocked(locked: Boolean) {
        dataStore.edit { it[PreferencesKeys.FLOATING_LYRICS_LOCKED] = locked }
    }

    val floatingLyricsEdgeSnapFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FLOATING_LYRICS_EDGE_SNAP] ?: true }

    suspend fun setFloatingLyricsEdgeSnap(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FLOATING_LYRICS_EDGE_SNAP] = enabled }
    }

    /** 悬浮歌词「展开/收起」「整体大小变化」是否走过渡动画；关掉就是硬切。 */
    val floatingLyricsAnimationsFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FLOATING_LYRICS_ANIMATIONS] ?: true }

    suspend fun setFloatingLyricsAnimations(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FLOATING_LYRICS_ANIMATIONS] = enabled }
    }

    /** 悬浮窗坐标：未设置过时返回 [FLOATING_LYRICS_POS_UNSET]，由显示侧给默认位置。 */
    val floatingLyricsPositionFlow: Flow<Pair<Int, Int>> = pref {
        val x = it[PreferencesKeys.FLOATING_LYRICS_POS_X] ?: FLOATING_LYRICS_POS_UNSET
        val y = it[PreferencesKeys.FLOATING_LYRICS_POS_Y] ?: FLOATING_LYRICS_POS_UNSET
        x to y
    }

    suspend fun setFloatingLyricsPosition(x: Int, y: Int) {
        dataStore.edit {
            it[PreferencesKeys.FLOATING_LYRICS_POS_X] = x
            it[PreferencesKeys.FLOATING_LYRICS_POS_Y] = y
        }
    }

    /** 悬浮歌词整体大小（百分比）：字号、间距、控制条按钮、贴边箭头一起缩放。 */
    val floatingLyricsScaleFlow: Flow<Int> = pref {
        (it[PreferencesKeys.FLOATING_LYRICS_SCALE] ?: FLOATING_LYRICS_SCALE_DEFAULT)
            .coerceIn(FLOATING_LYRICS_SCALE_MIN, FLOATING_LYRICS_SCALE_MAX)
    }

    suspend fun setFloatingLyricsScale(percent: Int) {
        dataStore.edit {
            it[PreferencesKeys.FLOATING_LYRICS_SCALE] =
                percent.coerceIn(FLOATING_LYRICS_SCALE_MIN, FLOATING_LYRICS_SCALE_MAX)
        }
    }

    /** 悬浮歌词背景不透明度（百分比）：0 = 完全透明只留文字。 */
    val floatingLyricsBackgroundAlphaFlow: Flow<Int> = pref {
        (it[PreferencesKeys.FLOATING_LYRICS_BACKGROUND_ALPHA] ?: FLOATING_LYRICS_BG_ALPHA_DEFAULT)
            .coerceIn(0, 100)
    }

    suspend fun setFloatingLyricsBackgroundAlpha(percent: Int) {
        dataStore.edit {
            it[PreferencesKeys.FLOATING_LYRICS_BACKGROUND_ALPHA] = percent.coerceIn(0, 100)
        }
    }

    /** 歌词模糊强度：倍数，1.0 为基准（与设置页滑块 0.1~2.0 的中间值对齐）。 */
    val animatedLyricsBlurStrengthFlow: Flow<Float> =
        pref { it[PreferencesKeys.ANIMATED_LYRICS_BLUR_STRENGTH] ?: 1.0f }

    suspend fun setAnimatedLyricsBlurStrength(strength: Float) {
        dataStore.edit { it[PreferencesKeys.ANIMATED_LYRICS_BLUR_STRENGTH] = strength }
    }

    // 绚丽背景在 Android 11+（SDK>=30）硬件模糊更稳定；安卓10及以下(SDK<=29)软件模糊
    // 效果一般。低版本不再硬性禁用，但默认关闭（需用户在设置中手动开启）。
    private val vibrantBackgroundRecommended: Boolean =
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R

    /** 低版本默认关闭，高版本默认开启 */
    private fun vibrantBackgroundDefault(): Boolean = vibrantBackgroundRecommended

    /**
     * 背景样式（三选一）。旧键（布尔开关）存在、新键不存在时按「开=绚丽 / 关=纯色」迁移；
     * 都没有时跟随 [vibrantBackgroundDefault]（低版本默认纯色，高版本默认绚丽）。
     */
    val lyricsBackgroundStyleFlow: Flow<BackgroundStyle> =
        pref { prefs ->
            prefs[PreferencesKeys.LYRICS_BACKGROUND_STYLE]?.let(BackgroundStyle::fromName)
                ?: if (prefs[PreferencesKeys.LYRICS_VIBRANT_BACKGROUND_ENABLED] ?: vibrantBackgroundDefault()) {
                    BackgroundStyle.VIBRANT
                } else {
                    BackgroundStyle.SOLID
                }
        }

    suspend fun setLyricsBackgroundStyle(style: BackgroundStyle) {
        dataStore.edit { it[PreferencesKeys.LYRICS_BACKGROUND_STYLE] = style.name }
    }

    val playerBackgroundStyleFlow: Flow<BackgroundStyle> =
        pref { prefs ->
            prefs[PreferencesKeys.PLAYER_BACKGROUND_STYLE]?.let(BackgroundStyle::fromName)
                ?: if (prefs[PreferencesKeys.PLAYER_VIBRANT_BACKGROUND_ENABLED] ?: vibrantBackgroundDefault()) {
                    BackgroundStyle.VIBRANT
                } else {
                    BackgroundStyle.SOLID
                }
        }

    suspend fun setPlayerBackgroundStyle(style: BackgroundStyle) {
        dataStore.edit { it[PreferencesKeys.PLAYER_BACKGROUND_STYLE] = style.name }
    }

    /** 播放器按钮 / 文字强制黑白（跟随主题明暗），默认关闭 */
    val playerMonoContentColorsFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PLAYER_MONO_CONTENT_COLORS] ?: false }

    suspend fun setPlayerMonoContentColors(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PLAYER_MONO_CONTENT_COLORS] = enabled }
    }

    /** 歌词界面按钮 / 文字强制黑白，默认关闭 */
    val lyricsMonoContentColorsFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.LYRICS_MONO_CONTENT_COLORS] ?: false }

    suspend fun setLyricsMonoContentColors(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.LYRICS_MONO_CONTENT_COLORS] = enabled }
    }

    val lyricsVibrantBackgroundEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.LYRICS_VIBRANT_BACKGROUND_ENABLED] ?: vibrantBackgroundDefault() }

    suspend fun setLyricsVibrantBackgroundEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.LYRICS_VIBRANT_BACKGROUND_ENABLED] = enabled }
    }

    val playerVibrantBackgroundEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.PLAYER_VIBRANT_BACKGROUND_ENABLED] ?: vibrantBackgroundDefault() }

    suspend fun setPlayerVibrantBackgroundEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.PLAYER_VIBRANT_BACKGROUND_ENABLED] = enabled }
    }

    val bluetoothLyricsEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.BLUETOOTH_LYRICS_ENABLED] ?: false }

    suspend fun setBluetoothLyricsEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.BLUETOOTH_LYRICS_ENABLED] = enabled }
    }

    // ⚡ 对外广播歌词：开启后系统媒体元数据歌名刷新为当前歌词，应用外（通知栏/锁屏/蓝牙等）显示歌词
    val externalLyricsBroadcastEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.EXTERNAL_LYRICS_BROADCAST_ENABLED] ?: false }

    suspend fun setExternalLyricsBroadcastEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.EXTERNAL_LYRICS_BROADCAST_ENABLED] = enabled }
    }

    // ─── Custom genres ────────────────────────────────────────────────────────

    val customGenresFlow: Flow<Set<String>> =
        pref { it[PreferencesKeys.CUSTOM_GENRES] ?: emptySet() }

    val customGenreIconsFlow: Flow<Map<String, Int>> =
        pref { decodeJsonPref(it, PreferencesKeys.CUSTOM_GENRE_ICONS, emptyMap()) }

    suspend fun addCustomGenre(genre: String, iconResId: Int? = null) {
        dataStore.edit { preferences ->
            val current = preferences[PreferencesKeys.CUSTOM_GENRES] ?: emptySet()
            preferences[PreferencesKeys.CUSTOM_GENRES] = current + genre

            if (iconResId != null) {
                val icons = decodeJsonPref(preferences, PreferencesKeys.CUSTOM_GENRE_ICONS, emptyMap<String, Int>())
                    .toMutableMap()
                icons[genre] = iconResId
                preferences[PreferencesKeys.CUSTOM_GENRE_ICONS] = json.encodeToString(icons)
            }
        }
    }

    val disableBlurAllOverFlow: Flow<Boolean> = dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.DISABLE_BLUR_ALL_OVER] ?: false
        }

    suspend fun setDisableBlurAllOver(disabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.DISABLE_BLUR_ALL_OVER] = disabled
        }
    }

    /** 新版顶栏（渐进模糊遮罩 + 收起标题胶囊），关闭后统一回退为纯色顶栏 */
    val useNewTopBarFlow: Flow<Boolean> = dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.USE_NEW_TOP_BAR] ?: true
        }

    suspend fun setUseNewTopBar(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.USE_NEW_TOP_BAR] = enabled
        }
    }

    /** 播放器控制按钮无色块样式（纯图标，无色块背景） */
    val transportControlsFlatStyleFlow: Flow<Boolean> = dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.TRANSPORT_CONTROLS_FLAT_STYLE] ?: false
        }

    suspend fun setTransportControlsFlatStyle(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.TRANSPORT_CONTROLS_FLAT_STYLE] = enabled
        }
    }

    // ─── 播放器按钮外观（经典大胶囊 + 无色块样式扩展） ─────────────────────────
    //
    // 经典模式大播放/暂停胶囊的圆角：存「相对按钮半高的百分比」（0 = 方角，
    // 100 = 完整胶囊，与旧行为一致）。存百分比而不是 dp，按钮尺寸随屏宽
    // 自适应时圆角等比缩放，视觉不变。
    val classicPlayButtonCornerPercentFlow: Flow<Int> = dataStore.data
        .map { preferences ->
            (preferences[PreferencesKeys.CLASSIC_PLAY_BUTTON_CORNER_PERCENT] ?: 100).coerceIn(0, 100)
        }

    suspend fun setClassicPlayButtonCornerPercent(percent: Int) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.CLASSIC_PLAY_BUTTON_CORNER_PERCENT] =
                percent.coerceIn(0, 100)
        }
    }

    /** ⚡ 无色块样式下，中间播放/暂停胶囊恢复强调色背景（默认关 = 保持透明无色块）。 */
    val flatPlayButtonBackgroundFlow: Flow<Boolean> = dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.FLAT_PLAY_BUTTON_BACKGROUND] ?: false
        }

    suspend fun setFlatPlayButtonBackground(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.FLAT_PLAY_BUTTON_BACKGROUND] = enabled
        }
    }

    /** ⚡ 无色块样式下，下方喜欢/随机/循环一排改为纯图标（去掉整条胶囊卡背景）。 */
    val flatFunctionRowIconOnlyFlow: Flow<Boolean> = dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.FLAT_FUNCTION_ROW_ICON_ONLY] ?: false
        }

    suspend fun setFlatFunctionRowIconOnly(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.FLAT_FUNCTION_ROW_ICON_ONLY] = enabled
        }
    }

    // ─── NavBar Blur ──────────────────────────────────────────────────────────────
    val navBarBlurEnabledFlow: Flow<Boolean> = dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.NAV_BAR_BLUR_ENABLED] ?: true
        }

    suspend fun setNavBarBlurEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.NAV_BAR_BLUR_ENABLED] = enabled
        }
    }

    // ─── Collage ──────────────────────────────────────────────────────────────

    val collagePatternFlow: Flow<CollagePattern> =
        pref { CollagePattern.fromStorageKey(it[PreferencesKeys.COLLAGE_PATTERN]) }

    suspend fun setCollagePattern(pattern: CollagePattern) {
        dataStore.edit { it[PreferencesKeys.COLLAGE_PATTERN] = pattern.storageKey }
    }

    val collageAutoRotateFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.COLLAGE_AUTO_ROTATE] ?: false }

    suspend fun setCollageAutoRotate(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.COLLAGE_AUTO_ROTATE] = enabled }
    }

    // ─── Quick settings / last playlist ──────────────────────────────────────

    val lastPlaylistIdFlow: Flow<String?> =
        pref { it[PreferencesKeys.LAST_PLAYLIST_ID]?.takeIf { id -> id.isNotBlank() } }

    val lastPlaylistNameFlow: Flow<String?> =
        pref { it[PreferencesKeys.LAST_PLAYLIST_NAME] }

    suspend fun setLastPlaylist(playlistId: String, playlistName: String) {
        dataStore.edit {
            it[PreferencesKeys.LAST_PLAYLIST_ID] = playlistId
            it[PreferencesKeys.LAST_PLAYLIST_NAME] = playlistName
        }
    }

    suspend fun clearLastPlaylist() {
        dataStore.edit {
            it.remove(PreferencesKeys.LAST_PLAYLIST_ID)
            it.remove(PreferencesKeys.LAST_PLAYLIST_NAME)
        }
    }

    // ─── Developer options ────────────────────────────────────────────────────

    /**
     * Album art quality for player view.
     * Thumbnails in lists always use low resolution (256 px) for performance.
     */
    val albumArtQualityFlow: Flow<AlbumArtQuality> =
        pref { preferences ->
            preferences[PreferencesKeys.ALBUM_ART_QUALITY]
                ?.let { runCatching { AlbumArtQuality.valueOf(it) }.getOrNull() }
                ?: AlbumArtQuality.MEDIUM
        }

    suspend fun setAlbumArtQuality(quality: AlbumArtQuality) {
        dataStore.edit { it[PreferencesKeys.ALBUM_ART_QUALITY] = quality.name }
    }

    val albumArtCacheLimitMbFlow: Flow<Int> =
        pref { it[PreferencesKeys.ALBUM_ART_CACHE_LIMIT_MB] ?: DEFAULT_ALBUM_ART_CACHE_LIMIT_MB }

    suspend fun setAlbumArtCacheLimitMb(limitMb: Int) {
        dataStore.edit { it[PreferencesKeys.ALBUM_ART_CACHE_LIMIT_MB] = limitMb.coerceIn(50, 1500) }
    }

    /** Whether tapping the player sheet background closes it. Defaults to false to avoid accidental dismissal. */
    val tapBackgroundClosesPlayerFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.TAP_BACKGROUND_CLOSES_PLAYER] ?: false }

    suspend fun setTapBackgroundClosesPlayer(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.TAP_BACKGROUND_CLOSES_PLAYER] = enabled }
    }

    val hapticsEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.HAPTICS_ENABLED] ?: true }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.HAPTICS_ENABLED] = enabled }
    }

    // ─── Backup / restore ─────────────────────────────────────────────────────

    val advancedPerformanceDiagnosticsSettingsFlow: Flow<AdvancedPerformanceDiagnosticsSettings> =
        pref { preferences ->
            AdvancedPerformanceDiagnosticsSettings(
                enabled = preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_ENABLED] ?: false,
                sessionStartedEpochMs =
                    preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_STARTED_AT],
                expiresAtEpochMs =
                    preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_EXPIRES_AT]
            )
        }.distinctUntilChanged()

    suspend fun setAdvancedPerformanceDiagnosticsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            if (enabled) {
                val now = System.currentTimeMillis()
                preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_ENABLED] = true
                preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_STARTED_AT] = now
                preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_EXPIRES_AT] =
                    now + AdvancedPerformanceDiagnostics.DEFAULT_SESSION_DURATION_MS
            } else {
                preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_ENABLED] = false
                preferences.remove(PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_STARTED_AT)
                preferences.remove(PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_EXPIRES_AT)
            }
        }
    }

    suspend fun disableExpiredAdvancedPerformanceDiagnostics(nowEpochMs: Long = System.currentTimeMillis()) {
        dataStore.edit { preferences ->
            val enabled = preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_ENABLED] ?: false
            val expiresAt = preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_EXPIRES_AT]
            if (enabled && (expiresAt == null || nowEpochMs >= expiresAt)) {
                preferences[PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_ENABLED] = false
                preferences.remove(PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_STARTED_AT)
                preferences.remove(PreferencesKeys.ADVANCED_PERFORMANCE_DIAGNOSTICS_EXPIRES_AT)
            }
        }
    }

    suspend fun clearPreferencesByKeys(keyNames: Set<String>) {
        if (keyNames.isEmpty()) return
        dataStore.edit { preferences ->
            preferences.asMap().keys
                .filter { key -> key.name in keyNames && key.name !in backupExcludedKeyNames }
                .forEach { key ->
                    @Suppress("UNCHECKED_CAST")
                    preferences.remove(key as Preferences.Key<Any>)
                }
        }
    }

    suspend fun clearPreferencesExceptKeys(excludedKeyNames: Set<String>) {
        val protected = excludedKeyNames + backupExcludedKeyNames
        dataStore.edit { preferences ->
            preferences.asMap().keys
                .filterNot { key -> key.name in protected }
                .forEach { key ->
                    @Suppress("UNCHECKED_CAST")
                    preferences.remove(key as Preferences.Key<Any>)
                }
        }
    }

    suspend fun exportPreferencesForBackup(): List<PreferenceBackupEntry> {
        val snapshot = dataStore.data.first().asMap()
        return snapshot.mapNotNull { (key, value) ->
            if (key.name in backupExcludedKeyNames) return@mapNotNull null
            when (value) {
                is String  -> PreferenceBackupEntry(key = key.name, type = "string",     stringValue = value)
                is Int     -> PreferenceBackupEntry(key = key.name, type = "int",        intValue = value)
                is Long    -> PreferenceBackupEntry(key = key.name, type = "long",       longValue = value)
                is Boolean -> PreferenceBackupEntry(key = key.name, type = "boolean",    booleanValue = value)
                is Float   -> PreferenceBackupEntry(key = key.name, type = "float",      floatValue = value)
                is Double  -> PreferenceBackupEntry(key = key.name, type = "double",     doubleValue = value)
                is Set<*>  -> PreferenceBackupEntry(
                    key = key.name, type = "string_set",
                    stringSetValue = value.filterIsInstance<String>().toSet()
                )
                else -> null
            }
        }
    }

    suspend fun importPreferencesFromBackup(
        entries: List<PreferenceBackupEntry>,
        clearExisting: Boolean = true
    ) {
        dataStore.edit { preferences ->
            if (clearExisting) {
                preferences.asMap().keys
                    .filterNot { key -> key.name in backupExcludedKeyNames }
                    .forEach { key ->
                        @Suppress("UNCHECKED_CAST")
                        preferences.remove(key as Preferences.Key<Any>)
                    }
            }
            entries.forEach { entry ->
                if (entry.key in backupExcludedKeyNames) return@forEach
                when (entry.type) {
                    "string"     -> entry.stringValue?.let { preferences[stringPreferencesKey(entry.key)] = it }
                    "int"        -> (entry.intValue ?: entry.doubleValue?.toInt() ?: entry.longValue?.toInt())
                        ?.let { preferences[intPreferencesKey(entry.key)] = it }
                    "long"       -> (entry.longValue ?: entry.doubleValue?.toLong() ?: entry.intValue?.toLong())
                        ?.let { preferences[longPreferencesKey(entry.key)] = it }
                    "boolean"    -> entry.booleanValue?.let { preferences[booleanPreferencesKey(entry.key)] = it }
                    "float"      -> (entry.floatValue ?: entry.doubleValue?.toFloat())
                        ?.let { preferences[floatPreferencesKey(entry.key)] = it }
                    "double"     -> (entry.doubleValue ?: entry.floatValue?.toDouble())
                        ?.let { preferences[androidx.datastore.preferences.core.doublePreferencesKey(entry.key)] = it }
                    "string_set" -> entry.stringSetValue?.let { preferences[stringSetPreferencesKey(entry.key)] = it }
                }
            }
        }
    }

    // ─── Song Filter (Fuck Something) ─────────────────────────────────────────

    enum class SongFilterMatchMode {
        ARTIST,     // 只匹配歌手
        TITLE,      // 只匹配歌名
        BOTH,       // 同时匹配歌手和歌名
        ANY;        // 任一匹配（歌手或歌名）

        companion object {
            fun fromName(name: String?): SongFilterMatchMode =
                entries.find { it.name == name } ?: ANY
        }
    }

    data class SongFilterKeyword(
        val keyword: String,
        val matchMode: SongFilterMatchMode = SongFilterMatchMode.ANY,
        val enabled: Boolean = true
    )

    val songFilterEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.SONG_FILTER_ENABLED] ?: false }

    suspend fun setSongFilterEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.SONG_FILTER_ENABLED] = enabled }
    }

    @kotlinx.serialization.Serializable
    private data class SongFilterKeywordDto(
        val keyword: String,
        val matchMode: String,
        val enabled: Boolean
    ) {
        fun toModel() = SongFilterKeyword(keyword, SongFilterMatchMode.fromName(matchMode), enabled)
    }

    private val songFilterKeywordsJsonFlow: Flow<String> =
        pref { it[PreferencesKeys.SONG_FILTER_KEYWORDS_JSON] ?: "[]" }

    val songFilterKeywordsFlow: Flow<List<SongFilterKeyword>> =
        songFilterKeywordsJsonFlow.map { jsonStr ->
            try {
                json.decodeFromString<List<SongFilterKeywordDto>>(jsonStr).map { it.toModel() }
            } catch (e: Exception) {
                emptyList()
            }
        }

    suspend fun getSongFilterKeywords(): List<SongFilterKeyword> =
        songFilterKeywordsFlow.first()

    suspend fun addSongFilterKeyword(keyword: String, matchMode: SongFilterMatchMode) {
        dataStore.edit { prefs ->
            val current = try {
                val jsonStr = prefs[PreferencesKeys.SONG_FILTER_KEYWORDS_JSON] ?: "[]"
                json.decodeFromString<List<SongFilterKeywordDto>>(jsonStr)
            } catch (e: Exception) {
                emptyList()
            }

            val newKeyword = SongFilterKeywordDto(keyword, matchMode.name, true)
            val updated = current + newKeyword
            prefs[PreferencesKeys.SONG_FILTER_KEYWORDS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun updateSongFilterKeyword(keyword: String, matchMode: SongFilterMatchMode, enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = try {
                val jsonStr = prefs[PreferencesKeys.SONG_FILTER_KEYWORDS_JSON] ?: "[]"
                json.decodeFromString<List<SongFilterKeywordDto>>(jsonStr)
            } catch (e: Exception) {
                emptyList()
            }

            val updated = current.map {
                if (it.keyword == keyword) it.copy(matchMode = matchMode.name, enabled = enabled)
                else it
            }
            prefs[PreferencesKeys.SONG_FILTER_KEYWORDS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun removeSongFilterKeyword(keyword: String) {
        dataStore.edit { prefs ->
            val current = try {
                val jsonStr = prefs[PreferencesKeys.SONG_FILTER_KEYWORDS_JSON] ?: "[]"
                json.decodeFromString<List<SongFilterKeywordDto>>(jsonStr)
            } catch (e: Exception) {
                emptyList()
            }

            val updated = current.filterNot { it.keyword == keyword }
            prefs[PreferencesKeys.SONG_FILTER_KEYWORDS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun clearSongFilterKeywords() {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.SONG_FILTER_KEYWORDS_JSON] = "[]"
        }
    }

    // ─── Dot Device ────────────────────────────────────────────────────────────

    val dotApiKeyFlow: Flow<String> =
        pref { it[PreferencesKeys.DOT_API_KEY] ?: "" }

    suspend fun setDotApiKey(apiKey: String) {
        dataStore.edit { it[PreferencesKeys.DOT_API_KEY] = apiKey }
    }

    suspend fun getDotApiKey(): String = dotApiKeyFlow.first()

    val dotDeviceIdFlow: Flow<String> =
        pref { it[PreferencesKeys.DOT_DEVICE_ID] ?: "" }

    suspend fun setDotDeviceId(deviceId: String) {
        dataStore.edit { it[PreferencesKeys.DOT_DEVICE_ID] = deviceId }
    }

    suspend fun getDotDeviceId(): String = dotDeviceIdFlow.first()

    val dotAutoPushEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DOT_AUTO_PUSH_ENABLED] ?: false }

    suspend fun setDotAutoPushEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DOT_AUTO_PUSH_ENABLED] = enabled }
    }

    val dotDisplayModeFlow: Flow<String> =
        pref { it[PreferencesKeys.DOT_DISPLAY_MODE] ?: "NOW_PLAYING" }

    suspend fun setDotDisplayMode(mode: String) {
        dataStore.edit { it[PreferencesKeys.DOT_DISPLAY_MODE] = mode }
    }

    suspend fun hasDotCredentials(): Boolean {
        return getDotApiKey().isNotBlank() && getDotDeviceId().isNotBlank()
    }

    // Glyph Matrix
    val glyphMatrixEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.GLYPH_MATRIX_ENABLED] ?: false }

    suspend fun setGlyphMatrixEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.GLYPH_MATRIX_ENABLED] = enabled }
    }

    val glyphMatrixDisplayModeFlow: Flow<String> =
        pref { it[PreferencesKeys.GLYPH_MATRIX_DISPLAY_MODE] ?: "NOW_PLAYING" }

    suspend fun setGlyphMatrixDisplayMode(mode: String) {
        dataStore.edit { it[PreferencesKeys.GLYPH_MATRIX_DISPLAY_MODE] = mode }
    }

    // AI Mix 历史记录
    suspend fun getAiMixHistoryOnce(): String =
        dataStore.data.first()[PreferencesKeys.AI_MIX_HISTORY] ?: "[]"

    suspend fun setAiMixHistory(json: String) {
        dataStore.edit { it[PreferencesKeys.AI_MIX_HISTORY] = json }
    }

    suspend fun clearDotCredentials() {
        dataStore.edit {
            it.remove(PreferencesKeys.DOT_API_KEY)
            it.remove(PreferencesKeys.DOT_DEVICE_ID)
            it.remove(PreferencesKeys.DOT_AUTO_PUSH_ENABLED)
            it.remove(PreferencesKeys.DOT_DISPLAY_MODE)
        }
    }

    // ─── Car Mode ────────────────────────────────────────────────────────────

    val carModeEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.CAR_MODE_ENABLED] ?: false }

    suspend fun setCarModeEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.CAR_MODE_ENABLED] = enabled }
    }

    // ─── 竖屏强制平板布局 ────────────────────────────────────────────────────

    /**
     * 竖屏下是否强制使用平板布局（左侧导航栏 + 平板内容排版）。
     * 关闭时按真实方向走：竖屏 = 手机布局，横屏 = 平板布局。
     */
    val forceTabletLayoutFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FORCE_TABLET_LAYOUT] ?: false }

    suspend fun setForceTabletLayout(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FORCE_TABLET_LAYOUT] = enabled }
    }

    // ─── UI Scale ────────────────────────────────────────────────────────────

    /**
     * 「软件缩放」百分比（[UI_SCALE_MIN] ~ [UI_SCALE_MAX]，默认 100）。
     *
     * 只缩放 Compose 的 Density —— 即本 App 自己的排版尺寸，
     * 不写系统 DPI、不影响其它应用。
     */
    val uiScaleFlow: Flow<Int> =
        pref {
            (it[PreferencesKeys.UI_SCALE] ?: UI_SCALE_DEFAULT)
                .coerceIn(UI_SCALE_MIN, UI_SCALE_MAX)
        }

    suspend fun setUiScale(percent: Int) {
        dataStore.edit {
            it[PreferencesKeys.UI_SCALE] = percent.coerceIn(UI_SCALE_MIN, UI_SCALE_MAX)
        }
    }

    // ─── Navigation Bar ───────────────────────────────────────────────────────

    val centerNavButtonModeFlow: Flow<CenterNavButtonMode> =
        pref { CenterNavButtonMode.fromStorageKey(it[PreferencesKeys.CENTER_NAV_BUTTON_MODE]) }

    suspend fun setCenterNavButtonMode(mode: CenterNavButtonMode) {
        dataStore.edit { it[PreferencesKeys.CENTER_NAV_BUTTON_MODE] = mode.storageKey }
    }

    // ─── 网易云漫游模式（熟悉 / 探索）────────────────────────────────────────────

    val roamingModeFlow: Flow<RoamingMode> =
        pref { RoamingMode.fromStorageKey(it[PreferencesKeys.ROAMING_MODE]) }

    suspend fun setRoamingMode(mode: RoamingMode) {
        dataStore.edit { it[PreferencesKeys.ROAMING_MODE] = mode.storageKey }
    }

    // ─── 下载 ──────────────────────────────────────────────────────────────────

    /** 下载文件名模板（见 [DownloadFileNameTemplate]） */
    val downloadFileNameTemplateFlow: Flow<String> =
        pref { it[PreferencesKeys.DOWNLOAD_FILE_NAME_TEMPLATE] ?: DownloadFileNameTemplate.ARTIST_TITLE }

    suspend fun setDownloadFileNameTemplate(value: String) {
        dataStore.edit { it[PreferencesKeys.DOWNLOAD_FILE_NAME_TEMPLATE] = value }
    }

    /** 目标目录已有同名文件时跳过下载（默认开启，避免重复占用空间） */
    val downloadSkipExistingFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DOWNLOAD_SKIP_EXISTING] ?: true }

    suspend fun setDownloadSkipExisting(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DOWNLOAD_SKIP_EXISTING] = enabled }
    }

    /** 下载时内嵌封面（默认开） */
    val downloadEmbedCoverFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DOWNLOAD_EMBED_COVER] ?: true }

    suspend fun setDownloadEmbedCover(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DOWNLOAD_EMBED_COVER] = enabled }
    }

    /** 下载时内嵌歌词标签（默认开） */
    val downloadEmbedLyricsFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DOWNLOAD_EMBED_LYRICS] ?: true }

    suspend fun setDownloadEmbedLyrics(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DOWNLOAD_EMBED_LYRICS] = enabled }
    }

    /** 下载时写同名 .lrc（默认开） */
    val downloadWriteLrcFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DOWNLOAD_WRITE_LRC] ?: true }

    suspend fun setDownloadWriteLrc(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DOWNLOAD_WRITE_LRC] = enabled }
    }

    /** 下载音质（[MusicQualityCatalog.FOLLOW_PLAYBACK] = 跟随播放音质） */
    val downloadQualityValueFlow: Flow<String> =
        pref { it[PreferencesKeys.DOWNLOAD_QUALITY_VALUE] ?: MusicQualityCatalog.FOLLOW_PLAYBACK }

    suspend fun setDownloadQualityValue(value: String) {
        dataStore.edit { it[PreferencesKeys.DOWNLOAD_QUALITY_VALUE] = value }
    }

    // ─── Discover sheet visibility ──────────────────────────────────────────────

    val discoverShowRoamingFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DISCOVER_SHOW_ROAMING] ?: true }

    val discoverShowRadioFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DISCOVER_SHOW_RADIO] ?: true }

    val discoverShowAiFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.DISCOVER_SHOW_AI] ?: true }

    suspend fun setDiscoverShowRoaming(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DISCOVER_SHOW_ROAMING] = enabled }
    }

    suspend fun setDiscoverShowRadio(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DISCOVER_SHOW_RADIO] = enabled }
    }

    suspend fun setDiscoverShowAi(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.DISCOVER_SHOW_AI] = enabled }
    }

    /** 首次打开时「还没导入 JS 音源」的提示是否已经提示过（提示过就不再弹）。 */
    val lxSourcePromptDismissedFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.LX_SOURCE_PROMPT_DISMISSED] ?: false }

    suspend fun setLxSourcePromptDismissed(dismissed: Boolean) {
        dataStore.edit { it[PreferencesKeys.LX_SOURCE_PROMPT_DISMISSED] = dismissed }
    }

    /** 开发者选项：强制低版本模糊（高版本设备上测试用）。 */
    val forceSoftwareBlurFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.FORCE_SOFTWARE_BLUR] ?: false }

    suspend fun setForceSoftwareBlur(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.FORCE_SOFTWARE_BLUR] = enabled }
    }

    // ─── Download Settings ────────────────────────────────────────────────────

    val downloadPathFlow: Flow<String> =
        pref { it[PreferencesKeys.DOWNLOAD_PATH] ?: Environment.DIRECTORY_MUSIC }

    suspend fun setDownloadPath(path: String) {
        dataStore.edit { it[PreferencesKeys.DOWNLOAD_PATH] = path }
    }

    suspend fun getDownloadPath(): String {
        return downloadPathFlow.first()
    }

    // ─── Downloaded songs index (survives process restart) ──────────────────

    suspend fun getDownloadsIndexOnce(): List<PersistedDownloadEntry> {
        val raw = dataStore.data.first()[PreferencesKeys.DOWNLOADS_INDEX_JSON]
        return raw
            ?.let { runCatching { json.decodeFromString<List<PersistedDownloadEntry>>(it) }.getOrNull() }
            ?: emptyList()
    }

    suspend fun setDownloadsIndex(entries: List<PersistedDownloadEntry>) {
        dataStore.edit { it[PreferencesKeys.DOWNLOADS_INDEX_JSON] = json.encodeToString(entries) }
    }

    // ─── Transcode cache ──────────────────────────────────────────────────────

    val transcodeStrategyFlow: Flow<TranscodeStrategy> =
        pref { TranscodeStrategy.fromStorageKey(it[PreferencesKeys.TRANSCODE_STRATEGY]) }

    suspend fun setTranscodeStrategy(strategy: TranscodeStrategy) {
        dataStore.edit { it[PreferencesKeys.TRANSCODE_STRATEGY] = strategy.storageKey }
    }

    val transcodeCacheSizeLimitMbFlow: Flow<Int> =
        pref { it[PreferencesKeys.TRANSCODE_CACHE_SIZE_LIMIT_MB] ?: DEFAULT_TRANSCODE_CACHE_LIMIT_MB }

    suspend fun setTranscodeCacheSizeLimitMb(limitMb: Int) {
        dataStore.edit { it[PreferencesKeys.TRANSCODE_CACHE_SIZE_LIMIT_MB] = limitMb.coerceIn(512, 4096) }
    }

    val transcodeAutoCleanupEnabledFlow: Flow<Boolean> =
        pref { it[PreferencesKeys.TRANSCODE_AUTO_CLEANUP_ENABLED] ?: true }

    suspend fun setTranscodeAutoCleanupEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.TRANSCODE_AUTO_CLEANUP_ENABLED] = enabled }
    }

    val transcodeCleanupThresholdPercentFlow: Flow<Int> =
        pref { it[PreferencesKeys.TRANSCODE_CLEANUP_THRESHOLD_PERCENT] ?: 80 }

    suspend fun setTranscodeCleanupThresholdPercent(percent: Int) {
        dataStore.edit { it[PreferencesKeys.TRANSCODE_CLEANUP_THRESHOLD_PERCENT] = percent.coerceIn(50, 95) }
    }

    enum class TranscodeStrategy(val storageKey: String, val labelResId: Int) {
        STREAMING("streaming", R.string.transcode_strategy_streaming),
        CACHE_FIRST("cache_first", R.string.transcode_strategy_cache_first);

        companion object {
            fun fromStorageKey(key: String?): TranscodeStrategy =
                entries.find { it.storageKey == key } ?: STREAMING
        }
    }

    // ─── Companion ────────────────────────────────────────────────────────────

    companion object {
        /** ⚡ 经典大播放胶囊圆角 key（公开给设置页直接读写 DataStore）。 */
        val PREF_KEY_CLASSIC_PLAY_CORNER = PreferencesKeys.CLASSIC_PLAY_BUTTON_CORNER_PERCENT

        /** 「软件缩放」的取值范围（百分比）与默认值。 */
        const val UI_SCALE_MIN = 70
        const val UI_SCALE_MAX = 150
        const val UI_SCALE_DEFAULT = 100

        /** 悬浮歌词的行数模式。 */
        const val FLOATING_LYRICS_LINE_MODE_SINGLE = "single"
        const val FLOATING_LYRICS_LINE_MODE_DOUBLE = "double"
        const val FLOATING_LYRICS_LINE_MODE_MULTI = "multi"

        val FLOATING_LYRICS_LINE_MODES = setOf(
            FLOATING_LYRICS_LINE_MODE_SINGLE,
            FLOATING_LYRICS_LINE_MODE_DOUBLE,
            FLOATING_LYRICS_LINE_MODE_MULTI
        )

        /** 悬浮窗坐标未初始化时的哨兵值。 */
        const val FLOATING_LYRICS_POS_UNSET = Int.MIN_VALUE

        /** 悬浮歌词整体大小（百分比）。 */
        const val FLOATING_LYRICS_SCALE_MIN = 80
        const val FLOATING_LYRICS_SCALE_MAX = 140
        const val FLOATING_LYRICS_SCALE_DEFAULT = 100

        /** 悬浮歌词背景不透明度（百分比，0 = 全透明）。 */
        const val FLOATING_LYRICS_BG_ALPHA_DEFAULT = 85

        /** Default character delimiters for splitting multi-artist tags. */
        val DEFAULT_ARTIST_DELIMITERS = listOf("/", ";", ",", "+", "&")

        /** Default word-based delimiters matched case-insensitively with whitespace boundaries. */
        val DEFAULT_ARTIST_WORD_DELIMITERS = listOf(
            "featuring", "feat.", "feat", "ft.", "ft",
            "vs.", "vs", "versus", "with", "prod.", "prod"
        )

        /** 默认歌手拆分白名单（空）：由用户自行添加名字中带分隔符的歌手。 */
        val DEFAULT_ARTIST_SPLIT_WHITELIST = listOf<String>()

        const val DEFAULT_ALBUM_ART_CACHE_LIMIT_MB = 200
        const val DEFAULT_TRANSCODE_CACHE_LIMIT_MB = 1024

        /** 迷你播放条圆角取值范围：默认值与历史硬编码值一致，避免升级后观感突变 */
        const val DEFAULT_MINI_PLAYER_CORNER_RADIUS = 28
        const val MIN_MINI_PLAYER_CORNER_RADIUS = 0
        const val MAX_MINI_PLAYER_CORNER_RADIUS = 32
    }

    // ─── Private utilities ────────────────────────────────────────────────────

    /** Increments [value] by 1, wrapping back to 0 on overflow. */
    private fun incrementWrapped(value: Int?) =
        if (value == null || value == Int.MAX_VALUE) 0 else value + 1
}
