package com.realworldmagic.core.measure

import com.realworldmagic.core.geom.Point2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class UnitsTest {
    @Test fun metricFormatting() {
        assertEquals("12.3 cm", Length.ofMillimeters(123.0).format(LengthUnit.CENTIMETER))
        assertEquals("1.50 m", Length(1.5).format(LengthUnit.METER, 2))
    }

    @Test fun feetInches() {
        assertEquals("5' 7 1/2\"", Length.ofFeetInches(5, 7.5).formatFeetInches())
        assertEquals("3 3/16\"", Length.ofInches(3.1875).formatInches())
    }

    @Test fun conversions() {
        assertEquals(2.54, Length.ofInches(1.0).centimeters, 1e-9)
        assertEquals(0.3048, Length.ofFeet(1.0).meters, 1e-12)
        assertEquals(1e-4, Area.ofSquareMillimeters(100.0).squareMeters, 1e-15)
    }

    @Test fun autoFormatPicksSensibleUnit() {
        assertTrue(Length.ofMillimeters(8.0).formatAuto(UnitSystem.METRIC).endsWith("mm"))
        assertTrue(Length(3.2).formatAuto(UnitSystem.METRIC).endsWith(" m"))
    }
}

/** Synthetic camera: projects plane points with known intrinsics and pose. */
private class SyntheticScene(tiltDeg: Double, private val distance: Double) {
    val k = CameraIntrinsics(fx = 600.0, fy = 600.0, cx = 320.0, cy = 240.0, width = 640, height = 480)
    private val t = Math.toRadians(tiltDeg)

    /** Plane point (u, v) in mm -> camera-frame point in meters (plane tilted about the x axis). */
    fun world(uMm: Double, vMm: Double): Vec3 {
        val u = uMm / 1000 - 0.05
        val v = vMm / 1000 - 0.03
        return Vec3(u, v * cos(t), distance + v * sin(t))
    }

    fun image(uMm: Double, vMm: Double): Point2 = assertNotNull(k.project(world(uMm, vMm)))
}

class HomographyTest {
    @Test fun identityFromSamePoints() {
        val pts = listOf(Point2(0.0, 0.0), Point2(1.0, 0.0), Point2(1.0, 1.0), Point2(0.0, 1.0))
        val h = Homography.fromCorrespondences(pts, pts)
        val p = h.apply(Point2(0.3, 0.7))
        assertEquals(0.3, p.x, 1e-9)
        assertEquals(0.7, p.y, 1e-9)
    }

    @Test fun inverseRoundTrip() {
        val src = listOf(Point2(10.0, 12.0), Point2(200.0, 30.0), Point2(220.0, 180.0), Point2(5.0, 160.0))
        val dst = listOf(Point2(0.0, 0.0), Point2(85.6, 0.0), Point2(85.6, 53.98), Point2(0.0, 53.98))
        val h = Homography.fromCorrespondences(src, dst)
        val q = h.inverse().apply(h.apply(Point2(100.0, 100.0)))
        assertEquals(100.0, q.x, 1e-6)
        assertEquals(100.0, q.y, 1e-6)
    }

    @Test fun tiltedCardMeasuresWithin0_5Percent() {
        for (tilt in listOf(0.0, 25.0, 45.0)) {
            val scene = SyntheticScene(tilt, 0.35)
            val card = ReferenceObject.CREDIT_CARD
            val corners = listOf(
                scene.image(0.0, 0.0), scene.image(card.widthMm, 0.0),
                scene.image(card.widthMm, card.heightMm), scene.image(0.0, card.heightMm),
            )
            val m = PlanarMeasurer(corners, card.widthMm, card.heightMm)
            // A 120 mm segment elsewhere on the same plane.
            val a = scene.image(-10.0, 70.0)
            val b = scene.image(110.0, 70.0)
            val d = m.distanceMm(a, b)
            assertEquals(120.0, d, 120 * 0.005, "tilt $tilt")
            // Diagonal of a 30 x 40 mm triangle leg -> 50 mm.
            assertEquals(50.0, m.distanceMm(scene.image(20.0, 10.0), scene.image(50.0, 50.0)), 0.25)
            val area = m.areaMm2(listOf(scene.image(0.0, 0.0), scene.image(100.0, 0.0), scene.image(100.0, 100.0), scene.image(0.0, 100.0)))
            assertEquals(10_000.0, area, 50.0)
        }
    }

    @Test fun orderCornersFromShuffled() {
        val tl = Point2(10.0, 10.0); val tr = Point2(100.0, 12.0); val br = Point2(98.0, 80.0); val bl = Point2(8.0, 78.0)
        assertEquals(listOf(tl, tr, br, bl), PlanarMeasurer.orderCorners(listOf(br, tl, bl, tr)))
    }

    @Test fun circleReferenceScale() {
        val s = FrontoParallelScale.fromCircle(97.04, ReferenceObject.US_QUARTER)
        assertEquals(4.0, s.pixelsPerMm, 1e-3)
        assertEquals(25.0, s.distanceMm(Point2(0.0, 0.0), Point2(100.0, 0.0)), 1e-2)
    }
}

class IntrinsicsTest {
    @Test fun fromCamera2Calibration() {
        val k = CameraIntrinsics(fx = 1500.0, fy = 1500.0, cx = 2000.0, cy = 1500.0, width = 4000, height = 3000)
        val scaled = k.scaled(640.0 / 4000, 480.0 / 3000)
        assertEquals(240.0, scaled.fx, 1e-9)
        assertEquals(320.0, scaled.cx, 1e-9)
        val p = Vec3(0.1, -0.05, 2.0)
        val px = assertNotNull(scaled.project(p))
        val back = scaled.unprojectAtDepth(px, 2.0)
        assertEquals(p.x, back.x, 1e-9)
        assertEquals(p.y, back.y, 1e-9)
    }

    @Test fun rotationSwapsAxes() {
        val k = CameraIntrinsics(fx = 500.0, fy = 510.0, cx = 330.0, cy = 230.0, width = 640, height = 480)
        val r = k.rotated(90)
        assertEquals(480, r.width)
        assertEquals(640, r.height)
        assertEquals(510.0, r.fx, 1e-9)
        assertEquals(500.0, r.fy, 1e-9)
    }

    @Test fun fov() {
        val k = CameraIntrinsics(fx = 320.0, fy = 320.0, cx = 320.0, cy = 240.0, width = 640, height = 480)
        assertEquals(PI / 2, k.horizontalFovRad, 1e-9)
    }
}

class PinholeTest {
    @Test fun sizeAndDistance() {
        assertEquals(0.2, PinholeMeasurer.realSize(pixelSize = 100.0, depth = 1.0, focalPx = 500.0), 1e-12)
        assertEquals(1.0, PinholeMeasurer.distanceFromKnownSize(0.2, 100.0, 500.0), 1e-12)
        assertEquals(0.5, PinholeMeasurer.diopterToMeters(2.0)!!, 1e-12)
    }
}

class TiltTest {
    private fun gravityForElevation(elevRad: Double): Vec3 {
        // Phone upright in portrait, pitched by elevRad; back camera looks along -z.
        // At elevation 0 (camera horizontal) the gravity reading is +y; looking down turns the
        // screen toward the sky, so the reading gains +z.
        val g = 9.81
        return Vec3(0.0, g * cos(elevRad), -g * sin(elevRad))
    }

    @Test fun elevationFromGravity() {
        val e = Math.toRadians(-30.0)
        assertEquals(e, GravityMath.backCameraElevationRad(gravityForElevation(e)), 1e-9)
    }

    @Test fun distanceAndHeightClosedForm() {
        val h = 1.5
        val distance = 4.0
        val objectHeight = 3.0
        val base = -atan(h / distance)
        val top = atan((objectHeight - h) / distance)
        val m = TiltMeasurer.measure(Length(h), gravityForElevation(base), gravityForElevation(top))
        assertEquals(distance, m.distance.meters, 1e-9)
        assertEquals(objectHeight, assertNotNull(m.height).meters, 1e-9)
        assertTrue(assertNotNull(m.distanceError).meters > 0)
    }

    @Test fun errorGrowsWithDistance() {
        val near = TiltMeasurer.distanceError(1.5, atan(2.0 / 1.5), 0.0, Math.toRadians(1.0))
        val far = TiltMeasurer.distanceError(1.5, atan(10.0 / 1.5), 0.0, Math.toRadians(1.0))
        assertTrue(far / 10.0 > near / 2.0)
    }
}

class World3DTest {
    @Test fun polylineAndArea() {
        val sq = listOf(Vec3(0.0, 0.0, 0.0), Vec3(1.0, 0.0, 0.0), Vec3(1.0, 0.0, 2.0), Vec3(0.0, 0.0, 2.0))
        assertEquals(4.0, Measure3D.polylineLength(sq).meters, 1e-12)
        assertEquals(6.0, Measure3D.polylineLength(sq, closed = true).meters, 1e-12)
        assertEquals(2.0, Measure3D.polygonArea(sq), 1e-12)
    }

    @Test fun sessionUndoRedo() {
        val s = MeasurementSession()
        s.addPoint(Vec3(0.0, 0.0, 0.0))
        s.addPoint(Vec3(3.0, 4.0, 0.0))
        assertEquals(5.0, s.totalLength.meters, 1e-12)
        assertTrue(s.undo())
        assertEquals(1, s.points.size)
        assertTrue(s.redo())
        assertEquals(2, s.points.size)
        s.addPoint(Vec3(3.0, 0.0, 0.0))
        assertTrue(s.close())
        assertEquals(6.0, assertNotNull(s.area).squareMeters, 1e-12)
    }

    @Test fun poseRoundTrip() {
        val q = Quaternion.fromAxisAngle(Vec3(0.0, 1.0, 0.0), PI / 3)
        val pose = Pose(Vec3(1.0, 2.0, 3.0), q)
        val p = Vec3(0.3, -0.2, 0.9)
        val back = pose.inverseTransformPoint(pose.transformPoint(p))
        assertTrue(abs(back.x - p.x) + abs(back.y - p.y) + abs(back.z - p.z) < 1e-9)
        assertEquals(sqrt(14.0), Vec3(1.0, 2.0, 3.0).length, 1e-12)
    }
}
