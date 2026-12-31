package io.github.zennmn.lyrickt

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.StringReader
import kotlin.math.roundToLong

private const val APPLE_NS = "http://music.apple.com/lyric-ttml-internal"
private const val META_NS = "http://www.w3.org/ns/ttml#metadata"
private const val STYLING_NS = "http://www.w3.org/ns/ttml#styling"
private const val XML_NS = "http://www.w3.org/XML/1998/namespace"
private const val INVALID_XML = "无法解析 TTML：XML 格式不正确"
private val timeField = Regex("[0-9]+(?:\\.[0-9]+)?")
private val script = Regex("[a-z]{4}")
private val region = Regex("[a-z]{2}|[0-9]{3}")

private sealed interface TtmlChild {
    class Text(val value: String) : TtmlChild {
        // In flowing TTML text, source line feeds are whitespace. Only br forces a new row.
        val inlineText get() = value.replace('\n', ' ')
    }
}

private data class AttributeName(val namespace: String, val name: String)

private val rubyAttribute = AttributeName(STYLING_NS, "ruby")

private class TtmlElement(
    val namespace: String,
    val name: String,
    private val attributes: Map<AttributeName, String>,
) : TtmlChild {
    val children = ArrayList<TtmlChild>()

    fun attr(name: String, namespace: String = "", fallback: String = ""): String =
        attributes[AttributeName(namespace, name)]?.ifEmpty { fallback } ?: fallback

    val role: String get() = attr("role", META_NS)
    val isLineBreak: Boolean get() = name == "br" && (namespace.isEmpty() || namespace == "http://www.w3.org/ns/ttml")
    val rubyRole: String? = attributes[rubyAttribute]
    val isRubyAnnotation: Boolean get() = rubyRole == "text" || rubyRole == "textContainer" || rubyRole == "delimiter"

    fun first(name: String): TtmlElement? = children.firstNotNullOfOrNull {
        (it as? TtmlElement)?.takeIf { element -> element.name == name }
    }

    fun elements(name: String): List<TtmlElement> = children.mapNotNull {
        (it as? TtmlElement)?.takeIf { element -> element.name == name }
    }

    fun appendText(out: StringBuilder, inline: Boolean = false) {
        if (isLineBreak) {
            out.append('\n')
            return
        }
        val rubyBases = rubyRole == "container" || rubyRole == "baseContainer"
        for (child in children) when (child) {
            is TtmlChild.Text -> if (!rubyBases || !child.value.isLyricBlank()) out.append(if (inline) child.inlineText else child.value) else Unit
            is TtmlElement -> if (!child.isRubyAnnotation) child.appendText(out, inline)
        }
    }

    fun textContent(inline: Boolean = false): String = buildString { appendText(this, inline) }
}

private suspend fun readTtml(xml: String): TtmlElement {
    val context = currentCoroutineContext()
    val stack = ArrayList<TtmlElement>()
    var root: TtmlElement? = null
    val text = StringBuilder()
    fun flushText() {
        if (text.isEmpty()) return
        val element = stack.lastOrNull()
        if (element == null) {
            require(text.all { it == ' ' || it == '\t' || it == '\r' || it == '\n' }) { INVALID_XML }
        } else {
            element.children.add(TtmlChild.Text(text.toString()))
        }
        text.setLength(0)
    }
    try {
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            if (getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            if (getFeature(XmlPullParser.FEATURE_VALIDATION)) setFeature(XmlPullParser.FEATURE_VALIDATION, false)
            setInput(StringReader(xml))
        }
        var events = 0
        while (true) {
            if (++events % 256 == 0) context.ensureActive()
            val event = parser.nextToken()
            if (event == XmlPullParser.TEXT || event == XmlPullParser.ENTITY_REF || event == XmlPullParser.CDSECT) {
                if (event == XmlPullParser.CDSECT) require(stack.isNotEmpty()) { INVALID_XML }
                text.append(requireNotNull(parser.text) { INVALID_XML })
                continue
            }
            flushText()
            when (event) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG -> {
                    // Namespace-aware readers omit xmlns attributes from attributeCount.
                    val namespaceStart = parser.getNamespaceCount(parser.depth - 1)
                    val namespaceEnd = parser.getNamespaceCount(parser.depth)
                    for (i in namespaceStart until namespaceEnd) {
                        for (j in namespaceStart until i) {
                            require(parser.getNamespacePrefix(i) != parser.getNamespacePrefix(j)) { INVALID_XML }
                        }
                    }
                    val attributes = HashMap<AttributeName, String>(parser.attributeCount * 2)
                    for (i in 0 until parser.attributeCount) {
                        val name = AttributeName(parser.getAttributeNamespace(i).orEmpty(), parser.getAttributeName(i))
                        require(attributes.put(name, parser.getAttributeValue(i)) == null) { INVALID_XML }
                    }
                    val element = TtmlElement(parser.namespace.orEmpty(), parser.name, attributes)
                    require(element.name != "parsererror" || parser.prefix != null) { INVALID_XML }
                    if (stack.isEmpty()) {
                        require(root == null && element.name == "tt") { INVALID_XML }
                        root = element
                    } else {
                        stack.last().children.add(element)
                    }
                    stack.add(element)
                }
                XmlPullParser.END_TAG -> stack.removeAt(stack.lastIndex)
            }
        }
    } catch (e: XmlPullParserException) {
        throw IllegalArgumentException(INVALID_XML, e)
    } catch (e: IOException) {
        throw IllegalArgumentException(INVALID_XML, e)
    }
    return requireNotNull(root) { INVALID_XML }
}

private fun parseTime(value: String): Long {
    fun numeric(field: String): Double {
        require(timeField.matches(field)) { "无效的时间：$value" }
        return field.toDouble()
    }
    val text = value.trimLyricSpace()
    val millis = when {
        text.endsWith("ms") -> numeric(text.dropLast(2))
        text.endsWith('s') -> numeric(text.dropLast(1)) * 1_000
        text.endsWith('m') -> numeric(text.dropLast(1)) * 60_000
        text.endsWith('h') -> numeric(text.dropLast(1)) * 3_600_000
        ':' !in text -> numeric(text) * 1_000
        else -> {
            val fields = text.split(':')
            require(fields.size <= 3) { "无效的时间：$value" }
            fields.fold(0.0) { seconds, field -> seconds * 60 + numeric(field) } * 1_000
        }
    }
    require(millis <= MAX_SAFE_LYRIC_INTEGER) { "无效的时间：$value" }
    return millis.roundToLong()
}

private fun optionalTime(value: String): Long? = if (value.isEmpty()) null else {
    try {
        parseTime(value)
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun languageParts(value: String): List<String> =
    value.trimLyricSpace().replace('_', '-').lowercase().split('-').filter(String::isNotEmpty)

private fun List<String>.languageSubtags(): List<String> = drop(1).takeWhile { it.length > 1 }

private fun List<String>.languageRegion(): String? = languageSubtags().firstOrNull(region::matches)

internal fun List<String>.languageScript(): String? {
    val explicit = languageSubtags().firstOrNull(script::matches)
    if (explicit != null || firstOrNull() != "zh") return explicit
    return when (languageRegion()) {
        "cn", "sg" -> "hans"
        "tw", "hk", "mo" -> "hant"
        else -> null
    }
}

private fun languageRank(candidate: String, preferred: List<String>): Int {
    val parts = languageParts(candidate)
    if (preferred.isEmpty() || parts.isEmpty()) return 0
    if (parts == preferred) return 6
    if (parts.first() != preferred.first()) return 0
    val candidateScript = parts.languageScript()
    val preferredScript = preferred.languageScript()
    val sameRegion = parts.languageRegion()?.let { it == preferred.languageRegion() } == true
    if (candidateScript != null && preferredScript != null) {
        if (candidateScript != preferredScript) return 1
        return if (sameRegion) 5 else 4
    }
    return if (sameRegion) 3 else 2
}

private fun chooseLanguage(items: List<TtmlElement>, preferred: List<String>): TtmlElement? =
    items.maxByOrNull { languageRank(it.attr("lang", XML_NS), preferred) }

private fun replacementLanguageMatches(candidate: String, preferred: List<String>): Boolean {
    val parts = languageParts(candidate)
    if (parts.isEmpty()) return true
    if (parts.first() != preferred.firstOrNull()) return false
    val candidateScript = parts.languageScript()
    val preferredScript = preferred.languageScript()
    return candidateScript == null || preferredScript == null || candidateScript == preferredScript
}

private class LocalizedRecords(node: TtmlElement?) {
    val metadata = ParsedAnnotation(
        node?.attr("lang", XML_NS).orEmpty(),
        node?.attr("type").orEmpty(),
        node?.attr("automaticallyCreated") == "true",
    )
    val entries = node?.elements("text")?.associateBy { it.attr("for") }.orEmpty()
}

private fun TtmlElement?.inlineRole(role: String, preferred: List<String>): TtmlElement? =
    chooseLanguage(this?.elements("span")?.filter { it.role == role }.orEmpty(), preferred)

private fun String.collapseTtmlLines(): String =
    if ('\n' in this) split('\n').joinToString("\n") { it.collapseLyricSpace() } else collapseLyricSpace()

private fun TtmlElement.translationText(): String {
    val raw = textContent()
    if ('\n' in raw) {
        val inline = textContent(inline = true)
        if ('\n' in inline) return inline.collapseTtmlLines()
    }
    return raw.trimLyricSpace()
}

private fun TtmlElement?.textWithoutRoles(): String {
    if (this == null) return ""
    return buildString {
        for (child in children) when (child) {
            is TtmlChild.Text -> append(child.inlineText)
            is TtmlElement -> if (child.role.isEmpty() && !child.isRubyAnnotation) child.appendText(this, inline = true) else Unit
        }
    }.collapseTtmlLines()
}

private fun TtmlElement?.wordSpans(): List<ParsedToken> {
    if (this == null) return emptyList()
    val tokens = ArrayList<ParsedToken>(children.size)
    var hasLyricSpan = false
    for (child in children) when (child) {
        is TtmlChild.Text -> tokens.add(ParsedToken(0, 0, child.inlineText, child.value.isLyricBlank()))
        is TtmlElement -> if (child.isLineBreak) {
            tokens.add(ParsedToken(0, 0, "\n", whitespace = true))
        } else if (child.name == "span" && child.role.isEmpty() && !child.isRubyAnnotation) {
            val ruby = child.rubyContainer()
            val token = if (ruby != null) {
                child.rubyToken(ruby).takeUnless { it.whitespace } ?: continue
            } else {
                val text = child.textContent(inline = true)
                ParsedToken(parseTime(child.attr("begin", fallback = "0")), parseTime(child.attr("end", fallback = "0")), text, text.isLyricBlank())
            }
            tokens.add(token)
            if (!token.whitespace) hasLyricSpan = true
        } else Unit
    }
    return if (hasLyricSpan) tokens else emptyList()
}

private fun TtmlElement.rubyContainer(): TtmlElement? {
    if (rubyRole == "container") return this
    val child = children.singleOrNull {
        it is TtmlElement || it is TtmlChild.Text && !it.value.isLyricBlank()
    } as? TtmlElement ?: return null
    return if (child.name == "span" && child.role.isEmpty()) child.rubyContainer() else null
}

private fun MutableList<LyricRuby>.addRubyText(element: TtmlElement) {
    when (element.rubyRole) {
        "text" -> {
            val text = element.textContent().trimLyricSpace()
            if (text.isNotEmpty()) add(LyricRuby(text, optionalTime(element.attr("begin")), optionalTime(element.attr("end"))))
        }
        "textContainer" -> for (child in element.children) if (child is TtmlElement) addRubyText(child)
    }
}

private fun TtmlElement.explicitRubyBounds(): Pair<Long, Long>? {
    val begin = optionalTime(attr("begin")) ?: return null
    val end = optionalTime(attr("end")) ?: return null
    return if (end > begin) begin to end else null
}

private fun TtmlElement.rubyToken(container: TtmlElement): ParsedToken {
    val text = textContent(inline = true)
    val ruby = buildList {
        for (child in container.children) if (child is TtmlElement) addRubyText(child)
    }
    val bounds = explicitRubyBounds() ?: container.takeUnless { it === this }?.explicitRubyBounds()
    if (bounds != null) return ParsedToken(bounds.first, bounds.second, text, text.isLyricBlank(), ruby = ruby)

    var begin = Long.MAX_VALUE
    var end = Long.MIN_VALUE
    for (fragment in ruby) {
        val fragmentBegin = fragment.begin ?: continue
        val fragmentEnd = fragment.end ?: continue
        if (fragmentEnd < fragmentBegin) continue
        begin = minOf(begin, fragmentBegin)
        end = maxOf(end, fragmentEnd)
    }
    return ParsedToken(if (begin <= end) begin else 0L, if (begin <= end) end else 0L, text, text.isLyricBlank(), ruby = ruby)
}

internal fun finalLyricParenthesisGroup(text: String): IntRange? {
    val close = text.indexOfLast { !it.isLyricSpace() }
    if (close < 0 || text[close] != ')' && text[close] != '）') return null
    val stack = StringBuilder()
    var open = -1
    for (index in 0..close) when (val ch = text[index]) {
        '(', '（' -> {
            if (stack.isEmpty()) open = index
            stack.append(if (ch == '(') ')' else '）')
        }
        ')', '）' -> {
            if (stack.isEmpty() || stack.last() != ch) return null
            stack.setLength(stack.length - 1)
            if (index == close && stack.isEmpty() && !text.substring(open + 1, close).isLyricBlank()) return open..close
        }
    }
    return null
}

private fun backingWrapper(text: String): IntRange? =
    finalLyricParenthesisGroup(text)?.takeIf { text.substring(0, it.first).isLyricBlank() }

internal fun unwrapBackingText(text: String): String = backingWrapper(text)?.let {
    text.substring(it.first + 1, it.last).trimLyricSpace()
} ?: text

internal fun unwrapBackingTokens(tokens: List<ParsedToken>): List<ParsedToken> {
    val first = tokens.firstNotNullOfOrNull { token -> token.text.firstOrNull { !it.isLyricSpace() } }
    if (first != '(' && first != '（') return tokens
    val group = backingWrapper(tokens.joinToString("") { it.text }) ?: return tokens
    var from = 0
    return tokens.map { token ->
        var value = token.text
        val until = from + value.length
        if (group.last in from until until) value = value.removeRange(group.last - from, group.last - from + 1)
        if (group.first in from until until) value = value.removeRange(group.first - from, group.first - from + 1)
        from = until
        if (value === token.text) token else token.copy(text = value)
    }
}

private fun ParsedVoice.setQrcBounds(node: TtmlElement, fallbackBegin: Long, fallbackEnd: Long) {
    val begin = optionalTime(node.attr("begin"))
    val end = optionalTime(node.attr("end"))
    if (begin != null && end != null && end >= begin) {
        qrcBegin = begin
        qrcEnd = end
        return
    }
    var minimum = Long.MAX_VALUE
    var maximum = Long.MIN_VALUE
    for (token in tokens) if (token.isTimed && !token.whitespace && token.begin in 0..MAX_SAFE_LYRIC_INTEGER && token.end in token.begin..MAX_SAFE_LYRIC_INTEGER) {
        minimum = minOf(minimum, token.begin)
        maximum = maxOf(maximum, token.end)
    }
    qrcBegin = if (minimum == Long.MAX_VALUE) fallbackBegin else minimum
    qrcEnd = if (maximum == Long.MIN_VALUE) fallbackEnd else maximum
}

private fun voice(
    node: TtmlElement?,
    translationNode: TtmlElement?,
    romanizationNode: TtmlElement?,
    preferred: List<String>,
): ParsedVoice {
    val translation = translationNode ?: node.inlineRole("x-translation", preferred)
    val romanization = romanizationNode ?: node.inlineRole("x-roman", preferred)
    return ParsedVoice(
        text = node.textWithoutRoles(),
        tokens = node.wordSpans(),
        translation = translation?.translationText().orEmpty(),
        pronunciation = romanization.textWithoutRoles(),
        pronunciationTokens = romanization.wordSpans(),
        begin = node?.attr("begin")?.let(::optionalTime),
        end = node?.attr("end")?.let(::optionalTime),
        agent = node?.attr("agent", META_NS)?.takeIf(String::isNotBlank),
    )
}

internal suspend fun parseNativeTtml(xml: String, preferredLanguage: String, qrcBackgroundTiming: Boolean = false): ParsedSong {
    val context = currentCoroutineContext()
    val root = readTtml(xml)
    val body = requireNotNull(root.first("body")) { "TTML 缺少 body" }
    val head = root.first("head")
    val headMetadata = head?.first("metadata")
    val metadata = headMetadata?.first("iTunesMetadata")
    val agents = LinkedHashMap<String, ParsedAgent>()
    for (agent in head?.elements("agent").orEmpty() + headMetadata?.elements("agent").orEmpty()) {
        if (agent.namespace != META_NS) continue
        val id = agent.attr("id", XML_NS)
        if (id.isEmpty()) continue
        val name = agent.elements("name").firstOrNull { it.namespace == META_NS }?.textContent()?.trimLyricSpace().orEmpty()
        agents[id] = ParsedAgent(agent.attr("type"), name)
    }

    val preferred = languageParts(preferredLanguage)
    val translationNodes = ArrayList<TtmlElement>()
    for (block in headMetadata?.elements("iTunesMetadata").orEmpty()) {
        for (group in block.elements("translations")) {
            translationNodes.addAll(group.elements("translation"))
        }
    }
    val (replacements, translations) = translationNodes.partition { it.attr("type") == "replacement" }
    val translation = LocalizedRecords(chooseLanguage(translations, preferred))
    val compatibleReplacements = replacements.filter { replacementLanguageMatches(it.attr("lang", XML_NS), preferred) }
    val replacement = LocalizedRecords(chooseLanguage(compatibleReplacements, preferred))
    val pronunciation = LocalizedRecords(chooseLanguage(metadata?.first("transliterations")?.elements("transliteration").orEmpty(), preferred))

    val audioOffsets = LinkedHashMap<String, Long>()
    for (audio in metadata?.elements("audio").orEmpty()) {
        val name = audio.attr("role")
        val value = audio.attr("lyricOffset").trimLyricSpace()
        val millis = value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { (it * 1000).roundToLong() }
            ?: optionalTime(value.removePrefix("-"))?.let { if (value.startsWith('-')) -it else it }
        // Preserve document order even for repeated roles. An unlabelled audio element is valid.
        audioOffsets.remove(name)
        audioOffsets[name] = millis?.takeIf { it in -MAX_SAFE_LYRIC_INTEGER..MAX_SAFE_LYRIC_INTEGER } ?: 0L
    }

    val lines = ArrayList<ParsedLine>()
    var hasLyricSection = false
    val sections = body.elements("div").mapIndexed { sectionIndex, section ->
        val sectionBegin = parseTime(section.attr("begin", fallback = "0"))
        val sectionEnd = parseTime(section.attr("end", fallback = "0"))
        val sectionLines = section.elements("p").mapIndexed { lineIndex, paragraph ->
            context.ensureActive()
            val rawBegin = paragraph.attr("begin")
            val rawEnd = paragraph.attr("end")
            val begin = parseTime(rawBegin.ifEmpty { "0" })
            val end = parseTime(rawEnd.ifEmpty { "0" })
            val hasParagraphTiming = rawBegin.isNotEmpty() && rawEnd.isNotEmpty() && end > begin
            val sourceKey = paragraph.attr("key", APPLE_NS)
            val key = sourceKey.ifEmpty { "$sectionIndex:$lineIndex" }
            val translationNode = translation.entries[key] ?: paragraph.inlineRole("x-translation", preferred)
            val pronunciationNode = pronunciation.entries[key] ?: paragraph.inlineRole("x-roman", preferred)
            val backgroundNode = paragraph.elements("span").firstOrNull { it.role == "x-bg" }
            val backgroundTranslations = translationNode?.elements("span")?.filter { it.role == "x-bg" }.orEmpty()
            val background = voice(
                backgroundNode,
                backgroundTranslations.firstOrNull { it.textWithoutRoles().isNotEmpty() },
                pronunciationNode?.elements("span")?.firstOrNull { it.role == "x-bg" && it.textWithoutRoles().isNotEmpty() },
                preferred,
            )
            val main = voice(paragraph, translationNode, pronunciationNode, preferred)
            if (qrcBackgroundTiming && backgroundNode != null) background.setQrcBounds(backgroundNode, begin, end)
            if (backgroundTranslations.isNotEmpty()) main.translation = translationNode.textWithoutRoles()
            replacement.entries[key]?.let { node ->
                main.text = node.textWithoutRoles()
                main.tokens = node.wordSpans()
                node.elements("span").firstOrNull { it.role == "x-bg" }?.let {
                    background.text = it.textWithoutRoles()
                    background.tokens = it.wordSpans()
                }
            }
            background.text = unwrapBackingText(background.text)
            background.tokens = unwrapBackingTokens(background.tokens)
            background.pronunciation = unwrapBackingText(background.pronunciation)
            background.pronunciationTokens = unwrapBackingTokens(background.pronunciationTokens)
            background.translation = unwrapBackingText(background.translation)
            if (background.text.isNotEmpty() && backgroundTranslations.isEmpty() && background.translation.isEmpty()) {
                finalLyricParenthesisGroup(main.translation)?.let { group ->
                    val mainText = main.translation.substring(0, group.first).trimLyricSpace()
                    if (mainText.isNotEmpty()) {
                        background.translation = main.translation.substring(group.first + 1, group.last).trimLyricSpace()
                        main.translation = mainText
                    }
                }
            }
            ParsedLine(begin, end, main, background, begin.takeIf { hasParagraphTiming },
                end.takeIf { hasParagraphTiming }, sourceKey, paragraph.attr("agent", META_NS),
                sectionBreakBefore = hasLyricSection && lineIndex == 0)
                .also(lines::add)
        }
        if (!hasLyricSection) {
            hasLyricSection = sectionLines.any { it.main.hasLyricContent() || it.background.hasLyricContent() }
        }
        ParsedSection(sectionBegin, sectionEnd, section.attr("songPart", APPLE_NS, "Verse").lowercase(), sectionLines)
    }
    val timing = root.attr("timing", APPLE_NS).ifEmpty {
        when {
            lines.any { line -> line.main.tokens.any { !it.whitespace } || line.background.tokens.any { !it.whitespace } } -> "Word"
            lines.any { it.begin != 0L || it.end != 0L } -> "Line"
            else -> "None"
        }
    }
    val duration = parseTime(body.attr("dur", fallback = "0")).takeUnless { it == 0L } ?: (lines.maxOfOrNull { it.end } ?: 0L)
    return ParsedSong(
        timing, duration, lines, sections, agents,
        credits = metadata?.first("songwriters")?.elements("songwriter")?.map { it.textWithoutRoles() }.orEmpty(),
        audioOffsets = audioOffsets,
        translation = translation.metadata,
        pronunciation = pronunciation.metadata,
        language = root.attr("lang", XML_NS, "en"),
        authors = head?.elements("meta")?.filter { it.attr("key") == "ttmlAuthorGithubLogin" }?.map { it.attr("value") }.orEmpty(),
    )
}

/** Annotation tracks that are paired onto TTML lines by the optional QRC enrichment pass. */
public data class LyricAnnotationSet(
    val romanization: String? = null,
    val translation: String? = null,
)

public data class TtmlLyricsOptions(
    val preferredLanguage: String = "zh-Hans",
    /** Uses span begin/end bounds rather than paragraph bounds for XBG timing. */
    val backgroundTimingFromNode: Boolean = false,
    val annotations: LyricAnnotationSet = LyricAnnotationSet(),
)

/** Apple Music TTML parser returning the stable renderer model. */
public object TtmlLyricsParser {
    public suspend fun parse(xml: String, preferredLanguage: String = "zh-Hans"): LyricSong =
        parse(xml, TtmlLyricsOptions(preferredLanguage = preferredLanguage))

    public suspend fun parse(xml: String, options: TtmlLyricsOptions): LyricSong {
        val song = parseNativeTtml(
            xml,
            options.preferredLanguage,
            qrcBackgroundTiming = options.backgroundTimingFromNode,
        )
        applyQrcAnnotations(song, options.annotations.romanization, options.annotations.translation)
        return song.toLyricSong()
    }
}
