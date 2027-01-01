package com.theveloper.pixelplay.presentation.share

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.presentation.components.sanitizeLyricLineText

/** Upstream default was 6; PixelPlayer allows sharing any number of selected lines. */
internal const val MAX_SHARE_LYRIC_LINES = Int.MAX_VALUE

@androidx.compose.runtime.Immutable
internal sealed interface LyricLineToggle {
    @androidx.compose.runtime.Immutable
    data class Updated(val selection: Set<Int>) : LyricLineToggle
    data object NotSelectable : LyricLineToggle
}

internal fun toggleLyricLine(
    selection: Set<Int>,
    index: Int,
    selectable: Boolean,
): LyricLineToggle = when {
    index in selection -> LyricLineToggle.Updated(selection - index)
    !selectable -> LyricLineToggle.NotSelectable
    else -> LyricLineToggle.Updated(selection + index)
}

internal fun Lyrics.shareLineText(index: Int, synced: Boolean): String? {
    val raw = if (synced) {
        this.synced?.getOrNull(index)?.line
    } else {
        plain?.getOrNull(index)?.substringBefore('\n')
    }
    return raw?.let(::sanitizeLyricLineText)?.let(ShareCardText::normalize)?.takeIf { it.isNotEmpty() }
}

@Stable
class LyricsShareSelectionState internal constructor() {
    var isActive by mutableStateOf(false)
        private set
    var selected by mutableStateOf<Set<Int>>(emptySet())
        private set

    fun start(initialIndex: Int? = null) {
        selected = setOfNotNull(initialIndex)
        isActive = true
    }

    fun exit() {
        isActive = false
        selected = emptySet()
    }

    /** Selects every selectable line, or clears the selection when all are already selected. */
    fun toggleSelectAll(indices: Collection<Int>) {
        val selectable = indices.toSet()
        selected = if (selectable.isNotEmpty() && selected.containsAll(selectable)) {
            emptySet()
        } else {
            selectable
        }
    }

    fun clear() {
        selected = emptySet()
    }

    internal fun toggle(index: Int, selectable: Boolean): LyricLineToggle =
        toggleLyricLine(selected, index, selectable).also { result ->
            if (result is LyricLineToggle.Updated) selected = result.selection
        }

    fun cardContent(subject: ShareCardSubject, lyrics: Lyrics, synced: Boolean): ShareCardContent? {
        val lines = ShareCardText.cardLines(selected.sorted().mapNotNull { lyrics.shareLineText(it, synced) })
        if (lines.isEmpty()) return null
        return ShareCardContent.Lyrics(subject, lines)
    }
}

@Composable
fun rememberLyricsShareSelectionState(vararg keys: Any?): LyricsShareSelectionState =
    remember(*keys) { LyricsShareSelectionState() }

@Composable
fun rememberLyricLineToggler(state: LyricsShareSelectionState): (index: Int, selectable: Boolean) -> Unit {
    val haptics = LocalHapticFeedback.current
    return remember(state, haptics) {
        { index, selectable ->
            when (state.toggle(index, selectable)) {
                is LyricLineToggle.Updated -> haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                LyricLineToggle.NotSelectable -> Unit
            }
        }
    }
}

fun Modifier.lyricsShareHighlight(selected: Boolean, color: Color): Modifier =
    semantics { this.selected = selected }
        .then(if (selected) Modifier.background(color, LyricsShareHighlightShape) else Modifier)

private val LyricsShareHighlightShape = RoundedCornerShape(20.dp)

@Composable
fun LyricsShareSelectionBar(
    state: LyricsShareSelectionState,
    isEditorOpen: Boolean,
    onShare: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    modifier: Modifier = Modifier,
    selectableIndices: Collection<Int> = emptyList(),
    onToggleSelectAll: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val emptyHint = stringResource(R.string.lyrics_share_selection_empty)
    val allSelected = selectableIndices.isNotEmpty() && state.selected.containsAll(selectableIndices)
    BackHandler(enabled = state.isActive && !isEditorOpen) { state.exit() }
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = containerColor,
                toolbarContentColor = contentColor,
            ),
            expandedShadowElevation = 0.dp,
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(
                    onClick = {
                        if (state.selected.isEmpty()) {
                            Toast.makeText(context, emptyHint, Toast.LENGTH_SHORT).show()
                        } else {
                            onShare()
                        }
                    },
                    containerColor = accentColor,
                    contentColor = onAccentColor,
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share_card_cd_share))
                }
            },
        ) {
            IconButton(
                onClick = state::exit,
                colors = IconButtonDefaults.iconButtonColors(contentColor = contentColor),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.lyrics_share_cd_exit_selection))
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.lyrics_share_selection_count_unlimited, state.selected.size),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 4.dp),
            )
            if (onToggleSelectAll != null) {
                TextButton(
                    onClick = onToggleSelectAll,
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = accentColor),
                ) {
                    Text(
                        text = stringResource(
                            if (allSelected) R.string.lyrics_share_deselect_all
                            else R.string.lyrics_share_select_all
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
