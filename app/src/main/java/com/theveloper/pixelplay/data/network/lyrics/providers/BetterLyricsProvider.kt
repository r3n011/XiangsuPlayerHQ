package com.theveloper.pixelplay.data.network.lyrics.providers

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Better Lyrics：一次请求返回 TTML 逐字歌词（`lyrics-api.boidu.dev`）。
 */
@Singleton
class BetterLyricsProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
) : LyricsProvider {

    override val id: LyricsProviderId = LyricsProviderId.BETTER_LYRICS

    override suspend fun search(query: LyricsQuery): List<LyricsProviderCandidate> {
        val title = query.title.trim()
        val artist = query.artist.trim()
        if (title.isBlank() || artist.isBlank()) return emptyList()

        val urlBuilder = "https://lyrics-api.boidu.dev/getLyrics".toHttpUrl().newBuilder()
            .addQueryParameter("s", title)
            .addQueryParameter("a", artist)
        if (query.album.isNotBlank()) {
            urlBuilder.addQueryParameter("al", query.album.trim())
        }
        query.durationSec?.toInt()?.takeIf { it > 0 }?.let { durationSeconds ->
            urlBuilder.addQueryParameter("d", durationSeconds.toString())
        }

        val json = ProviderHttpClient.getJson(okHttpClient, urlBuilder.build().toString()) ?: return emptyList()
        val ttml = json.optString("ttml").takeIf { it.isNotBlank() } ?: return emptyList()

        return listOf(
            LyricsProviderCandidate(
                externalId = "${artist.lowercase()}:${title.lowercase()}",
                providerId = id,
                title = title,
                artistName = artist,
                albumName = query.album,
                durationSec = query.durationSec,
                rawLyrics = ttml,
                hasSyncedContent = true,
                hasWordSync = ttml.contains("<span", ignoreCase = true),
            )
        )
    }
}
