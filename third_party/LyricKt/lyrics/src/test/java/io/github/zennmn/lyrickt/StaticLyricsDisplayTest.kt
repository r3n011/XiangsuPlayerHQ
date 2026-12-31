package io.github.zennmn.lyrickt

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.StaticLayout
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StaticLyricsDisplayTest {
    @Test
    fun blanksAndExplicitBreaksShareOneParagraphMarginAcrossReflows() {
        val blankVoice = LyricVoice(" \t", listOf(LyricToken(0, 0, "　")), "\n", " ")
        val blank = LyricLine(0, 0, blankVoice, background = blankVoice)
        val first = LyricLine(0, 0, LyricVoice(tokens = listOf(LyricToken(0, 0, "first"))))
        val second = LyricLine(0, 0, LyricVoice(translation = "second"))
        val third = LyricLine(0, 0, LyricVoice(), background = LyricVoice(pronunciation = "third"))
        val fourth = LyricLine(0, 0, LyricVoice("fourth"))
        val fifth = LyricLine(0, 0, LyricVoice("fifth"), sectionBreakBefore = true)
        val song = LyricSong(lines = listOf(blank, blank, first, blank, second, third, blank, blank,
            fourth, fifth, blank, blank), credits = listOf("writer"))
        val prepared = NativeLyricsView.prepareSong(song)
        assertEquals(listOf(first, second.copy(sectionBreakBefore = true), third, fourth.copy(sectionBreakBefore = true),
            fifth), prepared.document.lines)
        assertTrue(NativeLyricsView.prepareSong(LyricSong(lines = listOf(blank, blank))).rows.isEmpty())
        for (timing in listOf("Line", "Word")) {
            assertEquals(song.lines.size, NativeLyricsView.prepareSong(song.copy(timing = timing)).document.lines.size)
        }

        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            view.showAnnotations(translation = true, pronunciation = true)
            view.setPreparedSong(prepared)
            view.layoutForTest()
            fun margins() = (0 until view.adapter!!.itemCount).map { view.row(it).layoutParams as ViewGroup.MarginLayoutParams }
            fun assertMargins(tops: List<Int>, spacing: Int) {
                val params = margins()
                assertEquals(tops.map { view.dp(it) }, params.map { it.topMargin })
                assertEquals(List(tops.size - 1) { view.dp(spacing) } + 0, params.map { it.bottomMargin })
            }
            assertMargins(listOf(0, 18, 0, 18, 18, 18), 14)
            assertEquals("third", view.row(2).blocks().single().layout.text.toString())
            view.setTypography(LyricTypography(lineSpacingDp = 10f, lineSpacingOffsetDp = 2f))
            view.layoutForTest()
            assertMargins(listOf(0, 18, 0, 18, 18, 18), 12)
            view.replaceSong(song.copy(lines = listOf(blank, first, second, third, blank, fourth, fifth)))
            view.layoutForTest()
            assertMargins(listOf(0, 0, 0, 18, 18, 18), 12)
            view.replaceSong(song.copy(lines = listOf(blank)))
            view.layoutForTest()
            assertMargins(listOf(0), 12)
        }
    }

    @Test
    fun bothViewportsClearTheTopFadeAndKeepFooterSpaceAboveTheObstruction() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val song = LyricSong(lines = List(60) { LyricLine(0, 0, LyricVoice("MMMM line $it")) })
            for (focus in listOf(null, 250f)) for (fade in listOf(true, false)) {
                val view = NativeLyricsView(host.get(), applyViewportFade = fade)
                view.setViewport(focus, LyricTypography(leftContentInsetDp = 0f))
                view.setSong(song)
                view.layoutForTest()
                val fadeEnd = ceil(view.height * .1f).toInt()
                val top = if (fade) maxOf(view.dp(24), fadeEnd) else view.dp(24)
                assertEquals(top, view.paddingTop)
                assertEquals(top, view.row(0).top)
                assertEquals(view.dp(32), view.paddingBottom)
                view.resetFrameWorkCountersForTest()
                view.frame()
                assertEquals(0L, view.frameWorkCountersForTest().fadeLayers)

                // Put the first row inside the top strip while the next row touches the left edge.
                view.scrollBy(0, top / 2)
                val frame = view.frame()
                fun rowMatchesFrame(index: Int): Boolean {
                    val row = view.row(index)
                    return row.frame().sameAs(Bitmap.createBitmap(frame, 0, row.top, row.width, row.height))
                }
                assertEquals(fade, view.frameWorkCountersForTest().fadeLayers > 0)
                assertEquals(!fade, rowMatchesFrame(0))
                assertTrue(rowMatchesFrame(2))

                for (obstruction in listOf(79.6f, 0f)) {
                    view.setBottomObstruction(obstruction)
                    view.layoutForTest()
                    view.scrollBy(0, view.height * 50)
                    val expected = obstruction.roundToInt() + view.dp(32)
                    assertEquals(expected, view.paddingBottom)
                    assertEquals(view.height - expected, view.row(song.lines.lastIndex).bottom)
                }
            }
        }
    }

    @Test
    fun multilineLeadUsesTheScaledStaticLineHeight() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            view.setSong(LyricSong(lines = listOf(LyricLine(0, 0, LyricVoice("MAIN\nAGAIN")))))
            for (offset in listOf(0f, -5f, 10f)) {
                view.setTypography(LyricTypography(textSizeOffsetSp = offset))
                view.layoutForTest()
                val layout = view.row(0).blocks().single().layout
                val natural = layout.paint.fontMetricsInt.run { descent - ascent }
                val expected = maxOf(natural, view.sp(26f * (20f + offset) / 20f).roundToInt())
                assertEquals(expected, layout.getLineBaseline(1) - layout.getLineBaseline(0))
            }
        }
    }

    @Test
    fun leadBackingAnnotationsAndCreditsUseTheirStaticMetricsAndInk() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            view.setSong(LyricSong(lines = listOf(LyricLine(0, 0,
                LyricVoice("MAIN", translation = "TRANSLATION", pronunciation = "READING"),
                background = LyricVoice("HARMONY", translation = "TRANSLATION", pronunciation = "READING"))),
                credits = listOf("Writer")))
            view.showAnnotations(translation = true, pronunciation = true)
            view.layoutForTest()
            val row = view.row(0)
            val footer = view.row(1)
            val blocks = row.blocks() + footer.blocks()
            val bodyImage = row.frame()
            val footerImage = footer.frame()
            val sizes = listOf(20f, 15f, 15f, 16f, 13f, 13f, 14f)
            val weights = listOf(600, 500, 500, 500, 500, 500, 400)
            val alphas = listOf(224, 153, 153, 153, 115, 115, 115)
            val gaps = listOf(0, 4, 4, 8, 3, 3, 0)
            assertEquals(sizes.size, blocks.size)
            for ((i, block) in blocks.withIndex()) {
                val layout = block.layout
                assertEquals(view.sp(sizes[i]), layout.paint.textSize, .01f)
                assertEquals(weights[i], layout.paint.typeface.weight)
                assertEquals(alphas[i], layout.paint.alpha)
                assertEquals(view.dp(24), block.x)
                assertEquals(view.width - 2 * view.dp(24), layout.width)
                val priorBottom = if (i == 0 || i == 6) 0 else blocks[i - 1].bottom
                assertEquals(view.dp(gaps[i]), block.y - priorBottom)
                if (i in listOf(1, 2, 4, 5)) {
                    assertEquals(-32f / 2048f, layout.paint.letterSpacing, .00001f)
                    assertEquals(0xebebf5, layout.paint.color and 0xffffff)
                }
                val bitmap = if (i == 6) footerImage else bodyImage
                val pixels = IntArray(bitmap.width * layout.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, block.y, bitmap.width, layout.height)
                assertEquals("ink for block $i", alphas[i].toDouble(), pixels.maxOf(Color::alpha).toDouble(), 1.0)
            }
            assertEquals(view.dp(4), row.height - blocks[5].bottom)
            assertEquals(view.dp(36), footer.top - row.top - blocks[5].bottom)

            val custom = LyricTypography(backgroundTextSizeSp = 18f, translationTextSizeSp = 18f,
                pronunciationTextSizeSp = 16f, textSizeOffsetSp = 10f, leftContentInsetDp = 11f, rightContentInsetDp = 17f)
            view.setTypography(custom)
            view.setFontWeight(800)
            view.layoutForTest()
            val changed = view.row(0).blocks() + view.row(1).blocks()
            assertEquals(listOf(30f, 27f, 24f, 27f, 27f, 24f, 21f).map { view.sp(it) },
                changed.map { it.layout.paint.textSize })
            assertEquals(listOf(800, 800), listOf(changed[0], changed[3]).map { it.layout.paint.typeface.weight })
            for (block in changed) {
                assertEquals(view.dp(11), block.x)
                assertEquals(view.width - view.dp(11) - view.dp(17), block.layout.width)
            }
            view.setTypography(custom.copy(inheritBackgroundAnnotationSizes = false))
            view.layoutForTest()
            assertEquals(listOf(view.sp(19.5f), view.sp(19.5f)),
                view.row(0).blocks().takeLast(2).map { it.layout.paint.textSize })
        }
    }

    private fun NativeLyricsView.row(position: Int) =
        checkNotNull(findViewHolderForAdapterPosition(position)).itemView as LyricInkView

    private fun NativeLyricsView.layoutForTest() {
        val width = 680
        val height = 703
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, height)
    }

    private fun View.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun View.sp(value: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
    private fun View.frame() = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    private data class Block(val layout: StaticLayout, val x: Int, val y: Int) {
        val bottom get() = y + layout.height
    }

    private fun LyricInkView.blocks(): List<Block> {
        val blocks = javaClass.getDeclaredField("blocks").apply { isAccessible = true }.get(this) as List<*>
        return blocks.filterNotNull().map { block ->
            fun field(name: String) = block.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(block)
            Block(field("layout") as StaticLayout, (field("x") as Float).roundToInt(), (field("y") as Float).roundToInt())
        }
    }
}
