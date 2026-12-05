package com.realworldmagic.core.geom

import kotlin.math.abs
import kotlin.math.atan2

/** Angle helpers for the protractor. Image coordinates: +x right, +y down. */
object Angles {
    /** Angle at [vertex] between rays to [a] and [b], in degrees [0, 180]. Null if a ray has zero length. */
    fun atVertexDeg(a: Point2, vertex: Point2, b: Point2): Double? {
        val u = a - vertex
        val v = b - vertex
        if (u.dot(u) < 1e-12 || v.dot(v) < 1e-12) return null
        return Math.toDegrees(abs(atan2(u.cross(v), u.dot(v))))
    }

    /** Reflex complement of an interior angle (e.g. 90 -> 270). */
    fun reflexDeg(interiorDeg: Double): Double = 360.0 - interiorDeg

    /**
     * Direction of the line p->q measured counter-clockwise from the screen's +x axis, as a person
     * sees it (y flipped), in [0, 180) because a line has no direction.
     */
    fun lineDirectionDeg(p: Point2, q: Point2): Double? {
        val dx = q.x - p.x
        val dy = p.y - q.y
        if (dx * dx + dy * dy < 1e-12) return null
        var d = Math.toDegrees(atan2(dy, dx)) % 180.0
        if (d < 0) d += 180.0
        return d
    }

    /** Acute angle between two lines in degrees [0, 90]. */
    fun betweenLinesDeg(p1: Point2, q1: Point2, p2: Point2, q2: Point2): Double? {
        val a = lineDirectionDeg(p1, q1) ?: return null
        val b = lineDirectionDeg(p2, q2) ?: return null
        val d = abs(a - b) % 180.0
        return if (d > 90.0) 180.0 - d else d
    }

    /** Snaps [deg] to the nearest multiple of [stepDeg] when within [toleranceDeg]; otherwise returns it unchanged. */
    fun snap(deg: Double, stepDeg: Double = 15.0, toleranceDeg: Double = 1.0): Double {
        val nearest = Math.round(deg / stepDeg) * stepDeg
        return if (abs(nearest - deg) <= toleranceDeg) nearest else deg
    }
}
