package com.realworldmagic.core.perf

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FrameRatePolicyTest {
    @Test fun scalesWithHeat() {
        assertEquals(15, FrameRatePolicy.fpsFor(15, FrameRatePolicy.THERMAL_NONE))
        assertEquals(7, FrameRatePolicy.fpsFor(15, FrameRatePolicy.THERMAL_MODERATE))
        assertEquals(4, FrameRatePolicy.fpsFor(15, FrameRatePolicy.THERMAL_SEVERE))
        assertEquals(2, FrameRatePolicy.fpsFor(15, FrameRatePolicy.THERMAL_CRITICAL))
        assertEquals(1, FrameRatePolicy.fpsFor(2, 6))
        assertEquals(9, FrameRatePolicy.fpsFor(15, FrameRatePolicy.THERMAL_NONE, batterySaver = true))
    }

    @Test fun notices() {
        assertNull(FrameRatePolicy.notice(FrameRatePolicy.THERMAL_LIGHT))
        assertEquals("Phone is hot: live analysis slowed down", FrameRatePolicy.notice(FrameRatePolicy.THERMAL_SEVERE))
    }
}
