package com.theveloper.pixelplay.data.annual

import com.theveloper.pixelplay.data.ai.AiOrchestrator
import com.theveloper.pixelplay.data.ai.AiSystemPromptType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 年度报告 AI 化（与 iOS AnnualReportAIService 对齐）：
 * 一次性把统计信息 + 逐首歌词交给现有 [AiOrchestrator]，生成总述文案、配色/树形态建议与逐歌情绪。
 *
 * 失败策略：未配置 Provider、网络失败、JSON 解析失败都返回 null，不抛异常；
 * 年报页面继续使用模板数据，保证始终可显示。
 */
@Singleton
class AnnualReportAIService @Inject constructor(
    private val aiOrchestrator: AiOrchestrator
) {
    private val fallbackPalette = AnnualReportPalette(
        bark = "#5F4132",
        leafWarm = "#FFA968",
        leafCool = "#66B494",
        accent = "#FFC24B",
        glow = "#FF7A2A"
    )

    /**
     * @param lyricsProvider 按歌曲取已存歌词（不发网络请求）；取不到返回空串即可。
     */
    suspend fun analyze(
        payload: AnnualReportPayload,
        songs: List<AnnualReportSongRef>,
        lyricsProvider: suspend (AnnualReportSongRef) -> String?
    ): AnnualReportAI? = withContext(Dispatchers.IO) {
        if (payload.totalPlays <= 0 || songs.isEmpty()) return@withContext null

        // 只分析播放最多的若干首，控制提示词长度与耗时。
        val candidates = songs.sortedByDescending { it.seconds }.take(MAX_SONGS)
        val lyricBlocks = candidates.map { ref ->
            val lyrics = runCatching { lyricsProvider(ref) }
                .getOrNull()
                .orEmpty()
                .normalizeLyrics()
            buildString {
                append("- songId=").append(ref.songId)
                append(" | ").append(ref.title).append(" / ").append(ref.artist)
                append(" | plays=").append(ref.plays)
                append('\n')
                append(lyrics.ifEmpty { "（暂无歌词，请根据歌名、歌手和播放数据推断）" })
            }
        }.joinToString("\n\n")

        val prompt = buildString {
            appendLine("你是「像素播放器」年度听歌报告的数据编辑。只输出一个 JSON 对象，不要 Markdown、不要解释。")
            appendLine("JSON 结构：")
            appendLine(
                "{\"headline\":\"不超过16字\",\"summary\":\"不超过80字\",\"keywords\":[\"3个短词\"]," +
                    "\"palette\":{\"bark\":\"#RRGGBB\",\"leafWarm\":\"#RRGGBB\",\"leafCool\":\"#RRGGBB\"," +
                    "\"accent\":\"#RRGGBB\",\"glow\":\"#RRGGBB\"},\"canopyBoost\":0.9," +
                    "\"songMoods\":[{\"songId\":\"与输入一致\",\"emotion\":\"2-6个汉字\",\"themes\":[\"1-3个短词\"]," +
                    "\"color\":\"#RRGGBB\",\"energy\":0.5,\"imagery\":\"不超过18字\"}]}"
            )
            appendLine("要求：风格克制、有画面感，不煽情，不编造数据，不提第三方平台。")
            appendLine("数据：")
            appendLine("年份：${payload.year}")
            appendLine("总时长：${payload.totalHours} 小时；播放：${payload.totalPlays} 次")
            appendLine("歌曲/歌手：${payload.uniqueSongs}/${payload.uniqueArtists}；夜间占比：${(payload.nightShare * 100).toInt()}%")
            appendLine("年度之歌：${payload.topSong?.title ?: "—"} / ${payload.topSong?.artist ?: "—"}")
            appendLine("逐首歌词与播放数据：")
            append(lyricBlocks)
        }

        val raw = runCatching {
            aiOrchestrator.generateContent(
                prompt = prompt,
                type = AiSystemPromptType.GENERAL,
                temperature = 0.7f
            )
        }.onFailure { Timber.tag(TAG).w(it, "Annual report AI unavailable") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: return@withContext null

        parse(raw, payload, candidates)
    }

    private fun parse(
        raw: String,
        payload: AnnualReportPayload,
        candidates: List<AnnualReportSongRef>
    ): AnnualReportAI? {
        val objectText = raw.extractJsonObject() ?: return null
        val obj = runCatching { JSONObject(objectText) }.getOrNull() ?: return null

        val moods = mutableListOf<AnnualReportSongMood>().apply {
            val array = obj.optJSONArray("songMoods") ?: JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val songId = item.text("songId")
                val ref = candidates.firstOrNull { it.songId == songId }
                    ?: candidates.getOrNull(index)
                    ?: continue
                add(
                    AnnualReportSongMood(
                        songId = ref.songId,
                        title = ref.title,
                        artist = ref.artist,
                        emotion = item.text("emotion").ifBlank { "未命名" },
                        themes = item.stringList("themes").take(3),
                        color = normalizeHex(item.text("color")) ?: "#FF8A4C",
                        energy = item.optEnergy(),
                        imagery = item.text("imagery")
                    )
                )
            }
        }

        val headline = obj.text("headline").ifBlank { fallbackHeadline(moods) }
        val summary = obj.text("summary").ifBlank { fallbackSummary(payload, moods) }
        val keywords = obj.stringList("keywords").take(3)
            .ifEmpty { fallbackKeywords(moods) }
        if (headline.isBlank() && summary.isBlank() && moods.isEmpty()) return null

        val paletteObject = obj.optJSONObject("palette")
        val palette = AnnualReportPalette(
            bark = normalizeHex(paletteObject?.text("bark")) ?: fallbackPalette.bark,
            leafWarm = normalizeHex(paletteObject?.text("leafWarm")) ?: fallbackPalette.leafWarm,
            leafCool = normalizeHex(paletteObject?.text("leafCool")) ?: fallbackPalette.leafCool,
            accent = normalizeHex(paletteObject?.text("accent")) ?: fallbackPalette.accent,
            glow = normalizeHex(paletteObject?.text("glow")) ?: fallbackPalette.glow
        )

        val avgEnergy = if (moods.isEmpty()) 0.5 else moods.sumOf { it.energy } / moods.size
        val defaultBoost = (0.85 + avgEnergy * 0.45).coerceIn(0.75, 1.35)
        val rawBoost = obj.optDouble("canopyBoost", defaultBoost)
        val canopyBoost = if (rawBoost.isNaN()) defaultBoost else rawBoost.coerceIn(0.75, 1.35)

        return AnnualReportAI(
            headline = headline,
            summary = summary,
            keywords = keywords,
            palette = palette,
            canopyBoost = canopyBoost,
            seed = obj.optInt("seed", makeSeed(payload.year, candidates)),
            songMoods = moods
        )
    }

    private fun fallbackHeadline(moods: List<AnnualReportSongMood>): String {
        val theme = moods.flatMap { it.themes }.firstOrNull() ?: "夜晚"
        return "这一年，你把${theme}留给了音乐"
    }

    private fun fallbackSummary(
        payload: AnnualReportPayload,
        moods: List<AnnualReportSongMood>
    ): String = "${payload.topSong?.title ?: "这些歌"} 与 ${payload.topSong?.artist ?: "他们"} 构成了你的 ${payload.year}。"

    private fun fallbackKeywords(moods: List<AnnualReportSongMood>): List<String> {
        val result = LinkedHashSet<String>()
        moods.forEach { mood ->
            mood.themes.forEach { theme ->
                if (result.size < 3) result.add(theme)
            }
        }
        return if (result.isEmpty()) listOf("夜里", "回声", "循环") else result.take(3)
    }

    private fun makeSeed(year: Int, songs: List<AnnualReportSongRef>): Int {
        val ids = songs.joinToString("|") { it.songId }
        var hash = 0
        for (ch in ids) {
            hash = (hash * 31 + ch.code) and 0x7FFFFFFF
        }
        return year * 10000 + hash % 9999
    }

    // ── JSON 辅助 ────────────────────────────────────────────────────

    private fun String.extractJsonObject(): String? {
        var text = trim()
        if (text.contains("```")) {
            text = text.replace("```json", "").replace("```", "").trim()
        }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return text.substring(start, end + 1)
    }

    private fun JSONObject.text(key: String): String {
        if (!has(key) || isNull(key)) return ""
        return optString(key, "").trim()
    }

    private fun JSONObject.stringList(key: String): List<String> {
        val array = optJSONArray(key) ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val value = array.optString(index, "").trim()
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private fun JSONObject.optEnergy(): Double {
        if (!has("energy") || isNull("energy")) return 0.5
        val raw = optDouble("energy", 0.5)
        if (raw.isNaN()) return 0.5
        return if (raw > 1.0) (raw / 100.0).coerceIn(0.0, 1.0) else raw.coerceIn(0.0, 1.0)
    }

    private fun normalizeHex(raw: String?): String? {
        var value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (!value.startsWith("#")) value = "#$value"
        if (value.length != 7) return null
        val hex = value.substring(1)
        if (hex.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
        return "#${hex.uppercase(Locale.US)}"
    }

    private fun String.normalizeLyrics(): String {
        if (isBlank()) return ""
        val stripped = replace(Regex("\\[\\d{1,2}:\\d{2}(\\.\\d{1,3})?\\]"), "")
            .replace(Regex("\\[[a-zA-Z]+:[^\\]]*\\]"), "")
            .replace("\r", "\n")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        return stripped.take(1200)
    }

    private companion object {
        const val TAG = "AnnualReportAI"
        const val MAX_SONGS = 8
    }
}
