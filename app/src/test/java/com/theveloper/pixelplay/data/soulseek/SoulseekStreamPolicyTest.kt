package com.theveloper.pixelplay.data.soulseek

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SoulseekStreamPolicyTest {

    private fun result(
        id: String,
        displayName: String = "Artist - Song.flac",
        sizeBytes: Long = 30_000_000L,
        hasFreeSlot: Boolean = false,
        queueLength: Int = 0,
        uploadSpeed: Long = 0L,
    ) = SoulseekSearchResult(
        id = id,
        username = id,
        filename = "@@$displayName",
        displayName = displayName,
        folderName = "folder",
        fullFolderPath = "@@folder",
        extension = "flac",
        sizeBytes = sizeBytes,
        hasFreeSlot = hasFreeSlot,
        queueLength = queueLength,
        uploadSpeedBytesPerSec = uploadSpeed,
    )

    @Test
    fun `failed and cancelled sessions are never reused`() {
        val failed = SoulseekStreamState(status = SoulseekStreamStatus.FAILED)
        assertFalse(SoulseekStreamPolicy.isSessionReusable(failed, cancelled = false))
        assertFalse(SoulseekStreamPolicy.isSessionReusable(SoulseekStreamState(), cancelled = true))
    }

    @Test
    fun `live sessions are reused`() {
        for (status in listOf(
            SoulseekStreamStatus.QUEUED,
            SoulseekStreamStatus.CONNECTING,
            SoulseekStreamStatus.STREAMING,
            SoulseekStreamStatus.COMPLETED,
        )) {
            assertTrue(SoulseekStreamPolicy.isSessionReusable(SoulseekStreamState(status = status), cancelled = false))
        }
    }

    @Test
    fun `start cushion is at least 256KB`() {
        assertEquals(256L * 1024L, SoulseekStreamPolicy.startCushionBytes(30_000_000L, bitrateKbps = 0))
        assertEquals(256L * 1024L, SoulseekStreamPolicy.startCushionBytes(30_000_000L, bitrateKbps = 320))
    }

    @Test
    fun `start cushion covers three seconds at the reported bitrate`() {
        assertEquals(1_400L * 1000L / 8L * 3L, SoulseekStreamPolicy.startCushionBytes(200_000_000L, bitrateKbps = 1_400))
    }

    @Test
    fun `start cushion never exceeds the file`() {
        assertEquals(100_000L, SoulseekStreamPolicy.startCushionBytes(100_000L, bitrateKbps = 3_200))
    }

    @Test
    fun `alternates are the same file from other peers ordered by availability`() {
        val target = result("target")
        val queued = result("queued", queueLength = 5)
        val slowFree = result("slow-free", hasFreeSlot = true, uploadSpeed = 1_000)
        val fastFree = result("fast-free", hasFreeSlot = true, uploadSpeed = 9_000)
        val otherSize = result("other-size", sizeBytes = 31_000_000L)
        val otherName = result("other-name", displayName = "Artist - Other.flac")
        val all = listOf(target, queued, slowFree, otherSize, otherName, fastFree)

        val alternates = SoulseekStreamPolicy.alternateCandidates(all, target, limit = 3)

        assertEquals(listOf("fast-free", "slow-free", "queued"), alternates.map { it.id })
    }

    @Test
    fun `alternates respect the limit`() {
        val target = result("target")
        val all = listOf(target, result("a"), result("b"), result("c"))

        assertEquals(2, SoulseekStreamPolicy.alternateCandidates(all, target).size)
    }

    @Test
    fun `play candidates start with the tapped result`() {
        val target = result("target")
        val all = listOf(result("a"), target, result("b"))

        val candidates = SoulseekStreamPolicy.playCandidates(all, target)

        assertEquals(listOf("target", "a", "b"), candidates.map { it.id })
    }

    @Test
    fun `streamable formats exclude containers Media3 cannot parse over http`() {
        for (extension in listOf("mp3", "m4a", "flac", "ogg", "opus", "wav", "aac")) {
            assertTrue(extension in SoulseekStreamPolicy.STREAMABLE_EXTENSIONS, extension)
        }
        for (extension in listOf("dsf", "dff", "ape", "wv", "wma", "aiff", "aif")) {
            assertFalse(extension in SoulseekStreamPolicy.STREAMABLE_EXTENSIONS, extension)
        }
        assertEquals("audio/flac", SoulseekStreamPolicy.mimeTypeFor("FLAC"))
        assertEquals(null, SoulseekStreamPolicy.mimeTypeFor("dsf"))
    }
}
