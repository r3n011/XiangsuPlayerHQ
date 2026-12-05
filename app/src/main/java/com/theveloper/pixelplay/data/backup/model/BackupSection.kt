package com.theveloper.pixelplay.data.backup.model

import androidx.annotation.StringRes
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.utils.AppLocaleManager

/**
 * 备份模块清单。
 *
 * 名称与描述**必须走字符串资源**（[label] / [description] 是取资源的计算属性），
 * 早期这里是硬编码英文，导致「选择并导出」的模块选择页在中文下整屏英文。
 */
enum class BackupSection(
    val key: String,
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int,
    val iconRes: Int,
    val sinceVersion: Int = 1
) {
    PLAYLISTS(
        key = "playlists",
        labelRes = R.string.backup_section_playlists_name,
        descRes = R.string.backup_section_playlists_desc,
        iconRes = R.drawable.rounded_playlist_play_24
    ),
    GLOBAL_SETTINGS(
        key = "global_settings",
        labelRes = R.string.backup_section_global_settings_name,
        descRes = R.string.backup_section_global_settings_desc,
        iconRes = R.drawable.rounded_settings_24
    ),
    FAVORITES(
        key = "favorites",
        labelRes = R.string.backup_section_favorites_name,
        descRes = R.string.backup_section_favorites_desc,
        iconRes = R.drawable.rounded_favorite_24
    ),
    LYRICS(
        key = "lyrics",
        labelRes = R.string.backup_section_lyrics_name,
        descRes = R.string.backup_section_lyrics_desc,
        iconRes = R.drawable.rounded_lyrics_24
    ),
    SEARCH_HISTORY(
        key = "search_history",
        labelRes = R.string.backup_section_search_history_name,
        descRes = R.string.backup_section_search_history_desc,
        iconRes = R.drawable.rounded_search_24
    ),
    TRANSITIONS(
        key = "transitions",
        labelRes = R.string.backup_section_transitions_name,
        descRes = R.string.backup_section_transitions_desc,
        iconRes = R.drawable.rounded_align_justify_space_even_24
    ),
    ENGAGEMENT_STATS(
        key = "engagement_stats",
        labelRes = R.string.backup_section_engagement_stats_name,
        descRes = R.string.backup_section_engagement_stats_desc,
        iconRes = R.drawable.rounded_monitoring_24
    ),
    PLAYBACK_HISTORY(
        key = "playback_history",
        labelRes = R.string.backup_section_playback_history_name,
        descRes = R.string.backup_section_playback_history_desc,
        iconRes = R.drawable.rounded_schedule_24
    ),
    QUICK_FILL(
        key = "quick_fill",
        labelRes = R.string.backup_section_quick_fill_name,
        descRes = R.string.backup_section_quick_fill_desc,
        iconRes = R.drawable.rounded_instant_mix_24,
        sinceVersion = 3
    ),
    ARTIST_IMAGES(
        key = "artist_images",
        labelRes = R.string.backup_section_artist_images_name,
        descRes = R.string.backup_section_artist_images_desc,
        iconRes = R.drawable.rounded_person_24,
        sinceVersion = 3
    ),
    EQUALIZER(
        key = "equalizer",
        labelRes = R.string.backup_section_equalizer_name,
        descRes = R.string.backup_section_equalizer_desc,
        iconRes = R.drawable.rounded_surround_sound_24,
        sinceVersion = 3
    ),
    AI_USAGE_LOGS(
        key = "ai_usage_logs",
        labelRes = R.string.backup_section_ai_usage_logs_name,
        descRes = R.string.backup_section_ai_usage_logs_desc,
        iconRes = R.drawable.rounded_monitoring_24,
        sinceVersion = 4
    ),
    COOKIES(
        key = "cookies",
        labelRes = R.string.backup_section_cookies_name,
        descRes = R.string.backup_section_cookies_desc,
        iconRes = R.drawable.rounded_key_vertical_24,
        sinceVersion = 4
    );

    /** 模块显示名（跟随当前语言）。 */
    val label: String
        get() = AppLocaleManager.getString(labelRes)

    /** 模块说明（跟随当前语言）。 */
    val description: String
        get() = AppLocaleManager.getString(descRes)

    companion object {
        val defaultSelection: Set<BackupSection> = entries.toSet()

        fun fromKey(key: String): BackupSection? = entries.find { it.key == key }
    }
}
