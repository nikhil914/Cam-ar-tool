package com.realworldmagic.core.filter

import kotlin.math.abs
import kotlin.math.sqrt

/** Small robust statistics used to average noisy sensor angles before a measurement. */
object RobustStats {
    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }

    /** Median absolute deviation scaled by 1.4826 so it estimates sigma for normal data. */
    fun madSigma(values: List<Double>): Double? {
        val m = median(values) ?: return null
        return median(values.map { abs(it - m) })!! * 1.4826
    }

    data class Summary(val mean: Double, val sigma: Double, val standardError: Double, val kept: Int, val rejected: Int)

    /**
     * Mean after dropping samples more than [k] robust sigmas from the median.
     * With a MAD of zero (identical samples) nothing is dropped except exact outliers beyond [minSigma]*k.
     */
    fun robustMean(values: List<Double>, k: Double = 3.0, minSigma: Double = 1e-9): Summary? {
        val m = median(values) ?: return null
        val s = maxOf(madSigma(values)!!, minSigma)
        val kept = values.filter { abs(it - m) <= k * s }
        if (kept.isEmpty()) return null
        val mean = kept.average()
        val sigma = if (kept.size > 1) sqrt(kept.sumOf { (it - mean) * (it - mean) } / (kept.size - 1)) else 0.0
        return Summary(mean, sigma, sigma / sqrt(kept.size.toDouble()), kept.size, values.size - kept.size)
    }
}

/** Collects samples over a time window, e.g. "hold steady for 1 s" before marking a point. */
class TimedSampler(val windowSec: Double = 1.0) {
    private val samples = ArrayList<Double>()
    private var startSec: Double? = null

    val isRunning get() = startSec != null

    fun start(timeSec: Double) {
        samples.clear()
        startSec = timeSec
    }

    /** Fraction of the window done, 0..1; 0 when not running. */
    fun progress(timeSec: Double): Double {
        val s = startSec ?: return 0.0
        return ((timeSec - s) / windowSec).coerceIn(0.0, 1.0)
    }

    /** Adds a sample; returns the summary once the window is complete (and stops), else null. */
    fun add(value: Double, timeSec: Double): RobustStats.Summary? {
        val s = startSec ?: return null
        samples += value
        if (timeSec - s < windowSec) return null
        startSec = null
        return RobustStats.robustMean(samples)
    }

    fun cancel() {
        startSec = null
        samples.clear()
    }
}
