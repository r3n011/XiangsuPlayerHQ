package com.theveloper.pixelplay.data.navidrome.playlist

import java.util.UUID

sealed interface NavidromeAppPlaylistRef {
    val accountId: String?

    data class Server(override val accountId: String?, val serverPlaylistId: String) : NavidromeAppPlaylistRef

    data class Pending(override val accountId: String?) : NavidromeAppPlaylistRef
}

object NavidromeAppPlaylistIds {
    const val PREFIX = "navidrome_playlist:"
    private const val PENDING = "pending-"

    private fun isAccountId(value: String): Boolean =
        value.length == 16 && value.all { it in '0'..'9' || it in 'a'..'f' }

    fun isServerPlaylist(appPlaylistId: String): Boolean = appPlaylistId.startsWith(PREFIX)

    fun forServerPlaylist(accountId: String, legacyIds: Boolean, serverPlaylistId: String): String =
        if (legacyIds) PREFIX + serverPlaylistId else PREFIX + accountId + ":" + serverPlaylistId

    fun newPending(accountId: String, legacyIds: Boolean): String =
        if (legacyIds) PREFIX + PENDING + UUID.randomUUID()
        else PREFIX + PENDING + accountId + "-" + UUID.randomUUID()

    fun parse(appPlaylistId: String): NavidromeAppPlaylistRef? {
        if (!appPlaylistId.startsWith(PREFIX)) return null
        val tail = appPlaylistId.substring(PREFIX.length)
        if (tail.startsWith(PENDING)) {
            val rest = tail.substring(PENDING.length)
            val account = rest.substringBefore('-', missingDelimiterValue = "")
            return NavidromeAppPlaylistRef.Pending(account.takeIf(::isAccountId))
        }
        val colon = tail.indexOf(':')
        if (colon > 0 && isAccountId(tail.substring(0, colon))) {
            val serverId = tail.substring(colon + 1).takeIf { it.isNotEmpty() } ?: return null
            return NavidromeAppPlaylistRef.Server(tail.substring(0, colon), serverId)
        }
        return tail.takeIf { it.isNotEmpty() }?.let { NavidromeAppPlaylistRef.Server(null, it) }
    }
}
