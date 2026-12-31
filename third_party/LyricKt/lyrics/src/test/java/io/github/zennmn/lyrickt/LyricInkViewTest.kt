package io.github.zennmn.lyrickt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.SystemClock
import android.util.TypedValue
import android.view.View.MeasureSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.math.abs
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricInkViewTest {
    private val line = LyricLine(
        1000L, 3000L,
        LyricVoice(tokens = listOf(
            LyricToken(1000L, 2000L, "MMMM", spaceAfter = true),
            LyricToken(2200L, 3000L, "MMMM"),
        )),
    )

    @Test
    fun timedWordsRespectExplicitBreaksEvenWhenTheyFitSideBySide() {
        fun height(separator: String): Int {
            val tokens = listOf(LyricToken(1000, 2000, "A" + separator), LyricToken(2000, 3000, "B"))
            return row(line.copy(main = LyricVoice(tokens = tokens))).measuredHeight
        }
        val twoRows = height("\n")
        assertTrue(twoRows > height(" "))
        assertTrue(height("\n\n") > twoRows)
    }

    @Test
    fun canvasKeepsUnsweptInkAtRestingOpacityAndHoldsThroughTheWordGap() {
        val row = row().apply { reduceMotion = true }
        val now = SystemClock.uptimeMillis()
        row.setLinePresentation(emphasized = false, snap = true, now)
        assertEquals(51, row.frame(0L).peakOpacity())
        row.setLinePresentation(emphasized = true, snap = true, now)
        assertEquals(51, row.frame(0L).peakOpacity())

        val atHandoff = row.frame(2000L)
        assertEquals(255, atHandoff.peakOpacity())
        assertTrue(atHandoff.sameAs(row.frame(2199L)))

        val freshlyBound = row().apply { reduceMotion = true }
        freshlyBound.setLinePresentation(emphasized = true, snap = true, now)
        assertTrue(row.frame(2600L).sameAs(freshlyBound.frame(2600L)))
    }

    @Test
    fun predictedMaskFreezesOnPauseAndPreviewUsesTheExactCursor() {
        val view = row()
        val now = SystemClock.uptimeMillis()
        view.setLinePresentation(true, true, now)
        fun image(sweep: Long, preview: Boolean = false): Bitmap {
            view.setTime(1_900, sweep, seeking = preview)
            return Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        val exact = image(2_000)
        val predicted = image(2_190)
        assertFalse(exact.sameAs(predicted))
        view.setLinePresentation(true, false, now, playing = false)
        assertTrue(predicted.sameAs(image(2_190)))
        assertTrue(exact.sameAs(image(2_190, preview = true)))
        assertEquals(1_900L, view.position)
        assertEquals(2_190L, view.sweepPosition)
    }

    @Test
    fun lateTailDoesNotRelightARowAlreadyFadingOut() {
        val row = row()
        row.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        row.frame(2600L)
        row.setLinePresentation(emphasized = false, snap = false, SystemClock.uptimeMillis())
        ShadowSystemClock.advanceBy(Duration.ofMillis(110))
        val before = row.frame(2600L).peakOpacity()
        row.setLinePresentation(emphasized = false, snap = false, SystemClock.uptimeMillis(), mainTail = true)
        ShadowSystemClock.advanceBy(Duration.ofMillis(75))
        val after = row.frame(2600L).peakOpacity()
        assertTrue("retiring alpha did not fall from $before to $after", after < before)
    }

    @Test
    fun emphasizedCanvasGlyphsKeepTheirFrameWhenTheMediaPositionPauses() {
        val sustained = LyricLine(1_000L, 5_000L, LyricVoice(tokens = listOf(LyricToken(1_000L, 5_000L, "MMMM"))))
        val row = row(sustained)
        row.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        val activeFrame = row.frame(3_400L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(750))
        assertTrue(activeFrame.sameAs(row.frame(3_400L)))

        row.reduceMotion = true
        assertFalse(activeFrame.sameAs(row.frame(3_400L)))
    }

    @Test
    fun movingOnlyTheFeatherRevealsMoreHaloAndRetirementFreezesBothClocks() {
        val row = row(LyricLine(1_000, 5_000, LyricVoice(tokens = listOf(LyricToken(1_000, 5_000, "Shine")))))
        val now = SystemClock.uptimeMillis()
        row.setLinePresentation(true, true, now)
        val top = 30
        fun image() = Bitmap.createBitmap(row.width, top + row.height, Bitmap.Config.ARGB_8888)
            .also { row.draw(Canvas(it).apply { translate(0f, top.toFloat()) }) }
        // Only the shadow reaches above this row. Keep the glyph pose fixed.
        fun halo(bitmap: Bitmap) = (0 until row.width).sumOf { x -> Color.alpha(bitmap.getPixel(x, top - 1)) }
        row.setTime(2_900L, 2_100L)
        val before = image()
        row.setTime(2_900L, 3_700L)
        val after = image()
        assertTrue("halo strength ${halo(before)} -> ${halo(after)}", halo(after) > halo(before))
        row.setLinePresentation(false, false, now, seeking = true)
        row.setTime(9_000L, 9_050L)
        assertTrue(after.sameAs(image()))
    }

    @Test
    fun onlyANaturalHandoffFinishesTheUnpaintedEndOfAWord() {
        val model = LyricLine(1_000, 1_800, LyricVoice(tokens = listOf(LyricToken(1_000, 1_800, "MMMM"))))
        for (mode in listOf("natural", "seek", "paused", "interrupt")) {
            val view = row(model)
            val now = SystemClock.uptimeMillis()
            val playing = mode != "paused"
            view.setLinePresentation(true, true, now, playing = playing)
            val end = view.frame(1_800)
            val right = (0 until view.width).last { x ->
                (0 until view.height).any { y -> Color.alpha(end.getPixel(x, y)) > 100 }
            }
            fun tail(image: Bitmap) = (right - 10..right).maxOf { x ->
                (0 until view.height).maxOf { y -> Color.alpha(image.getPixel(x, y)) }
            }
            val before = tail(view.frame(1_480))
            view.setLinePresentation(false, false, now, playing = playing, seeking = mode == "seek")
            assertEquals(before, tail(view.frame(6_000)))
            if (mode == "interrupt") {
                ShadowSystemClock.advanceBy(Duration.ofMillis(16))
                view.setLinePresentation(false, false, now + 16, playing = false)
            }
            ShadowSystemClock.advanceBy(Duration.ofMillis(120))
            val completed = tail(view.frame(6_000))
            if (mode == "natural") assertTrue("unlit end $before -> $completed", completed > 220)
            else assertTrue("$mode exposed the tail $before -> $completed", completed <= before + 2)
            ShadowSystemClock.advanceBy(Duration.ofMillis(480))
            assertTrue(view.frame(6_000).peakOpacity() <= 52)
        }
    }

    @Test
    fun aSeekDuringAVeryLongNoteSettlesWhenTheLineHasReturned() {
        val view = row(LyricLine(1_000, 21_000, LyricVoice(tokens = listOf(LyricToken(1_000, 21_000, "Shine")))))
        val start = SystemClock.uptimeMillis()
        view.setLinePresentation(true, true, start)
        val atTap = view.frame(7_600)
        view.setLinePresentation(false, false, start, seeking = true)
        assertTrue(atTap.sameAs(view.frame(50_000)))
        ShadowSystemClock.advanceBy(Duration.ofMillis(2_500))
        val settled = view.frame(50_000)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        assertTrue("the shadow is gone but the inactive word still moves", settled.sameAs(view.frame(50_000)))
    }

    @Test
    fun outgoingEmphasisDoesNotJumpToTheNewSeekPosition() {
        val note = LyricLine(1_000L, 5_000L, LyricVoice(tokens = listOf(LyricToken(1_000L, 5_000L, "MMMM"))))
        val row = row(note)
        row.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        row.frame(2_500L)
        row.setLinePresentation(emphasized = false, snap = false, SystemClock.uptimeMillis())
        ShadowSystemClock.advanceBy(Duration.ofMillis(70))

        val originalTimeline = row.frame(2_570L)
        assertTrue(originalTimeline.sameAs(row.frame(7_200L)))
        assertTrue(originalTimeline.sameAs(row.frame(650L)))
    }

    @Test
    fun oneSecondNoteHasAHaloOnSmallTextOnlyWhileEmphasized() {
        for (duration in listOf(999L, 1_000L, 1_500L)) {
            val end = 1_000L + duration
            val voice = LyricVoice(tokens = listOf(LyricToken(1_000L, end, "光"), LyricToken(end, end + 400L, "影")))
            val view = row(LyricLine(1_000L, end + 400L, voice))
            view.setLinePresentation(true, true, SystemClock.uptimeMillis())
            view.setTime(1_000L)
            assertFalse(view.glowInRange)
            view.setTime(1_000L + duration / 2)
            assertEquals("duration $duration", duration >= 1_000L, view.glowInRange)
            view.reduceMotion = true
            assertFalse(view.glowInRange)
            view.reduceMotion = false
            view.setTime(end)
            assertFalse(view.glowInRange)
        }
    }

    @Test
    fun glowBoundsOnlyExpandForLiveLightAndNeverChangeRowHeight() {
        val voice = LyricVoice(tokens = listOf(LyricToken(1_000L, 3_000L, "光")))
        val row = row(LyricLine(1_000L, 3_000L, voice))
        row.setLinePresentation(true, true, SystemClock.uptimeMillis())
        row.wrapperOpacity = .8f
        val height = row.height
        row.setTime(950L)
        assertEquals(0, row.drawingOutsetPx)
        row.setTime(2_200L)
        assertTrue(row.drawingOutsetPx > 0)
        row.reduceMotion = true
        assertEquals(0, row.drawingOutsetPx)
        row.reduceMotion = false
        assertTrue(row.drawingOutsetPx > 0)
        row.setTime(3_500L)
        assertEquals(0, row.drawingOutsetPx)
        assertEquals(height, row.height)
        assertFalse(row.isLayoutRequested)
    }

    @Test
    fun overlapKeepsTheHaloOutsetUntilTheHeldNoteFinishes() {
        val voice = LyricVoice(tokens = listOf(LyricToken(1_000L, 6_000L, "Shine")))
        val row = row(LyricLine(1_000L, 6_000L, voice))
        row.wrapperOpacity = .8f
        row.setLinePresentation(true, true, SystemClock.uptimeMillis())
        row.setTime(5_950L)
        val outset = row.drawingOutsetPx
        assertTrue(outset > 0)
        fun hold() = row.setLinePresentation(false, false, SystemClock.uptimeMillis(), inActiveRange = true)
        hold()
        ShadowSystemClock.advanceBy(Duration.ofMillis(300))
        hold()
        assertEquals(outset, row.drawingOutsetPx)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        hold()
        assertEquals(0, row.drawingOutsetPx)
    }

    @Test
    fun sustainedWordGlowIsCompositedAboveTheMeasuredRow() {
        val voice = LyricVoice(translation = "闪耀吧", tokens = listOf(LyricToken(1_000L, 6_000L, "Shine")))
        val row = row(LyricLine(1_000L, 6_000L, voice))
        row.setAnnotations(translation = true, pronunciation = false)
        row.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        row.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        row.layout(0, 0, row.measuredWidth, row.measuredHeight)

        val top = 30
        val height = row.height
        row.setTime(3_500L)
        fun render(canvas: Canvas) {
            canvas.translate(0f, top.toFloat())
            row.draw(canvas)
        }
        val full = Bitmap.createBitmap(row.width, top + height, Bitmap.Config.ARGB_8888)
        render(Canvas(full))
        row.wrapperOpacity = .85f
        val composited = Bitmap.createBitmap(row.width, top + height, Bitmap.Config.ARGB_8888)
        render(Canvas(composited))

        fun peakAt(bitmap: Bitmap, y: Int) =
            (0 until bitmap.width).maxOf { x -> Color.alpha(bitmap.getPixel(x, y)) }
        val originalGlow = peakAt(full, top - 1)
        assertTrue("fixture needs a glow that crosses the row top", originalGlow >= 12)
        assertEquals(originalGlow * .85f, peakAt(composited, top - 1).toFloat(), 1f)
        assertEquals(0, peakAt(composited, top - 15))
        assertEquals(height, row.height)

        val snapshot = Class.forName("android.graphics.HardwareRenderer")
            .getMethod("createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType)
        fun capture(draw: (Canvas) -> Unit): Bitmap {
            val node = RenderNode("lyricViewport")
            node.setPosition(0, 0, row.width, top + height)
            draw(node.beginRecording())
            node.endRecording()
            return (snapshot.invoke(null, node, node.width, node.height) as Bitmap)
                .copy(Bitmap.Config.ARGB_8888, false)
        }
        val sharp = capture(::render)
        assertEquals(peakAt(composited, top - 1).toFloat(), peakAt(sharp, top - 1).toFloat(), 2f)

        val blur = RenderEffect.createBlurEffect(5f, 5f, Shader.TileMode.DECAL)
        // Reproduce the previous Android effect node, whose input was only as tall as the row.
        row.wrapperOpacity = 1f
        val tight = RenderNode("measuredLyricRow")
        tight.setPosition(0, top, row.width, top + height)
        tight.setClipToBounds(false)
        tight.alpha = .85f
        tight.setRenderEffect(blur)
        row.draw(tight.beginRecording())
        tight.endRecording()
        val clipped = capture { it.drawRenderNode(tight) }

        row.wrapperOpacity = .85f
        row.setRowBlur(blur, 5f)
        val blurred = capture(::render)
        fun upperGlow(bitmap: Bitmap) = (top - 10 until top).sumOf { y -> peakAt(bitmap, y) }
        val clippedGlow = upperGlow(clipped)
        val extendedGlow = upperGlow(blurred)
        assertTrue("the measured-row effect loses part of the upper glow ($clippedGlow vs $extendedGlow)",
            extendedGlow > clippedGlow * 1.15f)
        assertTrue("row blur should soften the glyph", blurred.peakOpacity() < sharp.peakOpacity())
        assertEquals(height, row.height)
        assertFalse(row.isLayoutRequested)
    }

    @Test
    fun wordsWithDifferentOnsetsReturnTogetherAfterTheLastSungWord() {
        val view = row(LyricLine(1_000, 9_000, LyricVoice(tokens = listOf(
            LyricToken(1_000, 1_800, "H", spaceAfter = true), LyricToken(1_800, 2_400, "H"),
        ))))
        view.setLinePresentation(true, true, SystemClock.uptimeMillis())
        val lifted = view.frame(2_400)
        val middle = view.frame(3_000)
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        assertTrue(middle.sameAs(view.frame(3_000)))
        val settled = view.frame(4_800)
        assertTrue(settled.sameAs(view.frame(7_500)))
        val ink = (0 until view.width).filter { x ->
            (0 until view.height).any { y -> Color.alpha(lifted.getPixel(x, y)) > 100 }
        }
        val split = (ink.first() + ink.last()) / 2
        for (left in listOf(true, false)) {
            fun center(image: Bitmap): Double {
                val x = if (left) 0 else split
                val width = if (left) split else image.width - split
                return Bitmap.createBitmap(image, x, 0, width, image.height).verticalInkCenter()
            }
            val height = center(settled) - center(lifted)
            assertTrue("no return for left=$left: $height", height > .6)
            // Compare in pixels. At mdpi the full motion can be close to a
            // single pixel, so normalized centroid error exaggerates filtering.
            val delta = center(middle) - center(lifted)
            assertEquals("left=$left", height * AmllWordMotion.rowEase(.25f), delta, .23)
        }
    }

    @Test
    fun ordinaryLiftMovesInkAcrossSubpixelFrames() {
        // The short word is still rising while the next note is pending.
        val shortWord = LyricLine(1_000L, 2_700L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 1_250L, "HHHH", spaceAfter = true), LyricToken(2_400L, 2_700L, "H"),
        )))
        val row = row(shortWord)
        row.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        val samples = (0..20).map { row.frame(1_300L + it * 16L).verticalInkCenter() }
        val changes = samples.zipWithNext { from, to -> from - to }
        assertTrue("only integer steps in $changes", changes.count { it > .005 } >= 12)
        assertTrue("visible discontinuity in $changes", changes.all { abs(it) < .25 })

        // At a higher refresh rate the same motion still covers the same distance.
        val highRefresh = (0..40).map { row.frame(1_300L + it * 8L).verticalInkCenter() }
        val highRefreshChanges = highRefresh.zipWithNext { from, to -> from - to }
        assertEquals(samples.last(), highRefresh.last(), .001)
        assertTrue("high-refresh discontinuity in $highRefreshChanges", highRefreshChanges.all { abs(it) < .12 })
    }

    @Test
    fun emphasizedGlyphKeepsShrinkingBetweenFramesAfterTheSweepHasSettled() {
        val note = LyricLine(1_000L, 5_000L, LyricVoice(tokens = listOf(LyricToken(1_000L, 5_000L, "口"))))
        val row = row(note)
        row.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        val spread = (0..20).map { row.frame(5_000L + it * 16L).horizontalInkSpread() }
        val deltas = spread.zipWithNext { from, to -> from - to }
        assertTrue("emphasis barely contracted in $deltas", spread.first() - spread.last() > .025)
        assertTrue("emphasis contracted in jumps in $deltas", deltas.count { abs(it) > .001 } >= 12)
        assertTrue("visible discontinuity in $deltas", deltas.all { abs(it) < .15 })
    }

    @Test
    fun shortOpeningWordLightsBeforeTheStaggeredRowMoves() {
        val words = listOf(LyricToken(1_000, 1_100, "MM", spaceAfter = true), LyricToken(1_100, 1_500, "NN"))
        val view = row(LyricLine(1_000, 1_500, LyricVoice(tokens = words)))
        val start = SystemClock.uptimeMillis()
        view.setLinePresentation(false, true, start)
        view.setLinePresentation(true, false, start, animationDelayMs = 70L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(50))
        // The standalone player advances only the sweep by 50 ms.
        view.setTime(1_050L, 1_100L)
        val frame = view.countDrawLayers()
        assertEquals(0, frame.layers)
        assertEquals(0f, view.currentAlpha(start + 50L), 0f)
        assertEquals(1_050L, view.position)
        assertEquals(1_100L, view.sweepPosition)
        val alpha = frame.bitmap.peakOpacity()
        assertTrue("swept side of the first word: $alpha", alpha in 235..241)
        assertEquals(51, view.frame(900L).peakOpacity())
    }

    @Test
    fun sweptInkRisesAtTheSameRateWithOrWithoutAFrameAtTheOnset() {
        val start = SystemClock.uptimeMillis()
        val rows = listOf(row(), row())
        for (view in rows) {
            view.setLinePresentation(false, true, start)
            view.setLinePresentation(true, false, start, animationDelayMs = 200L)
        }
        val first = rows.first()
        assertEquals(51, first.frame(3_600).peakOpacity())
        ShadowSystemClock.advanceBy(Duration.ofMillis(20))
        assertEquals(180f, first.frame(3_600).peakOpacity().toFloat(), 2f)
        ShadowSystemClock.advanceBy(Duration.ofMillis(40))
        for (view in rows) {
            assertEquals(245f, view.frame(3_600).peakOpacity().toFloat(), 2f)
            assertEquals(0f, view.currentAlpha(start + 60L), 0f)
        }
        ShadowSystemClock.advanceBy(Duration.ofMillis(90))
        assertEquals(255, first.frame(3_600).peakOpacity())
    }

    @Test
    fun seekingIntoAWordShowsTheDestinationBeforeItsRowSpringStarts() {
        val view = row()
        val start = SystemClock.uptimeMillis()
        view.setLinePresentation(false, true, start)
        view.setLinePresentation(true, false, start, animationDelayMs = 80L, seeking = true)
        view.setTime(2_100L, 2_100L, seeking = true)
        assertEquals(0f, view.currentAlpha(start), 0f)
        assertEquals(255, view.countDrawLayers().bitmap.peakOpacity())
        assertEquals(51, view.frame(0L).peakOpacity())
    }

    @Test
    fun untimedVoiceInAWordDocumentStillFollowsTheRow() {
        val view = row(LyricLine(1_000, 1_500, LyricVoice("MM")))
        val start = SystemClock.uptimeMillis()
        view.setLinePresentation(false, true, start)
        view.setLinePresentation(true, false, start, animationDelayMs = 70L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(60))
        assertEquals(51, view.frame(1_060).peakOpacity())
        ShadowSystemClock.advanceBy(Duration.ofMillis(160))
        val expected = 51f + 204f * view.currentAlpha(start + 220)
        assertEquals(expected, view.frame(1_220).peakOpacity().toFloat(), 2f)
    }

    @Test
    fun veryShortWordCanRetireAndReenterBeforeItsRowStartsMoving() {
        val view = row()
        val start = SystemClock.uptimeMillis()
        view.setLinePresentation(false, true, start)
        view.setLinePresentation(true, false, start, animationDelayMs = 70L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(40))
        val lit = view.frame(3_600L).peakOpacity()
        assertEquals(227f, lit.toFloat(), 2f)
        view.setLinePresentation(false, false, start + 40L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(80))
        assertEquals(lit, view.frame(3_600L).peakOpacity())
        ShadowSystemClock.advanceBy(Duration.ofMillis(75))
        val fading = view.frame(3_600L).peakOpacity()
        assertTrue("exit brightness $fading", fading in 52 until lit)
        view.setLinePresentation(true, false, start + 195L, animationDelayMs = 80L)
        assertEquals(fading, view.frame(3_600L).peakOpacity())
        ShadowSystemClock.advanceBy(Duration.ofMillis(60))
        assertTrue(view.frame(3_600L).peakOpacity() >= 244)
        view.setLinePresentation(false, false, start + 255L)
        ShadowSystemClock.advanceBy(Duration.ofMillis(230))
        assertEquals(51, view.frame(3_600L).peakOpacity())
    }

    @Test
    fun unsweptInkKeepsItsRestingOpacityThroughoutEntryAndExit() {
        val row = row()
        row.setLinePresentation(emphasized = false, snap = true, now = SystemClock.uptimeMillis())
        val resting = row.frame(0L).peakOpacity()

        for (active in listOf(true, false)) {
            row.setLinePresentation(emphasized = active, snap = false, now = SystemClock.uptimeMillis())
            val duration = if (active) AmllWordMotion.LINE_ENTER_MS else
                AmllWordMotion.LINE_EXIT_DELAY_MS + AmllWordMotion.LINE_EXIT_MS
            assertEquals(resting, row.frame(0L).peakOpacity())
            repeat(5) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(duration / 5))
                assertEquals(resting, row.frame(0L).peakOpacity())
            }
        }
    }

    @Test
    fun ordinarySweepAndItsPendingEntranceDrawWithoutPerWordLayers() {
        val words = List(12) { index ->
            val start = 1_000L + index * 200L
            LyricToken(start, start + 150L, "Hi", spaceAfter = true)
        }
        val view = row(LyricLine(1_000L, 3_400L, LyricVoice(tokens = words)))
        val now = SystemClock.uptimeMillis()
        view.setLinePresentation(emphasized = false, snap = true, now)
        view.setLinePresentation(emphasized = true, snap = false, now)
        ShadowSystemClock.advanceBy(Duration.ofMillis(60))
        view.setTime(975L)
        val pendingEntrance = view.countDrawLayers()
        assertEquals("offscreen layers before any glyph is moving", 0, pendingEntrance.layers)
        view.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        val sweepPeaks = (0..15).map { step ->
            view.setTime(1_000L + step * 10L)
            val activeSweep = view.countDrawLayers()
            assertEquals("offscreen layers for flowing ordinary ink", 0, activeSweep.layers)
            activeSweep.bitmap.peakOpacity()
        }
        assertTrue("the moving mask lost its intermediate brightness: $sweepPeaks",
            sweepPeaks.any { it in 110..254 })
    }

    @Test
    fun harmonySlideDrawsWithoutRequestingAnotherLayout() {
        val view = row(line.copy(background = LyricVoice("harmony")))
        val now = SystemClock.uptimeMillis()
        view.setLinePresentation(emphasized = true, snap = false, now)
        view.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        ShadowSystemClock.advanceBy(Duration.ofMillis(50))
        view.frame(1_100L)
        assertFalse(view.isLayoutRequested)
    }

    @Test
    fun rubyAndBaseHoldBetweenNotesWhileTheReadingKeepsSweeping() {
        val token = LyricToken(
            1_000L, 3_000L, "漢字", pronunciation = "kanji",
            ruby = listOf(LyricRuby("かん", 1_000L, 1_400L), LyricRuby("じ", 2_100L, 3_000L)),
        )
        val view = row(LyricLine(1_000L, 3_000L, LyricVoice(tokens = listOf(token)))).apply {
            reduceMotion = true
            setAnnotations(translation = false, pronunciation = true)
            setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
            measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            layout(0, 0, measuredWidth, measuredHeight)
        }
        val blocks = view.javaClass.getDeclaredField("blocks").apply { isAccessible = true }.get(view) as List<*>
        val baselines = blocks.filterNotNull().associate { block ->
            val label = block.javaClass.getDeclaredField("text").apply { isAccessible = true }.get(block) as String
            val top = block.javaClass.getDeclaredField("y").apply { isAccessible = true }.getFloat(block)
            label to top
        }
        assertTrue(baselines.getValue("かんじ") < baselines.getValue("漢字"))
        assertTrue(baselines.getValue("漢字") < baselines.getValue("kanji"))
        val readingTop = baselines.getValue("kanji").toInt()
        fun Bitmap.bodyAndRuby() = Bitmap.createBitmap(this, 0, 0, width, readingTop)
        val firstNoteEnd = view.frame(1_400L)
        val betweenNotes = view.frame(2_099L)
        assertTrue(firstNoteEnd.bodyAndRuby().sameAs(betweenNotes.bodyAndRuby()))
        assertFalse(firstNoteEnd.sameAs(betweenNotes))
        assertFalse(firstNoteEnd.bodyAndRuby().sameAs(view.frame(2_600L).bodyAndRuby()))
    }

    @Test
    fun adjacentWideReadingsDoNotRestartTheGradientAtTheirSeam() {
        val words = listOf(
            LyricToken(1_000L, 1_400L, "別", pronunciation = "betsu"),
            LyricToken(1_400L, 1_800L, "々", pronunciation = "betsu"),
            LyricToken(1_800L, 2_200L, "の", pronunciation = "no"),
        )
        val view = row(LyricLine(1_000L, 2_200L, LyricVoice(tokens = words)))
        view.setTypography(LyricTypography(mainTextSizeSp = 24f, pronunciationTextSizeSp = 26f))
        view.setAnnotations(translation = false, pronunciation = true)
        view.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis(), playing = false)
        view.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)

        val full = view.frame(2_200L)
        val palette = LyricSweepPalette(1f, backing = false)
        for (time in listOf(1_350L, 1_400L, 1_450L)) {
            val frame = view.frame(time)
            val peaks = (0 until full.width).mapNotNull { x ->
                val opaque = (full.height / 2 until full.height)
                    .filter { y -> Color.alpha(full.getPixel(x, y)) == 255 }
                opaque.maxOfOrNull { y -> Color.alpha(frame.getPixel(x, y)) }
            }
            assertTrue("expected bright and dim reading pixels at $time",
                peaks.any { it >= palette.bright - 10 } && peaks.any { abs(it - palette.dark) <= 10 })
            // At the exact handoff the middle of the feather can lie in the padding.
            if (time != 1_400L) {
                assertTrue("expected feathered reading pixels at $time",
                    peaks.any { it in (palette.dark + 25)..(palette.bright - 25) })
            }
            assertTrue("reading brightens again across a word seam at $time: $peaks",
                peaks.zipWithNext().all { (left, right) -> right <= left + 2 })
        }
    }

    @Test
    fun leadingHarmonyChangesRowHeightDuringItsSlide() {
        val view = row(line.copy(background = LyricVoice("harmony")), backgroundAbove = true)
        fun remeasure(): Int {
            view.measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            return view.measuredHeight
        }

        val collapsed = view.measuredHeight
        view.setLinePresentation(emphasized = true, snap = false, SystemClock.uptimeMillis())
        remeasure()
        ShadowSystemClock.advanceBy(Duration.ofMillis(100))
        view.frame(1_100L)
        assertTrue(view.isLayoutRequested)
        val opening = remeasure()

        view.setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        val expanded = remeasure()
        assertTrue(opening > collapsed && opening < expanded)

        view.setLinePresentation(emphasized = false, snap = false, SystemClock.uptimeMillis())
        ShadowSystemClock.advanceBy(Duration.ofMillis(100))
        view.frame(1_200L)
        assertTrue(view.isLayoutRequested)
        val closing = remeasure()
        assertTrue(closing > collapsed && closing < expanded)
    }

    @Test
    fun harmonySlideFollowsItsExistingVelocityUntilTheQueuedStagger() {
        val row = row(line.copy(background = LyricVoice("harmony")))
        fun reveal(at: Long): Float = row.javaClass
            .getDeclaredMethod("currentBackingReveal", java.lang.Long.TYPE)
            .apply { isAccessible = true }
            .invoke(row, at) as Float

        row.setLinePresentation(emphasized = true, snap = false, now = 0L)
        val moving = reveal(100L)
        row.setLinePresentation(emphasized = false, snap = false, now = 100L, deferMotion = true)
        row.setLinePresentation(emphasized = false, snap = false, now = 110L, animationDelayMs = 80L)
        assertTrue(reveal(150L) > moving)
        val atHandoff = reveal(190L)
        assertTrue(abs(reveal(191L) - atHandoff) < .02f)
        assertTrue(reveal(500L) < atHandoff)
    }

    @Test
    fun unannotatedCjkUsesTheDurationOfEachCharacterForEmphasis() {
        val short = glyphEmphases(LyricToken(1_000, 2_800, "星光")).flatten()
        assertEquals(listOf(null, null), short)
        val sustained = glyphEmphases(LyricToken(1_000, 3_800, "星光")).flatten()
        assertEquals(2, sustained.size)
        assertTrue(sustained.all { it != null } && sustained[0] !== sustained[1])
    }

    @Test
    fun nonCjkSyllablesDoNotMergeIntoEmphasisAcrossSilentPause() {
        // Split English or Korean syllables separated by a real silence pause must not trigger emphasis.
        val pausedEnglishLine = LyricLine(1_000L, 3_300L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 1_300L, "Hel"),
            LyricToken(3_000L, 3_300L, "lo"),
        )))
        val pausedEnglishView = row(pausedEnglishLine).apply {
            setLinePresentation(emphasized = true, snap = true, SystemClock.uptimeMillis())
        }
        assertTrue(glyphEmphases(LyricToken(1_000L, 1_300L, "Hel"), LyricToken(3_000L, 3_300L, "lo")).flatten().all { it == null })
        assertTrue(pausedEnglishView.frame(2_100L).sameAs(pausedEnglishView.frame(2_900L)))
        assertFalse(pausedEnglishView.frame(2_900L).sameAs(pausedEnglishView.frame(3_300L)))

        val pausedKorean = glyphEmphases(LyricToken(1_000L, 1_400L, "사"), LyricToken(2_200L, 2_600L, "랑"))
        assertTrue(pausedKorean.flatten().all { it == null })

        // Untimed trailing punctuation must not merge and drag the emphasis start down to 0ms.
        val untimedPunct = glyphEmphases(LyricToken(1_000L, 1_400L, "you"), LyricToken(0L, 0L, "."))
        assertTrue(untimedPunct.flatten().all { it == null })

        // Continuous (0ms or brief consonant gap) non-CJK syllables still merge into one emphasis group.
        val contiguousEnglish = glyphEmphases(LyricToken(1_000L, 1_600L, "Hel"), LyricToken(1_600L, 2_200L, "lo"))
        assertEquals(2, contiguousEnglish.size)
        assertTrue(contiguousEnglish.all { list -> list.isNotEmpty() && list.all { it === contiguousEnglish[0][0] && it != null } })

        val briefGapEnglish = glyphEmphases(LyricToken(1_000L, 1_450L, "Hel"), LyricToken(1_500L, 2_200L, "lo"))
        assertEquals(2, briefGapEnglish.size)
        assertTrue(briefGapEnglish.all { list -> list.isNotEmpty() && list.all { it === briefGapEnglish[0][0] && it != null } })

        val contiguousKorean = glyphEmphases(LyricToken(1_000L, 1_500L, "사"), LyricToken(1_500L, 2_100L, "랑"))
        assertEquals(2, contiguousKorean.size)
        assertTrue(contiguousKorean.all { list -> list.isNotEmpty() && list.all { it === contiguousKorean[0][0] && it != null } })
    }

    @Test
    fun splitLatinWordSharesOneEmphasisUpToAndIncluding300Ms() {
        fun shared(vararg tokens: LyricToken) {
            val groups = glyphEmphases(*tokens)
            assertEquals(tokens.size, groups.size)
            val first = groups.first().first()
            assertTrue(first != null && groups.flatten().all { it === first })
        }
        shared(LyricToken(1000, 1300, "Hel"), LyricToken(1500, 3000, "lo"))
        shared(LyricToken(1000, 2500, "Hel"), LyricToken(2700, 3000, "lo"))
        shared(LyricToken(1000, 1300, "ca"), LyricToken(1599, 1949, "ri"), LyricToken(2249, 2599, "ño"))
        shared(LyricToken(1000, 1600, "don"), LyricToken(1900, 2300, "’t"))
        shared(LyricToken(1000, 1300, "Hel"), LyricToken(1600, 3100, "lo"))
        val separate = glyphEmphases(LyricToken(1000, 1300, "Hel"), LyricToken(1601, 3101, "lo"))
        assertTrue(separate.first().all { it == null } && separate.last().all { it != null })
        val both = glyphEmphases(LyricToken(1000, 2100, "Hel"), LyricToken(2401, 3501, "lo"))
        assertTrue(both.flatten().all { it != null } && both.first().first() !== both.last().first())
        shared(LyricToken(1000, 1500, "사"), LyricToken(1600, 2200, "랑"))
        val korean = glyphEmphases(LyricToken(1000, 1500, "사"), LyricToken(1601, 2201, "랑"))
        assertTrue(korean.flatten().all { it == null })
        for (left in listOf(LyricToken(1000, 1300, "Hel", spaceAfter = true),
            LyricToken(1000, 1300, "Hel "), LyricToken(1000, 1300, "Hel\n"),
            LyricToken(1000, 1300, "Hel,"), LyricToken(1000, 1300, "光"))) {
            val parts = glyphEmphases(left, LyricToken(1500, 3000, "lo"))
            assertTrue(left.text, parts.first().all { it == null } && parts.last().all { it != null })
        }
    }

    @Test
    fun gappedLatinWordKeepsPulsingWhileTheExactSweepWaitsForTheNextSpan() {
        val word = row(LyricLine(1000, 3100, LyricVoice(tokens = listOf(
            LyricToken(1000, 1300, "Hel"), LyricToken(1600, 3100, "lo"),
        ))))
        word.setLinePresentation(true, true, SystemClock.uptimeMillis(), playing = false)
        assertFalse(word.frame(1300).sameAs(word.frame(1450)))
        assertFalse(word.frame(1450).sameAs(word.frame(1600)))
        // Isolate the authored mask from lift, scale, glow and predictive playback.
        word.reduceMotion = true
        assertTrue(word.frame(1300).sameAs(word.frame(1600)))
        assertFalse(word.frame(1600).sameAs(word.frame(2300)))
    }

    @Test
    fun onlyTheLastOccurrenceOfARepeatedWordGetsTheFinalBoost() {
        val repeated = glyphEmphases(LyricToken(1_000L, 3_000L, "光"), LyricToken(3_000L, 5_000L, "光"))
        assertEquals(2, repeated.size)
        val strengths = repeated.map { group ->
            val emphasis = checkNotNull(group.single())
            (emphasis.javaClass.getDeclaredField("timing").apply { isAccessible = true }.get(emphasis)
                as AmllWordMotion.EmphasisTiming).blur
        }
        assertEquals(strengths.first() * 1.5f, strengths.last(), 1e-6f)
    }

    private fun glyphEmphases(vararg tokens: LyricToken): List<List<Any?>> {
        val end = tokens.maxOf { it.end }.coerceAtLeast(1_000L)
        val view = row(LyricLine(1_000L, end, LyricVoice(tokens = tokens.toList())))
        val blocks = view.javaClass.getDeclaredField("blocks").apply { isAccessible = true }.get(view) as List<*>
        return blocks.filterNotNull().map { block ->
            val bands = block.javaClass.getDeclaredField("bands").apply { isAccessible = true }.get(block) as List<*>
            bands.filterNotNull().flatMap { band ->
                val glyphs = band.javaClass.getDeclaredField("glyphs").apply { isAccessible = true }.get(band) as List<*>
                glyphs.filterNotNull().map { glyph ->
                    glyph.javaClass.getDeclaredField("emphasis").apply { isAccessible = true }.get(glyph)
                }
            }
        }
    }

    private fun row(model: LyricLine = line, backgroundAbove: Boolean = false) =
        LyricInkView(RuntimeEnvironment.getApplication()).apply {
            bind(model, timing = "Word", credits = "", attribution = "", interlude = false,
                translation = false, pronunciation = false, fontWeight = 0, backgroundAbove = backgroundAbove)
            measure(MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            layout(0, 0, measuredWidth, measuredHeight)
        }

    private fun LyricInkView.frame(time: Long): Bitmap {
        setTime(time)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }

    private fun LyricInkView.countDrawLayers(): LayerCounter =
        LayerCounter(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)).also(::draw)

    private class LayerCounter(val bitmap: Bitmap) : Canvas(bitmap) {
        var layers = 0
            private set

        override fun saveLayer(left: Float, top: Float, right: Float, bottom: Float, paint: Paint?): Int {
            layers++
            return super.saveLayer(left, top, right, bottom, paint)
        }

        override fun saveLayerAlpha(left: Float, top: Float, right: Float, bottom: Float, alpha: Int): Int {
            layers++
            return super.saveLayerAlpha(left, top, right, bottom, alpha)
        }
    }

    private fun Bitmap.peakOpacity(): Int {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.maxOf(Color::alpha)
    }

    private fun Bitmap.verticalInkCenter(): Double {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        var totalAlpha = 0
        var weightedY = 0.0
        for (index in pixels.indices) {
            val alpha = Color.alpha(pixels[index])
            totalAlpha += alpha
            weightedY += (index / width) * alpha
        }
        check(totalAlpha > 0)
        return weightedY / totalAlpha
    }

    private fun Bitmap.horizontalInkSpread(): Double {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        var totalAlpha = 0
        var sum = 0.0
        var squares = 0.0
        for (index in pixels.indices) {
            val alpha = Color.alpha(pixels[index])
            val x = (index % width).toDouble()
            totalAlpha += alpha
            sum += x * alpha
            squares += x * x * alpha
        }
        check(totalAlpha > 0)
        val center = sum / totalAlpha
        return sqrt(squares / totalAlpha - center * center)
    }
}
