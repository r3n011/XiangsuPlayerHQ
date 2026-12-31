package io.github.zennmn.lyrickt

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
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
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NativeLyricsViewTest {
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun nextMeasuredRowWarmsOutsideTheViewportThenDrawsWhenItEnters() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = object : NativeLyricsView(host.get(), applyViewportFade = false) {
                override fun isHardwareAccelerated() = true
                fun recordUpcoming(row: View) {
                    val canvas = object : Canvas() { override fun isHardwareAccelerated() = true }
                    drawChild(canvas, row, drawingTime)
                }
            }
            val song = longSong(lineCount = 32)
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 600))
            })
            view.setDistanceBlur(false, 0)
            view.layoutNowForTest(600)
            view.playbackPositionReader = { 200L }
            view.setSong(song, 200L, true)
            view.layoutNowForTest(600)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
            view.runSingleFrameForTest()
            val ink = (0 until view.childCount).map { view.getChildAt(it) as LyricInkView }
            val next = checkNotNull(ink.firstOrNull { it.top >= view.height + it.drawingOutsetPx }) {
                "Expected a row below the viewport, got ${ink.map { it.top to it.drawingOutsetPx }}"
            }
            val index = view.getChildAdapterPosition(next)
            view.recordUpcoming(next)
            assertTrue(next.drawingDeferred)
            assertTrue(LyricInkView::class.java.getDeclaredField("prewarmed").apply { isAccessible = true }.getBoolean(next))
            val startY = next.translationY
            next.translationY = (view.height - next.top - 1).toFloat()
            view.runSingleFrameForTest()
            assertFalse(next.drawingDeferred)
            next.translationY = startY
            view.setMotionPaused(true)
            view.syncPlayback(song.lines[index].begin + 300L, false, discontinuity = true)
            view.layoutNowForTest(600)
            val row = view.row(index)
            val pixels = Bitmap.createBitmap(680, 600, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(pixels))
            assertTrue((row.top until row.bottom).any { y -> (0 until pixels.width).any { x -> pixels.getPixel(x, y) != 0 } })
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun warmupCoversAnEnteringRowAndNeverDefersAPreviewOrTheFirstVisiblePixel() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = object : NativeLyricsView(host.get(), applyViewportFade = false) {
                override fun isHardwareAccelerated() = true
                fun record(row: View) {
                    val node = android.graphics.RenderNode("entry")
                    node.setPosition(0, 0, width, height)
                    val canvas = node.beginRecording()
                    try { drawChild(canvas, row, drawingTime) } finally { node.endRecording() }
                }
            }
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 600))
            })
            view.layoutNowForTest(600)
            view.playbackPositionReader = { 200L }
            view.setSong(longSong(lineCount = 32), 200L, true)
            view.layoutNowForTest(600)
            val row = view.row(2)
            assertTrue(row.top in 0 until view.height)
            row.translationY = (view.height + 10 - row.top).toFloat()
            view.record(row)
            assertTrue(row.drawingDeferred)
            assertTrue(LyricInkView::class.java.getDeclaredField("prewarmed").apply { isAccessible = true }.getBoolean(row))
            ShadowSystemClock.advanceBy(Duration.ofMillis(900))
            view.runSingleFrameForTest()
            assertFalse(row.drawingDeferred)
            view.previewSeek(4_100L, dragging = true)
            row.translationY = view.height.toFloat()
            view.record(row)
            assertFalse(row.drawingDeferred)
        }
    }

    @Test
    fun suspendedViewportLaysOutAndBlursRowsWithoutReadingTheClockUntilResumed() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get(), applyViewportFade = false)
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            val lines = List(40) { index ->
                val start = index * 2_000L
                val word = LyricToken(start, start + 1_800, "line $index")
                LyricLine(start, word.end, LyricVoice(word.text, tokens = listOf(word)))
            }
            var clock = 4_400L
            var reads = 0
            view.playbackPositionReader = { reads++; clock }
            view.setMotionPaused(true)
            view.setViewport(500f, LyricTypography())
            view.setDistanceBlur(true, 0)
            view.setPreparedSong(NativeLyricsView.prepareSong(LyricSong(timing = "Word", duration = 80_000L, lines = lines)),
                clock, playing = true)
            view.layoutForTest()
            assertEquals(2, view.focusedAdapterPositionForTest())
            val focused = view.row(2)
            val blur = view.blurRadiusTenthsAt(3)
            assertTrue(blur > 0)
            assertEquals(0, view.blurRadiusTenthsAt(2))
            assertEquals(4_400L, focused.position)

            view.syncPlayback(4_820L, playing = true)
            assertEquals(4_820L, focused.position)
            view.resetFrameWorkCountersForTest()
            clock = 5_120L
            val looper = shadowOf(Looper.getMainLooper())
            looper.idleFor(Duration.ofMillis(600))
            assertEquals(0, reads)
            assertEquals(0L, view.frameWorkCountersForTest().frames)
            assertEquals(0L, view.frameWorkCountersForTest().rowBinds)
            assertEquals(4_820L, focused.position)
            assertEquals(blur, view.blurRadiusTenthsAt(3))

            view.setMotionPaused(false)
            view.syncPlayback(clock, playing = true)
            // The live clock keeps re-posting frames. Step one frame as in the other playing-clock tests.
            view.runSingleFrameForTest()
            assertTrue(reads > 0)
            assertEquals(clock, focused.position)
            assertEquals(blur, view.blurRadiusTenthsAt(3))
            assertEquals(0, view.blurRadiusTenthsAt(2))
        }
    }

    @Test
    fun suspendedViewportStopsPendingSeekAndRowFramesUntilItsLivePositionIsApplied() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get(), applyViewportFade = false)
            host.get().setContentView(view)
            view.setSong(song("first"), 1_600L)
            view.layoutForTest()
            view.onSeek = {}
            assertTrue(view.row().performClick())
            view.layoutForTest()
            assertEquals(1_000L, view.row().position)

            view.setMotionPaused(true)
            view.resetFrameWorkCountersForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9))
            assertEquals(0L, view.frameWorkCountersForTest().frames)
            assertTrue(view.row().motionPaused)
            assertFalse(view.row().reduceMotion)
            assertEquals(1_000L, view.row().position)

            view.confirmSeek(1_900L, playing = false)
            assertEquals(1_900L, view.row().position)
            view.setMotionPaused(false)
            view.runSingleFrameForTest()
            assertFalse(view.row().motionPaused)
            assertFalse(view.row().reduceMotion)
        }
    }

    @Test
    fun wordLeadChangesOnlyTheSweepAfterApplyingTheMediaOffset() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            val main = LyricVoice(tokens = listOf(LyricToken(1_000, 5_000, "光", pronunciation = "guāng")))
            view.wordLeadMs = 50L
            view.lyricOffsetMs = 300L
            view.setSong(LyricSong("Word", lines = listOf(LyricLine(1_000, 5_000, main))), 1_280L, false)
            view.layoutForTest()
            val row = view.row()
            assertEquals(980L, row.position)
            assertEquals(1_030L, row.sweepPosition)
            assertFalse(row.glowInRange)
            view.syncPlayback(1_320L, false)
            view.runSingleFrameForTest()
            assertTrue(row.glowInRange)
            view.wordLeadMs = -80L
            view.runSingleFrameForTest()
            assertEquals(1_020L, row.position)
            assertEquals(940L, row.sweepPosition)
            assertTrue(row.glowInRange)
            view.wordLeadMs = 50L
            view.lyricOffsetMs = 1_350L
            view.runSingleFrameForTest()
            assertEquals(0L, row.position)
            assertEquals(20L, row.sweepPosition)
            view.lyricOffsetMs = -130L
            view.runSingleFrameForTest()
            assertEquals(1_450L, row.position)
            assertEquals(1_500L, row.sweepPosition)
            var target = -1L
            view.onSeek = { target = it }
            assertTrue(row.performClick())
            assertEquals(870L, target)
        }
    }

    @Test
    fun pausedOffsetRefreshesInkAndTapAndLongPressUseMediaTime() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            val seeks = mutableListOf<Long>()
            var pressed = -1L
            view.onSeek = { seeks.add(it) }
            view.onLyricLongPress = { pressed = it; true }
            view.setSong(song("first"), 1_600L)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            view.lyricOffsetMs = 300L
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
            assertEquals(1_300L, view.row().position)
            assertTrue(seeks.isEmpty())
            assertTrue(view.row().performLongClick())
            assertEquals(1_300L, pressed)
            view.row().performClick()
            view.layoutForTest()
            assertEquals(listOf(1_300L), seeks)
            assertEquals(1_000L, view.row().position)
            view.confirmSeek(1_330L, false, requestedPositionMs = seeks.single())
            view.layoutForTest()
            assertEquals(1_030L, view.row().position)
            view.lyricOffsetMs = -1_500L
            view.row().performClick()
            assertEquals(0L, seeks.last())
        }
    }

    @Test
    fun draggingUsesTheLatestPositionWithNoBlurOrOvershootAndResumesOnRelease() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(600)
            view.onSeek = { error("Scrubbing cannot request playback") }
            view.lyricOffsetMs = 300L
            view.setSong(longSong(lineCount = 40), 500L, false)
            view.layoutForTest(600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertTrue(view.blurRadiusTenthsAt(1) > 0)
            view.previewSeek(42_400, dragging = true)
            view.previewSeek(8_400, dragging = true)
            view.syncPlayback(510L, false)
            view.runSingleFrameForTest()
            view.layoutNowForTest(600)
            assertTrue(view.isScrubbing)
            assertEquals(4, view.focusedAdapterPositionForTest())
            assertEquals(8_100L, view.row(4).position)
            assertEquals(0, view.blurRadiusTenthsAt(3))
            assertEquals(LyricSpring.scrub, view.scrollParametersForTest())
            ShadowSystemClock.advanceBy(Duration.ofMillis(80))
            view.runSingleFrameForTest()
            view.previewSeek(2_500L, dragging = true)
            view.runSingleFrameForTest()
            view.layoutNowForTest(600)
            val target = view.row(1)
            val origin = target.translationY
            assertTrue(origin < 0f)
            var last = origin
            repeat(35) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(16))
                view.runSingleFrameForTest()
                assertTrue(target.translationY in last..0f)
                last = target.translationY
            }
            assertEquals(0f, last, .1f)
            assertEquals(0, view.blurRadiusTenthsAt(2))
            view.previewSeek(2_500L)
            view.confirmSeek(2_540L, false, 2_500L)
            view.layoutForTest(600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertFalse(view.isScrubbing)
            assertEquals(2_240L, view.row(1).position)
            assertTrue(view.blurRadiusTenthsAt(2) > 0)
        }
    }

    @Test
    fun scrubbingEveryFrameKeepsThePreviewVisibleAcrossFastReversals() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(600)
            view.setFocusCenter(300f)
            view.setSong(longSong(lineCount = 120), 200L)
            view.layoutForTest(600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            view.resetFrameWorkCountersForTest()
            val path = (1..20) + listOf(80, 119, 30, 60) + (59 downTo 40)
            for (index in path) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(8))
                view.previewSeek(2_000L * index + 200L, dragging = true)
                view.runSingleFrameForTest()
                view.layoutNowForTest(600)
                val row = view.row(index)
                assertEquals(index, view.focusedAdapterPositionForTest())
                assertTrue("Row $index at ${row.y}, height ${row.height}", row.y >= 0f && row.y + row.height <= view.height)
            }
            val work = view.frameWorkCountersForTest()
            assertTrue("extra layout=${work.maxExtraLayoutPixels}", work.maxExtraLayoutPixels <= view.height / 3)
        }
    }

    @Test
    fun seekPreviewIgnoresStaleSamplesAndSurvivesSameSongReplacement() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(song("first"), 1_100L)
            view.layoutForTest()
            assertEquals(1_100L, view.row().position)

            view.previewSeek(1_500L)
            view.syncPlayback(1_230L, false, discontinuity = true)
            view.layoutForTest()
            assertEquals(1_500L, view.row().position)

            view.previewSeek(1_700L)
            view.replaceSong(song("refreshed"))
            view.syncPlayback(1_500L, false, discontinuity = true)
            view.confirmSeek(1_510L, false, requestedPositionMs = 1_500L)
            view.layoutForTest()
            assertEquals(1_700L, view.row().position)

            view.confirmSeek(1_730L, false, requestedPositionMs = 1_700L)
            view.layoutForTest()
            assertEquals(1_730L, view.row().position)

            view.previewSeek(1_950L, dragging = true)
            view.replaceSong(song("static").copy(timing = "None"))
            assertFalse(view.isScrubbing)
            view.syncPlayback(1_260L, false, discontinuity = true)
            view.replaceSong(song("timed again"))
            view.layoutForTest()
            assertEquals(1_260L, view.row().position)
        }
    }

    @Test
    fun aHostWithoutSeekConfirmationResumesItsLatestClockSample() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            val requested = ArrayList<Long>()
            view.onSeek = { requested.add(it) }
            view.setSong(song("first"), 1_520L)
            view.layoutForTest()

            view.row().performClick()
            view.syncPlayback(1_610L, false)
            view.layoutForTest()
            assertEquals(listOf(1_000L), requested)
            assertEquals(1_000L, view.row().position)

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
            view.layoutForTest()
            assertEquals(1_610L, view.row().position)
        }
    }

    @Test
    fun anAuthoritativePositionReaderHoldsDuringAStallAndUsesTheNextReading() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            var sourcePosition: Long? = 1_520L
            view.playbackPositionReader = { sourcePosition }
            view.setSong(song("first"), 1_520L)
            view.layoutForTest()
            view.syncPlayback(1_520L, playing = true)
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(200))
            view.runSingleFrameForTest()
            assertEquals(1_520L, view.row().position)

            sourcePosition = 1_610L
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(100))
            view.runSingleFrameForTest()
            assertEquals(1_610L, view.row().position)

            sourcePosition = null
            view.syncPlayback(1_800L, playing = true)
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(100))
            view.runSingleFrameForTest()
            assertEquals(1_610L, view.row().position)
        }
    }

    @Test
    fun lyricsStayVisibleAndAcceptTheFirstTapAfterTheFinalLine() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            val seeks = mutableListOf<Long>()
            view.onSeek = { seeks += it }
            val song = longSong().copy(duration = 40_000L)
            view.setSong(song, 19_500L, playing = false)
            view.layoutForTest()
            for (position in listOf(20_000L, 24_000L, 40_000L)) {
                view.syncPlayback(position, playing = false)
                view.layoutForTest()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
                val last = view.row(9)
                assertEquals(1f, last.wrapperOpacity, 0f)
                assertEquals(0f, last.currentAlpha(SystemClock.uptimeMillis()), .001f)
            }

            val at = SystemClock.uptimeMillis()
            val y = view.row(9).let { it.y + it.height / 2f }
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(at, at, action, 180f, y, 0)
                try { view.dispatchTouchEvent(event) } finally { event.recycle() }
            }
            view.layoutForTest()
            assertEquals(listOf(18_000L), seeks)
        }
    }

    @Test
    fun aStoppedTailConfirmsARepeatAndResumesReadingWordTime() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(280)
            val end = 20_000L
            var sourcePosition = end
            val posted = view.javaClass.getDeclaredField("framePosted").apply { isAccessible = true }
            val frame = view.javaClass.getDeclaredField("animateFrame").apply { isAccessible = true }.get(view) as Runnable
            fun advanceFrame(ms: Long) {
                assertTrue(posted.getBoolean(view))
                view.removeCallbacks(frame)
                ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
                frame.run()
            }

            view.playbackPositionReader = { sourcePosition }
            view.setLightweightMode(true)
            view.setSong(longSong(), end, playing = true, allowBackwardCorrection = true)
            view.layoutForTest(280)
            assertFalse(posted.getBoolean(view))

            sourcePosition = 0L
            view.syncPlayback(sourcePosition, playing = true)
            advanceFrame(220L)
            assertEquals(end, view.row(9).position)
            assertFalse(posted.getBoolean(view))

            sourcePosition = 300L
            view.syncPlayback(sourcePosition, playing = true)
            advanceFrame(64L)
            assertEquals(end, view.row(9).position)
            sourcePosition = end - 70L
            advanceFrame(160L)
            assertEquals(end, view.row(9).position)
            assertFalse(posted.getBoolean(view))

            sourcePosition = 220L
            view.syncPlayback(sourcePosition, playing = true)
            advanceFrame(64L)
            assertEquals(9, view.focusedAdapterPositionForTest())
            sourcePosition = 420L
            advanceFrame(100L)
            view.layoutNowForTest(280)
            assertEquals(0, view.focusedAdapterPositionForTest())
            assertEquals(420L, view.row(0).position)

            sourcePosition = 780L
            advanceFrame(64L)
            assertEquals(780L, view.row(0).position)
            assertEquals(1f, view.row(0).alphaAt(SystemClock.uptimeMillis()), .001f)
        }
    }

    @Test
    fun aConfirmedPushedRewindClearsBrowsingAtTheTail() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(280)
            view.setSong(longSong(), 20_000L, playing = true, allowBackwardCorrection = true)
            view.layoutForTest(280)
            view.browseToForTest(5)

            view.syncPlayback(200L, playing = true)
            view.runSingleFrameForTest()
            assertTrue(view.isBrowsingForTest())

            ShadowSystemClock.advanceBy(Duration.ofMillis(150))
            view.syncPlayback(350L, playing = true)
            view.runSingleFrameForTest()
            view.layoutNowForTest(280)
            assertFalse(view.isBrowsingForTest())
            assertEquals(0, view.focusedAdapterPositionForTest())
            assertEquals(350L, view.row(0).position)
        }
    }

    @Test
    fun pausedScrubsRebuildGapFocusAndRealignTheSameLyricAfterBrowsing() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(280)
            val center = 140f
            val looper = shadowOf(Looper.getMainLooper())
            val song = longSong().let { it.copy(lines = it.lines.take(3) + it.lines.drop(7)) }
            view.setFocusCenter(center)
            view.setSong(song, 500L)
            view.layoutForTest(280)

            fun scrub(position: Long) {
                view.confirmSeek(position, playing = false)
                view.layoutForTest(280)
                looper.idleFor(Duration.ofSeconds(2))
            }
            fun assertCentered(index: Int) {
                val focus = checkNotNull(view.findViewHolderForAdapterPosition(index)).itemView
                assertEquals(index, view.focusedAdapterPositionForTest())
                assertEquals(center, focus.y + focus.height * .5f, 1f)
            }

            scrub(3_900L)
            assertCentered(2)
            view.browseToForTest(2, offset = 40)
            val displaced = view.row(2)
            assertTrue(abs(center - (displaced.y + displaced.height * .5f)) > 10f)
            scrub(4_200L)
            assertFalse(view.isBrowsingForTest())
            assertCentered(2)
            view.confirmSeek(4_250L, playing = false)
            view.runSingleFrameForTest()
            assertCentered(2)
            assertEquals(0f, view.row(2).translationY, .001f)

            scrub(9_000L)
            assertTrue(view.findViewHolderForAdapterPosition(3)?.itemView is LyricInterludeView)
            assertCentered(3)
            scrub(2_400L)
            assertCentered(1)
            assertEquals(2_400L, view.row(1).position)
        }
    }

    @Test
    fun centersTheMeasuredGroupAgainWhenAnnotationsChangeItsHeight() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.showAnnotations(translation = false, pronunciation = false)
            view.setFocusCenter(320f)
            view.setSong(song("translation adds another row"), 1_500L)
            view.layoutForTest()
            val initialHeight = view.row().height
            assertEquals(320f, view.row().top + initialHeight * .5f, 1f)

            view.showAnnotations(translation = true, pronunciation = false)
            view.layoutForTest()
            val expandedHeight = view.row().height
            assertTrue(expandedHeight > initialHeight)
            assertEquals(320f, view.row().top + expandedHeight * .5f, 1f)
        }
    }

    @Test
    fun creditsBlurDuringLyricsAndClearAtTheEnd() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(song("").copy(credits = listOf("Writer")), 1_500L)
            view.layoutForTest()
            fun creditsRenderEffect(): Any? {
                val credits = checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView
                return credits.javaClass.getDeclaredField("rowRenderEffect")
                    .apply { isAccessible = true }.get(credits)
            }

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            assertTrue(creditsRenderEffect() != null)

            view.syncPlayback(2_200L, playing = false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            assertEquals(null, creditsRenderEffect())
        }
    }

    @Test
    fun portraitAnchorsInterludeDotsRatherThanTheNextLyric() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            val future = LyricLine(9_000L, 10_000L, LyricVoice("future"))
            view.setSong(LyricSong(timing = "Line", duration = 10_000L, lines = listOf(future)), 4_000L)
            view.layoutForTest()
            val dots = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView
            assertTrue(dots is LyricInterludeView)
            assertEquals(view.height * .1f, dots.top.toFloat(), 1f)
            assertEquals(view.interludeMargin(LyricMotion.karaokeRowTopPaddingDp),
                checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView.top - dots.bottom)
        }
    }

    @Test
    fun interludeBalancesAdjacentSpacingAndKeepsFocusUntilTheAuthoredBoundary() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            val lines = listOf(
                LyricLine(0L, 2_000L, LyricVoice("previous")),
                LyricLine(12_000L, 14_000L, LyricVoice("next")),
            )
            view.setSong(LyricSong(timing = "Line", duration = 14_000L, lines = lines), 1_000L)
            view.layoutForTest()
            fun item(position: Int) = checkNotNull(view.findViewHolderForAdapterPosition(position)).itemView
            val lineSpacing = item(1).top - item(0).bottom
            assertTrue(lineSpacing > 0)

            view.syncPlayback(4_000L, playing = false, discontinuity = true)
            view.layoutForTest()
            val dots = item(1)
            assertTrue(dots is LyricInterludeView)
            assertEquals(view.interludeMargin(LyricMotion.karaokeRowBottomPaddingDp), dots.top - item(0).bottom)
            assertEquals(view.interludeMargin(LyricMotion.karaokeRowTopPaddingDp), item(2).top - dots.bottom)

            view.syncPlayback(11_800L, playing = false)
            view.layoutForTest()
            assertEquals(1, view.focusedAdapterPositionForTest())
            assertTrue(item(1) is LyricInterludeView)

            view.syncPlayback(12_000L, playing = false)
            view.layoutForTest()
            assertTrue(item(1) is LyricInkView)
            assertEquals(lineSpacing, item(1).top - item(0).bottom)
        }
    }

    private fun NativeLyricsView.interludeMargin(bodyPaddingDp: Float): Int {
        val metrics = resources.displayMetrics
        val padding = (LyricTypography().timedMainTextPx(metrics) * .4f).roundToInt()
        return padding - (bodyPaddingDp * metrics.density).roundToInt()
    }

    @Test
    fun annotationTogglePreservesTheInterludeAndTheFollowingRow() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.showAnnotations(translation = false, pronunciation = false)
            val future = LyricLine(12_000L, 14_000L, LyricVoice("future", translation = "translation"))
            view.setSong(LyricSong(timing = "Line", duration = 14_000L, lines = listOf(future)), 4_000L)
            view.layoutForTest()

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val start = view.row(1).y
            view.showAnnotations(translation = true, pronunciation = false)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, 680, 1_000)

            val dots = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView
            val next = checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView
            assertTrue(dots is LyricInterludeView)
            assertEquals(0f, dots.translationY, 0.001f)
            assertEquals(start, next.y, 1f)
            assertEquals(view.interludeMargin(LyricMotion.karaokeRowTopPaddingDp), next.top - dots.bottom)

            view.syncPlayback(10_000L, playing = false)
            view.layoutForTest()
            assertTrue(view.findViewHolderForAdapterPosition(0)?.itemView is LyricInterludeView)
            view.showAnnotations(translation = false, pronunciation = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            assertTrue(view.findViewHolderForAdapterPosition(0)?.itemView === dots)
        }
    }

    @Test
    fun clickingPastAnInterludeDoesNotReopenItAtAnEarlyDecoderReceipt() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.onSeek = {}
            val nextStart = 81_380L
            val lines = listOf(
                LyricLine(63_389L, 64_516L, LyricVoice("previous")),
                LyricLine(nextStart, 83_215L, LyricVoice("next")),
            )
            view.setSong(LyricSong(timing = "Line", duration = 85_000L, lines = lines), 67_000L)
            view.layoutForTest()
            assertTrue(view.findViewHolderForAdapterPosition(1)?.itemView is LyricInterludeView)
            checkNotNull(view.findViewHolderForAdapterPosition(2)).itemView.performClick()
            view.layoutForTest()
            view.resetFrameWorkCountersForTest()

            view.confirmSeek(nextStart - 22L, playing = false, requestedPositionMs = nextStart)
            view.layoutForTest()
            val target = checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView as LyricInkView
            assertEquals(nextStart, target.position)
            assertEquals(0L, view.frameWorkCountersForTest().focusUpdates)

            view.syncPlayback(nextStart - 3_000L, playing = false, discontinuity = true)
            view.layoutForTest()
            assertTrue(view.findViewHolderForAdapterPosition(1)?.itemView is LyricInterludeView)

            view.syncPlayback(nextStart - 800L, playing = false, discontinuity = true)
            view.layoutForTest()
            assertTrue(view.findViewHolderForAdapterPosition(1)?.itemView is LyricInkView)
            assertEquals(1, view.focusedAdapterPositionForTest())
        }
    }

    @Test
    fun timedDuetsUseChronologicalRowsForFocusAndClicks() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            val requested = ArrayList<Long>()
            view.onSeek = { requested += it }

            view.setSong(duetSong(), 100L)
            view.layoutForTest()
            val right = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView
            val left = checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView
            assertEquals("right", right.contentDescription)
            assertEquals("left", left.contentDescription)
            assertEquals(view.height * .1f, right.top.toFloat(), 1f)
            assertEquals(1f, (right as LyricInkView).alphaAt(SystemClock.uptimeMillis()), .001f)
            assertEquals(0f, (left as LyricInkView).alphaAt(SystemClock.uptimeMillis()), .001f)

            view.syncPlayback(700L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(800))
            assertEquals(view.height * .1f, right.top.toFloat(), 1f)
            assertEquals(1f, right.alphaAt(SystemClock.uptimeMillis()), .001f)
            assertEquals(1f, left.alphaAt(SystemClock.uptimeMillis()), .001f)

            view.confirmSeek(700L, playing = false)
            view.layoutForTest()
            assertEquals(view.height * .1f, right.top.toFloat(), 1f)
            assertEquals(1f, left.alphaAt(SystemClock.uptimeMillis()), .001f)

            right.performClick()
            left.performClick()
            assertEquals(listOf(619L, 646L), requested)
        }
    }

    @Test
    fun installingPlainTextWithAPlayingClockStartsAtTheTopAndKeepsTheClockForReplacement() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            // Drive layout and the clock explicitly so scheduled frames cannot run to the end of the song.
            view.setLightweightMode(true)
            val timed = longSong()
            val plain = timed.copy(timing = "None", lines = List(80) { LyricLine(0, 0, LyricVoice("plain $it")) })
            view.onSeek = { error("plain text dispatched a seek") }
            view.onLyricLongPress = { error("plain text dispatched a long press") }

            for (prepared in listOf(false, true)) {
                view.setSong(timed, 16_500L)
                view.layoutForTest()
                val layout = view.layoutManager as LinearLayoutManager
                assertTrue(layout.findFirstVisibleItemPosition() > 0)
                val anchorTime = SystemClock.uptimeMillis()
                if (prepared) view.setPreparedSong(NativeLyricsView.prepareSong(plain), 8_500L, playing = true)
                else view.setSong(plain, 8_500L, playing = true)
                view.layoutForTest()
                assertEquals(0, layout.findFirstVisibleItemPosition())
                assertEquals(view.paddingTop, view.row().top)
                assertTrue(!view.row().performClick())
                assertTrue(!view.row().performLongClick())

                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                view.replaceSong(timed)
                view.layoutForTest()
                view.runSingleFrameForTest()
                assertEquals(4, view.focusedAdapterPositionForTest())
                val focused = checkNotNull(layout.findViewByPosition(4)) as LyricInkView
                assertEquals(8_500L + SystemClock.uptimeMillis() - anchorTime, focused.position)
            }
        }
    }

    @Test
    fun staticLyricsKeepTheirInputOrder() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(LyricSong(
                timing = "None",
                duration = 3_000L,
                lines = listOf(
                    LyricLine(2_000L, 3_000L, LyricVoice("first")),
                    LyricLine(1_000L, 2_000L, LyricVoice("second")),
                ),
            ))
            view.layoutForTest()

            assertEquals("first", checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView.contentDescription)
            assertEquals("second", checkNotNull(view.findViewHolderForAdapterPosition(1)).itemView.contentDescription)
        }
    }

    @Test
    fun naturalHandoffHoldsThenFadesWhileBlurWaitsForTheOutgoingInk() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setFocusCenter(320f)
            view.setSong(longSong(), 1_600L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val old = view.row(0)
            val next = view.row(1)
            view.syncPlayback(2_000L, playing = false)
            val now = SystemClock.uptimeMillis()
            view.runSingleFrameForTest()
            view.layoutNowForTest(1_000)
            assertEquals(now + 200L, old.blurNotBefore)
            // The outgoing halo still holds 80 ms and fades over 150 ms.
            // The incoming halo starts with the word highlight, before the row's spring.
            assertEquals(1f, old.haloMaskAt(now + 80L), 0f)
            assertEquals(1f - AmllWordMotion.rowEase(.5f), old.haloMaskAt(now + 155L), .001f)
            assertEquals(0f, old.haloMaskAt(now + 230L), 0f)
            assertEquals(1f - exp(-1f), next.haloMaskAt(now + 20L), .001f)
            assertEquals(1f, next.haloMaskAt(now + 200L), 0f)
            val start = view.staggerAt(1)
            assertEquals(0f, next.currentAlpha(start), 0f)
            assertTrue(next.currentAlpha(start + 50L) in .01f..0.2f)
            fun radiusAt(delta: Long): Int {
                ShadowSystemClock.advanceBy(Duration.ofMillis(delta))
                view.runSingleFrameForTest()
                return view.blurRadiusTenthsAt(0)
            }
            assertEquals(0, radiusAt(100))
            assertEquals(0, radiusAt(100))
            val half = radiusAt(210)
            val full = radiusAt(210)
            assertTrue(half in 1 until full)
            assertEquals(full * AmllWordMotion.rowEase(.5f), half.toFloat(), 1f)
            assertEquals(full, radiusAt(100))
        }
    }

    @Test
    fun cancellingADelayedExitKeepsTheHaloAndResumesFromTheCurrentBrightness() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val row = LyricInkView(host.get())
            row.bind(longSong().lines.first(), "Word", "", "", false, false, false, 0)
            row.setLinePresentation(true, true, 0)
            row.setLinePresentation(false, false, 100, animationDelayMs = 20)
            assertEquals(320L, row.blurNotBefore)
            assertEquals(1f, row.haloMaskAt(200L), 0f)
            val interrupted = row.currentAlpha(200L)
            row.setLinePresentation(true, false, 200)
            assertEquals(0L, row.blurNotBefore)
            assertEquals(interrupted, row.currentAlpha(200L), .00001f)
            assertEquals(1f, row.haloMaskAt(400L), 0f)
            row.setLinePresentation(false, false, 500)
            val midway = row.haloMaskAt(655L)
            val focus = row.currentAlpha(655L)
            row.setLinePresentation(true, false, 655)
            assertEquals(focus, row.currentAlpha(655L), .00001f)
            assertEquals(midway, row.haloMaskAt(655L), 0f)
            assertTrue(row.haloMaskAt(705L) > midway)
            row.setLinePresentation(false, false, 900, seeking = true)
            assertEquals(0L, row.blurNotBefore)
            assertTrue(row.haloMaskAt(940L) < 1f)
            assertEquals(0f, row.haloMaskAt(1_050L), 0f)
            assertEquals(0f, row.currentAlpha(2_500L), 0f)
        }
    }

    @Test
    fun tallViewportCapsStaggerBeforeTheNewFocus() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(1_600)
            view.setFocusCenter(850f)
            view.setSong(longSong(lineCount = 18), 9_100L, playing = false)
            view.layoutForTest(1_600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            // A pending layout must use the new stagger for both the blur and the spring.
            view.requestLayout()
            view.syncPlayback(10_100L, playing = false)
            val now = SystemClock.uptimeMillis()
            view.runSingleFrameForTest()
            view.layoutNowForTest(1_600)

            assertEquals(LyricSpring.position(.86, 1.15), view.scrollParametersForTest())
            assertTrue(view.row(0).bottom > 0)
            assertEquals(now + 220L, view.row(4).blurNotBefore)
            assertEquals(1f, view.row(4).haloMaskAt(now + 100L), 0f)
            val focus = view.row(5)
            val initial = focus.translationY
            assertTrue(initial > 0f)
            // Four older rows contribute at most 20 ms, then the previous row adds 50 ms.
            ShadowSystemClock.advanceBy(Duration.ofMillis(70))
            view.runSingleFrameForTest()
            assertEquals(initial, focus.translationY, .001f)
            ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            view.runSingleFrameForTest()
            assertTrue(focus.translationY < initial)
        }
    }

    @Test
    fun scrollStaggerStartsTheRowScaleAndFocusBrightnessOnTheSameSpring() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = LyricInkView(host.get())
            view.bind(
                LyricLine(0L, 1_000L, LyricVoice("line",
                    tokens = listOf(LyricToken(0L, 1_000L, "line")))),
                "Word", "", "", false, false, false, 0,
            )
            view.setLinePresentation(emphasized = false, snap = true, now = 0L)
            val restingScale = view.scaleAt(1_000L)

            view.setLinePresentation(
                emphasized = true, snap = false, now = 1_000L, animationDelayMs = 200L,
            )

            for (at in listOf(1_000L, 1_016L, 1_199L, 1_200L)) {
                assertEquals(restingScale, view.scaleAt(at), .00001f)
                assertEquals(0f, view.alphaAt(at), .00001f)
            }
            for (at in listOf(1_216L, 1_260L, 1_375L, 1_490L)) {
                val fraction = (view.scaleAt(at) - restingScale) / (1f - restingScale)
                assertTrue(fraction > 0f)
                assertEquals(fraction.coerceIn(0f, 1f), view.alphaAt(at), .0001f)
            }
        }
    }

    @Test
    fun scrollSpringsUseAmllCriticalBranchWhenDampingCrossesCritical() {
        fun assertCritical(parameters: LyricSpring.Parameters) {
            val origin = 120f
            val time = .12
            val frequency = sqrt(parameters.stiffness / parameters.mass)
            val expected = origin * (1 + frequency * time) * exp(-frequency * time)
            val actual = LyricSpring(origin, 0f, 0L, parameters).sample(120L).offset

            assertEquals(expected, actual.toDouble(), .001)
        }

        assertCritical(LyricSpring.scrub)
        assertCritical(LyricSpring.background)
    }

    @Test
    fun requeuedStaggerDropsAnObsoleteFutureTarget() {
        val running = LyricSpring(100f, 0f, 0L, LyricSpring.position(.82, 1.19))
        val first = DeferredLyricSpring(
            running, baseShift = 40f, switchAtMs = 100L,
            parameters = LyricSpring.position(.86, 1.15),
        )
        val next = DeferredLyricSpring(
            first.runningAt(50L), baseShift = 25f, switchAtMs = 150L,
            parameters = LyricSpring.position(1.2, 1.0),
        )

        val expected = running.sample(120L).offset + 65f
        assertEquals(expected, next.sample(120L).offset, .001f)
        assertTrue(next.sample(120L).pending)
    }

    @Test
    fun unchangedRowsSkipPresentationWithoutStoppingTheActiveMediaClock() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(longSong(), 100L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
            assertTrue(view.childCount > 1)
            val active = checkNotNull(view.findViewHolderForAdapterPosition(0)).itemView as LyricInkView

            view.resetFrameWorkCountersForTest()
            repeat(24) { index ->
                view.syncPlayback(200L + index * 16L, playing = false)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
            }
            val counters = view.frameWorkCountersForTest()

            assertEquals(200L + 23 * 16L, active.position)
            assertTrue(counters.frames > 0L)
            assertEquals(0L, counters.presentationCommits)
            assertTrue(counters.presentationSkips > 0L)
            assertTrue(counters.activeMediaInvalidations > 0L)
            assertTrue(counters.activeMediaInvalidations < counters.rows)
            assertEquals(0L, counters.focusUpdates)
            assertEquals(0L, counters.focusLinearScans)
        }
    }

    @Test
    fun settledRowsDoNotReeaseBlurOrRebuildViewportShaders() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setFocusCenter(500f)
            view.setSong(longSong(), 100L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))

            view.resetFrameWorkCountersForTest()
            repeat(20) { index ->
                view.syncPlayback(300L + index * 10L, playing = false)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
            }
            val counters = view.frameWorkCountersForTest()

            assertEquals(0L, counters.blurEases)
            assertEquals(0L, counters.blurRadiusChanges)
            assertEquals(0L, counters.viewportShaderBuilds)
            assertEquals(0L, counters.focusUpdates)
        }
    }

    @Test
    fun distanceBlurOffsetCanExceedTheBaseCapAndClampsToZero() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(longSong(), 100L, playing = false)
            view.layoutForTest()
            val looper = shadowOf(Looper.getMainLooper())
            looper.idleFor(Duration.ofMillis(700))

            val baseline = view.blurRadiusTenthsAt(1)
            assertTrue("expected an inactive row with distance blur", baseline > 0)

            view.setDistanceBlur(enabled = true, offsetPx = 20)
            looper.idleFor(Duration.ofMillis(700))
            assertEquals(baseline + 200, view.blurRadiusTenthsAt(1))
            assertEquals(0, view.blurRadiusTenthsAt(0))

            view.setDistanceBlur(enabled = true, offsetPx = -20)
            looper.idleFor(Duration.ofMillis(700))
            assertEquals(0, view.blurRadiusTenthsAt(1))

            view.setDistanceBlur(enabled = false, offsetPx = 20)
            looper.idleFor(Duration.ofMillis(700))
            assertEquals(0, view.blurRadiusTenthsAt(1))
        }
    }

    @Test
    fun fadeMaskLayerIsNeededOnlyWhenAContentBoundsIntersectsTheStrip() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(longSong(), 100L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
            val edge = view.topFadeEndForTest()
            for (index in 0 until view.childCount) {
                view.getChildAt(index).apply {
                    val outset = (this as? LyricInkView)?.drawingOutsetPx ?: 0
                    val outside = ceil(edge).toInt() + outset + 1
                    translationY = 0f
                    layout(0, outside + index * 100, 680, outside + index * 100 + 100)
                }
            }

            assertTrue(!view.fadeOverlapsVisibleContent())

            val overlap = ceil(edge).toInt() + 1
            view.getChildAt(0).layout(0, overlap, 680, overlap + 100)
            assertTrue("topFadeEnd=${view.topFadeEndForTest()} top=${view.getChildAt(0).top}",
                view.fadeOverlapsVisibleContent())
        }
    }

    @Test
    fun interleavedDuetVoicesShareOneScrollTargetPerGroup() {
        val timeline = LyricTimeline(denseDuetSong())

        assertEquals(setOf(0, 1), timeline.sync(619L).highlightedLineIndices)
        val secondVoice = timeline.sync(646L)
        assertEquals(setOf(0, 1), secondVoice.highlightedLineIndices)
        assertEquals(0, secondVoice.scrollToIndex)

        val nextGroup = timeline.sync(2_225L)
        assertEquals(setOf(2, 3), nextGroup.highlightedLineIndices)
        assertEquals(2, nextGroup.scrollToIndex)
        assertEquals(2, timeline.sync(2_266L).scrollToIndex)
    }

    @Test
    fun aShortWordTailNeverKeepsTheOldRowBrightWhenScrubbingAcrossTheHandoff() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            for (overlap in listOf(49L, 50L)) {
                view.setSong(longSong(firstLineEnd = 2_000 + overlap), 1_900L, playing = false)
                view.layoutForTest()
                assertEquals(1f, view.row(0).currentAlpha(SystemClock.uptimeMillis()), 0f)
                for (time in listOf(2_001L, 2_300L, 2_010L)) {
                    view.previewSeek(time, dragging = true)
                    view.runSingleFrameForTest()
                    view.layoutNowForTest(1_000)
                    val now = SystemClock.uptimeMillis()
                    assertEquals(if (overlap == 50L) 0 else 1, view.focusedAdapterPositionForTest())
                    assertEquals(if (overlap == 50L) 1f else 0f, view.row(0).currentAlpha(now), 0f)
                    assertEquals(1f, view.row(1).currentAlpha(now), 0f)
                }
                view.confirmSeek(2_010L, playing = false)
            }
        }
    }

    @Test
    fun visibleOverlapKeepsItsEarliestFocusAndIntermediateInk() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.showFirstThreeOverlappingRows()

            assertEquals(0, view.focusedAdapterPositionForTest())
            val now = SystemClock.uptimeMillis()
            for (index in 0..2) assertEquals(1f, view.row(index).alphaAt(now), .001f)
            assertTrue(view.row(1).contentDescription.contains("backing 1"))
            assertEquals(0, view.blurRadiusTenthsAt(1))

            view.row(2).translationY = view.height.toFloat()
            view.runSingleFrameForTest()
            assertEquals(0, view.focusedAdapterPositionForTest())
        }
    }

    @Test
    fun bottomObstructionPromotesTheLatestOverlapAndRetiresEarlierInkAndBacking() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setFocusCenter(400f)
            view.showFirstThreeOverlappingRows()
            assertEquals(0, view.focusedAdapterPositionForTest())

            val visibleBottom = view.row(2).bottom - 1
            view.setBottomObstruction((view.height - visibleBottom).toFloat())
            view.layoutForTest()
            assertEquals(2, view.focusedAdapterPositionForTest())
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

            val now = SystemClock.uptimeMillis()
            for (index in 0..1) {
                assertEquals(0f, view.row(index).alphaAt(now), .001f)
                assertEquals("line $index", view.row(index).contentDescription)
                assertTrue(view.blurRadiusTenthsAt(index) > 0)
            }
            assertTrue(view.blurRadiusTenthsAt(0) > view.blurRadiusTenthsAt(1))
            assertEquals(1f, view.row(2).alphaAt(now), .001f)
            assertEquals(0, view.blurRadiusTenthsAt(2))
            assertTrue(view.row(2).bottom <= visibleBottom)
        }
    }

    @Test
    fun offscreenOverlapAdvancesToTheEarliestPlayingRowThatKeepsTheLatestVisible() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setFocusCenter(400f)
            view.showOverlapBeforeLineFourEnters()

            val visibleBottom = view.row(4).bottom - 1
            view.setBottomObstruction((view.height - visibleBottom).toFloat())
            view.syncPlayback(8_100L, playing = false)
            view.runSingleFrameForTest()
            assertEquals(2, view.focusedAdapterPositionForTest())
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

            assertEquals(2, view.focusedAdapterPositionForTest())
            assertTrue(view.row(2).top >= 0)
            assertTrue(view.row(4).bottom <= visibleBottom)
            assertTrue(view.row(2).contentDescription.contains("backing 2"))
            val now = SystemClock.uptimeMillis()
            for (index in 0..1) {
                assertEquals(0f, view.row(index).alphaAt(now), .001f)
                assertEquals("line $index", view.row(index).contentDescription)
                assertTrue(view.blurRadiusTenthsAt(index) > 0)
            }
            for (index in 2..4) {
                assertEquals(1f, view.row(index).alphaAt(now), .001f)
                assertEquals(0, view.blurRadiusTenthsAt(index))
            }

            view.syncPlayback(8_900L, playing = false)
            view.layoutForTest()
            assertEquals(2, view.focusedAdapterPositionForTest())
            view.syncPlayback(10_100L, playing = false)
            view.layoutForTest()
            assertEquals(5, view.focusedAdapterPositionForTest())
            assertTrue(view.row(5).bottom <= visibleBottom)
        }
    }

    @Test
    fun offscreenHeldHighlightsYieldToTheLatestWhenItIsStillPlaying() {
        assertHeldOverlapFocus(positionMs = 5_100L, expectedFocus = 2)
    }

    @Test
    fun offscreenHeldHighlightsCanAdvanceWhenNoLaterRowIsStillPlaying() {
        assertHeldOverlapFocus(positionMs = 5_900L, expectedFocus = 1)
    }

    private fun assertHeldOverlapFocus(positionMs: Long, expectedFocus: Int) {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setFocusCenter(400f)
            val source = overlapWithBackingSong()
            val song = source.copy(lines = source.lines.mapIndexed { index, line ->
                if (index == 1) line.copy(end = 4_800L, main = line.main.copy(tokens = listOf(
                    LyricToken(line.begin, 4_800L, line.main.text),
                ))) else line
            })
            view.setSong(song, positionMs = 100L)
            view.layoutForTest()
            view.syncPlayback(4_100L, playing = false)
            view.layoutForTest()
            view.syncPlayback(positionMs, playing = false)
            view.layoutForTest()
            assertEquals(0, view.focusedAdapterPositionForTest())

            val visibleBottom = view.row(2).bottom - 1
            view.setBottomObstruction((view.height - visibleBottom).toFloat())
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertEquals(expectedFocus, view.focusedAdapterPositionForTest())
            assertTrue(view.row(2).bottom <= visibleBottom)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aPlayingIntermediateOverlapFinishesItsSweepAfterFocusAdvances() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            val center = 430f
            view.setFocusCenter(center)
            val end = 7_100L
            val source = overlapWithBackingSong()
            val middle = source.lines[2].copy(
                end = end,
                main = LyricVoice("MMMM\nMMMM", tokens = listOf(
                    LyricToken(4_000L, 6_000L, "MMMM\n"),
                    LyricToken(6_500L, end, "MMMM"),
                )),
                background = LyricVoice("backing 2"),
            )
            val song = source.copy(lines = source.lines.toMutableList().apply { this[2] = middle })
            view.setSong(song, positionMs = 100L)
            view.layoutForTest()
            view.syncPlayback(2_100L, playing = false)
            view.layoutForTest()
            view.syncPlayback(4_500L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertEquals(0, view.focusedAdapterPositionForTest())
            for (index in 0..2) assertEquals(1f, view.row(index).alphaAt(SystemClock.uptimeMillis()), .001f)

            val singingRow = view.row(2)
            val centeredTop = (center - singingRow.height * .5f).toInt()
            val latestBottomAtSingingFocus = view.row(3).bottom - singingRow.top + centeredTop
            val visibleBottom = latestBottomAtSingingFocus - 1
            view.setBottomObstruction((view.height - visibleBottom).toFloat())
            view.syncPlayback(6_100L, playing = false)
            view.runSingleFrameForTest()
            assertEquals(3, view.focusedAdapterPositionForTest())
            val afterFade = SystemClock.uptimeMillis() + 1_000L
            for (index in 0..1) assertEquals(0f, view.row(index).alphaAt(afterFade), .001f)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            val now = SystemClock.uptimeMillis()
            for (index in 0..1) {
                assertEquals(0f, view.row(index).alphaAt(now), .001f)
                assertEquals("line $index", view.row(index).contentDescription)
                assertTrue(view.blurRadiusTenthsAt(index) > 0)
            }
            val singing = view.row(2)
            assertEquals(1f, singing.alphaAt(now), .001f)
            assertTrue(singing.contentDescription.contains("backing 2"))
            assertEquals(0, view.blurRadiusTenthsAt(2))
            assertTrue(view.row(3).bottom <= visibleBottom)

            fun brightInkPixels(): Int {
                val bitmap = Bitmap.createBitmap(singing.width, singing.height, Bitmap.Config.ARGB_8888)
                singing.draw(Canvas(bitmap))
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                bitmap.recycle()
                return pixels.count { Color.alpha(it) >= 224 }
            }
            val brightBeforeLastWord = brightInkPixels()
            assertTrue(brightBeforeLastWord > 0)
            view.resetFrameWorkCountersForTest()
            view.syncPlayback(end - 1, playing = false)
            view.runSingleFrameForTest()
            assertEquals(end - 1, singing.position)
            assertEquals(2L, view.frameWorkCountersForTest().activeMediaInvalidations)
            assertTrue(brightInkPixels() > brightBeforeLastWord)
            assertEquals(0, view.blurRadiusTenthsAt(2))

            view.syncPlayback(end, playing = false)
            view.runSingleFrameForTest()
            assertEquals(end - 1, singing.retiredCursor())
            val retiredAt = SystemClock.uptimeMillis()
            assertEquals(1f, singing.alphaAt(retiredAt), .001f)
            assertEquals(0f, singing.alphaAt(retiredAt + 1_000L), .001f)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertFalse(view.row(2).contentDescription.contains("backing 2"))
            assertTrue(view.blurRadiusTenthsAt(2) > 0)
            assertEquals(3, view.focusedAdapterPositionForTest())
        }
    }

    @Test
    fun firstLayoutPromotesTheUnattachedOverlapAndLaterEntriesFollowItsFocus() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val height = 300
            val view = host.get().lyricsViewport(height)
            view.setLightweightMode(true)
            val source = longSong(firstLineEnd = 18_000L)
            val song = source.copy(lines = source.lines.mapIndexed { index, line ->
                if (index == 5) {
                    val end = 13_000L
                    line.copy(end = end, main = line.main.copy(tokens = listOf(LyricToken(line.begin, end, line.main.text))))
                } else line
            })
            view.setSong(song, positionMs = 10_100L)
            view.layoutNowForTest(height)
            assertEquals(0, view.focusedAdapterPositionForTest())
            assertTrue(view.findViewHolderForAdapterPosition(5) == null)
            view.layoutForTest(height)
            assertEquals(5, view.focusedAdapterPositionForTest())
            assertEquals(1f, view.row(5).alphaAt(SystemClock.uptimeMillis()), .001f)

            view.syncPlayback(12_100L, playing = false)
            view.layoutForTest(height)
            assertEquals(5, view.focusedAdapterPositionForTest())
            assertEquals(1f, view.row(6).alphaAt(SystemClock.uptimeMillis()), .001f)

            assertTrue(view.row(7).bottom <= height)
            val downTime = SystemClock.uptimeMillis()
            val touchedRow = view.row(5)
            val y = touchedRow.top + touchedRow.height * .5f
            fun touch(action: Int) {
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 340f, y, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
            touch(MotionEvent.ACTION_DOWN)
            view.syncPlayback(14_100L, playing = false)
            view.layoutForTest(height)
            assertEquals(5, view.focusedAdapterPositionForTest())
            touch(MotionEvent.ACTION_CANCEL)
            view.layoutForTest(height)
            assertEquals(7, view.focusedAdapterPositionForTest())
            assertEquals(1f, view.row(7).alphaAt(SystemClock.uptimeMillis()), .001f)

            view.previewSeek(2_100L)
            view.layoutForTest(height)
            assertEquals(0, view.focusedAdapterPositionForTest())
            assertEquals(1f, view.row(0).alphaAt(SystemClock.uptimeMillis()), .001f)
            assertEquals(1f, view.row(1).alphaAt(SystemClock.uptimeMillis()), .001f)

            view.previewSeek(10_100L)
            view.layoutForTest(height)
            assertEquals(5, view.focusedAdapterPositionForTest())
            view.replaceSong(song.copy(lines = song.lines.drop(1).reversed()))
            view.layoutForTest(height)
            assertEquals(4, view.focusedAdapterPositionForTest())
            assertEquals("line 5", view.row(4).contentDescription)
        }
    }

    @Test
    fun backingExpansionCanMoveAnOverlapOutOfTheViewportDuringLayout() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setLightweightMode(true)
            view.setSong(overlapWithBackingSong(), positionMs = 100L)
            view.layoutForTest()
            val visibleBottom = view.row(1).bottom
            view.setBottomObstruction((view.height - visibleBottom).toFloat())
            view.runSingleFrameForTest()

            view.syncPlayback(2_100L, playing = false)
            view.runSingleFrameForTest()
            assertEquals(0, view.focusedAdapterPositionForTest())
            view.layoutForTest()
            assertEquals(1, view.focusedAdapterPositionForTest())
            assertTrue(view.row(1).contentDescription.contains("backing 1"))
            assertTrue(view.row(1).bottom <= visibleBottom)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun largerTypeCanPromoteAnOverlapWhileTheClockIsPaused() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setLightweightMode(true)
            view.setSong(longSong(firstLineEnd = 18_000L), positionMs = 4_100L)
            view.layoutForTest()
            val visibleBottom = view.row(2).bottom
            view.setBottomObstruction((view.height - visibleBottom).toFloat())
            view.layoutForTest()
            assertEquals(0, view.focusedAdapterPositionForTest())

            view.setTypography(LyricTypography(mainTextSizeSp = 100f))
            view.layoutNowForTest(1000)
            val reflowed = view.row(2)
            assertTrue(reflowed.height <= visibleBottom && reflowed.bottom > visibleBottom)
            view.layoutForTest()
            assertEquals(2, view.focusedAdapterPositionForTest())
            assertEquals(4_100L, view.row(2).position)
        }
    }

    @Test
    fun partiallyVisibleOversizedOverlapKeepsTheEarlierFocus() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setLightweightMode(true)
            val source = longSong(firstLineEnd = 18_000L, lineCount = 3)
            val song = source.copy(lines = source.lines.mapIndexed { index, line ->
                if (index == 1) line.copy(main = LyricVoice(text = List(12) { "Tall lyric" }.joinToString("\n")))
                else line
            })
            view.setSong(song, positionMs = 100L)
            view.layoutForTest()
            val tall = view.row(1)
            val visibleBottom = tall.top + 8
            assertTrue(tall.height > visibleBottom)
            view.setBottomObstruction((view.height - visibleBottom).toFloat())

            view.syncPlayback(2_100L, playing = false)
            view.layoutForTest()
            assertEquals(0, view.focusedAdapterPositionForTest())
            assertEquals(1f, tall.alphaAt(SystemClock.uptimeMillis()), .001f)
        }
    }

    @Test
    fun seekLetsTheNewLineScaleAndBrightenInsteadOfSnappingIt() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(longSong(), 100L, playing = true)
            view.layoutForTest()

            val start = SystemClock.uptimeMillis()
            view.previewSeek(12_000L)
            view.layoutForTest()
            val target = checkNotNull(view.findViewHolderForAdapterPosition(6)).itemView as LyricInkView

            assertEquals(12_000L, target.position)
            assertTrue("seek snapped target scale", target.scaleAt(start) < .999f)
            assertTrue("seek snapped target brightness", target.alphaAt(start) < .5f)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun overlappingRowsAndBackingClearTheirHalosOnScrubAndSongChange() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            var samples = 0
            var light = 0f
            val view = object : NativeLyricsView(host.get(), applyViewportFade = false) {
                override fun backdropLuminanceAt(x: Float, y: Float): Float {
                    samples++
                    return light
                }
            }
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1_000))
            })
            view.setDistanceBlur(false, 0)
            view.setFocusCenter(350f)
            fun voice(at: Long, text: String) = LyricVoice(tokens = listOf(LyricToken(at, 6_000, text)))
            val song = LyricSong("Word", lines = listOf(
                LyricLine(1_000, 6_000, voice(1_000, "Echo"), background = voice(1_200, "(Oh)")),
                LyricLine(1_500, 6_000, voice(1_500, "光"), duetRightAligned = true),
                LyricLine(7_000, 7_400, LyricVoice(tokens = listOf(LyricToken(7_000, 7_400, "end")))),
            ))
            fun frame(brightness: Float, expectedSamples: Int): Bitmap {
                light = brightness
                samples = 0
                val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(frame))
                assertEquals(expectedSamples, samples)
                return frame
            }
            view.setSong(song, 3_800, false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertTrue(view.row(0).glowInRange && view.row(1).glowInRange)
            val dark = frame(0f, 3)
            val white = frame(1f, 3)
            fun energy(index: Int, right: Boolean): Long {
                val row = view.row(index)
                val first = if (right) view.width / 2 else 0
                var sum = 0L
                for (y in row.top until row.bottom) for (x in first until first + view.width / 2) {
                    sum += Color.alpha(dark.getPixel(x, y)) - Color.alpha(white.getPixel(x, y))
                }
                return sum
            }
            assertTrue(energy(0, false) > 0 && energy(1, true) > 0)
            assertTrue(dark.sameAs(frame(0f, 3)))
            view.previewSeek(7_100, dragging = true)
            view.layoutForTest()
            assertTrue(frame(0f, 0).sameAs(frame(1f, 0)))
            view.previewSeek(3_800, dragging = true)
            view.layoutForTest()
            assertFalse(frame(0f, 3).sameAs(frame(1f, 3)))
            view.confirmSeek(3_800, playing = false)
            view.setLightweightMode(true)
            view.layoutForTest()
            assertTrue(frame(0f, 0).sameAs(frame(1f, 0)))
            view.setLightweightMode(false)
            view.setSong(song.copy(lines = song.lines.takeLast(1)), 7_100L, false)
            view.layoutForTest()
            assertTrue(frame(0f, 0).sameAs(frame(1f, 0)))
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theOpeningWordGlowsBeforeTheStaggeredRowMoves() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val row = LyricInkView(host.get())
            val words = listOf(
                LyricToken(1_000, 3_000, "MMMM", spaceAfter = true),
                LyricToken(3_100, 3_500, "end"),
            )
            row.bind(LyricLine(1_000, 3_500, LyricVoice(tokens = words)), "Word", "", "",
                interlude = false, translation = false, pronunciation = false, fontWeight = 0)
            row.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            row.layout(0, 0, row.measuredWidth, row.measuredHeight)
            val start = SystemClock.uptimeMillis()
            row.setLinePresentation(false, true, start)
            row.setLinePresentation(true, false, start, animationDelayMs = 300L)
            row.setTime(1_000, 1_050)
            assertEquals(0, row.exteriorHaloPeak())

            ShadowSystemClock.advanceBy(Duration.ofMillis(64))
            val entrance = List(6) { frame ->
                if (frame != 0) ShadowSystemClock.advanceBy(Duration.ofMillis(32))
                val elapsed = 64L + frame * 32L
                row.setTime(1_000L + elapsed, 1_050L + elapsed)
                row.exteriorHaloPeak()
            }
            assertEquals(0f, row.currentAlpha(start + 224L), 0f)
            assertTrue("the word is moving but its exterior has no halo: $entrance", entrance.first() > 0)
            assertEquals("exterior halo during entry", entrance.sorted(), entrance)
            assertTrue("exterior halo did not rise with the opening word: $entrance", entrance.first() < entrance.last())
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun hdrUsesOneWhitePointBeforeDuringAndAfterASplitWord() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get(), applyViewportFade = false)
            host.get().setContentView(view)
            view.setDistanceBlur(false, 0)
            view.setFocusCenter(350f)
            val line = LyricLine(1000, 3600, LyricVoice(tokens = listOf(
                LyricToken(1000, 1400, "up", spaceAfter = true),
                LyricToken(1400, 2200, "MM"), LyricToken(2200, 3000, "MM", spaceAfter = true),
                LyricToken(3100, 3600, "end"),
            )))
            view.setSong(LyricSong("Word", lines = listOf(line)), 1000, false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            val row = view.row().apply { background = null }
            // On HDR hardware a tinted A8 bitmap can use a different white point than a shader.
            // A software comparison alone cannot detect a switch between these draw operations.
            val target = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)
            val canvas = object : Canvas(target) {
                var tinted = 0
                var shaded = 0
                override fun isHardwareAccelerated() = true
                override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) { tinted++ }
                override fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?) { tinted++ }
                override fun drawRect(rect: RectF, paint: Paint) {
                    if (paint.shader is RuntimeShader) shaded++
                }
            }
            view.hdrHeadroom = 3f
            for (time in 1000L..3600L step 50) {
                row.setTime(time)
                canvas.shaded = 0
                row.draw(canvas)
                assertEquals("tinted glyph at $time", 0, canvas.tinted)
                assertTrue("missing glyphs at $time", canvas.shaded > 0)
            }
            view.hdrHeadroom = 1f
            canvas.shaded = 0
            row.draw(canvas)
            assertTrue(canvas.tinted > 0)
            assertEquals(0, canvas.shaded)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun hdrFollowsTheExistingLongNoteAcrossTheSweepAndFallsBackWithoutChangingTheMask() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            var light = 0f
            val view = object : NativeLyricsView(host.get(), applyViewportFade = false) {
                override fun backdropLuminanceAt(x: Float, y: Float) = light
            }
            host.get().setContentView(view)
            view.setDistanceBlur(false, 0)
            view.setFocusCenter(350f)
            fun install(tokens: List<LyricToken>, at: Long): LyricInkView {
                val line = LyricLine(tokens.first().begin, tokens.last().end, LyricVoice(tokens = tokens))
                view.setSong(LyricSong("Word", lines = listOf(line)), at, false)
                view.layoutForTest()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
                return view.row().also {
                    it.background = null // Exclude the platform press ripple from the F16 raster test.
                    it.setTime(at)
                }
            }
            val row = install(listOf(LyricToken(1000, 3000, "MMMM", spaceAfter = true),
                LyricToken(3100, 3600, "end")), 2000)
            fun frame(row: LyricInkView, gpuPath: Boolean = true): Bitmap {
                val target = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.RGBA_F16, true,
                    ColorSpace.get(ColorSpace.Named.LINEAR_EXTENDED_SRGB))
                row.draw(object : Canvas(target) { override fun isHardwareAccelerated() = gpuPath })
                return target
            }
            fun Bitmap.peak(): Float {
                var peak = 0f
                for (y in 0 until height) for (x in 0 until width) {
                    val c = getColor(x, y)
                    peak = maxOf(peak, c.red() * c.alpha())
                }
                return peak
            }
            val sdr = frame(row)
            view.hdrHeadroom = 1.30f
            val hdr = frame(row)
            assertTrue(hdr.peak() in 1.20f..1.26f)
            view.hdrHeadroom = 8f
            assertEquals(3f, view.hdrHeadroom, 0f)
            assertTrue(frame(row).peak() in 2.4f..2.7f)
            light = .4f
            assertTrue(frame(row).peak() in 2.3f..2.6f)
            light = 0f
            view.hdrHeadroom = 1.30f
            assertEquals(1f, sdr.peak(), .002f)
            assertTrue(sdr.sameAs(frame(row, gpuPath = false)))
            var maxAlphaChange = 0f
            var glowing = 0
            var unsung = 0
            for (y in 0 until hdr.height) for (x in 0 until hdr.width) {
                val a = sdr.getColor(x, y)
                val b = hdr.getColor(x, y)
                maxAlphaChange = maxOf(maxAlphaChange, abs(a.alpha() - b.alpha()))
                if (b.alpha() in .03f..0.17f && b.red() > 1.04f) glowing++
                if (a.alpha() in 0.199f..0.201f && b.red() <= 1.002f) unsung++
            }
            assertTrue("sweep moved by $maxAlphaChange", maxAlphaChange < .025f)
            assertTrue(glowing > 0 && unsung > 0)
            light = .9f
            assertFalse(sdr.sameAs(frame(row))) // Existing background attenuation is still applied.
            assertEquals(1f, frame(row).peak(), .002f)
            light = 0f
            view.hdrHeadroom = 1f
            assertTrue(sdr.sameAs(frame(row)))
            view.hdrHeadroom = 1.30f
            view.previewSeek(2000L, dragging = true)
            assertEquals(1f, frame(row).peak(), .002f)
            view.confirmSeek(2000L, false)
            assertTrue(frame(row).peak() > 1.09f)
            val short = install(listOf(LyricToken(1000, 1600, "MMMM")), 1400)
            assertEquals(1f, frame(short).peak(), .002f)
            val split = install(listOf(LyricToken(1000, 1800, "MM"), LyricToken(1800, 2600, "MM")), 1950)
            assertTrue(frame(split).peak() > 1.08f)
            val gapped = install(listOf(LyricToken(1000, 1300, "Hel"), LyricToken(1500, 3000, "lo")), 1100)
            gapped.setTime(2300, seeking = true)
            val afterGap = frame(gapped)
            assertTrue(afterGap.peak() > 1.08f)
            gapped.setTime(1300, seeking = true)
            val atBoundary = frame(gapped)
            gapped.setTime(1450, seeking = true)
            assertTrue(frame(gapped).peak() > atBoundary.peak())
            gapped.setTime(2300, seeking = true)
            assertTrue(afterGap.sameAs(frame(gapped)))
            val grouped = install(listOf(LyricToken(1000, 2600, "汉字")), 1530)
            val ordinary = frame(grouped)
            view.hdrHeadroom = 1f
            val reference = frame(grouped)
            // BitmapShader and drawBitmap can round bilinear samples differently.
            var maxError = 0f
            for (y in 0 until ordinary.height) for (x in 0 until ordinary.width) {
                val a = reference.getColor(x, y)
                val b = ordinary.getColor(x, y)
                maxError = maxOf(maxError, abs(a.alpha() - b.alpha()), abs(a.red() * a.alpha() - b.red() * b.alpha()))
            }
            assertTrue("SDR pixel changed by $maxError", maxError < 1f / 255f)
            assertTrue(ordinary.peak() <= 1.001f)
            view.hdrHeadroom = 1.30f
            val held = install(listOf(LyricToken(1000, 4000, "汉字")), 1900)
            val cjkPeaks = (1200L..3900L step 300).map {
                held.setTime(it)
                frame(held).peak()
            }
            // The first character is mid-feather at the motion peak. Both highlights
            // must follow their own sweep and return between the two pulses.
            assertTrue("CJK peaks $cjkPeaks", cjkPeaks.take(5).max() > 1.02f &&
                cjkPeaks[5] <= 1.005f && cjkPeaks.drop(6).max() > 1.08f)
            view.setLightweightMode(true)
            val lightMode = frame(held)
            view.hdrHeadroom = 1f
            assertTrue(lightMode.sameAs(frame(held)))
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun shortAndLongNotesKeepTheirExteriorHaloOnBrightBackdrops() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            var luminance = 0f
            val view = object : NativeLyricsView(host.get(), applyViewportFade = false) {
                override fun backdropLuminanceAt(x: Float, y: Float) = luminance
            }
            host.get().setContentView(view)
            view.setDistanceBlur(false, 0)
            view.setFocusCenter(350f)

            fun showNote(duration: Long, backing: Boolean, promoted: Boolean = false): LyricInkView {
                val end = 1_000L + duration
                val voice = LyricVoice(tokens = listOf(
                    LyricToken(1_000L, end, "MMMM", spaceAfter = true, pronunciation = if (promoted) "NNNN" else ""),
                    LyricToken(end + 100L, end + 500L, "end"),
                ))
                val line = if (backing) LyricLine(1_000L, end + 500L, LyricVoice("Lead"), background = voice)
                    else LyricLine(1_000L, end + 500L, voice)
                val peak = 1_000L + duration / 2
                view.setTypography(LyricTypography(pronunciationAsPrimary = promoted))
                view.setSong(LyricSong("Word", lines = listOf(line)), peak, false)
                view.layoutForTest()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
                return view.row().also { it.setTime(peak) }
            }

            val levels = listOf(0f, .7f, 1f)
            val peaksByVoice = listOf(false, true).associateWith { backing ->
                listOf(1_000L, 2_000L, 3_000L).map { duration ->
                    val row = showNote(duration, backing)
                    levels.map { level ->
                        luminance = level
                        row.exteriorHaloPeak()
                    }
                }
            }
            for ((backing, peaks) in peaksByVoice) {
                val brightRange = if (backing) 5..30 else 10..72
                for ((dark, bright, white) in peaks) {
                    assertTrue("bright exterior alpha outside range for backing=$backing: $peaks", bright in brightRange)
                    assertTrue("dark exterior alpha below bright for backing=$backing: $peaks", dark >= bright)
                    assertEquals("bright-end rolloff for backing=$backing", bright, white)
                }
                for (index in levels.indices) {
                    val byDuration = peaks.map { it[index] }
                    assertTrue("duration reversed the halo order for backing=$backing: $peaks", byDuration == byDuration.sorted())
                    assertTrue("the longer note did not gain a stronger halo for backing=$backing: $peaks",
                        byDuration.first() < byDuration.last())
                }
            }

            fun assertNoHalo(row: LyricInkView) {
                for (level in levels) {
                    luminance = level
                    assertEquals(0, row.exteriorHaloPeak())
                }
            }
            assertNoHalo(showNote(800L, backing = false))
            assertNoHalo(showNote(1_000L, backing = false, promoted = true))
            val resting = showNote(1_000L, backing = false)
            resting.setLinePresentation(false, true, SystemClock.uptimeMillis())
            assertNoHalo(resting)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aBrightBackdropAttenuatesOnlyTheAnimatedHalo() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            var light = 0f
            var samples = 0
            val view = object : NativeLyricsView(host.get(), applyViewportFade = false) {
                override fun backdropLuminanceAt(x: Float, y: Float): Float {
                    assertTrue(x in 0f..width.toFloat() && y in 0f..height.toFloat())
                    samples++
                    return light
                }
            }
            host.get().setContentView(view)
            val voice = LyricVoice(tokens = listOf(LyricToken(1_000L, 6_000L, "Shine")))
            view.setSong(LyricSong("Word", lines = listOf(LyricLine(1_000, 6_000, voice))), 3_500L, false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val row = view.row()
            fun pixels(value: Float): IntArray {
                light = value
                val bitmap = Bitmap.createBitmap(row.width, row.height + 60, Bitmap.Config.ARGB_8888)
                row.draw(Canvas(bitmap).apply { translate(0f, 30f) })
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                return IntArray(pixels.size) { Color.alpha(pixels[it]) }
            }
            val dark = pixels(.1f)
            assertEquals(1, samples)
            assertTrue(pixels(.2f).contentEquals(dark))
            val twilight = pixels(.4f)
            assertTrue(twilight.indices.all { twilight[it] <= dark[it] })
            assertTrue(twilight.indices.any { twilight[it] < dark[it] })
            val bright = pixels(.9f)
            assertTrue(dark.any { it == 255 })
            assertTrue(dark.indices.all { bright[it] <= dark[it] })
            val outside = 0 until 30 * row.width
            assertTrue(outside.sumOf { dark[it] } > 0)
            assertTrue(outside.sumOf { bright[it] } < outside.sumOf { dark[it] } / 2)
            assertTrue(pixels(1f).contentEquals(bright))
            assertTrue(bright.any { it == 255 })
            view.setLightweightMode(true)
            samples = 0
            assertTrue(pixels(0f).contentEquals(pixels(1f)))
            assertEquals(0, samples)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun wordSweepSeparatesSungInkFromRestingInkOnALightBackground() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setDistanceBlur(enabled = false, offsetPx = 0)
            view.setLightweightMode(true)
            val words = listOf(LyricToken(1_000L, 1_500L, "MMMM\n"), LyricToken(2_000L, 2_500L, "MMMM"))
            val line = LyricLine(1_000L, 2_500L, LyricVoice(tokens = words))
            view.setSong(LyricSong(timing = "Word", duration = 3_000L, lines = listOf(line)), 100L)
            view.layoutForTest()

            fun inkPeaks(): Pair<Int, Int> {
                val row = view.row()
                val bitmap = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.rgb(200, 200, 200))
                val canvas = Canvas(bitmap)
                canvas.translate(-row.left.toFloat(), -row.top.toFloat())
                view.draw(canvas)
                fun peak(rows: IntRange) = rows.maxOf { y ->
                    (0 until bitmap.width).maxOf { x -> Color.red(bitmap.getPixel(x, y)) }
                }
                val split = bitmap.height / 2
                return peak(0 until split) to peak(split until bitmap.height)
            }

            assertEquals(211 to 211, inkPeaks())
            view.syncPlayback(1_400L, playing = false)
            view.layoutForTest()
            val (sung, unsung) = inkPeaks()
            assertTrue("swept and unswept pixels were $sung and $unsung", sung - unsung >= 40)
            assertEquals(255, sung)
            assertEquals(211, unsung)
        }
    }

    @Test
    fun lineModeKeepsItsWrapperFadeOnEntryAndExit() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            val line = LyricLine(1_000L, 3_000L, LyricVoice("line"))
            view.setSong(LyricSong(timing = "Line", duration = 5_000L, lines = listOf(line)), 100L)
            view.layoutForTest()
            val row = view.row()
            assertEquals(.2f, row.wrapperOpacity, 0f)

            fun moveTo(time: Long, from: Float, to: Float) {
                view.syncPlayback(time, playing = false)
                view.runSingleFrameForTest()
                assertEquals(from, row.wrapperOpacity, 0f)
                ShadowSystemClock.advanceBy(Duration.ofMillis(200))
                view.runSingleFrameForTest()
                assertTrue(row.wrapperOpacity > .2f && row.wrapperOpacity < .85f)
                val spring = view.scrollParametersForTest()
                val expected = LyricSpring(from - to, 0f, 0L, spring).sample(200).offset + to
                assertEquals(expected, row.wrapperOpacity, .0001f)
                ShadowSystemClock.advanceBy(Duration.ofMillis(1_400))
                view.runSingleFrameForTest()
                assertEquals(to, row.wrapperOpacity, 0f)
            }

            moveTo(1_500L, from = .2f, to = .85f)
            moveTo(3_500L, from = .85f, to = .2f)
        }
    }

    @Test
    fun forwardTapsClearTheUpperRowsAndReverseTapsStartAtTheDestination() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setFocusCenter(480f)
            view.setSong(longSong(lineCount = 40), 20_100L)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val requests = mutableListOf<Long>()
            view.onSeek = { requests += it }
            fun tap(target: Int, upward: Boolean) {
                val row = view.row(target)
                val old = row.y
                assertTrue(row.performClick())
                view.runSingleFrameForTest()
                view.layoutNowForTest(1000)
                assertEquals(target, view.focusedAdapterPositionForTest())
                assertEquals(old, view.row(target).y, 1f)
                val delays = (target - 1..target + 1).map { view.staggerAt(it) - SystemClock.uptimeMillis() }
                if (upward) {
                    assertTrue("tap $target: $delays", delays[0] in 0L..70L && delays[1] in 1L..80L)
                    assertTrue(delays[0] < delays[1])
                    assertEquals(delays[1] + 40L, delays[2])
                } else {
                    assertEquals(listOf(0L, 0L, 40L), delays)
                }
                val start = view.staggerAt(target)
                view.confirmSeek(target * 2_000L, false, target * 2_000L)
                view.runSingleFrameForTest()
                assertEquals(start, view.staggerAt(target))
            }
            tap(12, upward = true)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            tap(10, upward = false)
            ShadowSystemClock.advanceBy(Duration.ofMillis(100))
            view.runSingleFrameForTest()
            tap(14, upward = true)
            view.previewSeek(16_100L, dragging = true)
            view.runSingleFrameForTest()
            view.layoutNowForTest(1000)
            val focus = view.focusedAdapterPositionForTest()
            assertEquals(8, focus)
            assertEquals(view.staggerAt(focus), view.staggerAt(focus + 1))
            assertEquals(view.row(focus).translationY, view.row(focus + 1).translationY, 0f)
            assertEquals(listOf(24_000L, 20_000L, 28_000L), requests)
        }
    }

    @Test
    fun receiptBeforeFirstFrameKeepsTheTapCascadeAndItsFocusTracks() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setFocusCenter(480f)
            var time = 20_100L
            view.playbackPositionReader = { time }
            view.setSong(longSong(lineCount = 40), time, playing = false)
            view.layoutForTest()
            view.syncPlayback(time, playing = true)
            view.runSingleFrameForTest()
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            view.runSingleFrameForTest()
            view.onSeek = {
                time = it
                view.confirmSeek(time, true, it)
            }
            val destination = view.row(12)
            val from = destination.y
            assertTrue(destination.performClick())
            val start = SystemClock.uptimeMillis()
            view.runSingleFrameForTest()
            view.layoutNowForTest(1_000)
            val delay = view.staggerAt(12) - start
            assertTrue("lost click before first frame: $delay", delay in 1..80)
            assertEquals(delay + 40L, view.staggerAt(13) - start)
            val travel = from - destination.top
            assertTrue(travel > 0f)
            repeat(40) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(8))
                view.runSingleFrameForTest()
                val now = SystemClock.uptimeMillis()
                val progress = (from - destination.y) / travel
                val scale = (destination.scaleAt(now) - LyricMotion.normalScale) / (1f - LyricMotion.normalScale)
                assertEquals(progress, scale, .001f)
                assertEquals(progress.coerceIn(0f, 1f), destination.currentAlpha(now), .001f)
            }
            view.setMotionPaused(true)
        }
    }

    @Test
    fun aSecondReverseTapFreezesTheFollowersAtTheirVisiblePositions() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            view.setFocusCenter(480f)
            view.setSong(longSong(lineCount = 40), 20_100L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            view.onSeek = {}
            fun tap(index: Int) {
                assertTrue(view.row(index).performClick())
                view.runSingleFrameForTest()
                view.layoutNowForTest(1000)
            }
            fun tick(ms: Long) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
                view.runSingleFrameForTest()
            }
            tap(8)
            val origin = (8..10).map { view.row(it).y }
            tick(30)
            assertTrue(view.row(8).y > origin[0])
            assertEquals(origin[1], view.row(9).y, .01f)
            assertEquals(origin[2], view.row(10).y, .01f)
            tick(40)
            assertTrue(view.row(9).y > origin[1])
            assertEquals(origin[2], view.row(10).y, .01f)
            tick(70)
            val moving = (7..10).map { view.row(it).y }
            tap(7)
            tick(30)
            assertTrue(view.row(7).y > moving.first())
            for (i in 8..10) assertEquals(moving[i - 7], view.row(i).y, .02f)
        }
    }

    @Test
    fun tallTapCascadesCapTheLeadAndTailIndependently() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val height = 4_000
            val view = host.get().lyricsViewport(height)
            view.setFocusCenter(1_400f)
            view.setSong(longSong(lineCount = 90), 60_100L, playing = false)
            view.layoutForTest(height)
            view.onSeek = {}
            fun tap(index: Int) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
                assertTrue(view.row(index).performClick())
                view.runSingleFrameForTest()
                view.layoutNowForTest(height)
                view.confirmSeek(index * 2_000L, false, index * 2_000L)
            }
            fun delay(i: Int) = view.staggerAt(i) - SystemClock.uptimeMillis()
            tap(34)
            assertEquals(70L, delay(33))
            assertEquals(80L, delay(34))
            assertEquals(120L, delay(35))
            assertEquals(550L, delay(48))
            tap(32)
            assertEquals(0L, delay(32))
            assertEquals(40L, delay(33))
            assertEquals(600L, delay(48))

            // Over a much greater distance this same 40 ms lead would let
            // the focus pass straight through the next row. Preserve order.
            tap(20)
            assertEquals(0L, delay(20))
            assertTrue(delay(21) in 1..39)
            repeat(150) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(8))
                view.runSingleFrameForTest()
                for (index in 20..34) {
                    val current = view.row(index)
                    val next = view.row(index + 1)
                    assertTrue("row $index collided at frame $it", next.y >= current.y + current.height - 6f)
                }
            }
        }
    }

    @Test
    fun clickMeasuresOnlyTheRowsTravelingThroughTheViewport() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            // Keep RecyclerView's dimensions fixed across Activity and test traversals.
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            val lines = List(80) { index ->
                val begin = index * 2_000L
                val token = LyricToken(begin, begin + 1_800L, "line $index")
                LyricLine(begin, token.end, LyricVoice(token.text, tokens = listOf(token)))
            }
            view.setSong(LyricSong(timing = "Word", duration = 160_000L, lines = lines), 60_100L)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val targetIndex = 33
            val target = checkNotNull(view.findViewHolderForAdapterPosition(targetIndex)).itemView
            var request = -1L
            view.onSeek = { request = it }
            val initialTop = target.top
            val attachedBefore = (0 until view.childCount)
                .map { view.getChildAdapterPosition(view.getChildAt(it)) }.toSet()

            view.resetFrameWorkCountersForTest()
            target.performClick()
            view.runSingleFrameForTest()

            val work = view.frameWorkCountersForTest()
            assertEquals(lines[targetIndex].begin, request)
            assertEquals(targetIndex, view.focusedAdapterPositionForTest())
            assertEquals(100, target.top)
            assertEquals(initialTop.toFloat(), target.top + target.translationY, 1f)
            assertEquals(0L, work.layoutPasses)
            val arrivingRows = (0 until view.childCount)
                .count { view.getChildAdapterPosition(view.getChildAt(it)) !in attachedBefore }
            assertTrue("bound ${work.rowBinds} rows while only $arrivingRows entered layout",
                work.rowBinds <= arrivingRows.toLong())
            assertTrue("extra layout=${work.maxExtraLayoutPixels}", work.maxExtraLayoutPixels in 1..500)
        }
    }

    @Test
    fun clickIntoAnXbgGroupKeepsLaterFramesIncremental() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            val lines = List(80) { index ->
                val begin = index * 2_000L
                val main = LyricToken(begin, begin + 1_800L, "line $index")
                val backing = LyricToken(begin - 300L, begin + 1_600L, "backing")
                LyricLine(
                    begin,
                    main.end,
                    LyricVoice(main.text, tokens = listOf(main), translation = "translation"),
                    LyricVoice("backing", tokens = listOf(backing)),
                )
            }
            view.setSong(LyricSong(timing = "Word", duration = 160_000L, lines = lines), 60_100L)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val target = checkNotNull(view.findViewHolderForAdapterPosition(33)).itemView
            var requested = -1L
            view.onSeek = { requested = it }
            view.resetFrameWorkCountersForTest()
            target.performClick()
            var initialRowBinds = 0L
            repeat(24) { frame ->
                view.runSingleFrameForTest()
                if (view.isLayoutRequested) {
                    view.measure(
                        View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                    )
                    view.layout(0, 0, 680, 1000)
                }
                if (frame == 0) initialRowBinds = view.frameWorkCountersForTest().rowBinds
                org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            }
            val work = view.frameWorkCountersForTest()
            assertEquals(lines[33].begin, requested)
            assertTrue(work.layoutPasses <= 1L)
            assertEquals("binding should end after the initial viewport layout", initialRowBinds, work.rowBinds)
        }
    }

    @Test
    fun bufferingDuringSeekPreviewDoesNotRetargetEveryVisibleRow() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            view.setSong(longSong(), 4_100L, playing = true)
            view.layoutForTest()
            view.previewSeek(8_000L)
            view.runSingleFrameForTest()
            val inactive = firstInactiveRow(view)
            val before = inactive.scaleAt(SystemClock.uptimeMillis())

            // The player reports buffering while the requested media time is held by the preview.
            view.syncPlayback(8_000L, playing = false, discontinuity = true)
            view.resetFrameWorkCountersForTest()
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(80))
            view.runSingleFrameForTest()

            val work = view.frameWorkCountersForTest()
            assertEquals(before, inactive.scaleAt(SystemClock.uptimeMillis()), .001f)
            assertEquals(0L, work.presentationCommits)
        }
    }

    @Test
    fun rapidSeekPreviewsKeepThePlayIntentCapturedByTheFirstClick() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            view.setSong(longSong(), 4_100L, playing = true)
            view.layoutForTest()
            view.previewSeek(8_000L)
            view.runSingleFrameForTest()
            view.syncPlayback(8_000L, playing = false, discontinuity = true)
            view.previewSeek(10_000L)
            view.runSingleFrameForTest()
            val inactive = firstInactiveRow(view)
            val before = inactive.scaleAt(SystemClock.uptimeMillis())

            view.confirmSeek(8_000L, playing = false, requestedPositionMs = 8_000L)
            view.syncPlayback(10_000L, playing = false, discontinuity = true)
            view.resetFrameWorkCountersForTest()
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(80))
            view.runSingleFrameForTest()

            assertEquals(before, inactive.scaleAt(SystemClock.uptimeMillis()), .001f)
            assertEquals(10_000L, inactive.position)
            assertEquals(0L, view.frameWorkCountersForTest().presentationCommits)
        }
    }

    @Test
    fun confirmationOnThePreviewedLineOnlySyncsTheClock() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(longSong(), 100L, playing = false)
            view.layoutForTest()
            view.previewSeek(4_000L)
            view.layoutForTest()

            view.resetFrameWorkCountersForTest()
            view.confirmSeek(4_020L, playing = false, requestedPositionMs = 4_000L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))

            assertEquals(0L, view.frameWorkCountersForTest().focusUpdates)
            val target = checkNotNull(view.findViewHolderForAdapterPosition(2)).itemView as LyricInkView
            assertEquals(4_020L, target.position)
        }
    }

    @Test
    fun aPausedAppleConfirmationBehindThePreviewStillRebasesTheClock() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(longSong(), 5_000L, playing = false, allowBackwardCorrection = true)
            view.layoutForTest()

            view.previewSeek(7_000L)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2_000))
            val target = checkNotNull(view.findViewHolderForAdapterPosition(3)).itemView as LyricInkView
            val focusBefore = view.focusedAdapterPositionForTest()
            val translationBefore = target.translationY
            // A normal sample may arrive while the host seek remains pending. It must not
            // make the authoritative paused confirmation look like clock jitter.
            view.syncPlayback(7_000L, playing = false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))

            view.confirmSeek(6_980L, playing = false, requestedPositionMs = 7_000L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))

            assertEquals(6_980L, target.position)
            assertEquals(focusBefore, view.focusedAdapterPositionForTest())
            assertEquals(translationBefore, target.translationY, .001f)
        }
    }

    @Test
    fun aRetiringRowKeepsTheCursorItDisplayedBeforeASeek() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(view)
            view.setSong(longSong(), 100L, playing = false)
            view.layoutForTest()
            view.syncPlayback(1_500L, playing = false)
            view.layoutForTest()
            val leaving = view.row()
            assertEquals(1_500L, leaving.position)

            view.previewSeek(2_000L)
            view.layoutForTest()

            assertEquals(2_000L, leaving.position)
            assertEquals(1_500L, leaving.retiredCursor())
        }
    }

    @Test
    fun reflowKeepsTheOutgoingEdgesAndInsertsNewRowsOutsideTheirNeighbors() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(900)
            val song = longSong(lineCount = 32).let { song ->
                song.copy(lines = song.lines.map { it.copy(main = it.main.copy(translation = "line one\nline two")) })
            }
            view.setFocusCenter(380f)
            view.showAnnotations(false, false)
            view.setSong(song, 28_800L)
            view.layoutForTest(900)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val body = view.row(14).height
            val inside = (0 until view.childCount).map { view.getChildAt(it) }
                .filter { it.top > 90 && it.bottom < 810 }.map(view::getChildAdapterPosition)
            fun step(ms: Long) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
                view.runSingleFrameForTest()
                if (view.isLayoutRequested) view.layoutNowForTest(900)
            }
            view.showAnnotations(true, false)
            view.layoutNowForTest(900)
            repeat(3) { step(16) }
            val present = (0 until view.childCount).map { view.getChildAdapterPosition(view.getChildAt(it)) }
            assertTrue("outgoing $inside, retained $present", present.containsAll(inside))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            view.showAnnotations(false, false)
            step(150)
            repeat(12) {
                step(16)
                val visible = (0 until view.childCount).map { view.getChildAt(it) }
                    .filter { it.y + body > 0 && it.y < view.height }
                assertTrue("new rows overlap at ${visible.map { it.y }}", visible.zipWithNext().all { (a, b) ->
                    a.y + body <= b.y + 1f
                })
            }
        }
    }

    @Test
    fun largeReflowPrioritizesFocusKeepsCompleteRowsAndCoalescesChanges() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(1_600)
            val song = longSong(lineCount = 80).let { song ->
                song.copy(lines = song.lines.map { it.copy(main = it.main.copy(translation = "translation")) })
            }
            view.setFocusCenter(700f)
            view.showAnnotations(false, false)
            view.setSong(song, 60_100L)
            view.layoutForTest(1_600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val original = (24..38).associateWith { view.row(it).height }
            view.showAnnotations(true, false)
            view.layoutNowForTest(1_600)
            val shown = original.keys.filter { view.row(it).contentDescription.contains("translation") }
            assertTrue("first batch $shown", 30 in shown && shown.size <= 4)
            for ((index, height) in original) {
                val row = view.row(index)
                assertTrue(row.contentDescription.startsWith("line $index"))
                if (index in shown) assertTrue(row.height > height) else assertEquals(height, row.height)
            }
            // Two changes arrive before another frame. Only the latest metrics may win.
            view.setTypography(LyricTypography(mainTextSizeSp = 24f))
            view.setTypography(LyricTypography(mainTextSizeSp = 40f))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            view.layoutNowForTest(1_600)
            val focus = view.row(30)
            assertEquals(700f, focus.y + focus.height * .5f, 1f)
            for (i in 0 until view.childCount) {
                val row = view.getChildAt(i) as LyricInkView
                assertTrue(row.contentDescription.contains("translation"))
                assertEquals(focus.height, row.height)
            }
            view.setFontWeight(600)
            view.showAnnotations(false, false)
            view.setSong(longSong(lineCount = 3), 100L)
            view.layoutForTest(1_600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(3, view.adapter!!.itemCount)
            assertFalse(view.row(0).contentDescription.contains("translation"))
            assertEquals(100L, view.row().position)
        }
    }

    @Test
    fun interruptedReflowCompletesAfterReattachingAndDoesNotDelayAScrub() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport(1_600)
            val parent = view.parent as FrameLayout
            val song = longSong(lineCount = 80).let { song ->
                song.copy(lines = song.lines.map { it.copy(main = it.main.copy(translation = "translation")) })
            }
            view.showAnnotations(false, false)
            view.setSong(song, positionMs = 60_100L)
            view.layoutForTest(1_600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            view.showAnnotations(true, false)
            view.layoutNowForTest(1_600)
            parent.removeView(view)
            parent.addView(view)
            view.layoutForTest(1_600)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            for (i in 0 until view.childCount) {
                val row = view.getChildAt(i)
                assertTrue("stale row ${row.contentDescription}", row.contentDescription.contains("translation"))
            }
            view.setFontWeight(600)
            view.previewSeek(120_100L, dragging = true)
            view.layoutForTest(1_600)
            assertTrue(view.isScrubbing)
            assertEquals(60, view.focusedAdapterPositionForTest())
            assertEquals(120_100L, view.row(60).position)
            assertTrue(view.row(60).contentDescription.contains("translation"))
        }
    }

    @Test
    fun annotationToggleMovesFromTheVisiblePositionsWithoutRestartingTheLine() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            val model = longSong().let { song ->
                song.copy(lines = song.lines.map { it.copy(main = it.main.copy(translation = "第二行")) })
            }
            view.showAnnotations(false, false)
            view.setSong(model, 1_100L, playing = false)
            view.layoutForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val focus = view.row(0)
            val first = focus.y
            val next = view.row(1).y
            val plain = focus.height
            view.showAnnotations(true, false)
            view.layoutNowForTest(1_000)
            assertEquals(first, focus.y, 1f)
            assertEquals(next, view.row(1).y, 1f)
            assertTrue(focus.height > plain)
            assertEquals(1_100L, focus.position)
            ShadowSystemClock.advanceBy(Duration.ofMillis(96))
            view.runSingleFrameForTest()
            val shifted = view.row(1).y
            assertTrue("top $next to ${view.row(1).top}, y=$shifted, alpha=${view.translationOpacity}",
                shifted > next && shifted < view.row(1).top)
            view.showAnnotations(false, false)
            ShadowSystemClock.advanceBy(Duration.ofMillis(32))
            view.runSingleFrameForTest()
            val fading = view.translationOpacity
            assertTrue(fading > 0f)
            view.showAnnotations(true, false)
            assertEquals(fading, view.translationOpacity, .001f)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertTrue(focus.height > plain)
            assertEquals(view.row(1).top.toFloat(), view.row(1).y, 1f)
            view.showAnnotations(false, false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertEquals(plain, focus.height)
            assertEquals(next, view.row(1).y, 1f)
            assertEquals(1_100L, focus.position)
        }
    }

    @Test
    fun naturalLineChangeRecoversOffscreenFocusAfterBrowsing() {
        assertOffscreenFocusRecovers(longSong(), expectedFocus = 1)
    }

    @Test
    fun overlappingLineEntryRealignsUnchangedOffscreenFocusAfterBrowsing() {
        assertOffscreenFocusRecovers(longSong(firstLineEnd = 2_600L), expectedFocus = 0)
    }

    @Test
    fun distantBrowseReturnAnimatesFromAboveWhenScrolledPastFocus() {
        assertDistantBrowseReturnAnimates(
            lineCount = 40,
            initialPositionMs = 1_000L,
            scrollToPosition = 35,
            expectedFocus = 1,
            nextLineTimeMs = 2_100L,
            expectPositiveTranslation = false,
        )
    }

    @Test
    fun distantBrowseReturnAnimatesFromBelowWhenScrolledBeforeFocus() {
        assertDistantBrowseReturnAnimates(
            lineCount = 40,
            initialPositionMs = 61_000L,
            scrollToPosition = 0,
            expectedFocus = 31,
            nextLineTimeMs = 62_100L,
            expectPositiveTranslation = true,
        )
    }

    @Test
    fun overlapBrowseReturnFromLaterRowsMovesDirectlyToTheLatestHighlight() {
        assertDistantOverlapBrowseReturn(browsePosition = 20, fallback = -.65f)
    }

    @Test
    fun rebindBeforeThePendingBrowseLayoutDoesNotRestoreTheOldRow() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val height = 260
            val view = host.get().lyricsViewport(height)
            view.setTypography(LyricTypography(lineSpacingDp = 140f))
            view.setSong(browseOverlapSong(), positionMs = 1_000L)
            view.layoutForTest(height)
            view.browseToForTest(1)
            val layout = view.layoutManager as LinearLayoutManager
            layout.scrollToPositionWithOffset(4, 0)
            // Use the same rebind path as a late word-break result, before
            // RecyclerView has applied the pending position.
            view.setFontWeight(600)
            view.layoutForTest(height)
            assertEquals(4, layout.findFirstVisibleItemPosition())
            assertEquals(view.paddingTop, view.row(4).top)
        }
    }

    @Test
    fun overlapBrowseReturnFromEarlierRowsMovesDirectlyToTheLatestHighlight() {
        assertDistantOverlapBrowseReturn(browsePosition = 4, fallback = .65f)
    }

    @Test
    fun overlapBrowseReturnAlignsAnAlreadyVisibleTargetFromItsMeasuredPosition() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val height = 280
            val view = host.get().lyricsViewport(height)
            view.setFocusCenter(135f)
            view.setSong(browseOverlapSong(), positionMs = 1_000L)
            view.layoutForTest(height)
            view.browseToForTest(8, offset = 40)
            val previousTop = view.row(8).y
            assertTrue(previousTop in 0f..height.toFloat())
            assertEquals("line 7", view.row(7).contentDescription)

            view.syncPlayback(16_100L, playing = false)
            view.runSingleFrameForTest()
            assertEquals(8, view.focusedAdapterPositionForTest())
            assertEquals("line 7", view.row(7).contentDescription)
            view.layoutNowForTest(height)

            val focused = view.row(8)
            assertEquals(previousTop, focused.y, 1f)
            assertTrue(focused.translationY > 10f)
            assertEquals(2.0 * sqrt(.9 * 90), view.scrollParametersForTest().damping, 1e-9)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(135f, focused.y + focused.height * .5f, 1f)
            assertEquals(0f, view.row(7).alphaAt(SystemClock.uptimeMillis()), .001f)
            assertTrue(view.blurRadiusTenthsAt(7) > 0)
        }
    }

    @Test
    fun overlapBrowseReturnSkipsAPlayingRowThatWouldLeaveTheLatestClipped() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = host.get().lyricsViewport()
            val center = 400f
            view.setFocusCenter(center)
            view.showOverlapBeforeLineFourEnters()
            val tooTall = view.row(2)
            val centeredTop = (center - tooTall.height * .5f).toInt()
            val visibleBottom = view.row(4).bottom - tooTall.top + centeredTop - 1
            view.browseToForTest(20)
            view.setBottomObstruction((view.height - visibleBottom).toFloat())
            assertEquals(null, view.findViewHolderForAdapterPosition(3))

            view.resetFrameWorkCountersForTest()
            view.syncPlayback(8_100L, playing = false)
            view.runSingleFrameForTest()
            assertFalse(view.isBrowsingForTest())
            assertEquals(3, view.focusedAdapterPositionForTest())
            view.layoutNowForTest(view.height)
            assertTrue(view.row(3).translationY < 0f)
            assertEquals(2.0 * sqrt(.9 * 90), view.scrollParametersForTest().damping, 1e-9)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(1L, view.frameWorkCountersForTest().focusUpdates)
            assertEquals(3, view.focusedAdapterPositionForTest())
            assertTrue(view.row(4).bottom <= visibleBottom)
            assertEquals(1f, view.row(2).alphaAt(SystemClock.uptimeMillis()), .001f)
        }
    }

    @Test
    fun overlapBrowseReturnKeepsTheEarliestFocusWhenBothRowsFitOutsideTheBrowsedWindow() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val height = 1_400
            val view = host.get().lyricsViewport(height)
            view.setSong(browseOverlapSong(), positionMs = 1_000L)
            view.layoutForTest(height)
            view.browseToForTest(20)
            assertEquals(null, view.findViewHolderForAdapterPosition(0))
            assertEquals(null, view.findViewHolderForAdapterPosition(8))

            view.syncPlayback(16_100L, playing = false)
            view.runSingleFrameForTest()
            assertFalse(view.isBrowsingForTest())
            assertEquals(0, view.focusedAdapterPositionForTest())
            view.layoutNowForTest(height)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(0, view.focusedAdapterPositionForTest())
            assertTrue(view.row(8).bottom <= height)
            val now = SystemClock.uptimeMillis()
            for (index in listOf(0, 4, 7, 8)) assertEquals(1f, view.row(index).alphaAt(now), .001f)
            assertTrue(view.row(4).contentDescription.contains("backing 4"))
            assertEquals(0, view.blurRadiusTenthsAt(4))
        }
    }

    private fun assertDistantOverlapBrowseReturn(browsePosition: Int, fallback: Float) {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val height = 260
            val view = host.get().lyricsViewport(height)
            view.setTypography(LyricTypography(lineSpacingDp = 140f))
            view.setSong(browseOverlapSong(), positionMs = 1_000L)
            view.layoutForTest(height)
            view.browseToForTest(browsePosition)
            assertEquals(null, view.findViewHolderForAdapterPosition(8))
            val browsed = (0 until view.childCount).map { view.getChildAdapterPosition(view.getChildAt(it)) }

            view.resetFrameWorkCountersForTest()
            view.syncPlayback(16_100L, playing = false)
            view.runSingleFrameForTest()
            assertFalse(view.isBrowsingForTest())
            assertEquals(8, view.focusedAdapterPositionForTest())
            if (browsePosition == 4) assertEquals("line 4", view.row(4).contentDescription)
            view.layoutNowForTest(height)

            val future = SystemClock.uptimeMillis() + 1_000L
            for (i in 0 until view.childCount) {
                val row = view.getChildAt(i) as LyricInkView
                val index = view.getChildAdapterPosition(row)
                assertFalse(index in browsed)
                if (index in 0..7) {
                    assertEquals("line $index", row.contentDescription)
                    assertEquals(0f, row.alphaAt(future), .001f)
                }
            }
            assertEquals(fallback * height, view.row(8).translationY, 1f)
            assertEquals(2.0 * sqrt(.9 * 90), view.scrollParametersForTest().damping, 1e-9)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(1L, view.frameWorkCountersForTest().focusUpdates)
            assertEquals(view.paddingTop.toFloat(), view.row(8).y, 1f)
        }
    }

    private fun NativeLyricsView.browseToForTest(position: Int, offset: Int = 0) {
        val downTime = SystemClock.uptimeMillis()
        fun touch(action: Int, fraction: Float, elapsed: Long) {
            val event = MotionEvent.obtain(downTime, downTime + elapsed, action, width / 2f, height * fraction, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, .9f, 0)
        touch(MotionEvent.ACTION_MOVE, .6f, 16)
        touch(MotionEvent.ACTION_MOVE, .15f, 32)
        touch(MotionEvent.ACTION_UP, .15f, 48)
        stopScroll()
        (layoutManager as LinearLayoutManager).scrollToPositionWithOffset(position, offset)
        layoutForTest(height)
        assertTrue(isBrowsingForTest())
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))
    }

    private fun assertDistantBrowseReturnAnimates(
        lineCount: Int,
        initialPositionMs: Long,
        scrollToPosition: Int,
        expectedFocus: Int,
        nextLineTimeMs: Long,
        expectPositiveTranslation: Boolean,
    ) {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            view.setSong(longSong(lineCount = lineCount), positionMs = initialPositionMs)
            view.layoutForTest()

            val downTime = SystemClock.uptimeMillis()
            fun touch(action: Int, y: Float, elapsed: Long) {
                val event = MotionEvent.obtain(downTime, downTime + elapsed, action, 340f, y, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
            // Enter browsing via a real drag, then jump far away so the old and new windows do not overlap.
            val dragEndY = if (scrollToPosition > expectedFocus) 150f else 900f
            val dragStartY = if (scrollToPosition > expectedFocus) 900f else 150f
            touch(MotionEvent.ACTION_DOWN, dragStartY, 0)
            touch(MotionEvent.ACTION_MOVE, (dragStartY + dragEndY) / 2f, 16)
            touch(MotionEvent.ACTION_MOVE, dragEndY, 32)
            touch(MotionEvent.ACTION_UP, dragEndY, 48)
            view.stopScroll()
            (view.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(scrollToPosition, 0)
            view.layoutForTest()
            assertTrue(view.isBrowsingForTest())
            assertEquals(null, view.findViewHolderForAdapterPosition(expectedFocus))

            view.syncPlayback(initialPositionMs, playing = true)
            ShadowSystemClock.advanceBy(Duration.ofMillis(550))
            view.runSingleFrameForTest()
            assertTrue(view.isBrowsingForTest())
            ShadowSystemClock.advanceBy(Duration.ofMillis(550))
            view.runSingleFrameForTest()
            assertFalse(view.isBrowsingForTest())
            assertEquals(expectedFocus, view.focusedAdapterPositionForTest())
            view.measure(
                View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, 680, 1000)

            val focusedBeforeSettle = checkNotNull(view.findViewHolderForAdapterPosition(expectedFocus)).itemView
            val delays = (expectedFocus..expectedFocus + 2).map { view.staggerAt(it) - SystemClock.uptimeMillis() }
            assertTrue("return $expectedFocus: $delays", delays.all { it in 0..180 } &&
                delays.zipWithNext().all { (a, b) -> if (expectPositiveTranslation) a < b else a > b })
            val initialTranslation = focusedBeforeSettle.translationY
            if (expectPositiveTranslation) {
                assertTrue("expected entry from below (+translationY), got $initialTranslation", initialTranslation > 100f)
            } else {
                assertTrue("expected entry from above (-translationY), got $initialTranslation", initialTranslation < -100f)
            }

            view.syncPlayback(nextLineTimeMs, playing = false)
            val direction = if (expectPositiveTranslation) 1f else -1f
            val previous = FloatArray(3) { direction * view.row(expectedFocus + it).translationY }
            repeat(130) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(16))
                view.runSingleFrameForTest()
                for (offset in previous.indices) {
                    val row = view.row(expectedFocus + offset)
                    val distance = direction * row.translationY
                    assertTrue("overshot on frame $it, row $offset at $distance", distance >= 0f)
                    assertTrue("reversed at $distance", distance <= previous[offset] + .01f)
                    if (offset > 0) {
                        val above = view.row(expectedFocus + offset - 1)
                        assertTrue("rows crossed on frame $it", above.y + above.height <= row.y + .5f)
                    }
                    previous[offset] = distance
                }
            }
            val focusedAfterSettle = checkNotNull(view.findViewHolderForAdapterPosition(expectedFocus)).itemView
            assertEquals(view.paddingTop.toFloat(), focusedAfterSettle.top + focusedAfterSettle.translationY, 1f)
        }
    }

    private fun assertOffscreenFocusRecovers(song: LyricSong, expectedFocus: Int) {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val view = NativeLyricsView(host.get())
            host.get().setContentView(FrameLayout(host.get()).apply {
                addView(view, FrameLayout.LayoutParams(680, 1000))
            })
            view.setSong(song, positionMs = 1_000L)
            view.layoutForTest()
            assertEquals(0, view.focusedAdapterPositionForTest())

            val downTime = SystemClock.uptimeMillis()
            fun touch(action: Int, y: Float, elapsed: Long) {
                val event = MotionEvent.obtain(downTime, downTime + elapsed, action, 340f, y, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
            touch(MotionEvent.ACTION_DOWN, 900f, 0)
            touch(MotionEvent.ACTION_MOVE, 600f, 16)
            touch(MotionEvent.ACTION_MOVE, 150f, 32)
            touch(MotionEvent.ACTION_UP, 150f, 48)
            view.stopScroll()
            assertEquals(RecyclerView.SCROLL_STATE_IDLE, view.scrollState)
            assertTrue(view.isBrowsingForTest())
            for (index in 0..1) {
                val row = view.findViewHolderForAdapterPosition(index)?.itemView
                assertTrue("row $index should be offscreen", row == null || row.bottom + row.translationY <= 0f)
            }

            view.syncPlayback(1_000L, playing = true)
            // Step the playing clock without draining its continuously queued animation frames.
            ShadowSystemClock.advanceBy(Duration.ofMillis(550))
            view.runSingleFrameForTest()
            assertTrue("idle alone should not end browsing", view.isBrowsingForTest())
            ShadowSystemClock.advanceBy(Duration.ofMillis(550))
            view.runSingleFrameForTest()
            view.syncPlayback(2_100L, playing = false)
            view.layoutForTest()
            assertFalse(view.isBrowsingForTest())
            assertEquals(expectedFocus, view.focusedAdapterPositionForTest())
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            val focused = checkNotNull(view.findViewHolderForAdapterPosition(expectedFocus)).itemView
            assertEquals(view.paddingTop.toFloat(), focused.top + focused.translationY, 1f)
        }
    }

    private fun song(translation: String) = LyricSong(
        timing = "Word",
        duration = 3000L,
        lines = listOf(LyricLine(1000L, 2200L, LyricVoice("welcome",
            tokens = listOf(LyricToken(1000L, 2200L, "welcome")), translation = translation))),
    )

    private fun longSong(firstLineEnd: Long = 1_800L, lineCount: Int = 10) = LyricSong(
        timing = "Word",
        duration = lineCount * 2_000L,
        lines = (0 until lineCount).map { index ->
            val begin = index * 2_000L
            val end = if (index == 0) firstLineEnd else begin + 1_800L
            LyricLine(begin, end, LyricVoice("line $index",
                tokens = listOf(LyricToken(begin, end, "line $index"))))
        },
    )

    private fun duetSong() = LyricSong(
        timing = "Word",
        duration = 3_000L,
        agents = mapOf("v1" to LyricAgent("person"), "v2" to LyricAgent("other")),
        lines = listOf(
            LyricLine(646L, 2_169L, LyricVoice("left",
                tokens = listOf(LyricToken(646L, 2_169L, "left"))), agent = "v1"),
            LyricLine(619L, 2_225L, LyricVoice("right",
                tokens = listOf(LyricToken(619L, 2_225L, "right"))), agent = "v2"),
        ),
    )

    private fun denseDuetSong() = LyricSong(
        timing = "Word",
        duration = 5_000L,
        agents = mapOf("v1" to LyricAgent("person"), "v2" to LyricAgent("other")),
        lines = listOf(
            LyricLine(619L, 2_225L, LyricVoice("first right",
                tokens = listOf(LyricToken(619L, 2_225L, "first right"))), agent = "v2"),
            LyricLine(646L, 2_169L, LyricVoice("first left",
                tokens = listOf(LyricToken(646L, 2_169L, "first left"))), agent = "v1"),
            LyricLine(2_251L, 4_527L, LyricVoice("next right",
                tokens = listOf(LyricToken(2_251L, 4_527L, "next right"))), agent = "v2"),
            LyricLine(2_266L, 4_518L, LyricVoice("next left",
                tokens = listOf(LyricToken(2_266L, 4_518L, "next left"))), agent = "v1"),
        ),
    )

    private fun overlapWithBackingSong(): LyricSong {
        val song = longSong(firstLineEnd = 18_000L)
        return song.copy(lines = song.lines.mapIndexed { index, line ->
            if (index in 0..1) line.copy(background = LyricVoice(text = "backing $index")) else line
        })
    }

    private fun browseOverlapSong(): LyricSong {
        val song = longSong(firstLineEnd = 40_000L, lineCount = 32)
        return song.copy(lines = song.lines.mapIndexed { index, line ->
            if (index == 4 || index == 7) line.copy(background = LyricVoice(text = "backing $index")) else line
        })
    }

    private fun Activity.lyricsViewport(height: Int = 1000): NativeLyricsView =
        NativeLyricsView(this).also { view ->
            setContentView(FrameLayout(this).apply { addView(view, FrameLayout.LayoutParams(680, height)) })
        }

    private fun NativeLyricsView.showFirstThreeOverlappingRows() {
        setSong(overlapWithBackingSong(), positionMs = 100L)
        layoutForTest()
        syncPlayback(2_100L, playing = false)
        layoutForTest()
        syncPlayback(4_100L, playing = false)
        layoutForTest()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    }

    private fun NativeLyricsView.showOverlapBeforeLineFourEnters() {
        val source = browseOverlapSong()
        val song = source.copy(lines = source.lines.mapIndexed { index, line ->
            val end = when (index) {
                2 -> 8_800L
                3 -> 8_400L
                else -> return@mapIndexed line
            }
            line.copy(end = end, main = line.main.copy(tokens = listOf(LyricToken(line.begin, end, line.main.text))),
                background = if (index == 2) LyricVoice("backing 2") else line.background)
        })
        setSong(song, positionMs = 100L)
        layoutForTest()
        syncPlayback(2_100L, playing = false)
        layoutForTest()
        syncPlayback(7_000L, playing = false)
        layoutForTest()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(0, focusedAdapterPositionForTest())
    }

    private fun NativeLyricsView.layoutForTest(height: Int = 1000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        layoutNowForTest(height)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
    }

    private fun NativeLyricsView.layoutNowForTest(height: Int) {
        measure(View.MeasureSpec.makeMeasureSpec(680, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, 680, height)
    }

    private fun NativeLyricsView.row(index: Int = 0) =
        checkNotNull(findViewHolderForAdapterPosition(index)).itemView as LyricInkView

    private fun LyricInkView.exteriorHaloPeak(): Int {
        val haloPaint = LyricInkView::class.java.getDeclaredField("glowPaint").apply { isAccessible = true }.get(this)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        draw(Canvas(bitmap))
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        bitmap.eraseColor(Color.TRANSPARENT)
        // Keep the same glyph transforms and mask while isolating pixels outside the glyph body.
        draw(object : Canvas(bitmap) {
            override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
                if (paint !== haloPaint) super.drawBitmap(bitmap, src, dst, paint)
            }

            override fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?) {
                if (paint !== haloPaint) super.drawBitmap(bitmap, left, top, paint)
            }
        })
        val body = IntArray(pixels.size)
        bitmap.getPixels(body, 0, width, 0, 0, width, height)
        return pixels.indices.maxOf { if (Color.alpha(body[it]) == 0) Color.alpha(pixels[it]) else 0 }
    }

    private fun firstInactiveRow(view: NativeLyricsView): LyricInkView =
        (0 until view.childCount)
            .map { view.getChildAt(it) }
            .filterIsInstance<LyricInkView>()
            .first { view.getChildAdapterPosition(it) != view.focusedAdapterPositionForTest() }

    private fun LyricInkView.alphaAt(time: Long): Float = currentAlpha(time)

    private fun LyricInkView.haloMaskAt(time: Long): Float {
        val mask = javaClass.getDeclaredField("mainInk").apply { isAccessible = true }.get(this)
        return (mask as LyricMotion.Transition).sample(time)
    }

    private fun LyricInkView.scaleAt(time: Long): Float = javaClass
        .getDeclaredMethod("currentScale", java.lang.Long.TYPE)
        .apply { isAccessible = true }
        .invoke(this, time) as Float

    private fun LyricInkView.retiredCursor(): Long {
        val retirement = javaClass.getDeclaredField("mainRetirement").apply {
            isAccessible = true
        }.get(this) ?: error("row has no main retirement")
        return retirement.javaClass.getDeclaredField("mediaTime").apply {
            isAccessible = true
        }.getLong(retirement)
    }

    private fun NativeLyricsView.fadeOverlapsVisibleContent(): Boolean = javaClass
        .getDeclaredMethod("fadeOverlapsVisibleContent")
        .apply { isAccessible = true }
        .invoke(this) as Boolean

    private fun NativeLyricsView.staggerAt(position: Int): Long {
        val holder = checkNotNull(findViewHolderForAdapterPosition(position))
        return holder.javaClass.getDeclaredField("staggerUntil").apply { isAccessible = true }.getLong(holder)
    }

    private fun NativeLyricsView.blurRadiusTenthsAt(position: Int): Int {
        val holder = checkNotNull(findViewHolderForAdapterPosition(position))
        return holder.javaClass.getDeclaredField("blurRadius").apply { isAccessible = true }.getInt(holder)
    }

    private fun NativeLyricsView.topFadeEndForTest(): Float = javaClass
        .getDeclaredField("topFadeEnd")
        .apply { isAccessible = true }
        .get(this) as Float

    private fun NativeLyricsView.focusedAdapterPositionForTest(): Int = javaClass
        .getDeclaredField("installedFocusPosition")
        .apply { isAccessible = true }
        .getInt(this)

    private fun NativeLyricsView.scrollParametersForTest(): LyricSpring.Parameters = javaClass
        .getDeclaredField("scrollParameters")
        .apply { isAccessible = true }
        .get(this) as LyricSpring.Parameters

    private fun NativeLyricsView.isBrowsingForTest(): Boolean = javaClass
        .getDeclaredField("browsing")
        .apply { isAccessible = true }
        .getBoolean(this)

    private fun NativeLyricsView.runSingleFrameForTest() {
        NativeLyricsView::class.java.getDeclaredMethod("updateFrame", Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }
            .invoke(this, false)
    }
}
