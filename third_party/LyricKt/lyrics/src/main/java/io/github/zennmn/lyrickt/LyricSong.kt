package io.github.zennmn.lyrickt

import kotlinx.serialization.Serializable

/**
 * A parsed lyric document in audio-timeline milliseconds.
 *
 * [LyricLine.main] is the primary voice and [LyricLine.background] is the
 * Apple-style XBG voice belonging to the same line. Original word and paragraph
 * timings are retained so a renderer can implement pre-entry and tail behavior
 * without reconstructing them from display timings.
 */
@Serializable
public data class LyricSong(
    val timing: String = "None",
    val duration: Long = 0,
    val lines: List<LyricLine> = emptyList(),
    val credits: List<String> = emptyList(),
    val audioOffsets: Map<String, Long> = emptyMap(),
    val translationAutomatic: Boolean = false,
    val pronunciationAutomatic: Boolean = false,
    val language: String = "",
    val agents: Map<String, LyricAgent> = emptyMap(),
)

@Serializable
public data class LyricLine(
    val begin: Long,
    val end: Long,
    val main: LyricVoice,
    val background: LyricVoice = LyricVoice(),
    val duetRightAligned: Boolean? = null,
    val narrow: Boolean = false,
    val paragraphBegin: Long? = null,
    val paragraphEnd: Long? = null,
    /** Stable Apple TTML line key when one was present in the source. */
    val key: String? = null,
    /** Apple TTML agent identity such as a singer or group id. */
    val agent: String? = null,
    /** Starts a new paragraph in the static reader. */
    val sectionBreakBefore: Boolean = false,
) {
    // Keep the constructor and copy signatures used by Java and already-compiled Kotlin hosts.
    public constructor(
        begin: Long, end: Long, main: LyricVoice, background: LyricVoice = LyricVoice(),
        duetRightAligned: Boolean? = null, narrow: Boolean = false, paragraphBegin: Long? = null,
        paragraphEnd: Long? = null, key: String? = null, agent: String? = null,
    ) : this(begin, end, main, background, duetRightAligned, narrow, paragraphBegin, paragraphEnd,
        key, agent, sectionBreakBefore = false)

    public fun copy(
        begin: Long = this.begin, end: Long = this.end, main: LyricVoice = this.main,
        background: LyricVoice = this.background, duetRightAligned: Boolean? = this.duetRightAligned,
        narrow: Boolean = this.narrow, paragraphBegin: Long? = this.paragraphBegin,
        paragraphEnd: Long? = this.paragraphEnd, key: String? = this.key, agent: String? = this.agent,
    ): LyricLine = copy(begin, end, main, background, duetRightAligned, narrow, paragraphBegin,
        paragraphEnd, key, agent, sectionBreakBefore)
}

@Serializable
public data class LyricVoice(
    val text: String = "",
    val tokens: List<LyricToken> = emptyList(),
    val translation: String = "",
    val pronunciation: String = "",
    /** Explicit voice-container timing when supplied by the input, in milliseconds. */
    val begin: Long? = null,
    val end: Long? = null,
    val agent: String? = null,
)

@Serializable
public data class LyricToken(
    val begin: Long,
    val end: Long,
    val text: String,
    val spaceAfter: Boolean = false,
    val pronunciation: String = "",
    val ruby: List<LyricRuby> = emptyList(),
) {
    public val isTimed: Boolean get() = begin != 0L || end != 0L
}

/** A Ruby annotation fragment with optional timing in audio-timeline milliseconds. */
@Serializable
public data class LyricRuby(
    val text: String,
    val begin: Long? = null,
    val end: Long? = null,
)

@Serializable
public data class LyricAgent(
    val type: String = "",
    val name: String = "",
)
