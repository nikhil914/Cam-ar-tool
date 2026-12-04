package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Box
import com.realworldmagic.core.geom.Point2

/** A shape that has been followed across frames. */
data class TrackedShape(
    val id: Int,
    val type: ShapeType,
    val polygon: List<Point2>,
    /** Exponentially smoothed box. */
    val box: Box,
    val center: Point2,
    val confidence: Double,
    /** Frames since the track was created. */
    val age: Int,
    /** Consecutive frames without a matching detection. */
    val missed: Int,
)

/**
 * Greedy IoU tracker that keeps overlays steady:
 * - detections match the existing track with the highest IoU above [iouThreshold];
 * - boxes are smoothed with factor [smoothing] (0 = frozen, 1 = no smoothing);
 * - the displayed type changes only after it wins a majority of the last [typeWindow] frames;
 * - a track is shown once it has [minHits] hits and is dropped after [maxMissed] missed frames.
 */
class ShapeTracker(
    val iouThreshold: Double = 0.3,
    val smoothing: Double = 0.5,
    val typeWindow: Int = 5,
    val minHits: Int = 2,
    val maxMissed: Int = 4,
) {
    private class Track(val id: Int, var box: Box, var polygon: List<Point2>, var confidence: Double, type: ShapeType) {
        val typeHistory = ArrayDeque<ShapeType>().apply { add(type) }
        var stableType: ShapeType = type
        var hits = 1
        var age = 0
        var missed = 0
    }

    private val tracks = ArrayList<Track>()
    private var nextId = 1

    fun reset() {
        tracks.clear()
        nextId = 1
    }

    fun update(detections: List<DetectedShape>): List<TrackedShape> {
        val unmatched = detections.toMutableList()
        // Greedy matching: best IoU pairs first.
        val pairs = ArrayList<Triple<Track, DetectedShape, Double>>()
        for (t in tracks) for (d in detections) {
            val iou = t.box.iou(d.box)
            if (iou >= iouThreshold) pairs += Triple(t, d, iou)
        }
        pairs.sortByDescending { it.third }
        val matchedTracks = HashSet<Track>()
        val matchedDetections = HashSet<DetectedShape>()
        for ((t, d, _) in pairs) {
            if (t in matchedTracks || d in matchedDetections) continue
            matchedTracks += t
            matchedDetections += d
            unmatched.remove(d)
            t.box = lerp(t.box, d.box, smoothing)
            t.polygon = d.polygon
            t.confidence = t.confidence + (d.confidence - t.confidence) * smoothing
            t.typeHistory.addLast(d.type)
            while (t.typeHistory.size > typeWindow) t.typeHistory.removeFirst()
            t.stableType = majority(t.typeHistory, t.stableType)
            t.hits++
            t.missed = 0
        }
        for (t in tracks) {
            t.age++
            if (t !in matchedTracks) t.missed++
        }
        tracks.removeAll { it.missed > maxMissed }
        for (d in unmatched) tracks += Track(nextId++, d.box, d.polygon, d.confidence, d.type)

        return tracks.filter { it.hits >= minHits }.map {
            TrackedShape(it.id, it.stableType, it.polygon, it.box, it.box.center, it.confidence, it.age, it.missed)
        }
    }

    private fun majority(history: Collection<ShapeType>, current: ShapeType): ShapeType {
        val counts = history.groupingBy { it }.eachCount()
        val (best, n) = counts.maxByOrNull { it.value } ?: return current
        // Switch only on a strict majority; ties keep the current label.
        return if (best != current && n * 2 > history.size) best else current
    }

    private fun lerp(a: Box, b: Box, t: Double) = Box(
        a.left + (b.left - a.left) * t,
        a.top + (b.top - a.top) * t,
        a.right + (b.right - a.right) * t,
        a.bottom + (b.bottom - a.bottom) * t,
    )
}
