package com.theveloper.pixelplay.presentation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.presentation.share.LyricsShareSelectionBar
import com.theveloper.pixelplay.presentation.share.ShareCardContent
import com.theveloper.pixelplay.presentation.share.ShareCardEditorDialog
import com.theveloper.pixelplay.presentation.share.ShareCardSubject
import com.theveloper.pixelplay.presentation.share.ShareCardText
import com.theveloper.pixelplay.presentation.share.rememberLyricLineToggler
import com.theveloper.pixelplay.presentation.share.rememberLyricsShareSelectionState

/** 歌词长按分享：逐行多选 + 全选 + 分享卡片编辑器（不限制选择行数，图片高度自适应）。 */
@Composable
internal fun LyricShareDialog(
    title: String,
    artist: String,
    artworkUrl: String?,
    lines: List<String>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val selection = rememberLyricsShareSelectionState(lines)
    val toggler = rememberLyricLineToggler(selection)
    var editorContent by remember { mutableStateOf<ShareCardContent?>(null) }
    val listState = rememberLazyListState()
    val selectableIndices = remember(lines) {
        lines.mapIndexedNotNull { index, line -> index.takeIf { line.isNotBlank() } }
    }
    val allSelected = selectableIndices.isNotEmpty() &&
        selectableIndices.all { it in selection.selected }

    LaunchedEffect(lines) {
        if (!selection.isActive) selection.start(initialIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0)))
        if (lines.isNotEmpty()) listState.scrollToItem(initialIndex.coerceIn(0, lines.lastIndex))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.surface) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.common_cancel))
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.lyric_share_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$title · $artist",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(28.dp)),
                        color = colors.surfaceContainerLow,
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(lines) { index, line ->
                                val trimmed = line.trim()
                                if (trimmed.isEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                } else {
                                    val selected = index in selection.selected
                                    val containerColor by animateColorAsState(
                                        targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                                        label = "lyricShareRowColor",
                                    )
                                    val contentColor by animateColorAsState(
                                        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                        label = "lyricShareRowContent",
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(containerColor)
                                            .clickable { toggler(index, true) }
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = if (selected) Icons.Rounded.CheckCircle
                                            else Icons.Rounded.RadioButtonUnchecked,
                                            contentDescription = null,
                                            tint = if (selected) colors.primary else colors.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = trimmed,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = contentColor,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    LyricsShareSelectionBar(
                        state = selection,
                        isEditorOpen = editorContent != null,
                        onShare = {
                            val chosen = selection.selected.sorted()
                                .mapNotNull { idx -> lines.getOrNull(idx) }
                                .mapNotNull { raw ->
                                    ShareCardText.normalize(sanitizeLyricLineText(raw)).takeIf { it.isNotEmpty() }
                                }
                            if (chosen.isNotEmpty()) {
                                val normalizedLines = ShareCardText.cardLines(chosen)
                                if (normalizedLines.isNotEmpty()) {
                                    editorContent = ShareCardContent.Lyrics(
                                        subject = ShareCardSubject(
                                            title = title,
                                            artist = artist,
                                            album = "",
                                            artworkUri = artworkUrl,
                                        ),
                                        lines = normalizedLines,
                                    )
                                }
                            }
                        },
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface,
                        accentColor = colors.primary,
                        onAccentColor = colors.onPrimary,
                        selectableIndices = selectableIndices,
                        onToggleSelectAll = { selection.toggleSelectAll(selectableIndices) },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }

    editorContent?.let { content ->
        ShareCardEditorDialog(content = content, onDismiss = { editorContent = null })
    }
}
