package com.theveloper.pixelplay.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 自定义播放器背景的显示模式：
 *  - [Cover]：铺满（裁剪填满整个区域，保持比例）
 *  - [Stretch]：拉伸（完全拉伸到区域尺寸，比例可能变形）
 */
enum class PlayerBackgroundMode(val storageKey: String) {
    Cover("cover"),
    Stretch("stretch");

    companion object {
        fun fromStorageKey(key: String?): PlayerBackgroundMode =
            entries.firstOrNull { it.storageKey == key } ?: Cover
    }
}

@Singleton
class ThemePreferencesRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>
) {
    private object Keys {
        val PLAYER_THEME_PREFERENCE = stringPreferencesKey("player_theme_preference_v2")
        val ALBUM_ART_PALETTE_STYLE = stringPreferencesKey("album_art_palette_style_v1")
        val ALBUM_ART_COLOR_ACCURACY = intPreferencesKey("album_art_color_accuracy_v1")
        val CUSTOM_PALETTE_SEED_COLOR = intPreferencesKey("custom_palette_seed_color_v1")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode")
        // ⚡ 应用级调色盘开关：打开 = 使用自定义调色盘染色整个应用（播放器内部除外），
        //    关闭 = 跟随壁纸动态取色
        val APP_PALETTE_ENABLED = booleanPreferencesKey("app_palette_enabled_v1")
        // ⚡ 自定义播放器背景：开关 + 图片 URI + 显示模式 + 模糊半径（0=关闭，dp 值）（应用到播放器界面与歌词界面）
        val CUSTOM_PLAYER_BACKGROUND_ENABLED = booleanPreferencesKey("custom_player_background_enabled_v1")
        val CUSTOM_PLAYER_BACKGROUND_URI = stringPreferencesKey("custom_player_background_uri_v1")
        val CUSTOM_PLAYER_BACKGROUND_MODE = stringPreferencesKey("custom_player_background_mode_v1")
        val CUSTOM_PLAYER_BACKGROUND_BLUR = intPreferencesKey("custom_player_background_blur_v1")
        // ⚡ 播放器控键透明度（百分比，30-100，默认 100=不透明）（应用到播放器界面与歌词界面主控按钮）
        val CUSTOM_PLAYER_CONTROLS_OPACITY = intPreferencesKey("custom_player_controls_opacity_v1")
        // ⚡ 歌词界面上下两侧渐变遮罩开关
        val LYRICS_GRADIENT_OVERLAY_ENABLED = booleanPreferencesKey("lyrics_gradient_overlay_enabled_v1")
        // ⚡ 歌词界面纯色遮罩透明度（0~1，0=无遮罩）
        val LYRICS_SOLID_OVERLAY_ALPHA = floatPreferencesKey("lyrics_solid_overlay_alpha_v1")
        // ⚡ 沉浸式封面：暂停时是否收回封面（默认 true，保持原有播放展开 / 暂停收回的行为）
        val IMMERSIVE_PAUSE_SHRINK_TO_COVER = booleanPreferencesKey("immersive_pause_shrink_to_cover")
    }

    companion object {
        // ⚡ 应用字体默认值：主题默认字体（Google Sans Rounded）
        const val DEFAULT_APP_FONT_FAMILY = "DEFAULT"
        // ⚡ 应用字体（只作用于歌词之外的软件界面）：存储字体选择 key，
        //    "DEFAULT" = 主题默认（Google Sans Rounded），
        //    "CUSTOM:<fileName>" = 用户导入的自定义字体（filesDir/fonts/）
        val APP_FONT_FAMILY = stringPreferencesKey("app_font_family_v1")
        // 默认种子色：蓝色（避免 Android 10 等无系统取色时默认紫色）
        const val DEFAULT_CUSTOM_PALETTE_SEED = 0xFF2196F3.toInt()
        // ⚡ 自定义播放器背景模糊半径上限（dp）
        const val MAX_CUSTOM_BACKGROUND_BLUR = 30
        // ⚡ 播放器控键透明度范围（百分比）
        const val MIN_CUSTOM_CONTROLS_OPACITY = 30
        const val MAX_CUSTOM_CONTROLS_OPACITY = 100
        const val DEFAULT_CUSTOM_CONTROLS_OPACITY = 100
    }

    val appThemeModeFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.APP_THEME_MODE] ?: AppThemeMode.FOLLOW_SYSTEM
    }

    val playerThemePreferenceFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.PLAYER_THEME_PREFERENCE] ?: ThemePreference.ALBUM_ART
    }

    /**
     * 沉浸式封面在暂停时是否缩回封面。
     *
     * 默认 true，保持原有「播放展开 / 暂停收回」的行为；关闭后暂停仍保持沉浸封面，
     * 只是停止背景律动。仅在播放器主题选择 IMMERSIVE 时生效。
     */
    val immersivePauseShrinkToCoverFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.IMMERSIVE_PAUSE_SHRINK_TO_COVER] ?: true
    }

    val albumArtPaletteStyleFlow: Flow<AlbumArtPaletteStyle> = dataStore.data.map { preferences ->
        AlbumArtPaletteStyle.fromStorageKey(preferences[Keys.ALBUM_ART_PALETTE_STYLE])
    }

    val albumArtColorAccuracyFlow: Flow<Int> = dataStore.data.map { preferences ->
        AlbumArtColorAccuracy.clamp(preferences[Keys.ALBUM_ART_COLOR_ACCURACY] ?: AlbumArtColorAccuracy.DEFAULT)
    }

    val customPaletteSeedColorFlow: Flow<Int> = dataStore.data.map { preferences ->
        preferences[Keys.CUSTOM_PALETTE_SEED_COLOR] ?: DEFAULT_CUSTOM_PALETTE_SEED
    }

    // ⚡ 应用级调色盘开关（独立于播放器主题）
    val appPaletteEnabledFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.APP_PALETTE_ENABLED] ?: false
    }

    // ⚡ 应用字体（只作用于歌词之外的软件界面；歌词有独立的字体设置）
    val appFontFamilyFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[APP_FONT_FAMILY] ?: DEFAULT_APP_FONT_FAMILY
    }

    // ⚡ 自定义播放器背景（应用到播放器界面与歌词界面）
    val customPlayerBackgroundEnabledFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.CUSTOM_PLAYER_BACKGROUND_ENABLED] ?: false
    }
    val customPlayerBackgroundUriFlow: Flow<String?> = dataStore.data.map { preferences ->
        preferences[Keys.CUSTOM_PLAYER_BACKGROUND_URI]
    }
    val customPlayerBackgroundModeFlow: Flow<PlayerBackgroundMode> = dataStore.data.map { preferences ->
        PlayerBackgroundMode.fromStorageKey(preferences[Keys.CUSTOM_PLAYER_BACKGROUND_MODE])
    }
    val customPlayerBackgroundBlurRadiusFlow: Flow<Int> = dataStore.data.map { preferences ->
        preferences[Keys.CUSTOM_PLAYER_BACKGROUND_BLUR] ?: 0
    }

    // ⚡ 播放器控键透明度（百分比）与歌词渐变遮罩开关（应用到播放器界面与歌词界面）
    val customPlayerControlsOpacityFlow: Flow<Int> = dataStore.data.map { preferences ->
        preferences[Keys.CUSTOM_PLAYER_CONTROLS_OPACITY] ?: DEFAULT_CUSTOM_CONTROLS_OPACITY
    }
    val lyricsGradientOverlayEnabledFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.LYRICS_GRADIENT_OVERLAY_ENABLED] ?: true
    }
    val lyricsSolidOverlayAlphaFlow: Flow<Float> = dataStore.data.map {
        // 强制为 0%：忽略任何历史存储值（无论新老用户均统一为 0）
        0f
    }

    suspend fun setPlayerThemePreference(themeMode: String) =
        dataStore.edit { preferences ->
            preferences[Keys.PLAYER_THEME_PREFERENCE] = themeMode
        }

    suspend fun setImmersivePauseShrinkToCover(enabled: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.IMMERSIVE_PAUSE_SHRINK_TO_COVER] = enabled
        }

    suspend fun setAppThemeMode(themeMode: String) {
        dataStore.edit { preferences ->
            preferences[Keys.APP_THEME_MODE] = themeMode
        }
        mirrorAppThemeMode(themeMode)
    }

    suspend fun initializeAppThemeMode(themeMode: String) {
        dataStore.edit { preferences ->
            if (preferences[Keys.APP_THEME_MODE] == null) {
                preferences[Keys.APP_THEME_MODE] = themeMode
            }
        }
        mirrorAppThemeMode(appThemeModeFlow.first())
    }

    /**
     * 深色模式的同步快照，供冷启动首帧和窗口底色使用。
     *
     * DataStore 首次读盘在冷启动时不可控（偏好文件很大，之前等它读完再放行系统启动画面
     * 是冷启动可见耗时的主要来源），而 Compose 首帧必须立刻知道「App 是深色还是浅色」，
     * 否则 App 深色 + 系统浅色时首帧是浅色、DataStore 到了再翻转成深色。
     * 这里用一个独立的极小 SharedPreferences 文件做镜像，与 DataStore 同步写入。
     */
    fun appThemeModeSnapshot(): String =
        startupState.getString(STARTUP_KEY_APP_THEME_MODE, null) ?: AppThemeMode.FOLLOW_SYSTEM

    private fun mirrorAppThemeMode(mode: String) {
        runCatching {
            startupState.edit().putString(STARTUP_KEY_APP_THEME_MODE, mode).apply()
        }
    }

    private val startupState by lazy {
        context.getSharedPreferences(STARTUP_STATE_PREFS, Context.MODE_PRIVATE)
    }

    suspend fun setAlbumArtPaletteStyle(style: AlbumArtPaletteStyle) =
        dataStore.edit { preferences ->
            preferences[Keys.ALBUM_ART_PALETTE_STYLE] = style.storageKey
        }

    suspend fun setAlbumArtColorAccuracy(level: Int) =
        dataStore.edit { preferences ->
            preferences[Keys.ALBUM_ART_COLOR_ACCURACY] = AlbumArtColorAccuracy.clamp(level)
        }

    suspend fun setAlbumArtPaletteSettings(
        style: AlbumArtPaletteStyle,
        accuracyLevel: Int
    ) = dataStore.edit { preferences ->
        preferences[Keys.ALBUM_ART_PALETTE_STYLE] = style.storageKey
        preferences[Keys.ALBUM_ART_COLOR_ACCURACY] = AlbumArtColorAccuracy.clamp(accuracyLevel)
    }

    suspend fun setCustomPaletteSeedColor(seedColor: Int) =
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PALETTE_SEED_COLOR] = seedColor
        }

    suspend fun setAppPaletteEnabled(enabled: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.APP_PALETTE_ENABLED] = enabled
        }

    // ⚡ 设置应用字体（只作用于歌词之外的软件界面）
    suspend fun setAppFontFamily(familyKey: String) =
        dataStore.edit { preferences ->
            if (familyKey == DEFAULT_APP_FONT_FAMILY) {
                preferences.remove(APP_FONT_FAMILY)
            } else {
                preferences[APP_FONT_FAMILY] = familyKey
            }
        }

    suspend fun setCustomPlayerBackgroundEnabled(enabled: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PLAYER_BACKGROUND_ENABLED] = enabled
        }

    suspend fun setCustomPlayerBackgroundUri(uri: String?) =
        dataStore.edit { preferences ->
            if (uri.isNullOrBlank()) {
                preferences.remove(Keys.CUSTOM_PLAYER_BACKGROUND_URI)
            } else {
                preferences[Keys.CUSTOM_PLAYER_BACKGROUND_URI] = uri
            }
        }

    /** 原子设置图片与开关，避免出现「已启用但还没有图片」的短暂空背景。 */
    suspend fun setCustomPlayerBackground(uri: String?, enabled: Boolean) =
        dataStore.edit { preferences ->
            if (uri.isNullOrBlank()) {
                preferences.remove(Keys.CUSTOM_PLAYER_BACKGROUND_URI)
            } else {
                preferences[Keys.CUSTOM_PLAYER_BACKGROUND_URI] = uri
            }
            preferences[Keys.CUSTOM_PLAYER_BACKGROUND_ENABLED] = enabled
        }

    suspend fun setCustomPlayerBackgroundMode(mode: PlayerBackgroundMode) =
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PLAYER_BACKGROUND_MODE] = mode.storageKey
        }

    suspend fun setCustomPlayerBackgroundBlurRadius(radius: Int) =
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PLAYER_BACKGROUND_BLUR] = radius.coerceIn(0, MAX_CUSTOM_BACKGROUND_BLUR)
        }

    suspend fun setCustomPlayerControlsOpacity(opacity: Int) =
        dataStore.edit { preferences ->
            preferences[Keys.CUSTOM_PLAYER_CONTROLS_OPACITY] =
                opacity.coerceIn(MIN_CUSTOM_CONTROLS_OPACITY, MAX_CUSTOM_CONTROLS_OPACITY)
        }

    suspend fun setLyricsGradientOverlayEnabled(enabled: Boolean) =
        dataStore.edit { preferences ->
            preferences[Keys.LYRICS_GRADIENT_OVERLAY_ENABLED] = enabled
        }

    suspend fun setLyricsSolidOverlayAlpha(alpha: Float) =
        dataStore.edit { preferences ->
            preferences[Keys.LYRICS_SOLID_OVERLAY_ALPHA] = alpha.coerceIn(0f, 1f)
        }

    /**
     * ⚡ 旧版迁移：v9.3 之前"播放器自定义调色盘"（CUSTOM_PALETTE）会同时染色整个应用。
     *   新版本调色盘与应用主题解耦，播放器不再拥有自定义调色盘选项。
     *   迁移策略：播放器主题回落为封面取色；若用户此前选过自定义调色盘，
     *   则自动打开应用级调色盘（沿用同一种子色），保持应用配色连续。
     */
    suspend fun migrateLegacyPlayerPaletteToAppPalette() {
        val current = dataStore.data.first()
        if (current[Keys.PLAYER_THEME_PREFERENCE] != ThemePreference.CUSTOM_PALETTE) return
        dataStore.edit { preferences ->
            if (preferences[Keys.APP_PALETTE_ENABLED] == null) {
                preferences[Keys.APP_PALETTE_ENABLED] = true
            }
            preferences[Keys.PLAYER_THEME_PREFERENCE] = ThemePreference.ALBUM_ART
        }
    }
}

/** 深色模式同步镜像所在的 SharedPreferences：只放首帧前必须同步拿到的值，文件保持极小。 */
private const val STARTUP_STATE_PREFS = "startup_state"
private const val STARTUP_KEY_APP_THEME_MODE = "app_theme_mode"
