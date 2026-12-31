package com.theveloper.pixelplay.presentation.components

import com.theveloper.pixelplay.utils.AppLocaleManager

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.withFrameNanos


import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.*
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.components.subcomps.AutoSizingTextToFill
import com.theveloper.pixelplay.utils.formatDuration
import com.theveloper.pixelplay.utils.shapes.RoundedStarShape
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.theveloper.pixelplay.data.ai.SongMetadata
import com.theveloper.pixelplay.data.media.CoverArtUpdate
import com.theveloper.pixelplay.ui.theme.MontserratFamily
import com.theveloper.pixelplay.presentation.viewmodel.SongInfoBottomSheetViewModel
import com.theveloper.pixelplay.presentation.viewmodel.SongInfoBottomSheetViewModel.ToneTarget
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import kotlinx.coroutines.launch

import androidx.compose.ui.graphics.TransformOrigin
import com.theveloper.pixelplay.presentation.screens.TabAnimation
import com.theveloper.pixelplay.ui.theme.GoogleSansRounded
import com.theveloper.pixelplay.ui.theme.LocalAppFontFamily
import com.theveloper.pixelplay.ui.theme.ShapeCache
import com.theveloper.pixelplay.utils.AudioMetaUtils
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.theveloper.pixelplay.presentation.components.subcomps.TightWrapText
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState

/** 元数据缺失时的占位符：字段固定展示，缺值显示「—」，避免整项消失显得信息不全 */
private const val EMPTY_VALUE = "—"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
@Suppress("UNUSED_PARAMETER")
fun SongInfoBottomSheet(
    song: Song,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onDismiss: () -> Unit,
    onPlaySong: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddNextToQueue: () -> Unit,
    onAddToPlayList: () -> Unit,
    onDeleteFromDevice: (activity: Activity, song: Song, onResult: (Boolean) -> Unit) -> Unit,
    onNavigateToAlbum: () -> Unit,
    onNavigateToArtist: () -> Unit,
    onNavigateToArtistById: (Long) -> Unit = { onNavigateToArtist() },
    onOpenNeteaseArtistHomepage: (() -> Unit)? = null,
    onNavigateToGenre: () -> Unit,
    /** 打开时落在哪一页：0 = 操作页，1 = 歌曲信息详情卡片（播放器「歌曲信息」入口用 1） */
    initialPage: Int = 0,
    onEditSong: (
        title: String,
        artist: String,
        album: String,
        albumArtist: String,
        composer: String,
        genre: String,
        lyrics: String,
        trackNumber: Int,
        discNumber: Int?,
        replayGainTrackGainDb: String,
        replayGainAlbumGainDb: String,
        coverArtUpdate: CoverArtUpdate?
    ) -> Unit,
    generateAiMetadata: suspend (List<String>) -> Result<SongMetadata>,
    removeFromListTrigger: () -> Unit,
    isGeneratingMetadata: Boolean = false,
    aiMetadataSuccess: Boolean = false,
    aiError: String? = null,
    onRetryMetadata: () -> Unit = {},
    songInfoViewModel: SongInfoBottomSheetViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val ringtonePermissionMissingMsg = stringResource(R.string.song_info_ringtone_permission_missing)
    val ringtoneFailedFormat = stringResource(R.string.song_info_ringtone_failed)
    val shareChooserTitle = stringResource(R.string.song_info_share_chooser_title)
    val similarQueueName = stringResource(R.string.song_info_section_similar)
    val errorShareSongFormat = stringResource(R.string.error_share_song_format)
    var showEditSheet by remember { mutableStateOf(false) }
    var showArtistPicker by remember { mutableStateOf(false) }
    var showTonePickerDialog by remember { mutableStateOf(false) }
    var toneConfirmationTarget by remember { mutableStateOf<ToneTarget?>(null) }
    var pendingTonePermissionSong by remember { mutableStateOf<Song?>(null) }
    var pendingTonePermissionTarget by remember { mutableStateOf<ToneTarget?>(null) }
    val audioMeta by songInfoViewModel.audioMeta.collectAsStateWithLifecycle()
    val resolvedArtists by songInfoViewModel.resolvedArtists.collectAsStateWithLifecycle()
    // ── 网易云歌曲扩展信息（P0/P1：别名/发行时间/专辑/歌手/百科/相似歌曲）──
    val neteaseExtra by songInfoViewModel.neteaseExtra.collectAsStateWithLifecycle()
    val neteaseExtraLoading by songInfoViewModel.neteaseExtraLoading.collectAsStateWithLifecycle()
    LaunchedEffect(song.id) {
        songInfoViewModel.loadNeteaseExtra(song)
    }
    // ── 在线歌曲下载 ──────────────────────────────────────
    val playerViewModel: PlayerViewModel = hiltViewModel()
    val downloads by playerViewModel.downloads.collectAsStateWithLifecycle()
    val isOnlineSong = remember(song) { playerViewModel.isOnlineSong(song) }
    val songDownloadInfo = remember(song.id, downloads) {
        downloads.find { it.songId == song.id }
    }
    val isPixelPlayWatchAvailable by songInfoViewModel.isPixelPlayWatchAvailable.collectAsStateWithLifecycle()
    val isWatchAvailabilityResolved by songInfoViewModel.isWatchAvailabilityResolved.collectAsStateWithLifecycle()
    val isSendingToWatch by songInfoViewModel.isSendingToWatch.collectAsStateWithLifecycle()
    val watchTransfers by songInfoViewModel.watchTransfers.collectAsStateWithLifecycle()
    val watchSongIds by songInfoViewModel.watchSongIds.collectAsStateWithLifecycle()
    val reachableWatchNodeIds by songInfoViewModel.reachableWatchNodeIds.collectAsStateWithLifecycle()
    val latestSongWatchTransfer = remember(song.id, watchTransfers) {
        watchTransfers.values
            .asSequence()
            .filter { it.songId == song.id }
            .maxByOrNull { it.updatedAtMillis }
    }
    val currentSongTransfer = latestSongWatchTransfer?.takeIf {
        it.status == com.theveloper.pixelplay.shared.WearTransferProgress.STATUS_TRANSFERRING
    }
    val currentSongTransferPercent = ((currentSongTransfer?.progress ?: 0f) * 100f).toInt().coerceIn(0, 100)
    val isSongSavedOnWatch = remember(
        song.id,
        watchSongIds,
        reachableWatchNodeIds,
        currentSongTransfer,
    ) {
        currentSongTransfer == null && songInfoViewModel.isSongSavedOnAllReachableWatches(song.id)
    }
    val canSendToWatch = remember(song.path, song.contentUriString) {
        songInfoViewModel.isLocalSongForWatchTransfer(song)
    }

    LaunchedEffect(songInfoViewModel) {
        songInfoViewModel.refreshWatchAvailability()
    }

    val ringtonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val pendingSong = pendingTonePermissionSong
        val pendingTarget = pendingTonePermissionTarget
        pendingTonePermissionSong = null
        pendingTonePermissionTarget = null
        if (pendingSong == null || pendingTarget == null) {
            return@rememberLauncherForActivityResult
        }
        if (songInfoViewModel.hasSystemWritePermission()) {
            songInfoViewModel.setSongAsTone(pendingSong, pendingTarget) { result ->
                val message = when (result) {
                    is SongInfoBottomSheetViewModel.ToneActionResult.Success -> result.message
                    is SongInfoBottomSheetViewModel.ToneActionResult.Error -> result.message
                    is SongInfoBottomSheetViewModel.ToneActionResult.NeedsSystemWritePermission -> result.message
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(
                context,
                ringtonePermissionMissingMsg,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun requestToneSystemWritePermission(songToSet: Song, target: ToneTarget, message: String) {
        pendingTonePermissionSong = songToSet
        pendingTonePermissionTarget = target
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        try {
            ringtonePermissionLauncher.launch(songInfoViewModel.createSystemWriteSettingsIntent())
        } catch (_: ActivityNotFoundException) {
            try {
                ringtonePermissionLauncher.launch(Intent(Settings.ACTION_SETTINGS))
            } catch (e: Exception) {
                pendingTonePermissionSong = null
                pendingTonePermissionTarget = null
                Toast.makeText(
                    context,
                    ringtoneFailedFormat.format(e.localizedMessage ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun handleToneResult(
        songToSet: Song,
        target: ToneTarget,
        result: SongInfoBottomSheetViewModel.ToneActionResult
    ) {
        when (result) {
            is SongInfoBottomSheetViewModel.ToneActionResult.Success -> {
                Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            }
            is SongInfoBottomSheetViewModel.ToneActionResult.Error -> {
                Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            }
            is SongInfoBottomSheetViewModel.ToneActionResult.NeedsSystemWritePermission -> {
                requestToneSystemWritePermission(songToSet, target, result.message)
            }
        }
    }

    fun setCurrentSongAsTone(target: ToneTarget) {
        songInfoViewModel.setSongAsTone(song, target) { result ->
            handleToneResult(song, target, result)
        }
    }

    var lastShownWatchTransferError by remember(song.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(
        latestSongWatchTransfer?.requestId,
        latestSongWatchTransfer?.status,
        latestSongWatchTransfer?.error,
    ) {
        val failedTransfer = latestSongWatchTransfer?.takeIf {
            it.status == com.theveloper.pixelplay.shared.WearTransferProgress.STATUS_FAILED &&
                    !it.error.isNullOrBlank()
        } ?: return@LaunchedEffect
        val errorKey = "${failedTransfer.requestId}:${failedTransfer.error}"
        if (lastShownWatchTransferError == errorKey) return@LaunchedEffect
        lastShownWatchTransferError = errorKey
        Toast.makeText(context, failedTransfer.error, Toast.LENGTH_SHORT).show()
    }

    val shouldOfferWatchTransfer = remember(
        canSendToWatch,
        currentSongTransfer,
        isPixelPlayWatchAvailable,
        isSongSavedOnWatch,
        isWatchAvailabilityResolved,
    ) {
        currentSongTransfer == null &&
                canSendToWatch &&
                isWatchAvailabilityResolved &&
                isPixelPlayWatchAvailable &&
                !isSongSavedOnWatch
    }
    val shouldShowWatchTransferLoading = remember(
        canSendToWatch,
        isWatchAvailabilityResolved,
    ) {
        canSendToWatch &&
                !isWatchAvailabilityResolved
    }

    val evenCornerRadiusElems = 26.dp

    val listItemShape = remember {
        AbsoluteSmoothCornerShape(
            cornerRadiusTR = 20.dp, smoothnessAsPercentBR = 60, cornerRadiusBR = 20.dp,
            smoothnessAsPercentTL = 60, cornerRadiusTL = 20.dp, smoothnessAsPercentBL = 60,
            cornerRadiusBL = 20.dp, smoothnessAsPercentTR = 60
        )
    }
    val albumArtShape = remember(evenCornerRadiusElems) {
        AbsoluteSmoothCornerShape(
            cornerRadiusTR = evenCornerRadiusElems, smoothnessAsPercentBR = 60, cornerRadiusBR = evenCornerRadiusElems,
            smoothnessAsPercentTL = 60, cornerRadiusTL = evenCornerRadiusElems, smoothnessAsPercentBL = 60,
            cornerRadiusBL = evenCornerRadiusElems, smoothnessAsPercentTR = 60
        )
    }
    val playButtonShape = remember(evenCornerRadiusElems) {
        AbsoluteSmoothCornerShape(
            cornerRadiusTR = evenCornerRadiusElems, smoothnessAsPercentBR = 60, cornerRadiusBR = evenCornerRadiusElems,
            smoothnessAsPercentTL = 60, cornerRadiusTL = evenCornerRadiusElems, smoothnessAsPercentBL = 60,
            cornerRadiusBL = evenCornerRadiusElems, smoothnessAsPercentTR = 60
        )
    }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { true }
    )


    val infoSegmentContainerShape = remember {
        RoundedCornerShape(20.dp)
    }
    val infoSegmentItemShape = remember {
        RoundedCornerShape(8.dp)
    }

    val audioMetaLabel = remember(audioMeta) {
        val meta = audioMeta ?: return@remember null
        val formatLabel = AudioMetaUtils.mimeTypeToFormat(meta.mimeType)
            .takeIf { it != "-" }
            ?.uppercase(java.util.Locale.getDefault())
        val parts = buildList {
            meta.sampleRate?.takeIf { it > 0 }
                ?.let { add(String.format(java.util.Locale.US, "%.1f kHz", it / 1000.0)) }
            meta.bitrate?.takeIf { it > 0 }
                ?.let { add("${it / 1000} kbps") }
            formatLabel?.let { add(it) }
        }
        parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
    val songLocationInfo = remember(song.path, song.contentUriString) {
        songInfoViewModel.getSongLocationInfo(song)
    }

    LaunchedEffect(song.id) {
        songInfoViewModel.loadAudioMeta(song)
        songInfoViewModel.loadArtistsForSong(song)
    }

    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = initialPage.coerceIn(0, 1),
        pageCount = { 2 }
    )
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val configuration = LocalConfiguration.current
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val maxPagerHeight = (
        configuration.screenHeightDp.dp -
            safeInsets.calculateTopPadding() -
            safeInsets.calculateBottomPadding() -
            180.dp
        ).coerceAtLeast(280.dp)

    var heightAnimationEnabled by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        heightAnimationEnabled = true
    }

    AppBottomSheet(
        onDismissRequest = {
            android.util.Log.d("XiangsuPlayerDebug", "ModalBottomSheet: onDismissRequest called, showEditSheet=$showEditSheet")
            if (!showEditSheet) {
                onDismiss()
            }
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                    ) {
                        // Fila para la carátula del álbum y el título (Always visible)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SmartImage(
                                model = song.albumArtUriString,
                                contentDescription = stringResource(R.string.widget_album_art),
                                shape = albumArtShape,
                                modifier = Modifier
                                    .size(80.dp)
                                    .clickable {
                                        val isNeteaseSong = song.neteaseId != null ||
                                            song.contentUriString.startsWith("netease://")
                                        val neteaseAlbumId = if (isNeteaseSong) {
                                            neteaseExtra?.album?.id?.takeIf { it > 0L }
                                        } else {
                                            null
                                        }
                                        when {
                                            neteaseAlbumId != null ->
                                                playerViewModel.triggerAlbumNavigationFromPlayer(neteaseAlbumId)
                                            isNeteaseSong ->
                                                playerViewModel.triggerAlbumNavigationFromPlayer(song)
                                            else -> onNavigateToAlbum()
                                        }
                                    },
                                contentScale = ContentScale.Crop
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                AutoSizingTextToFill(
                                    modifier = Modifier.padding(end = 4.dp),
                                    // 标题加粗（原为 Light），与其它面板的标题字重一致
                                    fontWeight = FontWeight.SemiBold,
                                    text = song.title
                                )
                            }
                            val isEditable = remember(song) { songInfoViewModel.isSongEditable(song) }
                            if (isEditable) {
                                FilledTonalIconButton(
                                    // 圆角方块按钮（此前被拉成与封面等高的胶囊）
                                    modifier = Modifier.size(48.dp),
                                    shape = ShapeCache.smooth16,
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    onClick = { showEditSheet = true },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = stringResource(R.string.cd_edit_song_metadata)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Swipeable Content
                    var isPageTransitioning by remember { mutableStateOf(false) }
                    LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
                        if (pagerState.isScrollInProgress) {
                            isPageTransitioning = true
                        } else {
                            kotlinx.coroutines.delay(300)
                            isPageTransitioning = false
                        }
                    }
                    val sizeAnimationSpec = if (heightAnimationEnabled && isPageTransitioning) {
                        tween<androidx.compose.ui.unit.IntSize>(durationMillis = 280, easing = FastOutSlowInEasing)
                    } else {
                        androidx.compose.animation.core.snap()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxPagerHeight)
                            .animateContentSize(
                                animationSpec = sizeAnimationSpec,
                                alignment = Alignment.TopCenter
                            )
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .wrapContentHeight()
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) { page ->
                                when (page) {
                                    0 -> { // Options / Actions
                                        Column(
                                            modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                val pageOffset = page - (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                                val progress = kotlin.math.abs(pageOffset).coerceIn(0f, 1f)
                                                scaleX = 1f + 0.15f * progress * (1f - progress)
                                                translationX = pageOffset * size.width * 0.15f
                                                transformOrigin = TransformOrigin(0.5f, 0.5f)
                                            }
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row1Actions(
                                            isFavorite = isFavorite,
                                            onPlaySong = onPlaySong,
                                            onToggleFavorite = onToggleFavorite,
                                            onShareClick = {
                                                try {
                                                    val isLocal = !song.contentUriString.startsWith("netease://") &&
                                                        !song.contentUriString.startsWith("qqmusic://") &&
                                                        !song.contentUriString.startsWith("cloud://lx/") &&
                                                        !song.contentUriString.startsWith("telegram://") &&
                                                        !song.contentUriString.startsWith("navidrome://") &&
                                                        !song.contentUriString.startsWith("jellyfin://") &&
                                                        !song.contentUriString.startsWith("bilibili://") &&
                                                        !song.id.startsWith("roaming_")

                                                    if (isLocal) {
                                                        // 本地歌曲：分享文件
                                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                            type = "audio/*"
                                                            putExtra(Intent.EXTRA_STREAM, song.contentUriString.toUri())
                                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        }
                                                        context.startActivity(
                                                            Intent.createChooser(shareIntent, shareChooserTitle)
                                                        )
                                                    } else {
                                                        // 在线歌曲：生成协议分享链接并通过系统分享
                                                        val shareLink = com.theveloper.pixelplay.data.share.ShareLinkCodec.encodeSong(song)
                                                        if (shareLink != null) {
                                                            val shareText = AppLocaleManager.getString(R.string.ui_i_am_listening_to_by_on_xiangsuplayer_copy_this_link, (song.displayArtist).toString(), (song.title).toString(), (shareLink).toString())
                                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                                putExtra(Intent.EXTRA_TEXT, shareText)
                                                                type = "text/plain"
                                                            }
                                                            context.startActivity(
                                                                Intent.createChooser(sendIntent, shareChooserTitle)
                                                            )
                                                        } else {
                                                            Toast.makeText(context, AppLocaleManager.getString(R.string.ui_could_not_create_share_link), Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                } catch (e: Exception) {
                                                    Toast.makeText(
                                                        context,
                                                        errorShareSongFormat.format(e.localizedMessage ?: ""),
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            },
                                            playButtonShape = playButtonShape,
                                            evenCornerRadiusElems = evenCornerRadiusElems
                                        )

                                        Row2Actions(
                                            onAddToQueue = onAddToQueue,
                                            onAddNextToQueue = onAddNextToQueue
                                        )

                                        Row3Actions(
                                            onAddToPlaylist = onAddToPlayList,
                                            onDelete = {
                                                (context as? Activity)?.let { activity ->
                                                    onDeleteFromDevice(activity, song) { result ->
                                                        if (result) {
                                                            removeFromListTrigger()
                                                            onDismiss()
                                                        }
                                                    }
                                                }
                                            }
                                        )

                                        // 端侧 AI：提取伴奏 / 人声（仅本地歌曲显示，样式跟随本页药丸按钮）
                                        com.theveloper.pixelplay.presentation.ai.SeparationEntryButton(song = song)

                                        if (isOnlineSong) {
                                            DownloadActionRow(
                                                downloadInfo = songDownloadInfo,
                                                onClick = { playerViewModel.downloadSong(song) },
                                                onPauseToggle = {
                                                    if (songDownloadInfo?.isPaused == true) {
                                                        playerViewModel.resumeDownload(song.id)
                                                    } else {
                                                        playerViewModel.pauseDownload(song.id)
                                                    }
                                                }
                                            )
                                        }

                                        val shouldRenderWatchTransferRow =
                                            currentSongTransfer != null ||
                                                    shouldOfferWatchTransfer ||
                                                    shouldShowWatchTransferLoading
                                        if (shouldRenderWatchTransferRow) {
                                            Row4Actions(
                                                isPixelPlayWatchAvailable = isPixelPlayWatchAvailable,
                                                isSendingToWatch = isSendingToWatch,
                                                shouldOfferWatchTransfer = shouldOfferWatchTransfer,
                                                shouldShowWatchTransferLoading = shouldShowWatchTransferLoading,
                                                currentSongTransferPercent = currentSongTransferPercent,
                                                currentSongTransferStatus = currentSongTransfer?.status,
                                                currentSongTransferTotalBytes = currentSongTransfer?.totalBytes ?: 0L,
                                                onRingtoneClick = { showTonePickerDialog = true },
                                                onSendToWatchClick = {
                                                    songInfoViewModel.sendSongToWatch(song) { message ->
                                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            )
                                        } else {
                                            RingtoneActionButton(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 66.dp),
                                                showText = true,
                                                onClick = { showTonePickerDialog = true },
                                            )
                                        }

                                        Spacer(Modifier.height(80.dp))
                                    }
                                }
                                1 -> { // Details / Info
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                val pageOffset = page - (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                                val progress = kotlin.math.abs(pageOffset).coerceIn(0f, 1f)
                                                scaleX = 1f + 0.15f * progress * (1f - progress)
                                                translationX = pageOffset * size.width * 0.15f
                                                transformOrigin = TransformOrigin(0.5f, 0.5f)
                                            }
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        // ── 歌曲信息（时长 / 年份 / 音轨 / 流派 / 专辑 / 专辑艺术家）──
                                        val genreValue = song.genre
                                        val albumArtistValue = song.albumArtist
                                        // ⚡ 所有字段固定展示：缺值显示「—」，
                                        //   避免因为元数据缺失就整项消失，看起来"信息不全"
                                        val discNumber = song.discNumber
                                        val basicTiles = buildList {
                                            add(
                                                SongInfoTile(
                                                    label = stringResource(R.string.song_info_label_duration),
                                                    value = formatDuration(song.duration),
                                                    icon = Icons.Rounded.Schedule
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    label = stringResource(R.string.song_info_label_track),
                                                    value = song.trackNumber.takeIf { it > 0 }?.toString()
                                                        ?: EMPTY_VALUE,
                                                    icon = Icons.Rounded.MusicNote
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    label = stringResource(R.string.song_info_label_disc),
                                                    value = discNumber?.takeIf { it > 0 }?.toString()
                                                        ?: EMPTY_VALUE,
                                                    icon = Icons.Rounded.Album
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    label = stringResource(R.string.song_info_label_year),
                                                    value = song.year.takeIf { it > 0 }?.toString()
                                                        ?: EMPTY_VALUE,
                                                    icon = Icons.Rounded.Schedule
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    label = stringResource(R.string.song_field_genre),
                                                    value = genreValue?.takeIf { it.isNotBlank() } ?: EMPTY_VALUE,
                                                    icon = Icons.Rounded.MusicNote
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    label = stringResource(R.string.song_field_album),
                                                    value = song.album.ifBlank { EMPTY_VALUE },
                                                    icon = Icons.Rounded.Album,
                                                    wide = true
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    label = stringResource(R.string.song_info_label_album_artist),
                                                    value = albumArtistValue?.takeIf { it.isNotBlank() }
                                                        ?: EMPTY_VALUE,
                                                    icon = Icons.Rounded.Person,
                                                    wide = true
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    label = stringResource(R.string.song_field_artist),
                                                    value = song.displayArtist.ifBlank { EMPTY_VALUE },
                                                    icon = Icons.Rounded.Person,
                                                    wide = true
                                                )
                                            )
                                        }
                                        InfoTileSection(
                                            title = stringResource(R.string.song_info_section_basic),
                                            tiles = basicTiles
                                        )

                                        // ⚡ 网易云在线歌曲：展示云端扩展信息（别名/发行时间/专辑/歌手/百科/相似歌曲），
                                        //    并隐藏对在线歌曲无意义的本地文件字段（文件大小/位深/添加时间等）。
                                        val isNeteaseSong = song.neteaseId != null ||
                                            song.contentUriString.startsWith("netease://")
                                        if (isNeteaseSong) {
                                            neteaseExtra?.let { extra ->
                                                NeteaseSongExtraSections(
                                                    extra = extra,
                                                    // 复用现有「在线专辑 / 在线歌手」导航能力（AlbumDetail 内置网易云接口兜底、
                                                    // triggerArtistNavigationFromPlayer 的 netease 通道）
                                                    onAlbumClick = {
                                                        val albumId = extra.album?.id ?: 0L
                                                        if (albumId > 0L) {
                                                            playerViewModel.triggerAlbumNavigationFromPlayer(albumId)
                                                        } else {
                                                            playerViewModel.triggerAlbumNavigationFromPlayer(song)
                                                        }
                                                    },
                                                    onArtistClick = {
                                                        val artistId = extra.artist?.id ?: 0L
                                                        if (artistId > 0L && song.neteaseId != null) {
                                                            playerViewModel.triggerArtistNavigationFromPlayer(
                                                                artistId = 0L,
                                                                songNeteaseId = song.neteaseId,
                                                                neteaseArtistId = artistId
                                                            )
                                                        } else {
                                                            onOpenNeteaseArtistHomepage?.invoke() ?: onNavigateToArtist()
                                                        }
                                                    },
                                                    onSimilarClick = { similar ->
                                                        scope.launch {
                                                            val ids = neteaseExtra?.similarSongs?.map { it.id }
                                                                ?: emptyList()
                                                            val songs = songInfoViewModel.resolveNeteaseSongs(ids)
                                                            val target = songs.firstOrNull { it.neteaseId == similar.id }
                                                            if (target != null) {
                                                                playerViewModel.playSongs(
                                                                    songsToPlay = songs,
                                                                    startSong = target,
                                                                    queueName = similarQueueName
                                                                )
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        }

                                        // ── 文件信息（格式 / 位深 / 采样率 / 码率 / 声道 / 大小 / 位置 / 日期）──
                                        val meta = audioMeta
                                        val fileTiles = buildList {
                                            val formatLabel = meta
                                                ?.let { AudioMetaUtils.mimeTypeToFormat(it.mimeType) }
                                                ?.takeIf { it != "-" }
                                                ?.uppercase(java.util.Locale.getDefault())
                                            val sampleRate = meta?.sampleRate?.takeIf { it > 0 }
                                            val bitrate = meta?.bitrate?.takeIf { it > 0 }
                                            val bitDepth = meta?.bitDepth?.takeIf { it > 0 }
                                            val channels = meta?.channels?.takeIf { it > 0 }
                                            val fileSize = meta?.fileSize?.takeIf { it > 0L }

                                            // 同上：文件信息全部固定展示，缺值显示「—」
                                            add(
                                                SongInfoTile(
                                                    stringResource(R.string.song_info_label_format),
                                                    formatLabel ?: EMPTY_VALUE,
                                                    Icons.Rounded.Info
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    stringResource(R.string.song_info_label_bit_depth),
                                                    bitDepth?.let { "$it-bit" } ?: EMPTY_VALUE,
                                                    Icons.Rounded.Info
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    stringResource(R.string.song_info_label_sample_rate),
                                                    sampleRate?.let {
                                                        String.format(
                                                            java.util.Locale.US,
                                                            "%.1f kHz",
                                                            it / 1000.0
                                                        )
                                                    } ?: EMPTY_VALUE,
                                                    Icons.Rounded.Info
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    stringResource(R.string.song_info_label_bitrate),
                                                    bitrate?.let { "${it / 1000} kbps" } ?: EMPTY_VALUE,
                                                    Icons.Rounded.Info
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    stringResource(R.string.song_info_label_channels),
                                                    channels?.let { channelCountLabel(it) } ?: EMPTY_VALUE,
                                                    Icons.Rounded.Info
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    stringResource(R.string.song_info_label_file_size),
                                                    fileSize?.let { formatFileSize(it) } ?: EMPTY_VALUE,
                                                    Icons.Rounded.AudioFile
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    stringResource(R.string.song_info_label_date_added),
                                                    if (song.dateAdded > 0L) {
                                                        formatTimestamp(song.dateAdded)
                                                    } else {
                                                        EMPTY_VALUE
                                                    },
                                                    Icons.Rounded.Schedule
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    stringResource(R.string.song_info_label_date_modified),
                                                    if (song.dateModified > 0L) {
                                                        formatTimestamp(song.dateModified)
                                                    } else {
                                                        EMPTY_VALUE
                                                    },
                                                    Icons.Rounded.Schedule
                                                )
                                            )
                                            add(
                                                SongInfoTile(
                                                    label = songLocationInfo.label,
                                                    value = songLocationInfo.value,
                                                    icon = if (songLocationInfo.isCloud) {
                                                        Icons.Rounded.Cloud
                                                    } else {
                                                        Icons.Rounded.AudioFile
                                                    },
                                                    wide = true
                                                )
                                            )
                                        }
                                        if (!isNeteaseSong) {
                                            InfoTileSection(
                                                title = stringResource(R.string.song_info_section_file),
                                                tiles = fileTiles
                                            )
                                        }

                                        Spacer(Modifier.height(80.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Tab Bar
                PrimaryTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(5.dp),
                    containerColor = Color.Transparent,
                    divider = {},
                    indicator = {}
                ) {
                    TabAnimation(
                        index = 0,
                        title = stringResource(R.string.song_info_tab_options),
                        selectedIndex = pagerState.currentPage,
                        // 未选中时透明，融入胶囊底（默认的 surface 比胶囊底色更深，会露出一块）
                        unselectedColor = Color.Transparent,
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(0)
                            }
                        },
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Menu,
                                contentDescription = stringResource(R.string.cd_options),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(R.string.song_info_tab_options_badge),
                                fontFamily = LocalAppFontFamily.current,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    TabAnimation(
                        index = 1,
                        title = stringResource(R.string.song_info_tab_details),
                        selectedIndex = pagerState.currentPage,
                        unselectedColor = Color.Transparent,
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(1)
                            }
                        },
                        transformOrigin = TransformOrigin(1f, 0.5f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = stringResource(R.string.cd_details_tab),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(R.string.song_info_tab_info_badge),
                                fontFamily = LocalAppFontFamily.current,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
    }

    EditSongSheet(
        visible = showEditSheet,
        song = song,
        onDismiss = { showEditSheet = false },
        onAutoComplete = {
            songInfoViewModel.autoCompleteMetadata(song) { success, error ->
                scope.launch {
                    if (success) {
                        android.widget.Toast.makeText(context, AppLocaleManager.getString(R.string.ui_metadata_completed_automatically), android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        android.widget.Toast.makeText(context, AppLocaleManager.getString(R.string.ui_could_not_complete_metadata, (error ?: AppLocaleManager.getString(R.string.ui_residue_error_unknown)).toString()), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        },
        onSave = { title, artist, album, albumArtist, composer, genre, lyrics, trackNumber, discNumber, replayGainTrackGainDb, replayGainAlbumGainDb, coverArt ->
            onEditSong(
                title,
                artist,
                album,
                albumArtist,
                composer,
                genre,
                lyrics,
                trackNumber,
                discNumber,
                replayGainTrackGainDb,
                replayGainAlbumGainDb,
                coverArt
            )
            showEditSheet = false
        },
    )

    val artistPickerSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    if (showArtistPicker && resolvedArtists.isNotEmpty()) {
        com.theveloper.pixelplay.presentation.components.player.PlayerArtistPickerBottomSheet(
            song = song,
            artists = resolvedArtists,
            sheetState = artistPickerSheetState,
            onDismiss = { showArtistPicker = false },
            onArtistClick = { artist ->
                showArtistPicker = false
                onNavigateToArtistById(artist.id)
            }
        )
    }

    if (showTonePickerDialog) {
        ToneTargetPickerDialog(
            onDismiss = { showTonePickerDialog = false },
            onTargetSelected = { target ->
                showTonePickerDialog = false
                toneConfirmationTarget = target
            }
        )
    }

    toneConfirmationTarget?.let { target ->
        ToneConfirmationDialog(
            song = song,
            target = target,
            onDismiss = { toneConfirmationTarget = null },
            onConfirm = {
                toneConfirmationTarget = null
                setCurrentSongAsTone(target)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToneTargetPickerDialog(
    onDismiss: () -> Unit,
    onTargetSelected: (ToneTarget) -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = AbsoluteSmoothCornerShape(
                cornerRadiusTR = 32.dp,
                smoothnessAsPercentBR = 60,
                cornerRadiusBR = 32.dp,
                smoothnessAsPercentTL = 60,
                cornerRadiusTL = 32.dp,
                smoothnessAsPercentBL = 60,
                cornerRadiusBL = 32.dp,
                smoothnessAsPercentTR = 60,
            ),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToneDialogIcon(target = null)
                    Text(
                        text = stringResource(R.string.song_info_tone_picker_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = stringResource(R.string.song_info_tone_picker_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Column(
                    modifier = Modifier.clip(RoundedCornerShape(22.dp)),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    ToneTarget.values().forEach { target ->
                        ToneTargetOption(
                            target = target,
                            onClick = { onTargetSelected(target) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToneTargetOption(
    target: ToneTarget,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape = RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
        leadingContent = {
            ToneDialogIcon(
                target = target,
                modifier = Modifier.size(42.dp),
                iconModifier = Modifier.size(22.dp),
            )
        },
        headlineContent = {
            Text(
                text = stringResource(target.titleResId),
                fontWeight = FontWeight.SemiBold,
            )
        },
        supportingContent = {
            Text(stringResource(target.subtitleResId))
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToneConfirmationDialog(
    song: Song,
    target: ToneTarget,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = AbsoluteSmoothCornerShape(
                cornerRadiusTR = 32.dp,
                smoothnessAsPercentBR = 60,
                cornerRadiusBR = 32.dp,
                smoothnessAsPercentTL = 60,
                cornerRadiusTL = 32.dp,
                smoothnessAsPercentBL = 60,
                cornerRadiusBL = 32.dp,
                smoothnessAsPercentTR = 60,
            ),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToneDialogIcon(target = target)
                    Text(
                        text = stringResource(R.string.song_info_tone_confirm_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.song_info_tone_confirm_body,
                        song.title,
                        stringResource(target.confirmLabelResId),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel))
                    }
                    FilledTonalButton(onClick = onConfirm) {
                        Text(stringResource(R.string.song_info_tone_confirm_action))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToneDialogIcon(
    target: ToneTarget?,
    modifier: Modifier = Modifier.size(56.dp),
    iconModifier: Modifier = Modifier.size(28.dp),
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        when (target) {
            ToneTarget.Ringtone -> Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                modifier = iconModifier,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            ToneTarget.Notification -> Icon(
                painter = painterResource(R.drawable.rounded_notifications_active_24),
                contentDescription = null,
                modifier = iconModifier,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            ToneTarget.Alarm -> Icon(
                painter = painterResource(R.drawable.rounded_alarm_24),
                contentDescription = null,
                modifier = iconModifier,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            null -> Icon(
                painter = painterResource(R.drawable.rounded_notifications_active_24),
                contentDescription = null,
                modifier = iconModifier,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun RingtoneActionButton(
    modifier: Modifier,
    showText: Boolean,
    compactText: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit,
) {
    val colors = ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

    if (showText) {
        FilledTonalButton(
            modifier = modifier,
            colors = colors,
            contentPadding = PaddingValues(horizontal = if (compactText) 12.dp else 18.dp),
            shape = CircleShape,
            onClick = onClick,
            interactionSource = interactionSource ?: remember { MutableInteractionSource() },
        ) {
            Icon(
                modifier = Modifier.size(if (compactText) 20.dp else 24.dp),
                painter = painterResource(R.drawable.rounded_notifications_active_24),
                contentDescription = stringResource(R.string.cd_choose_song_tone),
            )
            Spacer(Modifier.width(if (compactText) 6.dp else 8.dp))
            Text(
                text = stringResource(
                    if (compactText) R.string.song_info_set_as_short else R.string.song_info_choose_tone
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        FilledTonalIconButton(
            modifier = modifier,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            shape = CircleShape,
            onClick = onClick,
            interactionSource = interactionSource ?: remember { MutableInteractionSource() },
        ) {
            Icon(
                modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize),
                painter = painterResource(R.drawable.rounded_notifications_active_24),
                contentDescription = stringResource(R.string.cd_choose_song_tone),
            )
        }
    }
}

private val ToneTarget.titleResId: Int
    get() = when (this) {
        ToneTarget.Ringtone -> R.string.song_info_tone_ringtone_title
        ToneTarget.Notification -> R.string.song_info_tone_notification_title
        ToneTarget.Alarm -> R.string.song_info_tone_alarm_title
    }

private val ToneTarget.subtitleResId: Int
    get() = when (this) {
        ToneTarget.Ringtone -> R.string.song_info_tone_ringtone_subtitle
        ToneTarget.Notification -> R.string.song_info_tone_notification_subtitle
        ToneTarget.Alarm -> R.string.song_info_tone_alarm_subtitle
    }

private val ToneTarget.confirmLabelResId: Int
    get() = when (this) {
        ToneTarget.Ringtone -> R.string.song_info_tone_ringtone_label
        ToneTarget.Notification -> R.string.song_info_tone_notification_label
        ToneTarget.Alarm -> R.string.song_info_tone_alarm_label
    }

@Composable
private fun SongInfoSegmentedListItem(
    headline: String,
    supporting: String,
    icon: ImageVector,
    iconDescription: String,
    shape: Shape,
    onClick: (() -> Unit)? = null,
) {
    val modifier = Modifier
        .fillMaxWidth()
        .clip(shape)
        .let { baseModifier ->
            if (onClick != null) {
                baseModifier.clickable(onClick = onClick)
            } else {
                baseModifier
            }
        }

    Surface(
        modifier = modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { Text(headline) },
            supportingContent = { Text(supporting) },
            leadingContent = {
                Icon(
                    imageVector = icon,
                    contentDescription = iconDescription,
                )
            }
        )
    }
}

/**
 * 歌曲信息瓦片（对齐 Rhythm 的 InfoGridItem：label + value + icon + isWide）。
 */
private data class SongInfoTile(
    val label: String,
    val value: String,
    val icon: ImageVector,
    /** 占满整行（专辑 / 艺术家 / 路径这类长文本） */
    val wide: Boolean = false
)

/**
 * 分组：标题 + 2 列瓦片。
 * 父级是 verticalScroll，因此这里用普通布局而非 LazyVerticalGrid（避免嵌套滚动崩溃）。
 */
@Composable
private fun InfoTileSection(
    title: String,
    tiles: List<SongInfoTile>
) {
    val visible = tiles.filter {
        it.value.isNotBlank() && !it.value.equals("Unknown", ignoreCase = true)
    }
    if (visible.isEmpty()) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontFamily = LocalAppFontFamily.current,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        var index = 0
        while (index < visible.size) {
            val first = visible[index]
            if (first.wide || index == visible.lastIndex) {
                SongInfoTileItem(tile = first, modifier = Modifier.fillMaxWidth())
                index += 1
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SongInfoTileItem(tile = first, modifier = Modifier.weight(1f))
                    SongInfoTileItem(tile = visible[index + 1], modifier = Modifier.weight(1f))
                }
                index += 2
            }
        }
    }
}

/**
 * 网易云歌曲扩展信息区块（P0/P1）：
 * 基础信息（别名 / 译名 / 发行日期 / 热度 / 评论 / 最高音质 / 版权）
 * → 专辑信息 → 歌手信息 → 歌曲百科 → 相似歌曲。
 * 任一区块字段缺失自动隐藏，不影响本地歌曲的既有信息展示。
 */
@Composable
private fun NeteaseSongExtraSections(
    extra: com.theveloper.pixelplay.data.netease.info.NeteaseSongExtra,
    onAlbumClick: () -> Unit,
    onArtistClick: () -> Unit,
    onSimilarClick: (com.theveloper.pixelplay.data.netease.info.NeteaseSimilarSong) -> Unit,
) {
    val dateFormat = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()) }
    fun dateText(ms: Long): String = dateFormat.format(java.util.Date(ms))

    // ── 基础信息 ──
    val infoTiles = buildList {
        if (extra.alias.isNotEmpty()) {
            add(
                SongInfoTile(
                    label = stringResource(R.string.song_info_label_alias),
                    value = extra.alias.joinToString(" / "),
                    icon = Icons.Rounded.Label,
                    wide = true
                )
            )
        }
        if (extra.transNames.isNotEmpty()) {
            add(
                SongInfoTile(
                    label = stringResource(R.string.song_info_label_alias_translation),
                    value = extra.transNames.joinToString(" / "),
                    icon = Icons.Rounded.Translate,
                    wide = true
                )
            )
        }
        extra.publishTimeMs?.let {
            add(
                SongInfoTile(
                    label = stringResource(R.string.song_info_label_release_date),
                    value = dateText(it),
                    icon = Icons.Rounded.CalendarMonth
                )
            )
        }
        extra.popularity?.let {
            add(
                SongInfoTile(
                    label = stringResource(R.string.song_info_label_popularity),
                    value = "$it%",
                    icon = Icons.Rounded.TrendingUp
                )
            )
        }
        extra.commentCount?.let {
            add(
                SongInfoTile(
                    label = stringResource(R.string.song_info_label_comments),
                    value = it.toString(),
                    icon = Icons.Rounded.ChatBubbleOutline
                )
            )
        }
        extra.maxQuality?.let {
            add(
                SongInfoTile(
                    label = stringResource(R.string.song_info_label_quality_max),
                    value = it.uppercase(java.util.Locale.getDefault()),
                    icon = Icons.Rounded.GraphicEq
                )
            )
        }
        add(
            SongInfoTile(
                label = stringResource(R.string.song_info_label_copyright),
                value = stringResource(
                    if (extra.playable) R.string.song_info_playable_yes else R.string.song_info_playable_no
                ),
                icon = if (extra.playable) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                wide = true
            )
        )
    }
    InfoTileSection(title = stringResource(R.string.song_info_section_netease), tiles = infoTiles)

    // ── 专辑信息 ──
    extra.album?.let { album ->
        val albumTiles = buildList {
            add(
                SongInfoTile(
                    label = stringResource(R.string.song_field_album),
                    value = album.name,
                    icon = Icons.Rounded.Album,
                    wide = true
                )
            )
            album.company?.let {
                add(
                    SongInfoTile(
                        label = stringResource(R.string.song_info_label_company),
                        value = it,
                        icon = Icons.Rounded.Business,
                        wide = true
                    )
                )
            }
            album.publishTimeMs?.let {
                add(
                    SongInfoTile(
                        label = stringResource(R.string.song_info_label_release_date),
                        value = dateText(it),
                        icon = Icons.Rounded.CalendarMonth
                    )
                )
            }
            album.trackCount?.let {
                add(
                    SongInfoTile(
                        label = stringResource(R.string.song_info_label_track_count),
                        value = it.toString(),
                        icon = Icons.Rounded.MusicNote
                    )
                )
            }
        }
        if (albumTiles.isNotEmpty()) {
            InfoTileSection(title = stringResource(R.string.song_info_section_album_extra), tiles = albumTiles)
            NeteaseActionRow(
                icon = Icons.Rounded.Album,
                text = stringResource(R.string.song_info_action_view_album),
                onClick = onAlbumClick
            )
        }
    }

    // ── 歌手信息 ──
    extra.artist?.let { artist ->
        val artistTiles = buildList {
            add(
                SongInfoTile(
                    label = stringResource(R.string.song_field_artist),
                    value = artist.name,
                    icon = Icons.Rounded.Person,
                    wide = true
                )
            )
            artist.fansCount?.let {
                add(
                    SongInfoTile(
                        label = stringResource(R.string.song_info_label_fans),
                        value = it.toString(),
                        icon = Icons.Rounded.Person
                    )
                )
            }
        }
        InfoTileSection(title = stringResource(R.string.song_info_section_artist_extra), tiles = artistTiles)
        artist.bio?.takeIf { it.isNotBlank() }?.let { bio ->
            Text(
                text = bio.take(400),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = LocalAppFontFamily.current,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        NeteaseActionRow(
            icon = Icons.Rounded.Person,
            text = stringResource(R.string.song_info_action_view_artist),
            onClick = onArtistClick
        )
    }

    // ── 歌曲百科 ──
    extra.wikiSummary?.takeIf { it.isNotBlank() }?.let { wiki ->
        var expanded by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.song_info_section_wiki),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = LocalAppFontFamily.current,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = wiki,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = LocalAppFontFamily.current,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            )
        }
    }

    // ── 相似歌曲 ──
    if (extra.similarSongs.isNotEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.song_info_section_similar),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = LocalAppFontFamily.current,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            extra.similarSongs.forEachIndexed { index, similar ->
                NeteaseSimilarSongRow(
                    index = index + 1,
                    song = similar,
                    onClick = { onSimilarClick(similar) }
                )
            }
        }
    }
}

@Composable
private fun NeteaseActionRow(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = LocalAppFontFamily.current,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun NeteaseSimilarSongRow(
    index: Int,
    song: com.theveloper.pixelplay.data.netease.info.NeteaseSimilarSong,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = index.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = LocalAppFontFamily.current,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = LocalAppFontFamily.current,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = listOfNotNull(
                    song.artist.takeIf { it.isNotBlank() },
                    song.albumName?.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = LocalAppFontFamily.current,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SongInfoTileItem(
    tile: SongInfoTile,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = ShapeCache.smooth14,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tile.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = tile.value,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = LocalAppFontFamily.current,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.size(6.dp))
            Icon(
                imageVector = tile.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** 声道数 → 可读文案 */
private fun channelCountLabel(count: Int): String = when (count) {
    1 -> "Mono"
    2 -> "Stereo"
    6 -> "5.1"
    8 -> "7.1"
    else -> "$count ch"
}

/** 文件大小格式化 */
private fun formatFileSize(bytes: Long): String {
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(java.util.Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(java.util.Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(java.util.Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

/** 时间戳（秒或毫秒）→ yyyy-MM-dd */
private fun formatTimestamp(raw: Long): String {
    if (raw <= 0L) return ""
    val millis = if (raw < 100_000_000_000L) raw * 1000L else raw
    return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        .format(java.util.Date(millis))
}

@Composable
private fun Row1Actions(
    isFavorite: Boolean,
    onPlaySong: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShareClick: () -> Unit,
    playButtonShape: Shape,
    evenCornerRadiusElems: androidx.compose.ui.unit.Dp
) {
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var clickPending by remember { mutableStateOf(false) }

    val playInteractionSource = remember { MutableInteractionSource() }
    val isPlayPressed by playInteractionSource.collectIsPressedAsState()
    var playVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPlayPressed) {
        if (isPlayPressed) {
            playVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            playVisualPressed = false
        }
    }

    val favoriteInteractionSource = remember { MutableInteractionSource() }
    val isFavoritePressed by favoriteInteractionSource.collectIsPressedAsState()
    var favoriteVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isFavoritePressed) {
        if (isFavoritePressed) {
            favoriteVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            favoriteVisualPressed = false
        }
    }

    val shareInteractionSource = remember { MutableInteractionSource() }
    val isSharePressed by shareInteractionSource.collectIsPressedAsState()
    var shareVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isSharePressed) {
        if (isSharePressed) {
            shareVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            shareVisualPressed = false
        }
    }

    val pressSpec = spring<Float>(
        dampingRatio = 0.8f,
        stiffness = 300f
    )

    val pressFractionPlay by animateFloatAsState(
        targetValue = if (playVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "PlayPressFraction"
    )
    val pressFractionFavorite by animateFloatAsState(
        targetValue = if (favoriteVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "FavoritePressFraction"
    )
    val pressFractionShare by animateFloatAsState(
        targetValue = if (shareVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "SharePressFraction"
    )

    val weightPlay = (0.5f + 0.08f * pressFractionPlay - 0.05f * pressFractionFavorite - 0.05f * pressFractionShare).coerceAtLeast(0.1f)
    val weightFavorite = (0.25f + 0.08f * pressFractionFavorite - 0.04f * pressFractionPlay - 0.03f * pressFractionShare).coerceAtLeast(0.05f)
    val weightShare = (0.25f + 0.08f * pressFractionShare - 0.04f * pressFractionPlay - 0.03f * pressFractionFavorite).coerceAtLeast(0.05f)

    // Local favorite button animations
    val favoriteButtonCornerRadius by animateDpAsState(
        targetValue = if (isFavorite) evenCornerRadiusElems else 60.dp,
        animationSpec = tween(durationMillis = 300), label = "FavoriteCornerAnimation"
    )
    val favoriteButtonContainerColor by animateColorAsState(
        targetValue = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        animationSpec = tween(durationMillis = 300), label = "FavoriteContainerColorAnimation"
    )
    val favoriteButtonContentColor by animateColorAsState(
        targetValue = if (isFavorite) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 300), label = "FavoriteContentColorAnimation"
    )

    val favoriteButtonShape = remember(favoriteButtonCornerRadius) {
        AbsoluteSmoothCornerShape(
            cornerRadiusTR = favoriteButtonCornerRadius, smoothnessAsPercentBR = 60, cornerRadiusBR = favoriteButtonCornerRadius,
            smoothnessAsPercentTL = 60, cornerRadiusTL = favoriteButtonCornerRadius, smoothnessAsPercentBL = 60,
            cornerRadiusBL = favoriteButtonCornerRadius, smoothnessAsPercentTR = 60
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FilledTonalButton(
            modifier = Modifier
                .weight(weightPlay)
                .heightIn(min = 80.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            contentPadding = PaddingValues(horizontal = 10.dp),
            shape = playButtonShape,
            interactionSource = playInteractionSource,
            onClick = {
                if (clickPending) return@FilledTonalButton
                clickPending = true
                playVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row1Actions: Play clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    playVisualPressed = false
                    clickPending = false
                    onPlaySong()
                }
            }
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.cd_play_song_action),
            )
            Spacer(Modifier.width(6.dp))
            TightWrapText(
                text = stringResource(R.string.play_playback),
                modifier = Modifier.padding(end = 4.dp),
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                lineHeight = 22.sp,
                style = MaterialTheme.typography.titleLarge
            )
        }

        FilledIconButton(
            modifier = Modifier
                .weight(weightFavorite)
                .fillMaxHeight(),
            onClick = {
                if (clickPending) return@FilledIconButton
                clickPending = true
                favoriteVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row1Actions: Favorite clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    favoriteVisualPressed = false
                    clickPending = false
                    onToggleFavorite()
                }
            },
            shape = favoriteButtonShape,
            interactionSource = favoriteInteractionSource,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = favoriteButtonContainerColor,
                contentColor = favoriteButtonContentColor
            )
        ) {
            Icon(
                modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize),
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = stringResource(
                    if (isFavorite) R.string.cd_remove_from_favorites else R.string.cd_add_to_favorites
                )
            )
        }

        FilledTonalIconButton(
            modifier = Modifier
                .weight(weightShare)
                .fillMaxHeight(),
            onClick = {
                if (clickPending) return@FilledTonalIconButton
                clickPending = true
                shareVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row1Actions: Share clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    shareVisualPressed = false
                    clickPending = false
                    onShareClick()
                }
            },
            shape = CircleShape,
            interactionSource = shareInteractionSource
        ) {
            Icon(
                modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize),
                imageVector = Icons.Rounded.Share,
                contentDescription = stringResource(R.string.cd_share_song_file)
            )
        }
    }
}

@Composable
private fun Row2Actions(
    onAddToQueue: () -> Unit,
    onAddNextToQueue: () -> Unit
) {
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var clickPending by remember { mutableStateOf(false) }

    val queueInteractionSource = remember { MutableInteractionSource() }
    val isQueuePressed by queueInteractionSource.collectIsPressedAsState()
    var queueVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isQueuePressed) {
        if (isQueuePressed) {
            queueVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            queueVisualPressed = false
        }
    }

    val nextInteractionSource = remember { MutableInteractionSource() }
    val isNextPressed by nextInteractionSource.collectIsPressedAsState()
    var nextVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isNextPressed) {
        if (isNextPressed) {
            nextVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            nextVisualPressed = false
        }
    }

    val pressSpec = spring<Float>(
        dampingRatio = 0.8f,
        stiffness = 300f
    )

    val pressFractionQueue by animateFloatAsState(
        targetValue = if (queueVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "QueuePressFraction"
    )
    val pressFractionNext by animateFloatAsState(
        targetValue = if (nextVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "NextPressFraction"
    )

    val weightQueue = (0.6f + 0.08f * pressFractionQueue - 0.08f * pressFractionNext).coerceAtLeast(0.1f)
    val weightNext = (0.4f + 0.08f * pressFractionNext - 0.08f * pressFractionQueue).coerceAtLeast(0.1f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FilledTonalButton(
            modifier = Modifier
                .weight(weightQueue)
                .heightIn(min = 66.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            ),
            contentPadding = PaddingValues(horizontal = 10.dp),
            shape = CircleShape,
            interactionSource = queueInteractionSource,
            onClick = {
                if (clickPending) return@FilledTonalButton
                clickPending = true
                queueVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row2Actions: AddToQueue clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    queueVisualPressed = false
                    clickPending = false
                    onAddToQueue()
                }
            }
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = stringResource(R.string.cd_add_to_queue),
            )
            Spacer(Modifier.width(6.dp))
            TightWrapText(
                text = stringResource(R.string.action_add_to_queue),
                modifier = Modifier.padding(end = 4.dp),
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                lineHeight = 20.sp
            )
        }

        FilledTonalButton(
            modifier = Modifier
                .weight(weightNext)
                .heightIn(min = 66.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary
            ),
            contentPadding = PaddingValues(horizontal = 10.dp),
            shape = CircleShape,
            interactionSource = nextInteractionSource,
            onClick = {
                if (clickPending) return@FilledTonalButton
                clickPending = true
                nextVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row2Actions: AddNextToQueue clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    nextVisualPressed = false
                    clickPending = false
                    onAddNextToQueue()
                }
            }
        ) {
            Icon(
                Icons.AutoMirrored.Filled.QueueMusic,
                contentDescription = stringResource(R.string.cd_play_next_in_queue)
            )
            Spacer(Modifier.width(6.dp))
            TightWrapText(
                text = stringResource(R.string.action_queue_next),
                modifier = Modifier.padding(end = 4.dp),
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
private fun Row3Actions(
    onAddToPlaylist: () -> Unit,
    onDelete: () -> Unit
) {
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var clickPending by remember { mutableStateOf(false) }

    val playlistInteractionSource = remember { MutableInteractionSource() }
    val isPlaylistPressed by playlistInteractionSource.collectIsPressedAsState()
    var playlistVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPlaylistPressed) {
        if (isPlaylistPressed) {
            playlistVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            playlistVisualPressed = false
        }
    }

    val deleteInteractionSource = remember { MutableInteractionSource() }
    val isDeletePressed by deleteInteractionSource.collectIsPressedAsState()
    var deleteVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isDeletePressed) {
        if (isDeletePressed) {
            deleteVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            deleteVisualPressed = false
        }
    }

    val pressSpec = spring<Float>(
        dampingRatio = 0.8f,
        stiffness = 300f
    )

    val pressFractionPlaylist by animateFloatAsState(
        targetValue = if (playlistVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "PlaylistPressFraction"
    )
    val pressFractionDelete by animateFloatAsState(
        targetValue = if (deleteVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "DeletePressFraction"
    )

    val weightPlaylist = (0.5f + 0.08f * pressFractionPlaylist - 0.08f * pressFractionDelete).coerceAtLeast(0.1f)
    val weightDelete = (0.5f + 0.08f * pressFractionDelete - 0.08f * pressFractionPlaylist).coerceAtLeast(0.1f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FilledTonalButton(
            modifier = Modifier
                .weight(weightPlaylist)
                .heightIn(min = 66.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ),
            contentPadding = PaddingValues(horizontal = 10.dp),
            shape = CircleShape,
            interactionSource = playlistInteractionSource,
            onClick = {
                if (clickPending) return@FilledTonalButton
                clickPending = true
                playlistVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row3Actions: AddToPlaylist clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    playlistVisualPressed = false
                    clickPending = false
                    onAddToPlaylist()
                }
            }
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = stringResource(R.string.cd_add_to_playlist)
            )
            Spacer(Modifier.width(6.dp))
            TightWrapText(
                text = stringResource(R.string.shortcut_playlist_short),
                modifier = Modifier.padding(end = 4.dp),
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                lineHeight = 20.sp
            )
        }

        FilledTonalButton(
            modifier = Modifier
                .weight(weightDelete)
                .heightIn(min = 66.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            ),
            contentPadding = PaddingValues(horizontal = 10.dp),
            shape = CircleShape,
            interactionSource = deleteInteractionSource,
            onClick = {
                if (clickPending) return@FilledTonalButton
                clickPending = true
                deleteVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row3Actions: Delete clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    deleteVisualPressed = false
                    clickPending = false
                    onDelete()
                }
            }
        ) {
            Icon(
                Icons.Default.DeleteForever,
                contentDescription = stringResource(R.string.delete_action)
            )
            Spacer(Modifier.width(6.dp))
            TightWrapText(
                text = stringResource(R.string.delete_action),
                modifier = Modifier.padding(end = 4.dp),
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
private fun DownloadActionRow(
    downloadInfo: com.theveloper.pixelplay.data.service.http.MusicDownloadService.DownloadInfo?,
    onClick: () -> Unit,
    onPauseToggle: () -> Unit,
) {
    val isActive = downloadInfo?.isActive == true
    val isPaused = downloadInfo?.isPaused == true
    val label = when {
        isActive -> stringResource(
            R.string.song_info_downloading_progress,
            downloadInfo.progress.toInt().coerceIn(0, 100)
        )
        isPaused -> stringResource(R.string.song_info_download_paused)
        downloadInfo?.isComplete == true -> stringResource(R.string.song_info_downloaded)
        downloadInfo?.isFailed == true -> stringResource(R.string.song_info_download_failed)
        else -> stringResource(R.string.song_info_download)
    }
    FilledTonalButton(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        contentPadding = PaddingValues(horizontal = 10.dp),
        shape = CircleShape,
        // 已完成没有可点的动作；进行中可暂停、已暂停可继续、失败可重试
        enabled = downloadInfo?.isComplete != true,
        onClick = if (isActive || isPaused) onPauseToggle else onClick
    ) {
        when {
            isActive -> CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 3.dp,
                progress = { (downloadInfo.progress / 100f).coerceIn(0f, 1f) }
            )
            isPaused -> Icon(
                modifier = Modifier.size(24.dp),
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.song_info_download_paused)
            )
            else -> Icon(
                modifier = Modifier.size(24.dp),
                imageVector = Icons.Rounded.Download,
                contentDescription = stringResource(R.string.song_info_download)
            )
        }
        Spacer(Modifier.width(8.dp))
        TightWrapText(
            text = label,
            modifier = Modifier.padding(end = 4.dp),
            overflow = TextOverflow.Ellipsis,
            maxLines = 2,
            lineHeight = 20.sp
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Row4Actions(
    isPixelPlayWatchAvailable: Boolean,
    isSendingToWatch: Boolean,
    shouldOfferWatchTransfer: Boolean,
    shouldShowWatchTransferLoading: Boolean,
    currentSongTransferPercent: Int,
    currentSongTransferStatus: String?,
    currentSongTransferTotalBytes: Long,
    onRingtoneClick: () -> Unit,
    onSendToWatchClick: () -> Unit,
) {
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var clickPending by remember { mutableStateOf(false) }

    val ringtoneInteractionSource = remember { MutableInteractionSource() }
    val isRingtonePressed by ringtoneInteractionSource.collectIsPressedAsState()
    var ringtoneVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isRingtonePressed) {
        if (isRingtonePressed) {
            ringtoneVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            ringtoneVisualPressed = false
        }
    }

    val watchInteractionSource = remember { MutableInteractionSource() }
    val isWatchPressed by watchInteractionSource.collectIsPressedAsState()
    var watchVisualPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isWatchPressed) {
        if (isWatchPressed) {
            watchVisualPressed = true
        } else {
            kotlinx.coroutines.delay(180)
            watchVisualPressed = false
        }
    }

    val pressSpec = spring<Float>(
        dampingRatio = 0.8f,
        stiffness = 300f
    )

    val pressFractionRingtone by animateFloatAsState(
        targetValue = if (ringtoneVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "RingtonePressFraction"
    )
    val pressFractionWatch by animateFloatAsState(
        targetValue = if (watchVisualPressed) 1f else 0f,
        animationSpec = pressSpec,
        label = "WatchPressFraction"
    )

    val weightRingtone = (0.38f + 0.08f * pressFractionRingtone - 0.08f * pressFractionWatch).coerceAtLeast(0.1f)
    val weightWatch = (0.62f + 0.08f * pressFractionWatch - 0.08f * pressFractionRingtone).coerceAtLeast(0.1f)

    val sendToWatchContainerColor by animateColorAsState(
        targetValue = if (isSendingToWatch) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        animationSpec = tween(durationMillis = 250),
        label = "SendToWatchContainerColorAnimation"
    )
    val sendToWatchContentColor by animateColorAsState(
        targetValue = if (isSendingToWatch) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
        animationSpec = tween(durationMillis = 250),
        label = "SendToWatchContentColorAnimation"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RingtoneActionButton(
            modifier = Modifier
                .weight(weightRingtone)
                .fillMaxHeight(),
            showText = true,
            compactText = true,
            interactionSource = ringtoneInteractionSource,
            onClick = {
                if (clickPending) return@RingtoneActionButton
                clickPending = true
                ringtoneVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row4Actions: Ringtone clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    ringtoneVisualPressed = false
                    clickPending = false
                    onRingtoneClick()
                }
            },
        )

        FilledTonalButton(
            modifier = Modifier
                .weight(weightWatch)
                .fillMaxHeight(),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (isPixelPlayWatchAvailable) {
                    sendToWatchContainerColor
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (isPixelPlayWatchAvailable) {
                    sendToWatchContentColor
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            shape = CircleShape,
            enabled = shouldOfferWatchTransfer && !isSendingToWatch,
            interactionSource = watchInteractionSource,
            onClick = {
                if (clickPending) return@FilledTonalButton
                clickPending = true
                watchVisualPressed = true
                android.util.Log.d("XiangsuPlayerDebug", "Row4Actions: SendToWatch clicked")
                coroutineScope.launch {
                    kotlinx.coroutines.delay(180)
                    watchVisualPressed = false
                    clickPending = false
                    onSendToWatchClick()
                }
            }
        ) {
            if (shouldShowWatchTransferLoading) {
                LoadingIndicator(modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.song_info_checking_watch),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (isSendingToWatch) {
                LoadingIndicator(modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when {
                        currentSongTransferStatus == com.theveloper.pixelplay.shared.WearTransferProgress.STATUS_TRANSFERRING && currentSongTransferTotalBytes > 0L ->
                            stringResource(
                                R.string.song_info_transferring_percent,
                                currentSongTransferPercent
                            )
                        currentSongTransferStatus == com.theveloper.pixelplay.shared.WearTransferProgress.STATUS_TRANSFERRING ->
                            stringResource(R.string.song_info_transferring_to_watch)
                        else ->
                            stringResource(R.string.song_info_transfer_in_progress)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.rounded_watch_arrow_down_24),
                    contentDescription = stringResource(
                        if (isPixelPlayWatchAvailable) {
                            R.string.cd_send_song_to_watch
                        } else {
                            R.string.cd_watch_unavailable
                        }
                    )
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (isPixelPlayWatchAvailable) {
                            R.string.song_info_send_to_watch
                        } else {
                            R.string.song_info_watch_unavailable
                        }
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

