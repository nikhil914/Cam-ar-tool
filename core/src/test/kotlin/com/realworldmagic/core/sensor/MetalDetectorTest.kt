package com.realworldmagic.core.sensor

import com.realworldmagic.core.measure.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MetalDetectorTest {
    @Test fun autoBaselineThenDetectsChange() {
        val d = MetalDetector(fullScaleUt = 50.0, alpha = 1.0, autoBaselineSamples = 5)
        repeat(4) { assertNull(d.update(Vec3(30.0, 0.0, 40.0)).deltaUt) }
        val r = d.update(Vec3(30.0, 0.0, 40.0))
        assertEquals(50.0, r.baselineUt!!, 1e-9)
        assertEquals(0.0, r.level)
        assertTrue(r.earthFieldPlausible)
        val near = d.update(Vec3(60.0, 0.0, 80.0)) // magnitude 100
        assertEquals(50.0, near.deltaUt!!, 1e-9)
        assertEquals(1.0, near.level)
        assertTrue(!near.earthFieldPlausible)
    }

    @Test fun calibrateResetsReference() {
        val d = MetalDetector(alpha = 1.0, autoBaselineSamples = 1)
        d.update(Vec3(0.0, 0.0, 45.0))
        d.update(Vec3(0.0, 0.0, 90.0))
        d.calibrate()
        assertEquals(0.0, d.update(Vec3(0.0, 0.0, 90.0)).deltaUt!!, 1e-9)
    }

    @Test fun beepInterval() {
        assertNull(MetalDetector.beepIntervalMs(0.01))
        assertEquals(900L, MetalDetector.beepIntervalMs(0.08))
        assertEquals(60L, MetalDetector.beepIntervalMs(1.0))
    }
}
