package com.theveloper.pixelplay.data.network.lyrics.providers

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Paxsenix：Apple Music 歌词（TTML），搜索先走 Paxsenix，空结果时回退 iTunes Search。
 */
@Singleton
class PaxsenixLyricsProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
) : LyricsProvider {

    override val id: LyricsProviderId = LyricsProviderId.PAXSENIX

    override suspend fun search(query: LyricsQuery): List<LyricsProviderCandidate> {
        val keyword = listOf(query.title.trim(), query.artist.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (keyword.isBlank()) return emptyList()

        val tracks = findAppleMusicTracks(keyword).take(MAX_TRACKS)
        if (tracks.isEmpty()) return emptyList()

        return coroutineScope {
            tracks.map { track ->
                async {
                    val lyricsUrl = "https://lyrics.paxsenix.org/apple-music/lyrics".toHttpUrl().newBuilder()
                        .addQueryParameter("id", track.trackId)
                        .addQueryParameter("ttml", "true")
                        .addQueryParameter("v", "2")
                        .build()
                        .toString()

                    val body = ProviderHttpClient.getText(okHttpClient, lyricsUrl) ?: return@async null
                    val payload = parsePayload(body) ?: return@async null

                    LyricsProviderCandidate(
                        externalId = track.trackId,
                        providerId = id,
                        title = track.title,
                        artistName = track.artist,
                        albumName = track.album,
                        durationSec = track.durationSec,
                        rawLyrics = payload.first,
                        hasSyncedContent = payload.second,
                        hasWordSync = payload.third,
                    )
                }
            }.awaitAll().filterNotNull()
        }
    }

    private data class TrackStub(
        val trackId: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationSec: Double?,
    )

    private suspend fun findAppleMusicTracks(keyword: String): List<TrackStub> {
        val searchUrl = "https://lyrics.paxsenix.org/apple-music/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", keyword)
            .build()
            .toString()
        ProviderHttpClient.getText(okHttpClient, searchUrl)
            ?.let(::parseSearchResults)
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        val itunesUrl = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("term", keyword)
            .addQueryParameter("entity", "song")
            .addQueryParameter("limit", MAX_TRACKS.toString())
            .build()
            .toString()
        val itunesJson = ProviderHttpClient.getJson(okHttpClient, itunesUrl) ?: return emptyList()
        val results = itunesJson.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (index in 0 until results.length()) {
                val item = results.optJSONObject(index) ?: continue
                val trackId = item.optLong("trackId", 0L).takeIf { it > 0L }?.toString() ?: continue
                val title = item.optString("trackName").takeIf { it.isNotBlank() } ?: continue
                val artist = item.optString("artistName").ifBlank { "Unknown" }
                val album = item.optString("collectionName")
                val durationMs = item.optDouble("trackTimeMillis", -1.0)
                    .takeIf { !it.isNaN() && it > 0.0 }
                add(TrackStub(trackId, title, artist, album, durationMs?.div(1000.0)))
            }
        }
    }

    private companion object {
        const val MAX_TRACKS = 3

        fun parseSearchResults(body: String): List<TrackStub> {
            val trimmed = body.trim()
            val array: JSONArray = when {
                trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
                trimmed.startsWith("{") -> {
                    val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
                    obj.optJSONArray("results")
                        ?: obj.optJSONArray("data")
                        ?: obj.optJSONArray("tracks")
                        ?: return emptyList()
                }
                else -> return emptyList()
            }
            return buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val trackId = item.optString("id").ifBlank {
                        item.optLong("trackId", 0L).takeIf { it > 0L }?.toString().orEmpty()
                    }
                    if (trackId.isBlank()) continue
                    val title = item.optString("name").ifBlank { item.optString("trackName") }
                    if (title.isBlank()) continue
                    val artist = item.optString("artistName").ifBlank { item.optString("artist") }
                    val album = item.optString("albumName").ifBlank { item.optString("collectionName") }
                    val rawDuration = item.optDouble("duration", -1.0)
                    val durationMs = when {
                        rawDuration.isNaN() || rawDuration <= 0.0 -> item.optDouble("trackTimeMillis", -1.0)
                        rawDuration < 1000.0 -> rawDuration * 1000.0
                        else -> rawDuration
                    }
                    val durationSec = durationMs.takeIf { !it.isNaN() && it > 0.0 }?.div(1000.0)
                    add(TrackStub(trackId, title, artist, album, durationSec))
                }
            }
        }

        fun parsePayload(body: String): Triple<String, Boolean, Boolean>? {
            val trimmed = body.trim()
            if (trimmed.isBlank()) return null

            if (trimmed.startsWith("<")) {
                return Triple(trimmed, true, trimmed.contains("<span", ignoreCase = true))
            }

            if (trimmed.startsWith("{")) {
                val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
                obj.optString("ttml").takeIf { it.isNotBlank() }?.let { ttml ->
                    return Triple(ttml, true, ttml.contains("<span", ignoreCase = true))
                }
                obj.optString("lrc").takeIf { it.isNotBlank() }?.let { lrc ->
                    return Triple(lrc, true, lrc.contains("<"))
                }
                val content = obj.optJSONArray("content") ?: obj.optJSONArray("lyrics")
                if (content != null) {
                    jsonLinesToLrc(content)?.let { lrc ->
                        return Triple(lrc, true, lrc.contains("<"))
                    }
                }
                obj.optString("lyrics").takeIf { it.isNotBlank() && !it.startsWith("[") }?.let { plain ->
                    return Triple(plain, false, false)
                }
            } else if (trimmed.startsWith("[")) {
                val array = runCatching { JSONArray(trimmed) }.getOrNull() ?: return null
                jsonLinesToLrc(array)?.let { lrc ->
                    return Triple(lrc, true, lrc.contains("<"))
                }
            }

            return null
        }

        fun jsonLinesToLrc(array: JSONArray): String? {
            val builder = StringBuilder()
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val timestampMs = obj.optLong("timestamp", obj.optLong("time", -1L))
                val text = obj.optString("text")
                    .ifBlank { obj.optString("line") }
                    .ifBlank { obj.optString("words") }
                if (timestampMs < 0L || text.isBlank()) continue
                builder.append('[').append(formatLrcTimestamp(timestampMs)).append(']')
                    .append(text.trim()).append('\n')
            }
            return builder.toString().trim().takeIf { it.isNotBlank() }
        }

        fun formatLrcTimestamp(ms: Long): String {
            val clamped = ms.coerceAtLeast(0L)
            val totalSeconds = clamped / 1000L
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            val centiseconds = (clamped % 1000L) / 10L
            return String.format(Locale.ROOT, "%02d:%02d.%02d", minutes, seconds, centiseconds)
        }
    }
}
