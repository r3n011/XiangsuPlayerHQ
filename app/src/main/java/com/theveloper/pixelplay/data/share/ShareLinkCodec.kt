package com.theveloper.pixelplay.data.share

import android.net.Uri
import com.theveloper.pixelplay.data.database.SourceType
import com.theveloper.pixelplay.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * 像素播放器 · 音乐分享链接协议编解码
 *
 * 协议格式: xiangsuplayer://share?d={Base64URL(raw deflate(JSON))}
 *
 * 参考规范: G:\音乐分享链接协议规范.md
 */
object ShareLinkCodec {

    private const val TAG = "ShareLinkCodec"
    private const val SCHEME = "xiangsuplayer"
    private const val HOST_SHARE = "share"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // ─── 数据模型 ──────────────────────────────────────────────────

    @Serializable
    data class ShareMetadata(
        val v: Int = 1,
        val tp: String,        // "song" | "playlist" | "album" | "artist"
        val nm: String,        // 名称
        val cv: String = "",   // 封面 URL
        val it: List<ShareItem> = emptyList()
    )

    @Serializable
    data class ShareItem(
        val t: String,         // 歌曲标题
        val ar: String,        // 艺人名
        val al: String,        // 专辑名
        val dr: Long,          // 时长（秒）
        val cv: String = "",   // 封面 URL
        val sc: String,        // 音源类型: local/netease/qqMusic/navidrome/jellyfin/cloudLx
        val eid: String = ""   // 外部平台 ID
    )

    // ─── 编码 ─────────────────────────────────────────────────────

    /**
     * 将歌曲列表编码为分享链接
     *
     * @param onlineOnly 为 true 时只保留在线歌曲（本地歌曲及其下载副本不写入分享链接）
     */
    fun encode(
        songs: List<Song>,
        name: String,
        type: String = "playlist",
        onlineOnly: Boolean = false
    ): String? {
        val filtered = if (onlineOnly) songs.filter { it.isOnline } else songs
        if (filtered.isEmpty()) return null

        val items = filtered.map { songToShareItem(it) }
        val metadata = ShareMetadata(
            v = 1,
            tp = if (type == "song" && filtered.size == 1) "song" else type,
            nm = name,
            cv = filtered.firstOrNull()?.albumArtUriString ?: "",
            it = items
        )

        return try {
            val jsonStr = json.encodeToString(ShareMetadata.serializer(), metadata)
            val compressed = deflateRaw(jsonStr.toByteArray(StandardCharsets.UTF_8))
            val encoded = base64UrlEncode(compressed)
            "$SCHEME://$HOST_SHARE?d=$encoded"
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Encode share link failed")
            null
        }
    }

    /** 歌单导出：只编码在线歌曲，本地歌曲不会出现在分享链接里。 */
    fun encodeOnlinePlaylist(songs: List<Song>, name: String): String? {
        return encode(songs, name, type = "playlist", onlineOnly = true)
    }

    /**
     * 将单首歌曲编码为分享链接
     */
    fun encodeSong(song: Song): String? {
        return encode(listOf(song), song.title, "song")
    }

    private fun songToShareItem(song: Song): ShareItem {
        val (sourceType, externalId) = mapSourceAndId(song)
        return ShareItem(
            t = song.title,
            ar = song.displayArtist,
            al = song.album,
            dr = song.duration / 1000,  // 毫秒 → 秒
            cv = song.albumArtUriString ?: "",
            sc = sourceType,
            eid = externalId
        )
    }

    private fun mapSourceAndId(song: Song): Pair<String, String> {
        val uri = song.contentUriString
        val cloudSource = song.cloudSource?.trim()?.lowercase()
        val cloudId = song.cloudId?.trim().orEmpty()
        return when {
            song.sourceType == SourceType.NETEASE || song.neteaseId != null ||
                cloudSource in setOf("wy", "netease") ||
                uri.startsWith("netease://") ->
                "netease" to (song.neteaseId?.toString() ?: cloudId)
            song.sourceType == SourceType.QQMUSIC || song.qqMusicMid != null ||
                cloudSource in setOf("tx", "qq", "qqmusic") ||
                uri.startsWith("qqmusic://") || uri.startsWith("qq://") ->
                "qqMusic" to (song.qqMusicMid ?: cloudId)
            song.sourceType == SourceType.NAVIDROME || song.navidromeId != null ||
                cloudSource == "navidrome" || uri.startsWith("navidrome://") ->
                "navidrome" to (song.navidromeId ?: cloudId)
            song.sourceType == SourceType.JELLYFIN || song.jellyfinId != null ||
                cloudSource == "jellyfin" || uri.startsWith("jellyfin://") ->
                "jellyfin" to (song.jellyfinId ?: cloudId)
            song.sourceType == SourceType.BILIBILI || song.bilibiliBvid != null ||
                cloudSource == "bilibili" || uri.startsWith("bilibili://") ->
                "bilibili" to (song.bilibiliBvid ?: cloudId)
            cloudSource in setOf("kg", "kugou") || uri.startsWith("kgaudio://") ->
                "kugou" to (cloudId.ifBlank { song.id })
            cloudSource in setOf("kw", "kuwo") || uri.startsWith("kw://") ->
                "kuwo" to (cloudId.ifBlank { song.id })
            cloudSource in setOf("mg", "migu") || uri.startsWith("migu://") ->
                "migu" to (cloudId.ifBlank { song.id })
            song.sourceType == SourceType.GDRIVE || cloudSource == "gdrive" ||
                uri.startsWith("gdrive://") ->
                "gdrive" to (song.gdriveFileId ?: cloudId)
            song.sourceType == SourceType.TELEGRAM || cloudSource == "telegram" ||
                song.telegramFileId != null || uri.startsWith("telegram://") ->
                "telegram" to cloudId
            uri.startsWith("cloud://lx/") -> extractLxSourceAndId(song)
            song.isOnline -> "cloudLx" to (cloudId.ifBlank { song.id })
            else -> "local" to ""
        }
    }

    /**
     * 从 cloud://lx/{urlencoded JSON} 中提取实际音源和平台 ID
     * lx JSON 结构: {id, songmid, hash, name, singer, source, ...}
     * source 映射: "wy"=网易云, "tx"=QQ音乐, "kw"=酷我, "kg"=酷狗
     */
    private fun extractLxSourceAndId(song: Song): Pair<String, String> {
        return try {
            val jsonStr = Uri.decode(song.contentUriString.removePrefix("cloud://lx/"))
            val lxObj = json.parseToJsonElement(jsonStr)
            val obj = lxObj as? kotlinx.serialization.json.JsonObject
                ?: return "local" to song.id
            val source = obj["source"]?.toString()?.trim('"') ?: ""
            val songmid = obj["songmid"]?.toString()?.trim('"')?.ifBlank { null }
            val lxId = obj["id"]?.toString()?.trim('"')?.ifBlank { null }
            when (source) {
                "wy" -> {
                    val eid = lxId?.toLongOrNull()?.toString() ?: songmid ?: ""
                    if (eid.isNotBlank()) "netease" to eid else "cloudLx" to (lxId ?: song.id)
                }
                "tx" -> {
                    val eid = songmid?.ifBlank { null } ?: lxId ?: ""
                    if (eid.isNotBlank()) "qqMusic" to eid else "cloudLx" to (lxId ?: song.id)
                }
                "kw" -> "kuwo" to (lxId ?: songmid ?: song.id)
                "kg" -> "kugou" to (songmid ?: lxId ?: song.id)
                "mg" -> "migu" to (songmid ?: lxId ?: song.id)
                "bilibili" -> "bilibili" to (songmid ?: lxId ?: song.id)
                else -> "cloudLx" to (lxId ?: songmid ?: song.id)
            }
        } catch (_: Exception) {
            "cloudLx" to song.id
        }
    }

    // ─── 解码 ─────────────────────────────────────────────────────

    /**
     * 从 URL 解码分享元数据
     */
    fun decode(url: String): ShareMetadata? {
        return try {
            val uri = Uri.parse(url)
            if (uri.scheme != SCHEME || uri.host != HOST_SHARE) return null
            val d = uri.getQueryParameter("d")
            if (d.isNullOrBlank()) return null

            val compressed = base64UrlDecode(d)
            val jsonStr = inflateRaw(compressed)
            if (jsonStr.isBlank()) {
                Timber.tag(TAG).w("Inflate returned empty string")
                return null
            }
            json.decodeFromString(ShareMetadata.serializer(), jsonStr)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Decode share link failed")
            null
        }
    }

    /**
     * 检测文本是否包含分享链接
     */
    fun isShareLink(text: String): Boolean {
        return extractShareLink(text) != null
    }

    /**
     * 从文本中提取分享链接（兼容纯链接和包含链接的分享文案）
     */
    fun extractShareLink(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.startsWith("$SCHEME://$HOST_SHARE")) return trimmed
        val regex = Regex("xiangsuplayer://share\\?d=[\\w\\-_.~]+")
        return regex.find(trimmed)?.value
    }

    // ─── 压缩/解压 ────────────────────────────────────────────────

    private fun deflateRaw(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true) // nowrap = true
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            out.write(buffer, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun inflateRaw(data: ByteArray): String {
        // 尝试 raw deflate (nowrap=true)
        try {
            val result = inflateWithMode(data, true)
            if (result.isNotEmpty()) return result
        } catch (e: Exception) {
            Timber.tag(TAG).d(e, "Raw inflate failed, trying with zlib header")
        }
        // 回退：尝试 zlib 格式 (nowrap=false)
        return inflateWithMode(data, false)
    }

    private fun inflateWithMode(data: ByteArray, raw: Boolean): String {
        val inflater = Inflater(raw)
        try {
            inflater.setInput(data)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(2048)
            var maxIterations = 1000
            while (!inflater.finished() && !inflater.needsInput() && maxIterations-- > 0) {
                val count = inflater.inflate(buffer)
                if (count > 0) {
                    out.write(buffer, 0, count)
                } else if (count == 0 && inflater.needsInput()) {
                    break
                }
            }
            return String(out.toByteArray(), StandardCharsets.UTF_8)
        } finally {
            inflater.end()
        }
    }

    // ─── Base64URL ────────────────────────────────────────────────

    private fun base64UrlEncode(data: ByteArray): String {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data)
    }

    private fun base64UrlDecode(str: String): ByteArray {
        // 还原 padding
        val padded = str + "====".substring(str.length % 4)
        return Base64.getUrlDecoder().decode(padded)
    }
}
