package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Point2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReferenceCardDetectorTest {
    private val detector = ReferenceCardDetector()
    private val shapes = ShapeDetector()

    @Test fun findsCardShapedRectangleInImage() {
        // 85.6 x 53.98 scaled to 128 x 80.7 px, rotated 10 degrees, next to a square distractor.
        val r = Raster()
            .polygon(Raster.rect(120.0, 120.0, 128.0, 80.7, 10.0))
            .polygon(Raster.rect(260.0, 70.0, 60.0, 60.0))
        val found = assertNotNull(detector.find(shapes.detect(r.image), r.width, r.height))
        assertEquals(1.586, found.imageAspect, 0.08)
        val cx = found.corners.sumOf { it.x } / 4
        assertEquals(120.0, cx, 3.0)
    }

    @Test fun rejectsSquareAndA4() {
        val square = Raster.rect(100.0, 100.0, 80.0, 80.0)
        assertNull(detector.evaluate(square, 320.0 * 240))
        val a4 = Raster.rect(100.0, 100.0, 141.4, 100.0)
        assertNull(detector.evaluate(a4, 320.0 * 240))
        assertNotNull(ReferenceCardDetector(targetAspect = 297.0 / 210.0).evaluate(a4, 320.0 * 240))
    }

    @Test fun acceptsMildPerspectiveRejectsStrong() {
        val mild = listOf(Point2(50.0, 50.0), Point2(180.0, 55.0), Point2(178.0, 135.0), Point2(52.0, 130.0))
        assertNotNull(detector.evaluate(mild, 320.0 * 240))
        val strong = listOf(Point2(50.0, 50.0), Point2(180.0, 50.0), Point2(230.0, 140.0), Point2(0.0, 140.0))
        assertNull(detector.evaluate(strong, 320.0 * 240))
    }

    @Test fun cornersAreOrdered() {
        val c = ReferenceCardDetector.orderCorners(listOf(Point2(10.0, 90.0), Point2(100.0, 10.0), Point2(10.0, 10.0), Point2(100.0, 90.0)))
        assertEquals(Point2(10.0, 10.0), c[0])
        assertEquals(Point2(100.0, 10.0), c[1])
        assertEquals(Point2(100.0, 90.0), c[2])
    }

    @Test fun lockNeedsStableFrames() {
        val lock = ReferenceLock(requiredFrames = 3)
        val cand = ReferenceCandidate(Raster.rect(100.0, 100.0, 128.0, 80.0), 1.6, 0.1, 0.9)
        assertNull(lock.update(cand))
        assertNull(lock.update(cand))
        assertNotNull(lock.update(cand))
        assertNull(lock.update(null))
        assertEquals(0.0, lock.progress)
        val moved = cand.copy(corners = cand.corners.map { Point2(it.x + 40, it.y) })
        lock.update(cand)
        lock.update(moved)
        assertTrue(lock.progress < 0.5)
    }
}
