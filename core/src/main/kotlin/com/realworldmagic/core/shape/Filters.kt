package com.realworldmagic.core.shape

import kotlin.math.abs
import kotlin.math.sqrt

/** Fast integer image filters for small (e.g. 320x240) grayscale frames. */
object Filters {

    /** Sobel gradients. Border pixels have zero gradient. */
    class Gradient(val width: Int, val height: Int, val gx: IntArray, val gy: IntArray, val magnitude: FloatArray)

    /**
     * Separable binomial approximation of a Gaussian: 3 taps (1 2 1, sigma ~0.7) or 5 taps (1 4 6 4 1, sigma ~1.0).
     * [taps] of 0 or 1 returns a copy. Edges are clamped.
     */
    fun gaussianBlur(src: GrayImage, taps: Int = 5): GrayImage {
        if (taps <= 1) return src.copy()
        require(taps == 3 || taps == 5) { "taps must be 0, 1, 3 or 5" }
        val w = src.width
        val h = src.height
        val s = src.data
        val tmp = IntArray(w * h)
        val out = IntArray(w * h)
        val wm = w - 1
        val hm = h - 1
        if (taps == 3) {
            for (y in 0 until h) {
                val r = y * w
                for (x in 0 until w) {
                    val l = if (x > 0) x - 1 else 0
                    val rr = if (x < wm) x + 1 else wm
                    tmp[r + x] = s[r + l] + 2 * s[r + x] + s[r + rr]
                }
            }
            for (y in 0 until h) {
                val u = (if (y > 0) y - 1 else 0) * w
                val c = y * w
                val d = (if (y < hm) y + 1 else hm) * w
                for (x in 0 until w) out[c + x] = (tmp[u + x] + 2 * tmp[c + x] + tmp[d + x] + 8) shr 4
            }
        } else {
            for (y in 0 until h) {
                val r = y * w
                for (x in 0 until w) {
                    val l2 = if (x > 1) x - 2 else 0
                    val l1 = if (x > 0) x - 1 else 0
                    val r1 = if (x < wm) x + 1 else wm
                    val r2 = if (x < wm - 1) x + 2 else wm
                    tmp[r + x] = s[r + l2] + 4 * s[r + l1] + 6 * s[r + x] + 4 * s[r + r1] + s[r + r2]
                }
            }
            for (y in 0 until h) {
                val u2 = (if (y > 1) y - 2 else 0) * w
                val u1 = (if (y > 0) y - 1 else 0) * w
                val c = y * w
                val d1 = (if (y < hm) y + 1 else hm) * w
                val d2 = (if (y < hm - 1) y + 2 else hm) * w
                for (x in 0 until w) {
                    out[c + x] = (tmp[u2 + x] + 4 * tmp[u1 + x] + 6 * tmp[c + x] + 4 * tmp[d1 + x] + tmp[d2 + x] + 128) shr 8
                }
            }
        }
        return GrayImage(w, h, out)
    }

    fun sobel(src: GrayImage): Gradient {
        val w = src.width
        val h = src.height
        val s = src.data
        val gx = IntArray(w * h)
        val gy = IntArray(w * h)
        val mag = FloatArray(w * h)
        for (y in 1 until h - 1) {
            val u = (y - 1) * w
            val c = y * w
            val d = (y + 1) * w
            for (x in 1 until w - 1) {
                val a = s[u + x - 1]
                val b = s[u + x]
                val cc = s[u + x + 1]
                val l = s[c + x - 1]
                val r = s[c + x + 1]
                val e = s[d + x - 1]
                val f = s[d + x]
                val g = s[d + x + 1]
                val dx = (cc + 2 * r + g) - (a + 2 * l + e)
                val dy = (e + 2 * f + g) - (a + 2 * b + cc)
                val i = c + x
                gx[i] = dx
                gy[i] = dy
                mag[i] = sqrt((dx * dx + dy * dy).toFloat())
            }
        }
        return Gradient(w, h, gx, gy, mag)
    }

    /** Sobel magnitude scaled by 1/4 and clamped to 0..255, for visualisation or simple edge thresholds. */
    fun sobelMagnitude(src: GrayImage): GrayImage {
        val g = sobel(src)
        return GrayImage(src.width, src.height, IntArray(g.magnitude.size) { minOf(255, (g.magnitude[it] / 4f).toInt()) })
    }

    fun histogram(src: GrayImage): IntArray {
        val hist = IntArray(256)
        for (v in src.data) hist[v.coerceIn(0, 255)]++
        return hist
    }

    /** Otsu's threshold: maximises between-class variance. Pixels `> t` form the bright class. */
    fun otsuThreshold(src: GrayImage): Int = otsuThreshold(histogram(src))

    fun otsuThreshold(hist: IntArray): Int {
        require(hist.size == 256)
        var total = 0L
        var sumAll = 0.0
        for (i in 0 until 256) {
            total += hist[i]
            sumAll += i.toDouble() * hist[i]
        }
        if (total == 0L) return 127
        var wB = 0L
        var sumB = 0.0
        var best = -1.0
        var bestT = 0
        var bestEnd = 0
        for (t in 0 until 256) {
            wB += hist[t]
            if (wB == 0L) continue
            val wF = total - wB
            if (wF == 0L) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB.toDouble() * wF.toDouble() * (mB - mF) * (mB - mF)
            if (between > best * (1 + 1e-12)) {
                best = between
                bestT = t
                bestEnd = t
            } else if (between >= best * (1 - 1e-12)) {
                bestEnd = t // plateau (empty bins between modes): take its middle
            }
        }
        return (bestT + bestEnd) / 2
    }

    /** Global threshold: foreground where `v > t`, or `v <= t` when [invert]. */
    fun threshold(src: GrayImage, t: Int, invert: Boolean = false): BinaryImage {
        val out = ByteArray(src.data.size)
        val s = src.data
        if (invert) {
            for (i in s.indices) if (s[i] <= t) out[i] = 1
        } else {
            for (i in s.indices) if (s[i] > t) out[i] = 1
        }
        return BinaryImage(src.width, src.height, out)
    }

    /** Summed-area table of size (w+1)*(h+1); entry (x, y) holds the sum of pixels in [0, x) x [0, y). */
    fun integralImage(src: GrayImage): IntArray {
        val w = src.width
        val h = src.height
        val stride = w + 1
        val ii = IntArray(stride * (h + 1))
        val s = src.data
        for (y in 0 until h) {
            var rowSum = 0
            val r = y * w
            val o = (y + 1) * stride
            val p = y * stride
            for (x in 0 until w) {
                rowSum += s[r + x]
                ii[o + x + 1] = ii[p + x + 1] + rowSum
            }
        }
        return ii
    }

    /**
     * Adaptive mean threshold over a (2r+1)^2 window (clipped at borders) using an integral image.
     * With [darkForeground] the mask marks pixels darker than `mean - c`; otherwise brighter than `mean + c`.
     */
    fun adaptiveMeanThreshold(src: GrayImage, radius: Int = 7, c: Int = 7, darkForeground: Boolean = true): BinaryImage {
        require(radius >= 1)
        val w = src.width
        val h = src.height
        val stride = w + 1
        val ii = integralImage(src)
        val out = ByteArray(w * h)
        val s = src.data
        for (y in 0 until h) {
            val y0 = maxOf(0, y - radius)
            val y1 = minOf(h, y + radius + 1)
            val ry0 = y0 * stride
            val ry1 = y1 * stride
            val dyh = y1 - y0
            for (x in 0 until w) {
                val x0 = maxOf(0, x - radius)
                val x1 = minOf(w, x + radius + 1)
                val sum = ii[ry1 + x1] - ii[ry0 + x1] - ii[ry1 + x0] + ii[ry0 + x0]
                val n = (x1 - x0) * dyh
                val v = s[y * w + x] * n
                if (darkForeground) {
                    if (v < sum - c * n) out[y * w + x] = 1
                } else {
                    if (v > sum + c * n) out[y * w + x] = 1
                }
            }
        }
        return BinaryImage(w, h, out)
    }

    /**
     * Canny edge detector on an (ideally pre-blurred) image: Sobel gradients, non-maximum suppression along
     * the quantised gradient direction, then hysteresis with [low]/[high] thresholds on the gradient magnitude.
     * A unit step of height D gives a Sobel magnitude of about 4*D.
     */
    fun canny(src: GrayImage, low: Double, high: Double): BinaryImage {
        require(low <= high) { "low must be <= high" }
        val w = src.width
        val h = src.height
        val g = sobel(src)
        val mag = g.magnitude
        val gxA = g.gx
        val gyA = g.gy
        val nms = FloatArray(w * h)
        val lowF = low.toFloat()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val m = mag[i]
                if (m < lowF || m <= 0f) continue
                val gx = gxA[i]
                val gy = gyA[i]
                val ax = abs(gx)
                val ay = abs(gy)
                val n1: Int
                val n2: Int
                if (ay * 1000 <= ax * 414) { // gradient ~horizontal (tan 22.5)
                    n1 = i - 1; n2 = i + 1
                } else if (ay * 1000 >= ax * 2414) { // gradient ~vertical (tan 67.5)
                    n1 = i - w; n2 = i + w
                } else if ((gx > 0) == (gy > 0)) {
                    n1 = i - w - 1; n2 = i + w + 1
                } else {
                    n1 = i - w + 1; n2 = i + w - 1
                }
                if (m > mag[n1] && m >= mag[n2]) nms[i] = m
            }
        }
        val out = ByteArray(w * h)
        val stack = IntArray(w * h)
        var sp = 0
        val highF = high.toFloat()
        for (i in nms.indices) {
            if (nms[i] < highF || out[i].toInt() != 0) continue
            out[i] = 1
            stack[sp++] = i
            while (sp > 0) {
                val p = stack[--sp]
                val px = p % w
                val py = p / w
                for (dy in -1..1) {
                    val yy = py + dy
                    if (yy < 0 || yy >= h) continue
                    for (dx in -1..1) {
                        val xx = px + dx
                        if (xx < 0 || xx >= w) continue
                        val j = yy * w + xx
                        if (out[j].toInt() == 0 && nms[j] >= lowF && nms[j] > 0f) {
                            out[j] = 1
                            stack[sp++] = j
                        }
                    }
                }
            }
        }
        return BinaryImage(w, h, out)
    }

    /** 3x3 dilation (out-of-image pixels count as background). */
    fun dilate3x3(src: BinaryImage): BinaryImage = morph3x3(src, dilate = true)

    /** 3x3 erosion (only in-image neighbours are considered). */
    fun erode3x3(src: BinaryImage): BinaryImage = morph3x3(src, dilate = false)

    private fun morph3x3(src: BinaryImage, dilate: Boolean): BinaryImage {
        val w = src.width
        val h = src.height
        val s = src.data
        // Separable: horizontal pass then vertical pass.
        val tmp = ByteArray(w * h)
        for (y in 0 until h) {
            val r = y * w
            for (x in 0 until w) {
                val c = s[r + x].toInt()
                val l = if (x > 0) s[r + x - 1].toInt() else c
                val rr = if (x < w - 1) s[r + x + 1].toInt() else c
                val v = if (dilate) (c or l or rr) else (c and l and rr)
                tmp[r + x] = v.toByte()
            }
        }
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val r = y * w
            for (x in 0 until w) {
                val c = tmp[r + x].toInt()
                val u = if (y > 0) tmp[r - w + x].toInt() else c
                val d = if (y < h - 1) tmp[r + w + x].toInt() else c
                val v = if (dilate) (c or u or d) else (c and u and d)
                out[r + x] = v.toByte()
            }
        }
        return BinaryImage(w, h, out)
    }
}
