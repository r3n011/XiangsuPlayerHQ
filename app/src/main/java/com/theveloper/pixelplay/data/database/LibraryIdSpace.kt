package com.theveloper.pixelplay.data.database

import com.theveloper.pixelplay.data.lx.LxSongInfo
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.absoluteValue

/**
 * 统一媒体库 ID 空间与云歌曲身份规范。
 *
 * 所有写入 `songs` 表的来源（网易云/QQ/酷狗/酷我/咪咕/B站/Telegram/GDrive/Navidrome/Jellyfin
 * 以及搜索收藏/AI/分享/识曲）都必须通过这里生成 ID 与身份字段，避免各写各的 ID 规则导致
 * 同一首歌出现多行、或不同来源 ID 段互相碰撞。
 *
 * ID 约定：本地 MediaStore 为正数；云来源使用负数分段：
 *   wy        3e12 / 4e12 / 5e12（歌曲/专辑/歌手）
 *   tx        6e12 / 7e12 / 8e12
 *   navidrome 9e12 / 10e12 / 11e12
 *   jellyfin  12e12 / 13e12 / 14e12
 *   bilibili  15e12 / 16e12 / 17e12
 *   gdrive    18e12 / 19e12 / 20e12
 *   kg        21e12 / 22e12 / 23e12
 *   kw        24e12 / 25e12 / 26e12
 *   mg        27e12 / 28e12 / 29e12
 */
object LibraryIdSpace {
    private const val OFFSET_WY_SONG = 3_000_000_000_000L
    private const val OFFSET_WY_ALBUM = 4_000_000_000_000L
    private const val OFFSET_WY_ARTIST = 5_000_000_000_000L

    private const val OFFSET_TX_SONG = 6_000_000_000_000L
    private const val OFFSET_TX_ALBUM = 7_000_000_000_000L
    private const val OFFSET_TX_ARTIST = 8_000_000_000_000L

    private const val OFFSET_NAVIDROME_SONG = 9_000_000_000_000L
    private const val OFFSET_NAVIDROME_ALBUM = 10_000_000_000_000L
    private const val OFFSET_NAVIDROME_ARTIST = 11_000_000_000_000L

    private const val OFFSET_JELLYFIN_SONG = 12_000_000_000_000L
    private const val OFFSET_JELLYFIN_ALBUM = 13_000_000_000_000L
    private const val OFFSET_JELLYFIN_ARTIST = 14_000_000_000_000L

    private const val OFFSET_BILIBILI_SONG = 15_000_000_000_000L
    private const val OFFSET_BILIBILI_ALBUM = 16_000_000_000_000L
    private const val OFFSET_BILIBILI_ARTIST = 17_000_000_000_000L

    private const val OFFSET_GDRIVE_SONG = 18_000_000_000_000L
    private const val OFFSET_GDRIVE_ALBUM = 19_000_000_000_000L
    private const val OFFSET_GDRIVE_ARTIST = 20_000_000_000_000L

    private const val OFFSET_KG_SONG = 21_000_000_000_000L
    private const val OFFSET_KG_ALBUM = 22_000_000_000_000L
    private const val OFFSET_KG_ARTIST = 23_000_000_000_000L

    private const val OFFSET_KW_SONG = 24_000_000_000_000L
    private const val OFFSET_KW_ALBUM = 25_000_000_000_000L
    private const val OFFSET_KW_ARTIST = 26_000_000_000_000L

    private const val OFFSET_MG_SONG = 27_000_000_000_000L
    private const val OFFSET_MG_ALBUM = 28_000_000_000_000L
    private const val OFFSET_MG_ARTIST = 29_000_000_000_000L

    /** 规范云来源键（与落雪 source 一致）：wy / tx / kg / kw / mg / bilibili / gdrive / navidrome / jellyfin / telegram / lx / radio */
    fun normalizeSource(raw: String?): String = when (raw?.trim()?.lowercase().orEmpty()) {
        "wy", "netease", "163" -> "wy"
        "tx", "qq", "qqmusic" -> "tx"
        "kg", "kugou" -> "kg"
        "kw", "kuwo" -> "kw"
        "mg", "migu" -> "mg"
        "bilibili", "bili" -> "bilibili"
        "gdrive", "google_drive", "googledrive" -> "gdrive"
        "navidrome" -> "navidrome"
        "jellyfin" -> "jellyfin"
        "telegram" -> "telegram"
        "radio" -> "radio"
        "" -> "lx"
        else -> raw?.trim()?.lowercase().orEmpty()
    }

    fun sourceTypeFor(source: String): Int = when (normalizeSource(source)) {
        "wy" -> SourceType.NETEASE
        "tx" -> SourceType.QQMUSIC
        "bilibili" -> SourceType.BILIBILI
        "telegram" -> SourceType.TELEGRAM
        "gdrive" -> SourceType.GDRIVE
        "navidrome" -> SourceType.NAVIDROME
        "jellyfin" -> SourceType.JELLYFIN
        else -> SourceType.CLOUD_LX
    }

    /** 云歌曲在统一库中的目录（同步/用户保存统一，不再使用 'cloud' 魔法字符串）。 */
    fun parentDirFor(source: String): String = when (normalizeSource(source)) {
        "wy" -> "/Cloud/Netease"
        "tx" -> "/Cloud/QQMusic"
        "kg" -> "/Cloud/Kugou"
        "kw" -> "/Cloud/Kuwo"
        "mg" -> "/Cloud/Migu"
        "bilibili" -> "/Cloud/Bilibili"
        "gdrive" -> "/Cloud/GoogleDrive"
        "navidrome" -> "/Cloud/Navidrome"
        "jellyfin" -> "/Cloud/Jellyfin"
        "telegram" -> "/Cloud/Telegram"
        "radio" -> "radio"
        else -> "/Cloud/Lx"
    }

    fun genreFor(source: String): String? = when (normalizeSource(source)) {
        "wy" -> "Netease Cloud"
        "tx" -> "QQ Music"
        "kg" -> "Kugou"
        "kw" -> "Kuwo"
        "mg" -> "Migu"
        "bilibili" -> "Bilibili"
        "gdrive" -> "Google Drive"
        "navidrome" -> "Navidrome"
        "jellyfin" -> "Jellyfin"
        else -> null
    }

    fun songIdFor(source: String, platformId: String): Long {
        val s = normalizeSource(source)
        val id = platformId.trim()
        if (id.isEmpty()) return 0L
        return when (s) {
            "wy" -> {
                val numeric = id.toLongOrNull()
                if (numeric != null && numeric > 0) -(OFFSET_WY_SONG + numeric)
                else -(OFFSET_WY_SONG + hash31(id))
            }
            "tx" -> -(OFFSET_TX_SONG + hash31(id))
            "navidrome" -> -(OFFSET_NAVIDROME_SONG + hash31(id))
            "jellyfin" -> -(OFFSET_JELLYFIN_SONG + hash31(id))
            "bilibili" -> -(OFFSET_BILIBILI_SONG + hash31(id))
            "gdrive" -> -(OFFSET_GDRIVE_SONG + hash31(id))
            "kg" -> -(OFFSET_KG_SONG + hash31(id))
            "kw" -> -(OFFSET_KW_SONG + hash31(id))
            "mg" -> -(OFFSET_MG_SONG + hash31(id))
            "telegram" -> 0L // Telegram 使用原有 telegram 统一 ID，保持兼容
            "radio" -> 0L
            else -> -(OFFSET_KG_SONG + hash31("lx|$id"))
        }
    }

    fun albumIdFor(source: String, key: String): Long {
        val s = normalizeSource(source)
        val k = key.trim()
        val offset = when (s) {
            "wy" -> OFFSET_WY_ALBUM
            "tx" -> OFFSET_TX_ALBUM
            "navidrome" -> OFFSET_NAVIDROME_ALBUM
            "jellyfin" -> OFFSET_JELLYFIN_ALBUM
            "bilibili" -> OFFSET_BILIBILI_ALBUM
            "gdrive" -> OFFSET_GDRIVE_ALBUM
            "kg" -> OFFSET_KG_ALBUM
            "kw" -> OFFSET_KW_ALBUM
            "mg" -> OFFSET_MG_ALBUM
            else -> OFFSET_KG_ALBUM
        }
        return -(offset + hash31(k.lowercase()))
    }

    fun artistIdFor(source: String, name: String): Long {
        val s = normalizeSource(source)
        val offset = when (s) {
            "wy" -> OFFSET_WY_ARTIST
            "tx" -> OFFSET_TX_ARTIST
            "navidrome" -> OFFSET_NAVIDROME_ARTIST
            "jellyfin" -> OFFSET_JELLYFIN_ARTIST
            "bilibili" -> OFFSET_BILIBILI_ARTIST
            "gdrive" -> OFFSET_GDRIVE_ARTIST
            "kg" -> OFFSET_KG_ARTIST
            "kw" -> OFFSET_KW_ARTIST
            "mg" -> OFFSET_MG_ARTIST
            else -> OFFSET_KG_ARTIST
        }
        return -(offset + hash31(name.trim().lowercase()))
    }

    /** 与 Java/Kotlin String.hashCode 一致的稳定正数哈希（兼容旧同步 ID 算法）。 */
    fun hash31(value: String): Long = value.hashCode().toLong().absoluteValue

    /**
     * 从平台原始标识选出统一 cloud_id：
     * wy 用歌曲 id；tx 用 songmid；kg 用 hash；kw 用 hash(rid)；mg 用 id；其它用 id。
     */
    fun platformIdFor(source: String, info: LxSongInfo): String {
        return when (normalizeSource(source)) {
            "wy" -> info.id.ifBlank { info.songmid }
            "tx" -> info.songmid.ifBlank { info.id }
            "kg" -> info.hash.ifBlank { info.songmid }.ifBlank { info.id }
            "kw" -> info.hash.ifBlank { info.id }
            "mg" -> info.id.ifBlank { info.songmid }
            "bilibili" -> info.id.ifBlank { info.extra.substringAfter("bilibili://").substringBefore("/") }
            else -> info.id.ifBlank { info.songmid }.ifBlank { info.hash }
        }
    }

    /** 统一占位 URI：wy→netease://、tx→qqmusic://、bilibili→bilibili://、其它→cloud://lx/{json}。 */
    fun contentUriFor(
        source: String,
        platformId: String,
        info: LxSongInfo,
        overrideUri: String? = null
    ): String {
        if (!overrideUri.isNullOrBlank()) return overrideUri
        return when (normalizeSource(source)) {
            "wy" -> "netease://$platformId"
            "tx" -> "qqmusic://$platformId"
            "bilibili" -> info.extra.takeIf { it.startsWith("bilibili://") }
                ?: "bilibili://$platformId"
            else -> {
                val json = JSONObject().apply {
                    put("id", info.id.ifBlank { platformId })
                    put("songmid", info.songmid.ifBlank { if (normalizeSource(source) == "tx") platformId else info.id })
                    put("hash", info.hash.ifBlank { platformId })
                    put("name", info.name)
                    put("singer", info.singer)
                    put("artistIds", info.artistIds)
                    put("album", info.albumName)
                    put("pic", info.pic)
                    put("duration", info.duration)
                    put("source", normalizeSource(source))
                }.toString()
                "cloud://lx/" + URLEncoder.encode(json, "UTF-8")
            }
        }
    }

    /** 把时长统一为毫秒：脚本/搜索结果里 tx/kg/mg/kw 常见秒，网易云等为毫秒。 */
    fun normalizeDurationMs(source: String, duration: Long): Long {
        if (duration <= 0L) return 0L
        val s = normalizeSource(source)
        return when (s) {
            "tx", "kg", "mg", "kw" -> if (duration < 10_000L) duration * 1000L else duration
            else -> if (duration in 1..10_000L) duration * 1000L else duration
        }
    }

    /** 从统一 content_uri_string 解析 (source, platformId)，失败返回 null。 */
    fun parseCloudIdentity(contentUri: String): Pair<String, String>? {
        val uri = contentUri.trim()
        if (uri.isEmpty()) return null
        return when {
            uri.startsWith("netease://", ignoreCase = true) -> {
                val id = uri.removePrefix("netease://").substringBefore('?').substringBefore('/').trim()
                if (id.isEmpty()) null else "wy" to id
            }
            uri.startsWith("qqmusic://", ignoreCase = true) -> {
                val id = uri.removePrefix("qqmusic://").removePrefix("/").substringBefore('?').trim()
                if (id.isEmpty()) null else "tx" to id
            }
            uri.startsWith("gdrive://", ignoreCase = true) -> {
                val id = uri.removePrefix("gdrive://").substringBefore('?').trim()
                if (id.isEmpty()) null else "gdrive" to id
            }
            uri.startsWith("navidrome://", ignoreCase = true) -> {
                val id = uri.removePrefix("navidrome://").substringBefore('?').trim()
                if (id.isEmpty()) null else "navidrome" to id
            }
            uri.startsWith("jellyfin://", ignoreCase = true) -> {
                val id = uri.removePrefix("jellyfin://").substringBefore('?').trim()
                if (id.isEmpty()) null else "jellyfin" to id
            }
            uri.startsWith("bilibili://", ignoreCase = true) -> {
                val id = uri.removePrefix("bilibili://").substringBefore('/').substringBefore('?').trim()
                if (id.isEmpty()) null else "bilibili" to id
            }
            uri.startsWith("telegram://", ignoreCase = true) -> {
                val id = uri.removePrefix("telegram://").trim()
                if (id.isEmpty()) null else "telegram" to id
            }
            uri.startsWith("cloud://lx/", ignoreCase = true) -> {
                val encoded = uri.removePrefix("cloud://lx/")
                val jsonText = runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrNull() ?: return null
                val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
                val source = normalizeSource(obj.optString("source"))
                val id = when (source) {
                    "wy" -> obj.optString("id").ifBlank { obj.optString("songmid") }
                    "tx" -> obj.optString("songmid").ifBlank { obj.optString("id") }
                    "kg" -> obj.optString("hash").ifBlank { obj.optString("songmid") }.ifBlank { obj.optString("id") }
                    "kw" -> obj.optString("hash").ifBlank { obj.optString("id") }
                    else -> obj.optString("id").ifBlank { obj.optString("songmid") }.ifBlank { obj.optString("hash") }
                }.trim()
                if (id.isEmpty()) null else source to id
            }
            else -> null
        }
    }

    /** 从 cloud://lx/{json} 解码出 LxSongInfo（用于迁移/下载回写/元数据补全）。 */
    fun decodeLxSongInfo(contentUri: String): LxSongInfo? {
        if (!contentUri.startsWith("cloud://lx/", ignoreCase = true)) return null
        val encoded = contentUri.removePrefix("cloud://lx/")
        val jsonText = runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrNull() ?: return null
        val json = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        return LxSongInfo(
            id = json.optString("id"),
            songmid = json.optString("songmid"),
            hash = json.optString("hash"),
            name = json.optString("name"),
            singer = json.optString("singer"),
            artistIds = json.optString("artistIds"),
            albumName = json.optString("album"),
            duration = json.optLong("duration", 0L),
            pic = json.optString("pic"),
            source = normalizeSource(json.optString("source"))
        )
    }
}
