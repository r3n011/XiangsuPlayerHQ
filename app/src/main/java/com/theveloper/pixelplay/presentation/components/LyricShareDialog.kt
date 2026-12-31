package com.theveloper.pixelplay.presentation.components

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.presentation.share.LyricsShareSelectionBar
import com.theveloper.pixelplay.presentation.share.ShareCardContent
import com.theveloper.pixelplay.presentation.share.ShareCardEditorDialog
import com.theveloper.pixelplay.presentation.share.ShareCardSubject
import com.theveloper.pixelplay.presentation.share.ShareCardText
import com.theveloper.pixelplay.presentation.share.lyricsShareHighlight
import com.theveloper.pixelplay.presentation.share.rememberLyricLineToggler
import com.theveloper.pixelplay.presentation.share.rememberLyricsShareSelectionState
import androidx.compose.ui.res.stringResource

/** 歌词长按分享：上游样式逐行多选 + 分享卡片编辑器（不限制选择行数）。 */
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
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.common_cancel))
                        }
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Text(
                                text = stringResource(R.string.lyric_share_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$title · $artist",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(lines) { index, line ->
                            val trimmed = line.trim()
                            if (trimmed.isEmpty()) {
                                Spacer(Modifier.height(6.dp))
                            } else {
                                val selected = index in selection.selected
                                Box(
                                    Modifier.fillMaxWidth()
                                        .lyricsShareHighlight(selected, colors.primaryContainer.copy(alpha = 0.7f))
                                        .clickable { toggler(index, true) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = trimmed,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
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
