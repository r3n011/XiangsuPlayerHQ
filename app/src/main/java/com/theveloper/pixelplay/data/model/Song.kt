package com.theveloper.pixelplay.data.model

import android.os.Parcelable
import androidx.compose.runtime.Immutable
import kotlinx.parcelize.Parcelize

@Immutable
@Parcelize
data class Song(
    val id: String,
    val title: String,
    /**
     * Legacy artist display string.
     * - With multi-artist parsing enabled by default, this typically contains only the primary artist for backward compatibility.
     * For accurate display of all artists, use the [artists] list and [displayArtist] property.
     */
    val artist: String,
    val artistId: Long, // Primary artist ID for backward compatibility
    val artists: List<ArtistRef> = emptyList(), // All artists for multi-artist support
    val album: String,
    val albumId: Long,
    val albumArtist: String? = null, // Album artist from metadata
    val path: String, // Added for direct file system access
    val contentUriString: String,
    val albumArtUriString: String?,
    val duration: Long,
    val genre: String? = null,
    val lyrics: String? = null,
    val isFavorite: Boolean = false,
    val trackNumber: Int = 0,
    val discNumber: Int? = null,
    val year: Int = 0,
    val dateAdded: Long = 0,
    val dateModified: Long = 0,
    val mimeType: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val telegramFileId: Int? = null, // ID of the file in Telegram
    val telegramChatId: Long? = null, // ID of the chat where the file is located
    val neteaseId: Long? = null, // Netease Cloud Music song ID
    val gdriveFileId: String? = null, // Google Drive file ID
    val qqMusicMid: String? = null, // QQ Music song MID
    val navidromeId: String? = null, // Navidrome song ID
    val jellyfinId: String? = null, // Jellyfin item ID
    val bilibiliBvid: String? = null, // Bilibili video BV ID
    /** 与 songs.source_type 一致：0=本地，非 0=在线/云来源（见 SourceType） */
    val sourceType: Int = 0,
    /** 统一云歌曲来源键（wy/tx/kg/kw/mg/bilibili/...），本地为 null */
    val cloudSource: String? = null,
    /** 统一云歌曲平台内 ID */
    val cloudId: String? = null,
    /** 已下载到本地的文件路径（SAF content:// 或绝对路径）；播放时优先使用 */
    val localFilePath: String? = null,
    /** 用户主动保存/收藏的云歌曲（同步清理时受保护） */
    val isUserSaved: Boolean = false,
) : Parcelable {
    /**
     * 统一在线/离线判定：数据库行直接取 source_type；内存构造的云歌曲（未写库）按 URI 推断。
     */
    val effectiveSourceType: Int
        get() = if (sourceType != 0) sourceType
        else com.theveloper.pixelplay.data.database.SourceType.fromContentUri(contentUriString)

    val isOnline: Boolean
        get() = effectiveSourceType != com.theveloper.pixelplay.data.database.SourceType.LOCAL

    /** 是否可离线播放：本地歌曲，或已下载到本地的在线歌曲。 */
    val isAvailableOffline: Boolean
        get() = !isOnline || !localFilePath.isNullOrBlank()

    /**
     * Returns the display string for artists.
     * If multiple artists exist (populated during sync), joins them with ", ".
     * Falls back to the raw artist field (splitting is done at sync time, not display time).
     */
    val displayArtist: String
        get() {
            if (artists.isNotEmpty()) {
                return artists.sortedByDescending { it.isPrimary }.joinToString(", ") { it.name }
            }
            return artist
        }

    /**
     * Returns the primary artist from the artists list,
     * or creates one from the legacy artist field.
     */
    val primaryArtist: ArtistRef
        get() = artists.find { it.isPrimary }
            ?: artists.firstOrNull()
            ?: ArtistRef(id = artistId, name = artist, isPrimary = true)

    /**
     * 是否为广播电台（radio-browser.info）歌曲。
     * 判断依据：
     * - 播放中的电台歌曲 id 以 radio:// 开头；
     * - 收藏中持久化的电台歌曲 contentUriString 为可直接播放的 http(s) 实时流，
     *   且 path 与 contentUriString 相同（与云歌曲 cloud:///netease:// 区分）。
     */
    val isRadioStation: Boolean
        get() {
            if (id.startsWith("radio://")) return true
            // 漫游歌曲虽然 contentUriString 也是 http(s) 直链（path 相同），但它是普通歌曲，
            // 不是电台，必须排除，否则漫游切歌会被误判为电台播放器
            if (id.startsWith("roaming_")) return false
            // 每日推荐歌曲（id 以 daily_ 开头）解析出的播放直链同样是 http(s) 且 path==contentUriString，
            // 必须排除，否则每日推荐切歌会被误判为电台、错误切到广播播放器
            if (id.startsWith("daily_")) return false
            val contentUri = contentUriString
            val isHttpUri = contentUri.startsWith("http://", ignoreCase = true) ||
                contentUri.startsWith("https://", ignoreCase = true)
            return isHttpUri && path == contentUri
        }

    companion object {
        fun emptySong(): Song {
            return Song(
                id = "-1",
                title = "",
                artist = "",
                artistId = -1L,
                artists = emptyList(),
                album = "",
                albumId = -1L,
                albumArtist = null,
                path = "",
                contentUriString = "",
                albumArtUriString = null,
                duration = 0L,
                genre = null,
                lyrics = null,
                isFavorite = false,
                trackNumber = 0,
                discNumber = null,
                year = 0,
                dateAdded = 0,
                dateModified = 0,
                mimeType = "-",
                bitrate = 0,
                sampleRate = 0,
                telegramFileId = null,
                telegramChatId = null,
                neteaseId = null,
                gdriveFileId = null,
                qqMusicMid = null,
                navidromeId = null,
                jellyfinId = null
            )
        }
    }
}
