package com.theveloper.pixelplay.data.network.lyrics.providers

import android.net.Uri
import com.theveloper.pixelplay.data.database.SourceType
import com.theveloper.pixelplay.data.model.Song
import org.json.JSONObject
import java.net.URLDecoder

/**
 * 歌曲所属平台 → 首选歌词来源。
 *
 * 目标：网易云歌曲优先走网易云 API/AMLL，QQ/酷我/咪咕优先走内置源，酷狗优先酷狗 KRC 逐字，
 * B 站优先字幕；首选来源失败后再回退到其余已启用来源，避免通用关键词源抢先返回错词。
 */
fun preferredLyricsProvidersFor(song: Song?): List<LyricsProviderId> {
    if (song == null) return emptyList()
    val source = resolveLyricsPlatformSource(song)
    return when (source) {
        "wy", "netease" -> listOf(LyricsProviderId.NETEASE, LyricsProviderId.AMLL)
        "tx", "qq", "qqmusic" -> listOf(LyricsProviderId.BUILT_IN)
        "kg", "kugou", "kgaudio" -> listOf(LyricsProviderId.KUGOU, LyricsProviderId.BUILT_IN)
        "kw", "kuwo" -> listOf(LyricsProviderId.BUILT_IN)
        "mg", "migu" -> listOf(LyricsProviderId.BUILT_IN)
        "bilibili", "bili" -> listOf(LyricsProviderId.BILIBILI)
        else -> when {
            song.neteaseId != null || song.contentUriString.startsWith("netease://", true) ->
                listOf(LyricsProviderId.NETEASE, LyricsProviderId.AMLL)
            song.qqMusicMid != null || song.contentUriString.startsWith("qqmusic://", true) ->
                listOf(LyricsProviderId.BUILT_IN)
            song.bilibiliBvid != null || song.contentUriString.startsWith("bilibili://", true) ->
                listOf(LyricsProviderId.BILIBILI)
            else -> emptyList()
        }
    }
}

/** 归一化后的平台 key：wy/tx/kg/kw/mg/bilibili，未知返回 null。 */
fun resolveLyricsPlatformSource(song: Song): String? {
    val fromCloud = song.cloudSource?.trim()?.lowercase()?.let(::normalizePlatformKey)
    if (fromCloud != null) return fromCloud
    val uri = song.contentUriString
    if (uri.startsWith("cloud://lx/", ignoreCase = true)) {
        runCatching {
            val raw = uri.removePrefix("cloud://lx/")
            val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
            val src = JSONObject(decoded).optString("source")
            return normalizePlatformKey(src)
        }
    }
    uriSchemeSource(uri)?.let { return it }
    return when (song.sourceType) {
        SourceType.NETEASE -> "wy"
        SourceType.QQMUSIC -> "tx"
        SourceType.BILIBILI -> "bilibili"
        SourceType.CLOUD_LX -> {
            when {
                song.neteaseId != null -> "wy"
                song.qqMusicMid != null -> "tx"
                else -> "cloud"
            }
        }
        else -> when {
            song.neteaseId != null -> "wy"
            song.qqMusicMid != null -> "tx"
            else -> null
        }
    }
}

fun isBuiltInLyricsPlatformSong(song: Song): Boolean {
    if (song.contentUriString.startsWith("cloud://lx/", ignoreCase = true)) return true
    if (song.contentUriString.startsWith("qqmusic://", ignoreCase = true)) return true
    return resolveLyricsPlatformSource(song) in setOf("tx", "kg", "kw", "mg", "kugou")
}

private fun normalizePlatformKey(raw: String?): String? = when (raw?.trim()?.lowercase()) {
    "wy", "netease", "neteasecloud" -> "wy"
    "tx", "qq", "qqmusic" -> "tx"
    "kg", "kugou", "kgaudio" -> "kg"
    "kw", "kuwo" -> "kw"
    "mg", "migu" -> "mg"
    "bilibili", "bili" -> "bilibili"
    else -> null
}

private fun uriSchemeSource(uri: String): String? = when {
    uri.startsWith("netease://", ignoreCase = true) -> "wy"
    uri.startsWith("qqmusic://", ignoreCase = true) || uri.startsWith("qq://", ignoreCase = true) -> "tx"
    uri.startsWith("kgaudio://", ignoreCase = true) -> "kg"
    uri.startsWith("kw://", ignoreCase = true) -> "kw"
    uri.startsWith("migu://", ignoreCase = true) -> "mg"
    uri.startsWith("bilibili://", ignoreCase = true) -> "bilibili"
    else -> null
}
