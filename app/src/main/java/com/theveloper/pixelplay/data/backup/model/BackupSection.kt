package com.theveloper.pixelplay.data.backup.model

import androidx.annotation.StringRes
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.utils.AppLocaleManager

/**
 * 备份模块清单（v4，18 个规范化模块）。
 *
 * 名称与描述**必须走字符串资源**（[label] / [description] 是取资源的计算属性）。
 * key 与 iOS 端逐字一致，见 docs/backup-format-v4.md。
 *
 * 旧的 v3 key（global_settings / quick_fill / equalizer / transitions /
 * engagement_stats / artist_images / ai_usage_logs / cookies）不再出现在枚举里，
 * 但仍可被旧文件读取（由 [com.theveloper.pixelplay.data.backup.format.LegacyPayloadMapper] 映射）。
 */
enum class BackupSection(
    val key: String,
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int,
    val iconRes: Int,
    val group: BackupGroup,
    val sensitive: Boolean = false
) {
    LIBRARY(
        key = "library",
        labelRes = R.string.backup_section_library_name,
        descRes = R.string.backup_section_library_desc,
        iconRes = R.drawable.rounded_library_music_24,
        group = BackupGroup.LIBRARY_PLAYBACK
    ),
    PLAYLISTS(
        key = "playlists",
        labelRes = R.string.backup_section_playlists_name,
        descRes = R.string.backup_section_playlists_desc,
        iconRes = R.drawable.rounded_playlist_play_24,
        group = BackupGroup.LIBRARY_PLAYBACK
    ),
    FAVORITES(
        key = "favorites",
        labelRes = R.string.backup_section_favorites_name,
        descRes = R.string.backup_section_favorites_desc,
        iconRes = R.drawable.rounded_favorite_24,
        group = BackupGroup.LIBRARY_PLAYBACK
    ),
    PLAYBACK_HISTORY(
        key = "playback_history",
        labelRes = R.string.backup_section_playback_history_name,
        descRes = R.string.backup_section_playback_history_desc,
        iconRes = R.drawable.rounded_schedule_24,
        group = BackupGroup.LIBRARY_PLAYBACK
    ),
    LISTENING_STATS(
        key = "listening_stats",
        labelRes = R.string.backup_section_listening_stats_name,
        descRes = R.string.backup_section_listening_stats_desc,
        iconRes = R.drawable.rounded_monitoring_24,
        group = BackupGroup.LIBRARY_PLAYBACK
    ),
    LYRICS(
        key = "lyrics",
        labelRes = R.string.backup_section_lyrics_name,
        descRes = R.string.backup_section_lyrics_desc,
        iconRes = R.drawable.rounded_lyrics_24,
        group = BackupGroup.LIBRARY_PLAYBACK
    ),
    SEARCH_HISTORY(
        key = "search_history",
        labelRes = R.string.backup_section_search_history_name,
        descRes = R.string.backup_section_search_history_desc,
        iconRes = R.drawable.rounded_search_24,
        group = BackupGroup.LIBRARY_PLAYBACK
    ),
    SETTINGS(
        key = "settings",
        labelRes = R.string.backup_section_settings_name,
        descRes = R.string.backup_section_settings_desc,
        iconRes = R.drawable.rounded_settings_24,
        group = BackupGroup.PREFERENCES
    ),
    AI(
        key = "ai",
        labelRes = R.string.backup_section_ai_name,
        descRes = R.string.backup_section_ai_desc,
        iconRes = R.drawable.rounded_monitoring_24,
        group = BackupGroup.AI_SMART
    ),
    BIT(
        key = "bit",
        labelRes = R.string.backup_section_bit_name,
        descRes = R.string.backup_section_bit_desc,
        iconRes = R.drawable.rounded_person_24,
        group = BackupGroup.AI_SMART
    ),
    ANNUAL_REPORT(
        key = "annual_report",
        labelRes = R.string.backup_section_annual_report_name,
        descRes = R.string.backup_section_annual_report_desc,
        iconRes = R.drawable.rounded_calendar_view_week_24,
        group = BackupGroup.AI_SMART
    ),
    ARRAY(
        key = "array",
        labelRes = R.string.backup_section_array_name,
        descRes = R.string.backup_section_array_desc,
        iconRes = R.drawable.rounded_align_justify_space_even_24,
        group = BackupGroup.AI_SMART
    ),
    RESEARCH(
        key = "research",
        labelRes = R.string.backup_section_research_name,
        descRes = R.string.backup_section_research_desc,
        iconRes = R.drawable.rounded_monitoring_24,
        group = BackupGroup.ACCOUNT_ECOSYSTEM
    ),
    INTEGRATIONS(
        key = "integrations",
        labelRes = R.string.backup_section_integrations_name,
        descRes = R.string.backup_section_integrations_desc,
        iconRes = R.drawable.rounded_settings_24,
        group = BackupGroup.ACCOUNT_ECOSYSTEM
    ),
    PLUGINS(
        key = "plugins",
        labelRes = R.string.backup_section_plugins_name,
        descRes = R.string.backup_section_plugins_desc,
        iconRes = R.drawable.rounded_instant_mix_24,
        group = BackupGroup.ACCOUNT_ECOSYSTEM
    ),
    CREDENTIALS(
        key = "credentials",
        labelRes = R.string.backup_section_credentials_name,
        descRes = R.string.backup_section_credentials_desc,
        iconRes = R.drawable.rounded_key_vertical_24,
        group = BackupGroup.ACCOUNT_ECOSYSTEM,
        sensitive = true
    ),
    ASSETS(
        key = "assets",
        labelRes = R.string.backup_section_assets_name,
        descRes = R.string.backup_section_assets_desc,
        iconRes = R.drawable.rounded_folder_24,
        group = BackupGroup.RESOURCES
    ),
    APP_STATE(
        key = "app_state",
        labelRes = R.string.backup_section_app_state_name,
        descRes = R.string.backup_section_app_state_desc,
        iconRes = R.drawable.rounded_settings_24,
        group = BackupGroup.ACCOUNT_ECOSYSTEM
    );

    /** 模块显示名（跟随当前语言）。 */
    val label: String
        get() = AppLocaleManager.getString(labelRes)

    /** 模块说明（跟随当前语言）。 */
    val description: String
        get() = AppLocaleManager.getString(descRes)

    companion object {
        /** 默认全选；敏感模块（credentials）也默认勾选，导出前由 UI 显示风险提示。 */
        val defaultSelection: Set<BackupSection> = entries.toSet()

        /** 默认排除凭证（用于「无凭据」快捷导出场景）。 */
        val withoutCredentials: Set<BackupSection> = entries.filterNot { it.sensitive }.toSet()

        fun fromKey(key: String): BackupSection? = entries.find { it.key == key }
    }
}

/** UI 分组，与 iOS 备份页保持一致。 */
enum class BackupGroup(@StringRes val labelRes: Int) {
    LIBRARY_PLAYBACK(R.string.backup_group_library_playback),
    PREFERENCES(R.string.backup_group_preferences),
    AI_SMART(R.string.backup_group_ai_smart),
    ACCOUNT_ECOSYSTEM(R.string.backup_group_account_ecosystem),
    RESOURCES(R.string.backup_group_resources);

    /** 分组标题（跟随当前语言）。 */
    val label: String
        get() = AppLocaleManager.getString(labelRes)

    /** 该分组下的模块，顺序与 [BackupSection] 声明顺序一致。 */
    val sections: List<BackupSection>
        get() = BackupSection.entries.filter { it.group == this }
}
