package com.theveloper.pixelplay.data.backup.module

import com.google.gson.GsonBuilder
import com.theveloper.pixelplay.data.backup.model.RestoreMode
import com.theveloper.pixelplay.data.database.FavoritesDao
import com.theveloper.pixelplay.data.database.FavoritesEntity
import com.theveloper.pixelplay.data.database.MusicDao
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
class FavoritesModuleHandlerTest {

    private val favoritesDao: FavoritesDao = mockk(relaxed = true)
    private val musicDao: MusicDao = mockk(relaxed = true)
    private val handler = FavoritesModuleHandler(
        favoritesDao = favoritesDao,
        musicDao = musicDao,
        gson = GsonBuilder().serializeNulls().create()
    )

    @Test
    fun `export uses stable canonical field names`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 123, title = "Song 123"))
        coEvery {
            favoritesDao.getAllFavoritesOnce()
        } returns listOf(FavoritesEntity(songId = 123L, isFavorite = true, timestamp = 1_700_000_000_000L))

        val payload = handler.export()

        assertTrue(payload.contains("\"songId\":\"123\""))
        assertTrue(payload.contains("\"timestampMs\":1700000000000"))
        assertTrue(payload.contains("\"song\""))
        assertTrue(payload.contains("\"title\":\"Song 123\""))
        assertFalse(payload.contains("\"song_id\""))
        assertFalse(payload.contains("\"added_at\""))
    }

    @Test
    fun `export skips favorites that were removed`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns emptyList()
        coEvery {
            favoritesDao.getAllFavoritesOnce()
        } returns listOf(
            FavoritesEntity(songId = 1L, isFavorite = true, timestamp = 10L),
            FavoritesEntity(songId = 2L, isFavorite = false, timestamp = 20L)
        )

        val payload = handler.export()

        assertTrue(payload.contains("\"songId\":\"1\""))
        assertFalse(payload.contains("\"songId\":\"2\""))
    }

    @Test
    fun `merge dedupes by songId keeps the earlier timestamp and counts unmatched`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(
            song(id = 1, title = "One"),
            song(id = 2, title = "Two")
        )
        coEvery {
            favoritesDao.getAllFavoritesOnce()
        } returns listOf(
            FavoritesEntity(songId = 1L, isFavorite = true, timestamp = 500L),
            FavoritesEntity(songId = 3L, isFavorite = false, timestamp = 400L)
        )

        val payload = """
            [
              {"songId":"1","timestampMs":1000},
              {"songId":"1","timestampMs":200},
              {"songId":"2","timestampMs":300},
              {"songId":"ghost","timestampMs":50}
            ]
        """.trimIndent()

        val report = handler.restore(payload, RestoreMode.MERGE)

        assertEquals("favorites", report.key)
        assertEquals(2, report.restored)
        assertEquals(1, report.unmatched)
        coVerify(exactly = 1) {
            favoritesDao.replaceAll(
                listOf(
                    FavoritesEntity(songId = 1L, isFavorite = true, timestamp = 200L),
                    FavoritesEntity(songId = 2L, isFavorite = true, timestamp = 300L)
                )
            )
        }
    }

    @Test
    fun `merge keeps existing favorites that are not in the payload`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 1, title = "One"))
        coEvery {
            favoritesDao.getAllFavoritesOnce()
        } returns listOf(FavoritesEntity(songId = 2L, isFavorite = true, timestamp = 90L))

        handler.restore("""[{"songId":"1","timestampMs":10}]""", RestoreMode.MERGE)

        coVerify(exactly = 1) {
            favoritesDao.replaceAll(
                listOf(
                    FavoritesEntity(songId = 2L, isFavorite = true, timestamp = 90L),
                    FavoritesEntity(songId = 1L, isFavorite = true, timestamp = 10L)
                )
            )
        }
    }

    @Test
    fun `overwrite drops existing favorites`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 1, title = "One"))
        coEvery {
            favoritesDao.getAllFavoritesOnce()
        } returns listOf(FavoritesEntity(songId = 2L, isFavorite = true, timestamp = 90L))

        handler.restore("""[{"songId":"1","timestampMs":10}]""", RestoreMode.OVERWRITE)

        coVerify(exactly = 1) {
            favoritesDao.replaceAll(listOf(FavoritesEntity(songId = 1L, isFavorite = true, timestamp = 10L)))
        }
    }

    @Test
    fun `restore matches cross platform ids by title and artist`() = runTest {
        coEvery { musicDao.getAllSongsList() } returns listOf(song(id = 7, title = "Orange", artist = "Nayina"))
        coEvery { favoritesDao.getAllFavoritesOnce() } returns emptyList()

        val payload = """
            [{
              "songId":"netease_123",
              "timestampMs":123,
              "song":{"songId":"netease_123","title":"Orange","artist":"Nayina","album":"","durationMs":0}
            }]
        """.trimIndent()

        val report = handler.restore(payload, RestoreMode.MERGE)

        assertEquals(1, report.restored)
        assertEquals(0, report.unmatched)
        coVerify(exactly = 1) {
            favoritesDao.replaceAll(listOf(FavoritesEntity(songId = 7L, isFavorite = true, timestamp = 123L)))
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
