package io.github.zennmn.lyrickt

import android.os.SystemClock
import android.view.View.MeasureSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XbgCollapseTest {
    @Test
    fun backgroundBelowReleasesItsHeightWhileItsInkIsStillVisible() {
        val row = createRow(backgroundAbove = false)
        val collapsedHeight = row.measuredHeight
        val start = 10_000L
        val exit = start + 400L
        row.setLinePresentation(emphasized = true, snap = false, now = start)
        row.measureAndLayout()
        assertTrue(row.measuredHeight > collapsedHeight)

        row.setLinePresentation(emphasized = false, snap = false, now = exit)
        assertTrue(row.isLayoutRequested)
        row.measureAndLayout()
        assertEquals(collapsedHeight, row.measuredHeight)
        assertTrue(row.backingAlphaAt(exit + 100L) > 0f)

        row.updateBackingMotionAt(exit + 301L)
        assertEquals(0f, row.backingAlphaAt(exit + 301L), 0f)
        assertFalse(row.isLayoutRequested)
    }

    @Test
    fun backgroundAboveRetainsItsHeightUntilItsInkAndSlideFinish() {
        val row = createRow(backgroundAbove = true)
        val collapsedHeight = row.measuredHeight
        row.setLinePresentation(emphasized = true, snap = false, now = SystemClock.uptimeMillis())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        row.measureAndLayout()
        val expandedHeight = row.measuredHeight
        assertTrue(expandedHeight > collapsedHeight)

        row.setLinePresentation(emphasized = false, snap = false, now = SystemClock.uptimeMillis(),
            animationDelayMs = 500L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(301))
        val fadeEnd = SystemClock.uptimeMillis()
        row.updateBackingMotionAt(fadeEnd)
        assertEquals(0f, row.backingAlphaAt(fadeEnd), 0f)
        assertFalse(row.isLayoutRequested)
        assertEquals(expandedHeight, row.measuredHeight)

        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        row.updateBackingMotionAt(SystemClock.uptimeMillis())
        assertTrue(row.isLayoutRequested)
        row.measureAndLayout()
        assertEquals(collapsedHeight, row.measuredHeight)
    }

    @Test
    fun shortBackgroundReversalCancelsItsQueuedEntranceAndShortensTheFade() {
        val row = createRow(backgroundAbove = false)
        val start = 10_000L
        val exit = start + 60L
        row.setLinePresentation(emphasized = true, snap = false, now = start, animationDelayMs = 180L)
        val opacity = row.backingAlphaAt(exit)
        assertTrue(opacity > 0f && opacity < 1f)
        assertEquals(0f, row.backingRevealAt(exit), 0f)

        row.setLinePresentation(emphasized = false, snap = false, now = exit, deferMotion = true)
        assertEquals(opacity, row.backingAlphaAt(exit), 0f)
        assertEquals(0f, row.backingRevealAt(start + 240L), 0f)
        assertEquals(0f, row.backingAlphaAt(exit + 250L), 0f)
    }

    private fun createRow(backgroundAbove: Boolean): LyricInkView =
        LyricInkView(RuntimeEnvironment.getApplication()).apply {
            bind(
                line = LyricLine(
                    1_000L, 4_000L,
                    LyricVoice(tokens = listOf(LyricToken(1_000L, 3_000L, "MAIN"))),
                    LyricVoice(tokens = listOf(LyricToken(1_000L, 3_000L, "HARMONY"))),
                ),
                timing = "Word",
                credits = "",
                attribution = "",
                interlude = false,
                translation = false,
                pronunciation = false,
                fontWeight = 0,
                backgroundAbove = backgroundAbove,
            )
            measureAndLayout()
        }

    private fun LyricInkView.measureAndLayout() {
        measure(
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun LyricInkView.updateBackingMotionAt(now: Long) {
        javaClass.getDeclaredMethod("updateBackingMotion", java.lang.Long.TYPE)
            .apply { isAccessible = true }
            .invoke(this, now)
    }

    private fun LyricInkView.backingAlphaAt(now: Long): Float =
        javaClass.getDeclaredMethod("currentBackingAlpha", java.lang.Long.TYPE)
            .apply { isAccessible = true }
            .invoke(this, now) as Float

    private fun LyricInkView.backingRevealAt(now: Long): Float =
        javaClass.getDeclaredMethod("currentBackingReveal", java.lang.Long.TYPE)
            .apply { isAccessible = true }
            .invoke(this, now) as Float
}
