@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.theveloper.pixelplay.presentation.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.size.Size
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.database.AudioBookmarkEntity
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.components.PixelAlertDialog
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import com.theveloper.pixelplay.presentation.viewmodel.AudioBookmarksViewModel
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.viewmodel.formatBookmarkTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private enum class BookmarkSortMode(val labelRes: Int) {
    MOST_MOMENTS(R.string.audio_bookmarks_sort_most_moments),
    RECENT(R.string.audio_bookmarks_sort_recent),
    TITLE(R.string.audio_bookmarks_sort_title),
}

private data class BookmarkFolder(
    val song: Song,
    val bookmarks: List<AudioBookmarkEntity>,
)

@Composable
fun AudioBookmarksScreen(
    bookmarksViewModel: AudioBookmarksViewModel,
    playerViewModel: PlayerViewModel,
    onDismiss: () -> Unit,
) {
    val bookmarks by bookmarksViewModel.allBookmarks.collectAsStateWithLifecycle()
    val songIds = remember(bookmarks) { bookmarks.map { it.songId }.distinct() }
    val loadedSongs by remember(songIds) { bookmarksViewModel.observeSongs(songIds) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val allFolders = remember(bookmarks, loadedSongs) {
        buildBookmarkFolders(bookmarks, loadedSongs)
    }
    var query by rememberSaveable { mutableStateOf("") }
    var sortMode by rememberSaveable { mutableStateOf(BookmarkSortMode.MOST_MOMENTS) }
    var openFolderSongId by rememberSaveable { mutableStateOf<String?>(null) }

    val folders = remember(allFolders, query, sortMode) {
        val normalized = query.trim().lowercase(Locale.getDefault())
        val filtered = if (normalized.isEmpty()) allFolders else allFolders.filter { folder ->
            folder.song.title.lowercase().contains(normalized) ||
                folder.song.displayArtist.lowercase().contains(normalized) ||
                folder.song.album.lowercase().contains(normalized) ||
                folder.bookmarks.any {
                    it.title.lowercase().contains(normalized) ||
                        it.songTitle.lowercase().contains(normalized) ||
                        it.artistName.lowercase().contains(normalized) ||
                        formatBookmarkTime(it.timestampMs).lowercase().contains(normalized)
                }
        }
        when (sortMode) {
            BookmarkSortMode.MOST_MOMENTS -> filtered.sortedWith(
                compareByDescending<BookmarkFolder> { it.bookmarks.size }
                    .thenByDescending { it.bookmarks.maxOfOrNull { b -> b.createdTime } ?: 0L }
                    .thenBy { it.song.title.lowercase() }
            )
            BookmarkSortMode.RECENT -> filtered.sortedWith(
                compareByDescending<BookmarkFolder> { it.bookmarks.maxOfOrNull { b -> b.createdTime } ?: 0L }
                    .thenByDescending { it.bookmarks.size }
                    .thenBy { it.song.title.lowercase() }
            )
            BookmarkSortMode.TITLE -> filtered.sortedBy { it.song.title.lowercase() }
        }
    }

    val openFolder = openFolderSongId?.let { id -> allFolders.firstOrNull { it.song.id == id } }
    if (openFolder != null) {
        BackHandler(onBack = { openFolderSongId = null })
        AudioBookmarkFolderView(
            folder = openFolder,
            playerViewModel = playerViewModel,
            onBack = { openFolderSongId = null },
            onRename = bookmarksViewModel::renameBookmark,
            onDelete = bookmarksViewModel::deleteBookmark,
            onDeleteMany = bookmarksViewModel::deleteBookmarks,
        )
        return
    }

    BackHandler(onBack = onDismiss)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var selectedSongIds by remember { mutableStateOf(emptySet<String>()) }
    val selection = remember(selectedSongIds, folders) {
        val visible = folders.mapTo(HashSet()) { it.song.id }
        selectedSongIds.filterTo(LinkedHashSet()) { it in visible }
    }
    val isSelecting = selection.isNotEmpty()
    var confirmDelete by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var fabMenuExpanded by remember { mutableStateOf(false) }
    val isScrolled by remember {
        androidx.compose.runtime.derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = statusBarHeight + 132.dp,
                bottom = 176.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (folders.isEmpty()) {
                item {
                    BookmarkEmptyState(
                        title = stringResource(
                            if (query.isBlank()) R.string.audio_bookmarks_empty_title
                            else R.string.audio_bookmarks_no_results_title
                        ),
                        subtitle = stringResource(
                            if (query.isBlank()) R.string.audio_bookmarks_empty_subtitle
                            else R.string.audio_bookmarks_no_results_subtitle
                        ),
                    )
                }
            } else {
                itemsIndexed(folders, key = { _, f -> f.song.id }) { index, folder ->
                    BookmarkFolderCard(
                        folder = folder,
                        index = index,
                        selected = folder.song.id in selection,
                        onClick = {
                            if (isSelecting) {
                                selectedSongIds = if (folder.song.id in selection) selection - folder.song.id else selection + folder.song.id
                            } else {
                                openFolderSongId = folder.song.id
                            }
                        },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedSongIds = if (folder.song.id in selection) selection - folder.song.id else selection + folder.song.id
                        },
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                }
            }
        }

        // Top bar (normal or selection)
        Box(modifier = Modifier.fillMaxWidth()) {
            if (isSelecting) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .statusBarsPadding()
                            .fillMaxWidth()
                            .height(72.dp)
                            .padding(horizontal = 8.dp),
                    ) {
                        IconButton(onClick = { selectedSongIds = emptySet() }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.audio_bookmarks_cd_close_actions))
                        }
                        Text(
                            text = stringResource(R.string.audio_bookmarks_selected_count, selection.size),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            selectedSongIds = if (selection.size == folders.size) emptySet()
                            else folders.mapTo(LinkedHashSet()) { it.song.id }
                        }) {
                            Icon(Icons.Rounded.SelectAll, null)
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(
                                Icons.Rounded.Delete,
                                stringResource(R.string.audio_bookmarks_cd_delete_selected),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding()
                        .padding(top = 8.dp, bottom = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 8.dp),
                    ) {
                        FilledIconButton(
                            onClick = onDismiss,
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.auth_cd_back))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.audio_bookmarks_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            IconButton(onClick = { sortMenuExpanded = true }) {
                                Icon(Icons.Rounded.Sort, stringResource(R.string.audio_bookmarks_sort_title_label))
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                            ) {
                                BookmarkSortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(mode.labelRes)) },
                                        leadingIcon = {
                                            Icon(
                                                if (mode == sortMode) Icons.Rounded.Check
                                                else when (mode) {
                                                    BookmarkSortMode.MOST_MOMENTS -> Icons.Rounded.Bookmark
                                                    BookmarkSortMode.RECENT -> Icons.Rounded.AccessTime
                                                    BookmarkSortMode.TITLE -> Icons.Rounded.SortByAlpha
                                                },
                                                null,
                                            )
                                        },
                                        onClick = {
                                            sortMode = mode
                                            sortMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.audio_bookmarks_search_placeholder)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = {
                            if (query.isNotBlank()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Close, null)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(26.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(52.dp),
                    )
                }
            }
        }

        if (fabMenuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) { fabMenuExpanded = false }
            )
        }
        if (!isSelecting && bookmarks.isNotEmpty()) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 20.dp),
            ) {
                if (fabMenuExpanded) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 4.dp,
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            BookmarkSortMode.entries.forEach { mode ->
                                BookmarkFabAction(
                                    label = stringResource(mode.labelRes),
                                    icon = when (mode) {
                                        BookmarkSortMode.MOST_MOMENTS -> Icons.Rounded.Bookmark
                                        BookmarkSortMode.RECENT -> Icons.Rounded.AccessTime
                                        BookmarkSortMode.TITLE -> Icons.Rounded.SortByAlpha
                                    },
                                    selected = mode == sortMode,
                                    onClick = {
                                        sortMode = mode
                                        fabMenuExpanded = false
                                    },
                                )
                            }
                            if (query.isNotBlank()) {
                                BookmarkFabAction(
                                    label = stringResource(R.string.audio_bookmarks_clear_filter),
                                    icon = Icons.Rounded.Close,
                                    selected = false,
                                    onClick = { query = ""; fabMenuExpanded = false },
                                )
                            }
                            if (isScrolled) {
                                BookmarkFabAction(
                                    label = stringResource(R.string.audio_bookmarks_back_to_top),
                                    icon = Icons.Rounded.KeyboardArrowUp,
                                    selected = false,
                                    onClick = {
                                        fabMenuExpanded = false
                                        scope.launch { listState.animateScrollToItem(0) }
                                    },
                                )
                            }
                        }
                    }
                }
                FilledIconButton(
                    onClick = { fabMenuExpanded = !fabMenuExpanded },
                    modifier = Modifier.size(56.dp),
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(Icons.Rounded.Tune, stringResource(R.string.audio_bookmarks_cd_open_actions))
                }
            }
        }
    }

    if (confirmDelete && isSelecting) {
        val doomedFolders = folders.filter { it.song.id in selection }
        val doomedIds = doomedFolders.flatMap { f -> f.bookmarks.map { it.id } }
        PixelAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = {
                Text(
                    pluralStringResource(
                        R.plurals.audio_bookmarks_delete_folders_title,
                        doomedFolders.size,
                        doomedFolders.size,
                    )
                )
            },
            text = {
                Text(
                    pluralStringResource(
                        R.plurals.audio_bookmarks_delete_folders_message,
                        doomedIds.size,
                        doomedIds.size,
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    selectedSongIds = emptySet()
                    bookmarksViewModel.deleteBookmarks(doomedIds)
                }) { Text(stringResource(R.string.audio_bookmarks_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun BookmarkEmptyState(title: String, subtitle: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 72.dp),
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.size(72.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Bookmark, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun BookmarkFolderCard(
    folder: BookmarkFolder,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(30.dp)
    val gradient = remember(colors) {
        Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceContainerLow, colors.tertiaryContainer))
    }
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = 154.dp),
        shape = cardShape,
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        tonalElevation = 1.dp,
        border = if (selected) androidx.compose.foundation.BorderStroke(3.dp, colors.primary)
        else androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.28f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .background(gradient),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier.width(96.dp).heightIn(min = 128.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SmartImage(
                        model = folder.song.albumArtUriString,
                        contentDescription = null,
                        targetSize = Size(240, 240),
                        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 6.dp),
                        modifier = Modifier.fillMaxWidth().height(86.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomEnd = 18.dp, bottomStart = 18.dp),
                        color = colors.primary,
                        contentColor = colors.onPrimary,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Bookmark, null, modifier = Modifier.size(16.dp))
                            Text(
                                text = folder.bookmarks.size.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = folder.song.title.ifBlank { stringResource(R.string.unknown_song_title) },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val artist = folder.song.displayArtist.ifBlank { stringResource(R.string.unknown_artist) }
                    val album = folder.song.album
                    Text(
                        text = listOf(artist, album).filter { it.isNotBlank() }.joinToString(" - "),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        folder.bookmarks.take(3).forEach { bookmark ->
                            Surface(
                                shape = CircleShape,
                                color = colors.surface.copy(alpha = 0.72f),
                                contentColor = colors.onSurface,
                            ) {
                                Text(
                                    text = formatBookmarkTime(bookmark.timestampMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier.matchParentSize().background(colors.primary.copy(alpha = 0.12f))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 20.dp, top = 20.dp)
                        .size(28.dp)
                        .background(colors.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Check,
                        stringResource(R.string.audio_bookmarks_cd_selected),
                        tint = colors.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BookmarkFabAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(icon, null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

private fun buildBookmarkFolders(
    bookmarks: List<AudioBookmarkEntity>,
    songs: List<Song>,
): List<BookmarkFolder> {
    if (bookmarks.isEmpty()) return emptyList()
    val bySong = bookmarks.groupBy { it.songId }.mapValues { (_, list) -> list.sortedByDescending { it.createdTime } }
    val songMap = songs.associateBy { it.id }
    return bySong.map { (songId, values) ->
        val song = songMap[songId] ?: run {
            val sample = values.first()
            Song.emptySong().copy(
                id = songId,
                title = sample.songTitle,
                artist = sample.artistName,
                albumArtUriString = sample.albumArtUri,
            )
        }
        BookmarkFolder(song, values)
    }
}

@Composable
private fun AudioBookmarkFolderView(
    folder: BookmarkFolder,
    playerViewModel: PlayerViewModel,
    onBack: () -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onDeleteMany: (Collection<Long>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val song = folder.song
    val bookmarks = folder.bookmarks
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    val selection = remember(selectedIds, bookmarks) {
        val existing = bookmarks.mapTo(HashSet()) { it.id }
        selectedIds.filterTo(LinkedHashSet()) { it in existing }
    }
    val isSelecting = selection.isNotEmpty()
    var confirmDelete by remember { mutableStateOf(false) }
    var actionBookmark by remember { mutableStateOf<AudioBookmarkEntity?>(null) }
    var renamingBookmark by remember { mutableStateOf<AudioBookmarkEntity?>(null) }
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BackHandler(onBack = onBack)
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = statusBarHeight + 188.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (bookmarks.isEmpty()) {
                item {
                    BookmarkEmptyState(
                        title = stringResource(R.string.audio_bookmarks_folder_empty_title),
                        subtitle = stringResource(R.string.audio_bookmarks_folder_empty_subtitle),
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                stringResource(R.string.audio_bookmarks_saved_moments),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                pluralStringResource(R.plurals.audio_bookmarks_moment_count, bookmarks.size, bookmarks.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(
                                bookmarks.size.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
                itemsIndexed(bookmarks, key = { _, b -> b.id }) { _, bookmark ->
                    BookmarkMomentCard(
                        bookmark = bookmark,
                        selectionMode = isSelecting,
                        selected = bookmark.id in selection,
                        onPlay = {
                            if (isSelecting) {
                                selectedIds = if (bookmark.id in selection) selection - bookmark.id else selection + bookmark.id
                            } else {
                                scope.launch {
                                    playerViewModel.playSongs(listOf(song), song, "书签")
                                    delay(350)
                                    playerViewModel.seekTo(bookmark.timestampMs)
                                }
                            }
                        },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedIds = if (bookmark.id in selection) selection - bookmark.id else selection + bookmark.id
                        },
                        onMoreClick = { actionBookmark = bookmark },
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }

        // Collapsing cover header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusBarHeight + 188.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            SmartImage(
                model = song.albumArtUriString,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                targetSize = Size(900, 900),
                modifier = Modifier.matchParentSize(),
            )
            Box(
                modifier = Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.15f),
                            Color.Black.copy(alpha = 0.72f),
                        )
                    )
                )
            )
            Column(
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Text(
                    text = song.title.ifBlank { stringResource(R.string.audio_bookmarks_title) },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${song.displayArtist.ifBlank { stringResource(R.string.unknown_artist) }} - " +
                        pluralStringResource(R.plurals.audio_bookmarks_moment_count, bookmarks.size, bookmarks.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledIconButton(
                onClick = onBack,
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.35f),
                    contentColor = Color.White,
                ),
                modifier = Modifier.statusBarsPadding().padding(start = 12.dp, top = 8.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.auth_cd_back))
            }
            if (isSelecting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .statusBarsPadding()
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp),
                ) {
                    IconButton(onClick = {
                        selectedIds = if (selection.size == bookmarks.size) emptySet()
                        else bookmarks.mapTo(LinkedHashSet()) { it.id }
                    }) {
                        Icon(Icons.Rounded.SelectAll, null, tint = Color.White)
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Rounded.Delete, null, tint = Color.White)
                    }
                }
            }
        }
    }

    if (confirmDelete && isSelecting) {
        PixelAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = {
                Text(pluralStringResource(R.plurals.audio_bookmarks_delete_moments_title, selection.size, selection.size))
            },
            text = { Text(stringResource(R.string.audio_bookmarks_delete_moments_message)) },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    val ids = selection.toList()
                    selectedIds = emptySet()
                    onDeleteMany(ids)
                }) { Text(stringResource(R.string.audio_bookmarks_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    actionBookmark?.let { bookmark ->
        AppBottomSheet(onDismissRequest = { actionBookmark = null }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(
                    text = bookmark.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                BookmarkActionRow(
                    label = stringResource(R.string.audio_bookmarks_edit),
                    icon = Icons.Rounded.Edit,
                    onClick = {
                        actionBookmark = null
                        renamingBookmark = bookmark
                    },
                )
                BookmarkActionRow(
                    label = stringResource(R.string.audio_bookmarks_copy_cue),
                    icon = Icons.Rounded.ContentCopy,
                    onClick = {
                        val cueText = "${bookmark.title} - ${formatBookmarkTime(bookmark.timestampMs)}"
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Bookmark cue", cueText))
                        Toast.makeText(context, context.getString(R.string.audio_bookmarks_cue_copied), Toast.LENGTH_SHORT).show()
                        actionBookmark = null
                    },
                )
                BookmarkActionRow(
                    label = stringResource(R.string.audio_bookmarks_delete),
                    icon = Icons.Rounded.Delete,
                    tint = MaterialTheme.colorScheme.error,
                    onClick = {
                        actionBookmark = null
                        onDelete(bookmark.id)
                    },
                )
            }
        }
    }

    renamingBookmark?.let { bookmark ->
        var title by remember(bookmark.id) { mutableStateOf(bookmark.title) }
        PixelAlertDialog(
            onDismissRequest = { renamingBookmark = null },
            title = { Text(stringResource(R.string.audio_bookmarks_rename_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.audio_bookmarks_rename_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.audio_bookmarks_name_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val value = title.trim()
                        if (value.isNotEmpty()) {
                            onRename(bookmark.id, value)
                            renamingBookmark = null
                        }
                    },
                    enabled = title.isNotBlank(),
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renamingBookmark = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun BookmarkActionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = tint,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, null, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun BookmarkMomentCard(
    bookmark: AudioBookmarkEntity,
    selectionMode: Boolean,
    selected: Boolean,
    onPlay: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(26.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, cardShape)
                else Modifier
            ),
        shape = cardShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier
                .combinedClickable(onClick = onPlay, onLongClick = onLongClick)
                .padding(start = 18.dp, top = 14.dp, end = 12.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    text = bookmark.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val cueColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.primary
                Surface(
                    shape = RoundedCornerShape(50),
                    color = cueColor.copy(alpha = 0.12f),
                    contentColor = cueColor,
                ) {
                    Text(
                        text = formatBookmarkTime(bookmark.timestampMs),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .then(
                            if (selected) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape)
                            else Modifier.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            Icons.Rounded.Check,
                            stringResource(R.string.audio_bookmarks_cd_selected),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                IconButton(
                    onClick = onMoreClick,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.audio_bookmarks_actions))
                }
            }
        }
    }
}


@Composable
fun AudioBookmarksDialog(
    bookmarksViewModel: AudioBookmarksViewModel,
    playerViewModel: PlayerViewModel,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val view = LocalView.current
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window
        LaunchedEffect(dialogWindow) {
            dialogWindow?.let { window ->
                window.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.setDimAmount(0f)
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            }
        }
        AudioBookmarksScreen(
            bookmarksViewModel = bookmarksViewModel,
            playerViewModel = playerViewModel,
            onDismiss = onDismiss,
        )
    }
}
