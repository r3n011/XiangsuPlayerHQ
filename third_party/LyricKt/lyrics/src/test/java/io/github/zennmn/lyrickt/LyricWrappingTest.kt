package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricWrappingTest {
    @Test
    fun aProtectedSuffixCannotLockTwoRowsOfTimedColumnsTogether() {
        val rules = LyricWordBreaks.of("AB C")
        val rows = rules.plan(intArrayOf(1, 3, 4), floatArrayOf(2f, 2f, 2f),
            floatArrayOf(0f, 1f, 0f), 5f, LyricFlow.MAIN, setOf("B C"),
            booleanArrayOf(false, true, true))
        assertEquals(listOf(2, 3), rows)
    }

    @Test
    fun shorterMatchingPhraseSurvivesWhenTheLongestDoesNotFit() {
        val rules = LyricWordBreaks.of("aa bb cc dd")
        val rows = rules.plan(intArrayOf(3, 6, 9, 11), FloatArray(4) { 2f },
            floatArrayOf(1f, 1f, 1f, 0f), 8f, LyricFlow.MAIN, setOf("aa bb cc dd", "aa bb cc"))
        assertEquals(listOf(3, 4), rows)
    }

    @Test
    fun missingModelIsAttemptedOnlyOnce() {
        var loads = 0
        val model by lyricModel("missing") {
            loads++
            throw IllegalArgumentException("missing resource")
        }
        repeat(3) { assertEquals(null, model) }
        assertEquals(1, loads)
    }

    @Test
    fun workerPreparesTimedMainReadingTranslationAndBacking() {
        val voice = LyricVoice(tokens = listOf(
            LyricToken(1, 10, "春", pronunciation = "chun"),
            LyricToken(10, 20, "天", pronunciation = "tian"),
        ), translation = "spring\nseason")
        val song = LyricSong(lines = listOf(LyricLine(1, 20, voice, LyricVoice(text = "和声"))))
        val prepared = java.util.concurrent.FutureTask { NativeLyricsView.prepareSong(song) }
        Thread(prepared).start()
        val breaks = checkNotNull(prepared.get().breaks)
        for (text in listOf("春天", "chun tian", "chuntian", "和声")) {
            assertSame(breaks.vocals.getValue(text), LyricWordBreaks.forLayout(text))
        }
        for (text in listOf("spring", "season")) {
            assertSame(breaks.translations.getValue(text), LyricWordBreaks.forLayout(text))
        }
    }

    @Test
    fun deepInstallationPreparesTheFocusBeforeFinishingDistantRows() {
        val song = LyricSong(timing = "Word", language = "ja", lines = List(120) { index ->
            val start = index * 2_000L
            LyricLine(start, start + 1_800L, LyricVoice(text = "歌詞 $index", translation = "translation $index"))
        })
        val task = java.util.concurrent.FutureTask { NativeLyricsView.prepareSong(song, 160_100L) }
        Thread(task).start()
        val prepared = task.get()
        val first = checkNotNull(prepared.breaks)
        assertTrue(first.range.contains(80))
        assertTrue(first.range.count() <= 20)
        assertEquals("歌詞 80", prepared.document.lines[80].main.text)
        assertTrue("歌詞 0" !in first.vocals && "歌詞 119" !in first.vocals)
        val warm = first.vocals.getValue("歌詞 80")
        var extra = 0
        val full = LyricWordBreaks.prepare(prepared.document, seed = first) { extra++ }
        assertEquals(song.lines.size - first.range.count(), extra)
        assertSame(warm, full.vocals.getValue("歌詞 80"))
        assertTrue("translation 119" in full.translations)
        assertTrue("translation 119" !in first.translations)
        assertEquals(80, prepared.timeline.newCursor().sync(160_100L).scrollToIndex)
    }

    @Test
    fun songLanguageDisambiguatesHanWithoutLeakingIntoTranslationOrAnotherSong() {
        val text = "東京夜景"
        val line = LyricLine(1, 20, LyricVoice(text = text, translation = "one\n$text"))
        val generic = LyricWordBreaks.of(text)
        for ((tag, locale) in listOf("ja-JP" to Locale.JAPANESE, "zh_CN" to Locale.SIMPLIFIED_CHINESE,
            "zh-Hant-CN" to Locale.TRADITIONAL_CHINESE, "zh-TW" to Locale.TRADITIONAL_CHINESE)) {
            val breaks = LyricWordBreaks.prepare(LyricSong(language = tag, lines = listOf(line)))
            assertSame(tag, LyricWordBreaks.of(text, locale), breaks.vocals.getValue(text))
            assertNotSame(tag, generic, breaks.vocals.getValue(text))
            assertSame(tag, generic, breaks.translations.getValue(text))
        }
        assertSame(generic, LyricWordBreaks.forLayout(text))
        assertEquals(Locale.ROOT, PhraseModels.hanLocale("zh"))
        assertEquals(Locale.ROOT, PhraseModels.hanLocale("en-US"))
    }

    @Test
    fun mixedRunsUseTheirOwnModels() {
        val zh = "我想和你一起去看美丽的风景"
        val ja = "今日はいい天気ですね"
        val mixed = PhraseModels.interiors("$zh English $ja")
        assertTrue(PhraseModels.interiors(zh).contentEquals(mixed.copyOfRange(0, zh.length + 1)))
        assertTrue(PhraseModels.interiors(ja).contentEquals(mixed.copyOfRange(mixed.size - ja.length - 1, mixed.size)))
        val kanaAndThai = "$ja ภาษาไทยเป็นภาษาที่สวยงาม"
        assertTrue(PhraseModels.interiors(kanaAndThai).contentEquals(
            PhraseModels.interiors(kanaAndThai, Locale.SIMPLIFIED_CHINESE)))
        assertFalse(PhraseModels.interiors("春夏秋冬", Locale.SIMPLIFIED_CHINESE)[2])
        assertTrue(PhraseModels.interiors("春夏秋冬", Locale.JAPANESE)[2])
    }

    @Test
    fun keepsAdjacentSingleWordsTogetherWithoutSplittingACompound() {
        for ((text, cut) in listOf("今天我和你一起看海" to 5, "我还记得昨天那场突如其来的雨" to 6)) {
            val rules = LyricWordBreaks.of(text, Locale.SIMPLIFIED_CHINESE)
            val ends = rules.plainEnds { _, _ -> false }
            val rows = rules.plan(ends, FloatArray(ends.size) { 1f }, FloatArray(ends.size),
                (text.length - cut).coerceAtLeast(cut).toFloat(), LyricFlow.MAIN, emptySet())
            assertEquals(text, listOf(cut, text.length), rows)
        }
    }

    @Test
    fun timedSeamsCanSplitAnOversizedWordButNotACombiningCluster() {
        val rules = LyricWordBreaks.of("e\u0301abc")
        val ends = intArrayOf(1, 2, 3, 4, 5)
        val plan = rules.plan(ends, FloatArray(5) { 1f }, FloatArray(5), 2f, LyricFlow.MAIN, emptySet())
        assertEquals(2, plan.first())
        assertEquals(3, plan.size)
        assertEquals(5, plan.last())
    }

    @Test
    fun modelsMarkPhraseInteriorsWithoutCrossingLanguageRuns() {
        for (sample in listOf("我想和你一起去看美丽的风景", "這是一個美麗的世界", "今日はいい天気ですね", "ภาษาไทยเป็นภาษาที่สวยงาม")) {
            val flags = PhraseModels.interiors("abc $sample 123")
            assertTrue(sample, flags.any { it })
            assertFalse(flags[4])
            assertFalse(flags[4 + sample.length])
        }
    }

    @Test
    fun emergencyBreaksKeepGraphemesAndSupplementaryCharactersWhole() {
        for (cluster in listOf("👩‍🚀", "e\u0301", "🇨🇳", "𠀀")) {
            val ends = LyricWordBreaks.of(cluster + cluster).plainEnds { _, _ -> true }
            assertEquals(cluster, listOf(cluster.length, cluster.length * 2), ends.toList())
        }
    }

    @Test
    fun lineRulesProtectPunctuationSpacesAndNumbers() {
        for (sample in listOf("你，", "（我", "3.14", "a\u00a0b", "can't")) {
            assertEquals(sample, listOf(sample.length),
                LyricWordBreaks.of(sample).plainEnds { _, _ -> false }.toList())
        }
    }

    @Test
    fun protectedPhraseReflowsWithoutChangingCachedOffsets() {
        val text = "aa bb cc dd"
        val rules = LyricWordBreaks.of(text)
        val ends = rules.plainEnds { _, _ -> false }
        fun plan(width: Float, phrases: Set<String>) = rules.plan(
            ends, FloatArray(4) { 2f }, floatArrayOf(1f, 1f, 1f, 0f), width, LyricFlow.MAIN, phrases,
        )
        assertEquals(listOf(2, 4), plan(8f, emptySet()))
        assertEquals(listOf(3, 4), plan(8f, setOf("aa bb cc")))
        assertEquals(listOf(2, 4), plan(5f, setOf("aa bb cc")))
        assertSame(rules, LyricWordBreaks.of(text))
        assertEquals(listOf(2, 4), plan(8f, emptySet()))
    }

    @Test
    fun punctuationCannotBuyAnExtraRow() {
        assertEquals(listOf(2, 4), balanceLyricRows(
            FloatArray(4) { 3f }, FloatArray(4), BooleanArray(4) { true }, 6f,
        ) { doubleArrayOf(-2.0, .4, -2.0, 0.0) })
    }

    @Test
    fun multiBandCellsShareARowWhenThatSavesBodyLines() {
        assertEquals(listOf(1, 3), balanceLyricRows(
            FloatArray(3) { 3f }, FloatArray(3), BooleanArray(3) { true }, 6f,
            bodyLines = intArrayOf(1, 2, 2),
        ) { doubleArrayOf(0.0, -1.0, 0.0) })
    }

    @Test
    fun onlyAGenuinePauseCanMoveTheBreakOnARepeatedLine() {
        val words = listOf("aa", "bb", "cc", "dd", "ee", "ff")
        val rules = LyricWordBreaks.of(words.joinToString(" "))
        val ends = rules.plainEnds { _, _ -> false }
        fun plan(after: Int, gap: Long, phrases: Set<String> = emptySet(), missing: Int = -1) = rules.plan(
            ends, FloatArray(6) { 2f }, FloatArray(6) { 1f }, 11f, LyricFlow.MAIN, phrases,
        ) { i ->
            val begin = i * 200L + if (i >= after) gap else 0L
            if (i == missing) LyricToken(0, 0, words[i]) else LyricToken(begin, begin + 200, words[i])
        }
        assertEquals(listOf(3, 6), plan(2, 0))
        assertEquals(listOf(2, 6), plan(2, 400))
        assertEquals(listOf(4, 6), plan(4, 400))
        assertEquals(listOf(3, 6), plan(2, 80))
        assertEquals(listOf(3, 6), plan(2, -50))
        assertEquals(listOf(3, 6), plan(2, 400, missing = 1))
        assertEquals(listOf(3, 6), plan(2, 5_000, setOf("bb cc")))
    }

    @Test
    fun punctuationDoesNotStrandShortRowsAtEitherEdgeOrInTheMiddle() {
        for (text in listOf("好，明天我们一起去看海吧", "今天我们一起出发吧，走吧")) {
            val rules = LyricWordBreaks.of(text)
            val ends = rules.plainEnds { _, _ -> false }
            val widths = FloatArray(ends.size) { (ends[it] - (ends.getOrNull(it - 1) ?: 0)).toFloat() }
            for (flow in listOf(LyricFlow.MAIN, LyricFlow.TRANSLATION)) {
                val rows = rules.plan(ends, widths, FloatArray(ends.size), 10f, flow, emptySet())
                assertEquals(text, 2, rows.size)
                assertTrue(text, ends[rows.first() - 1] in 4..8)
            }
        }
        val rows = balanceLyricRows(
            floatArrayOf(7f, 2f, 2f, 3f, 7f), FloatArray(5), BooleanArray(5) { true }, 10f,
        ) { doubleArrayOf(0.0, -.60, -.60, 0.0, 0.0) }
        assertEquals(listOf(2, 4, 5), rows)
    }

    @Test
    fun translationFavorsThePauseMoreThanMainLyricsUnlessTheFirstRowIsTiny() {
        val rules = LyricWordBreaks.of("a, b c d")
        val ends = rules.plainEnds { _, _ -> false }
        fun plan(flow: LyricFlow, widths: FloatArray, available: Float) = rules.plan(
            ends, widths, FloatArray(4), available, flow, emptySet(),
        )
        val regular = floatArrayOf(4f, 4f, 3f, 3f)
        assertEquals(listOf(2, 4), plan(LyricFlow.MAIN, regular, 10f))
        assertEquals(listOf(1, 4), plan(LyricFlow.TRANSLATION, regular, 10f))
        val tiny = floatArrayOf(1f, 4f, 2f, 2f)
        assertEquals(listOf(2, 4), plan(LyricFlow.MAIN, tiny, 8f))
        assertEquals(listOf(2, 4), plan(LyricFlow.TRANSLATION, tiny, 8f))
    }
}
