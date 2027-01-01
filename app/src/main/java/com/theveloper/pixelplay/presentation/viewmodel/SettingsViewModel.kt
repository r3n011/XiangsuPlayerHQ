package com.theveloper.pixelplay.presentation.viewmodel

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.backup.BackupManager
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupFormat
import com.theveloper.pixelplay.data.backup.model.BackupOperationType
import com.theveloper.pixelplay.data.backup.model.BackupTransferProgressUpdate
import com.theveloper.pixelplay.data.backup.model.BackupHistoryEntry
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.RestorePlan
import com.theveloper.pixelplay.data.backup.model.RestoreResult
import com.theveloper.pixelplay.data.backup.model.ValidationError
import com.theveloper.pixelplay.data.preferences.AppThemeMode
import com.theveloper.pixelplay.data.preferences.BackgroundStyle
import com.theveloper.pixelplay.data.preferences.CarouselStyle
import com.theveloper.pixelplay.data.preferences.LibraryNavigationMode
import com.theveloper.pixelplay.data.preferences.ThemePreference
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.database.AiUsageDao
import com.theveloper.pixelplay.data.database.AiUsageEntity
import com.theveloper.pixelplay.data.lx.LxJsEngine
import com.theveloper.pixelplay.data.preferences.AiPreferencesRepository
import com.theveloper.pixelplay.data.preferences.AlbumArtQuality
import com.theveloper.pixelplay.data.preferences.MusicQuality
import com.theveloper.pixelplay.data.preferences.MusicQualityCatalog
import com.theveloper.pixelplay.data.preferences.AlbumArtColorAccuracy
import com.theveloper.pixelplay.data.preferences.AlbumArtPaletteStyle
import com.theveloper.pixelplay.data.preferences.AppLanguage
import com.theveloper.pixelplay.data.preferences.CollagePattern
import com.theveloper.pixelplay.data.preferences.FullPlayerLoadingTweaks
import com.theveloper.pixelplay.data.preferences.ThemePreferencesRepository
import com.theveloper.pixelplay.data.preferences.PlayerBackgroundMode
import com.theveloper.pixelplay.data.preferences.TabletPlayerLayout
import com.theveloper.pixelplay.data.preferences.PlayerStyle
import com.theveloper.pixelplay.data.preferences.PlaybackExtrasPreferences
import com.theveloper.pixelplay.data.preferences.LongAudioResumeMode
import com.theveloper.pixelplay.data.preferences.LongAudioResumeSettings
import com.theveloper.pixelplay.data.preferences.SurroundDownmixLevel
import com.theveloper.pixelplay.data.preferences.AutoPlaySource
import com.theveloper.pixelplay.data.preferences.PlayPauseFadeDurations
import com.theveloper.pixelplay.data.preferences.ShuffleMode
import com.theveloper.pixelplay.data.preferences.AudioOutputMode
import com.theveloper.pixelplay.presentation.components.PlayerProgressStyle
import com.theveloper.pixelplay.presentation.components.PlayerThumbStyle
import com.theveloper.pixelplay.data.repository.LyricsRepository
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.model.LyricsSourcePreference
import com.theveloper.pixelplay.data.worker.SyncManager
import com.theveloper.pixelplay.data.worker.SyncProgress
import com.theveloper.pixelplay.utils.TranscodeCacheManager
import com.theveloper.pixelplay.utils.TranscodeProgressManager
import com.theveloper.pixelplay.utils.WavConversionDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.preferences.NavBarStyle
import com.theveloper.pixelplay.data.preferences.CenterNavButtonMode
import com.theveloper.pixelplay.data.ai.GeminiModel
import com.theveloper.pixelplay.data.ai.provider.AiClientFactory
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import com.theveloper.pixelplay.data.preferences.LaunchTab
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.service.player.HiFiCapabilityChecker
import com.theveloper.pixelplay.utils.AppLocaleManager
import java.io.File

data class SettingsUiState(
    val isLoadingDirectories: Boolean = false,
    val appLanguageTag: String = AppLanguage.SYSTEM.tag,
    val appThemeMode: String = AppThemeMode.FOLLOW_SYSTEM,
    val playerThemePreference: String = ThemePreference.ALBUM_ART,
    val albumArtPaletteStyle: AlbumArtPaletteStyle = AlbumArtPaletteStyle.default,
    val albumArtColorAccuracy: Int = AlbumArtColorAccuracy.DEFAULT,
    val customPaletteSeedColor: Color = Color(ThemePreferencesRepository.DEFAULT_CUSTOM_PALETTE_SEED),
    // ⚡ 应用级调色盘开关：关闭 = 壁纸取色，打开 = 自定义调色盘染色整个应用（播放器内部除外）
    val appPaletteEnabled: Boolean = false,
    // ⚡ 应用字体（只作用于歌词之外的软件界面；歌词字体独立设置）
    val appFontFamily: String = ThemePreferencesRepository.DEFAULT_APP_FONT_FAMILY,
    // ⚡ 自定义播放器背景：开关 + 图片 URI + 显示模式 + 模糊半径（0=关闭）（应用到播放器界面与歌词界面）
    val customPlayerBackgroundEnabled: Boolean = false,
    val customPlayerBackgroundUri: String? = null,
    val customPlayerBackgroundMode: PlayerBackgroundMode = PlayerBackgroundMode.Cover,
    val customPlayerBackgroundBlurRadius: Int = 0,
    // ⚡ 播放器控键透明度（百分比，30-100，默认 100=不透明）与歌词渐变遮罩开关
    val customPlayerControlsOpacity: Int = 100,
    val lyricsGradientOverlayEnabled: Boolean = true,
    val lyricsSolidOverlayAlpha: Float = 0f,
    val mockGenresEnabled: Boolean = false,
    val navBarCornerRadius: Int = 32,
    val navBarStyle: String = NavBarStyle.DEFAULT,
    val navBarCompactMode: Boolean = false,
    val carouselStyle: String = CarouselStyle.NO_PEEK,
    val libraryNavigationMode: String = LibraryNavigationMode.TAB_ROW,
    val launchTab: String = LaunchTab.HOME,
    val keepPlayingInBackground: Boolean = true,
    val disableCastAutoplay: Boolean = false,
    val pauseOnVolumeZero: Boolean = false,
    val resumeOnHeadsetReconnect: Boolean = false,
    // 音频焦点
    val focusPauseOnTransientLoss: Boolean = true,
    val focusPauseOnPermanentLoss: Boolean = false,
    val focusResumeAfterGain: Boolean = false,
    val focusDuckOnTransientLoss: Boolean = false,
    val focusResumeAfterCall: Boolean = true,
    val showQueueHistory: Boolean = true,
    val isCrossfadeEnabled: Boolean = false,
    val hiFiModeEnabled: Boolean = false,
    val hiFiModeDeviceSupported: Boolean = true,
    val usbExclusiveModeEnabled: Boolean = false,
    val currentUsbDeviceName: String? = null,
    val aaudioEnabled: Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O,
    val usbOutputBitDepthBits: Int = 32,
    val musicQualityValue: String = MusicQuality.HIGH.lxValue,
    val availableMusicQualities: List<String> = MusicQualityCatalog.FALLBACK,
    val crossfadeDuration: Int = 2000,
    val persistentShuffleEnabled: Boolean = false,
    val folderBackGestureNavigation: Boolean = true,
    val lyricsSourcePreference: LyricsSourcePreference = LyricsSourcePreference.EMBEDDED_FIRST,
    val autoScanLrcFiles: Boolean = false,
    val bluetoothLyricsEnabled: Boolean = false,
    // ⚡ 对外广播歌词：开启后系统媒体歌名实时刷新为当前歌词（应用外显示歌词）
    val externalLyricsBroadcastEnabled: Boolean = false,
    val lyricsFontSize: String = "DEFAULT",
    val blockedDirectories: Set<String> = emptySet(),
    val availableModels: List<GeminiModel> = emptyList(),
    val isLoadingModels: Boolean = false,
    val modelsFetchError: String? = null,
    val appRebrandDialogShown: Boolean = false,
    val beta05CleanInstallDisclaimerDismissed: Boolean? = null,
    val fullPlayerLoadingTweaks: FullPlayerLoadingTweaks = FullPlayerLoadingTweaks(),
    val showPlayerFileInfo: Boolean = true,
    val showPlaybackSpeedButton: Boolean = true,
    val pitchFollowSpeed: Boolean = true,
    // Developer Options
    val albumArtQuality: AlbumArtQuality = AlbumArtQuality.MEDIUM,
    val albumArtCacheLimitMb: Int = 200,
    val tapBackgroundClosesPlayer: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val immersiveLyricsEnabled: Boolean = false,
    val immersiveLyricsTimeout: Long = 4000L,
    // ⚡ 歌词界面自动沉浸后不放大歌词字体（默认关闭 = 沉浸时仍 ×1.25）
    val immersiveLyricsKeepFontSize: Boolean = false,
    // ⚡ Apple Music 动态封面（Canvas）：默认开启（会产生少量在线请求）
    val appleCanvasEnabled: Boolean = true,
    // ⚡ 控制按钮玻璃模糊背景（默认关闭）
    val playerGlassControls: Boolean = false,
    val useAnimatedLyrics: Boolean = true,
    val animatedLyricsBlurEnabled: Boolean = true,
    val animatedLyricsBlurStrength: Float = 1f,
    val lyricsVibrantBackgroundEnabled: Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R,
    val playerVibrantBackgroundEnabled: Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R,
    /** 背景样式三选一（绚丽 / 取色 / 纯色），播放器与歌词页分开 */
    val playerBackgroundStyle: BackgroundStyle = BackgroundStyle.VIBRANT,
    val lyricsBackgroundStyle: BackgroundStyle = BackgroundStyle.VIBRANT,
    /** 按钮 / 文字强制黑白（跟随主题明暗），默认关闭 */
    val playerMonoContentColors: Boolean = false,
    val lyricsMonoContentColors: Boolean = false,
    val disableBlurAllOver: Boolean = false,
    val useNewTopBar: Boolean = true,
    val navBarBlurEnabled: Boolean = true,
    val backupInfoDismissed: Boolean = false,
    val isDataTransferInProgress: Boolean = false,
    val restorePlan: RestorePlan? = null,
    val restoreResult: RestoreResult? = null,
    val backupEntryEstimates: Map<BackupSection, Int> = emptyMap(),
    val backupHistory: List<BackupHistoryEntry> = emptyList(),
    val backupValidationErrors: List<ValidationError> = emptyList(),
    val isInspectingBackup: Boolean = false,
    val collagePattern: CollagePattern = CollagePattern.default,
    val homeTopStyle: String = com.theveloper.pixelplay.data.preferences.HOME_TOP_STYLE_COLLAGE,
    val collageAutoRotate: Boolean = false,
    val minSongDuration: Int = 10000,
    val minTracksPerAlbum: Int = 1,
    val replayGainEnabled: Boolean = false,
    val replayGainUseAlbumGain: Boolean = false,
    val keepScreenAwakeWhilePlaying: Boolean = false,
    val longAudioResumeSettings: LongAudioResumeSettings = LongAudioResumeSettings(),
    val surroundDownmixLevel: SurroundDownmixLevel = SurroundDownmixLevel.CLIP_SAFE,
    val loudnessAnalysisEnabled: Boolean = false,
    val skipSilenceEnabled: Boolean = false,
    val rhythmHapticsEnabled: Boolean = false,
    val bitHolidayPreview: String = "auto",
    val bluetoothAutoPlay: Boolean = false,
    val bluetoothAutoPlaySource: AutoPlaySource = AutoPlaySource.DEFAULT,
    val qsTilePlaySource: AutoPlaySource = AutoPlaySource.DEFAULT,
    val allowAutomationApps: Boolean = false,
    val smartCrossfadeEnabled: Boolean = false,
    val playPauseFadeDurations: PlayPauseFadeDurations = PlayPauseFadeDurations(),
    val shuffleMode: ShuffleMode = ShuffleMode.CURRENT_QUEUE,
    val shuffleFavorLiked: Boolean = false,
    val shuffleSpreadArtists: Boolean = false,
    val searchContinuousPlayback: Boolean = false,
    val circularQueuePlayback: Boolean = false,
    val keepPlayingSimilarSongs: Boolean = false,
    val audioOutputMode: AudioOutputMode = AudioOutputMode.SYSTEM_DEFAULT,
    val miniPlayerSwipeToSkip: Boolean = true,
    val swipeToQueueAction: com.theveloper.pixelplay.data.preferences.SwipeToQueueAction =
        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.DEFAULT,
    val songTapAction: com.theveloper.pixelplay.data.preferences.SongTapAction =
        com.theveloper.pixelplay.data.preferences.SongTapAction.DEFAULT,
    val songMenu: com.theveloper.pixelplay.data.preferences.SongMenu =
        com.theveloper.pixelplay.data.preferences.SongMenu.DEFAULT,
    val autoplayOnSkip: Boolean = false,
    val previousButtonBehavior: com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior =
        com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior.DEFAULT,
    val chapterSkipEnabled: Boolean = true,
    val isSafeTokenLimitEnabled: Boolean = true,
    val showScrollbar: Boolean = true,
    val songFilterEnabled: Boolean = false,
    val songFilterKeywords: List<UserPreferencesRepository.SongFilterKeyword> = emptyList(),
    val showLyricsTrackInfo: Boolean = true,
    val transportControlsFlatStyle: Boolean = false,
    val carModeEnabled: Boolean = false,
    /** 竖屏强制平板布局：竖屏下也用左侧导航栏 + 平板内容排版。 */
    val forceTabletLayout: Boolean = false,
    /** 「软件缩放」百分比（只改变本 App 的排版尺寸，默认 100）。 */
    val uiScale: Int = UserPreferencesRepository.UI_SCALE_DEFAULT,
    // 悬浮歌词（桌面歌词）
    val floatingLyricsEnabled: Boolean = false,
    val floatingLyricsLineMode: String = UserPreferencesRepository.FLOATING_LYRICS_LINE_MODE_DOUBLE,
    val floatingLyricsLocked: Boolean = false,
    val floatingLyricsEdgeSnap: Boolean = true,
    val floatingLyricsAnimations: Boolean = true,
    val floatingLyricsScale: Int = UserPreferencesRepository.FLOATING_LYRICS_SCALE_DEFAULT,
    val floatingLyricsBackgroundAlpha: Int = UserPreferencesRepository.FLOATING_LYRICS_BG_ALPHA_DEFAULT,
    val glyphMatrixEnabled: Boolean = false,
    val glyphMatrixDisplayMode: String = "NOW_PLAYING",
    val centerNavButtonMode: CenterNavButtonMode = CenterNavButtonMode.DISCOVER,
    val discoverShowRoaming: Boolean = true,
    val discoverShowRadio: Boolean = true,
    val discoverShowAi: Boolean = true,
    /** 首次打开时「还没导入 JS 音源」的提示是否已经提示过 */
    val lxSourcePromptDismissed: Boolean = false,
    /** 开发者选项：强制低版本（软件）模糊 */
    val forceSoftwareBlur: Boolean = false,
    val downloadPath: String = Environment.DIRECTORY_MUSIC,
    val transcodeStrategy: UserPreferencesRepository.TranscodeStrategy = UserPreferencesRepository.TranscodeStrategy.STREAMING,
    val transcodeCacheSizeLimitMb: Int = UserPreferencesRepository.DEFAULT_TRANSCODE_CACHE_LIMIT_MB,
    val transcodeAutoCleanupEnabled: Boolean = true,
    val transcodeCleanupThresholdPercent: Int = 80,
    val tabletPlayerLayout: TabletPlayerLayout = TabletPlayerLayout.VERTICAL,
    val playerStyle: PlayerStyle = PlayerStyle.CLASSIC,
    val playerAccentBackground: Boolean = false,
    val playerMergeControls: Boolean = false,
    // ⚡ Expressive 图形库（MaterialShapes ID）
    val expressivePlayerArtShape: String = "BUN",
    val expressivePlayerControlsShape: String = "COOKIE_12",
    val expressiveMiniPlayerShape: String = "COOKIE_4",
)

data class FailedSongInfo(
    val id: String,
    val title: String,
    val artist: String
)

data class LyricsRefreshProgress(
    val totalSongs: Int = 0,
    val currentCount: Int = 0,
    val savedCount: Int = 0,
    val notFoundCount: Int = 0,
    val skippedCount: Int = 0,
    val isComplete: Boolean = false,
    val failedSongs: List<FailedSongInfo> = emptyList()
) {
    val hasProgress: Boolean get() = totalSongs > 0
    val progress: Float get() = if (totalSongs > 0) currentCount.toFloat() / totalSongs else 0f
    val hasFailedSongs: Boolean get() = failedSongs.isNotEmpty()
}

// Helper classes for consolidated combine() collectors to reduce coroutine overhead
private sealed interface SettingsUiUpdate {
    data class Group1(
        val appRebrandDialogShown: Boolean,
        val appThemeMode: String,
        val playerThemePreference: String,
        val albumArtPaletteStyle: AlbumArtPaletteStyle,
        val albumArtColorAccuracy: Int,
        val customPaletteSeedColor: Color,
        val appPaletteEnabled: Boolean,
        val appFontFamily: String,
        val customPlayerBackgroundEnabled: Boolean,
        val customPlayerBackgroundUri: String?,
        val customPlayerBackgroundMode: PlayerBackgroundMode,
        val customPlayerBackgroundBlurRadius: Int,
        val customPlayerControlsOpacity: Int,
        val lyricsGradientOverlayEnabled: Boolean,
        val mockGenresEnabled: Boolean,
        val navBarCornerRadius: Int,
        val navBarStyle: String,
        val navBarCompactMode: Boolean,
        val libraryNavigationMode: String,
        val carouselStyle: String,
        val launchTab: String,
        val showPlayerFileInfo: Boolean,
        val showPlaybackSpeedButton: Boolean,
        val pitchFollowSpeed: Boolean,
        val tabletPlayerLayout: TabletPlayerLayout,
        val playerStyle: PlayerStyle,
        val playerAccentBackground: Boolean,
        val playerMergeControls: Boolean
    ) : SettingsUiUpdate
    
    data class Group2(
        val keepPlayingInBackground: Boolean,
        val disableCastAutoplay: Boolean,
        val pauseOnVolumeZero: Boolean,
        val resumeOnHeadsetReconnect: Boolean,
        val showQueueHistory: Boolean,
        val isCrossfadeEnabled: Boolean,
        val hiFiModeEnabled: Boolean,
        val usbExclusiveModeEnabled: Boolean,
        val currentUsbDeviceName: String?,
        val aaudioEnabled: Boolean,
        val usbOutputBitDepthBits: Int,
        val musicQualityValue: String,
        val crossfadeDuration: Int,
        val persistentShuffleEnabled: Boolean,
        val folderBackGestureNavigation: Boolean,
        val lyricsSourcePreference: LyricsSourcePreference,
        val autoScanLrcFiles: Boolean,
        val bluetoothLyricsEnabled: Boolean,
        val externalLyricsBroadcastEnabled: Boolean,
        val lyricsFontSize: String,
        val blockedDirectories: Set<String>,
        val hapticsEnabled: Boolean,
        val immersiveLyricsEnabled: Boolean,
        val immersiveLyricsTimeout: Long,
        val immersiveLyricsKeepFontSize: Boolean,
        val appleCanvasEnabled: Boolean,
        val playerGlassControls: Boolean,
        val animatedLyricsBlurEnabled: Boolean,
        val animatedLyricsBlurStrength: Float,
        val disableBlurAllOver: Boolean,
        val useNewTopBar: Boolean,
        val navBarBlurEnabled: Boolean,
        val showScrollbar: Boolean,
        val showLyricsTrackInfo: Boolean,
        val transportControlsFlatStyle: Boolean,
        val focusPauseOnTransientLoss: Boolean,
        val focusPauseOnPermanentLoss: Boolean,
        val focusResumeAfterGain: Boolean,
        val focusDuckOnTransientLoss: Boolean,
        val focusResumeAfterCall: Boolean
    ) : SettingsUiUpdate
}

// ⚡ 自定义播放进度条：轨道样式 / 滑块样式 / 播放时滑块旋转（对齐 Rhythm）
data class PlayerProgressPreferences(
    val style: String = PlayerProgressStyle.default.storageKey,
    val thumbStyle: String = PlayerThumbStyle.default.storageKey,
    val rotateThumb: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val aiPreferencesRepository: AiPreferencesRepository,
    private val themePreferencesRepository: ThemePreferencesRepository,
    private val colorSchemeProcessor: ColorSchemeProcessor,
    private val syncManager: SyncManager,
    private val aiClientFactory: AiClientFactory,
    private val aiUsageDao: AiUsageDao,
    private val lyricsRepository: LyricsRepository,
    private val musicRepository: MusicRepository,
    private val backupManager: BackupManager,
    @ApplicationContext private val context: Context,
    private val audioEngineSettings: com.theveloper.pixelplay.data.service.audioengine.AudioEngineSettings,
    private val playbackExtrasPreferences: PlaybackExtrasPreferences,
    private val playlistPreferencesRepository: com.theveloper.pixelplay.data.preferences.PlaylistPreferencesRepository,
    private val lxJsEngine: LxJsEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    // 设置搜索历史（与上游一致：最近优先、可单条删除、可清空）
    private val searchHistoryPrefs = context.getSharedPreferences("settings_search_history", Context.MODE_PRIVATE)
    private val _settingsSearchHistory = MutableStateFlow(
        searchHistoryPrefs.getStringSet(KEY_SEARCH_HISTORY, emptySet()).orEmpty().toList()
    )
    val settingsSearchHistory: StateFlow<List<String>> = _settingsSearchHistory.asStateFlow()

    fun recordSettingsSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val updated = (listOf(trimmed) + _settingsSearchHistory.value.filterNot { it.equals(trimmed, ignoreCase = true) })
            .take(MAX_SEARCH_HISTORY)
        _settingsSearchHistory.value = updated
        searchHistoryPrefs.edit().putStringSet(KEY_SEARCH_HISTORY, updated.toSet()).apply()
    }

    fun removeSettingsSearch(query: String) {
        val updated = _settingsSearchHistory.value.filterNot { it == query }
        _settingsSearchHistory.value = updated
        searchHistoryPrefs.edit().putStringSet(KEY_SEARCH_HISTORY, updated.toSet()).apply()
    }

    fun clearSettingsSearchHistory() {
        _settingsSearchHistory.value = emptyList()
        searchHistoryPrefs.edit().remove(KEY_SEARCH_HISTORY).apply()
    }

    private companion object {
        const val KEY_SEARCH_HISTORY = "recent_queries"
        const val MAX_SEARCH_HISTORY = 12
    }

    // ─── Playback settings ported 1:1 from upstream ──────────────────────────
    val playbackSpeed: StateFlow<Float> = playbackExtrasPreferences.playbackSpeed
        .stateIn(viewModelScope, SharingStarted.Eagerly, 1f)

    val autoPlayPlaylistOptions: StateFlow<List<com.theveloper.pixelplay.data.model.Playlist>> =
        playlistPreferencesRepository.userPlaylistsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            playbackExtrasPreferences.keepScreenAwakeWhilePlaying.collect { value ->
                _uiState.update { it.copy(keepScreenAwakeWhilePlaying = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.longAudioResumeSettings.collect { value ->
                _uiState.update { it.copy(longAudioResumeSettings = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.surroundDownmixLevel.collect { value ->
                _uiState.update { it.copy(surroundDownmixLevel = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.loudnessAnalysisEnabled.collect { value ->
                _uiState.update { it.copy(loudnessAnalysisEnabled = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.skipSilenceEnabled.collect { value ->
                _uiState.update { it.copy(skipSilenceEnabled = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.rhythmHapticsEnabled.collect { value ->
                _uiState.update { it.copy(rhythmHapticsEnabled = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.bitHolidayPreview.collect { value ->
                _uiState.update { it.copy(bitHolidayPreview = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.bluetoothAutoPlay.collect { value ->
                _uiState.update { it.copy(bluetoothAutoPlay = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.bluetoothAutoPlaySource.collect { value ->
                _uiState.update { it.copy(bluetoothAutoPlaySource = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.qsTilePlaySource.collect { value ->
                _uiState.update { it.copy(qsTilePlaySource = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.allowAutomationApps.collect { value ->
                _uiState.update { it.copy(allowAutomationApps = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.smartCrossfadeEnabled.collect { value ->
                _uiState.update { it.copy(smartCrossfadeEnabled = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.playPauseFadeDurations.collect { value ->
                _uiState.update { it.copy(playPauseFadeDurations = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.shuffleMode.collect { value ->
                _uiState.update { it.copy(shuffleMode = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.shuffleFavorLiked.collect { value ->
                _uiState.update { it.copy(shuffleFavorLiked = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.shuffleSpreadArtists.collect { value ->
                _uiState.update { it.copy(shuffleSpreadArtists = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.searchContinuousPlayback.collect { value ->
                _uiState.update { it.copy(searchContinuousPlayback = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.circularQueuePlayback.collect { value ->
                _uiState.update { it.copy(circularQueuePlayback = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.keepPlayingSimilarSongs.collect { value ->
                _uiState.update { it.copy(keepPlayingSimilarSongs = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.audioOutputMode.collect { mode ->
                _uiState.update { it.copy(audioOutputMode = mode) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.miniPlayerSwipeToSkip.collect { value ->
                _uiState.update { it.copy(miniPlayerSwipeToSkip = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.swipeToQueueAction.collect { value ->
                _uiState.update { it.copy(swipeToQueueAction = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.songTapAction.collect { value ->
                _uiState.update { it.copy(songTapAction = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.songMenu.collect { value ->
                _uiState.update { it.copy(songMenu = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.autoplayOnSkip.collect { value ->
                _uiState.update { it.copy(autoplayOnSkip = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.previousButtonBehavior.collect { value ->
                _uiState.update { it.copy(previousButtonBehavior = value) }
            }
        }
        viewModelScope.launch {
            playbackExtrasPreferences.chapterSkipEnabled.collect { value ->
                _uiState.update { it.copy(chapterSkipEnabled = value) }
            }
        }
    }

    fun setMiniPlayerSwipeToSkip(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setMiniPlayerSwipeToSkip(enabled) }
    }

    fun setSwipeToQueueAction(action: com.theveloper.pixelplay.data.preferences.SwipeToQueueAction) {
        viewModelScope.launch { playbackExtrasPreferences.setSwipeToQueueAction(action) }
    }

    fun setSongTapAction(action: com.theveloper.pixelplay.data.preferences.SongTapAction) {
        viewModelScope.launch { playbackExtrasPreferences.setSongTapAction(action) }
    }

    fun setSongMenu(menu: com.theveloper.pixelplay.data.preferences.SongMenu) {
        viewModelScope.launch { playbackExtrasPreferences.setSongMenu(menu) }
    }

    fun resetSongMenu() {
        viewModelScope.launch { playbackExtrasPreferences.resetSongMenu() }
    }

    fun setAutoplayOnSkip(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setAutoplayOnSkip(enabled) }
    }

    fun setPreviousButtonBehavior(
        behavior: com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior,
    ) {
        viewModelScope.launch { playbackExtrasPreferences.setPreviousButtonBehavior(behavior) }
    }

    fun setChapterSkipEnabled(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setChapterSkipEnabled(enabled) }
    }

    fun setKeepScreenAwakeWhilePlaying(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setKeepScreenAwakeWhilePlaying(enabled) }
    }

    fun setLongAudioResumeMode(mode: LongAudioResumeMode) {
        viewModelScope.launch { playbackExtrasPreferences.setLongAudioResumeMode(mode) }
    }

    fun setLongAudioResumeMinMinutes(minutes: Int) {
        viewModelScope.launch { playbackExtrasPreferences.setLongAudioResumeMinMinutes(minutes) }
    }

    fun setLongAudioResumeRewindSeconds(seconds: Int) {
        viewModelScope.launch { playbackExtrasPreferences.setLongAudioResumeRewindSeconds(seconds) }
    }

    fun setSurroundDownmixLevel(level: SurroundDownmixLevel) {
        viewModelScope.launch { playbackExtrasPreferences.setSurroundDownmixLevel(level) }
    }

    fun setLoudnessAnalysisEnabled(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setLoudnessAnalysisEnabled(enabled) }
    }

    fun setSkipSilenceEnabled(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setSkipSilenceEnabled(enabled) }
    }

    fun setRhythmHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setRhythmHapticsEnabled(enabled) }
    }

    fun setBitHolidayPreview(value: String) {
        viewModelScope.launch { playbackExtrasPreferences.setBitHolidayPreview(value) }
    }

    fun setBluetoothAutoPlay(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setBluetoothAutoPlay(enabled) }
    }

    fun setBluetoothAutoPlaySource(source: AutoPlaySource) {
        viewModelScope.launch { playbackExtrasPreferences.setBluetoothAutoPlaySource(source) }
    }

    fun setQsTilePlaySource(source: AutoPlaySource) {
        viewModelScope.launch { playbackExtrasPreferences.setQsTilePlaySource(source) }
    }

    fun setAllowAutomationApps(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setAllowAutomationApps(enabled) }
    }

    fun setSmartCrossfadeEnabled(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setSmartCrossfadeEnabled(enabled) }
    }

    fun setPlayFadeDurationMs(durationMs: Int) {
        viewModelScope.launch { playbackExtrasPreferences.setPlayFadeDurationMs(durationMs) }
    }

    fun setPauseFadeDurationMs(durationMs: Int) {
        viewModelScope.launch { playbackExtrasPreferences.setPauseFadeDurationMs(durationMs) }
    }

    fun setShuffleMode(mode: ShuffleMode) {
        viewModelScope.launch { playbackExtrasPreferences.setShuffleMode(mode) }
    }

    fun setShuffleFavorLiked(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setShuffleFavorLiked(enabled) }
    }

    fun setShuffleSpreadArtists(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setShuffleSpreadArtists(enabled) }
    }

    fun setSearchContinuousPlayback(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setSearchContinuousPlayback(enabled) }
    }

    fun setCircularQueuePlayback(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setCircularQueuePlayback(enabled) }
    }

    fun setKeepPlayingSimilarSongs(enabled: Boolean) {
        viewModelScope.launch { playbackExtrasPreferences.setKeepPlayingSimilarSongs(enabled) }
    }

    fun setAudioOutputMode(mode: AudioOutputMode) {
        viewModelScope.launch { playbackExtrasPreferences.setAudioOutputMode(mode) }
        setHiFiModeEnabled(mode.usesFloatOutput)
        if (mode == AudioOutputMode.BIT_PERFECT_USB) setUsbExclusiveModeEnabled(true)
    }

    fun setPlaybackSpeed(speed: Float) {
        viewModelScope.launch { playbackExtrasPreferences.setPlaybackSpeed(speed) }
    }

    // ⚡ 自定义播放进度条偏好（轨道样式 / 滑块样式 / 播放时滑块旋转）
    val playerProgressPreferences: StateFlow<PlayerProgressPreferences> = combine(
        userPreferencesRepository.playerProgressStyleFlow,
        userPreferencesRepository.playerProgressThumbStyleFlow,
        userPreferencesRepository.playerProgressThumbRotateFlow
    ) { style, thumbStyle, rotateThumb ->
        PlayerProgressPreferences(
            style = style,
            thumbStyle = thumbStyle,
            rotateThumb = rotateThumb
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        PlayerProgressPreferences()
    )

    /**
     * 沉浸式封面暂停时是否缩回封面。
     * 仅播放器主题为 IMMERSIVE 时展示/生效，默认 true 保持原有行为。
     */
    val immersivePauseShrinkToCover: StateFlow<Boolean> =
        themePreferencesRepository.immersivePauseShrinkToCoverFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    // AI Provider State
    val aiProvider: StateFlow<String> = aiPreferencesRepository.aiProvider
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "GEMINI")

    // Generic AI settings reactive to the selected provider
    val currentAiApiKey: StateFlow<String> = aiProvider
        .flatMapLatest { provider -> aiPreferencesRepository.getApiKey(AiProvider.fromString(provider)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val currentAiModel: StateFlow<String> = aiProvider
        .flatMapLatest { provider -> aiPreferencesRepository.getModel(AiProvider.fromString(provider)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val currentAiSystemPrompt: StateFlow<String> = aiProvider
        .flatMapLatest { provider -> aiPreferencesRepository.getSystemPrompt(AiProvider.fromString(provider)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AiPreferencesRepository.DEFAULT_SYSTEM_PROMPT)

    val currentAiBaseUrl: StateFlow<String> = aiProvider
        .flatMapLatest { provider -> aiPreferencesRepository.getBaseUrl(AiProvider.fromString(provider)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val safeTokenMode: StateFlow<Boolean> = aiPreferencesRepository.isSafeTokenLimitEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    // Specific Provider StateFlows for UI Compatibility
    val mimoApiKey: StateFlow<String> = aiPreferencesRepository.geminiApiKey
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    val mimoModel: StateFlow<String> = aiPreferencesRepository.geminiModel
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    val mimoSystemPrompt: StateFlow<String> = aiPreferencesRepository.geminiSystemPrompt
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AiPreferencesRepository.DEFAULT_SYSTEM_PROMPT)

    private var pendingModelFetch: Job? = null

    fun onAiApiKeyChange(apiKey: String) {
        viewModelScope.launch {
            val providerStr = aiProvider.value
            val provider = AiProvider.fromString(providerStr)
            aiPreferencesRepository.setApiKey(provider, apiKey)

            // Typing an API key used to fire a model-list request on every keystroke.
            // Persist immediately, but debounce the network call.
            pendingModelFetch?.cancel()
            if (apiKey.isBlank()) {
                clearModelsState(providerStr)
            } else {
                pendingModelFetch = viewModelScope.launch {
                    delay(700)
                    fetchAvailableModels(apiKey, providerStr)
                }
            }
        }
    }

    // Specific on-change methods for UI binding
    fun onMimoApiKeyChange(apiKey: String) {
        viewModelScope.launch {
            val provider = AiProvider.fromString(aiProvider.value)
            aiPreferencesRepository.setApiKey(provider, apiKey)
            if (apiKey.isNotBlank()) fetchAvailableModels(apiKey, provider.name)
            else clearModelsState(provider.name)
        }
    }

    fun onAiModelChange(model: String) {
        viewModelScope.launch {
            val provider = AiProvider.fromString(aiProvider.value)
            aiPreferencesRepository.setModel(provider, model)
        }
    }

    fun onMimoModelChange(model: String) = viewModelScope.launch {
        aiPreferencesRepository.setModel(AiProvider.fromString(aiProvider.value), model)
    }

    fun onAiBaseUrlChange(url: String) {
        viewModelScope.launch {
            val provider = AiProvider.fromString(aiProvider.value)
            aiPreferencesRepository.setBaseUrl(provider, url)
        }
    }

    fun onAiSystemPromptChange(prompt: String) {
        viewModelScope.launch {
            val provider = AiProvider.fromString(aiProvider.value)
            aiPreferencesRepository.setSystemPrompt(provider, prompt)
        }
    }

    fun onMimoSystemPromptChange(prompt: String) = viewModelScope.launch {
        aiPreferencesRepository.setSystemPrompt(AiProvider.fromString(aiProvider.value), prompt)
    }

    fun resetAiSystemPrompt() {
        viewModelScope.launch {
            val provider = AiProvider.fromString(aiProvider.value)
            aiPreferencesRepository.resetSystemPrompt(provider)
        }
    }

    fun resetMimoSystemPrompt() = viewModelScope.launch {
        aiPreferencesRepository.resetSystemPrompt(AiProvider.fromString(aiProvider.value))
    }

    fun clearAiUsageData() {
        viewModelScope.launch {
            aiUsageDao.clearUsage()
        }
    }

    val isSafeTokenLimitEnabled: StateFlow<Boolean> = aiPreferencesRepository.isSafeTokenLimitEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val recentAiUsage: StateFlow<List<AiUsageEntity>> = aiUsageDao.getRecentUsages(20)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalPromptTokens: StateFlow<Int> = aiUsageDao.getTotalPromptTokens()
        .map { it ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalOutputTokens: StateFlow<Int> = aiUsageDao.getTotalOutputTokens()
        .map { it ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalThoughtTokens: StateFlow<Int> = aiUsageDao.getTotalThoughtTokens()
        .map { it ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val fileExplorerStateHolder = FileExplorerStateHolder(userPreferencesRepository, viewModelScope, context)

    val currentPath = fileExplorerStateHolder.currentPath
    val currentDirectoryChildren = fileExplorerStateHolder.currentDirectoryChildren
    val blockedDirectories = fileExplorerStateHolder.blockedDirectories
    val availableStorages = fileExplorerStateHolder.availableStorages
    val selectedStorageIndex = fileExplorerStateHolder.selectedStorageIndex
    val isLoadingDirectories = fileExplorerStateHolder.isLoading
    val isExplorerPriming = fileExplorerStateHolder.isPrimingExplorer
    val isExplorerReady = fileExplorerStateHolder.isExplorerReady
    val isCurrentDirectoryResolved = fileExplorerStateHolder.isCurrentDirectoryResolved
    private var hasPendingDirectoryRuleChanges = false
    private var latestDirectoryRuleUpdateJob: Job? = null

    val isSyncing: StateFlow<Boolean> = syncManager.isSyncing
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    // ─── 更新与下载设置（后台自动更新）─────────────────────────────────────
    val autoUpdateCheckEnabledFlow: Flow<Boolean> = userPreferencesRepository.autoUpdateCheckEnabledFlow
    fun setAutoUpdateCheckEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setAutoUpdateCheckEnabled(enabled) }
    }

    val updateCheckFrequencyFlow: Flow<String> = userPreferencesRepository.updateCheckFrequencyFlow
    fun setUpdateCheckFrequency(frequency: String) {
        viewModelScope.launch { userPreferencesRepository.setUpdateCheckFrequency(frequency) }
    }

    val backgroundUpdateDownloadFlow: Flow<Boolean> = userPreferencesRepository.backgroundUpdateDownloadFlow
    fun setBackgroundUpdateDownload(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setBackgroundUpdateDownload(enabled) }
    }

    val updateWifiChargingOnlyFlow: Flow<Boolean> = userPreferencesRepository.updateWifiChargingOnlyFlow
    fun setUpdateWifiChargingOnly(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setUpdateWifiChargingOnly(enabled) }
    }

    val syncProgress: StateFlow<SyncProgress> = syncManager.syncProgress
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SyncProgress()
        )

    private val _dataTransferEvents = MutableSharedFlow<String>()
    val dataTransferEvents: SharedFlow<String> = _dataTransferEvents.asSharedFlow()

    private val _dataTransferProgress = MutableStateFlow<BackupTransferProgressUpdate?>(null)
    val dataTransferProgress: StateFlow<BackupTransferProgressUpdate?> = _dataTransferProgress.asStateFlow()

    init {
        // 音质设置选项：识别音源脚本注册的 qualitys（动态并集，引擎就绪后刷新）
        viewModelScope.launch {
            lxJsEngine.awaitReady(15_000)
            refreshAvailableMusicQualities()
        }

        viewModelScope.launch {
            backupManager.getBackupHistory().collect { history ->
                _uiState.update { it.copy(backupHistory = history) }
            }
        }

        // ⚠️ 每个偏好流必须各起一个协程：collect 会一直挂起，写在同一个 launch 里
        //    后面的 collect 永远不会执行（此前 homeTopStyleFlow 就被挡在 collagePatternFlow
        //    后面，导致「拼贴图案里的精选轮播」选了什么都不会生效）。
        viewModelScope.launch {
            userPreferencesRepository.collagePatternFlow.collect { pattern ->
                _uiState.update { it.copy(collagePattern = pattern) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.homeTopStyleFlow.collect { style ->
                _uiState.update { it.copy(homeTopStyle = style) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.collageAutoRotateFlow.collect { autoRotate ->
                _uiState.update { it.copy(collageAutoRotate = autoRotate) }
            }
        }

        // ⚡ Expressive 图形库：播放器封面 / 控制按钮 / 迷你播放器封面
        viewModelScope.launch {
            userPreferencesRepository.expressivePlayerArtShapeFlow.collect { shape ->
                _uiState.update { it.copy(expressivePlayerArtShape = shape) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.expressivePlayerControlsShapeFlow.collect { shape ->
                _uiState.update { it.copy(expressivePlayerControlsShape = shape) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.expressiveMiniPlayerShapeFlow.collect { shape ->
                _uiState.update { it.copy(expressiveMiniPlayerShape = shape) }
            }
        }

        // One-time device capability check — result is cached inside HiFiCapabilityChecker
        _uiState.update {
            it.copy(
                hiFiModeDeviceSupported = HiFiCapabilityChecker.isSupported(),
                appLanguageTag = AppLocaleManager.currentLanguageTag(context)
            )
        }

        // Consolidated collectors using combine() to reduce coroutine overhead
        // Instead of 20 separate coroutines, we use 2 combined flows
        
        // Group 1: Core UI settings (theme, navigation, appearance)
        viewModelScope.launch {
            combine<Any?, SettingsUiUpdate.Group1>(
                userPreferencesRepository.appRebrandDialogShownFlow,
                themePreferencesRepository.appThemeModeFlow,
                themePreferencesRepository.playerThemePreferenceFlow,
                themePreferencesRepository.albumArtPaletteStyleFlow,
                themePreferencesRepository.albumArtColorAccuracyFlow,
                themePreferencesRepository.customPaletteSeedColorFlow,
                themePreferencesRepository.appPaletteEnabledFlow,
                themePreferencesRepository.appFontFamilyFlow,
                themePreferencesRepository.customPlayerBackgroundEnabledFlow,
                themePreferencesRepository.customPlayerBackgroundUriFlow,
                themePreferencesRepository.customPlayerBackgroundModeFlow,
                themePreferencesRepository.customPlayerBackgroundBlurRadiusFlow,
                themePreferencesRepository.customPlayerControlsOpacityFlow,
                themePreferencesRepository.lyricsGradientOverlayEnabledFlow,
                userPreferencesRepository.mockGenresEnabledFlow,
                userPreferencesRepository.navBarCornerRadiusFlow,
                userPreferencesRepository.navBarStyleFlow,
                userPreferencesRepository.navBarCompactModeFlow,
                userPreferencesRepository.libraryNavigationModeFlow,
                userPreferencesRepository.carouselStyleFlow,
                userPreferencesRepository.launchTabFlow,
                userPreferencesRepository.showPlayerFileInfoFlow,
                userPreferencesRepository.showPlaybackSpeedButtonFlow,
                userPreferencesRepository.pitchFollowSpeedFlow,
                userPreferencesRepository.tabletPlayerLayoutFlow,
                userPreferencesRepository.playerStyleFlow,
                userPreferencesRepository.playerAccentBackgroundFlow,
                userPreferencesRepository.playerMergeControlsFlow
            ) { values ->
                SettingsUiUpdate.Group1(
                    appRebrandDialogShown = values[0] as Boolean,
                    appThemeMode = values[1] as String,
                    playerThemePreference = values[2] as String,
                    albumArtPaletteStyle = values[3] as AlbumArtPaletteStyle,
                    albumArtColorAccuracy = values[4] as Int,
                    customPaletteSeedColor = Color(values[5] as Int),
                    appPaletteEnabled = values[6] as Boolean,
                    appFontFamily = values[7] as String,
                    customPlayerBackgroundEnabled = values[8] as Boolean,
                    customPlayerBackgroundUri = values[9] as String?,
                    customPlayerBackgroundMode = values[10] as PlayerBackgroundMode,
                    customPlayerBackgroundBlurRadius = values[11] as Int,
                    customPlayerControlsOpacity = values[12] as Int,
                    lyricsGradientOverlayEnabled = values[13] as Boolean,
                    mockGenresEnabled = values[14] as Boolean,
                    navBarCornerRadius = values[15] as Int,
                    navBarStyle = values[16] as String,
                    navBarCompactMode = values[17] as Boolean,
                    libraryNavigationMode = values[18] as String,
                    carouselStyle = values[19] as String,
                    launchTab = values[20] as String,
                    showPlayerFileInfo = values[21] as Boolean,
                    showPlaybackSpeedButton = values[22] as Boolean,
                    pitchFollowSpeed = values[23] as Boolean,
                    tabletPlayerLayout = values[24] as TabletPlayerLayout,
                    playerStyle = values[25] as PlayerStyle,
                    playerAccentBackground = values[26] as Boolean,
                    playerMergeControls = values[27] as Boolean
                )
            }.collect { update ->
                _uiState.update { state ->
                    state.copy(
                        appRebrandDialogShown = update.appRebrandDialogShown,
                        appThemeMode = update.appThemeMode,
                        playerThemePreference = update.playerThemePreference,
                        albumArtPaletteStyle = update.albumArtPaletteStyle,
                        albumArtColorAccuracy = update.albumArtColorAccuracy,
                        customPaletteSeedColor = update.customPaletteSeedColor,
                        appPaletteEnabled = update.appPaletteEnabled,
                        appFontFamily = update.appFontFamily,
                        customPlayerBackgroundEnabled = update.customPlayerBackgroundEnabled,
                        customPlayerBackgroundUri = update.customPlayerBackgroundUri,
                        customPlayerBackgroundMode = update.customPlayerBackgroundMode,
                        customPlayerBackgroundBlurRadius = update.customPlayerBackgroundBlurRadius,
                        customPlayerControlsOpacity = update.customPlayerControlsOpacity,
                        lyricsGradientOverlayEnabled = update.lyricsGradientOverlayEnabled,
                        mockGenresEnabled = update.mockGenresEnabled,
                        navBarCornerRadius = update.navBarCornerRadius,
                        navBarStyle = update.navBarStyle,
                        navBarCompactMode = update.navBarCompactMode,
                        libraryNavigationMode = update.libraryNavigationMode,
                        carouselStyle = update.carouselStyle,
                        launchTab = update.launchTab,
                        showPlayerFileInfo = update.showPlayerFileInfo,
                        showPlaybackSpeedButton = update.showPlaybackSpeedButton,
                        pitchFollowSpeed = update.pitchFollowSpeed,
                        tabletPlayerLayout = update.tabletPlayerLayout,
                        playerStyle = update.playerStyle,
                        playerAccentBackground = update.playerAccentBackground,
                        playerMergeControls = update.playerMergeControls
                    )
                }
            }
        }
        
        // Group 2: Playback and system settings
        viewModelScope.launch {
            combine<Any?, SettingsUiUpdate.Group2>(
                userPreferencesRepository.keepPlayingInBackgroundFlow,
                userPreferencesRepository.disableCastAutoplayFlow,
                userPreferencesRepository.resumeOnHeadsetReconnectFlow,
                userPreferencesRepository.showQueueHistoryFlow,
                userPreferencesRepository.isCrossfadeEnabledFlow,
                userPreferencesRepository.hiFiModeEnabledFlow,
                audioEngineSettings.usbExclusiveModeEnabled,
                audioEngineSettings.currentUsbDeviceName,
                audioEngineSettings.aaudioEnabled,
                audioEngineSettings.usbOutputBitDepth,
                userPreferencesRepository.musicQualityValueFlow,
                userPreferencesRepository.crossfadeDurationFlow,
                userPreferencesRepository.persistentShuffleEnabledFlow,
                userPreferencesRepository.folderBackGestureNavigationFlow,
                userPreferencesRepository.lyricsSourcePreferenceFlow,
                userPreferencesRepository.autoScanLrcFilesFlow,
                userPreferencesRepository.bluetoothLyricsEnabledFlow,
                userPreferencesRepository.lyricsFontSizeFlow,
                userPreferencesRepository.blockedDirectoriesFlow,
                userPreferencesRepository.hapticsEnabledFlow,
                userPreferencesRepository.immersiveLyricsEnabledFlow,
                userPreferencesRepository.immersiveLyricsTimeoutFlow,
                userPreferencesRepository.animatedLyricsBlurEnabledFlow,
                userPreferencesRepository.animatedLyricsBlurStrengthFlow,
                userPreferencesRepository.disableBlurAllOverFlow,
                userPreferencesRepository.navBarBlurEnabledFlow,
                userPreferencesRepository.showScrollbarFlow,
                userPreferencesRepository.showLyricsTrackInfoFlow,
                userPreferencesRepository.externalLyricsBroadcastEnabledFlow,
                userPreferencesRepository.transportControlsFlatStyleFlow,
                userPreferencesRepository.useNewTopBarFlow,
                userPreferencesRepository.focusPauseOnTransientLossFlow,
                userPreferencesRepository.focusPauseOnPermanentLossFlow,
                userPreferencesRepository.focusResumeAfterGainFlow,
                userPreferencesRepository.focusDuckOnTransientLossFlow,
                userPreferencesRepository.focusResumeAfterCallFlow,
                userPreferencesRepository.immersiveLyricsKeepFontSizeFlow,
                userPreferencesRepository.appleCanvasEnabledFlow,
                userPreferencesRepository.playerGlassControlsFlow,
                userPreferencesRepository.pauseOnVolumeZeroFlow
            ) { values ->
                SettingsUiUpdate.Group2(
                    keepPlayingInBackground = values[0] as Boolean,
                    disableCastAutoplay = values[1] as Boolean,
                    resumeOnHeadsetReconnect = values[2] as Boolean,
                    showQueueHistory = values[3] as Boolean,
                    isCrossfadeEnabled = values[4] as Boolean,
                    hiFiModeEnabled = values[5] as Boolean,
                    usbExclusiveModeEnabled = values[6] as Boolean,
                    currentUsbDeviceName = values[7] as String?,
                    aaudioEnabled = values[8] as Boolean,
                    usbOutputBitDepthBits = (values[9] as com.theveloper.pixelplay.data.service.audioengine.UsbOutputBitDepth).bits,
                    musicQualityValue = values[10] as String,
                    crossfadeDuration = values[11] as Int,
                    persistentShuffleEnabled = values[12] as Boolean,
                    folderBackGestureNavigation = values[13] as Boolean,
                    lyricsSourcePreference = values[14] as LyricsSourcePreference,
                    autoScanLrcFiles = values[15] as Boolean,
                    bluetoothLyricsEnabled = values[16] as Boolean,
                    lyricsFontSize = values[17] as String,
                    blockedDirectories = @Suppress("UNCHECKED_CAST") (values[18] as Set<String>),
                    hapticsEnabled = values[19] as Boolean,
                    immersiveLyricsEnabled = values[20] as Boolean,
                    immersiveLyricsTimeout = values[21] as Long,
                    animatedLyricsBlurEnabled = values[22] as Boolean,
                    animatedLyricsBlurStrength = values[23] as Float,
                    disableBlurAllOver = values[24] as Boolean,
                    navBarBlurEnabled = values[25] as Boolean,
                    showScrollbar = values[26] as Boolean,
                    showLyricsTrackInfo = values[27] as Boolean,
                    externalLyricsBroadcastEnabled = values[28] as Boolean,
                    transportControlsFlatStyle = values[29] as Boolean,
                    useNewTopBar = values[30] as Boolean,
                    focusPauseOnTransientLoss = values[31] as Boolean,
                    focusPauseOnPermanentLoss = values[32] as Boolean,
                    focusResumeAfterGain = values[33] as Boolean,
                    focusDuckOnTransientLoss = values[34] as Boolean,
                    focusResumeAfterCall = values[35] as Boolean,
                    immersiveLyricsKeepFontSize = values[36] as Boolean,
                    appleCanvasEnabled = values[37] as Boolean,
                    playerGlassControls = values[38] as Boolean,
                    pauseOnVolumeZero = values[39] as Boolean
                )
            }.collect { update ->
                _uiState.update { state ->
                    state.copy(
                        keepPlayingInBackground = update.keepPlayingInBackground,
                        disableCastAutoplay = update.disableCastAutoplay,
                        pauseOnVolumeZero = update.pauseOnVolumeZero,
                        resumeOnHeadsetReconnect = update.resumeOnHeadsetReconnect,
                        showQueueHistory = update.showQueueHistory,
                        isCrossfadeEnabled = update.isCrossfadeEnabled,
                        hiFiModeEnabled = update.hiFiModeEnabled,
                        usbExclusiveModeEnabled = update.usbExclusiveModeEnabled,
                        currentUsbDeviceName = update.currentUsbDeviceName,
                        aaudioEnabled = update.aaudioEnabled,
                        usbOutputBitDepthBits = update.usbOutputBitDepthBits,
                        musicQualityValue = update.musicQualityValue,
                        crossfadeDuration = update.crossfadeDuration,
                        persistentShuffleEnabled = update.persistentShuffleEnabled,
                        folderBackGestureNavigation = update.folderBackGestureNavigation,
                        lyricsSourcePreference = update.lyricsSourcePreference,
                        autoScanLrcFiles = update.autoScanLrcFiles,
                        bluetoothLyricsEnabled = update.bluetoothLyricsEnabled,
                        lyricsFontSize = update.lyricsFontSize,
                        blockedDirectories = update.blockedDirectories,
                        hapticsEnabled = update.hapticsEnabled,
                        immersiveLyricsEnabled = update.immersiveLyricsEnabled,
                        immersiveLyricsTimeout = update.immersiveLyricsTimeout,
                        animatedLyricsBlurEnabled = update.animatedLyricsBlurEnabled,
                        animatedLyricsBlurStrength = update.animatedLyricsBlurStrength,
                        disableBlurAllOver = update.disableBlurAllOver,
                        useNewTopBar = update.useNewTopBar,
                        navBarBlurEnabled = update.navBarBlurEnabled,
                        showScrollbar = update.showScrollbar,
                        showLyricsTrackInfo = update.showLyricsTrackInfo,
                        externalLyricsBroadcastEnabled = update.externalLyricsBroadcastEnabled,
                        transportControlsFlatStyle = update.transportControlsFlatStyle,
                        focusPauseOnTransientLoss = update.focusPauseOnTransientLoss,
                        focusPauseOnPermanentLoss = update.focusPauseOnPermanentLoss,
                        focusResumeAfterGain = update.focusResumeAfterGain,
                        focusDuckOnTransientLoss = update.focusDuckOnTransientLoss,
                        focusResumeAfterCall = update.focusResumeAfterCall,
                        immersiveLyricsKeepFontSize = update.immersiveLyricsKeepFontSize,
                        appleCanvasEnabled = update.appleCanvasEnabled,
                        playerGlassControls = update.playerGlassControls
                    )
                }
            }
        }
        
        // Group 3: Remaining individual collectors (loading state, tweaks)
        viewModelScope.launch {
            userPreferencesRepository.fullPlayerLoadingTweaksFlow.collect { tweaks ->
                _uiState.update { it.copy(fullPlayerLoadingTweaks = tweaks) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.useAnimatedLyricsFlow.collect { enabled ->
                _uiState.update { it.copy(useAnimatedLyrics = enabled) }
            }
        }

        viewModelScope.launch {
            themePreferencesRepository.lyricsSolidOverlayAlphaFlow.collect { alpha ->
                _uiState.update { it.copy(lyricsSolidOverlayAlpha = alpha) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.lyricsVibrantBackgroundEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(lyricsVibrantBackgroundEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.playerVibrantBackgroundEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(playerVibrantBackgroundEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.playerBackgroundStyleFlow.collect { style ->
                _uiState.update { it.copy(playerBackgroundStyle = style) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.lyricsBackgroundStyleFlow.collect { style ->
                _uiState.update { it.copy(lyricsBackgroundStyle = style) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.playerMonoContentColorsFlow.collect { enabled ->
                _uiState.update { it.copy(playerMonoContentColors = enabled) }
            }
        }
        viewModelScope.launch {
            userPreferencesRepository.lyricsMonoContentColorsFlow.collect { enabled ->
                _uiState.update { it.copy(lyricsMonoContentColors = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.backupInfoDismissedFlow.collect { dismissed ->
                _uiState.update { it.copy(backupInfoDismissed = dismissed) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.beta05CleanInstallDisclaimerDismissedFlow.collect { dismissed ->
                _uiState.update { it.copy(beta05CleanInstallDisclaimerDismissed = dismissed) }
            }
        }

        viewModelScope.launch {
            fileExplorerStateHolder.isLoading.collect { loading ->
                _uiState.update { it.copy(isLoadingDirectories = loading) }
            }
        }

        // Beta Features Collectors
        viewModelScope.launch {
            userPreferencesRepository.albumArtQualityFlow.collect { quality ->
                _uiState.update { it.copy(albumArtQuality = quality) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.albumArtCacheLimitMbFlow.collect { limitMb ->
                _uiState.update { it.copy(albumArtCacheLimitMb = limitMb) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.tapBackgroundClosesPlayerFlow.collect { enabled ->
                _uiState.update { it.copy(tapBackgroundClosesPlayer = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.minSongDurationFlow.collect { duration ->
                _uiState.update { it.copy(minSongDuration = duration) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.minTracksPerAlbumFlow.collect { minTracks ->
                _uiState.update { it.copy(minTracksPerAlbum = minTracks) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.replayGainEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(replayGainEnabled = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.replayGainUseAlbumGainFlow.collect { useAlbum ->
                _uiState.update { it.copy(replayGainUseAlbumGain = useAlbum) }
            }
        }

        viewModelScope.launch {
            aiPreferencesRepository.isSafeTokenLimitEnabled.collect { enabled ->
                _uiState.update { it.copy(isSafeTokenLimitEnabled = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.songFilterEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(songFilterEnabled = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.songFilterKeywordsFlow.collect { keywords ->
                _uiState.update { it.copy(songFilterKeywords = keywords) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.carModeEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(carModeEnabled = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.forceTabletLayoutFlow.collect { enabled ->
                _uiState.update { it.copy(forceTabletLayout = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.uiScaleFlow.collect { scale ->
                _uiState.update { it.copy(uiScale = scale) }
            }
        }

        // 悬浮歌词（桌面歌词）：独立订阅，不并入上面的 Group2 下标数组，避免动到已有索引
        viewModelScope.launch {
            userPreferencesRepository.floatingLyricsEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(floatingLyricsEnabled = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.floatingLyricsLineModeFlow.collect { mode ->
                _uiState.update { it.copy(floatingLyricsLineMode = mode) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.floatingLyricsLockedFlow.collect { locked ->
                _uiState.update { it.copy(floatingLyricsLocked = locked) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.floatingLyricsEdgeSnapFlow.collect { snap ->
                _uiState.update { it.copy(floatingLyricsEdgeSnap = snap) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.floatingLyricsAnimationsFlow.collect { enabled ->
                _uiState.update { it.copy(floatingLyricsAnimations = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.floatingLyricsScaleFlow.collect { scale ->
                _uiState.update { it.copy(floatingLyricsScale = scale) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.floatingLyricsBackgroundAlphaFlow.collect { alpha ->
                _uiState.update { it.copy(floatingLyricsBackgroundAlpha = alpha) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.glyphMatrixEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(glyphMatrixEnabled = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.glyphMatrixDisplayModeFlow.collect { mode ->
                _uiState.update { it.copy(glyphMatrixDisplayMode = mode) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.centerNavButtonModeFlow.collect { mode ->
                _uiState.update { it.copy(centerNavButtonMode = mode) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.discoverShowRoamingFlow.collect { show ->
                _uiState.update { it.copy(discoverShowRoaming = show) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.discoverShowRadioFlow.collect { show ->
                _uiState.update { it.copy(discoverShowRadio = show) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.discoverShowAiFlow.collect { show ->
                _uiState.update { it.copy(discoverShowAi = show) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.downloadPathFlow.collect { path ->
                _uiState.update { it.copy(downloadPath = path) }
            }
        }

        // ⚡ 每个偏好流单独一个协程（collect 会一直挂起，串在同一个 launch 里后面的不会执行）
        viewModelScope.launch {
            userPreferencesRepository.lxSourcePromptDismissedFlow.collect { dismissed ->
                _uiState.update { it.copy(lxSourcePromptDismissed = dismissed) }
            }
        }

        // ⚡ 强制低版本模糊：把开关同步到 SoftBlur 的静态标记（歌词/导航栏都读它）
        viewModelScope.launch {
            userPreferencesRepository.forceSoftwareBlurFlow.collect { forced ->
                com.theveloper.pixelplay.presentation.components.SoftBlur.forceSoftwareBlur = forced
                _uiState.update { it.copy(forceSoftwareBlur = forced) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.transcodeStrategyFlow.collect { strategy ->
                _uiState.update { it.copy(transcodeStrategy = strategy) }
                WavConversionDataSource.transcodeMode = when (strategy) {
                    UserPreferencesRepository.TranscodeStrategy.STREAMING ->
                        WavConversionDataSource.TranscodeMode.STREAM_WHILE_TRANSCODE
                    UserPreferencesRepository.TranscodeStrategy.CACHE_FIRST ->
                        WavConversionDataSource.TranscodeMode.CACHE_FIRST
                }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.transcodeCacheSizeLimitMbFlow.collect { limitMb ->
                _uiState.update { it.copy(transcodeCacheSizeLimitMb = limitMb) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.transcodeAutoCleanupEnabledFlow.collect { enabled ->
                _uiState.update { it.copy(transcodeAutoCleanupEnabled = enabled) }
            }
        }

        viewModelScope.launch {
            userPreferencesRepository.transcodeCleanupThresholdPercentFlow.collect { percent ->
                _uiState.update { it.copy(transcodeCleanupThresholdPercent = percent) }
            }
        }

        viewModelScope.launch {
            combine(
                userPreferencesRepository.transcodeCacheSizeLimitMbFlow,
                userPreferencesRepository.transcodeAutoCleanupEnabledFlow,
                userPreferencesRepository.transcodeCleanupThresholdPercentFlow
            ) { size, enabled, threshold ->
                Triple(size, enabled, threshold)
            }.collect { (size, enabled, threshold) ->
                TranscodeCacheManager.configure(
                    maxCacheSizeMb = size,
                    cleanupThresholdPercent = threshold,
                    autoCleanupEnabled = enabled
                )
            }
        }

    }

    fun setDownloadPath(path: String) {
        viewModelScope.launch {
            userPreferencesRepository.setDownloadPath(path)
        }
    }

    fun setTranscodeStrategy(strategy: UserPreferencesRepository.TranscodeStrategy) {
        viewModelScope.launch {
            userPreferencesRepository.setTranscodeStrategy(strategy)
        }
    }

    fun setTranscodeCacheSizeLimitMb(limitMb: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setTranscodeCacheSizeLimitMb(limitMb)
        }
    }

    fun setTranscodeAutoCleanupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setTranscodeAutoCleanupEnabled(enabled)
        }
    }

    fun setTranscodeCleanupThresholdPercent(percent: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setTranscodeCleanupThresholdPercent(percent)
        }
    }

    fun clearTranscodeCache() {
        viewModelScope.launch {
            TranscodeCacheManager.clearAllCache()
        }
    }

    fun setAppRebrandDialogShown(wasShown: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setAppRebrandDialogShown(wasShown)
        }
    }

    fun setBeta05CleanInstallDisclaimerDismissed(dismissed: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setBeta05CleanInstallDisclaimerDismissed(dismissed)
        }
    }

    fun toggleDirectoryAllowed(file: File) {
        hasPendingDirectoryRuleChanges = true
        latestDirectoryRuleUpdateJob = viewModelScope.launch {
            fileExplorerStateHolder.toggleDirectoryAllowed(file)
        }
    }

    fun applyPendingDirectoryRuleChanges() {
        if (!hasPendingDirectoryRuleChanges) return
        hasPendingDirectoryRuleChanges = false
        viewModelScope.launch {
            latestDirectoryRuleUpdateJob?.join()
            syncManager.forceRefresh()
        }
    }

    fun loadDirectory(file: File) {
        fileExplorerStateHolder.loadDirectory(file)
    }

    fun primeExplorer() {
        fileExplorerStateHolder.primeExplorerRoot()
    }

    fun openExplorer() {
        fileExplorerStateHolder.openExplorerRoot()
    }

    fun navigateUp() {
        fileExplorerStateHolder.navigateUp()
    }

    fun refreshExplorer() {
        fileExplorerStateHolder.refreshCurrentDirectory()
    }

    fun selectStorage(index: Int) {
        fileExplorerStateHolder.selectStorage(index)
    }

    fun refreshAvailableStorages() {
        fileExplorerStateHolder.refreshAvailableStorages()
    }

    fun isAtRoot(): Boolean = fileExplorerStateHolder.isAtRoot()

    fun explorerRoot(): File = fileExplorerStateHolder.rootDirectory()

    // Método para guardar la preferencia de tema del reproductor
    fun setPlayerThemePreference(preference: String) {
        viewModelScope.launch {
            themePreferencesRepository.setPlayerThemePreference(preference)
        }
    }

    /** 沉浸式封面：暂停时是否缩回封面（默认 true）。 */
    fun setImmersivePauseShrinkToCover(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setImmersivePauseShrinkToCover(enabled)
        }
    }

    fun setAlbumArtPaletteStyle(style: AlbumArtPaletteStyle) {
        viewModelScope.launch {
            themePreferencesRepository.setAlbumArtPaletteStyle(style)
        }
    }

    fun setAlbumArtPaletteSettings(
        style: AlbumArtPaletteStyle,
        accuracyLevel: Int
    ) {
        viewModelScope.launch {
            themePreferencesRepository.setAlbumArtPaletteSettings(style, accuracyLevel)
        }
    }

    fun setCustomPaletteSeedColor(color: Color) {
        viewModelScope.launch {
            themePreferencesRepository.setCustomPaletteSeedColor(color.toArgb())
        }
    }

    // ⚡ 自定义播放进度条：一次性保存轨道样式 / 滑块样式 / 旋转开关
    fun setPlayerProgressPreferences(
        style: PlayerProgressStyle,
        thumbStyle: PlayerThumbStyle,
        rotateThumb: Boolean
    ) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerProgressPreferences(
                style = style.storageKey,
                thumbStyle = thumbStyle.storageKey,
                rotateThumb = rotateThumb
            )
        }
    }

    // ⚡ 应用级调色盘开关（关闭 = 壁纸取色）
    fun setAppPaletteEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setAppPaletteEnabled(enabled)
        }
    }

    // ⚡ 应用字体（只作用于歌词之外的软件界面）
    fun setAppFontFamily(familyKey: String) {
        viewModelScope.launch {
            themePreferencesRepository.setAppFontFamily(familyKey)
        }
    }

    fun setCustomPlayerBackgroundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setCustomPlayerBackgroundEnabled(enabled)
        }
    }

    fun setCustomPlayerBackgroundUri(uri: String?) {
        viewModelScope.launch {
            themePreferencesRepository.setCustomPlayerBackgroundUri(uri)
        }
    }

    /** 原子更新背景图片与启用状态。 */
    fun setCustomPlayerBackground(uri: String?, enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setCustomPlayerBackground(uri, enabled)
        }
    }

    fun setCustomPlayerBackgroundMode(mode: PlayerBackgroundMode) {
        viewModelScope.launch {
            themePreferencesRepository.setCustomPlayerBackgroundMode(mode)
        }
    }

    fun setCustomPlayerBackgroundBlurRadius(radius: Int) {
        viewModelScope.launch {
            themePreferencesRepository.setCustomPlayerBackgroundBlurRadius(radius)
        }
    }

    // ⚡ 播放器控键透明度（百分比，应用到播放器界面与歌词界面）
    fun setCustomPlayerControlsOpacity(opacity: Int) {
        viewModelScope.launch {
            themePreferencesRepository.setCustomPlayerControlsOpacity(opacity)
        }
    }

    // ⚡ 歌词界面上下两侧渐变遮罩开关
    fun setLyricsGradientOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setLyricsGradientOverlayEnabled(enabled)
        }
    }

    // ⚡ 歌词界面纯色遮罩透明度（0~1）
    fun setLyricsSolidOverlayAlpha(alpha: Float) {
        viewModelScope.launch {
            themePreferencesRepository.setLyricsSolidOverlayAlpha(alpha)
        }
    }

    suspend fun getAlbumArtPalettePreview(
        uriString: String,
        style: AlbumArtPaletteStyle,
        accuracyLevel: Int
    ): ColorSchemePair? {
        return colorSchemeProcessor.getPreviewColorScheme(
            albumArtUri = uriString,
            paletteStyle = style,
            colorAccuracyLevel = accuracyLevel
        )
    }

    fun setHomeTopStyle(style: String) {
        viewModelScope.launch { userPreferencesRepository.setHomeTopStyle(style) }
    }

    fun setCollagePattern(pattern: CollagePattern) {
        viewModelScope.launch {
            userPreferencesRepository.setCollagePattern(pattern)
        }
    }

    fun setCollageAutoRotate(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setCollageAutoRotate(enabled)
        }
    }

    fun setAppThemeMode(mode: String) {
        viewModelScope.launch {
            themePreferencesRepository.setAppThemeMode(mode)
        }
    }

    fun setAppLanguage(languageTag: String) {
        val normalized = AppLanguage.normalize(languageTag)
        AppLocaleManager.applyLanguage(context, normalized)
        _uiState.update { it.copy(appLanguageTag = normalized) }
    }

    fun setNavBarStyle(style: String) {
        viewModelScope.launch {
            userPreferencesRepository.setNavBarStyle(style)
        }
    }

    fun setNavBarCompactMode(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setNavBarCompactMode(enabled)
        }
    }

    fun setLibraryNavigationMode(mode: String) {
        viewModelScope.launch {
            userPreferencesRepository.setLibraryNavigationMode(mode)
        }
    }

    fun setCarouselStyle(style: String) {
        viewModelScope.launch {
            userPreferencesRepository.setCarouselStyle(style)
        }
    }

    fun setShowPlayerFileInfo(show: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowPlayerFileInfo(show)
        }
    }

    /** 播放器底部控制栏是否显示倍速按钮 */
    fun setShowPlaybackSpeedButton(show: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowPlaybackSpeedButton(show)
        }
    }

    /** 倍速变调：开启后音高随倍速自动变调 */
    fun setPitchFollowSpeed(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPitchFollowSpeed(enabled)
        }
    }

    fun setTabletPlayerLayout(layout: TabletPlayerLayout) {
        viewModelScope.launch {
            userPreferencesRepository.setTabletPlayerLayout(layout)
        }
    }

    fun setPlayerStyle(style: PlayerStyle) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerStyle(style)
        }
    }

    fun setPlayerAccentBackground(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerAccentBackground(enabled)
        }
    }

    fun setPlayerMergeControls(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerMergeControls(enabled)
        }
    }

    // ─── Expressive 图形库 ────────────────────────────────────────────────────

    fun setExpressivePlayerArtShape(shapeId: String) {
        viewModelScope.launch {
            userPreferencesRepository.setExpressivePlayerArtShape(shapeId)
        }
    }

    fun setExpressivePlayerControlsShape(shapeId: String) {
        viewModelScope.launch {
            userPreferencesRepository.setExpressivePlayerControlsShape(shapeId)
        }
    }

    fun setExpressiveMiniPlayerShape(shapeId: String) {
        viewModelScope.launch {
            userPreferencesRepository.setExpressiveMiniPlayerShape(shapeId)
        }
    }

    /** 应用整套图形预设（播放器封面 / 控制按钮 / 迷你播放器封面）。 */
    fun applyExpressiveShapePreset(presetKey: String) {
        val (art, controls, mini) =
            com.theveloper.pixelplay.presentation.components.ExpressiveShapes.presetShapes(presetKey)
        viewModelScope.launch {
            userPreferencesRepository.applyExpressiveShapePreset(art, controls, mini)
        }
    }

    fun setShowScrollbar(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowScrollbar(enabled)
        }
    }

    fun setShowLyricsTrackInfo(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowLyricsTrackInfo(enabled)
        }
    }

    fun setLaunchTab(tab: String) {
        viewModelScope.launch {
            userPreferencesRepository.setLaunchTab(tab)
        }
    }

    fun setKeepPlayingInBackground(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setKeepPlayingInBackground(enabled)
        }
    }

    fun setDisableCastAutoplay(disabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDisableCastAutoplay(disabled)
        }
    }

    fun setResumeOnHeadsetReconnect(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setResumeOnHeadsetReconnect(enabled)
        }
    }

    fun setPauseOnVolumeZero(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPauseOnVolumeZero(enabled)
        }
    }

    // ─── 音频焦点 ────────────────────────────────────────────────
    fun setFocusPauseOnTransientLoss(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFocusPauseOnTransientLoss(enabled)
        }
    }

    fun setFocusPauseOnPermanentLoss(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFocusPauseOnPermanentLoss(enabled)
        }
    }

    fun setFocusResumeAfterGain(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFocusResumeAfterGain(enabled)
        }
    }

    fun setFocusDuckOnTransientLoss(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFocusDuckOnTransientLoss(enabled)
        }
    }

    fun setFocusResumeAfterCall(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFocusResumeAfterCall(enabled)
        }
    }

    /** 把「音频焦点」各项恢复为默认值。 */
    fun resetAudioFocusSettings() {
        viewModelScope.launch {
            userPreferencesRepository.setFocusResumeAfterCall(true)
            userPreferencesRepository.setFocusPauseOnTransientLoss(true)
            userPreferencesRepository.setFocusResumeAfterGain(false)
            userPreferencesRepository.setFocusDuckOnTransientLoss(false)
            userPreferencesRepository.setFocusPauseOnPermanentLoss(false)
        }
    }

    fun setHiFiModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setHiFiModeEnabled(enabled)
        }
    }

    fun setHomeTopListEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setHomeTopListEnabled(enabled)
        }
    }

    fun setUsbExclusiveModeEnabled(enabled: Boolean) {
        audioEngineSettings.setUsbExclusiveModeEnabled(enabled)
    }

    fun selectUsbDevice(deviceInfo: com.theveloper.pixelplay.data.service.usb.UsbDeviceInfo) {
        audioEngineSettings.selectUsbDevice(deviceInfo)
        // 如果已经开启了独占模式，需要重新激活
        if (_uiState.value.usbExclusiveModeEnabled) {
            audioEngineSettings.setUsbExclusiveModeEnabled(false)
            audioEngineSettings.setUsbExclusiveModeEnabled(true)
        }
    }

    fun setAaudioEnabled(enabled: Boolean) {
        audioEngineSettings.setAaudioEnabled(enabled)
    }

    fun setUsbOutputBitDepth(bits: Int) {
        audioEngineSettings.setUsbOutputBitDepth(bits)
    }

    fun setMusicQuality(qualityValue: String) {
        viewModelScope.launch {
            userPreferencesRepository.setMusicQualityValue(qualityValue)
        }
    }

    /** 合并所有音源脚本注册的 qualitys（去重排序），并始终保留基础音质兜底。 */
    private fun refreshAvailableMusicQualities() {
        val merged = MusicQualityCatalog.mergeFromSources(lxJsEngine.getSources())
        // 基础音质（128k/320k/flac/24bit）始终并入选项，避免音源未注册时无兜底选项
        val options = MusicQualityCatalog.sort(merged + MusicQualityCatalog.FALLBACK)
        _uiState.update { it.copy(availableMusicQualities = options) }
    }

    fun setShowQueueHistory(show: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setShowQueueHistory(show)
        }
    }

    fun setCrossfadeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setCrossfadeEnabled(enabled)
        }
    }

    fun setCrossfadeDuration(duration: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setCrossfadeDuration(duration)
        }
    }

    fun setPersistentShuffleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPersistentShuffleEnabled(enabled)
        }
    }

    fun setFolderBackGestureNavigation(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFolderBackGestureNavigation(enabled)
        }
    }

    fun setLyricsSourcePreference(preference: LyricsSourcePreference) {
        viewModelScope.launch {
            userPreferencesRepository.setLyricsSourcePreference(preference)
        }
    }

    fun setAutoScanLrcFiles(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setAutoScanLrcFiles(enabled)
        }
    }

    fun setBluetoothLyricsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setBluetoothLyricsEnabled(enabled)
        }
    }

    /**
     * ⚡ 对外广播歌词开关：打开后系统媒体歌名实时刷新为当前歌词，
     * 应用外（通知栏/锁屏/蓝牙设备/车载）即可显示歌词；关闭则恢复原始歌名。
     */
    fun setExternalLyricsBroadcastEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setExternalLyricsBroadcastEnabled(enabled)
        }
    }

    fun setDelayAllFullPlayerContent(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDelayAllFullPlayerContent(enabled)
        }
    }

    fun setDelayAlbumCarousel(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDelayAlbumCarousel(enabled)
        }
    }

    fun setDelaySongMetadata(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDelaySongMetadata(enabled)
        }
    }

    fun setDelayProgressBar(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDelayProgressBar(enabled)
        }
    }

    fun setDelayControls(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDelayControls(enabled)
        }
    }

    fun setFullPlayerPlaceholders(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFullPlayerPlaceholders(enabled)
            if (!enabled) {
                userPreferencesRepository.setTransparentPlaceholders(false)
            }
        }
    }

    fun setTransparentPlaceholders(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setTransparentPlaceholders(enabled)
        }
    }

    fun setFullPlayerPlaceholdersOnClose(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFullPlayerPlaceholdersOnClose(enabled)
        }
    }

    fun setFullPlayerSwitchOnDragRelease(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFullPlayerSwitchOnDragRelease(enabled)
        }
    }

    fun setFullPlayerAppearThreshold(thresholdPercent: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setFullPlayerAppearThreshold(thresholdPercent)
        }
    }

    fun setFullPlayerCloseThreshold(thresholdPercent: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setFullPlayerCloseThreshold(thresholdPercent)
        }
    }

    fun setUseAnimatedLyrics(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setUseAnimatedLyrics(enabled)
        }
    }

    fun setAnimatedLyricsBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setAnimatedLyricsBlurEnabled(enabled)
        }
    }

    fun setAnimatedLyricsBlurStrength(strength: Float) {
        viewModelScope.launch {
            userPreferencesRepository.setAnimatedLyricsBlurStrength(strength)
        }
    }

    fun setLyricsVibrantBackgroundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setLyricsVibrantBackgroundEnabled(enabled)
        }
    }

    fun setPlayerVibrantBackgroundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerVibrantBackgroundEnabled(enabled)
        }
    }

    /** 背景样式三选一：绚丽 / 取色 / 纯色 */
    fun setPlayerBackgroundStyle(style: BackgroundStyle) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerBackgroundStyle(style)
        }
    }

    fun setLyricsBackgroundStyle(style: BackgroundStyle) {
        viewModelScope.launch {
            userPreferencesRepository.setLyricsBackgroundStyle(style)
        }
    }

    /** 按钮 / 文字强制黑白（跟随主题明暗），播放器与歌词页分开 */
    fun setPlayerMonoContentColors(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerMonoContentColors(enabled)
        }
    }

    fun setLyricsMonoContentColors(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setLyricsMonoContentColors(enabled)
        }
    }

    fun setDisableBlurAllOver(disabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDisableBlurAllOver(disabled)
        }
    }

    fun setUseNewTopBar(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setUseNewTopBar(enabled)
        }
    }

    fun setNavBarBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setNavBarBlurEnabled(enabled)
        }
    }

    fun setTransportControlsFlatStyle(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setTransportControlsFlatStyle(enabled)
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            if (isSyncing.value) return@launch
            syncManager.forceRefresh()
        }
    }

    fun setSafeTokenLimitEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setSafeTokenLimitEnabled(enabled)
        }
    }

    val isAutoPlaylistEnabled: StateFlow<Boolean> = aiPreferencesRepository.isAutoPlaylistEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isAutoMetadataEnabled: StateFlow<Boolean> = aiPreferencesRepository.isAutoMetadataEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isAutoDailyMixEnabled: StateFlow<Boolean> = aiPreferencesRepository.isAutoDailyMixEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isAutoPlaylistEvaluationEnabled: StateFlow<Boolean> = aiPreferencesRepository.isAutoPlaylistEvaluationEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isAiRecommendationCardEnabled: StateFlow<Boolean> = aiPreferencesRepository.isAiRecommendationCardEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isAiRecommendationManualOnly: StateFlow<Boolean> = aiPreferencesRepository.isAiRecommendationManualOnly
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    // 首页卡片顺序（空 = 默认顺序）
    val homeCardOrder: StateFlow<List<String>> = userPreferencesRepository.homeCardOrderFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setHomeCardOrder(order: List<String>) {
        viewModelScope.launch { userPreferencesRepository.setHomeCardOrder(order) }
    }

    // 首页卡片显隐（隐藏卡片 id 集合；空 = 全部显示）
    val homeCardHiddenCards: StateFlow<Set<String>> = userPreferencesRepository.homeCardHiddenCardsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun setHomeCardHiddenCards(hidden: Set<String>) {
        viewModelScope.launch { userPreferencesRepository.setHomeCardHiddenCards(hidden) }
    }

    val isLyricsExplanationEnabled: StateFlow<Boolean> = aiPreferencesRepository.isLyricsExplanationEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isCompanionEnabled: StateFlow<Boolean> = aiPreferencesRepository.isCompanionEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val companionVoice: StateFlow<String> = aiPreferencesRepository.companionVoice
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "mimo_default")

    val companionSpeed: StateFlow<Float> = aiPreferencesRepository.companionSpeed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1.0f)

    val mimoTtsApiKey: StateFlow<String> = aiPreferencesRepository.mimoApiKey
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    // ⚡ 首页排行榜开关（设置页可关闭）
    val homeTopListEnabled: StateFlow<Boolean> = userPreferencesRepository.homeTopListEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    // ⚡ 下载：文件名模板 + 跳过已存在文件
    val downloadFileNameTemplate: StateFlow<String> =
        userPreferencesRepository.downloadFileNameTemplateFlow
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                com.theveloper.pixelplay.data.preferences.DownloadFileNameTemplate.ARTIST_TITLE
            )

    val downloadSkipExisting: StateFlow<Boolean> = userPreferencesRepository.downloadSkipExistingFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    fun setDownloadFileNameTemplate(value: String) {
        viewModelScope.launch {
            userPreferencesRepository.setDownloadFileNameTemplate(value)
        }
    }

    fun setDownloadSkipExisting(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDownloadSkipExisting(enabled)
        }
    }

    // ⚡ 下载内嵌：封面 / 歌词标签 / 同名 .lrc
    val downloadEmbedCover: StateFlow<Boolean> = userPreferencesRepository.downloadEmbedCoverFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val downloadEmbedLyrics: StateFlow<Boolean> = userPreferencesRepository.downloadEmbedLyricsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val downloadWriteLrc: StateFlow<Boolean> = userPreferencesRepository.downloadWriteLrcFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    fun setDownloadEmbedCover(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setDownloadEmbedCover(enabled) }
    }

    fun setDownloadEmbedLyrics(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setDownloadEmbedLyrics(enabled) }
    }

    fun setDownloadWriteLrc(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setDownloadWriteLrc(enabled) }
    }

    /** 下载音质（follow = 跟随播放音质） */
    val downloadQualityValue: StateFlow<String> = userPreferencesRepository.downloadQualityValueFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            com.theveloper.pixelplay.data.preferences.MusicQualityCatalog.FOLLOW_PLAYBACK
        )

    fun setDownloadQualityValue(value: String) {
        viewModelScope.launch { userPreferencesRepository.setDownloadQualityValue(value) }
    }

    val isWebRemoteEnabled: StateFlow<Boolean> = aiPreferencesRepository.isWebRemoteEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isWebRemoteSyncMode: StateFlow<Boolean> = aiPreferencesRepository.isWebRemoteSyncMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val isWebRemoteAudioOnDevice: StateFlow<Boolean> = aiPreferencesRepository.isWebRemoteAudioOnDevice
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val webRemotePort: StateFlow<Int> = aiPreferencesRepository.webRemotePort
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 8081)

    val webRemoteThemeColor: StateFlow<String> = aiPreferencesRepository.webRemoteThemeColor
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "#6750A4")

    private val _webRemoteServerAddress = MutableStateFlow<String?>(null)
    val webRemoteServerAddress: StateFlow<String?> = _webRemoteServerAddress.asStateFlow()

    private val _webRemotePin = MutableStateFlow<String?>(null)
    val webRemotePin: StateFlow<String?> = _webRemotePin.asStateFlow()

    private val _isWebRemoteServerRunning = MutableStateFlow(false)
    val isWebRemoteServerRunning: StateFlow<Boolean> = _isWebRemoteServerRunning.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                _webRemoteServerAddress.value = com.theveloper.pixelplay.data.service.http.WebRemoteServerService.serverAddress
                _webRemotePin.value = com.theveloper.pixelplay.data.service.http.WebRemoteServerService.currentPin
                _isWebRemoteServerRunning.value = com.theveloper.pixelplay.data.service.http.WebRemoteServerService.isServerRunning
                delay(1000)
            }
        }

        viewModelScope.launch {
            val enabled = aiPreferencesRepository.isWebRemoteEnabled.first()
            if (enabled && !com.theveloper.pixelplay.data.service.http.WebRemoteServerService.isServerRunning) {
                startWebRemoteServer()
            }
        }
    }

    fun setAutoPlaylistEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setAutoPlaylistEnabled(enabled)
        }
    }

    fun setAutoMetadataEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setAutoMetadataEnabled(enabled)
        }
    }

    fun setAutoDailyMixEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setAutoDailyMixEnabled(enabled)
        }
    }

    fun setAutoPlaylistEvaluationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setAutoPlaylistEvaluationEnabled(enabled)
        }
    }

    fun setAiRecommendationCardEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setAiRecommendationCardEnabled(enabled)
        }
    }

    fun setAiRecommendationManualOnly(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setAiRecommendationManualOnly(enabled)
        }
    }

    fun setLyricsExplanationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setLyricsExplanationEnabled(enabled)
        }
    }

    fun setCompanionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setCompanionEnabled(enabled)
        }
    }

    fun setCompanionVoice(voiceId: String) {
        viewModelScope.launch {
            aiPreferencesRepository.setCompanionVoice(voiceId)
        }
    }

    fun setCompanionSpeed(speed: Float) {
        viewModelScope.launch {
            aiPreferencesRepository.setCompanionSpeed(speed)
        }
    }

    fun setMimoTtsApiKey(apiKey: String) {
        viewModelScope.launch {
            aiPreferencesRepository.setMimoApiKey(apiKey)
        }
    }

    fun setWebRemoteEnabled(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setWebRemoteEnabled(enabled)
            if (enabled) {
                startWebRemoteServer()
            } else {
                stopWebRemoteServer()
            }
        }
    }

    fun setWebRemoteSyncMode(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setWebRemoteSyncMode(enabled)
        }
    }

    fun setWebRemoteAudioOnDevice(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setWebRemoteAudioOnDevice(enabled)
        }
    }

    fun setWebRemotePort(port: Int) {
        viewModelScope.launch {
            val wasRunning = com.theveloper.pixelplay.data.service.http.WebRemoteServerService.isServerRunning
            aiPreferencesRepository.setWebRemotePort(port)
            if (wasRunning) {
                stopWebRemoteServer()
                kotlinx.coroutines.delay(500)
                startWebRemoteServer()
            }
        }
    }

    fun setWebRemoteThemeColor(color: String) {
        viewModelScope.launch {
            aiPreferencesRepository.setWebRemoteThemeColor(color)
            // Update running server's theme color
            if (com.theveloper.pixelplay.data.service.http.WebRemoteServerService.isServerRunning) {
                val intent = android.content.Intent(context, com.theveloper.pixelplay.data.service.http.WebRemoteServerService::class.java)
                intent.action = com.theveloper.pixelplay.data.service.http.WebRemoteServerService.ACTION_UPDATE_THEME
                intent.putExtra("themeColor", color)
                // API 26 以下没有 Context.startForegroundService，统一用 ContextCompat 兜底
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }

    fun startWebRemoteServer() {
        val intent = android.content.Intent(context, com.theveloper.pixelplay.data.service.http.WebRemoteServerService::class.java)
        intent.action = com.theveloper.pixelplay.data.service.http.WebRemoteServerService.ACTION_START_SERVER
        intent.putExtra("audioOnDevice", isWebRemoteAudioOnDevice.value)
        intent.putExtra("themeColor", webRemoteThemeColor.value)
        // API 26 以下没有 Context.startForegroundService，统一用 ContextCompat 兜底
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopWebRemoteServer() {
        val intent = android.content.Intent(context, com.theveloper.pixelplay.data.service.http.WebRemoteServerService::class.java)
        intent.action = com.theveloper.pixelplay.data.service.http.WebRemoteServerService.ACTION_STOP_SERVER
        context.stopService(intent)
    }

    /**
     * Performs a full library rescan - rescans all files from scratch.
     * Use when songs are missing or metadata is incorrect.
     */
    fun fullSyncLibrary() {
        viewModelScope.launch {
            if (isSyncing.value) return@launch
            syncManager.fullSync()
        }
    }

    fun setMinSongDuration(durationMs: Int) {
        viewModelScope.launch {
            if (durationMs == _uiState.value.minSongDuration) return@launch
            userPreferencesRepository.setMinSongDuration(durationMs)
            // Trigger a library rescan so the change takes effect in the database
            syncManager.fullSync()
        }
    }

    fun setMinTracksPerAlbum(minTracks: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setMinTracksPerAlbum(minTracks)
        }
    }

    fun setReplayGainEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setReplayGainEnabled(enabled)
        }
    }

    fun setReplayGainUseAlbumGain(useAlbumGain: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setReplayGainUseAlbumGain(useAlbumGain)
        }
    }

    fun setImmersiveLyricsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setImmersiveLyricsEnabled(enabled)
        }
    }

    fun setImmersiveLyricsTimeout(timeout: Long) {
        viewModelScope.launch {
            userPreferencesRepository.setImmersiveLyricsTimeout(timeout)
        }
    }

    /** 歌词界面自动沉浸后是否**不**放大歌词字体（默认 false = 沉浸时仍放大 25%）。 */
    fun setImmersiveLyricsKeepFontSize(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setImmersiveLyricsKeepFontSize(enabled)
        }
    }

    /** ⚡ Apple Music 动态封面（Canvas）开关（默认关闭：会产生少量在线请求）。 */
    fun setAppleCanvasEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setAppleCanvasEnabled(enabled)
        }
    }

    /** ⚡ 控制按钮玻璃模糊背景开关（默认关闭）。 */
    fun setPlayerGlassControls(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerGlassControls(enabled)
        }
    }

    /**
     * Completely rebuilds the database from scratch.
     * Clears all data including user edits (lyrics, favorites) and rescans.
     * Use when database is corrupted or as a last resort.
     */
    fun rebuildDatabase() {
        viewModelScope.launch {
            if (isSyncing.value) return@launch
            syncManager.rebuildDatabase()
        }
    }

    fun onAiProviderChange(provider: String) {
        viewModelScope.launch {
            aiPreferencesRepository.setAiProvider(provider)

            // Clear existing models immediately to show loading state
            _uiState.update {
                it.copy(
                    availableModels = emptyList(),
                    modelsFetchError = null,
                    isLoadingModels = false
                )
            }

            // Small delay to let the provider preference propagate to StateFlows
            delay(100)

            // Fetch models for the newly selected provider if we have an API key
            val apiKey = aiPreferencesRepository.getApiKey(AiProvider.fromString(provider)).first()

            if (apiKey.isNotBlank()) {
                fetchAvailableModels(apiKey, provider)
            }
        }
    }

    fun onSafeTokenModeChange(enabled: Boolean) {
        viewModelScope.launch {
            aiPreferencesRepository.setSafeTokenLimitEnabled(enabled)
        }
    }

    /** Force a model list refresh even if a list is already cached. */
    fun refreshModels() {
        viewModelScope.launch {
            val provider = aiProvider.value
            val apiKey = aiPreferencesRepository.getApiKey(AiProvider.fromString(provider)).first()
            if (apiKey.isBlank()) {
                _uiState.update { it.copy(modelsFetchError = "请先填写 API Key") }
                return@launch
            }
            _uiState.update { it.copy(availableModels = emptyList(), modelsFetchError = null) }
            fetchAvailableModels(apiKey, provider)
        }
    }

    fun loadModelsForCurrentProvider() {
        viewModelScope.launch {
            if (_uiState.value.isLoadingModels) return@launch
            if (_uiState.value.availableModels.isNotEmpty()) return@launch
            
            val provider = aiProvider.value
            val apiKey = aiPreferencesRepository.getApiKey(AiProvider.fromString(provider)).first()
            
            if (apiKey.isNotBlank()) {
                fetchAvailableModels(apiKey, provider)
            }
        }
    }

    private fun clearModelsState(provider: String) {
        _uiState.update {
            it.copy(
                availableModels = emptyList(),
                modelsFetchError = null
            )
        }
        viewModelScope.launch {
            aiPreferencesRepository.setModel(AiProvider.fromString(provider), "")
        }
    }

    private fun fetchAvailableModels(apiKey: String, providerName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingModels = true, modelsFetchError = null) }
            try {
                val provider = AiProvider.fromString(providerName)
                val baseUrl = if (provider.hasConfigurableUrl) {
                    aiPreferencesRepository.getBaseUrl(provider).first()
                } else {
                    ""
                }
                val aiClient = aiClientFactory.createClient(provider, apiKey, baseUrl)
                val models = aiClient.getAvailableModels(apiKey)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .map { com.theveloper.pixelplay.data.ai.GeminiModel(it, formatModelDisplayName(it)) }
                
                _uiState.update { 
                    it.copy(
                        availableModels = models, 
                        isLoadingModels = false,
                        modelsFetchError = null
                    ) 
                }

                // Auto-select first model if nothing is selected yet
                val currentModel = aiPreferencesRepository.getModel(provider).first()
                val availableModelNames = models.map { it.name }.toSet()
                if (models.isNotEmpty() && (currentModel.isBlank() || currentModel !in availableModelNames)) {
                    val firstModel = models.first().name
                    aiPreferencesRepository.setModel(provider, firstModel)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingModels = false,
                        modelsFetchError = e.message ?: context.getString(R.string.models_fetch_failed),
                    )
                }
            }
        }
    }

    private fun formatModelDisplayName(modelName: String): String {
        return modelName
            .removePrefix("models/")
            .replace('-', ' ')
            .replace('_', ' ')
            .split(' ')
            .joinToString(" ") { token ->
                token.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
    }


    fun setNavBarCornerRadius(radius: Int) {
        viewModelScope.launch { userPreferencesRepository.setNavBarCornerRadius(radius) }
    }
    /**
     * Triggers a test crash to verify the crash handler is working correctly.
     * This should only be used for testing in Developer Options.
     */
    fun triggerTestCrash() {
        throw RuntimeException(context.getString(R.string.dev_test_crash_message))
    }

    fun resetSetupFlow() {
        viewModelScope.launch {
            userPreferencesRepository.setInitialSetupDone(false)
        }
    }

    // ===== Developer Options =====

    val albumArtQuality: StateFlow<AlbumArtQuality> = userPreferencesRepository.albumArtQualityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AlbumArtQuality.MEDIUM)

    val useSmoothCorners: StateFlow<Boolean> = userPreferencesRepository.useSmoothCornersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val tapBackgroundClosesPlayer: StateFlow<Boolean> = userPreferencesRepository.tapBackgroundClosesPlayerFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    /** 首页顶部留白高度（dp），默认 64（对应原顶部栏高度）。 */
    val homeTopWhitespaceDp: StateFlow<Int> = userPreferencesRepository.homeTopWhitespaceDp
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 64)

    fun setHomeTopWhitespaceDp(dp: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setHomeTopWhitespaceDp(dp)
        }
    }

    fun setAlbumArtQuality(quality: AlbumArtQuality) {
        viewModelScope.launch {
            userPreferencesRepository.setAlbumArtQuality(quality)
        }
    }

    fun setAlbumArtCacheLimitMb(limitMb: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setAlbumArtCacheLimitMb(limitMb)
            com.theveloper.pixelplay.utils.AlbumArtCacheManager.configuredCacheLimitMb = limitMb.toLong()
        }
    }

    fun setUseSmoothCorners(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setUseSmoothCorners(enabled)
        }
    }

    fun setTapBackgroundClosesPlayer(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setTapBackgroundClosesPlayer(enabled)
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setHapticsEnabled(enabled)
        }
    }

    fun setBackupInfoDismissed(dismissed: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupInfoDismissed(dismissed)
        }
    }

    fun exportAppData(uri: Uri, sections: Set<BackupSection>, format: BackupFormat = BackupFormat.PXPL) {
        if (sections.isEmpty() || _uiState.value.isDataTransferInProgress) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDataTransferInProgress = true) }
            _dataTransferProgress.value = BackupTransferProgressUpdate(
                operation = BackupOperationType.EXPORT,
                step = 0,
                totalSteps = 1,
                title = context.getString(R.string.backup_progress_preparing_backup),
                detail = context.getString(R.string.backup_progress_starting_backup_task),
            )
            val result = backupManager.export(uri, sections, format) { progress ->
                _dataTransferProgress.value = progress
            }
            result.fold(
                onSuccess = { _dataTransferEvents.emit(context.getString(R.string.data_exported_successfully)) },
                onFailure = {
                    _dataTransferEvents.emit(
                        context.getString(
                            R.string.export_failed_format,
                            it.localizedMessage ?: context.getString(R.string.error_unknown),
                        ),
                    )
                },
            )
            delay(300)
            _uiState.update { it.copy(isDataTransferInProgress = false) }
            _dataTransferProgress.value = null
        }
    }

    fun inspectBackupFile(uri: Uri) {
        if (_uiState.value.isInspectingBackup) return
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingBackup = true, backupValidationErrors = emptyList(), restorePlan = null) }
            val result = backupManager.inspectBackup(uri)
            result.fold(
                onSuccess = { plan ->
                    _uiState.update { it.copy(restorePlan = plan, isInspectingBackup = false) }
                },
                onFailure = { error ->
                    _dataTransferEvents.emit(
                        context.getString(
                            R.string.backup_invalid_format,
                            error.localizedMessage ?: context.getString(R.string.error_unknown),
                        ),
                    )
                    _uiState.update { it.copy(isInspectingBackup = false) }
                }
            )
        }
    }

    fun updateRestorePlanSelection(selectedModules: Set<BackupSection>) {
        _uiState.update { state ->
            state.restorePlan?.let { plan ->
                state.copy(restorePlan = plan.copy(selectedModules = selectedModules))
            } ?: state
        }
    }

    fun restoreFromPlan(uri: Uri) {
        val plan = _uiState.value.restorePlan ?: return
        if (plan.selectedModules.isEmpty() || _uiState.value.isDataTransferInProgress) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDataTransferInProgress = true) }
            _dataTransferProgress.value = BackupTransferProgressUpdate(
                operation = BackupOperationType.IMPORT,
                step = 0,
                totalSteps = 1,
                title = context.getString(R.string.backup_progress_preparing_restore),
                detail = context.getString(R.string.backup_progress_starting_task),
            )
            val result = backupManager.restore(uri, plan) { progress ->
                _dataTransferProgress.value = progress
            }
            when (result) {
                is RestoreResult.Success -> {
                    syncManager.sync()
                }
                is RestoreResult.PartialFailure -> {
                    if (result.succeeded.isNotEmpty() || !result.rolledBack) {
                        syncManager.sync()
                    }
                }
                is RestoreResult.TotalFailure -> Unit
            }
            delay(300)
            _uiState.update {
                it.copy(
                    isDataTransferInProgress = false,
                    restorePlan = null,
                    restoreResult = result
                )
            }
            _dataTransferProgress.value = null
        }
    }

    /** 恢复模式（合并 / 覆盖）：只更新 plan，不重新解析备份文件。 */
    fun setRestoreMode(mode: RestoreMode) {
        _uiState.update { state ->
            val plan = state.restorePlan ?: return@update state
            state.copy(
                restorePlan = plan.copy(
                    restoreMode = mode,
                    moduleDetails = plan.moduleDetails.mapValues { (_, detail) ->
                        detail.copy(willOverwrite = mode == RestoreMode.OVERWRITE)
                    }
                )
            )
        }
    }

    fun dismissRestoreResult() {
        _uiState.update { it.copy(restoreResult = null) }
    }

    /** 导出前估算各模块条目数（打开选择页时调用一次）。 */
    fun refreshBackupEntryEstimates(sections: Set<BackupSection> = BackupSection.defaultSelection) {
        if (sections.isEmpty()) return
        viewModelScope.launch {
            val estimates = backupManager.estimateEntryCounts(sections)
            _uiState.update { it.copy(backupEntryEstimates = estimates) }
        }
    }

    fun clearRestorePlan() {
        _uiState.update { it.copy(restorePlan = null, backupValidationErrors = emptyList()) }
    }

    fun removeBackupHistoryEntry(entry: BackupHistoryEntry) {
        viewModelScope.launch {
            backupManager.removeBackupHistoryEntry(entry.uri)
        }
    }

    fun setSongFilterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setSongFilterEnabled(enabled)
        }
    }

    fun addSongFilterKeyword(keyword: String, matchMode: UserPreferencesRepository.SongFilterMatchMode) {
        viewModelScope.launch {
            userPreferencesRepository.addSongFilterKeyword(keyword, matchMode)
        }
    }

    fun updateSongFilterKeyword(keyword: String, matchMode: UserPreferencesRepository.SongFilterMatchMode, enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.updateSongFilterKeyword(keyword, matchMode, enabled)
        }
    }

    fun removeSongFilterKeyword(keyword: String) {
        viewModelScope.launch {
            userPreferencesRepository.removeSongFilterKeyword(keyword)
        }
    }

    fun clearSongFilterKeywords() {
        viewModelScope.launch {
            userPreferencesRepository.clearSongFilterKeywords()
        }
    }

    fun setCarModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setCarModeEnabled(enabled)
        }
    }

    /** 「竖屏强制平板布局」：竖屏下也用平板外壳与内容排版。 */
    fun setForceTabletLayout(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setForceTabletLayout(enabled)
        }
    }

    /** 「软件缩放」：percent 会被仓库收敛到合法区间。 */
    fun setUiScale(percent: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setUiScale(percent)
        }
    }

    fun setFloatingLyricsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFloatingLyricsEnabled(enabled)
        }
    }

    fun setFloatingLyricsLineMode(mode: String) {
        viewModelScope.launch {
            userPreferencesRepository.setFloatingLyricsLineMode(mode)
        }
    }

    fun setFloatingLyricsLocked(locked: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFloatingLyricsLocked(locked)
        }
    }

    fun setFloatingLyricsEdgeSnap(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFloatingLyricsEdgeSnap(enabled)
        }
    }

    fun setFloatingLyricsAnimations(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setFloatingLyricsAnimations(enabled)
        }
    }

    fun setFloatingLyricsScale(percent: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setFloatingLyricsScale(percent)
        }
    }

    fun setFloatingLyricsBackgroundAlpha(percent: Int) {
        viewModelScope.launch {
            userPreferencesRepository.setFloatingLyricsBackgroundAlpha(percent)
        }
    }

    fun setGlyphMatrixEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setGlyphMatrixEnabled(enabled)
        }
    }

    fun setGlyphMatrixDisplayMode(mode: String) {
        viewModelScope.launch {
            userPreferencesRepository.setGlyphMatrixDisplayMode(mode)
        }
    }

    fun setCenterNavButtonMode(mode: CenterNavButtonMode) {
        viewModelScope.launch {
            userPreferencesRepository.setCenterNavButtonMode(mode)
        }
    }

    fun setDiscoverShowRoaming(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setDiscoverShowRoaming(enabled) }
    }

    fun setDiscoverShowRadio(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setDiscoverShowRadio(enabled) }
    }

    fun setDiscoverShowAi(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setDiscoverShowAi(enabled) }
    }

    fun setLxSourcePromptDismissed(dismissed: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setLxSourcePromptDismissed(dismissed) }
    }

    fun setForceSoftwareBlur(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setForceSoftwareBlur(enabled) }
    }

}
