package io.github.zennmn.lyrickt

/**
 * One sweep per timed text layer. Each timed word advances its cursor by its measured
 * width, so the feather can straddle adjacent words or cross a physical line break.
 * All positions are in singing order. A band maps them back to the Canvas.
 */
internal class LyricSweepTrack private constructor(private val steps: List<Step>, val vocalEnd: Long) {
    private data class Step(
        val start: Double, val end: Double, val from: Float, val to: Float, val lead: Double = 0.0,
    )
    private val opening = steps.first()
    private val closing = steps.last()

    /** The serialized sweep may run past the authored end when syllables overlap. */
    fun remainingAfter(timeMs: Long): Long =
        if (timeMs > opening.start) (closing.end.toLong() - timeMs).coerceAtLeast(0L) else 0L

    @JvmOverloads
    fun sample(timeMs: Long, anticipate: Boolean = false, follow: LyricSweepSample? = null): LyricSweepSample {
        // Readings project the same time through their own glyph widths. Neither
        // the word clock nor the lift start computed by firstTimeAt is retimed.
        val source = timeMs + (follow?.advanceMs ?: 0.0)
        val next = steps.binarySearch { if (it.end <= source) -1 else 1 }.inv()
        val step = steps.getOrNull(next)
        val time = if (anticipate && step != null && step.lead > 0.0) {
            if (source < step.start) {
                val before = steps[next - 1].end
                if (source <= before) source else step.start + step.lead * ((source - before) / (step.start - before))
            } else source + step.lead * (1.0 - step.fraction(source))
        } else source
        val distance = if (step == null) closing.to else step.from + (step.to - step.from) * step.fraction(time)
        val openingProgress = opening.fraction(time)
        val closingProgress = closing.fraction(time)
        return LyricSweepSample(distance, -1.5f * (1f - openingProgress) + .5f * closingProgress, time - source)
    }

    /** Intersection with the center of the feather, also used to start CJK character lift. */
    fun firstTimeAt(distance: Float, feather: Float): Double? {
        for (step in steps) {
            val from = step.from - if (step === opening) 1.5f * feather else 0f
            val to = step.to + if (step === closing) .5f * feather else 0f
            val inStep = if (step === closing) distance <= to else distance < to
            if (inStep && to > from) {
                return step.start + (step.end - step.start) * ((distance - from) / (to - from)).coerceIn(0f, 1f)
            }
        }
        return null
    }

    private fun Step.fraction(time: Double): Float =
        ((time - start) / (end - start)).coerceIn(0.0, 1.0).toFloat()

    data class Segment(val begin: Long, val end: Long, val width: Float)

    data class Word(
        val begin: Long,
        val end: Long,
        val widths: List<Float>,
        // Explicit timed slices replace the equally timed widths for this projection.
        val segments: List<Segment> = emptyList(),
    )

    companion object {
        fun compile(words: List<Word>, feather: Float = 0f): LyricSweepTrack? {
            val steps = ArrayList<Step>()
            var sourceTime = words.firstOrNull()?.begin ?: return null
            var cursorTime = sourceTime.toDouble()
            var cursor = 0f
            var pendingWidth = 0f
            var vocalEnd = 0L

            fun advance(start: Double, end: Double, width: Float, gap: Long = 0L) {
                val next = cursor + width + pendingWidth
                // Bridge brief consonant gaps only. Never cross an internal Ruby
                // boundary or a missing word. Ease the lead away by the first
                // slice's end, with a quarter feather as the screen-space cap.
                val lead = if (gap in 31L..300L && feather > 0f && next > cursor) {
                    val span = end - start
                    minOf(minOf(48.0, gap * .5), span * .12, span * .25 * feather / (next - cursor + feather * .5))
                } else 0.0
                steps += Step(start, end, cursor, next, lead)
                cursor = next
                pendingWidth = 0f
            }

            fun finishPendingWidth() {
                val last = steps.last()
                cursor += pendingWidth
                steps[steps.lastIndex] = last.copy(to = cursor)
                pendingWidth = 0f
            }

            for (word in words) {
                vocalEnd = maxOf(vocalEnd, word.end)
                val duration = (word.end - word.begin).coerceAtLeast(0L).toDouble()
                if (duration == 0.0) {
                    pendingWidth += if (word.segments.isEmpty()) word.widths.sum()
                        else word.segments.sumOf { it.width.toDouble() }.toFloat()
                    continue
                }
                if (word.widths.isEmpty() && word.segments.isEmpty()) {
                    // A layer can omit a word. Keep the same clock as the other
                    // layer through gaps and overlaps without introducing a feather step.
                    cursorTime += (word.begin - sourceTime).coerceAtLeast(0L) + duration
                    sourceTime = word.end
                    continue
                }
                // Overlapping source spans still advance strictly in text order.
                val gap = (word.begin - sourceTime).coerceAtLeast(0L)
                val bridged = if (gap > 0 && steps.lastOrNull()?.end == cursorTime) gap else 0L
                cursorTime += gap
                if (word.segments.isEmpty()) {
                    val partDuration = duration / word.widths.size
                    word.widths.forEachIndexed { index, width ->
                        val nextTime = if (index == word.widths.lastIndex) cursorTime + duration
                            else cursorTime + (index + 1) * partDuration
                        advance(cursorTime + index * partDuration, nextTime, width, if (index == 0) bridged else 0L)
                    }
                    cursorTime += duration
                } else {
                    val firstStep = steps.size
                    var segmentSourceTime = word.begin
                    for (segment in word.segments) {
                        val begin = segment.begin.coerceIn(word.begin, word.end)
                        val end = segment.end.coerceIn(begin, word.end)
                        cursorTime += (begin - segmentSourceTime).coerceAtLeast(0L)
                        if (begin == end) {
                            pendingWidth += segment.width
                        } else {
                            val nextTime = cursorTime + (end - begin)
                            advance(cursorTime, nextTime, segment.width)
                            cursorTime = nextTime
                        }
                        segmentSourceTime = end
                    }
                    if (steps.size > firstStep && pendingWidth > 0f) finishPendingWidth()
                    cursorTime += word.end - segmentSourceTime
                }
                sourceTime = word.end
            }
            if (steps.isEmpty()) {
                // Some providers put instantaneous punctuation in a word-timed line.
                if (pendingWidth <= 0f) return null
                steps += Step(cursorTime, cursorTime + 1.0, 0f, pendingWidth)
            } else if (pendingWidth > 0f) {
                finishPendingWidth()
            }
            return LyricSweepTrack(steps, vocalEnd)
        }
    }
}

internal data class LyricSweepSample(
    val distance: Float,
    val featherOffset: Float,
    val advanceMs: Double = 0.0,
)

/** Projects the voice cursor into the local coordinates of a body or pronunciation band. */
internal class LyricSweepBand(
    private val origin: Float,
    private val distanceBefore: Float,
    feather: Float,
    private val scale: Float,
) {
    private val feather = feather.coerceAtLeast(1f)
    val halfFeather = this.feather / scale * .5f

    fun center(sample: LyricSweepSample): Float {
        val offset = (sample.distance - distanceBefore + sample.featherOffset * feather) / scale
        return origin + offset
    }
}

/** One feather for the word highlight and the independent AMLL halo. */
internal class LyricSweepPalette(
    emphasis: Float, backing: Boolean, solid: Boolean = false,
    focus: Float = emphasis, highlight: Float = emphasis,
) {
    private val voiceOpacity = if (backing) .4f else 1f
    val inkAmount = if (solid) 1f else emphasis
    val dark = alpha(if (solid) 1f else RESTING_OPACITY)
    val rowBright = if (solid) dark else sweptAlpha(focus)
    val bright = if (solid || highlight == focus) rowBright else sweptAlpha(highlight)

    // Keep the shadow on the animated copy's own mask, including when the row focus lags behind it.
    val maskDark = if (solid) dark else alpha(RESTING_OPACITY * inkAmount)
    val maskBright = alpha(inkAmount)
    val sharedMask = maskBright == bright && maskDark == dark
    val needsSweep = maskBright != 0 || bright != dark

    private fun sweptAlpha(amount: Float) = alpha(RESTING_OPACITY + (1f - RESTING_OPACITY) * amount)

    private fun alpha(active: Float): Int = (active * voiceOpacity * 255f + .5f).toInt()

    private companion object {
        const val RESTING_OPACITY = .2f
    }
}
