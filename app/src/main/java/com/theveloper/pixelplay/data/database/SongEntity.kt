package com.theveloper.pixelplay.data.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.theveloper.pixelplay.data.model.ArtistRef
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.utils.LocalArtworkUri
import com.theveloper.pixelplay.utils.PinyinSortKey
import com.theveloper.pixelplay.utils.normalizeMetadataText
import com.theveloper.pixelplay.utils.normalizeMetadataTextOrEmpty
import org.json.JSONArray
import org.json.JSONObject

/** Integer constants for the `source_type` column — faster than LIKE checks on URI scheme. */
object SourceType {
    const val LOCAL = 0
    const val TELEGRAM = 1
    const val NETEASE = 2
    const val GDRIVE = 3
    const val QQMUSIC = 4
    const val NAVIDROME = 5
    const val JELLYFIN = 6
    const val CLOUD_LX = 7
    const val BILIBILI = 8

    /** Derive source type from a content URI string (fallback for migration / conversion). */
    fun fromContentUri(uri: String): Int = when {
        uri.startsWith("telegram://") -> TELEGRAM
        uri.startsWith("netease://") -> NETEASE
        uri.startsWith("gdrive://") -> GDRIVE
        uri.startsWith("qqmusic://") -> QQMUSIC
        uri.startsWith("navidrome://") -> NAVIDROME
        uri.startsWith("jellyfin://") -> JELLYFIN
        uri.startsWith("cloud://lx/") -> CLOUD_LX
        uri.startsWith("bilibili://") -> BILIBILI
        else -> LOCAL
    }

    /** Checks whether a content URI belongs to a cloud/JS-engine song that needs dynamic URL resolution. */
    fun isCloudLxUri(uri: String): Boolean = uri.startsWith("cloud://lx/")

    /** Whether the integer source type represents an online/cloud song. */
    fun isOnlineSource(sourceType: Int): Boolean = sourceType != LOCAL
}

@Entity(
    tableName = "songs",
    indices = [
        Index(value = ["title"], unique = false),
        Index(value = ["album_id"], unique = false),
        Index(value = ["artist_id"], unique = false),
        Index(value = ["artist_name"], unique = false),
        Index(value = ["genre"], unique = false),
        Index(value = ["parent_directory_path"], unique = false),
        Index(value = ["file_path"], unique = false),
        Index(value = ["content_uri_string"], unique = false),
        Index(value = ["date_added"], unique = false),
        Index(value = ["date_modified"], unique = false),
        Index(value = ["duration"], unique = false),
        Index(value = ["source_type"], unique = false),
        Index(value = ["cloud_source", "cloud_id"], unique = false),
        Index(value = ["parent_directory_path", "source_type", "album_id"], unique = false),
        Index(value = ["parent_directory_path", "source_type", "id"], unique = false)
    ],
    foreignKeys = [
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["album_id"],
            onDelete = ForeignKey.CASCADE // Si un álbum se borra, sus canciones también
        ),
        ForeignKey(
            entity = ArtistEntity::class,
            parentColumns = ["id"],
            childColumns = ["artist_id"],
            onDelete = ForeignKey.SET_NULL // Si un artista se borra, el artist_id de la canción se pone a null
                                          // o podrías elegir CASCADE si las canciones no deben existir sin artista.
                                          // SET_NULL es más flexible si las canciones pueden ser de "Artista Desconocido".
        )
    ]
)
data class SongEntity(
    @PrimaryKey val id: Long,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist_name") val artistName: String, // Display string (combined or primary)
    @ColumnInfo(name = "artist_id") val artistId: Long, // Primary artist ID for backward compatibility
    @ColumnInfo(name = "album_artist") val albumArtist: String? = null, // Album artist from metadata
    @ColumnInfo(name = "album_name") val albumName: String,
    @ColumnInfo(name = "album_id") val albumId: Long, // index = true eliminado
    @ColumnInfo(name = "content_uri_string") val contentUriString: String,
    @ColumnInfo(name = "album_art_uri_string") val albumArtUriString: String?,
    @ColumnInfo(name = "duration") val duration: Long,
    @ColumnInfo(name = "genre") val genre: String?,
    @ColumnInfo(name = "file_path") val filePath: String, // Added filePath
    @ColumnInfo(name = "parent_directory_path") val parentDirectoryPath: String, // Added for directory filtering
    @ColumnInfo(name = "is_favorite", defaultValue = "0") val isFavorite: Boolean = false,
    @ColumnInfo(name = "lyrics", defaultValue = "null") val lyrics: String? = null,
    @ColumnInfo(name = "track_number", defaultValue = "0") val trackNumber: Int = 0,
    @ColumnInfo(name = "disc_number", defaultValue = "null") val discNumber: Int? = null,
    @ColumnInfo(name = "year", defaultValue = "0") val year: Int = 0,
    @ColumnInfo(name = "date_added", defaultValue = "0") val dateAdded: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "date_modified", defaultValue = "0") val dateModified: Long = 0,
    @ColumnInfo(name = "mime_type") val mimeType: String? = null,
    @ColumnInfo(name = "bitrate") val bitrate: Int? = null, // bits per second
    @ColumnInfo(name = "sample_rate") val sampleRate: Int? = null, // Hz
    @ColumnInfo(name = "telegram_chat_id") val telegramChatId: Long? = null,
    @ColumnInfo(name = "telegram_file_id") val telegramFileId: Int? = null,
    @ColumnInfo(name = "artists_json") val artistsJson: String? = null,
    @ColumnInfo(name = "source_type", defaultValue = "0") val sourceType: Int = SourceType.LOCAL,
    /** 统一云歌曲来源键（wy/tx/kg/kw/mg/bilibili/...），本地歌曲为 null */
    @ColumnInfo(name = "cloud_source") val cloudSource: String? = null,
    /** 统一云歌曲平台内 ID（网易云 id / QQ songmid / 酷狗 hash ...） */
    @ColumnInfo(name = "cloud_id") val cloudId: String? = null,
    /** 用户主动保存/收藏的云歌曲：云歌单同步清理时受保护 */
    @ColumnInfo(name = "is_user_saved", defaultValue = "0") val isUserSaved: Boolean = false,
    /** 已下载到本地的文件路径（SAF content:// 或绝对路径）；播放时优先使用 */
    @ColumnInfo(name = "local_file_path") val localFilePath: String? = null
) {
    /**
     * 名称的拼音排序键（ICU CollationKey 字节串）。
     *
     * 放在类体而不是主构造参数：**不参与 data class 的 equals/hashCode**，
     * 零改动现有调用方；[init] 在构造时自动补键（几微秒），从数据库读出时
     * Room 会覆盖为库中存储的值。SQL 侧 `ORDER BY title_sort_key`（BLOB 字节序）
     * 即拼音顺序，见 PinyinSortKey。
     */
    @ColumnInfo(name = "title_sort_key")
    var titleSortKey: ByteArray? = null

    @ColumnInfo(name = "artist_sort_key")
    var artistSortKey: ByteArray? = null

    @ColumnInfo(name = "album_sort_key")
    var albumSortKey: ByteArray? = null

    init {
        if (titleSortKey == null) titleSortKey = PinyinSortKey.of(title)
        if (artistSortKey == null) artistSortKey = PinyinSortKey.of(artistName)
        if (albumSortKey == null) albumSortKey = PinyinSortKey.of(albumName)
    }
}

private fun SongEntity.toSongInternal(artists: List<ArtistRef>): Song {
    return Song(
        id = this.id.toString(),
        title = this.title.normalizeMetadataTextOrEmpty(),
        artist = this.artistName.normalizeMetadataTextOrEmpty(),
        artistId = this.artistId,
        artists = artists,
        album = this.albumName.normalizeMetadataTextOrEmpty(),
        albumId = this.albumId,
        albumArtist = this.albumArtist?.normalizeMetadataText(),
        path = this.filePath, // Map the file path
        contentUriString = this.contentUriString,
        albumArtUriString = LocalArtworkUri.resolveSongArtworkUri(
            storedUri = this.albumArtUriString,
            songId = this.id,
            contentUriString = this.contentUriString
        ),
        duration = this.duration,
        genre = this.genre.normalizeMetadataText(),
        lyrics = this.lyrics?.normalizeMetadataText(),
        isFavorite = this.isFavorite,
        trackNumber = this.trackNumber,
        discNumber = this.discNumber,
        dateAdded = this.dateAdded,
        dateModified = this.dateModified,
        year = this.year,
        // Parse Telegram metadata from contentUriString
        telegramChatId = if (this.contentUriString.startsWith("telegram://")) {
            this.contentUriString.removePrefix("telegram://").split("/").getOrNull(0)?.toLongOrNull()
        } else null,
        telegramFileId = if (this.contentUriString.startsWith("telegram://")) {
            this.contentUriString.removePrefix("telegram://").split("/").getOrNull(1)?.toIntOrNull()
        } else null,
        neteaseId = if (this.contentUriString.startsWith("netease://")) {
            this.contentUriString
                .removePrefix("netease://")
                .substringBefore('?')
                .toLongOrNull()
        } else null,
        gdriveFileId = if (this.contentUriString.startsWith("gdrive://")) {
            this.contentUriString.removePrefix("gdrive://")
        } else null,
        qqMusicMid = if (this.contentUriString.startsWith("qqmusic://")) {
            this.contentUriString.removePrefix("qqmusic://")
        } else null,
        navidromeId = if (this.contentUriString.startsWith("navidrome://")) {
            this.contentUriString.removePrefix("navidrome://")
        } else null,
        jellyfinId = if (this.contentUriString.startsWith("jellyfin://")) {
            this.contentUriString.removePrefix("jellyfin://")
        } else null,
        bilibiliBvid = if (this.contentUriString.startsWith("bilibili://")) {
            this.contentUriString
                .removePrefix("bilibili://")
                .substringBefore("/")
                .takeIf { it.startsWith("BV", ignoreCase = true) }
        } else null,
        mimeType = this.mimeType,
        bitrate = this.bitrate,
        sampleRate = this.sampleRate,
        sourceType = this.sourceType,
        cloudSource = this.cloudSource,
        cloudId = this.cloudId,
        localFilePath = this.localFilePath
    )
}

fun SongEntity.toSong(): Song {
    val artists = parseArtistsJson(this.artistsJson)
    return toSongInternal(artists = artists)
}

/**
 * Parses the artists_json column back into a list of ArtistRef.
 */
private fun parseArtistsJson(json: String?): List<ArtistRef> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            ArtistRef(
                id = obj.getLong("id"),
                name = obj.getString("name"),
                isPrimary = obj.optBoolean("primary", false)
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}

/**
 * Serializes a list of ArtistRef to JSON for storage in artists_json column.
 */
fun serializeArtistRefs(artists: List<ArtistRef>): String {
    val arr = JSONArray()
    artists.forEach { ref ->
        arr.put(JSONObject().apply {
            put("id", ref.id)
            put("name", ref.name)
            put("primary", ref.isPrimary)
        })
    }
    return arr.toString()
}

/**
 * Converts a SongEntity to Song with artists from the junction table.
 */
fun SongEntity.toSongWithArtistRefs(artists: List<ArtistEntity>, crossRefs: List<SongArtistCrossRef>): Song {
    val crossRefByArtistId = crossRefs.associateBy { it.artistId }
    val artistRefs = artists.map { artist ->
        val crossRef = crossRefByArtistId[artist.id]
        ArtistRef(
            id = artist.id,
            name = artist.name.normalizeMetadataTextOrEmpty(),
            isPrimary = crossRef?.isPrimary ?: false
        )
    }.sortedByDescending { it.isPrimary }

    return toSongInternal(artists = artistRefs)
}

fun List<SongEntity>.toSongs(): List<Song> {
    return this.map { it.toSong() }
}

// El modelo Song usa id como String, pero la entidad lo necesita como Long (de MediaStore)
// El modelo Song no tiene filePath, así que no se puede mapear desde ahí directamente.
// filePath y parentDirectoryPath se poblarán desde MediaStore en el SyncWorker.
fun Song.toEntity(filePathFromMediaStore: String, parentDirFromMediaStore: String): SongEntity {
    return SongEntity(
        id = this.id.toLong(),
        title = this.title,
        artistName = this.artist,
        artistId = this.artistId,
        albumArtist = this.albumArtist,
        albumName = this.album,
        albumId = this.albumId,
        contentUriString = this.contentUriString,
        albumArtUriString = this.albumArtUriString,
        duration = this.duration,
        genre = this.genre,
        isFavorite = this.isFavorite,
        lyrics = this.lyrics,
        trackNumber = this.trackNumber,
        discNumber = this.discNumber,
        filePath = filePathFromMediaStore,
        parentDirectoryPath = parentDirFromMediaStore,
        dateAdded = this.dateAdded,
        dateModified = this.dateModified,
        year = this.year,
        mimeType = this.mimeType,
        bitrate = this.bitrate,
        sampleRate = this.sampleRate,
        sourceType = SourceType.fromContentUri(this.contentUriString),
        cloudSource = LibraryIdSpace.parseCloudIdentity(this.contentUriString)?.first,
        cloudId = LibraryIdSpace.parseCloudIdentity(this.contentUriString)?.second,
        localFilePath = this.localFilePath
    )
}

/** Lightweight projection for backup song matching. */
data class SongSummary(
    val id: Long,
    val title: String,
    @ColumnInfo(name = "artist_name") val artistName: String,
    @ColumnInfo(name = "album_name") val albumName: String,
    val duration: Long
)

// Sobrecarga o alternativa si los paths no están disponibles o no son necesarios al convertir de Modelo a Entidad
// (menos probable que se use si la entidad siempre requiere los paths)
fun Song.toEntityWithoutPaths(): SongEntity {
    return SongEntity(
        id = this.id.toLong(),
        title = this.title,
        artistName = this.artist,
        artistId = this.artistId,
        albumArtist = this.albumArtist,
        albumName = this.album,
        albumId = this.albumId,
        contentUriString = this.contentUriString,
        albumArtUriString = this.albumArtUriString,
        duration = this.duration,
        genre = this.genre,
        isFavorite = this.isFavorite,
        lyrics = this.lyrics,
        trackNumber = this.trackNumber,
        discNumber = this.discNumber,
        filePath = "",
        parentDirectoryPath = "",
        dateAdded = this.dateAdded,
        dateModified = this.dateModified,
        year = this.year,
        mimeType = this.mimeType,
        bitrate = this.bitrate,
        sampleRate = this.sampleRate,
        sourceType = SourceType.fromContentUri(this.contentUriString),
        cloudSource = LibraryIdSpace.parseCloudIdentity(this.contentUriString)?.first,
        cloudId = LibraryIdSpace.parseCloudIdentity(this.contentUriString)?.second
    )
}
