package io.github.zennmn.lyrickt

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LyricAnnotationsTest {
    @Test
    fun bothAnnotationTogglesFadeInPlaceWithoutRebindingTheList() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            view.showAnnotations(translation = false, pronunciation = false)
            view.setFocusCenter(320f)
            view.setSong(annotationSong(), positionMs = 1_500L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))

            val initialRow = view.firstRow()
            val collapsedHeight = initialRow.height
            val startY = initialRow.y
            assertEquals(1_500L, initialRow.position)
            assertFalse(initialRow.contentDescription.contains("TRANSLATION"))
            assertFalse(initialRow.contentDescription.contains("READING"))
            var rebinds = 0
            view.adapter!!.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() { rebinds++ }
                override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) { rebinds++ }
            })

            view.showAnnotations(translation = true, pronunciation = true)
            view.layoutImmediately()
            val expandedRow = view.firstRow()
            val expandedHeight = expandedRow.height
            assertTrue("annotation sublines did not affect measured height", expandedHeight > collapsedHeight)
            assertTrue(expandedRow.contentDescription.contains("TRANSLATION"))
            assertTrue(expandedRow.contentDescription.contains("READING"))
            assertEquals(1_500L, expandedRow.position)
            assertEquals(startY, expandedRow.y, 1f)
            assertEquals(0f, view.translationOpacity, 0f)
            assertEquals(0f, view.readingOpacity, 0f)
            view.advanceFrame(128)
            val movingRow = view.firstRow()
            assertTrue(movingRow.y < startY && movingRow.y > movingRow.top)
            assertTrue("alpha ${view.translationOpacity}", view.translationOpacity > 0f && view.translationOpacity < 1f)
            assertEquals(view.translationOpacity, view.readingOpacity, 0f)

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))
            val settledRow = view.firstRow()
            assertEquals(1_500L, settledRow.position)
            assertEquals(0f, settledRow.translationY, .01f)

            assertEquals(1f, view.translationOpacity, 0f)
            view.showAnnotations(translation = false, pronunciation = false)
            view.advanceFrame(64)
            assertEquals(expandedHeight, view.firstRow().height)
            assertTrue(view.readingOpacity > 0f && view.readingOpacity < 1f)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_200))
            val collapsedRow = view.firstRow()
            assertEquals(collapsedHeight, collapsedRow.height)
            assertEquals(startY, collapsedRow.y, 1f)
            assertFalse(collapsedRow.contentDescription.contains("TRANSLATION"))
            assertEquals(1_500L, collapsedRow.position)
            assertEquals(0, rebinds)
        }
    }

    @Test
    fun changingColumnWidthsStartsAtExistingGlyphsAndFadesOnlyTheReading() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            val tokens = listOf(LyricToken(1_000, 1_300, "星", pronunciation = "xīng"),
                LyricToken(1_300, 1_600, "光", pronunciation = "guāng"))
            view.showAnnotations(false, false)
            view.setSong(LyricSong(timing = "Word", duration = 5_000L,
                lines = listOf(LyricLine(1_000, 4_000, LyricVoice(tokens = tokens)))), 2_000L, false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val row = view.firstRow()
            val height = row.height
            fun image() = Bitmap.createBitmap(row.width, height + 100, Bitmap.Config.ARGB_8888)
                .also { row.draw(Canvas(it)) }
            val old = image()
            view.showAnnotations(false, true)
            view.layoutImmediately()
            assertTrue("switching on a reading moved the original ink in the first frame", old.sameAs(image()))
            view.advanceFrame(120)
            val partial = image()
            assertFalse(partial.sameAs(old))
            assertTrue(view.readingOpacity > 0f && view.readingOpacity < 1f)
            view.advanceFrame(600)
            val paired = image()
            assertFalse(partial.sameAs(paired))
            assertTrue(paired.pixels().drop(row.width * height).any { Color.alpha(it) > 0 })
            assertEquals(2_000L, row.position)
            view.showAnnotations(false, false)
            view.advanceFrame(160)
            view.layoutImmediately()
            view.advanceFrame(600)
            assertTrue(old.sameAs(image()))
        }
    }

    @Test
    fun tallTranslationWaitsUntilTheFollowingRowMakesRoom() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            view.showAnnotations(false, false)
            view.setSong(LyricSong(timing = "Line", lines = listOf(
                LyricLine(0, 3_000, LyricVoice(text = "MAIN", translation = "ONE\nTWO\nTHREE\nFOUR")),
                LyricLine(3_000, 6_000, LyricVoice(text = "NEXT")),
            )), 1_200L, false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val row = view.firstRow()
            val bodyHeight = row.height
            val next = checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView
            fun showsTranslation(): Boolean {
                val image = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)
                row.draw(Canvas(image))
                val pixels = image.pixels()
                return (bodyHeight * row.width until pixels.size).any { Color.alpha(pixels[it]) > 0 }
            }
            view.showAnnotations(true, false)
            view.layoutImmediately()
            view.advanceFrame(96)
            assertTrue(view.translationOpacity > 0f)
            assertTrue(next.y - row.y < row.height)
            assertFalse(showsTranslation())
            view.advanceFrame(600)
            assertTrue(next.y - row.y >= row.height)
            assertTrue(showsTranslation())
        }
    }

    @Test
    fun unchangedAnnotationAvailabilityDoesNotRequestNewInkLayout() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val row = LyricInkView(host.get()).apply {
                bind(LyricLine(1_000L, 2_000L, LyricVoice(text = "MAIN")), timing = "Line",
                    credits = "", attribution = "", interlude = false, translation = false,
                    pronunciation = false, fontWeight = 0)
                layoutForTest()
            }
            assertFalse(row.setAnnotations(translation = true, pronunciation = true))
            assertFalse(row.isLayoutRequested)
        }
    }

    @Test
    fun switchingToInlineReadingCommitsTheNewLayoutInTheRebuildFrame() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val line = LyricLine(1_000L, 2_000L, LyricVoice(
                text = "MAIN",
                translation = "TRANSLATION",
                tokens = listOf(LyricToken(1_000L, 2_000L, "MAIN", pronunciation = "reading")),
            ))
            val row = LyricInkView(host.get())
            row.bind(line, timing = "Word", credits = "", attribution = "", interlude = false,
                translation = true, pronunciation = false, fontWeight = 0)
            row.layoutForTest()
            val translatedHeight = row.height
            assertTrue(row.contentDescription.contains("TRANSLATION"))
            assertTrue(row.setAnnotations(translation = false, pronunciation = true))
            row.layoutForTest()
            val readingHeight = row.height
            assertTrue(row.contentDescription.contains("reading"))
            assertFalse(row.contentDescription.contains("TRANSLATION"))
            assertTrue(row.setAnnotations(translation = true, pronunciation = true))
            row.layoutForTest()
            assertTrue(row.height > maxOf(translatedHeight, readingHeight))
        }
    }

    @Test
    fun annotationInkStaysAtAmllThirtyPercentWhileTheMainTextIsSwept() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val line = LyricLine(
                1_000L,
                2_000L,
                LyricVoice(
                    text = "MAIN",
                    tokens = listOf(LyricToken(1_000L, 2_000L, "MAIN")),
                    translation = "TRANSLATION ".repeat(12),
                    pronunciation = "READING ".repeat(12),
                ),
            )
            val row = LyricInkView(host.get()).apply {
                bind(line, timing = "Word", credits = "", attribution = "", interlude = false,
                    translation = true, pronunciation = true, fontWeight = 0)
                measure(
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                layout(0, 0, measuredWidth, measuredHeight)
                reduceMotion = true
                setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
            }

            val pixels = row.frame(2_000L).pixels()
            val alphas = IntArray(256)
            for (color in pixels) alphas[Color.alpha(color)]++

            // The completed main word reaches full coverage. Translation and romanization are
            // separate, unswept sublines and keep the CSS opacity of 0.3.
            assertTrue("main lyric pixel was not fully bright", alphas[255] > 0)
            val annotationPixels = (74..79).sumOf { alphas[it] }
            assertTrue("translation/romanization was not painted near 30% opacity", annotationPixels > 0)
        }
    }

    private fun annotationSong() = LyricSong(
        timing = "Word",
        duration = 3_000L,
        lines = listOf(
            LyricLine(
                1_000L,
                2_000L,
                LyricVoice(
                    text = "MAIN",
                    tokens = listOf(LyricToken(1_000L, 2_000L, "MAIN")),
                    translation = "TRANSLATION",
                    pronunciation = "READING",
                ),
            ),
        ),
    )

    private fun NativeLyricsView.layoutForTest() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        layoutImmediately()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
    }

    private fun NativeLyricsView.layoutImmediately() {
        measure(
            View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, 680, 1_000)
    }

    private fun LyricInkView.layoutForTest() {
        measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun NativeLyricsView.firstRow() =
        checkNotNull(findViewHolderForAdapterPosition(0)).itemView as LyricInkView

    private fun NativeLyricsView.advanceFrame(ms: Long) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
        NativeLyricsView::class.java.getDeclaredMethod("updateFrame", Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(this, false)
    }

    private fun LyricInkView.frame(time: Long): Bitmap {
        setTime(time)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            .also { draw(Canvas(it)) }
    }

    private fun Bitmap.pixels(): IntArray =
        IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
}
