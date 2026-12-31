package io.github.zennmn.lyrickt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricTimelineTest {
    @Test
    fun cadenceLooksAheadWithoutChangingCueOrSweepTimes() {
        val lead = line(0, 1_800)
        val middle = line(2_000, 2_320)
        fun cue(before: LyricLine, nextAt: Long) =
            LyricTimeline(song(before, middle, line(nextAt, nextAt + 900))).lines[1]
        val regular = cue(lead, 4_000L)
        val fast = cue(lead, 2_400L)
        val afterRest = cue(line(0, 900), 4_000L)
        assertEquals(.86, regular.motionScale, 1e-6)
        assertEquals(1.15, regular.dampingScale, 1e-6)
        assertTrue(fast.motionScale < regular.motionScale)
        assertTrue(afterRest.motionScale > regular.motionScale)
        assertTrue(fast.dampingScale > regular.dampingScale)
        assertTrue(afterRest.dampingScale < regular.dampingScale)
        assertEquals(regular, fast.copy(motionScale = regular.motionScale, dampingScale = regular.dampingScale))
        assertSame(middle, afterRest.line)
        fun offset(line: LyricTimeline.Line) =
            LyricSpring(100f, 0f, 0L, LyricSpring.position(line.motionScale, line.dampingScale)).sample(200).offset
        assertTrue(offset(fast) < offset(regular))
        assertTrue(offset(afterRest) > offset(regular))
    }

    @Test
    fun cadenceUsesVisualCueSpacingAndTheRealVocalGap() {
        val dense = LyricTimeline(song(line(0, 2_000), line(2_000, 2_300), line(2_750, 3_900))).lines[1]
        assertEquals(.82, dense.motionScale, 1e-9)
        assertEquals(1.19, dense.dampingScale, 1e-9)
        // The next entrance is at 2,650 ms, 1,025 ms after this one. The actual pause is 475 ms.
        val middle = LyricTimeline(song(line(0, 1_625), line(2_100, 2_400), line(3_250, 4_000))).lines[1]
        assertEquals(.925, middle.motionScale, 1e-9)
        assertEquals(1.1325, middle.dampingScale, 1e-9)
        val relaxed = LyricTimeline(song(line(0, 1_600), line(2_700, 4_000))).lines[1]
        assertEquals(1.2, relaxed.motionScale, 1e-9)
        assertEquals(1.0, relaxed.dampingScale, 1e-9)
    }

    @Test
    fun unisonAndLongBackingTailsDoNotLookLikeFastCuesOrRests() {
        val voices = song(line(0, 400, voice(0, 4_000)), line(2_000, 2_400),
            line(2_000, 2_700), line(4_000, 5_000))
        val timeline = LyricTimeline(voices)
        assertEquals(1.0, timeline.lines.first().motionScale, 1e-6)
        for (cue in timeline.lines.drop(1)) {
            assertEquals(.86, cue.motionScale, 1e-6)
            assertEquals(1.15, cue.dampingScale, 1e-6)
        }
        assertEquals(timeline.sync(4_350L), timeline.newCursor().sync(4_350L, forceSeek = true))
    }

    @Test
    fun stableFramesShareLineSetsWhileTimeAndSeekContinueToAdvance() {
        val timeline = LyricTimeline(song(line(1_000, 3_000), line(4_000, 5_000)))
        timeline.sync(399)
        val entered = timeline.sync(400)
        assertEquals(listOf(0), entered.enteredLineIndices)
        val frame = timeline.sync(416)
        assertEquals(416L, frame.currentTime)
        assertSame(entered.highlightedLineIndices, frame.highlightedLineIndices)
        assertSame(entered.playingLineIndices, frame.playingLineIndices)
        assertFalse(frame.hasChanged)
        assertTrue(frame.enteredLineIndices.isEmpty())
        assertTrue(timeline.sync(412).isTimeJumped)
        val end = timeline.sync(3_000)
        assertEquals(listOf(0), end.leftPlayingLineIndices)
        assertTrue(end.hasChanged)
        assertEquals(listOf(1), timeline.sync(3_400).enteredLineIndices)
    }

    @Test
    fun ordinaryGapAdvancesByAtMost600AndNeverBeforePreviousGroupEnd() {
        val timeline = LyricTimeline(song(line(1_000, 3_000), line(4_000, 5_000)))

        assertEquals(listOf(400L, 3_400L), timeline.lines.map { it.entryAt })
        assertEquals(emptySet<Int>(), timeline.sync(399).playingLineIndices)
        assertEquals(setOf(0), timeline.sync(400).playingLineIndices)
        assertEquals(setOf(0), timeline.sync(2_999).highlightedLineIndices)

        val afterFirst = timeline.sync(3_000)
        assertEquals(emptySet<Int>(), afterFirst.playingLineIndices)
        assertEquals(setOf(0), afterFirst.highlightedLineIndices)
        assertEquals(0, afterFirst.scrollToIndex)

        val second = timeline.sync(3_400)
        assertEquals(setOf(1), second.playingLineIndices)
        assertEquals(setOf(1), second.highlightedLineIndices)
        assertEquals(listOf(1), second.enteredLineIndices)
    }

    @Test
    fun shortOverlapKeepsBothGroupsHighlightedAfterTheFirstGroupEnds() {
        val timeline = LyricTimeline(song(line(0, 1_000), line(950, 2_000)))

        assertEquals(950L, timeline.lines[1].entryAt)
        assertEquals(1_000L, timeline.lines[0].activeEnd)
        assertEquals(1_000L, timeline.lines[0].sweepTailEnd)

        val before = timeline.sync(949)
        assertEquals(setOf(0), before.playingLineIndices)
        assertEquals(0, before.scrollToIndex)

        val overlap = timeline.sync(950)
        assertEquals(setOf(0, 1), overlap.playingLineIndices)
        assertEquals(setOf(0, 1), overlap.highlightedLineIndices)
        assertEquals(listOf(1), overlap.addedHighlightedLineIndices)
        assertTrue(overlap.removedHighlightedLineIndices.isEmpty())
        assertEquals(0, overlap.scrollToIndex)

        val tailEnded = timeline.sync(1_000)
        assertEquals(emptySet<Int>(), tailEnded.sweepTailLineIndices)
        assertTrue(tailEnded.hasChanged)
        assertTrue(tailEnded.removedHighlightedLineIndices.isEmpty())
        assertEquals(setOf(1), tailEnded.playingLineIndices)
        assertEquals(setOf(0, 1), tailEnded.highlightedLineIndices)
        assertEquals(0, tailEnded.scrollToIndex)
    }

    @Test
    fun intentionalOverlapKeepsOldFocusUntilAnotherLineEnters() {
        val timeline = LyricTimeline(song(
            line(0, 1_000),
            line(600, 1_600),
            line(1_700, 2_100),
        ))

        val overlap = timeline.sync(999)
        assertEquals(setOf(0, 1), overlap.playingLineIndices)
        assertEquals(0, overlap.scrollToIndex)

        val oldEnded = timeline.sync(1_000)
        assertEquals(setOf(1), oldEnded.playingLineIndices)
        assertEquals(setOf(0, 1), oldEnded.highlightedLineIndices)
        assertEquals(0, oldEnded.scrollToIndex)

        val nextEntered = timeline.sync(1_600)
        assertEquals(setOf(2), nextEntered.playingLineIndices)
        assertEquals(setOf(2), nextEntered.highlightedLineIndices)
        assertEquals(2, nextEntered.scrollToIndex)
    }

    @Test
    fun overlappingVoicesOnlyReselectFocusWhenANewGroupEnters() {
        val timeline = LyricTimeline(song(
            line(0, 3_000),
            line(1_000, 4_000),
            line(2_000, 5_000),
            line(6_000, 7_000),
        ))

        assertEquals(0, timeline.sync(0).scrollToIndex)
        assertEquals(0, timeline.sync(600).scrollToIndex)
        assertEquals(setOf(0, 1, 2), timeline.sync(1_600).highlightedLineIndices)

        val firstEnds = timeline.sync(3_000)
        assertEquals(setOf(1, 2), firstEnds.playingLineIndices)
        assertEquals(setOf(0, 1, 2), firstEnds.highlightedLineIndices)
        assertEquals(0, firstEnds.scrollToIndex)

        val secondEnds = timeline.sync(4_000)
        assertEquals(setOf(2), secondEnds.playingLineIndices)
        assertEquals(0, secondEnds.scrollToIndex)

        val allOldEnd = timeline.sync(5_000)
        assertTrue(allOldEnd.playingLineIndices.isEmpty())
        assertEquals(setOf(0, 1, 2), allOldEnd.highlightedLineIndices)
        assertEquals(0, allOldEnd.scrollToIndex)

        val nextEnters = timeline.sync(5_400)
        assertEquals(setOf(3), nextEnters.playingLineIndices)
        assertEquals(setOf(3), nextEnters.highlightedLineIndices)
        assertEquals(3, nextEnters.scrollToIndex)
    }

    @Test
    fun attachedXbgTailKeepsItsGroupFocusWhileAnUnrelatedMainSings() {
        val timeline = LyricTimeline(song(
            LyricLine(0, 3_000, voice(0, 1_000), voice(0, 3_000)),
            line(2_600, 5_000),
            line(6_000, 7_000),
        ))

        val mainEnds = timeline.sync(1_000)
        assertEquals(setOf(0), mainEnds.playingLineIndices)
        assertEquals(setOf(0), mainEnds.highlightedLineIndices)
        assertEquals(setOf(0), mainEnds.expandedBackgroundLineIndices)
        assertEquals(0, mainEnds.scrollToIndex)

        val unrelatedMainStarts = timeline.sync(2_600)
        assertEquals(setOf(0, 1), unrelatedMainStarts.playingLineIndices)
        assertEquals(setOf(0, 1), unrelatedMainStarts.highlightedLineIndices)
        assertEquals(setOf(0), unrelatedMainStarts.expandedBackgroundLineIndices)
        assertEquals(0, unrelatedMainStarts.scrollToIndex)

        val xbgEnds = timeline.sync(3_000)
        assertEquals(setOf(1), xbgEnds.playingLineIndices)
        assertEquals(setOf(0, 1), xbgEnds.highlightedLineIndices)
        assertEquals(0, xbgEnds.scrollToIndex)

        val nextGroupEnters = timeline.sync(5_400)
        assertEquals(setOf(2), nextGroupEnters.highlightedLineIndices)
        assertEquals(2, nextGroupEnters.scrollToIndex)
    }

    @Test
    fun aShortOverlapIncludesTheBackingTailAfterTheMainVoiceHasFinished() {
        val timeline = LyricTimeline(song(
            LyricLine(0, 2_300, voice(0, 1_000), voice(0, 2_300)),
            line(2_200, 4_000),
            line(6_000, 7_000),
        ))

        assertEquals(2_300L, timeline.lines[0].activeEnd)
        assertEquals(2_200L, timeline.lines[1].entryAt)
        val before = timeline.sync(2_199)
        assertEquals(setOf(0), before.playingLineIndices)
        assertEquals(0, before.scrollToIndex)

        val overlap = timeline.sync(2_200)
        assertEquals(setOf(0, 1), overlap.playingLineIndices)
        assertEquals(setOf(0, 1), overlap.highlightedLineIndices)
        assertEquals(setOf(0), overlap.expandedBackgroundLineIndices)
        assertEquals(0, overlap.scrollToIndex)
        assertEquals(setOf(0, 1), timeline.sync(2_300).highlightedLineIndices)

        val nextGroupEnters = timeline.sync(5_400)
        assertEquals(setOf(2), nextGroupEnters.highlightedLineIndices)
        assertEquals(2, nextGroupEnters.scrollToIndex)
    }

    @Test
    fun simultaneousDuetRowsKeepTheFirstTimelineFocusWhenOneFinishes() {
        val timeline = LyricTimeline(song(
            line(619, 2_225),
            line(646, 2_169),
            line(4_000, 5_000),
        ))

        assertEquals(0, timeline.sync(619).scrollToIndex)
        assertEquals(0, timeline.sync(646).scrollToIndex)
        assertEquals(0, timeline.sync(2_169).scrollToIndex)

        val bothEnd = timeline.sync(2_225)
        assertEquals(setOf(0, 1), bothEnd.highlightedLineIndices)
        assertEquals(0, bothEnd.scrollToIndex)

        assertEquals(2, timeline.sync(3_400).scrollToIndex)
    }

    @Test
    fun explicitSeekReconstructsOverlappingFocusAtEntryAndVoiceEndBoundaries() {
        val fixture = song(
            line(0, 3_000),
            line(1_000, 4_000),
            line(2_000, 5_000),
            line(6_000, 7_000),
        )
        val playback = LyricTimeline(fixture)

        for (time in listOf(0L, 600L, 1_600L, 3_000L, 4_000L, 5_000L, 5_400L)) {
            val forward = playback.sync(time)
            val sought = LyricTimeline(fixture).sync(time, forceSeek = true)
            assertEquals("playing at $time", forward.playingLineIndices, sought.playingLineIndices)
            assertEquals("highlight at $time", forward.highlightedLineIndices, sought.highlightedLineIndices)
            assertEquals("focus at $time", forward.scrollToIndex, sought.scrollToIndex)
        }
    }

    @Test
    fun xbgEarlierVoiceRaisesGroupAndExtendsItsRawActiveWindow() {
        val main = voice(1_000, 2_500)
        val background = voice(800, 3_000)
        val timeline = LyricTimeline(song(LyricLine(1_000, 2_500, main, background,
            paragraphBegin = 1_000, paragraphEnd = 2_500)))
        val measured = timeline.lines.single()

        assertEquals(200L, measured.entryAt)
        assertEquals(800L, measured.originalBegin)
        assertEquals(3_000L, measured.originalEnd)
        assertTrue(measured.backgroundAbove)

        assertEquals(emptySet<Int>(), timeline.sync(199).playingLineIndices)
        val backgroundPlaying = timeline.sync(200)
        assertEquals(setOf(0), backgroundPlaying.playingLineIndices)
        assertEquals(setOf(0), backgroundPlaying.expandedBackgroundLineIndices)

        val mainFinished = timeline.sync(2_600)
        assertEquals(setOf(0), mainFinished.playingLineIndices)
        assertEquals(setOf(0), mainFinished.expandedBackgroundLineIndices)

        val ended = timeline.sync(3_000)
        assertTrue(ended.isEndOfSong)
        assertTrue(ended.playingLineIndices.isEmpty())
        assertTrue(ended.expandedBackgroundLineIndices.isEmpty())
    }

    @Test
    fun laterOrEqualXbgStaysBelowMain() {
        val timeline = LyricTimeline(song(
            LyricLine(1_000, 2_000, voice(1_000, 1_500), voice(1_000, 2_000)),
            LyricLine(3_000, 4_000, voice(3_000, 3_500), voice(3_100, 4_000)),
        ))

        assertFalse(timeline.lines[0].backgroundAbove)
        assertFalse(timeline.lines[1].backgroundAbove)
    }

    @Test
    fun explicitVoiceBoundsCarryLineTimedXbgWithoutWordTokens() {
        val main = LyricVoice(text = "main", tokens = emptyList(), begin = 1_000, end = 2_500)
        val background = LyricVoice(text = "backing", tokens = emptyList(), begin = 800, end = 3_000)
        val measured = LyricTimeline(song(LyricLine(1_000, 3_000, main, background))).lines.single()

        assertEquals(800L, measured.originalBegin)
        assertEquals(3_000L, measured.originalEnd)
        assertEquals(1_000L, measured.mainBegin)
        assertEquals(2_500L, measured.sweepTailEnd)
        assertTrue(measured.backgroundAbove)
    }

    @Test
    fun timedWordsTakePrecedenceOverWiderVoiceAndParagraphBounds() {
        val main = LyricVoice(
            text = "main",
            tokens = listOf(LyricToken(1_000, 1_500, "main")),
            begin = 700,
            end = 2_000,
        )
        val background = LyricVoice(
            text = "backing",
            tokens = listOf(LyricToken(1_100, 1_800, "backing")),
            begin = 600,
            end = 2_200,
        )
        val measured = LyricTimeline(song(LyricLine(600, 2_200, main, background,
            paragraphBegin = 600, paragraphEnd = 2_200))).lines.single()

        assertEquals(1_000L, measured.originalBegin)
        assertEquals(1_800L, measured.originalEnd)
        assertEquals(1_000L, measured.mainBegin)
        assertEquals(1_500L, measured.sweepTailEnd)
        assertFalse(measured.backgroundAbove)
    }

    @Test
    fun shortOverlapKeepsThePreviousXbgOpenUntilTheFollowingGroupEnters() {
        val timeline = LyricTimeline(song(
            LyricLine(0, 1_000, voice(0, 1_000), voice(0, 1_000)),
            line(950, 2_000),
            line(3_000, 3_500),
        ))

        val shared = timeline.sync(950)
        assertTrue(0 in shared.playingLineIndices)
        assertEquals(setOf(0, 1), shared.highlightedLineIndices)
        assertEquals(setOf(0), shared.expandedBackgroundLineIndices)

        val lingering = timeline.sync(1_000)
        assertEquals(setOf(0), lingering.expandedBackgroundLineIndices)

        val between = timeline.sync(2_000)
        assertEquals(setOf(0), between.expandedBackgroundLineIndices)

        val following = timeline.sync(2_400)
        assertEquals(setOf(2), following.playingLineIndices)
        assertEquals(setOf(2), following.highlightedLineIndices)
        assertTrue(following.expandedBackgroundLineIndices.isEmpty())
    }

    @Test
    fun interludeUsesRawGapAtExactSevenSecondBoundary() {
        val timeline = LyricTimeline(song(line(0, 1_000), line(8_000, 9_000)))
        val interlude = timeline.interludes.single()

        assertEquals(LyricTimeline.Interlude(0, 1, 1_000, 8_000), interlude)
        val focus = timeline.sync(1_000)
        assertTrue(focus.isFocusOnInterlude)
        assertEquals(interlude, focus.activeInterlude)
        assertTrue(focus.playingLineIndices.isEmpty())
        assertTrue(focus.highlightedLineIndices.isEmpty())

        val stillFocus = timeline.sync(7_399)
        assertTrue(stillFocus.isFocusOnInterlude)

        val entering = timeline.sync(7_400)
        assertFalse(entering.isFocusOnInterlude)
        assertEquals(setOf(1), entering.playingLineIndices)
        assertEquals(1, entering.scrollToIndex)
        assertEquals(interlude, entering.activeInterlude)

        val afterGap = timeline.sync(8_000)
        assertNull(afterGap.activeInterlude)
        assertEquals(setOf(1), afterGap.playingLineIndices)
    }

    @Test
    fun gapBelowSevenSecondsDoesNotCreateInterludeOrDropLingeringLine() {
        val timeline = LyricTimeline(song(line(0, 1_000), line(7_999, 9_000)))

        assertTrue(timeline.interludes.isEmpty())
        val lingering = timeline.sync(5_000)
        assertFalse(lingering.isFocusOnInterlude)
        assertEquals(setOf(0), lingering.highlightedLineIndices)
        assertEquals(0, lingering.scrollToIndex)
    }

    @Test
    fun interludeThresholdAndFocusAreTakenFromUnadvancedTimes() {
        val exact = LyricTimeline(song(line(0, 1_000), line(8_000, 9_000)))
        val longer = LyricTimeline(song(line(0, 1_000), line(8_300, 9_000)))

        assertEquals(7_000L, exact.interludes.single().end - exact.interludes.single().start)
        assertEquals(7_300L, longer.interludes.single().end - longer.interludes.single().start)
        assertEquals(7_400L, exact.lines[1].entryAt)
        assertEquals(7_700L, longer.lines[1].entryAt)
    }

    @Test
    fun seekRebuildsTheSameStateAsPlaybackCrossingTheBoundaries() {
        val fixture = song(line(0, 1_000), line(950, 2_000), line(2_600, 3_000))
        val playback = LyricTimeline(fixture)
        val times = listOf(0L, 914L, 915L, 949L, 950L, 999L, 1_000L, 1_999L, 2_000L, 2_600L)

        for (time in times) {
            val forward = playback.sync(time)
            val sought = LyricTimeline(fixture).sync(time, forceSeek = true)
            assertEquals("playing at $time", forward.playingLineIndices, sought.playingLineIndices)
            assertEquals("highlight at $time", forward.highlightedLineIndices, sought.highlightedLineIndices)
            assertEquals("tail at $time", forward.sweepTailLineIndices, sought.sweepTailLineIndices)
            assertEquals("render at $time", forward.renderLineIndices, sought.renderLineIndices)
            assertEquals("expanded at $time", forward.expandedBackgroundLineIndices, sought.expandedBackgroundLineIndices)
            assertEquals("focus at $time", forward.scrollToIndex, sought.scrollToIndex)
        }
    }

    @Test
    fun compositeBoundarySeekMatchesMonotonicPlaybackAtEveryEdgeAndNeighbor() {
        val background = LyricVoice(
            text = "backing",
            tokens = emptyList(),
            begin = 12_000,
            end = 13_500,
        )
        val fixture = song(
            line(0, 1_000),
            line(950, 1_800),
            line(2_000, 3_200),
            line(2_300, 3_800),
            line(4_000, 5_000),
            line(4_000, 5_000),
            LyricLine(12_000, 13_500, voice(12_200, 13_000), background),
        )
        val playback = LyricTimeline(fixture)
        val boundaries = sortedSetOf(0L)
        for (line in playback.lines) {
            for (edge in listOf(
                line.entryAt,
                line.activeEnd,
                line.originalBegin,
                line.originalEnd,
                line.sweepTailEnd,
            )) {
                boundaries += (edge - 1).coerceAtLeast(0L)
                boundaries += edge
                boundaries += edge + 1
            }
        }
        for (gap in playback.interludes) {
            boundaries += (gap.start - 1).coerceAtLeast(0L)
            boundaries += gap.start
            boundaries += gap.start + 1
            boundaries += gap.end - 1
            boundaries += gap.end
            boundaries += gap.end + 1
        }

        assertEquals(1, playback.interludes.size)
        for (time in boundaries) {
            val forward = playback.sync(time)
            val sought = LyricTimeline(fixture).sync(time, forceSeek = true)
            assertEquals("playing at $time", forward.playingLineIndices, sought.playingLineIndices)
            assertEquals("highlight at $time", forward.highlightedLineIndices, sought.highlightedLineIndices)
            assertEquals("render at $time", forward.renderLineIndices, sought.renderLineIndices)
            assertEquals("expanded at $time", forward.expandedBackgroundLineIndices, sought.expandedBackgroundLineIndices)
            assertEquals("tail at $time", forward.sweepTailLineIndices, sought.sweepTailLineIndices)
            assertEquals("scroll at $time", forward.scrollToIndex, sought.scrollToIndex)
            assertEquals("latest at $time", forward.latestHighlightedIndex, sought.latestHighlightedIndex)
            assertEquals("interlude at $time", forward.activeInterlude, sought.activeInterlude)
            assertEquals("gap focus at $time", forward.isFocusOnInterlude, sought.isFocusOnInterlude)
            assertEquals("end at $time", forward.isEndOfSong, sought.isEndOfSong)
        }
    }

    @Test
    fun shortOverlapSeekKeepsTheEarliestHighlightedGroupWhenSongIndicesAreUnsorted() {
        val lyrics = song(
            line(0, 1_000),
            line(950, 2_200),
            line(949, 2_000),
        )
        val timeline = LyricTimeline(lyrics)

        assertEquals(1_000L, timeline.lines[0].activeEnd)

        val sought = timeline.sync(1_600, forceSeek = true)
        assertEquals(setOf(1, 2), sought.playingLineIndices)
        assertEquals(setOf(0, 1, 2), sought.highlightedLineIndices)
        assertEquals(0, sought.scrollToIndex)

        val forward = LyricTimeline(lyrics)
        val boundaries = forward.lines.flatMap { listOf(it.entryAt, it.activeEnd) }
        for (time in boundaries.filter { it < 1_600L }.distinct().sorted()) forward.sync(time)
        assertEquals(forward.sync(1_600L).scrollToIndex, sought.scrollToIndex)
    }

    @Test
    fun backwardCorrectionClearsLinesThatHaveNotStartedAtTheNewPosition() {
        val timeline = LyricTimeline(song(line(1_000, 2_000), line(3_000, 4_000)))

        val later = timeline.sync(3_500)
        assertEquals(setOf(1), later.playingLineIndices)

        val rewound = timeline.sync(399)
        assertTrue(rewound.isTimeJumped)
        assertTrue(rewound.playingLineIndices.isEmpty())
        assertTrue(rewound.highlightedLineIndices.isEmpty())
        assertEquals(0, rewound.scrollToIndex)

        val first = timeline.sync(600)
        assertFalse(first.isTimeJumped)
        assertEquals(setOf(0), first.playingLineIndices)
    }

    @Test
    fun endFocusUsesLastLineInTimelineRatherThanArrayOrder() {
        val timeline = LyricTimeline(song(
            line(5_000, 6_000),
            line(1_000, 2_000),
        ))

        assertEquals(1, timeline.sync(0).scrollToIndex)
        assertEquals(1, timeline.sync(1_600).scrollToIndex)
        val ended = timeline.sync(6_000)
        assertTrue(ended.isEndOfSong)
        assertEquals(0, ended.scrollToIndex)
        assertTrue(ended.highlightedLineIndices.isEmpty())
    }

    @Test
    fun onlyFiftyMillisecondsOfSungOverlapOrMoreHoldsTwoHighlights() {
        for (mode in listOf("Word", "Line")) for (overlap in listOf(0L, 1L, 49L, 50L, 51L)) {
            val start = 1_000L - overlap
            val fixture = song(line(0, 1_000), line(start, 8_000), line(10_000, 11_000)).copy(timing = mode)
            val playback = LyricTimeline(fixture)
            val expected = if (overlap >= 50L) setOf(0, 1) else setOf(1)
            val cue = playback.lines[1].entryAt
            assertEquals(setOf(0), playback.sync(cue - 1).highlightedLineIndices)
            for (time in listOf(cue, start, 1_001L, 8_500L)) {
                val result = playback.sync(time)
                assertEquals("$mode $overlap at $time", expected, result.highlightedLineIndices)
                assertEquals(expected.first(), result.scrollToIndex)
                assertEquals(expected, LyricTimeline(fixture).sync(time, forceSeek = true).highlightedLineIndices)
            }
            // A slow frame may skip both the entry and the end of the old voice.
            val skipped = LyricTimeline(fixture)
            skipped.sync(750L)
            val after = skipped.sync(1_010L)
            assertEquals(setOf(1), after.playingLineIndices)
            assertEquals(expected, after.highlightedLineIndices)
            assertEquals(setOf(2), playback.sync(9_400).highlightedLineIndices)
            assertEquals(1_000L, playback.lines.first().mainEnd)
        }
    }

    @Test
    fun subThresholdTailsDoNotHoldTheGroupOrReenterOnALaterLeadIn() {
        val timeline = LyricTimeline(song(line(0, 1_000), line(951, 2_200), line(950, 2_000)))
        assertEquals(setOf(0, 2), timeline.sync(950).highlightedLineIndices)
        val next = timeline.sync(951)
        assertEquals(setOf(1, 2), next.highlightedLineIndices)
        assertEquals(2, next.scrollToIndex)
        assertEquals(setOf(0), next.sweepTailLineIndices)
        assertTrue(timeline.sync(1_000).sweepTailLineIndices.isEmpty())
        assertEquals(setOf(1, 2), timeline.sync(1_600, forceSeek = true).highlightedLineIndices)
    }

    @Test
    fun aBackingOnlyOverlapUsesTheSameFiftyMillisecondBoundary() {
        val first = LyricLine(0, 2_000, voice(0, 1_000), voice(0, 2_000))
        for (overlap in listOf(49L, 50L)) {
            val t = LyricTimeline(song(first, line(2_000 - overlap, 4_000)))
            t.sync(1_900)
            val after = t.sync(1_980)
            assertEquals(overlap >= 50, 0 in after.highlightedLineIndices)
            assertEquals(overlap >= 50, 0 in after.expandedBackgroundLineIndices)
            assertTrue(after.sweepTailLineIndices.isEmpty())
            assertEquals(2_000L, t.lines.first().originalEnd)
        }
    }

    @Test
    fun emptySongHasNoInterludeAndStableOriginFocus() {
        val timeline = LyricTimeline(LyricSong())
        val snapshot = timeline.sync(42)

        assertFalse(snapshot.isEndOfSong)
        assertFalse(snapshot.isFocusOnInterlude)
        assertTrue(snapshot.highlightedLineIndices.isEmpty())
        assertEquals(0, snapshot.scrollToIndex)
    }

    private fun line(begin: Long, end: Long, background: LyricVoice = LyricVoice()): LyricLine =
        LyricLine(begin, end, voice(begin, end), background)

    private fun voice(begin: Long, end: Long): LyricVoice =
        LyricVoice(text = "word", tokens = listOf(LyricToken(begin, end, "word")))

    private fun song(vararg lines: LyricLine): LyricSong =
        LyricSong(timing = "Word", lines = lines.toList())
}
