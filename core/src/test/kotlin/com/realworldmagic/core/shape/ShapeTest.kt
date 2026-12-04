package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.geom.Polygons
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FiltersTest {
    @Test fun otsuSplitsBimodalHistogram() {
        val img = GrayImage(100, 10, IntArray(1000) { if (it % 100 < 50) 30 else 220 })
        val t = Filters.otsuThreshold(img)
        assertTrue(t in 30 until 220, "t=$t")
    }

    @Test fun blurKeepsFlatImageFlat() {
        val img = GrayImage(20, 20, IntArray(400) { 123 })
        assertTrue(Filters.gaussianBlur(img, 5).data.all { it == 123 })
    }

    @Test fun cannyFindsSquareOutline() {
        val r = Raster(80, 80).polygon(Raster.rect(40.0, 40.0, 40.0, 40.0))
        val edges = Filters.canny(r.image, 40.0, 100.0)
        assertTrue(edges.count() in 100..400, "edge pixels ${edges.count()}")
        assertTrue(!edges[40, 40] && !edges[5, 5])
    }

    @Test fun downscaleAndRotate() {
        val img = GrayImage(4, 2, intArrayOf(0, 0, 10, 10, 0, 0, 10, 10))
        val half = img.downscale(2)
        assertEquals(2, half.width)
        assertEquals(10, half[1, 0])
        val rot = img.rotate(90)
        assertEquals(2, rot.width)
        assertEquals(4, rot.height)
    }
}

class GeometryHelpersTest {
    @Test fun rdpReducesNoisySquareToFourCorners() {
        val pts = ArrayList<Point2>()
        for (i in 0 until 50) pts += Point2(i.toDouble(), if (i % 2 == 0) 0.0 else 0.3)
        for (i in 0 until 50) pts += Point2(50.0, i.toDouble())
        for (i in 50 downTo 1) pts += Point2(i.toDouble(), 50.0)
        for (i in 50 downTo 1) pts += Point2(0.0, i.toDouble())
        assertEquals(4, Simplify.removeCollinear(Simplify.approxPolyDP(pts, 0.02)).size)
    }

    @Test fun minAreaRectOfRotatedRectangle() {
        val r = RotatingCalipers.minAreaRect(Raster.rect(0.0, 0.0, 100.0, 40.0, 30.0))
        assertEquals(100.0, r.width, 1e-6)
        assertEquals(40.0, r.height, 1e-6)
        assertEquals(30.0, r.angleDeg, 1e-6)
    }
}

class ShapeDetectorTest {
    private val detector = ShapeDetector()

    private fun single(r: Raster): DetectedShape {
        val shapes = detector.detect(r.image)
        assertEquals(1, shapes.size, "found ${shapes.map { it.type }}")
        return shapes.first()
    }

    @Test fun square() {
        val s = single(Raster().polygon(Raster.rect(160.0, 120.0, 90.0, 90.0, 20.0)).noise(10))
        assertEquals(ShapeType.SQUARE, s.type)
        assertEquals(160.0, s.center.x, 2.0)
        assertEquals(120.0, s.center.y, 2.0)
        assertEquals(8100.0, s.areaPx, 8100 * 0.06)
    }

    @Test fun rectangle() = assertEquals(ShapeType.RECTANGLE, single(Raster().polygon(Raster.rect(160.0, 120.0, 160.0, 70.0, -12.0))).type)

    @Test fun triangle() = assertEquals(ShapeType.TRIANGLE, single(Raster().polygon(Raster.regular(3, 160.0, 125.0, 70.0)).noise(8)).type)

    @Test fun pentagon() = assertEquals(ShapeType.PENTAGON, single(Raster().polygon(Raster.regular(5, 160.0, 120.0, 80.0))).type)

    @Test fun hexagon() = assertEquals(ShapeType.HEXAGON, single(Raster().polygon(Raster.regular(6, 160.0, 120.0, 80.0, 15.0))).type)

    @Test fun circle() {
        val s = single(Raster().circle(160.0, 120.0, 60.0).noise(10))
        assertEquals(ShapeType.CIRCLE, s.type)
        assertEquals(PI * 60 * 60, s.areaPx, PI * 3600 * 0.06)
    }

    @Test fun smallCircle() = assertEquals(ShapeType.CIRCLE, single(Raster().circle(100.0, 100.0, 22.0)).type)

    @Test fun ellipse() = assertEquals(ShapeType.ELLIPSE, single(Raster().ellipse(160.0, 120.0, 90.0, 45.0, 25.0)).type)

    @Test fun perspectiveQuad() {
        val quad = listOf(Point2(100.0, 60.0), Point2(230.0, 75.0), Point2(250.0, 190.0), Point2(70.0, 170.0))
        assertEquals(ShapeType.QUADRILATERAL, single(Raster().polygon(quad)).type)
    }

    @Test fun lightOnDarkAlsoWorks() {
        val r = Raster(background = 30).circle(160.0, 120.0, 50.0, value = 230)
        assertEquals(ShapeType.CIRCLE, single(r).type)
    }

    @Test fun severalShapesAtOnce() {
        val r = Raster()
            .polygon(Raster.rect(70.0, 70.0, 70.0, 70.0))
            .circle(230.0, 70.0, 45.0)
            .polygon(Raster.regular(3, 160.0, 180.0, 50.0))
        val types = detector.detect(r.image).map { it.type }.toSet()
        assertEquals(setOf(ShapeType.SQUARE, ShapeType.CIRCLE, ShapeType.TRIANGLE), types)
    }

    @Test fun cannyModeFindsOutlinedShapes() {
        val r = Raster().polygon(Raster.rect(160.0, 120.0, 100.0, 100.0))
        val canny = ShapeDetector(ShapeDetector.Config(mode = ShapeDetector.ThresholdMode.CANNY))
        assertTrue(canny.detect(r.image).any { it.type == ShapeType.SQUARE })
    }

    @Test fun emptySceneFindsNothing() {
        assertTrue(detector.detect(Raster().noise(6).image).isEmpty())
    }

    @Test fun benchmark() {
        val r = Raster().polygon(Raster.rect(70.0, 70.0, 70.0, 70.0)).circle(230.0, 70.0, 45.0).noise(10)
        repeat(5) { detector.detect(r.image) }
        val n = 30
        val t0 = System.nanoTime()
        repeat(n) { detector.detect(r.image) }
        println("ShapeDetector 320x240: %.2f ms/frame (JVM)".format((System.nanoTime() - t0) / 1e6 / n))
    }

    @Test fun classifierFeatures() {
        val f = ShapeClassifier().features(Raster.regular(64, 0.0, 0.0, 50.0))
        assertTrue(f.circularity > 0.98)
        assertTrue(f.ellipseMaxResidual < 0.02)
        assertEquals(1.0, f.solidity, 1e-9)
        assertTrue(Polygons.isConvex(Raster.regular(64, 0.0, 0.0, 50.0)))
    }
}

class ShapeTrackerTest {
    private fun shape(x: Double, type: ShapeType = ShapeType.SQUARE): DetectedShape {
        val poly = Raster.rect(x, 100.0, 40.0, 40.0)
        return ShapeClassifier().classify(densify(poly))!!.copy(type = type)
    }

    private fun densify(poly: List<Point2>): List<Point2> = poly.indices.flatMap { i ->
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        (0 until 10).map { t -> a + (b - a) * (t / 10.0) }
    }

    @Test fun keepsIdWhileMoving() {
        val tracker = ShapeTracker()
        tracker.update(listOf(shape(100.0)))
        val ids = (1..10).map { tracker.update(listOf(shape(100.0 + it * 3))).single().id }
        assertTrue(ids.toSet().size == 1)
    }

    @Test fun typeNeedsMajorityToFlip() {
        val tracker = ShapeTracker(typeWindow = 5)
        repeat(3) { tracker.update(listOf(shape(100.0))) }
        val blip = tracker.update(listOf(shape(100.0, ShapeType.CIRCLE))).single()
        assertEquals(ShapeType.SQUARE, blip.type)
        repeat(4) { tracker.update(listOf(shape(100.0, ShapeType.CIRCLE))) }
        assertEquals(ShapeType.CIRCLE, tracker.update(listOf(shape(100.0, ShapeType.CIRCLE))).single().type)
    }

    @Test fun dropsAfterMisses() {
        val tracker = ShapeTracker(maxMissed = 2)
        repeat(2) { tracker.update(listOf(shape(100.0))) }
        assertEquals(1, tracker.update(emptyList()).size)
        tracker.update(emptyList())
        assertTrue(tracker.update(emptyList()).isEmpty())
    }

    @Test fun newTrackHiddenUntilMinHits() {
        val tracker = ShapeTracker(minHits = 2)
        assertTrue(tracker.update(listOf(shape(100.0))).isEmpty())
        assertEquals(1, tracker.update(listOf(shape(101.0))).size)
    }
}
