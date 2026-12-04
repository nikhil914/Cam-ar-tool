package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.geom.Polygons
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Rotated rectangle. [width] >= [height]; [angleDeg] in [0, 180) is the direction of the long side measured from
 * the +x axis toward +y (clockwise on screen, where y points down).
 */
data class RotatedRect(val center: Point2, val width: Double, val height: Double, val angleDeg: Double) {
    val area: Double get() = width * height
    val aspectRatio: Double get() = if (height <= 1e-9) Double.POSITIVE_INFINITY else width / height

    fun corners(): List<Point2> {
        val a = Math.toRadians(angleDeg)
        val u = Point2(cos(a), sin(a)) * (width / 2)
        val v = Point2(-sin(a), cos(a)) * (height / 2)
        return listOf(center - u - v, center + u - v, center + u + v, center - u + v)
    }

    companion object {
        /** Builds a normalised rect (long side first, angle in [0, 180)). */
        fun normalized(center: Point2, w: Double, h: Double, angleDeg: Double): RotatedRect {
            var ww = w
            var hh = h
            var a = angleDeg
            if (hh > ww) {
                val t = ww; ww = hh; hh = t
                a += 90.0
            }
            a %= 180.0
            if (a < 0) a += 180.0
            if (a >= 180.0 - 1e-9) a = 0.0
            return RotatedRect(center, ww, hh, a)
        }
    }
}

/** Minimum-area enclosing rectangle via rotating calipers on the convex hull (O(n) after the hull). */
object RotatingCalipers {

    fun minAreaRect(points: List<Point2>): RotatedRect = minAreaRectOfHull(Polygons.convexHull(points))

    /** [hull] must be a convex polygon without repeated points (either winding). */
    fun minAreaRectOfHull(hull: List<Point2>): RotatedRect {
        require(hull.isNotEmpty()) { "empty hull" }
        if (hull.size == 1) return RotatedRect(hull[0], 0.0, 0.0, 0.0)
        if (hull.size == 2) {
            val d = hull[1] - hull[0]
            val len = sqrt(d.dot(d))
            return RotatedRect.normalized((hull[0] + hull[1]) * 0.5, len, 0.0, Math.toDegrees(atan2(d.y, d.x)))
        }
        // Counter-clockwise in the math sense (positive shoelace area): interior lies left of each edge.
        val p = if (Polygons.signedArea(hull) >= 0) hull else hull.asReversed()
        val n = p.size
        val xs = DoubleArray(n) { p[it].x }
        val ys = DoubleArray(n) { p[it].y }
        var right = 0
        var top = 0
        var left = 0
        var bestArea = Double.MAX_VALUE
        var best = RotatedRect(p[0], 0.0, 0.0, 0.0)
        for (i in 0 until n) {
            val j = (i + 1) % n
            var ux = xs[j] - xs[i]
            var uy = ys[j] - ys[i]
            val len = sqrt(ux * ux + uy * uy)
            if (len < 1e-12) continue
            ux /= len
            uy /= len
            val nx = -uy
            val ny = ux
            if (i == 0) right = j
            var guard = 0
            while (guard++ < n && dot(xs, ys, (right + 1) % n, ux, uy) > dot(xs, ys, right, ux, uy) + 1e-12) right = (right + 1) % n
            if (i == 0) top = right
            guard = 0
            while (guard++ < n && dot(xs, ys, (top + 1) % n, nx, ny) > dot(xs, ys, top, nx, ny) + 1e-12) top = (top + 1) % n
            if (i == 0) left = top
            guard = 0
            while (guard++ < n && dot(xs, ys, (left + 1) % n, ux, uy) < dot(xs, ys, left, ux, uy) - 1e-12) left = (left + 1) % n
            val maxU = dot(xs, ys, right, ux, uy)
            val minU = dot(xs, ys, left, ux, uy)
            val minN = dot(xs, ys, i, nx, ny)
            val maxN = dot(xs, ys, top, nx, ny)
            val w = maxU - minU
            val h = maxN - minN
            val area = w * h
            if (area < bestArea - 1e-9) {
                bestArea = area
                val cu = (minU + maxU) / 2
                val cn = (minN + maxN) / 2
                val c = Point2(ux * cu + nx * cn, uy * cu + ny * cn)
                best = RotatedRect.normalized(c, w, h, Math.toDegrees(atan2(uy, ux)))
            }
        }
        return best
    }

    private fun dot(xs: DoubleArray, ys: DoubleArray, i: Int, ux: Double, uy: Double) = xs[i] * ux + ys[i] * uy

    /** Brute-force reference (projects all points for every hull edge); used by tests. */
    internal fun minAreaRectBruteForce(points: List<Point2>): Double {
        val hull = Polygons.convexHull(points)
        var best = Double.MAX_VALUE
        for (i in hull.indices) {
            val a = hull[i]
            val b = hull[(i + 1) % hull.size]
            val d = b - a
            val len = sqrt(d.dot(d))
            if (len < 1e-12) continue
            val u = d * (1 / len)
            val nn = Point2(-u.y, u.x)
            var minU = Double.MAX_VALUE; var maxU = -Double.MAX_VALUE
            var minN = Double.MAX_VALUE; var maxN = -Double.MAX_VALUE
            for (q in hull) {
                minU = min(minU, q.dot(u)); maxU = max(maxU, q.dot(u))
                minN = min(minN, q.dot(nn)); maxN = max(maxN, q.dot(nn))
            }
            best = min(best, (maxU - minU) * (maxN - minN))
        }
        return best
    }
}
