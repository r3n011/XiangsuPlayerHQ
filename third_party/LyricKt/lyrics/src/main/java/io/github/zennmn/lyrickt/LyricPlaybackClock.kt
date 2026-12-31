package io.github.zennmn.lyrickt

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Projects the service/controller anchor between player samples.
 *
 * The player reports its position only every 100-500 ms. Replacing the anchor on
 * every report copies the player's sampling jitter into the animation clock, so
 * word motion advances smoothly for a few frames and then stalls or jumps at
 * the next report. Ordinary reports therefore adjust the rate of a continuous
 * clock. Explicit discontinuities and genuine jumps still replace the anchor
 * immediately, and a sustained large backward correction keeps its confirmation
 * window before it is adopted.
 */
internal class LyricPlaybackClock {
    private var hasAnchor = false
    private var playing = false
    private var followOutput = false
    private var timeAtMs = 0L
    private var timeValueMs = 0.0
    private var rate = 1.0
    private var lastOutputMs = Long.MIN_VALUE
    private var lastSampleMs = Long.MIN_VALUE
    private var backwardCandidateAtMs = Long.MIN_VALUE
    private var forceBackwardOutput = false
    val awaitingBackwardSample get() = backwardCandidateAtMs != Long.MIN_VALUE

    fun reset() {
        hasAnchor = false
        playing = false
        followOutput = false
        timeAtMs = 0L
        timeValueMs = 0.0
        rate = 1.0
        lastOutputMs = Long.MIN_VALUE
        lastSampleMs = Long.MIN_VALUE
        backwardCandidateAtMs = Long.MIN_VALUE
        forceBackwardOutput = false
    }

    fun sync(positionMs: Long, playing: Boolean, nowMs: Long, discontinuity: Boolean, followOutput: Boolean,
        backwardReferenceMs: Long = lastSampleMs,
    ): Boolean {
        val projected = projectedMs(nowMs)
        val playStateChanged = hasAnchor && this.playing != playing
        val error = positionMs - projected

        // MusicPlus holds a small backward report for the advancing clock. A
        // larger ordinary correction is adopted only after the confirmation
        // window, while an explicit seek bypasses the wait.
        // A duplicate sample during a decoder stall is not a backward correction.
        val backward = followOutput && isBackward(positionMs, backwardReferenceMs)
        val canConfirm = backward && !discontinuity && !playStateChanged
        val confirmedBackward = confirmBackward(positionMs, nowMs, canConfirm)
        val holdSingleBackwardSample = canConfirm && !confirmedBackward
        val stationary = lastSampleMs != Long.MIN_VALUE && positionMs == lastSampleMs

        val hard = if (followOutput) {
            // A forward host jump is authoritative. A lagging sample is handled by the rate
            // controller so a decoder stall cannot make the visible clock snap backwards.
            !hasAnchor || discontinuity || playStateChanged || confirmedBackward ||
                (!backward && !stationary && error > HARD_CORRECTION_MS)
        } else {
            // Other sources keep their existing 30 ms deadband and immediate re-anchor.
            !hasAnchor || discontinuity || playStateChanged || abs(error) > OTHER_DEADBAND_MS
        }
        when {
            holdSingleBackwardSample -> {
                // Ignore the outlier report but keep the animation clock running at its
                // full-precision projection. Rebasing at a display-rounded value would
                // introduce a small hitch of its own.
                timeValueMs = projected.coerceAtLeast(0.0)
                timeAtMs = nowMs
                rate = 1.0
            }
            hard -> {
                // A pause must not redraw a frame that the play clock has already passed.
                val corrected = if (playStateChanged && !discontinuity && lastOutputMs != Long.MIN_VALUE) {
                    maxOf(positionMs, lastOutputMs)
                } else positionMs
                timeValueMs = corrected.coerceAtLeast(0L).toDouble()
                timeAtMs = nowMs
                rate = 1.0
                // A confirmed backward correction must be visible even if the projection has
                // already caught up enough to fall back inside the 120 ms monotonic guard.
                forceBackwardOutput = followOutput && playing && lastOutputMs != Long.MIN_VALUE &&
                    corrected < lastOutputMs
            }
            !playing -> {
                // Buffering samples can arrive after the visible frame advanced. Keep the
                // later value, but accept a newer authoritative paused position (for
                // example a scrub that arrived without a generation change) immediately.
                val visible = lastOutputMs.takeUnless { it == Long.MIN_VALUE }?.toDouble() ?: projected
                timeValueMs = maxOf(projected, positionMs.toDouble(), visible).coerceAtLeast(0.0)
                timeAtMs = nowMs
                rate = 1.0
            }
            else -> {
                val deadband = if (followOutput) APPLE_DEADBAND_MS else OTHER_DEADBAND_MS
                val adjusted = if (abs(error) <= deadband) 1.0 else
                    (1.0 + error / SLEW_HORIZON_MS).coerceIn(1.0 - MAX_SLEW, 1.0 + MAX_SLEW)
                // Re-base at the instant the sample arrived so the rate change itself is
                // continuous. The sample changes how fast the clock advances, never its value.
                timeValueMs = projected.coerceAtLeast(0.0)
                timeAtMs = nowMs
                rate = adjusted
            }
        }
        if (!holdSingleBackwardSample) lastSampleMs = positionMs
        this.playing = playing
        this.followOutput = followOutput
        hasAnchor = true
        return confirmedBackward
    }

    fun confirmReaderBackward(positionMs: Long, lastDispatchedMs: Long, nowMs: Long): Boolean =
        confirmBackward(positionMs, nowMs, followOutput && isBackward(positionMs, lastDispatchedMs))

    private fun isBackward(positionMs: Long, referenceMs: Long) =
        referenceMs != Long.MIN_VALUE && positionMs < referenceMs - BACKWARD_JITTER_MS

    private fun confirmBackward(positionMs: Long, nowMs: Long, backward: Boolean): Boolean {
        // Zero can also mean the playback position is unavailable.
        if (!backward || positionMs <= 0L) {
            backwardCandidateAtMs = Long.MIN_VALUE
            return false
        }
        if (!awaitingBackwardSample) backwardCandidateAtMs = nowMs
        if (nowMs - backwardCandidateAtMs < BACKWARD_CONFIRM_MS) return false
        backwardCandidateAtMs = Long.MIN_VALUE
        return true
    }

    fun position(nowMs: Long, lastDispatchedMs: Long): Long {
        val projected = project(nowMs)
        if (!playing) forceBackwardOutput = false
        if (playing && forceBackwardOutput) {
            forceBackwardOutput = false
            lastOutputMs = projected
            return projected
        }
        // Pausing must not redraw a frame that the play clock has already passed.
        if (!playing && lastDispatchedMs != Long.MIN_VALUE) {
            val output = maxOf(projected, lastDispatchedMs)
            lastOutputMs = if (lastOutputMs == Long.MIN_VALUE) output else maxOf(lastOutputMs, output)
            return output
        }
        if (lastDispatchedMs == Long.MIN_VALUE || projected >= lastDispatchedMs) {
            lastOutputMs = projected
            return projected
        }
        // A confirmed large backward correction may replace the visible position. Small
        // or unconfirmed corrections are held until the continuous projection catches up.
        val output = if (followOutput && lastDispatchedMs - projected > BACKWARD_JITTER_MS) {
            projected
        } else lastDispatchedMs
        lastOutputMs = output
        return output
    }

    private fun projectedMs(nowMs: Long): Double {
        if (!hasAnchor) return 0.0
        return if (playing) timeValueMs + (nowMs - timeAtMs) * rate else timeValueMs
    }

    private fun project(nowMs: Long): Long = projectedMs(nowMs).roundToLong().coerceAtLeast(0L)

    private companion object {
        const val BACKWARD_JITTER_MS = 120L
        const val BACKWARD_CONFIRM_MS = 150L
        const val APPLE_DEADBAND_MS = 6L
        const val OTHER_DEADBAND_MS = 30L
        const val SLEW_HORIZON_MS = 500.0
        const val MAX_SLEW = .12
        const val HARD_CORRECTION_MS = 250L
    }
}

