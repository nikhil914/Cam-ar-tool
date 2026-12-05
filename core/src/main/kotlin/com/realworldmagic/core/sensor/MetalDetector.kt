package com.realworldmagic.core.sensor

import com.realworldmagic.core.measure.Vec3

/**
 * "Metal detector" from the magnetometer: ferromagnetic objects and magnets distort the local field.
 * Reports the change in field magnitude from a baseline taken away from metal.
 * Earth's field is about 25-65 uT, so a magnitude far outside that range already hints at a disturbance.
 */
class MetalDetector(
    /** Change in uT that maps to full scale (level = 1). */
    val fullScaleUt: Double = 80.0,
    /** Smoothing of the raw magnitude; 1 = none. */
    val alpha: Double = 0.35,
    /** Samples averaged for the automatic baseline when the user has not calibrated. */
    val autoBaselineSamples: Int = 20,
) {
    data class Reading(
        val magnitudeUt: Double,
        val baselineUt: Double?,
        /** Absolute change from the baseline in uT, or null while the baseline is being collected. */
        val deltaUt: Double?,
        /** 0..1 strength for the gauge and beeper. */
        val level: Double,
        val earthFieldPlausible: Boolean,
    )

    private var smoothed: Double? = null
    private var baselineSum = 0.0
    private var baselineCount = 0
    var baselineUt: Double? = null
        private set

    fun update(field: Vec3): Reading {
        val m = field.length
        val s = smoothed?.let { it + alpha * (m - it) } ?: m
        smoothed = s
        if (baselineUt == null) {
            baselineSum += s
            baselineCount++
            if (baselineCount >= autoBaselineSamples) baselineUt = baselineSum / baselineCount
        }
        val b = baselineUt
        val delta = b?.let { kotlin.math.abs(s - it) }
        val level = delta?.let { (it / fullScaleUt).coerceIn(0.0, 1.0) } ?: 0.0
        return Reading(s, b, delta, level, s in EARTH_MIN_UT..EARTH_MAX_UT)
    }

    /** Uses the current smoothed magnitude as the "no metal" reference. */
    fun calibrate() {
        baselineUt = smoothed
    }

    fun reset() {
        smoothed = null
        baselineUt = null
        baselineSum = 0.0
        baselineCount = 0
    }

    companion object {
        const val EARTH_MIN_UT = 20.0
        const val EARTH_MAX_UT = 70.0

        /** Beep interval for a level: slow ticks when weak, near-continuous when strong. Null = silent. */
        fun beepIntervalMs(level: Double, threshold: Double = 0.08): Long? {
            if (level < threshold) return null
            val t = ((level - threshold) / (1 - threshold)).coerceIn(0.0, 1.0)
            return (900 - 840 * t).toLong()
        }
    }
}
