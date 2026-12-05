package com.realworldmagic.core.filter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RobustStatsTest {
    @Test fun medianAndMad() {
        assertEquals(2.0, RobustStats.median(listOf(3.0, 1.0, 2.0)))
        assertEquals(2.5, RobustStats.median(listOf(4.0, 1.0, 2.0, 3.0)))
        assertNull(RobustStats.median(emptyList()))
        assertEquals(1.4826, RobustStats.madSigma(listOf(1.0, 2.0, 3.0))!!, 1e-9)
    }

    @Test fun robustMeanDropsSpike() {
        val v = listOf(10.0, 10.1, 9.9, 10.05, 9.95, 30.0)
        val s = RobustStats.robustMean(v)!!
        assertEquals(1, s.rejected)
        assertEquals(10.0, s.mean, 1e-9)
        assertTrue(s.standardError < s.sigma)
    }

    @Test fun identicalSamples() {
        val s = RobustStats.robustMean(listOf(5.0, 5.0, 5.0))!!
        assertEquals(5.0, s.mean); assertEquals(0.0, s.sigma); assertEquals(0, s.rejected)
    }

    @Test fun timedSamplerCompletesAfterWindow() {
        val t = TimedSampler(windowSec = 1.0)
        assertNull(t.add(1.0, 0.0))
        t.start(10.0)
        assertNull(t.add(1.0, 10.2))
        assertEquals(0.5, t.progress(10.5), 1e-9)
        assertNull(t.add(3.0, 10.6))
        val s = t.add(2.0, 11.0)!!
        assertEquals(2.0, s.mean, 1e-9)
        assertTrue(!t.isRunning)
    }
}
