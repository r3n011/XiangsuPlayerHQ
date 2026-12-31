package com.theveloper.pixelplay.data.network.lyrics.providers

import android.util.Base64
import com.theveloper.pixelplay.data.ai.ondevice.DiagLog
import com.theveloper.pixelplay.data.kugou.KugouAudiobookApi
import com.theveloper.pixelplay.data.model.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.net.URLDecoder
import java.util.zip.Inflater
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

                    // ⚡ 逐字歌词只在 KRC（fmt=krc）里有：之前一直请求 fmt=lrc，拿到的永远是普通 LRC，
                    //    没有任何 <offset,dur,flags>词 词级时间戳，所以「逐字歌词」从来没显示出来过。
                    //    先要 KRC（Base64 → 固定 key 循环 XOR → zlib 解压），失败或为空再回退普通 LRC。
                    val krc = runCatching { downloadKrc(candidateId, accessKey) }.getOrNull()
                    val decoded = krc
                        ?: runCatching { downloadLrc(candidateId, accessKey) }.getOrNull()
                        ?: return@async null
                    DiagLog.log("Lyric", "kugou cand=$candidateId krc=${krc != null} len=${decoded.length}")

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
                        hasWordSync = decoded.contains('<') && decoded.contains('>'),
                    )
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** 请求 `fmt=krc` 并解出酷狗逐字文本；该候选没有 KRC 时返回 null */
    private suspend fun downloadKrc(candidateId: String, accessKey: String): String? {
        val encoded = downloadContent(candidateId, accessKey, "krc") ?: return null
        return runCatching {
            decodeKrc(Base64.decode(encoded, Base64.DEFAULT))
        }.onFailure { DiagLog.log("Lyric", "krc decode exc ${it.javaClass.simpleName}: ${it.message}") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && it.contains('<') }
    }

    /** 普通 LRC 回退 */
    private suspend fun downloadLrc(candidateId: String, accessKey: String): String? {
        val encoded = downloadContent(candidateId, accessKey, "lrc") ?: return null
        return runCatching {
            String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private suspend fun downloadContent(candidateId: String, accessKey: String, fmt: String): String? {
        val downloadUrl = "https://lyrics.kugou.com/download".toHttpUrl().newBuilder()
            .addQueryParameter("ver", "1")
            .addQueryParameter("client", "pc")
            .addQueryParameter("id", candidateId)
            .addQueryParameter("accesskey", accessKey)
            .addQueryParameter("fmt", fmt)
            .addQueryParameter("charset", "utf8")
            .build()
            .toString()
        val downloadJson = ProviderHttpClient.getJson(okHttpClient, downloadUrl) ?: return null
        return downloadJson.optString("content").takeIf { it.isNotBlank() }
    }

    /**
     * KRC 解码：
     *  1. Base64 解码后的字节与固定 8 字节 key 循环 XOR；
     *  2. 解密后开头是 4 字节魔数 `krc1` + 4 字节小端长度，**这两段不是压缩数据**，必须跳过；
     *  3. 从第 8 字节开始是 zlib 流，用 Inflater 解压成 UTF-8 文本。
     * 解出来开头是 `[id:…] [ar:…] [ti:…] [offset:0]` 等元信息，正文行是 `[start,dur]<off,dur,flags>词…`。
     *
     * 之前把整个头部也喂给 Inflater 导致必然解压失败 → 回退普通 LRC → 逐字歌词永远出不来。
     */
    private fun decodeKrc(data: ByteArray): String? {
        if (data.size < 12) return null
        val key = byteArrayOf(0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47)
        val xored = ByteArray(data.size) { i -> (data[i].toInt() xor key[i % key.size].toInt()).toByte() }
        val hasMagic = xored[0] == 'k'.code.toByte() && xored[1] == 'r'.code.toByte() &&
            xored[2] == 'c'.code.toByte() && xored[3] == '1'.code.toByte()
        val payload = if (hasMagic) xored.copyOfRange(8, xored.size) else xored
        val inflater = Inflater()
        try {
            return inflateKrc(payload, inflater)
        } finally {
            runCatching { inflater.end() }
        }
    }

    private fun inflateKrc(xored: ByteArray, inflater: Inflater): String? {
        return try {
            inflater.setInput(xored)
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buffer, 0, count)
                }
            }
            val text = out.toByteArray().toString(Charsets.UTF_8)
            text.trimStart('\n', '\r', ' ').takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            DiagLog.log("Lyric", "krc inflate exc ${e.javaClass.simpleName}: ${e.message}")
            null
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
