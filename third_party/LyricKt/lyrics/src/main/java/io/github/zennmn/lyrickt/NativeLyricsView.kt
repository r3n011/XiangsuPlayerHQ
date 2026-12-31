package io.github.zennmn.lyrickt

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Looper
import android.os.Build
import android.os.SystemClock
import android.os.Trace
import android.util.LongSparseArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import androidx.core.view.isNotEmpty
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val CLICK_CONFIRM_TIMEOUT_MS = 8_000L
private const val REFLOW_BATCH_SIZE = 4
private const val REFLOW_BUDGET_NS = 4_000_000L
private const val CLICK_CONFIRM_EARLY_MS = 80L
private const val AMLL_MAX_BLUR = 5f
private const val PRESENTATION_EMPHASIZED = 1 shl 0
private const val PRESENTATION_TAIL = 1 shl 1
private const val PRESENTATION_BACKGROUND = 1 shl 2
private const val PRESENTATION_REDUCED_MOTION = 1 shl 3
private const val PRESENTATION_PLAYING = 1 shl 4
private const val PRESENTATION_DEFER_MOTION = 1 shl 5
private const val PRESENTATION_ACTIVE_RANGE = 1 shl 6
private const val PRESENTATION_MOTION_PAUSED = 1 shl 7
private const val PRESENTATION_SCRUBBING = 1 shl 8
private const val SCRUB_TRAVEL = .12f

/**
 * Native Android lyrics surface. A host supplies a parsed song and its media clock, and owns
 * playback and seeking. Click and long-press callbacks report the original lyric line time.
 */
open class NativeLyricsView @JvmOverloads constructor(
    context: Context,
    private val theme: LyricInkTheme = DefaultLyricInkTheme,
    private val applyViewportFade: Boolean = true,
) : RecyclerView(context) {
    /** A prepared document can be handed to more than one view, each with its own playback cursor. */
    class PreparedSong internal constructor(
        internal val document: LyricSong,
        internal val timeline: LyricTimeline,
        internal val rows: List<Row>,
        internal val credits: String,
        internal val attribution: String,
        internal val breaks: LyricWordBreaks.Prepared?,
    )

    internal data class Row(val line: Int? = null, val gap: LyricTimeline.Interlude? = null) {
        val id: Long get() = line?.toLong() ?: gap?.let { -2L - it.nextLineIndex } ?: Long.MAX_VALUE
    }

    companion object {
        /** Maximum linear highlight luminance relative to SDR white. */
        const val MAX_HDR_HEADROOM = 3f

        /** Aligns voices and compiles the timeline without measuring a view or accessing the UI thread. */
        fun prepareSong(song: LyricSong): PreparedSong = prepareSong(song, 0L)

        /** The hint only orders background preparation. Installation samples the live clock again. */
        fun prepareSong(song: LyricSong, initialLyricTimeMs: Long): PreparedSong =
            traced("LyricKt.prepare") { prepareDisplayedSong(displayedSong(song), initialLyricTimeMs) }

        private fun LyricSong.withoutDuplicatePronunciation(): LyricSong {
            val wordTimed = timing == "Word"
            val prepared = lines.map { line ->
                val main = line.main.withoutDuplicatePronunciation(wordTimed)
                val background = line.background.withoutDuplicatePronunciation(wordTimed)
                if (main === line.main && background === line.background) line else
                    line.copy(main = main, background = background)
            }
            return copy(lines = prepared)
        }

        private fun LyricVoice.withoutDuplicatePronunciation(wordTimed: Boolean): LyricVoice {
            val hasWordReadings = wordTimed && tokens.any { it.pronunciation.isNotBlank() }
            if (pronunciation.isBlank() && !hasWordReadings) return this
            val original = text.ifEmpty {
                buildString {
                    for (token in tokens) {
                        append(token.text)
                        if (token.spaceAfter) append(' ')
                    }
                }
            }
            val duplicateLine = isDuplicatePronunciation(original, pronunciation, wordTimed)
            val duplicateWords = hasWordReadings &&
                isDuplicatePronunciation(original, tokens.joinToString("") { it.pronunciation }, wordTimed)
            if (!duplicateLine && !duplicateWords) return this
            return copy(
                tokens = if (duplicateWords) tokens.map { it.copy(pronunciation = "") } else tokens,
                pronunciation = if (duplicateLine) "" else pronunciation,
            )
        }

        private fun prepareDisplayedSong(song: LyricSong, initialLyricTimeMs: Long = 0L): PreparedSong {
            val credits = song.credits.filter { it.isNotBlank() }.joinToString(", ")
                .takeIf { it.isNotEmpty() }?.let { "创作者：$it" }.orEmpty()
            val attribution = if (song.timing == "None") "" else when {
                song.translationAutomatic && song.pronunciationAutomatic -> "Automatically created translation and pronunciation"
                song.translationAutomatic -> "Automatically created translation"
                song.pronunciationAutomatic -> "Automatically created pronunciation"
                else -> ""
            }
            val rows = buildList {
                for (index in song.lines.indices) add(Row(line = index))
                if (credits.isNotEmpty() || attribution.isNotEmpty()) add(Row())
            }
            val timed = song.timing != "None"
            val timeline = LyricTimeline(song, usePlaybackOrder = timed)
            val display = if (timed) song.copy(lines = timeline.lines.map { it.line }) else song
            // The list only needs a window of line breaks for its first layout.
            // Include several earlier rows for centered and overlapping vocals.
            val breaks = if (Looper.myLooper() == Looper.getMainLooper()) null else {
                val count = minOf(20, display.lines.size)
                val focus = if (timed && count < display.lines.size)
                    timeline.newCursor().sync(initialLyricTimeMs).scrollToIndex else 0
                val start = (focus - 6).coerceIn(0, display.lines.size - count)
                LyricWordBreaks.prepare(display, start until start + count)
            }
            return PreparedSong(display, timeline, rows, credits, attribution, breaks)
        }

        private fun displayedSong(song: LyricSong): LyricSong {
            val display = song.withoutDuplicatePronunciation()
            if (display.timing == "None") {
                val paragraphs = buildList {
                    var afterBlank = false
                    for (line in display.lines) {
                        if (line.main.isBlankForDisplay() && line.background.isBlankForDisplay()) {
                            afterBlank = isNotEmpty()
                        } else {
                            add(if (afterBlank && !line.sectionBreakBefore) line.copy(sectionBreakBefore = true) else line)
                            afterBlank = false
                        }
                    }
                }
                return display.copy(lines = paragraphs)
            }
            return display.copy(lines = alignLyricVoices(display))
        }

        private fun LyricVoice.isBlankForDisplay(): Boolean =
            text.isLyricBlank() && tokens.all { it.text.isLyricBlank() } &&
                translation.isLyricBlank() && pronunciation.isLyricBlank()

        private inline fun <T> traced(section: String, block: () -> T): T {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !Trace.isEnabled()) return block()
            Trace.beginSection(section)
            return try {
                block()
            } finally {
                Trace.endSection()
            }
        }
    }

    private data class Anchor(val line: Int, val top: Int)
    private data class RowPosition(val top: Float, val velocity: Float)
    private data class GapDismissal(
        val dots: InterludeDotsDismissal,
        val top: Float,
        val bottom: Float,
        val startedAt: Long,
    )
    private data class MotionLayoutSpace(val above: Int, val below: Int)

    private enum class Stagger { NONE, LINE, TAP, FOLLOW }

    private data class Move(
        val parameters: LyricSpring.Parameters,
        val stagger: Stagger = Stagger.NONE,
        val fallbackOffset: Float = 0f,
        val seeking: Boolean = false,
        val layoutSpace: MotionLayoutSpace? = null,
        val resize: Boolean = false,
    )

    private class InkHolder(view: View) : ViewHolder(view) {
        var spring: LyricSpringTrajectory? = null
        var layoutTop = Int.MIN_VALUE
        var staggerUntil = 0L
        var boundId = NO_ID
        var presentationBits = -1
        val blur = LyricMotion.Transition()
        var blurRadius = 0
        var rowSpring: LyricSpring.Parameters? = null
    }

    internal data class FrameWorkCounters(
        val frames: Long,
        val rows: Long,
        val presentationCommits: Long,
        val presentationSkips: Long,
        val activeMediaInvalidations: Long,
        val focusLinearScans: Long,
        val focusUpdates: Long,
        val blurEases: Long,
        val blurRadiusChanges: Long,
        val fadeLayers: Long,
        val viewportShaderBuilds: Long,
        val rowBinds: Long,
        val layoutPasses: Long,
        val maxExtraLayoutPixels: Int,
    )

    private class MutableFrameWorkCounters {
        var frames = 0L
        var rows = 0L
        var presentationCommits = 0L
        var presentationSkips = 0L
        var activeMediaInvalidations = 0L
        var focusLinearScans = 0L
        var focusUpdates = 0L
        var blurEases = 0L
        var blurRadiusChanges = 0L
        var fadeLayers = 0L
        var viewportShaderBuilds = 0L
        var rowBinds = 0L
        var layoutPasses = 0L
        var maxExtraLayoutPixels = 0
    }

    private val prewarmAhead get() = playing && !snapMotion && !touched && !browsing &&
        seekPreview == null && document?.timing == "Word" && snapshot?.isEndOfSong == false
    private var warmNextBody = true

    private val layout = object : LinearLayoutManager(context) {
        override fun calculateExtraLayoutSpace(state: State, extraLayoutSpace: IntArray) {
            super.calculateExtraLayoutSpace(state, extraLayoutSpace)
            val pending = move
            val motionSpace = if (pending != null) motionLayoutSpace(pending, height) else movingLayoutSpace
            if (motionSpace != null) {
                extraLayoutSpace[0] = maxOf(extraLayoutSpace[0], motionSpace.above)
                extraLayoutSpace[1] = maxOf(extraLayoutSpace[1], motionSpace.below)
            } else if (pending != null || anyMoving) {
                extraLayoutSpace[0] = maxOf(height, extraLayoutSpace[0])
                extraLayoutSpace[1] = maxOf(height, extraLayoutSpace[1])
            }
            // Have RecyclerView measure the next row once, using the actual columns and typeface.
            if (prewarmAhead && this@NativeLyricsView.isHardwareAccelerated && move?.seeking != true) {
                val ahead = (typography.timedMainTextPx(resources.displayMetrics) * 2.5f).roundToInt()
                extraLayoutSpace[1] = maxOf(extraLayoutSpace[1], minOf(ahead, height / 3))
            }
            frameWork?.let { it.maxExtraLayoutPixels = maxOf(it.maxExtraLayoutPixels, extraLayoutSpace.sum()) }
        }
    }
    private val ink = InkAdapter()
    private val glyphInk = LyricGlyphInk.Cache.forLyrics(resources.displayMetrics)
    private val clock = LyricPlaybackClock()
    private val captured = LongSparseArray<RowPosition>()
    private var frameWork: MutableFrameWorkCounters? = null
    private val verticalFade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val horizontalFade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private var blurRenderCache: BlurRenderCache? = null
    private var motionPaused = false
    private val animationsEnabled get() =
        !lightweightMode && ValueAnimator.areAnimatorsEnabled()
    private val snapMotion get() = !animate || motionPaused
    private val animateFrame = Runnable { framePosted = false; updateFrame() }
    private val invalidateGapFrame = Runnable { if (!motionPaused && gapDismissal != null) invalidate() }
    private val expireClickPreview = Runnable {
        if (!motionPaused && clickPreviewDeadline != 0L) {
            val current = if (playbackPositionReader != null) playbackSampleMs
                else clock.position(SystemClock.uptimeMillis(), Long.MIN_VALUE)
            confirmSeek(current, playing)
        }
    }

    /** Read the current media position while playing. A null result holds the displayed position. */
    var playbackPositionReader: (() -> Long?)? = null
    /** Local SDR brightness in [0, 1], in this view's coordinates. Zero keeps the original glow. */
    open fun backdropLuminanceAt(x: Float, y: Float): Float = 0f

    /** The host owns the HDR window. A ratio of one keeps the standard SDR drawing path. */
    var hdrHeadroom = 1f
        set(value) {
            val next = if (Build.VERSION.SDK_INT >= 33 && value.isFinite()) value.coerceIn(1f, MAX_HDR_HEADROOM) else 1f
            if (next == field) return
            val hadHdrInk = hdrInk != null
            field = next
            if (next == 1f) hdrInk = null
            else if (Build.VERSION.SDK_INT >= 33 && hdrInk == null) {
                hdrInk = try { LyricHdrInk() } catch (_: IllegalArgumentException) { null }
            }
            // A paused or prefetched row can still have a display list from the old color mode.
            invalidateInkRows(all = hadHdrInk != (hdrInk != null))
        }
    internal var hdrInk: LyricHdrInk? = null
        private set

    private fun invalidateInkRows(all: Boolean) {
        for (i in 0 until childCount) {
            val row = getChildAt(i) as? LyricInkView ?: continue
            if (all || row.glowInRange) row.invalidate()
        }
    }

    /** Advance only the singing mask, including readings. Motion follows the lyric clock. */
    var wordLeadMs = 0L
        set(value) {
            if (field == value) return
            field = value
            if (document?.timing == "Word") scheduleFrame()
        }
    /** Signed shift of lyric events relative to the media clock. Positive values delay lyrics. */
    var lyricOffsetMs = 0L
        set(value) {
            if (field == value) return
            field = value
            scheduleFrame()
        }
    private var playbackSampleMs = 0L

    private var document: LyricSong? = null
    private var preparedBreaks: LyricWordBreaks.Prepared? = null
    private var breakJob: Job? = null
    private var pendingBreakReflow = false
    private var displayLines = emptyList<LyricLine>()
    private var timeline: LyricTimeline? = null
    private var snapshot: LyricTimeline.Snapshot? = null
    private var rows = emptyList<Row>()
    private var scrollParameters = LyricSpring.seek
    private var showingGap: LyricTimeline.Interlude? = null
    private var gapSeekAnchor: Long? = null
    private var gapDismissal: GapDismissal? = null
    private var installedFocus = NO_ID
    private var installedFocusPosition = NO_POSITION
    private var overlapFocusFloor: Int? = null
    private var move: Move? = null
    private var anyMoving = false
    private var movingLayoutSpace: MotionLayoutSpace? = null
    private var framePosted = false
    private var resetTime = false
    private var clearClockDispatchForNextFrame = false
    private var resetFocus = false
    private var seekPreview: Long? = null
    var isScrubbing = false
        private set(value) {
            if (field == value) return
            field = value
            // The finger may release at exactly the same time while playback is paused.
            if (hdrInk != null) invalidateInkRows(all = false)
        }
    private var seekPresentationPlaying: Boolean? = null
    private val presentationPlaying get() = seekPresentationPlaying ?: playing
    private var seekConfirmationFloor: Long? = null
    private var clickPreviewDeadline = 0L
    private var pendingTap = false
    private var position = 0L
    private var hasClock = false
    private var playing = false
    private var allowBackwardCorrection = false
    private var lightweightMode = false
    private var animate = true
    private var intro = false
    private var snapInk = true
    private var touched = false
    private var browsing = false
    private var idleSince = Long.MIN_VALUE
    private var translation = true
    private var pronunciation = false
    private val translationFade = LyricMotion.Transition().apply { snap(1f) }
    private val readingFade = LyricMotion.Transition()
    private var changingAnnotations = false
    internal var translationOpacity = 1f
        private set
    internal var readingOpacity = 0f
        private set
    private var distanceBlurEnabled = true
    private var distanceBlurOffsetPx = 0
    private var lyricFontWeight = 0
    private var typefaceRevision = 0
    private var focusCenter: Float? = null
    private var topInsetPx: Int? = null
    private var typography = LyricTypography()
    private var requestedFocusCenter: Float? = null
    private var requestedTopInsetPx: Int? = null
    private var protectedPhrases: Set<String> = emptySet()
    private var requestedPhrases = protectedPhrases
    private var requestedTypography = typography
    private val refreshViewportLayout = Runnable {
        val focusChanged = focusCenter != requestedFocusCenter
        val topInsetChanged = topInsetPx != requestedTopInsetPx
        val typographyChanged = typography != requestedTypography || protectedPhrases != requestedPhrases
        if (!focusChanged && !topInsetChanged && !typographyChanged) return@Runnable
        val pronunciationRoleChanged = typography.pronunciationAsPrimary != requestedTypography.pronunciationAsPrimary
        val anchor = browsingAnchorForReflow(preferVisibleTop = pronunciationRoleChanged)
        focusCenter = requestedFocusCenter
        topInsetPx = requestedTopInsetPx
        typography = requestedTypography
        protectedPhrases = requestedPhrases
        if (focusChanged || topInsetChanged) updateViewport()
        if (document == null) return@Runnable
        alignAfterReflow(anchor)
        if (typographyChanged) {
            gapDismissal = null
            if (!stageReflow()) ink.notifyItemRangeChanged(0, rows.size, TypographyChange)
        }
        scheduleFrame()
    }
    private var bottomObstruction = 0f
    private val visibleBottom get() = (height - bottomObstruction).coerceAtLeast(0f)
    private var topFadeEnd = 0f
    private var horizontalFadeWidth = 0f
    private var viewportShaderWidth = -1
    private var viewportShaderHeight = -1
    private var generation = 0
    private var credits = ""
    private var attribution = ""

    /** The callback delegates a freshly previewed seek to the host. */
    var onSeek: ((Long) -> Unit)? = null
    var onLyricLongPress: ((Long) -> Boolean)? = null
    var onUserScroll: (() -> Unit)? = null

    val visibleLyricCount: Int
        get() = (0 until childCount).count { getChildAt(it).contentDescription?.isNotBlank() == true }

    internal fun resetFrameWorkCountersForTest() {
        frameWork = MutableFrameWorkCounters()
    }

    internal fun frameWorkCountersForTest(): FrameWorkCounters {
        val counters = frameWork ?: MutableFrameWorkCounters()
        return FrameWorkCounters(
            frames = counters.frames,
            rows = counters.rows,
            presentationCommits = counters.presentationCommits,
            presentationSkips = counters.presentationSkips,
            activeMediaInvalidations = counters.activeMediaInvalidations,
            focusLinearScans = counters.focusLinearScans,
            focusUpdates = counters.focusUpdates,
            blurEases = counters.blurEases,
            blurRadiusChanges = counters.blurRadiusChanges,
            fadeLayers = counters.fadeLayers,
            viewportShaderBuilds = counters.viewportShaderBuilds,
            rowBinds = counters.rowBinds,
            layoutPasses = counters.layoutPasses,
            maxExtraLayoutPixels = counters.maxExtraLayoutPixels,
        )
    }

    init {
        layoutManager = layout
        adapter = ink
        itemAnimator = null
        setHasFixedSize(true)
        overScrollMode = OVER_SCROLL_NEVER
        clipChildren = false
        clipToPadding = false
        isVerticalScrollBarEnabled = false
        addOnScrollListener(object : OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == SCROLL_STATE_DRAGGING) {
                    browsing = true
                    finishMoves()
                    isVerticalScrollBarEnabled = true
                    onUserScroll?.invoke()
                }
                updateIdle()
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                refreshScrollBar()
                scheduleFrame()
            }
        })
    }

    /** Installs a new track. Supply the current position to show the correct first frame. */
    fun setSong(value: LyricSong?, positionMs: Long? = null, playing: Boolean = false,
        allowBackwardCorrection: Boolean = false) =
        installSong(value?.let { prepareSong(it) }, positionMs, playing, allowBackwardCorrection)

    fun setPreparedSong(value: PreparedSong, positionMs: Long? = null, playing: Boolean = false,
        allowBackwardCorrection: Boolean = false) =
        installSong(value, positionMs, playing, allowBackwardCorrection)

    private fun installSong(value: PreparedSong?, positionMs: Long?, playing: Boolean,
        allowBackwardCorrection: Boolean): Unit = traced("LyricKt.install") {
        stopScroll()
        finishMoves()
        clock.reset()
        playbackSampleMs = 0L
        hasClock = false
        this.playing = false
        browsing = false
        scrollParameters = LyricSpring.seek
        clearSeekPreview()
        snapshot = null
        showingGap = null
        installedFocus = NO_ID
        installedFocusPosition = NO_POSITION
        position = 0L
        resetFocus = false
        resetTime = false
        clearClockDispatchForNextFrame = false
        snapInk = true
        intro = value != null && positionMs != null
        applyDocument(value)
        updateViewport()
        if (rows.isNotEmpty() && (positionMs == null || document?.timing == "None")) {
            layout.scrollToPositionWithOffset(0, 0)
        }
        if (value != null && positionMs != null) {
            syncPlayback(positionMs, playing, allowBackwardCorrection = allowBackwardCorrection)
            if (!motionPaused) updateFrame()
        }
    }

    /** Replaces annotations or timing for the same track, retaining a pending seek and browse position. */
    fun replaceSong(value: LyricSong) {
        val next = displayedSong(value)
        if (document != next) replacePreparedSong(prepareDisplayedSong(next))
    }

    fun replacePreparedSong(value: PreparedSong) {
        val previous = document
        if (previous == null) {
            setPreparedSong(value)
            return
        }
        val next = value.document
        if (previous == next) return
        val anchor = if (browsing) visibleAnchor() else null
        if (next.timing == "None") clearSeekPreview()
        applyDocument(value)
        snapshot = null
        resetTime = true
        snapInk = true
        updateViewport()
        updateFrame(keepBrowse = browsing)
        if (anchor != null) restoreAnchor(anchor, previous, next)
        else alignFocusAfterResize()
    }

    fun setFontWeight(value: Int) {
        if (lyricFontWeight == value) return
        lyricFontWeight = value
        rebindLayout(FontWeightChange)
    }

    /** Reflows existing rows after [LyricInkTheme.typeface] changes, keeping the current playback state. */
    fun refreshTypeface() {
        typefaceRevision++
        if (stageReflow()) return
        for (i in 0 until childCount) {
            (getChildAt(i) as? LyricInkView)?.refreshTypeface(typefaceRevision)
        }
        requestLayout()
        invalidate()
    }

    /** Enables distance blur and adds [offsetPx] to its radius on inactive rows. */
    fun setDistanceBlur(enabled: Boolean, offsetPx: Int) {
        if (distanceBlurEnabled == enabled && distanceBlurOffsetPx == offsetPx) return
        distanceBlurEnabled = enabled
        distanceBlurOffsetPx = offsetPx
        if (document != null) updateFrame(keepBrowse = true)
    }

    /** Keeps lyric timing and sweep while suppressing decorative motion and distance blur. */
    fun setLightweightMode(enabled: Boolean) {
        if (lightweightMode == enabled) return
        lightweightMode = enabled
        if (document != null) updateFrame(keepBrowse = true)
    }

    /** Holds the current presentation without polling. Explicit samples and layouts can still update it. */
    fun setMotionPaused(paused: Boolean) {
        if (motionPaused == paused) return
        motionPaused = paused
        for (i in 0 until childCount) {
            (getChildAt(i) as? LyricInkView)?.motionPaused = paused
        }
        if (paused) {
            removeCallbacks(animateFrame)
            removeCallbacks(invalidateGapFrame)
            removeCallbacks(expireClickPreview)
            framePosted = false
            stopScroll()
            finishMoves()
            gapDismissal = null
            updateFrame(keepBrowse = true)
        } else {
            if (pendingBreakReflow) {
                pendingBreakReflow = false
                rebindLayout(TypographyChange)
            }
            scheduleClickPreviewExpiry()
            scheduleFrame()
        }
    }

    /** Protect exact phrases that fit on one row. An empty collection clears this view's list. */
    fun setProtectedPhrases(phrases: Collection<String>) {
        val next = phrases.map { it.trim() }.filter { it.isNotEmpty() && '\n' !in it && '\r' !in it }.toSet()
        if (requestedPhrases == next) return
        requestedPhrases = next
        removeCallbacks(refreshViewportLayout)
        if (isComputingLayout) post(refreshViewportLayout) else refreshViewportLayout.run()
    }

    /** Reflows existing lyrics using host dimensions. Pass [LyricTypography] defaults to reset. */
    fun setTypography(value: LyricTypography) = setViewport(requestedFocusCenter, value, requestedTopInsetPx)

    /** Shows secondary text. For a promoted pronunciation, the toggle shows its original lyrics. */
    fun showAnnotations(translation: Boolean, pronunciation: Boolean) {
        val text = if (translation) 1f else 0f
        val reading = if (pronunciation) 1f else 0f
        if (translationFade.target == text && readingFade.target == reading) return
        val now = SystemClock.uptimeMillis()
        fun change(track: LyricMotion.Transition, target: Float) {
            if (target == 0f) track.set(0f, now, 140L)
            else track.set(1f, now, 280L, 40L)
        }
        change(translationFade, text)
        change(readingFade, reading)
        updateAnnotations(now)
        if (changingAnnotations) scheduleFrame()
    }

    private fun snapAnnotations() {
        translationFade.snap(translationFade.target)
        readingFade.snap(readingFade.target)
        translationOpacity = translationFade.target
        readingOpacity = readingFade.target
        changingAnnotations = false
    }

    private val canAnimateReflow get() = !snapMotion && !browsing && !touched && !isScrubbing &&
        isLaidOut && isAttachedToWindow && !isComputingLayout && isNotEmpty() && document?.timing != "None"

    private fun updateAnnotations(now: Long) {
        val canMove = canAnimateReflow && !resetFocus
        if (!canMove) snapAnnotations()
        translationOpacity = translationFade.sample(now)
        readingOpacity = readingFade.sample(now)
        changingAnnotations = translationFade.moving(now) || readingFade.moving(now)

        // Make space before showing new annotations. When hiding, leave the
        // measured text in place until it is transparent, then close the gap.
        val showText = translationFade.target > 0f || translationOpacity > 0f
        val showReading = readingFade.target > 0f || readingOpacity > 0f
        val reflow = showText != translation || showReading != pronunciation
        val anchor = if (reflow && !canMove && !isLayoutRequested) browsingAnchorForReflow() else null
        translation = showText
        pronunciation = showReading
        if (reflow && canMove && stageReflow(annotations = true)) return
        var changed = false
        for (i in 0 until childCount) {
            val view = getChildAt(i) as? LyricInkView ?: continue
            if (reflow && view.setAnnotations(translation, pronunciation)) changed = true
            else if (view.hasVisibleAnnotations) view.invalidate()
        }
        if (changed && !resetFocus && !isScrubbing && move?.seeking != true) alignAfterReflow(anchor)
    }

    // Retained rows resume the batch after reattachment. New bindings use
    // current settings, and applyDocument discards work for the previous song.
    private val pendingLayouts = ArrayList<LyricInkView>()

    private fun stageReflow(annotations: Boolean = false): Boolean {
        if (!canAnimateReflow || !annotations && childCount <= REFLOW_BATCH_SIZE) return false
        val queued = pendingLayouts.isNotEmpty()
        pendingLayouts.clear()
        val focus = focusAdapterPosition()
        for (i in 0 until childCount) {
            val view = getChildAt(i)
            if (view is LyricInkView) pendingLayouts.add(view)
            else if (view is LyricInterludeView) view.setTypography(typography)
        }
        pendingLayouts.sortByDescending { view ->
            val distance = abs(getChildAdapterPosition(view) - focus)
            if (isInViewport(view, bottom = visibleBottom)) distance else distance + childCount
        }
        if (!queued) reflowBatch(SystemClock.uptimeMillis())
        if (pendingLayouts.isNotEmpty()) scheduleFrame()
        return true
    }

    private fun reflowBatch(now: Long) {
        val animateRows = canAnimateReflow
        val start = System.nanoTime()
        val focusIndex = focusAdapterPosition()
        val focus = attachedRowAt(focusIndex) as? LyricInkView
        var growthAbove = 0
        var growthBelow = 0
        var changed = 0
        while (pendingLayouts.isNotEmpty()) {
            // Check elapsed time after actual text layout, guaranteeing one
            // row even for a very wide reading or a cold typeface.
            if (!snapMotion && (changed >= REFLOW_BATCH_SIZE ||
                    changed > 0 && System.nanoTime() - start >= REFLOW_BUDGET_NS)) break
            val row = if (changed == 0 && focus != null && pendingLayouts.remove(focus)) focus
                else pendingLayouts.removeAt(pendingLayouts.lastIndex)
            if (row.parent !== this) continue
            val position = getChildAdapterPosition(row)
            if (position !in rows.indices) continue
            ink.applyRowTypography(row, position)
            row.setAnnotations(translation, pronunciation, animateRows && isInViewport(row))
            if (!snapMotion && !row.prepareLayout(width - paddingLeft - paddingRight)) continue
            if (animateRows) {
                val growth = row.layoutHeight(now) - row.height
                if (growth > 0 && isInViewport(row)) {
                    val above = when {
                        position < focusIndex -> growth
                        position > focusIndex -> 0
                        else -> if (focusCenter == null) 0 else growth / 2
                    }
                    growthAbove += above
                    growthBelow += growth - above
                }
            }
            row.requestLayout()
            changed++
        }
        if (changed == 0 || !animateRows || resetFocus || move != null) return
        // RecyclerView would otherwise recycle the visible edge as soon as
        // the new text is measured, before the outgoing row has travelled out.
        val current = checkNotNull(captureLayout(now, scrollDelta = 0f))
        move = Move(LyricSpring.reflow, layoutSpace = MotionLayoutSpace(
            minOf(height, current.above + growthAbove), minOf(height, current.below + growthBelow)))
        alignFocusAfterResize()
    }

    private fun rebindLayout(payload: Any) {
        if (stageReflow()) return
        // A late font or word-break result can arrive between a manual
        // scroll request and layout. The attached rows still describe the
        // old viewport. Let RecyclerView apply its pending destination.
        if (!isLayoutRequested || (!browsing && !touched)) alignAfterReflow(browsingAnchorForReflow())
        ink.notifyItemRangeChanged(0, rows.size, payload)
    }

    private fun browsingAnchorForReflow(preferVisibleTop: Boolean = false): View? {
        if (!browsing && !touched && document?.timing != "None") return null
        var clipped: View? = null
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (getChildAdapterPosition(child) == NO_POSITION || !isInViewport(child)) continue
            // Swapping text roles can shrink a clipped row past the top of the viewport.
            if (!preferVisibleTop || child.y >= 0f) return child
            if (clipped == null) clipped = child
        }
        return clipped
    }

    private fun alignAfterReflow(anchor: View?) {
        if (anchor == null) alignFocusAfterResize()
        else layout.scrollToPositionWithOffset(getChildAdapterPosition(anchor), (anchor.y - paddingTop).roundToInt())
    }

    /**
     * Aligns the measured active lyric group center to a y coordinate in this view.
     * Pass null for the portrait anchor at 10% of the usable height.
     */
    fun setFocusCenter(centerPx: Float?) = setViewport(centerPx, requestedTypography)

    /** Commits one viewport so changes to the anchor and text metrics share one reflow. */
    fun setViewport(focusCenterPx: Float?, typography: LyricTypography) =
        setViewport(focusCenterPx, typography, topInsetPx = null)

    /**
     * Supplies a top inset for a host's top-aligned viewport.
     * A measured [focusCenterPx] takes precedence over [topInsetPx].
     */
    fun setViewport(
        focusCenterPx: Float?,
        typography: LyricTypography,
        topInsetPx: Int?,
    ) {
        val topInset = topInsetPx.takeIf { focusCenterPx == null }
        if (requestedFocusCenter == focusCenterPx && requestedTypography == typography &&
            requestedTopInsetPx == topInset) return
        requestedFocusCenter = focusCenterPx
        requestedTopInsetPx = topInset
        requestedTypography = typography
        removeCallbacks(refreshViewportLayout)
        if (isComputingLayout) post(refreshViewportLayout) else refreshViewportLayout.run()
    }

    /** Height in pixels covered by a host overlay at the bottom of this view. */
    fun setBottomObstruction(insetPx: Float) {
        val next = insetPx.coerceAtLeast(0f)
        if (bottomObstruction == next) return
        bottomObstruction = next
        updateViewport()
        invalidate()
        scheduleFrame()
    }

    /**
     * Pushes an authoritative player sample. During a seek preview, use [confirmSeek] to
     * publish the accepted position; regular samples cannot replace the pending preview.
     */
    fun syncPlayback(positionMs: Long, playing: Boolean, discontinuity: Boolean = false,
        allowBackwardCorrection: Boolean = true) {
        this.allowBackwardCorrection = allowBackwardCorrection
        receivePosition(positionMs, playing, discontinuity)
    }

    /** Previews an external seek or scrub without causing a click callback. */
    fun previewSeek(positionMs: Long) = previewSeek(positionMs, dragging = false)

    /** During a drag only the latest target of a display frame is rendered. */
    fun previewSeek(positionMs: Long, dragging: Boolean) {
        if (timeline == null || document?.timing == "None") return
        val target = positionMs.coerceAtLeast(0L)
        if (isScrubbing != dragging) {
            isScrubbing = dragging
            if (dragging) {
                clearClickPreviewTimer()
                gapDismissal = null
                // Cancel any queued cascade before the pointer takes over.
                finishMoves()
            }
            scheduleFrame()
        }
        if (seekPreview == target) return
        if (seekPreview == null) seekPresentationPlaying = playing
        clearClickPreviewTimer()
        seekPreview = target
        seekConfirmationFloor = null
        intro = false
        resetTime = true
        resetFocus = true
        browsing = false
        if (scrollState != SCROLL_STATE_IDLE) stopScroll()
        scheduleFrame()
    }

    /**
     * Confirms the host's latest seek, or cancels it by submitting the actual player position.
     * Supply the requested position when an older seek result can arrive after a newer preview.
     */
    fun confirmSeek(positionMs: Long, playing: Boolean, requestedPositionMs: Long? = null) {
        if (requestedPositionMs != null && seekPreview != requestedPositionMs) return
        val preview = seekPreview
        val earlyClickReceipt = preview != null && requestedPositionMs == preview && clickPreviewDeadline != 0L &&
            positionMs in ((preview - CLICK_CONFIRM_EARLY_MS).coerceAtLeast(0L) until preview)
        val keepsPreviewFocus = preview != null && requestedPositionMs == preview &&
            !resetTime && position == preview &&
            (earlyClickReceipt || positionMs == preview || confirmedPositionKeepsFocus(positionMs))
        // A matching receipt can arrive before the next vsync. Finish the
        // clock preview now, but still launch that tap exactly once.
        val launchTap = pendingTap && preview != null && requestedPositionMs == preview
        clearSeekPreview()
        pendingTap = launchTap
        if (keepsPreviewFocus) {
            // The visual timeline already shows the preview. Adopt the player's
            // authoritative time without rebuilding the visual seek, but hard-rebase the
            // clock so a paused/backward confirmation is not hidden by its continuity guard.
            val now = SystemClock.uptimeMillis()
            clock.sync(positionMs, playing, now, discontinuity = true, followOutput = allowBackwardCorrection)
            playbackSampleMs = positionMs
            this.playing = playing
            hasClock = true
            clearClockDispatchForNextFrame = true
            scheduleFrame()
        } else {
            receivePosition(positionMs, playing, discontinuity = true)
        }
        // Some decoders report the start of the enclosing audio frame. Keep the lyric
        // preview through that partial frame while the actual clock starts at the receipt.
        seekConfirmationFloor = if (earlyClickReceipt) preview else null
    }

    private fun confirmedPositionKeepsFocus(positionMs: Long): Boolean {
        val lineIndex = rows.getOrNull(installedFocusPosition)?.line ?: return false
        val line = timeline?.lines?.getOrNull(lineIndex) ?: return false
        return (positionMs - lyricOffsetMs) in line.originalBegin..line.originalEnd
    }

    private fun clearSeekPreview() {
        isScrubbing = false
        seekPreview = null
        seekPresentationPlaying = null
        seekConfirmationFloor = null
        clearClickPreviewTimer()
    }

    private fun clearClickPreviewTimer() {
        clickPreviewDeadline = 0L
        pendingTap = false
        removeCallbacks(expireClickPreview)
    }

    private fun scheduleClickPreviewExpiry() {
        if (!motionPaused && clickPreviewDeadline != 0L) {
            postDelayed(expireClickPreview, (clickPreviewDeadline - SystemClock.uptimeMillis()).coerceAtLeast(0L))
        }
    }

    private fun receivePosition(positionMs: Long, playing: Boolean, discontinuity: Boolean,
        now: Long = SystemClock.uptimeMillis(),
    ) {
        val first = !hasClock
        val confirmedBackward = if (playbackPositionReader != null && !motionPaused && playing) {
            clock.sync(positionMs, playing, now, discontinuity, allowBackwardCorrection, backwardReferenceMs = position)
        } else clock.sync(positionMs, playing, now, discontinuity, allowBackwardCorrection)
        playbackSampleMs = positionMs
        this.playing = playing
        hasClock = true
        if (seekPreview == null && (discontinuity || first || confirmedBackward)) {
            seekConfirmationFloor = null
            resetTime = true
            resetFocus = true
            browsing = false
            stopScroll()
        }
        if (motionPaused) updateFrame() else scheduleFrame()
    }

    // Direct UI-thread setSong callers get an immediate ICU layout. Do not retain a
    // detached view or install the result of an earlier song after replacement.
    private fun prepareMissingBreaks() {
        val song = document ?: return
        val initial = preparedBreaks
        if (initial?.range == song.lines.indices || !isAttachedToWindow || breakJob?.isActive == true) return
        breakJob = CoroutineScope(Dispatchers.Main).launch {
            val result = withContext(Dispatchers.Default) {
                LyricWordBreaks.prepare(song, seed = initial) { ensureActive() }
            }
            if (document !== song) return@launch
            preparedBreaks = result
            // Rows measured with the first batch already have the final model.
            // Completing distant rows must not restart the visible window.
            if (initial != null) {
                var needsLayout = false
                for (i in 0 until childCount) {
                    val view = getChildAt(i) as? LyricInkView ?: continue
                    val index = rows.getOrNull(getChildAdapterPosition(view))?.line ?: continue
                    if (index in initial.range) view.usePreparedBreaks(result, unchanged = true)
                    else needsLayout = true
                }
                if (!needsLayout) return@launch
            }
            // A parked player may already have a measured first frame. A late
            // model result should not wake it just to rebind invisible rows.
            if (motionPaused) pendingBreakReflow = true else rebindLayout(TypographyChange)
        }
    }

    private fun applyDocument(value: PreparedSong?) {
        generation++
        pendingLayouts.clear()
        if (changingAnnotations) {
            snapAnnotations()
            translation = translationOpacity > 0f
            pronunciation = readingOpacity > 0f
        }
        overlapFocusFloor = null
        breakJob?.cancel()
        document = value?.document
        pendingBreakReflow = false
        preparedBreaks = value?.breaks
        prepareMissingBreaks()
        displayLines = value?.document?.lines.orEmpty()
        timeline = value?.timeline?.newCursor()
        credits = value?.credits.orEmpty()
        attribution = value?.attribution.orEmpty()
        showingGap = null
        gapSeekAnchor = null
        gapDismissal = null
        replaceRows(value?.rows.orEmpty())
        ink.notifyDataSetChanged()
    }

    private fun setGap(gap: LyricTimeline.Interlude?, dismiss: Boolean, now: Long) {
        val old = showingGap
        if (old == gap) return
        gapDismissal = if (dismiss && old != null) {
            val view = findViewHolderForItemId(Row(gap = old).id)?.itemView as? LyricInterludeView
            if (view != null && isInViewport(view)) view.captureDismissal()?.let { dots ->
                GapDismissal(dots, view.top + view.translationY, view.bottom + view.translationY, now)
            } else null
        } else null
        val anchor = if (browsing) visibleAnchor() else null
        showingGap = gap
        replaceRows(ArrayList(rows).apply {
            if (old != null) removeAt(old.nextLineIndex)
            if (gap != null) add(gap.nextLineIndex, Row(gap = gap))
        })
        if (old != null) ink.notifyItemRemoved(old.nextLineIndex)
        if (gap != null) ink.notifyItemInserted(gap.nextLineIndex)
        for (nextLine in listOfNotNull(old?.nextLineIndex, gap?.nextLineIndex)) {
            if (nextLine > 0) ink.notifyItemChanged(adapterPosition(nextLine - 1), InterludeSpacingChange)
            ink.notifyItemChanged(adapterPosition(nextLine), InterludeSpacingChange)
        }
        if (anchor != null) layout.scrollToPositionWithOffset(adapterPosition(anchor.line), anchor.top - paddingTop)
    }

    private fun adapterPosition(line: Int): Int =
        if (showingGap?.let { line >= it.nextLineIndex } == true) line + 1 else line

    private fun replaceRows(value: List<Row>) {
        rows = value
        installedFocusPosition = if (installedFocus == NO_ID) NO_POSITION else {
            frameWork?.let { it.focusLinearScans++ }
            value.indexOfFirst { it.id == installedFocus }
        }
    }

    private fun visibleAnchor(): Anchor? {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val line = rows.getOrNull(getChildAdapterPosition(child))?.line ?: continue
            if (child.y + child.height > 0f) return Anchor(line, child.y.roundToInt())
        }
        return null
    }

    private fun restoreAnchor(anchor: Anchor, previous: LyricSong, value: LyricSong) {
        val oldLine = previous.lines.getOrNull(anchor.line) ?: return
        val match = value.lines.indexOfFirst {
            if (oldLine.key != null && it.key != null) it.key == oldLine.key
            else it.begin == oldLine.begin && it.main.text == oldLine.main.text
        }
        val target = if (match >= 0) match else anchor.line.coerceAtMost(value.lines.lastIndex)
        if (target >= 0) layout.scrollToPositionWithOffset(adapterPosition(target), anchor.top - paddingTop)
    }

    private fun scheduleFrame() {
        if (motionPaused || !isAttachedToWindow || framePosted) return
        framePosted = true
        postOnAnimation(animateFrame)
    }

    private fun updateFrame(keepBrowse: Boolean = false) {
        val tapPreview = resetTime && clickPreviewDeadline != 0L && seekPreview != null
        traced(if (tapPreview) "LyricKt.seek.previewFrame" else "LyricKt.frame") {
            updateFrameBody(keepBrowse)
        }
    }

    private fun updateFrameBody(keepBrowse: Boolean) {
        if (isComputingLayout) {
            scheduleFrame()
            return
        }
        frameWork?.let { it.frames++ }
        val enabled = animationsEnabled
        if (enabled != animate) {
            animate = enabled
            snapInk = true
            if (!animate) finishMoves()
        }
        val now = SystemClock.uptimeMillis()
        if (changingAnnotations) updateAnnotations(now)
        // A new seek can replace the entire window. Update its destination
        // first, then spend the next batch on the rows that are still attached.
        if (pendingLayouts.isNotEmpty() && (snapMotion || !isLayoutRequested && !resetFocus)) reflowBatch(now)
        val engine = timeline
        if (engine != null && document?.timing != "None" && (seekPreview != null || hasClock)) {
            val forceClockRebase = clearClockDispatchForNextFrame
            val mediaTime = seekPreview ?: run {
                val floor = seekConfirmationFloor
                val rebase = resetTime || forceClockRebase
                val reader = playbackPositionReader
                val sample = if (reader == null && !motionPaused) {
                    clock.position(now, if (rebase || floor != null) Long.MIN_VALUE else position)
                } else {
                    val live = !motionPaused && playing && !rebase
                    val read = if (live) reader?.invoke() ?: position else playbackSampleMs
                    when {
                        live && clock.confirmReaderBackward(read, position, now) -> {
                            receivePosition(read, playing, discontinuity = true, now = now)
                            read
                        }
                        rebase || floor != null -> read.coerceAtLeast(0L)
                        else -> maxOf(read, position)
                    }
                }
                seekConfirmationFloor?.let { floor ->
                    if (sample >= floor) seekConfirmationFloor = null
                    maxOf(sample, floor)
                } ?: sample
            }
            clearClockDispatchForNextFrame = false
            // Keep the monotonic guard and seek receipts in unmodified media time.
            position = mediaTime
            val time = (mediaTime - lyricOffsetMs).coerceAtLeast(0L)
            if (time != snapshot?.currentTime || resetTime) {
                val previous = snapshot
                val next = if (resetTime || previous != null && time < previous.currentTime) {
                    traced("LyricKt.seek.timeline") { engine.sync(time, forceSeek = resetTime) }
                } else engine.sync(time)
                val first = previous == null
                val rawGap = next.activeInterlude
                if (next.isTimeJumped || rawGap != previous?.activeInterlude) {
                    gapSeekAnchor = time.takeIf { rawGap != null && next.isTimeJumped }
                }
                val gap = rawGap?.takeIf { canShowInterludeDots(it, gapSeekAnchor) }
                val gapChanged = showingGap != gap

                snapshot = next
                if (next.isTimeJumped || next.isFocusOnInterlude || next.isEndOfSong ||
                    overlapFocusFloor?.let { next.scrollToIndex >= it } == true) {
                    overlapFocusFloor = null
                }
                setGap(gap, dismiss = !isScrubbing && !snapMotion && presentationPlaying && next.isTimeJumped && rawGap == null, now = now)
                if (!keepBrowse && (first || next.hasChanged || resetFocus || gapChanged)) {
                    updateFocus(engine, next, previous, now, first, gapChanged)
                }
                resetTime = false
                resetFocus = false
                pendingTap = false
                intro = false
            }
        }
        if (!keepBrowse && engine != null) {
            snapshot?.let { updateOverlapFocus(engine, it, now) }
        }

        val pending = move
        if (pending != null && isLayoutRequested) {
            if ((isScrubbing || clickPreviewDeadline != 0L) && seekPreview != null) return
            // onLayout assigns the new stagger before starting the exit and blur.
            // A viewport promotion must still update the singers above its anchor now.
            if (pending.stagger != Stagger.NONE && overlapFocusFloor == null) return
        }

        anyMoving = false
        var blurring = false
        var fading = false
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val holder = getChildViewHolder(child) as InkHolder
            val row = rows.getOrNull(getChildAdapterPosition(child)) ?: continue
            frameWork?.let { it.rows++ }
            val spring = holder.spring?.sample(now)
            if (spring == null || spring.settled) {
                if (spring != null) {
                    holder.spring = null
                    child.translationY = 0f
                }
            } else {
                child.translationY = spring.offset
                anyMoving = true
            }
            holder.layoutTop = child.top
            render(holder, row, snap = false, now = now)
            if (holder.blur.moving(now)) blurring = true
            if (document?.timing == "Line" && (child as? LyricInkView)?.focusMoving == true) fading = true
        }
        if (!anyMoving) movingLayoutSpace = null
        if (!isLayoutRequested) snapInk = false
        refreshScrollBar()
        val timed = engine != null && document?.timing != "None"
        // A periodic sample wakes the stopped tail. Keep reading until a low sample is confirmed or rejected.
        val following = snapshot?.isEndOfSong != true || playbackPositionReader != null && clock.awaitingBackwardSample
        if ((timed && playing && seekPreview == null && following) ||
            anyMoving || blurring || fading || changingAnnotations || pendingLayouts.isNotEmpty()) scheduleFrame()
    }

    private fun updateFocus(
        engine: LyricTimeline,
        next: LyricTimeline.Snapshot,
        previous: LyricTimeline.Snapshot?,
        now: Long,
        first: Boolean,
        gapChanged: Boolean,
        viewportTarget: Int? = null,
    ) {
        frameWork?.let { it.focusUpdates++ }
        if (engine.lines.isEmpty()) return
        val gap = showingGap
        // Keep one layout handoff when the dots yield to the next lyric group.
        val inGap = gap != null
        val floor = overlapFocusFloor
        // The timeline can still contain older voices after a viewport-driven move.
        val lyricFocus = viewportTarget ?: floor?.let { minimum ->
            next.highlightedLineIndices.firstOrNull { it >= minimum } ?: minimum
        } ?: next.scrollToIndex
        val resumingFollow = browsing && !resetFocus
        val canResume = resumingFollow && !inGap && !touched && scrollState == SCROLL_STATE_IDLE &&
            now - idleSince >= 500L && (next.enteredLineIndices.isNotEmpty() ||
                previous?.activeInterlude != null && next.activeInterlude == null)
        // The browsing window may contain neither lyric. Test the space at the
        // normal anchor before capturing or aligning to the final destination.
        val browsePromotion = next.latestHighlightedIndex?.takeIf { latest ->
            canResume && latest > lyricFocus &&
                ink.overlapExceedsViewport(lyricFocus, latest, next.expandedBackgroundLineIndices, now)
        }?.let { nextOverlapFocus(next, lyricFocus, it, now) }
        val line = (next.activeInterlude?.nextLineIndex
            ?.takeIf { next.isFocusOnInterlude && !inGap } ?: browsePromotion ?: lyricFocus)
            .coerceIn(0, engine.lines.lastIndex)
        val target = gap?.nextLineIndex ?: adapterPosition(line)
        val id = rows.getOrNull(target)?.id ?: return
        val focusChanged = id != installedFocus
        val cue = engine.lines[line]
        val seekingBrowseReturn = canResume && (browsePromotion != null || !visible(target))
        val spring = when {
            isScrubbing -> LyricSpring.scrub
            canResume -> LyricSpring.follow
            resetFocus && pendingTap -> LyricSpring.tap
            resetFocus || next.isTimeJumped || next.activeInterlude != null -> LyricSpring.seek
            next.isEndOfSong -> LyricSpring.ending
            else -> LyricSpring.position(cue.motionScale, cue.dampingScale)
        }
        // A harmony may need the new spring even when the anchor stays put.
        scrollParameters = spring
        if (resumingFollow && !canResume) return
        if (canResume) browsing = false
        val reanchorInterlude = inGap && resetFocus
        // Removing the old dots can move the focused lyric even after focus has left the gap.
        val sameFocus = !focusChanged && !first && !reanchorInterlude
        val unchanged = sameFocus && !gapChanged && !resumingFollow
        if (!resetFocus && (touched || unchanged)) return
        val targetView = if (first) null else attachedRowAt(target)
        if (unchanged && targetView != null && abs(targetView.top - focusTop(targetView)) <= 1f) return
        val previousLine = rows.getOrNull(installedFocusPosition)?.line ?: previous?.scrollToIndex
        val seeking = resetFocus || next.isTimeJumped || seekingBrowseReturn
        val useIntro = first && intro && !snapMotion && !touched
        val useMove = !snapMotion && (!first || useIntro)
        if (!inGap && (viewportTarget != null || browsePromotion != null || floor != null)) overlapFocusFloor = line
        installedFocus = id
        installedFocusPosition = target
        if (useMove && isScrubbing) {
            // The next pointer event can arrive before a single row has settled.
            // Limit travel to part of the viewport instead of accumulating every
            // displacement, and skip capturing and sorting the outgoing rows.
            val shift = if (targetView != null && height > 0) (targetView.y - focusTop(targetView)) / height
                else line.compareTo(previousLine ?: line).toFloat()
            move = Move(spring, fallbackOffset = shift.coerceIn(-SCRUB_TRAVEL, SCRUB_TRAVEL), seeking = true)
        } else if (useMove) {
            // A distant seek or offscreen browse return may replace the entire laid-out window.
            // Enter from the direction of travel when no old row can supply a measured displacement.
            val fallback = when {
                useIntro -> .8f
                seekingBrowseReturn -> browseReturnFallback(target)
                !next.isTimeJumped -> 0f
                previousLine == null -> 0f
                line > previousLine -> .65f
                line < previousLine -> -.65f
                else -> 0f
            }
            val layoutSpace = if (useIntro) null else {
                val origin = targetView ?: gap?.takeIf { inGap && gapChanged }?.let {
                    findViewHolderForItemId(it.nextLineIndex.toLong())?.itemView
                }
                val delta = origin?.let { it.top - focusTop(it) }
                if (gapChanged && !seeking) {
                    captureLayout(now, delta ?: 0f, interludeSlotPixels())
                } else captureLayout(now, delta)
            }
            val stagger = when {
                canResume -> Stagger.FOLLOW
                !first && resetFocus && pendingTap -> Stagger.TAP
                !seeking && !sameFocus -> Stagger.LINE
                else -> Stagger.NONE
            }
            move = Move(spring, stagger, fallback,
                seeking = seeking && !useIntro, layoutSpace = layoutSpace)
        } else finishMoves()
        if (!gapChanged && targetView != null && alignAttachedFocus(target, targetView, now)) return
        val offset = if (gapChanged && targetView != null) {
            (focusTop(targetView) - paddingTop).roundToInt()
        } else 0
        layout.scrollToPositionWithOffset(target, offset)
    }

    private fun laterHighlightedLine(current: LyricTimeline.Snapshot): Int? =
        current.latestHighlightedIndex?.takeIf { it > (overlapFocusFloor ?: current.scrollToIndex) }

    private fun updateOverlapFocus(engine: LyricTimeline, current: LyricTimeline.Snapshot, now: Long) {
        val latest = laterHighlightedLine(current) ?: return
        if (showingGap != null || current.isFocusOnInterlude || current.isEndOfSong ||
            browsing || touched || scrollState != SCROLL_STATE_IDLE) return
        val floor = overlapFocusFloor
        val viewportTarget = if (floor != null && floor !in current.highlightedLineIndices) {
            // A touch can defer the normal move to the earliest remaining highlight.
            null
        } else {
            val focus = floor ?: current.scrollToIndex
            // Measure from the installed anchor once its pending scroll or reflow is applied.
            if (focusAdapterPosition() != adapterPosition(focus) || isLayoutRequested || hasPendingAdapterUpdates()) return
            if (!outsideLyricViewport(adapterPosition(latest))) return
            nextOverlapFocus(current, focus, latest, now)
        }
        updateFocus(engine, current, previous = null, now, first = false, gapChanged = false, viewportTarget = viewportTarget)
    }

    private fun nextOverlapFocus(current: LyricTimeline.Snapshot, focus: Int, latest: Int, now: Long): Int {
        val playing = current.playingLineIndices
        val candidates = if (playing.any { it > focus && it <= latest }) playing else current.highlightedLineIndices
        // The timeline's sets are ordered by display index.
        return candidates.firstOrNull { candidate ->
            candidate > focus && candidate < latest &&
                !ink.overlapExceedsViewport(
                    candidate, latest, current.expandedBackgroundLineIndices, now, requireFullLatest = true,
                )
        } ?: latest
    }

    private fun outsideLyricViewport(position: Int): Boolean {
        val bottom = visibleBottom
        if (bottom <= 0f) return false
        val row = attachedRowAt(position)
        if (row != null) return row.isLaidOut && rowOutsideLyricViewport(row.top, row.bottom, bottom)
        val last = layout.getChildAt(layout.childCount - 1) ?: return false
        val lastPosition = getChildAdapterPosition(last)
        return lastPosition != NO_POSITION && position > lastPosition
    }

    private fun rowOutsideLyricViewport(top: Int, bottom: Int, viewportBottom: Float): Boolean =
        // A row taller than the viewport can only be partially visible.
        if (bottom - top > viewportBottom) bottom <= 0 || top >= viewportBottom
        else top < 0 || bottom > viewportBottom

    private fun interludeSlotPixels(): Float {
        val metrics = resources.displayMetrics
        val fontPx = typography.timedMainTextPx(metrics)
        val viewportHeight = rootView.height.takeIf { it > 0 } ?: metrics.heightPixels
        return interludeSlotHeight(fontPx, viewportHeight.toFloat())
    }

    private fun focusTop(view: View): Float = focusTop(view.height)

    /** Shared by the initial layout, reflow, seeks and overlap measurement. */
    protected open fun focusTop(rowHeight: Int): Float = focusCenter
        ?.let { it.coerceIn(0f, height.toFloat()) - rowHeight * .5f }
        ?: paddingTop.toFloat()

    private fun motionLayoutSpace(move: Move, viewportHeight: Int): MotionLayoutSpace? =
        move.layoutSpace ?: if (move.fallbackOffset != 0f || move.seeking) {
            // A newly attached view learns its viewport height during layout.
            motionLayoutSpace(move.fallbackOffset * viewportHeight)
        } else null

    private fun motionLayoutSpace(above: Float, below: Float = -above): MotionLayoutSpace {
        val overshoot = dp(12f)
        return MotionLayoutSpace(overshoot + ceil(above.coerceAtLeast(0f)).toInt(),
            overshoot + ceil(below.coerceAtLeast(0f)).toInt())
    }

    private fun alignAttachedFocus(target: Int, view: View, now: Long): Boolean {
        return traced("LyricKt.focus.scroll") {
            if (hasPendingAdapterUpdates() || isLayoutRequested) return false
            if (!isInViewport(view, bottom = visibleBottom)) return false
            // A cut or tap with a measured target can reuse the existing layout window.
            // Start the normal spring from the positions captured before scrolling.
            val delta = (view.top - focusTop(view)).roundToInt()
            if (delta != 0) {
                scrollBy(0, delta)
                if (layout.findViewByPosition(target) !== view || abs(view.top - focusTop(view)) > 1f) return false
            }
            move?.let { startMove(it, now) }
            return true
        }
    }

    private fun attachedRowAt(position: Int): View? {
        val row = rows.getOrNull(position) ?: return null
        // LayoutManager positions refer to the previous rows until it applies the adapter edit.
        return if (hasPendingAdapterUpdates()) findViewHolderForItemId(row.id)?.itemView
        else layout.findViewByPosition(position)
    }

    private fun visible(adapterPosition: Int): Boolean {
        val child = attachedRowAt(adapterPosition) ?: return false
        return isInViewport(child, bottom = visibleBottom)
    }

    private fun browseReturnFallback(target: Int): Float {
        var first = Int.MAX_VALUE
        var last = Int.MIN_VALUE
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (!isInViewport(child, bottom = visibleBottom)) continue
            val pos = getChildAdapterPosition(child)
            if (pos == NO_POSITION) continue
            if (pos < first) first = pos
            if (pos > last) last = pos
        }
        if (first == Int.MAX_VALUE) {
            for (i in 0 until childCount) {
                val pos = getChildAdapterPosition(getChildAt(i))
                if (pos == NO_POSITION) continue
                if (pos < first) first = pos
                if (pos > last) last = pos
            }
        }
        return when {
            first == Int.MAX_VALUE -> 0f
            target > last -> .65f
            target < first -> -.65f
            else -> 0f
        }
    }

    private fun focusAdapterPosition(): Int = installedFocusPosition

    private fun alignFocusAfterResize() {
        if (browsing || touched) return
        val target = focusAdapterPosition()
        if (target == NO_POSITION) return
        val measured = attachedRowAt(target)
        val offset = measured?.let { (focusTop(it) - paddingTop).roundToInt() } ?: 0
        layout.scrollToPositionWithOffset(target, offset)
    }

    private fun prepareInkResize() {
        if (!isLaidOut || isComputingLayout || snapMotion || touched || browsing || isScrubbing || move != null) return
        captureLayout(SystemClock.uptimeMillis())
        move = Move(scrollParameters, layoutSpace = movingLayoutSpace, resize = true)
    }

    private fun captureLayout(
        now: Long,
        scrollDelta: Float? = null,
        slotChange: Float = 0f,
    ): MotionLayoutSpace? {
        // A second request can arrive before RecyclerView consumes the pending scroll.
        // Keep the already captured trajectory and velocity in that case.
        val reuseCapture = move != null && captured.size() > 0
        if (reuseCapture && scrollDelta == null) return null
        if (!reuseCapture) captured.clear()
        var above = scrollDelta ?: 0f
        var below = -above
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val holder = getChildViewHolder(child) as InkHolder
            val oldTop = if (reuseCapture) captured[holder.itemId]?.top ?: child.y else {
                val current = holder.spring?.sample(now)
                val top = child.top + (current?.offset ?: child.translationY)
                captured.put(holder.itemId, RowPosition(top, current?.velocity ?: 0f))
                top
            }
            if (scrollDelta != null) {
                // Keep the old on-screen pose and the destination in the laid-out window.
                val displacement = oldTop - child.top + scrollDelta
                above = maxOf(above, displacement)
                below = maxOf(below, -displacement)
            }
        }
        return scrollDelta?.let { motionLayoutSpace(above + slotChange, below + slotChange) }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        traced("LyricKt.layout") {
            frameWork?.let { it.layoutPasses++ }
            super.onLayout(changed, l, t, r, b)
            finishRowLayout()
        }
    }

    private fun finishRowLayout() {
        val center = focusCenter
        if (center != null && !browsing && !touched && scrollState == SCROLL_STATE_IDLE) {
            val focused = attachedRowAt(focusAdapterPosition())
            if (focused != null) {
                // XBG can change the measured group height on subsequent layouts.
                val delta = focused.top - focusTop(focused)
                if (delta.roundToInt() != 0) scrollBy(0, delta.roundToInt())
            }
        }
        if (motionPaused) {
            // Newly attached rows need their final blur and ink before an offscreen capture.
            updateFrame()
            return
        }
        val now = SystemClock.uptimeMillis()
        val pending = move
        if (pending == null) {
            rebaseActiveSprings(now)
            // Reflow can push an overlap out of view even when the media time is unchanged.
            // Run the focus check after this layout so it can safely request another one.
            if (snapshot?.let { laterHighlightedLine(it) } != null) scheduleFrame()
            return
        }
        startMove(pending, now)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val row = rows.getOrNull(getChildAdapterPosition(child)) ?: continue
            render(getChildViewHolder(child) as InkHolder, row, snap = false, now = now)
        }
        scheduleFrame()
    }

    private fun startMove(pending: Move, now: Long) {
        traced("LyricKt.seek.springs") { startMoveBody(pending, now) }
    }

    private fun startMoveBody(pending: Move, now: Long) {
        move = null
        val reflow = pending.parameters === LyricSpring.reflow
        if (!reflow) scrollParameters = pending.parameters
        if (snapMotion || touched || browsing) {
            finishMoves()
            return
        }
        anyMoving = false
        movingLayoutSpace = motionLayoutSpace(pending, height)
        if (pending.seeking && pending.parameters === LyricSpring.scrub) {
            // A single trajectory keeps every row (including gaps and harmonies)
            // together and guarantees the new focus is already in view.
            val focus = attachedRowAt(focusAdapterPosition())
            val offset = if (focus == null) 0f else (height * pending.fallbackOffset).coerceIn(
                -focus.top.coerceAtLeast(0).toFloat(), (visibleBottom - focus.bottom).coerceAtLeast(0f))
            val spring = if (offset == 0f) null else LyricSpring(offset, 0f, now, LyricSpring.scrub)
            anyMoving = spring != null
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                val holder = getChildViewHolder(child) as InkHolder
                holder.layoutTop = child.top
                holder.staggerUntil = now
                holder.spring = spring
                child.translationY = offset
            }
            captured.clear()
            return
        }
        var delay = 0.0
        val focus = focusAdapterPosition()
        val rowInterval = pending.parameters.rowIntervalMs
        var baseDelay = rowInterval
        val staggerFocus = if (rows.getOrNull(focus)?.gap != null) focus - 1 else focus
        val directional = pending.stagger == Stagger.TAP || pending.stagger == Stagger.FOLLOW
        var firstVisible = Int.MAX_VALUE
        var lastVisible = Int.MIN_VALUE
        var firstTarget = Int.MAX_VALUE
        var lastTarget = Int.MIN_VALUE
        var focusShift: Float? = null
        val layoutShifts = FloatArray(childCount)
        var shiftCount = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val source = captured[getChildViewHolder(child).itemId]
            if (source != null) layoutShifts[shiftCount++] = source.top - child.top
            if (!directional || child is LyricInterludeView) continue
            val index = getChildAdapterPosition(child)
            if (index == NO_POSITION) continue
            if (index == focus && source != null) focusShift = source.top - child.top
            if (source != null && source.top + child.height > 0 && source.top < visibleBottom) {
                firstVisible = minOf(firstVisible, index)
                lastVisible = maxOf(lastVisible, index)
            }
            if (child.bottom > 0 && child.top < visibleBottom) {
                firstTarget = minOf(firstTarget, index)
                lastTarget = maxOf(lastTarget, index)
            }
        }
        // During a collapse, new rows enter just beyond the surviving edge
        // on their own side. A median offset would put them over existing ink.
        val upperShift = layoutShifts.firstOrNull() ?: 0f
        val lowerShift = layoutShifts.getOrNull(shiftCount - 1) ?: 0f
        val useEdgeShift = directional || reflow || pending.resize
        if (!useEdgeShift) layoutShifts.sort(0, shiftCount)
        val commonOffset = if (shiftCount == 0) height * pending.fallbackOffset
            else layoutShifts[(shiftCount - 1) / 2]
        val travel = focusShift ?: commonOffset
        val movesDown = travel < -.5f
        // An offscreen jump can replace the whole RecyclerView window.
        // Never count missing rows as additional delay.
        if (firstVisible > lastTarget || lastVisible < firstTarget) {
            firstVisible = minOf(firstTarget, staggerFocus)
            lastVisible = maxOf(lastTarget, staggerFocus)
        }
        val tapping = pending.stagger == Stagger.TAP
        val padding = if (tapping)
            dp((LyricMotion.karaokeRowTopPaddingDp + LyricMotion.karaokeRowBottomPaddingDp) * .5f) else 0
        val forwardTap = tapping && !movesDown
        val tapSpring = if (forwardTap) {
            val spacing = ((typography.lineSpacingDp ?: 20f) + typography.lineSpacingOffsetDp).coerceAtLeast(0f)
            // At long distances even a small rebound can catch the faster exit above it.
            if (travel * LyricSpring.MAX_TAP_REBOUND > dp(spacing) + padding) LyricSpring.follow else pending.parameters
        } else pending.parameters
        var tapDelay = 0
        var precedingShift = 0f
        var precedingBottom = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val holder = getChildViewHolder(child) as InkHolder
            val old = captured[holder.itemId]
            if (child is LyricInterludeView && (old == null || pending.seeking)) {
                snapInterludePosition(child, holder, now)
                continue
            }
            val index = getChildAdapterPosition(child)
            val offset = when {
                old != null -> old.top - child.top
                shiftCount == 0 || !useEdgeShift -> commonOffset
                index < focus -> upperShift
                else -> lowerShift
            }
            val parameters = if (forwardTap && index < staggerFocus) LyricSpring.forwardExit else tapSpring
            val stagger = when (pending.stagger) {
                Stagger.NONE -> 0
                Stagger.LINE -> delay.roundToInt()
                Stagger.FOLLOW -> {
                    if (firstVisible >= lastVisible) 0 else {
                        val row = index.coerceIn(firstVisible, lastVisible)
                        val rank = if (movesDown) lastVisible - row else row - firstVisible
                        (rank * minOf(40.0, 180.0 / (lastVisible - firstVisible))).roundToInt()
                    }
                }
                Stagger.TAP -> {
                    if (index <= staggerFocus) {
                        // A reverse tap starts at the destination. Forward taps
                        // move the old rows out of the way in advance of it.
                        val limit = if (index == staggerFocus) 80 else 70
                        tapDelay = if (movesDown) 0 else minOf(limit, (index - firstVisible).coerceAtLeast(0) * 14)
                    } else {
                        // A previous tap can leave some followers travelling
                        // down even when the new focus travels up.
                        val gap = child.top - precedingBottom + padding
                        val room = gap + minOf(0f, offset - precedingShift)
                        val peakSpeed = -precedingShift * LyricSpring.tapPeakPerMs
                        val step = if (peakSpeed > 0.0) (room / peakSpeed).toInt().coerceIn(0, 40) else 40
                        tapDelay = minOf(if (movesDown) 600 else 550, tapDelay + step)
                    }
                    precedingBottom = child.bottom
                    precedingShift = offset
                    tapDelay
                }
            }
            val previousTop = holder.layoutTop
            // A cached holder can reappear with motion from a former viewport.
            // Only a row captured for this move has a trajectory to inherit.
            val runningPrevious = holder.spring?.takeIf { old != null && previousTop != Int.MIN_VALUE }
            val spring: LyricSpringTrajectory = if (directional) {
                LyricSpring(offset, 0f, now + stagger, parameters)
            } else if (pending.resize && runningPrevious != null) {
                // Harmony expansion may remeasure during a queued tap. Keep
                // that row's original launch time and spring across the resize.
                if (previousTop == child.top) runningPrevious
                else runningPrevious.rebase((previousTop - child.top).toFloat(), now)
            } else if (reflow) {
                if (previousTop == child.top && runningPrevious != null) runningPrevious
                else LyricSpring(offset, 0f, now, parameters)
            } else if (stagger > 0 && runningPrevious != null) {
                DeferredLyricSpring(runningPrevious.runningAt(now), (previousTop - child.top).toFloat(),
                    now + stagger, parameters)
            } else {
                val sampledPrevious = runningPrevious?.sample(now)
                val initialOffset = sampledPrevious?.let {
                    it.offset + (previousTop - child.top).toFloat()
                } ?: offset
                val initialVelocity = sampledPrevious?.velocity ?: old?.velocity ?: 0f
                LyricSpring(initialOffset, initialVelocity, now + stagger, parameters)
            }
            if (!pending.resize || runningPrevious == null) holder.staggerUntil = now + stagger
            if (!reflow && !pending.resize) {
                holder.rowSpring = parameters
                if (directional && (child as? LyricInkView)?.freezeRowMotion(now) == true) {
                    holder.presentationBits = -1
                }
            }
            val initial = spring.sample(now)
            child.translationY = initial.offset
            holder.spring = if (initial.settled) null else spring
            if (holder.spring == null) child.translationY = 0f
            else anyMoving = true
            holder.layoutTop = child.top
            if (pending.stagger == Stagger.LINE && child !is LyricInterludeView && child.bottom >= 0) {
                // Cap the contribution of rows already above the focus. A tall
                // tablet must not make the new lead arrive several beats late.
                if (index < staggerFocus - 1) delay = minOf(delay + rowInterval * .2, rowInterval * .4)
                else {
                    delay += baseDelay
                    if (index >= staggerFocus) baseDelay /= 1.05
                }
            }
        }
        captured.clear()
    }

    private fun snapInterludePosition(view: View, holder: InkHolder, now: Long) {
        // AMLL keeps the dots in a separate box. A restarted performance has
        // a fresh vertical origin even when ordinary lyric groups spring in.
        holder.spring = null
        holder.layoutTop = view.top
        holder.staggerUntil = now
        view.translationY = 0f
    }

    /**
     * RecyclerView may lay out again for a second measured row, annotation growth, or
     * center alignment after a focus move. Preserve the already visible trajectory when
     * the parent moves that row, instead of restarting it from the new base position.
     */
    private fun rebaseActiveSprings(now: Long) {
        if (snapMotion || touched || browsing) return
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val holder = getChildViewHolder(child) as InkHolder
            if (holder.layoutTop == Int.MIN_VALUE) {
                holder.layoutTop = child.top
                continue
            }
            if (holder.layoutTop == child.top) continue
            val spring = holder.spring
            if (spring == null) {
                holder.layoutTop = child.top
                continue
            }
            val rebased = spring.rebase((holder.layoutTop - child.top).toFloat(), now)
            val current = rebased.sample(now)
            holder.spring = rebased.takeUnless { current.settled }
            child.translationY = if (current.settled) 0f else current.offset
            holder.layoutTop = child.top
        }
    }

    private fun finishMoves() {
        move = null
        anyMoving = false
        movingLayoutSpace = null
        captured.clear()
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            (getChildViewHolder(child) as InkHolder).apply {
                spring = null
                staggerUntil = 0L
            }
            child.translationY = 0f
        }
    }

    private fun updateIdle() {
        val idle = !touched && scrollState == SCROLL_STATE_IDLE
        idleSince = if (idle) SystemClock.uptimeMillis() else Long.MIN_VALUE
        refreshScrollBar()
        scheduleFrame()
    }

    private fun refreshScrollBar() {
        if (scrollState == SCROLL_STATE_IDLE) {
            val enabled = !motionPaused && browsing && document?.timing != "None" && !visible(focusAdapterPosition())
            if (enabled != isVerticalScrollBarEnabled) isVerticalScrollBarEnabled = enabled
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> touched = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touched = false
        }
        val handled = if (event.actionMasked == MotionEvent.ACTION_UP) {
            traced("LyricKt.touch.up") { super.dispatchTouchEvent(event) }
        } else super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !handled) touched = false
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL) updateIdle()
        return handled
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        prepareMissingBreaks()
        animate = animationsEnabled
        scheduleClickPreviewExpiry()
        scheduleFrame()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(animateFrame)
        removeCallbacks(invalidateGapFrame)
        removeCallbacks(expireClickPreview)
        framePosted = false
        touched = false
        gapDismissal = null
        finishMoves()
        breakJob?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val anchor = browsingAnchorForReflow()
        updateViewport()
        alignAfterReflow(anchor)
    }

    private fun updateViewport() {
        if (height <= 0 || width <= 0) return
        val timed = document?.timing != "None"
        val horizontal = timed && focusCenter != null
        val nextTopFadeEnd = if (horizontal) 0f else height * .1f
        val topPadding = topInsetPx?.coerceIn(0, height) ?: when {
            timed -> (focusCenter ?: nextTopFadeEnd).coerceIn(0f, height.toFloat()).roundToInt()
            applyViewportFade -> maxOf(dp(24f), ceil(nextTopFadeEnd).toInt())
            else -> dp(24f)
        }
        val bottomPadding = if (timed) (height - topPadding - 1).coerceAtLeast(0)
            else (height - visibleBottom).roundToInt() + dp(32f)
        var invalidate = false
        if (paddingTop != topPadding || paddingBottom != bottomPadding) {
            setPadding(0, topPadding, 0, bottomPadding)
            invalidate = true
        }
        val nextHorizontalFadeWidth = if (horizontal) width * .05f else 0f
        if (topFadeEnd != nextTopFadeEnd || horizontalFadeWidth != nextHorizontalFadeWidth) {
            topFadeEnd = nextTopFadeEnd
            horizontalFadeWidth = nextHorizontalFadeWidth
            invalidate = true
        }
        if (applyViewportFade && (viewportShaderWidth != width || viewportShaderHeight != height)) {
            viewportShaderWidth = width
            viewportShaderHeight = height
            frameWork?.let { it.viewportShaderBuilds++ }
            verticalFade.shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.BLACK), floatArrayOf(0f, .1f), Shader.TileMode.CLAMP)
            horizontalFade.shader = LinearGradient(0f, 0f, width.toFloat(), 0f,
                intArrayOf(Color.TRANSPARENT, Color.BLACK, Color.BLACK, Color.TRANSPARENT),
                floatArrayOf(0f, .05f, .95f, 1f), Shader.TileMode.CLAMP)
            invalidate = true
        }
        if (invalidate) invalidate()
    }

    internal fun prewarmBacking(row: LyricInkView) {
        if (warmNextBody && prewarmAhead && isHardwareAccelerated && row.prewarmBody(backingOnly = true)) {
            warmNextBody = false
        }
    }

    private fun outsideInkViewport(row: LyricInkView): Boolean {
        val outset = row.drawingOutsetPx
        return row.y >= height + outset || row.bottom > 0 && row.y + row.height <= -outset
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child is LyricInkView) {
            val warm = canvas.isHardwareAccelerated && prewarmAhead
            // Entry springs can leave a row with a visible destination entirely
            // outside the clip. Reinsert it before its first visible pixel.
            child.drawingDeferred = warm && outsideInkViewport(child)
            if (child.drawingDeferred) {
                if (warmNextBody) {
                    val prepared = child.prewarmBody()
                    // At most one new row per pass, never look past the nearest
                    // offscreen destination even if its ink is already warm.
                    warmNextBody = !prepared && child.top < height
                }
                return false
            }
        }
        return super.drawChild(canvas, child, drawingTime)
    }

    override fun dispatchDraw(canvas: Canvas) {
        traced("LyricKt.composite") {
            val bottom = visibleBottom
            if (bottom <= 0f) return@traced
            val clip = canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), bottom)
            dispatchDrawBody(canvas, bottom)
            canvas.restoreToCount(clip)
            warmNextBody = true
        }
    }

    private fun dispatchDrawBody(canvas: Canvas, bottom: Float) {
        if (verticalFade.shader == null || !fadeOverlapsVisibleContent()) {
            drawRowsAndDots(canvas)
            return
        }
        frameWork?.let { it.fadeLayers++ }
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), bottom, null)
        drawRowsAndDots(canvas)
        if (horizontalFadeWidth > 0f) {
            canvas.drawRect(0f, 0f, horizontalFadeWidth, bottom, horizontalFade)
            canvas.drawRect(width - horizontalFadeWidth, 0f, width.toFloat(), bottom, horizontalFade)
        } else {
            canvas.drawRect(0f, 0f, width.toFloat(), topFadeEnd, verticalFade)
        }
        canvas.restoreToCount(layer)
    }

    private fun drawRowsAndDots(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val dismissal = gapDismissal ?: return
        val opacity = if (presentationPlaying && !snapMotion) interludeDismissalAlpha(SystemClock.uptimeMillis() - dismissal.startedAt)
            else 0f
        if (opacity <= 0f) {
            gapDismissal = null
            return
        }
        dismissal.dots.draw(canvas, dismissal.top, opacity)
        postOnAnimation(invalidateGapFrame)
    }

    private fun fadeOverlapsVisibleContent(): Boolean {
        val clipBottom = visibleBottom
        val dismissal = gapDismissal
        if (dismissal != null && dismissal.bottom > 0f && dismissal.top < clipBottom &&
            (horizontalFadeWidth > 0f || dismissal.top < topFadeEnd)) return true
        if (childCount == 0) return false
        // The RecyclerView scrollbar is part of the masked layer while it is shown.
        if (isVerticalScrollBarEnabled) return true
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val outset = (child as? LyricInkView)?.drawingOutsetPx ?: 0
            val top = child.top + child.translationY - outset
            val bottom = child.bottom + child.translationY + outset
            if (bottom <= 0f || top >= clipBottom) continue
            if (horizontalFadeWidth == 0f) {
                if (top < topFadeEnd) return true
            } else if (child.left < horizontalFadeWidth || child.right > width - horizontalFadeWidth) {
                return true
            }
        }
        return false
    }

    private fun render(holder: InkHolder, row: Row, snap: Boolean, now: Long, positioned: Boolean = true) {
        val lyricTime = snapshot?.currentTime ?: 0L
        val dots = holder.itemView as? LyricInterludeView
        if (dots != null) {
            val gap = checkNotNull(row.gap)
            val nextLineDuet = displayLines.getOrNull(gap.nextLineIndex)?.duetRightAligned == true
            dots.present(gap, lyricTime, snapMotion, nextLineDuet, seekAnchorMs = gapSeekAnchor)
            return
        }
        val view = holder.itemView as LyricInkView
        val current = snapshot
        val line = row.line
        val floor = overlapFocusFloor
        // Intervening lines can finish their sweep behind the focus until they stop playing.
        val activeLine = line?.takeIf {
            floor == null || it >= floor ||
                (current != null && it > current.scrollToIndex && it in current.playingLineIndices)
        }
        val emphasized = activeLine != null && current != null && activeLine in current.highlightedLineIndices
        val seeking = seekPreview != null || current?.isTimeJumped == true
        val tail = activeLine != null && current != null && activeLine in current.sweepTailLineIndices &&
            !seeking && presentationPlaying && document?.timing == "Word"
        val background = activeLine != null && current != null && activeLine in current.expandedBackgroundLineIndices
        val foregroundActive = emphasized || tail
        val latest = current?.latestHighlightedIndex
        val inActiveRange = line != null && current != null && latest != null &&
            line >= (floor ?: current.scrollToIndex) && line < latest
        val previewFocus = positioned && foregroundActive && row.id == installedFocus &&
            (clickPreviewDeadline != 0L || holder.rowSpring === LyricSpring.tap)
        if (previewFocus) {
            // A clicked line is the selected target, so show it sharp before
            // starting its ink. Releasing its old distance blur on a timer would
            // allocate a blurred, expanded layer as soon as its glow starts.
            updateBlur(holder, row, current, visuallyActive = true, inViewport = true, now = now, snap = true)
        }
        val reduced = !animate
        val mediaActive = foregroundActive || background
        val sweepTime = if (document?.timing == "Word") {
            // Clamp after applying the lead so a positive lyric offset keeps the full pre-roll.
            (position - lyricOffsetMs + wordLeadMs).coerceAtLeast(0L)
        } else lyricTime
        // A seek can make the player briefly report buffering. Keep the visual play
        // intent from the click so unrelated rows do not retarget their scale in both
        // directions while the media cursor is intentionally held at the preview.
        val presentationPlaying = this.presentationPlaying
        view.reduceMotion = reduced
        view.motionPaused = motionPaused
        // A prefetch can bind before the row delays are known. Singers above
        // a newly promoted focus must still start retiring on this frame.
        val deferMotion = move?.stagger?.let { it != Stagger.NONE && (!positioned || activeLine != null) } == true
        val presentationBits = (if (emphasized) PRESENTATION_EMPHASIZED else 0) or
            (if (tail) PRESENTATION_TAIL else 0) or
            (if (background) PRESENTATION_BACKGROUND else 0) or
            (if (reduced) PRESENTATION_REDUCED_MOTION else 0) or
            (if (presentationPlaying) PRESENTATION_PLAYING else 0) or
            (if (deferMotion) PRESENTATION_DEFER_MOTION else 0) or
            (if (inActiveRange) PRESENTATION_ACTIVE_RANGE else 0) or
            (if (motionPaused) PRESENTATION_MOTION_PAUSED else 0) or
            (if (isScrubbing) PRESENTATION_SCRUBBING else 0)
        val presentationChanged = holder.presentationBits != presentationBits
        if (snap || presentationChanged) {
            frameWork?.let { it.presentationCommits++ }
            holder.presentationBits = presentationBits
            view.setLinePresentation(emphasized, snap || snapMotion || isScrubbing, now,
                mainTail = tail, backgroundExpanded = background,
                animationDelayMs = (holder.staggerUntil - now).coerceAtLeast(0L),
                deferMotion = deferMotion,
                rowSpring = holder.rowSpring ?: scrollParameters,
                playing = presentationPlaying,
                inActiveRange = inActiveRange, seeking = seeking)
        } else {
            if (seeking) view.stopRetiringSweeps(now)
            frameWork?.let { it.presentationSkips++ }
        }
        holder.rowSpring = null
        // Capture the last displayed cursor before giving a retiring row a
        // new timestamp. Only a natural exit may finish its own remaining ink.
        // A seek keeps the old mask at its last displayed position.
        val timeChanged = view.setTime(lyricTime, sweepTime, seeking)
        if (mediaActive && timeChanged) {
            frameWork?.let { it.activeMediaInvalidations++ }
            view.invalidate()
        }
        // The viewport clips drawing. Crossing its edge must not change a row's opacity
        // or leave it invisible until another presentation event makes it redraw.
        view.wrapperOpacity = if (line != null && document?.timing == "Line")
            .2f + (.85f - .2f) * view.currentAlpha(now) else 1f
        if (positioned && !previewFocus) {
            // Match AMLL's layout instructions. A spring crossing a viewport edge
            // does not change where the row is going or restart its blur transition.
            val inViewport = isInViewport(view, ignoreTranslation = true, bottom = visibleBottom)
            val creditsAtEnd = line == null && current?.isEndOfSong == true
            updateBlur(holder, row, current, foregroundActive || inActiveRange || creditsAtEnd, inViewport, now)
            // A RenderNode translation alone need not re-record its parent. Add
            // the previously omitted child before any of its ink becomes visible.
            if (view.drawingDeferred && (!prewarmAhead || !outsideInkViewport(view))) {
                view.drawingDeferred = false
                invalidate()
            }
        }
    }

    private fun updateBlur(
        holder: InkHolder,
        row: Row,
        current: LyricTimeline.Snapshot?,
        visuallyActive: Boolean,
        inViewport: Boolean,
        now: Long,
        snap: Boolean = false,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        // AMLL measures the footer's distance from the focus as the row after the last lyric.
        val line = row.line ?: displayLines.size
        val focus = current?.let { overlapFocusFloor ?: it.scrollToIndex }
        val density = resources.displayMetrics.density
        val target = when {
            isScrubbing || lightweightMode || !distanceBlurEnabled || focus == null || browsing || !inViewport || visuallyActive -> 0f
            else -> {
                val latest = current.latestHighlightedIndex ?: focus
                (amllBlurLevel(line, focus, latest) + distanceBlurOffsetPx / density).coerceAtLeast(0f)
            }
        }
        val blur = holder.blur
        if (blur.settledAt(target)) return
        val view = holder.itemView as LyricInkView
        val immediate = snap || snapMotion || isScrubbing
        if (!immediate && target != blur.target) {
            val softening = target > blur.sample(now)
            val start = when {
                softening -> view.blurNotBefore
                visuallyActive && !browsing && !touched && seekPreview == null -> holder.staggerUntil
                else -> now
            }
            val duration = if (softening) AmllWordMotion.BLUR_TRANSITION_MS
                else minOf(AmllWordMotion.BLUR_TRANSITION_MS, (3.2 * scrollParameters.responseMs).roundToLong())
            blur.set(target, now, duration, (start - now).coerceAtLeast(0L))
        }
        val amount = if (immediate || !blur.moving(now)) {
            blur.snap(target)
            target
        } else {
            if (now > blur.start) frameWork?.let { it.blurEases++ }
            blur.sample(now)
        }
        val radius = (amount * density * 10).roundToInt()
        if (holder.blurRadius != radius) {
            frameWork?.let { it.blurRadiusChanges++ }
            holder.blurRadius = radius
            val cache = blurRenderCache ?: BlurRenderCache().also { blurRenderCache = it }
            cache.apply(view, radius)
        }
    }

    private fun amllBlurLevel(
        line: Int,
        focus: Int,
        latest: Int,
    ): Float {
        val distance = if (line < focus) {
            focus - line + 1
        } else {
            abs(line - latest)
        }
        var level = 1f + distance
        if (width / resources.displayMetrics.density <= 1024f) level *= .8f
        return level.coerceAtMost(AMLL_MAX_BLUR)
    }

    private fun isInViewport(view: View, ignoreTranslation: Boolean = false, bottom: Float = height.toFloat()): Boolean {
        if (bottom <= 0f) return false
        if (!view.isLaidOut) return true
        val translation = if (ignoreTranslation) 0f else view.translationY
        val top = view.top + translation
        return view.bottom + translation > 0f && top < bottom
    }

    private fun dp(value: Float) = (value * resources.displayMetrics.density).roundToInt()

    @RequiresApi(31)
    private class BlurRenderCache {
        // Keys are tenths of physical pixels, so a cache never crosses display densities.
        private val effects = HashMap<Int, RenderEffect>()
        fun apply(view: LyricInkView, tenths: Int) {
            val radius = tenths / 10f
            val effect = if (tenths == 0) null else effects.getOrPut(tenths) {
                traced("LyricKt.blurEffectCreate") {
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
                }
            }
            view.setRowBlur(effect, radius)
        }
    }

    private object FontWeightChange
    private object TypographyChange
    private object InterludeSpacingChange

    private inner class InkAdapter : Adapter<InkHolder>() {
        init { setHasStableIds(true) }
        override fun getItemCount() = rows.size
        override fun getItemId(position: Int) = rows[position].id
        override fun getItemViewType(position: Int) = if (rows[position].gap == null) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): InkHolder {
            val view = if (viewType == 1) LyricInterludeView(parent.context) else LyricInkView(parent.context, theme, glyphInk).apply {
                onContentLayoutChanged = ::prepareInkResize
            }
            view.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            return InkHolder(view)
        }

        override fun onBindViewHolder(holder: InkHolder, position: Int, payloads: MutableList<Any>) {
            when {
                payloads.isEmpty() -> onBindViewHolder(holder, position)
                payloads.all { it === TypographyChange || it === InterludeSpacingChange } -> {
                    applyRowTypography(holder.itemView, position)
                }
                payloads.all { it === FontWeightChange || it === TypographyChange || it === InterludeSpacingChange } -> {
                    bind(holder, position, keepMotion = true)
                }
                else -> onBindViewHolder(holder, position)
            }
        }

        override fun onViewAttachedToWindow(holder: InkHolder) {
            super.onViewAttachedToWindow(holder)
            // A cached holder can return to the screen without being bound again.
            val position = holder.bindingAdapterPosition
            if (position in rows.indices) applyRowTypography(holder.itemView, position)
            (holder.itemView as? LyricInkView)?.setAnnotations(translation, pronunciation)
        }

        override fun onBindViewHolder(holder: InkHolder, position: Int) = bind(holder, position, keepMotion = false)

        fun overlapExceedsViewport(
            focus: Int, latest: Int, expanded: Set<Int>, now: Long, requireFullLatest: Boolean = false,
        ): Boolean {
            val viewportBottom = visibleBottom
            val rowWidth = width - paddingLeft - paddingRight
            if (viewportBottom <= 0f || rowWidth <= 0) return false
            val timing = document?.timing ?: return false
            val widthSpec = MeasureSpec.makeMeasureSpec(rowWidth, MeasureSpec.EXACTLY)
            val heightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            val reuseLayout = !hasPendingAdapterUpdates() && !isLayoutRequested
            val probe by lazy(LazyThreadSafetyMode.NONE) {
                LyricInkView(context, theme, glyphInk).apply {
                    layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                }
            }
            var nextTop = paddingTop
            // Overlap focus checks run without an interlude row. Measure only as far as the
            // viewport allows, using a detached row for unknown or changing heights.
            for (index in focus..latest) {
                if (index != focus && nextTop >= viewportBottom) return true
                val attached = if (reuseLayout && timeline?.lines?.getOrNull(index)?.hasBackground == false) {
                    attachedRowAt(index)
                } else null
                val row = attached?.takeIf { it.isLaidOut && !it.isLayoutRequested && it.width == rowWidth }
                    ?: probe.apply {
                        applyRowTypography(this, index)
                        bindLyric(this, index, timing)
                        setLinePresentation(emphasized = false, snap = true, now = now, backgroundExpanded = index in expanded)
                        measure(widthSpec, heightSpec)
                    }
                val margins = row.layoutParams as LayoutParams
                val top = if (index == focus && focusCenter != null) {
                    nextTop - (nextTop - focusTop(row.measuredHeight)).roundToInt()
                } else nextTop + margins.topMargin
                val bottom = top + row.measuredHeight
                if (index == latest) {
                    return (requireFullLatest && row.measuredHeight > viewportBottom) ||
                        rowOutsideLyricViewport(top, bottom, viewportBottom)
                }
                nextTop = bottom + margins.bottomMargin
            }
            return false
        }

        fun applyRowTypography(view: View, position: Int) {
            when (view) {
                is LyricInkView -> {
                    view.usePreparedBreaks(preparedBreaks)
                    view.protectedPhrases = protectedPhrases
                    view.setTypography(typography)
                    view.updateFontWeight(lyricFontWeight)
                    view.refreshTypeface(typefaceRevision)
                    updateSpacing(view, position, document?.timing ?: "None")
                }
                is LyricInterludeView -> view.setTypography(typography)
            }
        }

        private fun updateSpacing(view: View, position: Int, timing: String) {
            val params = view.layoutParams as LayoutParams
            val afterInterlude = rows.getOrNull(position - 1)?.gap != null
            val beforeInterlude = rows.getOrNull(position + 1)?.gap != null
            // The Android row already draws some of the reference .4em on each side.
            val gapPadding = if (beforeInterlude || afterInterlude) {
                (typography.timedMainTextPx(resources.displayMetrics) * .4f).roundToInt()
            } else 0
            val topMargin = when {
                afterInterlude -> gapPadding - dp(LyricMotion.karaokeRowTopPaddingDp)
                timing == "None" && position > 0 -> {
                    val line = rows[position].line
                    if (line == null || displayLines[line].sectionBreakBefore) dp(18f) else 0
                }
                else -> 0
            }
            val bottomMargin = when {
                position == itemCount - 1 -> 0
                beforeInterlude -> gapPadding - dp(LyricMotion.karaokeRowBottomPaddingDp)
                else -> {
                    val spacing = typography.lineSpacingDp ?: if (timing == "None") 14f else 20f
                    dp((spacing + typography.lineSpacingOffsetDp).coerceAtLeast(0f))
                }
            }
            if (params.topMargin != topMargin || params.bottomMargin != bottomMargin) {
                params.topMargin = topMargin
                params.bottomMargin = bottomMargin
                view.layoutParams = params
            }
        }

        private fun bindLyric(view: LyricInkView, index: Int?, timing: String): LyricLine? {
            val line = index?.let(displayLines::getOrNull)
            val cue = index?.let { timeline?.lines?.getOrNull(it) }
            view.bind(line, timing, if (index == null) credits else "", if (index == null) attribution else "", false,
                translation, pronunciation, lyricFontWeight,
                backgroundAbove = cue?.backgroundAbove == true, motionScale = cue?.motionScale ?: 1.0)
            return line
        }

        private fun bind(
            holder: InkHolder,
            position: Int,
            keepMotion: Boolean,
        ): Unit = traced("LyricKt.rowBind") {
            frameWork?.let { it.rowBinds++ }
            val row = rows[position]
            val time = SystemClock.uptimeMillis()
            val view = holder.itemView
            applyRowTypography(view, position)
            if (!keepMotion || holder.boundId != row.id) {
                holder.boundId = row.id
                holder.spring = null
                holder.layoutTop = Int.MIN_VALUE
                holder.staggerUntil = 0L
                holder.rowSpring = null
                holder.blur.snap(0f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && holder.blurRadius > 0 && view is LyricInkView) {
                    view.setRowBlur(null, 0f)
                }
                holder.blurRadius = 0
                view.translationY = 0f
            }
            if (view is LyricInkView) {
                val timed = document?.timing ?: "None"
                val line = bindLyric(view, row.line, timed)
                val serial = generation
                if (line != null && timed != "None") {
                    fun mediaTime() = (line.begin + lyricOffsetMs).coerceAtLeast(0L)
                    view.setOnClickListener {
                        val callback = onSeek
                        if (callback != null && !isScrubbing && generation == serial && view.rowActivationAllowed) {
                            traced("LyricKt.seek.tap") {
                                val target = mediaTime()
                                previewSeek(target)
                                pendingTap = true
                                clickPreviewDeadline = SystemClock.uptimeMillis() + CLICK_CONFIRM_TIMEOUT_MS
                                removeCallbacks(expireClickPreview)
                                scheduleClickPreviewExpiry()
                                callback(target)
                            }
                        }
                    }
                    view.setOnLongClickListener(if (onLyricLongPress == null) null else OnLongClickListener {
                        !isScrubbing && generation == serial && view.rowActivationAllowed && onLyricLongPress?.invoke(mediaTime()) == true
                    })
                    view.isClickable = true
                } else {
                    view.setOnClickListener(null)
                    view.setOnLongClickListener(null)
                    view.isClickable = false
                }
            }
            // LyricInkView.bind resets its presentation springs and backing visibility.
            holder.presentationBits = -1
            // Binding may happen for an offscreen prefetch or before a row is measured.
            // Only positioned children can enter the distance-blur transition.
            render(holder, row, snap = snapInk || snapMotion, now = time, positioned = false)
        }
    }
}
