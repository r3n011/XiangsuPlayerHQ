package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.match.SongMatcher
import com.theveloper.pixelplay.data.backup.match.SongRefFactory
import com.theveloper.pixelplay.data.backup.model.AlbumEntry
import com.theveloper.pixelplay.data.backup.model.ArtistEntry
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.LibraryPayload
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.SongEntry
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * library：songs/albums/artists 元数据 + 歌手自定义图 + 专辑封面 Base64（>2MB 跳过）。
 *
 * 恢复时按跨端匹配规则 upsert：只更新本机已存在的曲目/专辑/歌手元数据，
 * 无法匹配的条目计入 unmatched，不凭空插入外键不存在的行。
 */
@Singleton
class LibraryModuleHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicDao: MusicDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.LIBRARY

    override suspend fun estimateEntryCount(): Int = withContext(Dispatchers.IO) {
        musicDao.getSongCountOnce()
    }

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val songs = musicDao.getAllSongsList()
        val albums = musicDao.getAllAlbumsList(emptyList(), false, 0)
        val artists = musicDao.getAllArtistsListRaw()

        // 封面内嵌的总预算。Base64 会让体积膨胀 1/3，而单模块 JSON 的导入上限是 64MB：
        // 超了之后 library 整个模块都读不回来。同一张封面（同一 URI）只内嵌一次。
        val artwork = ArtworkBudget(MAX_ARTWORK_TOTAL_CHARS) { readArtworkBase64(it) }

        val payload = LibraryPayload(
            songs = songs.map { entity ->
                SongEntry(
                    songId = entity.id.toString(),
                    title = entity.title,
                    artist = entity.artistName,
                    album = entity.albumName,
                    durationMs = entity.duration,
                    filePath = SongRefFactory.relativePath(entity.filePath),
                    sourceType = SongRefFactory.sourceType(entity.sourceType),
                    externalId = SongRefFactory.externalId(entity),
                    trackNumber = entity.trackNumber,
                    discNumber = entity.discNumber ?: 0,
                    year = entity.year,
                    mimeType = entity.mimeType,
                    bitrate = entity.bitrate ?: 0,
                    sampleRate = entity.sampleRate ?: 0,
                    sizeBytes = runCatching { File(entity.filePath).length() }.getOrDefault(0L),
                    dateAddedMs = entity.dateAdded,
                    // 歌曲级封面在导入时不会被用到（恢复只回写专辑 / 歌手图片），所以不再逐首内嵌。
                    // 以前每首歌都塞一份 Base64，几千首歌的曲库能撑出几百 MB，导出又慢又容易失败。
                    artworkBase64 = null
                )
            },
            albums = albums.map { album ->
                AlbumEntry(
                    albumId = album.id.toString(),
                    name = album.title,
                    artist = album.artistName,
                    albumArtist = album.albumArtist,
                    year = album.year,
                    songCount = album.songCount,
                    dateAddedMs = album.dateAdded,
                    artworkBase64 = artwork.embed(album.albumArtUriString)
                )
            },
            artists = artists.map { artist ->
                ArtistEntry(
                    artistId = artist.id.toString(),
                    name = artist.name,
                    imageUrl = artist.imageUrl.orEmpty(),
                    customImageBase64 = artwork.embed(artist.customImageUri),
                    songCount = artist.trackCount,
                    albumCount = 0,
                    biography = null
                )
            }
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, LibraryPayload::class.java) }
                .getOrNull() ?: LibraryPayload()

            val localSongs = musicDao.getAllSongsList()
            val byId = localSongs.associateBy { it.id }
            val index = musicDao.loadLocalSongIndex()

            var unmatched = 0
            var restored = 0

            // songs：只 update 元数据，避免插入外键不存在的歌曲
            parsed.songs.forEach { song ->
                val ref = song.toSongRef()
                val candidate = SongMatcher.match(ref, index.candidates)
                val local = candidate?.let { byId[it.id] }
                if (local == null) {
                    unmatched++
                } else {
                    runCatching {
                        musicDao.updateSongMetadata(
                            songId = local.id,
                            title = song.title,
                            artist = song.artist,
                            artistId = local.artistId,
                            artistsJson = local.artistsJson,
                            album = song.album,
                            genre = local.genre,
                            trackNumber = song.trackNumber,
                            discNumber = song.discNumber.takeIf { it > 0 }
                        )
                    }.onFailure { Log.w(TAG, "update song ${local.id} failed", it) }
                    restored++
                }
            }

            // albums：按 id 或 title+artist 匹配，仅回写封面
            val localAlbums = musicDao.getAllAlbumsList(emptyList(), false, 0)
            parsed.albums.forEach { album ->
                val target = localAlbums.firstOrNull { it.id.toString() == album.albumId }
                    ?: localAlbums.firstOrNull {
                        SongMatcher.normalize(it.title) == SongMatcher.normalize(album.name) &&
                            SongMatcher.normalize(it.artistName) == SongMatcher.normalize(album.artist)
                    }
                if (target == null) {
                    unmatched++
                } else {
                    album.artworkBase64?.let { base64 ->
                        writeBase64Images(base64, "album_art_${target.id}.jpg")?.let { file ->
                            runCatching { musicDao.updateAlbumArt(target.id, file.absolutePath) }
                        }
                    }
                    restored++
                }
            }

            // artists：按 id 或名称匹配，回写图片
            val localArtists = musicDao.getAllArtistsListRaw()
            parsed.artists.forEach { artist ->
                val artistId = artist.artistId.toLongOrNull()
                    ?.takeIf { id -> localArtists.any { it.id == id } }
                    ?: musicDao.getArtistIdByName(artist.name)
                if (artistId == null) {
                    unmatched++
                } else {
                    if (artist.imageUrl.isNotBlank()) {
                        runCatching { musicDao.updateArtistImageUrl(artistId, artist.imageUrl) }
                    }
                    artist.customImageBase64?.let { base64 ->
                        writeBase64Images(base64, "artist_art_${artistId}.jpg")?.let { file ->
                            runCatching { musicDao.updateArtistCustomImage(artistId, file.absolutePath) }
                        }
                    }
                    restored++
                }
            }

            buildReport(
                section = section,
                restored = restored,
                unmatched = unmatched
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun SongEntry.toSongRef() = com.theveloper.pixelplay.data.backup.model.SongRef(
        songId = songId,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        filePath = filePath,
        sourceType = sourceType,
        externalId = externalId
    )

    private fun readArtworkBase64(uriOrPath: String?): String? {
        if (uriOrPath.isNullOrBlank()) return null
        return runCatching {
            val bytes = if (uriOrPath.startsWith("/")) {
                val file = File(uriOrPath)
                if (!file.exists() || file.length() == 0L || file.length() > MAX_ARTWORK_BYTES) return null
                file.readBytes()
            } else {
                context.contentResolver.openInputStream(Uri.parse(uriOrPath))?.use { input ->
                    val data = input.readBytes()
                    if (data.size > MAX_ARTWORK_BYTES) return null
                    data
                } ?: return null
            }
            if (bytes.size > MAX_ARTWORK_BYTES) return null
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.onFailure { Log.w(TAG, "read artwork failed: $uriOrPath", it) }.getOrNull()
    }

    private fun writeBase64Images(base64: String, fileName: String): File? = runCatching {
        val bytes = Base64.decode(base64, Base64.NO_WRAP)
        if (bytes.size > MAX_ARTWORK_BYTES) return null
        File(context.filesDir, fileName).apply { writeBytes(bytes) }
    }.onFailure { Log.w(TAG, "write image $fileName failed", it) }.getOrNull()

    companion object {
        private const val TAG = "LibraryModuleHandler"
        private const val MAX_ARTWORK_BYTES = 2L * 1024 * 1024

        /** library 模块里封面 Base64 的总预算（按字符数计），留足余量不触碰单模块 64MB 的导入上限 */
        internal const val MAX_ARTWORK_TOTAL_CHARS = 24L * 1024 * 1024
    }
}

/**
 * 导出时封面内嵌的预算：同一 URI 只读一次并复用；累计超出上限后不再内嵌（返回 null）。
 * 上限按 Base64 字符数计，也就是它在 JSON 里实际占的长度。
 */
internal class ArtworkBudget(
    private val maxTotalChars: Long,
    private val read: (String) -> String?,
) {
    private val cache = HashMap<String, String?>()
    private var spent = 0L

    fun embed(uriOrPath: String?): String? {
        if (uriOrPath.isNullOrBlank()) return null
        if (cache.containsKey(uriOrPath)) return cache[uriOrPath]
        val base64 = read(uriOrPath)
        if (base64 == null) {
            cache[uriOrPath] = null
            return null
        }
        if (spent + base64.length > maxTotalChars) return null
        spent += base64.length
        cache[uriOrPath] = base64
        return base64
    }
}
