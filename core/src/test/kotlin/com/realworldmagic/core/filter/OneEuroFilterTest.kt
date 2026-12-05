package com.realworldmagic.core.filter

import com.realworldmagic.core.geom.Box
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OneEuroFilterTest {
    @Test fun firstSamplePassesThrough() {
        assertEquals(5.0, OneEuroFilter().filter(5.0, 0.0))
    }

    @Test fun reducesJitterAtRest() {
        val f = OneEuroFilter(minCutoffHz = 1.0, beta = 0.0)
        val rnd = Random(3)
        var rawVar = 0.0
        var outVar = 0.0
        for (i in 0 until 300) {
            val noise = rnd.nextDouble(-1.0, 1.0)
            val y = f.filter(100 + noise, i / 30.0)
            if (i > 30) {
                rawVar += noise * noise
                outVar += (y - 100) * (y - 100)
            }
        }
        assertTrue(outVar < rawVar * 0.2, "raw=$rawVar filtered=$outVar")
    }

    @Test fun betaReducesLagOnFastMotion() {
        fun lag(beta: Double): Double {
            val f = OneEuroFilter(minCutoffHz = 1.0, beta = beta)
            var y = 0.0
            for (i in 0..30) y = f.filter(i * 10.0, i / 30.0)
            return abs(300.0 - y)
        }
        assertTrue(lag(0.05) < lag(0.0) * 0.5, "lag beta=0: ${lag(0.0)}, beta=0.05: ${lag(0.05)}")
    }

    @Test fun ignoresNonIncreasingTime() {
        val f = OneEuroFilter()
        f.filter(1.0, 1.0)
        assertEquals(1.0, f.filter(50.0, 1.0))
    }

    @Test fun boxFilterConvergesToStillBox() {
        val f = OneEuroBoxFilter()
        val target = Box(10.0, 20.0, 110.0, 70.0)
        var out = Box(0.0, 0.0, 50.0, 50.0)
        f.filter(out, 0.0)
        for (i in 1..120) out = f.filter(target, i / 30.0)
        assertEquals(target.left, out.left, 0.5)
        assertEquals(target.width, out.width, 0.5)
    }

    @Test fun keyedSmootherForgetsMissingIds() {
        val s = KeyedBoxSmoother<Int>()
        s.smooth(mapOf(1 to Box(0.0, 0.0, 10.0, 10.0), 2 to Box(0.0, 0.0, 5.0, 5.0)), 0.0)
        val out = s.smooth(mapOf(2 to Box(0.0, 0.0, 5.0, 5.0)), 0.1)
        assertEquals(setOf(2), out.keys)
        // A sine input stays bounded.
        val f = OneEuroFilter()
        for (i in 0..100) assertTrue(abs(f.filter(sin(i / 5.0), i / 30.0)) <= 1.0 + 1e-9)
    }
}
