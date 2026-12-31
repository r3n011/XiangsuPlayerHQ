package com.theveloper.pixelplay.data.preferences

import androidx.compose.runtime.Immutable

enum class SongTapAction(val storageKey: String) {
    PLAY_NOW("play_now"),
    PLAY_NEXT("play_next"),
    ADD_TO_QUEUE("add_to_queue"),
    PLAY_LAST("play_last"),
    ASK("ask");

    fun effectiveFor(
        tappedSongId: String,
        currentSongId: String?,
        hasActiveSession: Boolean,
    ): SongTapAction =
        if (currentSongId == null || currentSongId == tappedSongId || !hasActiveSession) {
            PLAY_NOW
        } else {
            this
        }

    companion object {
        val DEFAULT = PLAY_NOW
        fun fromStorageKey(value: String?): SongTapAction =
            entries.firstOrNull { it.storageKey == value } ?: DEFAULT
    }
}

enum class SwipeToQueueAction(val storageKey: String) {
    OFF("off"),
    ADD_TO_QUEUE("add_to_queue"),
    PLAY_NEXT("play_next"),
    PLAY_LAST("play_last");

    companion object {
        val DEFAULT = ADD_TO_QUEUE
        fun fromStorageKey(value: String?): SwipeToQueueAction =
            entries.firstOrNull { it.storageKey == value } ?: DEFAULT
    }
}

const val PREVIOUS_BUTTON_RESTART_THRESHOLD_MS = 10_000L

enum class PreviousButtonBehavior(val storageKey: String) {
    RESTART_TRACK("restart_track"),
    PREVIOUS_TRACK("previous_track");

    companion object {
        val DEFAULT = RESTART_TRACK
        fun fromStorageKey(value: String?): PreviousButtonBehavior =
            entries.firstOrNull { it.storageKey == value } ?: DEFAULT
    }
}

fun PreviousButtonBehavior.restartsAtPosition(positionMs: Long): Boolean =
    this == PreviousButtonBehavior.RESTART_TRACK && positionMs > PREVIOUS_BUTTON_RESTART_THRESHOLD_MS

fun PreviousButtonBehavior.shouldRestartCurrentTrack(positionMs: Long, hasPrevious: Boolean): Boolean =
    !hasPrevious || restartsAtPosition(positionMs)

/** Actions of the song menu the user can hide and reorder. */
enum class SongMenuItem(val storageKey: String) {
    LIKE("like"),
    SHARE("share"),
    PLAY_NEXT("play_next"),
    ADD_TO_QUEUE("add_to_queue"),
    PLAY_LAST("play_last"),
    ADD_TO_PLAYLIST("add_to_playlist"),
    PIN_TO_HOME("pin_to_home"),
    START_RADIO("start_radio"),
    EXCLUDE_FROM_MIX("exclude_from_mix"),
    DOWNLOAD("download"),
    SHARE_CARD("share_card"),
    OPEN_SOURCE("open_source"),
    SET_AS_TONE("set_as_tone"),
    FIND_ON_MUSICBRAINZ("find_on_musicbrainz"),
    CLEAN_UP_TAGS("clean_up_tags"),
    HIDE_FROM_LIBRARY("hide_from_library");

    companion object {
        fun fromStorageKey(key: String): SongMenuItem? = entries.firstOrNull { it.storageKey == key }
    }
}

@Immutable
data class SongMenu(val visible: List<SongMenuItem>) {
    fun encode(): String = (
        visible.map { it.storageKey } +
            SongMenuItem.entries.filter { it !in visible }.map { HIDDEN_MARK + it.storageKey }
        ).joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = ","
        private const val HIDDEN_MARK = "!"

        val DEFAULT = SongMenu(SongMenuItem.entries.toList())

        fun of(keys: List<String>): SongMenu =
            SongMenu(keys.mapNotNull(SongMenuItem::fromStorageKey).distinct())

        fun decode(stored: String?): SongMenu {
            if (stored == null) return DEFAULT
            val keys = stored.split(SEPARATOR)
            val visible = of(keys).visible.toMutableList()
            val known = keys.mapNotNullTo(HashSet()) { SongMenuItem.fromStorageKey(it.removePrefix(HIDDEN_MARK)) }
            SongMenuItem.entries.forEachIndexed { index, item ->
                if (item !in known) {
                    val previous = SongMenuItem.entries.subList(0, index).lastOrNull { it in visible }
                    visible.add(if (previous == null) 0 else visible.indexOf(previous) + 1, item)
                }
            }
            return SongMenu(visible)
        }
    }
}
