@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.theveloper.pixelplay.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.preferences.SongMenu
import com.theveloper.pixelplay.data.preferences.SongMenuItem
import com.theveloper.pixelplay.presentation.components.PixelAlertDialog
import com.theveloper.pixelplay.presentation.components.sheet.AppBottomSheet
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
private fun SongMenuItem.label(): String = stringResource(
    when (this) {
        SongMenuItem.LIKE -> R.string.behavior_song_menu_like
        SongMenuItem.SHARE -> R.string.behavior_song_menu_share
        SongMenuItem.PLAY_NEXT -> R.string.behavior_song_menu_play_next
        SongMenuItem.ADD_TO_QUEUE -> R.string.behavior_song_menu_add_to_queue
        SongMenuItem.PLAY_LAST -> R.string.behavior_song_menu_play_last
        SongMenuItem.ADD_TO_PLAYLIST -> R.string.behavior_song_menu_add_to_playlist
        SongMenuItem.PIN_TO_HOME -> R.string.behavior_song_menu_pin_to_home
        SongMenuItem.START_RADIO -> R.string.behavior_song_menu_start_radio
        SongMenuItem.EXCLUDE_FROM_MIX -> R.string.behavior_song_menu_exclude_from_mix
        SongMenuItem.DOWNLOAD -> R.string.behavior_song_menu_download
        SongMenuItem.SHARE_CARD -> R.string.behavior_song_menu_share_card
        SongMenuItem.OPEN_SOURCE -> R.string.behavior_song_menu_open_source
        SongMenuItem.SET_AS_TONE -> R.string.behavior_song_menu_set_as_tone
        SongMenuItem.FIND_ON_MUSICBRAINZ -> R.string.behavior_song_menu_find_on_musicbrainz
        SongMenuItem.CLEAN_UP_TAGS -> R.string.behavior_song_menu_clean_up_tags
        SongMenuItem.HIDE_FROM_LIBRARY -> R.string.behavior_song_menu_hide_from_library
    }
)

@Composable
internal fun SongMenuSettingItem(
    menu: SongMenu,
    onSave: (SongMenu) -> Unit,
    onReset: () -> Unit,
) {
    var showSheet by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    SettingsItem(
        title = stringResource(R.string.song_menu_title),
        subtitle = stringResource(R.string.song_menu_subtitle),
        leadingIcon = { Icon(Icons.Rounded.MoreVert, null, tint = MaterialTheme.colorScheme.secondary) },
        trailingIcon = {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        onClick = { showSheet = true },
    )
    if (showReset) {
        PixelAlertDialog(
            onDismissRequest = { showReset = false },
            title = { Text(stringResource(R.string.song_menu_reset_title)) },
            text = { Text(stringResource(R.string.song_menu_reset_body)) },
            confirmButton = {
                Button(onClick = {
                    onReset()
                    showReset = false
                    showSheet = false
                }) { Text(stringResource(R.string.cd_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { showReset = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    if (showSheet) {
        var visible by remember(menu) { mutableStateOf(menu.visible) }
        val hidden = SongMenuItem.entries.filter { it !in visible }
        val listState = rememberLazyListState()
        val reorderState = rememberReorderableLazyListState(listState) { from, to ->
            visible = visible.toMutableList().apply {
                val moved = removeAt(from.index)
                add(to.index.coerceAtMost(size), moved)
            }
        }
        AppBottomSheet(
            onDismissRequest = {
                onSave(SongMenu(visible))
                showSheet = false
            },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.song_menu_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showReset = true }) { Text(stringResource(R.string.cd_reset)) }
                    TextButton(onClick = {
                        onSave(SongMenu(visible))
                        showSheet = false
                    }) { Text(stringResource(R.string.action_done)) }
                }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                ) {
                    item(key = "visible_title") {
                        Text(
                            text = stringResource(R.string.song_menu_visible_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp),
                        )
                    }
                    items(visible, key = { it.storageKey }) { item ->
                        ReorderableItem(reorderState, key = item.storageKey) { isDragging ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isDragging) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 16.dp, end = 4.dp),
                                ) {
                                    IconButton(onClick = { visible = visible - item }) {
                                        Icon(Icons.Rounded.Visibility, null)
                                    }
                                    Text(
                                        text = item.label(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = {}, modifier = Modifier.draggableHandle()) {
                                        Icon(Icons.Rounded.DragIndicator, null)
                                    }
                                }
                            }
                        }
                    }
                    if (hidden.isNotEmpty()) {
                        item(key = "hidden_title") {
                            Text(
                                text = stringResource(R.string.song_menu_hidden_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 4.dp),
                            )
                        }
                        items(hidden, key = { "hidden_${it.storageKey}" }) { item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 16.dp, end = 4.dp),
                                ) {
                                    IconButton(onClick = { visible = visible + item }) {
                                        Icon(Icons.Rounded.VisibilityOff, null)
                                    }
                                    Text(
                                        text = item.label(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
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
