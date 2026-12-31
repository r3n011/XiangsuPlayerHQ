package io.github.zennmn.lyrickt

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** A sampled spring trajectory in the local coordinate system of the latest RecyclerView layout. */
internal interface LyricSpringTrajectory {
    fun sample(nowMs: Long): LyricSpring.Sample

    /** Rebases a layout window move without discarding either phase of a queued retarget. */
    fun rebase(offset: Float, nowMs: Long): LyricSpringTrajectory

    /** Returns only the branch currently driving the row, dropping any obsolete queued target. */
    fun runningAt(nowMs: Long): LyricSpring
}

/** A spring segment in the local coordinate system of the latest RecyclerView layout. */
internal class LyricSpring(
    private val offset: Float,
    private val velocity: Float,
    private val startMs: Long,
    private val parameters: Parameters,
    private val originShift: Float = 0f,
) : LyricSpringTrajectory {
    data class Parameters(val mass: Double, val stiffness: Double, val damping: Double) {
        val responseMs = 1_000.0 * sqrt(mass / stiffness)
        val rowIntervalMs = minOf(50.0, .6 * responseMs)
        // All rows and their scale/brightness tracks share the same coefficients.
        // Like the reference solver, cap overdamped springs at critical damping.
        val decay = minOf(damping / (2 * mass), sqrt(stiffness / mass))
        val frequency = (stiffness / mass - decay * decay).let { if (it > 1e-8) sqrt(it) else 0.0 }
    }
    data class Sample(val offset: Float, val velocity: Float, val pending: Boolean = false) {
        val settled get() = !pending && abs(offset) < .01f && abs(velocity) < .01f
    }

    override fun sample(nowMs: Long): Sample {
        if (nowMs <= startMs) return Sample(offset + originShift, velocity)
        val time = (nowMs - startMs) / 1000.0
        val decay = parameters.decay
        val frequency = parameters.frequency
        val a = offset.toDouble()
        val b = velocity + decay * a
        val value: Double
        val derivative: Double
        if (frequency == 0.0) {
            value = a + b * time
            derivative = b
        } else {
            val cosine = cos(frequency * time)
            val sine = sin(frequency * time)
            value = a * cosine + b / frequency * sine
            derivative = -a * frequency * sine + b * cosine
        }
        val envelope = exp(-decay * time)
        return Sample((value * envelope).toFloat() + originShift, ((derivative - decay * value) * envelope).toFloat())
    }

    override fun rebase(offset: Float, nowMs: Long): LyricSpringTrajectory {
        val current = sample(nowMs)
        return LyricSpring(current.offset + offset, current.velocity, maxOf(nowMs, startMs), parameters)
    }

    override fun runningAt(nowMs: Long): LyricSpring = this

    /** Shifts the old target's origin while preserving its trajectory in the new layout. */
    fun shifted(offset: Float): LyricSpring = if (offset == 0f) this else
        LyricSpring(this.offset, velocity, startMs, parameters, originShift + offset)

    companion object {
        val seek = Parameters(.9, 90.0, 15.0)
        val tap = position()
        val follow = tap.critical()

        // Peak velocity of a unit step, evaluated once for the tap spring.
        // Multiplying by the travel gives the maximum pixels per millisecond.
        val tapPeakPerMs = tap.run {
            val peakTime = atan(frequency / decay) / frequency
            sqrt(stiffness / mass) * exp(-decay * peakTime) / 1000.0
        }

        // MelismaKit's 340 ms, bounce 0.20 exit reaches the critical damping
        // limit of its solver. Only the departing rows use the faster spring.
        val forwardExit = position(.34 / .5).critical()
        // Maximum separation of the two normalized curves on rebound.
        const val MAX_TAP_REBOUND = .023f

        val ending = Parameters(.9, 140.0, 22.0)
        val scrub = Parameters(.9, 480.0, 2.0 * sqrt(.9 * 480.0))
        val reflow = Parameters(1.0, 120.0, 22.0)
        val background = Parameters(1.0, 50.0, 20.0)
        private fun Parameters.critical() = copy(damping = 2.0 * sqrt(mass * stiffness))

        /** MelismaKit's default 0.5 s position spring, with bounce 0.6 relative to 0.3. */
        fun position(motionScale: Double = 1.0, dampingScale: Double = 1.0): Parameters {
            val speed = 1.0 / motionScale
            val stiffness = 90.0 * speed * speed
            val bounce = .6 - .3
            val damping = 15.0 * speed * (1.0 - bounce * bounce * .55) * dampingScale
            return Parameters(.9, stiffness, minOf(damping, 2.0 * sqrt(.9 * stiffness)))
        }
    }
}

/**
 * AMLL queues a new target behind the row's current spring. Until the stagger expires the
 * old trajectory keeps moving; the switch then preserves that exact position and velocity.
 */
internal class DeferredLyricSpring(
    private val before: LyricSpring,
    private var baseShift: Float,
    private val switchAtMs: Long,
    private val parameters: LyricSpring.Parameters,
) : LyricSpringTrajectory {
    private var after: LyricSpring? = null

    override fun sample(nowMs: Long): LyricSpring.Sample {
        if (nowMs < switchAtMs) {
            val current = before.sample(nowMs)
            return LyricSpring.Sample(current.offset + baseShift, current.velocity, pending = true)
        }
        return after().sample(nowMs)
    }

    override fun rebase(offset: Float, nowMs: Long): LyricSpringTrajectory {
        if (nowMs < switchAtMs) {
            baseShift += offset
            return this
        }
        val current = sample(nowMs)
        return LyricSpring(current.offset + offset, current.velocity, nowMs, parameters)
    }

    override fun runningAt(nowMs: Long): LyricSpring =
        if (nowMs < switchAtMs) before.shifted(baseShift) else after()

    private fun after(): LyricSpring {
        after?.let { return it }
        val current = before.sample(switchAtMs)
        return LyricSpring(current.offset + baseShift, current.velocity, switchAtMs, parameters)
            .also { after = it }
    }
}
