package com.realworldmagic.core.shape

/**
 * 8-bit grayscale (luminance) image. Pixels are stored row-major in [data] as ints in 0..255.
 *
 * Ints rather than bytes avoid sign-extension masking in every hot loop; a 320x240 frame is
 * only ~300 KB, which is fine for per-frame allocation on a phone.
 */
class GrayImage(val width: Int, val height: Int, val data: IntArray = IntArray(width * height)) {
    init {
        require(width > 0 && height > 0) { "image must be non-empty: ${width}x$height" }
        require(data.size == width * height) { "data size ${data.size} != ${width}x$height" }
    }

    operator fun get(x: Int, y: Int): Int = data[y * width + x]

    operator fun set(x: Int, y: Int, v: Int) {
        data[y * width + x] = v
    }

    fun copy(): GrayImage = GrayImage(width, height, data.copyOf())

    fun mean(): Double {
        var s = 0L
        for (v in data) s += v
        return s.toDouble() / data.size
    }

    /** Box-filter downscale by an integer [factor]; trailing rows/columns that do not fill a block are dropped. */
    fun downscale(factor: Int): GrayImage {
        require(factor >= 1) { "factor must be >= 1" }
        if (factor == 1) return copy()
        val nw = width / factor
        val nh = height / factor
        require(nw > 0 && nh > 0) { "factor $factor too large for ${width}x$height" }
        val out = IntArray(nw * nh)
        val area = factor * factor
        val half = area / 2
        for (oy in 0 until nh) {
            val sy = oy * factor
            for (ox in 0 until nw) {
                val sx = ox * factor
                var s = 0
                for (dy in 0 until factor) {
                    var i = (sy + dy) * width + sx
                    for (dx in 0 until factor) {
                        s += data[i]
                        i++
                    }
                }
                out[oy * nw + ox] = (s + half) / area
            }
        }
        return GrayImage(nw, nh, out)
    }

    /** Rotate clockwise by 0, 90, 180 or 270 degrees (negative values and multiples of 360 are normalised). */
    fun rotate(degrees: Int): GrayImage {
        val d = ((degrees % 360) + 360) % 360
        val w = width
        val h = height
        return when (d) {
            0 -> copy()
            90 -> {
                // dst is h x w; dst(x', y') = src(y', h - 1 - x')
                val out = IntArray(w * h)
                for (yp in 0 until w) for (xp in 0 until h) out[yp * h + xp] = data[(h - 1 - xp) * w + yp]
                GrayImage(h, w, out)
            }
            180 -> {
                val out = IntArray(w * h)
                val n = w * h
                for (i in 0 until n) out[i] = data[n - 1 - i]
                GrayImage(w, h, out)
            }
            270 -> {
                // dst(x', y') = src(w - 1 - y', x')
                val out = IntArray(w * h)
                for (yp in 0 until w) for (xp in 0 until h) out[yp * h + xp] = data[xp * w + (w - 1 - yp)]
                GrayImage(h, w, out)
            }
            else -> throw IllegalArgumentException("rotation must be a multiple of 90, got $degrees")
        }
    }

    companion object {
        fun filled(width: Int, height: Int, value: Int): GrayImage =
            GrayImage(width, height, IntArray(width * height) { value })

        /** Rec.601 luma from packed ARGB pixels (alpha ignored): Y = (77R + 150G + 29B) >> 8. */
        fun fromArgb(argb: IntArray, width: Int, height: Int): GrayImage {
            require(argb.size >= width * height) { "argb too small" }
            val out = IntArray(width * height)
            for (i in out.indices) {
                val p = argb[i]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                out[i] = (77 * r + 150 * g + 29 * b + 128) shr 8
            }
            return GrayImage(width, height, out)
        }

        /**
         * Copy a camera Y (luminance) plane, e.g. from a YUV_420_888 image, honouring row and pixel strides.
         */
        fun fromYPlane(y: ByteArray, width: Int, height: Int, rowStride: Int = width, pixelStride: Int = 1): GrayImage {
            require(rowStride >= width * pixelStride - (pixelStride - 1)) { "rowStride too small" }
            require(y.size >= (height - 1) * rowStride + (width - 1) * pixelStride + 1) { "Y plane too small" }
            val out = IntArray(width * height)
            var o = 0
            for (row in 0 until height) {
                var i = row * rowStride
                for (col in 0 until width) {
                    out[o++] = y[i].toInt() and 0xFF
                    i += pixelStride
                }
            }
            return GrayImage(width, height, out)
        }
    }
}

/** Binary mask; [data] holds 0 (background) or 1 (foreground). */
class BinaryImage(val width: Int, val height: Int, val data: ByteArray = ByteArray(width * height)) {
    init {
        require(width > 0 && height > 0) { "mask must be non-empty" }
        require(data.size == width * height) { "data size mismatch" }
    }

    operator fun get(x: Int, y: Int): Boolean = data[y * width + x].toInt() != 0

    operator fun set(x: Int, y: Int, v: Boolean) {
        data[y * width + x] = if (v) 1 else 0
    }

    fun count(): Int {
        var c = 0
        for (b in data) if (b.toInt() != 0) c++
        return c
    }

    fun inverted(): BinaryImage = BinaryImage(width, height, ByteArray(data.size) { (1 - data[it]).toByte() })

    /** 0/255 visualisation. */
    fun toGray(): GrayImage = GrayImage(width, height, IntArray(data.size) { if (data[it].toInt() != 0) 255 else 0 })
}
