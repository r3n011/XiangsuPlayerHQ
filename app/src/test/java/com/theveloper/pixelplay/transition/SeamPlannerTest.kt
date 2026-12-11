package com.theveloper.pixelplay.transition

import com.theveloper.pixelplay.data.service.transition.TimeRange
import com.theveloper.pixelplay.data.service.transition.TrackAnalysis
import com.theveloper.pixelplay.data.service.transition.TransitionPreferences
import com.theveloper.pixelplay.data.service.transition.TransitionSeamPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeamPlannerTest {

    private val durationMs = 200_000L

    private fun analysis(
        curveValue: Float = 0.6f,
        bpm: Double? = 120.0,
        silenceRanges: List<TimeRange> = emptyList(),
        lowEnergyRanges: List<TimeRange> = emptyList(),
        declineRanges: List<TimeRange> = emptyList(),
        vocalRanges: List<TimeRange> = emptyList(),
    ): TrackAnalysis {
        val frames = (durationMs / 20L).toInt()
        return TrackAnalysis(
            songId = "song-a",
            bpm = bpm,
            firstBeatMs = 0L,
            energyCurve = FloatArray(frames) { curveValue },
            silenceRanges = silenceRanges,
            lowEnergyRanges = lowEnergyRanges,
            declineRanges = declineRanges,
            vocalRanges = vocalRanges,
            isLocal = true,
        )
    }

    private fun next(bpm: Double = 120.0): TrackAnalysis = TrackAnalysis(
        songId = "song-b",
        bpm = bpm,
        firstBeatMs = 0L,
        energyCurve = FloatArray(100) { 0.6f },
        isLocal = true,
    )

    @Test
    fun tailSilence_usesSilenceAsSeam() {
        val plan = TransitionSeamPlanner.plan(
            current = analysis(silenceRanges = listOf(TimeRange(150_000L, 155_000L))),
            next = next(),
            currentPositionMs = 150_000L,
            durationMs = durationMs,
            preferences = TransitionPreferences(),
        )

        assertNotNull(plan)
        assertEquals("尾段留白", plan!!.reason)
        assertEquals(150_000L, plan.fadeStartMs)
        assertTrue(plan.fadeDurationMs > 0L)
    }

    @Test
    fun sustainedLowEnergy_usesLowEnergySeam() {
        val plan = TransitionSeamPlanner.plan(
            current = analysis(lowEnergyRanges = listOf(TimeRange(150_000L, 160_000L))),
            next = next(),
            currentPositionMs = 150_000L,
            durationMs = durationMs,
            preferences = TransitionPreferences(),
        )

        assertEquals("音频尾段", plan!!.reason)
        assertEquals(150_000L, plan.fadeStartMs)
    }

    @Test
    fun energyDecline_usesDeclineSeam() {
        val plan = TransitionSeamPlanner.plan(
            current = analysis(declineRanges = listOf(TimeRange(150_000L, 160_000L))),
            next = next(),
            currentPositionMs = 150_000L,
            durationMs = durationMs,
            preferences = TransitionPreferences(),
        )

        assertEquals("能量下降", plan!!.reason)
        assertEquals(150_000L, plan.fadeStartMs)
    }

    @Test
    fun noSeam_fallsBackToTail() {
        val plan = TransitionSeamPlanner.plan(
            current = analysis(),
            next = next(),
            currentPositionMs = 150_000L,
            durationMs = durationMs,
            preferences = TransitionPreferences(),
        )

        assertEquals("尾奏", plan!!.reason)
        assertTrue(plan.fadeStartMs < durationMs)
        assertTrue(plan.fadeDurationMs >= 8_000L)
    }

    @Test
    fun attackHoldout_rejectsDeclineSeam() {
        val base = analysis(declineRanges = listOf(TimeRange(150_000L, 160_000L)))
        val frames = base.energyCurve.size
        val curve = FloatArray(frames) { 0.2f }
        val onsetFrame = (149_800L / 20L).toInt()
        for (index in onsetFrame until frames) curve[index] = 0.9f
        val plan = TransitionSeamPlanner.plan(
            current = base.copy(energyCurve = curve),
            next = next(),
            currentPositionMs = 150_000L,
            durationMs = durationMs,
            preferences = TransitionPreferences(),
        )

        assertNotEquals("能量下降", plan!!.reason)
    }

    @Test
    fun vocalPhrase_rejectsDeclineSeam() {
        val plan = TransitionSeamPlanner.plan(
            current = analysis(
                declineRanges = listOf(TimeRange(150_000L, 160_000L)),
                vocalRanges = listOf(TimeRange(149_000L, 152_000L)),
            ),
            next = next(),
            currentPositionMs = 150_000L,
            durationMs = durationMs,
            preferences = TransitionPreferences(),
        )

        assertNotEquals("能量下降", plan!!.reason)
    }

    @Test
    fun fixedDuration_usesConfiguredOverlap() {
        val plan = TransitionSeamPlanner.plan(
            current = analysis(),
            next = next(),
            currentPositionMs = 0L,
            durationMs = durationMs,
            preferences = TransitionPreferences(
                mode = TransitionPreferences.MODE_FIXED,
                durationSeconds = 8f,
            ),
        )

        assertEquals("按时长", plan!!.reason)
        assertEquals(192_000L, plan.fadeStartMs)
        assertEquals(8_000L, plan.fadeDurationMs)
    }

    @Test
    fun missingAnalysis_degradesToShortOverlap() {
        val plan = TransitionSeamPlanner.plan(
            current = null,
            next = null,
            currentPositionMs = 150_000L,
            durationMs = durationMs,
            preferences = TransitionPreferences(),
        )

        assertNotNull(plan)
        assertEquals("无分析", plan!!.reason)
        assertTrue(plan.fadeDurationMs <= 8_000L)
    }

    @Test
    fun modeOff_returnsNull() {
        val plan = TransitionSeamPlanner.plan(
            current = analysis(),
            next = next(),
            currentPositionMs = 150_000L,
            durationMs = durationMs,
            preferences = TransitionPreferences(mode = TransitionPreferences.MODE_OFF),
        )

        assertNull(plan)
    }
}
