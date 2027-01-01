package com.theveloper.pixelplay.presentation.components.player

import com.theveloper.pixelplay.utils.localizedStringResource
import com.theveloper.pixelplay.utils.AppLocaleManager

import android.annotation.SuppressLint
import com.theveloper.pixelplay.presentation.components.PixelAlertDialog
import android.content.Context
import android.net.Uri
import android.widget.Toast
import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.rememberWindowIsLandscape
import com.theveloper.pixelplay.presentation.components.BilibiliCommentSheet
import com.theveloper.pixelplay.presentation.components.CommentSheet
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
// import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults // Removed
// import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState // Removed
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.res.stringResource
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.diagnostics.AdvancedPerformanceDiagnostics
import com.theveloper.pixelplay.data.model.Artist
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.preferences.AlbumArtQuality
import com.theveloper.pixelplay.data.preferences.BackgroundStyle
import com.theveloper.pixelplay.MainActivity
import com.theveloper.pixelplay.data.canvas.AppleMusicCanvasProvider
import com.theveloper.pixelplay.data.canvas.CanvasArtwork
import com.theveloper.pixelplay.data.ai.ondevice.depth.CanvasLookup
import com.theveloper.pixelplay.data.ai.ondevice.depth.DepthFrame
import com.theveloper.pixelplay.presentation.ai.rememberOnDeviceAi
import com.theveloper.pixelplay.data.preferences.ThemePreference
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.HazeMaterials
import com.theveloper.pixelplay.data.preferences.CarouselStyle
import com.theveloper.pixelplay.data.preferences.FullPlayerLoadingTweaks
import com.theveloper.pixelplay.data.preferences.PlayerBackgroundMode
import com.theveloper.pixelplay.data.radio.RadioStation
import com.theveloper.pixelplay.data.share.ShareLinkCodec
import androidx.core.net.toUri
import com.theveloper.pixelplay.presentation.components.AlbumCarouselSection
import com.theveloper.pixelplay.presentation.components.ExpressiveShapes
import com.theveloper.pixelplay.presentation.components.AutoScrollingTextOnDemand
import com.theveloper.pixelplay.presentation.components.AppleMusicRotatingBackground
import com.theveloper.pixelplay.presentation.components.CustomPlayerBackground
import com.theveloper.pixelplay.presentation.components.LocalMaterialTheme
import com.theveloper.pixelplay.presentation.components.listentogether.ListenTogetherAvatarRow
import com.theveloper.pixelplay.presentation.components.listentogether.ListenTogetherMembersDialog
import android.content.Intent
import com.theveloper.pixelplay.presentation.netease.dashboard.ListenTogetherSheet
import com.theveloper.pixelplay.presentation.netease.dashboard.ListenTogetherViewModel
import com.theveloper.pixelplay.presentation.netease.chat.FriendPickerSheet
import com.theveloper.pixelplay.presentation.components.lyricsSheetColors
import com.theveloper.pixelplay.presentation.components.LyricsSheet
import com.theveloper.pixelplay.presentation.bit.bitFocusable
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.scoped.rememberSmoothProgress
import com.theveloper.pixelplay.presentation.components.subcomps.FetchLyricsDialog
import com.theveloper.pixelplay.presentation.components.subcomps.LyricsMoreBottomSheet
import com.theveloper.pixelplay.presentation.components.subcomps.PlayingEqIcon
import com.theveloper.pixelplay.presentation.viewmodel.LyricsSearchUiState
import com.theveloper.pixelplay.presentation.viewmodel.PlayerSheetState
import com.theveloper.pixelplay.presentation.viewmodel.RadioViewModel
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.AutoEqViewModel
import com.theveloper.pixelplay.data.autoeq.AutoEQProfile
import com.theveloper.pixelplay.data.autoeq.UserAudioDevice
import com.theveloper.pixelplay.presentation.components.autoeq.AutoEQSuggestionDialog
import com.theveloper.pixelplay.presentation.components.autoeq.DeviceConfigurationBottomSheet
import com.theveloper.pixelplay.data.preferences.TabletPlayerLayout
import com.theveloper.pixelplay.data.preferences.PlayerStyle
import com.theveloper.pixelplay.data.service.visualizer.WaveformPeaks
import com.theveloper.pixelplay.ui.theme.GoogleSansRounded
import com.theveloper.pixelplay.ui.theme.LocalAppFontFamily
import com.theveloper.pixelplay.utils.AudioMetaUtils.mimeTypeToFormat
import com.theveloper.pixelplay.utils.LyricsImportFailureReason
import com.theveloper.pixelplay.utils.LyricsImportSecurity
import com.theveloper.pixelplay.utils.LyricsImportValidationResult
import com.theveloper.pixelplay.utils.ValidatedLyricsImport
import com.theveloper.pixelplay.utils.formatDuration
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape
import timber.log.Timber
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.pow
import com.theveloper.pixelplay.presentation.components.PlayerProgressStyle
import com.theveloper.pixelplay.presentation.components.PlayerThumbStyle
import com.theveloper.pixelplay.presentation.components.FullPlayerTransitionBar
import com.theveloper.pixelplay.presentation.components.StyledPlayerSeekBar
import com.theveloper.pixelplay.presentation.components.ToggleSegmentButton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.theveloper.pixelplay.presentation.viewmodel.StablePlayerState
import com.theveloper.pixelplay.data.preferences.dataStore
import com.theveloper.pixelplay.presentation.components.SyncedLyricsList
import com.theveloper.pixelplay.presentation.components.PlainLyricsLine
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val PREVIOUS_TRACK_RESTART_THRESHOLD_MS = 10_000L
private const val SKIP_COMMAND_GUARD_MS = 96L

private enum class SkipDirection { PREVIOUS, NEXT }

private suspend fun validateLyricsImport(
    context: Context,
    uri: Uri
): LyricsImportValidationResult = withContext(Dispatchers.IO) {
    val contentResolver = context.contentResolver

    var fileName = ""
    var fileSize: Long? = null
    contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
            fileName = if (nameIndex != -1) cursor.getString(nameIndex) else ""
            fileSize = if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                cursor.getLong(sizeIndex)
            } else {
                null
            }
        }
    }

    contentResolver.openInputStream(uri)?.use { inputStream ->
        LyricsImportSecurity.validateImportedLyricsFile(
            fileName = fileName,
            mimeType = contentResolver.getType(uri),
            inputStream = inputStream,
            reportedSizeBytes = fileSize
        )
    } ?: LyricsImportValidationResult.Invalid(LyricsImportFailureReason.EMPTY_CONTENT)
}

/**
 * 解析歌曲的 B 站 bvid：优先使用 bilibiliBvid 字段；
 * 数据库/队列恢复的歌曲没有该字段时，从 contentUriString（bilibili://{bvid}/{cid}/{aid}）解析。
 * ⚡ 仅接受 "BV" 开头的真实 bvid：B 站音频等无 bvid 歌曲会用 aid 兜底存成
 * bilibili://{aid}/{cid}/{aid}，若当作 bvid 去查评论会得到"无法获取视频信息"。
 */
private fun Song.resolveBilibiliBvid(): String? {
    bilibiliBvid?.takeIf { it.startsWith("BV") }?.let { return it }
    val uriString = contentUriString ?: return null
    if (!uriString.startsWith("bilibili://")) return null
    return runCatching {
        android.net.Uri.parse(uriString).host?.takeIf { it.startsWith("BV") }
    }.getOrNull()
}

@androidx.annotation.OptIn(UnstableApi::class)
@SuppressLint("StateFlowValueCalledInComposition")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FullPlayerContent(
    currentSong: Song?,
    currentPlaybackQueue: ImmutableList<Song>,
    currentQueueSourceName: String,
    currentMediaItemIndex: Int = -1,
    isShuffleEnabled: Boolean,
    shuffleTransitionInProgress: Boolean,
    repeatMode: Int,
    allowRealtimeUpdates: Boolean = true,
    expansionFractionProvider: () -> Float,
    currentSheetState: PlayerSheetState,
    carouselStyle: String,
    /** 播放器封面样式：默认（多浏览封面轮播）/ 精选轮播卡片（设置可切换） */
    loadingTweaks: FullPlayerLoadingTweaks,
    isSheetDragGestureActive: Boolean = false,
    playerViewModel: PlayerViewModel, // For stable state like totalDuration and lyrics
    // State Providers
    currentPositionProvider: () -> Long,
    isPlayingProvider: () -> Boolean,
    playWhenReadyProvider: () -> Boolean,
    isFavoriteProvider: () -> Boolean,
    repeatModeProvider: () -> Int,
    isShuffleEnabledProvider: () -> Boolean,
    totalDurationProvider: () -> Long,
    lyricsProvider: () -> Lyrics? = { null }, 
    // State
    isCastConnecting: Boolean = false,
    // Event Handlers
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCollapse: () -> Unit,
    onShowQueueClicked: () -> Unit,
    onQueueDragStart: () -> Unit,
    onQueueDrag: (Float) -> Unit,
    onQueueRelease: (Float, Float) -> Unit,
    onShowCastClicked: () -> Unit,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onDownloadClick: () -> Unit,
    onSpeedToggle: () -> Unit = {},
    onSpeedSet: (Float) -> Unit = {},
    /** 右下角省略号：打开歌曲信息卡片 */
    onShowSongInfo: () -> Unit = {},
) {
    val isExpanded by remember(expansionFractionProvider) {
        derivedStateOf { expansionFractionProvider() > 0.35f }
    }

    // ⚡ 防闪烁：只在"从未展开过"时允许折叠态销毁内容（首次进入省组合开销）。
    // 一旦展开过，hasEverExpanded 置 true，此后收起/再展开都保持内容挂载，
    // 封面与歌曲信息不会因整棵销毁重建而重新加载闪烁。
    var hasEverExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(isExpanded) {
        if (isExpanded) hasEverExpanded = true
    }
    if (!hasEverExpanded && !isExpanded && currentSheetState == PlayerSheetState.COLLAPSED) {
        return
    }

    var retainedSong by remember { mutableStateOf(currentSong) }
    LaunchedEffect(currentSong?.id) {
        if (currentSong != null) {
            retainedSong = currentSong
        }
        // 切歌时清理 AI 歌词解释（实现"单次开启"语义：仅当前歌曲有效）
        playerViewModel.onSongChangedForLyricsExplanation(currentSong?.id)
    }

    val song = currentSong ?: retainedSong ?: return // Keep the player visible while transitioning
    // 广播电台实时流：隐藏进度条、上一首/下一首、随机/循环、歌词、评论、下载等不可用功能
    val isRadioPlayback = song.id.startsWith("radio://")
    var showSongInfoBottomSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showArtistPicker by rememberSaveable { mutableStateOf(false) }
    var showCommentSheet by remember { mutableStateOf(false) }
    // ⚡ 省略号打开的歌曲操作菜单（歌曲信息 / 评论 / 下载）
    var showPlayerMoreSheet by remember { mutableStateOf(false) }
    // ⚡ 手动选择音源（换源）
    var showSourcePickerSheet by remember { mutableStateOf(false) }
    // ⚡ B 站源评论：入口与网易云一致（CD 页评论按钮），点击后全屏打开该视频的评论
    var showBilibiliCommentSheet by remember { mutableStateOf(false) }
    var bilibiliCommentBvid by remember { mutableStateOf("") }

    // Bit 歌词页请求：展开全屏播放器后由这里把歌词面板真正打开。
    LaunchedEffect(playerViewModel) {
        playerViewModel.openLyricsSheetRequest.collect { requestId ->
            if (requestId > 0L) {
                showLyricsSheet = true
                playerViewModel.consumeOpenLyricsSheetRequest()
            }
        }
    }

    val lyricsSearchUiState by playerViewModel.lyricsSearchUiState.collectAsStateWithLifecycle()
    val isExplainingLyrics by playerViewModel.isExplainingLyrics.collectAsStateWithLifecycle()
    val lyricsExplanation by playerViewModel.lyricsExplanation.collectAsStateWithLifecycle()
    val isLyricsExplanationSessionEnabled by playerViewModel.isLyricsExplanationSessionEnabled.collectAsStateWithLifecycle()
    val isLyricsExplanationGloballyEnabled by playerViewModel.isLyricsExplanationGloballyEnabled.collectAsStateWithLifecycle()

    // Single subscription — replaces 11 independent collectAsStateWithLifecycle calls.
    // distinctUntilChanged in the ViewModel ensures this only emits when something
    // actually changed, batching multiple rapid updates into one recomposition.
    val fullPlayerSlice by playerViewModel.fullPlayerSlice.collectAsStateWithLifecycle()
    val currentSongArtists = fullPlayerSlice.currentSongArtists
    val lyricsSyncOffset = fullPlayerSlice.lyricsSyncOffset
    val lyricsFontFamily by playerViewModel.lyricsFontFamily.collectAsStateWithLifecycle()
    // ⚡ 自定义播放器背景：开关 + 所选图片 URI + 显示模式 + 模糊半径（0=关闭）（应用到播放器界面与歌词界面）
    val customPlayerBackgroundEnabled by playerViewModel.customPlayerBackgroundEnabled.collectAsStateWithLifecycle()
    val customPlayerBackgroundUri by playerViewModel.customPlayerBackgroundUri.collectAsStateWithLifecycle()
    val customPlayerBackgroundMode by playerViewModel.customPlayerBackgroundMode.collectAsStateWithLifecycle()
    val customPlayerBackgroundBlurRadius by playerViewModel.customPlayerBackgroundBlurRadius.collectAsStateWithLifecycle()
    val disableBlurAllOver by playerViewModel.disableBlurAllOver.collectAsStateWithLifecycle()
    // ⚡ 播放器控键透明度（百分比）与歌词渐变遮罩开关
    val customPlayerControlsOpacity by playerViewModel.customPlayerControlsOpacity.collectAsStateWithLifecycle()
    val lyricsGradientOverlayEnabled by playerViewModel.lyricsGradientOverlayEnabled.collectAsStateWithLifecycle()
    val lyricsSolidOverlayAlpha by playerViewModel.lyricsSolidOverlayAlpha.collectAsStateWithLifecycle()
    // ⚡ 背景样式三选一（绚丽 / 取色 / 纯色），播放器与歌词页分开控制
    val playerBackgroundStyle by playerViewModel.playerBackgroundStyle.collectAsStateWithLifecycle()
    val lyricsBackgroundStyle by playerViewModel.lyricsBackgroundStyle.collectAsStateWithLifecycle()
    // ⚡ 播放器主题偏好（default/dynamic/album_art/immersive…）
    val playerThemePreference by playerViewModel.playerThemePreference.collectAsStateWithLifecycle()
    // ⚡ Apple Music 动态封面（Canvas）开关
    val appleCanvasEnabled by playerViewModel.appleCanvasEnabled.collectAsStateWithLifecycle()
    // ⚡ 沉浸式封面展开/收回的驱动状态：播放 → 展开；暂停 → 收回
    val fullPlayerStableState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
    // ⚡ 控制按钮玻璃模糊背景开关
    val playerGlassControls = false

    // ⚡ 动态封面（Apple Music Canvas）：开关开启时按 歌名+歌手(+专辑) 在线检索动态视频封面。
    //    本地封面方案始终优先 —— 未开启 / 未命中 / 加载失败都保持现有静态封面；
    //    命中后由封面槽交叉淡入循环静音播放（跟随播放/暂停），检索结果带 24h 进程内缓存。
    var canvasArtwork by remember(currentSong?.id) { mutableStateOf<CanvasArtwork?>(null) }
    // ⚡ 封面景深：状态由 CoverDepthStateHolder 统一调度（与动态封面互斥），这里只取当前结果
    val onDeviceAiEntry = rememberOnDeviceAi()
    val coverDepthHolder = onDeviceAiEntry.coverDepthStateHolder()
    val coverDepthFrame by coverDepthHolder.depth.collectAsStateWithLifecycle()
    // 当前歌曲是否已有完成的人声分离（进度条右侧快捷混音入口 / 混音面板）
    val separationJobs by onDeviceAiEntry.separationJobStore().jobs.collectAsStateWithLifecycle()
    val aiFeaturesEnabled by onDeviceAiEntry.onDeviceAiPreferences().aiFeaturesEnabled
        .collectAsStateWithLifecycle(
            initialValue = com.theveloper.pixelplay.data.ai.ondevice.OnDeviceAiFeatureGate.enabled
        )
    val stemMixJobForSong = remember(separationJobs, currentSong?.id, aiFeaturesEnabled) {
        if (!aiFeaturesEnabled) {
            null
        } else {
            currentSong?.id?.let { songId ->
                separationJobs.firstOrNull { it.songId == songId && it.isCompleted }
            }
        }
    }
    // 端侧 AI 总开关关闭时：正在播放混音流的歌切回原始音频
    LaunchedEffect(aiFeaturesEnabled, currentSong?.id) {
        if (!aiFeaturesEnabled) {
            currentSong?.let { playerViewModel.switchToOriginalIfStemMix(it) }
        }
    }
    var showStemMixerJobId by remember(currentSong?.id) { mutableStateOf<String?>(null) }
    // 分离刚完成 / 切到已分离的歌：让正在播放的这首歌原地切到混音流（音量滑杆才能直接生效）
    LaunchedEffect(stemMixJobForSong?.id, currentSong?.id) {
        val job = stemMixJobForSong
        val song = currentSong
        if (job != null && song != null) {
            playerViewModel.switchToStemMixIfNeeded(song)
        }
    }
    DisposableEffect(coverDepthHolder) {
        coverDepthHolder.onPlayerVisible(true)
        onDispose { coverDepthHolder.onPlayerVisible(false) }
    }
    LaunchedEffect(coverDepthHolder, currentSong?.id, currentSong?.albumArtUriString, currentSong?.dateModified) {
        coverDepthHolder.bind(currentSong?.id, currentSong?.albumArtUriString, currentSong?.dateModified ?: 0L)
    }
    LaunchedEffect(currentSong?.id, appleCanvasEnabled) {
        canvasArtwork = null
        val target = currentSong
        if (target == null || !appleCanvasEnabled) {
            coverDepthHolder.onCanvasLookup(CanvasLookup.DISABLED)
            return@LaunchedEffect
        }
        // 先告诉景深那边「动态封面在查」，让它等结果，免得算完又命中动态封面白算
        coverDepthHolder.onCanvasLookup(CanvasLookup.PENDING)
        val found = AppleMusicCanvasProvider.getBySongArtist(
            song = target.title,
            artist = target.displayArtist,
            album = target.album
        )
        canvasArtwork = found
        coverDepthHolder.onCanvasLookup(if (found != null) CanvasLookup.HIT else CanvasLookup.MISS)
    }
    // ⚡ 歌词界面按钮 / 文字强制黑白开关
    val lyricsMonoContentColors by playerViewModel.lyricsMonoContentColors.collectAsStateWithLifecycle()
    val albumArtQuality = fullPlayerSlice.albumArtQuality
    // Tablet player layout preference
    val tabletPlayerLayout by playerViewModel.tabletPlayerLayout.collectAsStateWithLifecycle()
    // ⚡ 车机模式：开启后播放器强制平行布局（左播放器 / 右歌词）
    val isCarModeEnabled by playerViewModel.carModeEnabled.collectAsStateWithLifecycle()
    // ⚡ 播放器样式（经典 / Expressive）：Expressive 移植自 Rhythm 的 expressive player
    val playerStyle by playerViewModel.playerStyle.collectAsStateWithLifecycle()
    val playerAccentBackground by playerViewModel.playerAccentBackground.collectAsStateWithLifecycle()
    val playerMergeControls by playerViewModel.playerMergeControls.collectAsStateWithLifecycle()
    // ⚡ Expressive 图形库：封面 / 控制按钮形状（设置页可选，默认 Rhythm 同款）
    val expressivePlayerArtShapeId by playerViewModel.expressivePlayerArtShape.collectAsStateWithLifecycle()
    val expressivePlayerControlsShapeId by playerViewModel.expressivePlayerControlsShape.collectAsStateWithLifecycle()
    val expressivePlayerArtShape = remember(expressivePlayerArtShapeId) {
        ExpressiveShapes.shapeFor(expressivePlayerArtShapeId, ExpressiveShapes.DEFAULT_PLAYER_ART)
    }
    val expressivePlayerControlsShape = remember(expressivePlayerControlsShapeId) {
        ExpressiveShapes.shapeFor(expressivePlayerControlsShapeId, ExpressiveShapes.DEFAULT_PLAYER_CONTROLS)
    }
    // ⚡ 倍速状态：Expressive 布局与平行布局左侧栏需要和经典控制栏一样显示倍速按钮
    val playbackSpeed by playerViewModel.playbackSpeed.collectAsStateWithLifecycle()
    val showPlaybackSpeedButton by playerViewModel.showPlaybackSpeedButton.collectAsStateWithLifecycle()
    val pitchFollowSpeed by playerViewModel.pitchFollowSpeed.collectAsStateWithLifecycle()
    // ⚡ 独立变调：变速/变调分离，倍速弹窗里单独调节（联动开关开启时跟随倍速）
    val playbackPitch by playerViewModel.playbackPitch.collectAsStateWithLifecycle()
    // ⚡ 经典大播放胶囊圆角（半高百分比，100 = 完整胶囊）+ 无色块扩展两项
    val classicPlayCornerPercent by playerViewModel.classicPlayButtonCornerPercent.collectAsStateWithLifecycle()
    val flatPlayButtonBackground by playerViewModel.flatPlayButtonBackground.collectAsStateWithLifecycle()
    val flatFunctionRowIconOnly by playerViewModel.flatFunctionRowIconOnly.collectAsStateWithLifecycle()
    // ⚡ 自定义播放进度条：轨道样式 / 滑块样式 / 播放时滑块旋转（对齐 Rhythm）
    val progressStyleRaw by playerViewModel.playerProgressStyle.collectAsStateWithLifecycle()
    val progressThumbStyleRaw by playerViewModel.playerProgressThumbStyle.collectAsStateWithLifecycle()
    val progressThumbRotate by playerViewModel.playerProgressThumbRotate.collectAsStateWithLifecycle()
    // ⚡ WAVEFORM 进度条的真实波形（从歌曲音频提取的桶峰值）：
    //   在线音源边播边累积，本地文件整轨提前分析；未分析到的段落由 UI 回退到合成波形。
    val waveformPeaks by playerViewModel.waveformPeaks.collectAsStateWithLifecycle()
    val gradientEdgeColor by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.primaryContainer,
        animationSpec = tween(durationMillis = 400),
        label = "MetadataGradientEdgeColor"
    )
    val playbackAudioMetadata = fullPlayerSlice.audioMetadata
    val showPlayerFileInfo = fullPlayerSlice.showPlayerFileInfo
    val immersiveLyricsEnabled = fullPlayerSlice.immersiveLyricsEnabled
    val immersiveLyricsTimeout = fullPlayerSlice.immersiveLyricsTimeout
    val isImmersiveTemporarilyDisabled = fullPlayerSlice.isImmersiveTemporarilyDisabled
    val isRemotePlaybackActive = fullPlayerSlice.isRemotePlaybackActive
    val selectedRouteName = fullPlayerSlice.selectedRouteName
    val isBluetoothEnabled = fullPlayerSlice.isBluetoothEnabled
    val bluetoothName = fullPlayerSlice.bluetoothName
    val approximateAudioOutput = rememberApproximateAudioOutput()
    val navigationBarBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val queueGestureBottomExclusion = maxOf(20.dp, navigationBarBottomInset + 8.dp)
    val queueGestureBottomExclusionPx = with(LocalDensity.current) {
        queueGestureBottomExclusion.toPx()
    }

    // AutoEQ device suggestion (port from Rhythm)
    val autoEqViewModel: AutoEqViewModel = hiltViewModel()
    // 音频书签（上游 Audio Bookmarks 移植）
    val bookmarksViewModel: com.theveloper.pixelplay.presentation.viewmodel.AudioBookmarksViewModel = hiltViewModel()
    val audioBookmarks by bookmarksViewModel.allBookmarks.collectAsStateWithLifecycle()
    val bookmarkScope = rememberCoroutineScope()
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showSpectrumVisualizer by remember { mutableStateOf(false) }
    var bookmarkDraft by rememberSaveable { mutableStateOf<BookmarkDraft?>(null) }
    val homePinsViewModel: com.theveloper.pixelplay.presentation.viewmodel.HomePinsViewModel = hiltViewModel()
    val pinnedSongIds by homePinsViewModel.pinnedSongIds.collectAsStateWithLifecycle()
    val equalizerEnabled by autoEqViewModel.equalizerEnabled.collectAsStateWithLifecycle()
    var showAutoEQSuggestion by remember { mutableStateOf(false) }
    var showDeviceConfigFromSuggestion by remember { mutableStateOf(false) }
    var detectedDevice by remember { mutableStateOf<UserAudioDevice?>(null) }

    // Device detection and AutoEQ suggestion
    LaunchedEffect(bluetoothName) {
        val name = bluetoothName
        if (!name.isNullOrBlank()) {
            val matchedDevice = autoEqViewModel.findMatchingUserDevice(name)
            val activeDevice = autoEqViewModel.getActiveAudioDevice()

            if (matchedDevice != null && autoEqViewModel.shouldShowAutoEQSuggestion(matchedDevice.id)) {
                // Show popup only if:
                // 1. Device has NO preset configured (needs configuration), OR
                // 2. Device has preset but is NOT currently active (needs to be applied)
                val isAlreadyActive = activeDevice?.id == matchedDevice.id &&
                    matchedDevice.autoEQProfileName != null
                if (!isAlreadyActive) {
                    detectedDevice = matchedDevice
                    showAutoEQSuggestion = true
                }
            }
        }
    }

    var showFetchLyricsDialog by remember { mutableStateOf(false) }
    var totalDrag by remember { mutableStateOf(0f) }

    val context = LocalContext.current
    val fileImportScope = rememberCoroutineScope()
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri: Uri? ->
            uri?.let {
                fileImportScope.launch {
                    try {
                        val validation = validateLyricsImport(context, it)
                        val validatedImport: ValidatedLyricsImport = when (validation) {
                            is LyricsImportValidationResult.Valid -> validation.value
                            is LyricsImportValidationResult.Invalid -> {
                                playerViewModel.sendToast(
                                    LyricsImportSecurity.messageFor(validation.reason)
                                )
                                return@launch
                            }
                        }

                        val currentSongId = currentSong?.id?.toLongOrNull()
                        if (currentSongId == null) {
                            playerViewModel.sendToast("No song selected for lyrics import.")
                            return@launch
                        }

                        playerViewModel.importLyricsFromFile(currentSongId, validatedImport)
                        showFetchLyricsDialog = false
                        showLyricsSheet = true
                    } catch (e: Exception) {
                        Timber.e(e, "Error reading imported lyrics file")
                        playerViewModel.sendToast("Error reading file.")
                    }
                }
            }
        }
    )

    // 字体文件选择器 — 用于导入自定义字体
    val fontFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri: Uri? ->
            uri?.let {
                fileImportScope.launch {
                    try {
                        val contentResolver = context.contentResolver
                        val fileName = run {
                            val projection = arrayOf(android.provider.OpenableColumns.DISPLAY_NAME)
                            val cursor = contentResolver.query(it, projection, null, null, null)
                            cursor?.use { c ->
                                val nameIndex = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                c.moveToFirst()
                                c.getString(nameIndex)
                            } ?: "custom_font.ttf"
                        }

                        if (!fileName.endsWith(".ttf", true) && !fileName.endsWith(".otf", true)) {
                            playerViewModel.sendToast(AppLocaleManager.getString(R.string.ui_select_a_ttf_or_otf_font_file))
                            return@launch
                        }

                        // 确保字体目录存在
                        val fontsDir = java.io.File(context.filesDir, "fonts")
                        if (!fontsDir.exists()) fontsDir.mkdirs()

                        // 复制文件到应用内部存储
                        val destFile = java.io.File(fontsDir, fileName)
                        context.contentResolver.openInputStream(it)?.use { input ->
                            destFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }

                        // 设置为当前歌词字体
                        playerViewModel.setLyricsFontFamily("CUSTOM:$fileName")
                        playerViewModel.sendToast(AppLocaleManager.getString(R.string.ui_font_imported))
                    } catch (e: Exception) {
                        Timber.e(e, "Error importing font file")
                        playerViewModel.sendToast(AppLocaleManager.getString(R.string.ui_could_not_import_font))
                    }
                }
            }
        }
    )

    // totalDurationValue is derived from stablePlayerState, so it's fine.
    // OPTIMIZATION: Use passed provider instead of collecting flow
    val totalDurationValue = totalDurationProvider()

    // ⚡ 直接读取 MaterialTheme 颜色，不再使用 animateColorAsState。
    //   SheetThemeState 已在 lerpColorScheme 中做切歌过渡动画（300ms lerp），
    //   此处再套一层 animateColorAsState(400ms) 会导致双重插值——
    //   每个 ColorScheme 变化触发 9 个动画同时启动，每帧 9×400ms 插值 = 严重卡顿。
    //   移除后切歌颜色过渡仍平滑（由 SheetThemeState 驱动），且大幅减少 recomposition。
    // ⚡ 按钮 / 文字强制黑白（默认关闭；关闭时与原行为完全一致）。
    //    取色跟随主题明暗：暗色主题 → 白；亮色主题 → 黑；accent 填充按钮同样变黑白，内容取反色。
    val monoPlayerContent by playerViewModel.playerMonoContentColors.collectAsStateWithLifecycle()
    val isDarkPlayerSurface = LocalMaterialTheme.current.surface.luminance() < 0.5f
    val monoPlayerColor = if (isDarkPlayerSurface) Color.White else Color.Black
    val monoPlayerInverseColor = if (isDarkPlayerSurface) Color.Black else Color.White
    // ⚡ 沉浸式封面：播放时展开（清晰封面铺满上半屏 + 下方主题色 + 中间模糊过渡），
    //    暂停时平滑收回普通封面显示（650ms 缓动，展开/收回共用同一进度）。
    //    下半区为 primaryContainer —— 前景用主题角色色（onPrimaryContainer 标准配对）。
    val isImmersiveCover = playerThemePreference == ThemePreference.IMMERSIVE
    // ⚡ 暂停是否缩回封面：可关闭，关闭后暂停仍保持沉浸封面（只停止律动）
    val immersivePauseShrinkToCover by playerViewModel.immersivePauseShrinkToCover.collectAsStateWithLifecycle()
    val immersiveActive = isImmersiveCover &&
        (fullPlayerStableState.isPlaying || !immersivePauseShrinkToCover)
    val immersiveFraction by animateFloatAsState(
        targetValue = if (immersiveActive) 1f else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "immersiveFraction"
    )
    // ⚡ 沉浸清晰层预热：与 ImmersiveCoverBackdrop 的清晰层完全同一 ImageRequest
    //    （同 model + 同 size 1024 → 同 Coil 内存缓存键）。切歌时就预解码，
    //    展开动画首帧直接命中缓存，消除「放大到一半全屏图才出现」的空档。
    LaunchedEffect(song?.albumArtUriString) {
        val artUri = song?.albumArtUriString?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        runCatching {
            context.imageLoader.enqueue(
                ImageRequest.Builder(context).data(artUri).size(1024).build()
            )
        }
    }
    // ⚡ 封面在窗口中的位置：沉浸清晰层从该矩形缩放展开，收起时回到这里
    var albumCoverBoundsInWindow by remember { mutableStateOf<Rect?>(null) }
    val playerOnBaseColor =
        if (monoPlayerContent) monoPlayerColor else LocalMaterialTheme.current.onPrimaryContainer
    val playerAccentColor =
        if (monoPlayerContent) monoPlayerColor else LocalMaterialTheme.current.primary
    val playerOnAccentColor =
        if (monoPlayerContent) monoPlayerInverseColor else LocalMaterialTheme.current.onPrimary

    // ⚡ 无色块样式（用户可选）：上一曲/播放/下一曲渲染为纯图标，
    //   不带色块背景（容器透明、图标统一用背景色），对齐设置里的开关
    val transportFlatStyle by playerViewModel.transportControlsFlatStyle.collectAsStateWithLifecycle()

    val transportPlayPauseColors = if (transportFlatStyle) {
        TransportButtonColors(container = Color.Transparent, content = playerOnBaseColor)
    } else {
        TransportButtonColors(
            container = LocalMaterialTheme.current.tertiaryFixedDim,
            content = LocalMaterialTheme.current.onTertiaryFixed
        )
    }
    val transportSkipColors = if (transportFlatStyle) {
        TransportButtonColors(container = Color.Transparent, content = playerOnBaseColor)
    } else {
        TransportButtonColors(
            container = LocalMaterialTheme.current.secondaryFixedDim,
            content = LocalMaterialTheme.current.onSecondaryFixed
        )
    }
    val transportSkipButtonColors = if (transportFlatStyle) {
        TransportButtonColors(container = Color.Transparent, content = playerOnBaseColor)
    } else {
        TransportButtonColors(
            container = playerAccentColor,
            content = playerOnAccentColor
        )
    }
    val progressActiveColor = playerOnBaseColor

    val placeholderColor = playerOnBaseColor.copy(alpha = 0.1f)
    val placeholderOnColor = playerOnBaseColor.copy(alpha = 0.2f)

    // ⚡ Optimization: Consolidate color animations at top level
    // These animations were duplicated in BottomToggleRow
    val surfaceContainerLowest by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.surfaceContainerLowest,
        animationSpec = tween(durationMillis = 400),
        label = "SurfaceContainerLowest"
    )
    val onSurface by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.onSurface,
        animationSpec = tween(durationMillis = 400),
        label = "OnSurface"
    )
    val primaryFixed by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.primaryFixed,
        animationSpec = tween(durationMillis = 400),
        label = "PrimaryFixed"
    )
    val onPrimaryFixed by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.onPrimaryFixed,
        animationSpec = tween(durationMillis = 400),
        label = "OnPrimaryFixed"
    )
    val secondaryFixed by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.secondaryFixed,
        animationSpec = tween(durationMillis = 400),
        label = "SecondaryFixed"
    )
    val onSecondaryFixed by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.onSecondaryFixed,
        animationSpec = tween(durationMillis = 400),
        label = "OnSecondaryFixed"
    )
    val tertiaryFixed by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.tertiaryFixed,
        animationSpec = tween(durationMillis = 400),
        label = "TertiaryFixed"
    )
    val onTertiaryFixed by androidx.compose.animation.animateColorAsState(
        targetValue = LocalMaterialTheme.current.onTertiaryFixed,
        animationSpec = tween(durationMillis = 400),
        label = "OnTertiaryFixed"
    )

    // 与主页一致的可靠横屏判断：监听 View 全局布局（旋转/分屏时 View 尺寸必然变化，OnGlobalLayout 必然回调）

    // Lógica para el botón de Lyrics en el reproductor expandido
    val isLandscape = rememberWindowIsLandscape()
    val latestShowLyricsSheet by rememberUpdatedState(showLyricsSheet)
    val onLyricsClick = remember {{ showLyricsSheet = true }}

    // 评论按钮：网易云歌曲打开 CommentSheet，B 站源歌曲打开 BilibiliCommentSheet（入口完全一致）
    val commentTargetSongRef = rememberUpdatedState(song)
    val onCommentClick = remember {
        {
            val targetSong = commentTargetSongRef.value
            if (resolveCommentSongId(targetSong).isNotBlank()) {
                showCommentSheet = true
            } else if (!targetSong.resolveBilibiliBvid().isNullOrBlank()) {
                bilibiliCommentBvid = targetSong.resolveBilibiliBvid().orEmpty()
                showBilibiliCommentSheet = true
            }
        }
    }

    if (showFetchLyricsDialog) {
        MaterialTheme(
            colorScheme = LocalMaterialTheme.current,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes
        ) {
            FetchLyricsDialog(
                uiState = lyricsSearchUiState,
                currentSong = song, // Use 'song' which is derived from args/retained
                onConfirm = { forcePick ->
                    // El usuario confirma, iniciamos la búsqueda
                    playerViewModel.fetchLyricsForCurrentSong(forcePick)
                },
                onPickResult = { result ->
                    playerViewModel.acceptLyricsSearchResultForCurrentSong(result)
                },
                onManualSearch = { title, artist ->
                    playerViewModel.searchLyricsManually(title, artist)
                },
                onDismiss = {
                    // El usuario cancela o cierra el diálogo
                    showFetchLyricsDialog = false
                    playerViewModel.resetLyricsSearchState()
                },
                onImport = {
                    filePickerLauncher.launch(com.theveloper.pixelplay.utils.LyricsImportSecurity.pickerMimeTypes())
                }
            )
        }
    }

    // Observador para reaccionar al resultado de la búsqueda de letras
    LaunchedEffect(lyricsSearchUiState) {
        when (val state = lyricsSearchUiState) {
            is LyricsSearchUiState.Success -> {
                if (showFetchLyricsDialog) {
                    showFetchLyricsDialog = false
                    showLyricsSheet = true
                    playerViewModel.resetLyricsSearchState()
                }
            }
            is LyricsSearchUiState.PickResult -> {
                // 自动显示歌词搜索对话框
                if (!showFetchLyricsDialog) {
                    showFetchLyricsDialog = true
                }
            }
            is LyricsSearchUiState.Error -> {
            }
            is LyricsSearchUiState.NotFound -> {
                // 自动显示歌词搜索对话框（允许手动搜索）
                if (!showFetchLyricsDialog) {
                    showFetchLyricsDialog = true
                }
            }
            else -> Unit
        }
    }

    val latestCurrentPlaybackQueue by rememberUpdatedState(currentPlaybackQueue)
    val latestCurrentQueueSourceName by rememberUpdatedState(currentQueueSourceName)
    val onAlbumSongSelected: (Song, Int) -> Unit = remember {{ newSong, index ->
        playerViewModel.showAndPlaySong(
            song = newSong,
            contextSongs = latestCurrentPlaybackQueue,
            queueName = latestCurrentQueueSourceName,
            indexInQueue = index
        )
    }}

    val onSongMetadataQueueClick = remember {{
        showSongInfoBottomSheet = true
        onShowQueueClicked()
    }}

    val latestSong by rememberUpdatedState(song)
    val latestCurrentSongArtists by rememberUpdatedState(currentSongArtists)
    val latestShowArtistPicker by rememberUpdatedState(showArtistPicker)
    // 多位歌手选择列表：优先用歌曲自带的 artists（含真实歌手 ID，漫游/在线/收藏歌曲都能用），
    // 其次用数据库 song_artist_cross_ref 关联（本地媒体），
    // 最后从 displayArtist 按分隔符拆分（在线歌曲 artists 未填充、本地未拆分入库时，
    // 保证 2 位以上艺人也能弹出选择器，而不是直接跳第一位）。
    val pickerArtists = remember(song.id, song.artists, currentSongArtists, song.displayArtist) {
        val fromSong = song.artists.filter { it.name.isNotBlank() && it.id != 0L }
        when {
            fromSong.size > 1 -> fromSong.map { Artist(id = it.id, name = it.name, songCount = 0) }
            currentSongArtists.size > 1 -> currentSongArtists
            else -> {
                val names = song.displayArtist
                    .split("、", "，", ",", "&", "/")
                    .map { it.trim() }
                    .filter { it.isNotBlank() && it.length <= 32 }
                if (names.size > 1) {
                    names.map { Artist(id = 0L, name = it, songCount = 0) }
                } else {
                    currentSongArtists
                }
            }
        }
    }
    val latestPickerArtists by rememberUpdatedState(pickerArtists)
    val onSongMetadataArtistClick = remember {{
        val resolvedArtistId = latestPickerArtists.firstOrNull { it.id != 0L && it.id != -1L }?.id ?: latestSong.artistId
        if (latestPickerArtists.size > 1) {
            showArtistPicker = true
        } else {
            playerViewModel.triggerArtistNavigationFromPlayer(resolvedArtistId, latestSong.neteaseId)
        }
    }}

    var pendingCarouselIndex by remember { mutableStateOf<Int?>(null) }
    val currentQueueIndex = remember(song.id, currentMediaItemIndex, currentPlaybackQueue) {
        resolveQueueIndex(
            queue = currentPlaybackQueue,
            songId = song.id,
            currentMediaItemIndex = currentMediaItemIndex
        )
    }
    val skipRequests = remember {
        MutableSharedFlow<SkipDirection>(
            extraBufferCapacity = 16
        )
    }
    val latestQueue by rememberUpdatedState(currentPlaybackQueue)
    val latestSongId by rememberUpdatedState(song.id)
    val latestCurrentQueueIndex by rememberUpdatedState(currentQueueIndex)
    val latestRepeatMode by rememberUpdatedState(repeatMode)
    val latestIsRemotePlaybackActive by rememberUpdatedState(isRemotePlaybackActive)
    val latestCurrentPositionProvider by rememberUpdatedState(currentPositionProvider)
    val latestOnNext by rememberUpdatedState(onNext)
    val latestOnPrevious by rememberUpdatedState(onPrevious)

    LaunchedEffect(currentQueueIndex, pendingCarouselIndex) {
        if (pendingCarouselIndex == currentQueueIndex) {
            pendingCarouselIndex = null
        }
    }

    LaunchedEffect(pendingCarouselIndex, currentQueueIndex) {
        val targetIndex = pendingCarouselIndex ?: return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        if (pendingCarouselIndex == targetIndex && currentQueueIndex != targetIndex) {
            pendingCarouselIndex = null
        }
    }

    LaunchedEffect(skipRequests) {
        skipRequests.collect { direction ->
            when (direction) {
                SkipDirection.NEXT -> latestOnNext()
                SkipDirection.PREVIOUS -> latestOnPrevious()
            }

            kotlinx.coroutines.delay(SKIP_COMMAND_GUARD_MS)
        }
    }

    val predictSkipCarouselIndex = remember {{ direction: SkipDirection ->
        val queueSnapshot = latestQueue
        val baseIndex = pendingCarouselIndex
            ?: latestCurrentQueueIndex
            ?: queueSnapshot.indexOfFirst { it.id == latestSongId }.takeIf { it >= 0 }

        when (direction) {
            SkipDirection.NEXT -> predictSkipNextCarouselIndex(
                currentIndex = baseIndex,
                queue = queueSnapshot,
                repeatMode = latestRepeatMode,
                isRemotePlaybackActive = latestIsRemotePlaybackActive
            )
            SkipDirection.PREVIOUS -> predictSkipPreviousCarouselIndex(
                currentIndex = baseIndex,
                queue = queueSnapshot,
                currentPositionMs = latestCurrentPositionProvider(),
                repeatMode = latestRepeatMode,
                isRemotePlaybackActive = latestIsRemotePlaybackActive
            )
        }
    }}

    val requestSkip = remember {{ direction: SkipDirection ->
        val predictedTargetIndex = predictSkipCarouselIndex(direction)
        if (skipRequests.tryEmit(direction) && predictedTargetIndex != null) {
            pendingCarouselIndex = predictedTargetIndex
        }
    }}

    val onNextWithOptimisticCarousel = remember {{ requestSkip(SkipDirection.NEXT); Unit }}

    val onPreviousWithOptimisticCarousel = remember {{ requestSkip(SkipDirection.PREVIOUS); Unit }}

    val albumCoverSection: @Composable (Modifier) -> Unit = { modifier ->
        // ⚡ 播放器封面只用默认轮播：精选轮播卡片样式只保留在主页顶部卡片
        //    （外观设置里「封面样式」也不再提供精选轮播选项）。
        FullPlayerAlbumCoverSection(
            song = song,
            currentPlaybackQueue = currentPlaybackQueue,
            currentMediaItemIndex = currentQueueIndex ?: currentMediaItemIndex,
            carouselStyle = carouselStyle,
            // ⚡ Expressive 布局的暂停缩放由外层 Rhythm 0.85 统一负责，关闭内层 0.95 叠加
            applyPausedScale = playerStyle != PlayerStyle.EXPRESSIVE,
            // ⚡ 沉浸式封面展开时，普通封面卡片淡出并轻微缩小（收回观感的一部分）
            immersiveCoverDim = immersiveFraction,
            canvasArtwork = canvasArtwork,
            canvasIsPlaying = isPlayingProvider,
            // ⚡ 封面景深：当前封面命中静态封面景深时叠在轮播当前页上（动态封面命中时 holder 会给 null）
            coverDepth = coverDepthFrame,
            loadingTweaks = loadingTweaks,
            isSheetDragGestureActive = isSheetDragGestureActive,
            expansionFractionProvider = expansionFractionProvider,
            currentSheetState = currentSheetState,
            isPlayingProvider = isPlayingProvider,
            playWhenReadyProvider = playWhenReadyProvider,
            placeholderColor = placeholderColor,
            placeholderOnColor = placeholderOnColor,
            albumArtQuality = albumArtQuality,
            requestedScrollIndex = pendingCarouselIndex,
            onSongSelected = onAlbumSongSelected,
            onAlbumClick = { albumSong ->
                playerViewModel.triggerAlbumNavigationFromPlayer(albumSong)
            },
            onCoverBoundsChanged = { rect ->
                if (rect != albumCoverBoundsInWindow) albumCoverBoundsInWindow = rect
            },
            modifier = modifier
        )
    }

    val playerProgressSection: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            // ⚡ 智能过渡：交叉混音期间在进度条上方显示实时进度（仅 mixing 时出现，
            //    纵向 expand/shrink 占位，出现/消失不会造成突跳）
            FullPlayerTransitionBar(
                stateFlow = playerViewModel.transitionMixState,
                onBaseColor = playerOnBaseColor
            )
            if (isRadioPlayback) {
                // 广播电台为实时流：无可拖动进度，显示热门电台推荐（可快速切换）
                RadioRecommendationSection(
                    currentSongId = song.id,
                    onBaseColor = playerOnBaseColor,
                    baseColor = LocalMaterialTheme.current.primaryContainer,
                    isLandscape = isLandscape,
                    onStationClick = { station ->
                        playerViewModel.playUrl(
                            url = station.streamUrl,
                            title = station.name,
                            artist = station.country.orEmpty().ifBlank { "Radio" },
                            cover = station.favicon.orEmpty(),
                            songId = com.theveloper.pixelplay.data.radio.RadioStationMedia.mediaId(station.uuid)
                        )
                    }
                )
            } else {
                FullPlayerProgressSection(
                    song = song,
                    playbackMetadataMediaId = playbackAudioMetadata.mediaId,
                    playbackMetadataMimeType = playbackAudioMetadata.mimeType,
                    playbackMetadataBitrate = playbackAudioMetadata.bitrate,
                    playbackMetadataSampleRate = playbackAudioMetadata.sampleRate,
                    playbackMetadataBitDepth = playbackAudioMetadata.bitDepth,
                    playbackMetadataDisplayLabel = playbackAudioMetadata.displayLabel,
                    currentPositionProvider = currentPositionProvider,
                    totalDurationValue = totalDurationValue,
                    showPlayerFileInfo = showPlayerFileInfo,
                    onSeek = onSeek,
                    expansionFractionProvider = expansionFractionProvider,
                    isPlayingProvider = isPlayingProvider,
                    currentSheetState = currentSheetState,
                    progressActiveColor = progressActiveColor,
                    playerOnBaseColor = playerOnBaseColor,
                    allowRealtimeUpdates = allowRealtimeUpdates,
                    isSheetDragGestureActive = isSheetDragGestureActive,
                    loadingTweaks = loadingTweaks,
                    progressStyle = PlayerProgressStyle.fromStorage(progressStyleRaw),
                    progressThumbStyle = PlayerThumbStyle.fromStorage(progressThumbStyleRaw),
                    rotateThumbWhenPlaying = progressThumbRotate,
                    waveformPeaks = waveformPeaks,
                    stemMixJobId = stemMixJobForSong?.id,
                    onOpenStemMixer = { jobId -> showStemMixerJobId = jobId }
                )
            }
        }
    }

    // ⚡ 一起听：播放器内展示「我 + 一起听对象」的头像，点按查看完整成员列表
    val listenTogetherState by playerViewModel.listenTogetherCoordinator.state
        .collectAsStateWithLifecycle()
    var showListenTogetherMembers by remember { mutableStateOf(false) }
    var showListenTogetherFriendPicker by remember { mutableStateOf(false) }
    val listenTogetherBadge: (@Composable () -> Unit)? = if (listenTogetherState.active) {
        {
            // ⚡ 取色：使用封面派生的配色方案（LocalMaterialTheme = 专辑取色），
            //    与播放器其它元素同源；此前用 App 主题的灰色 surface，和播放器完全脱节
            val albumScheme = LocalMaterialTheme.current
            ListenTogetherAvatarRow(
                state = listenTogetherState,
                onClick = { showListenTogetherMembers = true },
                containerColor = albumScheme.secondaryContainer.copy(alpha = 0.72f),
                contentColor = albumScheme.onSecondaryContainer
            )
        }
    } else {
        null
    }
    if (showListenTogetherMembers && listenTogetherState.active) {
        ListenTogetherMembersDialog(
            state = listenTogetherState,
            onDismiss = { showListenTogetherMembers = false },
            onLeave = {
                showListenTogetherMembers = false
                playerViewModel.listenTogetherCoordinator.leaveRoom()
            },
            // ⚡ 快速邀请好友：关掉成员弹窗直接打开网易云好友选人面板（面板内含一键邀请全部好友）
            onInviteFriends = {
                showListenTogetherMembers = false
                showListenTogetherFriendPicker = true
            }
        )
    }
    if (showListenTogetherFriendPicker) {
        FriendPickerSheet(
            inviteTextProvider = { playerViewModel.listenTogetherCoordinator.inviteText() },
            onDismiss = { showListenTogetherFriendPicker = false }
        )
    }
    // ⚡ 人声 / 伴奏音量面板：播放由播放器控制（已分离的歌曲播放的是实时混音流），面板只调两路音量
    val stemMixerJobId = showStemMixerJobId
    if (stemMixerJobId != null) {
        val mixJob = separationJobs.firstOrNull { it.id == stemMixerJobId && it.isCompleted }
        if (mixJob != null) {
            com.theveloper.pixelplay.presentation.ai.StemMixerSheet(
                jobId = mixJob.id,
                title = mixJob.title,
                artist = mixJob.artist,
                coverUri = mixJob.albumArtUri,
                onDismiss = { showStemMixerJobId = null }
            )
        }
    }

    val controlsSection: @Composable () -> Unit = {
        val downloads by playerViewModel.downloads.collectAsStateWithLifecycle()
        val playbackSpeed by playerViewModel.playbackSpeed.collectAsStateWithLifecycle()
        val showPlaybackSpeedButton by playerViewModel.showPlaybackSpeedButton.collectAsStateWithLifecycle()
        val pitchFollowSpeed by playerViewModel.pitchFollowSpeed.collectAsStateWithLifecycle()
        val downloadInfo = remember(currentSong?.id, downloads) {
            currentSong?.let { song -> downloads.find { it.songId == song.id } }
        }
        val isOnlineSong = currentSong?.let { playerViewModel.isOnlineSong(it) } == true
        FullPlayerControlsSection(
            loadingTweaks = loadingTweaks,
            isSheetDragGestureActive = isSheetDragGestureActive,
            expansionFractionProvider = expansionFractionProvider,
            currentSheetState = currentSheetState,
            placeholderColor = placeholderColor,
            placeholderOnColor = placeholderOnColor,
            isPlayingProvider = isPlayingProvider,
            onPrevious = onPreviousWithOptimisticCarousel,
            onPlayPause = onPlayPause,
            onNext = onNextWithOptimisticCarousel,
            transportPlayPauseColors = transportPlayPauseColors,
            transportSkipColors = transportSkipButtonColors,
            transportFlatStyle = transportFlatStyle,
            playerGlassControls = playerGlassControls,
            isShuffleEnabledProvider = isShuffleEnabledProvider,
            shuffleTransitionInProgress = shuffleTransitionInProgress,
            repeatModeProvider = repeatModeProvider,
            isFavoriteProvider = isFavoriteProvider,
            onShuffleToggle = onShuffleToggle,
            onRepeatToggle = onRepeatToggle,
            onFavoriteToggle = onFavoriteToggle,
            isOnlineSong = isOnlineSong,
            onDownloadClick = onDownloadClick,
            downloadProgress = downloadInfo?.progress,
            isDownloadComplete = downloadInfo?.isComplete == true,
            isDownloadFailed = downloadInfo?.isFailed == true,
            isRadioPlayback = isRadioPlayback,
            surfaceContainerLowest = surfaceContainerLowest,
            onSurface = onSurface,
            primaryFixed = primaryFixed,
            onPrimaryFixed = onPrimaryFixed,
            secondaryFixed = secondaryFixed,
            onSecondaryFixed = onSecondaryFixed,
            tertiaryFixed = tertiaryFixed,
            onTertiaryFixed = onTertiaryFixed,
            playbackSpeed = playbackSpeed,
            onSpeedToggle = onSpeedToggle,
            onSpeedSet = onSpeedSet,
            showSpeedButton = showPlaybackSpeedButton,
            pitchFollowSpeed = pitchFollowSpeed,
            onPitchFollowSpeedToggle = playerViewModel::setPitchFollowSpeed,
            // ⚡ 独立变调：变速/变调分离（联动开启时音调跟随倍速，滑杆禁用）
            playbackPitch = playbackPitch,
            onPitchSet = playerViewModel::setPlaybackPitch,
        )
    }

    val portraitSongMetadataSection: @Composable () -> Unit = {
        FullPlayerSongMetadataSection(
            song = song,
            currentSongArtists = currentSongArtists,
            loadingTweaks = loadingTweaks,
            isSheetDragGestureActive = isSheetDragGestureActive,
            expansionFractionProvider = expansionFractionProvider,
            currentSheetState = currentSheetState,
            currentQueueSourceName = currentQueueSourceName,
            placeholderColor = placeholderColor,
            placeholderOnColor = placeholderOnColor,
            isLandscape = false,
            isRadioPlayback = isRadioPlayback,
            onLyricsClick = onLyricsClick,
            onCommentClick = onCommentClick,
            // ⚡ 与 Expressive 样式一致：省略号打开同一个歌曲操作菜单（PlayerMoreSheet），
            //   不再直接弹出歌曲信息卡片（信息卡片现在是菜单里的其中一项）
            onShowSongInfo = { showPlayerMoreSheet = true },
            playerOnBaseColor = playerOnBaseColor,
            playerViewModel = playerViewModel,
            gradientEdgeColor = gradientEdgeColor,
            chipColor = playerOnAccentColor.copy(alpha = 0.8f),
            chipContentColor = playerAccentColor,
            onQueueClick = onSongMetadataQueueClick,
            onArtistClick = onSongMetadataArtistClick,
            isPlayingProvider = isPlayingProvider
        )
    }

    val landscapeSongMetadataSection: @Composable () -> Unit = {
        FullPlayerSongMetadataSection(
            song = song,
            currentSongArtists = currentSongArtists,
            loadingTweaks = loadingTweaks,
            isSheetDragGestureActive = isSheetDragGestureActive,
            expansionFractionProvider = expansionFractionProvider,
            currentSheetState = currentSheetState,
            currentQueueSourceName = currentQueueSourceName,
            placeholderColor = placeholderColor,
            placeholderOnColor = placeholderOnColor,
            isLandscape = true,
            isRadioPlayback = isRadioPlayback,
            onLyricsClick = onLyricsClick,
            onCommentClick = onCommentClick,
            // ⚡ 与 Expressive 样式一致：省略号打开同一个歌曲操作菜单（PlayerMoreSheet），
            //   不再直接弹出歌曲信息卡片（信息卡片现在是菜单里的其中一项）
            onShowSongInfo = { showPlayerMoreSheet = true },
            playerOnBaseColor = playerOnBaseColor,
            playerViewModel = playerViewModel,
            gradientEdgeColor = gradientEdgeColor,
            chipColor = playerOnAccentColor.copy(alpha = 0.8f),
            chipContentColor = playerAccentColor,
            onQueueClick = onSongMetadataQueueClick,
            onArtistClick = onSongMetadataArtistClick,
            isPlayingProvider = isPlayingProvider
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        modifier = Modifier.pointerInput(currentSheetState, queueGestureBottomExclusionPx, isRadioPlayback) {
            val queueDragActivationThresholdPx = 4.dp.toPx()
            val quickFlickVelocityThreshold = -520f

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // Check condition AFTER the down event occurs
                val isFullyExpanded = currentSheetState == PlayerSheetState.EXPANDED && expansionFractionProvider() >= 0.99f

                if (!isFullyExpanded || isRadioPlayback) {
                    // 广播电台为实时流，没有播放列表：上滑不进入队列
                    return@awaitEachGesture
                }

                val bottomGestureBoundaryY =
                    (size.height.toFloat() - queueGestureBottomExclusionPx).coerceAtLeast(0f)
                if (down.position.y >= bottomGestureBoundaryY) {
                    // Let the system Home/back gesture win near the bottom edge.
                    return@awaitEachGesture
                }

                // Proceed with gesture logic
                var dragConsumedByQueue = false
                val velocityTracker = VelocityTracker()
                var totalDrag = 0f
                velocityTracker.addPosition(down.uptimeMillis, down.position)

                drag(down.id) { change ->
                    val dragAmount = change.positionChange().y
                    totalDrag += dragAmount
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val isDraggingUp = totalDrag < -queueDragActivationThresholdPx

                    if (isDraggingUp && !dragConsumedByQueue) {
                        dragConsumedByQueue = true
                        onQueueDragStart()
                    }

                    if (dragConsumedByQueue) {
                        change.consume()
                        onQueueDrag(dragAmount)
                    }
                }

                val velocity = velocityTracker.calculateVelocity().y
                if (dragConsumedByQueue) {
                    onQueueRelease(totalDrag, velocity)
                } else if (
                    totalDrag < -(queueDragActivationThresholdPx * 2f) &&
                    velocity < quickFlickVelocityThreshold
                ) {
                    // Treat short/fast upward flick as queue-open intent.
                    onQueueRelease(totalDrag, velocity)
                }
            }
        },
        topBar = {
            // MD3: TopAppBar 在竖屏时滑入，横屏时向上滑出淡出
            AnimatedVisibility(
                visible = !isLandscape,
                enter = fadeIn(animationSpec = tween(350, easing = FastOutSlowInEasing)) +
                        slideInVertically(
                            initialOffsetY = { -it / 2 },
                            animationSpec = tween(350, easing = FastOutSlowInEasing)
                        ),
                exit = fadeOut(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                       slideOutVertically(
                           targetOffsetY = { -it / 2 },
                           animationSpec = tween(220, easing = FastOutSlowInEasing)
                       )
            ) {
                TopAppBar(
                    modifier = Modifier.graphicsLayer {
                        val fraction = expansionFractionProvider()
                        // TopBar should always fade in smoothly, ignoring delayAll to avoid empty UI
                        val startThreshold = 0f
                        val endThreshold = 1f
                        alpha = ((fraction - startThreshold) / (endThreshold - startThreshold)).coerceIn(0f, 1f)
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = LocalMaterialTheme.current.onPrimaryContainer,
                    ),
                    title = {
                        if (!isCastConnecting) {
                            AnimatedVisibility(visible = (!isRemotePlaybackActive)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // ⚡ 漫游模式下顶栏「播放中」改为「漫游模式」（原歌曲信息旁的漫游标签已移除）
                                    val isRoamingMode by playerViewModel.isRoamingMode
                                        .collectAsStateWithLifecycle(initialValue = false)
                                    val sourceStatus by playerViewModel.playbackSourceStatus
                                        .collectAsStateWithLifecycle()
                                    val statusText = when (sourceStatus.phase) {
                                        com.theveloper.pixelplay.data.playback.SourceResolvePhase.RESOLVING,
                                        com.theveloper.pixelplay.data.playback.SourceResolvePhase.SWITCHED,
                                        com.theveloper.pixelplay.data.playback.SourceResolvePhase.FAILED ->
                                            sourceStatus.message ?: stringResource(R.string.setcat_now_playing)
                                        com.theveloper.pixelplay.data.playback.SourceResolvePhase.IDLE ->
                                            if (isRoamingMode) {
                                                stringResource(R.string.player_roaming_mode_title)
                                            } else {
                                                stringResource(R.string.setcat_now_playing)
                                            }
                                    }
                                    val sourceName = currentQueueSourceName.trim()
                                    val showSource = sourceStatus.phase ==
                                        com.theveloper.pixelplay.data.playback.SourceResolvePhase.IDLE &&
                                        !isRoamingMode &&
                                        sourceName.isNotEmpty() &&
                                        sourceName != "None" &&
                                        sourceName != "Current Context"
                                    val topContentColor = LocalMaterialTheme.current.onPrimaryContainer
                                    PlayingFromHeader(
                                        sourceName = sourceName,
                                        statusText = statusText,
                                        showSource = showSource,
                                        contentColor = topContentColor,
                                        secondaryContentColor = topContentColor.copy(alpha = 0.72f),
                                    )

                                    if (currentSong != null && (currentSong.telegramChatId != null || currentSong.contentUriString.startsWith("telegram:"))) {
                                        Icon(
                                            imageVector = androidx.compose.material.icons.Icons.Rounded.Cloud,
                                            contentDescription = stringResource(R.string.presentation_batch_g_player_cd_cloud_stream),
                                            tint = topContentColor.copy(alpha = 0.6f),
                                            modifier = Modifier.padding(start = 8.dp).size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        Box(
                            modifier = Modifier
                                // Ancho total = 14dp de padding + 42dp del botón
                                .width(56.dp)
                                .height(42.dp),
                            // 2. Alinea el contenido (el botón) al final (derecha) y centrado verticalmente
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            // 3. Tu botón circular original, sin cambios
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(playerOnAccentColor.copy(alpha = 0.7f))
                                    .clickable(onClick = onCollapse),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.rounded_keyboard_arrow_down_24),
                                    contentDescription = stringResource(R.string.presentation_batch_g_player_cd_collapse),
                                    tint = playerAccentColor
                                )
                            }
                        }
                    },
                    actions = {
                        Row(
                            modifier = Modifier
                                .padding(end = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // ⚡ lite（no-gms）没有投屏能力（CastContext 不可用，CastStateHolder
                            //    在 lite 上是空转），而下方的 UnifiedPlayerCastLayer 也按
                            //    GMS 门控不渲染 sheet —— 旧实现只门了 sheet 没门按钮，
                            //    lite 用户点投放 = 完全没反应（真机复现）。lite 下隐藏按钮，
                            //    播放列表按钮顺带补上左侧全圆角。
                            val castEnabled = com.theveloper.pixelplay.BuildConfig.GMS_ENABLED
                            val isBluetoothActive =
                                isBluetoothEnabled && !bluetoothName.isNullOrEmpty() && !isRemotePlaybackActive && !isCastConnecting
                            // Always show a rough current output source (cast / Bluetooth / wired / USB / this phone).
                            val showCastLabel = true
                            val castButtonLabel = when {
                                isCastConnecting -> stringResource(R.string.presentation_batch_g_player_connecting)
                                isRemotePlaybackActive -> selectedRouteName ?: approximateAudioOutput.label
                                isBluetoothActive -> bluetoothName ?: approximateAudioOutput.label
                                else -> approximateAudioOutput.label
                            }
                            val castIconPainter = when {
                                isCastConnecting || isRemotePlaybackActive -> painterResource(R.drawable.rounded_cast_24)
                                isBluetoothActive -> painterResource(R.drawable.rounded_bluetooth_24)
                                else -> painterResource(R.drawable.rounded_mobile_speaker_24)
                            }
                            val castCornersExpanded = 50.dp
                            val castCornersCompact = 6.dp
                            val castTopStart = castCornersExpanded
                            val castTopEnd by animateDpAsState(
                                targetValue = if (showCastLabel) castCornersExpanded else castCornersCompact,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
                            )
                            val castBottomStart = castCornersExpanded
                            val castBottomEnd by animateDpAsState(
                                targetValue = if (showCastLabel) castCornersExpanded else castCornersCompact,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
                            )
                            val castContainerColor = playerOnAccentColor.copy(alpha = 0.7f)
                            if (castEnabled) Box(
                                modifier = Modifier
                                    .height(42.dp)
                                    .align(Alignment.CenterVertically)
                                    .animateContentSize(
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessLow
                                        )
                                    )
                                    .widthIn(
                                        min = 50.dp,
                                        max = if (showCastLabel) 190.dp else 58.dp
                                    )
                                    .clip(
                                        RoundedCornerShape(
                                            topStart = castTopStart.coerceAtLeast(0.dp),
                                            topEnd = castTopEnd.coerceAtLeast(0.dp),
                                            bottomStart = castBottomStart.coerceAtLeast(0.dp),
                                            bottomEnd = castBottomEnd.coerceAtLeast(0.dp)
                                        )
                                    )
                                    .background(castContainerColor)
                                    .clickable { onShowCastClicked() },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Row(
                                    modifier = Modifier
                                        .padding(start = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Start
                                ) {
                                    Icon(
                                        painter = castIconPainter,
                                        contentDescription = when {
                                            isCastConnecting || isRemotePlaybackActive -> stringResource(R.string.presentation_batch_g_player_cd_cast)
                                            isBluetoothActive -> stringResource(R.string.presentation_batch_g_player_cd_bluetooth)
                                            else -> stringResource(R.string.presentation_batch_g_player_cd_local_playback)
                                        },
                                        tint = playerAccentColor
                                    )
                                    AnimatedVisibility(visible = showCastLabel) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Spacer(Modifier.width(8.dp))
                                            AnimatedContent(
                                                targetState = castButtonLabel,
                                                transitionSpec = {
                                                    fadeIn(animationSpec = tween(150)) togetherWith fadeOut(animationSpec = tween(120))
                                                },
                                                label = "castButtonLabel"
                                            ) { label ->
                                                Row(
                                                    modifier = Modifier.padding(end = 16.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = playerAccentColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    AnimatedVisibility(visible = isCastConnecting) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier
                                                                .size(14.dp),
                                                            strokeWidth = 2.dp,
                                                            color = playerAccentColor
                                                        )
                                                    }
                                                    if (isRemotePlaybackActive && !isCastConnecting) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .clip(CircleShape)
                                                                .background(LocalMaterialTheme.current.onTertiaryContainer)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (!castEnabled) {
                                Box(
                                    modifier = Modifier
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(playerOnAccentColor.copy(alpha = 0.7f))
                                        .padding(horizontal = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    ApproximateOutputChip(
                                        output = approximateAudioOutput,
                                        containerColor = Color.Transparent,
                                        contentColor = playerAccentColor,
                                    )
                                }
                            }

                            // Queue Button（广播电台播放时不显示：实时流没有播放列表）
                            if (!isRadioPlayback) {
                                Box(
                                    modifier = Modifier
                                        .size(height = 42.dp, width = 50.dp)
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = 6.dp,
                                                topEnd = 50.dp,
                                                bottomStart = 6.dp,
                                                bottomEnd = 50.dp
                                            )
                                        )
                                        .background(playerOnAccentColor.copy(alpha = 0.7f))
                                        .clickable {
                                            showSongInfoBottomSheet = true
                                            onShowQueueClicked()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.rounded_queue_music_24),
                                        contentDescription = stringResource(R.string.presentation_batch_g_player_cd_queue),
                                        tint = playerAccentColor
                                    )
                                }
                            }
                        }
                    }
                )
            }
        }
    ) { paddingValues ->
        // MD3: 方向变化时先 alpha=0 再淡入新布局，避免双布局同时测量导致错位
        var contentVisible by remember(isLandscape) { mutableStateOf(false) }
        LaunchedEffect(isLandscape) { contentVisible = true }
        val contentAlpha by animateFloatAsState(
            targetValue = if (contentVisible) 1f else 0f,
            animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
            label = "orientationAlpha"
        )
        Box(modifier = Modifier.fillMaxSize()) {
            // ⚡ 不透明底：播放器背景是「自定义背景图 / 绚丽背景」叠加出来的，两者都可能
            //    整帧画不出东西（未选自定义图、歌曲没有封面、绚丽背景着色器在个别驱动上
            //    失败）——播放器面板本身是透明 Surface，少了这一层就会「背景透明 →
            //    直接看到后面的界面」。这里先铺一层专辑主题的最暗面色（**不参与下面那层的
            //    方向切换淡入淡出**，任何时刻都是不透明的），背景缺失时只是少一层装饰。
            // ⚡ 取色背景样式：底色换用封面配色的 primaryContainer（对齐原版
            //    SheetThemeState.playerAreaBackground = miniPlayerScheme.primaryContainer），
            //    随封面配色自动过渡；其余样式保持 surfaceContainerLowest。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (playerBackgroundStyle == BackgroundStyle.PALETTE) {
                            LocalMaterialTheme.current.primaryContainer
                        } else {
                            surfaceContainerLowest
                        }
                    )
            )
            // ⚡ 自定义播放器背景：置于所有播放器内容之下（开关关闭或未选图时不绘制）
            //    背景不参与「播放器不透明度」——该设置只作用于背景之外的所有元素
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = contentAlpha }
            ) {
                CustomPlayerBackground(
                    modifier = Modifier.fillMaxSize(),
                    enabled = customPlayerBackgroundEnabled,
                    uri = customPlayerBackgroundUri,
                    mode = customPlayerBackgroundMode,
                    blurRadius = if (disableBlurAllOver) 0 else customPlayerBackgroundBlurRadius,
                    scrimAlpha = 0.25f
                )
                // 歌词背景那套「封面旋转 + 重模糊」氛围背景，复刻到播放器背景：
                // 仅「绚丽背景」样式时绘制；「取色背景」由下方根底色的 primaryContainer 承担，
                // 「纯色背景」不画（与歌词背景分开控制，默认绚丽）
                if (playerBackgroundStyle == BackgroundStyle.VIBRANT &&
                    !(customPlayerBackgroundEnabled && !customPlayerBackgroundUri.isNullOrBlank())
                ) {
                    song?.albumArtUriString?.let { albumArtUri ->
                        AppleMusicRotatingBackground(
                            albumArtUri = albumArtUri,
                            modifier = Modifier.fillMaxSize(),
                            style = playerBackgroundStyle,
                            // ⚡ 省电：播放器收起后背景帧循环冻结（原来 30fps 常驻）
                            shouldRender = { expansionFractionProvider() > 0.02f },
                            // ⚡ 律动：只有正在播放时才流动；暂停冻结（避免用「音频电平陈旧」误判导致播放中也不流动）
                            shouldAnimate = { fullPlayerStableState.isPlaying }
                        )
                        // ⚡ 遮罩跟随主题：浅色背景叠白色系渐变，与 M3 的深色正文/图标配套；
                        //    不能沿用深色模式的黑色遮罩，否则浅彩背景会变灰、文字角色色也显脏。
                        val isVibrantDark = com.theveloper.pixelplay.ui.theme.LocalPixelPlayDarkTheme.current
                        val vibrantScrim = if (isVibrantDark) Color.Black else Color.White
                        // ⚡ 遮罩只随深/浅色重建：主内容区任何状态变化都会重组这里，
                        //    不能每次重组重建 4 个 Pair + verticalGradient
                        val vibrantScrimBrush = remember(isVibrantDark) {
                            val stops = if (isVibrantDark) {
                                arrayOf(
                                    0.0f to vibrantScrim.copy(alpha = 0.05f),
                                    0.40f to vibrantScrim.copy(alpha = 0.18f),
                                    0.72f to vibrantScrim.copy(alpha = 0.38f),
                                    1.0f to vibrantScrim.copy(alpha = 0.50f)
                                )
                            } else {
                                arrayOf(
                                    0.0f to vibrantScrim.copy(alpha = 0.10f),
                                    0.40f to vibrantScrim.copy(alpha = 0.24f),
                                    0.72f to vibrantScrim.copy(alpha = 0.52f),
                                    1.0f to vibrantScrim.copy(alpha = 0.72f)
                                )
                            }
                            Brush.verticalGradient(colorStops = stops)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(vibrantScrimBrush)
                        )
                    }
                }
                // ⚡ 沉浸式封面（播放中）：清晰封面层铺满上半屏（底部溶解进模糊延伸层）+
                //    下方主题色；暂停时随 immersiveFraction 平滑收回（清晰层收起 + 整体淡出），
                //    露出普通封面卡片 —— 即「播放展开 / 暂停收回」的连续动画。
                //    用户显式选择了自定义背景图时让位。
                if (isImmersiveCover &&
                    !(customPlayerBackgroundEnabled && !customPlayerBackgroundUri.isNullOrBlank()) &&
                    immersiveFraction > 0.01f
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = immersiveFraction }
                    ) {
                        ImmersiveCoverBackdrop(
                            albumArtUri = song?.albumArtUriString,
                            scheme = LocalMaterialTheme.current,
                            modifier = Modifier.fillMaxSize(),
                            contentFraction = immersiveFraction,
                            coverBoundsInWindow = albumCoverBoundsInWindow,
                            // ⚡ 绚丽背景同时开启时：不能再铺不透明主题色底，
                            //    否则沉浸式封面一放大，下面那层流体就被整块盖成「取色背景」。
                            vibrantUnderlay = playerBackgroundStyle == BackgroundStyle.VIBRANT &&
                                !(customPlayerBackgroundEnabled && !customPlayerBackgroundUri.isNullOrBlank()),
                            // ⚡ Expressive 不再做异形轮廓 Morph：真机上过渡依旧卡顿，
                            //    用户明确要求沉浸动画与经典模式**完全一致**（矩形放大）。
                            //    expressiveCoverShapeId 不传 → 走经典 clipToBounds 路径。
                            // ⚡ 动态封面：命中 Canvas 时沉浸清晰层播动态视频而不是静态图。
                            canvasArtwork = canvasArtwork,
                            canvasIsPlaying = { fullPlayerStableState.isPlaying },
                            // 封面景深（视差）：沉浸清晰层同样生效；命中动态封面时让位
                            coverDepth = coverDepthFrame
                        )
                    }
                }
                // 说明：背景**不**跟随 Apple Music 动态封面（保持取色 / 绚丽 / 沉浸式
                // 背景原样）；动态封面只在封面上播放。
            }
            // ⚡ 播放器不透明度：背景之外的所有元素（封面、元信息、进度、控制）统一淡化
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = contentAlpha * (customPlayerControlsOpacity / 100f) }
            ) {
                // Check if we should use parallel layout on tablet
                // ⚡ 竖屏时强制走手机布局，只有横屏平板才启用平行布局。
                //    ⚠️ 平板判断必须用「真实窗口尺寸」：本项目的 Compose 版本里
                //    LocalConfiguration.screenWidthDp 在旋转后可能不更新（横→竖→横 时会拿到
                //    上一次方向的值），布局分支就会和实际窗口对不上 —— 表现就是旋转后播放器
                //    被挤在一边、平行布局错位。LocalWindowInfo.containerSize 始终是真实值。
                val playerWindowSize = LocalWindowInfo.current.containerSize
                val playerWindowDensity = LocalDensity.current
                val playerWindowWidthDp = with(playerWindowDensity) { playerWindowSize.width.toDp() }
                val playerWindowIsLandscape = playerWindowSize.width > playerWindowSize.height
                val isTablet = playerWindowWidthDp >= 840.dp
                // ⚡ 车机模式：强制平行布局（左播放器 / 右歌词），不看方向与「平板播放器布局」偏好
                val useParallelLayout = isCarModeEnabled ||
                    (isTablet && isLandscape && playerWindowIsLandscape &&
                        tabletPlayerLayout == TabletPlayerLayout.PARALLEL)

                // 平行布局歌词设置卡片状态（在调用方管理，以便 metadata 歌词按钮可切换）
                var showParallelLyricsSettings by remember { mutableStateOf(false) }

                // ⚡ Expressive 播放器内容（可复用）：平板/竖屏时整屏渲染；平行布局时作为「左侧播放器」
                //   showLyricsButton = false 用于平行布局（右侧已是歌词面板，避免歌词按钮点了没反应）
                val expressivePlayerContent: @Composable (PaddingValues, Boolean) -> Unit = { innerPadding, showLyricsButton ->
                    // ⚡ 下载/评论状态：Expressive 底部胶囊行需要与经典控制栏一致
                    val downloads by playerViewModel.downloads.collectAsStateWithLifecycle()
                    val downloadInfo = remember(song.id, downloads) {
                        downloads.find { it.songId == song.id }
                    }
                    val isOnlineSong = playerViewModel.isOnlineSong(song)
                    // ⚡ 加载状态指示（缓冲/转码）：Expressive 布局与经典样式保持一致
                    val bufferingState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
                    FullPlayerExpressiveContent(
                        paddingValues = innerPadding,
                        listenTogetherBadge = listenTogetherBadge,
                        song = song,
                        songArtists = currentSongArtists,
                        currentQueueIndex = currentQueueIndex,
                        albumCoverSection = albumCoverSection,
                        isPlayingProvider = isPlayingProvider,
                        isRadioPlayback = isRadioPlayback,
                        onPlayPause = onPlayPause,
                        onPrevious = onPreviousWithOptimisticCarousel,
                        onNext = onNextWithOptimisticCarousel,
                        playerProgressSection = playerProgressSection,
                        isShuffleEnabledProvider = isShuffleEnabledProvider,
                        onShuffleToggle = onShuffleToggle,
                        repeatModeProvider = repeatModeProvider,
                        onRepeatToggle = onRepeatToggle,
                        isFavoriteProvider = isFavoriteProvider,
                        onFavoriteToggle = onFavoriteToggle,
                        onLyricsClick = onLyricsClick,
                        onArtistClick = onSongMetadataArtistClick,
                        transportFlatStyle = transportFlatStyle,
                        playerAccentBackground = playerAccentBackground,
                        playerGlassControls = playerGlassControls,
                        playerMergeControls = playerMergeControls,
                        playerOnBaseColor = playerOnBaseColor,
                        playerAccentColor = playerAccentColor,
                        playerOnAccentColor = playerOnAccentColor,
                        playbackSpeed = playbackSpeed,
                        showSpeedButton = showPlaybackSpeedButton,
                        onSpeedToggle = onSpeedToggle,
                        onSpeedSet = onSpeedSet,
                        pitchFollowSpeed = pitchFollowSpeed,
                        onPitchFollowSpeedToggle = playerViewModel::setPitchFollowSpeed,
                        // ⚡ 独立变调：变速/变调分离
                        playbackPitch = playbackPitch,
                        onPitchSet = playerViewModel::setPlaybackPitch,
                        // ⚡ 经典大胶囊圆角 + 无色块扩展
                        classicPlayCornerPercent = classicPlayCornerPercent,
                        flatPlayButtonBackground = flatPlayButtonBackground,
                        flatFunctionRowIconOnly = flatFunctionRowIconOnly,
                        showLyricsButton = showLyricsButton,
                        isOnlineSong = isOnlineSong,
                        onDownloadClick = onDownloadClick,
                        downloadProgress = downloadInfo?.progress,
                        isDownloadComplete = downloadInfo?.isComplete == true,
                        isDownloadFailed = downloadInfo?.isFailed == true,
                        // ⚡ 评论入口已移到「省略号」菜单里，底部胶囊行不再显示评论按钮
                        showCommentButton = false,
                        onCommentClick = onCommentClick,
                        onShowSongInfo = { showPlayerMoreSheet = true },
                        isBuffering = bufferingState.isBuffering,
                        isTranscoding = bufferingState.isTranscoding,
                        transcodeProgressPercent = bufferingState.transcodeProgressPercent,
                        // ⚡ 图形库：封面 / 上一曲·下一曲按钮形状
                        playerArtShape = expressivePlayerArtShape,
                        playerControlsShape = expressivePlayerControlsShape
                    )
                }

                if (useParallelLayout) {
                    // 平行布局专用 metadata section：隐藏歌词按钮（歌词面板右下角有设置入口）
                    val parallelSongMetadataSection: @Composable () -> Unit = {
                        FullPlayerSongMetadataSection(
                            song = song,
                            currentSongArtists = currentSongArtists,
                            loadingTweaks = loadingTweaks,
                            isSheetDragGestureActive = isSheetDragGestureActive,
                            expansionFractionProvider = expansionFractionProvider,
                            currentSheetState = currentSheetState,
                            currentQueueSourceName = currentQueueSourceName,
                            placeholderColor = placeholderColor,
                            placeholderOnColor = placeholderOnColor,
                            isLandscape = false,
                            isRadioPlayback = isRadioPlayback,
                            showLyricsButton = false,
                            onLyricsClick = { },
                            onCommentClick = onCommentClick,
                            onShowSongInfo = { showPlayerMoreSheet = true },
                            playerOnBaseColor = playerOnBaseColor,
                            playerViewModel = playerViewModel,
                            gradientEdgeColor = gradientEdgeColor,
                            chipColor = playerOnAccentColor.copy(alpha = 0.8f),
                            chipContentColor = playerAccentColor,
                            onQueueClick = onSongMetadataQueueClick,
                            onArtistClick = onSongMetadataArtistClick,
                            isPlayingProvider = isPlayingProvider
                        )
                    }

                    // Parallel layout: player on left, lyrics on right
                    FullPlayerParallelLayout(
                        paddingValues = paddingValues,
                        albumCoverSection = albumCoverSection,
                        songMetadataSection = parallelSongMetadataSection,
                        // ⚡ 平行布局 + Expressive：左侧播放器改走 Expressive 样式，右侧仍为歌词
                        expressiveLeftContent = if (playerStyle == PlayerStyle.EXPRESSIVE) {
                            { expressivePlayerContent(PaddingValues(0.dp), false) }
                        } else null,
                        showLyricsSettings = showParallelLyricsSettings,
                        onToggleLyricsSettings = { showParallelLyricsSettings = !showParallelLyricsSettings },
                        playerProgressSection = playerProgressSection,
                        controlsSection = controlsSection,
                        isRadioPlayback = isRadioPlayback,
                        showLyricsSheet = showLyricsSheet,
                        playerViewModel = playerViewModel,
                        lyricsSearchUiState = lyricsSearchUiState,
                        lyricsSyncOffset = lyricsSyncOffset,
                        lyricsFontFamily = lyricsFontFamily,
                        lyricsFontSize = fullPlayerSlice.lyricsFontSize,
                        customPlayerBackgroundEnabled = customPlayerBackgroundEnabled,
                        customPlayerBackgroundUri = customPlayerBackgroundUri,
                        customPlayerBackgroundMode = customPlayerBackgroundMode,
                        customPlayerBackgroundBlurRadius = customPlayerBackgroundBlurRadius,
                        customPlayerControlsOpacity = customPlayerControlsOpacity,
                        lyricsGradientOverlayEnabled = lyricsGradientOverlayEnabled,
                        lyricsSolidOverlayAlpha = lyricsSolidOverlayAlpha,
                        lyricsBackgroundStyle = lyricsBackgroundStyle,
                        immersiveLyricsEnabled = immersiveLyricsEnabled,
                        immersiveLyricsTimeout = immersiveLyricsTimeout,
                        isImmersiveTemporarilyDisabled = isImmersiveTemporarilyDisabled,
                        isShuffleEnabled = isShuffleEnabled,
                        repeatMode = repeatMode,
                        isFavoriteProvider = isFavoriteProvider,
                        onShuffleToggle = onShuffleToggle,
                        onRepeatToggle = onRepeatToggle,
                        onFavoriteToggle = onFavoriteToggle,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        showLyricsTrackInfo = fullPlayerSlice.showLyricsTrackInfo,
                        isExplainingLyrics = isExplainingLyrics,
                        lyricsExplanation = lyricsExplanation,
                        lyricsExplanationEnabled = isLyricsExplanationGloballyEnabled || isLyricsExplanationSessionEnabled,
                        onDismissExplanation = { playerViewModel.clearLyricsExplanation() },
                        onImportCustomFont = { fontFilePickerLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-opentype", "application/font-sfnt")) }
                    )
                } else if (playerStyle == PlayerStyle.EXPRESSIVE && (isTablet || !isLandscape)) {
                    // ⚡ Expressive 样式（移植自 Rhythm）：大封面 + 超大标题 + 控制卡片两行布局
                    //   ⚡ 平板上 Expressive 也要生效：此前 isLandscape 分支在前，导致
                    //   「传统布局 + Expressive」在平板横屏时被经典横屏布局吞掉。
                    expressivePlayerContent(paddingValues, true)
                } else if (isLandscape) {
                    FullPlayerLandscapeContent(
                        paddingValues = paddingValues,
                        albumCoverSection = albumCoverSection,
                        songMetadataSection = landscapeSongMetadataSection,
                        playerProgressSection = playerProgressSection,
                        controlsSection = controlsSection,
                        isRadioPlayback = isRadioPlayback
                    )
                } else {
                    FullPlayerPortraitContent(
                        paddingValues = paddingValues,
                        albumCoverSection = albumCoverSection,
                        songMetadataSection = portraitSongMetadataSection,
                        playerProgressSection = playerProgressSection,
                        controlsSection = controlsSection,
                        isRadioPlayback = isRadioPlayback
                    )
                }
            }
        }
    }
    // Only show lyrics sheet overlay when NOT in parallel layout
    // ⚡ 竖屏时平行布局不生效，歌词面板正常显示
    //    （判断条件与上面渲染内容时完全一致：都用真实窗口尺寸，避免旋转后两者不一致）
    val overlayWindowSize = LocalWindowInfo.current.containerSize
    val overlayWindowDensity = LocalDensity.current
    val isTablet = with(overlayWindowDensity) { overlayWindowSize.width.toDp() } >= 840.dp
    // ⚡ 车机模式：强制平行布局（与上面渲染内容时的判断保持一致）
    val useParallelLayout = isCarModeEnabled ||
        (isTablet && isLandscape &&
            overlayWindowSize.width > overlayWindowSize.height &&
            tabletPlayerLayout == TabletPlayerLayout.PARALLEL)
    if (!useParallelLayout) {
    AnimatedVisibility(
        visible = showLyricsSheet,
        enter = slideInVertically(
            initialOffsetY = { it / 5 },
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 160)),
        exit = slideOutVertically(
            targetOffsetY = { it / 6 },
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 120))
    ) {
        LyricsSheet(
            stablePlayerStateFlow = playerViewModel.stablePlayerState,
            playbackPositionFlow = playerViewModel.currentPlaybackPosition,
            lyricsSearchUiState = lyricsSearchUiState,
            resetLyricsForCurrentSong = {
                showLyricsSheet = false
                playerViewModel.resetLyricsForCurrentSong()
            },
            onSearchLyrics = { forcePick -> playerViewModel.fetchLyricsForCurrentSong(forcePick) },
            onPickResult = { playerViewModel.acceptLyricsSearchResultForCurrentSong(it) },
            onManualSearch = { title, artist -> playerViewModel.searchLyricsManually(title, artist) },
            onImportLyrics = { filePickerLauncher.launch(com.theveloper.pixelplay.utils.LyricsImportSecurity.pickerMimeTypes()) },
            onDismissLyricsSearch = { playerViewModel.resetLyricsSearchState() },
            lyricsSyncOffset = lyricsSyncOffset,
            onLyricsSyncOffsetChange = { currentSong?.id?.let { songId -> playerViewModel.setLyricsSyncOffset(songId, it) } },
            lyricsTextStyle = MaterialTheme.typography.titleLarge,
            lyricsFontSize = fullPlayerSlice.lyricsFontSize,
            onLyricsFontSizeChange = { playerViewModel.setLyricsFontSize(it) },
            lyricsFontFamily = lyricsFontFamily,
            onLyricsFontFamilyChange = { playerViewModel.setLyricsFontFamily(it) },
            onImportCustomFont = { fontFilePickerLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-opentype", "application/font-sfnt")) },
            colorScheme = LocalMaterialTheme.current,
            onBackClick = { showLyricsSheet = false },
            onSaveLyricsToFile = playerViewModel::saveLyricsToFile,
            onTranslateViaAi = { playerViewModel.translateLyricsViaAi() },
            onExplainLyricsViaAi = { playerViewModel.explainCurrentLyrics() },
            isExplainingLyrics = isExplainingLyrics,
            lyricsExplanation = lyricsExplanation,
            lyricsExplanationEnabled = isLyricsExplanationGloballyEnabled || isLyricsExplanationSessionEnabled,
            onDismissExplanation = { playerViewModel.clearLyricsExplanation() },
            onSeekTo = { playerViewModel.seekTo(it) },
            onPlayPause = {
                playerViewModel.playPause()
            },
            onNext = onNext,
            onPrev = onPrevious,
            immersiveLyricsEnabled = immersiveLyricsEnabled,
            immersiveLyricsTimeout = immersiveLyricsTimeout,
            isImmersiveTemporarilyDisabled = isImmersiveTemporarilyDisabled,
            onSetImmersiveTemporarilyDisabled = { playerViewModel.setImmersiveTemporarilyDisabled(it) },
            isShuffleEnabled = isShuffleEnabled,
            repeatMode = repeatMode,
            isFavoriteProvider = isFavoriteProvider,
            onShuffleToggle = onShuffleToggle,
            onRepeatToggle = onRepeatToggle,
            onFavoriteToggle = onFavoriteToggle,
            showLyricsTrackInfo = fullPlayerSlice.showLyricsTrackInfo,
            customPlayerBackgroundEnabled = customPlayerBackgroundEnabled,
            customPlayerBackgroundUri = customPlayerBackgroundUri,
            customPlayerBackgroundMode = customPlayerBackgroundMode,
            customPlayerBackgroundBlurRadius = customPlayerBackgroundBlurRadius,
            customPlayerControlsOpacity = customPlayerControlsOpacity,
            lyricsGradientOverlayEnabled = lyricsGradientOverlayEnabled,
            lyricsSolidOverlayAlpha = lyricsSolidOverlayAlpha,
            lyricsBackgroundStyle = lyricsBackgroundStyle,
            forceMonoColors = lyricsMonoContentColors
        )
    }
    } // end if (!useParallelLayout)

    AnimatedVisibility(
        visible = showCommentSheet,
        enter = slideInVertically(
            initialOffsetY = { it / 5 },
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 160)),
        exit = slideOutVertically(
            targetOffsetY = { it / 6 },
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 120))
    ) {
        // 从歌曲对象中解析出网易云/在线源的歌曲 ID
        val resolvedSongId = remember(song) { resolveCommentSongId(song) }
        // cookie 优先取设置页登录的完整 cookie；为空时用内置 SDK 会话拼接兜底
        val commentCookie = playerViewModel.neteaseCookie.ifBlank {
            net.moriafly.ncm.NcmSession.INSTANCE?.cookies?.entries
                ?.joinToString("; ") { "${it.key}=${it.value}" }
        }?.takeIf { it.isNotBlank() }
        CommentSheet(
            songId = resolvedSongId,
            songTitle = song.title,
            songArtist = song.displayArtist,
            api = playerViewModel.lxSearchApi,
            personalFmApi = playerViewModel.personalFmApi,
            cookie = commentCookie,
            currentUserId = playerViewModel.neteaseUserId,
            colorScheme = LocalMaterialTheme.current,
            onBackClick = { showCommentSheet = false }
        )
    }

    AnimatedVisibility(
        visible = showBilibiliCommentSheet,
        enter = slideInVertically(
            initialOffsetY = { it / 5 },
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 160)),
        exit = slideOutVertically(
            targetOffsetY = { it / 6 },
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 120))
    ) {
        // ⚡ B 站源评论页：入口与网易云完全一致（CD 页评论按钮），按 bvid 拉取该视频评论
        BilibiliCommentSheet(
            bvid = bilibiliCommentBvid,
            videoTitle = song.title,
            upName = song.displayArtist,
            colorScheme = LocalMaterialTheme.current,
            onBackClick = { showBilibiliCommentSheet = false }
        )
    }

    // 一起听面板：与主页共用同一个（Activity 作用域）ViewModel 与进程级协调器
    var showTogetherSheet by remember { mutableStateOf(false) }
    // ⚡ 一起听需要登录网易云：未登录时点入口直接去「设置 → 账户」登录，
    //    不再打开一个什么都做不了的面板
    val isNeteaseLoggedIn by playerViewModel.neteaseLoggedInFlow.collectAsStateWithLifecycle()
    val neteaseLoginRequiredToast = stringResource(R.string.netease_login_required_toast)
    val listenTogetherViewModel: ListenTogetherViewModel = hiltViewModel()
    val togetherState by listenTogetherViewModel.state.collectAsStateWithLifecycle()

    // 分享格式选择（像素播放器格式 / 网易云格式）
    var showShareStyleSheet by remember { mutableStateOf(false) }
    var showShareToFriendSheet by remember { mutableStateOf(false) }
    val pixelShareSuffix = stringResource(R.string.player_share_via_app)
    fun shareSongText(text: String) {
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
        }
    }

    // ⚡ 省略号 → 歌曲操作菜单（歌曲信息 / 评论 / 下载 / 分享 / 一起听）
    if (showPlayerMoreSheet) {
        PlayerMoreSheet(
            song = song,
            canShowComments = resolveCommentSongId(song).isNotBlank() ||
                !song.resolveBilibiliBvid().isNullOrBlank(),
            canDownload = playerViewModel.isOnlineSong(song),
            onDismiss = { showPlayerMoreSheet = false },
            onShowSongInfo = {
                showPlayerMoreSheet = false
                onShowSongInfo()
            },
            onShowComments = {
                showPlayerMoreSheet = false
                onCommentClick()
            },
            onRefreshSource = if (playerViewModel.isOnlineSong(song)) {
                {
                    showPlayerMoreSheet = false
                    playerViewModel.refreshCurrentSongSource()
                }
            } else {
                null
            },
            onChooseSource = if (playerViewModel.isOnlineSong(song)) {
                {
                    showPlayerMoreSheet = false
                    showSourcePickerSheet = true
                }
            } else {
                null
            },
            onDownload = {
                showPlayerMoreSheet = false
                onDownloadClick()
            },
            onShare = {
                showPlayerMoreSheet = false
                showShareStyleSheet = true
            },
            onStartListenTogether = {
                showPlayerMoreSheet = false
                if (isNeteaseLoggedIn) {
                    showTogetherSheet = true
                } else {
                    playerViewModel.sendToast(neteaseLoginRequiredToast)
                    playerViewModel.requestOpenAccountSettings()
                }
            },
            onViewArtist = {
                showPlayerMoreSheet = false
                playerViewModel.triggerArtistNavigationFromPlayer(
                    artistId = song.artistId,
                    songNeteaseId = song.neteaseId
                )
            },
            onViewAlbum = {
                showPlayerMoreSheet = false
                playerViewModel.triggerAlbumNavigationFromPlayer(song)
            },
            onOpenFocusClock = {
                showPlayerMoreSheet = false
                com.theveloper.pixelplay.presentation.focus.FocusClockController.show()
            },
            onAddBookmark = {
                showPlayerMoreSheet = false
                val positionMs = currentPositionProvider().coerceAtLeast(0L)
                bookmarkDraft = BookmarkDraft.of(
                    song = song,
                    timestampMs = positionMs,
                    lyricLine = resolveLyricBookmarkTitle(
                        lyrics = lyricsProvider(),
                        timestampMs = positionMs,
                        lyricsSyncOffsetMs = lyricsSyncOffset,
                    ),
                )
            },
            onOpenBookmarks = {
                showPlayerMoreSheet = false
                showBookmarksSheet = true
            },
            isPinnedToHome = song.id in pinnedSongIds,
            onToggleHomePin = {
                val wasPinned = song.id in pinnedSongIds
                showPlayerMoreSheet = false
                homePinsViewModel.togglePin(song)
                playerViewModel.sendToast(if (wasPinned) "已取消置顶" else "已置顶到主页")
            },
            onOpenVisualizer = {
                showPlayerMoreSheet = false
                showSpectrumVisualizer = true
            },
            // ⚡ 菜单跟随「播放器取色」（封面派生配色），而不是 App 主题色
            scheme = LocalMaterialTheme.current
        )
    }

    bookmarkDraft?.let { draft ->
        AddBookmarkDialog(
            draft = draft,
            onSave = { title ->
                bookmarksViewModel.addBookmark(draft, title)
                bookmarkDraft = null
                playerViewModel.sendToast("已添加书签")
            },
            onDismiss = { bookmarkDraft = null }
        )
    }

    if (showSpectrumVisualizer) {
        com.theveloper.pixelplay.presentation.visualizer.VisualizerScreen(
            onBackClick = { showSpectrumVisualizer = false },
            playerViewModel = playerViewModel
        )
    }

    val longAudioSuggestion by playerViewModel.longAudioResumeSuggestion.collectAsStateWithLifecycle()
    longAudioSuggestion?.let { suggestion ->
        LongAudioResumeDialog(
            suggestion = suggestion,
            onContinue = playerViewModel::acceptLongAudioResume,
            onStartOver = playerViewModel::dismissLongAudioResume,
            onDismiss = playerViewModel::dismissLongAudioResume
        )
    }

    if (showBookmarksSheet) {
        com.theveloper.pixelplay.presentation.screens.AudioBookmarksDialog(
            bookmarksViewModel = bookmarksViewModel,
            playerViewModel = playerViewModel,
            onDismiss = { showBookmarksSheet = false },
        )
    }

    if (showSourcePickerSheet) {
        val sourceOptions = remember(showSourcePickerSheet, song.id) {
            playerViewModel.availableOnlineSources()
        }
        SourcePickerSheet(
            sources = sourceOptions,
            onDismiss = { showSourcePickerSheet = false },
            onSelect = { source ->
                showSourcePickerSheet = false
                playerViewModel.switchCurrentSongSource(source)
            },
            scheme = LocalMaterialTheme.current,
        )
    }

    // ⚡ 分享格式：像素播放器格式（歌名/歌手 + xiangsuplayer:// 分享链接 + 署名）
    //   / 网易云格式（《歌名》+ 单曲链接） / 直接分享本地音频文件
    val shareFileUnavailableHint = stringResource(R.string.player_share_file_unavailable)
    fun shareSongFile(song: Song) {
        val uri: Uri? = when {
            song.contentUriString.startsWith("content://", ignoreCase = true) ->
                runCatching { song.contentUriString.toUri() }.getOrNull()
            else -> runCatching {
                androidx.core.content.FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    java.io.File(song.path)
                )
            }.getOrNull()
        }
        if (uri == null) {
            Toast.makeText(context, shareFileUnavailableHint, Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = song.mimeType?.takeIf { it.isNotBlank() } ?: "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                // 让接收方临时获得该 content:// 的读取权限
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
        }.onFailure {
            Toast.makeText(context, shareFileUnavailableHint, Toast.LENGTH_SHORT).show()
        }
    }

    if (showShareStyleSheet) {
        PlayerShareSheet(
            neteaseAvailable = song.neteaseId != null,
            // 本地歌曲才提供"直接分享文件"
            localFileAvailable = !playerViewModel.isOnlineSong(song),
            onDismiss = { showShareStyleSheet = false },
            onSharePixelStyle = {
                showShareStyleSheet = false
                // ⚡ 分享链接（xiangsuplayer://share?d=...）：对方用像素播放器打开即可
                //   定位本地同曲；在线歌曲则按协议里的音源 + 平台 ID 在线补全。
                val shareLink = runCatching { ShareLinkCodec.encodeSong(song) }.getOrNull()
                shareSongText(
                    buildString {
                        append(song.title)
                        if (song.displayArtist.isNotBlank()) {
                            append(" - ")
                            append(song.displayArtist)
                        }
                        append("\n")
                        append(pixelShareSuffix)
                        if (!shareLink.isNullOrBlank()) {
                            append("\n")
                            append(shareLink)
                        }
                    }
                )
            },
            onShareNeteaseStyle = {
                showShareStyleSheet = false
                song.neteaseId?.let { id ->
                    shareSongText(
                        AppLocaleManager.getString(R.string.ui_sharing_https_music_163_com_song_id_neteasemusic, (song.title).toString(), (id).toString())
                    )
                }
            },
            // ⚡ 分享给网易云好友：把歌曲卡片私信发给好友（仅网易云来源歌曲）
            onShareToFriend = {
                showShareStyleSheet = false
                showShareToFriendSheet = true
            },
            onShareLocalFile = {
                showShareStyleSheet = false
                shareSongFile(song)
            }
        )
    }

    // ⚡ 分享歌曲给网易云好友：选人面板（复用好友候选 + 发送歌曲卡片私信）
    if (showShareToFriendSheet) {
        song.neteaseId?.let { neteaseId ->
            com.theveloper.pixelplay.presentation.netease.chat.ShareSongToFriendSheet(
                songId = neteaseId,
                songTitle = song.title,
                onDismiss = { showShareToFriendSheet = false }
            )
        }
    }

    // ⚡ 一起听面板（与主页同一个 ViewModel / 协调器，进程级房间状态共享）
    if (showTogetherSheet) {
        ListenTogetherSheet(
            state = togetherState,
            playlists = listenTogetherViewModel.playlists.collectAsStateWithLifecycle().value,
            inviteTextProvider = { listenTogetherViewModel.inviteText() },
            onDismiss = { showTogetherSheet = false },
            onCreateRoom = { listenTogetherViewModel.createRoom(it) },
            onStartRoaming = { listenTogetherViewModel.startRoamingRoom() },
            onJoin = { text -> listenTogetherViewModel.join(text) },
            onLeave = {
                listenTogetherViewModel.leave()
                showTogetherSheet = false
            },
            // 分享邀请：先收起一起听面板，再打开好友选择面板（由用户挑要发给谁）
            onInviteFriend = {
                showTogetherSheet = false
                showListenTogetherFriendPicker = true
            },
            resolving = listenTogetherViewModel.resolvingInvite.collectAsStateWithLifecycle().value,
            // ⚡ 从播放器进入：直接用当前播放队列开房（从正在播放的那首开始），不选歌单
            startFromCurrentQueue = true,
            onCreateRoomFromCurrentQueue = {
                listenTogetherViewModel.createRoomFromCurrentQueue(
                    songs = currentPlaybackQueue,
                    startSongId = song.id
                )
            }
        )
    }

    val artistPickerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    if (showArtistPicker && pickerArtists.isNotEmpty()) {
        PlayerArtistPickerBottomSheet(
            song = song,
            artists = pickerArtists,
            sheetState = artistPickerSheetState,
            onDismiss = { showArtistPicker = false },
            onArtistClick = { artist ->
                // 网易云多歌手：点击哪个歌手就进哪个歌手的主页（artist.id 即该歌手的网易云 ID）。
                // 统一媒体库歌曲歌手 ID 是名字 hash（负数），透传歌手下标，由 ViewModel 按
                // 歌曲详情真实 artistIds 解析对应歌手，避免"第二歌手永远跳到第一歌手"。
                if (artist.id == 0L && song.neteaseId == null) {
                    // 本地歌曲：displayArtist 拆分出来的名字没有真实 ID，按名字查数据库
                    fileImportScope.launch {
                        val idByName = try {
                            withContext(Dispatchers.IO) { playerViewModel.resolveLocalArtistIdByName(artist.name) }
                        } catch (t: Throwable) {
                            Timber.w(t, "resolveLocalArtistIdByName failed: ${artist.name}")
                            null
                        }
                        if (idByName != null && idByName != 0L) {
                            playerViewModel.triggerArtistNavigationFromPlayer(idByName, null)
                        } else {
                            Toast.makeText(context, AppLocaleManager.getString(R.string.ui_artist_not_found, (artist.name).toString()), Toast.LENGTH_SHORT).show()
                        }
                        showArtistPicker = false
                    }
                } else {
                    playerViewModel.triggerArtistNavigationFromPlayer(
                        artistId = artist.id,
                        songNeteaseId = song.neteaseId,
                        neteaseArtistId = artist.id.takeIf { song.neteaseId != null && it > 0L },
                        neteaseArtistIndex = pickerArtists.indexOfFirst { it.name == artist.name }
                            .takeIf { it >= 0 }
                    )
                    showArtistPicker = false
                }
            }
        )
    }

    // AutoEQ Suggestion Dialog
    if (showAutoEQSuggestion && detectedDevice != null) {
        val autoEQProfiles by autoEqViewModel.autoEQProfiles.collectAsStateWithLifecycle()

        AutoEQSuggestionDialog(
            deviceName = bluetoothName ?: detectedDevice!!.name,
            savedDevice = detectedDevice!!,
            equalizerEnabled = equalizerEnabled,
            onApplyProfile = {
                // Apply the AutoEQ profile
                val profile = autoEQProfiles
                    .find { it.name == detectedDevice!!.autoEQProfileName }

                if (profile != null) {
                    autoEqViewModel.applyAutoEQProfile(profile)
                    autoEqViewModel.setActiveAudioDevice(detectedDevice!!)
                    Toast.makeText(
                        context,
                        "Applied ${profile.name} profile",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                showAutoEQSuggestion = false
            },
            onDismiss = {
                showAutoEQSuggestion = false
            },
            onDontAskAgain = {
                autoEqViewModel.dismissAutoEQSuggestion(detectedDevice!!.id)
                showAutoEQSuggestion = false
            },
            onConfigureDevice = {
                showAutoEQSuggestion = false
                showDeviceConfigFromSuggestion = true
            }
        )
    }

    // Device Configuration Dialog (opened from suggestion)
    if (showDeviceConfigFromSuggestion) {
        DeviceConfigurationBottomSheet(
            autoEqViewModel = autoEqViewModel,
            onDismiss = { showDeviceConfigFromSuggestion = false }
        )
    }
}


@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
private fun FullPlayerAlbumCoverSection(
    song: Song,
    currentPlaybackQueue: ImmutableList<Song>,
    currentMediaItemIndex: Int,
    carouselStyle: String,
    loadingTweaks: FullPlayerLoadingTweaks,
    isSheetDragGestureActive: Boolean,
    expansionFractionProvider: () -> Float,
    currentSheetState: PlayerSheetState,
    isPlayingProvider: () -> Boolean,
    playWhenReadyProvider: () -> Boolean,
    placeholderColor: Color,
    placeholderOnColor: Color,
    albumArtQuality: AlbumArtQuality,
    requestedScrollIndex: Int?,
    onSongSelected: (Song, Int) -> Unit,
    onAlbumClick: (Song) -> Unit,
    // ⚡ 沉浸式封面：上报真实封面槽位置（窗口坐标），供背景清晰层缩放回封面
    onCoverBoundsChanged: (Rect) -> Unit = {},
    modifier: Modifier = Modifier,
    // ⚡ 动态封面（Apple Music Canvas）：命中时由轮播当前页覆盖显示
    canvasArtwork: CanvasArtwork? = null,
    canvasIsPlaying: () -> Boolean = { true },
    // ⚡ 封面景深：当前封面的景深图（null = 不显示视差）
    coverDepth: DepthFrame? = null,
    // ⚡ 沉浸式封面展开进度（1 = 完全展开）：普通封面卡片按其淡出 + 轻微缩小
    immersiveCoverDim: Float = 0f,
    // ⚡ Expressive 布局传 false：外层 FullPlayerExpressiveContent 已有 Rhythm 0.85 暂停缩放，
    //    内层再叠 0.95 会让图片与形状裁切边缘错位（表现为「封面缩了、裁切边框没缩」）
    applyPausedScale: Boolean = true
) {
    val shouldDelay = loadingTweaks.delayAll || loadingTweaks.delayAlbumCarousel
    val shouldApplyPausedScale = applyPausedScale && !isPlayingProvider() && !playWhenReadyProvider()
    // Use a short deterministic tween instead of spring(StiffnessLow). The original
    // spring took ~1s to settle, producing ~60 frames of graphicsLayer invalidations
    // that overlapped with any subsequent sheet-collapse gesture. A 260 ms tween
    // finishes well before the user can start the next gesture, keeping the album
    // art's "pause squish" visible but removing the long tail of frame work.
    val albumArtScale by animateFloatAsState(
        targetValue = if (shouldApplyPausedScale) 0.95f else 1f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "AlbumArtScale"
    )

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        // 计算基础尺寸
        val externalHeightConstraint = maxHeight
        val widthBasedHeight = when (carouselStyle) {
            CarouselStyle.NO_PEEK -> maxWidth
            // 预览轮播 = 原版「单侧预览」：封面槽收到 80% 宽，让出的空间给右侧预览
            CarouselStyle.PREVIEW -> maxWidth * 0.8f
            CarouselStyle.ONE_PEEK -> maxWidth * 0.8f
            CarouselStyle.TWO_PEEK -> maxWidth * 0.6f
            else -> maxWidth
        }

        // 竖屏模式：封面应该是正方形，取宽度的最小值
        // 横屏模式：使用外部高度约束或宽度计算高度的较小值
        val carouselHeight = minOf(externalHeightConstraint, widthBasedHeight)
        // 封面槽保持正方形；预览功能已移除，固定走旧版单张布局。
        val coverSlotModifier = Modifier
            .widthIn(max = carouselHeight)
            .height(carouselHeight)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    // 只交接清晰度，不再叠加普通封面的二次缩小：Expressive 异形轮廓
                    // 由沉浸层做连续 morph，避免展开/归位时裁切边界被切走。
                    alpha = 1f - immersiveCoverDim
                },
            // ⚡ 封面槽是正方形（边长 = carouselHeight），而这里是整宽容器：
            //    必须显式居中，否则 Box 默认 TopStart 会把整个封面贴到左边
            //    （表现为「封面靠左、右侧多出一块空白」）。
            contentAlignment = Alignment.Center
        ) {
        DelayedContent(
            shouldDelay = shouldDelay,
            showPlaceholders = loadingTweaks.showPlaceholders,
            applyPlaceholderDelayOnClose = loadingTweaks.applyPlaceholdersOnClose,
            switchOnDragRelease = loadingTweaks.switchOnDragRelease,
            isSheetDragGestureActive = isSheetDragGestureActive,
            sharedBoundsModifier = coverSlotModifier,
            expansionFractionProvider = expansionFractionProvider,
            isExpandedOverride = currentSheetState == PlayerSheetState.EXPANDED,
            normalStartThreshold = 0.08f,
            delayAppearThreshold = loadingTweaks.contentAppearThresholdPercent / 100f,
            delayCloseThreshold = 1f - (loadingTweaks.contentCloseThresholdPercent / 100f),
            placeholder = {
                if (loadingTweaks.transparentPlaceholders) {
                    Box(
                        coverSlotModifier
                            .graphicsLayer {
                                scaleX = albumArtScale
                                scaleY = albumArtScale
                            }
                    )
                } else {
                    AlbumPlaceholder(
                        height = carouselHeight,
                        color = placeholderColor,
                        onColor = placeholderOnColor,
                        modifier = coverSlotModifier
                            .graphicsLayer {
                                scaleX = albumArtScale
                                scaleY = albumArtScale
                            }
                    )
                }
            }
        ) {
            AlbumCarouselSection(
                currentSong = song,
                queue = currentPlaybackQueue,
                expansionFraction = expansionFractionProvider(),
                currentMediaItemIndex = currentMediaItemIndex,
                requestedScrollIndex = requestedScrollIndex,
                onSongSelected = { newSong, index ->
                    if (newSong.id != song.id || index != currentMediaItemIndex) {
                        onSongSelected(newSong, index)
                    }
                },
                onAlbumClick = onAlbumClick,
                carouselStyle = carouselStyle,
                modifier = coverSlotModifier
                    .onGloballyPositioned { coordinates ->
                        // 只在播放器完全展开时记录，避免面板拖拽期间逐帧上报导致整页重组
                        if (expansionFractionProvider() >= 0.99f) {
                            onCoverBoundsChanged(coordinates.boundsInWindow())
                        }
                    }
                    .graphicsLayer {
                        scaleX = albumArtScale
                        scaleY = albumArtScale
                    },
                albumArtQuality = albumArtQuality,
                canvasArtwork = canvasArtwork,
                canvasIsPlaying = canvasIsPlaying,
                coverDepth = coverDepth
            )
        }
        }
    }
}

@Composable
private fun FullPlayerControlsSection(
    loadingTweaks: FullPlayerLoadingTweaks,
    isSheetDragGestureActive: Boolean,
    expansionFractionProvider: () -> Float,
    currentSheetState: PlayerSheetState,
    placeholderColor: Color,
    placeholderOnColor: Color,
    isPlayingProvider: () -> Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    transportPlayPauseColors: TransportButtonColors,
    transportSkipColors: TransportButtonColors,
    /** ⚡ 玻璃模糊控制按钮（中性容器半透明 + 背景模糊 + 点击水波纹高光） */
    playerGlassControls: Boolean = false,
    isShuffleEnabledProvider: () -> Boolean,
    shuffleTransitionInProgress: Boolean,
    repeatModeProvider: () -> Int,
    isFavoriteProvider: () -> Boolean,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onFavoriteToggle: () -> Unit,
    isOnlineSong: Boolean,
    onDownloadClick: () -> Unit,
    downloadProgress: Float?,
    isDownloadComplete: Boolean,
    isDownloadFailed: Boolean,
    isRadioPlayback: Boolean = false,
    surfaceContainerLowest: Color,
    onSurface: Color,
    primaryFixed: Color,
    onPrimaryFixed: Color,
    secondaryFixed: Color,
    onSecondaryFixed: Color,
    tertiaryFixed: Color,
    onTertiaryFixed: Color,
    // ⚡ 倍速播放
    playbackSpeed: Float = 1f,
    onSpeedToggle: () -> Unit = {},
    onSpeedSet: (Float) -> Unit = {},
    // ⚡ 底部控制栏是否显示倍速按钮
    showSpeedButton: Boolean = true,
    // ⚡ 控制按钮无色块样式（电台路径的播放/暂停也去色块）
    transportFlatStyle: Boolean = false,
    // ⚡ 倍速变调：开启后音高随倍速自动变调
    pitchFollowSpeed: Boolean = true,
    onPitchFollowSpeedToggle: (Boolean) -> Unit = {},
    // ⚡ 独立变调：变速/变调分离（联动开启时跟随倍速）
    playbackPitch: Float = 1f,
    onPitchSet: (Float) -> Unit = {},
    // ⚡ 播放器控键透明度：0..1 alpha（100% = 完全不透明，应用到所有控制按钮）
    controlsOpacity: Float = 1f,
) {
    val motionScheme = remember { MotionScheme.expressive() }
    val controlSpatialSpec = remember { motionScheme.fastSpatialSpec<Float>() }
    val shouldDelay = loadingTweaks.delayAll || loadingTweaks.delayControls

    DelayedContent(
        shouldDelay = shouldDelay,
        showPlaceholders = loadingTweaks.showPlaceholders,
        applyPlaceholderDelayOnClose = loadingTweaks.applyPlaceholdersOnClose,
        switchOnDragRelease = loadingTweaks.switchOnDragRelease,
        isSheetDragGestureActive = isSheetDragGestureActive,
        // 广播时播放/暂停已移入底部行，控制区仅剩一行（56dp），无需保留 180dp 固定高度，
        // 否则会留出大片空白（表现为“推荐区与播放控制距离太大”）并挤压推荐区空间
        sharedBoundsModifier = Modifier
            .fillMaxWidth()
            .height(if (isRadioPlayback) 56.dp else 180.dp),
        expansionFractionProvider = expansionFractionProvider,
        isExpandedOverride = currentSheetState == PlayerSheetState.EXPANDED,
        normalStartThreshold = 0.42f,
        delayAppearThreshold = loadingTweaks.contentAppearThresholdPercent / 100f,
        delayCloseThreshold = 1f - (loadingTweaks.contentCloseThresholdPercent / 100f),
        placeholder = {
            if (loadingTweaks.transparentPlaceholders || isRadioPlayback) {
                Box(Modifier.fillMaxWidth().height(if (isRadioPlayback) 56.dp else 180.dp))
            } else {
                ControlsPlaceholder(placeholderColor, placeholderOnColor)
            }
        }
    ) {
        Column(
            // ⚡ 播放器控键透明度：播放/暂停、上/下首、随机/循环/收藏整块统一淡化
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = controlsOpacity },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            // ⚡ 玻璃模糊控制按钮：中性容器半透明 + 真实背景模糊（播放/暂停键保留强调色）
            val glassModifier = if (playerGlassControls) {
                Modifier.hazeEffect(
                    state = MainActivity.LocalHazeState.current,
                    style = HazeMaterials.ultraThin()
                ) {
                    blurRadius = 30.dp
                }
            } else {
                Modifier
            }
            val glassSkipContainer = if (playerGlassControls) {
                onSurface.copy(alpha = 0.12f)
            } else {
                transportSkipColors.container
            }
            // 广播电台实时流：播放/暂停按钮已移到底部行的收藏按钮右侧
            if (!isRadioPlayback) {
                AnimatedPlaybackControls(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    isPlayingProvider = isPlayingProvider,
                    onPrevious = onPrevious,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    height = 72.dp,
                    pressAnimationSpec = controlSpatialSpec,
                    releaseDelay = 220L,
                    colorOtherButtons = glassSkipContainer,
                    colorPlayPause = transportPlayPauseColors.container,
                    tintPlayPauseIcon = transportPlayPauseColors.content,
                    tintOtherIcons = transportSkipColors.content,
                    colorPreviousButton = glassSkipContainer,
                    colorNextButton = glassSkipContainer,
                    tintPreviousIcon = transportSkipColors.content,
                    tintNextIcon = transportSkipColors.content,
                    containerModifier = glassModifier
                )
            }

            BottomToggleRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 26.dp),
                containerColor = if (playerGlassControls) {
                    surfaceContainerLowest.copy(alpha = 0.42f)
                } else {
                    surfaceContainerLowest.copy(alpha = 0.7f)
                },
                containerModifier = glassModifier,
                pressGlow = playerGlassControls,
                glowColor = onSurface,
                isShuffleEnabled = isShuffleEnabledProvider(),
                isShuffleTransitionInProgress = shuffleTransitionInProgress,
                repeatMode = repeatModeProvider(),
                isFavoriteProvider = isFavoriteProvider,
                onShuffleToggle = onShuffleToggle,
                onRepeatToggle = onRepeatToggle,
                onFavoriteToggle = onFavoriteToggle,
                isOnlineSong = isOnlineSong && !isRadioPlayback,
                onDownloadClick = onDownloadClick,
                downloadProgress = downloadProgress,
                isDownloadComplete = isDownloadComplete,
                isDownloadFailed = isDownloadFailed,
                isRadioPlayback = isRadioPlayback,
                showRadioPlayPause = isRadioPlayback,
                radioIsPlayingProvider = isPlayingProvider,
                onRadioPlayPause = onPlayPause,
                radioPlayPauseColor = if (transportFlatStyle) Color.Transparent else transportPlayPauseColors.container,
                radioPlayPauseContentColor = if (transportFlatStyle) {
                    LocalMaterialTheme.current.onPrimaryContainer
                } else {
                    transportPlayPauseColors.content
                },
                surfaceContainerLowest = surfaceContainerLowest,
                onSurface = onSurface,
                primaryFixed = primaryFixed,
                onPrimaryFixed = onPrimaryFixed,
                secondaryFixed = secondaryFixed,
                onSecondaryFixed = onSecondaryFixed,
                tertiaryFixed = tertiaryFixed,
                onTertiaryFixed = onTertiaryFixed,
                playbackSpeed = playbackSpeed,
                onSpeedToggle = onSpeedToggle,
                onSpeedSet = onSpeedSet,
                showSpeedButton = showSpeedButton,
                // ⚡ 必须透传变调开关参数：否则 BottomToggleRow 使用默认空回调，
                //    弹窗内开关点击无效（「关不了」）
                pitchFollowSpeed = pitchFollowSpeed,
                onPitchFollowSpeedToggle = onPitchFollowSpeedToggle,
                // ⚡ 独立变调透传（BottomToggleRow 默认空回调会导致弹窗滑杆无效）
                playbackPitch = playbackPitch,
                onPitchSet = onPitchSet,
            )
        }
    }
}

@Composable
private fun FullPlayerProgressSection(
    song: Song,
    playbackMetadataMediaId: String?,
    playbackMetadataMimeType: String?,
    playbackMetadataBitrate: Int?,
    playbackMetadataSampleRate: Int?,
    playbackMetadataBitDepth: Int?,
    playbackMetadataDisplayLabel: String?,
    currentPositionProvider: () -> Long,
    totalDurationValue: Long,
    showPlayerFileInfo: Boolean,
    onSeek: (Long) -> Unit,
    expansionFractionProvider: () -> Float,
    isPlayingProvider: () -> Boolean,
    currentSheetState: PlayerSheetState,
    progressActiveColor: Color,
    playerOnBaseColor: Color,
    allowRealtimeUpdates: Boolean,
    isSheetDragGestureActive: Boolean,
    loadingTweaks: FullPlayerLoadingTweaks,
    progressStyle: PlayerProgressStyle,
    progressThumbStyle: PlayerThumbStyle,
    rotateThumbWhenPlaying: Boolean,
    waveformPeaks: WaveformPeaks? = null,
    stemMixJobId: String? = null,
    onOpenStemMixer: ((String) -> Unit)? = null
) {
    val isMetadataForCurrentSong = playbackMetadataMediaId == song.id
    // 只采用属于当前歌曲的波形，避免切歌瞬间把上一首的波形画到新歌上
    val waveformForCurrentSong = waveformPeaks?.takeIf { it.songId == song.id }?.peaks
    // ⚡ 渐变进度条（PlayerProgressStyle.GRADIENT）跟随播放器取色（封面取色），
    //   而非整个应用的主题色 —— 与其它进度条样式保持一致。
    val progressGradientColors = listOf(
        LocalMaterialTheme.current.primary,
        LocalMaterialTheme.current.secondary,
        LocalMaterialTheme.current.tertiary
    )
    val audioMimeType = if (isMetadataForCurrentSong) {
        playbackMetadataMimeType ?: song.mimeType
    } else {
        song.mimeType
    }
    val audioBitrate = if (isMetadataForCurrentSong) {
        playbackMetadataBitrate ?: song.bitrate
    } else {
        song.bitrate
    }
    val audioSampleRate = if (isMetadataForCurrentSong) {
        playbackMetadataSampleRate ?: song.sampleRate
    } else {
        song.sampleRate
    }
    val audioBitDepth = if (isMetadataForCurrentSong) {
        playbackMetadataBitDepth ?: songBitDepthFallback(song)
    } else {
        songBitDepthFallback(song)
    }

    PlayerProgressBarSection(
        songId = song.id,
        currentPositionProvider = currentPositionProvider,
        totalDurationValue = totalDurationValue,
        songDurationHintMs = song.duration,
        audioMimeType = audioMimeType,
        audioBitrate = audioBitrate,
        audioSampleRate = audioSampleRate,
        audioBitDepth = audioBitDepth,
        // 持久化标签仅在属于当前歌曲时使用，避免切歌后短暂显示上一首的音质标签
        persistedAudioMetaLabel = if (isMetadataForCurrentSong) playbackMetadataDisplayLabel else null,
        showAudioFileInfo = showPlayerFileInfo,
        onSeek = onSeek,
        expansionFractionProvider = expansionFractionProvider,
        isPlayingProvider = isPlayingProvider,
        currentSheetState = currentSheetState,
        activeTrackColor = progressActiveColor,
        inactiveTrackColor = playerOnBaseColor.copy(alpha = 0.2f),
        thumbColor = progressActiveColor,
        gradientColors = progressGradientColors,
        timeTextColor = playerOnBaseColor,
        allowRealtimeUpdates = allowRealtimeUpdates,
        isSheetDragGestureActive = isSheetDragGestureActive,
        loadingTweaks = loadingTweaks,
        progressStyle = progressStyle,
        progressThumbStyle = progressThumbStyle,
        rotateThumbWhenPlaying = rotateThumbWhenPlaying,
        waveformPeaks = waveformForCurrentSong,
        hasStemMix = stemMixJobId != null && onOpenStemMixer != null,
        onOpenStemMixer = if (stemMixJobId != null && onOpenStemMixer != null) {
            { onOpenStemMixer(stemMixJobId) }
        } else {
            null
        }
    )
}

private fun resolveQueueIndex(
    queue: ImmutableList<Song>,
    songId: String,
    currentMediaItemIndex: Int
): Int? {
    if (currentMediaItemIndex in queue.indices && queue[currentMediaItemIndex].id == songId) {
        return currentMediaItemIndex
    }
    return queue.indexOfFirst { it.id == songId }.takeIf { it >= 0 }
}

private fun predictSkipNextCarouselIndex(
    currentIndex: Int?,
    queue: ImmutableList<Song>,
    repeatMode: Int,
    isRemotePlaybackActive: Boolean
): Int? {
    if (isRemotePlaybackActive || queue.size <= 1) return null
    val safeCurrentIndex = currentIndex?.takeIf { it in queue.indices } ?: return null

    return when {
        safeCurrentIndex < queue.lastIndex -> safeCurrentIndex + 1
        repeatMode == Player.REPEAT_MODE_ALL -> 0
        else -> null
    }
}

private fun predictSkipPreviousCarouselIndex(
    currentIndex: Int?,
    queue: ImmutableList<Song>,
    currentPositionMs: Long,
    repeatMode: Int,
    isRemotePlaybackActive: Boolean
): Int? {
    if (isRemotePlaybackActive || queue.size <= 1) return null
    if (currentPositionMs > PREVIOUS_TRACK_RESTART_THRESHOLD_MS) return null
    val safeCurrentIndex = currentIndex?.takeIf { it in queue.indices } ?: return null

    return when {
        safeCurrentIndex > 0 -> safeCurrentIndex - 1
        repeatMode == Player.REPEAT_MODE_ALL -> queue.lastIndex
        else -> null
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun FullPlayerSongMetadataSection(
    song: Song,
    currentSongArtists: List<Artist>,
    loadingTweaks: FullPlayerLoadingTweaks,
    isSheetDragGestureActive: Boolean,
    expansionFractionProvider: () -> Float,
    currentSheetState: PlayerSheetState,
    currentQueueSourceName: String,
    placeholderColor: Color,
    placeholderOnColor: Color,
    isLandscape: Boolean,
    isRadioPlayback: Boolean = false,
    showLyricsButton: Boolean = true,
    onLyricsClick: () -> Unit,
    onCommentClick: () -> Unit,
    /** 右下角省略号：打开歌曲信息 */
    onShowSongInfo: () -> Unit = {},
    playerOnBaseColor: Color,
    playerViewModel: PlayerViewModel,
    gradientEdgeColor: Color,
    chipColor: Color,
    chipContentColor: Color,
    onQueueClick: () -> Unit,
    onArtistClick: () -> Unit,
    isPlayingProvider: () -> Boolean = { true }
) {
    val shouldDelay = loadingTweaks.delayAll || loadingTweaks.delaySongMetadata

    DelayedContent(
        shouldDelay = shouldDelay,
        showPlaceholders = loadingTweaks.showPlaceholders,
        applyPlaceholderDelayOnClose = loadingTweaks.applyPlaceholdersOnClose,
        switchOnDragRelease = loadingTweaks.switchOnDragRelease,
        isSheetDragGestureActive = isSheetDragGestureActive,
        sharedBoundsModifier = Modifier.fillMaxWidth().heightIn(min = 70.dp),
        expansionFractionProvider = expansionFractionProvider,
        isExpandedOverride = currentSheetState == PlayerSheetState.EXPANDED,
        normalStartThreshold = 0.20f,
        delayAppearThreshold = loadingTweaks.contentAppearThresholdPercent / 100f,
        delayCloseThreshold = 1f - (loadingTweaks.contentCloseThresholdPercent / 100f),
        placeholder = {
            if (loadingTweaks.transparentPlaceholders) {
                Box(Modifier.fillMaxWidth().height(70.dp))
            } else {
                MetadataPlaceholder(
                    expansionFractionProvider = expansionFractionProvider,
                    color = placeholderColor,
                    onColor = placeholderOnColor,
                    showQueueButtons = isLandscape
                )
            }
        }
    ) {
        // ⚡ 一起听：展示「我 + 一起听对象」的头像，点按查看完整成员列表
        val togetherState by playerViewModel.listenTogetherCoordinator.state
            .collectAsStateWithLifecycle()
        var showTogetherMembers by remember { mutableStateOf(false) }
        // ⚡ 取色：用封面派生的配色方案（LocalMaterialTheme = 专辑取色），与播放器其它元素同源。
        //   经典样式此前用的是 App 主题的灰色 surface，和播放器完全脱节。
        val togetherBadge: @Composable () -> Unit = {
            val albumScheme = LocalMaterialTheme.current
            ListenTogetherAvatarRow(
                state = togetherState,
                onClick = { showTogetherMembers = true },
                // ⚡ 限制最大宽度，避免挤掉左侧歌名（歌手名在剩余宽度里自动跑马灯滚动）
                modifier = Modifier.widthIn(max = 132.dp),
                containerColor = albumScheme.secondaryContainer.copy(alpha = 0.72f),
                contentColor = albumScheme.onSecondaryContainer
            )
        }
        // ⚡ 传统播放器（经典竖屏/横屏/平行布局）：一起听标签和歌词 / 省略号放在同一条
        //    水平线上（中心与右侧省略号对齐），不再挂在歌手行右下角（会和按钮行错位）。
        SongMetadataDisplaySection(
            modifier = Modifier
                .padding(start = 0.dp),
            onClickLyrics = onLyricsClick,
            showLyricsButton = showLyricsButton,
            onClickComment = onCommentClick,
            // ⚡ 与 Expressive 样式一致：省略号打开同一个歌曲操作菜单（PlayerMoreSheet），
            //   不再直接弹出歌曲信息卡片（信息卡片现在是菜单里的其中一项）
            onShowSongInfo = onShowSongInfo,
            isRadioPlayback = isRadioPlayback,
            song = song,
            currentSongArtists = currentSongArtists,
            expansionFractionProvider = expansionFractionProvider,
            textColor = playerOnBaseColor,
            artistTextColor = playerOnBaseColor.copy(alpha = 0.7f),
            playerViewModel = playerViewModel,
            gradientEdgeColor = gradientEdgeColor,
            chipColor = chipColor,
            chipContentColor = chipContentColor,
            currentQueueSourceName = currentQueueSourceName,
            showQueueButton = isLandscape,
            onClickQueue = onQueueClick,
            onClickArtist = onArtistClick,
            isPlayingProvider = isPlayingProvider,
            trailingArtistContent = if (togetherState.active) togetherBadge else null
        )

        if (showTogetherMembers && togetherState.active) {
            ListenTogetherMembersDialog(
                state = togetherState,
                onDismiss = { showTogetherMembers = false },
                onLeave = {
                    showTogetherMembers = false
                    playerViewModel.listenTogetherCoordinator.leaveRoom()
                }
            )
        }
    }
}

@Composable
private fun FullPlayerPortraitContent(
    paddingValues: PaddingValues,
    albumCoverSection: @Composable (Modifier) -> Unit,
    songMetadataSection: @Composable () -> Unit,
    playerProgressSection: @Composable () -> Unit,
    controlsSection: @Composable () -> Unit,
    downloadSection: @Composable () -> Unit = {},
    isRadioPlayback: Boolean = false
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        if (isRadioPlayback) {
            // 电台动态布局：封面占满剩余空间（保持正方形），底部信息/直播指示/控制自适应高度。
            // 手机、平板竖屏/横屏都按可用空间伸缩，不会溢出、不留大片空白。
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 封面：weight 占满剩余空间，正方形居中
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    albumCoverSection(
                        Modifier
                            .fillMaxSize()
                            .aspectRatio(1f)
                    )
                }
                // 底部：信息 + 直播指示 + 控制按钮，自适应高度
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    songMetadataSection()
                    playerProgressSection()
                    Spacer(Modifier.height(4.dp))
                    controlsSection()
                }
            }
        } else {
        val totalHeight = maxHeight
        val totalWidth = maxWidth
        
        // 封面左右留白
        val coverHorizontalPadding = 12.dp
        
        // 歌曲信息和进度条区域需要的高度
        val metadataProgressHeight = 100.dp
        
        // 播放控制区域需要的最低高度（播放按钮 + 底部切换行 + 间距）
        // FullPlayerControlsSection 内部使用 180dp 固定高度
        val controlsSectionMinHeight = 180.dp
        
        // 整个底部区域的最低高度（确保收藏那三个按钮不被挤出屏幕）
        val bottomMinHeight = metadataProgressHeight + controlsSectionMinHeight + 20.dp
        
        // 方法一：封面边长 = 屏幕高度 - 底部区域最低高度
        val coverSizeMethod1 = (totalHeight - bottomMinHeight).coerceAtLeast(100.dp)
        
        // 方法二：封面边长 = 屏幕宽度 - 左右留白
        val coverSizeMethod2 = totalWidth - coverHorizontalPadding * 2
        
        // 决策规则：
        // 如果方法一 > 方法二，采用方法二，多余空间由封面区吸收（居中留白）
        // 如果方法二 > 方法一，采用方法一，防止按钮被挤出
        val coverSize: Dp = if (coverSizeMethod1 > coverSizeMethod2) {
            coverSizeMethod2
        } else {
            coverSizeMethod1
        }
        
        // 水平padding
        val horizontalPadding = 16.dp
        
        // ⚡ 底部区域不再用 SpaceBetween 硬撑固定高度：长屏时剩余空间会被灌进底部，
        //    导致「进度条与播放控制按钮之间出现大空白」。改为封面区 weight(1f) 吸收
        //    全部多余空间（封面居中，留白均匀分布在封面上下），底部内容自然高度紧凑排列。
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 封面区域 - 吸收剩余空间，封面居中
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                albumCoverSection(Modifier.size(coverSize))
            }
            
            // 底部信息 + 控制区域 - 自然高度，无中间留白
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                songMetadataSection()
                playerProgressSection()
                Spacer(Modifier.height(4.dp))
                controlsSection()
            }
        }
        } // end else (普通歌曲布局)
    }
}

/**
 * Expressive 播放器布局（移植自 Rhythm 的 expressive player，默认主题）：
 * - 大方形封面居上（播放时 1.0 / 暂停时缩小的 MediumBouncy 弹簧缩放）
 * - 超大 Black 字重标题（按队列方向横向滑入）+ 中等字重歌手（可点击）
 * - 控制卡片（圆角 32dp）：第一行 = 宽播放/暂停键 + 下一曲；第二行 = 上一曲 + 进度区
 * - 底部功能胶囊：收藏 / 随机 / 循环 / 歌词 / 下载 / 评论（电台时隐藏随机、循环；队列按钮由顶部工具栏提供）
 */
@Composable
private fun FullPlayerExpressiveContent(
    paddingValues: PaddingValues,
    /** 一起听头像条（我 + 一起听对象）；未开启一起听时为 null */
    listenTogetherBadge: (@Composable () -> Unit)? = null,
    /** 右下角省略号：打开歌曲信息 */
    onShowSongInfo: () -> Unit = {},
    song: Song,
    songArtists: List<Artist>,
    currentQueueIndex: Int?,
    albumCoverSection: @Composable (Modifier) -> Unit,
    isPlayingProvider: () -> Boolean,
    isRadioPlayback: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    playerProgressSection: @Composable () -> Unit,
    isShuffleEnabledProvider: () -> Boolean,
    onShuffleToggle: () -> Unit,
    repeatModeProvider: () -> Int,
    onRepeatToggle: () -> Unit,
    isFavoriteProvider: () -> Boolean,
    onFavoriteToggle: () -> Unit,
    onLyricsClick: () -> Unit,
    onArtistClick: () -> Unit,
    transportFlatStyle: Boolean,
    playerAccentBackground: Boolean,
    /** ⚡ 控制按钮玻璃模糊背景（中性容器半透明 + Haze 背景模糊） */
    playerGlassControls: Boolean = false,
    playerMergeControls: Boolean,
    playerOnBaseColor: Color,
    playerAccentColor: Color,
    playerOnAccentColor: Color,
    // ⚡ 倍速：Expressive 布局此前完全没有倍速按钮，补齐后可受「显示播放倍速按钮」开关控制
    playbackSpeed: Float = 1f,
    showSpeedButton: Boolean = true,
    onSpeedToggle: () -> Unit = {},
    onSpeedSet: (Float) -> Unit = {},
    pitchFollowSpeed: Boolean = true,
    onPitchFollowSpeedToggle: (Boolean) -> Unit = {},
    // ⚡ 独立变调：变速/变调分离（联动开启时跟随倍速）
    playbackPitch: Float = 1f,
    onPitchSet: (Float) -> Unit = {},
    // ⚡ 经典大播放胶囊圆角（按钮半高的百分比，100 = 完整胶囊旧行为）
    classicPlayCornerPercent: Int = 100,
    // ⚡ 无色块扩展：播放胶囊恢复强调色背景 / 功能排图标化
    flatPlayButtonBackground: Boolean = false,
    flatFunctionRowIconOnly: Boolean = false,
    // ⚡ 平行布局下右侧已是歌词面板，此处隐藏歌词按钮（与平行布局的 metadata 处理一致）
    showLyricsButton: Boolean = true,
    // ⚡ 下载按钮：与经典控制栏一致（仅在线歌曲显示，含进度/完成/失败三态）
    isOnlineSong: Boolean = false,
    onDownloadClick: () -> Unit = {},
    downloadProgress: Float? = null,
    isDownloadComplete: Boolean = false,
    isDownloadFailed: Boolean = false,
    // ⚡ 评论按钮：仅网易云 / B 站来源歌曲显示
    showCommentButton: Boolean = false,
    onCommentClick: () -> Unit = {},
    // ⚡ 加载状态指示（与经典 metadata 区块一致）：缓冲中显示 LoadingIndicator，
    //    DFF 等转码时显示进度胶囊
    isBuffering: Boolean = false,
    isTranscoding: Boolean = false,
    transcodeProgressPercent: Int = 0,
    // ⚡ 图形库（设置页可切换）：播放器封面 / 上一曲·下一曲按钮
    playerArtShape: Shape = ExpressiveShapes.PlayerArt,
    playerControlsShape: Shape = ExpressiveShapes.PlayerControls
) {
    val isPlaying = isPlayingProvider()
    var showSpeedSheet by remember { mutableStateOf(false) }
    // Rhythm：播放 1.0 / 暂停 0.85，MediumBouncy + Low stiffness 弹簧（叠加封面自身暂停缩放）
    val artworkScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.85f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "ExpressiveArtworkScale"
    )

    // 队列方向：决定标题滑入方向（下一曲从右滑入，上一曲从左滑入）
    val lastQueueIndexState = remember { mutableIntStateOf(Int.MIN_VALUE) }
    val queueDirection = remember(currentQueueIndex) {
        val last = lastQueueIndexState.intValue
        lastQueueIndexState.intValue = currentQueueIndex ?: 0
        if (last == Int.MIN_VALUE || (currentQueueIndex ?: 0) >= last) 1 else -1
    }

    // Rhythm：标题按长度自适应字号 + 紧字距
    val titleLength = song.title.length
    val titleTextStyle = when {
        titleLength > 32 -> MaterialTheme.typography.headlineSmall
        titleLength > 24 -> MaterialTheme.typography.headlineMedium
        else -> MaterialTheme.typography.displaySmall
    }.copy(fontWeight = FontWeight.Black, letterSpacing = when {
        titleLength > 32 -> (-0.6).sp
        titleLength > 24 -> (-1.0).sp
        else -> (-1.5).sp
    })

    val artistLabel = songArtists.firstOrNull()?.name?.takeIf { it.isNotBlank() } ?: song.artist

    // ⚡ 无色块样式下可让播放/暂停胶囊恢复强调色背景（设置开关）
    val playContainer = when {
        !transportFlatStyle -> playerAccentColor
        flatPlayButtonBackground -> playerAccentColor
        else -> Color.Transparent
    }
    val playContent = if (transportFlatStyle && !flatPlayButtonBackground) {
        playerOnBaseColor
    } else {
        playerOnAccentColor
    }
    val skipContainer = if (transportFlatStyle) {
        Color.Transparent
    } else if (playerAccentBackground) {
        // 强调色背景：切换圆钮改用强调色玻璃（对应 Rhythm accentGlass）
        playerAccentColor.copy(alpha = 0.18f)
    } else {
        LocalMaterialTheme.current.secondaryFixedDim
    }
    val skipContent = if (transportFlatStyle) playerOnBaseColor else LocalMaterialTheme.current.onSecondaryFixed
    val cardColor = if (playerAccentBackground) {
        // 强调色背景：Rhythm 会**去掉控件卡 Surface**，控件直接铺在强调色背景上
        Color.Transparent
    } else {
        playerOnBaseColor.copy(alpha = 0.08f)
    }

    // ⚡ 玻璃控制按钮（设置项）：中性容器改半透明 + 真实背景模糊（Haze，模糊的是播放器
    //    背景本身）—— 播放/暂停键仍保留强调色，与任意主题 / 背景样式自由组合。
    val glassModifier = if (playerGlassControls) {
        Modifier.hazeEffect(
            state = MainActivity.LocalHazeState.current,
            style = HazeMaterials.ultraThin()
        ) {
            blurRadius = 30.dp
        }
    } else {
        Modifier
    }
    val effectiveSkipContainer = if (playerGlassControls) playerOnBaseColor.copy(alpha = 0.12f) else skipContainer
    val effectiveCardColor = if (playerGlassControls) playerOnBaseColor.copy(alpha = 0.10f) else cardColor

    // 底部功能按钮组 —— 对齐 Rhythm Expressive 截图：
    // 等宽圆角方形按钮（外角 22dp / 内角 13.2dp），节间距 2dp。
    // 顺序：倍速（可选，仍在组内）/ 歌词·评论 / 点赞 / 随机 / 循环 / 更多
    val functionPillRow: @Composable () -> Unit = {
        val favorite = isFavoriteProvider()
        val hasSpeedChip = !isRadioPlayback && showSpeedButton
        val hasLyrics = showLyricsButton
        val hasTransportExtras = !isRadioPlayback
        // 评论入口并进「歌词」按钮：长按打开（网易云走 CommentSheet、B 站走 BilibiliCommentSheet）
        val hasComments = !isRadioPlayback &&
            (resolveCommentSongId(song).isNotBlank() || !song.resolveBilibiliBvid().isNullOrBlank())
        // 合并按钮本身看不出「长按」：第一次点歌词时提示一次，之后不再打扰
        val hintContext = LocalContext.current
        val latestLyricsClick = rememberUpdatedState(onLyricsClick)
        val lyricsHintText = stringResource(R.string.expressive_lyrics_long_press_comment)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 倍速（可选）：仍在按钮组里，只把外观统一成同款圆角方形
            if (hasSpeedChip) {
                val isSpeedActive = playbackSpeed != 1f
                ExpressivePillButton(
                    onClick = onSpeedToggle,
                    onLongClick = { showSpeedSheet = true },
                    isFirst = true,
                    isLast = false,
                    glowEnabled = playerGlassControls,
                    glowColor = playerOnBaseColor,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    Text(
                        text = formatPlaybackSpeed(playbackSpeed),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (isSpeedActive) playerAccentColor else playerOnBaseColor.copy(alpha = 0.85f)
                    )
                }
            }
            // 歌词·评论（点按打开歌词；长按打开评论，仅当前来源支持时）
            if (hasLyrics) {
                ExpressivePillButton(
                    onClick = {
                        if (hasComments) {
                            val prefs = hintContext.getSharedPreferences(
                                "player_hints",
                                Context.MODE_PRIVATE
                            )
                            if (!prefs.getBoolean("lyrics_comment_hint_shown", false)) {
                                prefs.edit().putBoolean("lyrics_comment_hint_shown", true).apply()
                                Toast.makeText(hintContext, lyricsHintText, Toast.LENGTH_SHORT).show()
                            }
                        }
                        latestLyricsClick.value()
                    },
                    onLongClick = if (hasComments) onCommentClick else null,
                    onLongClickLabel = if (hasComments) lyricsHintText else null,
                    isFirst = !hasSpeedChip,
                    isLast = false,
                    glowEnabled = playerGlassControls,
                    glowColor = playerOnBaseColor,
                    modifier = Modifier.weight(1f).fillMaxHeight().bitFocusable("player.lyrics")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Subtitles,
                        contentDescription = stringResource(R.string.lyrics),
                        tint = playerOnBaseColor.copy(alpha = 0.75f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            // 点赞 —— 图标对齐截图（大拇指），执行的动作仍是「收藏」
            ExpressivePillButton(
                onClick = onFavoriteToggle,
                isFirst = !hasSpeedChip && !hasLyrics,
                isLast = !hasTransportExtras,
                glowEnabled = playerGlassControls,
                glowColor = playerOnBaseColor,
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Icon(
                    imageVector = Icons.Rounded.ThumbUp,
                    contentDescription = stringResource(R.string.cd_favorite),
                    tint = if (favorite) MaterialTheme.colorScheme.error else playerOnBaseColor.copy(alpha = 0.75f),
                    modifier = Modifier.size(22.dp)
                )
            }
            if (hasTransportExtras) {
                // 随机
                ExpressivePillButton(
                    onClick = onShuffleToggle,
                    isFirst = false,
                    isLast = false,
                    glowEnabled = playerGlassControls,
                    glowColor = playerOnBaseColor,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = stringResource(R.string.queue_cd_toggle_shuffle_action),
                        tint = if (isShuffleEnabledProvider()) playerAccentColor else playerOnBaseColor.copy(alpha = 0.75f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                // 循环
                ExpressivePillButton(
                    onClick = onRepeatToggle,
                    isFirst = false,
                    isLast = false,
                    glowEnabled = playerGlassControls,
                    glowColor = playerOnBaseColor,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    val repeatMode = repeatModeProvider()
                    Icon(
                        imageVector = if (repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = stringResource(R.string.cd_repeat),
                        tint = if (repeatMode != 0) playerAccentColor else playerOnBaseColor.copy(alpha = 0.75f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                // 更多（歌曲操作菜单）
                ExpressivePillButton(
                    onClick = onShowSongInfo,
                    isFirst = false,
                    isLast = true,
                    glowEnabled = playerGlassControls,
                    glowColor = playerOnBaseColor,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.player_cd_song_info),
                        tint = playerOnBaseColor.copy(alpha = 0.75f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }

    // ⚡ 加载状态指示（缓冲/转码）：与经典样式同一 PlayerLoadingStateChip，
    //   缓冲显示 LoadingIndicator、转码显示进度；放在控制卡行内，不引起纵向布局跳动
    val loadingStateChip: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = isBuffering || isTranscoding,
            enter = scaleIn(
                initialScale = 0.85f,
                animationSpec = tween(
                    durationMillis = 400,
                    delayMillis = 80,
                    easing = FastOutSlowInEasing
                )
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = 300,
                    delayMillis = 80
                )
            ),
            exit = scaleOut(
                targetScale = 0.85f,
                animationSpec = tween(
                    durationMillis = 300,
                    easing = FastOutSlowInEasing
                )
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = 200
                )
            )
        ) {
            PlayerLoadingStateChip(
                isTranscoding = isTranscoding,
                transcodeProgressPercent = transcodeProgressPercent,
                chipColor = playerOnBaseColor.copy(alpha = 0.10f),
                chipContentColor = playerAccentColor
            )
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues),
        contentAlignment = Alignment.Center
    ) {
        // ⚡ 平板横屏下 Expressive 铺满整屏会把标题/控制卡片拉得过宽 → 限制内容最大宽度并居中
        val contentMaxWidth = 640.dp
        // 封面尺寸计算与经典布局一致：高度余量 vs 宽度余量取小
        val totalHeight = maxHeight
        val totalWidth = if (maxWidth < contentMaxWidth) maxWidth else contentMaxWidth
        val coverHorizontalPadding = 12.dp
        val metadataControlsHeight = 320.dp
        val coverSizeMethod1 = (totalHeight - metadataControlsHeight).coerceAtLeast(100.dp)
        val coverSizeMethod2 = totalWidth - coverHorizontalPadding * 2
        val coverSize: Dp = if (coverSizeMethod1 > coverSizeMethod2) coverSizeMethod2 else coverSizeMethod1
        // Rhythm：控制按钮尺寸随屏宽自适应（0.18f，44-72dp）
        val controlButtonSize = (totalWidth * 0.18f).coerceIn(44.dp, 72.dp)

        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = contentMaxWidth)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 封面区：吸收剩余空间，居中，带播放态缩放
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                BoxWithConstraints(contentAlignment = Alignment.Center) {
                    // ⚡ 高度不足时（如平板横屏）收缩封面，避免溢出被裁切
                    val fittedCoverSize = minOf(coverSize, maxWidth, maxHeight)
                    Box(
                        modifier = Modifier
                            .size(fittedCoverSize)
                            .graphicsLayer {
                                scaleX = artworkScale
                                scaleY = artworkScale
                            }
                            // Rhythm Expressive Shapes：大封面形状来自图形库设置
                            .clip(playerArtShape)
                    ) {
                        albumCoverSection(Modifier.fillMaxSize())
                    }
                }
            }

            // 底部：标题 / 控制卡片 / 功能胶囊
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 12.dp)
            ) {
                // 超大标题 + 歌手（按队列方向滑动切换）
                AnimatedContent(
                    targetState = song,
                    transitionSpec = {
                        (slideInHorizontally(tween(420, easing = FastOutSlowInEasing)) { fullWidth -> fullWidth * queueDirection } +
                            fadeIn(tween(380, easing = FastOutSlowInEasing))).togetherWith(
                            slideOutHorizontally(tween(420, easing = FastOutSlowInEasing)) { fullWidth -> -fullWidth * queueDirection } +
                                fadeOut(tween(320))
                        )
                    },
                    modifier = Modifier.fillMaxWidth().clipToBounds(),
                    // Rhythm：merge 模式（默认）标题/歌手居中，非 merge 左对齐
                    contentAlignment = if (playerMergeControls) Alignment.Center else Alignment.CenterStart,
                    label = "ExpressiveSongInfoSlide"
                ) { targetSong ->
                    Column {
                        Text(
                            text = targetSong.title,
                            style = titleTextStyle.copy(color = playerOnBaseColor),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (playerMergeControls) TextAlign.Center else TextAlign.Start,
                            modifier = Modifier.fillMaxWidth()
                        )
                        // ⚡ 一起听头像条与歌手同排：不再独占一行，既不增加纵向高度
                        //   （高度紧张时会把底部控件挤出屏幕造成重叠），也不会与其它元素打架
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (playerMergeControls) Arrangement.Center else Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = artistLabel,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = playerOnBaseColor.copy(alpha = 0.72f)
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clipToBounds()
                                    .clickable(onClick = onArtistClick)
                                    .padding(top = 2.dp)
                            )
                            if (listenTogetherBadge != null) {
                                Spacer(Modifier.width(10.dp))
                                listenTogetherBadge()
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // 控制卡片（Rhythm：圆角 32dp Surface，播放+下一曲 / 上一曲+进度 两行）
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = effectiveCardColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(glassModifier)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                // Rhythm：控件卡内边距 20dp（accent 模式下左右 20 / 顶部 8）
                                start = 20.dp,
                                end = 20.dp,
                                top = if (playerAccentBackground) 8.dp else 20.dp,
                                bottom = if (isRadioPlayback) 20.dp else 8.dp
                            )
                    ) {
                        // 播放/暂停胶囊的按下动画 —— 1:1 复刻 Rhythm RhythmPlayButton：
                        // 只有圆角形变（胶囊 → 收掉 18dp），不缩放、不换底色、不动文字；
                        // 抬手后再锁 120ms，让形变靠同一根 spring 自然回弹。
                        val playInteraction = remember { MutableInteractionSource() }
                        val playPressed by playInteraction.collectIsPressedAsState()
                        var playTapped by remember { mutableStateOf(false) }
                        val playScope = rememberCoroutineScope()
                        val playHaptic = LocalHapticFeedback.current
                        val playVisualActive = playPressed || playTapped
                        val playCornerCut by animateDpAsState(
                            targetValue = if (playVisualActive) 18.dp else 0.dp,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "playBtnCorner"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 宽播放/暂停按钮（Rhythm 特征：weight(1f) 的文字胶囊，headlineMedium Black，无图标）
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(controlButtonSize)
                                    // ⚡ 圆角可调（设置 → 外观 → 播放器按钮）：100% = 完整胶囊
                                    //（旧行为），0% = 方角；按下形变（playCornerCut）叠加其上。
                                    .clip(
                                        RoundedCornerShape(
                                            (((controlButtonSize / 2) * (classicPlayCornerPercent / 100f)) -
                                                playCornerCut).coerceAtLeast(0.dp)
                                        )
                                    )
                                    .background(playContainer)
                                    .clickable(
                                        interactionSource = playInteraction,
                                        indication = LocalIndication.current,
                                        onClick = {
                                            playScope.launch {
                                                playTapped = true
                                                delay(120)
                                                playTapped = false
                                            }
                                            playHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onPlayPause()
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.Black,
                                        fontSize = 28.sp
                                    ),
                                    color = playContent
                                )
                            }
                            if (!isRadioPlayback) {
                                ExpressiveTransportButton(
                                    icon = Icons.Rounded.SkipNext,
                                    contentDescription = stringResource(R.string.next_track),
                                    size = controlButtonSize,
                                    container = effectiveSkipContainer,
                                    content = skipContent,
                                    glassModifier = glassModifier,
                                    shape = playerControlsShape,
                                    onClick = onNext
                                )
                            } else {
                                // ⚡ 电台模式没有进度行：加载指示放在播放行末尾
                                loadingStateChip()
                            }
                        }

                        if (!isRadioPlayback) {
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ExpressiveTransportButton(
                                    icon = Icons.Rounded.SkipPrevious,
                                    contentDescription = stringResource(R.string.previous_track),
                                    size = controlButtonSize,
                                    container = effectiveSkipContainer,
                                    content = skipContent,
                                    glassModifier = glassModifier,
                                    shape = playerControlsShape,
                                    onClick = onPrevious
                                )
                                // 进度区：复用现有进度条（含时间标签 / 音质信息 / 拖动 seek）
                                Box(modifier = Modifier.weight(1f)) {
                                    playerProgressSection()
                                }
                                // ⚡ 加载状态指示（缓冲/转码）：与经典样式一致，紧跟进度条
                                loadingStateChip()
                            }
                        }
                        if (playerMergeControls) {
                            // 合并控件：功能胶囊直接嵌入控制卡片（模仿 Rhythm merge controls）
                            Spacer(Modifier.height(4.dp))
                            functionPillRow()
                        }
                    }
                }

                if (!playerMergeControls) {
                    Spacer(Modifier.height(12.dp))

                    // 底部功能胶囊（Rhythm：grouped pill，外圆角 22dp = 高度/2）
                    // ⚡ 无色块样式扩展：图标化选项把整条胶囊卡背景去掉，只留一排图标
                    val functionRowIconOnly = transportFlatStyle && flatFunctionRowIconOnly
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = if (functionRowIconOnly) Color.Transparent else effectiveCardColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (functionRowIconOnly) Modifier else glassModifier)
                    ) {
                        functionPillRow()
                    }
                }
            }
        }
    }

    // ⚡ 倍速详细调节弹窗（长按倍速按钮弹出），与经典控制栏复用同一弹窗
    if (showSpeedSheet) {
        PlaybackSpeedSheet(
            playbackSpeed = playbackSpeed,
            onSpeedSet = onSpeedSet,
            pitchFollowSpeed = pitchFollowSpeed,
            onPitchFollowSpeedToggle = onPitchFollowSpeedToggle,
            playbackPitch = playbackPitch,
            onPitchSet = onPitchSet,
            onDismiss = { showSpeedSheet = false }
        )
    }
}

/**
 * Expressive 上一曲/下一曲按钮（1:1 对齐 Rhythm `RhythmControlButton`）：
 * MaterialShapes COOKIE_12 形状（Rhythm 默认），按下缩放 0.92（MediumBouncy/Low）。
 */
@Composable
private fun ExpressiveTransportButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    size: androidx.compose.ui.unit.Dp,
    container: Color,
    content: Color,
    glassModifier: Modifier = Modifier,
    shape: Shape = ExpressiveShapes.PlayerControls,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "ExpressiveTransportScale"
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(container)
            .then(glassModifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = content,
            modifier = Modifier.size(size * 0.45f)
        )
    }
}

/**
 * Expressive 底部按钮组里的单颗按钮（对位 Rhythm `RhythmDetailActionButton`）：
 * 静止时**外侧**圆角 22dp（= 高度一半）、**内侧** 13.2dp（= 高度 30%）；
 * 按下时外侧圆角收到 13.2dp（spring MediumBouncy/Medium），抬手后再锁 120ms 回弹。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExpressivePillButton(
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    glowEnabled: Boolean,
    glowColor: Color,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var isTapped by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val visualActive = isPressed || isTapped

    val innerCorner = 13.2.dp
    val outerCorner by animateDpAsState(
        targetValue = if (visualActive) innerCorner else 22.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "expressivePillCorner"
    )
    val shape = RoundedCornerShape(
        topStart = if (isFirst) outerCorner else innerCorner,
        bottomStart = if (isFirst) outerCorner else innerCorner,
        topEnd = if (isLast) outerCorner else innerCorner,
        bottomEnd = if (isLast) outerCorner else innerCorner
    )
    val glow by animateFloatAsState(
        targetValue = if (isPressed && glowEnabled) 1f else 0f,
        animationSpec = if (isPressed && glowEnabled) tween(durationMillis = 140) else tween(durationMillis = 420),
        label = "expressivePillGlow"
    )
    Box(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                // ⚡ 光晕 Brush 在 cache 阶段建一次；发光强度改由 drawCircle 的
                //    alpha 承载（premultiplied 下与逐帧重建 Brush 完全等价），
                //    按压动画期间不再每帧分配 listOf + radialGradient。
                val glowCenter = Offset(size.width / 2f, size.height / 2f)
                val glowRadius = maxOf(size.width, size.height) * 0.78f
                val glowBrush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = 0.45f),
                        glowColor.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = glowCenter,
                    radius = glowRadius
                )
                onDrawBehind {
                    if (glow > 0f) {
                        drawCircle(
                            brush = glowBrush,
                            radius = glowRadius,
                            center = glowCenter,
                            alpha = glow
                        )
                    }
                }
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = if (glowEnabled) null else LocalIndication.current,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick?.let { action ->
                    {
                        scope.launch {
                            isTapped = true
                            delay(120)
                            isTapped = false
                        }
                        action()
                    }
                },
                onClick = {
                    scope.launch {
                        isTapped = true
                        delay(120)
                        isTapped = false
                    }
                    onClick()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * ⚡ 玻璃质感图标按钮：开启玻璃时无默认涟漪，改为按下从中心扩散的「水波纹」高光；
 * 未开启时保持与 IconButton 一致（默认涟漪）。
 */
@Composable
private fun GlassPillIconButton(
    onClick: () -> Unit,
    glowEnabled: Boolean,
    glowColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val glow by animateFloatAsState(
        targetValue = if (isPressed && glowEnabled) 1f else 0f,
        animationSpec = if (isPressed && glowEnabled) tween(durationMillis = 140) else tween(durationMillis = 420),
        label = "pillPressGlow"
    )
    Box(
        modifier = modifier
            .clip(CircleShape)
            .drawWithCache {
                // ⚡ 光晕 Brush 在 cache 阶段建一次；发光强度改由 drawCircle 的
                //    alpha 承载（premultiplied 下与逐帧重建 Brush 完全等价），
                //    按压动画期间不再每帧分配 listOf + radialGradient。
                val glowCenter = Offset(size.width / 2f, size.height / 2f)
                val glowRadius = maxOf(size.width, size.height) * 0.78f
                val glowBrush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = 0.45f),
                        glowColor.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = glowCenter,
                    radius = glowRadius
                )
                onDrawBehind {
                    if (glow > 0f) {
                        drawCircle(
                            brush = glowBrush,
                            radius = glowRadius,
                            center = glowCenter,
                            alpha = glow
                        )
                    }
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = if (glowEnabled) null else LocalIndication.current,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun FullPlayerLandscapeContent(
    paddingValues: PaddingValues,
    albumCoverSection: @Composable (Modifier) -> Unit,
    songMetadataSection: @Composable () -> Unit,
    playerProgressSection: @Composable () -> Unit,
    controlsSection: @Composable () -> Unit,
    downloadSection: @Composable () -> Unit = {},
    isRadioPlayback: Boolean = false
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isRadioPlayback) {
            // 电台播放器精简布局：上面封面，下面信息 + 收藏 + 暂停（无热门电台列表）
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                albumCoverSection(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                songMetadataSection()
                controlsSection()
            }
        } else {
            val spacing = 9.dp
            // 左右两栏各占一半宽度；左侧封面为正方形，
            // 边长 = min(单栏宽度, 行高)。右侧所有内容高度不得超过该边长。
            val coverWidth = (maxWidth - spacing) / 2
            val coverSize = minOf(coverWidth, maxHeight)

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                albumCoverSection(
                    Modifier
                        .fillMaxHeight()
                        .weight(1f)
                )
                Spacer(Modifier.width(spacing))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .height(coverSize),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    songMetadataSection()
                    playerProgressSection()
                    controlsSection()
                }
            }
        }
    }
}

/**
 * 播放加载状态胶囊：缓冲时显示 LoadingIndicator；DFF 等转码时显示进度条 + 百分比。
 * 经典样式（歌曲信息旁）与 Expressive 样式（控制卡进度行）共用，保持两套布局行为一致。
 */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PlayerLoadingStateChip(
    isTranscoding: Boolean,
    transcodeProgressPercent: Int,
    chipColor: Color,
    chipContentColor: Color,
    modifier: Modifier = Modifier
) {
    if (isTranscoding) {
        Surface(
            shape = CircleShape,
            color = chipColor,
            modifier = modifier.padding(end = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LoadingIndicator(
                    modifier = Modifier.size(20.dp),
                    color = chipContentColor
                )
                LinearProgressIndicator(
                    progress = { transcodeProgressPercent / 100f },
                    modifier = Modifier.width(60.dp).height(4.dp),
                    color = chipContentColor,
                    trackColor = chipContentColor.copy(alpha = 0.3f)
                )
                Text(
                    text = "$transcodeProgressPercent%",
                    style = MaterialTheme.typography.labelSmall,
                    color = chipContentColor
                )
            }
        }
    } else {
        Surface(
            shape = CircleShape,
            color = chipColor,
            modifier = modifier.padding(end = 8.dp)
        ) {
            Box(
                modifier = Modifier.padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                LoadingIndicator(
                    modifier = Modifier.size(28.dp),
                    color = chipContentColor
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SongMetadataDisplaySection(
    song: Song?,
    currentSongArtists: List<Artist>,
    expansionFractionProvider: () -> Float,
    textColor: Color,
    artistTextColor: Color,
    gradientEdgeColor: Color,
    playerViewModel: PlayerViewModel,
    chipColor: Color,
    chipContentColor: Color,
    onClickLyrics: () -> Unit,
    showLyricsButton: Boolean = true,
    showQueueButton: Boolean,
    onClickQueue: () -> Unit,
    onClickArtist: () -> Unit,
    onClickComment: () -> Unit,
    /** 右下角省略号：打开歌曲信息 */
    onShowSongInfo: () -> Unit = {},
    currentQueueSourceName: String,
    modifier: Modifier = Modifier,
    isPlayingProvider: () -> Boolean = { true },
    isRadioPlayback: Boolean = false,
    /** 歌手行右侧的附加内容（传统播放器下挂「一起听」标签） */
    trailingArtistContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 70.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        song?.let { currentSong ->
            PlayerSongInfo(
                title = currentSong.title,
                artist = currentSong.displayArtist,
                artistId = currentSong.artistId,
                artists = currentSongArtists,
                expansionFractionProvider = expansionFractionProvider,
                textColor = textColor,
                artistTextColor = artistTextColor,
                gradientEdgeColor = gradientEdgeColor,
                playerViewModel = playerViewModel,
                onClickArtist = onClickArtist,
                currentQueueSourceName = currentQueueSourceName,
                modifier = Modifier
                    .weight(1f)
                    .align(Alignment.CenterVertically),
                isPlayingProvider = isPlayingProvider,
                songId = currentSong.id,
                songNeteaseId = currentSong.neteaseId,
                songContentUriString = currentSong.contentUriString
            )
        }
        
        val stablePlayerState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
        val isBuffering = stablePlayerState.isBuffering
        val isTranscoding = stablePlayerState.isTranscoding

        AnimatedVisibility(
            visible = isBuffering || isTranscoding,
            enter = scaleIn(
                initialScale = 0.85f,
                animationSpec = tween(
                    durationMillis = 400,
                    delayMillis = 80,
                    easing = FastOutSlowInEasing
                )
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = 300,
                    delayMillis = 80
                )
            ),
            exit = scaleOut(
                targetScale = 0.85f,
                animationSpec = tween(
                    durationMillis = 300,
                    easing = FastOutSlowInEasing
                )
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = 200
                )
            )
        ) {
            PlayerLoadingStateChip(
                isTranscoding = isTranscoding,
                transcodeProgressPercent = stablePlayerState.transcodeProgressPercent,
                chipColor = chipColor,
                chipContentColor = chipContentColor
            )
        }

        // ⚡ 一起听标签：和歌词 / 省略号放在同一行（Row 垂直居中），中心与右侧省略号对齐；
        //   不再挂在歌手行右下角（和按钮行错位、看起来像浮在文字行上）。
        trailingArtistContent?.invoke()

        if (showQueueButton) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isRadioPlayback && showLyricsButton) {
                    Box(
                        modifier = Modifier
                            .size(height = 42.dp, width = 50.dp)
                            .bitFocusable("player.lyrics")
                            .clip(
                                RoundedCornerShape(
                                    topStart = 50.dp,
                                    topEnd = 6.dp,
                                    bottomStart = 50.dp,
                                    bottomEnd = 6.dp
                                )
                            )
                            .background(chipColor)
                            .clickable { onClickLyrics() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.rounded_lyrics_24),
                            contentDescription = stringResource(R.string.presentation_batch_g_player_cd_lyrics),
                            tint = chipContentColor
                        )
                    }
                }
                // ⚡ 评论已移入「省略号」打开的歌曲操作菜单（见 FullPlayerContent 的 PlayerMoreSheet），
                //    这里不再单独占一个胶囊位
                // ⚡ 省略号：打开歌曲操作菜单（保持与相邻胶囊同高同宽）
                Box(
                    modifier = Modifier
                        .size(height = 42.dp, width = 50.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(chipColor)
                        .clickable { onShowSongInfo() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.player_cd_song_info),
                        tint = chipContentColor
                    )
                }
                // 播放列表按钮（广播电台播放时不显示：实时流没有播放列表）
                if (!isRadioPlayback) {
                    Box(
                        modifier = Modifier
                            .size(height = 42.dp, width = 50.dp)
                            .bitFocusable("player.queue")
                            .clip(
                                RoundedCornerShape(
                                    topStart = 6.dp,
                                    topEnd = 50.dp,
                                    bottomStart = 6.dp,
                                    bottomEnd = 50.dp
                                )
                            )
                            .background(chipColor)
                            .clickable { onClickQueue() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.rounded_queue_music_24),
                            contentDescription = stringResource(R.string.presentation_batch_g_player_cd_queue),
                            tint = chipContentColor
                        )
                    }
                }
            }
        } else {
            // Portrait Mode: Lyrics + Comment buttons side by side (Queue is in TopBar)
            if (isRadioPlayback) {
                // 广播电台：歌词/评论等在线功能不可用，显示 LIVE 直播徽标
                RadioLiveBadge(
                    chipColor = chipColor,
                    chipContentColor = chipContentColor
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showLyricsButton) {
                        FilledIconButton(
                            modifier = Modifier
                                .size(width = 48.dp, height = 48.dp)
                                .bitFocusable("player.lyrics"),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = chipColor,
                                contentColor = chipContentColor
                            ),
                            onClick = onClickLyrics,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.rounded_lyrics_24),
                                contentDescription = stringResource(R.string.presentation_batch_g_player_cd_lyrics)
                            )
                        }
                    }
                    // ⚡ 评论入口统一收进「省略号 → 歌曲操作菜单」（PlayerMoreSheet）：
                    //    之前 Expressive 布局已经不再显示评论按钮，但经典竖屏/横屏布局还留着，
                    //    一起听等场景下这个按钮又冒出来，和整体不一致。这里也不再渲染。
                    //    需要看评论：点右下角省略号 → 评论。
                    // ⚡ 右下角省略号：查看歌曲信息
                    FilledIconButton(
                        modifier = Modifier
                            .size(width = 48.dp, height = 48.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = chipColor,
                            contentColor = chipContentColor
                        ),
                        onClick = onShowSongInfo,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.player_cd_song_info)
                        )
                    }
                }
            }
        }
    }
}

/**
 * DSD 文件（DSF/DFF）显示 `DSD64 / DSD128 / DSD256 / DSD512`，而不是把 DSD 位率
 * 当成 PCM 采样率显示成 `2822.4 kHz`（DSD64 的位率是 2 822 400 Hz ≈ 44100 × 64）。
 */
private fun dsdRateLabel(mimeType: String?, sampleRate: Int?): String? {
    val mime = mimeType?.lowercase(Locale.ROOT) ?: return null
    if (!mime.contains("dsd") && !mime.contains("dsf") && !mime.contains("dff")) return null
    val rate = sampleRate?.takeIf { it > 0 } ?: return null
    val multiple = rate / 44_100
    return when {
        multiple >= 512 -> "DSD512"
        multiple >= 256 -> "DSD256"
        multiple >= 128 -> "DSD128"
        multiple >= 64 -> "DSD64"
        else -> "DSD"
    }
}

private fun formatAudioMetaLabel(mimeType: String?, bitrate: Int?, sampleRate: Int?): String? {
    val formatLabel = mimeTypeToFormat(mimeType)
        .takeIf { it != "-" }
        ?.uppercase(Locale.getDefault())

    val parts = buildList {
        // DSD（DSF/DFF）不显示 kHz —— 2822.4 kHz 是 DSD 位率，不是 PCM 采样率
        val dsdLabel = dsdRateLabel(mimeType, sampleRate)
        if (dsdLabel != null) {
            add(dsdLabel)
        } else {
            sampleRate?.takeIf { it > 0 }?.let { add(String.format(Locale.US, "%.1f kHz", it / 1000.0)) }
        }
        bitrate?.takeIf { it > 0 }?.let { bitrateValue ->
            val kbpsLabel = "${bitrateValue / 1000} kbps"
            if (formatLabel != null) {
                add("$kbpsLabel \u2022 $formatLabel")
            } else {
                add(kbpsLabel)
            }
        } ?: formatLabel?.let { add(it) }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" \u2022 ")
}

/** 从歌曲对象推断位深兜底：高采样率/DSD 视为 Hi-Res，无损格式给保守值。 */
private fun songBitDepthFallback(song: Song): Int? = when {
    song.mimeType?.contains("dsd", ignoreCase = true) == true ||
        song.mimeType?.contains("dsf", ignoreCase = true) == true ||
        song.mimeType?.contains("dff", ignoreCase = true) == true -> 32
    song.sampleRate != null && song.sampleRate > 48_000 -> 24
    song.mimeType?.contains("flac", ignoreCase = true) == true ||
        song.mimeType?.contains("wav", ignoreCase = true) == true ||
        song.mimeType?.contains("alac", ignoreCase = true) == true -> 16
    else -> null
}

/** 音质标签的最后兜底：任何情况下都不让音质信息消失。 */
private fun songAudioMetaFallbackLabel(mimeType: String?, bitrate: Int?, sampleRate: Int?): String =
    formatAudioMetaLabel(mimeType, bitrate, sampleRate)
        ?: mimeTypeToFormat(mimeType).takeIf { it != "-" }?.uppercase(Locale.getDefault())
        ?: "AUDIO"

/**
 * 根据 Song 提取可用于调用网易云评论接口的歌曲 ID。
 * 仅网易云来源的歌曲可显示评论（评论依赖网易云接口）：
 * 1) song.neteaseId (来源为网易云官方/漫游)
 * 2) "netease://xxx" 格式 contentUri 的后半部分
 * 3) "cloud://lx/{json}" 中 JSON 自带的 id 字段 —— 仅当 source 为 "wy"（或未记录，默认网易云）时
 * 其它来源（本地文件、tx/kg/mg/kw 等在线源）一律返回空串，不显示评论按钮。
 */
private fun resolveCommentSongId(song: Song): String {
    // 1) 优先使用 neteaseId
    val neteaseId = song.neteaseId
    if (neteaseId != null && neteaseId > 0L) {
        return neteaseId.toString()
    }

    // 1b) 如果 song id 以 "roaming_" 开头，提取后面的数字作为网易云ID
    if (song.id.startsWith("roaming_", ignoreCase = true)) {
        val numericPart = song.id.removePrefix("roaming_")
        val numericId = numericPart.toLongOrNull()
        if (numericId != null && numericId > 0L) {
            return numericId.toString()
        }
    }

    val contentUri = song.contentUriString
    if (contentUri.isNotBlank()) {
        // 2) netease://{id} 或 netease://{id}?url={encodedUrl} 格式
        if (contentUri.startsWith("netease://", ignoreCase = true)) {
            val part = contentUri
                .removePrefix("netease://")
                .substringBefore('?')
            val numeric = part.toLongOrNull()
            if (numeric != null && numeric > 0L) {
                return numeric.toString()
            }
        }

        // 3) cloud://lx/{urlEncoded JSON} —— 仅网易云音源（source 为空或 "wy"）才取 id，
        //    其它在线源（tx/kg/mg/kw 等）的 id 是它们自己的歌曲 ID，评论接口不适用。
        if (contentUri.startsWith("cloud://lx/", ignoreCase = true)) {
            val tail = contentUri.removePrefix("cloud://lx/")
            val jsonText = try {
                java.net.URLDecoder.decode(tail, "UTF-8")
            } catch (_: Throwable) {
                null
            }
            if (!jsonText.isNullOrBlank()) {
                try {
                    val obj = org.json.JSONObject(jsonText)
                    val source = obj.optString("source", "").trim()
                    if (source.isBlank() || source == "wy") {
                        val rawId = obj.optString("id", "").trim()
                        if (rawId.isNotBlank() && rawId.toLongOrNull() != null) {
                            return rawId
                        }
                    }
                } catch (_: Throwable) {
                    // 忽略解析异常
                }
            }
        }
    }

    return ""
}

@Composable
private fun PlayerProgressBarSection(
    songId: String,
    currentPositionProvider: () -> Long,
    totalDurationValue: Long,
    songDurationHintMs: Long,
    audioMimeType: String?,
    audioBitrate: Int?,
    audioSampleRate: Int?,
    audioBitDepth: Int?,
    persistedAudioMetaLabel: String?,
    showAudioFileInfo: Boolean,
    onSeek: (Long) -> Unit,
    expansionFractionProvider: () -> Float,
    isPlayingProvider: () -> Boolean,
    currentSheetState: PlayerSheetState,
    activeTrackColor: Color,
    inactiveTrackColor: Color,
    thumbColor: Color,
    gradientColors: List<Color>,
    timeTextColor: Color,
    allowRealtimeUpdates: Boolean = true,
    isSheetDragGestureActive: Boolean = false,
    loadingTweaks: FullPlayerLoadingTweaks? = null,
    progressStyle: PlayerProgressStyle,
    progressThumbStyle: PlayerThumbStyle,
    rotateThumbWhenPlaying: Boolean,
    waveformPeaks: FloatArray? = null,
    /** 当前歌曲有完成的人声分离：进度条右侧显示快捷混音按钮 */
    hasStemMix: Boolean = false,
    onOpenStemMixer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val progressSectionHorizontalInset = 0.dp
    val isVisible by remember(expansionFractionProvider) {
        derivedStateOf { expansionFractionProvider() > 0.01f }
    }
    val isExpanded by remember(currentSheetState, expansionFractionProvider) {
        derivedStateOf {
            currentSheetState == PlayerSheetState.EXPANDED && expansionFractionProvider() >= 0.995f
        }
    }
    val shouldRunRealtimeUpdates = allowRealtimeUpdates && isVisible
    val shouldSampleProgress = isVisible

    val reportedDuration = totalDurationValue.coerceAtLeast(0L)
    val hintDuration = songDurationHintMs.coerceAtLeast(0L)
    val displayDurationValue = when {
        reportedDuration <= 0L && hintDuration <= 0L -> 0L
        reportedDuration <= 0L -> hintDuration
        hintDuration <= 0L -> reportedDuration
        kotlin.math.abs(reportedDuration - hintDuration) <= 1500L -> reportedDuration
        else -> minOf(reportedDuration, hintDuration)
    }
    val audioMetaLabel = remember(showAudioFileInfo, audioMimeType, audioBitrate, audioSampleRate) {
        if (showAudioFileInfo) {
            formatAudioMetaLabel(
                mimeType = audioMimeType,
                bitrate = audioBitrate,
                sampleRate = audioSampleRate
            )
        } else {
            null
        }
    }
    // 优先使用 ViewModel 层持久化的音质标签：它跨 UI 重组存活（打开歌词界面/展开折叠
    // 会回收 PlayerProgressBarSection 的本地 remember 状态），且带"不降级"保护。
    // 探针尚未完成时回退到由 song/元数据即时计算的标签，保证标签始终可见。
    // ⚡ 本地回退在标签缺失时补一层歌曲级兜底：即使 metadata 与 UI 歌曲短暂错位
    // （平板宽屏 carousel 滑动/预渲染期间 mediaId 未同步），也不让音质信息消失。
    val displayAudioMetaLabel = if (showAudioFileInfo) {
        persistedAudioMetaLabel?.takeIf { it.isNotBlank() }
            ?: audioMetaLabel
            ?: songAudioMetaFallbackLabel(audioMimeType, audioBitrate, audioSampleRate)
    } else {
        null
    }
    // Hi-Res 判定：采样率 > 48 kHz 或位深 >= 24 bit（含 DSD/DSF/DFF 32bit）
    val isHiResRaw = (audioSampleRate ?: 0) > 48_000 || (audioBitDepth ?: 0) >= 24
    // ⚡ Hi-Res 稳定性：同一首歌内一旦判定为 Hi-Res 就保持显示（sticky），
    //    避免元数据探针时序 / mediaId 短暂错位导致标识"闪一下就消失"；
    //    切歌时 remember(songId) 自动重置重新判定。
    var isHiResSticky by remember(songId) { mutableStateOf(false) }
    LaunchedEffect(songId, isHiResRaw) {
        if (isHiResRaw) isHiResSticky = true
    }
    val isHiRes = isHiResRaw || isHiResSticky
    val durationForCalc = displayDurationValue.coerceAtLeast(1L)
    
    // Pass isVisible to rememberSmoothProgress
    val (smoothProgressState, _) = rememberSmoothProgress(
        isPlayingProvider = isPlayingProvider,
        currentPositionProvider = currentPositionProvider,
        totalDuration = displayDurationValue,
        sampleWhilePlayingMs = if (shouldRunRealtimeUpdates && isExpanded) 180L else 500L,
        sampleWhilePausedMs = 800L,
        isVisible = shouldSampleProgress
    )

    var sliderDragValue by remember { mutableStateOf<Float?>(null) }
    // Held seek target (fraction) — mirrors PlayerSeekBar so the slider stays where the user
    // dropped it until real playback catches up. Fraction-based so it survives duration drift.
    var targetSeekFraction by remember { mutableFloatStateOf(-1f) }
    var lastSeekFinishedTime by remember { mutableLongStateOf(0L) }

    // Reset seek state on song change to avoid stale position from previous song.
    LaunchedEffect(songId) {
        sliderDragValue = null
        targetSeekFraction = -1f
        lastSeekFinishedTime = 0L
    }

    // Release the held target once smooth progress catches up (within 4%) or after a 5 s
    // safety net — same thresholds as the LyricsSheet PlayerSeekBar. Re-keying on songId
    // restarts the snapshotFlow so the new song's progress drives the catch-up cleanly.
    LaunchedEffect(songId) {
        snapshotFlow { smoothProgressState.value }.collect { progress ->
            if (sliderDragValue != null) return@collect
            val target = targetSeekFraction
            if (target < 0f) return@collect
            val timeSinceSeek = System.currentTimeMillis() - lastSeekFinishedTime
            val diff = kotlin.math.abs(progress - target)
            if (timeSinceSeek > 5000L || diff < 0.04f) {
                targetSeekFraction = -1f
            }
        }
    }

    val shouldAnimateWavyProgress by remember(shouldRunRealtimeUpdates, isPlayingProvider) {
        derivedStateOf { shouldRunRealtimeUpdates && isPlayingProvider() }
    }

    // Always drive the thumb from smoothed progress to avoid visual jumps from 500ms raw ticks.
    val animatedProgressState = remember(smoothProgressState) {
        derivedStateOf {
            when {
                sliderDragValue != null -> sliderDragValue!!
                targetSeekFraction >= 0f -> targetSeekFraction
                else -> smoothProgressState.value
            }
        }
    }

    // No LaunchedEffect/snapshotFlow needed anymore. 
    // smoothProgressState is already 60fps animated.

    val effectivePositionState = remember(durationForCalc, animatedProgressState, isVisible, displayDurationValue) {
        derivedStateOf {
             val progress = animatedProgressState.value
             (progress * durationForCalc).roundToLong().coerceIn(0L, displayDurationValue)
        }
    }

    val shouldDelay = loadingTweaks?.let { it.delayAll || it.delayProgressBar } ?: false

    val placeholderColor = LocalMaterialTheme.current.onPrimaryContainer.copy(alpha = 0.25f)
    val placeholderOnColor = LocalMaterialTheme.current.onPrimaryContainer.copy(alpha = 0.2f)

    DelayedContent(
        shouldDelay = shouldDelay,
        showPlaceholders = loadingTweaks?.showPlaceholders ?: false,
        applyPlaceholderDelayOnClose = loadingTweaks?.applyPlaceholdersOnClose ?: true,
        switchOnDragRelease = loadingTweaks?.switchOnDragRelease ?: false,
        isSheetDragGestureActive = isSheetDragGestureActive,
        sharedBoundsModifier = Modifier.fillMaxWidth().heightIn(min = 70.dp),
        expansionFractionProvider = expansionFractionProvider,
        isExpandedOverride = currentSheetState == PlayerSheetState.EXPANDED,
        normalStartThreshold = 0.08f,
        delayAppearThreshold = (loadingTweaks?.contentAppearThresholdPercent ?: 0) / 100f,
        delayCloseThreshold = 1f - ((loadingTweaks?.contentCloseThresholdPercent ?: 0) / 100f),
        placeholder = {
             if (loadingTweaks?.transparentPlaceholders == true) {
                 Box(Modifier.fillMaxWidth().heightIn(min = 70.dp))
             } else {
                 ProgressPlaceholder(
                     color = placeholderColor,
                     onColor = placeholderOnColor,
                     showAudioMetaChip = showAudioFileInfo && !displayAudioMetaLabel.isNullOrBlank()
                 )
             }
        }
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 70.dp)
        ) {
            // Isolated Slider Component
            // Wrapped in a Box with detectVerticalDragGestures to prevent the outer
            // playerSheetVerticalDragGesture from intercepting slider touches. If the
            // user's drag has a vertical component, the inner handler absorbs it (consuming
            // the events) so the sheet-collapse gesture never activates in this area.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(onVerticalDrag = { _, _ -> })
                        }
                ) {
                    EfficientSlider(
                        valueState = animatedProgressState,
                        onValueChange = { sliderDragValue = it },
                        onValueCommit = { finalValue ->
                            val targetMs = (finalValue * durationForCalc).roundToLong()
                            targetSeekFraction = finalValue
                            lastSeekFinishedTime = System.currentTimeMillis()
                            AdvancedPerformanceDiagnostics.recordEventIfEnabled(
                                type = AdvancedPerformanceDiagnostics.EventTypes.UI,
                                name = "player_seek_commit"
                            ) {
                                mapOf(
                                    "targetMs" to targetMs.toString(),
                                    "durationMs" to displayDurationValue.toString()
                                )
                            }
                            onSeek(targetMs)
                            sliderDragValue = null
                        },
                        thumbColor = thumbColor,
                        activeTrackColor = activeTrackColor,
                        inactiveTrackColor = inactiveTrackColor,
                        gradientColors = gradientColors,
                        progressStyle = progressStyle,
                        progressThumbStyle = progressThumbStyle,
                        rotateThumbWhenPlaying = rotateThumbWhenPlaying,
                        waveformPeaks = waveformPeaks,
                        isPlaying = shouldAnimateWavyProgress,
                        isVisible = isVisible,
                        trackEdgePadding = progressSectionHorizontalInset
                    )
                }
                // ⚡ 已有人声分离的歌曲：进度条右侧快捷按钮，弹出人声 / 伴奏音量面板
                if (hasStemMix && onOpenStemMixer != null) {
                    IconButton(
                        onClick = onOpenStemMixer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.ai_sep_mixer_title),
                            tint = thumbColor
                        )
                    }
                }
            }

            // Isolated Time Labels
            EfficientTimeLabels(
                positionState = effectivePositionState,
                duration = displayDurationValue,
                isVisible = isVisible,
                textColor = timeTextColor,
                audioMetaLabel = displayAudioMetaLabel,
                isHiRes = isHiRes,
                horizontalTrackInset = progressSectionHorizontalInset
            )
        }
    }
}

@Composable
private fun EfficientSlider(
    valueState: androidx.compose.runtime.State<Float>,
    onValueChange: (Float) -> Unit,
    onValueCommit: (Float) -> Unit,
    thumbColor: Color,
    activeTrackColor: Color,
    inactiveTrackColor: Color,
    gradientColors: List<Color>,
    progressStyle: PlayerProgressStyle,
    progressThumbStyle: PlayerThumbStyle,
    rotateThumbWhenPlaying: Boolean,
    waveformPeaks: FloatArray? = null,
    isPlaying: Boolean,
    isVisible: Boolean,
    trackEdgePadding: Dp
) {
    val haptics = LocalHapticFeedback.current
    val currentOnValueChange = rememberUpdatedState(onValueChange)
    val currentHaptics = rememberUpdatedState(haptics)
    val lastHapticStep = remember { intArrayOf(-1) }
    val onValueChangeWithHaptics = remember {
        { newValue: Float ->
            val quantized = (newValue.coerceIn(0f, 1f) * 20f).toInt()
            if (quantized != lastHapticStep[0]) {
                lastHapticStep[0] = quantized
                currentHaptics.value.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            currentOnValueChange.value(newValue)
        }
    }

    StyledPlayerSeekBar(
        value = { valueState.value },
        onValueChange = onValueChangeWithHaptics,
        onValueCommit = onValueCommit,
        style = progressStyle,
        thumbStyle = progressThumbStyle,
        rotateThumbWhenPlaying = rotateThumbWhenPlaying,
        activeTrackColor = activeTrackColor,
        inactiveTrackColor = inactiveTrackColor,
        thumbColor = thumbColor,
        gradientColors = gradientColors,
        waveformPeaks = waveformPeaks,
        isPlaying = isPlaying,
        isVisible = isVisible,
        trackEdgePadding = trackEdgePadding,
        semanticsLabel = "Playback position",
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 0.dp)
    )
}

// Hi-Res 认证徽标：由 hires_audio_badge.xml（源自 hires (1).svg）绘制，
// 调用处通过 ColorFilter.tint 跟随主题自动切换黑白，保证任意背景下可见。

@Composable
private fun EfficientTimeLabels(
    positionState: androidx.compose.runtime.State<Long>,
    duration: Long,
    isVisible: Boolean,
    textColor: Color,
    audioMetaLabel: String?,
    isHiRes: Boolean,
    horizontalTrackInset: Dp
) {
    val coarsePositionMs by remember(isVisible, positionState) {
        derivedStateOf {
            if (!isVisible) 0L
            else (positionState.value.coerceAtLeast(0L) / 1000L) * 1000L
        }
    }
    val posStr by remember(isVisible, coarsePositionMs) {
        derivedStateOf { if (isVisible) formatDuration(coarsePositionMs) else "--:--" }
    }
    // 点击右上角时长在“总时长 / 剩余时间”之间切换（参考上游 remaining-time 更新）
    var showRemainingTime by rememberSaveable { mutableStateOf(false) }
    val durStr = remember(isVisible, duration, coarsePositionMs, showRemainingTime) {
        if (!isVisible) "--:--"
        else if (showRemainingTime) "-" + formatDuration((duration - coarsePositionMs).coerceAtLeast(0L))
        else formatDuration(duration.coerceAtLeast(0L))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalTrackInset)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                posStr,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
            Text(
                durStr,
                modifier = Modifier.clickable { showRemainingTime = !showRemainingTime },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
        }

        if (!audioMetaLabel.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 58.dp),
                shape = RoundedCornerShape(999.dp),
                color = textColor.copy(alpha = 0.14f),
                contentColor = textColor.copy(alpha = 0.96f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = audioMetaLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isHiRes) {
                        // ⚡ Hi-Res 认证指示：左侧认证圆点 + 徽标（徽标缩小并垂直对齐文字中线，避免偏大偏下）
                        Spacer(modifier = Modifier.width(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(textColor)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Image(
                                painter = painterResource(R.drawable.hires_audio_badge),
                                contentDescription = "Hi-Res",
                                colorFilter = ColorFilter.tint(textColor),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(width = 19.dp, height = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DelayedContent(
    shouldDelay: Boolean,
    showPlaceholders: Boolean,
    applyPlaceholderDelayOnClose: Boolean,
    switchOnDragRelease: Boolean,
    isSheetDragGestureActive: Boolean,
    sharedBoundsModifier: Modifier = Modifier,
    expansionFractionProvider: () -> Float,
    isExpandedOverride: Boolean = false,
    normalStartThreshold: Float,
    delayAppearThreshold: Float,
    delayCloseThreshold: Float,
    placeholder: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val appearThreshold = delayAppearThreshold.coerceIn(0f, 1f)
    val closeThreshold = delayCloseThreshold.coerceIn(0f, 1f)
    var isDelayGateOpen by remember(shouldDelay) { mutableStateOf(!shouldDelay) }

    LaunchedEffect(
        shouldDelay,
        appearThreshold,
        closeThreshold,
        applyPlaceholderDelayOnClose,
        switchOnDragRelease,
        isSheetDragGestureActive,
        isExpandedOverride,
        expansionFractionProvider
    ) {
        if (!shouldDelay) {
            isDelayGateOpen = true
            return@LaunchedEffect
        }

        if (switchOnDragRelease) {
            if (isSheetDragGestureActive) {
                return@LaunchedEffect
            }

            if (isExpandedOverride) {
                isDelayGateOpen = true
            } else {
                // ⚡ 兜底：等待折叠动画归零最长 1.5s。若展开/折叠动画被中断或卡住
                // （fraction 始终 >0.001），超时后强制关门，避免 gate 永久挂起导致
                // 内容被占位层盖住（表现为进度条/播放信息"完全卡住"）。
                withTimeoutOrNull(1500) {
                    snapshotFlow { expansionFractionProvider().coerceIn(0f, 1f) }
                        .first { fraction -> fraction <= 0.001f }
                }
                isDelayGateOpen = false
            }
            return@LaunchedEffect
        }

        var previousExpansionFraction = expansionFractionProvider().coerceIn(0f, 1f)
        var previousExpandedOverride = isExpandedOverride

        snapshotFlow {
            val rawExpansionFraction = expansionFractionProvider().coerceIn(0f, 1f)
            val effectiveExpansionFraction =
                if (isExpandedOverride && rawExpansionFraction >= 0.985f) 1f else rawExpansionFraction
            DelayedContentFrame(
                rawExpansionFraction = rawExpansionFraction,
                effectiveExpansionFraction = effectiveExpansionFraction,
                isExpandedOverride = isExpandedOverride
            )
        }.collect { frame ->
            val isCollapsingByFraction =
                frame.rawExpansionFraction < previousExpansionFraction - 0.001f
            val isExpandingByFraction =
                frame.rawExpansionFraction > previousExpansionFraction + 0.001f
            val justStartedCollapsing =
                previousExpandedOverride && !frame.isExpandedOverride
            val justStartedExpanding =
                !previousExpandedOverride && frame.isExpandedOverride
            val isCollapsing = isCollapsingByFraction || justStartedCollapsing
            val isExpanding = isExpandingByFraction || justStartedExpanding

            if (frame.effectiveExpansionFraction <= 0.001f && !frame.isExpandedOverride) {
                isDelayGateOpen = false
            } else if (frame.isExpandedOverride) {
                // ⚡ 展开即开门：展开过程中内容全程可见（alpha 由 baseAlphaProvider 平滑控制），
                // 不再等展开到 appearThreshold(98%) 才显示——否则展开前期全是不透明占位块，
                // 占位块与内容交叉淡入淡出，视觉上表现为"展开时闪几下"。
                isDelayGateOpen = true
            } else if (isDelayGateOpen) {
                if (applyPlaceholderDelayOnClose &&
                    isCollapsing &&
                    frame.effectiveExpansionFraction <= closeThreshold
                ) {
                    isDelayGateOpen = false
                }
            } else if (
                frame.effectiveExpansionFraction >= appearThreshold &&
                    (!applyPlaceholderDelayOnClose || isExpanding)
            ) {
                isDelayGateOpen = true
            }

            previousExpansionFraction = frame.rawExpansionFraction
            previousExpandedOverride = frame.isExpandedOverride
        }
    }

    val baseAlphaProvider = remember(normalStartThreshold, expansionFractionProvider) {
        {
            ((expansionFractionProvider().coerceIn(0f, 1f) - normalStartThreshold) /
                (1f - normalStartThreshold).coerceAtLeast(0.001f))
                .coerceIn(0f, 1f)
        }
    }
    val contentBlendAlpha by animateFloatAsState(
        targetValue = if (isDelayGateOpen) 1f else 0f,
        animationSpec = if (isDelayGateOpen) {
            tween(durationMillis = 260, easing = FastOutSlowInEasing)
        } else {
            tween(durationMillis = 140, easing = FastOutSlowInEasing)
        },
        label = "DelayedContentBlendAlpha"
    )
    val placeholderBlendAlpha by animateFloatAsState(
        targetValue = if (isDelayGateOpen) 0f else 1f,
        animationSpec = if (isDelayGateOpen) {
            tween(durationMillis = 360, easing = FastOutSlowInEasing)
        } else {
            tween(durationMillis = 140, easing = FastOutSlowInEasing)
        },
        label = "DelayedPlaceholderBlendAlpha"
    )

    if (shouldDelay) {
        Box(modifier = sharedBoundsModifier) {
            // ⚡ 防闪烁：content 常驻组合，isDelayGateOpen 只通过 contentBlendAlpha 控制显隐。
            // 旧实现用 if(isDelayGateOpen) 条件组合，gate 翻转一次就销毁重建一次内容，
            // 封面图片会重新加载、歌曲信息动画重播 → 展开时闪几下。
            Box(
                modifier = Modifier.graphicsLayer {
                    alpha = contentBlendAlpha * baseAlphaProvider()
                }
            ) {
                content()
            }
            // ⚡ 展开态不渲染占位块：占位块与内容交叉淡入淡出是展开闪烁的根源之一。
            // 展开时内容全程可见（alpha 由 baseAlphaProvider 平滑过渡），折叠时才淡入占位块。
            if (showPlaceholders && !isExpandedOverride && placeholderBlendAlpha > 0.001f) {
                Box(
                    modifier = Modifier.graphicsLayer { alpha = placeholderBlendAlpha }
                ) {
                    placeholder()
                }
            }
        }
    } else {
        Box(
            modifier = sharedBoundsModifier.graphicsLayer { alpha = baseAlphaProvider() }
        ) {
            content()
        }
    }
}

private data class DelayedContentFrame(
    val rawExpansionFraction: Float,
    val effectiveExpansionFraction: Float,
    val isExpandedOverride: Boolean
)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerSongInfo(
    title: String,
    artist: String,
    artistId: Long,
    artists: List<Artist>,
    expansionFractionProvider: () -> Float,
    textColor: Color,
    artistTextColor: Color,
    gradientEdgeColor: Color,
    playerViewModel: PlayerViewModel,
    onClickArtist: () -> Unit,
    currentQueueSourceName: String,
    modifier: Modifier = Modifier,
    isPlayingProvider: () -> Boolean = { true },
    songId: String? = null,
    songNeteaseId: Long? = null,
    songContentUriString: String = ""
) {
    val coroutineScope = rememberCoroutineScope()
    var isNavigatingToArtist by remember { mutableStateOf(false) }
    val resolvedArtistId by remember(artists, artistId) {
        derivedStateOf { artists.firstOrNull { it.id != 0L && it.id != -1L }?.id ?: artistId }
    }
    val titleStyle = MaterialTheme.typography.headlineSmall.copy(
        fontWeight = FontWeight.Bold,
        fontFamily = LocalAppFontFamily.current,
        color = textColor
    )

    val artistStyle = MaterialTheme.typography.titleMedium.copy(
        letterSpacing = 0.sp,
        color = artistTextColor
    )

    Column(
        horizontalAlignment = Alignment.Start,
            modifier = modifier
                .padding(vertical = 4.dp)
                .fillMaxWidth()
            .graphicsLayer {
                val fraction = expansionFractionProvider()
                alpha = fraction
                translationY = (1f - fraction) * 24f
            }
    ) {
        // ⚡ 漫游模式标签已移除：漫游状态改为在播放器顶栏「播放中」位置显示「漫游模式」字样
        // We pass 1f to AutoScrollingTextOnDemand because the alpha/translation is now handled by the parent Column graphicsLayer
        // and we want it "fully rendered" but hidden/moved by the layer.
        // Actually, AutoScrollingTextOnDemand uses expansionFraction to start scrolling only when fully expanded?
        // Let's check AutoScrollingTextOnDemand. Assuming it uses it for scrolling trigger.
        // If we want to avoid recomposition, we might need to pass the provider or just 1f if scrolling logic handles itself.
        // For now, let's pass the current value from provider for logic correctness, but ideally this component should be optimized too.
        AutoScrollingTextOnDemand(
            text = title,
            style = titleStyle,
            gradientEdgeColor = gradientEdgeColor,
            expansionFractionProvider = expansionFractionProvider,
            modifier = Modifier.fillMaxWidth(),
            canScroll = isPlayingProvider()
        )
        Spacer(modifier = Modifier.height(2.dp))

        // ⚡ 歌手行：歌手名过长时在本行宽度内自动滚动
        //    （AutoScrollingTextOnDemand 检测到溢出会切成跑马灯；「一起听」标签已移到按钮行）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AutoScrollingTextOnDemand(
                text = artist,
                style = artistStyle,
                gradientEdgeColor = gradientEdgeColor,
                expansionFractionProvider = expansionFractionProvider,
                modifier = Modifier
                    // 占满剩余宽度：点击区域和以前一样覆盖整行，超出部分跑马灯滚动
                    .weight(1f)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (isNavigatingToArtist) return@combinedClickable
                            coroutineScope.launch {
                                isNavigatingToArtist = true
                                try {
                                    onClickArtist()
                                } finally {
                                    isNavigatingToArtist = false
                                }
                            }
                        },

                    onLongClick = {
                        if (isNavigatingToArtist) return@combinedClickable
                        coroutineScope.launch {
                            isNavigatingToArtist = true
                            try {
                                playerViewModel.triggerArtistNavigationFromPlayer(resolvedArtistId, songNeteaseId)
                            } finally {
                                isNavigatingToArtist = false
                            }
                        }
                    }
                ),
                canScroll = isPlayingProvider()
            )
        }
    }
}

@Composable
private fun PlaceholderBox(
    modifier: Modifier,
    cornerRadius: Dp = 12.dp,
    color: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = color,
        tonalElevation = 0.dp
    ) {}
}

@Composable
private fun AlbumPlaceholder(
    height: Dp,
    color: Color,
    onColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        shape = RoundedCornerShape(18.dp),
        color = color,
        tonalElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                modifier = Modifier.size(86.dp),
                painter = painterResource(R.drawable.pixelplay_base_monochrome),
                contentDescription = null,
                tint = onColor
            )
        }
    }
}

@Composable
private fun MetadataPlaceholder(
    expansionFractionProvider: () -> Float,
    color: Color,
    onColor: Color,
    showQueueButtons: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 70.dp)
            .graphicsLayer {
                val expansionFraction = expansionFractionProvider().coerceIn(0f, 1f)
                alpha = expansionFraction.coerceIn(0f, 1f)
                translationY = (1f - expansionFraction.coerceIn(0f, 1f)) * 24f
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .align(Alignment.CenterVertically),
            verticalArrangement = Arrangement.spacedBy(6.dp) //2.dp
        ) {
            PlaceholderBox(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(27.dp), //30.dp
                cornerRadius = 8.dp,
                color = color
            )
            PlaceholderBox(
                modifier = Modifier
                    .fillMaxWidth(0.46f)
                    .height(17.dp), //20.dp
                cornerRadius = 8.dp,
                color = onColor
            )
        }

        if (showQueueButtons) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(height = 42.dp, width = 50.dp),
                    shape = RoundedCornerShape(
                        topStart = 50.dp,
                        topEnd = 6.dp,
                        bottomStart = 50.dp,
                        bottomEnd = 6.dp
                    ),
                    color = onColor,
                    tonalElevation = 0.dp
                ) {}
                Surface(
                    modifier = Modifier.size(height = 42.dp, width = 50.dp),
                    shape = RoundedCornerShape(
                        topStart = 6.dp,
                        topEnd = 50.dp,
                        bottomStart = 6.dp,
                        bottomEnd = 50.dp
                    ),
                    color = onColor,
                    tonalElevation = 0.dp
                ) {}
            }
        } else {
            PlaceholderBox(
                modifier = Modifier.size(width = 48.dp, height = 48.dp),
                cornerRadius = 24.dp,
                color = onColor
            )
        }
    }
}

@Composable
private fun ProgressPlaceholder(
    color: Color,
    onColor: Color,
    showAudioMetaChip: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 70.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            PlaceholderBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                cornerRadius = 3.dp,
                color = onColor.copy(alpha = 0.15f)
            )
            // Keep active segment in the layout tree but invisible to avoid visual noise.
            PlaceholderBox(
                modifier = Modifier
                    .fillMaxWidth(0.34f)
                    .height(6.dp)
                    .graphicsLayer { alpha = 0f },
                cornerRadius = 3.dp,
                color = color
            )
            // Keep thumb slot aligned but fully transparent.
            PlaceholderBox(
                modifier = Modifier
                    .padding(start = 92.dp)
                    .size(14.dp)
                    .graphicsLayer { alpha = 0f },
                cornerRadius = 7.dp,
                color = onColor
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 0.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaceholderBox(
                    modifier = Modifier
                        .width(34.dp)
                        .height(12.dp),
                    cornerRadius = 2.dp,
                    color = onColor
                )
                PlaceholderBox(
                    modifier = Modifier
                        .width(34.dp)
                        .height(12.dp),
                    cornerRadius = 2.dp,
                    color = onColor
                )
            }

            if (showAudioMetaChip) {
                PlaceholderBox(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(min = 96.dp, max = 180.dp)
                        .height(18.dp),
                    cornerRadius = 999.dp,
                    color = onColor.copy(alpha = 0.15f)
                )
            }
        }
    }
}

@Composable
private fun ControlsPlaceholder(color: Color, onColor: Color) {
    val rowCorners = 60.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .fillMaxWidth()
                .height(80.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaceholderBox(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    cornerRadius = 60.dp,
                    color = onColor
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    shape = AbsoluteSmoothCornerShape(
                        cornerRadiusTL = rowCorners,
                        smoothnessAsPercentTR = 60,
                        cornerRadiusBL = rowCorners,
                        smoothnessAsPercentTL = 60,
                        cornerRadiusTR = rowCorners,
                        smoothnessAsPercentBL = 60,
                        cornerRadiusBR = rowCorners,
                        smoothnessAsPercentBR = 60
                    ),
                    color = color,
                    tonalElevation = 0.dp
                ) {}
                PlaceholderBox(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    cornerRadius = 60.dp,
                    color = onColor
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp, max = 86.dp)
                .padding(horizontal = 26.dp)
                .padding(bottom = 6.dp)
                .background(
                    color = onColor.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(rowCorners)
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(3) {
                    PlaceholderBox(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        cornerRadius = rowCorners,
                        color = onColor.copy(alpha = 0.1f)
                    )
                }
            }
        }
    }
}

private data class TransportButtonColors(
    val container: Color,
    val content: Color
)

private fun expressivePlayPauseButtonColors(colorScheme: ColorScheme): TransportButtonColors {
    return TransportButtonColors(
        container = colorScheme.tertiaryFixedDim,
        content = colorScheme.onTertiaryFixed
    )
}

private fun expressiveSkipButtonColors(colorScheme: ColorScheme): TransportButtonColors {
    return TransportButtonColors(
        container = colorScheme.secondaryFixedDim,
        content = colorScheme.onSecondaryFixed
    )
}

@Composable
private fun BottomToggleRow(
    modifier: Modifier,
    isShuffleEnabled: Boolean,
    isShuffleTransitionInProgress: Boolean,
    repeatMode: Int,
    isFavoriteProvider: () -> Boolean,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onFavoriteToggle: () -> Unit,
    isOnlineSong: Boolean,
    onDownloadClick: () -> Unit,
    downloadProgress: Float?,
    isDownloadComplete: Boolean,
    isDownloadFailed: Boolean,
    isRadioPlayback: Boolean = false,
    showRadioPlayPause: Boolean = false,
    radioIsPlayingProvider: () -> Boolean = { true },
    onRadioPlayPause: () -> Unit = {},
    radioPlayPauseColor: Color = Color.Unspecified,
    radioPlayPauseContentColor: Color = Color.Unspecified,
    surfaceContainerLowest: Color,
    onSurface: Color,
    primaryFixed: Color,
    onPrimaryFixed: Color,
    secondaryFixed: Color,
    onSecondaryFixed: Color,
    tertiaryFixed: Color,
    onTertiaryFixed: Color,
    playbackSpeed: Float = 1f,
    onSpeedToggle: () -> Unit = {},
    onSpeedSet: (Float) -> Unit = {},
    // ⚡ 底部控制栏是否显示倍速按钮
    showSpeedButton: Boolean = true,
    // ⚡ 倍速变调：开启后音高随倍速自动变调
    pitchFollowSpeed: Boolean = true,
    onPitchFollowSpeedToggle: (Boolean) -> Unit = {},
    // ⚡ 独立变调：变速/变调分离（联动开启时跟随倍速）
    playbackPitch: Float = 1f,
    onPitchSet: (Float) -> Unit = {},
    // ⚡ 玻璃质感：容器底色 / 背景模糊（hazeEffect） / 点击水波纹高光
    containerColor: Color = surfaceContainerLowest.copy(alpha = 0.7f),
    containerModifier: Modifier = Modifier,
    pressGlow: Boolean = false,
    glowColor: Color = Color.White,
) {
    val isFavorite = isFavoriteProvider()
    val rowCorners = 60.dp
    var showSpeedSheet by remember { mutableStateOf(false) }

    val inactiveBg = onSurface.copy(alpha = 0.07f)
    val inactiveContentColor = onSurface


    Box(
        modifier = modifier.background(
            color = containerColor,
            shape = AbsoluteSmoothCornerShape(
                cornerRadiusBL = rowCorners,
                smoothnessAsPercentTR = 60,
                cornerRadiusBR = rowCorners,
                smoothnessAsPercentBL = 60,
                cornerRadiusTL = rowCorners,
                smoothnessAsPercentBR = 60,
                cornerRadiusTR = rowCorners,
                smoothnessAsPercentTL = 60
            )
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
                .clip(
                    AbsoluteSmoothCornerShape(
                        cornerRadiusBL = rowCorners,
                        smoothnessAsPercentTR = 60,
                        cornerRadiusBR = rowCorners,
                        smoothnessAsPercentBL = 60,
                        cornerRadiusTL = rowCorners,
                        smoothnessAsPercentBR = 60,
                        cornerRadiusTR = rowCorners,
                        smoothnessAsPercentTL = 60
                    )
                )
                .background(Color.Transparent),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 倍速按钮：正方形，1x 时右侧圆角匹配其他按钮，其它倍速时为完美圆形
            if (!isRadioPlayback && showSpeedButton) {
                val speedText = formatPlaybackSpeed(playbackSpeed)
                val isActive = playbackSpeed != 1f
                val btnSize = 40.dp
                val halfSize = btnSize / 2
                val btnShape = RoundedCornerShape(
                    topStart = halfSize,
                    topEnd = if (isActive) halfSize else rowCorners,
                    bottomStart = halfSize,
                    bottomEnd = if (isActive) halfSize else rowCorners
                )
                Box(
                    modifier = Modifier
                        .size(btnSize)
                        .background(
                            color = if (isActive) primaryFixed else inactiveBg,
                            shape = btnShape
                        )
                        .clip(btnShape)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { onSpeedToggle() },
                                onLongPress = { showSpeedSheet = true }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = speedText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive) onPrimaryFixed else inactiveContentColor
                    )
                }
            }

            val commonModifier = Modifier.weight(1f)

            if (!isRadioPlayback) {
                ToggleSegmentButton(
                    modifier = commonModifier,
                    active = isShuffleEnabled,
                    enabled = !isShuffleTransitionInProgress,
                    activeColor = primaryFixed,
                    activeCornerRadius = rowCorners,
                    activeContentColor = onPrimaryFixed,
                    inactiveColor = inactiveBg,
                    inactiveContentColor = inactiveContentColor,
                    pressGlow = pressGlow,
                    glowColor = glowColor,
                    onClick = onShuffleToggle,
                    iconId = R.drawable.rounded_shuffle_24,
                    contentDesc = "Aleatorio"
                )
                val repeatActive = repeatMode != Player.REPEAT_MODE_OFF
                val repeatIcon = when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> R.drawable.rounded_repeat_one_24
                    Player.REPEAT_MODE_ALL -> R.drawable.rounded_repeat_24
                    else -> R.drawable.rounded_repeat_24
                }
                ToggleSegmentButton(
                    modifier = commonModifier,
                    active = repeatActive,
                    activeColor = secondaryFixed,
                    activeCornerRadius = rowCorners,
                    activeContentColor = onSecondaryFixed,
                    inactiveColor = inactiveBg,
                    inactiveContentColor = inactiveContentColor,
                    pressGlow = pressGlow,
                    glowColor = glowColor,
                    onClick = onRepeatToggle,
                    iconId = repeatIcon,
                    contentDesc = "Repetir"
                )
            }
            // ⚡ 下载入口已移到「省略号」菜单里（不再单独占位）
            ToggleSegmentButton(
                modifier = commonModifier,
                active = isFavorite,
                activeColor = tertiaryFixed,
                activeCornerRadius = rowCorners,
                activeContentColor = onTertiaryFixed,
                inactiveColor = inactiveBg,
                inactiveContentColor = inactiveContentColor,
                pressGlow = pressGlow,
                glowColor = glowColor,
                onClick = onFavoriteToggle,
                iconId = if (isFavorite) R.drawable.round_favorite_24 else R.drawable.rounded_favorite_24,
                contentDesc = "Favorito"
            )
            // 广播电台播放/暂停按钮：放在收藏按钮右侧（上一首/下一首无意义，播放器实时流仅此控制）
            if (showRadioPlayPause) {
                val radioIsPlaying = radioIsPlayingProvider()
                ToggleSegmentButton(
                    modifier = commonModifier,
                    active = radioIsPlaying,
                    activeColor = radioPlayPauseColor,
                    activeCornerRadius = rowCorners,
                    activeContentColor = radioPlayPauseContentColor,
                    inactiveColor = radioPlayPauseColor,
                    inactiveContentColor = radioPlayPauseContentColor,
                    onClick = onRadioPlayPause,
                    iconId = if (radioIsPlaying) R.drawable.rounded_pause_24 else R.drawable.rounded_play_arrow_24,
                    contentDesc = stringResource(R.string.mashup_cd_play_pause)
                )
            }
        }
    }

    // 倍速详细调节底部弹窗
    if (showSpeedSheet) {
        PlaybackSpeedSheet(
            playbackSpeed = playbackSpeed,
            onSpeedSet = onSpeedSet,
            pitchFollowSpeed = pitchFollowSpeed,
            onPitchFollowSpeedToggle = onPitchFollowSpeedToggle,
            playbackPitch = playbackPitch,
            onPitchSet = onPitchSet,
            onDismiss = { showSpeedSheet = false }
        )
    }
}

/**
 * 倍速详细调节底部弹窗（可复用）：经典控制栏与 Expressive 功能胶囊共用。
 * 包含滑杆（0.5x~2.0x）、预设倍速与「音高随倍速变调」开关。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackSpeedSheet(
    playbackSpeed: Float,
    onSpeedSet: (Float) -> Unit,
    pitchFollowSpeed: Boolean,
    onPitchFollowSpeedToggle: (Boolean) -> Unit,
    playbackPitch: Float = 1f,
    onPitchSet: (Float) -> Unit = {},
    onDismiss: () -> Unit
) {
    AppBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.playback_speed),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            var sliderValue by remember(playbackSpeed) { mutableStateOf(playbackSpeed) }
            val displayText = String.format("%.1fx", sliderValue)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "0.5x",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "2.0x",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { onSpeedSet(sliderValue) },
                valueRange = 0.5f..2f,
                steps = 14
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0.5f, 0.8f, 1f, 1.2f, 1.5f).forEach { preset ->
                    val isSelected = sliderValue == preset
                    FilledTonalButton(
                        onClick = {
                            sliderValue = preset
                            onSpeedSet(preset)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isSelected)
                                MaterialTheme.colorScheme.primaryContainer
                            else
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (isSelected)
                                MaterialTheme.colorScheme.onPrimaryContainer
                            else
                                MaterialTheme.colorScheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "${preset}x",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            // ⚡ 变调开关：开启后音高随倍速自动变调（pitch == speed），关闭时保持原调
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    // ⚡ 整行点击用 toggleable 统一处理：若同时保留 Row.clickable + Switch
                    //    的 onCheckedChange，点击 Switch 时两个事件都会触发（Compose 中子
                    //    组件不自动消费父组件点击），两次取反值相反、异步写入竞争 → 开关
                    //    弹回/关不上。
                    .toggleable(
                        value = pitchFollowSpeed,
                        onValueChange = onPitchFollowSpeedToggle
                    )
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.playback_speed_pitch_follow),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.playback_speed_pitch_follow_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = pitchFollowSpeed,
                    // ⚡ 交互由 Row 的 toggleable 统一处理（避免双重触发），此处仅显示状态
                    onCheckedChange = null
                )
            }

            // ⚡ 独立变调（变速归变速、变调归变调）：联动关闭时可用半音滑杆单独调音调；
            //    联动开启时音调跟随倍速，滑杆禁用并提示。
            var pitchSemitones by remember(playbackPitch, pitchFollowSpeed) {
                mutableStateOf(playbackPitchRatioToSemitones(playbackPitch).toFloat())
            }
            val pitchSliderValue = pitchSemitones.coerceIn(-6f, 6f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.playback_pitch_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (pitchFollowSpeed) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = if (pitchFollowSpeed) {
                            stringResource(R.string.playback_pitch_following_speed)
                        } else {
                            stringResource(
                                R.string.playback_pitch_st_format,
                                formatPitchSemitones(pitchSliderValue.roundToInt())
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = if (pitchFollowSpeed) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }
                Slider(
                    value = pitchSliderValue,
                    onValueChange = { pitchSemitones = it },
                    onValueChangeFinished = {
                        if (!pitchFollowSpeed) {
                            onPitchSet(playbackPitchSemitonesToRatio(pitchSliderValue.roundToInt()))
                        }
                    },
                    valueRange = -6f..6f,
                    steps = 11,
                    enabled = !pitchFollowSpeed
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(-6, -3, 0, 3, 6).forEach { preset ->
                        val isSelected = !pitchFollowSpeed && pitchSliderValue.roundToInt() == preset
                        FilledTonalButton(
                            onClick = {
                                pitchSemitones = preset.toFloat()
                                if (!pitchFollowSpeed) {
                                    onPitchSet(playbackPitchSemitonesToRatio(preset))
                                }
                            },
                            enabled = !pitchFollowSpeed,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (isSelected)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (isSelected)
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                else
                                    MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = formatPitchSemitones(preset),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/**
 * 格式化倍速显示：四舍五入到 2 位小数并去掉多余尾零，避免 float 浮点误差
 * 显示成 10 位小数（如 1.1000000238x）。1.0 → "1x"，1.1 → "1.1x"，0.75 → "0.75x"。
 */
private fun formatPlaybackSpeed(speed: Float): String {
    val normalized = Math.round(speed * 100) / 100.0
    val text = String.format(java.util.Locale.ROOT, "%.2f", normalized)
        .trimEnd('0')
        .trimEnd('.')
    return "${text}x"
}

/** ⚡ 独立变调：倍率 → 半音（ratio = 2^(semi/12)）。 */
internal fun playbackPitchRatioToSemitones(ratio: Float): Int =
    (kotlin.math.ln(kotlin.math.abs(ratio).coerceAtLeast(1e-6f).toDouble()) /
        kotlin.math.ln(2.0) * 12.0)
        .roundToInt()
        .coerceIn(-6, 6)

/** ⚡ 独立变调：半音 → 倍率（ratio = 2^(semi/12)）。 */
internal fun playbackPitchSemitonesToRatio(semitones: Int): Float =
    2.0.pow(semitones.coerceIn(-6, 6) / 12.0).toFloat()

/** 半音文案：0 → "0"，正数带 "+"（如 "+3"）。 */
internal fun formatPitchSemitones(semitones: Int): String = when {
    semitones > 0 -> "+$semitones"
    else -> "$semitones"
}

/**
 * 广播电台播放时的热门电台推荐区。
 * 展示热门电台卡片，点击即可切换电台；仅横屏（右侧布局）显示，
 * 竖屏/数据未加载时不显示任何指示（红点/播放中已移除）。
 */
@Composable
private fun RadioRecommendationSection(
    currentSongId: String,
    onBaseColor: Color,
    baseColor: Color,
    onStationClick: (RadioStation) -> Unit,
    isLandscape: Boolean = false
) {
    val radioViewModel: RadioViewModel = hiltViewModel()
    val uiState by radioViewModel.uiState.collectAsStateWithLifecycle()
    // 进入推荐区时确保热门电台数据已加载（播放器可直接打开，无需先经过电台主页）
    LaunchedEffect(Unit) {
        if (uiState.topStations.isEmpty()) radioViewModel.loadTopStations()
    }
    // 始终使用独立的热门电台列表（与当前列表模式无关），过滤掉当前正在播放的电台
    val topStations = uiState.topStations
    val recommendations = remember(topStations, currentSongId) {
        topStations
            .filter { currentSongId != com.theveloper.pixelplay.data.radio.RadioStationMedia.mediaId(it.uuid) }
            .take(20)
    }
    // 仅横屏（右侧布局）显示热门电台列表；竖屏（手机或平板）不显示任何指示。
    val isLandscapeOrientation = isLandscape

    if (!isLandscapeOrientation || recommendations.isEmpty()) return

    // 横屏：热门电台列表放入深色圆角容器（不透明实色，由播放器取色主色加深得到，遵循播放器取色）
    val panelColor = lerpColor(baseColor, Color.Black, 0.45f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        // 圆角与控制区（BottomToggleRow 60dp）同步，视觉一致
        shape = RoundedCornerShape(35.dp),
        color = panelColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Radio,
                    contentDescription = null,
                    tint = onBaseColor.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(R.string.radio_recommendations),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                    color = onBaseColor.copy(alpha = 0.75f)
                )
            }
            // 平板/横屏：媒体库风格列表（圆形封面 + 副标题 + 播放指示），取色跟随播放器
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(
                    items = recommendations.take(10),
                    key = { it.uuid }
                ) { station ->
                    RadioSuggestionCard(
                        station = station,
                        isPlaying = currentSongId == com.theveloper.pixelplay.data.radio.RadioStationMedia.mediaId(station.uuid),
                        onBaseColor = onBaseColor,
                        onClick = { onStationClick(station) }
                    )
                }
            }
        }
    }
}

/**
 * 广播播放器中的热门电台推荐卡片。
 * 与电台主页列表一致的显示效果：卡片式背景 + 方形圆角封面（播放时变圆）+ 播放高亮；
 * 颜色跟随播放器取色（onBaseColor），而非应用主题色。
 */
@Composable
private fun RadioSuggestionCard(
    station: RadioStation,
    isPlaying: Boolean,
    onBaseColor: Color,
    onClick: () -> Unit
) {
    val transition = updateTransition(isPlaying, label = "RadioSuggestionCardTransition")
    val highlightProgress by transition.animateFloat(
        transitionSpec = { tween(durationMillis = 400) },
        label = "highlightProgress"
    ) { if (it) 1f else 0f }
    val animatedCornerRadius = lerp(22.dp, 50.dp, highlightProgress)
    val animatedAlbumCornerRadius = lerp(10.dp, 50.dp, highlightProgress)
    val surfaceShape = RoundedCornerShape(animatedCornerRadius)
    val albumShape = RoundedCornerShape(animatedAlbumCornerRadius)

    val baseContainerColor = onBaseColor.copy(alpha = 0.08f)
    val containerColor = lerpColor(baseContainerColor, onBaseColor.copy(alpha = 0.16f), highlightProgress)
    val contentColor = lerpColor(onBaseColor.copy(alpha = 0.9f), onBaseColor, highlightProgress)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(surfaceShape)
            .clickable(onClick = onClick),
        shape = surfaceShape,
        color = containerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 封面：电台 logo，缺失时显示收音机占位图标
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(onBaseColor.copy(alpha = 0.08f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (!station.favicon.isNullOrBlank()) {
                    SmartImage(
                        model = station.favicon.orEmpty(),
                        contentDescription = station.name,
                        contentScale = ContentScale.Crop,
                        shape = albumShape,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Radio,
                        contentDescription = null,
                        tint = onBaseColor.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = station.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = com.theveloper.pixelplay.data.radio.RadioStationMedia.describe(station),
                    style = MaterialTheme.typography.bodyMedium,
                    color = onBaseColor.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isPlaying) {
                Spacer(Modifier.width(8.dp))
                PlayingEqIcon(color = onBaseColor, isPlaying = true)
            }
        }
    }
}

/**
 * 广播电台 LIVE 徽标（竖屏歌曲信息区右侧，替代歌词/评论按钮）。
 */
@Composable
private fun RadioLiveBadge(
    chipColor: Color,
    chipContentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = chipColor,
        modifier = Modifier.padding(end = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Radio,
                contentDescription = null,
                tint = chipContentColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = stringResource(R.string.radio_live_badge),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                color = chipContentColor
            )
        }
    }
}

/**
 * Parallel layout for tablets: player controls on left, lyrics on right.
 * Left side is scrollable to prevent overflow on smaller tablet windows.
 * Right side only shows lyrics (no controls/search/background).
 */
@androidx.annotation.OptIn(UnstableApi::class, ExperimentalMaterial3ExpressiveApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullPlayerParallelLayout(
    paddingValues: PaddingValues,
    albumCoverSection: @Composable (Modifier) -> Unit,
    songMetadataSection: @Composable () -> Unit,
    playerProgressSection: @Composable () -> Unit,
    controlsSection: @Composable () -> Unit,
    isRadioPlayback: Boolean,
    showLyricsSheet: Boolean,
    playerViewModel: PlayerViewModel,
    lyricsSearchUiState: LyricsSearchUiState,
    lyricsSyncOffset: Int,
    lyricsFontFamily: String,
    lyricsFontSize: String,
    customPlayerBackgroundEnabled: Boolean,
    customPlayerBackgroundUri: String?,
    customPlayerBackgroundMode: com.theveloper.pixelplay.data.preferences.PlayerBackgroundMode,
    customPlayerBackgroundBlurRadius: Int,
    customPlayerControlsOpacity: Int,
    lyricsGradientOverlayEnabled: Boolean,
    lyricsSolidOverlayAlpha: Float,
    lyricsBackgroundStyle: BackgroundStyle,
    immersiveLyricsEnabled: Boolean,
    immersiveLyricsTimeout: Long,
    isImmersiveTemporarilyDisabled: Boolean,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    isFavoriteProvider: () -> Boolean,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    showLyricsSettings: Boolean = false,
    onToggleLyricsSettings: () -> Unit = {},
    showLyricsTrackInfo: Boolean,
    isExplainingLyrics: Boolean,
    lyricsExplanation: String?,
    lyricsExplanationEnabled: Boolean,
    onDismissExplanation: () -> Unit,
    // ⚡ 供平行布局的歌词设置复用普通模式的字体导入
    onImportCustomFont: () -> Unit = {},
    // ⚡ 平行布局 + Expressive：左侧直接渲染 Expressive 播放器（右侧仍为歌词）
    expressiveLeftContent: (@Composable () -> Unit)? = null
) {

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        if (expressiveLeftContent != null) {
            // ⚡ 左侧播放器切换为 Expressive 样式（由调用方根据 playerStyle 决定）
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                expressiveLeftContent()
            }
        } else {
            // Left side: Player controls
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                // ⚡ 平行布局左栏是「固定视口」：不再使用 verticalScroll（此前在小高度平板上
                //   会把整块播放器当成可滚动内容，用户能上下拖动、布局也跟着跑）。
                //   这里改为封面区 weight(1f) 吸收剩余高度：底部信息 / 进度 / 控制栏保持
                //   自然高度固定在底部，封面按「栏宽 × 剩余高度」取正方形并居中，
                //   永远不会把控制栏顶出视口，也不需要滚动。
                val columnVerticalPadding = 12.dp
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = columnVerticalPadding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Album cover — 吸收剩余空间，边长同时受栏宽与剩余高度约束
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val coverSize = minOf(maxWidth * 0.72f, maxHeight)
                        albumCoverSection(Modifier.size(coverSize))
                    }

                    Spacer(Modifier.height(4.dp))

                    // Song metadata
                    songMetadataSection()

                    Spacer(Modifier.height(8.dp))

                    // Progress bar
                    playerProgressSection()

                    Spacer(Modifier.height(6.dp))

                    // Controls
                    controlsSection()
                }
            }
        }

        // Divider
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .padding(vertical = 32.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        )

        // Right side: Lyrics only (no controls/search)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            ParallelLyricsPanel(
                stablePlayerStateFlow = playerViewModel.stablePlayerState,
                playbackPositionFlow = playerViewModel.currentPlaybackPosition,
                lyricsSyncOffset = lyricsSyncOffset,
                onSeekTo = { playerViewModel.seekTo(it) },
                onMoreClick = onToggleLyricsSettings,
                gradientOverlayEnabled = lyricsGradientOverlayEnabled,
                lyricsFontFamily = lyricsFontFamily,
                lyricsFontSize = lyricsFontSize
            )

            // ⚡ 歌词设置：与普通模式完全一致，直接复用 LyricsMoreBottomSheet
            if (showLyricsSettings) {
                ParallelLyricsMoreSheet(
                    playerViewModel = playerViewModel,
                    onDismissRequest = onToggleLyricsSettings,
                    lyricsFontSize = lyricsFontSize,
                    lyricsFontFamily = lyricsFontFamily,
                    immersiveLyricsEnabled = immersiveLyricsEnabled,
                    isImmersiveTemporarilyDisabled = isImmersiveTemporarilyDisabled,
                    isShuffleEnabled = isShuffleEnabled,
                    repeatMode = repeatMode,
                    isFavoriteProvider = isFavoriteProvider,
                    onShuffleToggle = onShuffleToggle,
                    onRepeatToggle = onRepeatToggle,
                    onFavoriteToggle = onFavoriteToggle,
                    onImportCustomFont = onImportCustomFont
                )
            }
        }
    }
}

/**
 * 平行布局歌词设置：直接复用普通模式的 [LyricsMoreBottomSheet]，
 * 保证「歌词右下角省略号」在平板平行布局与普通模式下打开完全一致的设置界面。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ParallelLyricsMoreSheet(
    playerViewModel: PlayerViewModel,
    onDismissRequest: () -> Unit,
    lyricsFontSize: String,
    lyricsFontFamily: String,
    immersiveLyricsEnabled: Boolean,
    isImmersiveTemporarilyDisabled: Boolean,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    isFavoriteProvider: () -> Boolean,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onImportCustomFont: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 局部状态：保存歌词 / 同步控件
    var showSaveLyricsDialog by remember { mutableStateOf(false) }
    var showSyncControls by remember { mutableStateOf(false) }

    // 当前歌曲与歌词
    val stableState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
    val lyrics = stableState.lyrics
    val currentSong = stableState.currentSong
    val showSyncedLyrics = !lyrics?.synced.isNullOrEmpty()
    val hasTranslatedLyrics = lyrics?.synced?.any { !it.translation.isNullOrBlank() } == true
    val hasRomanizedLyrics = lyrics?.synced?.any { !it.romanization.isNullOrBlank() } == true

    // 读取 DataStore 偏好（与普通模式完全一致）
    val lyricsAlignment by remember(context) {
        context.dataStore.data.map { it[stringPreferencesKey("lyrics_alignment")] ?: "left" }
    }.collectAsStateWithLifecycle(initialValue = "left")

    val showTranslation by remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("show_lyrics_translation")] ?: true }
    }.collectAsStateWithLifecycle(initialValue = true)

    val showRomanization by remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("show_lyrics_romanization")] ?: true }
    }.collectAsStateWithLifecycle(initialValue = true)

    val keepScreenOn by remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("keep_screen_on_lyrics")] ?: false }
    }.collectAsStateWithLifecycle(initialValue = false)

    LyricsMoreBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        lyrics = lyrics,
        showSyncedLyrics = showSyncedLyrics,
        isSyncControlsVisible = showSyncControls,
        onSaveLyricsAsLrc = { showSaveLyricsDialog = true },
        onResetImportedLyrics = { playerViewModel.resetLyricsForCurrentSong() },
        onSearchLyricsOnline = { playerViewModel.fetchLyricsForCurrentSong(true) },
        onTranslateViaAi = { playerViewModel.translateLyricsViaAi() },
        onExplainLyricsViaAi = { playerViewModel.explainCurrentLyrics() },
        onToggleSyncControls = { showSyncControls = !showSyncControls },
        isImmersiveTemporarilyDisabled = isImmersiveTemporarilyDisabled,
        onSetImmersiveTemporarilyDisabled = { playerViewModel.setImmersiveTemporarilyDisabled(it) },
        keepScreenOn = keepScreenOn,
        onKeepScreenOnChange = { enabled ->
            scope.launch {
                context.dataStore.edit { prefs -> prefs[booleanPreferencesKey("keep_screen_on_lyrics")] = enabled }
            }
        },
        lyricsAlignment = lyricsAlignment,
        onLyricsAlignmentChange = { newAlignment ->
            scope.launch {
                context.dataStore.edit { prefs -> prefs[stringPreferencesKey("lyrics_alignment")] = newAlignment }
            }
        },
        hasTranslatedLyrics = hasTranslatedLyrics,
        hasRomanizedLyrics = hasRomanizedLyrics,
        showTranslation = showTranslation,
        showRomanization = showRomanization,
        onShowTranslationChange = { enabled ->
            scope.launch {
                context.dataStore.edit { prefs -> prefs[booleanPreferencesKey("show_lyrics_translation")] = enabled }
            }
        },
        onShowRomanizationChange = { enabled ->
            scope.launch {
                context.dataStore.edit { prefs -> prefs[booleanPreferencesKey("show_lyrics_romanization")] = enabled }
            }
        },
        lyricsFontSize = lyricsFontSize,
        onLyricsFontSizeChange = { playerViewModel.setLyricsFontSize(it) },
        lyricsFontFamily = lyricsFontFamily,
        onLyricsFontFamilyChange = { playerViewModel.setLyricsFontFamily(it) },
        onImportCustomFont = onImportCustomFont,
        immersiveLyricsEnabled = immersiveLyricsEnabled,
        isShuffleEnabled = isShuffleEnabled,
        repeatMode = repeatMode,
        isFavoriteProvider = isFavoriteProvider,
        onShuffleToggle = onShuffleToggle,
        onRepeatToggle = onRepeatToggle,
        onFavoriteToggle = onFavoriteToggle
    )

    // Save Lyrics Dialog（与普通模式一致）
    if (showSaveLyricsDialog && lyrics != null && currentSong != null) {
        val hasSynced = !lyrics.synced.isNullOrEmpty()
        val hasPlain = !lyrics.plain.isNullOrEmpty()

        PixelAlertDialog(
            onDismissRequest = { showSaveLyricsDialog = false },
            title = { Text(stringResource(R.string.save_lyrics_dialog_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.save_lyrics_dialog_message))
                    Spacer(modifier = Modifier.height(16.dp))
                    if (hasSynced) {
                        FilledTonalButton(
                            onClick = {
                                showSaveLyricsDialog = false
                                playerViewModel.saveLyricsToFile(currentSong, lyrics, true)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.save_synced_lyrics))
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (hasPlain) {
                        OutlinedButton(
                            onClick = {
                                showSaveLyricsDialog = false
                                playerViewModel.saveLyricsToFile(currentSong, lyrics, false)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.save_plain_lyrics))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSaveLyricsDialog = false }) {
                    Text(stringResource(R.string.cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }
}

/**
 * Lightweight lyrics-only panel for parallel layout.
 * Shows synced/plain lyrics without background, controls, search, or other extras.
 */
@Composable
private fun ParallelLyricsPanel(
    stablePlayerStateFlow: StateFlow<StablePlayerState>,
    playbackPositionFlow: StateFlow<Long>,
    lyricsSyncOffset: Int,
    onSeekTo: (Long) -> Unit,
    onMoreClick: () -> Unit = {},
    gradientOverlayEnabled: Boolean = true,
    lyricsFontFamily: String = "DEFAULT",
    lyricsFontSize: String = "DEFAULT"
) {
    val lyrics by stablePlayerStateFlow
        .map { it.lyrics }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = null)
    val isLoadingLyrics by stablePlayerStateFlow
        .map { it.isLoadingLyrics }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = false)
    // 逐字填充在两次进度采样之间按帧平滑外推，需要知道是否正在播放
    val parallelIsPlaying by stablePlayerStateFlow
        .map { it.isPlaying }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = false)
    val parallelCurrentSong by stablePlayerStateFlow
        .map { it.currentSong }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = null)

    // 使用专辑取色主题（与主歌词页一致）
    val colorScheme = LocalMaterialTheme.current
    val sheetColors = remember(colorScheme) { lyricsSheetColors(colorScheme) }
    val containerColor = sheetColors.container
    val accentColor = sheetColors.lyricHighlight
    // 应用字体设置（与普通模式 LyricsSheet 的映射一致）
    val context = LocalContext.current
    val parallelBaseFontSize = when (lyricsFontSize) {
        "SMALL" -> 14.sp
        "DEFAULT" -> 20.sp
        "LARGE" -> 26.sp
        "EXTRA_LARGE" -> 32.sp
        else -> 20.sp
    }
    val parallelFontFamily = remember(lyricsFontFamily) {
        com.theveloper.pixelplay.ui.theme.resolveLyricsFontFamily(context, lyricsFontFamily)
    }
    val textStyle = MaterialTheme.typography.titleLarge.copy(
        fontFamily = parallelFontFamily,
        fontSize = parallelBaseFontSize,
        lineHeight = (parallelBaseFontSize.value * 1.4f).sp
    )

    // Read alignment preference
    val lyricsAlignment by remember(context) {
        context.dataStore.data.map { it[stringPreferencesKey("lyrics_alignment")] ?: "left" }
    }.collectAsStateWithLifecycle(initialValue = "left")

    val showTranslation by remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("show_lyrics_translation")] ?: true }
    }.collectAsStateWithLifecycle(initialValue = true)

    val showRomanization by remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("show_lyrics_romanization")] ?: true }
    }.collectAsStateWithLifecycle(initialValue = true)

    val useAnimatedLyrics by remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("use_animated_lyrics")] ?: true }
    }.collectAsStateWithLifecycle(initialValue = true)

    val animatedLyricsBlurEnabled by remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("animated_lyrics_blur_enabled")] ?: true }
    }.collectAsStateWithLifecycle(initialValue = true)

    val animatedLyricsBlurStrength by remember(context) {
        context.dataStore.data.map { it[floatPreferencesKey("animated_lyrics_blur_strength")] ?: 1f }
    }.collectAsStateWithLifecycle(initialValue = 1f)

    val parallelLineSpacing by remember(context) {
        context.dataStore.data.map { it[floatPreferencesKey("lyrics_line_spacing_multiplier")] ?: 1.4f }
    }.collectAsStateWithLifecycle(initialValue = 1.4f)

    val parallelFontWeight by remember(context) {
        context.dataStore.data.map { it[intPreferencesKey("lyrics_text_weight")] ?: 0 }
    }.collectAsStateWithLifecycle(initialValue = 0)

    val currentLineExtraSizeSp by remember(context) {
        context.dataStore.data.map { it[floatPreferencesKey("lyrics_current_extra_size_sp")] ?: 0f }
    }.collectAsStateWithLifecycle(initialValue = 0f)

    val lyricsLetterSpacing by remember(context) {
        context.dataStore.data.map { it[floatPreferencesKey("lyrics_letter_spacing_em")] ?: 0f }
    }.collectAsStateWithLifecycle(initialValue = 0f)

    val lyricsTextEffect by remember(context) {
        context.dataStore.data.map { it[stringPreferencesKey("lyrics_text_effect")] ?: "FILLED" }
    }.collectAsStateWithLifecycle(initialValue = "FILLED")

    val showSynced = remember(lyrics, isLoadingLyrics) {
        when {
            isLoadingLyrics -> null
            !lyrics?.synced.isNullOrEmpty() -> true
            !lyrics?.plain.isNullOrEmpty() -> false
            else -> null
        }
    }

    // ⚡ 歌词长按分享（与普通模式 LyricsSheet 完全一致）：平行布局此前没接 onLineLongPress，
    //    长按歌词没有任何反应。这里补上：长按某行 → 打开分享面板并默认选中该行。
    var shareLyricIndex by remember { mutableStateOf<Int?>(null) }
    val shareSong by stablePlayerStateFlow
        .map { it.currentSong }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = null)

    Box(modifier = Modifier.fillMaxSize()) {
        when (showSynced) {
            null -> {
                // Loading
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (isLoadingLyrics) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.loading_lyrics),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(8.dp))
                            androidx.compose.material3.LinearWavyProgressIndicator(
                                trackColor = accentColor.copy(alpha = 0.4f),
                                color = accentColor,
                                modifier = Modifier.width(100.dp)
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.lyrics_not_found),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            true -> {
                lyrics?.synced?.let { synced ->
                    val syncedListState = rememberLazyListState()
                    // 长按分享面板（默认选中长按的那一行）
                    val shareIndex = shareLyricIndex
                    val shareSongNow = shareSong
                    if (shareIndex != null && shareSongNow != null) {
                        com.theveloper.pixelplay.presentation.components.LyricShareDialog(
                            title = shareSongNow.title,
                            artist = shareSongNow.displayArtist,
                            artworkUrl = shareSongNow.albumArtUriString,
                            lines = synced.map { it.line },
                            initialIndex = shareIndex,
                            onDismiss = { shareLyricIndex = null }
                        )
                    }
                    com.theveloper.pixelplay.presentation.components.LyricKtLyricsView(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        lyrics = requireNotNull(lyrics),
                        durationMs = parallelCurrentSong?.duration ?: 0L,
                        playbackPositionFlow = playbackPositionFlow,
                        isPlaying = parallelIsPlaying,
                        lyricsSyncOffset = lyricsSyncOffset,
                        previewSeekPosition = null,
                        fontFamilyKey = lyricsFontFamily,
                        mainTextSizeSp = textStyle.fontSize.value,
                        lineSpacingMultiplier = parallelLineSpacing,
                        fontWeight = parallelFontWeight,
                        showTranslation = showTranslation,
                        showRomanization = showRomanization,
                        useAnimatedLyrics = useAnimatedLyrics,
                        animatedLyricsBlurEnabled = animatedLyricsBlurEnabled,
                        animatedLyricsBlurStrength = animatedLyricsBlurStrength,
                        bottomInset = 80.dp,
                        lyricsAlignment = lyricsAlignment,
                        currentLineExtraSizeSp = currentLineExtraSizeSp,
                        letterSpacingEm = lyricsLetterSpacing,
                        lyricsTextEffect = lyricsTextEffect,
                        onSeek = { targetMs ->
                            onSeekTo((targetMs - lyricsSyncOffset).coerceAtLeast(0L))
                        },
                        onLongPressLine = { index -> shareLyricIndex = index }
                    )
                }
            }

            false -> {
                lyrics?.plain?.let { plain ->
                    val staticListState = rememberLazyListState()
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = staticListState,
                        contentPadding = PaddingValues(
                            start = 24.dp, end = 24.dp,
                            top = 80.dp, bottom = 80.dp
                        )
                    ) {
                        itemsIndexed(
                            items = plain,
                            key = { index, line -> "$index-$line" }
                        ) { _, line ->
                            com.theveloper.pixelplay.presentation.components.PlainLyricsLine(
                                line = line,
                                style = textStyle,
                                lyricsAlignment = lyricsAlignment,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
        }

        // 右下角省略号按钮（歌词设置入口）
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 24.dp)
        ) {
            FilledIconButton(
                onClick = onMoreClick,
                modifier = Modifier.size(40.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = localizedStringResource(R.string.ui_lyrics_settings)
                )
            }
        }
    }
}
