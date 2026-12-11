package com.theveloper.pixelplay.data.backup.module

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.theveloper.pixelplay.data.backup.match.SongMatcher
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.PlaylistEntry
import com.theveloper.pixelplay.data.backup.model.PlaylistsPayload
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.backup.model.SongRef
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.data.model.Playlist
import com.theveloper.pixelplay.data.model.SortOption
import com.theveloper.pixelplay.data.preferences.PlaylistPreferencesRepository
import com.theveloper.pixelplay.di.BackupGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * playlists：歌单、歌曲顺序、排序方式、封面 Base64、跨端歌曲引用。
 *
 * merge：同 id 更新，否则新增；overwrite：先清空 LOCAL/AI 歌单再写入。
 * 歌曲按 SongMatcher 解析，无法唯一匹配的条目丢弃并计入 unmatched。
 */
@Singleton
class PlaylistsModuleHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlistPreferencesRepository: PlaylistPreferencesRepository,
    private val musicDao: MusicDao,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.PLAYLISTS

    override suspend fun estimateEntryCount(): Int = withContext(Dispatchers.IO) {
        playlistPreferencesRepository.getPlaylistsOnce().count { it.source in LOCAL_SOURCES }
    }

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val index = musicDao.loadLocalSongIndex()
        val playlists = playlistPreferencesRepository.getPlaylistsOnce()
            .filter { it.source in LOCAL_SOURCES }
            .map { playlist ->
                PlaylistEntry(
                    id = playlist.id,
                    name = playlist.name,
                    createdAtMs = playlist.createdAt,
                    lastModifiedMs = playlist.lastModified,
                    isAiGenerated = playlist.isAiGenerated,
                    isQueueGenerated = playlist.isQueueGenerated,
                    coverImageBase64 = readFileAsBase64(playlist.coverImageUri),
                    coverColorArgb = playlist.coverColorArgb,
                    coverIconName = playlist.coverIconName,
                    coverShapeType = playlist.coverShapeType,
                    coverShapeDetail1 = playlist.coverShapeDetail1,
                    coverShapeDetail2 = playlist.coverShapeDetail2,
                    coverShapeDetail3 = playlist.coverShapeDetail3,
                    coverShapeDetail4 = playlist.coverShapeDetail4,
                    source = playlist.source,
                    songs = playlist.songIds.mapNotNull { index.refsById[it] }
                )
            }
        val payload = PlaylistsPayload(
            sortOption = playlistPreferencesRepository.playlistsSortOptionFlow.first(),
            orderModes = playlistPreferencesRepository.playlistSongOrderModesFlow.first(),
            playlists = playlists
        )
        gson.toJson(payload)
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String, mode: RestoreMode): ModuleRestoreReport =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { gson.fromJson(payload, PlaylistsPayload::class.java) }
                .getOrNull() ?: PlaylistsPayload()
            val index = musicDao.loadLocalSongIndex()

            var unmatched = 0
            val resolved = parsed.playlists.map { entry ->
                val localIds = entry.songs.mapNotNull { song ->
                    val candidate = SongMatcher.match(song, index.candidates)
                    if (candidate == null) {
                        unmatched++
                        null
                    } else {
                        candidate.songId
                    }
                }
                entry to localIds
            }

            val incoming = resolved.map { (entry, songIds) ->
                entry.toPlaylist(songIds)
            }.map { playlist ->
                restoreCover(playlist, parsed.playlists.first { it.id == playlist.id }.coverImageBase64)
            }

            val current = playlistPreferencesRepository.getPlaylistsOnce()
            val finalPlaylists = if (mode == RestoreMode.OVERWRITE) {
                current.filterNot { it.source in LOCAL_SOURCES } + incoming
            } else {
                val merged = current.associateBy { it.id }.toMutableMap()
                incoming.forEach { merged[it.id] = it }
                merged.values.toList()
            }

            playlistPreferencesRepository.replaceAllPlaylists(finalPlaylists)
            playlistPreferencesRepository.setPlaylistSongOrderModes(
                if (mode == RestoreMode.OVERWRITE) parsed.orderModes
                else playlistPreferencesRepository.playlistSongOrderModesFlow.first() + parsed.orderModes
            )
            parsed.sortOption?.takeIf { it.isNotBlank() }?.let {
                playlistPreferencesRepository.setPlaylistsSortOption(it)
            }

            buildReport(
                section = section,
                restored = incoming.size,
                skipped = (parsed.playlists.size - incoming.size).coerceAtLeast(0),
                unmatched = unmatched
            )
        }

    override suspend fun rollback(snapshot: String) {
        restore(snapshot, RestoreMode.OVERWRITE)
    }

    private fun PlaylistEntry.toPlaylist(songIds: List<String>): Playlist = Playlist(
        id = id,
        name = name,
        songIds = songIds,
        createdAt = createdAtMs,
        lastModified = lastModifiedMs,
        isAiGenerated = isAiGenerated,
        isQueueGenerated = isQueueGenerated,
        coverColorArgb = coverColorArgb,
        coverIconName = coverIconName,
        coverShapeType = coverShapeType,
        coverShapeDetail1 = coverShapeDetail1,
        coverShapeDetail2 = coverShapeDetail2,
        coverShapeDetail3 = coverShapeDetail3,
        coverShapeDetail4 = coverShapeDetail4,
        source = source.ifBlank { "LOCAL" }
    )

    private fun readFileAsBase64(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            val file = File(path)
            if (!file.exists() || file.length() == 0L || file.length() > MAX_COVER_BYTES) return null
            Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        }.onFailure { Log.w(TAG, "Failed to read playlist cover: $path", it) }.getOrNull()
    }

    private fun restoreCover(playlist: Playlist, base64: String?): Playlist {
        if (base64.isNullOrBlank()) return playlist
        return runCatching {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            if (bytes.size > MAX_COVER_BYTES) return playlist
            val file = File(context.filesDir, "playlist_cover_${playlist.id}.jpg")
            file.writeBytes(bytes)
            playlist.copy(coverImageUri = file.absolutePath)
        }.onFailure { Log.w(TAG, "Failed to restore playlist cover: ${playlist.id}", it) }
            .getOrDefault(playlist)
    }

    companion object {
        private const val TAG = "PlaylistsModuleHandler"
        private const val MAX_COVER_BYTES = 2L * 1024 * 1024
        private val LOCAL_SOURCES = setOf("LOCAL", "AI")

        const val LEGACY_USER_PLAYLISTS_KEY = "user_playlists_json_v1"
        const val LEGACY_PLAYLIST_ORDER_MODES_KEY = "playlist_song_order_modes"
        const val LEGACY_PLAYLIST_SORT_OPTION_KEY = "playlists_sort_option"
        val PLAYLIST_KEYS = setOf(
            LEGACY_USER_PLAYLISTS_KEY,
            LEGACY_PLAYLIST_ORDER_MODES_KEY,
            LEGACY_PLAYLIST_SORT_OPTION_KEY
        )
    }
}
