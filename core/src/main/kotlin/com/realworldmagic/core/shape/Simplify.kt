package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.geom.Polygons
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.sqrt

/** Polyline / polygon simplification. */
object Simplify {

    fun pointSegmentDistance(p: Point2, a: Point2, b: Point2): Double {
        val vx = b.x - a.x
        val vy = b.y - a.y
        val len2 = vx * vx + vy * vy
        if (len2 <= 1e-18) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * vx + (p.y - a.y) * vy) / len2).coerceIn(0.0, 1.0)
        return hypot(p.x - (a.x + t * vx), p.y - (a.y + t * vy))
    }

    /** Ramer–Douglas–Peucker on an open polyline; endpoints are always kept. Iterative (no recursion). */
    fun rdp(points: List<Point2>, epsilon: Double): List<Point2> {
        val n = points.size
        if (n <= 2) return points.toList()
        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true
        val stack = IntArray(2 * n)
        var sp = 0
        stack[sp++] = 0
        stack[sp++] = n - 1
        while (sp > 0) {
            val e = stack[--sp]
            val s = stack[--sp]
            if (e - s < 2) continue
            val a = points[s]
            val b = points[e]
            var maxD = -1.0
            var idx = -1
            for (i in s + 1 until e) {
                val d = pointSegmentDistance(points[i], a, b)
                if (d > maxD) {
                    maxD = d
                    idx = i
                }
            }
            if (maxD > epsilon) {
                keep[idx] = true
                stack[sp++] = s
                stack[sp++] = idx
                stack[sp++] = idx
                stack[sp++] = e
            }
        }
        val out = ArrayList<Point2>()
        for (i in 0 until n) if (keep[i]) out.add(points[i])
        return out
    }

    /**
     * RDP for a closed polygon: splits at two far-apart anchor points (farthest from point 0, then farthest from
     * that), simplifies both chains and joins them. Output keeps the input winding.
     */
    fun rdpClosed(points: List<Point2>, epsilon: Double): List<Point2> {
        val n = points.size
        if (n <= 3) return points.toList()
        val i1 = farthestFrom(points, points[0])
        val i2 = farthestFrom(points, points[i1])
        val a = minOf(i1, i2)
        val b = maxOf(i1, i2)
        if (a == b) return listOf(points[0])
        val chain1 = points.subList(a, b + 1)
        val chain2 = ArrayList<Point2>(n - b + a + 1)
        for (i in b until n) chain2.add(points[i])
        for (i in 0..a) chain2.add(points[i])
        val r1 = rdp(chain1, epsilon)
        val r2 = rdp(chain2, epsilon)
        val out = ArrayList<Point2>(r1.size + r2.size)
        for (i in 0 until r1.size - 1) out.add(r1[i])
        for (i in 0 until r2.size - 1) out.add(r2[i])
        return out
    }

    /** OpenCV-style approxPolyDP: epsilon is a fraction of the (closed or open) perimeter. */
    fun approxPolyDP(points: List<Point2>, epsilonFraction: Double, closed: Boolean = true): List<Point2> {
        val eps = epsilonFraction * Polygons.perimeter(points, closed)
        return if (closed) rdpClosed(points, eps) else rdp(points, eps)
    }

    /**
     * Repeatedly removes vertices of a closed polygon whose interior angle exceeds [maxAngleDeg] (nearly straight)
     * or that coincide with a neighbour. Never reduces below 3 vertices.
     */
    fun removeCollinear(poly: List<Point2>, maxAngleDeg: Double = 165.0): List<Point2> {
        val pts = ArrayList(poly)
        var changed = true
        while (changed && pts.size > 3) {
            changed = false
            var worst = -1
            var worstAngle = maxAngleDeg
            for (i in pts.indices) {
                val ang = interiorAngleDeg(pts[(i - 1 + pts.size) % pts.size], pts[i], pts[(i + 1) % pts.size])
                if (ang > worstAngle) {
                    worstAngle = ang
                    worst = i
                }
            }
            if (worst >= 0) {
                pts.removeAt(worst)
                changed = true
            }
        }
        return pts
    }

    /** Angle at [b] between rays b->a and b->c, in degrees [0, 180]. Degenerate (zero-length) rays give 180. */
    fun interiorAngleDeg(a: Point2, b: Point2, c: Point2): Double {
        val ux = a.x - b.x
        val uy = a.y - b.y
        val vx = c.x - b.x
        val vy = c.y - b.y
        val nu = sqrt(ux * ux + uy * uy)
        val nv = sqrt(vx * vx + vy * vy)
        if (nu < 1e-9 || nv < 1e-9) return 180.0
        val cos = ((ux * vx + uy * vy) / (nu * nv)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(cos))
    }

    private fun farthestFrom(points: List<Point2>, p: Point2): Int {
        var best = 0
        var bestD = -1.0
        for (i in points.indices) {
            val dx = points[i].x - p.x
            val dy = points[i].y - p.y
            val d = dx * dx + dy * dy
            if (d > bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }
}
