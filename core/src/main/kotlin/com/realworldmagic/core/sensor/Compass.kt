package com.realworldmagic.core.sensor

import com.realworldmagic.core.measure.Vec3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tilt-compensated compass, following the same math as Android's SensorManager.getRotationMatrix:
 * East = magnetic x gravity, North = gravity x East (device frame, gravity reading points up at rest).
 */
object Compass {
    enum class Axis {
        /** Direction the top edge of the phone points (map apps, phone held flat). */
        DEVICE_TOP,
        /** Direction the back camera looks (camera overlay, phone held upright). */
        BACK_CAMERA,
    }

    /**
     * Heading in degrees [0, 360) clockwise from north, or null when the vectors are degenerate
     * (free fall, magnetic field parallel to gravity).
     * @param declinationDeg add to convert magnetic north to true north (from android.hardware.GeomagneticField).
     */
    fun headingDeg(gravity: Vec3, magnetic: Vec3, axis: Axis = Axis.DEVICE_TOP, declinationDeg: Double = 0.0): Double? {
        val east = magnetic.cross(gravity)
        if (east.length < 1e-6 || gravity.length < 1e-6) return null
        val e = east.normalized()
        val n = gravity.normalized().cross(e)
        val rad = when (axis) {
            Axis.DEVICE_TOP -> atan2(e.y, n.y)
            Axis.BACK_CAMERA -> atan2(-e.z, -n.z)
        }
        return normalizeDeg(Math.toDegrees(rad) + declinationDeg)
    }

    fun normalizeDeg(deg: Double): Double {
        val d = deg % 360.0
        return if (d < 0) d + 360.0 else d
    }

    /** Smallest signed difference b - a in degrees, in (-180, 180]. */
    fun deltaDeg(a: Double, b: Double): Double {
        var d = (b - a) % 360.0
        if (d <= -180) d += 360.0
        if (d > 180) d -= 360.0
        return d
    }

    /** Circular mean of angles in degrees; null for an empty list or perfectly opposed angles. */
    fun circularMeanDeg(angles: List<Double>): Double? {
        if (angles.isEmpty()) return null
        var s = 0.0
        var c = 0.0
        for (a in angles) {
            val r = a * PI / 180
            s += sin(r); c += cos(r)
        }
        if (s * s + c * c < 1e-12) return null
        return normalizeDeg(Math.toDegrees(atan2(s, c)))
    }

    /** 16-point compass label, e.g. "NNE". */
    fun cardinal(deg: Double): String {
        val names = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        return names[((normalizeDeg(deg) + 11.25) / 22.5).toInt() % 16]
    }
}

/** Exponential smoothing for angles that wraps correctly across 0/360. */
class AngleFilter(val alpha: Double = 0.2) {
    init {
        require(alpha in 0.0..1.0)
    }

    var value: Double? = null
        private set

    fun filter(deg: Double): Double {
        val v = value
        val next = if (v == null) Compass.normalizeDeg(deg) else Compass.normalizeDeg(v + alpha * Compass.deltaDeg(v, deg))
        value = next
        return next
    }

    fun reset() {
        value = null
    }
}
