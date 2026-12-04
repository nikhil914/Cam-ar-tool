package com.realworldmagic.core.color

import com.realworldmagic.core.geom.Point2
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Result of sampling a circular region.
 *
 * @property color robust average color as opaque ARGB.
 * @property linear robust average in linear sRGB.
 * @property lab robust average in CIELAB.
 * @property channelStdDev per-channel sample standard deviation (n - 1) in linear RGB of the inlier pixels.
 * @property labSpread RMS CIE76 distance of inlier pixels from [lab]; ~0 for a flat patch.
 * @property stability confidence score in (0, 1]; 1 means perfectly uniform, 0.5 at [ColorSampler.HALF_STABILITY_SPREAD].
 * @property sampleCount number of inlier pixels that contributed.
 * @property rejectedCount pixels in the region dropped as luminance outliers (glare, shadows, specks).
 */
data class ColorSample(
    val color: Int,
    val linear: LinearRgb,
    val lab: Lab,
    val channelStdDev: LinearRgb,
    val labSpread: Double,
    val stability: Double,
    val sampleCount: Int,
    val rejectedCount: Int,
)

/**
 * Robust color picker for camera frames. Averaging is done in linear light (physically meaningful mixing),
 * outliers are rejected by luminance using median/MAD, then a per-channel trimmed mean is taken.
 */
object ColorSampler {
    /** labSpread (ΔE76 units) at which [ColorSample.stability] equals 0.5. */
    const val HALF_STABILITY_SPREAD = 5.0

    /** Minimum luminance-rejection band in linear Y, so near-flat patches do not reject sensor noise. */
    private const val MIN_LUMA_BAND = 0.01

    /**
     * Samples pixels whose centers lie within [radius] of ([centerX], [centerY]), clipped to the image.
     *
     * @param pixels row-major ARGB pixels, at least `width * height` long.
     * @param trimFraction fraction (0 until 0.5) dropped from each end of every channel before averaging.
     * @param outlierSigma luminance outlier threshold in robust standard deviations (1.4826 * MAD).
     *   Pass [Double.POSITIVE_INFINITY] to disable rejection.
     * @param minAlpha pixels with alpha below this are ignored.
     * @return null when the region contains no usable pixels.
     */
    fun sample(
        pixels: IntArray,
        width: Int,
        height: Int,
        centerX: Int,
        centerY: Int,
        radius: Int,
        trimFraction: Double = 0.1,
        outlierSigma: Double = 2.5,
        minAlpha: Int = 1,
    ): ColorSample? = sample(
        pixels, width, height, Point2(centerX.toDouble(), centerY.toDouble()), radius.toDouble(),
        trimFraction, outlierSigma, minAlpha,
    )

    /** Sub-pixel variant: [center] in pixel coordinates (pixel (x, y) has its center at (x, y)). */
    fun sample(
        pixels: IntArray,
        width: Int,
        height: Int,
        center: Point2,
        radius: Double,
        trimFraction: Double = 0.1,
        outlierSigma: Double = 2.5,
        minAlpha: Int = 1,
    ): ColorSample? {
        require(width > 0 && height > 0) { "width and height must be positive" }
        require(pixels.size >= width * height) { "pixels.size ${pixels.size} < width*height ${width * height}" }
        require(radius >= 0.0) { "radius must be >= 0" }
        require(trimFraction >= 0.0 && trimFraction < 0.5) { "trimFraction must be in [0, 0.5)" }
        require(outlierSigma > 0.0) { "outlierSigma must be > 0" }

        val x0 = max(0, floor(center.x - radius).toInt())
        val x1 = min(width - 1, ceil(center.x + radius).toInt())
        val y0 = max(0, floor(center.y - radius).toInt())
        val y1 = min(height - 1, ceil(center.y + radius).toInt())
        if (x0 > x1 || y0 > y1) return null

        val r2 = radius * radius
        var cap = 0
        for (y in y0..y1) for (x in x0..x1) {
            val dx = x - center.x
            val dy = y - center.y
            if (dx * dx + dy * dy <= r2) cap++
        }
        if (cap == 0) return null
        val rs = DoubleArray(cap)
        val gs = DoubleArray(cap)
        val bs = DoubleArray(cap)
        var n = 0
        for (y in y0..y1) {
            val dy = y - center.y
            for (x in x0..x1) {
                val dx = x - center.x
                if (dx * dx + dy * dy > r2) continue
                val p = pixels[y * width + x]
                if (Argb.alpha(p) < minAlpha) continue
                rs[n] = ColorSpaces.srgb8ToLinear(Argb.red(p))
                gs[n] = ColorSpaces.srgb8ToLinear(Argb.green(p))
                bs[n] = ColorSpaces.srgb8ToLinear(Argb.blue(p))
                n++
            }
        }
        if (n == 0) return null
        return summarize(rs, gs, bs, n, trimFraction, outlierSigma)
    }

    private fun summarize(
        rs: DoubleArray, gs: DoubleArray, bs: DoubleArray, n: Int,
        trimFraction: Double, outlierSigma: Double,
    ): ColorSample {
        // 1) Luminance outlier rejection (median / MAD).
        val lum = DoubleArray(n) { 0.2126 * rs[it] + 0.7152 * gs[it] + 0.0722 * bs[it] }
        val med = median(lum.copyOf())
        val mad = median(DoubleArray(n) { abs(lum[it] - med) })
        val band = if (outlierSigma.isInfinite()) Double.POSITIVE_INFINITY else max(MIN_LUMA_BAND, outlierSigma * 1.4826 * mad)
        var m = 0
        val ir = DoubleArray(n)
        val ig = DoubleArray(n)
        val ib = DoubleArray(n)
        for (i in 0 until n) {
            if (abs(lum[i] - med) <= band) {
                ir[m] = rs[i]; ig[m] = gs[i]; ib[m] = bs[i]; m++
            }
        }
        // m >= 1 always: the median element itself (or its neighbour) is within the band.
        if (m == 0) {
            for (i in 0 until n) { ir[i] = rs[i]; ig[i] = gs[i]; ib[i] = bs[i] }
            m = n
        }

        // 2) Per-channel trimmed mean.
        val mean = LinearRgb(
            trimmedMean(ir, m, trimFraction),
            trimmedMean(ig, m, trimFraction),
            trimmedMean(ib, m, trimFraction),
        )
        val meanLab = ColorSpaces.linearToLab(mean)

        // 3) Dispersion of inliers.
        var vr = 0.0; var vg = 0.0; var vb = 0.0; var sumSqDe = 0.0
        for (i in 0 until m) {
            vr += (ir[i] - mean.r).let { it * it }
            vg += (ig[i] - mean.g).let { it * it }
            vb += (ib[i] - mean.b).let { it * it }
            val de = DeltaE.cie76(ColorSpaces.linearToLab(LinearRgb(ir[i], ig[i], ib[i])), meanLab)
            sumSqDe += de * de
        }
        val denom = if (m > 1) (m - 1).toDouble() else 1.0
        val std = LinearRgb(sqrt(vr / denom), sqrt(vg / denom), sqrt(vb / denom))
        val spread = sqrt(sumSqDe / m)
        val stability = 1.0 / (1.0 + spread / HALF_STABILITY_SPREAD)

        return ColorSample(
            color = ColorSpaces.fromLinear(mean),
            linear = mean,
            lab = meanLab,
            channelStdDev = std,
            labSpread = spread,
            stability = stability,
            sampleCount = m,
            rejectedCount = n - m,
        )
    }

    /** Sorts the first [n] entries of [v] in place, trims, and averages the rest. */
    internal fun trimmedMean(v: DoubleArray, n: Int, trimFraction: Double): Double {
        java.util.Arrays.sort(v, 0, n)
        var cut = (n * trimFraction).roundToInt()
        if (n - 2 * cut < 1) cut = (n - 1) / 2
        var s = 0.0
        for (i in cut until n - cut) s += v[i]
        return s / (n - 2 * cut)
    }

    private fun median(v: DoubleArray): Double {
        v.sort()
        val n = v.size
        return if (n % 2 == 1) v[n / 2] else (v[n / 2 - 1] + v[n / 2]) / 2.0
    }
}
