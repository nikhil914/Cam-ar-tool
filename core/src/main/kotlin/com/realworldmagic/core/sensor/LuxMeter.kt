package com.realworldmagic.core.sensor

import kotlin.math.ln
import kotlin.math.pow

/**
 * Light-meter math. EV values are referenced to ISO 100 (EV100).
 * Incident-light calibration constant C = 250 (common for flat receptors): EV100 = log2(lux * 100 / C).
 */
object LuxMeter {
    const val INCIDENT_C = 250.0

    private fun log2(x: Double) = ln(x) / ln(2.0)

    fun luxToEv100(lux: Double, c: Double = INCIDENT_C): Double? = if (lux <= 0) null else log2(lux * 100.0 / c)

    fun ev100ToLux(ev100: Double, c: Double = INCIDENT_C): Double = 2.0.pow(ev100) * c / 100.0

    /** Camera exposure as EV100: log2(N^2 / t) - log2(ISO / 100). */
    fun cameraEv100(aperture: Double, exposureTimeSec: Double, iso: Double): Double {
        require(aperture > 0 && exposureTimeSec > 0 && iso > 0)
        return log2(aperture * aperture / exposureTimeSec) - log2(iso / 100.0)
    }

    /** Shutter time (seconds) that gives a correct exposure for [ev100] at the given aperture and ISO. */
    fun shutterFor(ev100: Double, aperture: Double, iso: Double): Double {
        require(aperture > 0 && iso > 0)
        val ev = ev100 + log2(iso / 100.0)
        return aperture * aperture / 2.0.pow(ev)
    }

    /** Nearest standard shutter speed label, e.g. "1/125 s" or "2 s". */
    fun shutterLabel(seconds: Double): String {
        val stops = listOf(30.0, 15.0, 8.0, 4.0, 2.0, 1.0, 1 / 2.0, 1 / 4.0, 1 / 8.0, 1 / 15.0, 1 / 30.0, 1 / 60.0,
            1 / 125.0, 1 / 250.0, 1 / 500.0, 1 / 1000.0, 1 / 2000.0, 1 / 4000.0, 1 / 8000.0)
        val best = stops.minByOrNull { kotlin.math.abs(log2(it) - log2(seconds)) } ?: seconds
        return if (best >= 1) "${best.toInt()} s" else "1/${(1 / best).let { kotlin.math.round(it).toInt() }} s"
    }

    enum class LightLevel(val label: String, val minLux: Double) {
        DARK("Dark", 0.0),
        DIM("Dim indoor", 50.0),
        INDOOR("Indoor", 200.0),
        BRIGHT_INDOOR("Bright indoor / office", 500.0),
        OVERCAST("Overcast daylight", 1_000.0),
        DAYLIGHT("Daylight", 10_000.0),
        SUN("Direct sun", 32_000.0),
    }

    fun describe(lux: Double): LightLevel = LightLevel.entries.last { lux >= it.minLux }
}
