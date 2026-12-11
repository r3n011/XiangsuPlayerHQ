package com.theveloper.pixelplay.transition

import com.theveloper.pixelplay.data.service.transition.TransitionMixMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class TransitionMixMathTest {

    @Test
    fun smoothstep_hitsBothBounds() {
        assertEquals(0f, TransitionMixMath.smoothstep(0f), 0.0001f)
        assertEquals(1f, TransitionMixMath.smoothstep(1f), 0.0001f)
        assertEquals(0.5f, TransitionMixMath.smoothstep(0.5f), 0.0001f)
        // 越界输入被钳位
        assertEquals(0f, TransitionMixMath.smoothstep(-1f), 0.0001f)
        assertEquals(1f, TransitionMixMath.smoothstep(2f), 0.0001f)
    }

    @Test
    fun equalPower_holdsConstantPowerAtMidpoint() {
        assertEquals(1f, TransitionMixMath.equalPowerOut(0f), 0.0001f)
        assertEquals(0f, TransitionMixMath.equalPowerOut(1f), 0.0001f)
        assertEquals(0f, TransitionMixMath.equalPowerIn(0f), 0.0001f)
        assertEquals(1f, TransitionMixMath.equalPowerIn(1f), 0.0001f)

        val out = TransitionMixMath.equalPowerOut(0.5f)
        val incoming = TransitionMixMath.equalPowerIn(0.5f)
        val halfPower = sqrt(0.5f)
        assertEquals(halfPower, out, 0.0005f)
        assertEquals(halfPower, incoming, 0.0005f)
        // 等功率：两路平方和恒为 1
        assertEquals(1f, out * out + incoming * incoming, 0.0005f)
    }

    @Test
    fun equalPower_isMonotonic() {
        var previousOut = 1f
        var previousIn = 0f
        for (step in 1..100) {
            val progress = step / 100f
            val out = TransitionMixMath.equalPowerOut(progress)
            val incoming = TransitionMixMath.equalPowerIn(progress)
            assertTrue("out should not increase", out <= previousOut + 0.0001f)
            assertTrue("in should not decrease", incoming >= previousIn - 0.0001f)
            previousOut = out
            previousIn = incoming
        }
    }

    @Test
    fun limitPair_capsToMinusOneDbfs() {
        val (out, incoming) = TransitionMixMath.limitPair(1f, 1f)
        assertEquals(TransitionMixMath.LIMIT_SUM, out + incoming, 0.0005f)
        assertTrue(out in 0f..1f)
        assertTrue(incoming in 0f..1f)

        // 未超过上限时原样返回
        val (smallOut, smallIn) = TransitionMixMath.limitPair(0.3f, 0.4f)
        assertEquals(0.3f, smallOut, 0.0001f)
        assertEquals(0.4f, smallIn, 0.0001f)
    }

    @Test
    fun loudnessGain_clampsWithinThreeDb() {
        assertEquals(1f, TransitionMixMath.loudnessGain(0.5, 0.5), 0.0005f)
        val boost = TransitionMixMath.loudnessGain(1.0, 0.01)
        val cut = TransitionMixMath.loudnessGain(0.01, 1.0)
        assertEquals(TransitionMixMath.dBToGain(3f), boost, 0.0005f)
        assertEquals(TransitionMixMath.dBToGain(-3f), cut, 0.0005f)
        // 无分析数据时退化为 0dB
        assertEquals(1f, TransitionMixMath.loudnessGain(0.0, 0.0), 0.0001f)
    }

    @Test
    fun bandProgress_respectsWindows() {
        assertEquals(0f, TransitionMixMath.bandProgress(0.05f, 0.10f, 0.85f), 0.0001f)
        assertEquals(1f, TransitionMixMath.bandProgress(0.90f, 0.10f, 0.85f), 0.0001f)
        val mid = TransitionMixMath.bandProgress(0.475f, 0.10f, 0.85f)
        assertEquals(0.5f, mid, 0.01f)
    }
}
