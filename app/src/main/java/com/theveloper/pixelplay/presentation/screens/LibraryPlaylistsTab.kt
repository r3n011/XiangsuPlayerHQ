package com.theveloper.pixelplay.presentation.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import com.theveloper.pixelplay.presentation.components.PlaylistContainer
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.PlaylistUiState

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun LibraryPlaylistsTab(
    playlistUiState: PlaylistUiState,
    filteredPlaylists: List<com.theveloper.pixelplay.data.model.Playlist> = playlistUiState.playlists,
    navController: NavController,
    playerViewModel: PlayerViewModel,
    bottomBarHeight: Dp,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    isSelectionMode: Boolean = false,
    selectedPlaylistIds: Set<String> = emptySet(),
    onPlaylistLongPress: (com.theveloper.pixelplay.data.model.Playlist) -> Unit = {},
    onPlaylistSelectionToggle: (com.theveloper.pixelplay.data.model.Playlist) -> Unit = {},
    onPlaylistOptionsClick: () -> Unit = {},
    onReorder: ((List<String>) -> Unit)? = null,
    dailyRecommendHeader: (@Composable () -> Unit)? = null
) {
    PlaylistContainer(
        playlistUiState = playlistUiState,
        filteredPlaylists = filteredPlaylists,
        currentSortOption = playlistUiState.currentPlaylistSortOption,
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        bottomBarHeight = bottomBarHeight,
        navController = navController,
        playerViewModel = playerViewModel,
        isSelectionMode = isSelectionMode,
        selectedPlaylistIds = selectedPlaylistIds,
        onPlaylistLongPress = onPlaylistLongPress,
        onPlaylistSelectionToggle = onPlaylistSelectionToggle,
        onReorder = onReorder,
        dailyRecommendHeader = dailyRecommendHeader,
        // ⚡ 媒体库「回到顶部」：把歌单列表的滚动状态注册给媒体库父级
        scrollToTopRegistrationKey = com.theveloper.pixelplay.data.model.LibraryTabId.PLAYLISTS.storageKey
    )
}

