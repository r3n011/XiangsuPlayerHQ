package com.theveloper.pixelplay.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/** 一条 Bing 搜索结果。 */
data class WebSearchResult(
    val title: String,
    val url: String,
    val snippet: String
)

/**
 * 基于必应网页搜索结果的三方轻量联网搜索（无 API Key）。
 *
 * 直接抓取 `https://www.bing.com/search` 的 HTML，解析 `b_algo` 结果块得到
 * 标题 / 链接 / 摘要，供 AI 助手做科普、背景补充等联网能力使用。
 * 解析足够健壮：抓不到字段时跳过该条，极端情况返回空列表由上层兜底提示。
 */
@Singleton
class WebSearchService @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    companion object {
        private const val TAG = "WebSearch"
        private const val BING_URL = "https://www.bing.com/search"
        private val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
        private val TAG_RE = Regex("<[^>]*>")
        private val ENTITY_RE =
            Regex("&(nbsp|amp|lt|gt|quot|apos|ensp|emsp|thinsp|mdash|ndash|hellip|middot|rsquo|lsquo|rdquo|ldquo|bull|copy);")
        private val NUMERIC_ENTITY_RE = Regex("&#(x?[0-9a-fA-F]+);")
        private val WHITESPACE_RE = Regex("[\\s\\u00a0\\u2000-\\u200a\\u202f\\u205f\\u3000]+")
        private const val EN_SPACE = " "
        private const val EM_SPACE = " "
        private const val THIN_SPACE = " "
    }

    /**
     * 搜索并返回前 [count] 条结果；请求失败或无结果时返回空列表。
     */
    suspend fun search(query: String, count: Int = 5): List<WebSearchResult> {
        if (query.isBlank()) return emptyList()
        return withContext(Dispatchers.IO) {
            try {
                val url = "$BING_URL?q=${URLEncoder.encode(query, "UTF-8")}&setlang=zh-hans&mkt=zh-CN"
                val request = Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", USER_AGENT)
                    .addHeader("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .build()
                val body = runCatching {
                    okHttpClient.newCall(request).execute().use { resp ->
                        if (!resp.isSuccessful) null else resp.body?.string()
                    }
                }.getOrNull() ?: return@withContext emptyList()
                parseResults(body, count)
            } catch (t: Throwable) {
                Timber.tag(TAG).w(t, "search failed: $query")
                emptyList()
            }
        }
    }

    /** 从必应 HTML 中抽取 b_algo 结果块。 */
    private fun parseResults(html: String, count: Int): List<WebSearchResult> {
        val result = ArrayList<WebSearchResult>()
        // 用 b_algo 作为切分点逐块解析（parts[0] 是前导内容，跳过）
        val parts = html.split("<li class=\"b_algo\"")
        for (i in 1 until parts.size) {
            if (result.size >= count) break
            val block = parts[i]
            val anchor = extractAnchor(block) ?: continue
            val snippet = extractSnippet(block)
            result.add(WebSearchResult(anchor.title, anchor.url, snippet))
        }
        return result
    }

    private data class Anchor(val title: String, val url: String)

    /**
     * 从结果块里取结果标题链接。
     *
     * 必应现在的结果块里 `<a>` 的属性顺序不固定（`class` / `aria-label` 在前、
     * `href` 在后），而且块内第一个 `<a>` 往往是站点图标（内部只有 `<div>`，
     * 没有可读标题）—— 所以不能假设 `<a href="http` 紧贴标签开头。
     * 优先取 `<h2>` 里的主结果链接，再回退到任意第一个带 http 链接的 `<a>`。
     */
    private fun extractAnchor(block: String): Anchor? {
        val h2Start = block.indexOf("<h2")
        if (h2Start >= 0) {
            val h2End = block.indexOf("</h2>", h2Start)
            val region = if (h2End > h2Start) block.substring(h2Start, h2End) else block.substring(h2Start)
            anchorIn(region)?.let { return it }
        }
        var from = 0
        while (true) {
            val aStart = block.indexOf("<a", from)
            if (aStart < 0) return null
            anchorIn(block.substring(aStart))?.let { return it }
            from = aStart + 2
        }
    }

    /** 取区域内第一个可用的 `<a>`；链接不属于该标签或锚文本为空时返回 null。 */
    private fun anchorIn(region: String): Anchor? {
        val aStart = region.indexOf("<a")
        if (aStart < 0) return null
        val frag = region.substring(aStart)

        val gt = frag.indexOf('>')
        if (gt < 0) return null

        // href 必须落在这个 <a> 自己的开标签里，否则会串到后面的链接上去
        val hrefMarker = "href=\""
        val hrefAt = frag.indexOf(hrefMarker)
        if (hrefAt < 0 || hrefAt > gt) return null
        val urlStart = hrefAt + hrefMarker.length
        val urlEnd = frag.indexOf('"', urlStart)
        if (urlEnd < 0) return null
        val url = frag.substring(urlStart, urlEnd)
        if (!url.startsWith("http")) return null

        val aClose = frag.indexOf("</a>", gt)
        if (aClose < 0) return null
        val title = cleanText(frag.substring(gt + 1, aClose))
        if (title.isBlank()) return null
        return Anchor(title, url)
    }

    private fun extractSnippet(block: String): String {
        val pStart = block.indexOf("<p")
        if (pStart < 0) return ""
        val pEnd = block.indexOf("</p>", pStart)
        if (pEnd < 0) return ""
        return cleanText(block.substring(pStart, pEnd))
    }

    /** 去除 HTML 标签、还原常用实体（含 `&#0183;` 这类数字实体）、压缩空白。 */
    private fun cleanText(raw: String): String {
        var s = TAG_RE.replace(raw, " ")
        s = ENTITY_RE.replace(s) {
            when (it.groupValues[1]) {
                "nbsp" -> " "
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "ensp" -> EN_SPACE
                "emsp" -> EM_SPACE
                "thinsp" -> THIN_SPACE
                "mdash" -> "—"
                "ndash" -> "–"
                "hellip" -> "…"
                "middot" -> "·"
                "rsquo" -> "’"
                "lsquo" -> "‘"
                "rdquo" -> "”"
                "ldquo" -> "“"
                "bull" -> "•"
                "copy" -> "©"
                else -> it.value
            }
        }
        s = NUMERIC_ENTITY_RE.replace(s) {
            val digits = it.groupValues[1]
            val code = if (digits.startsWith("x") || digits.startsWith("X")) {
                digits.substring(1).toIntOrNull(16)
            } else {
                digits.toIntOrNull()
            }
            if (code == null || code < 0x20 || code > 0x10FFFF) it.value
            else runCatching { String(Character.toChars(code)) }.getOrElse { _ -> it.value }
        }
        return s.replace(WHITESPACE_RE, " ").trim()
    }
}
