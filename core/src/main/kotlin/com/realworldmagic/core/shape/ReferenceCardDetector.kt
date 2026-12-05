package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.geom.Polygons
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A detected reference rectangle (card, paper) with its 4 image corners ordered TL, TR, BR, BL. */
data class ReferenceCandidate(
    val corners: List<Point2>,
    /** Ratio of the averaged long edge pair to the short edge pair, in the image. */
    val imageAspect: Double,
    val areaFraction: Double,
    val score: Double,
)

/**
 * Finds a reference rectangle of known aspect ratio among detected shapes. Perspective changes the
 * apparent aspect, so the check is loose ([aspectTolerance]) and opposite edges must be similar
 * (a strongly tilted card is rejected because its measurements would be poor anyway).
 *
 * Credit card ID-1: 85.60 / 53.98 = 1.586. A4: 1.414. US Letter: 1.294.
 */
class ReferenceCardDetector(
    val targetAspect: Double = 85.60 / 53.98,
    // 9% separates card (1.586) from A4 (1.414) while allowing roughly 25 degrees of tilt.
    val aspectTolerance: Double = 0.09,
    val maxOppositeEdgeMismatch: Double = 0.35,
    val minAreaFraction: Double = 0.01,
    val maxAreaFraction: Double = 0.6,
) {
    fun find(shapes: List<DetectedShape>, imageWidth: Int, imageHeight: Int): ReferenceCandidate? {
        val frame = imageWidth.toDouble() * imageHeight
        return shapes.asSequence()
            .filter { it.type == ShapeType.RECTANGLE || it.type == ShapeType.QUADRILATERAL || it.type == ShapeType.SQUARE }
            .filter { it.polygon.size == 4 }
            .mapNotNull { evaluate(it.polygon, frame) }
            .maxByOrNull { it.score }
    }

    fun evaluate(quad: List<Point2>, frameArea: Double): ReferenceCandidate? {
        if (quad.size != 4 || !Polygons.isConvex(quad)) return null
        val c = orderCorners(quad)
        val e = List(4) { c[it].distanceTo(c[(it + 1) % 4]) }
        if (e.any { it <= 1e-6 }) return null
        val pairA = (e[0] + e[2]) / 2
        val pairB = (e[1] + e[3]) / 2
        val mismatch = max(rel(e[0], e[2]), rel(e[1], e[3]))
        if (mismatch > maxOppositeEdgeMismatch) return null
        val aspect = max(pairA, pairB) / min(pairA, pairB)
        val aspectError = abs(aspect - targetAspect) / targetAspect
        if (aspectError > aspectTolerance) return null
        val areaFraction = Polygons.area(c) / frameArea
        if (areaFraction !in minAreaFraction..maxAreaFraction) return null
        val score = (1 - aspectError / aspectTolerance) * 0.6 + (1 - mismatch / maxOppositeEdgeMismatch) * 0.4
        return ReferenceCandidate(c, aspect, areaFraction, score)
    }

    private fun rel(a: Double, b: Double) = abs(a - b) / max(a, b)

    companion object {
        /** Orders 4 points (y-down) as top-left, top-right, bottom-right, bottom-left. */
        fun orderCorners(points: List<Point2>): List<Point2> {
            val c = Polygons.centroid(points)
            val sorted = points.sortedBy { kotlin.math.atan2(it.y - c.y, it.x - c.x) }
            val start = sorted.indices.minBy { sorted[it].x + sorted[it].y }
            return List(4) { sorted[(start + it) % 4] }
        }
    }
}

/**
 * Requires the same card to be seen for [requiredFrames] consecutive frames with corners moving less
 * than [maxCornerJitterFraction] of the card diagonal, before reporting it as locked.
 */
class ReferenceLock(val requiredFrames: Int = 6, val maxCornerJitterFraction: Double = 0.03) {
    private var last: ReferenceCandidate? = null
    private var streak = 0

    val progress: Double get() = (streak.toDouble() / requiredFrames).coerceAtMost(1.0)

    fun update(candidate: ReferenceCandidate?): ReferenceCandidate? {
        val prev = last
        if (candidate == null) {
            streak = 0; last = null
            return null
        }
        streak = if (prev != null && similar(prev, candidate)) streak + 1 else 1
        last = candidate
        return if (streak >= requiredFrames) candidate else null
    }

    fun reset() {
        streak = 0; last = null
    }

    private fun similar(a: ReferenceCandidate, b: ReferenceCandidate): Boolean {
        val diag = a.corners[0].distanceTo(a.corners[2])
        return a.corners.indices.all { a.corners[it].distanceTo(b.corners[it]) <= maxCornerJitterFraction * diag }
    }
}
