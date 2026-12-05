package com.realworldmagic.core.astro

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Sun position after the NOAA solar calculator (Meeus-based, about 0.01 deg in elevation for years 1800-2100).
 * Azimuth is degrees clockwise from true north; elevation is degrees above the horizon.
 */
object SunPosition {
    data class Horizontal(val azimuthDeg: Double, val elevationDeg: Double)

    data class Day(
        /** Sunrise / solar noon / sunset as epoch milliseconds, or null for polar day / polar night. */
        val sunriseMs: Long?,
        val solarNoonMs: Long,
        val sunsetMs: Long?,
        val polarDay: Boolean,
        val polarNight: Boolean,
    )

    private const val MS_PER_DAY = 86_400_000.0

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)

    /** Declination (deg) and equation of time (minutes) at [epochMs]. */
    internal fun declinationAndEot(epochMs: Long): Pair<Double, Double> {
        val jd = epochMs / MS_PER_DAY + 2440587.5
        val t = (jd - 2451545.0) / 36525.0
        val l0 = ((280.46646 + t * (36000.76983 + t * 0.0003032)) % 360 + 360) % 360
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val c = sin(rad(m)) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(rad(2 * m)) * (0.019993 - 0.000101 * t) + sin(rad(3 * m)) * 0.000289
        val omega = 125.04 - 1934.136 * t
        val lambda = l0 + c - 0.00569 - 0.00478 * sin(rad(omega))
        val eps0 = 23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60
        val eps = eps0 + 0.00256 * cos(rad(omega))
        val decl = deg(asin(sin(rad(eps)) * sin(rad(lambda))))
        val y = tan(rad(eps / 2)).let { it * it }
        val eot = 4 * deg(
            y * sin(2 * rad(l0)) - 2 * e * sin(rad(m)) + 4 * e * y * sin(rad(m)) * cos(2 * rad(l0)) -
                0.5 * y * y * sin(4 * rad(l0)) - 1.25 * e * e * sin(2 * rad(m)),
        )
        return decl to eot
    }

    /** Atmospheric refraction correction in degrees for a geometric elevation. */
    fun refractionDeg(elevationDeg: Double): Double {
        val e = elevationDeg
        val arcsec = when {
            e > 85 -> 0.0
            e > 5 -> {
                val te = tan(rad(e))
                58.1 / te - 0.07 / (te * te * te) + 0.000086 / Math.pow(te, 5.0)
            }
            e > -0.575 -> 1735 + e * (-518.2 + e * (103.4 + e * (-12.79 + e * 0.711)))
            else -> -20.772 / tan(rad(e))
        }
        return arcsec / 3600.0
    }

    fun at(epochMs: Long, latDeg: Double, lonDeg: Double, refraction: Boolean = true): Horizontal {
        val (decl, eot) = declinationAndEot(epochMs)
        val minutesUtc = ((epochMs / 60_000.0) % 1440 + 1440) % 1440
        val tst = ((minutesUtc + eot + 4 * lonDeg) % 1440 + 1440) % 1440
        val ha = if (tst / 4 < 0) tst / 4 + 180 else tst / 4 - 180
        val cosZen = (sin(rad(latDeg)) * sin(rad(decl)) + cos(rad(latDeg)) * cos(rad(decl)) * cos(rad(ha))).coerceIn(-1.0, 1.0)
        val zen = deg(acos(cosZen))
        val denom = cos(rad(latDeg)) * sin(rad(zen))
        val az = if (kotlin.math.abs(denom) < 1e-9) {
            if (latDeg > 0) 180.0 else 0.0
        } else {
            val a = deg(acos(((sin(rad(latDeg)) * cos(rad(zen)) - sin(rad(decl))) / denom).coerceIn(-1.0, 1.0)))
            if (ha > 0) (a + 180) % 360 else (540 - a) % 360
        }
        val elev = 90 - zen
        return Horizontal(az, if (refraction) elev + refractionDeg(elev) else elev)
    }

    /**
     * Sunrise, solar noon and sunset for the UTC calendar day containing [dayEpochMs] (standard -0.833 deg altitude).
     */
    fun day(dayEpochMs: Long, latDeg: Double, lonDeg: Double): Day {
        val midnight = (floor(dayEpochMs / MS_PER_DAY) * MS_PER_DAY).toLong()
        // Two passes: evaluate declination / EoT near the event for better accuracy.
        var noonMin = 720 - 4 * lonDeg
        repeat(2) { noonMin = 720 - 4 * lonDeg - declinationAndEot(midnight + (noonMin * 60_000).toLong()).second }
        val noonMs = midnight + (noonMin * 60_000).toLong()
        fun event(sign: Int): Pair<Long?, Int> {
            var minutes = noonMin
            var state = 0
            repeat(2) {
                val (decl, eot) = declinationAndEot(midnight + (minutes * 60_000).toLong())
                val cosHa = cos(rad(90.833)) / (cos(rad(latDeg)) * cos(rad(decl))) - tan(rad(latDeg)) * tan(rad(decl))
                if (cosHa < -1) { state = 1; return null to 1 }
                if (cosHa > 1) { state = -1; return null to -1 }
                val ha = deg(acos(cosHa))
                minutes = 720 - 4 * (lonDeg - sign * ha) - eot
            }
            return (midnight + (minutes * 60_000).toLong()) to state
        }
        val (rise, s1) = event(-1)
        val (set, _) = event(+1)
        return Day(rise, noonMs, set, polarDay = s1 == 1, polarNight = s1 == -1)
    }

    /** Sun positions from [startEpochMs] over [hours] every [stepMinutes], keeping only points above [minElevationDeg]. */
    fun path(
        startEpochMs: Long,
        latDeg: Double,
        lonDeg: Double,
        hours: Int = 24,
        stepMinutes: Int = 30,
        minElevationDeg: Double = -2.0,
    ): List<Pair<Long, Horizontal>> =
        (0..hours * 60 step stepMinutes).map { startEpochMs + it * 60_000L }
            .map { it to at(it, latDeg, lonDeg) }
            .filter { it.second.elevationDeg >= minElevationDeg }
}
