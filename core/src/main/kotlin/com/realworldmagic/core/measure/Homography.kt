package com.realworldmagic.core.measure

import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.geom.Polygons
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** Small dense linear solver. */
object LinearSystems {
    /**
     * Solves A·x = b by Gaussian elimination with partial pivoting. [a] is n x n (row-major, copied).
     * @throws IllegalArgumentException if the system is (numerically) singular.
     */
    fun solve(a: Array<DoubleArray>, b: DoubleArray, epsilon: Double = 1e-12): DoubleArray {
        val n = b.size
        require(a.size == n && a.all { it.size == n }) { "matrix must be ${n}x$n" }
        val m = Array(n) { i -> DoubleArray(n + 1).also { row -> a[i].copyInto(row); row[n] = b[i] } }
        val scale = a.maxOf { r -> r.maxOf { abs(it) } }.takeIf { it > 0 } ?: 1.0
        for (col in 0 until n) {
            var piv = col
            for (r in col + 1 until n) if (abs(m[r][col]) > abs(m[piv][col])) piv = r
            require(abs(m[piv][col]) > epsilon * scale) { "singular matrix" }
            if (piv != col) { val t = m[piv]; m[piv] = m[col]; m[col] = t }
            val p = m[col][col]
            for (r in col + 1 until n) {
                val f = m[r][col] / p
                if (f == 0.0) continue
                for (c in col until n + 1) m[r][c] -= f * m[col][c]
            }
        }
        val x = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var s = m[r][n]
            for (c in r + 1 until n) s -= m[r][c] * x[c]
            x[r] = s / m[r][r]
        }
        return x
    }
}

/** 3x3 projective transform, row-major [m] (9 values). */
class Homography(m: DoubleArray) {
    val m: DoubleArray = m.copyOf()

    init { require(m.size == 9) { "homography needs 9 values" } }

    fun apply(p: Point2): Point2 {
        val w = m[6] * p.x + m[7] * p.y + m[8]
        require(abs(w) > 1e-15) { "point maps to infinity" }
        return Point2((m[0] * p.x + m[1] * p.y + m[2]) / w, (m[3] * p.x + m[4] * p.y + m[5]) / w)
    }

    fun applyAll(points: List<Point2>): List<Point2> = points.map(::apply)

    val determinant: Double
        get() = m[0] * (m[4] * m[8] - m[5] * m[7]) -
            m[1] * (m[3] * m[8] - m[5] * m[6]) +
            m[2] * (m[3] * m[7] - m[4] * m[6])

    fun inverse(): Homography {
        val d = determinant
        require(abs(d) > 1e-18) { "homography is singular" }
        val inv = doubleArrayOf(
            m[4] * m[8] - m[5] * m[7], m[2] * m[7] - m[1] * m[8], m[1] * m[5] - m[2] * m[4],
            m[5] * m[6] - m[3] * m[8], m[0] * m[8] - m[2] * m[6], m[2] * m[3] - m[0] * m[5],
            m[3] * m[7] - m[4] * m[6], m[1] * m[6] - m[0] * m[7], m[0] * m[4] - m[1] * m[3],
        )
        return Homography(inv.map { it / d }.toDoubleArray()).normalized()
    }

    /** this ∘ other (apply [other] first). */
    operator fun times(o: Homography): Homography {
        val r = DoubleArray(9)
        for (i in 0 until 3) for (j in 0 until 3) {
            var s = 0.0
            for (k in 0 until 3) s += m[i * 3 + k] * o.m[k * 3 + j]
            r[i * 3 + j] = s
        }
        return Homography(r)
    }

    /** Scaled so that h33 = 1 (when possible). */
    fun normalized(): Homography {
        val s = if (abs(m[8]) > 1e-15) m[8] else sqrt(m.sumOf { it * it })
        return Homography(m.map { it / s }.toDoubleArray())
    }

    override fun toString(): String = "Homography(${m.joinToString()})"

    companion object {
        val IDENTITY = Homography(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))

        /**
         * Direct Linear Transform from exactly 4 correspondences (src[i] -> dst[i]), with Hartley
         * normalization for conditioning. Solves the 8x8 system with h33 = 1.
         */
        fun fromCorrespondences(src: List<Point2>, dst: List<Point2>): Homography {
            require(src.size == 4 && dst.size == 4) { "need exactly 4 point pairs" }
            val ts = normalizingTransform(src)
            val td = normalizingTransform(dst)
            val s = ts.applyAll(src)
            val d = td.applyAll(dst)
            val a = Array(8) { DoubleArray(8) }
            val b = DoubleArray(8)
            for (i in 0 until 4) {
                val (x, y) = s[i]
                val (u, v) = d[i]
                a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y)
                b[2 * i] = u
                a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y)
                b[2 * i + 1] = v
            }
            val h = try {
                LinearSystems.solve(a, b)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("degenerate point configuration (3 collinear points?)", e)
            }
            val hn = Homography(doubleArrayOf(h[0], h[1], h[2], h[3], h[4], h[5], h[6], h[7], 1.0))
            return (td.inverse() * hn * ts).normalized()
        }

        /** Similarity moving the centroid to the origin and the mean distance to sqrt(2). */
        private fun normalizingTransform(pts: List<Point2>): Homography {
            val c = Polygons.centroid(pts)
            val meanDist = pts.sumOf { it.distanceTo(c) } / pts.size
            val k = if (meanDist > 0) sqrt(2.0) / meanDist else 1.0
            return Homography(doubleArrayOf(k, 0.0, -k * c.x, 0.0, k, -k * c.y, 0.0, 0.0, 1.0))
        }
    }
}

/**
 * Perspective-correct measurement on a plane, calibrated by a reference rectangle lying on that plane.
 *
 * [imageCorners] are the reference's corners in the image, in order: top-left, top-right, bottom-right,
 * bottom-left of the reference (i.e. going around it; use [orderCorners] for unordered detections).
 * The first edge (corner 0 -> 1) has real length [widthMm], the second (1 -> 2) [heightMm].
 * Plane coordinates are in mm with the reference's top-left corner at the origin.
 */
class PlanarMeasurer(imageCorners: List<Point2>, val widthMm: Double, val heightMm: Double) {
    init {
        require(imageCorners.size == 4) { "need 4 corners" }
        require(widthMm > 0 && heightMm > 0) { "reference size must be positive" }
    }

    val imageCorners: List<Point2> = imageCorners.toList()
    val imageToPlane: Homography = Homography.fromCorrespondences(
        imageCorners,
        listOf(Point2(0.0, 0.0), Point2(widthMm, 0.0), Point2(widthMm, heightMm), Point2(0.0, heightMm)),
    )
    val planeToImage: Homography = imageToPlane.inverse()

    fun toPlane(imagePoint: Point2): Point2 = imageToPlane.apply(imagePoint)
    fun toImage(planePointMm: Point2): Point2 = planeToImage.apply(planePointMm)

    fun distanceMm(a: Point2, b: Point2): Double = toPlane(a).distanceTo(toPlane(b))
    fun distance(a: Point2, b: Point2): Length = Length.ofMillimeters(distanceMm(a, b))

    fun polylineLengthMm(points: List<Point2>, closed: Boolean = false): Double =
        Polygons.perimeter(points.map(::toPlane), closed)

    fun areaMm2(polygon: List<Point2>): Double = Polygons.area(polygon.map(::toPlane))
    fun area(polygon: List<Point2>): Area = Area.ofSquareMillimeters(areaMm2(polygon))

    /** Angle (radians, in [0, π]) at [vertex] between rays to [a] and [b], measured on the plane. */
    fun angleRad(a: Point2, vertex: Point2, b: Point2): Double {
        val v = toPlane(vertex)
        val p = toPlane(a) - v
        val q = toPlane(b) - v
        return abs(atan2(p.cross(q), p.dot(q)))
    }

    companion object {
        /**
         * Builds a measurer for a rectangular [reference]. If [autoOrient], the reference's long side is
         * assigned to whichever pair of opposite image edges is longer on average.
         */
        fun forReference(imageCorners: List<Point2>, reference: ReferenceObject, autoOrient: Boolean = true): PlanarMeasurer {
            require(reference.shape == ReferenceShape.RECTANGLE) { "${reference.name} is not a rectangle" }
            var w = reference.widthMm
            var h = reference.heightMm
            if (autoOrient) {
                val c = imageCorners
                val firstPair = c[0].distanceTo(c[1]) + c[2].distanceTo(c[3])
                val secondPair = c[1].distanceTo(c[2]) + c[3].distanceTo(c[0])
                w = if (firstPair >= secondPair) reference.longSideMm else reference.shortSideMm
                h = if (firstPair >= secondPair) reference.shortSideMm else reference.longSideMm
            }
            return PlanarMeasurer(imageCorners, w, h)
        }

        /**
         * Orders 4 image points (y-down) as top-left, top-right, bottom-right, bottom-left
         * by sorting around the centroid.
         */
        fun orderCorners(points: List<Point2>): List<Point2> {
            require(points.size == 4) { "need 4 points" }
            val c = Polygons.centroid(points)
            // Clockwise on screen (y down) == increasing atan2(dy, dx).
            val sorted = points.sortedBy { atan2(it.y - c.y, it.x - c.x) }
            val start = sorted.indices.minBy { sorted[it].x + sorted[it].y }
            return List(4) { sorted[(start + it) % 4] }
        }
    }
}

/**
 * Uniform pixel-to-mm scale for a fronto-parallel plane (camera looking straight at it),
 * typically calibrated from a coin of known diameter.
 */
class FrontoParallelScale(val pixelsPerMm: Double) {
    init { require(pixelsPerMm > 0) { "pixelsPerMm must be positive" } }

    fun toMm(pixels: Double): Double = pixels / pixelsPerMm
    fun distanceMm(a: Point2, b: Point2): Double = toMm(a.distanceTo(b))
    fun distance(a: Point2, b: Point2): Length = Length.ofMillimeters(distanceMm(a, b))
    fun areaMm2(polygon: List<Point2>): Double = Polygons.area(polygon) / (pixelsPerMm * pixelsPerMm)

    companion object {
        fun fromCircle(diameterPx: Double, diameterMm: Double): FrontoParallelScale {
            require(diameterPx > 0 && diameterMm > 0)
            return FrontoParallelScale(diameterPx / diameterMm)
        }

        fun fromCircle(diameterPx: Double, reference: ReferenceObject): FrontoParallelScale {
            require(reference.isCircle) { "${reference.name} is not a circle" }
            return fromCircle(diameterPx, reference.diameterMm)
        }

        /**
         * A tilted circle images (approximately) as an ellipse whose major axis keeps the true diameter's
         * scale, so the major axis is used. The minor/major ratio ≈ cos(tilt) is a tilt indicator.
         */
        fun fromEllipse(majorAxisPx: Double, minorAxisPx: Double, diameterMm: Double): FrontoParallelScale {
            require(majorAxisPx >= minorAxisPx) { "major axis must be >= minor axis" }
            return fromCircle(majorAxisPx, diameterMm)
        }

        /** Estimated tilt (radians) of a circle from its imaged ellipse axes. */
        fun tiltFromEllipseRad(majorAxisPx: Double, minorAxisPx: Double): Double =
            kotlin.math.acos((minorAxisPx / majorAxisPx).coerceIn(0.0, 1.0))
    }
}
