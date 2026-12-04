package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Box
import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.geom.Polygons
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class ShapeType(val displayName: String) {
    TRIANGLE("Triangle"),
    SQUARE("Square"),
    RECTANGLE("Rectangle"),
    /** Four corners without right angles, e.g. a rectangle seen in perspective. */
    QUADRILATERAL("Quadrilateral"),
    PENTAGON("Pentagon"),
    HEXAGON("Hexagon"),
    CIRCLE("Circle"),
    ELLIPSE("Ellipse"),
    UNKNOWN("Shape"),
}

data class DetectedShape(
    val type: ShapeType,
    /** Traced outer boundary (pixel centres). */
    val contour: List<Point2>,
    /** Simplified polygon; for circles and ellipses this is the contour hull. */
    val polygon: List<Point2>,
    val box: Box,
    val center: Point2,
    /** Rotation of the minimum-area rectangle, degrees. */
    val rotationDeg: Double,
    /** 0..1, how well the contour matches the ideal shape. */
    val confidence: Double,
    val areaPx: Double,
    /** Minimum-area bounding rectangle (useful for measuring and card detection). */
    val minRect: RotatedRect,
)

/** Geometric features of a contour, exposed for tuning and tests. */
data class ShapeFeatures(
    val area: Double,
    val perimeter: Double,
    val circularity: Double,
    val solidity: Double,
    val aspectRatio: Double,
    val vertexCount: Int,
    val convex: Boolean,
    val ellipseMeanResidual: Double,
    val ellipseMaxResidual: Double,
)

/**
 * Rule-based classifier. Order of tests:
 * 1. Ellipse fit: contour points expressed in the min-area-rect frame should satisfy
 *    (x/a)^2 + (y/b)^2 = 1. Small mean and max residuals mean circle (aspect < [squareAspect]) or ellipse.
 *    The max-residual bound rejects hexagons, whose edge midpoints sit at 0.866 r.
 * 2. Polygon: Douglas-Peucker with epsilon = [epsilonFraction] x perimeter, then vertex count,
 *    convexity, solidity and corner angles.
 */
class ShapeClassifier(
    val epsilonFraction: Double = 0.03,
    val squareAspect: Double = 1.15,
    val rightAngleToleranceDeg: Double = 15.0,
    val minSolidity: Double = 0.88,
    val ellipseMeanTolerance: Double = 0.045,
    val ellipseMaxTolerance: Double = 0.11,
) {
    fun features(contour: List<Point2>): ShapeFeatures {
        val hull = Polygons.convexHull(contour)
        val area = Polygons.area(contour)
        val perimeter = Polygons.perimeter(contour)
        val hullArea = Polygons.area(hull)
        val rect = RotatingCalipers.minAreaRectOfHull(hull)
        val longSide = max(rect.width, rect.height)
        val shortSide = max(1e-9, min(rect.width, rect.height))
        val poly = polygonOf(contour)
        val (meanRes, maxRes) = ellipseResiduals(contour, rect)
        return ShapeFeatures(
            area = area,
            perimeter = perimeter,
            circularity = if (perimeter > 0) 4 * PI * area / (perimeter * perimeter) else 0.0,
            solidity = if (hullArea > 0) area / hullArea else 0.0,
            aspectRatio = longSide / shortSide,
            vertexCount = poly.size,
            convex = Polygons.isConvex(poly),
            ellipseMeanResidual = meanRes,
            ellipseMaxResidual = maxRes,
        )
    }

    fun polygonOf(contour: List<Point2>): List<Point2> =
        Simplify.removeCollinear(Simplify.approxPolyDP(contour, epsilonFraction, closed = true))

    fun classify(contour: List<Point2>): DetectedShape? {
        if (contour.size < 8) return null
        val hull = Polygons.convexHull(contour)
        if (hull.size < 3) return null
        val rect = RotatingCalipers.minAreaRectOfHull(hull)
        val f = features(contour)
        val box = Box.of(contour)
        val center = Polygons.centroid(hull)

        fun result(type: ShapeType, polygon: List<Point2>, confidence: Double) = DetectedShape(
            type = type, contour = contour, polygon = polygon, box = box, center = center,
            rotationDeg = rect.angleDeg, confidence = confidence.coerceIn(0.0, 1.0), areaPx = f.area, minRect = rect,
        )

        // 1. Smooth closed curves.
        if (f.ellipseMeanResidual < ellipseMeanTolerance && f.ellipseMaxResidual < ellipseMaxTolerance && f.solidity > 0.9) {
            val conf = 1.0 - f.ellipseMeanResidual / ellipseMeanTolerance * 0.5
            return if (f.aspectRatio < squareAspect) {
                result(ShapeType.CIRCLE, hull, conf)
            } else {
                result(ShapeType.ELLIPSE, hull, conf)
            }
        }

        // 2. Polygons.
        val poly = polygonOf(contour)
        if (f.solidity < minSolidity || !Polygons.isConvex(poly)) return result(ShapeType.UNKNOWN, poly, 0.3)
        val solidityScore = ((f.solidity - minSolidity) / (1 - minSolidity)).coerceIn(0.0, 1.0)
        return when (poly.size) {
            3 -> result(ShapeType.TRIANGLE, poly, 0.6 + 0.4 * solidityScore)
            4 -> {
                val dev = maxRightAngleDeviation(poly)
                if (dev <= rightAngleToleranceDeg) {
                    val angleScore = 1 - dev / rightAngleToleranceDeg
                    val conf = 0.5 + 0.25 * angleScore + 0.25 * solidityScore
                    if (f.aspectRatio < squareAspect) result(ShapeType.SQUARE, poly, conf)
                    else result(ShapeType.RECTANGLE, poly, conf)
                } else {
                    result(ShapeType.QUADRILATERAL, poly, 0.5 + 0.3 * solidityScore)
                }
            }
            5 -> result(ShapeType.PENTAGON, poly, 0.5 + 0.4 * solidityScore)
            6 -> result(ShapeType.HEXAGON, poly, 0.5 + 0.4 * solidityScore)
            else -> result(ShapeType.UNKNOWN, poly, 0.3)
        }
    }

    companion object {
        /** Largest |interior angle - 90| over the polygon's corners, degrees. */
        fun maxRightAngleDeviation(poly: List<Point2>): Double {
            var worst = 0.0
            for (i in poly.indices) {
                val a = poly[(i - 1 + poly.size) % poly.size]
                val b = poly[i]
                val c = poly[(i + 1) % poly.size]
                worst = max(worst, abs(Simplify.interiorAngleDeg(a, b, c) - 90.0))
            }
            return worst
        }

        /**
         * Residual of contour points against the ellipse inscribed in [rect]:
         * rho = sqrt((x/a)^2 + (y/b)^2) in the rect frame; returns (mean |rho-1|, max |rho-1|).
         */
        fun ellipseResiduals(contour: List<Point2>, rect: RotatedRect): Pair<Double, Double> {
            val a = rect.width / 2
            val b = rect.height / 2
            if (a <= 0 || b <= 0 || contour.isEmpty()) return 1.0 to 1.0
            val t = rect.angleDeg * PI / 180
            val ct = cos(t)
            val st = sin(t)
            var sum = 0.0
            var worst = 0.0
            for (p in contour) {
                val dx = p.x - rect.center.x
                val dy = p.y - rect.center.y
                val x = dx * ct + dy * st
                val y = -dx * st + dy * ct
                val rho = sqrt((x / a) * (x / a) + (y / b) * (y / b))
                val r = abs(rho - 1)
                sum += r
                if (r > worst) worst = r
            }
            return sum / contour.size to worst
        }
    }
}
