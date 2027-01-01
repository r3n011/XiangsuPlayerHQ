package com.theveloper.pixelplay.data.database

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SimpleSQLiteQuery
import com.theveloper.pixelplay.utils.AudioMeta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

private val SONG_SEARCH_QUERY_TOKEN_REGEX = Regex("""[\p{L}\p{N}]+""")
private const val EMPTY_SONG_SEARCH_MATCH_QUERY = "pixelplayemptyquery*"

private fun buildSongTitleSearchMatchQuery(query: String): String {
    val tokens = SONG_SEARCH_QUERY_TOKEN_REGEX
        .findAll(query)
        .map { it.value.trim() }
        .filter { it.isNotEmpty() }
        .take(6)
        .toList()

    if (tokens.isEmpty()) return EMPTY_SONG_SEARCH_MATCH_QUERY

    return tokens.joinToString(separator = " AND ") { "title:${it}*" }
}

private fun buildSongSearchMatchQuery(query: String): String {
    val tokens = SONG_SEARCH_QUERY_TOKEN_REGEX
        .findAll(query)
        .map { it.value.trim() }
        .filter { it.isNotEmpty() }
        .take(6)
        .toList()

    if (tokens.isEmpty()) return EMPTY_SONG_SEARCH_MATCH_QUERY

    return tokens.joinToString(separator = " AND ") { "${it}*" }
}

// ─── CursorWindow 防护（2MB/窗口，见 SongPayloadGuard）────────────────────────
//
// Android 把整段结果（或窗口）放进 2MB 的 CursorWindow。单行放不下时，SQLiteCursor 的
// onMove() 依然无条件返回 true，紧接着的 getLong()/getString() 才抛
// IllegalStateException("Couldn't read row N, col 0 from CursorWindow")，于是 songs 表的
// 任何宽查询都会崩（线上报告：MusicDao_Impl.getAllSongs 第 600 行）。
// 因此下面所有 TEXT 列一律 substr() 截断到安全长度，保证单行远小于窗口预算；
// 被截断的值本来就是解析异常的脏数据（损坏的 ID3 标签、误写入的 base64 等）。
// 列名保持 AS 别名不变，Room 的实体映射按列名取值，不受影响。
// 截断上限（字符数）：元数据 1024 / genre 256 / mime 128 / URI 与路径 4096 /
// artists_json 16384 / lyrics 262144（正常 LRC 远低于此，超限即为脏数据）。
private const val SONG_DETAIL_PROJECTION = """
    songs.id AS id,
    substr(songs.title, 1, 1024) AS title,
    substr(songs.artist_name, 1, 1024) AS artist_name,
    songs.artist_id AS artist_id,
    substr(songs.album_artist, 1, 1024) AS album_artist,
    substr(songs.album_name, 1, 1024) AS album_name,
    songs.album_id AS album_id,
    substr(songs.content_uri_string, 1, 4096) AS content_uri_string,
    substr(songs.album_art_uri_string, 1, 4096) AS album_art_uri_string,
    songs.duration AS duration,
    substr(songs.genre, 1, 256) AS genre,
    substr(songs.file_path, 1, 4096) AS file_path,
    substr(songs.parent_directory_path, 1, 4096) AS parent_directory_path,
    songs.is_favorite AS is_favorite,
    substr(COALESCE(song_lyrics.content, songs.lyrics), 1, 262144) AS lyrics,
    songs.track_number AS track_number,
    songs.disc_number AS disc_number,
    songs.year AS year,
    songs.date_added AS date_added,
    songs.date_modified AS date_modified,
    substr(songs.mime_type, 1, 128) AS mime_type,
    songs.bitrate AS bitrate,
    songs.sample_rate AS sample_rate,
    songs.telegram_chat_id AS telegram_chat_id,
    songs.telegram_file_id AS telegram_file_id,
    substr(songs.artists_json, 1, 16384) AS artists_json,
    songs.source_type AS source_type,
    songs.cloud_source AS cloud_source,
    songs.cloud_id AS cloud_id,
    songs.is_user_saved AS is_user_saved,
    substr(songs.local_file_path, 1, 4096) AS local_file_path
"""

// Projection for list queries: excludes lyrics to prevent CursorWindow overflow (2MB limit)
// when loading large libraries. Lyrics are only needed for the Now Playing screen (getSongById).
//
// 每个 TEXT 列再加 substr() 上限（截断上限与 SongPayloadGuard 保持同一量级）：
// 单行永远装得进 CursorWindow，线上崩溃 MusicDao_Impl.getAllSongs "Couldn't read row 600"
// 即由超长单行（多为损坏元数据）触发。列名用 AS 保持不变，Room 实体映射不受影响。
private const val SONG_LIST_PROJECTION = """
    id,
    substr(title, 1, 1024) AS title,
    substr(artist_name, 1, 1024) AS artist_name,
    artist_id,
    substr(album_artist, 1, 1024) AS album_artist,
    substr(album_name, 1, 1024) AS album_name,
    album_id,
    substr(content_uri_string, 1, 4096) AS content_uri_string,
    substr(album_art_uri_string, 1, 4096) AS album_art_uri_string,
    duration,
    substr(genre, 1, 256) AS genre,
    substr(file_path, 1, 4096) AS file_path,
    substr(parent_directory_path, 1, 4096) AS parent_directory_path,
    is_favorite,
    NULL AS lyrics,
    track_number,
    disc_number,
    year,
    date_added,
    date_modified,
    substr(mime_type, 1, 128) AS mime_type,
    bitrate,
    sample_rate,
    telegram_chat_id,
    telegram_file_id,
    substr(artists_json, 1, 16384) AS artists_json,
    source_type,
    cloud_source,
    cloud_id,
    is_user_saved,
    substr(local_file_path, 1, 4096) AS local_file_path,
    title_sort_key,
    artist_sort_key,
    album_sort_key
"""

data class DeviceCapabilitySongRow(
    val filePath: String,
    val contentUriString: String,
    val mimeType: String?,
    val duration: Long,
    val bitrate: Int?,
    val sampleRate: Int?,
    val sourceType: Int
)

/**
 * Aggregate audio statistics for the diagnostic performance report.
 * Computed in a single SQL pass so it stays cheap even on large libraries —
 * we never materialize every row. File-size figures are *estimated* from
 * bitrate × duration because raw byte sizes are not stored in the DB; this
 * avoids per-file filesystem stat calls just to build a report.
 */
data class LibraryAudioStatsRow(
    val totalCount: Int,
    val localCount: Int,
    val cloudCount: Int,
    val hiResCount: Int,
    val ultraHiResCount: Int,
    val likelyExpensiveCount: Int,
    val maxBitrate: Int?,
    val minSampleRate: Int?,
    val maxSampleRate: Int?,
    val estMinBytes: Long?,
    val estAvgBytes: Double?,
    val estMaxBytes: Long?
)

data class MimeTypeCountRow(
    val mimeType: String?,
    val count: Int
)

@Dao
interface MusicDao {

    // --- Insert Operations ---
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongsIgnoreConflicts(songs: List<SongEntity>): List<Long>

    @Update
    suspend fun updateSongs(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlbumsIgnoreConflicts(albums: List<AlbumEntity>): List<Long>

    @Update
    suspend fun updateAlbums(albums: List<AlbumEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArtistsIgnoreConflicts(artists: List<ArtistEntity>): List<Long>

    @Update
    suspend fun updateArtists(artists: List<ArtistEntity>)

    // Raw single-batch lookups: the IN clause must stay under SQLITE_MAX_VARIABLE_NUMBER placeholders.
    @Query("SELECT * FROM artists WHERE id IN (:artistIds)")
    suspend fun getArtistsByIdsBatch(artistIds: List<Long>): List<ArtistEntity>

    @Query("SELECT * FROM albums WHERE id IN (:albumIds)")
    suspend fun getAlbumsByIdsBatch(albumIds: List<Long>): List<AlbumEntity>

    /**
     * Chunked ID lookups: an IN list beyond the SQLite variable limit (999 on older devices)
     * throws "too many SQL variables" — e.g. incremental sync merging a 1000+ artist library.
     * Splitting into batches keeps every compiled statement within the limit.
     */
    suspend fun getArtistsByIds(artistIds: List<Long>): List<ArtistEntity> =
        artistIds.chunked(ID_QUERY_BATCH_SIZE).flatMap { getArtistsByIdsBatch(it) }

    suspend fun getAlbumsByIds(albumIds: List<Long>): List<AlbumEntity> =
        albumIds.chunked(ID_QUERY_BATCH_SIZE).flatMap { getAlbumsByIdsBatch(it) }

    @Transaction
    suspend fun insertSongs(songs: List<SongEntity>) {
        if (songs.isEmpty()) return
        val insertResults = insertSongsIgnoreConflicts(songs)
        val songsToUpdate = mutableListOf<SongEntity>()
        insertResults.forEachIndexed { index, rowId ->
            if (rowId == -1L) songsToUpdate.add(songs[index])
        }
        if (songsToUpdate.isNotEmpty()) {
            updateSongs(songsToUpdate)
        }
    }

    @Transaction
    suspend fun insertAlbums(albums: List<AlbumEntity>) {
        if (albums.isEmpty()) return
        val insertResults = insertAlbumsIgnoreConflicts(albums)
        val albumsToUpdate = mutableListOf<AlbumEntity>()
        insertResults.forEachIndexed { index, rowId ->
            if (rowId == -1L) albumsToUpdate.add(albums[index])
        }
        if (albumsToUpdate.isNotEmpty()) {
            updateAlbums(albumsToUpdate)
        }
    }

    @Transaction
    suspend fun insertArtists(artists: List<ArtistEntity>) {
        if (artists.isEmpty()) return
        val insertResults = insertArtistsIgnoreConflicts(artists)
        val artistsToUpdate = mutableListOf<ArtistEntity>()
        insertResults.forEachIndexed { index, rowId ->
            if (rowId == -1L) artistsToUpdate.add(artists[index])
        }
        if (artistsToUpdate.isNotEmpty()) {
            val existingById = getArtistsByIds(artistsToUpdate.map { it.id }).associateBy { it.id }
            val mergedArtists = artistsToUpdate.map { incoming ->
                val existing = existingById[incoming.id]
                if (existing == null) {
                    incoming
                } else {
                    incoming.copy(
                        imageUrl = incoming.imageUrl ?: existing.imageUrl,
                        customImageUri = incoming.customImageUri ?: existing.customImageUri
                    )
                }
            }
            updateArtists(mergedArtists)
        }
    }



    @Transaction
    suspend fun insertMusicData(songs: List<SongEntity>, albums: List<AlbumEntity>, artists: List<ArtistEntity>) {
        insertArtists(artists)
        insertAlbums(albums)
        insertSongs(songs)
    }

    @Transaction
    suspend fun clearAllMusicData() {
        clearAllSongs()
        clearAllAlbums()
        clearAllArtists()
    }

    // --- Clear Operations ---
    @Query("DELETE FROM songs")
    suspend fun clearAllSongs()

    @Query("DELETE FROM albums")
    suspend fun clearAllAlbums()

    @Query("DELETE FROM artists")
    suspend fun clearAllArtists()

    // --- Incremental Sync Operations ---
    @Query("SELECT id FROM songs")
    suspend fun getAllSongIds(): List<Long>

    @Query("SELECT id FROM songs WHERE source_type = 0")
    suspend fun getAllMediaStoreSongIds(): List<Long>

    /**
     * IDs of user-saved cloud songs (songs saved from online playlists / LX sources).
     *
     * These live outside the MediaStore scan (parent_directory_path = 'cloud'), so automatic
     * sync, full rebuild and per-source cleanup passes must never delete them - otherwise a
     * saved online playlist silently loses every song after a refresh.
     */
    @Query("SELECT id FROM songs WHERE parent_directory_path = 'cloud'")
    suspend fun getUserCloudSongIds(): List<Long>

    @Query("SELECT * FROM songs WHERE parent_directory_path = 'cloud'")
    suspend fun getUserCloudSongs(): List<SongEntity>

    /** 旧版「收藏电台」误写入媒体库的歌曲（cloud_source/parent_directory_path = radio）。 */
    @Query("SELECT * FROM songs WHERE parent_directory_path = 'radio' OR cloud_source = 'radio'")
    suspend fun getLegacyRadioLibrarySongs(): List<SongEntity>

    /**
     * 将这些旧电台歌曲从媒体库彻底移除（连同收藏/歌词/艺人关联）。
     * 不经过 deleteSongsAndRelatedData 的保护过滤，因为旧电台本身就是误入库、且
     * is_user_saved=1 会被保护逻辑拦下。
     */
    @Transaction
    suspend fun deleteLegacyRadioLibrarySongs(): List<SongEntity> {
        val songs = getLegacyRadioLibrarySongs()
        val ids = songs.map { it.id }
        if (ids.isEmpty()) return emptyList()
        ids.chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
            deleteCrossRefsBySongIds(chunk)
            deleteFavoritesBySongIds(chunk)
            deleteLyricsBySongIds(chunk)
            deleteSongsByIds(chunk)
        }
        deleteOrphanedAlbums()
        deleteOrphanedArtists()
        return songs
    }

    /** 统一云歌保护：用户主动保存的（is_user_saved=1）或旧数据 parent_directory_path='cloud'。 */
    @Query("SELECT id FROM songs WHERE source_type != 0 AND (is_user_saved = 1 OR parent_directory_path = 'cloud')")
    suspend fun getProtectedCloudSongIds(): List<Long>

    @Query("DELETE FROM songs WHERE id IN (:songIds)")
    suspend fun deleteSongsByIds(songIds: List<Long>)

    @Query("DELETE FROM song_artist_cross_ref WHERE song_id IN (:songIds)")
    suspend fun deleteCrossRefsBySongIds(songIds: List<Long>)

    @Query("DELETE FROM favorites WHERE songId IN (:songIds)")
    suspend fun deleteFavoritesBySongIds(songIds: List<Long>)

    @Query("DELETE FROM lyrics WHERE songId IN (:songIds)")
    suspend fun deleteLyricsBySongIds(songIds: List<Long>)

    @Query("SELECT id FROM songs WHERE source_type = 1")
    suspend fun getAllTelegramSongIds(): List<Long>

    @Query("""
        SELECT id FROM songs
        WHERE source_type = 1
        AND (telegram_chat_id = :chatId
             OR content_uri_string LIKE 'telegram://' || :chatId || '/%')
    """)
    suspend fun getTelegramSongIdsByChatId(chatId: Long): List<Long>

    @Query("""
        SELECT s.id FROM songs s
        INNER JOIN telegram_songs ts
            ON ts.chat_id = s.telegram_chat_id
            AND ('telegram://' || ts.chat_id || '/' || ts.message_id) = s.content_uri_string
        WHERE ts.chat_id = :chatId AND ts.thread_id = :threadId
    """)
    suspend fun getTelegramSongIdsByTopicId(chatId: Long, threadId: Long): List<Long>

    @Query("SELECT id FROM songs WHERE source_type = 2")
    suspend fun getAllNeteaseSongIds(): List<Long>

    @Query("SELECT id FROM songs WHERE source_type = 3")
    suspend fun getAllGDriveSongIds(): List<Long>

    @Query("SELECT id FROM songs WHERE source_type = 4")
    suspend fun getAllQqMusicSongIds(): List<Long>

    @Query("SELECT id FROM songs WHERE source_type = 5")
    suspend fun getAllNavidromeSongIds(): List<Long>

    @Query("SELECT id FROM songs WHERE source_type = 6")
    suspend fun getAllJellyfinSongIds(): List<Long>

    @Query("SELECT id FROM songs WHERE source_type = 8")
    suspend fun getAllBilibiliSongIds(): List<Long>

    @Transaction
    suspend fun deleteSongsAndRelatedData(songIds: List<Long>) {
        if (songIds.isEmpty()) return
        val deletableIds = withoutUserCloudSongs(songIds)
        if (deletableIds.isEmpty()) return
        deletableIds.chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
            deleteCrossRefsBySongIds(chunk)
            deleteFavoritesBySongIds(chunk)
            deleteLyricsBySongIds(chunk)
            deleteSongsByIds(chunk)
        }
        deleteOrphanedAlbums()
        deleteOrphanedArtists()
    }

    /**
     * Strips user-saved cloud songs (see [getUserCloudSongIds]) from a deletion request so that
     * source cleanup / sync never wipes songs the user explicitly saved from an online playlist.
     */
    private suspend fun withoutUserCloudSongs(songIds: List<Long>): List<Long> {
        val protectedIds = getProtectedCloudSongIds()
        if (protectedIds.isEmpty()) return songIds
        val protectedSet = protectedIds.toHashSet()
        return songIds.filterNot { it in protectedSet }
    }

    /** 用户主动从媒体库移除：不做云歌保护，同时清理收藏/歌词/关联并清理孤儿。 */
    @Transaction
    suspend fun deleteSongExplicitly(songId: Long) {
        deleteCrossRefsBySongIds(listOf(songId))
        deleteFavoritesBySongIds(listOf(songId))
        deleteLyricsBySongIds(listOf(songId))
        deleteById(songId)
        deleteOrphanedAlbums()
        deleteOrphanedArtists()
    }

    @Transaction
    suspend fun clearAllNeteaseSongs() {
        val neteaseSongIds = getAllNeteaseSongIds()
        if (neteaseSongIds.isEmpty()) return
        deleteSongsAndRelatedData(neteaseSongIds)
    }

    @Transaction
    suspend fun clearAllGDriveSongs() {
        val gdriveSongIds = getAllGDriveSongIds()
        if (gdriveSongIds.isEmpty()) return
        deleteSongsAndRelatedData(gdriveSongIds)
    }

    @Transaction
    suspend fun clearAllQqMusicSongs() {
        val qqMusicSongIds = getAllQqMusicSongIds()
        if (qqMusicSongIds.isEmpty()) return
        deleteSongsAndRelatedData(qqMusicSongIds)
    }

    @Transaction
    suspend fun clearAllNavidromeSongs() {
        val navidromeSongIds = getAllNavidromeSongIds()
        if (navidromeSongIds.isEmpty()) return
        deleteSongsAndRelatedData(navidromeSongIds)
    }

    @Transaction
    suspend fun clearAllJellyfinSongs() {
        val jellyfinSongIds = getAllJellyfinSongIds()
        if (jellyfinSongIds.isEmpty()) return
        deleteSongsAndRelatedData(jellyfinSongIds)
    }

    @Transaction
    suspend fun clearAllBilibiliSongs() {
        val bilibiliSongIds = getAllBilibiliSongIds()
        if (bilibiliSongIds.isEmpty()) return
        deleteSongsAndRelatedData(bilibiliSongIds)
    }

    @Transaction
    suspend fun clearAllTelegramSongs() {
        val telegramSongIds = getAllTelegramSongIds()
        if (telegramSongIds.isEmpty()) return
        deleteSongsAndRelatedData(telegramSongIds)
    }

    @Transaction
    suspend fun clearTelegramSongsForChat(chatId: Long) {
        val telegramSongIds = getTelegramSongIdsByChatId(chatId)
        if (telegramSongIds.isEmpty()) return
        deleteSongsAndRelatedData(telegramSongIds)
    }

    @Transaction
    suspend fun clearTelegramSongsForTopic(chatId: Long, threadId: Long) {
        val songIds = getTelegramSongIdsByTopicId(chatId, threadId)
        if (songIds.isEmpty()) return
        deleteSongsAndRelatedData(songIds)
    }

    /**
     * Incrementally sync music data: upsert new/modified songs and remove deleted ones.
     * More efficient than clear-and-replace for large libraries with few changes.
     */
    @Transaction
    suspend fun incrementalSyncMusicData(
        songs: List<SongEntity>,
        albums: List<AlbumEntity>,
        artists: List<ArtistEntity>,
        crossRefs: List<SongArtistCrossRef>,
        deletedSongIds: List<Long>
    ) {
        // Protect cloud songs from deletion during generic media scan
        // Only allow explicit deletions if the list is non-empty.
        // During general refresh, deletedSongIds strictly contains local MediaStore IDs only.
        if (deletedSongIds.isNotEmpty()) {
            withoutUserCloudSongs(deletedSongIds).chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
                deleteCrossRefsBySongIds(chunk)
                deleteFavoritesBySongIds(chunk)
                deleteLyricsBySongIds(chunk)
                deleteSongsByIds(chunk)
            }
        }

        // Upsert artists, albums, and songs.
        insertArtists(artists)
        insertAlbums(albums)

        // Insert songs in chunks to allow concurrent reads
        songs.chunked(SONG_BATCH_SIZE).forEach { chunk ->
            insertSongs(chunk)
        }

        // Delete old cross-refs for updated songs and insert new ones
        val updatedSongIds = songs.map { it.id }
        updatedSongIds.chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
            deleteCrossRefsBySongIds(chunk)
        }
        crossRefs.chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
            insertSongArtistCrossRefs(chunk)
        }

        // Clean up orphaned albums and artists
        deleteOrphanedAlbums()
        deleteOrphanedArtists()
    }

    // --- Directory Helper ---
    @Query("SELECT DISTINCT parent_directory_path FROM songs")
    suspend fun getDistinctParentDirectories(): List<String>

    /**
     * Reactive variant of [getDistinctParentDirectories]. Re-emits whenever the songs
     * table changes (e.g. after a sync adds songs in new folders), so cached directory
     * filters stay consistent with the actual library instead of freezing at an early,
     * possibly-empty snapshot taken before the first sync completes.
     */
    @Query("SELECT DISTINCT parent_directory_path FROM songs")
    fun getDistinctParentDirectoriesFlow(): Flow<List<String>>

    // --- Song Queries ---
    // Updated getSongs to include Telegram songs (negative IDs) regardless of directory filter
    @Query("SELECT " + SONG_LIST_PROJECTION + """
        FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        ORDER BY IFNULL(title_sort_key, X'') ASC
    """)
    fun getSongs(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    @Query("SELECT " + SONG_LIST_PROJECTION + " FROM songs WHERE id IN (:songIds)")
    suspend fun getSongsByIdsListSimple(songIds: List<Long>): List<SongEntity>

    /**
     * Resolves the unified-table song id for a given content URI. Used when the
     * currently-playing song was loaded from a non-unified source (e.g. raw Telegram
     * repository Songs whose ids are "chatId_messageId" strings) and we need the
     * matching negative-Long id to position the song inside the library list.
     */
    @Query("SELECT id FROM songs WHERE content_uri_string = :contentUri LIMIT 1")
    suspend fun getSongIdByContentUri(contentUri: String): Long?

    @Query("SELECT * FROM songs WHERE content_uri_string = :contentUri LIMIT 1")
    suspend fun getSongByContentUri(contentUri: String): SongEntity?

    /** 按统一云身份 (cloud_source, cloud_id) 查找歌曲（旧数据可能为空，调用方应回退 URI 匹配）。 */
    @Query("SELECT * FROM songs WHERE cloud_source = :source AND cloud_id = :cloudId LIMIT 1")
    suspend fun getSongByCloudIdentity(source: String, cloudId: String): SongEntity?

    @Query("SELECT * FROM songs WHERE source_type != 0 AND cloud_source = :source")
    suspend fun getSongsByCloudSource(source: String): List<SongEntity>

    @Query("SELECT * FROM songs WHERE source_type != 0 AND cloud_source = :source AND cloud_id = :cloudId")
    suspend fun getAllSongsByCloudIdentity(source: String, cloudId: String): List<SongEntity>

    @Query("SELECT * FROM songs WHERE source_type != 0 AND cloud_source IS NULL AND content_uri_string LIKE :uriPrefix")
    suspend fun getLegacyCloudSongsByUriPrefix(uriPrefix: String): List<SongEntity>

    @Query("SELECT * FROM songs WHERE source_type != 0 AND cloud_id IS NULL")
    suspend fun getCloudSongsMissingIdentity(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE source_type != 0 AND cloud_source = :source AND cloud_source IS NOT NULL AND title = :title AND artist_name = :artist LIMIT 1")
    suspend fun getCloudSongBySourceTitleArtist(source: String, title: String, artist: String): SongEntity?

    @Query("SELECT * FROM songs WHERE source_type != 0 AND title = :title AND artist_name = :artist LIMIT 1")
    suspend fun getAnyCloudSongByTitleArtist(title: String, artist: String): SongEntity?

    @Query("SELECT * FROM songs WHERE id = :songId LIMIT 1")
    suspend fun getSongEntityByIdOnce(songId: Long): SongEntity?

    @Query("SELECT * FROM songs WHERE source_type != 0 AND local_file_path IS NOT NULL AND local_file_path != ''")
    suspend fun getAllDownloadedCloudSongs(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE source_type = 0 AND file_path = :path LIMIT 1")
    suspend fun getLocalSongByFilePath(path: String): SongEntity?

    @Query("SELECT * FROM songs WHERE source_type != 0 AND is_user_saved = 1")
    suspend fun getAllUserSavedCloudSongs(): List<SongEntity>

    @Query("UPDATE songs SET local_file_path = :localPath WHERE id = :songId")
    suspend fun updateLocalFilePath(songId: Long, localPath: String?)

    @Query("UPDATE songs SET local_file_path = NULL WHERE local_file_path = :localPath")
    suspend fun clearLocalFilePathByPath(localPath: String)

    @Query("UPDATE songs SET cloud_source = :source, cloud_id = :cloudId WHERE id = :songId")
    suspend fun updateCloudIdentity(songId: Long, source: String?, cloudId: String?)

    @Query("UPDATE songs SET is_user_saved = 1 WHERE id = :songId")
    suspend fun markUserSaved(songId: Long)

    @Query("SELECT * FROM songs WHERE source_type != 0 AND (is_user_saved = 1 OR parent_directory_path = 'cloud')")
    suspend fun getProtectedCloudSongs(): List<SongEntity>

    /** 已下载到本地的歌曲：source_type != 0 且 local_file_path 非空。 */
    @Query("SELECT COUNT(*) FROM songs WHERE source_type != 0 AND local_file_path IS NOT NULL AND local_file_path != ''")
    fun getDownloadedOnlineSongCount(): Flow<Int>

    /**
     * Finds a cloud song (source_type = 7) by matching title and artist name.
     */
    @Query("SELECT id FROM songs WHERE source_type = 7 AND title = :title AND artist_name = :artist LIMIT 1")
    suspend fun getCloudSongByTitleArtist(title: String, artist: String): Long?

    @Query(
        "SELECT " + SONG_DETAIL_PROJECTION + """
        FROM songs
        LEFT JOIN lyrics AS song_lyrics ON song_lyrics.songId = songs.id
        WHERE songs.id = :songId
        """
    )
    fun getSongById(songId: Long): Flow<SongEntity?>

    @Query(
        "SELECT " + SONG_DETAIL_PROJECTION + """
        FROM songs
        LEFT JOIN lyrics AS song_lyrics ON song_lyrics.songId = songs.id
        WHERE songs.id = :songId
        """
    )
    suspend fun getSongByIdOnce(songId: Long): SongEntity?

    @Query(
        "SELECT " + SONG_DETAIL_PROJECTION + """
        FROM songs
        LEFT JOIN lyrics AS song_lyrics ON song_lyrics.songId = songs.id
        WHERE songs.file_path = :path
        LIMIT 1
        """
    )
    suspend fun getSongByPath(path: String): SongEntity?

    @Query("SELECT " + SONG_LIST_PROJECTION + """
        FROM songs
        WHERE id IN (:songIds)
        AND (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
    """)
    fun getSongsByIds(
        songIds: List<Long>,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE album_id = :albumId ORDER BY disc_number ASC, track_number ASC")
    fun getSongsByAlbumId(albumId: Long): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE artist_id = :artistId ORDER BY IFNULL(title_sort_key, X'') ASC")
    fun getSongsByArtistId(artistId: Long): Flow<List<SongEntity>>

    @Query("""
        SELECT songs.* FROM songs
        INNER JOIN songs_fts ON songs_fts.rowid = songs.id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND songs_fts MATCH :matchQuery
        ORDER BY IFNULL(songs.title_sort_key, X'') ASC
    """)
    fun searchSongsMatch(
        matchQuery: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    @Query("""
        SELECT * FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND (title LIKE '%' || :query || '%' OR artist_name LIKE '%' || :query || '%')
        ORDER BY IFNULL(title_sort_key, X'') ASC
    """)
    fun searchSongsLike(
        query: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    fun searchSongs(
        query: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>> {
        val ftsFlow = searchSongsMatch(
            matchQuery = buildSongSearchMatchQuery(query),
            allowedParentDirs = allowedParentDirs,
            applyDirectoryFilter = applyDirectoryFilter
        )
        val likeFlow = searchSongsLike(
            query = query.trim(),
            allowedParentDirs = allowedParentDirs,
            applyDirectoryFilter = applyDirectoryFilter
        )
        return ftsFlow.combine(likeFlow) { ftsResults, likeResults ->
            val seen = LinkedHashMap<Long, SongEntity>(ftsResults.size + likeResults.size)
            ftsResults.forEach { seen.putIfAbsent(it.id, it) }
            likeResults.forEach { seen.putIfAbsent(it.id, it) }
            seen.values.toList()
        }
    }

    @Query("SELECT COUNT(*) FROM songs")
    fun getSongCount(): Flow<Int>

    /**
     * 与 [getAllSongs] 同一套目录过滤条件，但只返回数量。
     * 用于「媒体库是否为空」这类只关心有无的场景：避免为了判空把全部歌曲实体加载并映射一遍
     * （大曲库下会多出一次全表查询 + N 次 toSong() 映射）。
     */
    @Query("""
        SELECT COUNT(*) FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
    """)
    fun getSongCountWithDirectoryFilter(
        allowedParentDirs: List<String> = emptyList(),
        applyDirectoryFilter: Boolean = false
    ): Flow<Int>

    @Query("""
        SELECT COUNT(*) FROM songs
        WHERE source_type != 0
        AND (is_user_saved = 1 OR parent_directory_path = 'cloud')
    """)
    fun getUserCloudSongCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM songs WHERE source_type = 0")
    fun getLocalSongCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM songs WHERE source_type != 0")
    fun getCloudSongCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM songs")
    suspend fun getSongCountOnce(): Int

    @Query("""
        SELECT
            file_path AS filePath,
            content_uri_string AS contentUriString,
            mime_type AS mimeType,
            duration,
            bitrate,
            sample_rate AS sampleRate,
            source_type AS sourceType
        FROM songs
    """)
    suspend fun getDeviceCapabilitySongRows(): List<DeviceCapabilitySongRow>

    /**
     * Single-pass audio aggregates for the diagnostic performance report.
     * Hi-res thresholds: > 48 kHz = hi-res, >= 176.4 kHz = ultra-hi-res.
     * Estimated bytes = bitrate(bps) * duration(ms) / 8000.
     */
    @Query("""
        SELECT
            COUNT(*) AS totalCount,
            COALESCE(SUM(CASE WHEN source_type = 0 THEN 1 ELSE 0 END), 0) AS localCount,
            COALESCE(SUM(CASE WHEN source_type != 0 THEN 1 ELSE 0 END), 0) AS cloudCount,
            COALESCE(SUM(CASE WHEN sample_rate > 48000 THEN 1 ELSE 0 END), 0) AS hiResCount,
            COALESCE(SUM(CASE WHEN sample_rate >= 176400 THEN 1 ELSE 0 END), 0) AS ultraHiResCount,
            COALESCE(SUM(CASE
                WHEN sample_rate > 48000
                    OR mime_type LIKE '%flac%'
                    OR mime_type LIKE '%alac%'
                    OR mime_type LIKE '%wav%'
                    OR mime_type LIKE '%aiff%'
                    OR mime_type LIKE '%ape%'
                THEN 1 ELSE 0 END), 0) AS likelyExpensiveCount,
            MAX(bitrate) AS maxBitrate,
            MIN(NULLIF(sample_rate, 0)) AS minSampleRate,
            MAX(sample_rate) AS maxSampleRate,
            MIN(CASE WHEN bitrate > 0 AND duration > 0 THEN bitrate * duration / 8000 END) AS estMinBytes,
            AVG(CASE WHEN bitrate > 0 AND duration > 0 THEN bitrate * duration / 8000 END) AS estAvgBytes,
            MAX(CASE WHEN bitrate > 0 AND duration > 0 THEN bitrate * duration / 8000 END) AS estMaxBytes
        FROM songs
    """)
    suspend fun getLibraryAudioStats(): LibraryAudioStatsRow

    /** Per-MIME song counts for the diagnostic performance report. */
    @Query("SELECT mime_type AS mimeType, COUNT(*) AS count FROM songs GROUP BY mime_type ORDER BY count DESC")
    suspend fun getMimeTypeCounts(): List<MimeTypeCountRow>

    /**
     * Returns random songs for efficient shuffle without loading all songs into memory.
     * Uses SQLite RANDOM() for true randomness.
     */
    @Query("""
        SELECT * FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        ORDER BY RANDOM()
        LIMIT :limit
    """)
    suspend fun getRandomSongs(
        limit: Int,
        allowedParentDirs: List<String> = emptyList(),
        applyDirectoryFilter: Boolean = false
    ): List<SongEntity>

    @Query("""
        SELECT """ + SONG_LIST_PROJECTION + """
        FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        ORDER BY IFNULL(title_sort_key, X'') ASC, IFNULL(artist_sort_key, X'') ASC, id ASC
        LIMIT 1
    """)
    suspend fun getFirstPlayableSong(
        allowedParentDirs: List<String> = emptyList(),
        applyDirectoryFilter: Boolean = false
    ): SongEntity?

    @Query("""
        SELECT """ + SONG_LIST_PROJECTION + """
        FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
    """)
    fun getAllSongs(
        allowedParentDirs: List<String> = emptyList(),
        applyDirectoryFilter: Boolean = false
    ): Flow<List<SongEntity>>

    /**
     * 仅取 id 的全库读取（与 [getAllSongs] 同一套目录过滤与顺序）。
     *
     * 用途：把「整库一次性读出」降级成「先拿 id、再分批取行」的兜底通道。id 列的窗口体积极小
     * （万行也只有几十 KB），绝不会触发 CursorWindow 溢出；拿到 id 后按 [SONG_BATCH_SIZE]
     * 分批取行，保证任何一次查询的单窗口负载都在预算内。ORDER BY id 与 [getAllSongs]
     * 无 ORDER BY 时的 rowid 顺序一致。
     */
    @Query("""
        SELECT id FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        ORDER BY id ASC
    """)
    suspend fun getAllSongIdsForRead(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): List<Long>

    @Query("""
        SELECT """ + SONG_LIST_PROJECTION + """
        FROM songs
        WHERE id IN (
            SELECT MIN(id)
            FROM songs
            WHERE album_art_uri_string IS NOT NULL
            AND album_art_uri_string != ''
            AND (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
            GROUP BY album_art_uri_string
        )
        ORDER BY IFNULL(title_sort_key, X'') ASC, IFNULL(artist_sort_key, X'') ASC, id ASC
    """)
    fun getDistinctAlbumArtSongs(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    @Query("""
        SELECT """ + SONG_LIST_PROJECTION + """
        FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        ORDER BY date_added DESC, id DESC
        LIMIT :limit
    """)
    fun getHomeMixPreviewSongs(
        limit: Int,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    @Query("""
        SELECT id, parent_directory_path, title, album_art_uri_string FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (source_type = 0 OR (local_file_path IS NOT NULL AND local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND source_type != 0
                AND (local_file_path IS NULL OR local_file_path = '')
            )
        )
        ORDER BY parent_directory_path ASC, IFNULL(title_sort_key, X'') ASC
    """)
    fun getFolderSongs(
        allowedParentDirs: List<String> = emptyList(),
        applyDirectoryFilter: Boolean = false,
        filterMode: Int
    ): Flow<List<FolderSongRow>>

    @Query("""
        SELECT id FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (source_type = 0 OR (local_file_path IS NOT NULL AND local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND source_type != 0
                AND (local_file_path IS NULL OR local_file_path = '')
            )
        )
        ORDER BY
            CASE WHEN :sortOrder = 'song_default_order' THEN track_number END ASC,
            CASE WHEN :sortOrder = 'song_title_az' THEN IFNULL(title_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_title_za' THEN IFNULL(title_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_artist' THEN IFNULL(artist_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_artist_desc' THEN IFNULL(artist_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_album' THEN IFNULL(album_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_album_desc' THEN IFNULL(album_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_date_added' THEN date_added END DESC,
            CASE WHEN :sortOrder = 'song_date_added_asc' THEN date_added END ASC,
            CASE WHEN :sortOrder = 'song_date_modified' THEN date_modified END DESC,
            CASE WHEN :sortOrder = 'song_date_modified_asc' THEN date_modified END ASC,
            CASE WHEN :sortOrder = 'song_duration' THEN duration END DESC,
            CASE WHEN :sortOrder = 'song_duration_asc' THEN duration END ASC,
            IFNULL(title_sort_key, X'') ASC,
            id ASC
    """)
    suspend fun getSongIdsSorted(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        sortOrder: String,
        filterMode: Int
    ): List<Long>

    @Query("""
        SELECT songs.id FROM songs
        INNER JOIN favorites ON songs.id = favorites.songId AND favorites.isFavorite = 1
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        ORDER BY
            CASE WHEN :sortOrder = 'liked_title_az' THEN IFNULL(songs.title_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_title_za' THEN IFNULL(songs.title_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_artist' THEN IFNULL(songs.artist_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_artist_desc' THEN IFNULL(songs.artist_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_album' THEN IFNULL(songs.album_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_album_desc' THEN IFNULL(songs.album_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_date_liked' THEN favorites.timestamp END DESC,
            CASE WHEN :sortOrder = 'liked_date_liked_asc' THEN favorites.timestamp END ASC,
            IFNULL(songs.title_sort_key, X'') ASC,
            songs.id ASC
    """)
    suspend fun getFavoriteSongIdsSorted(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        sortOrder: String,
        filterMode: Int
    ): List<Long>

    // --- Paginated Queries for Large Libraries ---
    /**
     * Returns a PagingSource for songs, enabling efficient pagination for large libraries.
     * Room auto-generates the PagingSource implementation.
     */
    @Query("""
        SELECT """ + SONG_LIST_PROJECTION + """
        FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (source_type = 0 OR (local_file_path IS NOT NULL AND local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND source_type != 0
                AND (local_file_path IS NULL OR local_file_path = '')
            )
        )
        ORDER BY
            CASE WHEN :sortOrder = 'song_default_order' THEN track_number END ASC,
            CASE WHEN :sortOrder = 'song_title_az' THEN IFNULL(title_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_title_za' THEN IFNULL(title_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_artist' THEN IFNULL(artist_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_artist_desc' THEN IFNULL(artist_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_album' THEN IFNULL(album_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_album_desc' THEN IFNULL(album_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_date_added' THEN date_added END DESC,
            CASE WHEN :sortOrder = 'song_date_added_asc' THEN date_added END ASC,
            CASE WHEN :sortOrder = 'song_date_modified' THEN date_modified END DESC,
            CASE WHEN :sortOrder = 'song_date_modified_asc' THEN date_modified END ASC,
            CASE WHEN :sortOrder = 'song_duration' THEN duration END DESC,
            CASE WHEN :sortOrder = 'song_duration_asc' THEN duration END ASC,

            -- Secondary sort falls back to title for consistency (case-insensitive)
            IFNULL(title_sort_key, X'') ASC,
            id ASC
    """)
    fun getSongsPaginated(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        sortOrder: String,
        filterMode: Int
    ): PagingSource<Int, SongEntity>

    @Query("""
        SELECT """ + SONG_LIST_PROJECTION + """
        FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (source_type = 0 OR (local_file_path IS NOT NULL AND local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND source_type != 0
                AND (local_file_path IS NULL OR local_file_path = '')
            )
        )
        ORDER BY
            CASE WHEN :sortOrder = 'song_default_order' THEN track_number END ASC,
            CASE WHEN :sortOrder = 'song_title_az' THEN IFNULL(title_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_title_za' THEN IFNULL(title_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_artist' THEN IFNULL(artist_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_artist_desc' THEN IFNULL(artist_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_album' THEN IFNULL(album_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'song_album_desc' THEN IFNULL(album_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'song_date_added' THEN date_added END DESC,
            CASE WHEN :sortOrder = 'song_date_added_asc' THEN date_added END ASC,
            CASE WHEN :sortOrder = 'song_date_modified' THEN date_modified END DESC,
            CASE WHEN :sortOrder = 'song_date_modified_asc' THEN date_modified END ASC,
            CASE WHEN :sortOrder = 'song_duration' THEN duration END DESC,
            CASE WHEN :sortOrder = 'song_duration_asc' THEN duration END ASC,
            IFNULL(title_sort_key, X'') ASC,
            id ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getSongsPage(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        sortOrder: String,
        filterMode: Int,
        limit: Int,
        offset: Int
    ): List<SongEntity>

    // --- Paginated Favorites Queries ---
    /**
     * Returns a PagingSource for favorite songs, enabling efficient pagination.
     * Joins songs with favorites table and supports multi-sort.
     */
    @Query("""
        SELECT songs.* FROM songs
        INNER JOIN favorites ON songs.id = favorites.songId AND favorites.isFavorite = 1
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        ORDER BY
            CASE WHEN :sortOrder = 'liked_title_az' THEN IFNULL(songs.title_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_title_za' THEN IFNULL(songs.title_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_artist' THEN IFNULL(songs.artist_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_artist_desc' THEN IFNULL(songs.artist_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_album' THEN IFNULL(songs.album_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_album_desc' THEN IFNULL(songs.album_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_date_liked' THEN favorites.timestamp END DESC,
            CASE WHEN :sortOrder = 'liked_date_liked_asc' THEN favorites.timestamp END ASC,
            IFNULL(songs.title_sort_key, X'') ASC,
            songs.id ASC
    """)
    fun getFavoriteSongsPaginated(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        sortOrder: String,
        filterMode: Int
    ): PagingSource<Int, SongEntity>

    /**
     * Returns all favorite songs as a list (for playback queue when shuffling).
     */
    @Query("""
        SELECT songs.* FROM songs
        INNER JOIN favorites ON songs.id = favorites.songId AND favorites.isFavorite = 1
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        ORDER BY IFNULL(songs.title_sort_key, X'') ASC
    """)
    suspend fun getFavoriteSongsList(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int
    ): List<SongEntity>

    @Query("""
        SELECT """ + SONG_LIST_PROJECTION + """
        FROM songs
        INNER JOIN favorites ON songs.id = favorites.songId AND favorites.isFavorite = 1
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        ORDER BY
            CASE WHEN :sortOrder = 'liked_title_az' THEN IFNULL(songs.title_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_title_za' THEN IFNULL(songs.title_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_artist' THEN IFNULL(songs.artist_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_artist_desc' THEN IFNULL(songs.artist_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_album' THEN IFNULL(songs.album_sort_key, X'') END ASC,
            CASE WHEN :sortOrder = 'liked_album_desc' THEN IFNULL(songs.album_sort_key, X'') END DESC,
            CASE WHEN :sortOrder = 'liked_date_liked' THEN favorites.timestamp END DESC,
            CASE WHEN :sortOrder = 'liked_date_liked_asc' THEN favorites.timestamp END ASC,
            IFNULL(songs.title_sort_key, X'') ASC,
            songs.id ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getFavoriteSongsPage(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        sortOrder: String,
        filterMode: Int,
        limit: Int,
        offset: Int
    ): List<SongEntity>

    /**
     * Returns the count of favorite songs (reactive).
     */
    @Query("""
        SELECT COUNT(*) FROM songs
        INNER JOIN favorites ON songs.id = favorites.songId AND favorites.isFavorite = 1
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
    """)
    fun getFavoriteSongCount(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int
    ): Flow<Int>

    // --- Paginated Search Query ---
    /**
     * Returns a PagingSource for search results, enabling efficient pagination for large result sets.
     */
    @Query("""
        SELECT songs.* FROM songs
        INNER JOIN songs_fts ON songs_fts.rowid = songs.id
        WHERE (:applyDirectoryFilter = 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND songs_fts MATCH :matchQuery
        ORDER BY IFNULL(songs.title_sort_key, X'') ASC
    """)
    fun searchSongsPaginatedMatch(
        matchQuery: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): PagingSource<Int, SongEntity>

    fun searchSongsPaginated(
        query: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): PagingSource<Int, SongEntity> = searchSongsPaginatedMatch(
        matchQuery = buildSongSearchMatchQuery(query),
        allowedParentDirs = allowedParentDirs,
        applyDirectoryFilter = applyDirectoryFilter
    )

    /**
     * Search songs with a result limit for non-paginated contexts (FTS).
     */
    @Query("""
        SELECT songs.* FROM songs
        INNER JOIN songs_fts ON songs_fts.rowid = songs.id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND songs_fts MATCH :matchQuery
        ORDER BY IFNULL(songs.title_sort_key, X'') ASC
        LIMIT :limit
    """)
    fun searchSongsLimitedMatch(
        matchQuery: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        limit: Int
    ): Flow<List<SongEntity>>

    /**
     * LIKE-based search focusing only on titles.
     */
    @Query("""
        SELECT * FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND title LIKE '%' || :query || '%'
        ORDER BY IFNULL(title_sort_key, X'') ASC
        LIMIT :limit
    """)
    fun searchSongsLimitedByTitleLike(
        query: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        limit: Int
    ): Flow<List<SongEntity>>

    /**
     * LIKE-based fallback search for songs that FTS tokenization may miss.
     */
    @Query("""
        SELECT * FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND (title LIKE '%' || :query || '%' OR artist_name LIKE '%' || :query || '%')
        ORDER BY IFNULL(title_sort_key, X'') ASC
        LIMIT :limit
    """)
    fun searchSongsLimitedLike(
        query: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        limit: Int
    ): Flow<List<SongEntity>>

    fun searchSongsLimited(
        query: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        limit: Int,
        titleOnly: Boolean = false,
        filterMode: Int = 0
    ): Flow<List<SongEntity>> {
        val ftsFlow = searchSongsLimitedMatch(
            matchQuery = if (titleOnly) buildSongTitleSearchMatchQuery(query) else buildSongSearchMatchQuery(query),
            allowedParentDirs = allowedParentDirs,
            applyDirectoryFilter = applyDirectoryFilter,
            limit = limit
        )
        val likeFlow = if (titleOnly) {
            searchSongsLimitedByTitleLike(
                query = query.trim(),
                allowedParentDirs = allowedParentDirs,
                applyDirectoryFilter = applyDirectoryFilter,
                limit = limit
            )
        } else {
            searchSongsLimitedLike(
                query = query.trim(),
                allowedParentDirs = allowedParentDirs,
                applyDirectoryFilter = applyDirectoryFilter,
                limit = limit
            )
        }
        return ftsFlow.combine(likeFlow) { ftsResults, likeResults ->
            val seen = LinkedHashMap<Long, SongEntity>(ftsResults.size + likeResults.size)
            ftsResults.forEach { seen.putIfAbsent(it.id, it) }
            likeResults.forEach { seen.putIfAbsent(it.id, it) }
            seen.values.filter { matchesStorageFilterMode(it, filterMode) }.take(limit)
        }
    }

    private fun matchesStorageFilterMode(song: SongEntity, filterMode: Int): Boolean {
        val downloaded = !song.localFilePath.isNullOrBlank()
        return when (filterMode) {
            1 -> song.sourceType == SourceType.LOCAL || downloaded
            2 -> song.sourceType != SourceType.LOCAL && !downloaded
            else -> true
        }
    }

    // --- Paginated Genre Query ---
    /**
     * Returns a PagingSource for songs in a specific genre.
     */
    @Query("""
        SELECT * FROM songs
        WHERE (:applyDirectoryFilter = 0 OR parent_directory_path IN (:allowedParentDirs))
        AND genre LIKE :genreName
        ORDER BY IFNULL(title_sort_key, X'') ASC
    """)
    fun getSongsByGenrePaginated(
        genreName: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): PagingSource<Int, SongEntity>

    // --- Album Queries ---
    @Query("""
        SELECT
            albums.id AS id,
            albums.title AS title,
            albums.artist_name AS artist_name,
            albums.artist_id AS artist_id,
            albums.album_artist AS album_artist,
            albums.album_art_uri_string AS album_art_uri_string,
            COUNT(songs.id) AS song_count,
            albums.date_added AS date_added,
            albums.year AS year
        FROM songs
        INNER JOIN albums ON albums.id = songs.album_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        GROUP BY
            albums.id,
            albums.title,
            albums.artist_name,
            albums.artist_id,
            albums.album_artist,
            albums.album_art_uri_string,
            albums.date_added,
            albums.year
        HAVING COUNT(songs.id) >= :minTracks
        ORDER BY albums.title ASC
    """)
    fun getAlbums(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int,
        minTracks: Int
    ): Flow<List<AlbumEntity>>

    @Query("""
        SELECT
            albums.id AS id,
            albums.title AS title,
            albums.artist_name AS artist_name,
            albums.artist_id AS artist_id,
            albums.album_artist AS album_artist,
            albums.album_art_uri_string AS album_art_uri_string,
            COUNT(songs.id) AS song_count,
            albums.date_added AS date_added,
            albums.year AS year
        FROM songs
        INNER JOIN albums ON albums.id = songs.album_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        GROUP BY
            albums.id,
            albums.title,
            albums.artist_name,
            albums.artist_id,
            albums.album_artist,
            albums.album_art_uri_string,
            albums.date_added,
            albums.year
        HAVING COUNT(songs.id) >= :minTracks
        ORDER BY
            CASE WHEN :sortOrder = 'album_title_az' THEN albums.title END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'album_title_za' THEN albums.title END COLLATE NOCASE DESC,
            CASE WHEN :sortOrder = 'album_artist' THEN COALESCE(NULLIF(TRIM(albums.album_artist), ''), albums.artist_name) END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'album_artist_desc' THEN COALESCE(NULLIF(TRIM(albums.album_artist), ''), albums.artist_name) END COLLATE NOCASE DESC,
            CASE WHEN :sortOrder = 'album_release_year' THEN albums.year END DESC,
            CASE WHEN :sortOrder = 'album_release_year_asc' THEN albums.year END ASC,
            CASE WHEN :sortOrder = 'album_date_added' THEN albums.date_added END DESC,
            CASE WHEN :sortOrder = 'album_size_asc' THEN song_count END ASC,
            CASE WHEN :sortOrder = 'album_size_desc' THEN song_count END DESC,
            albums.title COLLATE NOCASE ASC,
            albums.artist_name COLLATE NOCASE ASC,
            albums.id ASC
    """)
    fun getAlbumsPaginated(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int,
        sortOrder: String,
        minTracks: Int
    ): PagingSource<Int, AlbumEntity>

    @Query("""
        SELECT
            albums.id AS id,
            albums.title AS title,
            albums.artist_name AS artist_name,
            albums.artist_id AS artist_id,
            albums.album_artist AS album_artist,
            albums.album_art_uri_string AS album_art_uri_string,
            COUNT(songs.id) AS song_count,
            albums.date_added AS date_added,
            albums.year AS year
        FROM songs
        INNER JOIN albums ON albums.id = songs.album_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        GROUP BY
            albums.id,
            albums.title,
            albums.artist_name,
            albums.artist_id,
            albums.album_artist,
            albums.album_art_uri_string,
            albums.date_added,
            albums.year
        HAVING COUNT(songs.id) >= :minTracks
        ORDER BY
            CASE WHEN :sortOrder = 'album_title_az' THEN albums.title END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'album_title_za' THEN albums.title END COLLATE NOCASE DESC,
            CASE WHEN :sortOrder = 'album_artist' THEN COALESCE(NULLIF(TRIM(albums.album_artist), ''), albums.artist_name) END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'album_artist_desc' THEN COALESCE(NULLIF(TRIM(albums.album_artist), ''), albums.artist_name) END COLLATE NOCASE DESC,
            CASE WHEN :sortOrder = 'album_release_year' THEN albums.year END DESC,
            CASE WHEN :sortOrder = 'album_release_year_asc' THEN albums.year END ASC,
            CASE WHEN :sortOrder = 'album_date_added' THEN albums.date_added END DESC,
            CASE WHEN :sortOrder = 'album_size_asc' THEN song_count END ASC,
            CASE WHEN :sortOrder = 'album_size_desc' THEN song_count END DESC,
            albums.title COLLATE NOCASE ASC,
            albums.artist_name COLLATE NOCASE ASC,
            albums.id ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getAlbumsPage(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int,
        sortOrder: String,
        minTracks: Int,
        limit: Int,
        offset: Int
    ): List<AlbumEntity>

    @Query("""
        SELECT
            albums.id AS id,
            albums.title AS title,
            albums.artist_name AS artist_name,
            albums.artist_id AS artist_id,
            albums.album_artist AS album_artist,
            albums.album_art_uri_string AS album_art_uri_string,
            (
                SELECT COUNT(*)
                FROM songs
                WHERE songs.album_id = albums.id
            ) AS song_count,
            albums.date_added AS date_added,
            albums.year AS year
        FROM albums
        WHERE albums.id = :albumId
        LIMIT 1
    """)
    fun getAlbumById(albumId: Long): Flow<AlbumEntity?>

    @Query("""
        SELECT
            albums.id AS id,
            albums.title AS title,
            albums.artist_name AS artist_name,
            albums.artist_id AS artist_id,
            albums.album_artist AS album_artist,
            albums.album_art_uri_string AS album_art_uri_string,
            (
                SELECT COUNT(*)
                FROM songs
                WHERE songs.album_id = albums.id
            ) AS song_count,
            albums.date_added AS date_added,
            albums.year AS year
        FROM albums
        WHERE albums.title LIKE '%' || :query || '%'
        AND song_count >= :minTracks
        ORDER BY albums.title ASC
    """)
    fun searchAlbums(query: String, minTracks: Int = 1): Flow<List<AlbumEntity>>

    @Query("SELECT COUNT(*) FROM albums")
    fun getAlbumCount(): Flow<Int>

    // Version of getAlbums that returns a List for one-shot reads
    @Query("""
        SELECT
            albums.id AS id,
            albums.title AS title,
            albums.artist_name AS artist_name,
            albums.artist_id AS artist_id,
            albums.album_artist AS album_artist,
            albums.album_art_uri_string AS album_art_uri_string,
            COUNT(songs.id) AS song_count,
            albums.date_added AS date_added,
            albums.year AS year
        FROM songs
        INNER JOIN albums ON albums.id = songs.album_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        GROUP BY
            albums.id,
            albums.title,
            albums.artist_name,
            albums.artist_id,
            albums.album_artist,
            albums.album_art_uri_string,
            albums.date_added,
            albums.year
        HAVING COUNT(songs.id) >= :minTracks
        ORDER BY albums.title ASC
    """)
    suspend fun getAllAlbumsList(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        minTracks: Int
    ): List<AlbumEntity>

    @Query("""
        SELECT
            albums.id AS id,
            albums.title AS title,
            albums.artist_name AS artist_name,
            albums.artist_id AS artist_id,
            albums.album_artist AS album_artist,
            albums.album_art_uri_string AS album_art_uri_string,
            COUNT(songs.id) AS song_count,
            albums.date_added AS date_added,
            albums.year AS year
        FROM albums
        LEFT JOIN songs ON albums.id = songs.album_id
        WHERE albums.artist_id = :artistId
        GROUP BY
            albums.id,
            albums.title,
            albums.artist_name,
            albums.artist_id,
            albums.album_artist,
            albums.album_art_uri_string,
            albums.date_added,
            albums.year
        ORDER BY albums.title ASC
    """)
    fun getAlbumsByArtistId(artistId: Long): Flow<List<AlbumEntity>>

    @Query("""
        SELECT
            albums.id AS id,
            albums.title AS title,
            albums.artist_name AS artist_name,
            albums.artist_id AS artist_id,
            albums.album_artist AS album_artist,
            albums.album_art_uri_string AS album_art_uri_string,
            COUNT(songs.id) AS song_count,
            albums.date_added AS date_added,
            albums.year AS year
        FROM songs
        INNER JOIN albums ON albums.id = songs.album_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (albums.title LIKE '%' || :query || '%' OR albums.artist_name LIKE '%' || :query || '%')
        AND (
            :filterMode = 0
            OR (:filterMode = 1 AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != '')))
            OR (:filterMode = 2 AND songs.source_type != 0 AND (songs.local_file_path IS NULL OR songs.local_file_path = ''))
        )
        GROUP BY
            albums.id,
            albums.title,
            albums.artist_name,
            albums.artist_id,
            albums.album_artist,
            albums.album_art_uri_string,
            albums.date_added,
            albums.year
        HAVING COUNT(songs.id) >= :minTracks
        ORDER BY albums.title ASC
    """)
    fun searchAlbums(
        query: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        minTracks: Int,
        filterMode: Int = 0
    ): Flow<List<AlbumEntity>>

    // --- Artist Queries ---
    @Query("""
        SELECT DISTINCT artists.* FROM artists
        INNER JOIN songs ON artists.id = songs.artist_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        ORDER BY artists.name ASC
    """)
    fun getArtists(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<ArtistEntity>>

    @Query("""
        SELECT artists.id, artists.name, artists.image_url, artists.custom_image_uri,
               COUNT(DISTINCT songs.id) AS track_count
        FROM songs
        INNER JOIN song_artist_cross_ref ON song_artist_cross_ref.song_id = songs.id
        INNER JOIN artists ON artists.id = song_artist_cross_ref.artist_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        GROUP BY artists.id
        ORDER BY
            CASE WHEN :sortOrder = 'artist_name_az' THEN artists.name END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'artist_name_za' THEN artists.name END COLLATE NOCASE DESC,
            CASE WHEN :sortOrder = 'artist_num_songs_desc' THEN track_count END DESC,
            CASE WHEN :sortOrder = 'artist_num_songs_asc' THEN track_count END ASC,
            artists.name COLLATE NOCASE ASC,
            artists.id ASC
    """)
    fun getArtistsPaginated(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int,
        sortOrder: String
    ): PagingSource<Int, ArtistEntity>

    @Query("""
        SELECT artists.id, artists.name, artists.image_url, artists.custom_image_uri,
               COUNT(DISTINCT songs.id) AS track_count
        FROM songs
        INNER JOIN song_artist_cross_ref ON song_artist_cross_ref.song_id = songs.id
        INNER JOIN artists ON artists.id = song_artist_cross_ref.artist_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        GROUP BY artists.id
        ORDER BY
            CASE WHEN :sortOrder = 'artist_name_az' THEN artists.name END COLLATE NOCASE ASC,
            CASE WHEN :sortOrder = 'artist_name_za' THEN artists.name END COLLATE NOCASE DESC,
            CASE WHEN :sortOrder = 'artist_num_songs_desc' THEN track_count END DESC,
            CASE WHEN :sortOrder = 'artist_num_songs_asc' THEN track_count END ASC,
            artists.name COLLATE NOCASE ASC,
            artists.id ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getArtistsPage(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int,
        sortOrder: String,
        limit: Int,
        offset: Int
    ): List<ArtistEntity>

    /**
     * Unfiltered list of all artists (including those only reachable via cross-refs).
     */
    @Query("SELECT * FROM artists ORDER BY name ASC")
    fun getAllArtistsRaw(): Flow<List<ArtistEntity>>

    @Query("SELECT * FROM artists WHERE id = :artistId")
    fun getArtistById(artistId: Long): Flow<ArtistEntity?>

    @Query("SELECT * FROM artists WHERE name LIKE '%' || :query || '%' ORDER BY name ASC")
    fun searchArtists(query: String): Flow<List<ArtistEntity>>

    @Query("SELECT COUNT(*) FROM artists")
    fun getArtistCount(): Flow<Int>

    // Version of getArtists that returns a List for one-shot reads
    @Query("""
        SELECT DISTINCT artists.* FROM artists
        INNER JOIN songs ON artists.id = songs.artist_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        ORDER BY artists.name ASC
    """)
    suspend fun getAllArtistsList(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): List<ArtistEntity>

    /**
     * Unfiltered list of all artists (one-shot).
     */
    @Query("SELECT * FROM artists ORDER BY name ASC")
    suspend fun getAllArtistsListRaw(): List<ArtistEntity>

    @Query("""
        SELECT artists.id, artists.name, artists.image_url, artists.custom_image_uri,
               COUNT(DISTINCT songs.id) AS track_count
        FROM songs
        INNER JOIN song_artist_cross_ref ON song_artist_cross_ref.song_id = songs.id
        INNER JOIN artists ON artists.id = song_artist_cross_ref.artist_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND artists.name LIKE '%' || :query || '%'
        AND (
            :filterMode = 0
            OR (:filterMode = 1 AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != '')))
            OR (:filterMode = 2 AND songs.source_type != 0 AND (songs.local_file_path IS NULL OR songs.local_file_path = ''))
        )
        GROUP BY artists.id
        ORDER BY artists.name ASC
    """)
    fun searchArtists(
        query: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int = 0
    ): Flow<List<ArtistEntity>>

    // --- Artist Image Operations ---
    @Query("SELECT image_url FROM artists WHERE id = :artistId")
    suspend fun getArtistImageUrl(artistId: Long): String?

    @Query("SELECT image_url FROM artists WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun getArtistImageUrlByNormalizedName(name: String): String?

    @Query("UPDATE artists SET image_url = :imageUrl WHERE id = :artistId")
    suspend fun updateArtistImageUrl(artistId: Long, imageUrl: String)

    @Query("SELECT id FROM artists WHERE name = :name LIMIT 1")
    suspend fun getArtistIdByName(name: String): Long?

    @Query("SELECT id FROM artists WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun getArtistIdByNormalizedName(name: String): Long?

    @Query("SELECT MAX(id) FROM artists")
    suspend fun getMaxArtistId(): Long?

    // --- Artist Custom Image Operations ---
    @Query("UPDATE artists SET custom_image_uri = :uri WHERE id = :artistId")
    suspend fun updateArtistCustomImage(artistId: Long, uri: String?)

    @Query("SELECT custom_image_uri FROM artists WHERE id = :artistId")
    suspend fun getArtistCustomImage(artistId: Long): String?

    // --- Genre Queries ---
    // Example: Get all songs for a specific genre
    @Query("""
        SELECT * FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND genre LIKE :genreName
        ORDER BY IFNULL(title_sort_key, X'') ASC
    """)
    fun getSongsByGenre(
        genreName: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    // Multi-genre aware query: matches songs where the genre column equals the name (case-
    // insensitively, via LIKE), or contains it as part of a comma-separated list.
    // SQLite LIKE is case-insensitive for ASCII letters by default, which is sufficient
    // for genre names. All six arms use LIKE so that "rock" matches "Rock", "Rock,Pop",
    // "Rock, Pop", "Pop,Rock", "Pop, Rock", and "Pop,Rock,Jazz".
    @Query("""
        SELECT * FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND (
            genre LIKE :genreName
            OR genre LIKE :genrePrefix
            OR genre LIKE :genreSuffixWithSpace
            OR genre LIKE :genreSuffix
            OR genre LIKE :genreMiddleWithSpace
            OR genre LIKE :genreMiddle
        )
        ORDER BY IFNULL(title_sort_key, X'') ASC
    """)
    fun getSongsByGenreContaining(
        genreName: String,
        genrePrefix: String,
        genreSuffixWithSpace: String,
        genreSuffix: String,
        genreMiddleWithSpace: String,
        genreMiddle: String,
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    @Query("""
        SELECT * FROM songs
        WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        AND (genre IS NULL OR genre = '')
        ORDER BY IFNULL(title_sort_key, X'') ASC
    """)
    fun getSongsWithNullGenre(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<SongEntity>>

    // Example: Get all unique genre names
    @Query("SELECT DISTINCT genre FROM songs WHERE genre IS NOT NULL AND genre != '' ORDER BY genre ASC")
    fun getUniqueGenres(): Flow<List<String>>

    @Query("""
        SELECT DISTINCT genre FROM songs
        WHERE genre IS NOT NULL AND genre != ''
        AND (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
        ORDER BY genre ASC
    """)
    fun getUniqueGenres(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<List<String>>

    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM songs
            WHERE (:applyDirectoryFilter = 0 OR id < 0 OR parent_directory_path IN (:allowedParentDirs))
            AND (genre IS NULL OR genre = '')
        )
    """)
    fun hasUnknownGenre(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean
    ): Flow<Boolean>

    // --- Combined Queries (Potentially useful for more complex scenarios) ---
    // E.g., Get all album art URIs from songs (could be useful for theme preloading from SSoT)
    /**
     * ⚡ 按专辑名取专辑 id（最多播放卡片点击专辑跳转用）。
     */
    @Query("SELECT album_id FROM songs WHERE album_name = :albumName ORDER BY id ASC LIMIT 1")
    suspend fun getAlbumIdByName(albumName: String): Long?

    @Query("SELECT DISTINCT album_art_uri_string FROM songs WHERE album_art_uri_string IS NOT NULL")
    fun getAllUniqueAlbumArtUrisFromSongs(): Flow<List<String>>

    @Query("DELETE FROM albums WHERE NOT EXISTS (SELECT 1 FROM songs WHERE songs.album_id = albums.id)")
    suspend fun deleteOrphanedAlbums()

    @Query("DELETE FROM artists WHERE NOT EXISTS (SELECT 1 FROM song_artist_cross_ref WHERE song_artist_cross_ref.artist_id = artists.id) AND NOT EXISTS (SELECT 1 FROM songs WHERE songs.artist_id = artists.id)")
    suspend fun deleteOrphanedArtists()

    /**
     * Backfill missing primary artist cross-references. Some write paths (e.g. old
     * cloud/Lx songs) saved only the direct artist_id column without a junction row,
     * which made those artists invisible in the artist list (cross-ref driven).
     */
    @Query("""
        INSERT OR IGNORE INTO song_artist_cross_ref (song_id, artist_id, is_primary)
        SELECT s.id, s.artist_id, 1
        FROM songs s
        WHERE s.artist_id != 0
          AND NOT EXISTS (
              SELECT 1 FROM song_artist_cross_ref c
              WHERE c.song_id = s.id AND c.artist_id = s.artist_id
          )
    """)
    suspend fun backfillMissingSongArtistCrossRefs()

    // --- Favorite Operations ---
    @Query("UPDATE songs SET is_favorite = :isFavorite WHERE id = :songId")
    suspend fun setFavoriteStatus(songId: Long, isFavorite: Boolean)

    @Query("SELECT is_favorite FROM songs WHERE id = :songId")
    suspend fun getFavoriteStatus(songId: Long): Boolean?

    // Transaction to toggle favorite status
    @Transaction
    suspend fun toggleFavoriteStatus(songId: Long): Boolean {
        val currentStatus = getFavoriteStatus(songId) ?: false // Default to false if not found (should not happen for existing song)
        val newStatus = !currentStatus
        setFavoriteStatus(songId, newStatus)
        return newStatus
    }

    @Query("""
        UPDATE songs
        SET title = :title,
            artist_name = :artist,
            artist_id = :artistId,
            artists_json = :artistsJson,
            album_name = :album,
            genre = :genre,
            track_number = :trackNumber,
            disc_number = :discNumber
        WHERE id = :songId
    """)
    suspend fun updateSongMetadata(
        songId: Long,
        title: String,
        artist: String,
        artistId: Long,
        artistsJson: String?,
        album: String,
        genre: String?,
        trackNumber: Int,
        discNumber: Int?
    )

    @Transaction
    suspend fun updateSongMetadataAndArtistLinks(
        songId: Long,
        title: String,
        artist: String,
        artistId: Long,
        artistsJson: String?,
        album: String,
        genre: String?,
        trackNumber: Int,
        discNumber: Int?,
        artistsToEnsure: List<ArtistEntity>,
        crossRefs: List<SongArtistCrossRef>
    ) {
        if (artistsToEnsure.isNotEmpty()) {
            insertArtistsIgnoreConflicts(artistsToEnsure)
        }

        updateSongMetadata(
            songId = songId,
            title = title,
            artist = artist,
            artistId = artistId,
            artistsJson = artistsJson,
            album = album,
            genre = genre,
            trackNumber = trackNumber,
            discNumber = discNumber
        )

        deleteCrossRefsForSong(songId)
        if (crossRefs.isNotEmpty()) {
            crossRefs.chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
                insertSongArtistCrossRefs(chunk)
            }
        }

        deleteOrphanedArtists()
    }

    @Query("UPDATE songs SET album_art_uri_string = :albumArtUri WHERE id = :songId")
    suspend fun updateSongAlbumArt(songId: Long, albumArtUri: String?)

    @Query("UPDATE albums SET album_art_uri_string = :albumArtUri WHERE id = :albumId")
    suspend fun updateAlbumArt(albumId: Long, albumArtUri: String?)

    @Query("UPDATE songs SET title = :title WHERE id = :songId")
    suspend fun updateSongTitle(songId: Long, title: String)

    @Query("UPDATE songs SET artist_name = :artistName WHERE id = :songId")
    suspend fun updateSongArtist(songId: Long, artistName: String)

    @Query("UPDATE songs SET album_name = :albumName WHERE id = :songId")
    suspend fun updateSongAlbum(songId: Long, albumName: String)

    @Query("UPDATE songs SET genre = :genre WHERE id = :songId")
    suspend fun updateSongGenre(songId: Long, genre: String?)

    @Query("UPDATE songs SET lyrics = :lyrics WHERE id = :songId")
    suspend fun updateLyrics(songId: Long, lyrics: String)

    @Query("UPDATE songs SET lyrics = NULL WHERE id = :songId")
    suspend fun resetLyrics(songId: Long)

    @Query("UPDATE songs SET lyrics = NULL")
    suspend fun resetAllLyrics()

    @Query("SELECT " + SONG_LIST_PROJECTION + " FROM songs")
    suspend fun getAllSongsList(): List<SongEntity>

    @Query("SELECT id, title, artist_name, album_name, duration FROM songs WHERE source_type = 0")
    suspend fun getAllLocalSongSummaries(): List<SongSummary>

    @Query("SELECT album_art_uri_string FROM songs WHERE id=:id")
    suspend fun getAlbumArtUriById(id: Long) : String?

    @Query("DELETE FROM songs WHERE id=:id")
    suspend fun deleteById(id: Long)

    @Query("""
    SELECT mime_type AS mimeType,
           bitrate,
           sample_rate AS sampleRate
    FROM songs
    WHERE id = :id
    """)
    suspend fun getAudioMetadataById(id: Long): AudioMeta?

    // ===== Song-Artist Cross Reference (Junction Table) Operations =====

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongArtistCrossRefs(crossRefs: List<SongArtistCrossRef>)

    @Query("SELECT * FROM song_artist_cross_ref")
    fun getAllSongArtistCrossRefs(): Flow<List<SongArtistCrossRef>>

    @Query("SELECT * FROM song_artist_cross_ref")
    suspend fun getAllSongArtistCrossRefsList(): List<SongArtistCrossRef>

    @Query("DELETE FROM song_artist_cross_ref")
    suspend fun clearAllSongArtistCrossRefs()

    @Query("DELETE FROM song_artist_cross_ref WHERE song_id = :songId")
    suspend fun deleteCrossRefsForSong(songId: Long)

    @Query("DELETE FROM song_artist_cross_ref WHERE artist_id = :artistId")
    suspend fun deleteCrossRefsForArtist(artistId: Long)

    /**
     * Get all artists for a specific song using the junction table.
     */
    @Query("""
        SELECT artists.* FROM artists
        INNER JOIN song_artist_cross_ref ON artists.id = song_artist_cross_ref.artist_id
        WHERE song_artist_cross_ref.song_id = :songId
        ORDER BY song_artist_cross_ref.is_primary DESC, artists.name ASC
    """)
    fun getArtistsForSong(songId: Long): Flow<List<ArtistEntity>>

    /**
     * Get all artists for a specific song (one-shot).
     */
    @Query("""
        SELECT artists.* FROM artists
        INNER JOIN song_artist_cross_ref ON artists.id = song_artist_cross_ref.artist_id
        WHERE song_artist_cross_ref.song_id = :songId
        ORDER BY song_artist_cross_ref.is_primary DESC, artists.name ASC
    """)
    suspend fun getArtistsForSongList(songId: Long): List<ArtistEntity>

    /**
     * Get all songs for a specific artist using the junction table.
     * Falls back to the direct artist_id column so legacy rows without a
     * cross-reference (e.g. old cloud/Lx songs) still appear on the artist page.
     */
    @Query("""
        SELECT DISTINCT songs.* FROM songs
        LEFT JOIN song_artist_cross_ref ON songs.id = song_artist_cross_ref.song_id
        WHERE songs.artist_id = :artistId OR song_artist_cross_ref.artist_id = :artistId
        ORDER BY IFNULL(songs.title_sort_key, X'') ASC
    """)
    fun getSongsForArtist(artistId: Long): Flow<List<SongEntity>>

    /**
     * Get all songs for a specific artist (one-shot).
     */
    @Query("""
        SELECT DISTINCT songs.* FROM songs
        LEFT JOIN song_artist_cross_ref ON songs.id = song_artist_cross_ref.song_id
        WHERE songs.artist_id = :artistId OR song_artist_cross_ref.artist_id = :artistId
        ORDER BY IFNULL(songs.title_sort_key, X'') ASC
    """)
    suspend fun getSongsForArtistList(artistId: Long): List<SongEntity>

    /**
     * Get the cross-references for a specific song.
     */
    @Query("SELECT * FROM song_artist_cross_ref WHERE song_id = :songId")
    suspend fun getCrossRefsForSong(songId: Long): List<SongArtistCrossRef>

    @Query("SELECT * FROM song_artist_cross_ref WHERE song_id IN (:songIds)")
    suspend fun getCrossRefsForSongIds(songIds: List<Long>): List<SongArtistCrossRef>

    /**
     * Get the primary artist for a song.
     */
    @Query("""
        SELECT artists.id AS artist_id, artists.name FROM artists
        INNER JOIN song_artist_cross_ref ON artists.id = song_artist_cross_ref.artist_id
        WHERE song_artist_cross_ref.song_id = :songId AND song_artist_cross_ref.is_primary = 1
        LIMIT 1
    """)
    suspend fun getPrimaryArtistForSong(songId: Long): PrimaryArtistInfo?

    /**
     * Get song count for an artist from the junction table.
     */
    @Query("SELECT COUNT(*) FROM song_artist_cross_ref WHERE artist_id = :artistId")
    suspend fun getSongCountForArtist(artistId: Long): Int

    /**
     * Get all artists with their song counts computed from the junction table.
     */
    @Query("""
        SELECT artists.id, artists.name, artists.image_url, artists.custom_image_uri,
               COUNT(DISTINCT song_artist_cross_ref.song_id) AS track_count
        FROM artists
        LEFT JOIN song_artist_cross_ref ON artists.id = song_artist_cross_ref.artist_id
        GROUP BY artists.id
        ORDER BY artists.name ASC
    """)
    fun getArtistsWithSongCounts(): Flow<List<ArtistEntity>>

    /**
     * Get all artists with song counts, filtered by allowed directories.
     */
    @Query("""
        SELECT artists.id, artists.name, artists.image_url, artists.custom_image_uri,
               COUNT(DISTINCT songs.id) AS track_count
        FROM songs
        INNER JOIN song_artist_cross_ref ON song_artist_cross_ref.song_id = songs.id
        INNER JOIN artists ON artists.id = song_artist_cross_ref.artist_id
        WHERE (:applyDirectoryFilter = 0 OR songs.id < 0 OR songs.parent_directory_path IN (:allowedParentDirs))
        AND (
            :filterMode = 0
            OR (
                :filterMode = 1
                AND (songs.source_type = 0 OR (songs.local_file_path IS NOT NULL AND songs.local_file_path != ''))
            )
            OR (
                :filterMode = 2
                AND songs.source_type != 0
                AND (songs.local_file_path IS NULL OR songs.local_file_path = '')
            )
        )
        GROUP BY artists.id
        ORDER BY artists.name ASC
    """)
    fun getArtistsWithSongCountsFiltered(
        allowedParentDirs: List<String>,
        applyDirectoryFilter: Boolean,
        filterMode: Int
    ): Flow<List<ArtistEntity>>

    /**
     * Clear all music data including cross-references.
     */
    @Transaction
    suspend fun clearAllMusicDataWithCrossRefs() {
        clearAllSongArtistCrossRefs()
        clearAllSongs()
        clearAllAlbums()
        clearAllArtists()
    }

    /**
     * Insert music data with cross-references in a single transaction.
     * Uses chunked inserts for cross-refs to avoid SQLite variable limits.
     */
    @Transaction
    suspend fun insertMusicDataWithCrossRefs(
        songs: List<SongEntity>,
        albums: List<AlbumEntity>,
        artists: List<ArtistEntity>,
        crossRefs: List<SongArtistCrossRef>
    ) {
        insertArtists(artists)
        insertAlbums(albums)
        insertSongs(songs)
        // Insert cross-refs in chunks to avoid SQLite variable limit.
        // Each SongArtistCrossRef has 3 fields, so batch size is calculated accordingly.
        crossRefs.chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
            insertSongArtistCrossRefs(chunk)
        }
    }

    @Transaction
    suspend fun rebuildMusicDataWithCrossRefs(
        songs: List<SongEntity>,
        albums: List<AlbumEntity>,
        artists: List<ArtistEntity>,
        crossRefs: List<SongArtistCrossRef>
    ) {
        // ⚡ 统一云歌保护：重建只针对本地 MediaStore 行，所有在线/云歌曲（source_type != 0）
        //    连同收藏/歌词/关联一起保留。此前只保护 parent_directory_path='cloud' 的用户保存行，
        //    导致云歌单同步行与电台行在 REBUILD 时被整批清空。
        val allPreserved = getAllCloudSongs()
        val preservedSongIds = allPreserved.map { it.id }
        val preservedCrossRefs = if (preservedSongIds.isEmpty()) {
            emptyList()
        } else {
            preservedSongIds.chunked(CROSS_REF_BATCH_SIZE).flatMap { getCrossRefsForSongIds(it) }
        }
        val preservedAlbums = allPreserved.map { it.albumId }.distinct()
            .takeIf { it.isNotEmpty() }?.let { getAlbumsByIds(it) } ?: emptyList()
        val preservedArtists = allPreserved.map { it.artistId }.distinct()
            .takeIf { it.isNotEmpty() }?.let { getArtistsByIds(it) } ?: emptyList()
        val preservedFavorites = if (preservedSongIds.isEmpty()) emptyList() else getFavoritesBySongIds(preservedSongIds)
        val preservedLyrics = if (preservedSongIds.isEmpty()) emptyList() else getLyricsBySongIds(preservedSongIds)

        clearAllSongArtistCrossRefs()
        clearAllSongs()
        clearAllAlbums()
        clearAllArtists()

        insertArtists(artists)
        insertAlbums(albums)
        insertSongs(songs)
        crossRefs.chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
            insertSongArtistCrossRefs(chunk)
        }

        if (allPreserved.isNotEmpty()) {
            insertArtists(preservedArtists)
            insertAlbums(preservedAlbums)
            insertSongs(allPreserved)
            preservedCrossRefs.chunked(CROSS_REF_BATCH_SIZE).forEach { chunk ->
                insertSongArtistCrossRefs(chunk)
            }
            if (preservedFavorites.isNotEmpty()) insertFavorites(preservedFavorites)
            if (preservedLyrics.isNotEmpty()) insertLyrics(preservedLyrics)
        }
    }

    @Query("SELECT * FROM songs WHERE source_type != 0")
    suspend fun getAllCloudSongs(): List<SongEntity>

    @Query("SELECT * FROM favorites WHERE songId IN (:songIds)")
    suspend fun getFavoritesBySongIds(songIds: List<Long>): List<FavoritesEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorites(favorites: List<FavoritesEntity>)

    @Query("SELECT * FROM lyrics WHERE songId IN (:songIds)")
    suspend fun getLyricsBySongIds(songIds: List<Long>): List<LyricsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLyrics(lyrics: List<LyricsEntity>)

    @Query("INSERT OR IGNORE INTO playlist_songs (playlist_id, song_id, sort_order) SELECT playlist_id, :newSongId, sort_order FROM playlist_songs WHERE song_id = :oldSongId")
    suspend fun migratePlaylistSongRefs(oldSongId: String, newSongId: String)

    @Query("DELETE FROM playlist_songs WHERE song_id = :oldSongId")
    suspend fun deletePlaylistSongRefs(oldSongId: String)

    @Query("UPDATE OR REPLACE song_engagements SET song_id = :newSongId WHERE song_id = :oldSongId")
    suspend fun migrateEngagementRefs(oldSongId: String, newSongId: String)

    // ─── 拼音排序键回填（46→47 迁移新增列的历史数据补齐）─────────────────────

    /** 缺拼音排序键的行（迁移后由后台任务分批补齐，见 SongSortKeyBackfill） */
    @Query(
        """
        SELECT id, title, artist_name AS artistName, album_name AS albumName FROM songs
        WHERE title_sort_key IS NULL OR artist_sort_key IS NULL OR album_sort_key IS NULL
        LIMIT :limit
        """
    )
    suspend fun getSongsMissingSortKeys(limit: Int): List<SongSortKeySeed>

    @Query(
        """
        UPDATE songs SET title_sort_key = :titleKey, artist_sort_key = :artistKey, album_sort_key = :albumKey
        WHERE id = :id
        """
    )
    suspend fun updateSongSortKeys(
        id: Long,
        titleKey: ByteArray,
        artistKey: ByteArray,
        albumKey: ByteArray
    )

    @Query(
        "SELECT COUNT(*) FROM songs WHERE title_sort_key IS NULL OR artist_sort_key IS NULL OR album_sort_key IS NULL"
    )
    suspend fun countSongsMissingSortKeys(): Int

    companion object {
        /**
         * SQLite has a limit on the number of variables per statement (default 999, higher in newer versions).
         * Each SongArtistCrossRef insert uses 3 variables (songId, artistId, isPrimary).
         * The batch size is calculated so that batchSize * 3 <= SQLITE_MAX_VARIABLE_NUMBER.
         */
        private const val SQLITE_MAX_VARIABLE_NUMBER = 999 // Increase if you know your SQLite version supports more
        private const val CROSS_REF_FIELDS_PER_OBJECT = 3
        val CROSS_REF_BATCH_SIZE: Int = SQLITE_MAX_VARIABLE_NUMBER / CROSS_REF_FIELDS_PER_OBJECT

        /**
         * Batch size for song inserts during incremental sync.
         * Allows database reads to interleave with writes for better UX.
         */
        const val SONG_BATCH_SIZE = 500

        /**
         * Batch size for IN (:ids) lookups (getArtistsByIds / getAlbumsByIds).
         * Each id binds exactly 1 variable, so 500 keeps every IN clause well
         * below SQLITE_MAX_VARIABLE_NUMBER even on old devices.
         */
        const val ID_QUERY_BATCH_SIZE = 500
    }
}

/** 拼音排序键回填的种子行（列名经 SQL 别名映射为属性名） */
data class SongSortKeySeed(
    val id: Long,
    val title: String,
    val artistName: String,
    val albumName: String
)
