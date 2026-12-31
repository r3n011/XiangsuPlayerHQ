package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricSweepMathTest {
    private val body = LyricSweepBand(0f, 0f, 20f, 1f)

    @Test
    fun samplesTheSamePositionsAsTheAmllWebMaskAcrossTwoWordsAndAGap() {
        val track = track(word(1000L, 2000L, 40f), word(2200L, 3000L, 60f))
        // AMLL starts at -1.5F, adds 1.5F over the first word and 0.5F over the last.
        val expected = mapOf(1000L to -30f, 1500L to 5f, 1999L to 39.93f, 2000L to 40f,
            2199L to 40f, 2200L to 40f, 2600L to 75f, 3000L to 110f)
        for ((time, center) in expected) {
            assertEquals("at ${time}ms", center, body.center(track.sample(time)), .001f)
        }
        val nextWord = LyricSweepBand(0f, 40f, 20f, 1f)
        val handoff = track.sample(2000L)
        assertEquals(40f, body.center(handoff), .001f)
        assertEquals(0f, nextWord.center(handoff), .001f)
        assertEquals(body.halfFeather, nextWord.halfFeather, .001f)
    }

    @Test
    fun onlyStartedOverlappingSyllablesLeaveInkToFinishAtTheAuthoredEnd() {
        val track = track(word(1_000L, 1_800L, 40f), word(1_500L, 2_000L, 60f))
        assertEquals(0L, track.remainingAfter(999L))
        assertEquals(300L, track.remainingAfter(2_000L))
        assertEquals(0L, track.remainingAfter(2_300L))
        assertEquals(100f, track.sample(2_300L).distance, .001f)
    }

    @Test
    fun shortPausesPredictOneContinuousBoundedMaskAndStayOnTheWordClock() {
        for (gap in listOf(0L, 30L, 31L, 80L, 180L, 300L, 301L, 900L)) {
            val next = 1_500L + gap
            val words = listOf(word(1_000, 1_500, 40f), word(next, next + 400, 120f))
            val track = checkNotNull(LyricSweepTrack.compile(words, feather = 20f))
            val reading = track(word(1_000, 1_500, 12f), word(next, next + 400, 35f))
            val enabled = gap in 31L..300L
            var prior = 40f
            for (ms in 1_500L..next + 400) {
                val sample = track.sample(ms, anticipate = true)
                val center = body.center(sample)
                val ahead = center - body.center(track.sample(ms))
                assertTrue("gap=$gap at $ms delta=$ahead", ahead in -.0001f..5.0001f)
                assertTrue(center >= prior && center - prior < .4f)
                if (!enabled) assertEquals(track.sample(ms), sample)
                val projected = reading.sample(ms, follow = sample)
                assertEquals((sample.distance - 40f) / 120, (projected.distance - 12f) / 35, .0001f)
                prior = center
            }
            assertEquals(enabled, track.sample(next, anticipate = true).distance > 40f)
            assertEquals(track.sample(next + 400), track.sample(next + 400, anticipate = true))
            assertEquals(next.toDouble(), track.firstTimeAt(40f, 20f)!!, .001)
        }
    }

    @Test
    fun predictedSweepLeavesRubyGapsAndMissingSyllablesAlone() {
        val ruby = LyricSweepTrack.Word(1_000, 2_000, listOf(60f), listOf(
            LyricSweepTrack.Segment(1_000, 1_400, 20f), LyricSweepTrack.Segment(1_500, 2_000, 40f)))
        val words = listOf(ruby, word(2_000, 2_100), word(2_200, 2_800, 60f))
        val track = checkNotNull(LyricSweepTrack.compile(words, feather = 20f))
        for (ms in 950L..2_800L) assertEquals(track.sample(ms), track.sample(ms, anticipate = true))
    }

    @Test
    fun preservesOneFeatherAcrossWrappedRowsAndTheDocumentedHandoff() {
        // Start/end of the wrap handoff when short text follows a wrapped span.
        val track = track(word(41_493L, 44_457L, 160f), word(44_457L, 44_700L, 32f))
        val upper = LyricSweepBand(18f, 0f, 24f, 1f)
        val lower = LyricSweepBand(4f, 120f, 24f, 1f)
        val next = LyricSweepBand(8f, 160f, 24f, 1f)
        for (time in listOf(43_900L, 44_456L, 44_457L, 44_458L)) {
            val sample = track.sample(time)
            assertEquals(120f, upper.center(sample) - 18f - (lower.center(sample) - 4f), .001f)
            assertEquals(40f, lower.center(sample) - 4f - (next.center(sample) - 8f), .001f)
        }
        val before = track.sample(44_456L)
        val onBoundary = track.sample(44_457L)
        val after = track.sample(44_458L)
        assertTrue(lower.center(before) < lower.center(onBoundary))
        assertTrue(lower.center(onBoundary) < lower.center(after))
        assertEquals(44f, lower.center(onBoundary), .001f)
        assertTrue(lower.center(after) < 44f + lower.halfFeather)
    }

    @Test
    fun differentWidthsReachTheirOwnEdgesContinuouslyAtTheSameMediaTime() {
        val mainTrack = track(word(1000L, 2000L, 20f), word(2000L, 3000L, 40f))
        val readingTrack = track(word(1000L, 2000L, 60f), word(2000L, 3000L, 80f))
        val main = LyricSweepBand(30f, 20f, 20f, 1f)
        val reading = LyricSweepBand(0f, 60f, 12f, 1f)
        assertEquals(0f, reading.center(readingTrack.sample(2000L)), .001f)
        val previous = reading.center(readingTrack.sample(2999L))
        val end = reading.center(readingTrack.sample(3000L))
        assertEquals(80f, end - reading.halfFeather, .001f)
        assertTrue(end - previous in 0f..0.11f)
        assertEquals(end, reading.center(readingTrack.sample(3050L)), .001f)
        assertEquals(30f, main.center(mainTrack.sample(2000L)), .001f)
        assertEquals(70f, main.center(mainTrack.sample(3000L)) - main.halfFeather, .001f)
    }

    @Test
    fun missingReadingKeepsTheOverlappingWordClockWithoutMovingItsSweep() {
        val lead = word(1000L, 1500L, 20f)
        val end = word(1600L, 1900L, 40f)
        val main = track(lead, word(1300L, 1700L, 30f), end)
        val reading = track(lead, word(1300L, 1700L), end)
        for (time in listOf(1500L, 1700L, 1899L, 1900L)) {
            assertEquals(20f, reading.sample(time).distance, .001f)
        }
        assertEquals(50f, main.sample(1900L).distance, .001f)
        assertEquals(40f, reading.sample(2050L).distance, .001f)
        assertEquals(70f, main.sample(2050L).distance, .001f)
    }

    @Test
    fun usesEqualCharacterTimesWithUnequalAdvancesAndStartsLiftAtTheFeatherCenter() {
        val track = track(word(1000L, 2000L, 20f, 40f))
        val band = LyricSweepBand(80f, 0f, 20f, 1f)
        assertEquals(50f, band.center(track.sample(1000L)), .001f)
        assertEquals(100f, band.center(track.sample(1500L)), .001f)
        assertEquals(140f, band.center(track.sample(2000L)) - band.halfFeather, .001f)
        assertEquals(1300.0, requireNotNull(track.firstTimeAt(0f, 20f)), .001)
        assertEquals(1500.0, requireNotNull(track.firstTimeAt(20f, 20f)), .001)
        assertEquals(1900.0, requireNotNull(track.firstTimeAt(60f, 20f)), .001)
    }

    @Test
    fun firstTimeAtSeamAcrossSilentGapReturnsNextWordStartAndPreservesEndpoints() {
        val gapped = track(word(1000L, 2000L, 40f), word(5000L, 5600L, 60f))
        assertEquals(1000.0 + 1000.0 * (30f / 70f), requireNotNull(gapped.firstTimeAt(0f, 20f)), .001)
        assertEquals(5000.0, requireNotNull(gapped.firstTimeAt(40f, 20f)), .001)
        assertEquals(5600.0, requireNotNull(gapped.firstTimeAt(110f, 20f)), .001)
        assertEquals(null, gapped.firstTimeAt(110.1f, 20f))

        val contiguous = track(word(1000L, 2000L, 40f), word(2000L, 3000L, 60f))
        assertEquals(2000.0, requireNotNull(contiguous.firstTimeAt(40f, 20f)), .001)
    }

    @Test
    fun simultaneousOrZeroLengthSpansNeverReverseOrJumpTheCursor() {
        val track = track(word(1000L, 1500L, 30f), word(1200L, 1400L, 40f), word(1400L, 1400L, 5f))
        for (time in 950L..1800L) {
            val before = body.center(track.sample(time))
            val after = body.center(track.sample(time + 1L))
            assertTrue("at ${time}ms", after - before in 0f..0.3f)
        }
        assertEquals(85f, body.center(track.sample(1700L)), .001f)
    }

    @Test
    fun rubySlicesKeepTheirOwnProgressAndHoldThroughGaps() {
        val ruby = LyricSweepTrack.Word(
            1000L, 2000L, listOf(60f),
            listOf(LyricSweepTrack.Segment(1100L, 1300L, 20f), LyricSweepTrack.Segment(1500L, 1800L, 40f)),
        )
        val sweep = track(ruby, word(2100L, 2500L, 30f))
        val expected = mapOf(1050L to -30f, 1200L to -5f, 1400L to 20f,
            1650L to 40f, 1900L to 60f, 2100L to 60f, 2300L to 80f, 2500L to 100f)
        for ((time, center) in expected) {
            assertEquals("at $time ms", center, body.center(sweep.sample(time)), .001f)
        }
        assertEquals(1650.0, requireNotNull(sweep.firstTimeAt(40f, 20f)), .001)

        val rubyAtLineEnd = track(ruby)
        assertEquals(70f, body.center(rubyAtLineEnd.sample(1800L)), .001f)
        assertEquals(70f, body.center(rubyAtLineEnd.sample(2000L)), .001f)
    }

    @Test
    fun overlappingRubySlicesAdvanceInOrderAndInstantSlicesStayWithinTheWord() {
        val ruby = LyricSweepTrack.Word(
            1000L, 1700L, listOf(50f),
            listOf(
                LyricSweepTrack.Segment(1000L, 1300L, 20f),
                LyricSweepTrack.Segment(1200L, 1500L, 25f),
                LyricSweepTrack.Segment(1500L, 1500L, 5f),
            ),
        )
        val sweep = track(ruby, word(1700L, 2000L, 30f))
        assertEquals(20f, body.center(sweep.sample(1300L)), .001f)
        assertEquals(35f, body.center(sweep.sample(1450L)), .001f)
        assertEquals(50f, body.center(sweep.sample(1600L)), .001f)
        assertEquals(50f, body.center(sweep.sample(1800L)), .001f)
    }

    @Test
    fun crossfadesTheUnmaskedRestingInkAndTheAmllMask() {
        fun alphas(emphasis: Float, backing: Boolean = false): Pair<Int, Int> =
            LyricSweepPalette(emphasis, backing).let { it.dark to it.bright }
        assertEquals(51 to 51, alphas(0f))
        assertEquals(51 to 153, alphas(.5f))
        assertEquals(51 to 255, alphas(1f))
        assertEquals(20 to 20, alphas(0f, backing = true))
        assertEquals(20 to 102, alphas(1f, backing = true))
        val solid = LyricSweepPalette(.5f, backing = false, solid = true)
        assertEquals(255 to 255, solid.dark to solid.bright)
    }

    @Test
    fun wordBrightnessDoesNotChangeTheHaloOrRestingInk() {
        for (backing in listOf(false, true)) {
            for (step in 0..100) {
                val mask = step / 100f
                val dim = LyricSweepPalette(mask, backing, focus = .3f, highlight = 0f)
                val lit = LyricSweepPalette(mask, backing, focus = .3f, highlight = 1f)
                assertEquals(dim.dark, lit.dark)
                assertEquals(dim.rowBright, lit.rowBright)
                assertEquals(dim.maskBright, lit.maskBright)
                assertEquals(dim.maskDark, lit.maskDark)
                assertEquals(dim.dark, dim.bright)
                assertEquals(if (backing) 102 else 255, lit.bright)
                assertTrue(lit.needsSweep)
            }
            val entrance = listOf(.95f, .97f, .99f, .995f, 1f).map { ink ->
                LyricSweepPalette(ink, backing, focus = .1f, highlight = 1f).maskBright
            }
            assertTrue("halo mask dropped while focus lagged: $entrance", entrance == entrance.sorted())
            assertEquals(if (backing) 102 else 255, entrance.last())
        }
        val pending = LyricSweepPalette(0f, backing = false, focus = 0f, highlight = 1f)
        assertEquals(0, pending.maskBright)
        assertEquals(51, pending.rowBright)
        val settled = LyricSweepPalette(1f, backing = false)
        assertTrue(settled.sharedMask)
    }

    private fun word(begin: Long, end: Long, vararg widths: Float) =
        LyricSweepTrack.Word(begin, end, widths.toList())

    private fun track(vararg words: LyricSweepTrack.Word): LyricSweepTrack =
        requireNotNull(LyricSweepTrack.compile(words.toList()))
}
