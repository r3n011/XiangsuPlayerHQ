package com.theveloper.pixelplay.presentation.viewmodel

import androidx.compose.runtime.Immutable
import androidx.media3.common.Player
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.model.Lyrics

@Immutable
data class StablePlayerState(
    val currentSong: Song? = null,
    val currentMediaItemIndex: Int = -1,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val totalDuration: Long = 0L,
    val isShuffleEnabled: Boolean = false,
    val isShuffleTransitionInProgress: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val isLoadingLyrics: Boolean = false,
    val lyrics: Lyrics? = null,
    val isBuffering: Boolean = false,
    val isTranscoding: Boolean = false,
    val transcodeProgressPercent: Int = 0,
    val transcodeStage: String = "",
    val transcodeFileName: String = ""
) {
    /** Whether the player controls should show the pause icon (playing or preparing to play). */
    val showPauseButton: Boolean get() = isPlaying || (playWhenReady && isBuffering)
}
