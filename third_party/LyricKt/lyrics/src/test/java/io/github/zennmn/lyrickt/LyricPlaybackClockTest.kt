package io.github.zennmn.lyrickt

import kotlin.math.abs
import kotlin.math.roundToLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricPlaybackClockTest {
    @Test
    fun appleSamplesAdjustRateInsteadOfReanchoringEverySample() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = true)
        val dispatched = clock.position(250L, Long.MIN_VALUE)
        assertEquals(10_250L, dispatched)

        clock.sync(10_130L, true, 250L, discontinuity = false, followOutput = true)
        assertEquals(dispatched, clock.position(250L, dispatched))
        assertEquals(10_356L, clock.position(371L, dispatched))
    }

    @Test
    fun aConfirmedLargeBackwardSampleIsAdoptedAfterItsWindow() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = true)
        val dispatched = clock.position(250L, Long.MIN_VALUE)
        assertEquals(10_250L, dispatched)

        clock.sync(10_130L, true, 250L, discontinuity = false, followOutput = true)
        val before = clock.position(371L, dispatched)
        assertEquals(10_356L, before)

        clock.sync(9_900L, true, 400L, discontinuity = false, followOutput = true)
        assertEquals(10_382L, clock.position(400L, before))

        clock.sync(9_900L, true, 550L, discontinuity = false, followOutput = true)
        assertEquals(9_900L, clock.position(550L, before))
    }

    @Test
    fun aConfirmedBackwardCorrectionSurvivesAShrinkingFrameDistance() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = true)
        val dispatched = clock.position(250L, Long.MIN_VALUE)
        clock.sync(10_130L, true, 250L, discontinuity = false, followOutput = true)
        val before = clock.position(371L, dispatched)
        clock.sync(9_900L, true, 400L, discontinuity = false, followOutput = true)
        clock.position(400L, before)
        clock.sync(9_900L, true, 550L, discontinuity = false, followOutput = true)

        // The old 120 ms guard would suppress this correction after the projection
        // advanced into the guard window. A confirmed correction must be visible.
        assertEquals(9_910L, clock.position(560L, 10_030L))
    }

    @Test
    fun unavailableZeroSamplesDoNotConfirmABackwardCorrection() {
        val clock = LyricPlaybackClock()
        clock.sync(20_000L, true, 0L, discontinuity = true, followOutput = true)
        assertEquals(20_000L, clock.position(0L, Long.MIN_VALUE))

        assertFalse(clock.sync(0L, true, 20L, discontinuity = false, followOutput = true))
        assertFalse(clock.sync(0L, true, 220L, discontinuity = false, followOutput = true))
        assertEquals(20_220L, clock.position(220L, 20_000L))

        assertFalse(clock.sync(240L, true, 240L, discontinuity = false, followOutput = true))
        assertTrue(clock.sync(390L, true, 390L, discontinuity = false, followOutput = true))
        assertEquals(390L, clock.position(390L, 20_220L))
    }

    @Test
    fun aLaggingAppleSampleDoesNotRewindTheContinuousClock() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = true)
        val dispatched = clock.position(250L, Long.MIN_VALUE)
        assertEquals(10_250L, dispatched)

        clock.sync(10_100L, true, 300L, discontinuity = false, followOutput = true)
        val atThreeHundred = clock.position(300L, dispatched)
        assertEquals(10_300L, atThreeHundred)

        clock.sync(10_230L, true, 400L, discontinuity = false, followOutput = true)
        val atFourHundred = clock.position(400L, atThreeHundred)
        assertEquals(10_388L, atFourHundred)
        assertEquals(10_476L, clock.position(500L, atFourHundred))
    }

    @Test
    fun jitteryAppleSamplesKeepSixtyFrameCadence() {
        val clock = LyricPlaybackClock()
        clock.sync(60_000L, true, 0L, discontinuity = true, followOutput = true)
        var last = clock.position(0L, Long.MIN_VALUE)
        var sampleAt = 100L
        var minimumDelta = Long.MAX_VALUE
        var maximumDelta = Long.MIN_VALUE
        val jitter = longArrayOf(0L, -11L, 8L, -7L, 5L, -9L, 2L, 9L, -3L, 4L)

        for (frame in 1..180) {
            val now = frameTime(frame)
            if (now >= sampleAt) {
                val offset = jitter[((sampleAt / 100L) % jitter.size).toInt()]
                clock.sync(60_000L + sampleAt + offset, true, sampleAt, discontinuity = false, followOutput = true)
                sampleAt += 100L
            }
            val value = clock.position(now, last)
            val delta = value - last
            assertTrue("frame $frame advanced by $delta ms", delta in 12L..24L)
            minimumDelta = minOf(minimumDelta, delta)
            maximumDelta = maxOf(maximumDelta, delta)
            last = value
        }

        assertTrue("frame cadence spread ${maximumDelta - minimumDelta} ms",
            maximumDelta - minimumDelta <= 8L)
        assertTrue("final drift ${abs(last - 63_000L)} ms", abs(last - 63_000L) <= 40L)
    }

    @Test
    fun duplicateAppleSamplesDuringADecoderStallDoNotRewindTheClock() {
        val clock = LyricPlaybackClock()
        clock.sync(61_000L, true, 0L, discontinuity = true, followOutput = true)
        var last = clock.position(0L, Long.MIN_VALUE)
        var sampleAt = 100L

        for (frame in 1..72) {
            val now = frameTime(frame)
            if (now >= sampleAt) {
                val position = if (sampleAt <= 500L) 61_000L else 61_000L + (sampleAt - 500L)
                clock.sync(position, true, sampleAt, discontinuity = false, followOutput = true)
                sampleAt += 100L
            }
            val value = clock.position(now, last)
            val delta = value - last
            assertTrue("stall frame $frame advanced by $delta ms", delta in 10L..24L)
            last = value
        }

        assertTrue("clock should keep advancing through the stall", last > 61_500L)
    }

    @Test
    fun aNewerPausedSampleMovesTheFrozenClockForward() {
        val clock = LyricPlaybackClock()
        clock.sync(5_000L, true, 0L, discontinuity = true, followOutput = true)
        assertEquals(5_100L, clock.position(100L, Long.MIN_VALUE))
        clock.sync(5_100L, false, 100L, discontinuity = false, followOutput = true)
        assertEquals(5_100L, clock.position(600L, 5_100L))

        clock.sync(5_300L, false, 600L, discontinuity = false, followOutput = true)
        assertEquals(5_300L, clock.position(600L, 5_100L))
        assertEquals(5_300L, clock.position(700L, 5_300L))
    }

    @Test
    fun aForwardHostJumpStillReanchorsImmediately() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = true)
        assertEquals(10_250L, clock.position(250L, Long.MIN_VALUE))
        clock.sync(11_000L, true, 300L, discontinuity = false, followOutput = true)
        assertEquals(11_000L, clock.position(300L, 10_250L))
    }

    @Test
    fun aSmallAppleSeekStillReanchorsImmediately() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = true)
        clock.sync(10_130L, true, 250L, discontinuity = true, followOutput = true)
        assertEquals(10_130L, clock.position(250L, Long.MIN_VALUE))
    }

    @Test
    fun otherSourcesKeepTheirExistingThirtyMillisecondReanchor() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = false)
        val dispatched = clock.position(250L, Long.MIN_VALUE)
        assertEquals(10_250L, dispatched)

        clock.sync(10_180L, true, 250L, discontinuity = false, followOutput = false)
        assertEquals(dispatched, clock.position(250L, dispatched))
        assertEquals(10_280L, clock.position(350L, dispatched))
    }

    @Test
    fun onlyNonAppleSamplesKeepTheThirtyMillisecondDeadband() {
        for (followOutput in listOf(false, true)) {
            val clock = LyricPlaybackClock()
            clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = followOutput)
            clock.sync(10_230L, true, 250L, discontinuity = false, followOutput = followOutput)
            assertEquals(10_250L, clock.position(250L, Long.MIN_VALUE))
            assertEquals(
                if (followOutput) 10_346L else 10_350L,
                clock.position(350L, 10_250L),
            )
        }
    }

    @Test
    fun pauseFreezesAndResumeReanchorsToTheLatestSourceSample() {
        for (followOutput in listOf(false, true)) {
            val clock = LyricPlaybackClock()
            clock.sync(5_000L, true, 0L, discontinuity = true, followOutput = followOutput)
            assertEquals(5_100L, clock.position(100L, Long.MIN_VALUE))
            clock.sync(5_100L, false, 100L, discontinuity = false, followOutput = followOutput)
            assertEquals(5_100L, clock.position(600L, 5_100L))
            clock.sync(5_250L, true, 600L, discontinuity = false, followOutput = followOutput)
            assertEquals(5_350L, clock.position(700L, 5_100L))
        }
    }

    @Test
    fun explicitSeekAdoptsItsTargetWithTheViewsClearedDispatchAnchor() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = false)
        assertEquals(10_250L, clock.position(250L, Long.MIN_VALUE))
        clock.sync(1_000L, true, 250L, discontinuity = true, followOutput = false)
        assertEquals(1_000L, clock.position(250L, Long.MIN_VALUE))
        assertEquals(1_100L, clock.position(350L, 1_000L))
    }

    @Test
    fun pausingFreezesOnTheLastVisibleFrameEvenIfTheSampleRanBehind() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = false)
        val rendered = clock.position(250L, Long.MIN_VALUE)
        clock.sync(10_240L, false, 250L, discontinuity = false, followOutput = false)
        assertEquals(rendered, clock.position(1_000L, rendered))
    }

    @Test
    fun aTransientBufferingSampleDoesNotRewindTheVisibleClock() {
        val clock = LyricPlaybackClock()
        clock.sync(10_000L, true, 0L, discontinuity = true, followOutput = true)
        val rendered = clock.position(250L, Long.MIN_VALUE)
        assertEquals(10_250L, rendered)

        clock.sync(10_130L, false, 300L, discontinuity = false, followOutput = true)
        assertEquals(rendered, clock.position(300L, rendered))

        clock.sync(10_150L, true, 400L, discontinuity = false, followOutput = true)
        assertEquals(rendered, clock.position(400L, rendered))
        assertEquals(10_350L, clock.position(500L, rendered))
    }

    @Test
    fun replacingTheSongDoesNotReuseThePreviousClock() {
        val clock = LyricPlaybackClock()
        clock.sync(100_000L, true, 0L, discontinuity = true, followOutput = true)
        clock.reset()
        assertEquals(0L, clock.position(500L, Long.MIN_VALUE))
        clock.sync(2_000L, false, 500L, discontinuity = false, followOutput = false)
        assertEquals(2_000L, clock.position(1_000L, Long.MIN_VALUE))
    }

    private fun frameTime(index: Int): Long = (index * 1_000.0 / 60.0).roundToLong()
}

