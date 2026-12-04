package com.theveloper.pixelplay.data.network.lyrics.providers

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * lrc.red：`search.json` 拿 ISRC → `/s/{isrc}.json` 拿 ttml/lrc 文件地址。
 * TTML 带逐字与翻译，交给统一解析器处理。
 */
@Singleton
class LrcRedLyricsProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
) : LyricsProvider {

    override val id: LyricsProviderId = LyricsProviderId.LRC_RED

    override suspend fun search(query: LyricsQuery): List<LyricsProviderCandidate> {
        val keyword = listOf(query.title.trim(), query.artist.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (keyword.isBlank()) return emptyList()

        val searchUrl = "https://lrc.red/search.json".toHttpUrl().newBuilder()
            .addQueryParameter("q", keyword)
            .build()
            .toString()

        val searchJson = ProviderHttpClient.getJson(okHttpClient, searchUrl) ?: return emptyList()
        val hits = searchJson.optJSONArray("hits") ?: return emptyList()
        val maxHits = minOf(hits.length(), MAX_HITS)
        if (maxHits == 0) return emptyList()

        return coroutineScope {
            (0 until maxHits).map { index ->
                async {
                    val hit = hits.optJSONObject(index) ?: return@async null
                    val isrc = hit.optString("isrc").takeIf { it.isNotBlank() } ?: return@async null
                    val detail = ProviderHttpClient.getJson(okHttpClient, "https://lrc.red/s/$isrc.json")
                        ?: return@async null
                    val files = detail.optJSONObject("files") ?: return@async null
                    val ttmlUrl = files.optString("ttml").takeIf { it.isNotBlank() }
                    val lrcUrl = files.optString("lrc").takeIf { it.isNotBlank() }
                    val fileUrl = ttmlUrl ?: lrcUrl ?: return@async null
                    val rawLyrics = ProviderHttpClient.getText(okHttpClient, fileUrl) ?: return@async null

                    val title = detail.optString("title").ifBlank { hit.optString("title", query.title) }
                    val artist = detail.optString("artist").ifBlank { hit.optString("artist", query.artist) }
                    val album = detail.optString("album").ifBlank { hit.optString("album") }
                    val duration = detail.optDouble("duration", hit.optDouble("duration", -1.0))
                        .takeIf { !it.isNaN() && it > 0.0 }
                    val syncType = detail.optString("sync").lowercase()
                    val pageUrl = detail.optString("page").takeIf { it.isNotBlank() } ?: "https://lrc.red/s/$isrc"

                    LyricsProviderCandidate(
                        externalId = isrc,
                        providerId = id,
                        title = title,
                        artistName = artist,
                        albumName = album,
                        durationSec = duration,
                        rawLyrics = rawLyrics,
                        hasSyncedContent = true,
                        hasWordSync = ttmlUrl != null || syncType == "word",
                        attributionUrl = pageUrl,
                    )
                }
            }.awaitAll().filterNotNull()
        }
    }

    private companion object {
        const val MAX_HITS = 4
    }
}
