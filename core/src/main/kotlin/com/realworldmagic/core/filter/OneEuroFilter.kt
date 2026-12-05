package com.realworldmagic.core.filter

import com.realworldmagic.core.geom.Box
import com.realworldmagic.core.geom.Point2
import kotlin.math.PI
import kotlin.math.abs

/**
 * One Euro filter (Casiez, Roussel & Vogel, CHI 2012): a low-pass filter whose cutoff rises with speed,
 * so overlays are steady when the camera is still and still follow fast motion without lag.
 *
 * Tuning: lower [minCutoffHz] = less jitter at rest; higher [beta] = less lag when moving.
 * Timestamps are in seconds and must increase.
 */
class OneEuroFilter(
    val minCutoffHz: Double = 1.0,
    val beta: Double = 0.007,
    val derivativeCutoffHz: Double = 1.0,
) {
    init {
        require(minCutoffHz > 0 && derivativeCutoffHz > 0 && beta >= 0)
    }

    private var lastTime = Double.NaN
    private var lastValue = 0.0
    private var lastDerivative = 0.0

    val value: Double? get() = if (lastTime.isNaN()) null else lastValue

    fun reset() {
        lastTime = Double.NaN
    }

    fun filter(x: Double, timeSec: Double): Double {
        if (lastTime.isNaN()) {
            lastTime = timeSec
            lastValue = x
            lastDerivative = 0.0
            return x
        }
        val dt = timeSec - lastTime
        if (dt <= 0) return lastValue
        lastTime = timeSec
        val dx = (x - lastValue) / dt
        lastDerivative += alpha(derivativeCutoffHz, dt) * (dx - lastDerivative)
        val cutoff = minCutoffHz + beta * abs(lastDerivative)
        lastValue += alpha(cutoff, dt) * (x - lastValue)
        return lastValue
    }

    companion object {
        fun alpha(cutoffHz: Double, dt: Double): Double {
            val tau = 1.0 / (2 * PI * cutoffHz)
            return 1.0 / (1.0 + tau / dt)
        }
    }
}

/** Filters a point with one One Euro filter per axis. */
class OneEuroPointFilter(minCutoffHz: Double = 1.0, beta: Double = 0.007) {
    private val fx = OneEuroFilter(minCutoffHz, beta)
    private val fy = OneEuroFilter(minCutoffHz, beta)

    fun filter(p: Point2, timeSec: Double) = Point2(fx.filter(p.x, timeSec), fy.filter(p.y, timeSec))

    fun reset() {
        fx.reset(); fy.reset()
    }
}

/** Filters a box by its centre and size, which behaves better than filtering the four edges separately. */
class OneEuroBoxFilter(minCutoffHz: Double = 1.0, beta: Double = 0.007) {
    private val center = OneEuroPointFilter(minCutoffHz, beta)
    private val size = OneEuroPointFilter(minCutoffHz, beta)

    fun filter(b: Box, timeSec: Double): Box {
        val c = center.filter(b.center, timeSec)
        val s = size.filter(Point2(b.width, b.height), timeSec)
        return Box(c.x - s.x / 2, c.y - s.y / 2, c.x + s.x / 2, c.y + s.y / 2)
    }

    fun reset() {
        center.reset(); size.reset()
    }
}

/** Keeps one box filter per tracking id (faces, shapes) and forgets ids that disappear. */
class KeyedBoxSmoother<K>(private val minCutoffHz: Double = 1.0, private val beta: Double = 0.007) {
    private val filters = HashMap<K, OneEuroBoxFilter>()

    fun smooth(items: Map<K, Box>, timeSec: Double): Map<K, Box> {
        filters.keys.retainAll(items.keys)
        return items.mapValues { (k, b) -> filters.getOrPut(k) { OneEuroBoxFilter(minCutoffHz, beta) }.filter(b, timeSec) }
    }
}
