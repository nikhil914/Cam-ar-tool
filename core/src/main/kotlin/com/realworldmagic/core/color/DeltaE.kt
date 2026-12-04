package com.realworldmagic.core.color

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Perceptual color difference metrics on CIELAB.
 *
 * Rough interpretation of ΔE00: < 1 not perceptible, 1-2 perceptible on close inspection,
 * 2-10 perceptible at a glance, > 50 colors are near-opposite.
 */
object DeltaE {
    private val POW25_7 = 25.0.pow(7)

    /** CIE76: Euclidean distance in LAB. */
    fun cie76(x: Lab, y: Lab): Double {
        val dl = x.l - y.l
        val da = x.a - y.a
        val db = x.b - y.b
        return sqrt(dl * dl + da * da + db * db)
    }

    /**
     * CIEDE2000, implemented per G. Sharma, W. Wu, E. N. Dalal, "The CIEDE2000 Color-Difference
     * Formula: Implementation Notes, Supplementary Test Data, and Mathematical Observations" (2005).
     * Symmetric in its arguments. [kL], [kC], [kH] are the parametric weighting factors (1 for reference conditions).
     */
    fun ciede2000(x: Lab, y: Lab, kL: Double = 1.0, kC: Double = 1.0, kH: Double = 1.0): Double {
        val c1 = hypot(x.a, x.b)
        val c2 = hypot(y.a, y.b)
        val cBar = (c1 + c2) / 2.0
        val cBar7 = cBar.pow(7)
        val g = 0.5 * (1.0 - sqrt(cBar7 / (cBar7 + POW25_7)))
        val a1p = (1.0 + g) * x.a
        val a2p = (1.0 + g) * y.a
        val c1p = hypot(a1p, x.b)
        val c2p = hypot(a2p, y.b)
        val h1p = hueDegrees(x.b, a1p)
        val h2p = hueDegrees(y.b, a2p)

        val dLp = y.l - x.l
        val dCp = c2p - c1p
        val cProd = c1p * c2p
        val dhp = if (cProd == 0.0) {
            0.0
        } else {
            val d = h2p - h1p
            when {
                d > 180.0 -> d - 360.0
                d < -180.0 -> d + 360.0
                else -> d
            }
        }
        val dHp = 2.0 * sqrt(cProd) * sin(Math.toRadians(dhp / 2.0))

        val lBarP = (x.l + y.l) / 2.0
        val cBarP = (c1p + c2p) / 2.0
        val hSum = h1p + h2p
        val hBarP = when {
            cProd == 0.0 -> hSum
            abs(h1p - h2p) <= 180.0 -> hSum / 2.0
            hSum < 360.0 -> (hSum + 360.0) / 2.0
            else -> (hSum - 360.0) / 2.0
        }

        val t = 1.0 -
            0.17 * cos(Math.toRadians(hBarP - 30.0)) +
            0.24 * cos(Math.toRadians(2.0 * hBarP)) +
            0.32 * cos(Math.toRadians(3.0 * hBarP + 6.0)) -
            0.20 * cos(Math.toRadians(4.0 * hBarP - 63.0))
        val dTheta = 30.0 * exp(-((hBarP - 275.0) / 25.0).pow(2))
        val cBarP7 = cBarP.pow(7)
        val rC = 2.0 * sqrt(cBarP7 / (cBarP7 + POW25_7))
        val lm50 = (lBarP - 50.0) * (lBarP - 50.0)
        val sL = 1.0 + 0.015 * lm50 / sqrt(20.0 + lm50)
        val sC = 1.0 + 0.045 * cBarP
        val sH = 1.0 + 0.015 * cBarP * t
        val rT = -sin(Math.toRadians(2.0 * dTheta)) * rC

        val tl = dLp / (kL * sL)
        val tc = dCp / (kC * sC)
        val th = dHp / (kH * sH)
        return sqrt(tl * tl + tc * tc + th * th + rT * tc * th)
    }

    /** CIEDE2000 between two ARGB colors (alpha ignored). */
    fun ciede2000(c1: Int, c2: Int): Double = ciede2000(ColorSpaces.rgbToLab(c1), ColorSpaces.rgbToLab(c2))

    /** CIE76 between two ARGB colors (alpha ignored). */
    fun cie76(c1: Int, c2: Int): Double = cie76(ColorSpaces.rgbToLab(c1), ColorSpaces.rgbToLab(c2))

    private fun hueDegrees(b: Double, ap: Double): Double {
        if (b == 0.0 && ap == 0.0) return 0.0
        val h = Math.toDegrees(atan2(b, ap))
        return if (h < 0) h + 360.0 else h
    }
}
