package com.theveloper.pixelplay.data.service.transition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 智能过渡的纯逻辑单测：墙钟时长换算、帧进度、进度单调性与位置跳变判定。
 *
 * 这些都直接驱动 [TransitionMixEngine] 的混音循环，异常输入（时长 0 / 倍速 /
 * 位置回退）在真机上很难稳定复现，因此在这里固定行为。
 */
class TransitionMixTimingTest {

    @Test
    fun mixWallDuration_followsPlaybackSpeed() {
        assertEquals(8_000L, TransitionMixMath.mixWallDurationMs(8_000L, 1f))
        // 2× 倍速：8s 音频只占 4s 墙钟
        assertEquals(4_000L, TransitionMixMath.mixWallDurationMs(8_000L, 2f))
        // 0.5× 倍速：墙钟翻倍
        assertEquals(16_000L, TransitionMixMath.mixWallDurationMs(8_000L, 0.5f))
    }

    @Test
    fun mixWallDuration_clampsIllegalInput() {
        assertEquals(TransitionMixMath.MIN_MIX_WALL_MS, TransitionMixMath.mixWallDurationMs(0L, 1f))
        assertEquals(TransitionMixMath.MIN_MIX_WALL_MS, TransitionMixMath.mixWallDurationMs(-500L, 1f))
        // 越界倍速夹到 [0.5×, 2×]；NaN 视为 1×，不能出现除法异常
        assertEquals(16_000L, TransitionMixMath.mixWallDurationMs(8_000L, 0f))
        assertEquals(8_000L, TransitionMixMath.mixWallDurationMs(8_000L, Float.NaN))
        assertEquals(4_000L, TransitionMixMath.mixWallDurationMs(8_000L, 100f))
        assertEquals(
            TransitionMixMath.MAX_MIX_WALL_MS,
            TransitionMixMath.mixWallDurationMs(600_000L, 0.5f),
        )
    }

    @Test
    fun mixProgress_coversZeroToOne() {
        assertEquals(0f, TransitionMixMath.mixProgress(0L, 4_000L), 0.0001f)
        assertEquals(0.5f, TransitionMixMath.mixProgress(2_000L, 4_000L), 0.0001f)
        assertEquals(1f, TransitionMixMath.mixProgress(4_000L, 4_000L), 0.0001f)
        // 超过终点（主线程卡顿）必须夹住，不能出现 >1 的进度
        assertEquals(1f, TransitionMixMath.mixProgress(9_000L, 4_000L), 0.0001f)
        // 时钟回绕 / 负偏差
        assertEquals(0f, TransitionMixMath.mixProgress(-120L, 4_000L), 0.0001f)
    }

    @Test
    fun mixProgress_withIllegalDurationCompletesImmediately() {
        // 时长为 0（duration 未解析 / 规划异常）时视为立即完成，避免除零得到 NaN 卡住循环
        assertEquals(1f, TransitionMixMath.mixProgress(0L, 0L), 0.0001f)
        assertEquals(1f, TransitionMixMath.mixProgress(500L, -1L), 0.0001f)
    }

    @Test
    fun monotonicProgress_neverGoesBackwards() {
        // 采样抖动导致进度回退时保留较大的值
        assertEquals(0.6f, TransitionMixMath.monotonicProgress(0.6f, 0.4f), 0.0001f)
        assertEquals(0.6f, TransitionMixMath.monotonicProgress(0.4f, 0.6f), 0.0001f)
        // 两端夹紧
        assertEquals(0f, TransitionMixMath.monotonicProgress(-0.3f, -0.1f), 0.0001f)
        assertEquals(1f, TransitionMixMath.monotonicProgress(1f, 1.4f), 0.0001f)
    }

    @Test
    fun backwardSeek_respectsTolerance() {
        assertFalse(TransitionMixMath.isBackwardSeek(9_000L, 9_200L))
        assertFalse(TransitionMixMath.isBackwardSeek(9_000L, 9_000L))
        assertTrue(TransitionMixMath.isBackwardSeek(0L, 30_000L))
        // 正好落在容差边界之外
        assertTrue(
            TransitionMixMath.isBackwardSeek(
                positionMs = 1_000L,
                lastPositionMs = 1_000L + TransitionMixMath.SEEK_BACK_TOLERANCE_MS + 1L,
            )
        )
    }

    @Test
    fun forwardJump_ignoresNormalAdvance() {
        // 300ms 采样一次，2× 倍速下正常推进 ~600ms
        assertFalse(TransitionMixMath.isForwardJump(600L, 0L))
        assertFalse(TransitionMixMath.isForwardJump(6_600L, 6_000L))
        // 用户 seek 到过渡区间
        assertTrue(TransitionMixMath.isForwardJump(120_000L, 6_000L))
        assertFalse(
            TransitionMixMath.isForwardJump(
                positionMs = TransitionMixMath.SEEK_FORWARD_TOLERANCE_MS,
                lastPositionMs = 0L,
            )
        )
    }

    // ─── 接缝规划：过渡区间不能越过曲尾 ───────────────────────────────────

    @Test
    fun planner_clipsFadeWhenNearEnd() {
        // 剩 500ms 才开始规划：固定 8s 过渡必须被裁到剩余时长以内，否则会跨过曲尾
        val plan = TransitionSeamPlanner.plan(
            current = null,
            next = null,
            currentPositionMs = 9_500L,
            durationMs = 10_000L,
            preferences = TransitionPreferences(mode = TransitionPreferences.MODE_FIXED, durationSeconds = 8f),
        )

        requireNotNull(plan)
        assertEquals(9_500L, plan.fadeStartMs)
        assertEquals(500L, plan.fadeDurationMs)
        assertTrue(plan.fadeStartMs + plan.fadeDurationMs <= 10_000L)
    }

    @Test
    fun planner_keepsFadeInsideTrackForDegenerateDuration() {
        // duration 未解析成 0：规划器内部按 1s 兜底，过渡区间仍必须落在 [0, duration] 内
        val plan = TransitionSeamPlanner.plan(
            current = null,
            next = null,
            currentPositionMs = 0L,
            durationMs = 0L,
            preferences = TransitionPreferences(mode = TransitionPreferences.MODE_FIXED, durationSeconds = 8f),
        )

        requireNotNull(plan)
        assertTrue(plan.fadeStartMs >= 0L)
        assertTrue(plan.fadeDurationMs > 0L)
        assertTrue(plan.fadeStartMs + plan.fadeDurationMs <= 1_000L)
        // 极短过渡在 2× 倍速下仍要落在合法墙钟区间内，不能变成 0（否则进度直接跳到 1）
        val wall = TransitionMixMath.mixWallDurationMs(plan.fadeDurationMs, 2f)
        assertTrue(wall in TransitionMixMath.MIN_MIX_WALL_MS..TransitionMixMath.MAX_MIX_WALL_MS)
    }
}
