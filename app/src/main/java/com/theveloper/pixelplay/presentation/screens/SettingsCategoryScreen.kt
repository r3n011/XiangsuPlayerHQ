package com.theveloper.pixelplay.presentation.screens

import com.theveloper.pixelplay.utils.localizedStringResource
import com.theveloper.pixelplay.utils.AppLocaleManager

import com.theveloper.pixelplay.presentation.navigation.navigateSafely
import com.theveloper.pixelplay.presentation.components.PixelAlertDialog
import com.theveloper.pixelplay.presentation.components.BackupModuleSelectionDialog
import com.theveloper.pixelplay.presentation.components.BackupRestoreModeSelector
import com.theveloper.pixelplay.presentation.components.BackupSensitiveWarningCard
import com.theveloper.pixelplay.presentation.components.BackupSectionGroupedSelectionList
import com.theveloper.pixelplay.presentation.components.RestoreResultDialog
import com.theveloper.pixelplay.presentation.components.TranscodeCacheListDialog
import com.theveloper.pixelplay.utils.TranscodeCacheManager
import com.theveloper.pixelplay.utils.KuromojiEngine
import com.theveloper.pixelplay.data.preferences.UserPreferencesRepository
import com.theveloper.pixelplay.data.network.lyrics.providers.LyricsSearchStrategy
import com.theveloper.pixelplay.data.preferences.dataStore
import com.theveloper.pixelplay.data.preferences.STARTUP_ANIMATION_STYLE_PREF_KEY
import com.theveloper.pixelplay.data.preferences.StartupAnimationStyle
import com.theveloper.pixelplay.data.preferences.MiniPlayerStyle
import com.theveloper.pixelplay.data.preferences.MINI_PLAYER_STYLE_PREF_KEY
import com.theveloper.pixelplay.data.preferences.MINI_PLAYER_CORNER_RADIUS_PREF_KEY
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.map
import com.theveloper.pixelplay.data.ai.provider.AiProvider
import java.util.Locale
import java.util.Date
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.rotate

import android.content.Context
import android.content.Intent
import androidx.activity.result.PickVisualMediaRequest
import android.app.Activity
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LinearScale
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.Palette
import com.theveloper.pixelplay.presentation.components.ExpressiveButtonGroup
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.backup.model.BackupHistoryEntry
import com.theveloper.pixelplay.data.backup.model.BackupOperationType
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.BackupFormat
import com.theveloper.pixelplay.data.backup.model.BackupTransferProgressUpdate
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.RestorePlan
import com.theveloper.pixelplay.data.preferences.AppLanguage
import com.theveloper.pixelplay.data.preferences.AppThemeMode
import com.theveloper.pixelplay.data.preferences.BackgroundStyle
import com.theveloper.pixelplay.data.preferences.CollagePattern
import com.theveloper.pixelplay.data.preferences.CarouselStyle
import com.theveloper.pixelplay.data.preferences.LaunchTab
import com.theveloper.pixelplay.data.preferences.MusicQualityCatalog
import com.theveloper.pixelplay.data.preferences.LibraryNavigationMode
import com.theveloper.pixelplay.data.preferences.NavBarStyle
import com.theveloper.pixelplay.data.preferences.NavRailStyle
import com.theveloper.pixelplay.data.preferences.ThemePreference
import com.theveloper.pixelplay.data.preferences.PlayerBackgroundMode
import com.theveloper.pixelplay.data.preferences.TabletPlayerLayout
import com.theveloper.pixelplay.data.preferences.PlayerStyle
import com.theveloper.pixelplay.data.preferences.ThemePreferencesRepository
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.model.LyricsSourcePreference
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import com.theveloper.pixelplay.presentation.viewmodel.ApiSettingsViewModel
import com.theveloper.pixelplay.data.ai.GeminiModel
import com.theveloper.pixelplay.presentation.components.CollapsibleCommonTopBar
import com.theveloper.pixelplay.presentation.components.CustomPlayerBackground
import com.theveloper.pixelplay.presentation.components.ExpressiveTopBarContent
import com.theveloper.pixelplay.presentation.components.FileExplorerDialog
import com.theveloper.pixelplay.presentation.components.GlyphMatrixPreview
import com.theveloper.pixelplay.presentation.components.LyricsSourceOrderSheet
import com.theveloper.pixelplay.presentation.components.MiniPlayerHeight
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape
import com.theveloper.pixelplay.presentation.components.PlayerProgressStyle
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.model.SettingsCategory
import com.theveloper.pixelplay.presentation.navigation.Screen
import com.theveloper.pixelplay.presentation.bit.BitSettingsEntryCard
import com.theveloper.pixelplay.presentation.viewmodel.LyricsRefreshProgress
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.SettingsViewModel
import com.theveloper.pixelplay.MainActivity
import com.theveloper.pixelplay.ui.theme.AppFontDisplayNames
import com.theveloper.pixelplay.ui.theme.CUSTOM_FONT_PREFIX
import com.theveloper.pixelplay.ui.theme.DOWNLOADABLE_APP_FONTS
import com.theveloper.pixelplay.ui.theme.GoogleSansRounded
import com.theveloper.pixelplay.ui.theme.LocalAppFontFamily
import com.theveloper.pixelplay.ui.theme.customFontDisplayName
import com.theveloper.pixelplay.ui.theme.downloadAppFont
import com.theveloper.pixelplay.ui.theme.importCustomFont
import com.theveloper.pixelplay.ui.theme.isAppFontDownloaded
import com.theveloper.pixelplay.ui.theme.listCustomFonts
import dev.chrisbanes.haze.hazeSource

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsCategoryScreen(
    categoryId: String,
    navController: NavController,
    playerViewModel: PlayerViewModel,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    statsViewModel: com.theveloper.pixelplay.presentation.viewmodel.StatsViewModel = hiltViewModel(),
    highlightSetting: String? = null,
    onBackClick: () -> Unit,
    showBackButton: Boolean = true,
    /** 平板双栏模式下，插件中心需要交给外层 NavHost 全屏打开 */
    onOpenPluginCenter: (() -> Unit)? = null,
    /** 听歌数据研究计划：协议页 / 公告页路由只在外层 NavHost，平板双栏需由外层打开 */
    onOpenResearchLegal: ((Boolean) -> Unit)? = null,
    onOpenResearchNotices: (() -> Unit)? = null
) {
    val category = SettingsCategory.fromId(categoryId) ?: return
    val context = LocalContext.current

    // Hoisted string resources (for use inside lambdas/callbacks)
    val toastLibrarySyncFinished = stringResource(R.string.toast_library_sync_finished)
    val syncFullRescanLabel = stringResource(R.string.setcat_sync_full_rescan_label)
    val toastFullRescanStarted = stringResource(R.string.toast_full_rescan_started)
    val toastBatteryAlreadyDisabled = stringResource(R.string.toast_battery_already_disabled)
    val toastBatterySettingsUnavailable = stringResource(R.string.toast_battery_settings_unavailable)
    val dialogPaletteRegeneratedFormat = stringResource(R.string.dialog_palette_regenerated)
    val dialogPaletteRegenerateFailedFormat = stringResource(R.string.dialog_palette_regenerate_failed)
    val toastRegeneratedPalettesAllFormat = stringResource(R.string.toast_regenerated_palettes_all)
    val toastRegeneratedPalettesPartialFormat = stringResource(R.string.toast_regenerated_palettes_partial)
    val syncIndicatorRebuilding = stringResource(R.string.sync_indicator_rebuilding)
    val toastRebuildingDatabase = stringResource(R.string.toast_rebuilding_database)
    val toastDailyMixRegenerationStarted = stringResource(R.string.toast_daily_mix_regeneration_started)
    val toastStatsRegenerationStarted = stringResource(R.string.toast_stats_regeneration_started)
    val backupFileNameFormat = stringResource(R.string.backup_file_name_format)
    
    // State Collection (Duplicated from SettingsScreen for now to ensure functionality)
    val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val currentPath by settingsViewModel.currentPath.collectAsStateWithLifecycle()
    val directoryChildren by settingsViewModel.currentDirectoryChildren.collectAsStateWithLifecycle()
    val availableStorages by settingsViewModel.availableStorages.collectAsStateWithLifecycle()
    val selectedStorageIndex by settingsViewModel.selectedStorageIndex.collectAsStateWithLifecycle()
    val isLoadingDirectories by settingsViewModel.isLoadingDirectories.collectAsStateWithLifecycle()
    val isExplorerPriming by settingsViewModel.isExplorerPriming.collectAsStateWithLifecycle()
    val isExplorerReady by settingsViewModel.isExplorerReady.collectAsStateWithLifecycle()
    val isCurrentDirectoryResolved by settingsViewModel.isCurrentDirectoryResolved.collectAsStateWithLifecycle()
    val isSyncing by settingsViewModel.isSyncing.collectAsStateWithLifecycle()
    val syncProgress by settingsViewModel.syncProgress.collectAsStateWithLifecycle()
    val dataTransferProgress by settingsViewModel.dataTransferProgress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val paletteRegenerateTargets by playerViewModel.paletteRegenerationTargets.collectAsStateWithLifecycle()
    val scrollHideChrome by playerViewModel.scrollHideChrome.collectAsStateWithLifecycle()
    val navRailStyle by playerViewModel.navRailStyle.collectAsStateWithLifecycle()
    val explorerRoot = settingsViewModel.explorerRoot()

    // Local State
    var showExplorerSheet by remember { mutableStateOf(false) }
    var refreshRequested by remember { mutableStateOf(false) }
    var syncRequestObservedRunning by remember { mutableStateOf(false) }
    var syncIndicatorLabel by remember { mutableStateOf<String?>(null) }
    var showClearLyricsDialog by remember { mutableStateOf(false) }
    var vibrantBgConfirmTarget by remember { mutableStateOf<String?>(null) } // "lyrics" / "player"，低版本开启前需警告确认
    var showRebuildDatabaseWarning by remember { mutableStateOf(false) }
    var showDownloadPathDialog by remember { mutableStateOf(false) }
    var downloadPathOptions by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var showRegenerateDailyMixDialog by remember { mutableStateOf(false) }
    var showRegenerateStatsDialog by remember { mutableStateOf(false) }
    var showRegenerateAllPalettesDialog by remember { mutableStateOf(false) }
    var showExportDataDialog by remember { mutableStateOf(false) }
    var showExportFormatDialog by remember { mutableStateOf(false) }
    var showImportFlow by remember { mutableStateOf(false) }
    var exportSections by remember { mutableStateOf(BackupSection.defaultSelection) }
    var exportFormat by remember { mutableStateOf<BackupFormat>(BackupFormat.PXPL) }
    var importFileUri by remember { mutableStateOf<Uri?>(null) }
    // 导出敏感数据前确认（credentials 已勾选时）
    var showExportSensitiveConfirm by remember { mutableStateOf(false) }
    // 恢复前二次确认（覆盖模式额外警示）
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var minSongDurationDraft by remember(uiState.minSongDuration) {
        mutableStateOf(uiState.minSongDuration.toFloat())
    }
    var minTracksPerAlbumDraft by remember(uiState.minTracksPerAlbum) {
        mutableStateOf(uiState.minTracksPerAlbum.toFloat())
    }
    var albumArtCacheLimitDraft by remember(uiState.albumArtCacheLimitMb) {
        mutableStateOf(uiState.albumArtCacheLimitMb.toFloat())
    }
    var transcodeCacheLimitDraft by remember(uiState.transcodeCacheSizeLimitMb) {
        mutableStateOf(uiState.transcodeCacheSizeLimitMb.toFloat())
    }
    var transcodeCleanupThresholdDraft by remember(uiState.transcodeCleanupThresholdPercent) {
        mutableStateOf(uiState.transcodeCleanupThresholdPercent.toFloat())
    }
    var showTranscodeCacheList by remember { mutableStateOf(false) }
    var transcodeCacheEntries by remember { mutableStateOf(TranscodeCacheManager.getCacheEntries()) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            settingsViewModel.exportAppData(uri, exportSections, exportFormat)
        }
    }

    val importFilePicker = rememberLauncherForActivityResult(
        // 用 OpenDocument 而不是 GetContent：GetContent 只给临时读权限，
        // 备份历史里的 URI 在进程重启后就会打不开；这里同时申请持久化权限。
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            importFileUri = uri
            settingsViewModel.inspectBackupFile(uri)
        }
    }

    val downloadFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            settingsViewModel.setDownloadPath(uri.toString())
            showDownloadPathDialog = false
        }
    }

    // USB 相关状态
    var showUsbDeviceSelector by remember { mutableStateOf(false) }
    val usbDacManager = remember {
        val entryPoint = dagger.hilt.android.EntryPointAccessors.fromApplication(
            context.applicationContext,
            com.theveloper.pixelplay.presentation.components.UsbDacEntryPoint::class.java
        )
        entryPoint.usbDacManager
    }
    val usbExclusiveActive by usbDacManager.exclusiveModeActive.collectAsStateWithLifecycle()
    val usbActiveDevice by usbDacManager.activeDevice.collectAsStateWithLifecycle()
    val usbCurrentFormat by usbDacManager.currentFormat.collectAsStateWithLifecycle()
    val usbCapabilities by usbDacManager.capabilities.collectAsStateWithLifecycle()
    val usbOutputStats by usbDacManager.outputStats.collectAsStateWithLifecycle()
    val toastUsbActivated = stringResource(R.string.usb_exclusive_toast_activated)
    val toastUsbActivateFailed = stringResource(R.string.usb_exclusive_toast_activate_failed)

    LaunchedEffect(Unit) {
        settingsViewModel.dataTransferEvents.collectLatest { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(isSyncing, refreshRequested) {
        if (!refreshRequested) return@LaunchedEffect

        if (isSyncing) {
            syncRequestObservedRunning = true
        } else if (syncRequestObservedRunning) {
            Toast.makeText(context, toastLibrarySyncFinished, Toast.LENGTH_SHORT).show()
            refreshRequested = false
            syncRequestObservedRunning = false
            syncIndicatorLabel = null
        }
    }

    var showPaletteRegenerateSheet by remember { mutableStateOf(false) }
    var isPaletteRegenerateRunning by remember { mutableStateOf(false) }
    var isPaletteBulkRegenerateRunning by remember { mutableStateOf(false) }
    var paletteBulkCompletedCount by remember { mutableStateOf(0) }
    var paletteBulkTotalCount by remember { mutableStateOf(0) }
    var paletteSongSearchQuery by remember { mutableStateOf("") }
    val paletteRegenerateSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isAnyPaletteRegenerateRunning = isPaletteRegenerateRunning || isPaletteBulkRegenerateRunning
    val filteredPaletteSongs = remember(paletteRegenerateTargets, paletteSongSearchQuery) {
        val query = paletteSongSearchQuery.trim()
        if (query.isBlank()) {
            paletteRegenerateTargets
        } else {
            paletteRegenerateTargets.filter { song ->
                song.title.contains(query, ignoreCase = true) ||
                    song.displayArtist.contains(query, ignoreCase = true) ||
                    song.album.contains(query, ignoreCase = true)
            }
        }
    }

    // Auto-load models when entering the AI settings page or when provider/key changes
    // Removed AI integration

    // TopBar Animations (identical to SettingsScreen)
    // TopBar Animations (identical to SettingsScreen)
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()
    
    val categoryTitle = stringResource(category.titleRes)
    val isLongTitle = categoryTitle.length > 13
    
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val minTopBarHeight = 64.dp + statusBarHeight
    val maxTopBarHeight = if (isLongTitle) 200.dp else 180.dp //for 2 lines use 220 and make text use \n

    val minTopBarHeightPx = with(density) { minTopBarHeight.toPx() }
    val maxTopBarHeightPx = with(density) { maxTopBarHeight.toPx() }
    
    val titleMaxLines = if (isLongTitle) 2 else 1

    val topBarHeight = remember(maxTopBarHeightPx) { Animatable(maxTopBarHeightPx) }
    var collapseFraction by remember { mutableStateOf(0f) }

    LaunchedEffect(topBarHeight.value, maxTopBarHeightPx) {
        collapseFraction =
                1f -
                        ((topBarHeight.value - minTopBarHeightPx) /
                                        (maxTopBarHeightPx - minTopBarHeightPx))
                                .coerceIn(0f, 1f)
    }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                val isScrollingDown = delta < 0

                if (!isScrollingDown &&
                                (lazyListState.firstVisibleItemIndex > 0 ||
                                        lazyListState.firstVisibleItemScrollOffset > 0)
                ) {
                    return Offset.Zero
                }

                val previousHeight = topBarHeight.value
                val newHeight =
                        (previousHeight + delta).coerceIn(minTopBarHeightPx, maxTopBarHeightPx)
                val consumed = newHeight - previousHeight

                if (consumed.roundToInt() != 0) {
                    coroutineScope.launch { topBarHeight.snapTo(newHeight) }
                }

                val canConsumeScroll = !(isScrollingDown && newHeight == minTopBarHeightPx)
                return if (canConsumeScroll) Offset(0f, consumed) else Offset.Zero
            }
        }
    }

    LaunchedEffect(lazyListState.isScrollInProgress) {
        if (!lazyListState.isScrollInProgress) {
            val shouldExpand = topBarHeight.value > (minTopBarHeightPx + maxTopBarHeightPx) / 2
            val canExpand =
                    lazyListState.firstVisibleItemIndex == 0 &&
                            lazyListState.firstVisibleItemScrollOffset == 0

            val targetValue =
                    if (shouldExpand && canExpand) maxTopBarHeightPx else minTopBarHeightPx

            if (topBarHeight.value != targetValue) {
                coroutineScope.launch {
                    topBarHeight.animateTo(targetValue, spring(stiffness = Spring.StiffnessMedium))
                }
            }
        }
    }

    Box(
        modifier =
            Modifier.nestedScroll(nestedScrollConnection).fillMaxSize()
    ) {
        val currentTopBarHeightDp = with(density) { topBarHeight.value.toDp() }
        
        LazyColumn(
            state = lazyListState,
            modifier = Modifier.fillMaxSize().hazeSource(MainActivity.LocalHazeState.current),
            contentPadding = PaddingValues(
                top = currentTopBarHeightDp + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = MiniPlayerHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
            )
        ) {
            item {
               // Use a simple Column for now, or ExpressiveSettingsGroup if preferred strictly for items
               Column(
                    modifier = Modifier.background(Color.Transparent)
               ) {
                    when (category) {
                        SettingsCategory.AI_INTEGRATION -> {
                            BitSettingsEntryCard(
                                onClick = {
                                    navController.navigateSafely(Screen.BitSettings.route)
                                }
                            )
                            AiIntegrationSettingsContent(
                                settingsViewModel = settingsViewModel,
                                onOpenSeparations = { navController.navigateSafely(Screen.AiSeparations.route) }
                            )
                        }
                        SettingsCategory.RESEARCH -> {
                            ResearchSettingsContent(
                                onOpenLegal = { consentMode ->
                                    val openLegal = onOpenResearchLegal
                                    if (openLegal != null) {
                                        openLegal(consentMode)
                                    } else {
                                        navController.navigateSafely(
                                            Screen.ResearchLegal.createRoute(consentMode)
                                        )
                                    }
                                },
                                onOpenNotices = {
                                    val openNotices = onOpenResearchNotices
                                    if (openNotices != null) {
                                        openNotices()
                                    } else {
                                        navController.navigateSafely(Screen.ResearchNotices.route)
                                    }
                                },
                            )
                        }
                        SettingsCategory.USB_EXCLUSIVE -> {
                            val usbDirectSupported = Build.VERSION.SDK_INT >= 34
                            val deviceName = usbActiveDevice?.displayName ?: uiState.currentUsbDeviceName
                            val stateText = when {
                                usbExclusiveActive -> stringResource(R.string.usb_state_exclusive)
                                deviceName != null -> stringResource(R.string.usb_state_connected)
                                else -> stringResource(R.string.usb_state_inactive)
                            }
                            val formatText = usbCurrentFormat?.let { format ->
                                stringResource(
                                    R.string.usb_spec_format,
                                    if (usbCapabilities?.isUac2 == true) "UAC2" else "UAC1",
                                    format.sampleRate,
                                    format.bitDepth,
                                    format.channels,
                                )
                            } ?: stringResource(R.string.usb_spec_unknown)
                            val dopSupported =
                                (usbCapabilities?.sampleRates?.maxOrNull() ?: 0) >= 176_400

                            if (!usbDirectSupported) {
                                Card(
                                    shape = AbsoluteSmoothCornerShape(22.dp, 60),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.usb_direct_unsupported_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            text = stringResource(R.string.usb_direct_unsupported_body),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }

                            SettingsSubsection(title = stringResource(R.string.usb_status_section)) {
                                Card(
                                    shape = AbsoluteSmoothCornerShape(22.dp, 60),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (usbExclusiveActive) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                                    .background(
                                                        if (usbExclusiveActive) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.surfaceVariant
                                                        }
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.rounded_usb_24),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                    tint = if (usbExclusiveActive) {
                                                        MaterialTheme.colorScheme.onPrimary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = deviceName
                                                        ?: stringResource(R.string.setcat_usb_exclusive_mode_subtitle_disconnected),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = stateText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (usbExclusiveActive) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                            if (usbExclusiveActive) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.usb_bit_perfect_badge),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Text(
                                            text = formatText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (usbExclusiveActive) {
                                            val unhealthy = usbOutputStats.underruns > 0 ||
                                                usbOutputStats.submitErrors > 0
                                            Text(
                                                text = stringResource(
                                                    R.string.usb_direct_stats,
                                                    usbOutputStats.underruns,
                                                    usbOutputStats.overruns,
                                                    usbOutputStats.submitErrors
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (unhealthy) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                }

                                // ⚡ 操作按钮移出状态卡：状态卡只呈现状态，动作独立成行；
                                //    圆角统一到设置页标准 22dp（原先走 M3 默认胶囊，与其它设置项不一致）
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            scope.launch {
                                                val found = usbDacManager.scanDevices()
                                                if (found.isEmpty()) {
                                                    playerViewModel.sendToast(
                                                        context.getString(R.string.usb_status_none_found)
                                                    )
                                                } else {
                                                    playerViewModel.sendToast(
                                                        context.getString(
                                                            R.string.usb_status_found,
                                                            found.size
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(22.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text(stringResource(R.string.usb_status_rescan)) }
                                    FilledTonalButton(
                                        onClick = { showUsbDeviceSelector = true },
                                        shape = RoundedCornerShape(22.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text(stringResource(R.string.usb_status_switch_device)) }
                                }
                            }

                            SettingsSubsection(title = stringResource(R.string.usb_section_output)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_usb_exclusive_mode_title),
                                    subtitle = run {
                                        val base = deviceName?.let {
                                            stringResource(R.string.setcat_usb_exclusive_mode_subtitle_connected, it)
                                        } ?: stringResource(R.string.setcat_usb_exclusive_mode_subtitle_disconnected)
                                        val depthSuffix = if (uiState.usbExclusiveModeEnabled) {
                                            " · ${uiState.usbOutputBitDepthBits}-bit"
                                        } else {
                                            ""
                                        }
                                        val activeSuffix =
                                            if (usbExclusiveActive && usbActiveDevice != null) " · ✓" else ""
                                        base + depthSuffix + activeSuffix
                                    },
                                    checked = uiState.usbExclusiveModeEnabled && usbDirectSupported,
                                    enabled = usbDirectSupported,
                                    onCheckedChange = { enabled ->
                                        if (enabled && uiState.currentUsbDeviceName == null) {
                                            // 自动发现 USB 音频设备：找到则直接使用并请求权限激活；
                                            // 找不到再打开设备选择对话框
                                            coroutineScope.launch {
                                                val found = usbDacManager.scanDevices()
                                                val first = found.firstOrNull()
                                                if (first != null) {
                                                    settingsViewModel.selectUsbDevice(first)
                                                    usbDacManager.requestAndActivateExclusiveMode(context, first) { success ->
                                                        if (success) {
                                                            settingsViewModel.setUsbExclusiveModeEnabled(true)
                                                        } else {
                                                            settingsViewModel.setUsbExclusiveModeEnabled(false)
                                                            showUsbDeviceSelector = true
                                                        }
                                                    }
                                                } else {
                                                    showUsbDeviceSelector = true
                                                }
                                            }
                                        } else {
                                            settingsViewModel.setUsbExclusiveModeEnabled(enabled)
                                        }
                                    },
                                    onClick = {
                                        if (usbDirectSupported && !uiState.usbExclusiveModeEnabled) {
                                            showUsbDeviceSelector = true
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painterResource(R.drawable.rounded_usb_24),
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                )

                                // USB 输出位深：只是偏好，实际容器由 DAC 的 alternate setting 决定
                                if (uiState.usbExclusiveModeEnabled) {
                                    val bitDepthOptions = mapOf(
                                        "16" to stringResource(R.string.usb_bit_depth_16),
                                        "24" to stringResource(R.string.usb_bit_depth_24),
                                        "32" to stringResource(R.string.usb_bit_depth_32)
                                    )
                                    val bitDepthSubtitleRes = when (uiState.usbOutputBitDepthBits) {
                                        24 -> R.string.setcat_usb_bit_depth_subtitle_24
                                        32 -> R.string.setcat_usb_bit_depth_subtitle_32
                                        else -> R.string.setcat_usb_bit_depth_subtitle_16
                                    }
                                    ThemeSelectorItem(
                                        label = stringResource(R.string.setcat_usb_bit_depth_title),
                                        description = stringResource(bitDepthSubtitleRes),
                                        options = bitDepthOptions,
                                        selectedKey = uiState.usbOutputBitDepthBits.toString(),
                                        onSelectionChanged = { key ->
                                            val bits = key.toIntOrNull() ?: 32
                                            settingsViewModel.setUsbOutputBitDepth(bits)
                                        },
                                        leadingIcon = {
                                            Icon(
                                                painterResource(R.drawable.rounded_dataset_24),
                                                null,
                                                tint = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    )
                                }

                                // 只读信息行（无点击行为）：采样率策略 + DoP 能力
                                //    统一成与 SettingsItem 一致的卡片行（surfaceContainer + 10dp 圆角 + 16dp 内边距），
                                //    原先只是裸 Row + 8dp 内边距，没有卡片底，和上面的设置项脱节
                                UsbInfoRow(
                                    icon = {
                                        Icon(
                                            Icons.Rounded.Equalizer,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    title = stringResource(R.string.usb_follow_source_title),
                                    subtitle = stringResource(R.string.usb_follow_source_subtitle),
                                )
                                UsbInfoRow(
                                    icon = {
                                        Icon(
                                            Icons.Rounded.SurroundSound,
                                            contentDescription = null,
                                            tint = if (dopSupported) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    },
                                    title = stringResource(R.string.usb_dop_title),
                                    subtitle = stringResource(
                                        if (dopSupported) R.string.usb_dop_supported
                                        else R.string.usb_dop_unsupported
                                    ),
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.settings_category_device_capabilities_title)) {
                                SettingsItem(
                                    title = stringResource(R.string.settings_category_usb_exclusive_title),
                                    subtitle = stringResource(R.string.settings_category_usb_exclusive_subtitle),
                                    leadingIcon = {
                                        Icon(
                                            painterResource(R.drawable.rounded_usb_24),
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = { navController.navigateSafely(Screen.DeviceCapabilities.route) }
                                )
                            }
                        }

                        SettingsCategory.SOULSEEK_SHARING -> {
                            val shareVm: com.theveloper.pixelplay.presentation.viewmodel.SoulseekShareViewModel =
                                hiltViewModel()
                            val shareState by shareVm.uiState.collectAsStateWithLifecycle()
                            var soulseekUser by rememberSaveable { mutableStateOf("") }
                            var soulseekSecret by rememberSaveable { mutableStateOf("") }
                            var showShareConsent by remember { mutableStateOf(false) }
                            var showAccountDialog by remember { mutableStateOf(false) }

                            val shareFolderPicker = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.OpenDocumentTree()
                            ) { uri ->
                                if (uri != null) {
                                    runCatching {
                                        context.contentResolver.takePersistableUriPermission(
                                            uri,
                                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                        )
                                    }
                                    shareVm.setSharedFolder(uri)
                                }
                            }

                            LaunchedEffect(shareState.message) {
                                shareState.message?.let { key ->
                                    val text = when (key) {
                                        "account_required" -> context.getString(R.string.soulseek_share_error_account)
                                        "consent_required" -> context.getString(R.string.soulseek_share_error_consent)
                                        "folder_required" -> context.getString(R.string.soulseek_share_error_folder)
                                        "account_invalid" -> context.getString(R.string.soulseek_share_error_account_invalid)
                                        "account_saved" -> context.getString(R.string.soulseek_share_account_saved)
                                        else -> key
                                    }
                                    playerViewModel.sendToast(text)
                                    shareVm.clearMessage()
                                }
                            }

                            if (showShareConsent) {
                                AlertDialog(
                                    onDismissRequest = { showShareConsent = false },
                                    title = { Text(stringResource(R.string.soulseek_share_consent_title)) },
                                    text = { Text(stringResource(R.string.soulseek_share_consent_body)) },
                                    confirmButton = {
                                        TextButton(
                                            onClick = {
                                                shareVm.acceptConsent()
                                                showShareConsent = false
                                            }
                                        ) { Text(stringResource(R.string.soulseek_consent_accept)) }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { showShareConsent = false }) {
                                            Text(stringResource(R.string.cancel))
                                        }
                                    }
                                )
                            }

                            if (showAccountDialog) {
                                AlertDialog(
                                    onDismissRequest = { showAccountDialog = false },
                                    title = { Text(stringResource(R.string.soulseek_share_account_dialog_title)) },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = stringResource(R.string.soulseek_share_account_dialog_hint),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            OutlinedTextField(
                                                value = soulseekUser,
                                                onValueChange = { soulseekUser = it },
                                                label = { Text(stringResource(R.string.soulseek_share_username)) },
                                                singleLine = true
                                            )
                                            OutlinedTextField(
                                                value = soulseekSecret,
                                                onValueChange = { soulseekSecret = it },
                                                label = { Text(stringResource(R.string.soulseek_share_password)) },
                                                singleLine = true,
                                                visualTransformation = PasswordVisualTransformation()
                                            )
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(
                                            onClick = {
                                                shareVm.saveAccount(soulseekUser, soulseekSecret)
                                                showAccountDialog = false
                                            }
                                        ) { Text(stringResource(R.string.soulseek_share_account_save)) }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { showAccountDialog = false }) {
                                            Text(stringResource(R.string.cancel))
                                        }
                                    }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.soulseek_share_section)) {
                                SettingsItem(
                                    title = stringResource(R.string.soulseek_share_intro_title),
                                    subtitle = stringResource(R.string.soulseek_share_intro_subtitle),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Public,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    onClick = { showShareConsent = true }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.soulseek_share_guest_title),
                                    subtitle = shareState.guestUsername,
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Person,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    onClick = {}
                                )
                                SettingsItem(
                                    title = stringResource(R.string.soulseek_share_account_title),
                                    subtitle = if (shareState.hasAccount) {
                                        stringResource(R.string.soulseek_share_account_signed_in)
                                    } else {
                                        stringResource(R.string.soulseek_share_account_signed_out)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Lock,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    onClick = { showAccountDialog = true }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.soulseek_share_settings_section)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.soulseek_share_enable_title),
                                    subtitle = stringResource(R.string.soulseek_share_enable_subtitle),
                                    checked = shareState.enabled,
                                    enabled = shareState.canEnable,
                                    onCheckedChange = { enabled ->
                                        if (enabled && !shareState.consentAccepted) {
                                            showShareConsent = true
                                        } else {
                                            shareVm.setEnabled(enabled)
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Upload,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.soulseek_share_folder_title),
                                    subtitle = shareState.folderName
                                        ?: shareState.folderUri
                                        ?: stringResource(R.string.soulseek_share_folder_none),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Folder,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    onClick = { shareFolderPicker.launch(null) }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.soulseek_share_wifi_title),
                                    subtitle = stringResource(R.string.soulseek_share_wifi_subtitle),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Wifi,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    onClick = {}
                                )
                                if (shareState.metered && shareState.enabled) {
                                    Text(
                                        text = stringResource(R.string.soulseek_share_metered_warning),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                    )
                                }
                                SettingsItem(
                                    title = stringResource(R.string.soulseek_share_index_title),
                                    subtitle = if (shareState.indexing) {
                                        stringResource(R.string.soulseek_share_indexing)
                                    } else {
                                        stringResource(
                                            R.string.soulseek_share_index_value,
                                            shareState.fileCount,
                                            shareState.folderCount,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Storage,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    onClick = {}
                                )
                                if (shareState.activeUploads > 0) {
                                    SettingsItem(
                                        title = stringResource(R.string.soulseek_share_active_title),
                                        subtitle = stringResource(
                                            R.string.soulseek_share_active_value,
                                            shareState.activeUploads,
                                        ),
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.SwapVert,
                                                null,
                                                tint = MaterialTheme.colorScheme.secondary
                                            )
                                        },
                                        onClick = {}
                                    )
                                }
                            }
                        }

                        SettingsCategory.PLUGINS -> {
                            val pluginViewModel: com.theveloper.pixelplay.presentation.viewmodel.PluginViewModel = hiltViewModel()
                            val installedPlugins by pluginViewModel.installed.collectAsStateWithLifecycle()
                            val openPluginCenter: () -> Unit = {
                                if (onOpenPluginCenter != null) {
                                    onOpenPluginCenter.invoke()
                                } else {
                                    navController.navigateSafely(Screen.PluginCenter.route)
                                }
                            }

                            SettingsSubsection(title = stringResource(R.string.plugin_tab_installed)) {
                                if (installedPlugins.isEmpty()) {
                                    SettingsItem(
                                        title = stringResource(R.string.plugin_empty_installed),
                                        subtitle = stringResource(R.string.settings_category_plugins_subtitle),
                                        leadingIcon = { Icon(Icons.Rounded.Extension, null, tint = MaterialTheme.colorScheme.secondary) },
                                        trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                        onClick = openPluginCenter
                                    )
                                } else {
                                    installedPlugins.forEach { record ->
                                        SettingsItem(
                                            title = record.manifest.name,
                                            subtitle = "v${record.version} · " + stringResource(
                                                if (record.enabled) R.string.plugin_state_running else R.string.plugin_state_disabled
                                            ),
                                            leadingIcon = { Icon(Icons.Rounded.Extension, null, tint = MaterialTheme.colorScheme.secondary) },
                                            trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                            onClick = openPluginCenter
                                        )
                                    }
                                }
                                SettingsItem(
                                    title = stringResource(R.string.plugin_open_center),
                                    subtitle = stringResource(R.string.settings_category_plugins_subtitle),
                                    leadingIcon = { Icon(Icons.Rounded.Extension, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = openPluginCenter
                                )
                            }
                        }

                        SettingsCategory.WEB_REMOTE -> {
                            val isWebRemoteEnabled by settingsViewModel.isWebRemoteEnabled.collectAsStateWithLifecycle()
                            val isWebRemoteSyncMode by settingsViewModel.isWebRemoteSyncMode.collectAsStateWithLifecycle()
                            val webRemoteServerAddress by settingsViewModel.webRemoteServerAddress.collectAsStateWithLifecycle()
                            val webRemotePin by settingsViewModel.webRemotePin.collectAsStateWithLifecycle()
                            val isWebRemoteServerRunning by settingsViewModel.isWebRemoteServerRunning.collectAsStateWithLifecycle()

                            SettingsSubsection(title = stringResource(R.string.setcat_web_remote_section)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_web_remote_enabled_title),
                                    subtitle = stringResource(R.string.setcat_web_remote_enabled_subtitle),
                                    checked = isWebRemoteEnabled,
                                    onCheckedChange = { settingsViewModel.setWebRemoteEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Science, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_web_remote_sync_title),
                                    subtitle = stringResource(R.string.setcat_web_remote_sync_subtitle),
                                    checked = isWebRemoteSyncMode,
                                    onCheckedChange = { settingsViewModel.setWebRemoteSyncMode(it) },
                                    enabled = isWebRemoteEnabled,
                                    leadingIcon = { Icon(Icons.Rounded.Sync, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_web_remote_server_status)) {
                                SettingsItem(
                                    title = stringResource(R.string.setcat_web_remote_server_address),
                                    subtitle = webRemoteServerAddress ?: "-",
                                    leadingIcon = { Icon(Icons.Rounded.Link, null, tint = MaterialTheme.colorScheme.secondary) },
                                    onClick = {
                                        webRemoteServerAddress?.let { address ->
                                            val clipboardManager = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            val clipData = android.content.ClipData.newPlainText("Server Address", address)
                                            clipboardManager.setPrimaryClip(clipData)
                                            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_web_remote_pin),
                                    subtitle = webRemotePin ?: "-",
                                    leadingIcon = { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.secondary) },
                                    onClick = {
                                        webRemotePin?.let { pin ->
                                            val clipboardManager = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            val clipData = android.content.ClipData.newPlainText("PIN", pin)
                                            clipboardManager.setPrimaryClip(clipData)
                                            Toast.makeText(context, "PIN copied to clipboard", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                                SettingsItem(
                                    title = if (isWebRemoteServerRunning) stringResource(R.string.setcat_web_remote_stop_button) else stringResource(R.string.setcat_web_remote_start_button),
                                    subtitle = if (isWebRemoteServerRunning) stringResource(R.string.setcat_web_remote_server_running) else stringResource(R.string.setcat_web_remote_server_stopped),
                                    leadingIcon = {
                                        Icon(
                                            if (isWebRemoteServerRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                            null,
                                            tint = if (isWebRemoteServerRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    onClick = {
                                        if (isWebRemoteServerRunning) {
                                            settingsViewModel.stopWebRemoteServer()
                                        } else {
                                            settingsViewModel.startWebRemoteServer()
                                        }
                                    }
                                )
                            }
                        }
                        SettingsCategory.LIBRARY -> {
                            SettingsSubsection(title = stringResource(R.string.setcat_library_structure)) {
                                SettingsItem(
                                    title = stringResource(R.string.setcat_excluded_directories_title),
                                    subtitle = stringResource(R.string.setcat_excluded_directories_subtitle),
                                    leadingIcon = { Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.cd_open), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = {
                                        showExplorerSheet = true
                                        settingsViewModel.openExplorer()
                                    }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_artists_title),
                                    subtitle = stringResource(R.string.setcat_artists_subtitle),
                                    leadingIcon = { Icon(Icons.Outlined.Person, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.cd_open), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = { navController.navigateSafely(Screen.ArtistSettings.route) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_filtering)) {
                                SliderSettingsItem(
                                    label = stringResource(R.string.setcat_min_song_duration),
                                    value = minSongDurationDraft,
                                    valueRange = 0f..120000f,
                                    steps = 23, // 0, 5, 10, 15, ... 120 seconds (24 positions, 23 steps)
                                    onValueChange = { minSongDurationDraft = it },
                                    onValueChangeFinished = {
                                        val selectedDuration = minSongDurationDraft.toInt()
                                        if (selectedDuration != uiState.minSongDuration) {
                                            settingsViewModel.setMinSongDuration(selectedDuration)
                                        }
                                    },
                                    valueText = { value -> "${(value / 1000).toInt()}s" }
                                )
                                SliderSettingsItem(
                                    label = stringResource(R.string.setcat_min_tracks_per_album),
                                    value = minTracksPerAlbumDraft,
                                    valueRange = 1f..5f,
                                    steps = 3, // 1, 2, 3, 4, 5
                                    onValueChange = { minTracksPerAlbumDraft = it },
                                    onValueChangeFinished = {
                                        val selectedTracks = minTracksPerAlbumDraft.toInt()
                                        if (selectedTracks != uiState.minTracksPerAlbum) {
                                            settingsViewModel.setMinTracksPerAlbum(selectedTracks)
                                        }
                                    },
                                    valueText = { value -> "${value.toInt()}" }
                                )
                                SliderSettingsItem(
                                    label = stringResource(R.string.setcat_album_art_cache_limit),
                                    value = albumArtCacheLimitDraft,
                                    valueRange = 50f..1500f,
                                    steps = 28, // 50, 100, 150, ... 1500 (30 stops)
                                    onValueChange = { albumArtCacheLimitDraft = it },
                                    onValueChangeFinished = {
                                        val selectedLimit = albumArtCacheLimitDraft.toInt()
                                        if (selectedLimit != uiState.albumArtCacheLimitMb) {
                                            settingsViewModel.setAlbumArtCacheLimitMb(selectedLimit)
                                        }
                                    },
                                    valueText = { value -> "${value.toInt()} MB" }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_sync_scanning)) {
                                RefreshLibraryItem(
                                    isSyncing = isSyncing,
                                    syncProgress = syncProgress,
                                    activeOperationLabel = if (isSyncing) syncIndicatorLabel else null,
                                    onFullSync = {
                                        if (isSyncing) return@RefreshLibraryItem
                                        refreshRequested = true
                                        syncRequestObservedRunning = false
                                        syncIndicatorLabel = syncFullRescanLabel
                                        Toast.makeText(context, toastFullRescanStarted, Toast.LENGTH_SHORT).show()
                                        settingsViewModel.fullSyncLibrary()
                                    },
                                    onRebuild = {
                                        if (isSyncing) return@RefreshLibraryItem
                                        showRebuildDatabaseWarning = true
                                    }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_auto_scan_lrc_title),
                                    subtitle = stringResource(R.string.setcat_auto_scan_lrc_subtitle),
                                    checked = uiState.autoScanLrcFiles,
                                    onCheckedChange = { settingsViewModel.setAutoScanLrcFiles(it) },
                                    leadingIcon = { Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(
                                title = stringResource(R.string.setcat_lyrics_management),
                                addBottomSpace = false
                            ) {
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_lyrics_source_priority_label),
                                    description = stringResource(R.string.setcat_lyrics_source_priority_desc),
                                    options = mapOf(
                                        LyricsSourcePreference.EMBEDDED_FIRST.name to stringResource(R.string.setcat_lyrics_embedded_first),
                                        LyricsSourcePreference.API_FIRST.name to stringResource(R.string.setcat_lyrics_online_first),
                                        LyricsSourcePreference.LOCAL_FIRST.name to stringResource(R.string.setcat_lyrics_local_first)
                                    ),
                                    selectedKey = uiState.lyricsSourcePreference.name,
                                    onSelectionChanged = { key ->
                                        settingsViewModel.setLyricsSourcePreference(
                                            LyricsSourcePreference.fromName(key)
                                        )
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_lyrics_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_external_lyrics_broadcast_title),
                                    subtitle = stringResource(R.string.setcat_external_lyrics_broadcast_subtitle),
                                    checked = uiState.externalLyricsBroadcastEnabled,
                                    onCheckedChange = { settingsViewModel.setExternalLyricsBroadcastEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_reset_imported_lyrics_title),
                                    subtitle = stringResource(R.string.setcat_reset_imported_lyrics_subtitle),
                                    leadingIcon = { Icon(Icons.Outlined.ClearAll, null, tint = MaterialTheme.colorScheme.secondary) },
                                    onClick = { showClearLyricsDialog = true }
                                )
                                // 日语注音引擎（kuromoji 按需下载）：实时显示安装/下载状态，点按立即下载或重试
                                val kuromojiEngineState by KuromojiEngine.state.collectAsStateWithLifecycle()
                                // 进页面时对已存在的 jar 做一次完整性自检（只查不下载）
                                LaunchedEffect(Unit) { KuromojiEngine.verifyInstalledAsync() }
                                SettingsItem(
                                    title = stringResource(R.string.kuromoji_engine_title),
                                    subtitle = when (val engineState = kuromojiEngineState) {
                                        KuromojiEngine.EngineState.Ready ->
                                            stringResource(R.string.kuromoji_engine_subtitle_installed)
                                        is KuromojiEngine.EngineState.Downloading ->
                                            if (engineState.progressPercent >= 0) {
                                                stringResource(R.string.kuromoji_engine_subtitle_downloading, engineState.progressPercent)
                                            } else {
                                                stringResource(R.string.kuromoji_engine_subtitle_downloading_unknown)
                                            }
                                        is KuromojiEngine.EngineState.Failed ->
                                            stringResource(R.string.kuromoji_engine_subtitle_failed)
                                        KuromojiEngine.EngineState.NotInstalled ->
                                            stringResource(R.string.kuromoji_engine_subtitle_missing)
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_lyrics_24), null, tint = MaterialTheme.colorScheme.secondary) },
                                    onClick = {
                                        if (kuromojiEngineState == KuromojiEngine.EngineState.Ready) {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.kuromoji_engine_toast_already_installed),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        // 统一入口：内部优先复用已校验通过的 jar，损坏/加载失败才重新下载
                                        KuromojiEngine.requestDownloadNow()
                                    }
                                )
                            }
                        }
                        SettingsCategory.API_MANAGEMENT -> {
                            val apiSettingsViewModel: ApiSettingsViewModel = hiltViewModel()
                            val apiState by apiSettingsViewModel.uiState.collectAsStateWithLifecycle()
                            var showLyricsOrderSheet by remember { mutableStateOf(false) }

                            // ⚡ 歌词来源顺序：与「首页卡片顺序」同款的拖拽排序弹窗
                            if (showLyricsOrderSheet) {
                                LyricsSourceOrderSheet(
                                    order = apiState.lyricsSourceOrder,
                                    onSave = { apiSettingsViewModel.setLyricsSourceOrder(it) },
                                    onReset = { apiSettingsViewModel.resetLyricsSourceOrder() },
                                    onDismiss = { showLyricsOrderSheet = false }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_api_lyrics_online_title)) {
                                // ⚡ 歌词来源优先级：点开与「首页卡片顺序」同款的拖拽排序弹窗。
                                //   形状/配色/尾部箭头对齐标准设置行（SettingsItem：10dp + surfaceContainer），
                                //   原来是 20dp 异形卡 + 全圆角胶囊按钮，与上下其它设置项不一致。
                                val orderShape = RoundedCornerShape(10.dp)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(orderShape)
                                        .clickable { showLyricsOrderSheet = true },
                                    shape = orderShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(end = 16.dp)
                                                .size(24.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                painterResource(R.drawable.rounded_lyrics_24),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = stringResource(R.string.setcat_api_lyrics_priority_label),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontFamily = LocalAppFontFamily.current,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = apiState.lyricsSourceOrder.joinToString(" › ") { it.displayName },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Box(
                                            modifier = Modifier.size(24.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                SwitchSettingItem(
                                    title = stringResource(R.string.lyrics_search_strategy_title),
                                    subtitle = if (apiState.searchStrategy == LyricsSearchStrategy.AUTO_FASTEST) {
                                        stringResource(R.string.lyrics_search_strategy_auto)
                                    } else {
                                        stringResource(R.string.lyrics_search_strategy_priority)
                                    },
                                    checked = apiState.searchStrategy == LyricsSearchStrategy.AUTO_FASTEST,
                                    onCheckedChange = { autoFastest ->
                                        apiSettingsViewModel.setLyricsSearchStrategy(
                                            if (autoFastest) LyricsSearchStrategy.AUTO_FASTEST
                                            else LyricsSearchStrategy.PRIORITY_ORDER
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Bolt, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.lyrics_prefer_synced_title),
                                    subtitle = stringResource(R.string.lyrics_prefer_synced_subtitle),
                                    checked = apiState.preferSyncedLyrics,
                                    onCheckedChange = { apiSettingsViewModel.setLyricsPreferSynced(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_netease_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_netease_subtitle),
                                    checked = apiState.neteaseLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setNeteaseLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_amll_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_amll_subtitle),
                                    checked = apiState.amllLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setAmllLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_builtin_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_builtin_subtitle),
                                    checked = apiState.builtInLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setBuiltInLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_bilibili_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_bilibili_subtitle),
                                    checked = apiState.bilibiliLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setBilibiliLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_kugou_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_kugou_subtitle),
                                    checked = apiState.kugouLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setKugouLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_lrc_red_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_lrc_red_subtitle),
                                    checked = apiState.lrcRedLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setLrcRedLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_better_lyrics_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_better_lyrics_subtitle),
                                    checked = apiState.betterLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setBetterLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_paxsenix_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_paxsenix_subtitle),
                                    checked = apiState.paxsenixLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setPaxsenixLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_ovh_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_ovh_subtitle),
                                    checked = apiState.lyricsOvhEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setLyricsOvhEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_lyrics_lrclib_title),
                                    subtitle = stringResource(R.string.setcat_api_lyrics_lrclib_subtitle),
                                    checked = apiState.lrclibLyricsEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setLrclibLyricsEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(
                                title = stringResource(R.string.setcat_api_metadata_title),
                                addBottomSpace = false
                            ) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_metadata_musicbrainz_title),
                                    subtitle = stringResource(R.string.setcat_api_metadata_musicbrainz_subtitle),
                                    checked = apiState.musicBrainzEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setMusicBrainzEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_api_metadata_deezer_title),
                                    subtitle = stringResource(R.string.setcat_api_metadata_deezer_subtitle),
                                    checked = apiState.deezerArtistEnabled,
                                    onCheckedChange = { apiSettingsViewModel.setDeezerArtistEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                Text(
                                    text = stringResource(R.string.setcat_api_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp)
                                )
                            }
                        }
                        SettingsCategory.APPEARANCE -> {
                            SettingsItem(
                                title = stringResource(R.string.visualizer_title),
                                subtitle = stringResource(R.string.visualizer_settings_subtitle),
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.GraphicEq,
                                        null,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    navController.navigateSafely(Screen.VisualizerSettings.route)
                                }
                            )
                            // ⚡ 播放器与歌词外观独立子页入口：顶部固定实时预览 + 下方可滚动选项。
                            //    收编：迷你播放条 / 正在播放 / 悬浮歌词 / 歌词界面 四个子节。
                            SettingsItem(
                                title = stringResource(R.string.setcat_player_lyrics_appearance_title),
                                subtitle = stringResource(R.string.setcat_player_lyrics_appearance_subtitle),
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.PlayCircle,
                                        null,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    navController.navigateSafely(Screen.PlayerLyricsAppearance.route)
                                }
                            )
                            val useSmoothCorners by settingsViewModel.useSmoothCorners.collectAsStateWithLifecycle()

                            // 真正的应用图标切换：activity-alias 替换桌面 / 应用抽屉的启动器图标。
                            com.theveloper.pixelplay.presentation.appicon.AppIconSettingsEntry()

                            // ⚡ 播放器按钮外观：经典大胶囊圆角 + 无色块样式扩展两项。
                            val playerButtonsScope = rememberCoroutineScope()
                            val classicPlayCornerPercent by remember {
                                context.dataStore.data.map { prefs ->
                                    (prefs[com.theveloper.pixelplay.data.preferences.UserPreferencesRepository.PREF_KEY_CLASSIC_PLAY_CORNER]
                                        ?: 100).coerceIn(0, 100)
                                }
                            }.collectAsStateWithLifecycle(initialValue = 100)
                            val transportFlatEnabled by playerViewModel.transportControlsFlatStyle.collectAsStateWithLifecycle()
                            val flatPlayBackground by playerViewModel.flatPlayButtonBackground.collectAsStateWithLifecycle()
                            val flatIconRowOnly by playerViewModel.flatFunctionRowIconOnly.collectAsStateWithLifecycle()
                            SettingsSubsection(title = stringResource(R.string.setcat_player_buttons_section)) {
                                SliderSettingsItem(
                                    label = stringResource(R.string.setcat_classic_play_corner_label),
                                    value = classicPlayCornerPercent.toFloat(),
                                    valueRange = 0f..100f,
                                    steps = 0,
                                    onValueChange = { value ->
                                        playerButtonsScope.launch {
                                            context.dataStore.edit { prefs ->
                                                prefs[com.theveloper.pixelplay.data.preferences.UserPreferencesRepository.PREF_KEY_CLASSIC_PLAY_CORNER] =
                                                    value.roundToInt().coerceIn(0, 100)
                                            }
                                        }
                                    },
                                    valueText = { value -> "${value.roundToInt()}%" }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_flat_play_background_title),
                                    subtitle = stringResource(R.string.setcat_flat_play_background_desc),
                                    checked = flatPlayBackground,
                                    onCheckedChange = playerViewModel::setFlatPlayButtonBackground,
                                    enabled = transportFlatEnabled,
                                    leadingIcon = { Icon(Icons.Rounded.PlayCircle, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_flat_icon_row_title),
                                    subtitle = stringResource(R.string.setcat_flat_icon_row_desc),
                                    checked = flatIconRowOnly,
                                    onCheckedChange = playerViewModel::setFlatFunctionRowIconOnly,
                                    enabled = transportFlatEnabled,
                                    leadingIcon = { Icon(Icons.Rounded.ThumbUp, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_global_theme)) {
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_language_label),
                                    description = stringResource(R.string.setcat_language_desc),
                                    options = AppLanguage.getLanguageOptions(context),
                                    selectedKey = uiState.appLanguageTag,
                                    onSelectionChanged = {
                                        settingsViewModel.setAppLanguage(it)
                                        (context as? Activity)?.recreate()
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Language, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_app_theme_label),
                                    description = stringResource(R.string.setcat_app_theme_desc),
                                    options = mapOf(
                                        AppThemeMode.LIGHT to stringResource(R.string.setcat_theme_light),
                                        AppThemeMode.DARK to stringResource(R.string.setcat_theme_dark),
                                        AppThemeMode.FOLLOW_SYSTEM to stringResource(R.string.setcat_theme_follow_system)
                                    ),
                                    selectedKey = uiState.appThemeMode,
                                    onSelectionChanged = { settingsViewModel.setAppThemeMode(it) },
                                    leadingIcon = { Icon(Icons.Outlined.LightMode, null, tint = MaterialTheme.colorScheme.secondary) }
                                )

                                // ⚡ 应用字体：只作用于歌词之外的软件界面（歌词字体在「播放器与歌词外观」里单独设置）。
                                //   选项 = 内置字体 + 字体市场已下载字体 + 已导入的自定义字体（与歌词字体共用 filesDir/fonts/ 存储）。
                                var appFontCustomsVersion by remember { mutableStateOf(0) }
                                val appFontScope = rememberCoroutineScope()
                                val appFontDownloadProgress = remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
                                val appFontImportLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.GetContent()
                                ) { uri ->
                                    if (uri != null) {
                                        val importedKey = importCustomFont(context, uri)
                                        if (importedKey != null) {
                                            appFontCustomsVersion++
                                            settingsViewModel.setAppFontFamily(importedKey)
                                        } else {
                                            android.widget.Toast.makeText(
                                                context,
                                                R.string.setcat_app_font_import_invalid,
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                                val appFontOptions = remember(context, appFontCustomsVersion) {
                                    AppFontDisplayNames +
                                        DOWNLOADABLE_APP_FONTS
                                            .filter { isAppFontDownloaded(context, it.key) }
                                            .associate { it.key to it.displayName } +
                                        listCustomFonts(context).associate { fileName ->
                                            val key = CUSTOM_FONT_PREFIX + fileName
                                            key to customFontDisplayName(key)
                                        }
                                }
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_app_font_label),
                                    description = stringResource(R.string.setcat_app_font_desc),
                                    options = appFontOptions,
                                    selectedKey = uiState.appFontFamily,
                                    onSelectionChanged = { settingsViewModel.setAppFontFamily(it) },
                                    leadingIcon = { Icon(Icons.Outlined.TextFields, null, tint = MaterialTheme.colorScheme.secondary) }
                                )

                                // ⚡ 导入自定义字体：系统文件选择器选 .ttf/.otf，复制进 filesDir/fonts/ 并立即启用
                                SettingsItem(
                                    title = stringResource(R.string.setcat_app_font_import),
                                    subtitle = stringResource(R.string.setcat_app_font_import_desc),
                                    leadingIcon = { Icon(Icons.Outlined.FileUpload, null, tint = MaterialTheme.colorScheme.secondary) },
                                    onClick = { appFontImportLauncher.launch("*/*") }
                                )

                                // ⚡ 字体市场：开源 / 免费商用字体按需下载（源仓库 zispace/hanzi-fonts）
                                val pendingMarketFonts = DOWNLOADABLE_APP_FONTS.filter { !isAppFontDownloaded(context, it.key) }
                                if (pendingMarketFonts.isNotEmpty()) {
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = stringResource(R.string.setcat_app_font_market_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = LocalAppFontFamily.current,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    pendingMarketFonts.forEach { marketFont ->
                                        val progress = appFontDownloadProgress.value[marketFont.key]
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = marketFont.displayName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontFamily = LocalAppFontFamily.current,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                when {
                                                    progress == null -> {}
                                                    progress == -1 -> Text(
                                                        text = stringResource(R.string.setcat_app_font_download_failed),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontFamily = LocalAppFontFamily.current,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                    else -> LinearProgressIndicator(
                                                        progress = { progress / 100f },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                            TextButton(
                                                enabled = progress == null,
                                                onClick = {
                                                    appFontScope.launch {
                                                        appFontDownloadProgress.value =
                                                            appFontDownloadProgress.value + (marketFont.key to 0)
                                                        val ok = downloadAppFont(context, marketFont.key) { percent ->
                                                            appFontDownloadProgress.value =
                                                                appFontDownloadProgress.value + (marketFont.key to percent)
                                                        }
                                                        appFontDownloadProgress.value =
                                                            appFontDownloadProgress.value + (marketFont.key to if (ok) 100 else -1)
                                                        if (ok) appFontCustomsVersion++
                                                        // 下载完成后进度条停留 100%，1.2s 后清除该行（字体已进入上方选择器）
                                                        kotlinx.coroutines.delay(1200)
                                                        appFontDownloadProgress.value =
                                                            appFontDownloadProgress.value - marketFont.key
                                                    }
                                                }
                                            ) {
                                                Text(stringResource(R.string.setcat_app_font_download))
                                            }
                                        }
                                    }
                                }

                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_custom_palette_enabled_title),
                                    subtitle = stringResource(R.string.setcat_custom_palette_enabled_subtitle),
                                    checked = uiState.appPaletteEnabled,
                                    onCheckedChange = { settingsViewModel.setAppPaletteEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Palette, null, tint = MaterialTheme.colorScheme.secondary) }
                                )

                                // ⚡ 打开开关后才显示调色盘（动画模仿沉浸式歌词的展开动画）
                                AnimatedVisibility(
                                    visible = uiState.appPaletteEnabled,
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically()
                                ) {
                                    AppPalettePicker(
                                        selectedColor = uiState.customPaletteSeedColor,
                                        onColorSelected = { settingsViewModel.setCustomPaletteSeedColor(it) }
                                    )
                                }

                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_smooth_corners_title),
                                    subtitle = stringResource(R.string.setcat_smooth_corners_subtitle),
                                    checked = useSmoothCorners,
                                    onCheckedChange = settingsViewModel::setUseSmoothCorners,
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_rounded_corner_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_disable_blur_all_over_title),
                                    subtitle = stringResource(R.string.setcat_disable_blur_all_over_subtitle),
                                    checked = uiState.disableBlurAllOver,
                                    onCheckedChange = { settingsViewModel.setDisableBlurAllOver(it) },
                                    leadingIcon = { Icon(Icons.Rounded.BlurOff, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_new_top_bar_title),
                                    subtitle = stringResource(R.string.setcat_new_top_bar_subtitle),
                                    checked = uiState.useNewTopBar,
                                    onCheckedChange = { settingsViewModel.setUseNewTopBar(it) },
                                    leadingIcon = { Icon(Icons.Rounded.BlurOn, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_show_scrollbar_title),
                                    subtitle = stringResource(R.string.setcat_show_scrollbar_subtitle),
                                    checked = uiState.showScrollbar,
                                    onCheckedChange = { settingsViewModel.setShowScrollbar(it) },
                                    leadingIcon = { Icon(Icons.Rounded.UnfoldMore, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }


                            SettingsSubsection(title = stringResource(R.string.setcat_home_collage)) {
                                // ⚡ 主页顶部卡片样式：拼贴图案 +「精选轮播」子选项。
                                //    精选轮播不再是独立的一级样式，而是拼贴图案里的一个选项：
                                //    选中它 → 主页顶部换成精选轮播；选中其它 → 回到对应拼贴图案。
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_collage_pattern_label),
                                    description = stringResource(R.string.setcat_collage_pattern_desc),
                                    options = buildMap {
                                        // 精选轮播放在最前面：列表项较多时它不会被挤到弹窗可视区之外
                                        put(
                                            com.theveloper.pixelplay.data.preferences.HOME_TOP_STYLE_FEATURED,
                                            stringResource(R.string.setcat_home_top_style_featured)
                                        )
                                        CollagePattern.entries.forEach { pattern ->
                                            put(pattern.storageKey, stringResource(pattern.labelResId))
                                        }
                                    },
                                    selectedKey = if (uiState.homeTopStyle ==
                                        com.theveloper.pixelplay.data.preferences.HOME_TOP_STYLE_FEATURED
                                    ) {
                                        com.theveloper.pixelplay.data.preferences.HOME_TOP_STYLE_FEATURED
                                    } else {
                                        uiState.collagePattern.storageKey
                                    },
                                    onSelectionChanged = { key ->
                                        if (key == com.theveloper.pixelplay.data.preferences.HOME_TOP_STYLE_FEATURED) {
                                            settingsViewModel.setHomeTopStyle(
                                                com.theveloper.pixelplay.data.preferences.HOME_TOP_STYLE_FEATURED
                                            )
                                        } else {
                                            settingsViewModel.setHomeTopStyle(
                                                com.theveloper.pixelplay.data.preferences.HOME_TOP_STYLE_COLLAGE
                                            )
                                            settingsViewModel.setCollagePattern(CollagePattern.fromStorageKey(key))
                                        }
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_view_column_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_auto_rotate_patterns_title),
                                    subtitle = stringResource(R.string.setcat_auto_rotate_patterns_subtitle),
                                    checked = uiState.collageAutoRotate,
                                    onCheckedChange = { settingsViewModel.setCollageAutoRotate(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_shuffle_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )

                                // ⚡ 首页顶部留白高度：Slider 实时写入偏好，主页立即生效
                                val homeTopWhitespaceDp by settingsViewModel.homeTopWhitespaceDp.collectAsStateWithLifecycle()
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SpaceBar,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(R.string.setcat_home_top_whitespace_title),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = stringResource(R.string.setcat_home_top_whitespace_subtitle),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        // ⚡ 实时预览：留白区高度随滑块实时变化
                                        HomeTopWhitespacePreview(homeTopWhitespaceDp)
                                        Slider(
                                            value = homeTopWhitespaceDp.toFloat(),
                                            onValueChange = { settingsViewModel.setHomeTopWhitespaceDp(it.roundToInt()) },
                                            valueRange = 0f..160f,
                                            steps = 16
                                        )
                                        Text(
                                            text = stringResource(R.string.setcat_home_top_whitespace_value, homeTopWhitespaceDp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            // ⚡ 软件缩放：始终显示，不跟车机模式绑定。
                            //   缩放的是本 App 的排版尺寸（Compose Density），不写系统 DPI、不影响其它应用。
                            SettingsSubsection(title = stringResource(R.string.setcat_ui_scale_section)) {
                                var uiScaleDraft by remember {
                                    mutableStateOf(uiState.uiScale.toFloat())
                                }
                                LaunchedEffect(uiState.uiScale) {
                                    uiScaleDraft = uiState.uiScale.toFloat()
                                }
                                SliderSettingsItem(
                                    label = stringResource(R.string.setcat_ui_scale_title),
                                    value = uiScaleDraft,
                                    valueRange = UserPreferencesRepository.UI_SCALE_MIN.toFloat()..
                                        UserPreferencesRepository.UI_SCALE_MAX.toFloat(),
                                    // 70~150、步长 10 → 端点之间还有 7 个离散值
                                    steps = (UserPreferencesRepository.UI_SCALE_MAX -
                                        UserPreferencesRepository.UI_SCALE_MIN) / 10 - 1,
                                    onValueChange = { uiScaleDraft = it },
                                    onValueChangeFinished = {
                                        settingsViewModel.setUiScale(uiScaleDraft.roundToInt())
                                    },
                                    valueText = { "${it.roundToInt()}%" }
                                )
                            }


                            SettingsSubsection(title = stringResource(R.string.setcat_navigation_bar)) {
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_navbar_style_label),
                                    description = stringResource(R.string.setcat_navbar_style_desc),
                                    options = mapOf(
                                        NavBarStyle.DEFAULT to stringResource(R.string.setcat_navbar_style_default),
                                        NavBarStyle.FULL_WIDTH to stringResource(R.string.setcat_navbar_style_full_width),
                                        NavBarStyle.FLOATING to stringResource(R.string.setcat_navbar_style_floating)
                                    ),
                                    selectedKey = uiState.navBarStyle,
                                    onSelectionChanged = { settingsViewModel.setNavBarStyle(it) },
                                    leadingIcon = { Icon(Icons.Outlined.Style, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_navrail_style_label),
                                    description = stringResource(R.string.setcat_navrail_style_desc),
                                    options = mapOf(
                                        NavRailStyle.FLOATING to stringResource(R.string.setcat_navrail_style_floating),
                                        NavRailStyle.DOCKED to stringResource(R.string.setcat_navrail_style_docked)
                                    ),
                                    selectedKey = navRailStyle,
                                    onSelectionChanged = { playerViewModel.setNavRailStyle(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_view_week_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_compact_mode_title),
                                    subtitle = stringResource(R.string.setcat_compact_mode_subtitle),
                                    checked = uiState.navBarCompactMode,
                                    onCheckedChange = { settingsViewModel.setNavBarCompactMode(it) },
                                    leadingIcon = {
                                        Icon(
                                            painterResource(R.drawable.rounded_view_week_24),
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_navbar_corner_title),
                                    subtitle = stringResource(R.string.setcat_navbar_corner_subtitle),
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_rounded_corner_24), null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = { navController.navigateSafely("nav_bar_corner_radius") }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_scroll_hide_chrome_title),
                                    subtitle = stringResource(R.string.setcat_scroll_hide_chrome_subtitle),
                                    checked = scrollHideChrome,
                                    onCheckedChange = { playerViewModel.setScrollHideChrome(it) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.VisibilityOff,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                )
                            }


                            SettingsSubsection(
                                title = stringResource(R.string.setcat_app_navigation_section),
                                addBottomSpace = false
                            ) {
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_default_tab_label),
                                    description = stringResource(R.string.setcat_default_tab_desc),
                                    options = mapOf(
                                        LaunchTab.HOME to stringResource(R.string.tab_home),
                                        LaunchTab.SEARCH to stringResource(R.string.search),
                                        LaunchTab.LIBRARY to stringResource(R.string.tab_library),
                                    ),
                                    selectedKey = uiState.launchTab,
                                    onSelectionChanged = { settingsViewModel.setLaunchTab(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.tab_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_library_navigation_label),
                                    description = stringResource(R.string.setcat_library_navigation_desc),
                                    options = mapOf(
                                        LibraryNavigationMode.TAB_ROW to stringResource(R.string.setcat_library_nav_tab_row),
                                        LibraryNavigationMode.COMPACT_PILL to stringResource(R.string.setcat_library_nav_compact_pill)
                                    ),
                                    selectedKey = uiState.libraryNavigationMode,
                                    onSelectionChanged = { settingsViewModel.setLibraryNavigationMode(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_library_music_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }
                        }
                        SettingsCategory.DOWNLOAD -> {
                            // ⚡ 歌曲下载集中在这里：下载管理（队列）/ 音质 / 路径 / 文件名模板 /
                            //    跳过同名 / 内嵌封面·歌词·.lrc。此前埋在「播放」页最底部，用户找不到。
                            SettingsSubsection(title = stringResource(R.string.setcat_download_settings)) {
                                // 下载管理：队列 / 进行中 / 已暂停 / 失败 / 已完成
                                SettingsItem(
                                    title = stringResource(R.string.download_manager_title),
                                    subtitle = stringResource(R.string.setcat_download_manager_subtitle),
                                    leadingIcon = { Icon(Icons.Rounded.Download, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = { navController.navigateSafely(Screen.DownloadManager.route) }
                                )
                                // 下载音质：可单独指定，或跟随播放音质
                                val downloadQualityValue by settingsViewModel.downloadQualityValue.collectAsStateWithLifecycle()
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_download_quality_label),
                                    description = stringResource(R.string.setcat_download_quality_desc),
                                    options = buildMap {
                                        put(
                                            com.theveloper.pixelplay.data.preferences.MusicQualityCatalog.FOLLOW_PLAYBACK,
                                            stringResource(R.string.setcat_download_quality_follow)
                                        )
                                        uiState.availableMusicQualities.forEach { quality ->
                                            put(quality, com.theveloper.pixelplay.data.preferences.MusicQualityCatalog.labelFor(quality))
                                        }
                                    },
                                    selectedKey = downloadQualityValue,
                                    onSelectionChanged = { settingsViewModel.setDownloadQualityValue(it) },
                                    leadingIcon = { Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_download_path_title),
                                    subtitle = if (uiState.downloadPath.startsWith("content://")) AppLocaleManager.getString(R.string.ui_custom_directory) else uiState.downloadPath,
                                    leadingIcon = { Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.cd_open), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = {
                                        downloadFolderPicker.launch(null)
                                    }
                                )
                                // 下载文件名模板（歌手 - 歌名 / 歌名 - 歌手 / 歌名）
                                val downloadFileNameTemplate by settingsViewModel.downloadFileNameTemplate.collectAsStateWithLifecycle()
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_download_file_name_label),
                                    description = stringResource(R.string.setcat_download_file_name_desc),
                                    options = mapOf(
                                        com.theveloper.pixelplay.data.preferences.DownloadFileNameTemplate.ARTIST_TITLE
                                            to stringResource(R.string.setcat_download_file_name_artist_title),
                                        com.theveloper.pixelplay.data.preferences.DownloadFileNameTemplate.TITLE_ARTIST
                                            to stringResource(R.string.setcat_download_file_name_title_artist),
                                        com.theveloper.pixelplay.data.preferences.DownloadFileNameTemplate.TITLE
                                            to stringResource(R.string.setcat_download_file_name_title_only)
                                    ),
                                    selectedKey = downloadFileNameTemplate,
                                    onSelectionChanged = { settingsViewModel.setDownloadFileNameTemplate(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Tag, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                // 目标目录已有同名文件时跳过（默认开）
                                val downloadSkipExisting by settingsViewModel.downloadSkipExisting.collectAsStateWithLifecycle()
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_download_skip_existing_title),
                                    subtitle = stringResource(R.string.setcat_download_skip_existing_subtitle),
                                    checked = downloadSkipExisting,
                                    onCheckedChange = { settingsViewModel.setDownloadSkipExisting(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Download, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                // 下载内嵌：封面 / 歌词标签 / 同名 .lrc
                                val downloadEmbedCover by settingsViewModel.downloadEmbedCover.collectAsStateWithLifecycle()
                                val downloadEmbedLyrics by settingsViewModel.downloadEmbedLyrics.collectAsStateWithLifecycle()
                                val downloadWriteLrc by settingsViewModel.downloadWriteLrc.collectAsStateWithLifecycle()
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_download_embed_cover_title),
                                    subtitle = stringResource(R.string.setcat_download_embed_cover_subtitle),
                                    checked = downloadEmbedCover,
                                    onCheckedChange = { settingsViewModel.setDownloadEmbedCover(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_download_embed_lyrics_title),
                                    subtitle = stringResource(R.string.setcat_download_embed_lyrics_subtitle),
                                    checked = downloadEmbedLyrics,
                                    onCheckedChange = { settingsViewModel.setDownloadEmbedLyrics(it) },
                                    leadingIcon = { Icon(Icons.Outlined.Style, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_download_write_lrc_title),
                                    subtitle = stringResource(R.string.setcat_download_write_lrc_subtitle),
                                    checked = downloadWriteLrc,
                                    onCheckedChange = { settingsViewModel.setDownloadWriteLrc(it) },
                                    leadingIcon = { Icon(Icons.Outlined.Language, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }
                        }
                        SettingsCategory.PLAYBACK -> {
                            var showShuffleModeSheet by remember { mutableStateOf(false) }
                            val playbackSpeed by settingsViewModel.playbackSpeed.collectAsStateWithLifecycle()
                            // 播放音质（在线音源统一音质）：置于播放设置顶部
                            SettingsSubsection(title = stringResource(R.string.music_quality_title)) {
                                ThemeSelectorItem(
                                    label = stringResource(R.string.music_quality_title),
                                    description = stringResource(R.string.music_quality_subtitle),
                                    options = uiState.availableMusicQualities.associate { it to MusicQualityCatalog.labelFor(it) },
                                    selectedKey = uiState.musicQualityValue,
                                    onSelectionChanged = { key ->
                                        settingsViewModel.setMusicQuality(key)
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary) },
                                    optionBadge = { key ->
                                        // Hi-Res 选项（24bit / flac24bit / hires）右侧显示 Hi-Res logo
                                        if (key == "24bit" || key == "flac24bit" || key == "hires") {
                                            Image(
                                                painter = painterResource(R.drawable.hires_audio_logo),
                                                contentDescription = "Hi-Res",
                                                modifier = Modifier
                                                    .padding(end = 8.dp)
                                                    .size(height = 16.dp, width = 32.dp),
                                                contentScale = ContentScale.Fit
                                            )
                                        }
                                    }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_background_playback)) {
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_keep_playing_label),
                                    description = stringResource(R.string.setcat_keep_playing_desc),
                                    options = mapOf("true" to stringResource(R.string.label_on), "false" to stringResource(R.string.label_off)),
                                    selectedKey = if (uiState.keepPlayingInBackground) "true" else "false",
                                    onSelectionChanged = { settingsViewModel.setKeepPlayingInBackground(it.toBoolean()) },
                                    leadingIcon = { Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_battery_optimization_title),
                                    subtitle = stringResource(R.string.setcat_battery_optimization_subtitle),
                                    onClick = {
                                        val powerManager = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
                                        if (powerManager.isIgnoringBatteryOptimizations(context.packageName)) {
                                            Toast.makeText(context, toastBatteryAlreadyDisabled, Toast.LENGTH_SHORT).show()
                                            return@SettingsItem
                                        }
                                        try {
                                            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                                data = "package:${context.packageName}".toUri()
                                            }
                                            context.startActivity(intent)
                                        } catch (e: Exception) {
                                            try {
                                                val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                context.startActivity(fallbackIntent)
                                            } catch (e2: Exception) {
                                                Toast.makeText(context, toastBatterySettingsUnavailable, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_all_inclusive_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_keep_screen_awake_title),
                                    subtitle = stringResource(R.string.setcat_keep_screen_awake_subtitle),
                                    checked = uiState.keepScreenAwakeWhilePlaying,
                                    onCheckedChange = settingsViewModel::setKeepScreenAwakeWhilePlaying,
                                    leadingIcon = { Icon(Icons.Outlined.LightMode, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.long_audio_resume_title)) {
                                LongAudioResumeSettingItems(
                                    settings = uiState.longAudioResumeSettings,
                                    onModeChange = settingsViewModel::setLongAudioResumeMode,
                                    onMinMinutesChange = settingsViewModel::setLongAudioResumeMinMinutes,
                                    onRewindSecondsChange = settingsViewModel::setLongAudioResumeRewindSeconds,
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_replaygain_section)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_replaygain_enable_title),
                                    subtitle = stringResource(R.string.setcat_replaygain_enable_subtitle),
                                    checked = uiState.replayGainEnabled,
                                    onCheckedChange = { settingsViewModel.setReplayGainEnabled(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_volume_down_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                AnimatedVisibility(
                                    visible = uiState.replayGainEnabled,
                                    enter = expandVertically(animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f)) + fadeIn(animationSpec = spring(stiffness = 400f)),
                                    exit = shrinkVertically(animationSpec = spring(stiffness = 500f)) + fadeOut(animationSpec = spring(stiffness = 500f))
                                ) {
                                    ThemeSelectorItem(
                                        label = stringResource(R.string.setcat_gain_mode_label),
                                        description = stringResource(R.string.setcat_gain_mode_desc),
                                        options = mapOf("track" to stringResource(R.string.setcat_gain_mode_track), "album" to stringResource(R.string.setcat_gain_mode_album)),
                                        selectedKey = if (uiState.replayGainUseAlbumGain) "album" else "track",
                                        onSelectionChanged = { settingsViewModel.setReplayGainUseAlbumGain(it == "album") },
                                        leadingIcon = { Icon(painterResource(R.drawable.rounded_volume_down_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                    )
                                }
                                LoudnessAnalysisSettingItems(uiState, settingsViewModel)
                            }

                            SettingsSubsection(title = stringResource(R.string.surround_downmix_title)) {
                                SurroundDownmixSettingItem(
                                    selected = uiState.surroundDownmixLevel,
                                    onSelected = settingsViewModel::setSurroundDownmixLevel,
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.engine_playback_extras_section)) {
                                PlaybackExtrasSettingItems(uiState, settingsViewModel)
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_cast)) {
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_cast_autoplay_label),
                                    description = stringResource(R.string.setcat_cast_autoplay_desc),
                                    options = mapOf("false" to stringResource(R.string.label_enabled), "true" to stringResource(R.string.label_disabled)),
                                    selectedKey = if (uiState.disableCastAutoplay) "true" else "false",
                                    onSelectionChanged = { settingsViewModel.setDisableCastAutoplay(it.toBoolean()) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_cast_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.settings_volume_section)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.settings_pause_on_volume_zero),
                                    subtitle = stringResource(R.string.settings_pause_on_volume_zero_desc),
                                    checked = uiState.pauseOnVolumeZero,
                                    onCheckedChange = { settingsViewModel.setPauseOnVolumeZero(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_volume_down_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_headphones)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_headphones_resume_title),
                                    subtitle = stringResource(R.string.setcat_headphones_resume_subtitle),
                                    checked = uiState.resumeOnHeadsetReconnect,
                                    onCheckedChange = { settingsViewModel.setResumeOnHeadsetReconnect(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_headphones_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                BluetoothAutoPlaySettingItems(context, uiState, settingsViewModel)
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_audio_focus)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_audio_focus_resume_call_title),
                                    subtitle = stringResource(R.string.setcat_audio_focus_resume_call_subtitle),
                                    checked = uiState.focusResumeAfterCall,
                                    onCheckedChange = { settingsViewModel.setFocusResumeAfterCall(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Call, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SettingsHintCard(text = stringResource(R.string.setcat_audio_focus_hint_cast))
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_audio_focus_transient_title),
                                    subtitle = stringResource(R.string.setcat_audio_focus_transient_subtitle),
                                    checked = uiState.focusPauseOnTransientLoss,
                                    onCheckedChange = { settingsViewModel.setFocusPauseOnTransientLoss(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Timer, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_audio_focus_gain_title),
                                    subtitle = stringResource(R.string.setcat_audio_focus_gain_subtitle),
                                    checked = uiState.focusResumeAfterGain,
                                    onCheckedChange = { settingsViewModel.setFocusResumeAfterGain(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Sync, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_audio_focus_duck_title),
                                    subtitle = stringResource(R.string.setcat_audio_focus_duck_subtitle),
                                    checked = uiState.focusDuckOnTransientLoss,
                                    onCheckedChange = { settingsViewModel.setFocusDuckOnTransientLoss(it) },
                                    leadingIcon = { Icon(Icons.Rounded.VolumeDown, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SettingsHintCard(text = stringResource(R.string.setcat_audio_focus_hint_bg))
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_audio_focus_permanent_title),
                                    subtitle = stringResource(R.string.setcat_audio_focus_permanent_subtitle),
                                    checked = uiState.focusPauseOnPermanentLoss,
                                    onCheckedChange = { settingsViewModel.setFocusPauseOnPermanentLoss(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SettingsResetItem(
                                    title = stringResource(R.string.setcat_audio_focus_reset),
                                    onClick = { settingsViewModel.resetAudioFocusSettings() }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_qs_tile_section)) {
                                PlayMusicTileSettingItem(uiState, settingsViewModel)
                                SwitchSettingItem(
                                    title = stringResource(R.string.automation_allow_title),
                                    subtitle = stringResource(R.string.automation_allow_subtitle),
                                    checked = uiState.allowAutomationApps,
                                    onCheckedChange = settingsViewModel::setAllowAutomationApps,
                                    leadingIcon = { Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_queue_transitions)) {
                                SettingsItem(
                                    title = stringResource(R.string.transition_settings_title),
                                    subtitle = stringResource(R.string.transition_entry_subtitle),
                                    leadingIcon = { Icon(Icons.Rounded.SwapVert, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = { navController.navigateSafely(Screen.TransitionSettings.route) }
                                )
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_crossfade_label),
                                    description = stringResource(R.string.setcat_crossfade_desc),
                                    options = mapOf("true" to stringResource(R.string.label_enabled), "false" to stringResource(R.string.label_disabled)),
                                    selectedKey = if (uiState.isCrossfadeEnabled) "true" else "false",
                                    onSelectionChanged = { settingsViewModel.setCrossfadeEnabled(it.toBoolean()) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_align_justify_space_even_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                // ⚡ 手动切歌短淡入淡出：下一曲/上一曲（UI、通知栏、蓝牙）
                                //    先 ~280ms 淡出再切歌后淡入，避免硬切突兀；默认开启。
                                val manualSkipFadeScope = rememberCoroutineScope()
                                val manualSkipFadeEnabled by remember {
                                    context.dataStore.data.map { prefs ->
                                        prefs[com.theveloper.pixelplay.data.preferences.MANUAL_SKIP_FADE_PREF_KEY]
                                            ?: true
                                    }
                                }.collectAsStateWithLifecycle(initialValue = true)
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_manual_skip_fade_title),
                                    subtitle = stringResource(R.string.setcat_manual_skip_fade_desc),
                                    checked = manualSkipFadeEnabled,
                                    onCheckedChange = { enabled ->
                                        manualSkipFadeScope.launch {
                                            context.dataStore.edit { prefs ->
                                                prefs[com.theveloper.pixelplay.data.preferences.MANUAL_SKIP_FADE_PREF_KEY] = enabled
                                            }
                                        }
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                if (uiState.isCrossfadeEnabled) {
                                    SliderSettingsItem(
                                        label = stringResource(R.string.setcat_crossfade_duration),
                                        value = uiState.crossfadeDuration.toFloat(),
                                        valueRange = 1000f..12000f,
                                        steps= 10,
                                        onValueChange = { settingsViewModel.setCrossfadeDuration(it.toInt()) },
                                        valueText = { value -> "${(value / 1000).toInt()}s" }
                                    )
                                    SwitchSettingItem(
                                        title = stringResource(R.string.setcat_smart_crossfade_title),
                                        subtitle = stringResource(R.string.setcat_smart_crossfade_subtitle),
                                        checked = uiState.smartCrossfadeEnabled,
                                        onCheckedChange = settingsViewModel::setSmartCrossfadeEnabled,
                                        leadingIcon = { Icon(painterResource(R.drawable.rounded_align_justify_space_even_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                    )
                                }
                                FadeDurationSetting(
                                    label = stringResource(R.string.setcat_play_fade_duration),
                                    durationMs = uiState.playPauseFadeDurations.playMs,
                                    onDurationChange = settingsViewModel::setPlayFadeDurationMs,
                                )
                                FadeDurationSetting(
                                    label = stringResource(R.string.setcat_pause_fade_duration),
                                    durationMs = uiState.playPauseFadeDurations.pauseMs,
                                    onDurationChange = settingsViewModel::setPauseFadeDurationMs,
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                ) {
                                    PlaybackSpeedControls(
                                        speed = playbackSpeed,
                                        onSpeedChange = settingsViewModel::setPlaybackSpeed,
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_hifi_mode_title),
                                    subtitle = if (uiState.hiFiModeDeviceSupported)
                                        stringResource(R.string.setcat_hifi_mode_subtitle_supported)
                                    else
                                        stringResource(R.string.setcat_hifi_mode_subtitle_unsupported),
                                    checked = uiState.hiFiModeEnabled,
                                    onCheckedChange = { settingsViewModel.setHiFiModeEnabled(it) },
                                    enabled = uiState.hiFiModeDeviceSupported,
                                    leadingIcon = { Icon(painterResource(R.drawable.outline_high_quality_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                AudioOutputModeSetting(
                                    selected = uiState.audioOutputMode,
                                    onSelected = settingsViewModel::setAudioOutputMode,
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_persistent_shuffle_title),
                                    subtitle = stringResource(R.string.setcat_persistent_shuffle_subtitle),
                                    checked = uiState.persistentShuffleEnabled,
                                    onCheckedChange = { settingsViewModel.setPersistentShuffleEnabled(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_shuffle_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.shuffle_mode_title),
                                    subtitle = when (uiState.shuffleMode) {
                                        com.theveloper.pixelplay.data.preferences.ShuffleMode.CURRENT_QUEUE ->
                                            stringResource(R.string.shuffle_mode_current_queue)
                                        com.theveloper.pixelplay.data.preferences.ShuffleMode.WHOLE_LIBRARY ->
                                            stringResource(R.string.shuffle_mode_library)
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_shuffle_24), null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.cd_open), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = { showShuffleModeSheet = true }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.shuffle_rule_favor_liked_title),
                                    subtitle = stringResource(R.string.shuffle_rule_favor_liked_subtitle),
                                    checked = uiState.shuffleFavorLiked,
                                    onCheckedChange = settingsViewModel::setShuffleFavorLiked,
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_favorite_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.shuffle_rule_spread_artists_title),
                                    subtitle = stringResource(R.string.shuffle_rule_spread_artists_subtitle),
                                    checked = uiState.shuffleSpreadArtists,
                                    onCheckedChange = settingsViewModel::setShuffleSpreadArtists,
                                    leadingIcon = { Icon(Icons.Rounded.Person, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.search_continuous_playback),
                                    subtitle = stringResource(R.string.search_continuous_playback_description),
                                    checked = uiState.searchContinuousPlayback,
                                    onCheckedChange = settingsViewModel::setSearchContinuousPlayback,
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_queue_music_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_show_queue_history_title),
                                    subtitle = stringResource(R.string.setcat_show_queue_history_subtitle),
                                    checked = uiState.showQueueHistory,
                                    onCheckedChange = { settingsViewModel.setShowQueueHistory(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_queue_music_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.settings_circular_queue_title),
                                    subtitle = stringResource(R.string.settings_circular_queue_subtitle),
                                    checked = uiState.circularQueuePlayback,
                                    onCheckedChange = settingsViewModel::setCircularQueuePlayback,
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_all_inclusive_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.settings_keep_playing_title),
                                    subtitle = if (uiState.circularQueuePlayback) {
                                        stringResource(
                                            R.string.keep_playing_circular_queue_note,
                                            stringResource(R.string.settings_circular_queue_title)
                                        )
                                    } else {
                                        stringResource(R.string.settings_keep_playing_subtitle)
                                    },
                                    checked = uiState.keepPlayingSimilarSongs,
                                    onCheckedChange = settingsViewModel::setKeepPlayingSimilarSongs,
                                    enabled = !uiState.circularQueuePlayback,
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_queue_music_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_show_speed_button_title),
                                    subtitle = stringResource(R.string.setcat_show_speed_button_subtitle),
                                    checked = uiState.showPlaybackSpeedButton,
                                    onCheckedChange = { settingsViewModel.setShowPlaybackSpeedButton(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_timer_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_car_mode_title)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_car_mode_title),
                                    subtitle = stringResource(R.string.setcat_car_mode_subtitle),
                                    checked = uiState.carModeEnabled,
                                    onCheckedChange = { settingsViewModel.setCarModeEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                // ⚡ 竖屏强制平板布局（车机模式下方）：竖屏下也用左侧导航栏 + 平板排版
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_force_tablet_layout_title),
                                    subtitle = stringResource(R.string.setcat_force_tablet_layout_subtitle),
                                    checked = uiState.forceTabletLayout,
                                    onCheckedChange = { settingsViewModel.setForceTabletLayout(it) },
                                    leadingIcon = { Icon(Icons.Rounded.TabletAndroid, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_transcode_cache_title)) {
                                var displayedCacheInfo by remember { mutableStateOf<TranscodeCacheManager.CacheInfo>(TranscodeCacheManager.getCacheInfo()) }

                                val transcodeStrategyOptions = mutableMapOf<String, String>()
                                for (strategy in UserPreferencesRepository.TranscodeStrategy.entries) {
                                    transcodeStrategyOptions[strategy.storageKey] = stringResource(strategy.labelResId)
                                }

                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_transcode_strategy_label),
                                    description = stringResource(R.string.setcat_transcode_strategy_desc),
                                    options = transcodeStrategyOptions,
                                    selectedKey = uiState.transcodeStrategy.storageKey,
                                    onSelectionChanged = { key ->
                                        val strategy = UserPreferencesRepository.TranscodeStrategy.entries.find { it.storageKey == key }
                                            ?: UserPreferencesRepository.TranscodeStrategy.STREAMING
                                        settingsViewModel.setTranscodeStrategy(strategy)
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.outline_high_quality_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )

                                SliderSettingsItem(
                                    label = stringResource(R.string.setcat_transcode_cache_size_label),
                                    value = transcodeCacheLimitDraft,
                                    valueRange = 512f..4096f,
                                    steps = 7,
                                    onValueChange = { transcodeCacheLimitDraft = it },
                                    onValueChangeFinished = {
                                        val selectedLimit = transcodeCacheLimitDraft.toInt()
                                        if (selectedLimit != uiState.transcodeCacheSizeLimitMb) {
                                            settingsViewModel.setTranscodeCacheSizeLimitMb(selectedLimit)
                                        }
                                    },
                                    valueText = { value -> "${value.toInt()} MB" }
                                )

                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_transcode_auto_cleanup_title),
                                    subtitle = stringResource(R.string.setcat_transcode_auto_cleanup_subtitle),
                                    checked = uiState.transcodeAutoCleanupEnabled,
                                    onCheckedChange = { settingsViewModel.setTranscodeAutoCleanupEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.secondary) }
                                )

                                AnimatedVisibility(
                                    visible = uiState.transcodeAutoCleanupEnabled,
                                    enter = expandVertically(animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f)) + fadeIn(animationSpec = spring(stiffness = 400f)),
                                    exit = shrinkVertically(animationSpec = spring(stiffness = 500f)) + fadeOut(animationSpec = spring(stiffness = 500f))
                                ) {
                                    SliderSettingsItem(
                                        label = stringResource(R.string.setcat_transcode_cleanup_threshold_label),
                                        value = transcodeCleanupThresholdDraft,
                                        valueRange = 50f..95f,
                                        steps = 8,
                                        onValueChange = { transcodeCleanupThresholdDraft = it },
                                        onValueChangeFinished = {
                                            val selectedThreshold = transcodeCleanupThresholdDraft.toInt()
                                            if (selectedThreshold != uiState.transcodeCleanupThresholdPercent) {
                                                settingsViewModel.setTranscodeCleanupThresholdPercent(selectedThreshold)
                                            }
                                        },
                                        valueText = { value -> "${value.toInt()}%" }
                                    )
                                }

                                SettingsItem(
                                    title = stringResource(R.string.setcat_transcode_clear_cache_title),
                                    subtitle = stringResource(
                                        R.string.setcat_transcode_clear_cache_subtitle,
                                        displayedCacheInfo.fileCount,
                                        displayedCacheInfo.sizeMb
                                    ),
                                    leadingIcon = { Icon(Icons.Outlined.ClearAll, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = {
                                        transcodeCacheEntries = TranscodeCacheManager.getCacheEntries()
                                        showTranscodeCacheList = true
                                    }
                                )

                                if (showTranscodeCacheList) {
                                    TranscodeCacheListDialog(
                                        entries = transcodeCacheEntries,
                                        onDismiss = { showTranscodeCacheList = false },
                                        onDelete = { entry ->
                                            TranscodeCacheManager.deleteCacheEntry(entry.cacheKey)
                                            transcodeCacheEntries = TranscodeCacheManager.getCacheEntries()
                                            displayedCacheInfo = TranscodeCacheManager.getCacheInfo()
                                        },
                                        onClearAll = {
                                            settingsViewModel.clearTranscodeCache()
                                            transcodeCacheEntries = TranscodeCacheManager.getCacheEntries()
                                            displayedCacheInfo = TranscodeCacheManager.getCacheInfo()
                                        }
                                    )
                                }
                            }

                            if (showShuffleModeSheet) {
                                ShuffleModePickerSheet(
                                    selected = uiState.shuffleMode,
                                    onSelect = settingsViewModel::setShuffleMode,
                                    onDismiss = { showShuffleModeSheet = false },
                                )
                            }
                        }
                        SettingsCategory.BEHAVIOR -> {
                            val homeTopListEnabled by settingsViewModel.homeTopListEnabled.collectAsStateWithLifecycle()
                            SettingsSubsection(
                                title = localizedStringResource(R.string.home_toplist_title)
                            ) {
                                SwitchSettingItem(
                                    title = localizedStringResource(R.string.setcat_home_toplist_title),
                                    subtitle = localizedStringResource(R.string.setcat_home_toplist_subtitle),
                                    checked = homeTopListEnabled,
                                    onCheckedChange = { settingsViewModel.setHomeTopListEnabled(it) },
                                    leadingIcon = {
                                        Icon(
                                            painterResource(R.drawable.rounded_music_note_24),
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                )
                            }
                            SettingsSubsection(
                                title = stringResource(R.string.setcat_folders)
                            ) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_folder_back_gesture_title),
                                    subtitle = stringResource(R.string.setcat_folder_back_gesture_subtitle),
                                    checked = uiState.folderBackGestureNavigation,
                                    onCheckedChange = { settingsViewModel.setFolderBackGestureNavigation(it) },
                                    leadingIcon = {
                                        Icon(
                                            painterResource(R.drawable.rounded_touch_app_24),
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                )
                            }
                            SettingsSubsection(
                                title = stringResource(R.string.setcat_player_gestures)
                            ) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_tap_bg_closes_title),
                                    subtitle = stringResource(R.string.setcat_tap_bg_closes_subtitle),
                                    checked = uiState.tapBackgroundClosesPlayer,
                                    onCheckedChange = { settingsViewModel.setTapBackgroundClosesPlayer(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_touch_app_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_mini_player_swipe_to_skip_title),
                                    subtitle = stringResource(R.string.setcat_mini_player_swipe_to_skip_subtitle),
                                    checked = uiState.miniPlayerSwipeToSkip,
                                    onCheckedChange = settingsViewModel::setMiniPlayerSwipeToSkip,
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_skip_next_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }
                            SettingsSubsection(
                                title = stringResource(R.string.setcat_song_lists)
                            ) {
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_swipe_to_queue_title),
                                    description = stringResource(R.string.setcat_swipe_to_queue_description),
                                    options = linkedMapOf(
                                        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.ADD_TO_QUEUE.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_add),
                                        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.PLAY_NEXT.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_next),
                                        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.PLAY_LAST.storageKey to
                                            stringResource(R.string.queue_play_last),
                                        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.OFF.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_off),
                                    ),
                                    optionDescriptions = mapOf(
                                        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.ADD_TO_QUEUE.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_add_description),
                                        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.PLAY_NEXT.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_next_description),
                                        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.PLAY_LAST.storageKey to
                                            stringResource(R.string.setcat_add_to_queue_description),
                                        com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.OFF.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_off_description),
                                    ),
                                    selectedKey = uiState.swipeToQueueAction.storageKey,
                                    onSelectionChanged = { key ->
                                        settingsViewModel.setSwipeToQueueAction(
                                            com.theveloper.pixelplay.data.preferences.SwipeToQueueAction.fromStorageKey(key)
                                        )
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_queue_music_24), null, tint = MaterialTheme.colorScheme.secondary) },
                                )
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_song_tap_action_title),
                                    description = stringResource(R.string.setcat_song_tap_action_description),
                                    options = linkedMapOf(
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.PLAY_NOW.storageKey to
                                            stringResource(R.string.setcat_song_tap_action_play_now),
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.PLAY_NEXT.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_next),
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.ADD_TO_QUEUE.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_add),
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.PLAY_LAST.storageKey to
                                            stringResource(R.string.queue_play_last),
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.ASK.storageKey to
                                            stringResource(R.string.setcat_song_tap_action_ask),
                                    ),
                                    optionDescriptions = mapOf(
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.PLAY_NOW.storageKey to
                                            stringResource(R.string.setcat_song_tap_action_play_now_description),
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.PLAY_NEXT.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_next_description),
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.ADD_TO_QUEUE.storageKey to
                                            stringResource(R.string.setcat_add_to_queue_description),
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.PLAY_LAST.storageKey to
                                            stringResource(R.string.setcat_swipe_to_queue_add_description),
                                        com.theveloper.pixelplay.data.preferences.SongTapAction.ASK.storageKey to
                                            stringResource(R.string.setcat_song_tap_ask_description),
                                    ),
                                    selectedKey = uiState.songTapAction.storageKey,
                                    onSelectionChanged = { key ->
                                        settingsViewModel.setSongTapAction(
                                            com.theveloper.pixelplay.data.preferences.SongTapAction.fromStorageKey(key)
                                        )
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_touch_app_24), null, tint = MaterialTheme.colorScheme.secondary) },
                                )
                                SongMenuSettingItem(
                                    menu = uiState.songMenu,
                                    onSave = settingsViewModel::setSongMenu,
                                    onReset = settingsViewModel::resetSongMenu,
                                )
                            }
                            SettingsSubsection(
                                title = stringResource(R.string.setcat_playback_behavior)
                            ) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_autoplay_on_skip_title),
                                    subtitle = stringResource(R.string.setcat_autoplay_on_skip_subtitle),
                                    checked = uiState.autoplayOnSkip,
                                    onCheckedChange = settingsViewModel::setAutoplayOnSkip,
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_play_arrow_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                ThemeSelectorItem(
                                    label = stringResource(R.string.setcat_previous_button_title),
                                    description = stringResource(R.string.setcat_previous_button_description),
                                    options = linkedMapOf(
                                        com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior.RESTART_TRACK.storageKey to
                                            stringResource(R.string.setcat_previous_button_restart_track),
                                        com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior.PREVIOUS_TRACK.storageKey to
                                            stringResource(R.string.setcat_previous_button_previous_track),
                                    ),
                                    optionDescriptions = mapOf(
                                        com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior.RESTART_TRACK.storageKey to
                                            stringResource(R.string.setcat_previous_button_restart_track_description),
                                        com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior.PREVIOUS_TRACK.storageKey to
                                            stringResource(R.string.setcat_previous_button_previous_track_description),
                                    ),
                                    selectedKey = uiState.previousButtonBehavior.storageKey,
                                    onSelectionChanged = { key ->
                                        settingsViewModel.setPreviousButtonBehavior(
                                            com.theveloper.pixelplay.data.preferences.PreviousButtonBehavior.fromStorageKey(key)
                                        )
                                    },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_skip_previous_24), null, tint = MaterialTheme.colorScheme.secondary) },
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.settings_chapter_skip_title),
                                    subtitle = stringResource(R.string.settings_chapter_skip_subtitle),
                                    checked = uiState.chapterSkipEnabled,
                                    onCheckedChange = settingsViewModel::setChapterSkipEnabled,
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_skip_next_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }
                            SettingsSubsection(
                                title = stringResource(R.string.setcat_haptics)
                            ) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_haptic_feedback_title),
                                    subtitle = stringResource(R.string.setcat_haptic_feedback_subtitle),
                                    checked = uiState.hapticsEnabled,
                                    onCheckedChange = { settingsViewModel.setHapticsEnabled(it) },
                                    leadingIcon = { Icon(painterResource(R.drawable.rounded_touch_app_24), null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }
                        }
                        SettingsCategory.CACHE -> {
                            SettingsSubsection(
                                title = stringResource(R.string.setcat_storage_diagnostics),
                                addBottomSpace = false
                            ) {
                                SettingsItem(
                                    title = stringResource(R.string.cache_management_title),
                                    subtitle = stringResource(R.string.cache_management_entry_subtitle),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.DeleteSweep,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = { navController.navigateSafely(Screen.CacheManagement.route) }
                                )
                            }
                        }
                        SettingsCategory.BACKUP_RESTORE -> {
                            if (!uiState.backupInfoDismissed) {
                                BackupInfoNoticeCard(
                                    onDismiss = { settingsViewModel.setBackupInfoDismissed(true) }
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_create_backup)) {
                                ActionSettingsItem(
                                    title = stringResource(R.string.setcat_export_backup_title),
                                    subtitle = stringResource(
                                        R.string.setcat_export_backup_subtitle,
                                        buildBackupSelectionSummary(context, exportSections)
                                    ),
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.outline_save_24),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    primaryActionLabel = stringResource(R.string.setcat_select_export),
                                    onPrimaryAction = {
                                        // 预估全部模块的条目数，后续勾选变化也能立即显示。
                                        settingsViewModel.refreshBackupEntryEstimates()
                                        showExportDataDialog = true
                                    },
                                    enabled = !uiState.isDataTransferInProgress
                                )
                            }

                            SettingsSubsection(
                                title = stringResource(R.string.setcat_restore_backup_section),
                                addBottomSpace = false
                            ) {
                                ActionSettingsItem(
                                    title = stringResource(R.string.setcat_import_backup_title),
                                    subtitle = stringResource(R.string.setcat_import_backup_subtitle),
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Restore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    primaryActionLabel = stringResource(R.string.setcat_select_restore),
                                    onPrimaryAction = { showImportFlow = true },
                                    enabled = !uiState.isDataTransferInProgress
                                )
                            }
                        }
                        SettingsCategory.DEVELOPER -> {
                            // ⚡ 蓝奏云下载流程测试（开发者选项）：解析更新分享链接并列出
                            //    文件 / 版本识别 / 直链，验证应用内更新通道是否正常。
                            var lanzouTestRunning by remember { mutableStateOf(false) }
                            var lanzouTestReport by remember { mutableStateOf<String?>(null) }
                            var lanzouTestFirstUrl by remember { mutableStateOf<String?>(null) }
                            var showBitHolidayPicker by remember { mutableStateOf(false) }
                            val bitHolidayOptions = listOf(
                                "auto" to stringResource(R.string.bit_holiday_auto),
                                "off" to stringResource(R.string.bit_holiday_off),
                                "spring_festival" to stringResource(R.string.bit_holiday_spring_festival),
                                "national_day" to stringResource(R.string.bit_holiday_national_day),
                                "mid_autumn" to stringResource(R.string.bit_holiday_mid_autumn),
                                "dragon_boat" to stringResource(R.string.bit_holiday_dragon_boat),
                                "halloween" to stringResource(R.string.bit_holiday_halloween),
                                "christmas" to stringResource(R.string.bit_holiday_christmas),
                                "birthday" to stringResource(R.string.bit_holiday_birthday)
                            )
                            val bitHolidayCurrent = bitHolidayOptions.firstOrNull {
                                it.first == uiState.bitHolidayPreview
                            }?.second ?: stringResource(R.string.bit_holiday_auto)

                            if (showBitHolidayPicker) {
                                androidx.compose.material3.AlertDialog(
                                    onDismissRequest = { showBitHolidayPicker = false },
                                    title = { Text(stringResource(R.string.setcat_bit_holiday_dialog_title)) },
                                    text = {
                                        Column {
                                            bitHolidayOptions.forEach { (key, label) ->
                                                TextButton(
                                                    onClick = {
                                                        settingsViewModel.setBitHolidayPreview(key)
                                                        showBitHolidayPicker = false
                                                    }
                                                ) {
                                                    Text(
                                                        text = if (key == uiState.bitHolidayPreview) "✓ $label" else label
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = { showBitHolidayPicker = false }) {
                                            Text(stringResource(R.string.cancel))
                                        }
                                    }
                                )
                            }

                            lanzouTestReport?.let { report ->
                                PixelAlertDialog(
                                    onDismissRequest = { lanzouTestReport = null },
                                    title = {
                                        Text(
                                            text = stringResource(R.string.setcat_lanzou_test_dialog_title),
                                            fontFamily = LocalAppFontFamily.current
                                        )
                                    },
                                    text = {
                                        Text(
                                            text = report,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier
                                                .heightIn(max = 420.dp)
                                                .verticalScroll(rememberScrollState())
                                        )
                                    },
                                    confirmButton = {
                                        TextButton(onClick = { lanzouTestReport = null }) {
                                            Text(
                                                text = stringResource(R.string.setcat_lanzou_test_close),
                                                fontFamily = LocalAppFontFamily.current
                                            )
                                        }
                                    },
                                    dismissButton = if (lanzouTestFirstUrl != null) {
                                        {
                                            TextButton(onClick = {
                                                val url = lanzouTestFirstUrl
                                                lanzouTestReport = null
                                                if (url != null) {
                                                    runCatching {
                                                        context.startActivity(
                                                            android.content.Intent(
                                                                android.content.Intent.ACTION_VIEW,
                                                                android.net.Uri.parse(url)
                                                            )
                                                        )
                                                    }.onFailure {
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            R.string.update_no_browser,
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            }) {
                                                Text(
                                                    text = stringResource(R.string.setcat_lanzou_test_open_browser),
                                                    fontFamily = LocalAppFontFamily.current
                                                )
                                            }
                                        }
                                    } else null
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_experiments)) {
                                SettingsItem(
                                    title = stringResource(R.string.setcat_experimental_title),
                                    subtitle = stringResource(R.string.setcat_experimental_subtitle),
                                    leadingIcon = { Icon(Icons.Rounded.Science, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.cd_open), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = { navController.navigateSafely(Screen.Experimental.route) }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_test_setup_title),
                                    subtitle = stringResource(R.string.setcat_test_setup_subtitle),
                                    leadingIcon = { Icon(Icons.Rounded.Science, null, tint = MaterialTheme.colorScheme.tertiary) },
                                    onClick = {
                                        settingsViewModel.resetSetupFlow()
                                    }
                                )
                                // ⚡ 低版本（API < 31）模糊测试开关：强制走软件/位图模糊，
                                //    方便在高版本设备上验证低版本那套实现（原来错放在「触感反馈」里）
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_force_software_blur_title),
                                    subtitle = stringResource(R.string.setcat_force_software_blur_subtitle),
                                    checked = uiState.forceSoftwareBlur,
                                    onCheckedChange = { settingsViewModel.setForceSoftwareBlur(it) },
                                    leadingIcon = { Icon(Icons.Outlined.BlurOn, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                                // ⚡ Bit 节日限定外观预览：自动跟随日期，也可在开发者选项强制切换检查
                                SettingsItem(
                                    title = stringResource(R.string.setcat_bit_holiday_title),
                                    subtitle = stringResource(R.string.setcat_bit_holiday_subtitle, bitHolidayCurrent),
                                    leadingIcon = { Icon(Icons.Rounded.Science, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.cd_open), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = { showBitHolidayPicker = true }
                                )
                                // ⚡ 蓝奏云下载流程测试：解析更新分享链接 → 列出文件 / 版本识别 / 直链，
                                //    验证应用内更新通道（解析 → 版本比对 → 浏览器下载）是否正常
                                SettingsItem(
                                    title = stringResource(R.string.setcat_lanzou_test_title),
                                    subtitle = if (lanzouTestRunning) {
                                        stringResource(R.string.setcat_lanzou_test_running)
                                    } else {
                                        stringResource(R.string.setcat_lanzou_test_subtitle)
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = if (lanzouTestRunning) {
                                        {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.dp
                                            )
                                        }
                                    } else {
                                        {
                                            Icon(
                                                Icons.Rounded.ChevronRight,
                                                stringResource(R.string.cd_open),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        if (lanzouTestRunning) return@SettingsItem
                                        lanzouTestRunning = true
                                        lanzouTestReport = null
                                        lanzouTestFirstUrl = null
                                        scope.launch {
                                            val lanzouApi = com.theveloper.pixelplay.data.github.LanzouCloudApi()
                                            val result = withContext(Dispatchers.IO) {
                                                lanzouApi.resolveShare(
                                                    com.theveloper.pixelplay.data.github.UpdateChecker.LANZOU_SHARE_URL,
                                                    com.theveloper.pixelplay.data.github.UpdateChecker.LANZOU_PASSWORD
                                                )
                                            }
                                            result.fold(
                                                onSuccess = { files ->
                                                    lanzouTestFirstUrl = files.firstOrNull()?.downloadUrl
                                                    lanzouTestReport = if (files.isEmpty()) {
                                                        AppLocaleManager.getString(R.string.ui_parsing_succeeded_but_no_files_were_found)
                                                    } else {
                                                        buildString {
                                                            append(AppLocaleManager.getString(R.string.ui_parsed_successfully_files, (files.size).toString()))
                                                            files.forEachIndexed { index, file ->
                                                                append("\n${index + 1}. ${file.fileName}")
                                                                append(AppLocaleManager.getString(R.string.ui_detected_version, (file.versionName ?: AppLocaleManager.getString(R.string.ui_unknown)).toString()))
                                                                append(AppLocaleManager.getString(R.string.ui_size, (file.fileSize).toString()))
                                                                append(
                                                                    AppLocaleManager.getString(R.string.ui_direct_url, (file.downloadUrl.take(88)).toString()) +
                                                                        if (file.downloadUrl.length > 88) "…" else ""
                                                                )
                                                                append("\n")
                                                            }
                                                            append(AppLocaleManager.getString(R.string.ui_tap_open_first_direct_url_in_browser_below_to_test))
                                                        }
                                                    }
                                                },
                                                onFailure = { error ->
                                                    lanzouTestReport = AppLocaleManager.getString(R.string.ui_parsing_failed, (error.message ?: error.javaClass.simpleName).toString())
                                                }
                                            )
                                            lanzouTestRunning = false
                                        }
                                    }
                                )
                            }

                            SettingsSubsection(title = stringResource(R.string.setcat_maintenance)) {
                                ActionSettingsItem(
                                    title = stringResource(R.string.setcat_force_daily_mix_title),
                                    subtitle = stringResource(R.string.setcat_force_daily_mix_subtitle),
                                    icon = { Icon(painterResource(R.drawable.rounded_instant_mix_24), null, tint = MaterialTheme.colorScheme.secondary) },
                                    primaryActionLabel = stringResource(R.string.setcat_regenerate_daily_mix_action),
                                    onPrimaryAction = { showRegenerateDailyMixDialog = true }
                                )
                                ActionSettingsItem(
                                    title = stringResource(R.string.setcat_force_stats_title),
                                    subtitle = stringResource(R.string.setcat_force_stats_subtitle),
                                    icon = { Icon(painterResource(R.drawable.rounded_monitoring_24), null, tint = MaterialTheme.colorScheme.secondary) },
                                    primaryActionLabel = stringResource(R.string.setcat_regenerate_stats_action),
                                    onPrimaryAction = { showRegenerateStatsDialog = true }
                                )
                                ActionSettingsItem(
                                    title = stringResource(R.string.setcat_force_palette_title),
                                    subtitle = if (paletteRegenerateTargets.isEmpty()) {
                                        stringResource(R.string.setcat_force_palette_empty)
                                    } else {
                                        stringResource(R.string.setcat_force_palette_subtitle)
                                    },
                                    icon = { Icon(Icons.Outlined.Style, null, tint = MaterialTheme.colorScheme.secondary) },
                                    primaryActionLabel = if (isPaletteBulkRegenerateRunning) stringResource(R.string.setcat_regenerating) else stringResource(R.string.setcat_regenerate_all),
                                    onPrimaryAction = { showRegenerateAllPalettesDialog = true },
                                    secondaryActionLabel = stringResource(R.string.setcat_choose_song),
                                    onSecondaryAction = { showPaletteRegenerateSheet = true },
                                    enabled = paletteRegenerateTargets.isNotEmpty() && !isAnyPaletteRegenerateRunning
                                )
                            }

                            SettingsSubsection(
                                title = stringResource(R.string.setcat_diagnostics),
                                addBottomSpace = false
                            ) {
                                SettingsItem(
                                    title = stringResource(R.string.log_viewer_title),
                                    subtitle = stringResource(R.string.log_viewer_entry_subtitle),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Article,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = { navController.navigateSafely(Screen.LogViewer.route) }
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_trigger_crash_title),
                                    subtitle = stringResource(R.string.setcat_trigger_crash_subtitle),
                                    leadingIcon = { Icon(Icons.Outlined.Warning, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { settingsViewModel.triggerTestCrash() }
                                )
                            }
                        }
                        SettingsCategory.ABOUT -> {
                            SettingsSubsection(
                                title = stringResource(R.string.setcat_application),
                                addBottomSpace = false
                            ) {
                                SettingsItem(
                                    title = stringResource(R.string.setcat_about_xiangsuplayer_title),
                                    subtitle = stringResource(R.string.setcat_about_xiangsuplayer_subtitle),
                                    leadingIcon = { Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = { navController.navigateSafely("about") }
                                )
                            }
                        }
                        SettingsCategory.UPDATES -> {
                            val autoCheckEnabled by settingsViewModel.autoUpdateCheckEnabledFlow
                                .collectAsStateWithLifecycle(initialValue = true)
                            val updateFrequency by settingsViewModel.updateCheckFrequencyFlow
                                .collectAsStateWithLifecycle(initialValue = "daily")
                            val backgroundDownload by settingsViewModel.backgroundUpdateDownloadFlow
                                .collectAsStateWithLifecycle(initialValue = true)
                            val wifiChargingOnly by settingsViewModel.updateWifiChargingOnlyFlow
                                .collectAsStateWithLifecycle(initialValue = true)

                            // 搜索定位高亮：标题完全匹配才闪烁
                            val hlAutoCheck = highlightSetting == stringResource(R.string.setcat_updates_auto_check_title)
                            val hlFrequency = highlightSetting == stringResource(R.string.setcat_updates_frequency_title)
                            val hlBgDownload = highlightSetting == stringResource(R.string.setcat_updates_bg_download_title)
                            val hlWifiCharging = highlightSetting == stringResource(R.string.setcat_updates_wifi_charging_title)

                            SettingsSubsection(
                                title = stringResource(R.string.setcat_updates_auto_title),
                                addBottomSpace = false
                            ) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_updates_auto_check_title),
                                    subtitle = stringResource(R.string.setcat_updates_auto_check_subtitle),
                                    checked = autoCheckEnabled,
                                    onCheckedChange = { coroutineScope.launch { settingsViewModel.setAutoUpdateCheckEnabled(it) } },
                                    leadingIcon = { Icon(Icons.Rounded.SystemUpdate, null, tint = MaterialTheme.colorScheme.secondary) },
                                    highlight = hlAutoCheck
                                )
                                SettingsItem(
                                    title = stringResource(R.string.setcat_updates_frequency_title),
                                    subtitle = stringResource(
                                        if (updateFrequency == "weekly") {
                                            R.string.setcat_updates_frequency_weekly
                                        } else {
                                            R.string.setcat_updates_frequency_daily
                                        }
                                    ),
                                    leadingIcon = { Icon(Icons.Rounded.Timer, null, tint = MaterialTheme.colorScheme.secondary) },
                                    trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = {
                                        coroutineScope.launch {
                                            settingsViewModel.setUpdateCheckFrequency(
                                                if (updateFrequency == "weekly") "daily" else "weekly"
                                            )
                                        }
                                    },
                                    highlight = hlFrequency
                                )
                            }
                            SettingsSubsection(
                                title = stringResource(R.string.setcat_updates_download_title),
                                addBottomSpace = true
                            ) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_updates_bg_download_title),
                                    subtitle = stringResource(R.string.setcat_updates_bg_download_subtitle),
                                    checked = backgroundDownload,
                                    onCheckedChange = { coroutineScope.launch { settingsViewModel.setBackgroundUpdateDownload(it) } },
                                    leadingIcon = { Icon(Icons.Rounded.Download, null, tint = MaterialTheme.colorScheme.secondary) },
                                    highlight = hlBgDownload
                                )
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_updates_wifi_charging_title),
                                    subtitle = stringResource(R.string.setcat_updates_wifi_charging_subtitle),
                                    checked = wifiChargingOnly,
                                    onCheckedChange = { coroutineScope.launch { settingsViewModel.setUpdateWifiChargingOnly(it) } },
                                    leadingIcon = { Icon(Icons.Rounded.Bolt, null, tint = MaterialTheme.colorScheme.secondary) },
                                    highlight = hlWifiCharging
                                )
                            }
                        }
                        SettingsCategory.EQUALIZER -> {
                             // Equalizer has its own screen, so this block is unreachable via standard navigation
                             // but required for exhaustiveness.
                        }
                        SettingsCategory.DEVICE_CAPABILITIES -> {
                             // Device Capabilities has its own screen
                        }
                        SettingsCategory.GLYPH_MATRIX -> {
                            val isGlyphAvailable = remember {
                                try {
                                    // ⚡ 官方 SDK v2.0 包名为 com.nothing.ketchum.*（旧包名 com.nothing.glyph.* 反射永远失败）
                                    Class.forName("com.nothing.ketchum.GlyphMatrixManager")
                                    true
                                } catch (_: Exception) {
                                    false
                                }
                            }

                            // Info banner (same style as BackupInfoNoticeCard)
                            var showGlyphInfoBanner by remember { mutableStateOf(!isGlyphAvailable) }
                            if (showGlyphInfoBanner) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            Icons.Rounded.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(20.dp)
                                        )
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(start = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.setcat_glyph_matrix_not_available_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = stringResource(R.string.setcat_glyph_matrix_not_available),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                                            )
                                        }
                                        IconButton(
                                            onClick = { showGlyphInfoBanner = false },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.rounded_close_24),
                                                contentDescription = stringResource(R.string.cd_close_notice),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                            }

                            // Enable toggle
                            SettingsSubsection(title = stringResource(R.string.setcat_glyph_matrix_section)) {
                                SwitchSettingItem(
                                    title = stringResource(R.string.setcat_glyph_matrix_enable_title),
                                    subtitle = stringResource(R.string.setcat_glyph_matrix_enable_subtitle),
                                    checked = uiState.glyphMatrixEnabled,
                                    onCheckedChange = { settingsViewModel.setGlyphMatrixEnabled(it) },
                                    leadingIcon = { Icon(Icons.Rounded.GridView, null, tint = MaterialTheme.colorScheme.secondary) }
                                )
                            }

                            // Preview + mode selector (visible when enabled)
                            if (uiState.glyphMatrixEnabled) {
                                GlyphMatrixPreview(
                                    displayMode = uiState.glyphMatrixDisplayMode,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                Spacer(Modifier.height(10.dp))

                                // Display mode selector
                                SettingsSubsection(title = stringResource(R.string.setcat_glyph_matrix_mode_title)) {
                                    ThemeSelectorItem(
                                        label = stringResource(R.string.setcat_glyph_matrix_mode_title),
                                        description = stringResource(R.string.setcat_glyph_matrix_mode_desc),
                                        options = mapOf(
                                            "NOW_PLAYING" to stringResource(R.string.setcat_glyph_matrix_mode_now_playing),
                                            "VISUALIZER" to stringResource(R.string.setcat_glyph_matrix_mode_visualizer),
                                            "WAVEFORM" to stringResource(R.string.setcat_glyph_matrix_mode_waveform),
                                            "RING" to stringResource(R.string.setcat_glyph_matrix_mode_ring),
                                            "PULSE" to stringResource(R.string.setcat_glyph_matrix_mode_pulse),
                                            "ARTWORK" to stringResource(R.string.setcat_glyph_matrix_mode_artwork),
                                            "TITLE" to stringResource(R.string.setcat_glyph_matrix_mode_scroll_title),
                                            "PROGRESS" to stringResource(R.string.setcat_glyph_matrix_mode_progress)
                                        ),
                                        selectedKey = uiState.glyphMatrixDisplayMode,
                                        onSelectionChanged = { settingsViewModel.setGlyphMatrixDisplayMode(it) },
                                        leadingIcon = { Icon(Icons.Rounded.GridView, null, tint = MaterialTheme.colorScheme.secondary) }
                                    )
                                }

                                // About section
                                SettingsSubsection(title = stringResource(R.string.setcat_glyph_matrix_about_title)) {
                                    Text(
                                        text = stringResource(R.string.setcat_glyph_matrix_about_desc),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                    }
               }
            }

            item {
                // Spacer handled by contentPadding
                Spacer(Modifier.height(1.dp))
            }
        }

        CollapsibleCommonTopBar(
            collapseFraction = collapseFraction,
            headerHeight = currentTopBarHeightDp,
            onBackClick = onBackClick,
            title = categoryTitle,
            maxLines = titleMaxLines,
            showBackButton = showBackButton
        )

        // Block interaction during transition
        var isTransitioning by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(com.theveloper.pixelplay.presentation.navigation.TRANSITION_DURATION.toLong())
            isTransitioning = false
        }
        
        if (isTransitioning) {
            Box(modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                   awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                }
            )
        }
    }

    BackupTransferProgressDialogHost(progress = dataTransferProgress)

    // Dialogs
    FileExplorerDialog(
        visible = showExplorerSheet,
        currentPath = currentPath,
        directoryChildren = directoryChildren,
        availableStorages = availableStorages,
        selectedStorageIndex = selectedStorageIndex,
        isLoading = isLoadingDirectories,
        isPriming = isExplorerPriming,
        isReady = isExplorerReady,
        isCurrentDirectoryResolved = isCurrentDirectoryResolved,
        isAtRoot = settingsViewModel.isAtRoot(),
        rootDirectory = explorerRoot,
        onNavigateTo = settingsViewModel::loadDirectory,
        onNavigateUp = settingsViewModel::navigateUp,
        onNavigateHome = { settingsViewModel.loadDirectory(explorerRoot) },
        onToggleAllowed = settingsViewModel::toggleDirectoryAllowed,
        onRefresh = settingsViewModel::refreshExplorer,
        onStorageSelected = settingsViewModel::selectStorage,
        onDone = {
            settingsViewModel.applyPendingDirectoryRuleChanges()
            showExplorerSheet = false
        },
        onDismiss = {
            settingsViewModel.applyPendingDirectoryRuleChanges()
            showExplorerSheet = false
        }
    )

    if (showPaletteRegenerateSheet) {
        AppBottomSheet(
            onDismissRequest = {
                if (!isAnyPaletteRegenerateRunning) {
                    showPaletteRegenerateSheet = false
                    paletteSongSearchQuery = ""
                }
            },
            sheetState = paletteRegenerateSheetState
        ) {
            PaletteRegenerateSongSheetContent(
                songs = filteredPaletteSongs,
                isRunning = isPaletteRegenerateRunning,
                searchQuery = paletteSongSearchQuery,
                onSearchQueryChange = { paletteSongSearchQuery = it },
                onClearSearch = { paletteSongSearchQuery = "" },
                onSongClick = { song ->
                    if (isAnyPaletteRegenerateRunning) return@PaletteRegenerateSongSheetContent
                    isPaletteRegenerateRunning = true
                    coroutineScope.launch {
                        val success = playerViewModel.forceRegenerateAlbumPaletteForSong(song)
                        isPaletteRegenerateRunning = false
                        if (success) {
                            showPaletteRegenerateSheet = false
                            paletteSongSearchQuery = ""
                            Toast.makeText(
                                context,
                                dialogPaletteRegeneratedFormat.format(song.title),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                dialogPaletteRegenerateFailedFormat.format(song.title),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            )
        }
    }

    // ⚡ 安卓10及以下开启绚丽背景前的版本过低警告确认
    vibrantBgConfirmTarget?.let { target ->
        PixelAlertDialog(
            onDismissRequest = { vibrantBgConfirmTarget = null },
            icon = {
                Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error)
            },
            title = {
                Text(stringResource(R.string.setcat_vibrant_bg_warning_title))
            },
            text = {
                Text(stringResource(R.string.setcat_vibrant_bg_warning_message))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (target) {
                            "lyrics" -> settingsViewModel.setLyricsVibrantBackgroundEnabled(true)
                            "player" -> settingsViewModel.setPlayerVibrantBackgroundEnabled(true)
                        }
                        vibrantBgConfirmTarget = null
                    }
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { vibrantBgConfirmTarget = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showRegenerateAllPalettesDialog) {
        PixelAlertDialog(
            icon = {
                Icon(
                    Icons.Outlined.Style,
                    null,
                    tint = if (isPaletteBulkRegenerateRunning) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                )
            },
            title = {
                Text(
                    if (isPaletteBulkRegenerateRunning) {
                        stringResource(R.string.dialog_regenerating_palettes_title)
                    } else {
                        stringResource(R.string.dialog_regenerate_palettes_title)
                    }
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isPaletteBulkRegenerateRunning) {
                            stringResource(R.string.dialog_regenerate_palettes_progress_body, paletteBulkTotalCount)
                        } else {
                            stringResource(R.string.dialog_regenerate_palettes_confirm_body, paletteRegenerateTargets.size)
                        }
                    )

                    if (isPaletteBulkRegenerateRunning) {
                        val progress = if (paletteBulkTotalCount > 0) {
                            paletteBulkCompletedCount.toFloat() / paletteBulkTotalCount.toFloat()
                        } else {
                            0f
                        }

                        LinearWavyProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )

                        Text(
                            text = stringResource(R.string.dialog_palette_progress_format, paletteBulkCompletedCount, paletteBulkTotalCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            onDismissRequest = {
                if (!isPaletteBulkRegenerateRunning) {
                    showRegenerateAllPalettesDialog = false
                }
            },
            confirmButton = {
                if (isPaletteBulkRegenerateRunning) {
                    TextButton(
                        onClick = {},
                        enabled = false
                    ) {
                        Text(stringResource(R.string.working_ellipsis), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    TextButton(
                        onClick = {
                            isPaletteBulkRegenerateRunning = true
                            paletteBulkCompletedCount = 0
                            paletteBulkTotalCount = paletteRegenerateTargets.size

                            coroutineScope.launch {
                                var successCount = 0
                                paletteRegenerateTargets.forEachIndexed { index, song ->
                                    if (playerViewModel.forceRegenerateAlbumPaletteForSong(song)) {
                                        successCount++
                                    }
                                    paletteBulkCompletedCount = index + 1
                                }

                                isPaletteBulkRegenerateRunning = false
                                showRegenerateAllPalettesDialog = false

                                val totalCount = paletteRegenerateTargets.size
                                Toast.makeText(
                                    context,
                                    if (successCount == totalCount) {
                                        toastRegeneratedPalettesAllFormat.format(successCount)
                                    } else {
                                        toastRegeneratedPalettesPartialFormat.format(successCount, totalCount)
                                    },
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    ) {
                        Text(stringResource(R.string.dialog_regenerate))
                    }
                }
            },
            dismissButton = {
                if (!isPaletteBulkRegenerateRunning) {
                    TextButton(
                        onClick = { showRegenerateAllPalettesDialog = false }
                    ) {
                        Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        )
    }
    
     // Dialogs logic (copied)
    if (showClearLyricsDialog) {
        PixelAlertDialog(
            icon = { Icon(Icons.Outlined.Warning, null) },
            title = { Text(stringResource(R.string.dialog_reset_lyrics_title)) },
            text = { Text(stringResource(R.string.dialog_cannot_undo)) },
            onDismissRequest = { showClearLyricsDialog = false },
            confirmButton = { TextButton(onClick = { showClearLyricsDialog = false; playerViewModel.resetAllLyrics() }) { Text(stringResource(R.string.confirm), maxLines = 1, overflow = TextOverflow.Ellipsis) } },
            dismissButton = { TextButton(onClick = { showClearLyricsDialog = false }) { Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        )
    }

    
    if (showRebuildDatabaseWarning) {
        val syncIndicatorRebuilding = stringResource(R.string.sync_indicator_rebuilding)
        val toastRebuildingDatabase = stringResource(R.string.toast_rebuilding_database)
        PixelAlertDialog(
            icon = { Icon(Icons.Outlined.Warning, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.dialog_rebuild_database_title)) },
            text = { Text(stringResource(R.string.dialog_rebuild_database_message)) },
            onDismissRequest = { showRebuildDatabaseWarning = false },
            confirmButton = { 
                TextButton(
                    onClick = { 
                        showRebuildDatabaseWarning = false
                        refreshRequested = true
                        syncRequestObservedRunning = false
                        syncIndicatorLabel = syncIndicatorRebuilding
                        Toast.makeText(context, toastRebuildingDatabase, Toast.LENGTH_SHORT).show()
                        settingsViewModel.rebuildDatabase() 
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { 
                    Text(stringResource(R.string.rebuild)) 
                } 
            },
            dismissButton = { TextButton(onClick = { showRebuildDatabaseWarning = false }) { Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        )
    }

    if (showDownloadPathDialog) {
        PixelAlertDialog(
            icon = { Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.secondary) },
            title = { Text(stringResource(R.string.setcat_download_path_title)) },
            onDismissRequest = { showDownloadPathDialog = false },
            confirmButton = {
                TextButton(onClick = { showDownloadPathDialog = false }) {
                    Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            text = {
                Column {
                    downloadPathOptions.forEach { (path, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    settingsViewModel.setDownloadPath(path)
                                    showDownloadPathDialog = false
                                }
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label)
                            if (uiState.downloadPath == path) {
                                Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        )
    }

    if (showRegenerateDailyMixDialog) {
        val toastDailyMixRegenerationStarted = stringResource(R.string.toast_daily_mix_regeneration_started)
        PixelAlertDialog(
            icon = { Icon(painterResource(R.drawable.rounded_instant_mix_24), null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.dialog_regenerate_daily_mix_title)) },
            text = { Text(stringResource(R.string.dialog_regenerate_daily_mix_body)) },
            onDismissRequest = { showRegenerateDailyMixDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRegenerateDailyMixDialog = false
                        playerViewModel.forceUpdateDailyMix()
                        Toast.makeText(context, toastDailyMixRegenerationStarted, Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(stringResource(R.string.dialog_regenerate), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = { TextButton(onClick = { showRegenerateDailyMixDialog = false }) { Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        )
    }

    if (showRegenerateStatsDialog) {
        val toastStatsRegenerationStarted = stringResource(R.string.toast_stats_regeneration_started)
        PixelAlertDialog(
            icon = { Icon(painterResource(R.drawable.rounded_monitoring_24), null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.dialog_regenerate_stats_title)) },
            text = { Text(stringResource(R.string.dialog_regenerate_stats_body)) },
            onDismissRequest = { showRegenerateStatsDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRegenerateStatsDialog = false
                        statsViewModel.forceRegenerateStats()
                        Toast.makeText(context, toastStatsRegenerationStarted, Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(stringResource(R.string.dialog_regenerate), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = { TextButton(onClick = { showRegenerateStatsDialog = false }) { Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        )
    }

    if (showExportDataDialog) {
        BackupSectionSelectionDialog(
            operation = BackupOperationType.EXPORT,
            title = stringResource(R.string.setcat_export_backup_title),
            supportingText = stringResource(R.string.backup_dialog_supporting_export),
            selectedSections = exportSections,
            entryCounts = uiState.backupEntryEstimates,
            confirmLabel = stringResource(R.string.backup_confirm_export_pxpl),
            inProgress = uiState.isDataTransferInProgress,
            onDismiss = { showExportDataDialog = false },
            onSelectionChanged = { exportSections = it },
            onConfirm = {
                showExportDataDialog = false
                showExportFormatDialog = true
            }
        )
    }

    if (showExportFormatDialog) {
        val backupFileNameFormat = stringResource(R.string.backup_file_name_format)
        PixelAlertDialog(
            title = { Text(stringResource(R.string.setcat_export_backup_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.backup_format_select_prompt))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(stringResource(R.string.backup_format_pxpl_title), fontWeight = FontWeight.Bold)
                                Text(stringResource(R.string.backup_format_pxpl_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            RadioButton(
                                selected = exportFormat == BackupFormat.PXPL,
                                onClick = { exportFormat = BackupFormat.PXPL },
                                colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(stringResource(R.string.backup_format_external_title), fontWeight = FontWeight.Bold)
                                Text(stringResource(R.string.backup_format_external_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            RadioButton(
                                selected = exportFormat == BackupFormat.EXTERNAL_PXPDAT,
                                onClick = { exportFormat = BackupFormat.EXTERNAL_PXPDAT },
                                colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }
            },
            onDismissRequest = { showExportFormatDialog = false },
            confirmButton = {
                TextButton(onClick = {
                    showExportFormatDialog = false
                    if (BackupSection.CREDENTIALS in exportSections) {
                        // 勾选账号与凭据时，落盘前再确认一次。
                        showExportSensitiveConfirm = true
                    } else {
                        val fileName = if (exportFormat == BackupFormat.EXTERNAL_PXPDAT) {
                            "XiangsuPlayer_${System.currentTimeMillis()}.pxpbak"
                        } else {
                            backupFileNameFormat.format(System.currentTimeMillis())
                        }
                        exportLauncher.launch(fileName)
                    }
                }) {
                    Text(stringResource(R.string.backup_confirm_export_pxpl))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportFormatDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showExportSensitiveConfirm) {
        PixelAlertDialog(
            icon = { Icon(painterResource(R.drawable.rounded_key_vertical_24), null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.backup_sensitive_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.backup_sensitive_confirm_body,
                        stringResource(R.string.backup_sensitive_items)
                    )
                )
            },
            onDismissRequest = { showExportSensitiveConfirm = false },
            confirmButton = {
                TextButton(onClick = {
                    showExportSensitiveConfirm = false
                    val fileName = if (exportFormat == BackupFormat.EXTERNAL_PXPDAT) {
                        "XiangsuPlayer_${System.currentTimeMillis()}.pxpbak"
                    } else {
                        backupFileNameFormat.format(System.currentTimeMillis())
                    }
                    exportLauncher.launch(fileName)
                }) {
                    Text(stringResource(R.string.backup_confirm_export_pxpl))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportSensitiveConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showImportFlow) {
        val restorePlan = uiState.restorePlan
        if (restorePlan != null && importFileUri != null) {
            // Step 2: Module selection from inspected backup
            ImportModuleSelectionDialog(
                plan = restorePlan,
                inProgress = uiState.isDataTransferInProgress,
                restoreMode = restorePlan.restoreMode,
                onRestoreModeChange = { settingsViewModel.setRestoreMode(it) },
                onDismiss = {
                    showImportFlow = false
                    importFileUri = null
                    settingsViewModel.clearRestorePlan()
                },
                onBack = {
                    importFileUri = null
                    settingsViewModel.clearRestorePlan()
                },
                onSelectionChanged = { settingsViewModel.updateRestorePlanSelection(it) },
                onConfirm = {
                    // 不立即恢复：先二次确认（覆盖模式额外警示）
                    pendingRestoreUri = importFileUri
                    importFileUri = null
                    showImportFlow = false
                    showRestoreConfirm = true
                }
            )
        } else {
            // Step 1: File selection with backup history
            ImportFileSelectionDialog(
                backupHistory = uiState.backupHistory,
                isInspecting = uiState.isInspectingBackup,
                onDismiss = {
                    showImportFlow = false
                    importFileUri = null
                    settingsViewModel.clearRestorePlan()
                },
                onBrowseFile = { importFilePicker.launch(arrayOf("*/*")) },
                onHistoryItemSelected = { entry ->
                    val uri = entry.uri.toUri()
                    importFileUri = uri
                    settingsViewModel.inspectBackupFile(uri)
                },
                onRemoveHistoryEntry = { settingsViewModel.removeBackupHistoryEntry(it) }
            )
        }
    }

    val pendingRestorePlan = uiState.restorePlan
    if (showRestoreConfirm && pendingRestorePlan != null) {
        val isOverwrite = pendingRestorePlan.restoreMode == RestoreMode.OVERWRITE
        PixelAlertDialog(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.rounded_upload_file_24),
                    contentDescription = null,
                    tint = if (isOverwrite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            R.string.backup_restore_confirm_body,
                            pendingRestorePlan.selectedModules.size,
                            stringResource(
                                if (isOverwrite) {
                                    R.string.backup_restore_mode_overwrite_short
                                } else {
                                    R.string.backup_restore_mode_merge_short
                                }
                            )
                        )
                    )
                    if (isOverwrite) {
                        Text(
                            text = stringResource(R.string.backup_restore_confirm_overwrite_warning),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            onDismissRequest = {
                showRestoreConfirm = false
                pendingRestoreUri = null
                settingsViewModel.clearRestorePlan()
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingRestoreUri
                    showRestoreConfirm = false
                    pendingRestoreUri = null
                    if (uri != null) {
                        settingsViewModel.restoreFromPlan(uri)
                    }
                }) {
                    Text(stringResource(R.string.backup_restore_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    pendingRestoreUri = null
                    settingsViewModel.clearRestorePlan()
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    uiState.restoreResult?.let { result ->
        RestoreResultDialog(
            result = result,
            onDismiss = { settingsViewModel.dismissRestoreResult() }
        )
    }

    // USB 设备选择对话框
    if (showUsbDeviceSelector) {
        com.theveloper.pixelplay.presentation.components.UsbDeviceSelectorDialog(
            onDismiss = { showUsbDeviceSelector = false },
            onDeviceSelected = { deviceInfo ->
                settingsViewModel.selectUsbDevice(deviceInfo)
                // 选择设备后立刻请求权限并激活独占模式（用 Activity 上下文，确保权限弹窗正常弹出）
                usbDacManager.requestAndActivateExclusiveMode(context, deviceInfo) { success ->
                    val msg = if (success) {
                        settingsViewModel.setUsbExclusiveModeEnabled(true)
                        String.format(toastUsbActivated, deviceInfo.displayName)
                    } else {
                        settingsViewModel.setUsbExclusiveModeEnabled(false)
                        toastUsbActivateFailed
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
                showUsbDeviceSelector = false
            }
        )
    }
}

private fun buildBackupSelectionSummary(context: Context, selected: Set<BackupSection>): String {
    if (selected.isEmpty()) return context.getString(R.string.backup_summary_none)
    val total = BackupSection.entries.size
    return if (selected.size == total) {
        context.getString(R.string.backup_summary_all)
    } else {
        context.getString(R.string.backup_summary_partial, selected.size, total)
    }
}

@Composable
private fun BackupInfoNoticeCard(
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                painter = painterResource(R.drawable.rounded_upload_file_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.backup_how_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.backup_how_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.rounded_close_24),
                    contentDescription = stringResource(R.string.cd_close_notice),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BackupSectionSelectionDialog(
    operation: BackupOperationType,
    title: String,
    supportingText: String,
    selectedSections: Set<BackupSection>,
    entryCounts: Map<BackupSection, Int>,
    confirmLabel: String,
    inProgress: Boolean,
    onDismiss: () -> Unit,
    onSelectionChanged: (Set<BackupSection>) -> Unit,
    onConfirm: () -> Unit
) {
    val selectedCount = selectedSections.size
    val totalCount = BackupSection.entries.size
    val transitionState = remember { MutableTransitionState(false) }
    var shouldShowDialog by remember { mutableStateOf(true) }
    var onDialogHiddenAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    transitionState.targetState = shouldShowDialog

    fun closeDialog(afterClose: () -> Unit) {
        if (!shouldShowDialog) return
        onDialogHiddenAction = afterClose
        shouldShowDialog = false
    }

    LaunchedEffect(transitionState.currentState, transitionState.targetState) {
        if (!transitionState.currentState && !transitionState.targetState) {
            onDialogHiddenAction?.let { action ->
                onDialogHiddenAction = null
                action()
            }
        }
    }

    if (transitionState.currentState || transitionState.targetState) {
        Dialog(
            onDismissRequest = { closeDialog(onDismiss) },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(animationSpec = tween(220)),
                exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(animationSpec = tween(200)),
                label = "backup_section_dialog"
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest
                ) {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        contentWindowInsets = WindowInsets.systemBars,
                        topBar = {
                            CenterAlignedTopAppBar(
                                title = {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 24.sp,
                                            textGeometricTransform = TextGeometricTransform(scaleX = 1.2f),
                                        ),
                                        fontFamily = LocalAppFontFamily.current,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                navigationIcon = {
                                    FilledIconButton(
                                        modifier = Modifier.padding(start = 6.dp),
                                        onClick = { closeDialog(onDismiss) },
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        )
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_close)
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                                )
                            )
                        },
                        bottomBar = {
                            BottomAppBar(
                                windowInsets = WindowInsets.navigationBars,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Absolute.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilledIconButton(
                                            onClick = { onSelectionChanged(BackupSection.entries.toSet()) },
                                            enabled = !inProgress,
                                            colors = IconButtonDefaults.filledIconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.round_select_all_24),
                                                contentDescription = stringResource(R.string.cd_select_all)
                                            )
                                        }
                                        FilledIconButton(
                                            onClick = { onSelectionChanged(emptySet()) },
                                            enabled = !inProgress,
                                            colors = IconButtonDefaults.filledIconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                contentColor = MaterialTheme.colorScheme.onSurface
                                            )
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.baseline_deselect_24),
                                                contentDescription = stringResource(R.string.cd_clear_selection)
                                            )
                                        }
                                    }

                                    ExtendedFloatingActionButton(
                                        onClick = { closeDialog(onConfirm) },
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .height(48.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        containerColor = if (operation == BackupOperationType.EXPORT) {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                        contentColor = if (operation == BackupOperationType.EXPORT) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        }
                                    ) {
                                        if (inProgress) {
                                            LoadingIndicator(modifier = Modifier.height(20.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (operation == BackupOperationType.EXPORT) stringResource(R.string.backup_exporting) else stringResource(R.string.backup_importing),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        } else {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    painter = painterResource(
                                                        if (operation == BackupOperationType.EXPORT) {
                                                            R.drawable.outline_save_24
                                                        } else {
                                                            R.drawable.rounded_upload_file_24
                                                        }
                                                    ),
                                                    contentDescription = confirmLabel
                                                )

                                                Text(
                                                    text = if (operation == BackupOperationType.EXPORT) {
                                                        stringResource(R.string.setcat_export_backup_title)
                                                    } else {
                                                        stringResource(R.string.setcat_import_backup_title)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .padding(innerPadding)
                                .fillMaxSize()
                                .padding(horizontal = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.62f),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = supportingText,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = stringResource(R.string.backup_sections_selected_format, selectedCount, totalCount),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (inProgress) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            LoadingIndicator(modifier = Modifier.height(24.dp))
                                            Text(
                                                text = stringResource(R.string.backup_transfer_in_progress),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            if (BackupSection.CREDENTIALS in selectedSections) {
                                BackupSensitiveWarningCard()
                            }

                            BackupSectionGroupedSelectionList(
                                availableSections = BackupSection.entries.toSet(),
                                selectedSections = selectedSections,
                                enabled = !inProgress,
                                entryCounts = entryCounts,
                                countText = { _, count ->
                                    stringResource(R.string.backup_entries_estimated, count)
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(
                                    bottom = MiniPlayerHeight +
                                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                                        18.dp
                                ),
                                onSelectionChanged = onSelectionChanged
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val BackupTransferDialogMinimumVisibilityMs = 1500L

@Composable
private fun BackupTransferProgressDialogHost(progress: BackupTransferProgressUpdate?) {
    var visibleProgress by remember { mutableStateOf<BackupTransferProgressUpdate?>(null) }
    var visibleSinceMs by remember { mutableStateOf(0L) }
    var isHoldingForMinimumTime by remember { mutableStateOf(false) }

    LaunchedEffect(progress) {
        if (progress != null) {
            if (visibleProgress == null || isHoldingForMinimumTime) {
                visibleSinceMs = SystemClock.elapsedRealtime()
            }
            isHoldingForMinimumTime = false
            visibleProgress = progress
            return@LaunchedEffect
        }

        val currentVisibleProgress = visibleProgress ?: return@LaunchedEffect
        isHoldingForMinimumTime = true
        val elapsed = SystemClock.elapsedRealtime() - visibleSinceMs
        val remaining = BackupTransferDialogMinimumVisibilityMs - elapsed
        if (remaining > 0) {
            delay(remaining)
        }
        if (visibleProgress == currentVisibleProgress) {
            visibleProgress = null
            visibleSinceMs = 0L
        }
        isHoldingForMinimumTime = false
    }

    visibleProgress?.let { currentProgress ->
        BackupTransferProgressDialog(progress = currentProgress)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BackupTransferProgressDialog(progress: BackupTransferProgressUpdate) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 300),
        label = "BackupTransferProgress"
    )
    val progressPercent = (animatedProgress * 100f).roundToInt().coerceIn(0, 100)

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 标题：创建备份 / 恢复备份
                Text(
                    text = if (progress.operation == BackupOperationType.EXPORT) {
                        stringResource(R.string.backup_dialog_creating)
                    } else {
                        stringResource(R.string.backup_dialog_restoring)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )

                // 大号百分比 + 步进 —— 只保留这一处「数字型」进度，不再叠加环形转圈
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.presentation_batch_f_percent, progressPercent),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(
                            R.string.backup_step_ratio,
                            progress.step.coerceAtLeast(1),
                            progress.totalSteps
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                // 进度条：单一进度来源，圆角与对话框一致
                LinearWavyProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )

                // 当前动作（正在准备 / 正在收集 歌单 / 正在打包）
                Text(
                    text = progress.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    minLines = 1,
                    maxLines = 2
                )

                // 说明文字：淡一点，切换时淡入淡出，避免整块跳动
                AnimatedContent(
                    targetState = progress.detail,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "BackupStepDetail"
                ) { animatedDetail ->
                    Text(
                        text = animatedDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        minLines = 2
                    )
                }

                // 当前模块名已经包含在 progress.title 里（例如「正在收集 歌单」），
                // 不再单独加一行/一个胶囊，避免同一个名字出现两次
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportFileSelectionDialog(
    backupHistory: List<BackupHistoryEntry>,
    isInspecting: Boolean,
    onDismiss: () -> Unit,
    onBrowseFile: () -> Unit,
    onHistoryItemSelected: (BackupHistoryEntry) -> Unit,
    onRemoveHistoryEntry: (BackupHistoryEntry) -> Unit
) {
    val context = LocalContext.current
    val transitionState = remember { MutableTransitionState(false) }
    var shouldShowDialog by remember { mutableStateOf(true) }
    var onDialogHiddenAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    transitionState.targetState = shouldShowDialog

    fun closeDialog(afterClose: () -> Unit) {
        if (!shouldShowDialog) return
        onDialogHiddenAction = afterClose
        shouldShowDialog = false
    }

    LaunchedEffect(transitionState.currentState, transitionState.targetState) {
        if (!transitionState.currentState && !transitionState.targetState) {
            onDialogHiddenAction?.let { action ->
                onDialogHiddenAction = null
                action()
            }
        }
    }

    if (transitionState.currentState || transitionState.targetState) {
        Dialog(
            onDismissRequest = { closeDialog(onDismiss) },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(animationSpec = tween(220)),
                exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(animationSpec = tween(200)),
                label = "import_file_selection_dialog"
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest
                ) {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        contentWindowInsets = WindowInsets.systemBars,
                        topBar = {
                            CenterAlignedTopAppBar(
                                title = {
                                    Text(
                                        text = stringResource(R.string.import_backup_toolbar_title),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 24.sp,
                                            textGeometricTransform = TextGeometricTransform(scaleX = 1.2f),
                                        ),
                                        fontFamily = LocalAppFontFamily.current,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                navigationIcon = {
                                    FilledIconButton(
                                        modifier = Modifier.padding(start = 6.dp),
                                        onClick = { closeDialog(onDismiss) },
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        )
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_close)
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                                )
                            )
                        },
                        bottomBar = {
                            BottomAppBar(
                                windowInsets = WindowInsets.navigationBars,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ExtendedFloatingActionButton(
                                        onClick = onBrowseFile,
                                        modifier = Modifier.height(48.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ) {
                                        if (isInspecting) {
                                            LoadingIndicator(modifier = Modifier.height(20.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.import_inspecting),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        } else {
                                            Icon(
                                                painter = painterResource(R.drawable.rounded_upload_file_24),
                                                contentDescription = null
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.import_browse_file),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .padding(innerPadding)
                                .fillMaxSize()
                                .padding(horizontal = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.62f),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = localizedStringResource(R.string.import_backup_hint),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (backupHistory.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.import_recent_backups),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                                )
                            }

                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = MiniPlayerHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (backupHistory.isEmpty()) {
                                    item {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            shape = RoundedCornerShape(18.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(24.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Restore,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(36.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                                Text(
                                                    text = stringResource(R.string.import_no_recent_title),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = stringResource(R.string.import_no_recent_subtitle),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    items(backupHistory, key = { it.uri }) { entry ->
                                        BackupHistoryCard(
                                            entry = entry,
                                            context = context,
                                            onSelect = { onHistoryItemSelected(entry) },
                                            onRemove = { onRemoveHistoryEntry(entry) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 首页顶部留白预览：按当前设置值等比绘制「状态栏 + 留白区 + 首个内容块」示意图。
 * 拖动滑块时留白区高度实时变化，直观看到主页顶部的留白效果。
 */
@Composable
private fun HomeTopWhitespacePreview(whitespaceDp: Int) {
    // 留白区最大示意高度（对应设置上限 160dp）
    val blankHeight = (whitespaceDp.coerceIn(0, 160) / 160f * 96f).dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        // 状态栏
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        )
        // 留白区（高度随设置实时变化，带描边以清晰标示空白区域）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(blankHeight)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        )
        // 首个内容块示意（标题条 + 拼贴区）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.42f)
                    .height(9.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.26f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            )
        }
    }
}

@Composable
private fun BackupHistoryCard(
    entry: BackupHistoryEntry,
    context: Context,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    val unknownShort = stringResource(R.string.presentation_batch_f_unknown_short)
    val dateText = remember(entry.createdAt) {
        val sdf = java.text.SimpleDateFormat("MMM d, yyyy 'at' h:mm a", java.util.Locale.getDefault())
        sdf.format(java.util.Date(entry.createdAt))
    }
    val sizeText = remember(entry.sizeBytes) {
        if (entry.sizeBytes > 0) Formatter.formatShortFileSize(context, entry.sizeBytes) else ""
    }
    val moduleCount = entry.modules.size

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.rounded_upload_file_24),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = entry.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = LocalAppFontFamily.current
                        ),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = dateText +
                            if (sizeText.isNotEmpty()) {
                                stringResource(R.string.presentation_batch_f_dot_space_suffix, sizeText)
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.cd_remove_from_history),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.backup_history_modules_line,
                        moduleCount,
                        entry.appVersion.ifEmpty { unknownShort },
                        entry.schemaVersion
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportModuleSelectionDialog(
    plan: RestorePlan,
    inProgress: Boolean,
    restoreMode: RestoreMode,
    onRestoreModeChange: (RestoreMode) -> Unit,
    onDismiss: () -> Unit,
    onBack: () -> Unit,
    onSelectionChanged: (Set<BackupSection>) -> Unit,
    onConfirm: () -> Unit
) {
    BackupModuleSelectionDialog(
        plan = plan,
        inProgress = inProgress,
        restoreMode = restoreMode,
        onRestoreModeChange = onRestoreModeChange,
        onDismiss = onDismiss,
        onBack = onBack,
        onSelectionChanged = onSelectionChanged,
        onConfirm = onConfirm
    )
}
@Composable
private fun PaletteRegenerateSongSheetContent(
    songs: List<Song>,
    isRunning: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSongClick: (Song) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.palette_force_regenerate_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.palette_force_regenerate_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = !isRunning,
            placeholder = { Text(stringResource(R.string.search_songs_by_title_artist_album)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(
                        onClick = onClearSearch,
                        enabled = !isRunning
                    ) {
                        Icon(Icons.Outlined.ClearAll, contentDescription = stringResource(R.string.cd_clear_search))
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer
            )
        )

        if (isRunning) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Text(
                    text = stringResource(R.string.palette_regenerating_progress),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 460.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (songs.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.search_no_songs_match),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(songs, key = { it.id }) { song ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isRunning) { onSongClick(song) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = song.displayArtist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (song.album.isNotBlank()) {
                                Text(
                                    text = song.album,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSubsectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp)
    )
}

@Composable
fun SettingsSubsection(
    title: String,
    addBottomSpace: Boolean = true,
    content: @Composable () -> Unit
) {
    SettingsSubsectionHeader(title)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Transparent),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        content()
    }
    if (addBottomSpace) {
        Spacer(modifier = Modifier.height(10.dp))
    }
}

/** USB DAC 设置里的只读信息行：视觉对齐 [SettingsItem]，但没有点击行为。 */
@Composable
private fun UsbInfoRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier.padding(end = 16.dp).size(24.dp),
                contentAlignment = Alignment.Center,
            ) { icon() }
            Column(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 「音频焦点」等设置项内的深色提示卡片（左侧竖条 + 小字说明）。 */
@Composable
private fun SettingsHintCard(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 3.dp, end = 10.dp)
                    .size(width = 3.dp, height = 16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 居中的文字按钮行，用于「恢复默认值」。 */
@Composable
private fun SettingsResetItem(
    title: String,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        )
    }
}
