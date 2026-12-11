package com.theveloper.pixelplay.data.backup.match

import com.theveloper.pixelplay.data.backup.model.SongRef
import com.theveloper.pixelplay.data.database.SongEntity
import com.theveloper.pixelplay.data.database.SourceType

/** 把 Room SongEntity 转成跨端 SongRef（相对路径 + 外部 id）。 */
object SongRefFactory {

    fun fromEntity(entity: SongEntity): SongRef = SongRef(
        songId = entity.id.toString(),
        title = entity.title,
        artist = entity.artistName,
        album = entity.albumName,
        durationMs = entity.duration,
        filePath = relativePath(entity.filePath),
        sourceType = sourceType(entity.sourceType),
        externalId = externalId(entity)
    )

    fun candidate(entity: SongEntity): LocalSongCandidate = LocalSongCandidate(
        id = entity.id,
        songId = entity.id.toString(),
        externalId = externalId(entity),
        filePath = relativePath(entity.filePath),
        title = entity.title,
        artist = entity.artistName,
        album = entity.albumName,
        durationMs = entity.duration
    )

    fun externalId(entity: SongEntity): String? {
        val uri = entity.contentUriString
        val payload = uri.substringAfter("://", "").substringBefore('?')
        return payload.takeIf { it.isNotBlank() && uri.contains("://") }
    }

    fun sourceType(sourceType: Int): String = when (sourceType) {
        SourceType.TELEGRAM -> "telegram"
        SourceType.NETEASE -> "netease"
        SourceType.GDRIVE -> "gdrive"
        SourceType.QQMUSIC -> "qqmusic"
        SourceType.NAVIDROME -> "navidrome"
        SourceType.JELLYFIN -> "jellyfin"
        SourceType.CLOUD_LX -> "lx"
        SourceType.BILIBILI -> "bilibili"
        else -> "local"
    }

    fun relativePath(path: String): String {
        if (path.isBlank()) return ""
        var value = path.replace('\\', '/').trim()
        ROOT_PREFIXES.forEach { prefix ->
            if (value.startsWith(prefix)) value = value.removePrefix(prefix)
        }
        return value.trimStart('/')
    }

    private val ROOT_PREFIXES = listOf(
        "/storage/emulated/0/",
        "/storage/self/primary/",
        "/sdcard/",
        "/mnt/sdcard/",
    )
}
