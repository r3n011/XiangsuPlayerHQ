package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.PreferenceEntry
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.SettingsPayload
import com.theveloper.pixelplay.data.backup.model.TransitionRuleEntry
import com.theveloper.pixelplay.data.backup.model.TransitionSettingsEntry
import com.theveloper.pixelplay.data.database.TransitionDao
import com.theveloper.pixelplay.data.database.TransitionRuleEntity
import com.theveloper.pixelplay.data.model.Curve
import com.theveloper.pixelplay.data.model.TransitionMode
import com.theveloper.pixelplay.data.model.TransitionSettings
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * settings：显式白名单偏好（外观/播放/歌词/均衡器/过渡/首页/USB DAC/听力保护/更新/提示/quick_fill）。
 *
 * 不使用「settings 全量减 7 key」：AI Key、Cookie、Bit 授权、研究计划 license、集成配置
 * 分别归入 ai / credentials / bit / research / integrations，绝不会写进 settings。
 */
@Singleton
class SettingsModuleHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val transitionDao: TransitionDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.SETTINGS

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val prefs = dataStore.data.first().asMap()
        val entries = prefs.mapNotNull { (key, value) ->
            if (!SettingsWhitelist.isSettingsKey(key.name)) return@mapNotNull null
            PreferenceCodec.encode(key.name, value)
        }
        // USB DAC 存在独立 SharedPreferences
        val usbPrefs = context.getSharedPreferences(USB_PREFS, Context.MODE_PRIVATE)
        val usbEntries = SharedPrefsCodec.read(usbPrefs).mapNotNull { (key, value) ->
            PreferenceCodec.encode(key, value)
        }

        val transitionRules = transitionDao.getAllRulesOnce().map { rule ->
            TransitionRuleEntry(
                id = rule.id,
                playlistId = rule.playlistId,
                fromSongId = rule.fromTrackId,
                toSongId = rule.toTrackId,
                settings = TransitionSettingsEntry(
                    mode = rule.settings.mode.name,
                    durationMs = rule.settings.durationMs,
                    curveIn = rule.settings.curveIn.name,
                    curveOut = rule.settings.curveOut.name
                )
            )
        }

        gson.toJson(
            SettingsPayload(
                preferences = entries + usbEntries,
                transitionRules = transitionRules
            )
        )
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, SettingsPayload::class.java) }
                .getOrNull() ?: SettingsPayload()

            val dataStoreEntries = parsed.preferences.filter { SettingsWhitelist.isSettingsKey(it.key) }
            val usbEntries = parsed.preferences.filter { it.key in SettingsWhitelist.USB_KEYS }

            dataStore.edit { preferences ->
                if (mode == RestoreMode.OVERWRITE) {
                    preferences.asMap().keys
                        .filter { SettingsWhitelist.isSettingsKey(it.name) }
                        .forEach { key ->
                            @Suppress("UNCHECKED_CAST")
                            preferences.remove(key as Preferences.Key<Any>)
                        }
                }
                dataStoreEntries.forEach { PreferenceCodec.apply(preferences, it) }
            }

            if (usbEntries.isNotEmpty()) {
                val usbPrefs = context.getSharedPreferences(USB_PREFS, Context.MODE_PRIVATE)
                val values = usbEntries.associate { entry ->
                    entry.key to when (entry.type) {
                        "int" -> entry.intValue
                        "long" -> entry.longValue
                        "boolean" -> entry.booleanValue
                        "float" -> entry.floatValue
                        "string_set" -> entry.stringSetValue
                        else -> entry.stringValue
                    }
                }
                SharedPrefsCodec.write(usbPrefs, values, overwrite = mode == RestoreMode.OVERWRITE)
            }

            val rules = parsed.transitionRules.map { it.toEntity() }
            if (mode == RestoreMode.OVERWRITE) {
                transitionDao.replaceAllRules(rules)
            } else if (rules.isNotEmpty()) {
                transitionDao.setRules(rules)
            }

            buildReport(
                section = section,
                restored = dataStoreEntries.size + usbEntries.size + rules.size,
                skipped = (parsed.preferences.size - dataStoreEntries.size - usbEntries.size).coerceAtLeast(0)
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun TransitionRuleEntry.toEntity(): TransitionRuleEntity = TransitionRuleEntity(
        id = id,
        playlistId = playlistId,
        fromTrackId = fromSongId,
        toTrackId = toSongId,
        settings = TransitionSettings(
            mode = runCatching { TransitionMode.valueOf(settings.mode) }.getOrDefault(TransitionMode.NONE),
            durationMs = settings.durationMs,
            curveIn = runCatching { Curve.valueOf(settings.curveIn) }.getOrDefault(Curve.LINEAR),
            curveOut = runCatching { Curve.valueOf(settings.curveOut) }.getOrDefault(Curve.LINEAR)
        )
    )

    companion object {
        private const val USB_PREFS = "usb_engine_prefs"
    }
}

/**
 * settings 显式白名单。默认拒绝（default-deny），只放行明确列出的 key / 前缀，
 * 因此新增的 AI / Cookie / 研究凭据 key 不会被动泄漏进 settings。
 */
object SettingsWhitelist {

    private val EXCLUDED_PREFIXES = listOf(
        "ai_", "bit_", "research_", "dot_", "mcp_", "slsk_", "dot"
    )

    private val EXCLUDED_EXACT = setOf(
        "initial_setup_done",
        "update_dont_show_again_version",
        "app_rebrand_dialog_shown",
        "beta_05_clean_install_disclaimer_dismissed",
        "lx_source_prompt_dismissed",
        "backup_info_dismissed",
        "bass_boost_dismissed",
        "virtualizer_dismissed",
        "loudness_dismissed",
    )

    private val INCLUDED_PREFIXES = listOf(
        "player_", "lyrics_", "equalizer_", "nav_", "home_", "library_", "album_art_",
        "full_player_", "floating_lyrics_", "immersive_", "collage_", "carousel_",
        "expressive_", "tablet_player_", "download_", "transcode_", "hearing_guard_",
        "glyph_", "discover_", "api_lyrics_", "api_metadata_", "song_filter_",
        "artist_", "artists_", "update_", "background_update_", "usb_", "web_remote_",
        "playlist_", "songs_", "albums_", "artists", "liked_songs_", "folders_",
    )

    private val INCLUDED_EXACT = setOf(
        "app_theme_mode", "use_smooth_corners", "ui_scale", "center_nav_button_mode",
        "show_scrollbar", "use_new_top_bar", "disable_blur_all_over", "force_software_blur",
        "transport_controls_flat_style", "is_genre_grid_view", "is_albums_list_view",
        "launch_tab", "last_library_tab_index", "last_storage_filter", "last_playlist_id",
        "last_playlist_name", "mock_genres_enabled", "last_daily_mix_update",
        "daily_mix_song_ids", "your_mix_song_ids", "ai_mix_history_v1",
        "keep_playing_in_background", "is_crossfade_enabled", "hi_fi_mode_enabled",
        "crossfade_duration", "repeat_mode", "is_shuffle_on", "persistent_shuffle_enabled",
        "disable_cast_autoplay", "resume_on_headset_reconnect", "show_queue_history",
        "playback_queue_snapshot_v1", "player_pitch_follow_speed", "min_song_duration_ms",
        "min_tracks_per_album", "replaygain_enabled", "replaygain_use_album_gain",
        "tap_background_closes_player", "haptics_enabled", "bluetooth_lyrics_enabled",
        "external_lyrics_broadcast_enabled", "auto_scan_lrc_files", "show_lyrics_track_info",
        "lyrics_font_size", "lyrics_font_family", "lyrics_sync_offsets_json",
        "lyrics_source_preference", "hide_local_media", "show_telegram_cloud_playlists",
        "telegram_topic_display_mode", "folders_source", "folder_back_gesture_navigation",
        "is_folder_filter_active", "is_folders_playlist_view", "directory_rules_version",
        "last_sync_timestamp", "songs_sort_option_migrated_v2", "global_transition_settings_json",
        "custom_genres", "custom_genre_icons", "allowed_directories", "blocked_directories",
        "music_quality", "music_quality_value", "focus_pause_on_transient_loss",
        "focus_pause_on_permanent_loss", "focus_resume_after_gain", "focus_duck_on_transient_loss",
        "focus_resume_after_call", "album_art_cache_limit_mb", "album_art_quality",
        "lyrics_vibrant_background_enabled", "player_vibrant_background_enabled",
        "lyrics_background_style", "player_background_style", "player_mono_content_colors",
        "lyrics_mono_content_colors", "update_dont_show_again_version",
    )

    val USB_KEYS = setOf(
        "usb_exclusive_enabled", "usb_output_bit_depth", "usb_selected_device_name",
        "usb_selected_product", "usb_selected_manufacturer", "usb_selected_vid",
        "usb_selected_pid", "usb_selected_serial",
    )

    fun isSettingsKey(key: String): Boolean {
        if (key in USB_KEYS) return false
        if (key in EXCLUDED_EXACT) return false
        if (EXCLUDED_PREFIXES.any { key.startsWith(it) }) return false
        if (key in INCLUDED_EXACT) return true
        return INCLUDED_PREFIXES.any { key.startsWith(it) }
    }
}
