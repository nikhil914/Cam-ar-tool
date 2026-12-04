package com.realworldmagic.core.color

/**
 * Per-channel gains applied in linear light. Gains are normalized so green = 1, which keeps
 * overall brightness roughly stable.
 */
data class WhiteBalanceGains(val r: Double, val g: Double, val b: Double) {
    fun apply(color: Int): Int {
        val lin = ColorSpaces.toLinear(color)
        return ColorSpaces.fromLinear(
            LinearRgb((lin.r * r).coerceIn(0.0, 1.0), (lin.g * g).coerceIn(0.0, 1.0), (lin.b * b).coerceIn(0.0, 1.0)),
            Argb.alpha(color),
        )
    }

    fun applyAll(pixels: IntArray): IntArray = IntArray(pixels.size) { apply(pixels[it]) }

    companion object {
        val IDENTITY = WhiteBalanceGains(1.0, 1.0, 1.0)
    }
}

/** Simple white-balance estimators used to correct color readings under tinted light. */
object WhiteBalance {
    /** Largest gain allowed, so a nearly black or saturated reference cannot explode a channel. */
    const val MAX_GAIN = 4.0

    /**
     * White-patch / reference calibration: the user aims at something known to be white or neutral
     * gray; the returned gains make that reading neutral.
     */
    fun fromReference(reference: Int): WhiteBalanceGains {
        val lin = ColorSpaces.toLinear(reference)
        return gainsFor(lin.r, lin.g, lin.b)
    }

    /** Gray-world assumption: the average scene color is neutral. Averages in linear light. */
    fun grayWorld(pixels: IntArray, minAlpha: Int = 128): WhiteBalanceGains {
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var n = 0
        for (p in pixels) {
            if (Argb.alpha(p) < minAlpha) continue
            r += ColorSpaces.srgb8ToLinear(Argb.red(p))
            g += ColorSpaces.srgb8ToLinear(Argb.green(p))
            b += ColorSpaces.srgb8ToLinear(Argb.blue(p))
            n++
        }
        if (n == 0) return WhiteBalanceGains.IDENTITY
        return gainsFor(r / n, g / n, b / n)
    }

    private fun gainsFor(r: Double, g: Double, b: Double): WhiteBalanceGains {
        if (r <= 1e-6 || g <= 1e-6 || b <= 1e-6) return WhiteBalanceGains.IDENTITY
        return WhiteBalanceGains(
            (g / r).coerceIn(1 / MAX_GAIN, MAX_GAIN),
            1.0,
            (g / b).coerceIn(1 / MAX_GAIN, MAX_GAIN),
        )
    }
}
