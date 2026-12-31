package io.github.zennmn.lyrickt

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.max

internal data class ParsedToken(
    val begin: Long,
    val end: Long,
    val text: String,
    val whitespace: Boolean = false,
    val spaceAfter: Boolean = false,
    val pronunciation: String = "",
    val ruby: List<LyricRuby> = emptyList(),
) {
    val isTimed: Boolean get() = begin != 0L || end != 0L
}

internal class ParsedVoice(
    var text: String = "",
    var tokens: List<ParsedToken> = emptyList(),
    var translation: String = "",
    var pronunciation: String = "",
    var pronunciationTokens: List<ParsedToken> = emptyList(),
    var qrcBegin: Long? = null,
    var qrcEnd: Long? = null,
    var qrcReadingClock: QrcReadingClock? = null,
    val begin: Long? = null,
    val end: Long? = null,
    val agent: String? = null,
)

internal data class QrcReadingClock(
    val sourceBegin: Long,
    val sourceEnd: Long,
    val targetBegin: Long,
    val targetEnd: Long,
)

internal fun ParsedVoice.hasLyricContent(): Boolean =
    !text.isLyricBlank() || !translation.isLyricBlank() || !pronunciation.isLyricBlank() ||
        tokens.any { !it.text.isLyricBlank() } || pronunciationTokens.any { !it.text.isLyricBlank() }

internal class ParsedLine(
    val begin: Long,
    var end: Long,
    val main: ParsedVoice,
    val background: ParsedVoice = ParsedVoice(),
    val paragraphBegin: Long? = null,
    val paragraphEnd: Long? = null,
    val key: String = "",
    val agent: String = "",
    val sectionBreakBefore: Boolean = false,
)

internal class ParsedSection(val begin: Long, val end: Long, val type: String, val lines: List<ParsedLine>)
internal class ParsedAgent(val type: String, val name: String)
internal class ParsedAnnotation(val language: String, val type: String, val automatic: Boolean)
internal class DuetLineLayout(val duetRightAligned: Boolean, val narrow: Boolean)

internal class ParsedSong(
    val timing: String,
    val duration: Long,
    val lines: List<ParsedLine>,
    val sections: List<ParsedSection> = emptyList(),
    val agents: Map<String, ParsedAgent> = emptyMap(),
    val credits: List<String> = emptyList(),
    val audioOffsets: Map<String, Long> = emptyMap(),
    val translation: ParsedAnnotation? = null,
    val pronunciation: ParsedAnnotation? = null,
    val language: String = "",
    val authors: List<String> = emptyList(),
)

// Match ECMAScript whitespace, including BOM and excluding NEL and U+0085-like controls.
internal fun Char.isLyricSpace(): Boolean = when (this) {
    in '\u0009'..'\u000d', ' ', '\u00a0', '\u1680', in '\u2000'..'\u200a',
    '\u2028', '\u2029', '\u202f', '\u205f', '\u3000', '\ufeff' -> true
    else -> false
}

internal fun String.trimLyricSpace(): String = trim(Char::isLyricSpace)
internal fun String.isLyricBlank(): Boolean = all(Char::isLyricSpace)

internal fun String.collapseLyricSpace(): String = buildString(length) {
    var gap = false
    for (character in this@collapseLyricSpace) {
        if (character.isLyricSpace()) {
            gap = isNotEmpty()
        } else {
            if (gap) append(' ')
            append(character)
            gap = false
        }
    }
}

internal fun ParsedToken.tokenText(): String =
    if (spaceAfter && text.lastOrNull()?.isLyricSpace() != true) "$text " else text

internal const val MAX_SAFE_LYRIC_INTEGER = 9_007_199_254_740_991L

internal suspend fun ParsedSong.toLyricSong(): LyricSong {
    val context = currentCoroutineContext()
    val layout = duetLineLayout(this)
    return LyricSong(
        timing = timing,
        duration = duration,
        lines = lines.mapIndexed { index, line ->
            context.ensureActive()
            var earliest = Long.MAX_VALUE
            var latest = line.end
            for (token in line.main.tokens) if (token.isTimed) {
                earliest = minOf(earliest, token.begin)
                latest = max(latest, token.end)
            }
            for (token in line.background.tokens) if (token.isTimed) {
                earliest = minOf(earliest, token.begin)
                latest = max(latest, token.end)
            }
            val begin = if (line.begin != 0L) line.begin else earliest.takeUnless { it == Long.MAX_VALUE } ?: 0L
            val duet = layout?.get(index)
            val rightAligned = duet?.duetRightAligned == true
            LyricLine(
                begin = begin,
                end = max(begin, latest),
                main = line.main.toLyricVoice(timing == "Word", rightAligned),
                background = line.background.toLyricVoice(timing == "Word", rightAligned),
                duetRightAligned = duet?.duetRightAligned,
                narrow = duet?.narrow == true,
                paragraphBegin = line.paragraphBegin,
                paragraphEnd = line.paragraphEnd,
                key = line.key.ifEmpty { null },
                agent = line.agent.ifEmpty { null },
                sectionBreakBefore = line.sectionBreakBefore,
            )
        },
        credits = credits,
        audioOffsets = audioOffsets,
        translationAutomatic = translation?.automatic == true,
        pronunciationAutomatic = pronunciation?.automatic == true,
        language = language,
        agents = agents.mapValues { (_, agent) -> LyricAgent(agent.type, agent.name) },
    )
}

private fun normalizeContainerTokens(tokens: List<ParsedToken>, rightAligned: Boolean): List<ParsedToken> {
    if (tokens.isEmpty()) return emptyList()
    val normalized = ArrayList<ParsedToken>(tokens.size)
    var pending = false
    var lineBreaks = 0
    for (token in tokens) {
        val value = token.text
        val first = value.indexOfFirst { !it.isLyricSpace() }
        if (first < 0) {
            pending = pending || value.isNotEmpty() || token.spaceAfter
            lineBreaks += value.count { it == '\n' }
            continue
        }
        val end = value.indexOfLast { !it.isLyricSpace() } + 1
        lineBreaks += (0 until first).count { value[it] == '\n' }
        val gap = pending || first != 0
        var text = value.substring(first, end)
        if (lineBreaks > 0 || gap && normalized.isNotEmpty()) {
            val separator = if (lineBreaks > 0) "\n".repeat(lineBreaks) else " "
            if (rightAligned || normalized.isEmpty()) text = separator + text
            else {
                val previous = normalized.last()
                normalized[normalized.lastIndex] = previous.copy(text = previous.text + separator)
            }
        }
        normalized.add(if (text == value && !token.whitespace && !token.spaceAfter) token else
            token.copy(text = text, whitespace = false, spaceAfter = false))
        pending = end != value.length || token.spaceAfter
        lineBreaks = (end until value.length).count { value[it] == '\n' }
    }
    if (lineBreaks > 0 && normalized.isNotEmpty()) {
        val last = normalized.last()
        normalized[normalized.lastIndex] = last.copy(text = last.text + "\n".repeat(lineBreaks))
    }
    return normalized
}

private fun readingText(tokens: List<ParsedToken>): String = tokens.joinToString("") { it.text }.trimLyricSpace()

private fun String.wordBreakPositions(): List<Int> = buildList {
    var words = 0
    for ((index, character) in this@wordBreakPositions.withIndex()) {
        if (character == '\n') add(words)
        if (!character.isLyricSpace() && (index == 0 || this@wordBreakPositions[index - 1].isLyricSpace())) words++
    }
}

internal fun isDuplicatePronunciation(original: String, reading: String, wordTimed: Boolean): Boolean {
    if (reading.isEmpty()) return false
    val source = original.collapseLyricSpace()
    val annotation = reading.collapseLyricSpace()
    if (!wordTimed) return annotation.isNotEmpty() && source == annotation
    val sourceKey = source.lowercase()
    val readingKey = annotation.lowercase()
    if (readingKey.isEmpty()) return false
    if (sourceKey == readingKey) return true
    if (sourceKey.replace(" ", "") != readingKey.replace(" ", "")) return false

    // Some Latin copies in TTML use different word boundaries (for example "Good night" / "Goodnight").
    var hasLatin = false
    var index = 0
    while (index < sourceKey.length) {
        val character = sourceKey.codePointAt(index)
        if (Character.isLetter(character)) {
            if (Character.UnicodeScript.of(character) != Character.UnicodeScript.LATIN) return false
            hasLatin = true
        }
        index += Character.charCount(character)
    }
    return hasLatin
}

private fun pairReadings(tokens: List<ParsedToken>, readings: List<ParsedToken>): List<ParsedToken>? {
    if (readings.isEmpty() || tokens.none(ParsedToken::isTimed)) return null
    val positional = readings.size == tokens.size && readings.none(ParsedToken::isTimed)
    val starts = if (positional) emptyMap() else tokens.indices.filter { tokens[it].isTimed }.groupBy { tokens[it].begin }
    val paired = arrayOfNulls<StringBuilder>(tokens.size)
    var previous = -1
    for ((readingIndex, reading) in readings.withIndex()) {
        val index = if (positional) readingIndex else {
            if (!reading.isTimed) return null
            val sameStart = starts[reading.begin]
            when {
                sameStart == null -> tokens.indices.singleOrNull {
                    val token = tokens[it]
                    token.begin < reading.begin && reading.begin < token.end && reading.end <= token.end
                }
                sameStart.size == 1 -> sameStart[0]
                else -> sameStart.singleOrNull { tokens[it].end == reading.end }
            } ?: return null
        }
        if (index < previous) return null
        previous = index
        val text = paired[index] ?: StringBuilder().also { paired[index] = it }
        text.append(reading.text)
    }
    return tokens.mapIndexed { index, token -> paired[index]?.let { token.copy(pronunciation = it.toString()) } ?: token }
}

private fun ParsedVoice.toLyricVoice(wordTimed: Boolean, rightAligned: Boolean): LyricVoice {
    val normalized = normalizeContainerTokens(tokens, rightAligned)
    val readings = normalizeContainerTokens(pronunciationTokens, rightAligned)
    val timedReading = if (readings.isEmpty()) "" else readingText(readings)
    val completeReading = pronunciation.ifEmpty { timedReading }
    val distinctReading = if (completeReading.isNotEmpty() &&
        isDuplicatePronunciation(text.ifEmpty { readingText(normalized) }, completeReading, wordTimed)) "" else completeReading
    val paired = if (wordTimed && distinctReading.isNotEmpty() && timedReading.isNotEmpty()) {
        val clock = qrcReadingClock
        when {
            clock != null -> pairQrcReadings(normalized, readings, clock)
            // Keep the entire annotation if these TTML spans omit some of its text.
            timedReading.collapseLyricSpace() == distinctReading.collapseLyricSpace() ->
                pairReadings(normalized, readings)
            else -> null
        }?.takeIf { words ->
            // Inline readings share the main text's rows. Keep independently broken readings below.
            '\n' !in distinctReading || words.all { it.text.wordBreakPositions() == it.pronunciation.wordBreakPositions() }
        }
    } else null
    return LyricVoice(
        text = text,
        tokens = (paired ?: normalized).toLyricTokens(),
        translation = translation,
        pronunciation = if (paired == null) distinctReading else "",
        begin = begin,
        end = end,
        agent = agent,
    )
}

private fun List<ParsedToken>.toLyricTokens(): List<LyricToken> =
    map { LyricToken(it.begin, it.end, it.text, spaceAfter = it.spaceAfter, pronunciation = it.pronunciation, ruby = it.ruby) }

internal fun startsRtl(text: String): Boolean {
    var index = 0
    while (index < text.length) {
        val point = text.codePointAt(index)
        if (Character.isLetter(point)) return point in 0x0590..0x06ff
        index += Character.charCount(point)
    }
    return false
}

internal fun duetLineLayout(song: ParsedSong): List<DuetLineLayout>? {
    if (song.timing != "Word") return null
    val people = song.agents.values.count { it.type == "person" }
    if (people + song.agents.values.count { it.type == "other" } < 2) return null
    var previous = -1
    var opposite = false
    var hasOpposite = false
    val layout = song.lines.mapIndexed { index, line ->
        val type = song.agents[line.agent]?.type
        var lineOpposite = false
        if (line.agent.isNotEmpty() && type != "group" && (previous >= 0 || type == "person" || type == "other")) {
            if (previous < 0) {
                opposite = type == "other"
            } else if (line.agent != song.lines[previous].agent) {
                // The first row after the previous singer is used even when it is neutral.
                if (startsRtl(song.lines[previous].main.text) == startsRtl(song.lines[previous + 1].main.text)) opposite = !opposite
            }
            previous = index
            lineOpposite = opposite
            hasOpposite = hasOpposite || opposite
        }
        DuetLineLayout(startsRtl(line.main.text) != lineOpposite, type != "person" || people > 1)
    }
    return layout.takeIf { hasOpposite }
}
