package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LyricVoiceAlignmentTest {
    @Test
    fun theSameSingerKeepsTheSameSideAcrossScriptsAndTimingModes() {
        val lines = listOf(
            LyricLine(1000, 2000, LyricVoice("אחת", agent = "lead")),
            LyricLine(1020, 2200, LyricVoice("a second voice"), agent = "second"),
            LyricLine(2300, 3000, LyricVoice("now in English", agent = "lead")),
        )
        for (timing in listOf("Line", "Word")) {
            val rendered = alignLyricVoices(LyricSong(timing = timing, lines = lines))
            assertEquals(listOf(false, true, false), rendered.map { it.duetRightAligned })
            assertEquals(lines.map { it.main }, rendered.map { it.main })
        }
    }

    @Test
    fun ensembleFallbackPreservesExistingLayout() {
        val lines = listOf("a", "b", "c").mapIndexed { i, singer ->
            LyricLine(i * 1000L, i * 1000L + 900L, LyricVoice(singer), agent = singer)
        }
        assertSame(lines, alignLyricVoices(LyricSong(timing = "Word", lines = lines)))
    }
}
