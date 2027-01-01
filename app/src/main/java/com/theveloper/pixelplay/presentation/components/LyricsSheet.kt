package com.theveloper.pixelplay.presentation.components

import android.os.Build
import com.theveloper.pixelplay.presentation.components.PixelAlertDialog
import android.os.SystemClock
import android.widget.Toast
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.ui.theme.resolveLyricsFontFamily
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.MainActivity
import dev.chrisbanes.haze.hazeSource
import androidx.activity.compose.BackHandler
import com.theveloper.pixelplay.presentation.components.scoped.LyricsPredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.ContentScale
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.AutoScrollingText
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.util.lerp
import androidx.compose.material3.rememberModalBottomSheetState
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.consumePositionChange
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import kotlinx.coroutines.delay
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.layout.onSizeChanged

import com.theveloper.pixelplay.data.model.SyncedLine
import com.theveloper.pixelplay.data.model.SyncedWord
import com.theveloper.pixelplay.data.repository.LyricsSearchResult
import com.theveloper.pixelplay.presentation.screens.TabAnimation
import com.theveloper.pixelplay.presentation.components.subcomps.FetchLyricsDialog
import com.theveloper.pixelplay.presentation.components.subcomps.PlayerSeekBar
import com.theveloper.pixelplay.presentation.viewmodel.LyricsSearchUiState
import com.theveloper.pixelplay.presentation.viewmodel.StablePlayerState
import com.theveloper.pixelplay.ui.theme.GoogleSansRounded
import com.theveloper.pixelplay.utils.BubblesLine
import com.theveloper.pixelplay.utils.ProviderText
import com.theveloper.pixelplay.presentation.components.snapping.ExperimentalSnapperApi
import com.theveloper.pixelplay.presentation.components.snapping.SnapperLayoutInfo
import com.theveloper.pixelplay.presentation.components.snapping.rememberLazyListSnapperLayoutInfo
import com.theveloper.pixelplay.presentation.components.snapping.rememberSnapperFlingBehavior
import com.theveloper.pixelplay.utils.LyricsUtils
import com.theveloper.pixelplay.presentation.components.subcomps.LyricsMoreBottomSheet
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.theveloper.pixelplay.data.preferences.BackgroundStyle
import com.theveloper.pixelplay.data.preferences.dataStore
import com.theveloper.pixelplay.data.preferences.PlayerBackgroundMode

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import com.theveloper.pixelplay.presentation.components.subcomps.PlayingEqIcon
import com.theveloper.pixelplay.utils.MultiLangRomanizer

internal data class LyricsSheetColors(
    val container: Color,
    val content: Color,
    val controlContainer: Color,
    val controlContent: Color,
    val accent: Color,
    val accentContent: Color,
    val lyricHighlight: Color,
    val playPauseContainer: Color,
    val playPauseContent: Color,
    val syncButtonContainer: Color,
    val syncButtonContent: Color
)

internal fun lyricsSheetColors(colorScheme: ColorScheme, forceMono: Boolean = false): LyricsSheetColors {
    // ⚡ 强制黑白（歌词界面的开关，默认关闭）：跟随主题明暗 —— 暗色主题白色、亮色主题黑色；
    //    填充按钮（播放/同步）同样变黑白，内容取反色。关闭时逐字节与原实现一致。
    if (forceMono) {
        val darkTheme = colorScheme.surface.luminance() < 0.5f
        val mono = if (darkTheme) Color.White else Color.Black
        val inverse = if (darkTheme) Color.Black else Color.White
        return LyricsSheetColors(
            container = colorScheme.primaryContainer,
            content = mono,
            controlContainer = colorScheme.surfaceContainerLowest,
            controlContent = mono,
            accent = mono,
            accentContent = inverse,
            lyricHighlight = mono,
            playPauseContainer = mono,
            playPauseContent = inverse,
            syncButtonContainer = mono,
            syncButtonContent = inverse
        )
    }
    val container = colorScheme.primaryContainer
    val content = colorScheme.onPrimaryContainer
    val accent = colorScheme.primary
    val accentContent = colorScheme.onPrimary

    return LyricsSheetColors(
        container = container,
        content = content,
        controlContainer = colorScheme.surfaceContainerLowest,
        controlContent = colorScheme.onSurface,
        accent = accent,
        accentContent = accentContent,
        lyricHighlight = preferredContrastColor(
            background = container,
            preferred = accent,
            fallback = content
        ),
        playPauseContainer = colorScheme.tertiaryFixedDim,
        playPauseContent = colorScheme.onTertiaryFixed,
        syncButtonContainer = colorScheme.secondaryFixedDim,
        syncButtonContent = colorScheme.onSecondaryFixed
    )
}

private fun preferredContrastColor(
    background: Color,
    preferred: Color,
    fallback: Color,
    minContrastRatio: Double = 4.5
): Color {
    if (contrastRatio(preferred, background) >= minContrastRatio) return preferred
    if (contrastRatio(fallback, background) >= minContrastRatio) return fallback

    val blackContrast = contrastRatio(Color.Black, background)
    val whiteContrast = contrastRatio(Color.White, background)
    return if (blackContrast >= whiteContrast) Color.Black else Color.White
}

private fun contrastRatio(foreground: Color, background: Color): Double {
    val foregroundLuminance = foreground.relativeLuminance()
    val backgroundLuminance = background.relativeLuminance()
    val lighter = maxOf(foregroundLuminance, backgroundLuminance)
    val darker = minOf(foregroundLuminance, backgroundLuminance)
    return (lighter + 0.05) / (darker + 0.05)
}

private fun Color.relativeLuminance(): Double {
    val argb = encodedSrgbArgb()
    val red = linearizedChannel((argb shr 16) and 0xFF)
    val green = linearizedChannel((argb shr 8) and 0xFF)
    val blue = linearizedChannel(argb and 0xFF)
    return (0.2126 * red) + (0.7152 * green) + (0.0722 * blue)
}

private fun Color.encodedSrgbArgb(): Int = (value shr 32).toInt()

private fun linearizedChannel(channel: Int): Double {
    val value = channel / 255.0
    return if (value <= 0.03928) {
        value / 12.92
    } else {
        ((value + 0.055) / 1.055).pow(2.4)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsSheet(
    stablePlayerStateFlow: StateFlow<StablePlayerState>,
    playbackPositionFlow: StateFlow<Long>,
    lyricsSearchUiState: LyricsSearchUiState,
    resetLyricsForCurrentSong: () -> Unit,
    onSearchLyrics: (Boolean) -> Unit,
    onPickResult: (LyricsSearchResult) -> Unit,
    onManualSearch: (String, String?) -> Unit,
    onImportLyrics: () -> Unit,
    onDismissLyricsSearch: () -> Unit,
    lyricsSyncOffset: Int,
    onLyricsSyncOffsetChange: (Int) -> Unit,
    lyricsTextStyle: TextStyle,
    lyricsFontSize: String,
    onLyricsFontSizeChange: (String) -> Unit,
    lyricsFontFamily: String,
    onLyricsFontFamilyChange: (String) -> Unit,
    onImportCustomFont: () -> Unit,
    colorScheme: ColorScheme,
    onBackClick: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    immersiveLyricsEnabled: Boolean,
    immersiveLyricsTimeout: Long,
    isImmersiveTemporarilyDisabled: Boolean,
    onSetImmersiveTemporarilyDisabled: (Boolean) -> Unit,
    onSaveLyricsToFile: (Song, Lyrics, Boolean) -> Unit,
    onTranslateViaAi: () -> Unit,
    onExplainLyricsViaAi: () -> Unit,
    isExplainingLyrics: Boolean = false,
    lyricsExplanation: String? = null,
    lyricsExplanationEnabled: Boolean = false,
    onDismissExplanation: () -> Unit = {},
    // BottomToggleRow Params
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    isFavoriteProvider: () -> Boolean,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onFavoriteToggle: () -> Unit,
    showLyricsTrackInfo: Boolean,
    customPlayerBackgroundEnabled: Boolean,
    customPlayerBackgroundUri: String?,
    customPlayerBackgroundMode: PlayerBackgroundMode,
    customPlayerBackgroundBlurRadius: Int,
    customPlayerControlsOpacity: Int,
    lyricsGradientOverlayEnabled: Boolean,
    lyricsSolidOverlayAlpha: Float = 0f,
    /** 歌词页背景样式：绚丽流体 / 取色（静态封面主色）/ 纯色（跟随主题） */
    lyricsBackgroundStyle: BackgroundStyle = BackgroundStyle.VIBRANT,
    /** 歌词界面按钮 / 文字强制黑白（跟随主题明暗），默认关闭 */
    forceMonoColors: Boolean = false,
    modifier: Modifier = Modifier,
    swipeThreshold: Dp = 100.dp,
    highlightZoneFraction: Float = 0.08f, // Reduced from 0.22 for less padding
    highlightOffsetDp: Dp = 32.dp,
    autoscrollAnimationSpec: AnimationSpec<Float>? = null // null = auto-detect from preference
) {
    // ─── Enter / Exit animation state ────────────────────────────────────────
    // Mirrors the player-sheet pattern: a plain Float in state drives graphicsLayer
    // at draw-phase (no recomposition per frame). 0f = fully visible, 1f = dismissed.
    var backProgress by remember { mutableFloatStateOf(1f) }

    // Draw-phase lambda provider — read only inside graphicsLayer so layout is never
    // re-triggered during the gesture (same technique as SheetVisualState).
    val backProgressProvider = rememberUpdatedState(backProgress)

    // Enter animation: slide up from +6 % height + fade in.
    LaunchedEffect(Unit) {
        val anim = Animatable(1f)
        anim.animateTo(
            targetValue = 0f,
            animationSpec = spring(
                stiffness = Spring.StiffnessMediumLow,
                dampingRatio = Spring.DampingRatioLowBouncy
            )
        ) { backProgress = value }
    }

    // Predictive-back (Android 13+) or plain back on older devices.
    LyricsPredictiveBackHandler(
        enabled = true,
        onProgressChanged = { backProgress = it },
        onBack = onBackClick
    )

    // ── 拆分订阅：避免 totalDuration 每 250ms 更新导致整个页面重组 ──
    val lyrics by stablePlayerStateFlow
        .map { it.lyrics }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = null)
    val isLoadingLyrics by stablePlayerStateFlow
        .map { it.isLoadingLyrics }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = false)
    val isPlaying by stablePlayerStateFlow
        .map { it.isPlaying }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = false)
    val currentSong by stablePlayerStateFlow
        .map { it.currentSong }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = null)
    // ⚡ 歌词长按分享：记录被长按的行下标，非空时展示分享面板（多选行 → 分享文本 / 生成图片）
    var shareLyricIndex by remember { mutableStateOf<Int?>(null) }
    // totalDuration 只在 SyncedLyricsList 内部使用，单独订阅
    val totalDuration by stablePlayerStateFlow
        .map { it.totalDuration }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = 0L)

    val sheetColors = remember(colorScheme, forceMonoColors) {
        lyricsSheetColors(colorScheme, forceMono = forceMonoColors)
    }
    // ⚡ 取色背景样式：底色用封面配色的 primaryContainer（对齐原版
    //    SheetThemeState.playerAreaBackground = miniPlayerScheme.primaryContainer）；
    //    其余样式跟随主题 surfaceContainerLowest。
    val backgroundColor = if (lyricsBackgroundStyle == BackgroundStyle.PALETTE) {
        colorScheme.primaryContainer
    } else {
        sheetColors.controlContainer
    }
    val onBackgroundColor = sheetColors.controlContent
    val containerColor = sheetColors.container
    val contentColor = sheetColors.content
    val accentColor = sheetColors.accent
    val onAccentColor = sheetColors.accentContent
    val lyricHighlightColor = sheetColors.lyricHighlight
    val playPauseColor = sheetColors.playPauseContainer
    val onPlayPauseColor = sheetColors.playPauseContent

    val hasTranslatedLyrics = remember(lyrics) {
        // Translated lyrics read same timestamp on the lrc, not possible in plain type lyrics
        lyrics?.synced?.any { !it.translation.isNullOrBlank() } == true
    }

    val hasRomanizedLyrics = remember(lyrics) {
        val hasSynced = lyrics?.synced?.any { !it.romanization.isNullOrBlank() } == true
        val hasPlain = lyrics?.plain?.any { line ->
            MultiLangRomanizer.isScriptThatNeedsRomanization(line)
        } == true
        hasSynced || hasPlain
    }

    val context = LocalContext.current

    // Read lyrics alignment preference internally from DataStore
    val lyricsAlignmentFlow = remember(context) {
        context.dataStore.data.map { it[stringPreferencesKey("lyrics_alignment")] ?: "left" }
    }
    val lyricsAlignment by lyricsAlignmentFlow.collectAsStateWithLifecycle(initialValue = "left")

    // Read lyrics translation preference internally from DataStore
    val showLyricsTranslationFlow = remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("show_lyrics_translation")] ?: true }
    }
    val showLyricsTranslation by showLyricsTranslationFlow.collectAsStateWithLifecycle(initialValue = true)

    // Read lyrics romanization preference internally from DataStore
    val showLyricsRomanizationFlow = remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("show_lyrics_romanization")] ?: true }
    }
    val showLyricsRomanization by showLyricsRomanizationFlow.collectAsStateWithLifecycle(initialValue = true)

    // Read animated lyrics preference internally from DataStore
    val useAnimatedLyricsFlow = remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("use_animated_lyrics")] ?: true }
    }
    val useAnimatedLyrics by useAnimatedLyricsFlow.collectAsStateWithLifecycle(initialValue = true)

    val animatedLyricsBlurEnabledFlow = remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("animated_lyrics_blur_enabled")] ?: true }
    }
    val animatedLyricsBlurEnabled by animatedLyricsBlurEnabledFlow.collectAsStateWithLifecycle(initialValue = true)

    val disableBlurAllOverFlow = remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("disable_blur_all_over")] ?: false }
    }
    val disableBlurAllOver by disableBlurAllOverFlow.collectAsStateWithLifecycle(initialValue = false)

    val animatedLyricsBlurStrengthFlow = remember(context) {
        context.dataStore.data.map { it[androidx.datastore.preferences.core.floatPreferencesKey("animated_lyrics_blur_strength")] ?: 1f }
    }
    val animatedLyricsBlurStrength by animatedLyricsBlurStrengthFlow.collectAsStateWithLifecycle(initialValue = 1f)
    val lyricsExtraSizeFlow = remember(context) {
        context.dataStore.data.map { it[androidx.datastore.preferences.core.floatPreferencesKey("lyrics_current_extra_size_sp")] ?: 0f }
    }
    val lyricsExtraSize by lyricsExtraSizeFlow.collectAsStateWithLifecycle(initialValue = 0f)
    val lyricsWeightFlow = remember(context) {
        context.dataStore.data.map { it[androidx.datastore.preferences.core.intPreferencesKey("lyrics_text_weight")] ?: 0 }
    }
    val lyricsWeight by lyricsWeightFlow.collectAsStateWithLifecycle(initialValue = 0)
    val lyricsEffectFlow = remember(context) {
        context.dataStore.data.map { it[stringPreferencesKey("lyrics_text_effect")] ?: "FILLED" }
    }
    val lyricsEffect by lyricsEffectFlow.collectAsStateWithLifecycle(initialValue = "FILLED")
    val lyricsLetterSpacingFlow = remember(context) {
        context.dataStore.data.map { it[androidx.datastore.preferences.core.floatPreferencesKey("lyrics_letter_spacing_em")] ?: 0f }
    }
    val lyricsLetterSpacing by lyricsLetterSpacingFlow.collectAsStateWithLifecycle(initialValue = 0f)
    val lyricsLineSpacingFlow = remember(context) {
        context.dataStore.data.map { it[androidx.datastore.preferences.core.floatPreferencesKey("lyrics_line_spacing_multiplier")] ?: 1.4f }
    }
    val lyricsLineSpacing by lyricsLineSpacingFlow.collectAsStateWithLifecycle(initialValue = 1.4f)

    // Read keep-screen-on preference from DataStore
    val keepScreenOnFlow = remember(context) {
        context.dataStore.data.map { it[booleanPreferencesKey("keep_screen_on_lyrics")] ?: false }
    }
    var keepScreenOn by remember { mutableStateOf(false) }
    // Sync DataStore → local state
    LaunchedEffect(Unit) {
        keepScreenOnFlow.collect { keepScreenOn = it }
    }
    val coroutineScope = rememberCoroutineScope()

    // Apply FLAG_KEEP_SCREEN_ON via the window when enabled
    val view = LocalView.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val activityWindow = remember(view) { (view.context as? android.app.Activity)?.window }

    // Hide the status bar AND the bottom navigation bar (三大金刚键/手势小条) for a
    // fully immersive lyrics screen; restore both on exit.
    DisposableEffect(Unit) {
        val window = activityWindow
        val insetsController = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val previousFlags = window?.attributes?.flags ?: 0
        val previousSystemBarsBehavior = insetsController?.systemBarsBehavior
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        insetsController?.let {
            it.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(
                androidx.core.view.WindowInsetsCompat.Type.statusBars() or
                    androidx.core.view.WindowInsetsCompat.Type.navigationBars()
            )
        }
        onDispose {
            if (window != null) {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
                window.attributes = window.attributes.apply { flags = previousFlags }
            }
            insetsController?.let {
                it.show(
                    androidx.core.view.WindowInsetsCompat.Type.statusBars() or
                        androidx.core.view.WindowInsetsCompat.Type.navigationBars()
                )
                previousSystemBarsBehavior?.let { behavior ->
                    it.systemBarsBehavior = behavior
                }
            }
        }
    }

    DisposableEffect(keepScreenOn, lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && keepScreenOn) {
                keepScreenOn = false
                coroutineScope.launch {
                    context.dataStore.edit { prefs ->
                        prefs[booleanPreferencesKey("keep_screen_on_lyrics")] = false
                    }
                }
            }
        }

        if (keepScreenOn) {
            view.keepScreenOn = true
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            view.keepScreenOn = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val resolvedAutoscrollSpec = autoscrollAnimationSpec ?: if (useAnimatedLyrics) {
        spring(
            stiffness = 280f,
            dampingRatio = Spring.DampingRatioMediumBouncy
        )
    } else {
        tween(durationMillis = 450, easing = FastOutSlowInEasing)
    }

    var showFetchLyricsDialog by remember { mutableStateOf(false) }
    // Flag to prevent dialog from showing briefly after reset
    var wasResetTriggered by remember { mutableStateOf(false) }
    // Save lyrics dialog state
    var showSaveLyricsDialog by remember { mutableStateOf(false) }
    var showSyncControls by remember { mutableStateOf(false) }
    // ⚡ 用 State 持有对象而非 by 委托：拖动进度条时每帧写入都不会让整个歌词页重组，
    //   只有真正读取它的歌词列表局部作用域才重组（显著降低拖动卡顿）。
    val previewSeekPositionState = remember(currentSong?.id) { mutableStateOf<Long?>(null) }

    // 关键修复：当 isLoadingLyrics 为 true 或搜索正在加载时，
    // 即使有旧歌词也显示加载中状态，避免切歌后短暂显示上一首歌的歌词
    var showSyncedLyrics by remember(lyrics, isLoadingLyrics, lyricsSearchUiState) {
        mutableStateOf(
            if (isLoadingLyrics || lyricsSearchUiState is LyricsSearchUiState.Loading) {
                null
            } else {
                when {
                    !lyrics?.synced.isNullOrEmpty() -> true
                    !lyrics?.plain.isNullOrEmpty() -> false
                    else -> null
                }
            }
        )
    }

    val hasSyncedLyrics = remember(lyrics, isLoadingLyrics, lyricsSearchUiState) {
        !isLoadingLyrics &&
            lyricsSearchUiState !is LyricsSearchUiState.Loading &&
            !lyrics?.synced.isNullOrEmpty()
    }

    // Immersive Mode State
    var immersiveMode by remember { mutableStateOf(false) }
    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showMoreSheet by remember { mutableStateOf(false) }
    val moreSheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true
    )

    // Swipe Gesture State
    val hapticFeedback = LocalHapticFeedback.current
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var isSwipeActive by remember { mutableStateOf(false) }
    var hasTriggeredAction by remember { mutableStateOf(false) }
    val swipeThresholdPx = with(LocalDensity.current) { swipeThreshold.toPx() }
    val overlayTranslation = remember { Animatable(0f) }
    val swipeProgress = remember { Animatable(0f) }

    // Reset keep-screen-on when the physical screen goes off (power button / OEM sleep gesture).
    // ACTION_SCREEN_OFF is a guaranteed platform broadcast; no OEM can suppress it.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) {
                    keepScreenOn = false
                    coroutineScope.launch {
                        context.dataStore.edit { prefs ->
                            prefs[booleanPreferencesKey("keep_screen_on_lyrics")] = false
                        }
                    }
                }
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        onDispose { context.unregisterReceiver(receiver) }
    }

    // Auto-hide controls logic
    LaunchedEffect(immersiveLyricsEnabled, lastInteractionTime, showSyncedLyrics, isImmersiveTemporarilyDisabled) {
        if (immersiveLyricsEnabled && showSyncedLyrics == true && !isImmersiveTemporarilyDisabled) {
            delay(immersiveLyricsTimeout)
            immersiveMode = true
        } else {
            immersiveMode = false
        }
    }

    // Font Scaling
    val baseFontSize = when (lyricsFontSize) {
        "SMALL" -> 14.sp
        "DEFAULT" -> 20.sp
        "LARGE" -> 26.sp
        "EXTRA_LARGE" -> 32.sp
        else -> 20.sp
    }

    // ⚡「歌词界面自动沉浸时不放大歌词字体」开关（设置 → 外观 → 播放器与歌词外观 → 歌词界面）。
    //    键与 UserPreferencesRepository.PreferencesKeys.IMMERSIVE_LYRICS_KEEP_FONT_SIZE 一致。
    //    默认 false = 沿用现状（沉浸时字号放大到 1.25 倍）；开启后沉浸只隐藏控件，字号不动。
    val immersiveKeepFontSize by context.dataStore.data
        .map { prefs -> prefs[booleanPreferencesKey("immersive_lyrics_keep_font_size")] ?: false }
        .collectAsStateWithLifecycle(initialValue = false)

    val fontScale by animateFloatAsState(
        targetValue = if (immersiveMode && !immersiveKeepFontSize) 1.25f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "fontScale"
    )
    
    val sheetContext = LocalContext.current
    val selectedFontFamily = remember(lyricsFontFamily) {
        resolveLyricsFontFamily(sheetContext, lyricsFontFamily)
    }

    val lyricsDensity = LocalDensity.current
    val outlineWidthPx = with(lyricsDensity) { (baseFontSize * fontScale * 0.045f).toPx() }
    val scaledTextStyle = lyricsTextStyle.copy(
        fontFamily = selectedFontFamily,
        fontSize = baseFontSize * fontScale,
        lineHeight = (baseFontSize.value * lyricsLineSpacing.coerceIn(1f, 2f)).sp * fontScale,
        letterSpacing = lyricsLetterSpacing.coerceIn(0f, 0.2f).em,
        fontWeight = if (lyricsWeight > 0) FontWeight(lyricsWeight) else lyricsTextStyle.fontWeight,
        drawStyle = if (lyricsEffect == "OUTLINE") {
            androidx.compose.ui.graphics.drawscope.Stroke(width = outlineWidthPx.coerceAtLeast(1f))
        } else {
            lyricsTextStyle.drawStyle
        }
    )

    fun resetImmersiveTimer() {
        lastInteractionTime = System.currentTimeMillis()
        immersiveMode = false
    }

    LaunchedEffect(currentSong, lyrics, isLoadingLyrics, lyricsSearchUiState) {
        val song = currentSong
        if (song != null && lyrics == null && !isLoadingLyrics) {
            if (lyricsSearchUiState is LyricsSearchUiState.Idle && !wasResetTriggered) {
                val uri = song.contentUriString
                val isLocal = song.neteaseId == null &&
                    !uri.startsWith("netease://", ignoreCase = true) &&
                    !uri.startsWith("cloud://lx/", ignoreCase = true) &&
                    song.qqMusicMid == null &&
                    song.navidromeId == null &&
                    song.jellyfinId == null &&
                    song.gdriveFileId == null
                if (isLocal) {
                    showFetchLyricsDialog = true
                } else {
                    onSearchLyrics(false)
                }
            } else if (lyricsSearchUiState is LyricsSearchUiState.PickResult ||
                lyricsSearchUiState is LyricsSearchUiState.NotFound ||
                lyricsSearchUiState is LyricsSearchUiState.Error
            ) {
                showFetchLyricsDialog = true
            }
        } else if (lyrics != null || isLoadingLyrics) {
            showFetchLyricsDialog = false
            wasResetTriggered = false
        }
    }

    if (showFetchLyricsDialog && lyrics == null) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes
        ) {
            FetchLyricsDialog(
                uiState = lyricsSearchUiState,
                currentSong = currentSong,
                onConfirm = onSearchLyrics,
                onPickResult = onPickResult,
                onManualSearch = onManualSearch,
                onDismiss = {
                    showFetchLyricsDialog = false
                    wasResetTriggered = true
                    onDismissLyricsSearch()
                    if (lyrics == null && !isLoadingLyrics) {
                        onBackClick()
                    }
                },
                onImport = onImportLyrics
            )
        }
    }

    // Save Lyrics Dialog
    if (showSaveLyricsDialog && lyrics != null && currentSong != null) {
        val hasSynced = !lyrics?.synced.isNullOrEmpty()
        val hasPlain = !lyrics?.plain.isNullOrEmpty()
        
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
                                onSaveLyricsToFile(
                                    currentSong!!,
                                    lyrics!!,
                                    true
                                )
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
                                onSaveLyricsToFile(
                                    currentSong!!,
                                    lyrics!!,
                                    false
                                )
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

    

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            // ─── Enter / Predictive-back exit transformation ──────────────────
            // Read backProgressProvider inside graphicsLayer (draw-phase) — no layout
            // pass is triggered per gesture frame, same pattern as SheetVisualState.
            // 0f = fully visible, 1f = fully dismissed.
            // Effect: scale down to 92 % + slide down 8 % of height + fade to 72 % alpha.
            // Matches Android predictive back spec for full-screen destinations and
            // mirrors the scale+alpha treatment used across the rest of the app.
            .graphicsLayer {
                val p = backProgressProvider.value
                val scale = lerp(1f, 0.92f, p)
                scaleX = scale
                scaleY = scale
                translationY = lerp(0f, size.height * 0.08f, p)
            }
            // ⚡ 屏幕圆角：以前这里无条件 clip(RoundedCornerShape(32.dp))，在「四角是直角」的
            //    老设备（非全面屏）上会把四个角切掉，露出窗口背景 —— 浅色主题下就是四个白角。
            //    改成用设备真实圆角半径：Android 12+ 读 Display.getRoundedCorner，
            //    读不到 / 旧系统一律 0（方角）。方角只是把背景铺到边角，物理屏幕圆角时也不会露馅。
            .clip(RoundedCornerShape(rememberDeviceCornerRadius()))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        isSwipeActive = true
                        hasTriggeredAction = false
                        dragOffset = 0f
                        resetImmersiveTimer()
                        coroutineScope.launch {
                            swipeProgress.snapTo(0f)
                        }
                    },
                    onDragEnd = {
                        isSwipeActive = false
                        val committed = abs(dragOffset) > swipeThresholdPx && !hasTriggeredAction 
                        
                        if (committed) {
                            if (dragOffset > 0) onPrev() else onNext()
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        }

                        coroutineScope.launch {
                             swipeProgress.animateTo(0f, tween(200))
                             dragOffset = 0f
                        }
                    },
                    onDragCancel = {
                        isSwipeActive = false
                        dragOffset = 0f
                        coroutineScope.launch {
                            swipeProgress.animateTo(0f, tween(200))
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        resetImmersiveTimer()
                        
                        if (!hasTriggeredAction) {
                            dragOffset += dragAmount.x
                            val progress = (abs(dragOffset) / swipeThresholdPx).coerceIn(0f, 1f)
                            
                            coroutineScope.launch {
                                swipeProgress.snapTo(progress)
                            }
                        }
                    }
                )
            },
        containerColor = containerColor,
        contentColor = contentColor,
        contentWindowInsets = WindowInsets(0),
        // Removed TopBar and FAB
    ) { paddingValues ->
        val hasOverlay = lyricsSolidOverlayAlpha > 0f || lyricsGradientOverlayEnabled
            val controlsBackground = if (hasOverlay) backgroundColor else Color.Transparent
            Box(modifier = Modifier.fillMaxSize()) {
            var showExplanationSheet by remember { mutableStateOf(false) }
            // 歌词解析完成提示
            val explanationContext = androidx.compose.ui.platform.LocalContext.current
            LaunchedEffect(lyricsExplanation) {
                if (lyricsExplanation != null && showExplanationSheet) {
                    // 已经在显示了，不需要提示
                } else if (lyricsExplanation != null) {
                    Toast.makeText(explanationContext, explanationContext.getString(R.string.ai_lyrics_explanation_title) + " ✓", Toast.LENGTH_SHORT).show()
                }
            }
            // 纯色底色遮罩：受透明度滑块直接控制（默认 60%）
            if (lyricsSolidOverlayAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(containerColor.copy(alpha = lyricsSolidOverlayAlpha))
                )
            }

            // 自定义播放器背景优先：开启并已选图时，用它替代专辑封面的旋转背景
            CustomPlayerBackground(
                modifier = Modifier.fillMaxSize(),
                enabled = customPlayerBackgroundEnabled,
                uri = customPlayerBackgroundUri,
                mode = customPlayerBackgroundMode,
                blurRadius = if (disableBlurAllOver) 0 else customPlayerBackgroundBlurRadius,
                scrimAlpha = 0f
            )

            val hasCustomBackground =
                customPlayerBackgroundEnabled && !customPlayerBackgroundUri.isNullOrBlank()

            // ⚡ 流体背景层是否真的在绘制（仅「绚丽」样式 + 有封面 + 没有自定义背景图）。
            //   下面的「歌词渐变遮罩」在它生效时必须让位：那层 0.4 → 0.95 的渐变会把网格
            //   盖成一块纯色 —— 表现就是「歌词背景开了却只有纯色」。
            //   取色背景（primaryContainer 底色）与纯色背景一样不需要让位。
            val backgroundActive =
                !hasCustomBackground &&
                    lyricsBackgroundStyle == BackgroundStyle.VIBRANT &&
                    currentSong?.albumArtUriString != null

            if (!hasCustomBackground && lyricsBackgroundStyle == BackgroundStyle.VIBRANT) {
                // ⚡ 低版本不再单独走 CPU 模糊背景（封面解码 → 软件高斯 → 放大）：那层在低端机上
                //    既费电又容易一帧有一帧无地闪，观感还不如纯色。现在统一交给
                //    AppleMusicRotatingBackground —— 绚丽样式：AGSL 流体渐变
                //   （低版本 / 着色器不可用时为 Cloudy 模糊封面）。
                AppleMusicRotatingBackground(
                    albumArtUri = currentSong?.albumArtUriString,
                    modifier = Modifier.fillMaxSize(),
                    style = lyricsBackgroundStyle
                )
            }

            // 纯色遮罩优先：开启时用均匀纯色压暗背景，替代渐变遮罩，避免两层叠加
            if (lyricsSolidOverlayAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(containerColor.copy(alpha = lyricsSolidOverlayAlpha))
                )
            } else if (lyricsGradientOverlayEnabled && !backgroundActive) {
                // 渐变遮罩：上下柔和渐变，提升文字可读性（受「歌词渐变遮罩」开关控制）。
                // 背景层正在绘制时跳过这层（见 backgroundActive 的说明），
                // 否则网格会被 0.4 → 0.95 的渐变盖成纯色。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    containerColor.copy(alpha = 0.4f),
                                    containerColor.copy(alpha = 0.95f)
                                )
                            )
                        )
                )
            } else if (backgroundActive) {
                // ⚡ 绚丽背景生效时也要给歌词留一层「轻」遮罩：Isolation 流体背景虽然是
                //    低频渐变，但亮部（尤其浅色封面）仍会顶掉歌词对比度。这里用远低于
                //    纯色档的透明度（0.08 → 0.36）——压住亮部的同时不会把流体盖成纯色。
                //    背景取色端已整体调亮（OkLab L×0.78），遮罩相应比旧档（0.12→0.42）
                //    再让一点，流体观感更透出来。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    containerColor.copy(alpha = 0.08f),
                                    containerColor.copy(alpha = 0.36f)
                                )
                            )
                        )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // ⚡ 与播放器一致：不透明度只作用于背景之外的歌词、歌曲信息和控制区
                    .graphicsLayer { alpha = customPlayerControlsOpacity / 100f }
                    .padding(top = paddingValues.calculateTopPadding())
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    resetImmersiveTimer()
                }
        ) {
            val initialSyncedLineIndex = remember(lyrics, playbackPositionFlow, lyricsSyncOffset) {
                resolveCurrentLineIndex(
                    lines = lyrics?.synced.orEmpty(),
                    position = (playbackPositionFlow.value + lyricsSyncOffset).coerceAtLeast(0L)
                ).coerceAtLeast(0)
            }
            val syncedListState = rememberLazyListState(
                initialFirstVisibleItemIndex = initialSyncedLineIndex
            )
            val staticListState = rememberLazyListState()

            // 控制栏高度估算：播放按钮 78dp + 上下 padding/Spacer 约 42dp ≈ 120dp
            val controlsReservedBottom = if (immersiveMode) 24.dp else 120.dp

            // Lyrics Content - 填满整个区域，控制栏改为悬浮覆盖在底部
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                // 歌曲信息条：与原版一致 —— 悬浮在歌词内容区左上角（黑胶唱片风格圆形药丸），
                // 背景/文字颜色跟随主题黑白模式（亮色/暗色自动切换）
                // ⚡ 直出渲染，去掉 AnimatedContent 进入动画（淡入+缩放入场）
                if (showLyricsTrackInfo) {
                    LyricsTrackInfo(
                        song = currentSong,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .zIndex(2f)
                            // ⚡ 避开手机挖孔/刘海：Scaffold contentWindowInsets 为 0（沉浸式
                            // 歌词背景），悬浮的歌曲信息条默认贴着屏幕顶端会被挖孔遮挡，
                            // 这里手动按 safeDrawing（状态栏 ∪ 挖孔）内缩，下移到安全区内。
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(
                                top = 4.dp, bottom = 24.dp, start = 18.dp, end = 18.dp
                            )
                            .background(
                                color = backgroundColor,
                                shape = CircleShape
                            )
                            .wrapContentWidth(),
                        backgroundColor = backgroundColor,
                        contentColor = onBackgroundColor,
                        isPlaying = isPlaying
                    )
                }

                when (showSyncedLyrics) {
                    null -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().hazeSource(MainActivity.LocalHazeState.current),
                            contentPadding = PaddingValues(top = 110.dp, bottom = 24.dp, start = 24.dp, end = 24.dp)
                        ) {
                            item(key = "loader_or_empty") {
                                Box(
                                    modifier = Modifier
                                        .fillParentMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val searchLoading = lyricsSearchUiState is LyricsSearchUiState.Loading
                                    if (isLoadingLyrics || searchLoading) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = stringResource(R.string.loading_lyrics),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            LinearWavyProgressIndicator(
                                                trackColor = accentColor.copy(alpha = 0.4f),
                                                color = accentColor,
                                                modifier = Modifier.width(100.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    true -> {
                        val lyricsData = lyrics
                        lyricsData?.synced?.let { synced ->
                            // ⚡ 歌词长按分享面板（默认选中长按的那一行）
                            val shareIndex = shareLyricIndex
                            val shareSong = currentSong
                            if (shareIndex != null && shareSong != null) {
                                LyricShareDialog(
                                    title = shareSong.title,
                                    artist = shareSong.displayArtist,
                                    artworkUrl = shareSong.albumArtUriString,
                                    lines = synced.map { it.line },
                                    initialIndex = shareIndex,
                                    onDismiss = { shareLyricIndex = null }
                                )
                            }
                            LyricKtLyricsView(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                lyrics = requireNotNull(lyricsData),
                                durationMs = currentSong?.duration ?: 0L,
                                playbackPositionFlow = playbackPositionFlow,
                                isPlaying = isPlaying,
                                lyricsSyncOffset = lyricsSyncOffset,
                                previewSeekPosition = previewSeekPositionState.value,
                                fontFamilyKey = lyricsFontFamily,
                                mainTextSizeSp = scaledTextStyle.fontSize.value,
                                lineSpacingMultiplier = lyricsLineSpacing,
                                fontWeight = lyricsWeight,
                                showTranslation = showLyricsTranslation,
                                showRomanization = showLyricsRomanization,
                                useAnimatedLyrics = useAnimatedLyrics,
                                animatedLyricsBlurEnabled = animatedLyricsBlurEnabled && !disableBlurAllOver,
                                animatedLyricsBlurStrength = animatedLyricsBlurStrength,
                                bottomInset = controlsReservedBottom,
                                lyricsAlignment = lyricsAlignment,
                                currentLineExtraSizeSp = lyricsExtraSize,
                                letterSpacingEm = lyricsLetterSpacing,
                                lyricsTextEffect = lyricsEffect,
                                onSeek = {
                                    onSeekTo(it)
                                    resetImmersiveTimer()
                                },
                                onLongPressLine = { index -> shareLyricIndex = index }
                            )
                        }
                    }

                    false -> {
                        lyrics?.let { lyricsData ->
                            LyricKtLyricsView(
                                modifier = Modifier.fillMaxSize(),
                                lyrics = requireNotNull(lyricsData),
                                durationMs = currentSong?.duration ?: 0L,
                                playbackPositionFlow = playbackPositionFlow,
                                isPlaying = isPlaying,
                                lyricsSyncOffset = lyricsSyncOffset,
                                previewSeekPosition = previewSeekPositionState.value,
                                fontFamilyKey = lyricsFontFamily,
                                mainTextSizeSp = scaledTextStyle.fontSize.value,
                                lineSpacingMultiplier = lyricsLineSpacing,
                                fontWeight = lyricsWeight,
                                showTranslation = showLyricsTranslation,
                                showRomanization = showLyricsRomanization,
                                useAnimatedLyrics = useAnimatedLyrics,
                                animatedLyricsBlurEnabled = animatedLyricsBlurEnabled && !disableBlurAllOver,
                                animatedLyricsBlurStrength = animatedLyricsBlurStrength,
                                bottomInset = controlsReservedBottom,
                                lyricsAlignment = lyricsAlignment,
                                currentLineExtraSizeSp = lyricsExtraSize,
                                letterSpacingEm = lyricsLetterSpacing,
                                lyricsTextEffect = lyricsEffect,
                                onSeek = {
                                    onSeekTo(it)
                                    resetImmersiveTimer()
                                },
                                onLongPressLine = {}
                            )
                        }
                    }
                }
                
                // 上下渐变遮罩：受「歌词渐变遮罩」开关控制
                if (lyricsGradientOverlayEnabled) {
                    // Top Gradient for fade
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(containerColor, Color.Transparent)
                                )
                            )
                    )

                    // Bottom Gradient for fade
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, containerColor)
                                )
                            )
                    )
                }
            }

            // Controls Section (Auto-hide in immersive mode) - 悬浮在歌词内容区底部
            AnimatedVisibility(
                visible = !immersiveMode,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Transparent)
                        .padding(bottom = paddingValues.calculateBottomPadding() + 10.dp, end = 16.dp, start = 16.dp)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    // Reset timer on any touch down or move in this area
                                    if (event.changes.any { it.pressed }) {
                                         resetImmersiveTimer()
                                    }
                                }
                            }
                        }
                ) {
                                AnimatedVisibility(
                    visible = showSyncedLyrics == true && lyrics?.synced != null && showSyncControls,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    LyricsSyncControls(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        offsetMillis = lyricsSyncOffset,
                        onOffsetChange = onLyricsSyncOffsetChange,
                        backgroundColor = backgroundColor,
                        accentColor = sheetColors.syncButtonContainer,
                        onAccentColor = sheetColors.syncButtonContent,
                        onBackgroundColor = onBackgroundColor
                    )
                }

                // Playback Controls Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Play/Pause Button (Smaller)
                    val playPauseCornerRadius by animateDpAsState(
                        targetValue = if (isPlaying) 18.dp else 50.dp,
                        animationSpec = spring(stiffness = Spring.StiffnessLow),
                        label = "playPauseShape"
                    )

                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .clip(RoundedCornerShape(playPauseCornerRadius))
                            .background(playPauseColor)
                            .clickable {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPlayPause()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = isPlaying,
                            label = "playPauseIconAnimation"
                        ) { playing ->
                            if (playing) {
                                Icon(
                                    modifier = Modifier.size(32.dp),
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = "Pause",
                                    tint = onPlayPauseColor
                                )
                            } else {
                                Icon(
                                    modifier = Modifier.size(32.dp),
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play),
                                    tint = onPlayPauseColor
                                )
                            }
                        }
                    }

                    // Progress Bar
                    LyricsPlaybackSeekBar(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        playbackPositionFlow = playbackPositionFlow,
                        backgroundColor = backgroundColor,
                        onBackgroundColor = onBackgroundColor,
                        accentColor = accentColor,
                        totalDuration = totalDuration,
                        onSeekTo = onSeekTo,
                        onSeekPreviewChange = { previewSeekPositionState.value = it },
                        isPlaying = isPlaying
                    )
                }
                
                Spacer(modifier = Modifier.height(16.dp))

                // Floating Toolbar
                LyricsFloatingToolbar(
                    modifier = Modifier.padding(horizontal = 0.dp),
                    showSyncedLyrics = showSyncedLyrics,
                    hasSyncedLyrics = hasSyncedLyrics,
                    onShowSyncedLyricsChange = { showSyncedLyrics = it },
                    onNavigateBack = {
                        onBackClick()
                    },
                    onMoreClick = { showMoreSheet = true },
                    backgroundColor = backgroundColor,
                    onBackgroundColor = onBackgroundColor,
                    accentColor = accentColor,
                    onAccentColor = onAccentColor,
                    backProgressProvider = { backProgressProvider.value },
                    isExplainingLyrics = isExplainingLyrics,
                    lyricsExplanation = lyricsExplanation,
                    lyricsExplanationEnabled = lyricsExplanationEnabled,
                    onExplainLyricsViaAi = onExplainLyricsViaAi,
                    onShowExplanation = { showExplanationSheet = true },
                )
             }
            }
        }

        if (showMoreSheet) {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = MaterialTheme.typography,
                shapes = MaterialTheme.shapes
            ) {
                LyricsMoreBottomSheet(
                    onDismissRequest = { showMoreSheet = false },
                    sheetState = moreSheetState,
                    lyrics = lyrics,
                    showSyncedLyrics = showSyncedLyrics == true,
                    isSyncControlsVisible = showSyncControls,
                    onSaveLyricsAsLrc = { showSaveLyricsDialog = true },
                    onResetImportedLyrics = {
                        wasResetTriggered = true
                        resetLyricsForCurrentSong()
                    },
                    onSearchLyricsOnline = {
                        onSearchLyrics(true)
                    },
                    onTranslateViaAi = onTranslateViaAi,
                    onExplainLyricsViaAi = onExplainLyricsViaAi,
                    onToggleSyncControls = {
                        resetImmersiveTimer()
                        showSyncControls = !showSyncControls
                    },
                    isImmersiveTemporarilyDisabled = isImmersiveTemporarilyDisabled,
                    onSetImmersiveTemporarilyDisabled = {
                        resetImmersiveTimer()
                        onSetImmersiveTemporarilyDisabled(it)
                    },
                    keepScreenOn = keepScreenOn,
                    onKeepScreenOnChange = { enabled ->
                        keepScreenOn = enabled
                        coroutineScope.launch {
                            context.dataStore.edit { prefs ->
                                prefs[booleanPreferencesKey("keep_screen_on_lyrics")] = enabled
                            }
                        }
                    },
                    lyricsFontSize = lyricsFontSize,
                    onLyricsFontSizeChange = onLyricsFontSizeChange,
                    lyricsFontFamily = lyricsFontFamily,
                    onLyricsFontFamilyChange = onLyricsFontFamilyChange,
                    onImportCustomFont = onImportCustomFont,
                    lyricsAlignment = lyricsAlignment,
                    onLyricsAlignmentChange = { newAlignment ->
                        coroutineScope.launch {
                            context.dataStore.edit { preferences ->
                                preferences[stringPreferencesKey("lyrics_alignment")] = newAlignment
                            }
                        }
                    },
                    hasTranslatedLyrics = hasTranslatedLyrics,
                    hasRomanizedLyrics = hasRomanizedLyrics,
                    showTranslation = showLyricsTranslation,
                    showRomanization = showLyricsRomanization,
                    onShowTranslationChange = { enabled ->
                        resetImmersiveTimer()
                        coroutineScope.launch {
                            context.dataStore.edit { preferences ->
                                preferences[booleanPreferencesKey("show_lyrics_translation")] = enabled
                            }
                        }
                    },
                    onShowRomanizationChange = { enabled ->
                        resetImmersiveTimer()
                        coroutineScope.launch {
                            context.dataStore.edit { preferences ->
                                preferences[booleanPreferencesKey("show_lyrics_romanization")] = enabled
                            }
                        }
                    },
                    immersiveLyricsEnabled = immersiveLyricsEnabled,
                    isShuffleEnabled = isShuffleEnabled,
                    repeatMode = repeatMode,
                    isFavoriteProvider = isFavoriteProvider,
                    onShuffleToggle = {
                        resetImmersiveTimer()
                        onShuffleToggle()
                    },
                    onRepeatToggle = {
                        resetImmersiveTimer()
                        onRepeatToggle()
                    },
                    onFavoriteToggle = {
                        resetImmersiveTimer()
                        onFavoriteToggle()
                    },
                )
            }
        }

        // AI 歌词解析结果底部弹窗（Markdown 渲染）
        if (showExplanationSheet && lyricsExplanation != null) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val markwon = remember {
                io.noties.markwon.Markwon.builder(context)
                    .usePlugin(io.noties.markwon.image.ImagesPlugin.create())
                    .build()
            }
            val explanationText = lyricsExplanation ?: ""
            val spannable = remember(explanationText) { markwon.toMarkdown(explanationText) }
            val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
            val linkColor = MaterialTheme.colorScheme.primary.toArgb()

            AppBottomSheet(
                onDismissRequest = { showExplanationSheet = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 32.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.ai_lyrics_explanation_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    androidx.compose.ui.viewinterop.AndroidView(
                        modifier = Modifier.fillMaxWidth(),
                        factory = { ctx ->
                            android.widget.TextView(ctx).apply {
                                textSize = 15f
                                movementMethod = android.text.method.LinkMovementMethod.getInstance()
                                highlightColor = android.graphics.Color.TRANSPARENT
                            }
                        },
                        update = { tv ->
                            tv.setTextColor(textColor)
                            tv.setLinkTextColor(linkColor)
                            tv.text = spannable
                        }
                    )
                }
            }
        }

       // Show Controls Button (Overlay)
       AnimatedVisibility(
            visible = immersiveMode,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
        ) {
            FilledIconButton(
                onClick = { resetImmersiveTimer() },
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = accentColor,
                    contentColor = onAccentColor
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Show Controls"
                )
            }
        }
       
       // Swipe Feedback Overlay
       if (isSwipeActive || swipeProgress.value > 0f) {
           val isNext = dragOffset < 0
           val overlayAlignment = if (isNext) Alignment.CenterEnd else Alignment.CenterStart
           val icon = if (isNext) Icons.Rounded.SkipNext else Icons.Rounded.SkipPrevious
           
           Box(
               modifier = Modifier
                   .align(overlayAlignment)
                   .size(100.dp) // Base size
                   .padding(
                       start = if(isNext) 0.dp else 6.dp,
                       end = if(isNext) 6.dp else 0.dp
                   )
                   .graphicsLayer {
                        val widthPx = size.width
                        val initialOffset = if(isNext) widthPx else -widthPx
                        translationX = initialOffset * (1f - swipeProgress.value)

                        scaleX = 0.8f + (swipeProgress.value * 0.2f)
                        scaleY = 0.8f + (swipeProgress.value * 0.2f)
                   }
                   .background(
                        color = accentColor, // No alpha modulation
                        shape = RoundedCornerShape(
                            topStart = if(isNext) 360.dp else 8.dp,
                            bottomStart = if(isNext) 360.dp else 8.dp,
                            topEnd = if(isNext) 8.dp else 360.dp,
                            bottomEnd = if(isNext) 8.dp else 360.dp
                        )
                   ),
               contentAlignment = Alignment.Center
           ) {
               Icon(
                   imageVector = icon,
                   contentDescription = null,
                   modifier = Modifier.size(48.dp),
                   tint = onAccentColor
               )
           }
       }

      }
    }
}

/**
 * AI 歌词解释面板 — 独立 Composable 隔离重组范围，
 * 避免加载动画/文本更新触发歌词列表重组导致卡顿。
 */
@Composable
private fun AiLyricsExplanationPanel(
    isExplaining: Boolean,
    explanation: String?,
    immersiveMode: Boolean,
    accentColor: Color,
    onBackgroundColor: Color,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val showPanel = isExplaining || explanation != null
    androidx.compose.animation.AnimatedVisibility(
        visible = showPanel && !immersiveMode,
        enter = androidx.compose.animation.fadeIn() +
            androidx.compose.animation.slideInVertically { it / 4 },
        exit = androidx.compose.animation.fadeOut() +
            androidx.compose.animation.slideOutVertically { it / 5 },
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = accentColor.copy(alpha = 0.14f),
            contentColor = onBackgroundColor,
            tonalElevation = 2.dp,
            shadowElevation = 4.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoStories,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = stringResource(R.string.ai_lyrics_explanation_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = onBackgroundColor,
                        modifier = Modifier.weight(1f)
                    )
                    if (explanation != null) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cancel),
                                modifier = Modifier.size(18.dp),
                                tint = onBackgroundColor.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
                if (isExplaining) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = accentColor
                        )
                        Text(
                            text = stringResource(R.string.ai_lyrics_explaining),
                            style = MaterialTheme.typography.bodyMedium,
                            color = onBackgroundColor.copy(alpha = 0.85f)
                        )
                    }
                } else if (explanation != null) {
                    Text(
                        text = explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = onBackgroundColor,
                        modifier = Modifier
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsPlaybackSeekBar(
    playbackPositionFlow: StateFlow<Long>,
    backgroundColor: Color,
    onBackgroundColor: Color,
    accentColor: Color,
    totalDuration: Long,
    onSeekTo: (Long) -> Unit,
    onSeekPreviewChange: (Long?) -> Unit,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val playbackPosition by playbackPositionFlow.collectAsStateWithLifecycle()

    PlayerSeekBar(
        backgroundColor = backgroundColor,
        onBackgroundColor = onBackgroundColor,
        primaryColor = accentColor,
        currentPosition = playbackPosition,
        totalDuration = totalDuration,
        onSeek = onSeekTo,
        onSeekPreview = onSeekPreviewChange,
        isPlaying = isPlaying,
        modifier = modifier
    )
}

@OptIn(ExperimentalSnapperApi::class)
@Composable
fun SyncedLyricsList(
    lines: List<SyncedLine>,
    listState: LazyListState,
    playbackPositionFlow: StateFlow<Long>,
    lyricsSyncOffset: Int,
    positionOverrideMs: State<Long?>? = null,
    accentColor: Color,
    containerColor: Color,
    textStyle: TextStyle,
    onLineClick: (SyncedLine) -> Unit,
    /** 长按歌词行（打开歌词分享面板），参数为该行下标 */
    onLineLongPress: ((Int) -> Unit)? = null,
    highlightZoneFraction: Float,
    highlightOffsetDp: Dp,
    autoscrollAnimationSpec: AnimationSpec<Float>,
    useAnimatedLyrics: Boolean = false,
    animatedLyricsBlurEnabled: Boolean = true,
    animatedLyricsBlurStrength: Float = 1f,
    currentLineExtraSizeSp: Float = 0f,
    immersiveMode: Boolean = false,
    lyricsAlignment: String = "left",
    showTranslation: Boolean = true,
    showRomanization: Boolean = true,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    footer: LazyListScope.() -> Unit = {},
    gradientOverlayEnabled: Boolean = true,
    /** 是否正在播放：用于在两次 250ms 进度采样之间逐帧插值，让逐字填充平滑划过 */
    isPlaying: Boolean = false
) {
    val density = LocalDensity.current
    // 共享一个 TextMeasurer 给所有歌词行，避免每行单独创建（流畅度优化）
    val sharedTextMeasurer = rememberTextMeasurer()
    val playbackPositionState = playbackPositionFlow.collectAsStateWithLifecycle()
    // ⚡ 位置全程以 State 传递、绝不在组合期读取其值：
    //   拖动进度条时不再每帧重组整个歌词列表，只有真正依赖位置值的分支（当前行、逐字高亮）
    //   才会在数值实际越界时重组，从而把拖动开销从"整列表 × 每帧"降到"变化行 × 变化时"。
    val rawPositionState: State<Long> = remember(playbackPositionState, lyricsSyncOffset, positionOverrideMs) {
        derivedStateOf {
            positionOverrideMs?.value
                ?: (playbackPositionState.value + lyricsSyncOffset).coerceAtLeast(0L)
        }
    }
    // ⚡ 逐字填充的平滑位置：播放器位置每 250ms 才采样一次，直接拿它裁切词内填充会一格一格跳。
    //   这里以每次采样为锚点，在「播放中」按帧时钟线性外推（最多外推 MAX_POSITION_EXTRAPOLATE_MS，
    //   下一次采样到来即重新锚定）；暂停 / 拖动预览时直接用原始位置。
    val smoothPositionMs = remember { mutableLongStateOf(0L) }
    val anchorPositionMs = remember { mutableLongStateOf(0L) }
    val anchorElapsedMs = remember { mutableLongStateOf(0L) }
    LaunchedEffect(rawPositionState, isPlaying) {
        launch {
            snapshotFlow { rawPositionState.value }.collect { pos ->
                anchorPositionMs.longValue = pos
                anchorElapsedMs.longValue = SystemClock.uptimeMillis()
                smoothPositionMs.longValue = pos
            }
        }
        if (isPlaying && positionOverrideMs?.value == null) {
            anchorPositionMs.longValue = rawPositionState.value
            anchorElapsedMs.longValue = SystemClock.uptimeMillis()
            while (true) {
                withFrameNanos { }
                val elapsed = (SystemClock.uptimeMillis() - anchorElapsedMs.longValue)
                    .coerceIn(0L, MAX_POSITION_EXTRAPOLATE_MS)
                smoothPositionMs.longValue = anchorPositionMs.longValue + elapsed
            }
        }
    }
    val positionState: State<Long> = remember(rawPositionState, positionOverrideMs, isPlaying) {
        derivedStateOf {
            val raw = rawPositionState.value
            if (!isPlaying || positionOverrideMs?.value != null) return@derivedStateOf raw
            val smooth = smoothPositionMs.longValue
            if (smooth > raw) smooth.coerceAtMost(raw + MAX_POSITION_EXTRAPOLATE_MS) else raw
        }
    }
    val isPreviewSeeking by remember(positionOverrideMs) {
        derivedStateOf { positionOverrideMs?.value != null }
    }
    val currentLineIndex by remember(lines, positionState) {
        derivedStateOf {
            resolveCurrentLineIndex(lines = lines, position = positionState.value)
        }
    }
    var hasAlignedInitialLine by remember(lines) { mutableStateOf(false) }
    var lastAutoScrolledLineIndex by remember(lines) { mutableIntStateOf(-1) }

    // 拖动时取消模糊效果，停止后5秒恢复
    var blurDisabledByDrag by remember { mutableStateOf(false) }
    var isUserInteracting by remember { mutableStateOf(false) }
    var blurRestoreDeadlineMs by remember { mutableLongStateOf(0L) }

    // 重新开始 5 秒倒计时
    fun postponeBlurRestore() {
        blurDisabledByDrag = true
        blurRestoreDeadlineMs = SystemClock.uptimeMillis() + 5000L
    }

    // 检测滚动状态，仅在用户手动拖动时禁用模糊（自动滚动不禁用）
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && isUserInteracting) {
            postponeBlurRestore()
        }
    }

    // 点击歌词跳转后重新计时
    LaunchedEffect(currentLineIndex) {
        if (blurDisabledByDrag && lastAutoScrolledLineIndex != currentLineIndex) {
            postponeBlurRestore()
        }
    }

    // 恢复倒计时用单一轮询实现，绝不能再把 delay 挂在 isScrollInProgress / currentLineIndex 上：
    // 歌词跟着播放自动滚动时这两个 key 每几秒就会变化一次，LaunchedEffect 被反复重启、delay 一直被取消，
    // 于是"歌词一直在滚 → 模糊永远回不来"。改成"截止时间戳 + 轮询"后与自动滚动完全解耦。
    LaunchedEffect(blurDisabledByDrag) {
        while (blurDisabledByDrag) {
            if (isUserInteracting) {
                // 手指仍按住 → 持续续期，松手后 5 秒才恢复
                blurRestoreDeadlineMs = SystemClock.uptimeMillis() + 5000L
            } else if (SystemClock.uptimeMillis() >= blurRestoreDeadlineMs) {
                blurDisabledByDrag = false
                break
            }
            delay(200L)
        }
    }

    val effectiveBlurEnabled = animatedLyricsBlurEnabled && !blurDisabledByDrag

    BoxWithConstraints(
        modifier = modifier
            .then(
                if (gradientOverlayEnabled) {
                    Modifier.fadingEdges(
                        edges = FadingEdges(top = 16.dp, bottom = 100.dp),
                        backgroundColor = containerColor
                    )
                } else {
                    Modifier
                }
            )
    ) {
        val metrics = remember(maxHeight, highlightZoneFraction, highlightOffsetDp) {
            calculateHighlightMetrics(maxHeight, highlightZoneFraction, highlightOffsetDp)
        }
        val highlightOffsetPx = remember(highlightOffsetDp, density) { with(density) { highlightOffsetDp.toPx() } }
        // ⚡ 间奏标识（空行）吸附到屏幕正中：歌词行的「中上」位置会把小尺寸的
        //    间奏画布顶到列表上方区域，被顶部渐变/标题遮住。这里按列表上下
        //    contentPadding 扣出真实可视区，把间奏 item 吸到可视区正中。
        val interludeIndexes = remember(lines) {
            lines.withIndex().filter { it.value.line.isBlank() }.map { it.index }.toSet()
        }
        val listTopPaddingPx = remember(contentPadding, density) {
            with(density) { contentPadding.calculateTopPadding().toPx() }
        }
        val listBottomPaddingPx = remember(contentPadding, density) {
            with(density) { contentPadding.calculateBottomPadding().toPx() }
        }

        val snapperLayoutInfo = rememberLazyListSnapperLayoutInfo(
            lazyListState = listState,
            snapOffsetForItem = { layoutInfo, item ->
                val viewportHeight = layoutInfo.endScrollOffset - layoutInfo.startScrollOffset
                if (item.index in interludeIndexes) {
                    val visibleH = (viewportHeight - listTopPaddingPx - listBottomPaddingPx)
                        .coerceAtLeast(item.size.toFloat())
                    ((visibleH / 2f - item.size / 2f + listTopPaddingPx).roundToInt()).coerceAtLeast(0)
                } else {
                    highlightSnapOffsetPx(viewportHeight, item.size, highlightOffsetPx)
                }
            }
        )
        val flingBehavior = rememberSnapperFlingBehavior(layoutInfo = snapperLayoutInfo)

        LaunchedEffect(currentLineIndex, lines.size, metrics, isPreviewSeeking) {
            if (lines.isEmpty()) return@LaunchedEffect
            if (currentLineIndex !in lines.indices) return@LaunchedEffect
            
            if (listState.layoutInfo.totalItemsCount == 0) {
                kotlinx.coroutines.delay(100L)
                if (listState.layoutInfo.totalItemsCount == 0) return@LaunchedEffect
            }

            if (!hasAlignedInitialLine) {
                listState.scrollToItem(currentLineIndex)
                snapToSnapIndex(
                    listState = listState,
                    layoutInfo = snapperLayoutInfo,
                    targetIndex = currentLineIndex
                )
                hasAlignedInitialLine = true
                lastAutoScrolledLineIndex = currentLineIndex
                return@LaunchedEffect
            }

            if (listState.isScrollInProgress && !isPreviewSeeking && !isUserInteracting) {
                return@LaunchedEffect
            }

            val lineJumpDistance = if (lastAutoScrolledLineIndex >= 0) {
                abs(currentLineIndex - lastAutoScrolledLineIndex)
            } else {
                0
            }

            if (isPreviewSeeking) {
                if (lineJumpDistance > 2) {
                    listState.scrollToItem(currentLineIndex)
                    snapToSnapIndex(
                        listState = listState,
                        layoutInfo = snapperLayoutInfo,
                        targetIndex = currentLineIndex
                    )
                } else {
                    animateToSnapIndex(
                        listState = listState,
                        layoutInfo = snapperLayoutInfo,
                        targetIndex = currentLineIndex,
                        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing)
                    )
                }
                lastAutoScrolledLineIndex = currentLineIndex
                return@LaunchedEffect
            }

            // folia-style spring for scroll: {stiffness:142, damping:28, mass:0.82}
            val dynamicAnimationSpec = if (useAnimatedLyrics) {
                spring(
                    dampingRatio = 0.82f,
                    stiffness = 142f
                )
            } else {
                autoscrollAnimationSpec
            }

            animateToSnapIndex(
                listState = listState,
                layoutInfo = snapperLayoutInfo,
                targetIndex = currentLineIndex,
                animationSpec = dynamicAnimationSpec
            )
            lastAutoScrolledLineIndex = currentLineIndex
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            isUserInteracting = true
                            // 等待所有手指抬起
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.all { !it.pressed }) {
                                    break
                                }
                            }
                            isUserInteracting = false
                        }
                    },
                state = listState,
                flingBehavior = flingBehavior,
                contentPadding = contentPadding
            ) {
                itemsIndexed(
                    items = lines,
                    key = { index, item -> "${item.time}_$index" }
                ) { index, line ->
                    val nextTime = lines.getOrNull(index + 1)?.time ?: Int.MAX_VALUE
                    val distanceFromCurrent = if (currentLineIndex != -1) abs(currentLineIndex - index) else 100
                    
                    val parallaxModifier = if (useAnimatedLyrics) {
                        Modifier.graphicsLayer {
                            // Calculate translation dynamically inside graphicsLayer to avoid recomposing the row during scroll
                            val currentLayoutInfo = listState.layoutInfo
                            val lineItemInfo = currentLayoutInfo.visibleItemsInfo.find { it.index == index }
                            val itemCenter = lineItemInfo?.let { it.offset + (it.size / 2f) }
                            val viewportCenter = currentLayoutInfo.viewportEndOffset / 2f

                            val distanceFromCenter = itemCenter?.let { it - viewportCenter } ?: 0f

                            // folia-style parallax: quadratic curve (distance^2) with sign preservation
                            // creates a more natural "curved track" feel than cubic
                            val maxTranslation = 55f
                            val distanceRatio = (distanceFromCenter / viewportCenter).coerceIn(-1f, 1f)
                            translationY = distanceRatio * distanceRatio * maxTranslation * if (distanceRatio < 0) -1f else 1f
                        }
                    } else Modifier

                    if (line.line.isNotBlank()) {
                        LyricLineRow(
                            line = line,
                            nextTime = nextTime,
                            positionState = positionState,
                            distanceFromCurrent = distanceFromCurrent,
                            useAnimatedLyrics = useAnimatedLyrics,
                            animatedLyricsBlurEnabled = effectiveBlurEnabled,
                            animatedLyricsBlurStrength = animatedLyricsBlurStrength,
                            currentLineExtraSizeSp = currentLineExtraSizeSp,
                            immersiveMode = immersiveMode,
                            lyricsAlignment = lyricsAlignment,
                            showTranslation = showTranslation,
                            showRomanization = showRomanization,
                            accentColor = accentColor,
                            style = textStyle,
                            textMeasurer = sharedTextMeasurer,
                            modifier = parallaxModifier
                                .fillMaxWidth()
                                .testTag("synced_line_${line.time}"),
                            onClick = { onLineClick(line) },
                            onLongClick = onLineLongPress?.let { callback -> { callback(index) } }
                        )
                    } else {
                        BubblesLine(
                            positionFlow = playbackPositionFlow,
                            time = line.time,
                            color = LocalContentColor.current.copy(alpha = 0.6f),
                            nextTime = nextTime,
                            modifier = parallaxModifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        )
                    }
// 16 dp Spacer removed to allow dynamic padding in LyricLineRow
                }
                // 底部空白行：让最后几首歌词可以滚到高亮区域，而不是贴在屏幕底部
                items(count = 4) {
                    Spacer(modifier = Modifier.height(80.dp))
                }
                footer()
            }

//            if (metrics.zoneHeight > 0.dp) {
//                Box(
//                    modifier = Modifier
//                        .fillMaxWidth()
//                        .offset(y = metrics.topPadding)
//                        .height(metrics.zoneHeight)
//                        .align(Alignment.TopCenter)
//                        .clip(RoundedCornerShape(18.dp))
//                        .background(accentColor.copy(alpha = 0.12f))
//                        .testTag("synced_highlight_zone")
//                )
//            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricLineRow(
    line: SyncedLine,
    nextTime: Int,
    positionState: State<Long>,
    distanceFromCurrent: Int = 100,
    useAnimatedLyrics: Boolean = false,
    animatedLyricsBlurEnabled: Boolean = true,
    animatedLyricsBlurStrength: Float = 1f,
    currentLineExtraSizeSp: Float = 0f,
    immersiveMode: Boolean = false,
    lyricsAlignment: String = "left",
    showTranslation: Boolean = true,
    showRomanization: Boolean = true,
    accentColor: Color,
    style: TextStyle,
    textMeasurer: TextMeasurer? = null,
    /** 长按歌词行（歌词分享入口）；为空则不响应长按 */
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val sanitizedLine = remember(line.line) { sanitizeLyricLineText(line.line) }

    // ⚡ 按压反馈：按住（含长按）时整行轻微缩小 + 变暗，松手弹回 —— 让「长按分享」有实体感。
    val pressInteraction = remember { MutableInteractionSource() }
    val pressed by pressInteraction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 900f),
        label = "lyricPressScale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.78f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 900f),
        label = "lyricPressAlpha"
    )

    // ── 防裁切：放大歌词后自动判断是否超出容器宽度，超出则智能换行 ──
    var containerWidthPx by remember { mutableIntStateOf(0) }
    // 复用父级共享的 TextMeasurer；单独使用时才自行创建
    val measurer = textMeasurer ?: rememberTextMeasurer()
    // 高亮行会被放大（useAnimatedLyrics 时 active scale≈1.08），为其预留放大余量，
    // 换行后即使放大 1.08 倍也不会超出容器，彻底避免裁切。
    // 预算取 1.2（> 实际缩放 1.08），再叠加 Bold 测量，双重保险保证边缘不裁切。
    val activeScale = if (useAnimatedLyrics && distanceFromCurrent == 0) 1.2f else 1f
    val availableWidthPx =
        if (containerWidthPx > 0) (containerWidthPx / activeScale).toInt() else Int.MAX_VALUE
    val wrappedLine = remember(sanitizedLine, style, availableWidthPx) {
        if (availableWidthPx == Int.MAX_VALUE) sanitizedLine
        else wrapLyricLineToFit(sanitizedLine, style, measurer, availableWidthPx)
    }

    val sanitizedWords = remember(line.words) {
        line.words?.let(::sanitizeSyncedWords)
    }
    val sanitizedWordClusters = remember(sanitizedWords) {
        sanitizedWords?.takeIf { it.isNotEmpty() }?.let(::clusterSyncedWords)
    }
    val lineEndTime = remember(line, nextTime) {
        resolveLineEndTimeMs(line, nextTime)
    }
    val isCurrentLine by remember(positionState, line.time, lineEndTime) {
        derivedStateOf { positionState.value in line.time.toLong()..<lineEndTime }
    }
    val unhighlightedColor = LocalContentColor.current.copy(alpha = 0.6f)
    // 上游风格聚焦过渡：420ms 自定义贝塞尔曲线，快速响应、缓慢收稳，
    // 行在停稳前就清晰可读；关闭动画时退回 160ms 短过渡。
    val lineFocusEasing = remember { androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f) }
    val floatAnimSpec: AnimationSpec<Float> = remember(useAnimatedLyrics) {
        if (useAnimatedLyrics) tween(durationMillis = 420, easing = lineFocusEasing)
        else tween(durationMillis = 160, easing = FastOutSlowInEasing)
    }
    val colorAnimSpec: AnimationSpec<Color> = remember(useAnimatedLyrics) {
        if (useAnimatedLyrics) tween(durationMillis = 420, easing = lineFocusEasing)
        else tween(durationMillis = 160, easing = FastOutSlowInEasing)
    }
    val dpAnimSpec: AnimationSpec<Dp> = remember(useAnimatedLyrics) {
        if (useAnimatedLyrics) tween(durationMillis = 420, easing = lineFocusEasing)
        else tween(durationMillis = 160, easing = FastOutSlowInEasing)
    }
    val paddingAnimSpec: AnimationSpec<Dp> = remember(useAnimatedLyrics) {
        if (useAnimatedLyrics) tween(durationMillis = 420, easing = lineFocusEasing)
        else tween(durationMillis = 160, easing = FastOutSlowInEasing)
    }

    val lineColor by animateColorAsState(
        targetValue = if (isCurrentLine) accentColor else unhighlightedColor,
        animationSpec = colorAnimSpec,
        label = "lineColor"
    )

    // 上游风格：当前行保持 1.0，其余行轻微 0.94 缩小，透明度分级 1/0.9/0.8/0.7。
    val targetScale: Float
    val targetAlpha: Float
    if (useAnimatedLyrics) {
        when (distanceFromCurrent) {
            0 -> { targetScale = 1f; targetAlpha = 1f }
            1 -> { targetScale = 0.94f; targetAlpha = 0.9f }
            2 -> { targetScale = 0.94f; targetAlpha = 0.8f }
            else -> { targetScale = 0.94f; targetAlpha = 0.7f }
        }
    } else {
        targetScale = 1f; targetAlpha = 1f
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = floatAnimSpec,
        label = "lineScale"
    )
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = floatAnimSpec,
        label = "lineAlpha"
    )

    val effectiveScale = if (useAnimatedLyrics && distanceFromCurrent == 0 && currentLineExtraSizeSp > 0f) {
        scale * (1f + currentLineExtraSizeSp / (style.fontSize.value.coerceAtLeast(1f)))
    } else {
        scale
    }

    // 上游风格模糊：随距离线性增强，最高 10dp，并由外观设置里的强度控制。
    val targetBlur = if (useAnimatedLyrics && animatedLyricsBlurEnabled && distanceFromCurrent > 0) {
        (minOf(distanceFromCurrent, 4) * animatedLyricsBlurStrength.coerceIn(0.1f, 3f)).coerceAtMost(10f).dp
    } else 0.dp
    val blurRadius by animateDpAsState(
        targetValue = targetBlur,
        animationSpec = dpAnimSpec,
        label = "lineBlur"
    )
    // ⚡ API 31 以下没有 RenderEffect，Modifier.blur 对文字是空操作。
    //    低版本**不再**用 CPU 软件模糊兜底（快照 → 降采样 → 盒式模糊 → 放大）：
    //    低端机上既费电，又容易出现「一帧有一帧无」的闪烁。现在低版本直接不模糊远处歌词。

    // 上游保持行高稳定，仅用固定的垂直留白，避免行距随状态弹跳。
    val targetVerticalPadding = if (useAnimatedLyrics) 16.dp else 12.dp
    val animatedVerticalPaddingState by animateDpAsState(
        targetValue = targetVerticalPadding,
        animationSpec = paddingAnimSpec,
        label = "linePadding"
    )
    // ⚡ 弹簧（dampingRatio = 0.4）会过冲，从大值回到小值时可能过冲为负；
    //   Compose 的 PaddingValues 要求非负，否则抛 IllegalArgumentException 直接崩溃。
    val animatedVerticalPadding = animatedVerticalPaddingState.coerceAtLeast(0.dp)

    // Animated mode: apply graphicsLayer for scale/alpha transforms (pure draw-phase, no layout)
    // ⚡ 水平留白与容器 padding(12.dp) 合计约 36.dp/侧，保证歌词占满约 4/5 屏宽
    val baseModifier = if (useAnimatedLyrics && !immersiveMode) {
        when (lyricsAlignment) {
            "center" -> modifier.padding(horizontal = 24.dp)
            "right" -> modifier.padding(start = 24.dp)
            else -> modifier.padding(end = 24.dp)
        }
    } else {
        modifier
    }
    // Roman or Translate Logic
    val translationText = line.translation
    val romanizationText = line.romanization

    val secondaryStyle = remember(style) {
        style.copy(
            fontSize = (style.fontSize.value * 0.75f).sp,
            fontWeight = FontWeight.Normal
        )
    }

    val romanizationColor = lineColor.copy(alpha = lineColor.alpha * 0.85f)
    val translationColor = lineColor.copy(alpha = lineColor.alpha * 0.55f)

    // ⚡ 「远处歌词发虚」只在 API 31+ 走原生 Modifier.blur；低版本没有 RenderEffect，
    //    也不再降级到 CPU 软件模糊（耗电 + 闪烁），直接保持清晰。
    val lineTextStyle = style
    val secondaryTextStyle = secondaryStyle

    // ⚡ 逐帧变化的 scale / alpha / 按压反馈必须放在**模糊之外**（修饰符链更靠前 = 外层）。
    //    软件模糊是对整块内容做「快照 → 降采样 → 模糊 → 缓存」；若把逐帧变换放在内层，
    //    快照会把它们一起烘进去：既让缩放/透明度停在快照时的旧值，又让重算被逐帧触发 ——
    //    这正是低版本歌词「一直闪烁 / 行忽有忽无」的根因。
    val transformModifier: Modifier = if (useAnimatedLyrics) {
        Modifier.graphicsLayer {
            scaleX = effectiveScale * pressScale
            scaleY = effectiveScale * pressScale
            this.alpha = alpha * pressAlpha
            translationY = 0f
            transformOrigin = TransformOrigin(
                pivotFractionX = when (lyricsAlignment) {
                    "center" -> 0.5f
                    "right" -> 1f
                    else -> 0f
                },
                pivotFractionY = 0.5f
            )
        }
    } else {
        Modifier.graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
            this.alpha = pressAlpha
        }
    }
    // 内层：只对**静态文字**做模糊（内容不变就不重算）
    // ⚡ 只用原生 GPU 模糊（API 31+）。低版本 Modifier.blur 是空操作，也不降级到 CPU 软件模糊 ——
    //    远处歌词直接保持清晰，不会有软件模糊带来的耗电与闪烁。
    val blurModifier: Modifier = if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier
    val animatedModifier = baseModifier.then(transformModifier).then(blurModifier)

    // ⚡ RTL 行（阿拉伯语 / 希伯来语等）：按首强字符启发式检测行方向，
    //   「左对齐（默认）」设置下自动切换为右对齐；显式 center / right 设置仍尊重用户选择。
    val lineIsRtl = remember(sanitizedLine) { LyricsRtlDetector.isRtl(sanitizedLine) }

    val horizontalAlignment = when (lyricsAlignment) {
        "center" -> Alignment.CenterHorizontally
        "right" -> Alignment.End
        else -> if (lineIsRtl) Alignment.End else Alignment.Start
    }

    val textAlign = when (lyricsAlignment) {
        "center" -> TextAlign.Center
        "right" -> TextAlign.Right
        else -> if (lineIsRtl) TextAlign.Right else TextAlign.Left
    }

    val boxAlignment = when (lyricsAlignment) {
        "center" -> Alignment.TopCenter
        "right" -> Alignment.TopEnd
        else -> if (lineIsRtl) Alignment.TopEnd else Alignment.TopStart
    }

    if (sanitizedWordClusters.isNullOrEmpty()) {
        Column(
            modifier = animatedModifier
                .fillMaxWidth()
                .clip(LyricLineRowShape)
                .combinedClickable(
                    interactionSource = pressInteraction,
                    indication = null,
                    onClick = { onClick() },
                    onLongClick = onLongClick
                )
                .padding(vertical = animatedVerticalPadding, horizontal = 2.dp),
            horizontalAlignment = horizontalAlignment
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // 在真实文字容器上测量可用宽度：之前测量的是含 36dp 左右 padding 的
                    // 整个 Column，导致 wrapLyricLineToFit 换行预算偏大，长行歌词未换行，
                    // 高亮放大后左右边缘文字溢出被容器裁切"一点"。
                    .onSizeChanged { containerWidthPx = it.width },
                contentAlignment = boxAlignment
            ) {
                // Invisible bold text to reserve layout space and prevent reflow
                Text(
                    text = wrappedLine,
                    style = style,
                    color = Color.Transparent,
                    fontWeight = FontWeight.Bold,
                    textAlign = textAlign,
                    softWrap = true,
                    overflow = TextOverflow.Visible
                )
                Text(
                    text = wrappedLine,
                    style = lineTextStyle,
                    color = lineColor,
                    fontWeight = if (isCurrentLine) FontWeight.Bold else FontWeight.Normal,
                    textAlign = textAlign,
                    softWrap = true,
                    overflow = TextOverflow.Visible
                )
            }

            if (showRomanization && !romanizationText.isNullOrBlank()) {
                Text(
                    text = if (availableWidthPx == Int.MAX_VALUE) romanizationText
                    else wrapLyricLineToFit(romanizationText, secondaryStyle, measurer, availableWidthPx),
                    style = secondaryTextStyle,
                    color = romanizationColor,
                    textAlign = textAlign,
                    softWrap = true,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (showTranslation && !translationText.isNullOrBlank()) {
                Text(
                    text = if (availableWidthPx == Int.MAX_VALUE) translationText
                    else wrapLyricLineToFit(translationText, secondaryStyle, measurer, availableWidthPx),
                    style = secondaryTextStyle,
                    color = translationColor,
                    textAlign = textAlign,
                    softWrap = true,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    } else {
        Column(
            modifier = animatedModifier
                .fillMaxWidth()
                .clip(LyricLineRowShape)
                .combinedClickable(
                    interactionSource = pressInteraction,
                    indication = null,
                    onClick = { onClick() },
                    onLongClick = onLongClick
                )
                .padding(vertical = animatedVerticalPadding, horizontal = 2.dp),
            horizontalAlignment = horizontalAlignment
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // 同普通歌词分支：在真实文字容器上测量，避免含 36dp padding 的
                    // 外层 Column 导致换行预算偏大，高亮放大后边缘文字溢出被裁切。
                    .onSizeChanged { containerWidthPx = it.width },
                contentAlignment = boxAlignment
            ) {
                // 词级高亮行放大 1.1 倍前预留 1/1.1 宽度，放大后恰好不超出容器，
                // 避免 FlowRow 换行后焦点行边缘文字被容器裁切。
                val flowRowWidthModifier =
                    if (useAnimatedLyrics && distanceFromCurrent == 0 && containerWidthPx > 0) {
                        Modifier.width(with(LocalDensity.current) { (containerWidthPx / 1.08f).toDp() })
                    } else {
                        Modifier.fillMaxWidth()
                    }
                // ⚡ RTL 行：词按逻辑序放进 FlowRow 会呈「从左到右」的倒序排列。
                //   这里按首强启发式将词序整体反转 + 靠右对齐，还原视觉阅读方向；
                //   卡拉OK填充仍按逻辑词序（时间轴）推进，词与时间的绑定关系不变。
                // 每个词的演唱区间 = [本词起点, 下一词起点)，最后一个词到行尾 —— 词内填充进度用。
                val wordSpanItems = remember(sanitizedWordClusters, lineIsRtl, lineEndTime) {
                    val logical = buildList {
                        sanitizedWordClusters?.forEach { cluster ->
                            cluster.words.forEachIndexed { clusterOffset, word ->
                                add(cluster.startIndex + clusterOffset to word)
                            }
                        }
                    }
                    logical.mapIndexed { pos, (wordIndex, word) ->
                        val startMs = word.time.toLong()
                        // 优先用来源给的词时长（网易云 YRC / 酷狗 KRC 都有）；没有时按到下一词起点算
                        val endMs = if (word.durationMs > 0) {
                            startMs + word.durationMs
                        } else {
                            logical.getOrNull(pos + 1)?.second?.time?.toLong() ?: lineEndTime
                        }
                        Triple(wordIndex, word, startMs to endMs.coerceAtLeast(startMs + 1L))
                    }.let { if (lineIsRtl) it.asReversed() else it }
                }
                FlowRow(
                    modifier = flowRowWidthModifier,
                    horizontalArrangement = when (lyricsAlignment) {
                        "center" -> Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally)
                        "right" -> Arrangement.spacedBy(3.dp, Alignment.End)
                        else -> Arrangement.spacedBy(3.dp, if (lineIsRtl) Alignment.End else Alignment.Start)
                    },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    wordSpanItems.forEach { (wordIndex, word, span) ->
                        key("${line.time}_${word.time}_${word.word}_$wordIndex") {
                            LyricWordSpan(
                                word = word,
                                isCurrentLine = isCurrentLine,
                                wordStartMs = span.first,
                                wordEndMs = span.second,
                                positionState = positionState,
                                useAnimatedLyrics = useAnimatedLyrics,
                                style = style,
                                highlightedColor = accentColor,
                                unhighlightedColor = unhighlightedColor
                            )
                        }
                    }
                }
            }

            if (showRomanization && !romanizationText.isNullOrBlank()) {
                Text(
                    text = if (availableWidthPx == Int.MAX_VALUE) romanizationText
                    else wrapLyricLineToFit(romanizationText, secondaryStyle, measurer, availableWidthPx),
                    style = secondaryTextStyle,
                    color = romanizationColor,
                    textAlign = textAlign,
                    softWrap = true,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (showTranslation && !translationText.isNullOrBlank()) {
                Text(
                    text = if (availableWidthPx == Int.MAX_VALUE) translationText
                    else wrapLyricLineToFit(translationText, secondaryStyle, measurer, availableWidthPx),
                    style = secondaryTextStyle,
                    color = translationColor,
                    textAlign = textAlign,
                    softWrap = true,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

/**
 * 歌词防裁切：若单行宽度超过 [maxWidthPx] 则在该字符前插入换行。
 * 换行后 Text 使用 softWrap=true 多行显示，行高随内容自适应，绝不裁切。
 *
 * 流畅度优化：
 * 1. 快速路径：先只测一次整行，若未超宽直接返回原文（大多数行不超宽，避免逐字符测量）
 * 2. 进程级 LRU 缓存：按 (行文本+宽度+样式) 缓存换行结果，滚动重建行时直接命中
 */
private val lyricWrapCache = object {
    private val maxEntries = 600
    private val map = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > maxEntries
    }
    private val lock = Any()

    fun get(key: String): String? = synchronized(lock) { map[key] }
    fun put(key: String, value: String) {
        synchronized(lock) { map[key] = value }
    }
}

private fun wrapLyricLineToFit(
    line: String,
    style: TextStyle,
    textMeasurer: TextMeasurer,
    maxWidthPx: Int
): String {
    if (line.isBlank() || maxWidthPx <= 0) return line

    // 缓存 key：行文本 + 宽度 + 样式关键属性（字体大小/字重/字体）
    val styleKey = "${style.fontSize?.value ?: 0}_${style.fontWeight?.weight ?: 0}_${style.fontFamily}"
    val cacheKey = "$maxWidthPx|$styleKey|$line"
    lyricWrapCache.get(cacheKey)?.let { return it }

    // 用加粗样式测量：歌词高亮（焦点）行以 Bold 渲染，若按常规字重预算换行，
    // Bold 实际渲染更宽，放大后左右边缘就会溢出被容器裁切"一点"。
    val measureStyle = style.copy(fontWeight = FontWeight.Bold)

    fun measureWidth(text: String): Int = try {
        textMeasurer.measure(
            text = AnnotatedString(text),
            style = measureStyle,
            maxLines = 1,
            overflow = TextOverflow.Clip
        ).size.width
    } catch (t: Throwable) {
        // 测量异常时退回原文本，交由 softWrap 自动处理
        lyricWrapCache.put(cacheKey, line)
        Int.MIN_VALUE
    }

    // 快速路径：先只测一次整行，未超宽直接返回
    val fullWidth = measureWidth(line)
    if (fullWidth == Int.MIN_VALUE) return line
    if (fullWidth <= maxWidthPx) {
        lyricWrapCache.put(cacheKey, line)
        return line
    }

    // 分词换行：英文/数字按空格成词、中文按标点成块，
    // 换行点优先落在词/词组边界，而不是逐字符硬断。
    val tokens = tokenizeLyricForWrapping(line)
    val sb = StringBuilder(line.length + 8)
    var currentLine = ""
    for (token in tokens) {
        val test = currentLine + token
        if (measureWidth(test) <= maxWidthPx) {
            currentLine = test
            continue
        }
        // 当前行放不下该词：先输出已有行（吞掉行尾空格/分隔符）
        if (currentLine.isNotBlank()) {
            sb.append(currentLine.trimEnd(' ', '\t')).append('\n')
        }
        // 单个词仍超宽（无空格的超长中文句/超长单词）：在其内部逐字切分
        if (measureWidth(token) > maxWidthPx) {
            var acc = ""
            for (ch in token) {
                val t = acc + ch
                if (measureWidth(t) > maxWidthPx && acc.isNotEmpty()) {
                    sb.append(acc).append('\n')
                    acc = ch.toString()
                } else {
                    acc = t
                }
            }
            currentLine = acc
        } else {
            currentLine = token
        }
    }
    sb.append(currentLine.trimEnd(' ', '\t'))
    val result = sb.toString()
    lyricWrapCache.put(cacheKey, result)
    return result
}

/**
 * 把歌词切成便于按词边界换行的 token：
 * - 连续的字母/数字/注音符号为一个词（英文按空格自然成词）
 * - 连续中文为一个块（换行点优先选在标点后，避免把词从中间劈开）
 * - 标点与空白作为独立 token，行尾会自动吞掉
 * 若整行没有任何可分词结构，退化为逐字符（保证一定能换行）。
 */
private fun tokenizeLyricForWrapping(text: String): List<String> {
    val tokens = LYRIC_TOKEN_REGEX.findAll(text).map { it.value }.toList()
    return tokens.ifEmpty { text.map { it.toString() } }
}

private val LYRIC_TOKEN_REGEX by lazy {
    Regex("[\\p{L}\\p{N}\\p{M}]+|[\\p{P}\\p{S}]+|\\s+")
}

@Composable
fun LyricWordSpan(
    word: SyncedWord,
    /** 该词所在行是否正在演唱；非当前行时整词保持底色（与之前的外观一致） */
    isCurrentLine: Boolean,
    /** 这个词的演唱起点 / 终点（终点 = 下一词起点或行尾），用于词内从左往右的填充进度 */
    wordStartMs: Long,
    wordEndMs: Long,
    positionState: State<Long>,
    useAnimatedLyrics: Boolean = false,
    style: TextStyle,
    highlightedColor: Color,
    unhighlightedColor: Color,
    modifier: Modifier = Modifier
) {
    // ⚡ 卡拉OK 逐字填充进度（0..1）：只在绘制阶段读 positionState 并裁切高亮层，
    //    词内每帧只重绘、不触发重组。
    val fillFraction = remember(positionState, wordStartMs, wordEndMs, isCurrentLine) {
        derivedStateOf {
            if (!isCurrentLine) return@derivedStateOf 0f
            val pos = positionState.value
            when {
                pos >= wordEndMs -> 1f
                pos <= wordStartMs -> 0f
                else -> ((pos - wordStartMs).toFloat() / (wordEndMs - wordStartMs).toFloat())
                    .coerceIn(0f, 1f)
            }
        }
    }

    // 是否正在演唱这个词（决定弹起/上浮动效）；只在词切换时重组
    val isActiveWord by remember(positionState, wordStartMs, wordEndMs, isCurrentLine) {
        derivedStateOf {
            isCurrentLine && positionState.value >= wordStartMs && positionState.value < wordEndMs
        }
    }

    // folia-style word-level animation: fast, precise spring for word highlighting
    val popSpec: AnimationSpec<Float> = remember(useAnimatedLyrics) {
        if (useAnimatedLyrics) {
            spring(dampingRatio = 0.6f, stiffness = 260f)
        } else {
            tween(durationMillis = 180, easing = FastOutSlowInEasing)
        }
    }

    // Scale (emphasize): pop up to 1.12 on highlight with a spring overshoot, settle back to 1f.
    // Only active when animated lyrics is on — layout is untouched (applied in graphicsLayer).
    val scale by animateFloatAsState(
        targetValue = if (useAnimatedLyrics && isActiveWord) 1.12f else 1f,
        animationSpec = popSpec,
        label = "wordScale"
    )

    // Float: 激活词轻微上浮，落定时回弹（纯位移，无外观改变）。
    val liftPx = with(LocalDensity.current) { 3.dp.toPx() }
    val floatY by animateFloatAsState(
        targetValue = if (useAnimatedLyrics && isActiveWord) -liftPx else 0f,
        animationSpec = popSpec,
        label = "wordFloat"
    )

    // 当前行的词统一加粗：填充层与底层字形宽度一致，裁切处不会错位
    val weight = if (isCurrentLine) FontWeight.Bold else FontWeight.Normal

    Box(
        modifier = modifier.graphicsLayer {
            // ⚡ 整词统一做缩放 / 上浮：两层文字用同一变换、字形完全重合，
            //    不会再出现「底层暗字 + 顶层亮字错位叠在一起」的重影。
            scaleX = scale
            scaleY = scale
            translationY = floatY
        },
        contentAlignment = Alignment.Center
    ) {
        // Invisible bold text to reserve layout space and prevent reflow
        Text(
            text = word.word,
            style = style,
            color = Color.Transparent,
            fontWeight = FontWeight.Bold,
        )
        // ⚡ 底层（还没唱到的部分）：只画填充边界右侧 —— 与高亮层互补、互不重叠。
        //    之前底层铺满整词、顶层再叠一层高亮：半透明的底色字会从亮字边缘 / 缝隙透出来，
        //    两层字形一叠加就发虚、边缘发毛；现在任一时刻整词只在边界处被切开，只有一层可见。
        Text(
            text = word.word,
            style = style,
            color = unhighlightedColor,
            fontWeight = weight,
            modifier = Modifier.drawWithContent {
                val fraction = fillFraction.value
                if (fraction < 1f) {
                    val edge = size.width * fraction
                    // 向左重叠 1px，避免裁切边界掉出细缝
                    clipRect(
                        left = (edge - 1f).coerceAtLeast(0f),
                        top = 0f,
                        right = size.width,
                        bottom = size.height
                    ) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
        )
        // ⚡ 顶层（已经唱到的部分）：只画填充边界左侧
        Text(
            text = word.word,
            style = style,
            color = highlightedColor,
            fontWeight = weight,
            modifier = Modifier.drawWithContent {
                val fraction = fillFraction.value
                if (fraction > 0f) {
                    clipRect(left = 0f, top = 0f, right = size.width * fraction, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
        )
    }
}

@Composable
fun PlainLyricsLine(
    line: String,
    style: TextStyle,
    lyricsAlignment: String = "left",
    showTranslation: Boolean = true,
    showRomanization: Boolean = true,
    modifier: Modifier = Modifier
) {
    val sanitizedLines = remember(line) { line.split("\n") }
    val primaryText = remember(sanitizedLines) { if (sanitizedLines.isNotEmpty()) sanitizeLyricLineText(sanitizedLines[0]) else "" }

    val isRomanizedScript = remember(primaryText) {
        MultiLangRomanizer.isScriptThatNeedsRomanization(primaryText)
    }

    val translationText = remember(sanitizedLines, primaryText, isRomanizedScript) {
        if (sanitizedLines.size > 1) {
            val firstExtra = sanitizedLines[1]
            val rest = if (sanitizedLines.size > 2) sanitizedLines.drop(2).joinToString("\n") { sanitizeLyricLineText(it) } else ""
            
            val isLatin = firstExtra.any { it.code in 32..126 } 
            val isFirstRomanization = isRomanizedScript && isLatin

            if (isFirstRomanization) rest else sanitizedLines.drop(1).joinToString("\n") { sanitizeLyricLineText(it) }
        } else ""
    }

    val romanizationText = remember(sanitizedLines, primaryText, isRomanizedScript) {
         if (sanitizedLines.size > 1) {
            val firstExtra = sanitizedLines[1]
            val isLatin = firstExtra.any { it.code in 32..126 } 
            val isFirstRomanization = isRomanizedScript && isLatin
            
            if (isFirstRomanization) sanitizeLyricLineText(firstExtra) else ""
        } else ""
    }
    // ⚡ RTL 行：按首强字符启发式检测，「左对齐（默认）」设置下自动切换为右对齐
    val textAlign = lyricLineTextAlign(lyricsAlignment, primaryText)

    val horizontalAlignment = when (lyricsAlignment) {
        "center" -> Alignment.CenterHorizontally
        "right" -> Alignment.End
        else -> if (LyricsRtlDetector.isRtl(primaryText)) Alignment.End else Alignment.Start
    }

    val translationStyle = remember(style) {
        style.copy(
            fontSize = (style.fontSize.value * 0.75f).sp,
            fontWeight = FontWeight.Normal
        )
    }
    val translationColor = LocalContentColor.current.copy(alpha = 0.45f)

    Column(modifier = modifier, horizontalAlignment = horizontalAlignment) {
        if (primaryText.isNotBlank()) {
            Text(text = primaryText, style = style, color = LocalContentColor.current.copy(alpha = 0.7f), textAlign = textAlign)

            if (showRomanization && romanizationText.isNotBlank()) {
                Text(
                    text = romanizationText,
                    style = translationStyle,
                    color = translationColor,
                    textAlign = lyricLineTextAlign(lyricsAlignment, romanizationText),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (showTranslation && translationText.isNotBlank()) {
                Text(
                    text = translationText,
                    style = translationStyle,
                    color = translationColor,
                    textAlign = lyricLineTextAlign(lyricsAlignment, translationText),
                    modifier = Modifier.padding(top = if (showRomanization && romanizationText.isNotBlank()) 2.dp else 4.dp)
                )
            }
        }
    }
}

private val LeadingTagRegex = Regex("^v\\d+:\\s*", RegexOption.IGNORE_CASE)

internal fun sanitizeLyricLineText(raw: String): String =
    LyricsUtils.stripLrcTimestamps(raw).replace(LeadingTagRegex, "").trimStart()

/** ⚡ 行容器圆角：常量复用，避免每次重组新建 Shape。 */
private val LyricLineRowShape = RoundedCornerShape(12.dp)

/** 播放中逐字填充在两次采样之间最多外推多久（播放器约 250ms 采样一次） */
private const val MAX_POSITION_EXTRAPOLATE_MS = 400L

internal fun sanitizeSyncedWords(words: List<SyncedWord>): List<SyncedWord> =
    buildList {
        words.forEachIndexed { index, word ->
            val sanitized = if (index == 0) LeadingTagRegex.replace(word.word, "") else word.word
            val normalized = sanitized.trim()
            if (normalized.isEmpty()) return@forEachIndexed

            add(
                word.copy(
                    word = normalized,
                    startsNewWord = if (isEmpty()) true else word.startsNewWord
                )
            )
        }
    }

internal data class SyncedWordCluster(
    val startIndex: Int,
    val words: List<SyncedWord>
)

internal fun clusterSyncedWords(words: List<SyncedWord>): List<SyncedWordCluster> {
    if (words.isEmpty()) return emptyList()

    val clusters = mutableListOf<SyncedWordCluster>()
    var currentWords = mutableListOf<SyncedWord>()
    var currentStartIndex = 0

    words.forEachIndexed { index, word ->
        if (word.startsNewWord && currentWords.isNotEmpty()) {
            clusters += SyncedWordCluster(startIndex = currentStartIndex, words = currentWords.toList())
            currentWords = mutableListOf()
            currentStartIndex = index
        } else if (currentWords.isEmpty()) {
            currentStartIndex = index
        }

        currentWords += word
    }

    if (currentWords.isNotEmpty()) {
        clusters += SyncedWordCluster(startIndex = currentStartIndex, words = currentWords.toList())
    }

    return clusters
}

internal fun normalizeWordEndTime(
    currentWordTimeMs: Long,
    nextWordTimeMs: Long,
    lineEndTimeMs: Long
): Long {
    val minEnd = currentWordTimeMs + 1L
    val boundedLineEnd = lineEndTimeMs.coerceAtLeast(minEnd)
    return nextWordTimeMs.coerceIn(minEnd, boundedLineEnd)
}

internal fun resolveLineEndTimeMs(line: SyncedLine, nextLineStartMs: Int): Long {
    val baseEnd = nextLineStartMs.toLong()
    val lastWordStart = line.words?.maxOfOrNull { it.time.toLong() } ?: line.time.toLong()
    return maxOf(baseEnd, lastWordStart + 1L)
}

internal fun resolveHighlightedWordIndex(
    words: List<SyncedWord>,
    positionMs: Long,
    lineStartTimeMs: Long,
    lineEndTimeMs: Long
): Int {
    if (positionMs < lineStartTimeMs || positionMs >= lineEndTimeMs) return -1
    return words.indexOfLast { it.time.toLong() <= positionMs }
}

internal fun resolveSeekPositionMs(
    lineTimeMs: Long,
    lyricsSyncOffsetMs: Int
): Long = (lineTimeMs - lyricsSyncOffsetMs.toLong()).coerceAtLeast(0L)

internal data class HighlightZoneMetrics(
    val topPadding: Dp,
    val bottomPadding: Dp,
    val zoneHeight: Dp,
    val centerFromTop: Dp
)

internal fun calculateHighlightMetrics(
    containerHeight: Dp,
    highlightZoneFraction: Float,
    highlightOffset: Dp
): HighlightZoneMetrics {
    val container = containerHeight.value
    val zoneHeight = (containerHeight * highlightZoneFraction).value.coerceAtLeast(0f)
    val offset = highlightOffset.value
    val minCenter = zoneHeight / 2f
    val maxCenter = (container - zoneHeight / 2f).coerceAtLeast(minCenter)
    val unclampedCenter = container / 2f - offset
    val center = unclampedCenter.coerceIn(minCenter, maxCenter)
    val topPadding = (center - zoneHeight / 2f).coerceAtLeast(0f)
    val bottomPadding = (container - center - zoneHeight / 2f).coerceAtLeast(0f)

    return HighlightZoneMetrics(
        topPadding = topPadding.dp,
        bottomPadding = bottomPadding.dp,
        zoneHeight = zoneHeight.dp,
        centerFromTop = center.dp
    )
}

internal fun highlightSnapOffsetPx(
    viewportHeight: Int,
    itemSize: Int,
    highlightOffsetPx: Float
): Int {
    if (viewportHeight <= 0 || itemSize <= 0) return 0
    if (itemSize >= viewportHeight) return 0
    val viewport = viewportHeight.toFloat()
    val halfItem = itemSize / 2f
    val targetCenter = (viewport / 2f) - highlightOffsetPx
    val clampedCenter = targetCenter.coerceIn(halfItem, viewport - halfItem)
    return (clampedCenter - halfItem).roundToInt()
}

internal suspend fun animateToSnapIndex(
    listState: LazyListState,
    layoutInfo: SnapperLayoutInfo,
    targetIndex: Int,
    animationSpec: AnimationSpec<Float>
) {
    val distance = layoutInfo.distanceToIndexSnap(targetIndex)
    if (distance == 0) return

    listState.scroll {
        var previous = 0f
        AnimationState(initialValue = 0f).animateTo(
            targetValue = distance.toFloat(),
            animationSpec = animationSpec
        ) {
            val delta = value - previous
            val consumed = scrollBy(delta)
            previous = value
            if (abs(delta - consumed) > 0.5f) cancelAnimation()
        }
    }
}

internal suspend fun snapToSnapIndex(
    listState: LazyListState,
    layoutInfo: SnapperLayoutInfo,
    targetIndex: Int
) {
    val distance = layoutInfo.distanceToIndexSnap(targetIndex)
    if (distance == 0) return

    listState.scroll {
        scrollBy(distance.toFloat())
    }
}

internal fun resolveCurrentLineIndex(
    lines: List<SyncedLine>,
    position: Long
): Int {
    if (lines.isEmpty()) return -1

    return lines.withIndex().lastOrNull { (index, line) ->
        val nextTime = lines.getOrNull(index + 1)?.time ?: Int.MAX_VALUE
        val lineEndTime = resolveLineEndTimeMs(line, nextTime)
        position in line.time.toLong()..<lineEndTime
    }?.index ?: -1
}

@Composable
private fun LyricsTrackInfo(
    song: Song?,
    modifier: Modifier = Modifier,
    backgroundColor: Color,
    contentColor: Color,
    isPlaying: Boolean
) {
    if (song == null) return

    val albumShape = CircleShape

    // 黑胶唱片旋转：播放时匀速旋转，暂停时停在原位
    val currentRotation = remember { Animatable(0f) }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            // 8s 一圈，视觉上仍是清晰的"旋转黑胶"，同时降低长听过程中的 Compose 无效重组
            while (true) {
                currentRotation.animateTo(
                    targetValue = currentRotation.value + 360f,
                    animationSpec = tween(8000, easing = LinearEasing)
                )
            }
        } else {
             currentRotation.stop()
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SmartImage(
            model = song.albumArtUriString ?: R.drawable.rounded_album_24,
            shape = albumShape,
            contentDescription = "Cover Art",
            modifier = Modifier
                .size(66.dp)
                .padding(6.dp)
                .graphicsLayer {
                    rotationZ = currentRotation.value % 360f
                }
                .clip(albumShape),
            contentScale = ContentScale.Crop
        )

        Column(
            modifier = Modifier
                .weight(1f, fill = false) // Allow shrinking if content is small
                .padding(vertical = 6.dp)
                .padding(end = 6.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.displayArtist,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = contentColor.copy(alpha = 0.7f),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        PlayingEqIcon(
            modifier = Modifier
                .padding(start = 8.dp, end = 18.dp)
                .size(width = 18.dp, height = 16.dp),
            color = contentColor,
            isPlaying = isPlaying
        )
    }
}
