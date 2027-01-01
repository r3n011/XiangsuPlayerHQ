package com.theveloper.pixelplay.presentation.viewmodel

import androidx.compose.runtime.Immutable

/** What list rows need to highlight the current song. */
@Immutable
data class PlaybackHighlightState(
    val currentSongId: String? = null,
    val isPlaying: Boolean = false,
    val showPauseButton: Boolean = false,
)
