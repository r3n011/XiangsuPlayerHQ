package io.github.zennmn.lyrickt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InterludeDotsMotionTest {
    private val gap = LyricTimeline.Interlude(
        previousLineIndex = 50,
        nextLineIndex = 51,
        start = 64_516L,
        end = 81_380L,
    )

    @Test
    fun naturalInterludeKeepsAmllHoldAndTailWindow() {
        val evaluator = InterludeDotsEvaluator()

        evaluator.evaluate(gap, gap.start + 499L, gap.start, false, null)
        assertTrue(evaluator.isActive)
        assertEquals(0f, evaluator.opacity, 0.001f)

        evaluator.evaluate(gap, gap.start + 500L, gap.start, false, null)
        assertTrue(evaluator.isActive)
        assertEquals(0f, evaluator.opacity, 0.001f)
        assertEquals(0f, evaluator.dotOpacities[0], 0.001f)

        val bodyEnd = gap.start + 500L + (gap.end - gap.start - 500L - 1_000L)
        evaluator.evaluate(gap, bodyEnd + 750L, gap.start, false, null)
        assertEquals(1.25f, evaluator.scale, 0.002f)
        assertTrue(evaluator.dotOpacities[0] > .85f)
        assertTrue(evaluator.dotOpacities[1] > .85f)

        evaluator.evaluate(gap, gap.end, gap.start, false, null)
        assertFalse(evaluator.isActive)
    }

    @Test
    fun matchesMusicPlusInterludeDotsGoldens() {
        val evaluator = InterludeDotsEvaluator()
        assertFrame(
            evaluator, 65_100L, anchor = gap.start, seekAnchor = null,
            expected = floatArrayOf(.759099f, 1.000054f, .002514f, .000006f, 0f),
        )
        assertFrame(
            evaluator, 69_000L, anchor = gap.start, seekAnchor = null,
            expected = floatArrayOf(1f, 1.088375f, .829948f, .2f, .2f),
        )
        assertFrame(
            evaluator, 73_000L, anchor = gap.start, seekAnchor = null,
            expected = floatArrayOf(1f, 1.247721f, .9f, .525696f, .2f),
        )
        assertFrame(
            evaluator, 81_280L, anchor = gap.start, seekAnchor = null,
            expected = floatArrayOf(.726546f, 1.018886f, .9f, .9f, .9f),
        )
        assertFrame(
            evaluator, 80_900L, anchor = 78_200L, seekAnchor = 78_200L,
            expected = floatArrayOf(1f, 1.234587f, .9f, .9f, .9f),
        )
    }

    @Test
    fun seekAnchorRestartsTheSameGapInsteadOfReusingOldProgress() {
        val normal = InterludeDotsEvaluator()
        val sought = InterludeDotsEvaluator()
        val seekAnchor = 70_000L

        normal.evaluate(gap, seekAnchor, gap.start, false, null)
        sought.evaluate(gap, seekAnchor, seekAnchor, false, seekAnchor)
        assertEquals(1f, normal.opacity, 0.001f)
        assertEquals(0f, sought.opacity, 0.001f)

        sought.evaluate(gap, seekAnchor + 500L, seekAnchor, false, seekAnchor)
        assertEquals(0f, sought.opacity, 0.001f)

        sought.evaluate(gap, seekAnchor + 680L, seekAnchor, false, seekAnchor)
        assertTrue(sought.opacity > 0f)
        assertTrue(sought.dotOpacities[0] > sought.dotOpacities[2])
    }

    @Test
    fun insufficientSeekBudgetDoesNotReserveTheInterludeRow() {
        assertTrue(canShowInterludeDots(gap))
        assertTrue(canShowInterludeDots(gap, seekAnchorMs = 70_000L))
        assertFalse(canShowInterludeDots(gap, seekAnchorMs = 80_000L))

        val exact = LyricTimeline.Interlude(0, 1, 0L, 2_410L)
        assertTrue(canShowInterludeDots(exact))
        assertFalse(canShowInterludeDots(exact.copy(end = 2_409L)))
    }

    @Test
    fun fallbackHoldKeepsTheThirdDotFullyLitThroughItsTail() {
        val shortGap = LyricTimeline.Interlude(0, 1, 1_000L, 5_000L)
        val evaluator = InterludeDotsEvaluator()
        evaluator.evaluate(shortGap, 4_750L, shortGap.start, false, null)

        assertTrue(evaluator.isActive)
        assertEquals(evaluator.dotOpacities[1], evaluator.dotOpacities[2], 0.001f)
        assertEquals(.9f, evaluator.dotOpacities[2], 0.001f)
    }

    @Test
    fun abruptDismissalUsesAmllOneHundredFiftyMillisecondCurve() {
        assertEquals(1f, interludeDismissalAlpha(-1L), 0f)
        assertEquals(1f, interludeDismissalAlpha(0L), 0f)
        val middle = interludeDismissalAlpha(75L)
        assertTrue(middle in 0f..1f)
        assertEquals(0f, interludeDismissalAlpha(150L), 0f)
    }

    @Test
    fun duetAlignmentUsesAmllEmBoxAndGroupCenterPivot() {
        val width = 1_080f
        val font = 102f
        val contentInset = 96f
        val left = interludeDotsGeometry(width, 2_376f, font, contentInset, rightAligned = false)
        val right = interludeDotsGeometry(width, 2_376f, font, contentInset, rightAligned = true)

        assertEquals(contentInset, left.centers.first() - left.radius, 0.001f)
        assertEquals(width - contentInset, right.centers.last() + right.radius, 0.001f)
        assertEquals(left.centers[1], left.pivotX, 0.001f)
        assertEquals(right.centers[1], right.pivotX, 0.001f)
        assertEquals(font * .3f + font * .18f, left.centers[1] - left.centers[0], 0.001f)
        assertEquals(107.1f, left.centerY, 0.001f)
    }

    @Test
    fun interludeHeightIncludesBothBrowserPaddingAndLayoutMargins() {
        assertEquals(71.4f, interludeSlotHeight(fontPx = 34f, viewportHeightPx = 850f), 0.001f)
        assertEquals(76.4f, interludeSlotHeight(fontPx = 34f, viewportHeightPx = 2_200f), 0.001f)
        assertEquals(156.4f, interludeSlotHeight(fontPx = 34f, viewportHeightPx = 20_000f), 0.001f)
    }

    @Test
    fun interludeBoxMatchesChromiumRenderingOfAmllStyles() {
        // Browser border-box measurements with Music+'s actual Medium font preset.
        val mobile = interludeDotsGeometry(360f, 792f, 39.6f, 20f, rightAligned = false)
        assertEquals(11.875f, mobile.radius * 2, 0.02f)
        assertEquals(25.9375f, mobile.centers[0], 0.02f)
        assertEquals(63.9375f, mobile.centers[2], 0.03f)
        assertEquals(83.133f, mobile.centerY * 2, 0.04f)

        val desktop = interludeDotsGeometry(1_280f, 800f, 40f, 40f, rightAligned = false)
        assertEquals(46f, desktop.centers[0], 0.02f)
        assertEquals(84.375f, desktop.centers[2], 0.03f)
        assertEquals(84f, desktop.centerY * 2, 0.02f)
    }

    @Test
    fun dismissalSnapshotStaysDrawableAfterTheRowRecycles() {
        val view = LyricInterludeView(RuntimeEnvironment.getApplication())
        view.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        view.layout(0, 0, 400, view.measuredHeight)
        view.present(gap, gap.start + 1_500L, reduceMotion = false, nextLineDuet = true)

        val snapshot = view.captureDismissal()
        assertNotNull(snapshot)
        val dismissal = snapshot!!
        val first = drawDismissal(dismissal)
        val pixels = IntArray(first.width * first.height)
        first.getPixels(pixels, 0, first.width, 0, 0, first.width, first.height)
        assertTrue(pixels.any { it != 0 })

        view.present(gap, gap.end, reduceMotion = false, nextLineDuet = true)
        assertNull(view.captureDismissal())
        val afterRecycle = drawDismissal(dismissal)
        assertTrue(first.sameAs(afterRecycle))
    }

    private fun drawDismissal(dismissal: InterludeDotsDismissal): Bitmap {
        val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)
        dismissal.draw(canvas, top = 40f, opacityFraction = 1f)
        return bitmap
    }

    private fun assertFrame(
        evaluator: InterludeDotsEvaluator,
        position: Long,
        anchor: Long,
        seekAnchor: Long?,
        expected: FloatArray,
    ) {
        evaluator.evaluate(gap, position, anchor, false, seekAnchor)
        assertEquals(expected[0], evaluator.opacity, .003f)
        assertEquals(expected[1], evaluator.scale, .003f)
        assertArrayEquals(expected.copyOfRange(2, 5), evaluator.dotOpacities, .003f)
    }
}
