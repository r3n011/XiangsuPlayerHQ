package io.github.zennmn.lyrickt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.text.StaticLayout
import android.util.TypedValue
import android.view.View.MeasureSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ContiguousReadingSweepTest {
    @Test
    fun bothInlineLayersKeepMonotonicInkAtTheHandoff() {
        val row = inlineRow(LyricLine(
            1_000L,
            2_000L,
            LyricVoice(
                text = "別々",
                tokens = listOf(
                    LyricToken(1_000L, 1_500L, "別", pronunciation = "betsu"),
                    LyricToken(1_500L, 2_000L, "々", pronunciation = "betsu"),
                ),
            ),
        ))

        val readings = row.inkBounds(pronunciation = true)
        assertEquals("the fixture must draw both readings as separate timed cells", 2, readings.size)
        val readingEm = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, READING_SIZE_SP, row.resources.displayMetrics)
        val gap = readings[1].left - readings[0].right
        assertTrue("adjacent wide readings ran together: advance gap was $gap px", gap >= readingEm * .25f)

        val bitmap = row.frame(1_500L)
        val resting = row.frame(0L)
        val after = row.frame(1_525L)
        for ((first, second) in listOf(row.inkBounds(pronunciation = false), readings)) {
            val firstTrailing = bitmap.peakAlpha(first, from = .80f, to = 1f)
            val secondLeading = bitmap.peakAlpha(second, from = 0f, to = .20f)
            assertTrue("handoff relit from $firstTrailing to $secondLeading",
                secondLeading <= firstTrailing + ALPHA_TOLERANCE)
            assertTrue(secondLeading > resting.peakAlpha(second, 0f, .20f))
            assertTrue(after.peakAlpha(second, 0f, .20f) >= secondLeading)
            assertNonIncreasingAcross(bitmap, first)
            assertNonIncreasingAcross(bitmap, second)
        }
    }

    @Test
    fun inlineReadingCentersOnLettersInsideAnOpeningOrClosingQuote() {
        val row = inlineRow(LyricLine(1_000L, 2_000L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 1_500L, "「天地", pronunciation = "ai"),
            LyricToken(1_500L, 2_000L, "天地」", pronunciation = "ai"),
        ))))
        val body = row.inkBounds(pronunciation = false)
        val readings = row.inkBounds(pronunciation = true)
        assertEquals(2, body.size)
        assertEquals(2, readings.size)
        assertTrue("the opening quote should shift the reading toward the letters",
            readings[0].centerX() > body[0].centerX() + body[0].width() * .06f)
        assertTrue("the closing quote should shift the reading toward the letters",
            readings[1].centerX() < body[1].centerX() - body[1].width() * .06f)
    }

    @Test
    fun inlineReadingIgnoresUnicodePunctuationAndSymbolsAcrossScripts() {
        data class Case(
            val text: String,
            val letterStart: Int,
            val letterEnd: Int,
            val reading: String = "ai",
            val readingStart: Int = 0,
            val readingEnd: Int = reading.length,
        )
        val cases = listOf(
            Case("!天地", 1, 3),
            Case("天地?", 0, 2),
            Case("“天地", 1, 3),
            Case("‘天地", 1, 3),
            Case("《天地", 1, 3),
            Case("天地～", 0, 2),
            Case("天地〜", 0, 2),
            Case("—天地", 1, 3),
            Case("·天地", 1, 3),
            Case("・天地", 1, 3),
            Case("♪天地", 1, 3),
            Case("天地♫", 0, 2),
            Case("🎵天地", 2, 4),
            Case("「爱」!", 1, 2),
            Case("爱！", 0, 1, reading = "ai!", readingStart = 0, readingEnd = 2),
        )
        for (case in cases) {
            val row = inlineRow(LyricLine(1_000L, 2_000L, LyricVoice(tokens = listOf(
                LyricToken(1_000L, 2_000L, case.text, pronunciation = case.reading),
            ))))
            val body = row.blocks().single { field(it, "pronunciation") == false }
            val reading = row.blocks().single { field(it, "pronunciation") == true }
            assertEquals(
                "misaligned reading for ${case.text} / ${case.reading}",
                body.selectionCenterX(case.letterStart, case.letterEnd),
                reading.selectionCenterX(case.readingStart, case.readingEnd),
                .5f,
            )
        }
    }

    @Test
    fun inlineReadingStripsSpacesAndAutospaceGapsBetweenPunctuationAndText() {
        val cases = listOf(
            Triple("「 爱", 2, 3),
            Triple("爱 ！", 0, 1),
            Triple("123～", 0, 3),
        )
        for ((text, start, end) in cases) {
            val row = inlineRow(LyricLine(1_000L, 2_000L, LyricVoice(tokens = listOf(
                LyricToken(1_000L, 2_000L, text, pronunciation = "ai"),
            ))))
            val body = row.blocks().single { field(it, "pronunciation") == false }
            val reading = row.blocks().single { field(it, "pronunciation") == true }
            if (text == "123～") {
                val layout = field(body, "layout") as StaticLayout
                assertTrue(layout.text.contains(LyricTextAutospace.GAP_CHAR))
            }
            assertEquals(
                "space or autospace gap stopped edge stripping for $text",
                body.selectionCenterX(start, end),
                reading.selectionCenterX(0, 2),
                .5f,
            )
        }
    }

    @Test
    fun inlineReadingPreservesCombiningMarksAndModifierLetters() {
        val edgeCheck = LyricInkView::class.java
            .getDeclaredMethod("hasInlineAlignmentEdges", CharSequence::class.java)
            .apply { isAccessible = true }
        val row = inlineRow(LyricLine(1_000L, 5_000L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 2_000L, "カー", pronunciation = "ka"),
            LyricToken(2_000L, 3_000L, "別々", pronunciation = "bb"),
            LyricToken(3_000L, 4_000L, "「か\u3099」!", pronunciation = "ga"),
            LyricToken(4_000L, 5_000L, "(e\u0301)!", pronunciation = "e"),
        ))))
        for (preserved in listOf("か\u3099", "e\u0301", "カー", "別々")) {
            assertEquals("must not treat $preserved edges as strippable", false, edgeCheck.invoke(row, preserved))
        }
        val bodies = row.blocks().filter { field(it, "pronunciation") == false }
        val readings = row.blocks().filter { field(it, "pronunciation") == true }
        assertEquals(bodies[0].selectionCenterX(0, 2), readings[0].selectionCenterX(0, 2), .5f)
        assertEquals(bodies[1].selectionCenterX(0, 2), readings[1].selectionCenterX(0, 2), .5f)
        assertEquals(bodies[2].selectionCenterX(1, 3), readings[2].selectionCenterX(0, 2), .5f)
        assertEquals(bodies[3].selectionCenterX(1, 3), readings[3].selectionCenterX(0, 1), .5f)
    }

    @Test
    fun rubyCentersOnLettersInsidePunctuationAndKeepsColumnSweepAligned() {
        val line = LyricLine(1_000L, 4_000L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 3_000L, "「漢字", ruby = listOf(
                LyricRuby("かん", 1_000L, 1_800L),
                LyricRuby("じ", 1_800L, 3_000L),
            )),
            LyricToken(3_000L, 4_000L, "漢字」", ruby = listOf(LyricRuby("かんじ"))),
        )))
        val row = LyricInkView(RuntimeEnvironment.getApplication()).apply {
            setTypography(LyricTypography(mainTextSizeSp = 34f, pronunciationTextSizeSp = READING_SIZE_SP))
            bind(line, timing = "Word", credits = "", attribution = "", interlude = false,
                translation = false, pronunciation = false, fontWeight = 0)
            reduceMotion = true
            setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
            measureAndLayout(720)
        }
        val blocks = row.blocks()
        val (firstRuby, firstBody, secondRuby, secondBody) = blocks
        assertEquals(firstBody.selectionCenterX(1, 3), firstRuby.selectionCenterX(0, 3), .5f)
        assertEquals(secondBody.selectionCenterX(0, 2), secondRuby.selectionCenterX(0, 3), .5f)

        val firstRubyX = field(firstRuby, "x") as Float
        val firstRubyLayout = field(firstRuby, "layout") as StaticLayout
        val firstRubyScale = field(firstRuby, "scaleX") as Float
        val firstBodyX = field(firstBody, "x") as Float
        val firstBodyLayout = field(firstBody, "layout") as StaticLayout
        val firstBodyScale = field(firstBody, "scaleX") as Float
        assertTrue(firstRubyX >= firstBodyX - .5f)
        assertTrue(firstRubyX + firstRubyLayout.width * firstRubyScale <= firstBodyX + firstBodyLayout.width * firstBodyScale + .5f)

        // With sharesColumn active, both ruby and base share the exact sweep front at the ruby note seam.
        val sample = row.sweepTrack().sample(1_800L).copy(featherOffset = 0f)
        val rubySweep = field(firstRuby.singleBand(), "sweep") as LyricSweepBand
        val bodySweep = field(firstBody.singleBand(), "sweep") as LyricSweepBand
        val expectedSeam = firstRubyX + firstRubyLayout.getPrimaryHorizontal(2) * firstRubyScale
        val rubyFront = firstRubyX + rubySweep.center(sample) * firstRubyScale
        val bodyFront = firstBodyX + bodySweep.center(sample) * firstBodyScale
        assertEquals(expectedSeam, rubyFront, .5f)
        assertEquals(rubyFront, bodyFront, .5f)
    }

    @Test
    fun untimedPunctuationJoinsTheBodySweepWithoutLengtheningTheReadingSweep() {
        val row = inlineRow(LyricLine(1_000L, 2_000L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 1_500L, "天", pronunciation = "tian"),
            LyricToken(0L, 0L, "！", spaceAfter = true),
            LyricToken(1_500L, 2_000L, "地", pronunciation = "di"),
        ))))
        val body = row.inkBounds(pronunciation = false)
        val reading = row.inkBounds(pronunciation = true)
        assertEquals(3, body.size)
        assertEquals(2, reading.size)
        assertEquals(body[0].width() + body[1].width(), row.sweepTrack().sample(1_500L).distance, .01f)
        assertEquals(reading[0].width(), row.sweepTrack(pronunciation = true).sample(1_500L).distance, .01f)
        assertEquals(body[1].right, row.sweepCenters(1_500L, pronunciation = false)[1], .01f)
        assertEquals(body[2].left, row.sweepCenters(1_500L, pronunciation = false)[2], .01f)
    }

    @Test
    fun eachInlineLayerSweepsItsOwnInkWidthOnTheSameWordBoundaries() {
        val line = LyricLine(1_000L, 3_000L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 2_000L, "短 ", pronunciation = " longromanization "),
            LyricToken(2_000L, 3_000L, "longoriginal", pronunciation = " a "),
        )))
        for (layout in InlinePronunciationLayout.entries) {
            val row = inlineRow(line, layout)
            assertNotSame(row.sweepTrack(), row.sweepTrack(pronunciation = true))
            val body = row.inkBounds(pronunciation = false)
            val reading = row.inkBounds(pronunciation = true)
            assertTrue(body.first().width() < reading.first().width())
            assertTrue(body.last().width() > reading.last().width())
            for (pronunciation in listOf(false, true)) {
                val track = row.sweepTrack(pronunciation)
                val (first, second) = if (pronunciation) reading else body
                assertEquals(0f, track.sample(1_000L).distance, .01f)
                assertEquals(first.width() * .5f, track.sample(1_500L).distance, .01f)
                assertEquals(first.width(), track.sample(2_000L).distance, .01f)
                assertEquals(first.width() + second.width() * .5f, track.sample(2_500L).distance, .01f)
                assertEquals(first.width() + second.width(), track.sample(3_000L).distance, .01f)
                val (end, begin) = row.sweepCenters(2_000L, pronunciation)
                assertEquals(first.right, end, .01f)
                assertEquals(second.left, begin, .01f)
            }
        }
    }

    @Test
    fun splitLatinAndMultiCharacterCjkProjectOnePredictionIntoBothLayers() {
        val line = LyricLine(1_000, 3_200, LyricVoice(tokens = listOf(
            LyricToken(1_000, 1_600, "To", pronunciation = "tə"),
            LyricToken(1_670, 2_080, "night", spaceAfter = true, pronunciation = "naɪt"),
            LyricToken(2_200, 3_200, "星光", pronunciation = "xīng guāng"),
        )))
        for (layout in InlinePronunciationLayout.entries) {
            val row = inlineRow(line, layout, width = 460)
            val body = row.sweepTrack()
            val reading = row.sweepTrack(pronunciation = true)
            for (at in listOf(1_640L, 1_670L, 2_140L, 2_200L)) {
                val lead = body.sample(at, anticipate = true)
                val projected = reading.sample(at, follow = lead)
                assertTrue(lead.distance > body.sample(at).distance)
                assertTrue(projected.distance > reading.sample(at).distance)
                val start = at + lead.advanceMs.toLong()
                assertTrue(projected.distance in reading.sample(start).distance..reading.sample(start + 1).distance)
            }
            assertEquals(body.sample(3_200), body.sample(3_200, anticipate = true))
        }
    }

    @Test
    fun cjkLiftFollowsTheBodySweepInEitherAlignment() {
        val line = LyricLine(1_000L, 2_800L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 2_200L, "天地", pronunciation = " longromanization "),
            LyricToken(2_200L, 2_800L, "空", pronunciation = "sora"),
        )))
        val centered = inlineRow(line)
        val amll = inlineRow(line, InlinePronunciationLayout.AMLL)
        val centeredWord = centered.blocks().first()
        val amllWord = amll.blocks().first()
        val centeredBand = centeredWord.singleBand()
        val amllBand = amllWord.singleBand()
        val centeredSweeps = field(centeredBand, "sweep") as LyricSweepBand
        val amllSweeps = field(amllBand, "sweep") as LyricSweepBand

        assertTrue(amll.inkBounds(pronunciation = false).first().left <
            centered.inkBounds(pronunciation = false).first().left)
        assertEquals(centered.height, amll.height)
        assertEquals(centeredSweeps.halfFeather, amllSweeps.halfFeather, .01f)
        val centeredGlyphs = (field(centeredBand, "glyphs") as List<*>).filterNotNull()
        val amllGlyphs = (field(amllBand, "glyphs") as List<*>).filterNotNull()
        assertEquals(2, amllGlyphs.size)
        val centeredFirstLift = field(centeredGlyphs[0], "liftStart") as Double
        val amllFirstLift = field(amllGlyphs[0], "liftStart") as Double
        val amllSecondLift = field(amllGlyphs[1], "liftStart") as Double
        assertEquals(centeredFirstLift, amllFirstLift, .01)
        assertTrue(amllFirstLift < amllSecondLift)
        val firstWidth = field(amllGlyphs[0], "width") as Float
        assertEquals(firstWidth, amll.sweepTrack().sample(1_600L).distance, .01f)
        assertEquals(amll.sweepTrack().firstTimeAt(firstWidth, amllSweeps.halfFeather * 2f)!!, amllSecondLift, .01)
        assertEquals(centeredGlyphs.map { field(it, "liftDuration") }, amllGlyphs.map { field(it, "liftDuration") })
    }

    @Test
    fun inlineReadingsOnlyMoveTheOriginalBreakWhenTheyOverflow() {
        val line = LyricLine(1_000L, 2_800L, LyricVoice(tokens = List(6) { i ->
            val start = 1_000L + i * 300L
            LyricToken(start, start + 300L, "天", spaceAfter = i < 5,
                pronunciation = if (i == 0) "mmmmmm" else "i")
        }))
        for (mode in InlinePronunciationLayout.entries) {
            val row = inlineRow(line, mode, readingSize = 16f)
            val cells = row.lyricRows(false).single()
            val step = cells[2].bounds.left - cells[1].bounds.left
            val fit = (row.contentInset * 2 + step * 5).toInt()
            val narrow = (row.contentInset * 2 + step * 4).toInt()
            fun wrap(reading: Boolean, width: Int): List<Int> {
                row.setAnnotations(false, reading)
                row.measureAndLayout(width)
                val body = row.lyricRows(false)
                if (reading) {
                    assertEquals(body.map { it.size }, row.lyricRows(true).map { it.size })
                    assertTrue(row.lyricRows(true).flatten().all { it.bounds.right <= width - row.contentInset + 1f })
                }
                return body.map { it.size }
            }
            assertEquals(listOf(3, 3), wrap(false, fit))
            assertEquals(listOf(3, 3), wrap(true, fit))
            assertEquals(listOf(2, 4), wrap(true, narrow))
            assertEquals(listOf(3, 3), wrap(false, narrow))
            assertEquals(listOf(3, 3), wrap(true, fit))
        }
    }

    @Test
    fun wrappingAtAPausePreservesBothSweepTracksAndTheNextLift() {
        fun line(gap: Long) = LyricLine(1_000L, 2_800L + gap, LyricVoice(tokens = List(6) { i ->
            val begin = 1_000L + i * 300L + if (i < 2) 0L else gap
            LyricToken(begin, begin + 300L, "天", spaceAfter = i < 5, pronunciation = "tian")
        }))
        val row = inlineRow(line(500L)).apply { reduceMotion = false }
        val cells = row.lyricRows(false).single()
        val advance = cells[1].bounds.left - cells[0].bounds.left
        val width = (row.contentInset * 2 + advance * 4).toInt()
        val continuous = inlineRow(line(0L), width = width)
        assertEquals(listOf(3, 3), continuous.lyricRows(false).map { it.size })

        val body = row.sweepTrack()
        val reading = row.sweepTrack(pronunciation = true)
        row.measureAndLayout(width)
        for (annotation in listOf(false, true)) {
            assertEquals(listOf(2, 4), row.lyricRows(annotation).map { it.size })
            val track = row.sweepTrack(annotation)
            val wide = if (annotation) reading else body
            for (time in 1_000L..3_300L step 50L) assertEquals(wide.sample(time), track.sample(time))
            assertEquals(track.sample(1_600L), track.sample(2_099L))
        }
        val next = row.blocks().filter { field(it, "pronunciation") == false }[2]
        val glyph = checkNotNull((field(next.singleBand(), "glyphs") as List<*>).single())
        assertEquals(2_100.0, field(glyph, "liftStart") as Double, .01)
    }

    @Test
    fun inlineCjkAfterSilentGapDoesNotLiftBeforeItsOwnStart() {
        val line = LyricLine(1_000L, 8_600L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 2_000L, "天地", pronunciation = "tiandi"),
            LyricToken(5_000L, 5_600L, "空", pronunciation = "sora"),
            LyricToken(8_000L, 8_600L, "星海", pronunciation = "xinghai"),
        )))
        val row = inlineRow(line).apply { reduceMotion = false }
        val bodyBlocks = row.blocks().filter { field(it, "pronunciation") == false }
        assertEquals(3, bodyBlocks.size)

        val secondGlyph = ((field(bodyBlocks[1].singleBand(), "glyphs") as List<*>).single())!!
        assertEquals(5_000.0, field(secondGlyph, "liftStart") as Double, .01)

        val thirdGlyphs = (field(bodyBlocks[2].singleBand(), "glyphs") as List<*>).filterNotNull()
        assertEquals(2, thirdGlyphs.size)
        assertEquals(8_000.0, field(thirdGlyphs[0], "liftStart") as Double, .01)
        assertTrue((field(thirdGlyphs[1], "liftStart") as Double) > 8_000.0)

        // During the silent gap [2000, 5000], the second span must stay resting without lifting.
        val secondBounds = row.inkBounds(pronunciation = false)[1]
        fun cropSecond(time: Long): Bitmap {
            val full = row.frame(time)
            val left = (secondBounds.left - 4f).toInt().coerceIn(0, full.width - 1)
            val top = (secondBounds.top - 12f).toInt().coerceIn(0, full.height - 1)
            val width = (secondBounds.width() + 8f).toInt().coerceIn(1, full.width - left)
            val height = (secondBounds.height() + 16f).toInt().coerceIn(1, full.height - top)
            return Bitmap.createBitmap(full, left, top, width, height)
        }
        assertTrue(cropSecond(2_000L).sameAs(cropSecond(3_500L)))
        assertTrue(!cropSecond(3_500L).sameAs(cropSecond(5_300L)))
    }

    @Test
    fun projectSweepNeverPullsInlineCjkLiftEarlierThanTokenBeginOnSubUlpSeam() {
        val line = LyricLine(1_000L, 5_600L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 2_000L, "天", pronunciation = "tian"),
            LyricToken(5_000L, 5_600L, "空", pronunciation = "sora"),
        )))
        val row = inlineRow(line)
        val bodyBlocks = row.blocks().filter { field(it, "pronunciation") == false }
        val firstBlock = bodyBlocks[0]
        val secondBlock = bodyBlocks[1]
        val firstWidth = (field(checkNotNull(field(firstBlock.singleBand(), "inkBounds")), "width") as Float) *
            (field(firstBlock, "scaleX") as Float)

        val timedCellClass = Class.forName("io.github.zennmn.lyrickt.LyricInkView\$TimedCell")
        val blockClass = Class.forName("io.github.zennmn.lyrickt.LyricInkView\$Block")
        val cell = timedCellClass.getDeclaredConstructor(
            blockClass, blockClass, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType,
        ).apply { isAccessible = true }.newInstance(secondBlock, null, 0f, 0f)
        timedCellClass.getDeclaredField("distance").apply { isAccessible = true }
            .setFloat(cell, Math.nextDown(firstWidth))

        val glyph = ((field(secondBlock.singleBand(), "glyphs") as List<*>).single())!!
        glyph.javaClass.getDeclaredField("liftStart").apply { isAccessible = true }.setDouble(glyph, 5_000.0)
        row.javaClass.getDeclaredMethod(
            "projectSweep", timedCellClass, LyricSweepTrack::class.java, Float::class.javaObjectType, Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }.invoke(row, cell, row.sweepTrack(), null, true)

        assertEquals(5_000.0, field(glyph, "liftStart") as Double, .01)
    }

    @Test
    fun rubyAndItsBaseStayTogetherWhenTheReadingMoves() {
        val line = LyricLine(1_000L, 2_200L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 2_200L, "漢", pronunciation = "longromanization", ruby = listOf(
                LyricRuby("よみ", 1_000L, 1_400L),
                LyricRuby("かな", 1_400L, 2_200L),
            )),
        )))
        val centered = inlineRow(line)
        val amll = inlineRow(line, InlinePronunciationLayout.AMLL)
        val (ruby, body) = amll.blocks()
        val (centeredRuby, centeredBody) = centered.blocks()
        val bodyShift = (field(body, "x") as Float) - (field(centeredBody, "x") as Float)
        val rubyShift = (field(ruby, "x") as Float) - (field(centeredRuby, "x") as Float)

        assertTrue(bodyShift < 0f)
        assertEquals(bodyShift, rubyShift, .01f)
        val (rubyBounds, bodyBounds) = amll.inkBounds(pronunciation = false)
        val track = amll.sweepTrack()
        val reading = amll.sweepTrack(pronunciation = true)
        assertEquals(bodyBounds.width() * .5f, track.sample(1_400L).distance, .01f)
        assertEquals(amll.inkBounds(pronunciation = true).single().width() / 3f, reading.sample(1_400L).distance, .01f)
        val atRubyBoundary = track.sample(1_400L).copy(featherOffset = 0f)
        val rubySweep = field(ruby.singleBand(), "sweep") as LyricSweepBand
        assertEquals(rubyBounds.centerX(), (field(ruby, "x") as Float) + rubySweep.center(atRubyBoundary), .01f)
    }

    @Test
    fun inlineReadingContinuesThroughItsBandsBeforeTheNextWord() {
        val row = inlineRow(LyricLine(1_000L, 3_000L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 2_200L, "漢", pronunciation = "first\nsecond", ruby = listOf(LyricRuby("かな"))),
            LyricToken(2_200L, 3_000L, "次", pronunciation = "next"),
        ))))
        val reading = row.blocks().first { field(it, "pronunciation") == true }
        val (first, second) = (field(reading, "bands") as List<*>).filterNotNull()
        val firstWidth = field(checkNotNull(field(first, "inkBounds")), "width") as Float
        val secondBounds = checkNotNull(field(second, "inkBounds"))
        val secondWidth = field(secondBounds, "width") as Float
        val secondLeft = field(secondBounds, "left") as Float
        val track = row.sweepTrack(pronunciation = true)
        val sample = track.sample(2_200L)
        assertEquals(firstWidth + secondWidth, sample.distance, .01f)
        val secondSweep = field(second, "sweep") as LyricSweepBand
        assertEquals(secondLeft + secondWidth, secondSweep.center(sample), .01f)
        assertTrue(secondSweep.center(track.sample(2_100L)) < secondLeft + secondWidth)
    }

    @Test
    fun overwideCjkSpanAndItsTrailingWordFlowTogetherAndBothSweep() {
        val row = flowRow(longCjkLine(duetRightAligned = false))
        val body = row.lyricRows(pronunciation = false)
        val reading = row.lyricRows(pronunciation = true)

        assertEquals(2, body.size)
        assertEquals(2, reading.size)
        assertEquals("上", body.last().last().text)
        assertEquals("shang", reading.last().last().text)
        assertEquals(LONG_CJK + "上", body.flatten().joinToString("") { it.text })
        assertEquals("$LONG_READING shang", reading.flatten().joinToString(" ") { it.text })
        assertTrue(row.contentDescription.contains("$LONG_READING shang"))
        assertAbove(body, reading)
        assertRowEdges(body + reading, row.contentInset, rightAligned = false)
        assertSweepProgress(row, body.first().first().bounds, body.last().last().bounds)
        assertSweepProgress(row, reading.first().first().bounds, reading.last().last().bounds)

        row.measureAndLayout(1000)
        assertNotSame(row.sweepTrack(), row.sweepTrack(pronunciation = true))
    }

    @Test
    fun rightDuetAlignsBothFlowsToTheRightInset() {
        val row = flowRow(longCjkLine(duetRightAligned = true))
        val body = row.lyricRows(pronunciation = false)
        val reading = row.lyricRows(pronunciation = true)

        assertEquals(2, body.size)
        assertEquals(2, reading.size)
        assertAbove(body, reading)
        assertRowEdges(body + reading, row.width - row.contentInset, rightAligned = true)
    }

    @Test
    fun overwideRubyAndBaseKeepSourceOffsetsAcrossPlannedBreaks() {
        val base = "风吹过了远处的山坡和田野"
        val reading = "かぜがふきとおるとおくのおかとひろいのはら".repeat(2)
        val token = LyricToken(1_000L, 3_000L, base, ruby = listOf(
            LyricRuby(reading.take(10), 1_000L, 1_500L),
            LyricRuby(reading.drop(10), 1_500L, 3_000L),
        ))
        val row = flowRow(LyricLine(1_000L, 3_000L, LyricVoice(tokens = listOf(token))))
        for (text in listOf(base, reading)) {
            val block = row.blocks().single { field(it, "text") == text }
            val layout = field(block, "layout") as StaticLayout
            assertTrue(layout.text.contains('\n'))
            assertEquals(text, layout.text.toString().replace("\n", ""))
            assertEquals(layout.lineCount, (field(block, "bands") as List<*>).size)
        }
        val sweep = row.sweepTrack()
        val split = sweep.sample(1_500L).distance
        assertEquals(10f / reading.length, split / sweep.sample(3_000L).distance, .01f)
    }

    @Test
    fun rightDuetAlignsInternalSoftWrapsInBaseReadingAndRuby() {
        val longBase = "M".repeat(13)
        val longAnnotation = "M".repeat(26)
        val cases = listOf(
            LyricToken(1_000L, 2_000L, longBase) to longBase,
            LyricToken(1_000L, 2_000L, longBase, pronunciation = "word") to longBase,
            LyricToken(1_000L, 2_000L, "词", pronunciation = longAnnotation) to longAnnotation,
            LyricToken(1_000L, 2_000L, "词", pronunciation = "ci", ruby = listOf(LyricRuby(longAnnotation))) to longAnnotation,
        )
        for ((token, wrappedText) in cases) {
            val row = flowRow(LyricLine(1_000L, 2_000L, LyricVoice(tokens = listOf(token)),
                duetRightAligned = true, narrow = true))
            val block = row.blocks().single { field(it, "text") == wrappedText }
            val layout = field(block, "layout") as StaticLayout
            val lastLine = layout.lineCount - 1
            assertTrue("expected a soft wrap for $token", lastLine > 0)
            assertTrue("expected a visibly shorter final line for $token", layout.getLineWidth(lastLine) < layout.width - 5f)
            val edge = (field(block, "x") as Float) + layout.getLineRight(lastLine) * (field(block, "scaleX") as Float)
            assertEquals("final line edge for $token", row.width - row.contentInset, edge, 1f)
        }
    }

    @Test
    fun rtlVoiceAlsoAlignsItsLtrReadingToTheRight() {
        val tokens = listOf(
            LyricToken(1_000L, 4_000L, "مرحبا", pronunciation = LONG_READING),
            LyricToken(4_000L, 4_500L, "بكم", pronunciation = "bikum"),
        )
        val row = flowRow(LyricLine(1_000L, 4_500L, LyricVoice(text = "مرحبا بكم", tokens = tokens)))
        val body = row.lyricRows(pronunciation = false)
        val reading = row.lyricRows(pronunciation = true)

        assertAbove(body, reading)
        assertRowEdges(body + reading, row.width - row.contentInset, rightAligned = true)
    }

    @Test
    fun promotedOverwideReadingKeepsTheOriginalRightEdgeAndBothSweeps() {
        val tokens = listOf(
            LyricToken(1_000L, 4_000L, "مرحبا", spaceAfter = true, pronunciation = LONG_READING),
            LyricToken(4_000L, 4_500L, "بكم", pronunciation = "bikum"),
        )
        for (duet in listOf(null, true)) {
            val row = inlineRow(LyricLine(1_000L, 4_500L, LyricVoice(tokens = tokens), duetRightAligned = duet),
                width = 400, readingSize = 18f, pronunciationAsPrimary = true)
            val body = row.lyricRows(pronunciation = false)
            val original = row.lyricRows(pronunciation = true)
            assertTrue(body.size > 1)
            assertAbove(body, original)
            assertRowEdges(body + original, row.width - row.contentInset, rightAligned = true)
            assertEquals(listOf("بكم", "مرحبا"), original.single().map { it.text.trim() })
            val first = original.single().last().bounds
            val last = original.single().first().bounds
            assertSweepProgress(row, first, last)
            assertSweepProgress(row, body.first().first().bounds, body.last().last().bounds)
        }
    }

    @Test
    fun promotedSyllablesKeepAuthoredSpacesAndBreaksWithoutExtraColumnPadding() {
        val tokens = listOf(
            LyricToken(1_000L, 1_500L, "か", pronunciation = "ka"),
            LyricToken(1_500L, 2_000L, "な", spaceAfter = true, pronunciation = "na"),
            LyricToken(2_000L, 2_500L, "word\n", pronunciation = "word"),
            LyricToken(2_500L, 3_000L, "次", pronunciation = "next"),
        )
        val line = LyricLine(1_000L, 3_000L, LyricVoice(tokens = tokens))
        for (layout in InlinePronunciationLayout.entries) {
            val row = inlineRow(line, layout, width = 680, readingSize = 44f, pronunciationAsPrimary = true)
            val original = row.lyricRows(pronunciation = true).first()
            assertEquals(listOf("か", "な", "word"), original.map { it.text.trim() })
            val columnGap = original[1].bounds.left - original[0].bounds.right
            assertTrue("original syllables reserve extra width: $columnGap", columnGap in -1f..1f)

            row.setAnnotations(translation = false, pronunciation = false)
            row.measureAndLayout(680)
            val body = row.lyricRows(pronunciation = false)
            assertEquals(listOf(listOf("ka", "na", "word"), listOf("next")), body.map { pieces -> pieces.map { it.text } })
            val syllableGap = body[0][1].bounds.left - body[0][0].bounds.right
            val wordGap = body[0][2].bounds.left - body[0][1].bounds.right
            assertTrue("promoted syllables have an unauthored gap: $syllableGap", syllableGap in -1f..1f)
            assertTrue("authored word separator was lost: $wordGap", wordGap > 2f)
        }
    }

    @Test
    fun overwideBaseAloneSeparatesReadingsWhereverItAppears() {
        val shortWords = listOf("你" to "ni", "好" to "hao")
        for (longIndex in 0..shortWords.size) {
            val words = shortWords.toMutableList().apply { add(longIndex, LONG_CJK to "long") }
            val tokens = words.mapIndexed { index, (text, reading) ->
                LyricToken(1_000L + index * 1_000L, 2_000L + index * 1_000L, text, pronunciation = reading)
            }
            val row = flowRow(LyricLine(1_000L, 4_000L, LyricVoice(tokens = tokens)))
            val body = row.lyricRows(pronunciation = false)
            val reading = row.lyricRows(pronunciation = true)

            assertTrue(body.size > 1)
            assertAbove(body, reading)
            assertEquals(words.joinToString("") { it.first }, body.flatten().joinToString("") { it.text })
            assertEquals(words.map { it.second }, reading.single().map { it.text })
        }
    }

    @Test
    fun overwideReadingAloneKeepsSpacesBreaksAndProportionalWordTiming() {
        val longWord = "m".repeat(40)
        val tokens = listOf(
            LyricToken(1_000L, 2_000L, "前", pronunciation = "before"),
            LyricToken(2_000L, 6_100L, "中", pronunciation = "i $longWord\n\n"),
            LyricToken(6_100L, 7_000L, "后", pronunciation = "after"),
        )
        val row = flowRow(LyricLine(1_000L, 7_000L, LyricVoice(tokens = tokens)))
        val body = row.lyricRows(pronunciation = false)
        val reading = row.lyricRows(pronunciation = true)

        assertEquals(1, body.size)
        assertAbove(body, reading)
        val (before, i) = reading.first()
        assertEquals("before", before.text)
        assertEquals("i", i.text)
        assertTrue(i.bounds.left - before.bounds.right > 1f)
        val after = reading.last().single()
        assertEquals("after", after.text)
        val lastLongWordRow = reading[reading.lastIndex - 1].single()
        assertTrue(after.bounds.top - lastLongWordRow.bounds.bottom >= lastLongWordRow.bounds.height() - 1f)

        val block = row.blocks().single { field(it, "text") == longWord }
        val bands = field(block, "bands") as List<*>
        val firstBand = checkNotNull(bands.first())
        val sweep = field(firstBand, "sweep") as LyricSweepBand
        val inkBounds = checkNotNull(field(firstBand, "inkBounds"))
        val startEdge = field(inkBounds, "left") as Float
        val track = field(row, "mainReadingSweep") as LyricSweepTrack
        assertEquals(startEdge, sweep.center(track.sample(2_100L)), .01f)
        assertTrue(sweep.center(track.sample(2_050L)) < startEdge)
        assertTrue(sweep.center(track.sample(2_150L)) > startEdge)
    }

    @Test
    fun spacedMergedSpanKeepsItsFullInlineReadingWhenSegmentCountsDiffer() {
        val row = inlineRow(spacedMergedSpanLine(), readingSize = 16f)
        val body = row.lyricRows(pronunciation = false).single()
        val reading = row.lyricRows(pronunciation = true).single()

        assertEquals(listOf("想问你", "在", MERGED_TEXT, "奈", "吧"), body.map { it.text })
        assertEquals(listOf("xiang wen ni", "zai", MERGED_READING, "nai", "ba"), reading.map { it.text })
        assertAbove(listOf(body), listOf(reading))
        assertEquals(body[2].bounds.centerX(), reading[2].bounds.centerX(), 1f)
        assertNotSame(row.sweepTrack(), row.sweepTrack(pronunciation = true))

        val mergedBlock = row.blocks().single { field(it, "text") == MERGED_TEXT }
        val layout = field(mergedBlock, "layout") as StaticLayout
        val spaceWidth = layout.paint.measureText(" ")
        assertEquals(spaceWidth, body[2].bounds.left - body[1].bounds.right, 1f)
        assertEquals(2 * spaceWidth, body[3].bounds.left - body[2].bounds.right, 1f)
        assertNoEmphasis(row)
    }

    @Test
    fun promotedPronunciationNeverEmphasizesEvenWhenLongOrContiguous() {
        val promotedLine = LyricLine(1_000L, 3_900L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 2_500L, "この", spaceAfter = true, pronunciation = "kono"),
            LyricToken(2_500L, 3_200L, "好", pronunciation = "su"),
            LyricToken(3_200L, 3_900L, "き", pronunciation = "ki"),
        )))
        for (width in listOf(720, 120)) {
            assertNoEmphasis(inlineRow(promotedLine, width = width, readingSize = 18f, pronunciationAsPrimary = true))
        }

        val englishLine = LyricLine(1_000L, 2_500L, LyricVoice(tokens = listOf(LyricToken(1_000L, 2_500L, "Shine"))))
        val englishRow = inlineRow(englishLine, pronunciationAsPrimary = true)
        assertTrue("unpromoted English words should keep emphasis", englishRow.hasAnyEmphasis())
    }

    @Test
    fun overwideSpacedMergedSpanFlowsWithOtherWordsAndBothTracksSweep() {
        val row = inlineRow(spacedMergedSpanLine(), width = 244, readingSize = 16f)
        val body = row.lyricRows(pronunciation = false)
        val reading = row.lyricRows(pronunciation = true)

        assertNotNull(field(row, "mainReadingSweep"))
        assertAbove(body, reading)
        val originals = body.flatten()
        val readings = reading.flatten()
        assertEquals("想问你在哪如今只剩无奈吧", originals.joinToString("") { it.text })
        assertEquals("xiang wen ni zai $MERGED_READING nai ba", readings.joinToString(" ") { it.text })
        assertSweepProgress(row, originals.single { it.text == "哪" }.bounds, originals.single { it.text == "无" }.bounds)
        assertSweepProgress(row, readings.single { it.text == "na" }.bounds, readings.single { it.text == "wu" }.bounds)
    }

    @Test
    fun separatedKanaReadingsKeepUntimedTokensInTextOrder() {
        val longReading = "あいうえおかきくけこ".repeat(3)
        val rubyText = "まんなか"
        val tokens = listOf(
            LyricToken(1_000L, 4_000L, "始", pronunciation = longReading),
            LyricToken(0L, 0L, "間", pronunciation = "ま", ruby = listOf(LyricRuby(rubyText))),
            LyricToken(4_000L, 4_500L, "終", pronunciation = "お"),
        )
        val row = flowRow(LyricLine(1_000L, 4_500L, LyricVoice(tokens = tokens)))
        val body = row.lyricRows(pronunciation = false)
        val reading = row.lyricRows(pronunciation = true)

        assertEquals(longReading + "まお", reading.flatten().joinToString("") { it.text })
        assertEquals(2, reading.size)
        assertTrue(reading.last().size > 2)
        assertEquals(listOf("ま", "お"), reading.last().takeLast(2).map { it.text })
        assertAbove(body, reading)

        val ruby = body.flatten().single { it.text == rubyText }.bounds
        val base = body.flatten().single { it.text == "間" }.bounds
        assertTrue(ruby.width() > base.width())
        assertTrue(ruby.bottom <= base.top)
        assertEquals(base.centerX(), ruby.centerX(), 1f)
    }

    @Test
    fun shortInlineSpansStillInterleaveMainAndReadingRowsInBothLayouts() {
        val tokens = List(12) { index ->
            LyricToken(1_000L + index * 400L, 1_400L + index * 400L, "天", pronunciation = "tian")
        }
        val line = LyricLine(1_000L, 5_800L, LyricVoice(tokens = tokens))
        for (layout in InlinePronunciationLayout.entries) {
            val row = inlineRow(line, layout, width = 400)
            val body = row.lyricRows(pronunciation = false)
            val reading = row.lyricRows(pronunciation = true)
            assertEquals(2, body.size)
            assertEquals(2, reading.size)
            assertAbove(body.take(1), reading.take(1))
            assertAbove(reading.take(1), body.takeLast(1))
            assertAbove(body.takeLast(1), reading.takeLast(1))
            assertNotSame(row.sweepTrack(), row.sweepTrack(pronunciation = true))
        }
    }

    @Test
    fun overwideBackingReadingsSweepAndFitTheExpandedHeightOnEitherSide() {
        val line = longCjkLine(duetRightAligned = false).let { long ->
            long.copy(main = LyricVoice(tokens = listOf(LyricToken(1_000L, 4_500L, "主", pronunciation = "lead"))),
                background = long.main)
        }
        for (above in listOf(false, true)) {
            val row = flowRow(line, backgroundAbove = above)
            val expanded = row.measuredHeight
            val body = row.lyricRows(pronunciation = false, backing = true)
            val reading = row.lyricRows(pronunciation = true, backing = true)
            assertAbove(body, reading)
            assertNotSame(row.sweepTrack(), row.sweepTrack(pronunciation = true))
            assertNotNull(field(row, "backingReadingSweep"))
            assertEquals(expanded, field(row, "expandedContentHeight"))
            assertEquals(above, (field(row, "backgroundAboveHeightPx") as Float) > 0f)
            assertSweepProgress(row, reading.first().first().bounds, reading.last().last().bounds)

            row.setLinePresentation(emphasized = false, snap = true, now = SystemClock.uptimeMillis())
            row.measureAndLayout(400)
            assertTrue(row.measuredHeight < expanded)
            assertNull(field(row, "backingReadingSweep"))

            row.setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
            row.measureAndLayout(400)
            assertNotNull(field(row, "backingReadingSweep"))
        }
    }

    @Test
    fun inlineBackingSweepLivesThroughTheExitAndIsRebuiltOnReopening() {
        val main = LyricVoice(tokens = listOf(LyricToken(1_000L, 2_000L, "主", pronunciation = "lead")))
        val backing = LyricVoice(tokens = listOf(LyricToken(1_000L, 2_000L, "声", pronunciation = "harmony")))
        val row = inlineRow(LyricLine(1_000L, 2_000L, main, background = backing), backgroundAbove = true)
        val originalTrack = field(row, "backingReadingSweep")
        assertNotNull(originalTrack)
        row.reduceMotion = false
        row.setLinePresentation(emphasized = false, snap = false, now = SystemClock.uptimeMillis())
        assertEquals(originalTrack, field(row, "backingReadingSweep"))

        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        row.frame(1_500L)
        assertNull(field(row, "backingReadingSweep"))
        assertNotNull(field(row, "mainReadingSweep"))

        row.setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
        row.measureAndLayout(720)
        assertNotNull(field(row, "backingReadingSweep"))
        assertNotSame(originalTrack, field(row, "backingReadingSweep"))
    }

    private data class TextPiece(val text: String, val bounds: RectF, val baseline: Float)

    private fun LyricInkView.lyricRows(pronunciation: Boolean, backing: Boolean = false): List<List<TextPiece>> =
        blocks().filter { field(it, "pronunciation") == pronunciation && field(it, "backing") == backing }
            .flatMap { block ->
                val layout = field(block, "layout") as StaticLayout
                val x = field(block, "x") as Float
                val y = field(block, "y") as Float
                val scale = field(block, "scaleX") as Float
                (0 until layout.lineCount).map { line ->
                    TextPiece(
                        layout.text.substring(layout.getLineStart(line), layout.getLineVisibleEnd(line)),
                        RectF(x + layout.getLineLeft(line) * scale, y + layout.getLineTop(line),
                            x + layout.getLineRight(line) * scale, y + layout.getLineBottom(line)),
                        y + layout.getLineBaseline(line),
                    )
                }
            }.groupBy { it.baseline }.toSortedMap().values.map { row -> row.sortedBy { it.bounds.left } }

    private fun assertAbove(upper: List<List<TextPiece>>, lower: List<List<TextPiece>>) {
        assertTrue(upper.flatten().maxOf { it.bounds.bottom } <= lower.flatten().minOf { it.bounds.top })
    }

    private fun assertRowEdges(rows: List<List<TextPiece>>, edge: Float, rightAligned: Boolean) {
        for (row in rows) {
            val actual = if (rightAligned) row.maxOf { it.bounds.right } else row.minOf { it.bounds.left }
            assertEquals(row.joinToString(" ") { it.text }, edge, actual, 1f)
        }
    }

    private fun assertSweepProgress(row: LyricInkView, first: RectF, last: RectF) {
        val before = row.frame(0L)
        val midway = row.frame(2_500L)
        val after = row.frame(4_500L)
        val restingAlpha = before.peakAlpha(last, 0f, 1f)
        val midwayAlpha = midway.peakAlpha(last, 0f, 1f)
        assertTrue(midway.peakAlpha(first, 0f, 1f) > before.peakAlpha(first, 0f, 1f) + 25)
        assertTrue(abs(restingAlpha - midwayAlpha) <= ALPHA_TOLERANCE)
        assertTrue(after.peakAlpha(last, 0f, 1f) > midwayAlpha + 25)
    }

    private val LyricInkView.contentInset: Float
        get() = resources.displayMetrics.density * LyricMotion.karaokeContentInsetDp

    private fun longCjkLine(duetRightAligned: Boolean): LyricLine = LyricLine(
        1_000L, 4_500L, LyricVoice(text = LONG_CJK + "上", tokens = listOf(
            LyricToken(1_000L, 4_000L, LONG_CJK, pronunciation = LONG_READING),
            LyricToken(4_000L, 4_500L, "上", pronunciation = "shang"),
        )), duetRightAligned = duetRightAligned, narrow = duetRightAligned,
    )

    private fun spacedMergedSpanLine(): LyricLine = LyricLine(
        1_000L, 4_500L, LyricVoice(tokens = listOf(
            LyricToken(1_000L, 1_650L, "想问你", pronunciation = "xiang wen ni"),
            LyricToken(1_650L, 2_000L, "在", pronunciation = "zai"),
            LyricToken(2_000L, 3_500L, " $MERGED_TEXT ", spaceAfter = true, pronunciation = MERGED_READING),
            LyricToken(3_500L, 4_000L, "奈", pronunciation = "nai"),
            LyricToken(4_000L, 4_500L, "吧", pronunciation = "ba"),
        )),
    )

    private fun flowRow(line: LyricLine, backgroundAbove: Boolean = false) =
        inlineRow(line, width = 400, readingSize = 18f, backgroundAbove = backgroundAbove)

    private fun LyricInkView.sweepTrack(pronunciation: Boolean = false): LyricSweepTrack =
        field(this, if (pronunciation) "mainReadingSweep" else "mainSweep") as LyricSweepTrack

    private fun LyricInkView.blocks(): List<Any> = (field(this, "blocks") as List<*>).filterNotNull()

    private fun Any.singleBand(): Any = checkNotNull((field(this, "bands") as List<*>).single())

    private fun LyricInkView.sweepCenters(time: Long, pronunciation: Boolean): List<Float> {
        val sample = sweepTrack(pronunciation).sample(time)
        return blocks().filter { field(it, "pronunciation") == pronunciation }.map { block ->
            val band = block.singleBand()
            val sweep = field(band, "sweep") as LyricSweepBand
            (field(block, "x") as Float) + sweep.center(sample) * (field(block, "scaleX") as Float)
        }
    }

    private fun inlineRow(
        line: LyricLine,
        layout: InlinePronunciationLayout = InlinePronunciationLayout.CENTERED,
        width: Int = 720,
        readingSize: Float = READING_SIZE_SP,
        backgroundAbove: Boolean = false,
        pronunciationAsPrimary: Boolean = false,
    ) = LyricInkView(RuntimeEnvironment.getApplication()).apply {
        setTypography(LyricTypography(
            mainTextSizeSp = 34f,
            pronunciationTextSizeSp = readingSize,
            inlinePronunciationLayout = layout,
            pronunciationAsPrimary = pronunciationAsPrimary,
        ))
        bind(line, timing = "Word", credits = "", attribution = "", interlude = false,
            translation = false, pronunciation = true, fontWeight = 0, backgroundAbove = backgroundAbove)
        reduceMotion = true
        setLinePresentation(emphasized = true, snap = true, now = SystemClock.uptimeMillis())
        measureAndLayout(width)
    }

    private fun LyricInkView.measureAndLayout(width: Int) {
        measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun assertNonIncreasingAcross(bitmap: Bitmap, bounds: RectF) {
        val peaks = (0 until 5).map { index ->
            bitmap.peakAlpha(bounds, index / 5f, (index + 1) / 5f)
        }
        assertTrue(
            "a reading's bright front moved backwards: $peaks",
            peaks.zipWithNext().all { (left, right) -> right <= left + ALPHA_TOLERANCE },
        )
    }

    private fun LyricInkView.frame(time: Long): Bitmap {
        setTime(time)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }

    private fun LyricInkView.inkBounds(pronunciation: Boolean): List<RectF> {
        @Suppress("UNCHECKED_CAST")
        val blocks = field(this, "blocks") as List<Any>
        return blocks.filter { field(it, "pronunciation") == pronunciation }.map { block ->
            val blockX = field(block, "x") as Float
            val blockY = field(block, "y") as Float
            val scaleX = field(block, "scaleX") as Float
            @Suppress("UNCHECKED_CAST")
            val bands = field(block, "bands") as List<Any>
            val band = bands.single()
            @Suppress("UNCHECKED_CAST")
            val glyphs = field(band, "glyphs") as List<Any>
            val glyphLeft = glyphs.minOf { field(it, "x") as Float }
            val glyphRight = glyphs.maxOf { glyph ->
                (field(glyph, "x") as Float) + (field(glyph, "width") as Float)
            }
            RectF(
                blockX + glyphLeft * scaleX,
                blockY + (field(band, "top") as Float),
                blockX + glyphRight * scaleX,
                blockY + (field(band, "bottom") as Float),
            )
        }
    }

    private fun Bitmap.peakAlpha(bounds: RectF, from: Float, to: Float): Int {
        val left = (bounds.left + bounds.width() * from).toInt().coerceIn(0, width - 1)
        val right = (bounds.left + bounds.width() * to).toInt().coerceIn(left + 1, width)
        val top = bounds.top.toInt().coerceIn(0, height - 1)
        val bottom = bounds.bottom.toInt().coerceIn(top + 1, height)
        var peak = 0
        for (y in top until bottom) {
            for (x in left until right) {
                peak = maxOf(peak, Color.alpha(getPixel(x, y)))
            }
        }
        return peak
    }

    private fun Any.selectionCenterX(start: Int, end: Int): Float {
        val layout = field(this, "layout") as StaticLayout
        val path = Path()
        val bounds = RectF()
        layout.getSelectionPath(start, end, path)
        path.computeBounds(bounds, true)
        return (field(this, "x") as Float) + bounds.centerX() * (field(this, "scaleX") as Float)
    }

    private fun field(owner: Any, name: String): Any? =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)

    private fun LyricInkView.hasAnyEmphasis(): Boolean = blocks().any { block ->
        (field(block, "bands") as List<*>).filterNotNull().any { band ->
            (field(band, "glyphs") as List<*>).filterNotNull().any { field(it, "emphasis") != null }
        }
    }

    private fun assertNoEmphasis(row: LyricInkView) {
        assertTrue("unexpected emphasis on ${row.blocks().map { field(it, "text") }}", !row.hasAnyEmphasis())
    }

    private companion object {
        const val LONG_CJK = "从小他就住在士林区外双溪的山腰"
        const val LONG_READING = "cong xiao ta jiu zhu zai shi lin qu wai shuang xi de shan yao"
        const val MERGED_TEXT = "哪 如今只剩无"
        const val MERGED_READING = "na ru jin zhi sheng wu"
        const val READING_SIZE_SP = 26f
        const val ALPHA_TOLERANCE = 10
    }
}
