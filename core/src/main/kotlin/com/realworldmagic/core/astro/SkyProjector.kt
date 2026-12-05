package com.realworldmagic.core.astro

import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.measure.Vec3
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Projects sky directions (azimuth / elevation) into a camera preview, for sun-path and compass overlays.
 * World frame is East-North-Up. The camera looks along azimuth [headingDeg] tilted up by [elevationDeg];
 * [rollDeg] is the clockwise rotation of the phone around the optical axis, seen from behind.
 */
class SkyProjector(
    val headingDeg: Double,
    val elevationDeg: Double,
    val rollDeg: Double,
    /** Field of view across the view's width and height, in degrees. */
    val hFovDeg: Double,
    val vFovDeg: Double,
    val viewWidth: Double,
    val viewHeight: Double,
) {
    private val forward = direction(headingDeg, elevationDeg)
    private val right: Vec3
    private val up: Vec3

    init {
        require(hFovDeg in 1.0..179.0 && vFovDeg in 1.0..179.0)
        val h = Math.toRadians(headingDeg)
        val r0 = Vec3(cos(h), -sin(h), 0.0)
        val u0 = r0.cross(forward)
        val p = Math.toRadians(rollDeg)
        right = r0 * cos(p) - u0 * sin(p)
        up = u0 * cos(p) + r0 * sin(p)
    }

    /** View point for a sky direction, or null when it is behind the camera. May lie outside the view. */
    fun project(azimuthDeg: Double, elevationDeg: Double): Point2? {
        val d = direction(azimuthDeg, elevationDeg)
        val z = d.dot(forward)
        if (z <= 1e-6) return null
        val x = d.dot(right) / z / tan(Math.toRadians(hFovDeg / 2))
        val y = d.dot(up) / z / tan(Math.toRadians(vFovDeg / 2))
        return Point2(viewWidth / 2 * (1 + x), viewHeight / 2 * (1 - y))
    }

    fun isInView(p: Point2, margin: Double = 0.0) =
        p.x >= -margin && p.y >= -margin && p.x <= viewWidth + margin && p.y <= viewHeight + margin

    companion object {
        /** Unit vector in ENU for an azimuth (clockwise from north) and elevation. */
        fun direction(azimuthDeg: Double, elevationDeg: Double): Vec3 {
            val a = Math.toRadians(azimuthDeg)
            val e = Math.toRadians(elevationDeg)
            return Vec3(cos(e) * sin(a), cos(e) * cos(a), sin(e))
        }

        /**
         * Field of view of a FILL_CENTER preview of size [viewW] x [viewH] showing a sensor whose upright
         * field of view is [sensorHFovDeg] x [sensorVFovDeg]: the crop shrinks one axis.
         */
        fun croppedFov(sensorHFovDeg: Double, sensorVFovDeg: Double, viewW: Double, viewH: Double): Pair<Double, Double> {
            val th = tan(Math.toRadians(sensorHFovDeg / 2))
            val tv = tan(Math.toRadians(sensorVFovDeg / 2))
            val viewAspect = viewW / viewH
            val sensorAspect = th / tv
            return if (viewAspect < sensorAspect) {
                val nh = tv * viewAspect
                Math.toDegrees(2 * kotlin.math.atan(nh)) to sensorVFovDeg
            } else {
                val nv = th / viewAspect
                sensorHFovDeg to Math.toDegrees(2 * kotlin.math.atan(nv))
            }
        }
    }
}
