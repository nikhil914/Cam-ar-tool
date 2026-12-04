package com.realworldmagic.core.color

/** Dichromatic color vision deficiencies. */
enum class ColorVisionDeficiency {
    /** Missing L (long-wavelength, "red") cones. */
    PROTANOPIA,

    /** Missing M (medium-wavelength, "green") cones. */
    DEUTERANOPIA,

    /** Missing S (short-wavelength, "blue") cones. */
    TRITANOPIA,
}

/**
 * Color-vision-deficiency simulation and Daltonization, applied in linear RGB.
 *
 * Simulation uses the severity-1.0 matrices from G. M. Machado, M. M. Oliveira, L. A. F. Fernandes,
 * "A Physiologically-based Model for Simulation of Color Vision Deficiency", IEEE TVCG 15(6), 2009.
 * Partial severities (anomalous trichromacy) are approximated by linear interpolation between the
 * identity and the full dichromat matrix.
 *
 * Daltonization follows Fidaner, Lin & Ozguven (2005): the error between the original and the simulated
 * image is redistributed into channels the viewer can still distinguish.
 */
object ColorBlindness {
    private val PROTAN = doubleArrayOf(
        0.152286, 1.052583, -0.204868,
        0.114503, 0.786281, 0.099216,
        -0.003882, -0.048116, 1.051998,
    )
    private val DEUTAN = doubleArrayOf(
        0.367322, 0.860646, -0.227968,
        0.280085, 0.672501, 0.047413,
        -0.011820, 0.042940, 0.968881,
    )
    private val TRITAN = doubleArrayOf(
        1.255528, -0.076749, -0.178779,
        -0.078411, 0.930809, 0.147602,
        0.004733, 0.691367, 0.303900,
    )

    /** Error-redistribution matrices: shift lost information into the channels that remain visible. */
    private val SHIFT_RG = doubleArrayOf(
        0.0, 0.0, 0.0,
        0.7, 1.0, 0.0,
        0.7, 0.0, 1.0,
    )
    private val SHIFT_TRITAN = doubleArrayOf(
        1.0, 0.0, 0.7,
        0.0, 1.0, 0.7,
        0.0, 0.0, 0.0,
    )

    /**
     * Row-major 3x3 simulation matrix (linear RGB) for [type] at [severity] in [0, 1].
     * Returns a fresh copy.
     */
    fun matrix(type: ColorVisionDeficiency, severity: Double = 1.0): DoubleArray {
        require(severity in 0.0..1.0) { "severity must be in [0, 1]" }
        val full = when (type) {
            ColorVisionDeficiency.PROTANOPIA -> PROTAN
            ColorVisionDeficiency.DEUTERANOPIA -> DEUTAN
            ColorVisionDeficiency.TRITANOPIA -> TRITAN
        }
        return DoubleArray(9) { i ->
            val id = if (i % 4 == 0) 1.0 else 0.0
            id + (full[i] - id) * severity
        }
    }

    /** Simulates how [color] appears to a viewer with [type]. Alpha is preserved. */
    fun simulate(color: Int, type: ColorVisionDeficiency, severity: Double = 1.0): Int =
        simulateWith(color, matrix(type, severity))

    /**
     * Simulates every pixel. Writes into [out] (which may be [pixels] itself for in-place processing)
     * and returns it.
     */
    fun simulate(
        pixels: IntArray,
        type: ColorVisionDeficiency,
        severity: Double = 1.0,
        out: IntArray = IntArray(pixels.size),
    ): IntArray {
        require(out.size >= pixels.size) { "out is smaller than pixels" }
        val m = matrix(type, severity)
        for (i in pixels.indices) out[i] = simulateWith(pixels[i], m)
        return out
    }

    /**
     * Daltonizes [color] to enhance distinguishability for a viewer with [type].
     * [strength] in [0, 1] scales the correction (0 returns the input unchanged).
     */
    fun daltonize(color: Int, type: ColorVisionDeficiency, strength: Double = 1.0): Int =
        daltonizeWith(color, matrix(type, 1.0), shiftFor(type), strength)

    /** Daltonizes every pixel into [out] (may alias [pixels]) and returns it. */
    fun daltonize(
        pixels: IntArray,
        type: ColorVisionDeficiency,
        strength: Double = 1.0,
        out: IntArray = IntArray(pixels.size),
    ): IntArray {
        require(out.size >= pixels.size) { "out is smaller than pixels" }
        require(strength in 0.0..1.0) { "strength must be in [0, 1]" }
        val sim = matrix(type, 1.0)
        val shift = shiftFor(type)
        for (i in pixels.indices) out[i] = daltonizeWith(pixels[i], sim, shift, strength)
        return out
    }

    private fun shiftFor(type: ColorVisionDeficiency) =
        if (type == ColorVisionDeficiency.TRITANOPIA) SHIFT_TRITAN else SHIFT_RG

    private fun simulateWith(color: Int, m: DoubleArray): Int {
        val r = ColorSpaces.srgb8ToLinear(Argb.red(color))
        val g = ColorSpaces.srgb8ToLinear(Argb.green(color))
        val b = ColorSpaces.srgb8ToLinear(Argb.blue(color))
        return Argb.pack(
            Argb.alpha(color),
            ColorSpaces.linearToSrgb8(m[0] * r + m[1] * g + m[2] * b),
            ColorSpaces.linearToSrgb8(m[3] * r + m[4] * g + m[5] * b),
            ColorSpaces.linearToSrgb8(m[6] * r + m[7] * g + m[8] * b),
        )
    }

    private fun daltonizeWith(color: Int, sim: DoubleArray, shift: DoubleArray, strength: Double): Int {
        require(strength in 0.0..1.0) { "strength must be in [0, 1]" }
        val r = ColorSpaces.srgb8ToLinear(Argb.red(color))
        val g = ColorSpaces.srgb8ToLinear(Argb.green(color))
        val b = ColorSpaces.srgb8ToLinear(Argb.blue(color))
        val er = r - (sim[0] * r + sim[1] * g + sim[2] * b)
        val eg = g - (sim[3] * r + sim[4] * g + sim[5] * b)
        val eb = b - (sim[6] * r + sim[7] * g + sim[8] * b)
        val cr = r + strength * (shift[0] * er + shift[1] * eg + shift[2] * eb)
        val cg = g + strength * (shift[3] * er + shift[4] * eg + shift[5] * eb)
        val cb = b + strength * (shift[6] * er + shift[7] * eg + shift[8] * eb)
        return Argb.pack(
            Argb.alpha(color),
            ColorSpaces.linearToSrgb8(cr),
            ColorSpaces.linearToSrgb8(cg),
            ColorSpaces.linearToSrgb8(cb),
        )
    }
}
