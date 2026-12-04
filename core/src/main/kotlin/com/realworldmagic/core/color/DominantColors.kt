package com.realworldmagic.core.color

import kotlin.random.Random

/** One palette entry: representative [color] (opaque ARGB) covering [fraction] of the sampled pixels. */
data class ColorCluster(val color: Int, val lab: Lab, val fraction: Double, val count: Int)

/**
 * Dominant-color extraction. Both algorithms operate on a deterministic, evenly strided subsample of at
 * most `maxSamples` pixels and return clusters sorted by descending fraction (fractions sum to 1).
 */
object DominantColors {
    const val DEFAULT_MAX_SAMPLES = 10_000

    /**
     * k-means clustering in CIELAB with k-means++ seeding. Deterministic for a given [seed].
     * May return fewer than [k] clusters when the image has fewer distinct colors.
     *
     * @param minAlpha pixels with alpha below this are skipped.
     */
    fun kMeans(
        pixels: IntArray,
        k: Int = 5,
        maxSamples: Int = DEFAULT_MAX_SAMPLES,
        maxIterations: Int = 25,
        seed: Long = 0x5EEDL,
        minAlpha: Int = 128,
    ): List<ColorCluster> {
        require(k >= 1) { "k must be >= 1" }
        require(maxIterations >= 1) { "maxIterations must be >= 1" }
        val samples = subsample(pixels, maxSamples, minAlpha)
        val n = samples.size
        if (n == 0) return emptyList()

        val pts = Array(n) { ColorSpaces.rgbToLab(samples[it]) }
        val ls = DoubleArray(n) { pts[it].l }
        val asArr = DoubleArray(n) { pts[it].a }
        val bs = DoubleArray(n) { pts[it].b }

        // --- k-means++ seeding ---
        val rng = Random(seed)
        val centers = ArrayList<DoubleArray>(k)
        val first = rng.nextInt(n)
        centers.add(doubleArrayOf(ls[first], asArr[first], bs[first]))
        val d2 = DoubleArray(n) { dist2(ls[it], asArr[it], bs[it], centers[0]) }
        while (centers.size < k) {
            var total = 0.0
            for (v in d2) total += v
            if (total <= 0.0) break // every point coincides with an existing center
            var target = rng.nextDouble() * total
            var pick = n - 1
            for (i in 0 until n) {
                target -= d2[i]
                if (target <= 0.0 && d2[i] > 0.0) { pick = i; break }
            }
            val c = doubleArrayOf(ls[pick], asArr[pick], bs[pick])
            centers.add(c)
            for (i in 0 until n) {
                val d = dist2(ls[i], asArr[i], bs[i], c)
                if (d < d2[i]) d2[i] = d
            }
        }

        // --- Lloyd iterations ---
        val kk = centers.size
        val assign = IntArray(n) { -1 }
        val sums = Array(kk) { DoubleArray(3) }
        val counts = IntArray(kk)
        for (iter in 0 until maxIterations) {
            var changed = false
            for (i in 0 until n) {
                var best = 0
                var bestD = Double.MAX_VALUE
                for (c in 0 until kk) {
                    val d = dist2(ls[i], asArr[i], bs[i], centers[c])
                    if (d < bestD) { bestD = d; best = c }
                }
                if (assign[i] != best) { assign[i] = best; changed = true }
            }
            for (c in 0 until kk) { sums[c].fill(0.0); counts[c] = 0 }
            for (i in 0 until n) {
                val c = assign[i]
                sums[c][0] += ls[i]; sums[c][1] += asArr[i]; sums[c][2] += bs[i]; counts[c]++
            }
            for (c in 0 until kk) {
                if (counts[c] > 0) {
                    centers[c][0] = sums[c][0] / counts[c]
                    centers[c][1] = sums[c][1] / counts[c]
                    centers[c][2] = sums[c][2] / counts[c]
                }
            }
            if (!changed) break
        }

        return (0 until kk).filter { counts[it] > 0 }.map { c ->
            val lab = Lab(centers[c][0], centers[c][1], centers[c][2])
            ColorCluster(ColorSpaces.labToRgb(lab), lab, counts[c].toDouble() / n, counts[c])
        }.sortedByDescending { it.count }
    }

    /**
     * Median-cut quantization (Heckbert 1982) in 8-bit sRGB space; box representatives are averaged in
     * linear light. Repeatedly splits the box with the widest channel range at its median.
     */
    fun medianCut(
        pixels: IntArray,
        k: Int = 5,
        maxSamples: Int = DEFAULT_MAX_SAMPLES,
        minAlpha: Int = 128,
    ): List<ColorCluster> {
        require(k >= 1) { "k must be >= 1" }
        val samples = subsample(pixels, maxSamples, minAlpha)
        val n = samples.size
        if (n == 0) return emptyList()

        val boxes = ArrayList<IntArray>()
        boxes.add(samples.copyOf())
        while (boxes.size < k) {
            var bestBox = -1
            var bestRange = 0
            var bestChannel = 0
            for ((idx, box) in boxes.withIndex()) {
                if (box.size < 2) continue
                for (ch in 0..2) {
                    val r = range(box, ch)
                    if (r > bestRange) { bestRange = r; bestBox = idx; bestChannel = ch }
                }
            }
            if (bestBox < 0) break // all boxes are single-colored
            val box = boxes[bestBox]
            val sorted = box.sortedBy { channel(it, bestChannel) }.toIntArray()
            var mid = sorted.size / 2
            // Keep equal values together so both halves are non-empty and distinct.
            val midVal = channel(sorted[mid], bestChannel)
            var lo = mid
            while (lo > 0 && channel(sorted[lo - 1], bestChannel) == midVal) lo--
            mid = if (lo > 0) lo else {
                var hi = mid
                while (hi < sorted.size && channel(sorted[hi], bestChannel) == midVal) hi++
                hi
            }
            boxes[bestBox] = sorted.copyOfRange(0, mid)
            boxes.add(sorted.copyOfRange(mid, sorted.size))
        }

        return boxes.filter { it.isNotEmpty() }.map { box ->
            var r = 0.0; var g = 0.0; var b = 0.0
            for (p in box) {
                r += ColorSpaces.srgb8ToLinear(Argb.red(p))
                g += ColorSpaces.srgb8ToLinear(Argb.green(p))
                b += ColorSpaces.srgb8ToLinear(Argb.blue(p))
            }
            val lin = LinearRgb(r / box.size, g / box.size, b / box.size)
            ColorCluster(ColorSpaces.fromLinear(lin), ColorSpaces.linearToLab(lin), box.size.toDouble() / n, box.size)
        }.sortedByDescending { it.count }
    }

    /** Evenly strided, deterministic subsample of opaque-enough pixels. Returned colors are forced opaque. */
    internal fun subsample(pixels: IntArray, maxSamples: Int, minAlpha: Int): IntArray {
        require(maxSamples >= 1) { "maxSamples must be >= 1" }
        val eligible = pixels.count { Argb.alpha(it) >= minAlpha }
        if (eligible == 0) return IntArray(0)
        val step = if (eligible <= maxSamples) 1.0 else eligible.toDouble() / maxSamples
        val outSize = minOf(eligible, maxSamples)
        val out = IntArray(outSize)
        var next = 0.0
        var seen = 0
        var o = 0
        for (p in pixels) {
            if (Argb.alpha(p) < minAlpha) continue
            if (seen >= next.toInt() && o < outSize) {
                out[o++] = p or (0xFF shl 24)
                next += step
            }
            seen++
        }
        return if (o == outSize) out else out.copyOf(o)
    }

    private fun channel(p: Int, ch: Int): Int = when (ch) {
        0 -> Argb.red(p)
        1 -> Argb.green(p)
        else -> Argb.blue(p)
    }

    private fun range(box: IntArray, ch: Int): Int {
        var mn = 255
        var mx = 0
        for (p in box) {
            val v = channel(p, ch)
            if (v < mn) mn = v
            if (v > mx) mx = v
        }
        return mx - mn
    }

    private fun dist2(l: Double, a: Double, b: Double, c: DoubleArray): Double {
        val dl = l - c[0]
        val da = a - c[1]
        val db = b - c[2]
        return dl * dl + da * da + db * db
    }
}
