package com.theveloper.pixelplay.data.network.lyrics.providers

import android.util.Base64
import com.theveloper.pixelplay.data.kugou.KugouAudiobookApi
import com.theveloper.pixelplay.data.model.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.net.URLDecoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 酷狗歌词，两条路径合并：
 *
 * 1. **hash 精确匹配**：听书章节（`kgaudio://`）与酷狗在线歌（`cloud://lx` 且 source=kg）带 hash，
 *    直接走签名接口，最准也最快。
 * 2. **关键词搜索**：本地文件、网易云/QQ 等没有酷狗 hash 的歌曲，按「歌手 - 歌名 + 时长」
 *    搜索 `krcs.kugou.com`，再从 `lyrics.kugou.com` 拿 Base64 正文。
 *
 * 正文可能是酷狗逐字文本（`[start,dur]<offset,dur,flags>词`），现有解析器可直接处理。
 */
@Singleton
class KugouLyricsProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val kugouAudiobookApi: KugouAudiobookApi,
) : LyricsProvider {

    override val id: LyricsProviderId = LyricsProviderId.KUGOU
    override val timeoutMs: Long = 6_000L

    override suspend fun search(query: LyricsQuery): List<LyricsProviderCandidate> = coroutineScope {
        val hash = query.song?.let(::extractKugouHash)
        val hashResult = if (hash != null) {
            async {
                runCatching { kugouAudiobookApi.fetchLyric(hash).getOrNull() }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { lrc ->
                        listOf(
                            LyricsProviderCandidate(
                                externalId = "hash:$hash",
                                providerId = id,
                                title = query.title,
                                artistName = query.artist,
                                albumName = query.album,
                                durationSec = query.durationSec,
                                rawLyrics = lrc,
                                hasSyncedContent = lrc.contains('['),
                                hasWordSync = lrc.contains('<'),
                            )
                        )
                    }
                    .orEmpty()
            }
        } else {
            null
        }

        val keywordResults = searchByKeyword(query)
        val combined = buildList {
            addAll(keywordResults)
            hashResult?.let { addAll(it.await()) }
        }
        combined.distinctBy { it.rawLyrics.take(120) }
    }

    private suspend fun searchByKeyword(query: LyricsQuery): List<LyricsProviderCandidate> {
        val title = query.title.trim()
        val artist = query.artist.trim()
        val keyword = listOf(artist, title)
            .filter { it.isNotBlank() }
            .joinToString(" - ")
            .ifBlank { title }
        if (keyword.isBlank()) return emptyList()

        val searchUrlBuilder = "https://krcs.kugou.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("ver", "1")
            .addQueryParameter("man", "yes")
            .addQueryParameter("client", "mobi")
            .addQueryParameter("keyword", keyword)
        query.durationMs.takeIf { it > 0L }?.let { durationMs ->
            searchUrlBuilder.addQueryParameter("duration", durationMs.toString())
        }

        val searchJson = ProviderHttpClient.getJson(okHttpClient, searchUrlBuilder.build().toString())
            ?: return emptyList()
        val candidates = searchJson.optJSONArray("candidates") ?: return emptyList()
        val maxCandidates = minOf(candidates.length(), MAX_CANDIDATES)
        if (maxCandidates == 0) return emptyList()

        return coroutineScope {
            (0 until maxCandidates).map { index ->
                async {
                    val item = candidates.optJSONObject(index) ?: return@async null
                    val candidateId = item.optString("id").takeIf { it.isNotBlank() } ?: return@async null
                    val accessKey = item.optString("accesskey").takeIf { it.isNotBlank() } ?: return@async null

                    val downloadUrl = "https://lyrics.kugou.com/download".toHttpUrl().newBuilder()
                        .addQueryParameter("ver", "1")
                        .addQueryParameter("client", "pc")
                        .addQueryParameter("id", candidateId)
                        .addQueryParameter("accesskey", accessKey)
                        .addQueryParameter("fmt", "lrc")
                        .addQueryParameter("charset", "utf8")
                        .build()
                        .toString()

                    val downloadJson = ProviderHttpClient.getJson(okHttpClient, downloadUrl) ?: return@async null
                    val encoded = downloadJson.optString("content").takeIf { it.isNotBlank() } ?: return@async null
                    val decoded = runCatching {
                        String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: return@async null

                    val candidateTitle = item.optString("song").ifBlank { title }
                    val candidateArtist = item.optString("singer").ifBlank { artist }
                    val candidateDurationMs = item.optLong("duration", -1L)

                    LyricsProviderCandidate(
                        externalId = candidateId,
                        providerId = id,
                        title = candidateTitle,
                        artistName = candidateArtist,
                        albumName = "",
                        durationSec = candidateDurationMs.takeIf { it > 0L }?.div(1000.0),
                        rawLyrics = decoded,
                        hasSyncedContent = decoded.contains('['),
                        hasWordSync = decoded.contains('<'),
                    )
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** 听书章节（`kgaudio://`）与酷狗在线歌（`cloud://lx` + source=kg）的 hash。 */
    private fun extractKugouHash(song: Song): String? {
        val uri = song.contentUriString
        if (uri.startsWith("kgaudio://", ignoreCase = true)) {
            val encoded = uri.substringAfter("kgaudio://")
            if (encoded.isBlank()) return null
            return runCatching {
                JSONObject(URLDecoder.decode(encoded, "UTF-8"))
                    .optString("hash")
                    .takeIf { it.isNotBlank() }
            }.getOrNull()
        }
        if (!uri.startsWith("cloud://lx/", ignoreCase = true)) return null
        return runCatching {
            val tail = uri.removePrefix("cloud://lx/")
            val info = JSONObject(URLDecoder.decode(tail, "UTF-8"))
            val source = info.optString("source")
            if (!source.equals("kg", ignoreCase = true)) return null
            info.optString("hash").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private companion object {
        const val MAX_CANDIDATES = 4
    }
}
