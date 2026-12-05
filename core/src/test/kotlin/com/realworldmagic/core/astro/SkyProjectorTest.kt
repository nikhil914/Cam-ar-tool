package com.realworldmagic.core.astro

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkyProjectorTest {
    private fun proj(heading: Double = 90.0, elev: Double = 10.0, roll: Double = 0.0) =
        SkyProjector(heading, elev, roll, hFovDeg = 60.0, vFovDeg = 80.0, viewWidth = 1000.0, viewHeight = 2000.0)

    @Test fun lookDirectionIsCentre() {
        val p = proj().project(90.0, 10.0)!!
        assertEquals(500.0, p.x, 1e-6); assertEquals(1000.0, p.y, 1e-6)
    }

    @Test fun edgesOfFieldOfView() {
        val p = proj(elev = 0.0)
        assertEquals(1000.0, p.project(120.0, 0.0)!!.x, 1e-6) // 30 deg right = right edge
        assertEquals(0.0, p.project(60.0, 0.0)!!.x, 1e-6)
        assertEquals(0.0, p.project(90.0, 40.0)!!.y, 1e-6) // 40 deg up = top edge
    }

    @Test fun behindIsNull() {
        assertNull(proj().project(270.0, 0.0))
    }

    @Test fun headingWrapsAcrossNorth() {
        val p = SkyProjector(350.0, 0.0, 0.0, 60.0, 60.0, 100.0, 100.0).project(10.0, 0.0)
        assertNotNull(p); assertTrue(p.x > 50)
    }

    @Test fun clockwiseRollRaisesRightSide() {
        val p = proj(elev = 0.0, roll = 20.0).project(110.0, 0.0)!!
        assertTrue(p.y < 1000.0, "${p.y}")
        assertTrue(p.x > 500.0)
    }

    @Test fun croppedFovNarrowsWidthForTallView() {
        val (h, v) = SkyProjector.croppedFov(sensorHFovDeg = 50.0, sensorVFovDeg = 64.0, viewW = 1080.0, viewH = 2400.0)
        assertEquals(64.0, v)
        assertTrue(h < 50.0 && h > 20.0, "$h")
    }
}
