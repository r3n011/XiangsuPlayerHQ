package com.theveloper.pixelplay.presentation.share

internal object ShareCardText {
    const val MAX_LINE_CHARS = 160
    private const val ELLIPSIS = "…"
    private val WHITESPACE = Regex("\\s+")

    fun normalize(text: String): String = text.replace(WHITESPACE, " ").trim()

    fun cardLines(
        lines: List<String>,
        maxLines: Int = Int.MAX_VALUE,
        maxChars: Int = MAX_LINE_CHARS,
    ): List<String> = lines.asSequence()
        .map(::normalize)
        .filter { it.isNotEmpty() }
        .take(maxLines)
        .map { truncateAtWord(it, maxChars) }
        .toList()

    fun truncateAtWord(text: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (text.length <= maxChars) return text
        val room = maxChars - ELLIPSIS.length
        if (room <= 0) return ELLIPSIS
        val cut = text.take(room)
        val lastSpace = cut.lastIndexOf(' ')
        val base = if (lastSpace >= room / 2) cut.substring(0, lastSpace) else cut
        return base.trimEnd(' ', ',', ';', ':', '-', '–', '—') + ELLIPSIS
    }
}
