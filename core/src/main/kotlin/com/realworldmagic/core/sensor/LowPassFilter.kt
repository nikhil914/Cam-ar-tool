package com.realworldmagic.core.sensor

import com.realworldmagic.core.measure.Vec3

/**
 * Exponential moving average over a fixed-size vector: y += alpha·(x - y).
 * Either a fixed [alpha] or, when [timeConstantSec] is set, alpha = dt / (τ + dt) per sample.
 */
class LowPassFilter private constructor(
    private val alpha: Double,
    val timeConstantSec: Double?,
) {
    private var state: DoubleArray? = null

    val value: DoubleArray? get() = state?.copyOf()
    val isInitialized: Boolean get() = state != null

    /** Feeds a sample; the first sample initializes the state. [dtSec] is required for time-constant filters. */
    fun filter(sample: DoubleArray, dtSec: Double? = null): DoubleArray {
        val s = state
        if (s == null || s.size != sample.size) {
            state = sample.copyOf()
            return sample.copyOf()
        }
        val a = alphaFor(dtSec)
        for (i in s.indices) s[i] += a * (sample[i] - s[i])
        return s.copyOf()
    }

    fun filter(sample: FloatArray, dtSec: Double? = null): DoubleArray =
        filter(DoubleArray(sample.size) { sample[it].toDouble() }, dtSec)

    fun filter(v: Vec3, dtSec: Double? = null): Vec3 = Vec3.of(filter(v.toArray(), dtSec))

    fun reset() { state = null }

    private fun alphaFor(dtSec: Double?): Double {
        val tau = timeConstantSec ?: return alpha
        requireNotNull(dtSec) { "dtSec is required for a time-constant filter" }
        require(dtSec >= 0) { "dtSec must be >= 0" }
        return if (tau <= 0) 1.0 else dtSec / (tau + dtSec)
    }

    companion object {
        /** Fixed smoothing factor in (0, 1]; 1 = no smoothing. */
        fun withAlpha(alpha: Double): LowPassFilter {
            require(alpha > 0 && alpha <= 1) { "alpha must be in (0, 1]" }
            return LowPassFilter(alpha, null)
        }

        /** Sample-rate independent filter with time constant τ (seconds). */
        fun withTimeConstant(timeConstantSec: Double): LowPassFilter {
            require(timeConstantSec >= 0) { "time constant must be >= 0" }
            return LowPassFilter(1.0, timeConstantSec)
        }
    }
}
