package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricSpringTest {
    @Test
    fun tapSpacingBudgetsCoverThePeakSpeedAndReboundOfTheActualSprings() {
        val tap = LyricSpring(1f, 0f, 0L, LyricSpring.tap)
        val exit = LyricSpring(1f, 0f, 0L, LyricSpring.forwardExit)
        var fastest = 0f
        var rebound = 0f
        for (ms in 0L..1_500L) {
            val row = tap.sample(ms)
            fastest = maxOf(fastest, -row.velocity)
            rebound = maxOf(rebound, exit.sample(ms).offset - row.offset)
        }
        assertEquals(fastest / 1000.0, LyricSpring.tapPeakPerMs, 1e-6)
        assertTrue(rebound > .02f && rebound <= LyricSpring.MAX_TAP_REBOUND)
        assertTrue(exit.sample(200L).offset < tap.sample(200L).offset)
    }

    @Test
    fun naturalSpringsMatchTheReferenceDurationAndBounceAt200Ms() {
        fun check(duration: Double, damping: Double, expectedY: Float, expectedVelocity: Float) {
            val spring = LyricSpring.position(duration, damping)
            val motion = LyricSpring(100f, 0f, 0L, spring).sample(200L)
            assertEquals(expectedY, motion.offset, .0001f)
            assertEquals(expectedVelocity, motion.velocity, .0001f)
            assertTrue(spring.rowIntervalMs <= 50.0)
        }
        check(1.0, 1.0, 32.036064f, -315.66326f)
        check(.82, 1.19, 27.491014f, -266.58221f)
        check(.925, 1.1325, 32.128008f, -287.1999f)
        check(1.2, 1.0, 43.52443f, -310.20798f)
        assertEquals(49.2, LyricSpring.position(.82, 1.19).rowIntervalMs, 1e-9)
    }

    @Test
    fun rebuildVerticalPositionsMatchMusicPlusSpringSamples() {
        // MusicPlus constructs each new group at two window heights. These samples
        // come from the vendored Spring with Seek parameters and target y = 100.
        val spring = LyricSpring(1_900f, 0f, 0L, LyricSpring.seek)
        val expected = mapOf(0L to 2_000f, 32L to 1918.6062f, 128L to 1237.6595f,
            240L to 538.3098f, 480L to 93.8783f, 720L to 91.5715f)
        for ((time, y) in expected) assertEquals(y, 100f + spring.sample(time).offset, .001f)
    }

    @Test
    fun retargetingPreservesMeasuredScreenPositionAndVelocity() {
        val firstTarget = 150f
        val moving = LyricSpring(300f, 0f, 0L, LyricSpring.position())
        val before = moving.sample(100L)
        val nextTarget = 80f
        val retargeted = LyricSpring(firstTarget + before.offset - nextTarget, before.velocity,
            100L, LyricSpring.position(.82, 1.19))
        val after = retargeted.sample(100L)

        assertEquals(firstTarget + before.offset, nextTarget + after.offset, .001f)
        assertEquals(before.velocity, after.velocity, .001f)
        assertTrue(retargeted.sample(2_000L).settled)
    }

    @Test
    fun aStationaryLineWaitsForItsStagger() {
        val delayed = LyricSpring(80f, 0f, 50L, LyricSpring.position(.86, 1.15))
        assertEquals(80f, delayed.sample(49L).offset, .001f)
        assertEquals(0f, delayed.sample(50L).velocity, .001f)
        assertTrue(delayed.sample(100L).offset < 80f)
    }

    @Test
    fun relayoutUsesTheSampledPoseNotTheSpringStart() {
        val spring = LyricSpring(80f, 0f, 0L, LyricSpring.position(.82, 1.19))
        val oldBase = 240f
        val newBase = 175f
        val before = spring.sample(133L)
        val after = spring.rebase(oldBase - newBase, 133L).sample(133L)
        assertEquals(oldBase + before.offset, newBase + after.offset, .001f)
        assertEquals(before.velocity, after.velocity, .001f)
    }

    @Test
    fun aQueuedStaggerContinuesTheOldMotionAndRetargetsAtTheActualSwitch() {
        val normal = LyricSpring.position()
        val spring = LyricSpring(70f, 0f, 0L, normal)
        val shift = 80f
        val queued = DeferredLyricSpring(spring, shift, 200L, normal)
        for (frame in listOf(150L, 183L, 199L, 200L)) {
            assertEquals(spring.sample(frame).offset + shift, queued.sample(frame).offset, .001f)
            assertEquals(spring.sample(frame).velocity, queued.sample(frame).velocity, .001f)
        }
        assertTrue(queued.sample(2_000L).settled)
        val waitsWhileAtZero = DeferredLyricSpring(LyricSpring(0f, 0f, 0L, normal), 0f, 230L, normal)
        assertFalse(waitsWhileAtZero.sample(229L).settled)
        assertTrue(waitsWhileAtZero.sample(230L).settled)
    }

    @Test
    fun seekSpringIsSlowerThanNormalLineChanges() {
        val regular = LyricSpring(100f, 0f, 0L, LyricSpring.position(.86, 1.15))
        val seeking = LyricSpring(100f, 0f, 0L, LyricSpring.seek)
        assertTrue(seeking.sample(150L).offset > regular.sample(150L).offset)
        assertTrue(seeking.sample(3_000L).settled)
    }
}
