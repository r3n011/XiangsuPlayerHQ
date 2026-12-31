package io.github.zennmn.lyrickt

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativeLyricsViewObstructionTest {
    @Test
    fun annotatedLyricsAreClippedAtTheActualBottomEdgeAndRestoredPaused() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.showAnnotations(translation = true, pronunciation = true)
            view.setSong(annotatedSong(), positionMs = 2_000L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))

            val row = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView
            val description = row.contentDescription?.toString().orEmpty()
            assertTrue(description.contains("TRANSLATION"))
            assertTrue(description.contains("ROMANIZATION"))

            // Cut through painted annotation ink in the lower part of the row.
            val localRows = row.frame().paintedRows()
            val lowerRows = localRows.filter { it * 2 >= row.height }
            assertTrue("expected lower annotation ink in ${localRows.first()}..${localRows.last()}",
                lowerRows.size > 2)
            val localCut = lowerRows[lowerRows.size / 2]
            val cut = (row.top + row.translationY + localCut).roundToInt()
            assertTrue(cut in 1..<view.height)

            val unclipped = view.frame()
            assertTrue("row did not cross the proposed edge", unclipped.hasInk(cut..<view.height))
            assertTrue("row has no readable upper part", unclipped.hasInk(0..<cut))

            for (edge in listOf(cut - 2, cut, cut + 2)) {
                view.setBottomObstruction((view.height - edge).toFloat())
                val expected = unclipped.copyAbove(edge)
                assertTrue("lyrics differ from the expected clip at y=$edge", view.frame().sameAs(expected))
            }

            // Paused reset must reveal the same already-rendered row without a player sample.
            view.setBottomObstruction(0f)
            assertTrue("lower annotation did not return when the overlay was removed", view.frame().sameAs(unclipped))
        }
    }

    @Test
    fun changingOverlayWhilePausedRefreshesWithoutMovingFocusOrClock() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.showAnnotations(translation = true, pronunciation = true)
            view.setSong(annotatedSong(), positionMs = 2_000L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))

            val row = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView
            val initialTop = row.top
            val initialTranslation = row.translationY
            val initialScroll = view.computeVerticalScrollOffset()
            val initialClock = view.mediaPositionForTest()
            val initialFocus = view.focusedAdapterPositionForTest()

            view.resetFrameWorkCountersForTest()
            view.setBottomObstruction(420f)
            view.setBottomObstruction(310f)
            view.setBottomObstruction(180f)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
            val changed = view.frameWorkCountersForTest()
            assertTrue("overlay changes did not schedule a lyric frame", changed.frames > 0)
            assertEquals("overlay changes caused a layout", 0L, changed.layoutPasses)

            assertEquals(initialTop, row.top)
            assertEquals(initialTranslation, row.translationY, 0.001f)
            assertEquals(initialScroll, view.computeVerticalScrollOffset())
            assertEquals(initialClock, view.mediaPositionForTest())
            assertEquals(initialFocus, view.focusedAdapterPositionForTest())

            view.resetFrameWorkCountersForTest()
            view.setBottomObstruction(0f)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
            assertTrue("removing the overlay did not refresh the paused view",
                view.frameWorkCountersForTest().frames > 0)
            assertEquals(initialTop, row.top)
            assertEquals(initialClock, view.mediaPositionForTest())
        }
    }

    @Test
    fun aRowInsideTheObstructedRegionKeepsItsPresentationUntilRevealed() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.showAnnotations(translation = true, pronunciation = true)
            view.setSong(twoRowSong(), positionMs = 2_000L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))

            val second = checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView
            val secondTop = second.top + second.translationY
            val initialAlpha = (second as LyricInkView).wrapperOpacity
            assertTrue("second row is outside the physical viewport", secondTop < view.height && second.bottom > 0)
            // The next row starts below the host overlay, the case that previously made the
            // whole row disappear even though it was still inside the physical viewport.
            val globalCut = secondTop - 1f

            view.setBottomObstruction(view.height - globalCut + 1f)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            assertEquals(initialAlpha, second.wrapperOpacity, 0f)
            assertTrue("obstructed second row was painted through the controls",
                !view.frame().hasInk(secondTop.toInt()..<view.height))

            view.setBottomObstruction(0f)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
            val restored = view.frame()
            assertTrue("second row stayed clipped after the overlay disappeared",
                restored.hasInk(secondTop.toInt()..<view.height))
        }
    }

    @Test
    fun disablingViewportFadeSkipsTheMaskAndStillClipsTheBottomObstruction() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get(), applyViewportFade = false)
            host.get().setContentView(view)
            view.resetFrameWorkCountersForTest()
            view.setFocusCenter(500f)
            view.setSong(annotatedSong(), positionMs = 2_000L, playing = false)
            view.layoutForTest()
            val row = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView
            val top = (row.top + row.translationY).roundToInt()
            assertTrue(view.frame().hasInk(top..<view.height))

            view.setBottomObstruction((view.height - top).toFloat())
            assertTrue(!view.frame().hasInk(top..<view.height))
            val work = view.frameWorkCountersForTest()
            assertEquals(0L, work.viewportShaderBuilds)
            assertEquals(0L, work.fadeLayers)
        }
    }

    @Test
    fun interludeDotsUseTheSameVisibleBottom() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            val future = LyricLine(12_000L, 14_000L, LyricVoice("future"))
            view.setSong(
                LyricSong(timing = "Line", duration = 14_000L, lines = listOf(future)),
                positionMs = 4_000L,
            )
            view.layoutForTest()
            view.syncPlayback(6_500L, playing = false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))

            val dots = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView
            assertTrue(dots is LyricInterludeView)
            val paintedRows = dots.frame().paintedRows()
            assertTrue("interlude dots were not painted", paintedRows.size > 2)
            val localCut = paintedRows[paintedRows.size / 2]
            val cut = (dots.top + dots.translationY + localCut).roundToInt()

            val unclipped = view.frame()
            assertTrue(unclipped.hasInk(0..<cut))
            assertTrue(unclipped.hasInk(cut..<dots.bottom))
            view.setBottomObstruction((view.height - cut).toFloat())
            val clipped = view.frame()
            assertTrue("upper half of the interlude dots disappeared", clipped.hasInk(0..<cut))
            assertTrue("interlude dots leak through the host controls", !clipped.hasInk(cut..<view.height))
        }
    }

    @Test
    fun changingOnlyTheTextOffsetResizesTheCurrentInterludeDotsAndSlot() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            val future = LyricLine(12_000L, 14_000L, LyricVoice("future"))
            view.setSong(LyricSong(timing = "Line", duration = 14_000L, lines = listOf(future)),
                positionMs = 4_000L)
            view.layoutForTest()
            view.syncPlayback(6_500L, playing = false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))

            fun dots() = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView as LyricInterludeView
            val height = dots().height
            val paintedRows = dots().frame().paintedRows().size
            assertTrue("initial interlude has no visible dots", paintedRows > 0)

            view.setTypography(LyricTypography(textSizeOffsetSp = 17f))
            view.layoutForTest()

            assertTrue(dots().height > height)
            assertTrue(dots().frame().paintedRows().size > paintedRows)
        }
    }

    private fun annotatedSong(): LyricSong {
        val begin = 1_000L
        val end = 7_000L
        return LyricSong(
            timing = "Word",
            duration = 8_000L,
            lines = listOf(
                LyricLine(
                    begin, end,
                    LyricVoice(
                        text = "MAIN LYRIC WRAPS ACROSS THE VISIBLE AREA",
                        tokens = listOf(LyricToken(begin, end, "MAIN LYRIC WRAPS ACROSS THE VISIBLE AREA")),
                        translation = "TRANSLATION REMAINS BELOW THE MAIN LYRIC",
                        pronunciation = "ROMANIZATION REMAINS BELOW THE TRANSLATION",
                    ),
                ),
            ),
        )
    }

    private fun twoRowSong(): LyricSong {
        val first = annotatedSong().lines.single()
        val secondBegin = 7_000L
        return LyricSong(
            timing = "Word",
            duration = 10_000L,
            lines = listOf(
                first,
                LyricLine(
                    secondBegin, 9_500L,
                    LyricVoice(
                        text = "SECOND ROW",
                        tokens = listOf(LyricToken(secondBegin, 9_500L, "SECOND ROW")),
                        translation = "SECOND TRANSLATION",
                        pronunciation = "SECOND READING",
                    ),
                ),
            ),
        )
    }

    private fun NativeLyricsView.layoutForTest() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        measure(
            View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, 680, 1_000)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
    }

    private fun View.frame(): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    private fun Bitmap.copyAbove(bottom: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { result ->
            val canvas = Canvas(result)
            canvas.clipRect(0, 0, width, bottom)
            canvas.drawBitmap(this, 0f, 0f, null)
        }

    private fun Bitmap.alphas(): IntArray {
        val colors = IntArray(width * height)
        getPixels(colors, 0, width, 0, 0, width, height)
        return IntArray(colors.size) { Color.alpha(colors[it]) }
    }

    private fun Bitmap.paintedRows(): List<Int> {
        val alphas = alphas()
        return (0 until height).filter { y ->
            (0 until width).any { x -> alphas[y * width + x] > 0 }
        }
    }

    private fun Bitmap.hasInk(rows: IntRange): Boolean {
        if (rows.isEmpty() || width <= 0) return false
        val alphas = alphas()
        return rows.any { y ->
            (0 until width).any { x -> alphas[y * width + x] > 0 }
        }
    }

    private fun NativeLyricsView.mediaPositionForTest(): Long = javaClass
        .getDeclaredField("position")
        .apply { isAccessible = true }
        .getLong(this)

    private fun NativeLyricsView.focusedAdapterPositionForTest(): Int = javaClass
        .getDeclaredField("installedFocusPosition")
        .apply { isAccessible = true }
        .getInt(this)
}
