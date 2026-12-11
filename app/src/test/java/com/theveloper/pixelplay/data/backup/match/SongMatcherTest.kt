package com.theveloper.pixelplay.data.backup.match

import com.theveloper.pixelplay.data.backup.model.SongRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** 跨端歌曲匹配五个分支（docs/backup-format-v4.md §6）。 */
class SongMatcherTest {

    private val local = candidate(
        id = 1,
        songId = "1",
        title = "Orange Soda",
        artist = "Nayina",
        album = "Pain Department",
        duration = 213_000,
        filePath = "Music/Pain/01.flac",
        externalId = "media-1"
    )
    private val other = candidate(
        id = 2,
        songId = "2",
        title = "Other",
        artist = "Someone",
        album = "Elsewhere",
        duration = 100_000,
        filePath = "Music/Other/02.flac",
        externalId = "media-2"
    )

    @Test
    fun `matches by exact songId first`() {
        val ref = SongRef(songId = "1", title = "totally different", artist = "nobody")
        assertEquals(local, SongMatcher.match(ref, listOf(local, other)))
    }

    @Test
    fun `matches by externalId when songId is unknown`() {
        val ref = SongRef(songId = "netease_1", externalId = "media-2")
        assertEquals(other, SongMatcher.match(ref, listOf(local, other)))
    }

    @Test
    fun `matches by relative filePath ignoring android storage prefix`() {
        val ref = SongRef(
            songId = "unknown",
            filePath = "/storage/emulated/0/Music/Pain/01.flac"
        )
        assertEquals(local, SongMatcher.match(ref, listOf(local, other)))
    }

    @Test
    fun `matches by normalized title and artist`() {
        val ref = SongRef(songId = "unknown", title = "orange soda!", artist = "NAYINA")
        assertEquals(local, SongMatcher.match(ref, listOf(local, other)))
    }

    @Test
    fun `matches by album and duration within tolerance`() {
        val ref = SongRef(
            songId = "unknown",
            album = "pain department",
            durationMs = 214_500
        )
        assertEquals(local, SongMatcher.match(ref, listOf(local, other)))
    }

    @Test
    fun `does not match by album when duration is outside tolerance`() {
        val ref = SongRef(songId = "unknown", album = "Pain Department", durationMs = 220_000)
        assertNull(SongMatcher.match(ref, listOf(local, other)))
    }

    @Test
    fun `ambiguous songId duplicates fail instead of guessing`() {
        val duplicate = local.copy(id = 3)
        assertNull(SongMatcher.match(SongRef(songId = "1"), listOf(local, duplicate)))
    }

    @Test
    fun `ambiguous title and artist duplicates fail`() {
        val duplicate = local.copy(id = 3, songId = "3", externalId = null, filePath = "x.flac")
        val ref = SongRef(songId = "unknown", title = "Orange Soda", artist = "Nayina")
        assertNull(SongMatcher.match(ref, listOf(local, duplicate)))
    }

    @Test
    fun `no candidates never matches`() {
        assertNull(SongMatcher.match(SongRef(songId = "1"), emptyList()))
    }

    @Test
    fun `unrelated ref never matches`() {
        val ref = SongRef(songId = "unknown", title = "Nope", artist = "Nobody")
        assertNull(SongMatcher.match(ref, listOf(local, other)))
    }

    @Test
    fun `normalize strips punctuation case and whitespace`() {
        assertEquals("orangesoda", SongMatcher.normalize("  Orange_Soda!! "))
        assertEquals("", SongMatcher.normalize("   "))
    }

    @Test
    fun `normalizePath unifies separators and strips music roots`() {
        assertEquals("music/a/b.flac", SongMatcher.normalizePath("/sdcard/Music/A/B.flac"))
        assertEquals("music/a/b.flac", SongMatcher.normalizePath("\\Music\\A\\B.flac"))
        assertEquals("", SongMatcher.normalizePath(""))
    }

    private fun candidate(
        id: Long,
        songId: String,
        title: String,
        artist: String,
        album: String,
        duration: Long,
        filePath: String,
        externalId: String?
    ) = LocalSongCandidate(
        id = id,
        songId = songId,
        externalId = externalId,
        filePath = filePath,
        title = title,
        artist = artist,
        album = album,
        durationMs = duration
    )
}
