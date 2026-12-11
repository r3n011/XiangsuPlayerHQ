package com.theveloper.pixelplay.data.backup.module

import com.theveloper.pixelplay.data.backup.match.LocalSongCandidate
import com.theveloper.pixelplay.data.backup.match.SongRefFactory
import com.theveloper.pixelplay.data.backup.model.BackupSection
import com.theveloper.pixelplay.data.backup.model.ModuleRestoreReport
import com.theveloper.pixelplay.data.backup.model.SongRef
import com.theveloper.pixelplay.data.database.MusicDao

/** 备份模块共用的本地歌曲索引。 */
class LocalSongIndex(
    val candidates: List<LocalSongCandidate>,
    val refsById: Map<String, SongRef>
)

suspend fun MusicDao.loadLocalSongIndex(): LocalSongIndex {
    val songs = getAllSongsList()
    return LocalSongIndex(
        candidates = songs.map(SongRefFactory::candidate),
        refsById = songs.associate { it.id.toString() to SongRefFactory.fromEntity(it) }
    )
}

fun buildReport(
    section: BackupSection,
    restored: Int = 0,
    skipped: Int = 0,
    failed: Int = 0,
    unmatched: Int = 0,
    error: String? = null
): ModuleRestoreReport = ModuleRestoreReport(
    key = section.key,
    restored = restored,
    skipped = skipped,
    failed = failed,
    unmatched = unmatched,
    error = error
)
