package com.theveloper.pixelplay.presentation.navigation

import androidx.compose.runtime.Immutable


@Immutable
sealed class Screen(val route: String) {
    object Home : Screen("home")
    object Search : Screen("search")
    object Library : Screen("library")
    object Settings : Screen("settings")
    object Accounts : Screen("settings_accounts")
    object SourceMarket : Screen("source_market")
    object SettingsCategory : Screen("settings_category/{categoryId}?highlight={highlight}") {
        fun createRoute(categoryId: String, highlight: String? = null) =
            "settings_category/$categoryId" + (highlight?.let { "?highlight=${android.net.Uri.encode(it)}" } ?: "")
    }
    object PaletteStyle : Screen("palette_style_settings")
    object PlayerProgressStyle : Screen("player_progress_style_settings")
    /** 播器与歌词外观：顶部固定实时预览 + 下方可滚动选项 */
    object PlayerLyricsAppearance : Screen("player_lyrics_appearance")
    /** 可视化设置与全屏可视化 */
    object VisualizerSettings : Screen("visualizer_settings")
    object Visualizer : Screen("visualizer")
    /** 音乐书签（上游全屏文件夹列表 / 文件夹详情） */
    object AudioBookmarks : Screen("audio_bookmarks")
    object AudioBookmarkFolder : Screen("audio_bookmarks/{songId}") {
        fun createRoute(songId: String) =
            "audio_bookmarks/${android.net.Uri.encode(songId)}"
    }
    /** 下载管理（下载队列 / 进行中 / 已完成） */
    object DownloadManager : Screen("download_manager")
    /** 插件中心：已安装 / 商店 / 插件详情 */
    object PluginCenter : Screen("plugin_center")
    object Experimental : Screen("experimental_settings")
    object NavBarCrRad : Screen("nav_bar_corner_radius")
    object PlaylistDetail : Screen("playlist_detail/{playlistId}") {
        fun createRoute(playlistId: String) = "playlist_detail/$playlistId"
    }

    object DailyMixScreen : Screen("daily_mix")
    object AiMixScreen : Screen("ai_mix")
    object SmartMixScreen : Screen("smart_mix")
    /** Bit 智能体对话页（未授权时在同一页内完成授权引导）。 */
    object Bit : Screen("bit")
    /** Bit 智能体设置页：授权状态、模型、能力与会话管理。 */
    object BitSettings : Screen("bit_settings")
    /** 听歌数据研究计划：协议阅读（consent=true 时携带「同意并继续」） */
    object ResearchLegal : Screen("research_legal?consent={consent}") {
        fun createRoute(consentMode: Boolean) = "research_legal?consent=$consentMode"
    }
    /** 听歌数据研究计划：独立活动公告页 */
    object ResearchNotices : Screen("research_notices")
    object DailyRecommendScreen : Screen("daily_recommend")
    object ToplistDetail : Screen("toplist_detail/{entryId}") {
        fun createRoute(entryId: String) = "toplist_detail/$entryId"
    }
    object RecentlyPlayed : Screen("recently_played")
    object HomeFeedTracks : Screen("home_feed_tracks/{section}") {
        fun createRoute(section: String) = "home_feed_tracks/$section"
    }

    /** 首页在线推荐卡片的分区 id（与 HomeScreen 卡片 id 保持一致）。 */
    object HomeFeedSection {
        const val DAILY_RECOMMEND = "daily_recommend"
        const val FOR_YOU = "for_you"
        const val TODAY_TRENDING = "today_trending"
        const val TODAY_HOT = "today_hot"
    }
    object Stats : Screen("stats")
    /** 年度听歌报告：本地计算 + HTML 全屏渲染 */
    object AnnualReport : Screen("annual_report/{year}") {
        fun createRoute(year: Int) = "annual_report/$year"
    }
    object GenreDetail : Screen("genre_detail/{genreId}") { // New screen
        fun createRoute(genreId: String) = "genre_detail/$genreId"
    }
    object DJSpace : Screen("dj_space")
    // La ruta base es "album_detail". La ruta completa con el argumento se define en AppNavigation.
    object AlbumDetail : Screen("album_detail/{albumId}") {
        // Función de ayuda para construir la ruta de navegación con el ID del álbum.
        fun createRoute(albumId: Long) = "album_detail/$albumId"
    }

    object ArtistDetail : Screen("artist_detail/{artistId}") {
        fun createRoute(artistId: Long) = "artist_detail/$artistId"
    }

    // 网易云歌手主页 - 通过 netease artist id 获取歌曲和专辑
    object ArtistHomepage : Screen("artist_homepage/{artistId}") {
        fun createRoute(artistId: Long) = "artist_homepage/$artistId"
    }

    object EditTransition : Screen("edit_transition?playlistId={playlistId}") {
        fun createRoute(playlistId: String?) =
            if (playlistId != null) "edit_transition?playlistId=$playlistId" else "edit_transition"
    }

    /** 智能过渡设置页（模式 / 时长 / 混音开关）。 */
    object TransitionSettings : Screen("transition_settings")

    object About : Screen("about")
    object EasterEgg : Screen("easter_egg")

    object ArtistSettings : Screen("artist_settings")
    object DelimiterConfig : Screen("delimiter_config")
    object WordDelimiterConfig : Screen("word_delimiter_config")
    object ArtistWhitelistConfig : Screen("artist_whitelist_config")
    object Equalizer : Screen("equalizer")
    object DeviceCapabilities : Screen("device_capabilities")
    object NeteaseDashboard : Screen("netease_dashboard")
    object Messages : Screen("messages")
    object Chat : Screen("chat/{userId}?name={name}&avatar={avatar}") {
        fun createRoute(userId: Long, name: String, avatar: String?): String =
            "chat/$userId?name=${android.net.Uri.encode(name)}&avatar=${android.net.Uri.encode(avatar.orEmpty())}"
    }
    object QqMusicDashboard : Screen("qqmusic_dashboard")
    object NavidromeDashboard : Screen("navidrome_dashboard")
    object JellyfinDashboard : Screen("jellyfin_dashboard")
    object BilibiliFavorites : Screen("bilibili_favorites")
    object KugouDashboard : Screen("kugou_dashboard")

    object CloudMusicSettings : Screen("cloud_music_settings")
    object DotDeviceSettings : Screen("dot_device_settings")
    // ⚡ 人声分离结果页：试听 / 导出 / 分享 / 删除 / 继续被中断的任务
    object AiSeparations : Screen("ai_separations")
    // ⚡ 集中缓存管理 / 诊断日志查看与导出
    object CacheManagement : Screen("cache_management")
    object LogViewer : Screen("log_viewer")
    object Roaming : Screen("roaming_action")
    object Radio : Screen("radio")

    // ⚡ 听书（酷狗长音频）：书架 → 免费书库 / 搜索 → 专辑详情（章节播放）
    object Audiobook : Screen("audiobook")
    object AudiobookLibrary : Screen("audiobook_library")
    object AudiobookSearch : Screen("audiobook_search")
    object AudiobookAlbum :
        Screen("audiobook_album/{albumId}?title={title}&cover={cover}&author={author}&count={count}") {
        fun createRoute(
            albumId: String,
            title: String,
            coverUrl: String?,
            author: String?,
            chapterCount: Int,
        ): String =
            "audiobook_album/${android.net.Uri.encode(albumId)}" +
                "?title=${android.net.Uri.encode(title)}" +
                "&cover=${android.net.Uri.encode(coverUrl.orEmpty())}" +
                "&author=${android.net.Uri.encode(author.orEmpty())}" +
                "&count=$chapterCount"
    }
}
