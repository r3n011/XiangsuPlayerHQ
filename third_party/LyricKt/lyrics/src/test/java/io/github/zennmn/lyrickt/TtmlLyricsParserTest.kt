package io.github.zennmn.lyrickt

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TtmlLyricsParserTest {
    @Test
    fun mixedOffsetUnitsPreserveWordAndBackingTimes() = runBlocking {
        val mixed = FIXTURE.replace("dur=\"12\"", "dur=\"0.2m\"")
            .replace("begin=\"1\"", "begin=\"1000ms\"")
            .replace("end=\"3.2\"", "end=\"3.2s\"")
            .replace("begin=\"1.6\"", "begin=\"0:01.600\"")
            .replace("begin=\"2.1\"", "begin=\"2100ms\"")
            .replace("begin=\"2.2\"", "begin=\"2.2s\"")
        assertEquals(TtmlLyricsParser.parse(FIXTURE), TtmlLyricsParser.parse(mixed))
        val parsed = parseNativeTtml("""
            <tt><head><metadata><iTunesMetadata><audio role="main" lyricOffset="-120ms"/></iTunesMetadata></metadata></head>
              <body dur="0.01h"><div begin="0s" end="36s">
                <p begin=" 1.5s " end="2500.5ms">line</p>
              </div></body>
            </tt>
        """.trimIndent(), "en")
        assertEquals(36_000L, parsed.duration)
        assertEquals(1_500L, parsed.lines.single().begin)
        assertEquals(2_501L, parsed.lines.single().end)
        assertEquals(-120L, parsed.audioOffsets["main"])
    }

    @Test
    fun timeUnitsCannotBeStackedOrAppendedToAClock() = runBlocking {
        for (time in listOf("1:02s", "1ss", "2mss", "-3ms", "ms", "1.2.3s")) {
            val result = runCatching { TtmlLyricsParser.parse(FIXTURE.replace("dur=\"12\"", "dur=\"$time\"")) }
            assertTrue(time, result.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test
    fun explicitBreaksSurviveInLyricsAndAnnotations() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:m="http://www.w3.org/ns/ttml#metadata">
              <body><div><p begin="1" end="3">Hello<br/>world<span m:role="x-translation">你<br/>好</span><span m:role="x-roman">he<br/>lo</span></p>
                <p begin="3" end="4">Hello
                  world</p></div></body>
            </tt>
        """.trimIndent())
        assertEquals("Line", song.timing)
        val (first, second) = song.lines
        assertEquals("Hello\nworld", first.main.text)
        assertEquals("你\n好", first.main.translation)
        assertEquals("he\nlo", first.main.pronunciation)
        assertEquals("Hello world", second.main.text)
    }

    @Test
    fun breaksBetweenAndInsideTimedSpansKeepTheOriginalWordBounds() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:m="http://www.w3.org/ns/ttml#metadata">
              <body><div><p begin="1" end="3"><span begin="1" end="2">A</span>
                <br/><br/> <span begin="2" end="3">B<br/>C</span><span m:role="x-bg">D<br/>E</span>
                <span m:role="x-roman"><span begin="1" end="2">one</span><br/><span begin="2" end="3">two</span></span></p></div></body>
            </tt>
        """.trimIndent())
        val line = song.lines.single()
        assertEquals("A\n\nB\nC", line.main.text)
        assertEquals(listOf(LyricToken(1000, 2000, "A\n\n"), LyricToken(2000, 3000, "B\nC")), line.main.tokens)
        assertEquals("one\ntwo", line.main.pronunciation)
        assertEquals("D\nE", line.background.text)
    }

    @Test
    fun mixedTextKeepsLiteralWordsAndOriginalSpanTimes() = runBlocking {
        val parsed = parseNativeTtml("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="1" end="3">Hello <span>world</span>!</p>
                <p begin="4" end="7">I <span begin="4" end="5">sing</span> with <span begin="6" end="7">you</span>.<span ttm:role="x-bg">Oh <span begin="5" end="6">yeah</span></span></p>
              </div></body>
            </tt>
        """.trimIndent(), "en", qrcBackgroundTiming = true)
        val (first, second) = parsed.toLyricSong().lines
        assertEquals(listOf(LyricToken(0, 0, "Hello "), LyricToken(0, 0, "world"), LyricToken(0, 0, "!")), first.main.tokens)
        assertEquals(listOf(
            LyricToken(0, 0, "I "), LyricToken(4000, 5000, "sing "), LyricToken(0, 0, "with "),
            LyricToken(6000, 7000, "you"), LyricToken(0, 0, "."),
        ), second.main.tokens)
        assertEquals(listOf(LyricToken(0, 0, "Oh "), LyricToken(5000, 6000, "yeah")), second.background.tokens)
        assertEquals(5000L, parsed.lines.last().background.qrcBegin)
        assertEquals(6000L, parsed.lines.last().background.qrcEnd)
    }

    @Test
    fun literalTextWithoutLyricSpansKeepsItsTimingMode() = runBlocking {
        for ((bounds, timing) in listOf("" to "None", "begin=\"1\" end=\"3\"" to "Line")) {
            val song = TtmlLyricsParser.parse("""
                <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
                  <body><div><p $bounds>Hello<span ttm:role="x-translation">你好</span><span> </span></p></div></body>
                </tt>
            """.trimIndent())
            val voice = song.lines.single().main
            assertEquals(timing, song.timing)
            assertEquals("Hello", voice.text)
            assertEquals(emptyList<LyricToken>(), voice.tokens)
            assertEquals("你好", voice.translation)
        }
    }

    @Test
    fun plainTtmlMarksTheFirstLineOfEachSubsequentNonemptyDivision() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:i="http://music.apple.com/lyric-ttml-internal" i:timing="None">
              <body><div/><div><p> </p></div><div><p>A</p><p>B</p></div><div/>
                <div><p>C</p><p>D</p></div><div><p> </p><p>E</p></div></body>
            </tt>
        """.trimIndent())
        assertEquals("None", song.timing)
        assertEquals(listOf(false, false, false, true, false, true, false), song.lines.map { it.sectionBreakBefore })
        val displayed = NativeLyricsView.prepareSong(song).document
        assertEquals(listOf(false, false, true, false, true), displayed.lines.map { it.sectionBreakBefore })
        assertEquals(song, Json.decodeFromString<LyricSong>(Json.encodeToString(song)))
        val cached = Json.decodeFromString<LyricLine>("""{"begin":0,"end":0,"main":{"text":"A"}}""")
        assertEquals(false, cached.sectionBreakBefore)
    }

    @Test
    fun leadingBackgroundControlsDisplayOrderAndEntryWithoutRetimingWords() = runBlocking {
        val song = TtmlLyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:i="http://music.apple.com/lyric-ttml-internal" i:timing="Word">
              <body><div>
                <p begin="9.5" end="10.5"><span begin="9.5" end="10.5">Other</span></p>
                <p begin="10" end="11"><span begin="10" end="11">Main</span><span ttm:role="x-bg"><span begin="9" end="9.3">(Oh)</span><span begin="11" end="12">(Ah)</span></span></p>
              </div></body>
            </tt>
        """.trimIndent())
        val prepared = NativeLyricsView.prepareSong(song)
        assertEquals(listOf("Main", "Other"), prepared.document.lines.map { it.main.text })
        val line = prepared.timeline.lines.first()
        assertEquals(8_400L, line.entryAt)
        assertEquals(8_400L, prepared.timeline.interludes.single().end)
        assertEquals(setOf(0), prepared.timeline.sync(8_400L).expandedBackgroundLineIndices)
        assertEquals(12_000L, line.originalEnd)
        assertEquals(10_000L, line.line.begin)
        assertEquals(10_000L, line.line.main.tokens.single().begin)
        assertEquals(9_000L, line.line.background.tokens.first().begin)
    }

    @Test
    fun parsesOriginalTimingVoicesAndIdentity() = runBlocking {
        val song = TtmlLyricsParser.parse(FIXTURE, "en-Latn")

        assertEquals("Word", song.timing)
        assertEquals(12_000L, song.duration)
        assertEquals("en", song.language)
        assertEquals(listOf("Writer"), song.credits)
        assertEquals(LyricAgent("person", "Singer"), song.agents["singer1"])
        assertEquals(1, song.lines.size)

        val line = song.lines.single()
        assertEquals(1_000L, line.begin)
        assertEquals(3_200L, line.end)
        assertEquals(1_000L, line.paragraphBegin)
        assertEquals(3_200L, line.paragraphEnd)
        assertEquals("verse:0", line.key)
        assertEquals("singer1", line.agent)
        assertEquals("singer1", line.main.agent)
        assertEquals("Hello", line.main.text)
        assertEquals(listOf("Hel", "lo"), line.main.tokens.map { it.text })
        assertEquals(listOf(1_000L, 1_600L), line.main.tokens.map { it.begin })
        assertEquals("你好", line.main.translation)
        assertEquals("He-lo", line.main.pronunciation)
        assertEquals("ooh", line.background.text)
        assertEquals("singer2", line.background.agent)
        assertEquals(2_100L, line.background.begin)
        assertEquals(3_201L, line.background.end)
        assertEquals(2_200L, line.background.tokens.single().begin)
        assertEquals(3_200L, line.background.tokens.single().end)
    }

    @Test
    fun parsesRubyBaseAndAnnotationsWithIndependentTiming() = runBlocking {
        val song = TtmlLyricsParser.parse(
            """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:s="http://www.w3.org/ns/ttml#styling"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div><p begin="1" end="5"><span s:ruby="container">
                <span s:ruby="baseContainer"><span s:ruby="base">別</span><span s:ruby="base">々</span></span>
                <span s:ruby="textContainer">
                  <span s:ruby="text" begin="1.1" end="1.4">べつ</span>
                  <span s:ruby="text" begin="1.4" end="1.7">べつ</span>
                </span>
                <span s:ruby="delimiter">()</span>
              </span> <span begin="2" end="3"><span s:ruby="container">
                <span s:ruby="base">辺</span><span s:ruby="text" begin="2.2" end="2.4">へん</span>
              </span></span><span s:ruby="container">
                <span s:ruby="base">漢</span><span s:ruby="text">かん</span>
              </span><span s:ruby="text">ignored</span><span begin="4" end="4.5">字</span><span ttm:role="x-roman">betsubetsu henkanji</span></p></div></body>
            </tt>
            """.trimIndent(),
            "ja",
        )

        val main = song.lines.single().main
        assertEquals("別々 辺漢字", main.text)
        assertEquals("betsubetsu henkanji", main.pronunciation)
        assertEquals(
            listOf(
                LyricToken(1100, 1700, "別々 ", ruby = listOf(LyricRuby("べつ", 1100, 1400), LyricRuby("べつ", 1400, 1700))),
                LyricToken(2000, 3000, "辺", ruby = listOf(LyricRuby("へん", 2200, 2400))),
                LyricToken(0, 0, "漢", ruby = listOf(LyricRuby("かん"))),
                LyricToken(4000, 4500, "字"),
            ),
            main.tokens,
        )
        assertEquals(song, Json.decodeFromString<LyricSong>(Json.encodeToString(song)))
    }

    @Test
    fun oldCacheShapeGainsDefaultsAndNewIdentityRoundTrips() {
        val json = Json
        val old = json.decodeFromString<LyricSong>(
            """{"timing":"Line","duration":1000,"lines":[]}""",
        )
        assertEquals("", old.language)
        assertEquals(emptyMap<String, LyricAgent>(), old.agents)

        val line = LyricLine(
            begin = 0,
            end = 1000,
            main = LyricVoice("line"),
            key = "verse:0",
            agent = "singer1",
        )
        val decoded = json.decodeFromString<LyricSong>(json.encodeToString(old.copy(lines = listOf(line))))
        assertEquals("verse:0", decoded.lines.single().key)
        assertEquals("singer1", decoded.lines.single().agent)
        assertNull(decoded.lines.single().duetRightAligned)
    }

    private companion object {
        val FIXTURE = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:am="http://music.apple.com/lyric-ttml-internal"
                xml:lang="en" am:timing="Word">
              <head>
                <ttm:agent xml:id="singer1" type="person"><ttm:name>Singer</ttm:name></ttm:agent>
                <metadata><iTunesMetadata>
                  <translations><translation xml:lang="zh-Hans"><text for="verse:0">你好</text></translation></translations>
                  <transliterations><transliteration xml:lang="en-Latn"><text for="verse:0">He-lo</text></transliteration></transliterations>
                  <songwriters><songwriter>Writer</songwriter></songwriters>
                </iTunesMetadata></metadata>
              </head>
              <body dur="12"><div begin="1" end="3.2" am:songPart="Verse">
                <p begin="1" end="3.2" am:key="verse:0" ttm:agent="singer1"><span begin="1" end="1.6">Hel</span><span begin="1.6" end="2.2">lo</span><span ttm:role="x-bg" ttm:agent="singer2" begin="2.1" end="3.201"><span begin="2.2" end="3.2">ooh</span></span></p>
              </div></body>
            </tt>
        """.trimIndent()
    }
}
