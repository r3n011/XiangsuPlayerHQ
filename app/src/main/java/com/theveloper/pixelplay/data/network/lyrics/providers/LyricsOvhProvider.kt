package com.theveloper.pixelplay.data.network.lyrics.providers

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lyrics.ovh：纯文本兜底来源，作为最后一道保险。
 */
@Singleton
class LyricsOvhProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
) : LyricsProvider {

    override val id: LyricsProviderId = LyricsProviderId.LYRICS_OVH

    override suspend fun search(query: LyricsQuery): List<LyricsProviderCandidate> {
        val title = query.title.trim()
        val artist = query.artist.trim()
        if (title.isBlank() || artist.isBlank()) return emptyList()

        val url = "https://api.lyrics.ovh/v1".toHttpUrl().newBuilder()
            .addPathSegment(artist)
            .addPathSegment(title)
            .build()
            .toString()

        val json = ProviderHttpClient.getJson(okHttpClient, url) ?: return emptyList()
        val lyrics = json.optString("lyrics")
            .replace("\r\n", "\n")
            .takeIf { it.isNotBlank() }
            ?: return emptyList()

        return listOf(
            LyricsProviderCandidate(
                externalId = "${artist.lowercase()}:${title.lowercase()}",
                providerId = id,
                title = title,
                artistName = artist,
                albumName = query.album,
                durationSec = query.durationSec,
                rawLyrics = lyrics,
                hasSyncedContent = false,
                hasWordSync = false,
            )
        )
    }
}
