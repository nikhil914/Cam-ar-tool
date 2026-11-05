package com.realworldmagic.core.geom

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Immutable 2D point in image (pixel) or world (mm) coordinates, depending on context. */
data class Point2(val x: Double, val y: Double) {
    operator fun plus(o: Point2) = Point2(x + o.x, y + o.y)
    operator fun minus(o: Point2) = Point2(x - o.x, y - o.y)
    operator fun times(s: Double) = Point2(x * s, y * s)
    fun distanceTo(o: Point2): Double = hypot(x - o.x, y - o.y)
    fun cross(o: Point2): Double = x * o.y - y * o.x
    fun dot(o: Point2): Double = x * o.x + y * o.y
}

/** Axis-aligned rectangle. `right`/`bottom` are exclusive-ish bounds; only geometry is implied. */
data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top
    val area: Double get() = max(0.0, width) * max(0.0, height)
    val center: Point2 get() = Point2((left + right) / 2, (top + bottom) / 2)

    fun intersect(o: Box): Box? {
        val l = max(left, o.left)
        val t = max(top, o.top)
        val r = min(right, o.right)
        val b = min(bottom, o.bottom)
        return if (r > l && b > t) Box(l, t, r, b) else null
    }

    /** Intersection over union, in [0, 1]. */
    fun iou(o: Box): Double {
        val inter = intersect(o)?.area ?: return 0.0
        val union = area + o.area - inter
        return if (union <= 0.0) 0.0 else inter / union
    }

    companion object {
        fun of(points: List<Point2>): Box {
            require(points.isNotEmpty()) { "points must not be empty" }
            return Box(
                points.minOf { it.x }, points.minOf { it.y },
                points.maxOf { it.x }, points.maxOf { it.y },
            )
        }
    }
}

/** Polygon helpers. Points are in order (either winding). */
object Polygons {
    /** Signed shoelace area; positive for counter-clockwise in a y-up frame. */
    fun signedArea(pts: List<Point2>): Double {
        if (pts.size < 3) return 0.0
        var s = 0.0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            s += a.x * b.y - b.x * a.y
        }
        return s / 2.0
    }

    fun area(pts: List<Point2>): Double = abs(signedArea(pts))

    fun perimeter(pts: List<Point2>, closed: Boolean = true): Double {
        if (pts.size < 2) return 0.0
        var p = 0.0
        for (i in 0 until pts.size - 1) p += pts[i].distanceTo(pts[i + 1])
        if (closed) p += pts.last().distanceTo(pts.first())
        return p
    }

    fun centroid(pts: List<Point2>): Point2 {
        require(pts.isNotEmpty())
        return Point2(pts.sumOf { it.x } / pts.size, pts.sumOf { it.y } / pts.size)
    }

    /** Andrew's monotone chain convex hull. Returns hull in counter-clockwise order (y-up). */
    fun convexHull(points: List<Point2>): List<Point2> {
        val pts = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (pts.size < 3) return pts
        val lower = ArrayList<Point2>()
        for (p in pts) {
            while (lower.size >= 2 && (lower[lower.size - 1] - lower[lower.size - 2]).cross(p - lower[lower.size - 2]) <= 0) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = ArrayList<Point2>()
        for (p in pts.asReversed()) {
            while (upper.size >= 2 && (upper[upper.size - 1] - upper[upper.size - 2]).cross(p - upper[upper.size - 2]) <= 0) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }

    fun isConvex(pts: List<Point2>): Boolean {
        if (pts.size < 4) return pts.size == 3
        var sign = 0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val c = pts[(i + 2) % pts.size]
            val z = (b - a).cross(c - b)
            if (abs(z) < 1e-9) continue
            val s = if (z > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }
}
