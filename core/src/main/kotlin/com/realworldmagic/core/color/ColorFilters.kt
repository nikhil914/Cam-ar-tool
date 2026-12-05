package com.realworldmagic.core.color

/**
 * 4x5 row-major color matrices in the layout android.graphics.ColorMatrix expects
 * ([R' G' B' A'] = M * [R G B A 1], offsets in 0..255 units).
 *
 * GPU color filters run on gamma-encoded sRGB, while Machado's matrices are defined for linear RGB.
 * Applying them to sRGB is the common real-time approximation; it keeps hue confusions right and errs
 * mostly in lightness. Use [ColorBlindness.simulate] when an exact per-color answer is needed.
 */
object ColorFilters {
    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    fun from3x3(m: DoubleArray): FloatArray {
        require(m.size == 9)
        return floatArrayOf(
            m[0].toFloat(), m[1].toFloat(), m[2].toFloat(), 0f, 0f,
            m[3].toFloat(), m[4].toFloat(), m[5].toFloat(), 0f, 0f,
            m[6].toFloat(), m[7].toFloat(), m[8].toFloat(), 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /** "What does a person with [type] see?" preview filter. */
    fun simulation(type: ColorVisionDeficiency, severity: Double = 1.0): FloatArray =
        from3x3(ColorBlindness.matrix(type, severity))

    /**
     * Daltonize-style correction as a single matrix: C' = C + E * (C - S*C), where S simulates the
     * deficiency and E shifts the lost difference into channels the viewer still distinguishes
     * (Fidaner et al.). Helps people with [type] tell confusable colors apart.
     */
    fun correction(type: ColorVisionDeficiency, strength: Double = 1.0): FloatArray {
        val s = ColorBlindness.matrix(type)
        val e = when (type) {
            // Shift red/green error into blue/brightness for protan/deutan, into red/green for tritan.
            ColorVisionDeficiency.PROTANOPIA, ColorVisionDeficiency.DEUTERANOPIA -> doubleArrayOf(
                0.0, 0.0, 0.0,
                0.7, 1.0, 0.0,
                0.7, 0.0, 1.0,
            )
            ColorVisionDeficiency.TRITANOPIA -> doubleArrayOf(
                1.0, 0.0, 0.7,
                0.0, 1.0, 0.7,
                0.0, 0.0, 0.0,
            )
        }
        val id = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        // M = I + strength * E * (I - S)
        val iMinusS = DoubleArray(9) { id[it] - s[it] }
        val eTimes = mul3(e, iMinusS)
        return from3x3(DoubleArray(9) { id[it] + strength * eTimes[it] })
    }

    /** Applies a 4x5 matrix to one ARGB color (CPU reference for tests and previews). */
    fun apply(matrix: FloatArray, color: Int): Int {
        require(matrix.size == 20)
        val r = Argb.red(color).toFloat()
        val g = Argb.green(color).toFloat()
        val b = Argb.blue(color).toFloat()
        val a = Argb.alpha(color).toFloat()
        fun row(i: Int) = (matrix[i * 5] * r + matrix[i * 5 + 1] * g + matrix[i * 5 + 2] * b + matrix[i * 5 + 3] * a + matrix[i * 5 + 4])
            .toInt().coerceIn(0, 255)
        return Argb.pack(row(3), row(0), row(1), row(2))
    }

    private fun mul3(a: DoubleArray, b: DoubleArray) = DoubleArray(9) { i ->
        val r = i / 3
        val c = i % 3
        a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c]
    }
}
