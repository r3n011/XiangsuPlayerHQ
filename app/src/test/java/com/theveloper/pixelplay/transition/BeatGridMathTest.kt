package com.theveloper.pixelplay.transition

import com.theveloper.pixelplay.data.service.transition.BeatGridMath
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BeatGridMathTest {

    @Test
    fun synthetic120Bpm_detectsAround120() {
        val framesPerSecond = 100.0
        val frameCount = (20.0 * framesPerSecond).toInt()
        val envelope = FloatArray(frameCount)
        val beatFrames = (framesPerSecond * 0.5).toInt()
        var frame = 0
        while (frame < frameCount) {
            envelope[frame] = 1f
            for (offset in 1..4) {
                val index = frame + offset
                if (index < frameCount) envelope[index] = (1f - offset * 0.16f).coerceAtLeast(0f)
            }
            frame += beatFrames
        }

        val grid = BeatGridMath.analyzeEnvelope(envelope, framesPerSecond)

        assertNotNull(grid.bpm)
        val bpm = grid.bpm!!
        assertTrue("bpm=$bpm", abs(bpm - 120.0) <= 2.0)
        assertNotNull(grid.firstBeatMs)
        assertTrue(grid.beatIntervalMs > 0.0)
        assertTrue(grid.barMs > grid.beatIntervalMs)
    }

    @Test
    fun silence_returnsNullGrid() {
        val grid = BeatGridMath.analyzeEnvelope(FloatArray(2_000), 100.0)

        assertNull(grid.bpm)
        assertNull(grid.firstBeatMs)
    }

    @Test
    fun tooShortEnvelope_returnsNullGrid() {
        val grid = BeatGridMath.analyzeEnvelope(FloatArray(20) { 1f }, 100.0)

        assertNull(grid.bpm)
    }
}
