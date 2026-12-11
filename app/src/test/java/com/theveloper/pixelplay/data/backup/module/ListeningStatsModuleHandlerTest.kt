package com.theveloper.pixelplay.data.backup.module

import com.google.gson.GsonBuilder
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.database.EngagementDao
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.data.database.SongEngagementEntity
import com.theveloper.pixelplay.data.database.SongEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ListeningStatsModuleHandlerTest {

    private val engagementDao: EngagementDao = mockk(relaxed = true)
    private val musicDao: MusicDao = mockk(relaxed = true)
    private val handler = ListeningStatsModuleHandler(
        engagementDao = engagementDao,
        musicDao = musicDao,
        gson = GsonBuilder().serializeNulls().create()
    )

    @Test
    fun `export uses stable canonical field names`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 1, title = "Song One"))
        coEvery { engagementDao.getAllEngagements() } returns listOf(
            SongEngagementEntity(
                songId = "1",
                playCount = 3,
                totalPlayDurationMs = 1200,
                lastPlayedTimestamp = 100
            )
        )

        val payload = handler.export()

        assertTrue(payload.contains("\"songId\""))
        assertTrue(payload.contains("\"playCount\""))
        assertTrue(payload.contains("\"totalPlayDurationMs\""))
        assertTrue(payload.contains("\"lastPlayedTimestampMs\""))
        assertTrue(payload.contains("\"song\""))
        assertTrue(payload.contains("\"title\":\"Song One\""))
        assertFalse(payload.contains("\"song_id\""))
        assertFalse(payload.contains("\"play_count\""))
    }

    @Test
    fun `restore matches by songId and merges duplicate rows with max values`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 1, title = "Song One"))
        coEvery { engagementDao.getAllEngagements() } returns emptyList()
        coEvery { engagementDao.replaceAll(any()) } returns Unit

        val payload = """
            [
              {"songId":"1","playCount":3,"totalPlayDurationMs":1200,"lastPlayedTimestampMs":100},
              {"songId":"1","playCount":5,"totalPlayDurationMs":900,"lastPlayedTimestampMs":300},
              {"songId":"ghost","playCount":8,"totalPlayDurationMs":10,"lastPlayedTimestampMs":20}
            ]
        """.trimIndent()

        val report = handler.restore(payload, RestoreMode.MERGE)

        assertEquals("listening_stats", report.key)
        assertEquals(1, report.restored)
        assertEquals(1, report.unmatched)
        coVerify(exactly = 1) {
            engagementDao.replaceAll(
                listOf(
                    SongEngagementEntity(
                        songId = "1",
                        playCount = 5,
                        totalPlayDurationMs = 1200,
                        lastPlayedTimestamp = 300
                    )
                )
            )
        }
    }

    @Test
    fun `merge keeps existing stats that are not in the payload`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 1, title = "Song One"))
        coEvery {
            engagementDao.getAllEngagements()
        } returns listOf(SongEngagementEntity(songId = "2", playCount = 9, totalPlayDurationMs = 9, lastPlayedTimestamp = 9))
        coEvery { engagementDao.replaceAll(any()) } returns Unit

        handler.restore(
            """[{"songId":"1","playCount":2,"totalPlayDurationMs":20,"lastPlayedTimestampMs":2}]""",
            RestoreMode.MERGE
        )

        coVerify(exactly = 1) {
            engagementDao.replaceAll(
                listOf(
                    SongEngagementEntity(songId = "2", playCount = 9, totalPlayDurationMs = 9, lastPlayedTimestamp = 9),
                    SongEngagementEntity(songId = "1", playCount = 2, totalPlayDurationMs = 20, lastPlayedTimestamp = 2)
                )
            )
        }
    }

    @Test
    fun `overwrite drops existing stats`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 1, title = "Song One"))
        coEvery {
            engagementDao.getAllEngagements()
        } returns listOf(SongEngagementEntity(songId = "2", playCount = 9))
        coEvery { engagementDao.replaceAll(any()) } returns Unit

        handler.restore(
            """[{"songId":"1","playCount":2,"totalPlayDurationMs":20,"lastPlayedTimestampMs":2}]""",
            RestoreMode.OVERWRITE
        )

        coVerify(exactly = 1) {
            engagementDao.replaceAll(
                listOf(SongEngagementEntity(songId = "1", playCount = 2, totalPlayDurationMs = 20, lastPlayedTimestamp = 2))
            )
        }
    }

    @Test
    fun `restore falls back to title and artist matching for cross platform ids`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 7, title = "Orange", artist = "Nayina"))
        coEvery { engagementDao.getAllEngagements() } returns emptyList()
        coEvery { engagementDao.replaceAll(any()) } returns Unit

        val payload = """
            [{
              "songId":"netease_123",
              "song":{"songId":"netease_123","title":"orange","artist":"Nayina","album":"","durationMs":0},
              "playCount":4,
              "totalPlayDurationMs":400,
              "lastPlayedTimestampMs":40
            }]
        """.trimIndent()

        val report = handler.restore(payload, RestoreMode.MERGE)

        assertEquals(1, report.restored)
        assertEquals(0, report.unmatched)
        coVerify(exactly = 1) {
            engagementDao.replaceAll(
                listOf(SongEngagementEntity(songId = "7", playCount = 4, totalPlayDurationMs = 400, lastPlayedTimestamp = 40))
            )
        }
    }

    private fun song(
        id: Long,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        filePath: String = "Music/$title.flac",
        duration: Long = 180_000
    ) = SongEntity(
        id = id,
        title = title,
        artistName = artist,
        artistId = 1L,
        albumName = album,
        albumId = 1L,
        contentUriString = "content://media/external/audio/media/$id",
        albumArtUriString = null,
        duration = duration,
        genre = null,
        filePath = filePath,
        parentDirectoryPath = "Music"
    )
}
