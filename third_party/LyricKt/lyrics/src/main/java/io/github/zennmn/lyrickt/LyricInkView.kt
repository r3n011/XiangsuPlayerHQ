package io.github.zennmn.lyrickt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.text.LineBreaker
import android.icu.text.BreakIterator
import android.os.Build
import android.os.SystemClock
import android.os.Trace
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.annotation.RequiresApi
import java.text.Bidi
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Draws a lyric group with a sweep for each timed text layer of each voice. */
internal class LyricInkView(
    context: Context,
    private val theme: LyricInkTheme = DefaultLyricInkTheme,
    private val glyphInk: LyricGlyphInk.Cache =
        LyricGlyphInk.Cache.forLyrics(context.resources.displayMetrics),
) : View(context) {
    private class Emphasis(val timing: AmllWordMotion.EmphasisTiming, val count: Int)

    private class WordRetirement(
        val mediaTime: Long, private val sweepTime: Long, val startedAt: Long, private val remaining: Long,
        val anticipate: Boolean,
    ) {
        // Finish short tails at normal speed. Bound longer corrections to a
        // brief window, starting with the same velocity as the media clock.
        private val sweepDuration = minOf(remaining, (remaining / 3).coerceIn(120L, 280L))
        private var stopAt = sweepDuration

        fun sweepAt(now: Long): Long {
            if (remaining == 0L) return sweepTime
            val elapsed = (now - startedAt).coerceIn(0L, stopAt)
            val t = elapsed.toDouble() / sweepDuration
            return sweepTime + elapsed + ((remaining - sweepDuration) * t * t).roundToLong()
        }

        fun holdMs(now: Long): Long = (stopAt - (now - startedAt)).coerceAtLeast(0L)

        fun stopSweep(now: Long) {
            stopAt = (now - startedAt).coerceIn(0L, stopAt)
        }
    }

    private class Glyph(
        val x: Float, val width: Float,
        val emphasis: Emphasis?, val index: Int,
        val animated: Boolean,
        var liftStart: Double,
        var liftDuration: Double,
        val ink: LyricGlyphInk,
    )
    private class Band(val top: Float, val bottom: Float, val baseline: Float) {
        val glyphs = ArrayList<Glyph>()
        var inkBounds = InkBounds(0f, 0f)
        var sweep: LyricSweepBand? = null
    }
    private data class InkBounds(val left: Float, val width: Float)

    private class Block(
        val text: String, val paint: TextPaint, val layout: StaticLayout, val x: Float, val y: Float,
        val scaleX: Float = 1f, rightAligned: Boolean? = null,
    ) {
        val bands = ArrayList<Band>()
        var backing = false
        var translation = false
        var pronunciation = false
        var writerCredit = false
        var attribution = false
        // Non-lyric blocks keep their center; lyrics pin the aligned bottom corner.
        val pivotX = x + when (rightAligned) {
            true -> layout.width * scaleX
            false -> 0f
            null -> layout.width * scaleX / 2f
        }
        val pivotY = y + if (rightAligned == null) layout.height / 2f else layout.height.toFloat()
        var reflowX = 0f
        var reflowY = 0f
        var entering = false
    }

    private class TimedCell(
        val main: Block, val ruby: Block? = null, val columnLeft: Float = 0f, columnWidth: Float = 0f,
    ) {
        val mainBounds = main.bands.map { it.inkBounds }
        val sharesColumn = columnWidth > 0f && main.bands.size == 1 && ruby?.bands?.size == 1
        val width = if (sharesColumn) columnWidth else mainBounds.sumOf { it.width.toDouble() }.toFloat() * main.scaleX
        var distance = 0f
    }

    private data class VoicePresentation(
        val text: String,
        val tokens: List<LyricToken>,
        val annotation: String,
        val timed: Boolean,
        val paired: Boolean,
        val promoted: Boolean,
    )

    private class SpanColumn(
        val token: LyricToken, val main: StaticLayout, val reading: StaticLayout?, val ruby: StaticLayout?,
        val width: Float, val gap: Float, val scale: Float, val offset: Int,
        val sourceWordEnd: Int, val sourceEnd: Int, val tokenIndex: Int,
        val grouped: Boolean, val total: Int, val mainSource: String, val rubySource: String,
    ) {
        val bodyWidth get() = maxOf(main.width, ruby?.width ?: 0).toFloat()
    }

    private class ScalarSpring(initial: Float) {
        private data class Target(val value: Float, val at: Long, val parameters: LyricSpring.Parameters, val units: Float)

        private var value = initial
        private var targetValue = initial
        private var velocity = 0f
        private var spring: LyricSpring? = null
        private var pending: Target? = null
        private var units = 1f

        fun current(now: Long): Float {
            pending?.takeIf { now >= it.at }?.let {
                advance(it.at)
                start(it)
                pending = null
            }
            return advance(now)
        }

        private fun advance(now: Long): Float {
            val motion = spring ?: return value
            val sample = motion.sample(now)
            value = targetValue + sample.offset / units
            velocity = sample.velocity / units
            if (sample.settled) {
                value = targetValue
                velocity = 0f
                spring = null
            }
            return value
        }

        fun set(target: Float) {
            value = target
            targetValue = target
            velocity = 0f
            spring = null
            pending = null
        }

        fun retarget(
            target: Float,
            now: Long,
            delayMs: Long,
            parameters: LyricSpring.Parameters,
            units: Float = 1f,
        ) {
            current(now)
            if (target == pending?.value) return
            pending = null
            if (target == targetValue) return
            val next = Target(target, now + delayMs.coerceAtLeast(0L), parameters, units)
            if (delayMs > 0L) pending = next else start(next)
        }

        private fun start(target: Target) {
            units = target.units
            targetValue = target.value
            spring = LyricSpring(
                offset = (value - targetValue) * units,
                velocity = velocity * units,
                startMs = target.at,
                parameters = target.parameters,
            )
        }

        fun freeze(now: Long) {
            if (moving()) set(current(now))
        }

        fun cancelPending(now: Long) {
            current(now)
            pending = null
        }

        fun moving(): Boolean = spring != null || pending != null
    }

    private fun LyricMotion.Transition.highlight(
        active: Boolean, now: Long, immediate: Boolean, enterDelay: Long, exitDelay: Long,
    ): Boolean {
        val next = if (active) 1f else 0f
        if (immediate) {
            val changed = target != next || moving(now)
            snap(next)
            return changed
        }
        return if (active) set(next, now, AmllWordMotion.LINE_ENTER_MS, enterDelay)
        else set(next, now, AmllWordMotion.LINE_EXIT_MS, exitDelay)
    }

    private val density get() = resources.displayMetrics.density
    private var effectLayer: RowEffectLayer? = null
    private var effectInkOutset = 0f
    private var blurOutset = 0
    private var rowRenderEffect: RenderEffect? = null
    private var mainGlowStart = Double.POSITIVE_INFINITY
    private var backingGlowStart = Double.POSITIVE_INFINITY
    private var mainGlowEnd = 0.0
    private var backingGlowEnd = 0.0
    internal var glowInRange = false
        private set
    private val hasGlowOverflow get() = mainGlowStart.isFinite() || backingGlowStart.isFinite()
    private var usesExpandedRowEffect = false
    private var appliedViewAlpha = 1f
    private var appliedViewRenderEffect: RenderEffect? = null
    private val inkOutsetPx get() = if (glowInRange || backingOverflows && hasGlowOverflow)
        ceil(effectInkOutset).toInt() + blurOutset else 0
    private val backingOverflows get() = backgroundVisible && !backgroundAbove && !backingTargetVisible
    val drawingOutsetPx get() = inkOutsetPx + if (backingOverflows) expandedContentHeight - collapsedContentHeight else 0
    var wrapperOpacity = 1f
        set(value) {
            if (field == value) return
            val wasExpanded = usesExpandedRowEffect
            field = value
            applyRowEffectProperties()
            if (usesExpandedRowEffect || wasExpanded) invalidate()
        }

    @RequiresApi(31)
    fun setRowBlur(effect: RenderEffect?, radiusPx: Float) {
        val wasExpanded = usesExpandedRowEffect
        blurOutset = ceil(radiusPx * 3f).toInt()
        rowRenderEffect = effect
        applyRowEffectProperties()
        if (wasExpanded && usesExpandedRowEffect) effectLayer?.setBlur(effect)
        if (usesExpandedRowEffect || wasExpanded) invalidate()
    }

    /** Keeps ordinary rows on the platform alpha/effect properties used before glow overflow support. */
    private fun applyRowEffectProperties() {
        fun lit(active: Boolean, exit: WordRetirement?, ink: LyricMotion.Transition, start: Double, end: Double): Boolean {
            val time = exit?.mediaTime ?: position
            if (time <= start || time >= end) return false
            if (exit == null) return active
            // A duet can keep its highlight while an already-started pulse
            // finishes on the old voice's clock.
            val now = SystemClock.uptimeMillis()
            return time + (now - exit.startedAt) < end && (ink.target > 0f || ink.moving(now))
        }
        glowInRange = !reduceMotion && (lit(emphasized, mainRetirement, mainInk, mainGlowStart, mainGlowEnd) ||
            lit(backingHighlighted, backingRetirement, backingInk, backingGlowStart, backingGlowEnd))
        val expanded = (glowInRange || backingOverflows) && (wrapperOpacity < 1f || blurOutset > 0)
        if (expanded != usesExpandedRowEffect) {
            usesExpandedRowEffect = expanded
            if (expanded && Build.VERSION.SDK_INT >= 31) {
                (effectLayer ?: RowEffectLayer().also { effectLayer = it }).setBlur(rowRenderEffect)
            } else {
                if (Build.VERSION.SDK_INT >= 31) effectLayer?.clear()
                effectLayer = null
            }
        }
        val nextAlpha = if (expanded) 1f else wrapperOpacity
        if (appliedViewAlpha != nextAlpha) {
            appliedViewAlpha = nextAlpha
            super.setAlpha(nextAlpha)
        }
        val nextRenderEffect = if (expanded) null else rowRenderEffect
        if (Build.VERSION.SDK_INT >= 31 && appliedViewRenderEffect !== nextRenderEffect) {
            appliedViewRenderEffect = nextRenderEffect
            super.setRenderEffect(nextRenderEffect)
        }
    }

    private fun dp(value: Float) = value * density
    private fun sp(value: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, value.coerceAtLeast(1f), resources.displayMetrics,
    )
    private val texturePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE }
    private val glowPaint = Paint(texturePaint)
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val glyphPath = Path()
    private val glyphLineClip = Path()
    private val glyphBounds = RectF()
    private val blocks = ArrayList<Block>(6)
    internal var drawingDeferred = false
    private var prewarmed = false
    private var keepGlyphTextures = false
    private var mainSweep: LyricSweepTrack? = null
    private var backingSweep: LyricSweepTrack? = null
    private var mainReadingSweep: LyricSweepTrack? = null
    private var backingReadingSweep: LyricSweepTrack? = null
    private val attributionBadge: Drawable? = theme.attributionBadge(context)?.mutate()?.apply {
        setTint(Color.argb(LyricMotion.secondaryTextAlpha, 255, 255, 255))
    }
    private var builtWidth = -1
    private var hasBackground = false
    private var backgroundAbove = false
    private var backgroundAboveHeightPx = 0f
    private var backgroundContentHeightPx = 0f
    private var backgroundVisible = false
    private var backingTargetVisible = false
    private var backingHighlighted = false
    private var backingMotionActive = false
    private var awaitingBackingStagger = false
    private var backingMotionEnd = 0L
    private var backingAlphaFrom = 0f
    private var backingAlphaTarget = 0f
    private var backingAlphaAt = 0L
    private var backingAlphaDuration = 0L
    private val invalidateInkFrame = Runnable {
        if (!reduceMotion && !motionPaused) {
            if (glowInRange && (mainRetirement != null || backingRetirement != null)) applyRowEffectProperties()
            invalidate()
        }
    }
    private val finishBackingExit = object : Runnable {
        override fun run() {
            updateBackingMotion(SystemClock.uptimeMillis())
            // A clipped row can stop receiving draw callbacks before its upper slot has settled.
            if (!motionPaused && backgroundVisible && !backingTargetVisible) postDelayed(this, BACKGROUND_EXIT_CHECK_MS)
        }
    }
    private val backgroundSlide = ScalarSpring(-80f)
    private var foregroundPivotX = 0f
    private var foregroundPivotY = 0f
    private var backingPivotX = 0f
    private var backingPivotY = 0f
    private var backingWrapperPivotY = 0f
    private val rowPressInsetPx = dp(KARAOKE_ROW_MARGIN_DP).roundToInt()
    private var rowPressBackground: Drawable? = null
    private var touchActivationAllowed = true
    internal val rowActivationAllowed: Boolean get() = touchActivationAllowed

    private var expandedContentHeight = 0
    private var collapsedContentHeight = 0
    private var line: LyricLine? = null
    private var credits = ""
    private var creditsAttribution = ""
    private var interlude = false
    private var isWord = false
    private var motionScale = 1.0
    private var isStatic = false
    private var hasTranslation = false
    private var hasPronunciation = false
    private var showTranslation = false
    private var showPronunciation = false
    internal val hasVisibleAnnotations get() = showTranslation || showPronunciation
    private var animateReflow = false
    private var reflowStart = -1L
    private var wrapDirection = 0
    private var lyricFontWeight = 0
    private var preparedBreaks: LyricWordBreaks.Prepared? = null

    fun usePreparedBreaks(value: LyricWordBreaks.Prepared?, unchanged: Boolean = false) {
        if (preparedBreaks === value) return
        preparedBreaks = value
        if (!unchanged) invalidateLayout()
    }

    private fun breaksFor(text: String, flow: LyricFlow = LyricFlow.MAIN): LyricWordBreaks {
        val prepared = if (flow == LyricFlow.TRANSLATION) preparedBreaks?.translations else preparedBreaks?.vocals
        return prepared?.get(text) ?: LyricWordBreaks.forLayout(text)
    }

    var protectedPhrases: Set<String> = emptySet()
        set(value) {
            if (field == value) return
            field = value
            invalidateLayout()
        }

    private var typography = LyricTypography()
    private var typefaceRevision = 0
    private var scaleInitialized = false
    private var wasPlaying = true
    private val rowFocus = ScalarSpring(0f)
    private val lineScale = ScalarSpring(LyricMotion.normalScale)
    private val backingLineScale = ScalarSpring(.75f)
    // Both word masks use the same attack. The text brightness can still snap independently on a seek.
    private val mainInk = LyricMotion.Transition(riseTimeConstantMs = WORD_INK_RISE_MS)
    private val backingInk = LyricMotion.Transition(riseTimeConstantMs = WORD_INK_RISE_MS)
    private val mainWordBrightness = LyricMotion.Transition(riseTimeConstantMs = WORD_INK_RISE_MS)
    private val backingWordBrightness = LyricMotion.Transition(riseTimeConstantMs = WORD_INK_RISE_MS)
    internal var blurNotBefore = 0L
        private set
    private var mainRetirement: WordRetirement? = null
    private var backingRetirement: WordRetirement? = null

    var position = 0L
        private set
    var sweepPosition = 0L
        private set
    private var anticipateGaps = false

    /** Both samples share the lyric offset. Only the sweep can lead the media clock. */
    fun setTime(motionMs: Long, sweepMs: Long = motionMs, seeking: Boolean = false): Boolean {
        val changed = position != motionMs || sweepPosition != sweepMs
        if (seeking && isWord) {
            // Same-row jumps can keep their presentation bits. Show the new
            // cursor immediately without snapping a retiring line or its halo.
            if (mainWordBrightness.target == 1f) mainWordBrightness.snap(1f)
            if (backingWordBrightness.target == 1f) backingWordBrightness.snap(1f)
        }
        // Pausing on the very same frame retains the displayed leading edge.
        val predict = !seeking && !reduceMotion && !motionPaused && if (changed) wasPlaying else anticipateGaps
        if (!changed && predict == anticipateGaps) return false
        anticipateGaps = predict
        position = motionMs
        sweepPosition = sweepMs
        if (hasGlowOverflow && (emphasized || backingTargetVisible)) applyRowEffectProperties()
        return true
    }

    private var emphasized = false
    var reduceMotion = false
        set(value) {
            if (field == value) return
            field = value
            if (value) removeCallbacks(invalidateInkFrame)
            if (hasGlowOverflow) applyRowEffectProperties()
            invalidate()
        }
    var motionPaused = false
        set(value) {
            if (field == value) return
            field = value
            if (value) {
                removeCallbacks(invalidateInkFrame)
                removeCallbacks(finishBackingExit)
            } else if (glowInRange) {
                invalidate()
            }
        }

    var onContentLayoutChanged: () -> Unit = {}
    fun bind(
        line: LyricLine?,
        timing: String,
        credits: String,
        attribution: String,
        interlude: Boolean,
        translation: Boolean,
        pronunciation: Boolean,
        fontWeight: Int,
        backgroundAbove: Boolean = false,
        motionScale: Double = 1.0,
    ) {
        val sameLine = this.line === line && this.credits == credits &&
            this.creditsAttribution == attribution && this.interlude == interlude
        val wordModeChanged = isWord != (timing == "Word")
        val structuralLayoutChanged = !sameLine || wordModeChanged || isStatic != (timing == "None") ||
            lyricFontWeight != fontWeight || this.backgroundAbove != backgroundAbove || this.motionScale != motionScale
        if (!sameLine || wordModeChanged) {
            mainRetirement = null
            backingRetirement = null
            val voices = listOfNotNull(line?.main, line?.background)
            hasTranslation = voices.any { it.hasDistinctTranslation() }
            hasPronunciation = voices.any { voice ->
                voice.pronunciation.isNotBlank() || timing == "Word" &&
                    voice.tokens.any { it.isTimed && it.text.isNotBlank() } &&
                    voice.tokens.any { it.pronunciation.isNotBlank() }
            }
        }
        if (!structuralLayoutChanged) {
            setAnnotations(translation, pronunciation)
            return
        }
        animateReflow = false
        reflowStart = -1L
        this.line = line
        this.credits = credits
        this.creditsAttribution = attribution
        this.interlude = interlude
        isWord = timing == "Word"
        isStatic = timing == "None"
        showTranslation = hasTranslation && translation
        showPronunciation = hasPronunciation && pronunciation
        lyricFontWeight = fontWeight
        this.backgroundAbove = backgroundAbove
        this.motionScale = motionScale
        hasBackground = line?.background?.let { voice ->
            voice.text.isNotBlank() || voice.tokens.any { it.text.isNotBlank() } ||
                isStatic && (voice.translation.isNotBlank() || voice.pronunciation.isNotBlank())
        } == true
        if (!sameLine) {
            removeCallbacks(finishBackingExit)
            releaseGlyphTextures()
            emphasized = false
            scaleInitialized = false
            backgroundVisible = hasBackground && isStatic
            backingTargetVisible = backgroundVisible
            backingHighlighted = false
            backingMotionActive = false
            awaitingBackingStagger = false
            backingAlphaFrom = if (backgroundVisible) 1f else 0f
            backingAlphaTarget = backingAlphaFrom
            backingAlphaDuration = 0L
            backingMotionEnd = 0L
            rowFocus.set(0f)
            mainInk.snap(0f)
            backingInk.snap(0f)
            mainWordBrightness.snap(0f)
            backingWordBrightness.snap(0f)
            blurNotBefore = 0L
            lineScale.set(if (isStatic) 1f else typography.activeLineScale)
            backingLineScale.set(if (isStatic) 1f else .75f)
            backgroundSlide.set(if (backgroundVisible) 0f else hiddenBackgroundSlide())
        }
        val nextBackground = if (line != null && !isStatic && !interlude) pressBackground() else null
        if (background !== nextBackground) background = nextBackground
        invalidateLayout()
    }

    fun setAnnotations(translation: Boolean, pronunciation: Boolean, animate: Boolean = false): Boolean {
        val nextTranslation = hasTranslation && translation
        val nextPronunciation = hasPronunciation && pronunciation
        if (nextTranslation == showTranslation && nextPronunciation == showPronunciation) return false
        animateReflow = animate && builtWidth > 0
        showTranslation = nextTranslation
        showPronunciation = nextPronunciation
        invalidateLayout()
        return true
    }

    /** Rebuilds measured glyph and sweep geometry while keeping the current media position. */
    fun setTypography(value: LyricTypography) {
        if (typography == value) return
        val layoutChanged = typography.mainTextSizeSp != value.mainTextSizeSp ||
            typography.backgroundTextSizeSp != value.backgroundTextSizeSp ||
            typography.translationTextSizeSp != value.translationTextSizeSp ||
            typography.pronunciationTextSizeSp != value.pronunciationTextSizeSp ||
            typography.backgroundTranslationTextSizeSp != value.backgroundTranslationTextSizeSp ||
            typography.backgroundPronunciationTextSizeSp != value.backgroundPronunciationTextSizeSp ||
            typography.inheritBackgroundAnnotationSizes != value.inheritBackgroundAnnotationSizes ||
            typography.textSizeOffsetSp != value.textSizeOffsetSp ||
            typography.leftContentInsetDp != value.leftContentInsetDp ||
            typography.rightContentInsetDp != value.rightContentInsetDp ||
            typography.inlinePronunciationLayout != value.inlinePronunciationLayout ||
            typography.pronunciationAsPrimary != value.pronunciationAsPrimary ||
            typography.alignment != value.alignment ||
            typography.letterSpacingEm != value.letterSpacingEm ||
            typography.textEffect != value.textEffect ||
            typography.activeLineScale != value.activeLineScale
        typography = value
        if (layoutChanged) invalidateLayout()
    }

    private fun invalidateLayout() {
        builtWidth = -1
        updateContentDescription()
        requestLayout()
        invalidate()
    }

    internal fun updateFontWeight(weight: Int) {
        if (weight == lyricFontWeight) return
        lyricFontWeight = weight
        invalidateLayout()
    }

    internal fun refreshTypeface(revision: Int) {
        if (typefaceRevision == revision) return
        typefaceRevision = revision
        builtWidth = -1
        forceLayout()
        invalidate()
    }


    private fun updateContentDescription() {
        val value = line
        contentDescription = when {
            interlude -> "间奏"
            value != null -> buildList {
                fun addVoice(voice: LyricVoice) {
                    val display = presentVoice(voice)
                    // Keep timed syllables distinct for speech even when their glyphs touch.
                    add(if (display.promoted && display.timed) {
                        display.tokens.map { it.text.trim() }.filter(String::isNotEmpty).joinToString(" ")
                    } else display.text.trim())
                    if (display.paired) {
                        add(if (display.promoted) voice.originalText().trim()
                            else voice.tokens.map { it.pronunciation.trim() }.filter(String::isNotEmpty).joinToString(" "))
                    }
                    if (showTranslation && voice.hasDistinctTranslation()) add(voice.translation)
                    add(display.annotation.trim())
                }
                addVoice(value.main)
                if (backgroundVisible) addVoice(value.background)
            }.filter(String::isNotBlank).joinToString("，")
            else -> listOf(credits, creditsAttribution).filter(String::isNotBlank).joinToString("，")
        }
    }

    private fun LyricVoice.originalText() = tokens.asText().ifBlank { text }

    private fun LyricVoice.hasDistinctTranslation(): Boolean =
        translation.isNotBlank() && !translation.equals(text.ifBlank { originalText().trim() }, ignoreCase = true)

    private fun presentVoice(voice: LyricVoice): VoicePresentation {
        val timed = isWord && voice.tokens.any { it.isTimed && it.text.isNotBlank() }
        val hasTimedReading = timed && voice.tokens.any { it.pronunciation.isNotBlank() }
        val paired = hasTimedReading && showPronunciation
        val original = voice.originalText()
        if (typography.pronunciationAsPrimary) {
            if (hasTimedReading) {
                val tokens = primaryReadingTokens(voice.tokens)
                return VoicePresentation(tokens.asText(), tokens, "", timed, paired, promoted = true)
            }
            if (!timed && voice.pronunciation.isNotBlank()) {
                return VoicePresentation(voice.pronunciation, emptyList(),
                    original.takeIf { showPronunciation }.orEmpty(), timed = false, paired = false, promoted = true)
            }
        }
        val annotation = voice.pronunciation.takeIf { showPronunciation && !paired }.orEmpty()
        return VoicePresentation(original, voice.tokens, annotation, timed, paired, promoted = false)
    }

    private fun pressInsetFor(width: Int): Int = if (width > 2 * rowPressInsetPx) rowPressInsetPx else 0

    private fun hiddenBackgroundSlide(): Float = if (backgroundAbove) 80f else -80f

    private fun pressBackground(): Drawable? {
        rowPressBackground?.let { return it }
        val base = theme.rowPressBackground(context) ?: return null
        return object : DrawableWrapper(base) {
            override fun onBoundsChange(bounds: Rect) {
                val inset = pressInsetFor(bounds.width())
                drawable?.setBounds(bounds.left + inset, bounds.top, bounds.right - inset, bounds.bottom)
            }
        }.also { rowPressBackground = it }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val inset = pressInsetFor(width)
            touchActivationAllowed = event.x >= inset && event.x < width - inset
        }
        if (event.actionMasked == MotionEvent.ACTION_UP &&
            event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()
        ) {
            // Cancel the deferred click when the user held the row.
            event.action = MotionEvent.ACTION_CANCEL
            return try {
                super.dispatchTouchEvent(event)
            } finally {
                event.action = MotionEvent.ACTION_UP
                touchActivationAllowed = true
            }
        }
        val handled = super.dispatchTouchEvent(event)
        if (!touchActivationAllowed) {
            // Cancel the scrolling container's deferred tap before restoring non-touch activation.
            cancelLongPress()
            isPressed = false
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touchActivationAllowed = true
        }
        return handled
    }

    /** Finish a single dirty row on the UI thread, before the list measures this batch. */
    internal fun prepareLayout(width: Int): Boolean {
        if (width <= 0 || builtWidth == width) return false
        traced("LyricKt.rowLayout") { build(width) }
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        prepareLayout(width)
        setMeasuredDimension(width, resolveSize(layoutHeight(SystemClock.uptimeMillis()), heightMeasureSpec))
    }

    internal fun layoutHeight(now: Long) =
        contentHeight(if (backgroundAbove) currentBackingReveal(now) else 1f)

    private fun contentHeight(backingReveal: Float): Int = when {
        !backgroundVisible || backingOverflows -> collapsedContentHeight
        backgroundAbove -> collapsedContentHeight +
            ((expandedContentHeight - collapsedContentHeight) * backingReveal).roundToInt()
        else -> expandedContentHeight
    }

    fun stopRetiringSweeps(now: Long) {
        mainRetirement?.stopSweep(now)
        backingRetirement?.stopSweep(now)
    }

    /** Reverse taps and a return to following take over from the displayed pose. */
    internal fun freezeRowMotion(now: Long): Boolean {
        if (!lineScale.moving() && !rowFocus.moving() && !backingLineScale.moving()) return false
        lineScale.freeze(now)
        rowFocus.freeze(now)
        backingLineScale.freeze(now)
        return true
    }

    private fun inkMoving(now: Long): Boolean = mainInk.moving(now) || backingInk.moving(now) ||
        isWord && (mainWordBrightness.moving(now) || hasBackground && backingWordBrightness.moving(now))

    fun setLinePresentation(
        emphasized: Boolean,
        snap: Boolean,
        now: Long,
        mainTail: Boolean = false,
        backgroundExpanded: Boolean = emphasized,
        animationDelayMs: Long = 0L,
        playing: Boolean = true,
        deferMotion: Boolean = false,
        rowSpring: LyricSpring.Parameters = LyricSpring.tap,
        inActiveRange: Boolean = false,
        seeking: Boolean = false,
    ) {
        // A sub-50 ms tail can finish the existing sweep, but cannot keep
        // the entire group focused or revive it on a seek.
        val foregroundActive = emphasized || (mainTail && this.emphasized && !seeking && playing)
        val mainRenderActive = emphasized || inActiveRange
        val shouldSnap = snap || isStatic || reduceMotion || motionPaused
        val backingActive = hasBackground && (isStatic || backgroundExpanded)
        if (deferMotion && !shouldSnap) {
            // Measure the entering harmony now. Launch the tracks after layout,
            // once the list knows the direction and the delay of this row.
            setBackingVisibility(backingActive, false, now, 0L, deferSlide = true, spring = rowSpring)
            return
        }
        val presentationChanged = !scaleInitialized || foregroundActive != this.emphasized ||
            playing != wasPlaying ||
            (shouldSnap && (lineScale.moving() || rowFocus.moving() || inkMoving(now) ||
                mainRetirement != null || backingRetirement != null))
        val focusTarget = if (mainRenderActive) 1f else 0f
        val target = when {
            isStatic -> 1f
            mainRenderActive -> typography.activeLineScale
            !playing -> 1f
            else -> LyricMotion.normalScale
        }
        val backingTarget = if (isStatic || backingActive || !playing) 1f else .75f
        val highlightBacking = backingActive && emphasized
        val finish = playing && wasPlaying && !seeking && isWord
        fun retire(body: LyricSweepTrack?, reading: LyricSweepTrack?): WordRetirement {
            val remaining = if (finish) maxOf(body?.remainingAfter(sweepPosition) ?: 0L,
                reading?.remainingAfter(sweepPosition) ?: 0L) else 0L
            return WordRetirement(position, sweepPosition, now, remaining, anticipateGaps)
        }
        if (shouldSnap || foregroundActive != this.emphasized) {
            mainRetirement = if (!shouldSnap && !foregroundActive) retire(mainSweep, mainReadingSweep) else null
        }
        if (shouldSnap || highlightBacking != backingHighlighted) {
            backingRetirement = if (!shouldSnap && !highlightBacking) retire(backingSweep, backingReadingSweep) else null
        }
        if (!playing || seeking) stopRetiringSweeps(now)
        backingHighlighted = highlightBacking

        // Let the last stroke light before starting the old row's fade. Neither
        // a catch-up nor a seek changes the onset or clock of the next voice.
        val exitDelay = if (seeking) 0L else animationDelayMs + AmllWordMotion.LINE_EXIT_DELAY_MS
        val hold = mainRetirement?.holdMs(now) ?: 0L
        val mainExit = maxOf(exitDelay, hold)
        val backingExit = maxOf(exitDelay, backingRetirement?.holdMs(now) ?: 0L)
        val backingRenderActive = backingActive && mainRenderActive
        if (isWord) {
            mainWordBrightness.highlight(mainRenderActive, now, shouldSnap, 0L, mainExit)
            if (hasBackground) backingWordBrightness.highlight(backingRenderActive, now, shouldSnap, 0L, backingExit)
        }
        val inkEnterDelay = if (isWord) 0L else animationDelayMs
        val mainInkChanged = mainInk.highlight(mainRenderActive, now, shouldSnap, inkEnterDelay, mainExit)
        if (shouldSnap || mainRenderActive || seeking) blurNotBefore = 0L
        else if (mainInkChanged) blurNotBefore = now + maxOf(animationDelayMs + AmllWordMotion.BLUR_EXIT_DELAY_MS, hold)
        val backingInkChanged = backingInk.highlight(backingRenderActive, now, shouldSnap, inkEnterDelay, backingExit)
        if (shouldSnap) {
            rowFocus.set(focusTarget)
            lineScale.set(target)
            backingLineScale.set(backingTarget)
        } else {
            // The pause policy can expand an inactive row without lighting it.
            // Otherwise all three tracks launch with the actual position spring.
            rowFocus.retarget(focusTarget, now, maxOf(animationDelayMs, hold), rowSpring)
            lineScale.retarget(target, now, animationDelayMs, rowSpring, units = 100f)
            if (hasBackground) backingLineScale.retarget(backingTarget, now, animationDelayMs, rowSpring, units = 100f)
        }
        scaleInitialized = true
        this.emphasized = foregroundActive
        setBackingVisibility(
            show = backingActive,
            snap = shouldSnap,
            now = now,
            animationDelayMs = animationDelayMs,
            deferSlide = false,
            spring = rowSpring,
        )
        applyRowEffectProperties()
        wasPlaying = playing
        if (presentationChanged || mainInkChanged || backingInkChanged || rowFocus.moving() || lineScale.moving()) invalidate()
    }

    private fun setBackingVisibility(
        show: Boolean,
        snap: Boolean,
        now: Long,
        animationDelayMs: Long,
        deferSlide: Boolean,
        spring: LyricSpring.Parameters,
    ) {
        val slideTarget = if (show) 0f else hiddenBackgroundSlide()
        if (!show && !backgroundVisible && !backingMotionActive) {
            removeCallbacks(finishBackingExit)
            backingTargetVisible = false
            awaitingBackingStagger = false
            return
        }
        if (show == backingTargetVisible && (show == backgroundVisible || backingMotionActive) &&
            (!snap || (!backingMotionActive && !backgroundSlide.moving() && !awaitingBackingStagger))) {
            if (awaitingBackingStagger && !deferSlide) {
                awaitingBackingStagger = false
                backgroundSlide.retarget(slideTarget, now, animationDelayMs, spring)
            }
            return
        }
        backingTargetVisible = show
        if (snap) {
            removeCallbacks(finishBackingExit)
            backingMotionActive = false
            awaitingBackingStagger = false
            backgroundVisible = show
            if (!show) releaseBackingInk()
            backingAlphaFrom = if (show) 1f else 0f
            backingAlphaTarget = backingAlphaFrom
            backingAlphaDuration = 0L
            backgroundSlide.set(slideTarget)
            builtWidth = -1
            updateContentDescription()
            requestLayout()
            invalidate()
            return
        }
        removeCallbacks(finishBackingExit)
        backgroundSlide.cancelPending(now)
        awaitingBackingStagger = deferSlide
        if (!deferSlide) backgroundSlide.retarget(slideTarget, now, animationDelayMs, spring)

        backingAlphaFrom = currentBackingAlpha(now)
        backingAlphaTarget = if (show) 1f else 0f
        backingAlphaAt = now
        // CSS shortens a reversed fade to the remaining opacity distance.
        backingAlphaDuration = (BACKGROUND_OPACITY_MS * abs(backingAlphaTarget - backingAlphaFrom)).roundToLong()
        backingMotionActive = backingAlphaDuration > 0L
        backingMotionEnd = now + backingAlphaDuration

        val opening = show && !backgroundVisible
        if (opening) {
            backgroundVisible = true
            // Untimed rows can reuse both measured voices after an exit.
            if (expandedContentHeight == collapsedContentHeight) builtWidth = -1
            updateContentDescription()
        }
        if (opening || !backgroundAbove) {
            onContentLayoutChanged()
            requestLayout()
        }
        if (!motionPaused && !show) scheduleBackingExit()
        invalidate()
        if (!motionPaused) postOnAnimation(invalidateInkFrame)
    }

    private fun currentBackingAlpha(now: Long): Float {
        if (backingAlphaDuration == 0L) return backingAlphaTarget
        val fraction = LyricMotion.fraction(now - backingAlphaAt, backingAlphaDuration)
        val eased = AmllWordMotion.rowEase(fraction)
        return backingAlphaFrom + (backingAlphaTarget - backingAlphaFrom) * eased
    }

    private fun currentBackingReveal(now: Long): Float {
        if (!backgroundVisible) return 0f
        return (1f - abs(backgroundSlide.current(now)) / 80f).coerceIn(0f, 1f)
    }

    private fun updateBackingMotion(now: Long) {
        backgroundSlide.current(now)
        if (backingMotionActive && now >= backingMotionEnd) {
            backingMotionActive = false
            backingAlphaFrom = if (backingTargetVisible) 1f else 0f
            backingAlphaTarget = backingAlphaFrom
            backingAlphaDuration = 0L
        }
        finishBackingExitIfHidden()
    }

    private fun scheduleBackingExit() {
        removeCallbacks(finishBackingExit)
        if (!isAttachedToWindow) return
        val delay = (backingMotionEnd - SystemClock.uptimeMillis()).coerceAtLeast(0L)
        postDelayed(finishBackingExit, delay)
    }

    private fun finishBackingExitIfHidden() {
        if (backingTargetVisible || !backgroundVisible || backingMotionActive) return
        if (awaitingBackingStagger || (backgroundAbove && backgroundSlide.moving())) return
        removeCallbacks(finishBackingExit)
        backgroundVisible = false
        backingRetirement = null
        releaseBackingInk()
        if (backgroundAbove) {
            onContentLayoutChanged()
            requestLayout()
        }
        updateContentDescription()
        applyRowEffectProperties()
        invalidate()
    }

    private fun releaseBackingInk() {
        releaseGlyphTextures(backingOnly = true)
        if (backingSweep != null || backingReadingSweep != null) {
            backingSweep = null
            backingReadingSweep = null
            builtWidth = -1
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (effectLayer != null) invalidate()
        if (!motionPaused && !backingTargetVisible && backgroundVisible) scheduleBackingExit()
    }

    override fun onDetachedFromWindow() {
        animateReflow = false
        reflowStart = -1L
        removeCallbacks(invalidateInkFrame)
        removeCallbacks(finishBackingExit)
        keepGlyphTextures = false
        releaseGlyphTextures()
        if (Build.VERSION.SDK_INT >= 31) effectLayer?.clear()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        val release = keepGlyphTextures && !isVisible
        keepGlyphTextures = isVisible
        if (release) releaseGlyphTextures()
    }

    internal fun prewarmBody(backingOnly: Boolean = false): Boolean {
        if (prewarmed || builtWidth <= 0 || !isWord) return false
        if (backingOnly && !backingTargetVisible) return false
        prewarmed = true
        // Inline readings and Ruby are already interleaved with their words.
        // Plain sublines draw their StaticLayout directly and have no bands.
        val start = if (backingOnly && !backgroundAbove) blocks.indexOfLast { !it.backing } + 1 else 0
        var remaining = LyricGlyphInk.Cache.MAX_QUEUED_BODIES
        for (i in start until blocks.size) {
            val block = blocks[i]
            if (backingOnly && !block.backing) break
            for (band in block.bands) {
                for (glyph in band.glyphs) {
                    if (remaining-- == 0 || !glyph.ink.prewarmBody()) return true
                }
            }
        }
        return remaining < LyricGlyphInk.Cache.MAX_QUEUED_BODIES
    }

    private fun releaseGlyphTextures(backingOnly: Boolean = false) {
        for (block in blocks) {
            if (backingOnly && !block.backing) continue
            for (band in block.bands) {
                for (glyph in band.glyphs) glyph.ink.releaseTextures()
            }
        }
    }

    private fun currentScale(now: Long): Float {
        if (isStatic) return 1f
        return lineScale.current(now)
    }
    internal val currentLineScale: Float get() = currentScale(SystemClock.uptimeMillis())

    fun currentAlpha(now: Long): Float = rowFocus.current(now).coerceIn(0f, 1f)
    val focusMoving get() = rowFocus.moving()

    private fun lyricPaint(size: Float, weight: Int, customize: Boolean = true): TextPaint {
        val custom = if (customize) lyricFontWeight else 0
        val actualWeight = if (custom == 0) weight else custom
        return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.WHITE
            textSize = sp(size)
            letterSpacing = typography.letterSpacingEm.coerceIn(-0.05f, 0.4f)
            if (typography.textEffect == LyricTextEffect.OUTLINE && customize) {
                style = Paint.Style.STROKE
                strokeWidth = sp(size) * .045f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            typeface = theme.typeface(context, size, actualWeight, exactWeight = custom != 0)
                ?: if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, actualWeight, false)
            else Typeface.create(if (actualWeight in 500..699) "sans-serif-medium" else "sans-serif",
                if (actualWeight >= 700) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun baseMainTextSize(): Float =
        typography.mainTextSizeSp ?: if (isStatic) LyricMotion.staticMainSp else LyricMotion.karaokeMainSp

    private fun mainWeight(backing: Boolean): Int = when {
        !isStatic -> 700
        backing -> 500
        else -> 600
    }

    private fun resolvedMainTextSize(backing: Boolean): Float {
        val baseMain = baseMainTextSize()
        val size = if (backing) {
            typography.backgroundTextSizeSp ?: if (isStatic) LyricMotion.staticBackgroundSp else LyricMotion.backgroundSp
        } else baseMain
        return typography.scaleTextSize(size, baseMain)
    }

    private fun resolvedTranslationTextSize(backing: Boolean): Float {
        val size = if (backing) {
            typography.backgroundTranslationTextSizeSp ?:
                typography.translationTextSizeSp.takeIf { typography.inheritBackgroundAnnotationSizes } ?:
                if (isStatic) LyricMotion.staticBackgroundAnnotationSp else LyricMotion.backgroundTranslationSp
        } else {
            typography.translationTextSizeSp ?:
                if (isStatic) LyricMotion.staticAnnotationSp else LyricMotion.karaokeTranslationSp
        }
        return typography.scaleTextSize(size, baseMainTextSize())
    }

    private fun resolvedPronunciationTextSize(backing: Boolean): Float {
        val size = if (backing) {
            typography.backgroundPronunciationTextSizeSp ?:
                typography.pronunciationTextSizeSp.takeIf { typography.inheritBackgroundAnnotationSizes } ?:
                if (isStatic) LyricMotion.staticBackgroundAnnotationSp else LyricMotion.backgroundPronunciationSp
        } else {
            typography.pronunciationTextSizeSp ?:
                if (isStatic) LyricMotion.staticAnnotationSp else LyricMotion.karaokePronunciationSp
        }
        return typography.scaleTextSize(size, baseMainTextSize())
    }

    private fun textLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        rightAligned: Boolean? = null,
        staticLineHeight: Boolean = false,
    ): StaticLayout {
        val direction = TextDirectionHeuristics.ANYRTL_LTR
        fun alignment(start: Int, end: Int): Layout.Alignment = when (typography.alignment) {
            LyricTextAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
            LyricTextAlignment.START -> Layout.Alignment.ALIGN_NORMAL
            LyricTextAlignment.END -> Layout.Alignment.ALIGN_OPPOSITE
            LyricTextAlignment.UNSPECIFIED ->
                if (rightAligned != null && direction.isRtl(text, start, end - start) != rightAligned)
                    Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
        }

        // Android restarts bidi at each inserted newline. Keep duet rows on their assigned side.
        val layoutText = if (rightAligned != null && '\n' in text) {
            SpannableStringBuilder(text).apply {
                var start = 0
                while (start < length) {
                    val newline = text.indexOf('\n', start)
                    val end = if (newline < 0) length else newline + 1
                    setSpan(AlignmentSpan.Standard(alignment(start, end)), start, end, Spanned.SPAN_PARAGRAPH)
                    start = end
                }
            }
        } else text
        val builder = StaticLayout.Builder.obtain(layoutText, 0, layoutText.length, paint, width)
            .setAlignment(alignment(0, text.length))
            .setTextDirection(direction)
            .setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setIncludePad(false)
        if (staticLineHeight && Build.VERSION.SDK_INT >= 28) {
            val metrics = paint.fontMetricsInt
            val naturalHeight = metrics.descent - metrics.ascent
            val configuredMainSp = resolvedMainTextSize(backing = false)
            val lineHeightSp = configuredMainSp * STATIC_LINE_HEIGHT_SP / LyricMotion.staticMainSp
            builder.setLineSpacing((sp(lineHeightSp) - naturalHeight).coerceAtLeast(0f), 1f)
        }
        return builder.build()
    }

    private fun plannedLayout(
        text: String, layoutText: CharSequence, paint: TextPaint, textWidth: Int,
        layoutAlignment: Boolean?, staticMain: Boolean = false,
    ): StaticLayout {
        fun layoutOf(value: CharSequence) = textLayout(value, paint, textWidth,
            rightAligned = layoutAlignment, staticLineHeight = staticMain)
        val planned = layoutOf(layoutText)
        // Contextual shaping may widen a measured row. Avoid extra lines from a second wrap.
        val explicitLines = 1 + layoutText.count { it == '\n' }
        return if (planned.lineCount > explicitLines && explicitLines > 1 + text.count { it == '\n' }) {
            val system = layoutOf(LyricTextAutospace.apply(text).layoutText())
            if (system.lineCount < planned.lineCount) system else planned
        } else planned
    }

    private fun balancePlainLyric(text: String, paint: TextPaint, available: Int, flow: LyricFlow): CharSequence {
        if ('\n' !in text) return balancePlainParagraph(text, paint, available, flow)
        return SpannableStringBuilder().apply {
            text.split('\n').forEachIndexed { index, paragraph ->
                if (index > 0) append('\n')
                append(balancePlainParagraph(paragraph, paint, available, flow))
            }
        }
    }

    private fun balancePlainParagraph(text: String, paint: TextPaint, available: Int, flow: LyricFlow): CharSequence {
        val spaced = LyricTextAutospace.apply(text)
        val layoutText = spaced.layoutText()
        val fullWidth = Layout.getDesiredWidth(layoutText, paint)
        if (fullWidth <= available) return layoutText

        val words = breaksFor(text, flow)
        fun visibleEnd(start: Int, end: Int): Int {
            var offset = end
            while (offset > start && text[offset - 1] == ' ') offset--
            return spaced.displayEndOffset(offset).coerceAtLeast(spaced.displayOffset(start))
        }
        val ends = words.plainEnds { start, end ->
            Layout.getDesiredWidth(layoutText, spaced.displayOffset(start), visibleEnd(start, end), paint) > available
        }
        val widths = FloatArray(ends.size)
        val gaps = FloatArray(ends.size)
        var start = 0
        for (index in ends.indices) {
            val end = ends[index]
            val displayEnd = visibleEnd(start, end)
            widths[index] = Layout.getDesiredWidth(layoutText, spaced.displayOffset(start), displayEnd, paint)
            gaps[index] = Layout.getDesiredWidth(layoutText, displayEnd, spaced.displayOffset(end), paint)
            start = end
        }
        val measured = widths.sum() + gaps.sum()
        if (measured <= 0f) return layoutText
        val scale = fullWidth / measured
        widths.indices.forEach { index ->
            widths[index] *= scale
            gaps[index] *= scale
        }

        val rowEnds = words.plan(ends, widths, gaps, available.toFloat(), flow, protectedPhrases)
        if (rowEnds.size < 2) return layoutText
        val wrapped = buildString {
            var offset = 0
            for (rowEnd in rowEnds) {
                if (offset > 0) append('\n')
                val end = ends[rowEnd - 1]
                append(text, offset, end)
                offset = end
            }
        }
        return LyricTextAutospace.apply(wrapped).layoutText()
    }


    // AMLL creates separate timed atoms for whitespace-separated spans and unannotated CJK
    // characters. The logical document stays untouched, including seek and gap boundaries.
    private fun amllAnimationTokens(source: List<LyricToken>, showReading: Boolean): List<LyricToken> = buildList {
        for (original in source) {
            if (original.text.isBlank() || original.ruby.isNotEmpty()) {
                add(original)
                continue
            }
            val parts = wordAndSpace.findAll(original.text).map { it.value }.toList()
            val readings = if (showReading) original.pronunciation.trim().split(wordSpace)
                .filter(String::isNotBlank) else emptyList()
            val textParts = parts.count { it.isNotBlank() }
            if (showReading && textParts > 1 && readings.isNotEmpty() && readings.size != textParts) {
                // The full reading belongs to the original span when segment counts differ.
                val leading = parts.first().takeIf(String::isBlank).orEmpty()
                val trailing = parts.last().takeIf(String::isBlank).orEmpty()
                if (leading.isNotEmpty()) add(LyricToken(original.begin, original.begin, leading))
                val text = original.text.substring(leading.length, original.text.length - trailing.length)
                add(original.copy(text = text, spaceAfter = original.spaceAfter && trailing.isEmpty()))
                if (trailing.isNotEmpty()) {
                    add(LyricToken(original.end, original.end, trailing, spaceAfter = original.spaceAfter))
                }
                continue
            }
            val duration = (original.end - original.begin).coerceAtLeast(0L)
            val unit = duration.toDouble() / original.text.count { !isSpace(it) }
            val offset = size
            var used = 0.0
            var partIndex = 0
            for (part in parts) {
                val begin = original.begin + (used * unit).roundToLong()
                if (part.isBlank()) {
                    add(LyricToken(begin, begin, part))
                    continue
                }
                val reading = if (readings.size == textParts) readings[partIndex]
                else if (partIndex == 0 && showReading) original.pronunciation else ""
                partIndex++
                if (part.length > 1 && reading.isBlank() && AmllWordMotion.isAmllCjk(part)) {
                    // Keep combining marks and joiners with their base even on separate timed rows.
                    val iterator = BreakIterator.getCharacterInstance()
                    val width = part.length.toDouble() / graphemeCount(part, iterator)
                    var start = iterator.first()
                    var limit = iterator.next()
                    while (limit != BreakIterator.DONE) {
                        val from = original.begin + (used * unit).roundToLong()
                        used += width
                        val end = original.begin + (used * unit).roundToLong()
                        add(LyricToken(from, end, part.substring(start, limit)))
                        start = limit
                        limit = iterator.next()
                    }
                } else {
                    used += part.length
                    val end = original.begin + (used * unit).roundToLong()
                    add(LyricToken(begin, end, part, pronunciation = reading))
                }
            }
            if (original.spaceAfter && size > offset) this[lastIndex] = last().copy(spaceAfter = true)
        }
    }

    private fun wordEnd(tokens: List<LyricToken>, first: Int): Int {
        if (tokens[first].ruby.isNotEmpty() || AmllWordMotion.isAmllCjk(tokens[first].text.trim())) return first
        var last = first
        while (last + 1 < tokens.size && !tokens[last].spaceAfter &&
            tokens[last].text.lastOrNull()?.let(::isSpace) == false &&
            tokens[last + 1].text.firstOrNull()?.let(::isSpace) == false &&
            tokens[last + 1].ruby.isEmpty() && !AmllWordMotion.isAmllCjk(tokens[last + 1].text.trim())) last++
        return last
    }

    private fun joinsLatinSyllables(left: String, right: String): Boolean {
        fun base(c: Char) = c != '\'' && c != '’' && c.category != CharCategory.NON_SPACING_MARK
        fun latin(c: Char?) = c != null && c.isLetter() &&
            Character.UnicodeScript.of(c.code) == Character.UnicodeScript.LATIN
        return latin(left.lastOrNull(::base)) && latin(right.firstOrNull(::base))
    }

    private fun graphemeCount(text: String, iterator: BreakIterator): Int {
        iterator.setText(text.trim())
        iterator.first()
        var count = 0
        while (iterator.next() != BreakIterator.DONE) count++
        return count
    }

    private fun wordGroups(tokens: List<LyricToken>, groupIndices: IntArray): Array<Emphasis?> {
        val result = arrayOfNulls<Emphasis>(tokens.size)
        val iterator = BreakIterator.getCharacterInstance()
        val lastWord = tokens.indexOfLast { it.text.isNotBlank() }
        var wordLast = -1
        var index = 0
        while (index < tokens.size) {
            val first = index++
            val token = tokens[first]
            if (!token.isTimed || token.text.isBlank()) continue
            if (first > wordLast) wordLast = wordEnd(tokens, first)
            var start = token.begin
            var end = token.end
            while (index <= wordLast) {
                val next = tokens[index]
                if (!next.isTimed) break
                val gap = next.begin - end
                // Only extend the grouping window inside a Latin word. Its pulse runs
                // continuously on the media clock, independent of the per-span sweep.
                if (gap > MAX_LATIN_GAP_MS) break
                if (gap > MAX_CONTINUOUS_GAP_MS && !joinsLatinSyllables(tokens[index - 1].text, next.text)) break
                start = minOf(start, next.begin)
                end = maxOf(end, next.end)
                index++
            }
            val last = index - 1
            val text = buildString { for (i in first..last) append(tokens[i].text.trim()) }
            val emphasized = (first..last).any { i ->
                val word = tokens[i]
                AmllWordMotion.shouldEmphasizeChunk(word.text, word.end - word.begin, word.pronunciation.isNotBlank())
            } || (!AmllWordMotion.isAmllCjk(text) && AmllWordMotion.shouldEmphasize(text, end - start))
            if (!emphasized) continue
            var count = 0
            for (i in first..last) {
                groupIndices[i] = count
                count += graphemeCount(tokens[i].text, iterator)
            }
            val rubyCount = (first..last).sumOf { i -> tokens[i].ruby.sumOf { it.text.length } }
            val timing = AmllWordMotion.emphasisTiming(start, end, lineStartMs = 0L,
                characterCount = count, rubyCharCount = rubyCount, lastWord = lastWord in first..last, motionScale = motionScale)
            val group = Emphasis(timing, count)
            for (i in first..last) result[i] = group
        }
        return result
    }

    private fun addWordVoice(
        sourceTokens: List<LyricToken>, size: Float, backing: Boolean, duetRightAligned: Boolean?,
        x: Float, top: Float, available: Int, paired: Boolean, timed: Boolean,
        promotedOriginal: List<LyricToken>? = null,
    ): Float {
        // Keep each promoted reading and its original on the authored word interval.
        val tokens = if (promotedOriginal != null) sourceTokens else amllAnimationTokens(sourceTokens, showReading = paired)
        val mainPaint = lyricPaint(size, mainWeight(backing))
        val readingPaint = if (paired) lyricPaint(resolvedPronunciationTextSize(backing), 700).apply {
            letterSpacing = if (backing) LyricMotion.backgroundAnnotationTrackingEm else LyricMotion.mainAnnotationTrackingEm
        } else null
        val rubyPaint = if (tokens.any { it.ruby.isNotEmpty() }) lyricPaint(size * .5f, mainWeight(backing)) else null
        val bottom = addWordRows(tokens, mainPaint, readingPaint, rubyPaint, backing, duetRightAligned,
            x, top, available, timed, inlineBody = paired || promotedOriginal != null,
            promoted = promotedOriginal != null)
        if (bottom != null) return bottom

        // Both flows use the original voice's edge, even if its reading uses another script.
        val rightAligned = duetRightAligned
            ?: (Bidi(tokens.asText(), Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseLevel == 1)
        val mainBottom = checkNotNull(addWordRows(
            amllAnimationTokens(sourceTokens, showReading = false), mainPaint, null, rubyPaint, backing, rightAligned,
            x, top, available, timed, promoted = promotedOriginal != null,
        ))
        val readingSource = promotedOriginal?.map { it.copy(ruby = emptyList()) } ?: timedReadingTokens(sourceTokens)
        val readingTokens = amllAnimationTokens(readingSource, showReading = false)
        val readingBottom = checkNotNull(addWordRows(
            readingTokens, checkNotNull(readingPaint), null, null, backing, rightAligned,
            x, mainBottom, available, timed, pronunciation = true,
            sweepFeather = (mainPaint.descent() - mainPaint.ascent()) * WORD_FADE_WIDTH,
        ))
        return readingBottom + dp(LyricMotion.pronunciationRowPaddingDp)
    }

    // An overflowing inline column aborts before any blocks or sweep tracks are committed.
    private fun addWordRows(
        tokens: List<LyricToken>, mainPaint: TextPaint, readingPaint: TextPaint?, rubyPaint: TextPaint?,
        backing: Boolean, duetRightAligned: Boolean?, x: Float, top: Float, available: Int, timed: Boolean,
        pronunciation: Boolean = false, sweepFeather: Float? = null,
        inlineBody: Boolean = readingPaint != null,
        promoted: Boolean = false,
    ): Float? {
        val paired = readingPaint != null
        val alignToColumnStart = paired && typography.inlinePronunciationLayout == InlinePronunciationLayout.AMLL
        val readingPadding = if (promoted) 0f else (readingPaint?.textSize ?: 0f) * INLINE_READING_PADDING_EM
        val rawSource = tokens.asText()
        val spacedSource = LyricTextAutospace.apply(rawSource)
        val source = spacedSource.text
        val rawReading = if (paired) buildString { for (token in tokens) append(token.pronunciation) } else ""
        val columns = ArrayList<SpanColumn>(tokens.size)
        var sourceOffset = 0
        var readingOffset = 0
        var wordFirst = 0
        var wordLast = -1
        var wordTotal = 0
        for ((tokenIndex, token) in tokens.withIndex()) {
            if (tokenIndex > wordLast) {
                wordFirst = tokenIndex
                wordLast = wordEnd(tokens, wordFirst)
                wordTotal = (wordFirst..wordLast).sumOf { tokens[it].text.trim().length }
            }
            if (token.text.isBlank()) {
                sourceOffset += token.text.length + if (token.spaceAfter) 1 else 0
                readingOffset += token.pronunciation.length
                continue
            }
            val leading = token.text.indexOfFirst { !isSpace(it) }.coerceAtLeast(0)
            val offset = spacedSource.displayOffset(sourceOffset + leading)
            var nextIndex = tokenIndex + 1
            var nextSourceOffset = sourceOffset + token.text.length + if (token.spaceAfter) 1 else 0
            var nextReadingOffset = readingOffset + token.pronunciation.length
            while (nextIndex < tokens.size && tokens[nextIndex].text.isBlank()) {
                nextSourceOffset += tokens[nextIndex].text.length + if (tokens[nextIndex].spaceAfter) 1 else 0
                nextReadingOffset += tokens[nextIndex].pronunciation.length
                nextIndex++
            }
            val next = tokens.getOrNull(nextIndex)
            val nextLeading = next?.text?.indexOfFirst { !isSpace(it) }?.coerceAtLeast(0) ?: 0
            val nextReadingLeading = next?.pronunciation?.indexOfFirst { !it.isWhitespace() }?.coerceAtLeast(0) ?: 0
            val sourceWordEnd = sourceOffset + token.text.indexOfLast { !isSpace(it) } + 1
            val sourceEnd = nextSourceOffset + nextLeading
            // Like autospace, literal separators occupy width only between words on the same row.
            val gap = when {
                next == null -> 0f
                sourceWordEnd < sourceEnd -> Layout.getDesiredWidth(rawSource, sourceWordEnd, sourceEnd, mainPaint)
                spacedSource.hasGapBefore(sourceEnd) -> mainPaint.textSize * .125f
                else -> 0f
            }
            val readingGapEnd = nextReadingOffset + if (duetRightAligned == true) 0 else nextReadingLeading
            val mainText = rawSource.substring(sourceOffset + leading, sourceWordEnd)
            val mainSpaced = LyricTextAutospace.apply(mainText)
            val mainLayoutText = mainSpaced.layoutText()
            val naturalMainWidth = ceil(Layout.getDesiredWidth(mainLayoutText, mainPaint)).toInt().coerceAtLeast(1)
            if (paired && naturalMainWidth > available) return null
            val readingLeading = token.pronunciation.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val readingStart = when {
                columns.isEmpty() -> 0
                duetRightAligned == true -> readingOffset
                else -> readingOffset + readingLeading
            }
            val readingText = if (paired) {
                val text = rawReading.substring(readingStart, readingGapEnd)
                // The promoted main row already carries the original separators between columns.
                if (promoted) text.trim(::isSpace) else text
            } else ""
            val readingLayoutText = LyricTextAutospace.apply(readingText).layoutText()
            val naturalReadingWidth = if (readingPaint == null || readingText.isBlank()) 1 else
                ceil(Layout.getDesiredWidth(readingLayoutText, readingPaint)).toInt().coerceAtLeast(1)
            if (paired && naturalReadingWidth > available) return null
            // Soft newlines belong only to layout.text. Glyph bands use its offsets,
            // while column positions, Ruby segments and token clocks stay in source space.
            val mainLayout = if (naturalMainWidth > available) {
                val flow = if (pronunciation || promoted) LyricFlow.READING else LyricFlow.MAIN
                val wrapped = balancePlainLyric(mainText, mainPaint, available, flow)
                plannedLayout(mainText, wrapped, mainPaint, available, duetRightAligned)
            } else textLayout(mainLayoutText, mainPaint, naturalMainWidth, rightAligned = duetRightAligned)
            val readingLayout = if (readingPaint == null || readingText.isBlank()) null else
                textLayout(readingLayoutText, readingPaint, naturalReadingWidth, rightAligned = duetRightAligned)
            // Reserve the same padding in both modes. Start alignment leaves it at the end.
            val readingColumnWidth = readingLayout?.let {
                minOf(it.width + readingPadding * 2f, available.toFloat())
            } ?: 0f
            val rubyText = if (token.ruby.isEmpty()) "" else token.ruby.joinToString("") { it.text }
            val rubyLayout = rubyPaint?.takeIf { rubyText.isNotBlank() }?.let { paint ->
                val width = ceil(Layout.getDesiredWidth(rubyText, paint)).toInt().coerceAtLeast(1)
                if (width > available) {
                    val wrapped = balancePlainLyric(rubyText, paint, available, LyricFlow.READING)
                    plannedLayout(rubyText, wrapped, paint, available, duetRightAligned)
                } else textLayout(rubyText, paint, width, rightAligned = duetRightAligned)
            }
            val width = maxOf(mainLayout.width.toFloat(), readingColumnWidth, rubyLayout?.width?.toFloat() ?: 0f)
            columns += SpanColumn(token, mainLayout, readingLayout, rubyLayout, minOf(width, available.toFloat()),
                gap, (available / width).coerceAtMost(1f), offset, sourceWordEnd,
                sourceEnd, tokenIndex, tokenIndex != wordLast, wordTotal, mainSpaced.text, rubyText)
            sourceOffset += token.text.length + if (token.spaceAfter) 1 else 0
            readingOffset += token.pronunciation.length
        }
        if (columns.isEmpty()) return top
        val cells = if (timed) arrayOfNulls<TimedCell>(tokens.size) else null
        val readingCells = if (timed && paired) arrayOfNulls<TimedCell>(tokens.size) else null
        val groupIndices = IntArray(tokens.size)
        val emphasis = if (timed && !pronunciation && !promoted) wordGroups(tokens, groupIndices) else null
        val bidi = Bidi(source, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        val rightAligned = duetRightAligned ?: (bidi.baseLevel == 1)
        val hardBreaksAfter = if ('\n' in rawSource) IntArray(columns.size) { index ->
            val column = columns[index]
            (column.sourceWordEnd until column.sourceEnd).count { rawSource[it] == '\n' }
        } else null
        val rowEnds = wordRowEnds(columns, rawSource, available, hardBreaksAfter, timed, paired,
            if (pronunciation || promoted) LyricFlow.READING else LyricFlow.MAIN)
        val leadingBreaks = if (hardBreaksAfter == null) 0 else rawSource.takeWhile(::isSpace).count { it == '\n' }
        var y = top + leadingBreaks * mainPaint.fontSpacing
        var start = 0
        for (end in rowEnds) {
            var rowWidth = 0f
            for (i in start until end) {
                rowWidth += columns[i].width
                if (i > start) rowWidth += columns[i - 1].gap
            }
            val row = Array(end - start) { columns[start + it] }
            val levels = ByteArray(row.size) { bidi.getLevelAt(row[it].offset).toByte() }
            Bidi.reorderVisually(levels, 0, row, 0, row.size)
            val rowOffset = when (typography.alignment) {
                LyricTextAlignment.CENTER -> (available - rowWidth) * .5f
                LyricTextAlignment.END -> available - rowWidth
                LyricTextAlignment.START -> 0f
                LyricTextAlignment.UNSPECIFIED -> if (rightAligned) available - rowWidth else 0f
            }
            var left = x + rowOffset
            val rubyHeight = row.maxOf { it.ruby?.height ?: 0 }
            val mainTop = y + rubyHeight
            val mainBaseline = row.maxOf { it.main.getLineBaseline(0) }
            val mainDescent = row.maxOf { it.main.height - it.main.getLineBaseline(0) }
            val readingBaseline = row.maxOf { it.reading?.getLineBaseline(0) ?: 0 }
            val readingDescent = row.maxOf { it.reading?.let { layout -> layout.height - layout.getLineBaseline(0) } ?: 0 }
            val lastOffset = columns[end - 1].offset
            for (column in row) {
                val rightToLeft = bidi.getLevelAt(column.offset) % 2 != 0
                val gap = if (column.offset == lastOffset) 0f else column.gap
                if (rightToLeft) left += gap
                val bodyRoom = (column.width - column.bodyWidth * column.scale) / 2f
                val bodyShift = when {
                    !alignToColumnStart -> 0f
                    rightToLeft -> bodyRoom
                    else -> -bodyRoom
                }

                val mainLeft = left + (column.width - column.main.width * column.scale) / 2f + bodyShift
                fun addCell(
                    layout: StaticLayout,
                    baseline: Float,
                    cellLeft: Float,
                    reading: Boolean = false,
                    ruby: Boolean = false,
                ): Block {
                    val sourceText = when {
                        ruby -> column.rubySource
                        reading -> layout.text.toString()
                        else -> column.mainSource
                    }
                    val block = Block(sourceText, layout.paint, layout, cellLeft,
                        baseline - layout.getLineBaseline(0), scaleX = column.scale, rightAligned = rightAligned).apply {
                        this.backing = backing
                        this.pronunciation = reading || pronunciation
                    }
                    if (timed) {
                        val floating = !reading && !ruby && !pronunciation
                        buildTimedCell(
                            block, column.token, if (floating) emphasis?.get(column.tokenIndex) else null,
                            groupIndices[column.tokenIndex], floating,
                        )
                    }
                    blocks += block
                    return block
                }
                val ruby = column.ruby?.let {
                    val rubyFallbackLeft = left + (column.width - it.width * column.scale) / 2f + bodyShift
                    addCell(
                        it,
                        mainTop - it.height + it.getLineBaseline(0),
                        cellLeft = alignedAnnotationLeft(
                            column.main, mainLeft, it, left, column.width, column.scale, 0f, rubyFallbackLeft,
                        ),
                        ruby = true,
                    )
                }
                val main = addCell(column.main, mainTop + mainBaseline, cellLeft = mainLeft)
                val reading = if (paired) column.reading?.let {
                    addCell(
                        it,
                        mainTop + mainBaseline + mainDescent + readingBaseline,
                        reading = true,
                        cellLeft = if (alignToColumnStart) startAlignedReadingLeft(it, left, column, rightToLeft) else
                            alignedAnnotationLeft(
                                main.layout, main.x, it, left, column.width, main.scaleX, readingPadding,
                                left + (column.width - it.width * column.scale) / 2f,
                            ),
                    )
                } else null
                // Keep the standalone Ruby mask. Paired layers each advance only
                // through their own glyph bounds, so the feather spans the handoff
                // without spending part of the word on padding between columns.
                val sweepWidth = if (!paired && ruby != null) column.width + gap else 0f
                cells?.set(column.tokenIndex, TimedCell(main, ruby, left, sweepWidth))
                if (reading != null) readingCells?.set(column.tokenIndex, TimedCell(reading))
                left += column.width + if (rightToLeft) 0f else gap
            }
            y = mainTop + mainBaseline + mainDescent + readingBaseline + readingDescent +
                (if (paired) dp(LyricMotion.pronunciationRowPaddingDp) else 0f)
            val breaks = hardBreaksAfter?.get(end - 1) ?: 0
            if (breaks > 0) y += (if (end == columns.size) breaks else breaks - 1) * mainPaint.fontSpacing
            start = end
        }
        val bodyFeather = sweepFeather ?: if (inlineBody) (mainPaint.descent() - mainPaint.ascent()) * WORD_FADE_WIDTH else null
        val sweep = cells?.let { buildSweep(tokens, it, bodyFeather, inlineBody) }
        val readingSweep = readingCells?.let {
            val paint = checkNotNull(readingPaint)
            buildSweep(tokens, it, (paint.descent() - paint.ascent()) * WORD_FADE_WIDTH)
        }
        when {
            backing && pronunciation -> backingReadingSweep = sweep
            pronunciation -> mainReadingSweep = sweep
            backing -> backingSweep = sweep
            else -> mainSweep = sweep
        }
        if (paired) {
            if (backing) backingReadingSweep = readingSweep else mainReadingSweep = readingSweep
        }
        return y
    }

    private fun wordRowEnds(
        columns: List<SpanColumn>, source: String, available: Int, hard: IntArray?,
        timed: Boolean, paired: Boolean, flow: LyricFlow,
    ): List<Int> {
        val count = columns.size
        if (hard == null && columns.sumOf { it.width.toDouble() + it.gap } - columns.last().gap <= available) {
            return listOf(count)
        }
        val rules = breaksFor(source)
        val ends = IntArray(count) { columns[it].sourceEnd }
        val gaps = FloatArray(count) { columns[it].gap }
        val heights = IntArray(count) { columns[it].main.lineCount }
        fun plan(widths: FloatArray): List<Int> {
            val seams = BooleanArray(count) { true }
            var start = 0
            while (start < count) {
                var end = start
                var groupWidth = widths[end]
                while (end < columns.lastIndex && columns[end].grouped) {
                    groupWidth += gaps[end] + widths[end + 1]
                    end++
                }
                if (end > start && groupWidth <= available) seams.fill(false, start, end)
                start = end + 1
            }
            return rules.plan(ends, widths, gaps, available.toFloat(), flow, protectedPhrases,
                seams, hard, heights, timedTokenAt = if (timed) ({ columns[it].token }) else null)
        }
        // Keep the primary text's breaks (including Ruby). A wider annotation can
        // consume spare space, but it must not rebalance a row that still fits.
        if (paired && columns.any { it.width > it.bodyWidth } &&
            (hard != null || columns.sumOf { it.bodyWidth.toDouble() + it.gap } - columns.last().gap > available)) {
            val primary = plan(FloatArray(count) { columns[it].bodyWidth })
            var start = 0
            val fits = primary.all { end ->
                var width = 0.0
                for (i in start until end) {
                    width += columns[i].width
                    if (i > start) width += gaps[i - 1]
                }
                start = end
                width <= available
            }
            if (fits) return primary
        }
        return plan(FloatArray(count) { columns[it].width })
    }

    private fun startAlignedReadingLeft(
        reading: StaticLayout,
        columnLeft: Float,
        column: SpanColumn,
        rightToLeft: Boolean,
    ): Float {
        val columnEdge = columnLeft + if (rightToLeft) column.width else 0f
        val text = reading.text
        val readingEdge = if (reading.lineCount == 1 && (isSpace(text.first()) || isSpace(text.last()))) {
            // Measure the visible edge without changing the column width or wrap points.
            val start = text.indexOfFirst { !isSpace(it) }
            val end = text.indexOfLast { !isSpace(it) } + 1
            reading.getSelectionPath(start, end, glyphPath)
            glyphPath.computeBounds(glyphBounds, true)
            if (rightToLeft) glyphBounds.right else glyphBounds.left
        } else {
            if (rightToLeft) reading.width.toFloat() else 0f
        }
        return columnEdge - readingEdge * column.scale
    }

    private fun alignedAnnotationLeft(
        mainLayout: StaticLayout,
        mainLeft: Float,
        annotation: StaticLayout,
        columnLeft: Float,
        columnWidth: Float,
        scale: Float,
        padding: Float,
        fallbackLeft: Float,
    ): Float {
        if (mainLayout.lineCount != 1 || annotation.lineCount != 1) return fallbackLeft
        val source = mainLayout.text
        val target = annotation.text
        if (!hasInlineAlignmentEdges(source) && !hasInlineAlignmentEdges(target)) return fallbackLeft

        val sourceStart = source.indexOfFirst { !isSpace(it) }
        val sourceEnd = source.indexOfLast { !isSpace(it) } + 1
        val targetStart = target.indexOfFirst { !isSpace(it) }
        val targetEnd = target.indexOfLast { !isSpace(it) } + 1
        val sourceCenter = letterCenter(mainLayout, sourceStart, sourceEnd)
        val targetCenter = letterCenter(annotation, targetStart, targetEnd)

        // Preserve both insets when the annotation shifts toward the body text.
        annotation.getSelectionPath(targetStart, targetEnd, glyphPath)
        glyphPath.computeBounds(glyphBounds, true)
        val columnCenter = columnLeft + columnWidth / 2f
        val centeredAnnotation = columnCenter - glyphBounds.centerX() * scale
        val room = ((columnWidth - glyphBounds.width() * scale) / 2f - padding * scale).coerceAtLeast(0f)
        val aligned = mainLeft + (sourceCenter - targetCenter) * scale
        return centeredAnnotation + (aligned - centeredAnnotation).coerceIn(-room, room)
    }

    private fun hasInlineAlignmentEdges(text: CharSequence): Boolean =
        text.isNotEmpty() && (
            isInlineAlignmentEdge(Character.codePointAt(text, 0)) ||
                isInlineAlignmentEdge(Character.codePointBefore(text, text.length))
        )

    private fun letterCenter(layout: StaticLayout, start: Int, end: Int): Float {
        val text = layout.text
        var left = start
        var right = end
        if (left < right &&
            (isInlineAlignmentEdge(Character.codePointAt(text, left)) ||
                isInlineAlignmentEdge(Character.codePointBefore(text, right))) &&
            inlineAlignmentLetter.containsMatchIn(text)
        ) {
            while (left < right) {
                val codePoint = Character.codePointAt(text, left)
                if (!isInlineAlignmentEdge(codePoint)) break
                left += Character.charCount(codePoint)
            }
            while (left < right) {
                val codePoint = Character.codePointBefore(text, right)
                if (!isInlineAlignmentEdge(codePoint)) break
                right -= Character.charCount(codePoint)
            }
        }
        // Use the laid-out advances, including the selected font and tracking.
        layout.getSelectionPath(left, right, glyphPath)
        glyphPath.computeBounds(glyphBounds, true)
        return glyphBounds.centerX()
    }

    // Open a new visual line before sliding words across it. On collapse,
    // restore columns first so the moving letters do not cross other ink.
    private fun reflowRemaining(now: Long, vertical: Boolean): Float {
        if (reflowStart < 0L || reduceMotion || motionPaused) return 0f
        val elapsed = now - reflowStart
        val t = when {
            wrapDirection == 0 -> return 1f - AmllWordMotion.rowEase(LyricMotion.fraction(elapsed, 280L))
            wrapDirection > 0 -> if (vertical) LyricMotion.fraction(elapsed, 220L)
                else LyricMotion.fraction(elapsed - 150, 190L)
            vertical -> LyricMotion.fraction(elapsed - 110, 175L)
            else -> LyricMotion.fraction(elapsed, 150L)
        }
        return 1f - t * t * (3f - 2f * t)
    }

    // Match retained cells in source order, including repeated words. Never
    // keep the previous layout or a second copy of the glyph textures alive.
    private fun placeRetainedCells(previous: List<Block>, now: Long) {
        val dx = reflowRemaining(now, false)
        val dy = reflowRemaining(now, true)
        reflowStart = -1L
        wrapDirection = 0
        var index = 0
        for (block in blocks) {
            val old = previous.getOrNull(index)
            if (old == null || block.translation != old.translation || block.pronunciation != old.pronunciation) {
                block.entering = block.translation || block.pronunciation
                if (block.entering) reflowStart = now
                continue
            }
            index++
            if (block.backing != old.backing || block.text != old.text) continue
            block.reflowX = old.x + old.reflowX * dx - block.x
            block.reflowY = old.y + old.reflowY * dy - block.y
            if (block.reflowX != 0f || block.reflowY != 0f) reflowStart = now
            if (abs(block.reflowY) >= block.paint.textSize && !block.translation && !block.pronunciation) {
                wrapDirection = if (block.reflowY < 0f) 1 else -1
            }
        }
    }

    private fun build(width: Int) {
        val previous = if (animateReflow && width == this.width) blocks.filter {
            (!it.translation || showTranslation) && (!it.pronunciation || showPronunciation)
        } else null
        animateReflow = false
        builtWidth = width
        prewarmed = false
        releaseGlyphTextures()
        blocks.clear()
        mainSweep = null
        backingSweep = null
        mainReadingSweep = null
        backingReadingSweep = null
        foregroundPivotX = 0f
        foregroundPivotY = 0f
        val model = line
        val defaultEdgePx = dp(if (isStatic) 24f else LyricMotion.karaokeContentInsetDp)
        var leftInset = typography.leftContentInsetDp?.let(::dp) ?: defaultEdgePx
        var rightInset = typography.rightContentInsetDp?.let(::dp) ?: defaultEdgePx
        val availableWidth = width.toFloat().coerceAtLeast(1f)
        val requestedInsets = leftInset + rightInset
        if (requestedInsets > availableWidth - 1f) {
            val scale = (availableWidth - 1f).coerceAtLeast(0f) / requestedInsets
            leftInset *= scale
            rightInset *= scale
        }
        val usable = (width - leftInset - rightInset).toInt().coerceAtLeast(1)
        val duetRightAligned = model?.duetRightAligned
        val wordRightAligned = if (isWord && model != null) {
            duetRightAligned ?: startsRtl(model.main.text.ifBlank { model.main.originalText() })
        } else false
        val available = if (model?.narrow == true && duetRightAligned != null) {
            // The width fraction applies inside the row margins, before text padding.
            val margin = dp(KARAOKE_ROW_MARGIN_DP)
            ((width - 2 * margin) * .85f - (leftInset - margin) - (rightInset - margin))
                .roundToInt().coerceAtLeast(1)
        } else usable
        val x = if (duetRightAligned == true) width - rightInset - available else leftInset
        val rowMargin = dp(KARAOKE_ROW_MARGIN_DP)
        val frameLeft = x - (leftInset - rowMargin)
        val frameRight = x + available + (rightInset - rowMargin)
        var y = if (isStatic) 0f else dp(LyricMotion.karaokeRowTopPaddingDp)
        val hasLeadingBackground = backgroundAbove && hasBackground && !interlude
        val renderBackgroundAbove = hasLeadingBackground && backgroundVisible && model != null
        backgroundAboveHeightPx = 0f
        backgroundContentHeightPx = 0f

        fun addText(
            text: String, size: Float, backing: Boolean,
            weight: Int = 700, translation: Boolean = false, pronunciation: Boolean = false,
            writerCredit: Boolean = false, attribution: Boolean = false,
            rightAligned: Boolean? = null, readingPrimary: Boolean = false, layoutAlignment: Boolean? = duetRightAligned,
        ) {
            if (text.isBlank()) return
            val paint = lyricPaint(size, weight, customize = !writerCredit && !attribution).apply {
                if (translation || pronunciation) letterSpacing = when {
                    isStatic -> LyricMotion.staticAnnotationTrackingEm
                    backing -> LyricMotion.backgroundAnnotationTrackingEm
                    else -> LyricMotion.mainAnnotationTrackingEm
                }
            }
            val staticMain = isStatic && line != null && !translation && !pronunciation && !backing
            val badgeWidth = if (attribution) dp(18f).roundToInt() else 0
            val textWidth = (available - badgeWidth).coerceAtLeast(1)
            val flow = when {
                translation -> LyricFlow.TRANSLATION
                pronunciation || readingPrimary -> LyricFlow.READING
                else -> LyricFlow.MAIN
            }
            val layoutText = if (writerCredit || attribution) LyricTextAutospace.apply(text).layoutText()
                else balancePlainLyric(text, paint, textWidth, flow)
            val layout = plannedLayout(text, layoutText, paint, textWidth, layoutAlignment, staticMain)
            val textX = x + if (attribution && layoutDirection != LAYOUT_DIRECTION_RTL) badgeWidth else 0
            val block = Block(layout.text.toString(), paint, layout, textX, y, rightAligned = rightAligned).apply {
                this.backing = backing
                this.translation = translation
                this.pronunciation = pronunciation
                this.writerCredit = writerCredit
                this.attribution = attribution
            }
            blocks += block
            y += layout.height
        }

        fun addVoice(voice: LyricVoice, backing: Boolean) {
            val voiceTop = y
            val display = presentVoice(voice)
            val original = voice.text.ifBlank { voice.originalText() }
            val voiceRightAligned = duetRightAligned ?: if (isStatic) {
                Bidi(original, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseLevel == 1
            } else startsRtl(original)
            val rightAligned = when {
                display.promoted -> voiceRightAligned
                isWord -> wordRightAligned
                else -> voiceRightAligned
            }
            val mainSize = resolvedMainTextSize(backing)
            val layoutAlignment = if (display.promoted) rightAligned else duetRightAligned
            if (display.timed || display.tokens.any { it.ruby.isNotEmpty() }) {
                y = addWordVoice(display.tokens, mainSize, backing, layoutAlignment, x, y, available,
                    display.paired, display.timed, promotedOriginal = voice.tokens.takeIf { display.promoted })
            } else {
                addText(display.text, mainSize, backing, mainWeight(backing),
                    rightAligned = rightAligned, readingPrimary = display.promoted, layoutAlignment = layoutAlignment)
            }
            val staticAnnotationMargin = if (backing) LyricMotion.staticBackgroundAnnotationMarginDp
                else LyricMotion.staticAnnotationMarginDp
            val annotationWeight = if (isStatic) 500 else 700
            if (showTranslation && voice.hasDistinctTranslation()) {
                val size = resolvedTranslationTextSize(backing)
                val margin = when {
                    isStatic -> staticAnnotationMargin
                    backing -> LyricMotion.backgroundTranslationMarginDp
                    else -> LyricMotion.karaokeTranslationMarginDp
                }
                y += dp(margin)
                addText(voice.translation, size, backing,
                    annotationWeight, translation = true, rightAligned = rightAligned)
            }
            if (display.annotation.isNotBlank()) {
                val size = resolvedPronunciationTextSize(backing)
                if (isStatic) y += dp(staticAnnotationMargin)
                addText(display.annotation, size, backing, annotationWeight, pronunciation = true,
                    rightAligned = rightAligned, layoutAlignment = layoutAlignment)
                if (isWord) y += dp(LyricMotion.pronunciationRowPaddingDp)
            }
            if (backing) {
                backingPivotY = (voiceTop + y) / 2f
                backingWrapperPivotY = if (renderBackgroundAbove) y else voiceTop
                backingPivotX = if (isWord) {
                    if (wordRightAligned) frameRight else frameLeft
                } else x + if (rightAligned) available else 0
            }
        }

        if (renderBackgroundAbove) {
            val topBeforeBackground = y
            val padding = sp(resolvedMainTextSize(backing = true)) * .2f
            y += padding
            addVoice(model.background, backing = true)
            y += padding
            backingWrapperPivotY = y
            backgroundAboveHeightPx = y - topBeforeBackground
            backgroundContentHeightPx = backgroundAboveHeightPx
        }
        if (hasLeadingBackground && model != null) {
            // The leading harmony stays in the flex column when its own height collapses.
            y += sp(resolvedMainTextSize(backing = false)) * .3f
        }
        val foregroundTop = y
        when {
            interlude -> y += dp(36f)
            model != null -> addVoice(model.main, backing = false)
            else -> {
                val size = if (isStatic) typography.scaleTextSize(LyricMotion.staticCreditsSp, baseMainTextSize()) else 22f
                y += addWriterCredits(credits, size, available, x, y)
                if (!isStatic && creditsAttribution.isNotBlank()) {
                    if (credits.isNotBlank()) y += sp(22f)
                    addText(creditsAttribution, 15f, backing = false,
                        weight = 400, attribution = true)
                }
            }
        }
        if (!isStatic && model != null) {
            val mainRightAligned = if (isWord) wordRightAligned else
                duetRightAligned ?: startsRtl(model.main.text.ifBlank { model.main.originalText() })
            foregroundPivotX = if (mainRightAligned) frameRight else frameLeft
            foregroundPivotY = (foregroundTop + y) / 2f
        }
        val bottomPadding = dp(if (isStatic) 4f else LyricMotion.karaokeRowBottomPaddingDp)
        val mainBottom = y
        collapsedContentHeight = (mainBottom + bottomPadding - backgroundAboveHeightPx).roundToInt()
        expandedContentHeight = if (!interlude && model != null && hasBackground && backgroundVisible &&
            !renderBackgroundAbove) {
            val mainBlockCount = blocks.size
            if (!isStatic || mainBlockCount > 0) y += dp(if (isStatic) 8f else 22f)
            addVoice(model.background, backing = true)
            if (isStatic && blocks.size == mainBlockCount) collapsedContentHeight else (y + bottomPadding).roundToInt()
        } else if (renderBackgroundAbove) {
            (y + bottomPadding).roundToInt()
        } else collapsedContentHeight
        if (!renderBackgroundAbove && expandedContentHeight != collapsedContentHeight) {
            backgroundContentHeightPx = (expandedContentHeight - collapsedContentHeight).toFloat()
        }
        if (previous != null) placeRetainedCells(previous, SystemClock.uptimeMillis()) else reflowStart = -1L
        if (isStatic) applyStaticColors()
        effectInkOutset = blocks.maxOfOrNull { it.paint.textSize * INK_OVERFLOW_EM } ?: 0f
        mainGlowStart = Double.POSITIVE_INFINITY
        backingGlowStart = Double.POSITIVE_INFINITY
        mainGlowEnd = 0.0
        backingGlowEnd = 0.0
        for (block in blocks) {
            for (band in block.bands) {
                for (glyph in band.glyphs) {
                    val emphasis = glyph.emphasis ?: continue
                    if (!glyph.ink.hasHalo) continue
                    val start = emphasis.timing.delayForCharacter(glyph.index)
                    val end = start + emphasis.timing.durationMs
                    if (block.backing) {
                        backingGlowStart = minOf(backingGlowStart, start)
                        backingGlowEnd = maxOf(backingGlowEnd, end)
                    } else {
                        mainGlowStart = minOf(mainGlowStart, start)
                        mainGlowEnd = maxOf(mainGlowEnd, end)
                    }
                }
            }
        }
        // XBG is first measured on expansion. Send its final glyph shapes to
        // the worker during layout, before the first visible draw needs them.
        if (backingTargetVisible && backingMotionActive && backingAlphaFrom == 0f) {
            (parent as? NativeLyricsView)?.prewarmBacking(this)
        }
        applyRowEffectProperties()
        updateContentDescription()

    }

    private fun applyStaticColors() {
        for (block in blocks) {
            if (block.translation || block.pronunciation) {
                block.paint.color = if (block.backing) LyricMotion.staticBackgroundAnnotationColor
                    else LyricMotion.staticAnnotationColor
            } else {
                block.paint.alpha = when {
                    block.writerCredit -> LyricMotion.secondaryTextAlpha
                    block.backing -> LyricMotion.staticBackgroundAlpha
                    else -> LyricMotion.staticMainAlpha
                }
            }
        }
    }

    private fun addWriterCredits(text: String, size: Float, available: Int, x: Float, y: Float): Int {
        if (text.isBlank()) return 0
        val styled = android.text.SpannableString(text)
        val prefixEnd = text.indexOf('：').takeIf { it >= 0 }?.plus(1) ?: 0
        if (prefixEnd > 0) styled.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, prefixEnd,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val paint = lyricPaint(size, 400, customize = false)
        val layout = textLayout(styled, paint, available)
        blocks += Block(text, paint, layout, x, y).apply { writerCredit = true }
        return layout.height
    }

    @Suppress("DEPRECATION")
    private fun buildTimedCell(
        block: Block,
        token: LyricToken,
        emphasis: Emphasis?,
        groupIndex: Int,
        floating: Boolean,
    ) {
        val layout = block.layout
        val text = layout.text.toString()
        val divide = floating && (emphasis != null ||
            (token.pronunciation.isNotBlank() && AmllWordMotion.isAmllCjk(token.text)))
        val individual = divide || LyricTextAutospace.GAP_CHAR in text
        val iterator = if (individual) BreakIterator.getCharacterInstance().apply { setText(text) } else null
        var index = 0
        for (row in 0 until layout.lineCount) {
            val band = Band(layout.getLineTop(row).toFloat(), layout.getLineBottom(row).toFloat(),
                layout.getLineBaseline(row).toFloat())
            block.bands += band
            var at = layout.getLineStart(row)
            var limit = layout.getLineVisibleEnd(row)
            while (limit > at && isSpace(text[limit - 1])) limit--
            var runEnd = at
            while (at < limit) {
                val codePoint = text.codePointAt(at)
                if (codePoint == LyricTextAutospace.GAP_CHAR.code || Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
                    at += Character.charCount(codePoint)
                    continue
                }
                val rtl = layout.isRtlCharAt(at)
                if (at >= runEnd) runEnd = textRunEnd(layout, text, at, limit, rtl)
                val end = if (iterator == null) runEnd else {
                    val boundary = iterator.following(at)
                    if (boundary > at) minOf(boundary, runEnd) else runEnd
                }
                layout.getSelectionPath(at, end, glyphPath)
                if (row + 1 < layout.lineCount && end == layout.getLineStart(row + 1)) {
                    // A soft-wrap selection also covers the blank edges of both lines.
                    glyphLineClip.rewind()
                    glyphLineClip.addRect(
                        layout.getLineLeft(row), band.top, layout.getLineRight(row), band.bottom, Path.Direction.CW,
                    )
                    glyphPath.op(glyphLineClip, Path.Op.INTERSECT)
                }
                glyphPath.computeBounds(glyphBounds, true)
                val animated = token.isTimed && floating
                val shadowRadius = (emphasis?.timing?.blur ?: 0f) * .3f * block.paint.textSize
                val ink = glyphInk.get(
                    text, at, end, rtl, block.paint, glyphBounds.left, glyphBounds.width(),
                    band.top, band.bottom, band.baseline, shadowRadius,
                )
                val glyph = Glyph(glyphBounds.left, glyphBounds.width(),
                    emphasis, groupIndex + index, animated,
                    token.begin.toDouble(), (token.end - token.begin).toDouble(), ink)
                band.glyphs += glyph
                index++
                at = end
            }
            if (band.glyphs.isNotEmpty()) {
                val left = band.glyphs.minOf { it.x }
                val right = band.glyphs.maxOf { it.x + it.width }
                band.inkBounds = InkBounds(left, (right - left).coerceAtLeast(1f))
            }
        }
    }

    private fun textRunEnd(layout: StaticLayout, text: String, start: Int, limit: Int, rtl: Boolean): Int {
        var end = start + Character.charCount(text.codePointAt(start))
        while (end < limit && text[end] != LyricTextAutospace.GAP_CHAR && layout.isRtlCharAt(end) == rtl) {
            end += Character.charCount(text.codePointAt(end))
        }
        return end
    }

    private fun buildSweep(
        tokens: List<LyricToken>, cells: Array<TimedCell?>, featherOverride: Float?, inlineBody: Boolean = false,
    ): LyricSweepTrack? {
        val first = tokens.indexOfFirst { it.isTimed && it.text.isNotBlank() }
        if (first < 0) return null
        val words = ArrayList<LyricSweepTrack.Word>()
        var wordIndex = first
        var widths = ArrayList<Float>()
        var segments = emptyList<LyricSweepTrack.Segment>()
        var distance = 0f
        fun appendWord() {
            val token = tokens[wordIndex]
            // The ordinary track also absorbs nearby untimed punctuation into this word.
            val trailingWidth = if (segments.isEmpty()) 0f else
                widths.sum() - segments.sumOf { it.width.toDouble() }.toFloat()
            val timedParts = if (trailingWidth > 0f) {
                segments.dropLast(1) + segments.last().let { it.copy(width = it.width + trailingWidth) }
            } else segments
            words += LyricSweepTrack.Word(token.begin, token.end, widths, timedParts)
        }
        for (index in cells.indices) {
            val token = tokens[index]
            if (index > wordIndex && token.isTimed && token.text.isNotBlank()) {
                appendWord()
                wordIndex = index
                widths = ArrayList()
                segments = emptyList()
            }
            val cell = cells[index] ?: continue
            cell.distance = distance
            distance += cell.width
            // AMLL subdivides CJK carrying inline romanization into equal time slices
            // with measured character advances. Ordinary words use one time slice.
            if (cell.ruby != null && index == wordIndex) {
                if (cell.width > 0f) {
                    widths.add(cell.width)
                    segments = rubySweepSegments(cell, cell.ruby, token)
                }
            } else if (inlineBody && token.pronunciation.isNotBlank() && AmllWordMotion.isAmllCjk(token.text)) {
                for ((band, bounds) in cell.main.bands.zip(cell.mainBounds)) {
                    if (bounds.width <= 0f) continue
                    var previousEdge = 0f
                    for (glyph in band.glyphs.sortedBy { it.x }) {
                        val edge = (glyph.x + glyph.width - bounds.left) * cell.main.scaleX
                        if (edge > previousEdge) {
                            widths.add(edge - previousEdge)
                            previousEdge = edge
                        }
                    }
                }
            } else if (cell.width > 0f) {
                if (tokens[index].isTimed || widths.isEmpty()) widths.add(cell.width)
                else widths[widths.lastIndex] += cell.width
            }
        }
        appendWord()
        val feather = featherOverride ?: cells[first]?.main?.paint?.let {
            (it.descent() - it.ascent()) * WORD_FADE_WIDTH
        } ?: 0f
        val track = LyricSweepTrack.compile(words, feather) ?: return null
        for (index in cells.indices) {
            val cell = cells[index] ?: continue
            if (cell.width <= 0f) continue
            val token = tokens[index]
            projectSweep(cell, track, featherOverride,
                inlineCjk = inlineBody && token.pronunciation.isNotBlank() && AmllWordMotion.isAmllCjk(token.text))
        }
        return track
    }

    private fun rubySweepSegments(cell: TimedCell, ruby: Block, token: LyricToken): List<LyricSweepTrack.Segment> {
        val timings = token.ruby.map { note ->
            val begin = note.begin
            val end = note.end
            if (begin != null && end != null && end > begin) begin..end else null
        }
        if (timings.all { it == null }) return emptyList()
        val unitCount = ruby.text.length
        val rubyBounds = ruby.bands.singleOrNull()?.inkBounds?.takeIf { it.width > 0f }
        val physical = rubyBounds != null && ruby.layout.getParagraphDirection(0) == Layout.DIR_LEFT_TO_RIGHT
        var offset = 0
        var previousEdge = 0f
        val advances = token.ruby.mapIndexed { index, note ->
            offset += note.text.length
            val edge = when {
                index == token.ruby.lastIndex -> cell.width
                physical && cell.sharesColumn -> (ruby.x - cell.columnLeft + ruby.layout.getPrimaryHorizontal(offset) * ruby.scaleX)
                    .coerceIn(previousEdge, cell.width)
                physical -> with(checkNotNull(rubyBounds)) {
                    (cell.width * (ruby.layout.getPrimaryHorizontal(offset) - left) / width)
                        .coerceIn(previousEdge, cell.width)
                }
                else -> cell.width * offset / unitCount
            }
            (edge - previousEdge).also { previousEdge = edge }
        }

        val result = ArrayList<LyricSweepTrack.Segment>(timings.size)
        var time = token.begin
        var index = 0
        while (index < timings.size) {
            val authored = timings[index]
            if (authored != null) {
                val start = authored.first.coerceIn(time, token.end)
                val end = authored.last.coerceIn(start, token.end)
                if (advances[index] > 0f) result += LyricSweepTrack.Segment(start, end, advances[index])
                time = end
                index++
                continue
            }
            // Lay out an untimed run in the room available before the next authored note.
            var next = index + 1
            while (next < timings.size && timings[next] == null) next++
            val end = (timings.getOrNull(next)?.first ?: token.end).coerceIn(time, token.end)
            val duration = end - time
            val runWidth = (index until next).sumOf { advances[it].toDouble() }
            var covered = 0.0
            var start = time
            while (index < next) {
                val width = advances[index++]
                if (width <= 0f) continue
                covered += width
                val boundary = time + (duration * covered / runWidth).roundToLong()
                result += LyricSweepTrack.Segment(start, boundary, width)
                start = boundary
            }
            time = end
        }
        return result
    }

    private fun projectSweep(cell: TimedCell, track: LyricSweepTrack, featherOverride: Float?, inlineCjk: Boolean) {
        val main = cell.main
        val firstBand = main.bands.first()
        // Each AMLL word mask gets a feather half the body line box's height.
        val feather = featherOverride ?: if (cell.sharesColumn) {
            (main.paint.descent() - main.paint.ascent()) * WORD_FADE_WIDTH
        } else (firstBand.bottom - firstBand.top) * WORD_FADE_WIDTH
        val characterCount = main.bands.sumOf { it.glyphs.size }.coerceAtLeast(1)
        var distanceBefore = cell.distance
        for (index in main.bands.indices) {
            val band = main.bands[index]
            val bounds = cell.mainBounds[index]
            if (bounds.width <= 0f) continue
            val origin = if (cell.sharesColumn) (cell.columnLeft - main.x) / main.scaleX else bounds.left
            val bandWidth = bounds.width * main.scaleX
            band.sweep = LyricSweepBand(origin, distanceBefore, feather, main.scaleX)
            if (inlineCjk) {
                for (glyph in band.glyphs) {
                    // Only the ordinary float follows the mask. Emphasis has its own word timing.
                    if (glyph.emphasis != null) continue
                    val distance = distanceBefore + (glyph.x - origin) * main.scaleX
                    glyph.liftDuration /= characterCount
                    track.firstTimeAt(distance, feather)?.let { liftStart ->
                        glyph.liftStart = maxOf(glyph.liftStart, liftStart)
                    }
                }
            }
            distanceBefore += bandWidth
        }

        cell.ruby?.let { projectAnnotationSweep(cell, it, feather) }
    }

    private fun projectAnnotationSweep(cell: TimedCell, ruby: Block, feather: Float) {
        if (cell.sharesColumn) {
            val origin = (cell.columnLeft - ruby.x) / ruby.scaleX
            ruby.bands.single().sweep = LyricSweepBand(origin, cell.distance, feather, ruby.scaleX)
            return
        }
        val rubyWidth = ruby.bands.sumOf { it.inkBounds.width.toDouble() }.toFloat()
        if (rubyWidth <= 0f) return
        // Ruby keeps the entire base interval, including authored slices, even
        // when the annotation is wider than its base or wraps into several bands.
        val rubyScale = cell.width / rubyWidth
        var rubyStart = cell.distance
        for (band in ruby.bands) {
            val bounds = band.inkBounds
            if (bounds.width <= 0f) continue
            band.sweep = LyricSweepBand(bounds.left, rubyStart, feather, rubyScale)
            rubyStart += bounds.width * rubyScale
        }
    }

    override fun draw(canvas: Canvas) {
        if (!usesExpandedRowEffect) {
            // Record row content independently of the platform alpha property. Skipping
            // here can retain an empty hardware display list when the row becomes visible.
            super.draw(canvas)
            return
        }
        // Like AMLL's overflow-clip-margin, this affects the paint box only.
        // Include the blur kernel as well so a fading lyric can keep its glow.
        val outset = inkOutsetPx
        val contentBottom = if (backingOverflows) maxOf(height, expandedContentHeight) else height
        if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated) {
            traced("LyricKt.rowEffectRecord") {
                val layer = effectLayer ?: RowEffectLayer().also { effectLayer = it }
                val recording = layer.begin(width, contentBottom, outset, wrapperOpacity)
                try {
                    super.draw(recording)
                } finally {
                    layer.end()
                }
                layer.draw(canvas)
            }
        } else {
            traced("LyricKt.rowEffectSoftware") {
                val layer = canvas.saveLayerAlpha(-outset.toFloat(), -outset.toFloat(),
                    (width + outset).toFloat(), (contentBottom + outset).toFloat(),
                    (255f * wrapperOpacity).roundToInt())
                super.draw(canvas)
                canvas.restoreToCount(layer)
            }
        }
    }

    @RequiresApi(31)
    private class RowEffectLayer {
        private val node = RenderNode("LyricKt.rowEffects")

        fun setBlur(effect: RenderEffect?) {
            node.setRenderEffect(effect)
        }

        fun begin(width: Int, height: Int, outset: Int, opacity: Float): Canvas {
            node.setPosition(-outset, -outset, width + outset, height + outset)
            node.alpha = opacity
            return node.beginRecording().apply { translate(outset.toFloat(), outset.toFloat()) }
        }

        fun end() = node.endRecording()
        fun draw(canvas: Canvas) = canvas.drawRenderNode(node)
        fun clear() {
            if (node.hasDisplayList()) node.discardDisplayList()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (interlude) return
        traced("LyricKt.inkDraw") { drawLyric(canvas) }
    }

    private inline fun traced(section: String, block: () -> Unit) {
        val tracing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled()
        if (tracing) Trace.beginSection(section)
        try {
            block()
        } finally {
            if (tracing) Trace.endSection()
        }
    }

    private fun drawLyric(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        updateBackingMotion(now)
        val expandingBacking = backgroundVisible && (!backingTargetVisible || backgroundSlide.moving())
        val focus = if (isStatic) 1f else currentAlpha(now)
        // Keep the harmony's reversible fade, but its visible opacity cannot
        // get ahead of the delayed focus spring or flash on a second tap.
        val backingAlpha = minOf(currentBackingAlpha(now), focus * focus)
        val reveal = currentBackingReveal(now)
        // Match the leading harmony's visual reveal to the space it takes in the list.
        if (backgroundAbove && backgroundVisible && contentHeight(reveal) != measuredHeight) {
            onContentLayoutChanged()
            requestLayout()
        }
        val backingWrapperScale = .8f + .2f * reveal
        val backingScale = backingLineScale.current(now)
        val backingSlide = backgroundSlide.current(now)
        val backingTranslation = backingSlide / 100f * backgroundContentHeightPx
        // Timed plain text gets its emphasis from the row opacity, including Ruby glyphs.
        val lineTimed = !isWord && !isStatic
        val mainPalette = LyricSweepPalette(mainInk.sample(now), backing = false, solid = lineTimed,
            focus = focus, highlight = mainWordBrightness.sample(now))
        val backingPalette = LyricSweepPalette(backingInk.sample(now), backing = true, solid = lineTimed,
            highlight = backingWordBrightness.sample(now))
        val mainTime = mainRetirement?.sweepAt(now) ?: sweepPosition
        val backingTime = backingRetirement?.sweepAt(now) ?: sweepPosition
        // A harmony can finish well before (or after) the lead. Evaluate the
        // shared return once per voice, even when it wraps over several lines.
        val mainRise = minOf(mainRetirement?.mediaTime ?: position, mainSweep?.vocalEnd ?: Long.MAX_VALUE)
        val backingRise = minOf(backingRetirement?.mediaTime ?: position, backingSweep?.vocalEnd ?: Long.MAX_VALUE)
        fun remainingLift(rise: Long, exit: WordRetirement?): Float {
            val elapsed = if (exit == null) position - rise
                else exit.mediaTime - rise + (now - exit.startedAt).coerceAtLeast(0L)
            return LyricMotion.remainingLift(elapsed, motionScale)
        }
        val mainLift = if (emphasized || mainRetirement != null) remainingLift(mainRise, mainRetirement) else 0f
        val backingLift = if (backingHighlighted || backingRetirement != null) remainingLift(backingRise, backingRetirement) else 0f
        val sampleMain = !lineTimed && mainPalette.needsSweep
        val sampleBacking = !lineTimed && backingAlpha > 0f && backingPalette.needsSweep
        val mainSample = if (sampleMain) mainSweep?.sample(mainTime, mainRetirement?.anticipate ?: anticipateGaps) else null
        val mainReadingSample = if (sampleMain) mainReadingSweep?.sample(mainTime, follow = mainSample) else null
        val backingSample = if (sampleBacking) backingSweep?.sample(backingTime, backingRetirement?.anticipate ?: anticipateGaps) else null
        val backingReadingSample = if (sampleBacking) backingReadingSweep?.sample(backingTime, follow = backingSample) else null
        val scale = if (isStatic) 1f else currentScale(now)
        // Match the upper XBG's spring-driven margin. Its fade is independent of geometry.
        val backgroundAboveShift = -backgroundAboveHeightPx * (1f - reveal)
        val saved = canvas.save()
        val wordContainerMode = !isStatic && line != null
        var activeVoiceBacking: Boolean? = null
        var activeVoiceSaved = saved
        fun switchVoice(backing: Boolean) {
            if (activeVoiceBacking == backing) return
            if (activeVoiceBacking != null) canvas.restoreToCount(activeVoiceSaved)
            activeVoiceBacking = backing
            activeVoiceSaved = canvas.save()
            if (backing) {
                // Keep the fading lower voice drawable after its layout slot is released.
                val backingBottom = maxOf(height, expandedContentHeight) + effectInkOutset
                if (expandingBacking) canvas.clipRect(-effectInkOutset, -effectInkOutset,
                    width + effectInkOutset, backingBottom)
                if (backingAlpha < 1f) canvas.saveLayerAlpha(-effectInkOutset, -effectInkOutset,
                    width + effectInkOutset, backingBottom,
                    (255 * backingAlpha).roundToInt())
                canvas.translate(0f, backingTranslation + backgroundAboveShift)
                if (wordContainerMode) {
                    canvas.scale(backingWrapperScale, backingWrapperScale, backingPivotX, backingWrapperPivotY)
                    canvas.scale(backingScale, backingScale, backingPivotX, backingPivotY)
                }
            } else if (wordContainerMode) {
                canvas.translate(0f, backgroundAboveShift)
                canvas.scale(scale, scale, foregroundPivotX, foregroundPivotY)
            }
        }
        val reflowX = reflowRemaining(now, false)
        val reflowY = reflowRemaining(now, true)
        val owner = if (hasVisibleAnnotations) parent as? NativeLyricsView else null
        // A long translation can be taller than the space initially available
        // above the next row. Only reveal the new text once it actually fits.
        val opening = owner != null && reflowStart >= 0L && now - reflowStart < 700L && !reduceMotion && !motionPaused
        val next = if (opening) owner.getChildAt(owner.indexOfChild(this) + 1) else null
        val room = if (next == null) Float.POSITIVE_INFINITY else next.y - y
        val revealText = if (opening && wrapDirection > 0)
            LyricMotion.fraction(now - reflowStart - 165L, 150L) else 1f
        var reflowing = reflowX > 0f || reflowY > 0f
        var hasRetiringMotion = false
        for (blockIndex in blocks.indices) {
            val block = blocks[blockIndex]
            if (block.backing) {
                if (!backgroundVisible || backingAlpha <= 0f) continue
            }
            var opacity = when {
                block.translation -> owner?.translationOpacity ?: 1f
                block.pronunciation -> owner?.readingOpacity ?: 1f
                else -> 1f
            }
            if (opening && block.entering) {
                val free = room - block.y - block.layout.height
                val available = minOf(revealText, (free / dp(10f)).coerceIn(0f, 1f))
                if (available < 1f) reflowing = true
                opacity *= available
            }
            if (opacity <= 0f) continue
            // Main-XBG build order can put either voice first, so both switches must unwind the prior scope.
            switchVoice(block.backing)
            val shifted = canvas.save()
            if (!wordContainerMode) {
                canvas.scale(scale, scale, block.pivotX, block.pivotY)
                if (block.backing) canvas.scale(backingScale, backingScale, backingPivotX, backingPivotY)
            }
            val blockX = block.x + block.reflowX * reflowX
            val blockY = block.y + block.reflowY * reflowY
            canvas.translate(blockX, blockY)
            if (block.scaleX != 1f) canvas.scale(block.scaleX, 1f)
            if (isStatic) {
                block.layout.draw(canvas)
            } else if (block.bands.isEmpty()) {
                val baseAlpha = when {
                    block.writerCredit -> LyricMotion.secondaryTextAlpha
                    block.attribution -> LyricMotion.secondaryTextAlpha
                    block.translation || block.pronunciation ->
                        if (block.backing) (255 * .3f * .4f).roundToInt() else (255 * .3f).roundToInt()
                    block.backing -> backingPalette.rowBright
                    else -> mainPalette.rowBright
                }
                block.paint.alpha = (baseAlpha * opacity).roundToInt()
                if (block.attribution && attributionBadge != null) {
                    val badgeWidth = dp(18f).roundToInt()
                    val badgeLeft = if (layoutDirection == LAYOUT_DIRECTION_RTL) block.layout.width else -badgeWidth
                    attributionBadge.setBounds(badgeLeft, 0, badgeLeft + badgeWidth, dp(20f).roundToInt())
                    attributionBadge.draw(canvas)
                }
                block.layout.draw(canvas)
                block.paint.alpha = 255
            } else {
                val voiceSample = if (block.backing) backingSample else mainSample
                val readingSample = if (block.backing) backingReadingSample else mainReadingSample
                val sample = if (block.pronunciation) readingSample else voiceSample
                val palette = if (block.backing) backingPalette else mainPalette
                val retirement = if (block.backing) backingRetirement else mainRetirement
                val active = if (block.backing) backingHighlighted else emphasized
                for (bandIndex in block.bands.indices) {
                    hasRetiringMotion = paintBand(canvas, block, block.bands[bandIndex], sample, palette,
                        active, retirement, now, if (block.backing) backingRise else mainRise,
                        if (block.backing) backingLift else mainLift, opacity, blockX,
                        blockY + backgroundAboveShift + if (block.backing) backingTranslation else 0f) ||
                        hasRetiringMotion
                }
            }
            canvas.restoreToCount(shifted)
        }
        if (activeVoiceBacking != null) canvas.restoreToCount(activeVoiceSaved)
        canvas.restoreToCount(saved)
        if (!reflowing) reflowStart = -1L
        if (reduceMotion || motionPaused) return
        // A very short row can retire while its halo is still waiting for the stagger.
        val transitioning = reflowing || expandingBacking || inkMoving(now) ||
            backingMotionActive || backgroundVisible && backingLineScale.moving()
        if (!transitioning && !hasRetiringMotion && !lineScale.moving() && !focusMoving) return
        if (transitioning || mainRetirement == null || mainPalette.maskBright != 0 || !isWord) {
            postOnAnimation(invalidateInkFrame)
        } else if (isAttachedToWindow) {
            // The ink is dim. Pace the remaining subpixel drift by distance,
            // coalescing it with redraws caused by scrolling or new highlights.
            val delay = when {
                lineScale.moving() || mainLift > .5f -> 16L
                mainLift > .15f -> 48L
                else -> 90L
            }
            removeCallbacks(invalidateInkFrame)
            postOnAnimationDelayed(invalidateInkFrame, delay)
        }
    }

    private fun paintBand(
        canvas: Canvas,
        block: Block,
        band: Band,
        sample: LyricSweepSample?,
        palette: LyricSweepPalette,
        active: Boolean,
        retirement: WordRetirement?,
        now: Long,
        riseUntil: Long,
        remainingLift: Float,
        opacity: Float,
        blockX: Float,
        blockY: Float,
    ): Boolean {
        if (band.glyphs.isEmpty()) return false
        val em = block.paint.textSize
        val pad = em * INK_OVERFLOW_EM
        val left = band.inkBounds.left - pad
        val top = band.top - pad
        val right = band.inkBounds.left + band.inkBounds.width + pad
        val bottom = band.bottom + pad
        val emphasis = band.glyphs.first().emphasis
        val mediaTime = (retirement?.mediaTime ?: position).toDouble()
        val returningFor = if (retirement == null) 0L else (now - retirement.startedAt).coerceAtLeast(0L)
        // Only the mask can catch up. A seek never starts a new emphasis on the outgoing row.
        val emphasisTime = mediaTime + returningFor
        // Do not let a long note keep an unlit row scaling for the remainder
        // of the song after a seek. Lit glyphs retain the full AMLL transform.
        val expansion = if (retirement == null) 1f else remainingLift + (1f - remainingLift) * palette.inkAmount
        val animated = !reduceMotion && (active || retirement != null && expansion > 0f)
        val maskAlpha = applyInkMask(texturePaint, band.sweep, sample,
            palette.bright, palette.dark, left, right)
        val textureAlpha = if (opacity == 1f) maskAlpha else (maskAlpha * opacity).roundToInt()
        val gradient = texturePaint.shader
        // The resting copy in AMLL has no shadow. Giving the glow its resting
        // alpha would keep a visible halo right up to the end of the fade.
        val glowAlpha = when {
            !animated || emphasis == null || palette.maskBright == 0 -> 0
            palette.sharedMask -> {
                glowPaint.shader = gradient
                textureAlpha
            }
            else -> applyInkMask(glowPaint, band.sweep, sample,
                palette.maskBright, palette.maskDark, left, right)
        }
        val saved = canvas.save()
        canvas.clipRect(left, top, right, bottom)
        val pivotY = band.baseline + (block.paint.ascent() + block.paint.descent()) / 2f
        val warmHalo = canvas.isHardwareAccelerated && !reduceMotion
        // Flat, partially swept and held glyphs must use the same SDR white in an HDR
        // window. Switching between a tinted ALPHA_8 draw and AGSL at the feather
        // boundaries can change the brightness of the entire run on device.
        val host = parent as? NativeLyricsView
        val hdr = if (warmHalo && isWord && Build.VERSION.SDK_INT >= 33) host?.hdrInk else null
        var glowGain = -1f
        var hdrGain = 0f
        var hasRetiringMotion = false
        for (glyphIndex in band.glyphs.indices) {
            val glyph = band.glyphs[glyphIndex]
            val animationEnabled = glyph.animated && animated
            val emphasisStart = emphasis?.timing?.delayForCharacter(glyph.index) ?: Double.POSITIVE_INFINITY
            val emphasisFrame = if (emphasis != null && animationEnabled && mediaTime > emphasisStart) {
                AmllWordMotion.emphasis(emphasisTime, emphasis.timing, glyph.index, emphasis.count,
                    block.backing, riseUntil.toDouble())
            } else null
            val lift = if (emphasis == null && animationEnabled && remainingLift > 0f && riseUntil > glyph.liftStart) {
                val lifted = glyph.liftStart + (riseUntil - glyph.liftStart) / motionScale
                AmllWordMotion.normalFloatYEm(lifted, glyph.liftStart, glyph.liftDuration, block.backing)
            } else 0f
            val scale = if (emphasisFrame == null) 1f else 1f + (emphasisFrame.scale - 1f) * expansion
            val shiftX = if (emphasisFrame == null) 0f else
                (glyph.x + glyph.width / 2f) * (1f - scale) + em * emphasisFrame.translateXEm * scale * expansion
            val shiftY = if (emphasisFrame == null) em * lift * remainingLift else
                pivotY * (1f - scale) + em * (emphasisFrame.floatYEm + emphasisFrame.translateYEm * scale) * remainingLift
            if (retirement != null && (shiftY != 0f || scale != 1f || shiftX != 0f)) hasRetiringMotion = true
            val glowing = emphasisFrame != null && emphasis != null && glowAlpha != 0 &&
                emphasisFrame.glowAlpha > 0f && glyph.ink.hasHalo
            if (glowing && glowGain < 0f) {
                val centerX = blockX + (band.inkBounds.left + band.inkBounds.width * .5f) * block.scaleX
                val centerY = blockY + (band.top + band.bottom) * .5f
                val light = host?.backdropLuminanceAt(x + centerX, y + centerY) ?: 0f
                glowGain = emphasis.timing.glowGain(light)
                if (hdr != null && host != null && !host.isScrubbing && !motionPaused &&
                    sample != null && band.sweep != null && maskAlpha != palette.dark &&
                    palette.bright > palette.dark && palette.maskBright > palette.maskDark) {
                    hdrGain = emphasis.timing.hdrGain(light, host.hdrHeadroom)
                }
            }
            val ink = if (hdr != null && Build.VERSION.SDK_INT >= 33 && !glyph.ink.colorGlyph) {
                hdr.prepare(palette, if (glowing) emphasisFrame.glowAlpha * hdrGain else 0f)
            } else null
            if (glowing) {
                glyph.ink.drawHalo(canvas, glowPaint, glowAlpha, emphasisFrame.glowAlpha * glowGain,
                    em * emphasisFrame.glowRadiusEm, scale, shiftX, shiftY, retainTexture = keepGlyphTextures, hdr = ink)
            } else glyph.ink.releaseHalo()
            // ALPHA_8 glyphs use the shader directly. A color glyph needs a mask over
            // its existing colors only while the feather passes through its band.
            val colorLayer = if (gradient != null && glyph.ink.colorGlyph) {
                texturePaint.shader = null
                canvas.saveLayer(left, top, right, bottom, null)
            } else -1
            glyph.ink.drawBody(canvas, texturePaint, textureAlpha, scale, shiftX, shiftY,
                warmHalo = warmHalo, retainTexture = keepGlyphTextures, hdr = ink)
            if (colorLayer != -1) {
                mask.shader = gradient
                canvas.drawRect(left, top, right, bottom, mask)
                mask.shader = null
                canvas.restoreToCount(colorLayer)
                texturePaint.shader = gradient
            }
        }
        texturePaint.shader = null
        glowPaint.shader = null
        canvas.restoreToCount(saved)
        return hasRetiringMotion
    }

    /** Projects the same moving feather into each band with fixed brightness levels. */
    private fun applyInkMask(
        paint: Paint,
        sweep: LyricSweepBand?,
        sample: LyricSweepSample?,
        brightAlpha: Int,
        darkAlpha: Int,
        left: Float,
        right: Float,
    ): Int {
        paint.shader = null
        if (sweep == null || sample == null || brightAlpha == darkAlpha) return darkAlpha
        val center = sweep.center(sample)
        val fadeLeft = center - sweep.halfFeather
        val fadeRight = center + sweep.halfFeather
        if (fadeRight <= left) return darkAlpha
        if (fadeLeft >= right) return brightAlpha
        paint.shader = LinearGradient(fadeLeft, 0f, fadeRight, 0f,
            Color.argb(brightAlpha, 255, 255, 255), Color.argb(darkAlpha, 255, 255, 255), Shader.TileMode.CLAMP)
        return 255
    }

    private companion object {
        const val KARAOKE_ROW_MARGIN_DP = 20f
        const val INK_OVERFLOW_EM = .5f
        const val WORD_INK_RISE_MS = 20
        const val STATIC_LINE_HEIGHT_SP = 26f
        const val WORD_FADE_WIDTH = .5f
        const val INLINE_READING_PADDING_EM = .15f
        val inlineAlignmentLetter = Regex("[\\p{L}\\p{N}]")
        const val BACKGROUND_OPACITY_MS = 300L
        const val BACKGROUND_EXIT_CHECK_MS = 50L
        const val MAX_CONTINUOUS_GAP_MS = 100L
        const val MAX_LATIN_GAP_MS = 300L
        val wordSpace = Regex("[\\s\\p{Z}]+")
    }
}

internal fun timedReadingTokens(source: List<LyricToken>): List<LyricToken> = buildList {
    for (token in source) {
        val reading = token.pronunciation
        if (reading.isEmpty()) continue
        if (isNotEmpty() && !isSpace(last().text.last()) && !isSpace(reading.first())) {
            add(LyricToken(token.begin, token.begin, " "))
        }
        val length = reading.count { !isSpace(it) }
        val duration = (token.end - token.begin).coerceAtLeast(0L)
        val unit = if (length > 0) duration.toDouble() / length else 0.0
        var offset = 0
        for (part in wordAndSpace.findAll(reading)) {
            val text = part.value
            val begin = token.begin + (offset * unit).roundToLong()
            offset += text.count { !isSpace(it) }
            val end = token.begin + (offset * unit).roundToLong()
            add(LyricToken(begin, end, text))
        }
    }
}

internal fun primaryReadingTokens(source: List<LyricToken>): List<LyricToken> = buildList {
    for (token in source) {
        val reading = token.pronunciation.takeIf { token.text.isNotBlank() && it.isNotBlank() }
        val text = if (reading == null) token.text else {
            val leading = token.text.takeWhile(::isSpace)
            val trailing = token.text.takeLastWhile(::isSpace)
            buildString {
                if (!isSpace(reading.first()) || '\n' in leading) append(leading)
                append(reading)
                if (!isSpace(reading.last()) || '\n' in trailing) append(trailing)
            }
        }
        val original = token.text + if (token.spaceAfter) " " else ""
        add(token.copy(text = text, pronunciation = original, ruby = emptyList()))
    }
}

internal fun List<LyricToken>.asText() = buildString {
    for (token in this@asText) {
        append(token.text)
        if (token.spaceAfter) append(' ')
    }
}

private fun isSpace(char: Char) = Character.isWhitespace(char) || Character.isSpaceChar(char)
private fun isSpaceCodePoint(codePoint: Int) = Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)

private fun isInlineAlignmentEdge(codePoint: Int): Boolean =
    isSpaceCodePoint(codePoint) || when (Character.getType(codePoint).toByte()) {
        Character.CONNECTOR_PUNCTUATION,
        Character.DASH_PUNCTUATION,
        Character.START_PUNCTUATION,
        Character.END_PUNCTUATION,
        Character.INITIAL_QUOTE_PUNCTUATION,
        Character.FINAL_QUOTE_PUNCTUATION,
        Character.OTHER_PUNCTUATION,
        Character.MATH_SYMBOL,
        Character.CURRENCY_SYMBOL,
        Character.MODIFIER_SYMBOL,
        Character.OTHER_SYMBOL -> true
        else -> false
    }

private val wordAndSpace = Regex("[\\s\\p{Z}]+|[^\\s\\p{Z}]+")
