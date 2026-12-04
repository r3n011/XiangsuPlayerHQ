package com.theveloper.pixelplay.data.network.lyrics.providers

import com.theveloper.pixelplay.utils.MultiLangRomanizer
import java.io.File
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

internal enum class LyricsMatchMode {
    AUTOMATIC,
    CANDIDATE,
}

data class ScoredLyricsCandidate(
    val candidate: LyricsProviderCandidate,
    val score: Int,
)

/**
 * 跨来源歌词候选评分。
 *
 * 先做硬门槛（版本描述、时长、标题、歌手），再按
 * 逐字 > 同步 > 分数 > 来源顺序 > 时长差 排序。
 */
internal object LyricsMatchScorer {

    private val BRACKETED_QUALIFIER_REGEX = Regex(
        """[\(\[\{\uFF08\uFF3B\uFF5B\u3010\u300E\u300C\u3014\u3008\u300A]([^)\]\}\uFF09\uFF3D\uFF5D\u3011\u300F\u300D\u3015\u3009\u300B]*)[\)\]\}\uFF09\uFF3D\uFF5D\u3011\u300F\u300D\u3015\u3009\u300B]"""
    )
    private val FEATURE_QUALIFIER_REGEX = Regex("""\b(feat(?:uring)?|ft)\.?\b""", RegexOption.IGNORE_CASE)
    private val TITLE_SEPARATOR_REGEX = Regex("""\s*[-\u2013\u2014:\uFF0D\u00B7\u30FB]\s*""")
    private val TIMING_VARIANT_KEYWORDS = setOf(
        "remix", "mix", "mashup", "bootleg", "edit", "extended", "radio", "club",
        "vip", "dub", "live", "acoustic", "unplugged", "sped", "slowed", "nightcore",
        "instrumental", "karaoke", "cover", "demo", "version", "rework", "flip", "refix"
    )
    private val TITLE_DROP_QUALIFIERS = setOf(
        "explicit", "clean", "mono", "stereo", "official audio", "official video"
    )
    private val UNKNOWN_ARTISTS = setOf(
        "", "<unknown>", "unknown", "unknown artist", "various artists", "various"
    )
    private val ARTIST_CONNECTOR_TOKENS = setOf(
        "feat", "featuring", "ft", "and", "with", "x", "vs", "the"
    )

    fun rankCandidates(
        query: LyricsQuery,
        candidates: List<LyricsProviderCandidate>,
        mode: LyricsMatchMode,
        providerOrder: List<LyricsProviderId> = LyricsProviderId.DEFAULT_ORDER,
    ): List<ScoredLyricsCandidate> {
        val songDurationSec = query.durationSec ?: 0.0
        val orderMap = providerOrder.withIndex().associate { it.value to it.index }

        return candidates
            .mapNotNull { candidate ->
                val score = scoreCandidate(query, candidate, mode, songDurationSec) ?: return@mapNotNull null
                ScoredLyricsCandidate(candidate, score)
            }
            .sortedWith(
                compareByDescending<ScoredLyricsCandidate> { it.candidate.hasWordSync }
                    .thenByDescending { it.candidate.hasSyncedContent }
                    .thenByDescending { it.score }
                    .thenBy { orderMap[it.candidate.providerId] ?: Int.MAX_VALUE }
                    .thenBy {
                        val candidateDuration = it.candidate.durationSec
                        if (candidateDuration != null && songDurationSec > 0.0) {
                            abs(candidateDuration - songDurationSec)
                        } else {
                            Double.MAX_VALUE
                        }
                    }
            )
    }

    fun scoreCandidate(
        query: LyricsQuery,
        candidate: LyricsProviderCandidate,
        mode: LyricsMatchMode,
        songDurationSeconds: Double = query.durationSec ?: 0.0,
    ): Int? {
        if (candidate.rawLyrics.isBlank()) return null
        if (!variantDescriptorsCompatible(query, candidate.title)) return null

        val candidateDuration = candidate.durationSec?.takeIf { it > 0.0 }
        val durationScore: Int = if (songDurationSeconds > 0.0 && candidateDuration != null) {
            val tolerance = durationToleranceSeconds(songDurationSeconds, candidate.hasSyncedContent, mode)
            val diff = abs(candidateDuration - songDurationSeconds)
            if (diff > tolerance) return null
            (tolerance - diff).coerceAtLeast(0.0).toInt()
        } else {
            0
        }

        val titleScore = titleMatchScore(query.title, candidate.title, mode) ?: return null
        val artistScore = artistMatchScore(query.artist, candidate.artistName)
        if (!isUnknownArtist(query.artist) && artistScore == null) return null

        val syncBonus = when {
            candidate.hasWordSync -> 15
            candidate.hasSyncedContent -> 10
            else -> 0
        }
        return titleScore + (artistScore ?: 0) + durationScore + syncBonus
    }

    fun cleanTitleSmart(title: String): String {
        var cleaned = title.replace(Regex("""^[\d\s.\-\uFF0D]+"""), "")
        val splitRegex = Regex("""[-\(\[\{\uFF08\uFF3B\uFF5B\u3010\u300E\u300C\u3014\u3008\u300A]""")
        cleaned = cleaned.split(splitRegex).firstOrNull() ?: cleaned
        return cleaned.trim()
    }

    private fun durationToleranceSeconds(
        songDurationSeconds: Double,
        hasSyncedLyrics: Boolean,
        mode: LyricsMatchMode,
    ): Double = when (mode) {
        LyricsMatchMode.AUTOMATIC -> {
            if (hasSyncedLyrics) (songDurationSeconds * 0.02).coerceIn(5.0, 8.0)
            else (songDurationSeconds * 0.04).coerceIn(8.0, 15.0)
        }
        LyricsMatchMode.CANDIDATE -> 18.0
    }

    private fun titleMatchScore(songTitle: String, responseTitle: String, mode: LyricsMatchMode): Int? {
        val songRaw = rawBaseTitleForMatching(songTitle)
        val responseRaw = rawBaseTitleForMatching(responseTitle)
        val songBase = normalizeForMatch(songRaw)
        val responseBase = normalizeForMatch(responseRaw)
        if (songBase.isBlank() || responseBase.isBlank()) return null

        if (songBase == responseBase) return 70

        val needsRomanization = MultiLangRomanizer.isScriptThatNeedsRomanization(songRaw) ||
            MultiLangRomanizer.isScriptThatNeedsRomanization(responseRaw)
        if (needsRomanization) {
            val songRoman = romanizedMatchKey(songRaw)
            val responseRoman = romanizedMatchKey(responseRaw)
            if (songRoman == responseRoman && songRoman.isNotBlank()) return 65
        }

        val songTokens = matchTokens(songBase)
        val responseTokens = matchTokens(responseBase)
        if (songTokens.isEmpty() || responseTokens.isEmpty()) return null

        if (songTokens.size == 1 || responseTokens.size == 1) {
            if (songTokens == responseTokens) return 60
            if (needsRomanization) {
                val compactSong = songBase.replace(" ", "")
                val compactResponse = responseBase.replace(" ", "")
                if (compactSong.isNotBlank() && compactResponse.isNotBlank() &&
                    (compactSong.contains(compactResponse) || compactResponse.contains(compactSong))
                ) {
                    return 55
                }
            }
            return null
        }

        if (containsWholePhrase(responseBase, songBase) || containsWholePhrase(songBase, responseBase)) {
            return if (mode == LyricsMatchMode.AUTOMATIC) 58 else 54
        }

        val overlap = songTokens.intersect(responseTokens).size
        val songCoverage = overlap.toDouble() / songTokens.size
        val responseCoverage = overlap.toDouble() / responseTokens.size
        val requiredSongCoverage = if (mode == LyricsMatchMode.AUTOMATIC) 0.85 else 0.70
        val requiredResponseCoverage = if (mode == LyricsMatchMode.AUTOMATIC) 0.70 else 0.50

        return if (songCoverage >= requiredSongCoverage && responseCoverage >= requiredResponseCoverage) 45 else null
    }

    private fun artistMatchScore(songArtist: String, responseArtist: String): Int? {
        if (isUnknownArtist(songArtist)) return 0

        val songBase = normalizeForMatch(songArtist)
        val responseBase = normalizeForMatch(responseArtist)
        if (songBase.isBlank() || responseBase.isBlank()) return null

        if (songBase == responseBase) return 30
        if (containsWholePhrase(responseBase, songBase) || containsWholePhrase(songBase, responseBase)) {
            return 22
        }

        if (MultiLangRomanizer.isScriptThatNeedsRomanization(songArtist) ||
            MultiLangRomanizer.isScriptThatNeedsRomanization(responseArtist)
        ) {
            val songRoman = romanizedMatchKey(songArtist)
            val responseRoman = romanizedMatchKey(responseArtist)
            if (songRoman == responseRoman && songRoman.isNotBlank()) return 28
        }

        val songTokens = artistTokens(songBase)
        val responseTokens = artistTokens(responseBase)
        if (songTokens.isEmpty() || responseTokens.isEmpty()) return null

        val overlap = songTokens.intersect(responseTokens).size
        val smallerCoverage = overlap.toDouble() / minOf(songTokens.size, responseTokens.size)
        return if (smallerCoverage >= 0.5) 12 else null
    }

    private fun variantDescriptorsCompatible(query: LyricsQuery, candidateTitle: String): Boolean {
        val songVariants = timingVariantTokens(query.title) + timingVariantTokensFromFileName(query)
        val responseVariants = timingVariantTokens(candidateTitle)
        if (songVariants.isEmpty()) return responseVariants.isEmpty()
        return responseVariants == songVariants
    }

    private fun rawBaseTitleForMatching(title: String): String {
        var base = title.replace(Regex("""^\s*\d{1,3}\s*[._-]\s+"""), "")
        base = BRACKETED_QUALIFIER_REGEX.replace(base) { match ->
            val qualifier = match.groupValues.getOrNull(1).orEmpty()
            if (shouldDropTitleQualifier(qualifier)) " " else " $qualifier "
        }
        var parts = TITLE_SEPARATOR_REGEX.split(base)
        while (parts.size > 1 && shouldDropTitleQualifier(parts.last())) {
            parts = parts.dropLast(1)
        }
        return parts.joinToString(" ")
    }

    private fun romanizedMatchKey(rawValue: String): String {
        if (!MultiLangRomanizer.isScriptThatNeedsRomanization(rawValue)) {
            return normalizeForMatch(rawValue)
        }
        val romanized = runCatching {
            when {
                MultiLangRomanizer.isJapanese(rawValue) -> MultiLangRomanizer.romanizeJapanese(rawValue)
                MultiLangRomanizer.isChinese(rawValue) -> MultiLangRomanizer.romanizeChinese(rawValue)
                MultiLangRomanizer.isKorean(rawValue) -> MultiLangRomanizer.romanizeKorean(rawValue)
                MultiLangRomanizer.isCyrillic(rawValue) -> MultiLangRomanizer.romanizeCyrillic(rawValue)
                else -> null
            }
        }.getOrNull() ?: rawValue
        return normalizeForMatch(romanized)
    }

    private fun shouldDropTitleQualifier(value: String): Boolean {
        val normalized = normalizeForMatch(value)
        if (normalized.isBlank()) return true
        return FEATURE_QUALIFIER_REGEX.containsMatchIn(value) ||
            timingVariantTokens(value).isNotEmpty() ||
            normalized in TITLE_DROP_QUALIFIERS
    }

    private fun timingVariantTokens(value: String): Set<String> {
        val normalized = normalizeForMatch(value)
        if (normalized.isBlank()) return emptySet()
        val tokens = matchTokens(normalized)
        val variants = tokens.filter { it in TIMING_VARIANT_KEYWORDS }.toMutableSet()
        if (Regex("""\bmash\s+up\b""").containsMatchIn(normalized)) variants += "mashup"
        if ("versus" in tokens || "vs" in tokens) variants += "mashup"
        return variants
    }

    private fun timingVariantTokensFromFileName(query: LyricsQuery): Set<String> {
        val path = query.song?.path.orEmpty()
        val fileName = if (path.isBlank()) "" else runCatching { File(path).nameWithoutExtension }.getOrDefault("")
        if (fileName.isBlank()) return emptySet()
        val variants = BRACKETED_QUALIFIER_REGEX
            .findAll(fileName)
            .flatMap { match -> timingVariantTokens(match.groupValues.getOrNull(1).orEmpty()) }
            .toMutableSet()
        val titleBase = normalizeForMatch(rawBaseTitleForMatching(query.title))
        if (titleBase.isBlank()) return variants
        TITLE_SEPARATOR_REGEX.split(fileName).forEach { fileNamePart ->
            val normalizedPart = normalizeForMatch(fileNamePart)
            if (normalizedPart.startsWith("$titleBase ")) {
                variants += timingVariantTokens(normalizedPart.removePrefix(titleBase).trim())
            }
        }
        return variants
    }

    private fun artistTokens(normalizedArtist: String): Set<String> =
        matchTokens(normalizedArtist).filterNot { it in ARTIST_CONNECTOR_TOKENS }.toSet()

    private fun matchTokens(normalizedValue: String): Set<String> =
        normalizedValue.split(' ').filter { it.isNotBlank() }.toSet()

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isBlank()) return false
        return Regex("""(?:^|\s)${Regex.escape(needle)}(?:\s|$)""").containsMatchIn(haystack)
    }

    fun normalizeForMatch(value: String): String {
        val withoutDiacritics = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
        return withoutDiacritics
            .replace("&", " and ")
            .replace(Regex("""[\u2019'`]"""), "")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
            .replace(Regex("""\s+"""), " ")
    }

    private fun isUnknownArtist(value: String): Boolean = normalizeForMatch(value) in UNKNOWN_ARTISTS
}
