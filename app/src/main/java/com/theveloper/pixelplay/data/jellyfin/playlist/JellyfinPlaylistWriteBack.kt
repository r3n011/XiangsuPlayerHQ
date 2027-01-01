package com.theveloper.pixelplay.data.jellyfin.playlist

/** Compatibility surface used by the ported upstream detail screens. */
object JellyfinPlaylistWriteBack {
    const val APP_PLAYLIST_PREFIX = "jellyfin_playlist:"
    private const val PENDING_PREFIX = "jellyfin_playlist:pending-"

    fun isServerPlaylist(appPlaylistId: String): Boolean = appPlaylistId.startsWith(APP_PLAYLIST_PREFIX)

    fun isPendingPlaylistId(appPlaylistId: String): Boolean = appPlaylistId.startsWith(PENDING_PREFIX)

    fun appPlaylistId(serverPlaylistId: String): String = APP_PLAYLIST_PREFIX + serverPlaylistId
}
