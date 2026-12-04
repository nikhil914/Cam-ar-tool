package com.realworldmagic.core.sensor

import com.realworldmagic.core.measure.DisplayRotation
import com.realworldmagic.core.measure.Vec3
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LowPassFilterTest {
    @Test fun convergesToConstantInput() {
        val f = LowPassFilter.withAlpha(0.2)
        var out = doubleArrayOf(0.0)
        f.filter(doubleArrayOf(0.0))
        repeat(60) { out = f.filter(doubleArrayOf(10.0)) }
        assertEquals(10.0, out[0], 1e-3)
    }

    @Test fun firstSampleInitializes() {
        val f = LowPassFilter.withTimeConstant(0.5)
        assertEquals(3.0, f.filter(Vec3(3.0, 0.0, 0.0), 0.02).x, 1e-12)
    }
}

class ComplementaryFilterTest {
    @Test fun settlesOnAccelerometerTilt() {
        val f = ComplementaryFilter(timeConstantSec = 0.2)
        val tilt = Math.toRadians(20.0)
        val accel = Vec3(0.0, 9.80665 * sin(tilt), 9.80665 * cos(tilt))
        repeat(500) { f.update(Vec3(0.0, 0.0, 0.0), accel, 0.01) }
        assertTrue(f.isInitialized)
        assertEquals(20.0, kotlin.math.abs(Math.toDegrees(f.pitchRad)), 0.5)
    }
}

class LevelTest {
    @Test fun flatIsLevel() {
        val r = Level().read(Vec3(0.0, 0.0, 9.81))
        assertEquals(LevelMode.FLAT, r.mode)
        assertTrue(r.isLevel)
        assertEquals(0.0, r.totalTiltDeg, 1e-9)
    }

    @Test fun tiltedFlatReportsAngle() {
        val a = Math.toRadians(5.0)
        val r = Level().read(Vec3(9.81 * sin(a), 0.0, 9.81 * cos(a)))
        assertEquals(5.0, kotlin.math.abs(r.xTiltDeg), 1e-6)
        assertTrue(!r.isLevel)
    }

    @Test fun uprightUsesEdgeMode() {
        val r = Level().read(Vec3(0.0, 9.81, 0.0))
        assertEquals(LevelMode.EDGE, r.mode)
        assertTrue(r.isLevel)
    }

    @Test fun calibrationZeroesOffset() {
        val g = Vec3(0.3, 0.2, 9.8)
        val level = Level()
        level.calibrate(g, DisplayRotation.ROTATION_0)
        assertTrue(level.read(g).isLevel)
    }
}

class CompassTest {
    // Magnetic field pointing north (+y world) and down (dip), phone flat with top toward heading.
    private fun reading(headingDeg: Double): Pair<Vec3, Vec3> {
        val h = Math.toRadians(headingDeg)
        val worldMag = Vec3(0.0, 20.0, -40.0)
        // Device frame = world rotated by -heading about z.
        val mx = worldMag.x * cos(h) - worldMag.y * sin(h)
        val my = worldMag.x * sin(h) + worldMag.y * cos(h)
        return Vec3(0.0, 0.0, 9.81) to Vec3(mx, my, worldMag.z)
    }

    @Test fun headingsAllAround() {
        for (deg in listOf(0.0, 45.0, 90.0, 180.0, 270.0, 359.0)) {
            val (g, m) = reading(deg)
            val heading = assertNotNull(Compass.headingDeg(g, m))
            assertEquals(0.0, Compass.deltaDeg(deg, heading), 1e-6, "heading $deg")
        }
    }

    @Test fun declinationAndCardinal() {
        val (g, m) = reading(0.0)
        assertEquals(10.0, Compass.headingDeg(g, m, declinationDeg = 10.0)!!, 1e-6)
        assertEquals("NNE", Compass.cardinal(20.0))
        assertEquals("N", Compass.cardinal(355.0))
    }

    @Test fun degenerateIsNull() {
        assertNull(Compass.headingDeg(Vec3(0.0, 0.0, 9.81), Vec3(0.0, 0.0, 40.0)))
    }

    @Test fun circularMeanWraps() {
        assertEquals(0.0, Compass.deltaDeg(0.0, Compass.circularMeanDeg(listOf(350.0, 10.0))!!), 1e-9)
    }

    @Test fun angleFilterWraps() {
        val f = AngleFilter(0.5)
        f.filter(350.0)
        val v = f.filter(10.0)
        assertEquals(0.0, Compass.deltaDeg(0.0, v), 1e-9)
    }
}

class LuxMeterTest {
    @Test fun evConversions() {
        assertEquals(0.0, LuxMeter.luxToEv100(2.5)!!, 1e-12)
        assertEquals(2.5 * 1024, LuxMeter.ev100ToLux(10.0), 1e-9)
        assertNull(LuxMeter.luxToEv100(0.0))
    }

    @Test fun sunny16() {
        // f/16, 1/100 s, ISO 100 -> EV ~ 14.6
        assertEquals(14.64, LuxMeter.cameraEv100(16.0, 0.01, 100.0), 0.01)
        val t = LuxMeter.shutterFor(LuxMeter.cameraEv100(16.0, 0.01, 100.0), 16.0, 100.0)
        assertEquals(0.01, t, 1e-9)
        assertEquals("1/125 s", LuxMeter.shutterLabel(1 / 120.0))
    }

    @Test fun describe() {
        assertEquals(LuxMeter.LightLevel.INDOOR, LuxMeter.describe(300.0))
        assertEquals(LuxMeter.LightLevel.SUN, LuxMeter.describe(80_000.0))
    }
}
