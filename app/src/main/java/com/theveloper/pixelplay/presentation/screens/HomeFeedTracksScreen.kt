package com.theveloper.pixelplay.presentation.screens

import com.theveloper.pixelplay.presentation.navigation.navigateSafely

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import com.theveloper.pixelplay.MainActivity
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.netease.HomeFeedTrack
import com.theveloper.pixelplay.data.netease.toHomeFeedTrack
import com.theveloper.pixelplay.presentation.components.MiniPlayerHeight
import com.theveloper.pixelplay.presentation.components.SongInfoBottomSheet
import com.theveloper.pixelplay.presentation.components.TrackCollectionHeader
import com.theveloper.pixelplay.presentation.components.startOfTodayMillis
import com.theveloper.pixelplay.presentation.components.subcomps.EnhancedSongListItem
import com.theveloper.pixelplay.presentation.components.subcomps.TightWrapText
import com.theveloper.pixelplay.presentation.navigation.Screen
import com.theveloper.pixelplay.presentation.viewmodel.DailyRecommendUiState
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 首页在线推荐卡片（为你推荐 / 今日云村热播 / 今日热门）的「查看全部」页。
 *
 * 与播放器里已有的歌单页（每日推荐、每日合集）保持同一套结构与交互：
 * 大封面头部 + 「播放 / 随机播放」按钮 + 歌曲列表，点击歌曲从该位置开始播放。
 * 每日推荐卡片直接复用已有的 [DailyRecommendScreen]，不再单独造一套界面。
 */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeFeedTracksScreen(
    section: String,
    playerViewModel: PlayerViewModel,
    navController: NavController,
) {
    val dailyRecommendState by playerViewModel.dailyRecommendState.collectAsStateWithLifecycle()
    val homeFeedSections by playerViewModel.homeFeedSections.collectAsStateWithLifecycle()

    val isDaily = section == Screen.HomeFeedSection.DAILY_RECOMMEND
    val titleRes = when (section) {
        Screen.HomeFeedSection.DAILY_RECOMMEND -> R.string.home_card_daily_recommend
        Screen.HomeFeedSection.FOR_YOU -> R.string.home_card_for_you
        Screen.HomeFeedSection.TODAY_TRENDING -> R.string.home_card_today_trending
        else -> R.string.home_card_today_hot
    }
    val title = stringResource(titleRes)

    // 播放链路会过滤掉不可播放的条目，展示列表保持同样的顺序，避免点击位置错位。
    val tracks: List<HomeFeedTrack> = remember(section, dailyRecommendState, homeFeedSections) {
        val raw = when (section) {
            Screen.HomeFeedSection.DAILY_RECOMMEND -> (dailyRecommendState as? DailyRecommendUiState.Ready)
                ?.songs
                ?.map { it.toHomeFeedTrack(addedAtMs = startOfTodayMillis()) }
                .orEmpty()

            Screen.HomeFeedSection.FOR_YOU -> homeFeedSections?.forYou.orEmpty()
            Screen.HomeFeedSection.TODAY_TRENDING -> homeFeedSections?.todayTrending.orEmpty()
            else -> homeFeedSections?.todayHot.orEmpty()
        }
        if (isDaily) raw else raw.filter { it.isPlayable }
    }

    val displaySongs: List<Song> = remember(tracks) { tracks.map { it.toDisplaySong() } }

    val currentSongId by remember {
        playerViewModel.stablePlayerState.map { it.currentSong?.id }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    val isPlaying by remember {
        playerViewModel.stablePlayerState.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val isShuffleEnabled by remember {
        playerViewModel.stablePlayerState.map { it.isShuffleEnabled }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val stablePlayerState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
    val favoriteSongIds by playerViewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val selectedSongForInfo by playerViewModel.selectedSongForInfo.collectAsStateWithLifecycle()

    val lazyListState = rememberLazyListState()
    var showSongInfoSheet by remember { mutableStateOf(false) }

    val playAt: (Int) -> Unit = { index ->
        when {
            displaySongs.isEmpty() -> Unit
            isDaily -> playerViewModel.playDailyRecommend(startIndex = index.coerceIn(0, displaySongs.lastIndex))
            else -> playerViewModel.playHomeFeedTracks(
                tracks = tracks,
                startIndex = index.coerceIn(0, displaySongs.lastIndex),
                queueName = title,
            )
        }
    }
    val playAll: () -> Unit = {
        if (displaySongs.isNotEmpty()) {
            if (isDaily) playerViewModel.playDailyRecommend(startIndex = 0)
            else playerViewModel.playHomeFeedTracks(tracks = tracks, startIndex = 0, queueName = title)
            if (isShuffleEnabled) playerViewModel.toggleShuffle()
        }
    }
    val shuffleAll: () -> Unit = {
        if (displaySongs.isNotEmpty()) {
            if (isDaily) playerViewModel.playDailyRecommend(startIndex = 0, shuffled = true)
            else playerViewModel.playHomeFeedTracks(tracks = tracks, startIndex = 0, queueName = title, shuffled = true)
        }
    }

    if (showSongInfoSheet && selectedSongForInfo != null) {
        val song = selectedSongForInfo!!
        val songIndex = displaySongs.indexOf(song).coerceAtLeast(0)
        SongInfoBottomSheet(
            song = song,
            isFavorite = favoriteSongIds.contains(song.id),
            onToggleFavorite = { playerViewModel.toggleFavoriteSpecificSong(song) },
            onDismiss = { showSongInfoSheet = false },
            onPlaySong = { playAt(songIndex) },
            onAddToQueue = { playerViewModel.addSongToQueue(song) },
            onAddNextToQueue = { playerViewModel.addSongNextToQueue(song) },
            onAddToPlayList = { /* 播放列表页提供，此处占位 */ },
            onDeleteFromDevice = playerViewModel::deleteFromDevice,
            onNavigateToAlbum = {
                playerViewModel.triggerAlbumNavigationFromPlayer(song)
                showSongInfoSheet = false
            },
            onNavigateToArtist = {
                navController.navigateSafely(Screen.ArtistDetail.createRoute(song.artistId))
                showSongInfoSheet = false
            },
            onNavigateToArtistById = { artistId ->
                navController.navigateSafely(Screen.ArtistDetail.createRoute(artistId))
                showSongInfoSheet = false
            },
            onOpenNeteaseArtistHomepage = {
                playerViewModel.fetchNeteaseArtistId(song.neteaseId ?: 0L) { artistId ->
                    artistId?.let {
                        navController.navigateSafely(Screen.ArtistHomepage.createRoute(it))
                    }
                }
                showSongInfoSheet = false
            },
            onNavigateToGenre = {
                song.genre?.let {
                    navController.navigateSafely(Screen.GenreDetail.createRoute(java.net.URLEncoder.encode(it, "UTF-8")))
                }
                showSongInfoSheet = false
            },
            onEditSong = { newTitle, newArtist, newAlbum, newAlbumArtist, newComposer, newGenre, newLyrics, newTrackNumber, newDiscNumber, replayGainTrackGainDb, replayGainAlbumGainDb, coverArtUpdate ->
                playerViewModel.editSongMetadata(
                    song, newTitle, newArtist, newAlbum, newAlbumArtist, newComposer, newGenre,
                    newLyrics, newTrackNumber, newDiscNumber, replayGainTrackGainDb, replayGainAlbumGainDb, coverArtUpdate
                )
            },
            generateAiMetadata = { fields ->
                playerViewModel.generateAiMetadata(song, fields)
            },
            removeFromListTrigger = { /* 在线推荐不支持移除 */ },
            isGeneratingMetadata = false,
            aiMetadataSuccess = false,
            aiError = null,
            onRetryMetadata = { }
        )
    }

    val surfaceContainer = MaterialTheme.colorScheme.surface
    val headerColor = MaterialTheme.colorScheme.primary
    val backgroundBrush = remember(surfaceContainer, headerColor) {
        Brush.verticalGradient(
            colors = listOf(
                headerColor.copy(alpha = 0.22f),
                surfaceContainer.copy(alpha = 0.5f),
                surfaceContainer
            ),
            endY = 1200f
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(MainActivity.LocalHazeState.current)
            .background(backgroundBrush)
    ) {
        if (displaySongs.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                ContainedLoadingIndicator()
            }
        } else {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    bottom = MiniPlayerHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item(key = "collection_header") {
                    TrackCollectionHeader(
                        title = title,
                        songs = displaySongs,
                        scrollState = lazyListState,
                    )
                }

                item(key = "play_shuffle_buttons") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(76.dp)
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = playAll,
                            modifier = Modifier
                                .weight(1f)
                                .height(76.dp),
                            enabled = displaySongs.isNotEmpty(),
                            shape = RoundedCornerShape(
                                topStart = 60.dp,
                                topEnd = 14.dp,
                                bottomStart = 60.dp,
                                bottomEnd = 14.dp
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.action_play_all),
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            TightWrapText(
                                text = stringResource(R.string.presentation_batch_b_play_it),
                                modifier = Modifier.padding(end = 4.dp),
                                overflow = TextOverflow.Ellipsis,
                                maxLines = 2,
                                lineHeight = 20.sp
                            )
                        }
                        FilledTonalButton(
                            onClick = shuffleAll,
                            modifier = Modifier
                                .weight(1f)
                                .height(76.dp),
                            enabled = displaySongs.isNotEmpty(),
                            shape = RoundedCornerShape(
                                topStart = 14.dp,
                                topEnd = 60.dp,
                                bottomStart = 14.dp,
                                bottomEnd = 60.dp
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                contentDescription = stringResource(R.string.shortcut_shuffle_short),
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            TightWrapText(
                                text = stringResource(R.string.shortcut_shuffle_short),
                                modifier = Modifier.padding(end = 4.dp),
                                overflow = TextOverflow.Ellipsis,
                                maxLines = 2,
                                lineHeight = 20.sp
                            )
                        }
                    }
                }

                itemsIndexed(displaySongs, key = { _, song -> song.id }) { index, song ->
                    EnhancedSongListItem(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        song = song,
                        isCurrentSong = stablePlayerState.currentSong?.id == song.id,
                        isPlaying = currentSongId == song.id && isPlaying,
                        groupIndex = index,
                        groupCount = displaySongs.size,
                        onClick = { playAt(index) },
                        onMoreOptionsClick = {
                            playerViewModel.selectSongForInfo(song)
                            showSongInfoSheet = true
                        }
                    )
                }
            }
        }

        FilledIconButton(
            onClick = { navController.popBackStack() },
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 10.dp, top = 8.dp)
                .clip(CircleShape)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.auth_cd_back)
            )
        }

        // Bottom Gradient（与每日合集 / 每日推荐页一致）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .height(80.dp)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.surfaceContainerLowest.copy(0.5f),
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        )
                    )
                )
        )

        // Top Gradient
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .height(50.dp)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceContainerLowest.copy(0.5f),
                            Color.Transparent,
                        )
                    )
                )
        )
    }
}

private fun HomeFeedTrack.toDisplaySong(): Song = Song(
    id = "daily_$id",
    title = title,
    artist = artist,
    artistId = artistIds.firstOrNull() ?: 0L,
    artists = emptyList(),
    album = albumName,
    albumId = albumId.takeIf { it > 0L } ?: 0L,
    path = "netease://$id",
    contentUriString = "netease://$id",
    albumArtUriString = artworkUrl,
    duration = durationMs,
    genre = null,
    lyrics = null,
    isFavorite = false,
    trackNumber = 0,
    discNumber = null,
    year = 0,
    dateAdded = System.currentTimeMillis(),
    dateModified = 0L,
    mimeType = null,
    bitrate = null,
    sampleRate = null,
    telegramFileId = null,
    telegramChatId = null,
    neteaseId = id,
    gdriveFileId = null,
    qqMusicMid = null,
    navidromeId = null,
    jellyfinId = null
)
