package com.theveloper.pixelplay.data.database

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 在线歌曲身份回填 + 旧数据去重（P1/P3）。
 *
 * 48→49 迁移只回填了基于 scheme 前缀的云身份；`cloud://lx/{json}` 的 source/id 需要解码 JSON，
 * 且旧版本可能已经为同一首歌写入多行（云歌单同步行 + 搜索/收藏行、在线原行 + 下载扫描行）。
 * 本类在启动后于 IO 线程幂等执行：
 *
 *  1. 解码 `cloud://lx/{json}` 回填 cloud_source / cloud_id；
 *  2. 按 (cloud_source, cloud_id) 合并重复的云歌曲行（保留负 ID 的同步行或用户保存行，
 *     迁移收藏/歌词/关联/播放列表引用后删除多余行）；
 *  3. 把已下载的在线歌曲 local_file_path 写回统一行，并删除同一文件对应的本地扫描重复行。
 */
@Singleton
class CloudIdentityBackfill @Inject constructor(
    private val musicDao: MusicDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    /** 幂等触发：启动后执行一次（失败下次启动重试）。 */
    fun ensureBackfilledAsync() {
        scope.launch {
            mutex.withLock {
                runCatching { backfillCloudIdentity() }
                    .onFailure { Timber.w(it, "CloudIdentityBackfill: identity backfill failed") }
                runCatching { mergeDuplicateCloudSongs() }
                    .onFailure { Timber.w(it, "CloudIdentityBackfill: merge duplicates failed") }
                runCatching { dedupeDownloadedLocalRows() }
                    .onFailure { Timber.w(it, "CloudIdentityBackfill: dedupe downloads failed") }
            }
        }
    }

    private suspend fun backfillCloudIdentity() {
        val rows = musicDao.getCloudSongsMissingIdentity()
        if (rows.isEmpty()) return
        var updated = 0
        for (row in rows) {
            val identity = LibraryIdSpace.parseCloudIdentity(row.contentUriString)
            val source = identity?.first ?: row.cloudSource
            val cloudId = identity?.second ?: row.cloudId
            if (source != null || cloudId != null) {
                musicDao.updateCloudIdentity(
                    songId = row.id,
                    source = source ?: row.cloudSource,
                    cloudId = cloudId ?: row.cloudId
                )
                updated++
            }
        }
        if (updated > 0) {
            Timber.i("CloudIdentityBackfill: backfilled identity for %d songs", updated)
        }
    }

    private suspend fun mergeDuplicateCloudSongs() {
        // 收集所有 source_type != 0 且带身份的行，按 (source,id) 分组
        val allCloud = musicDao.getAllCloudSongs()
        val groups = allCloud
            .filter { !it.cloudSource.isNullOrBlank() && !it.cloudId.isNullOrBlank() }
            .groupBy { it.cloudSource!! to it.cloudId!! }
        var merged = 0
        for ((_, rows) in groups) {
            if (rows.size <= 1) continue
            // 保留优先级：用户保存行 > 负 ID 同步行 > 已下载本地文件行 > 其它
            val keeper = rows.maxWithOrNull(
                compareBy<SongEntity>
                    { it.isUserSaved }
                    .thenBy { it.id < 0 }
                    .thenBy { !it.localFilePath.isNullOrBlank() }
                    .thenBy { it.id }
            ) ?: continue
            val duplicates = rows.filter { it.id != keeper.id }
            var favorite = rows.any { it.isFavorite } || keeper.isFavorite
            var localPath = keeper.localFilePath ?: duplicates.firstNotNullOfOrNull { it.localFilePath }
            var userSaved = rows.any { it.isUserSaved } || keeper.isUserSaved
            for (dup in duplicates) {
                if (dup.isFavorite) favorite = true
                if (userSaved || dup.isUserSaved) {
                    // 重复行若被收藏过，迁到保留行
                    favorite = favorite || dup.isFavorite
                }
                // 迁移收藏 / 歌词 / 播放列表引用
                if (dup.isFavorite) {
                    musicDao.insertFavorites(
                        listOf(FavoritesEntity(songId = keeper.id, isFavorite = true))
                    )
                }
                dup.lyrics?.takeIf { it.isNotBlank() }?.let { content ->
                    if (musicDao.getLyricsBySongIds(listOf(keeper.id)).isEmpty()) {
                        musicDao.insertLyrics(
                            listOf(LyricsEntity(songId = keeper.id, content = content, isSynced = false))
                        )
                    }
                }
                // 迁移播放列表 / 听歌统计引用到保留行，再删除重复行
                runCatching { musicDao.migratePlaylistSongRefs(dup.id.toString(), keeper.id.toString()) }
                runCatching { musicDao.migrateEngagementRefs(dup.id.toString(), keeper.id.toString()) }
                musicDao.deletePlaylistSongRefs(dup.id.toString())
                musicDao.deleteSongExplicitly(dup.id)
                merged++
            }
            if (favorite && !keeper.isFavorite) {
                musicDao.insertFavorites(listOf(FavoritesEntity(songId = keeper.id, isFavorite = true)))
            }
            if (localPath != null && localPath != keeper.localFilePath) {
                musicDao.updateLocalFilePath(keeper.id, localPath)
            }
            if (userSaved && !keeper.isUserSaved) {
                musicDao.markUserSaved(keeper.id)
            }
        }
        if (merged > 0) {
            Timber.i("CloudIdentityBackfill: merged %d duplicate cloud song rows", merged)
        }
    }

    private suspend fun dedupeDownloadedLocalRows() {
        // 已下载的在线歌曲：把 local_file_path 写回，并删除对应的本地扫描行（source_type=0 同路径）
        val downloaded = musicDao.getAllDownloadedCloudSongs()
        var removedLocal = 0
        for (cloudSong in downloaded) {
            val path = cloudSong.localFilePath?.takeIf { it.isNotBlank() } ?: continue
            val localRow = musicDao.getLocalSongByFilePath(path)
            if (localRow != null && localRow.id != cloudSong.id) {
                musicDao.deleteSongExplicitly(localRow.id)
                removedLocal++
            }
        }
        if (removedLocal > 0) {
            Timber.i("CloudIdentityBackfill: removed %d duplicate local rows for downloaded cloud songs", removedLocal)
        }
    }
}
