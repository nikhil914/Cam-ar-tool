package com.realworldmagic.artoolbox.camera

import androidx.camera.core.ImageProxy

/** Luminance (Y) plane of a frame, copied out so the ImageProxy can be closed immediately. */
class LumaFrame(val width: Int, val height: Int, val data: IntArray, val rotationDegrees: Int)

/** ARGB pixels of a frame (from OUTPUT_IMAGE_FORMAT_RGBA_8888). */
class ArgbFrame(val width: Int, val height: Int, val pixels: IntArray, val rotationDegrees: Int)

/**
 * Copies the Y plane into an IntArray (0..255), sub-sampling by [step] in both directions.
 * A step of 2 turns 640x480 into 320x240, which is plenty for contour work and 4x cheaper.
 */
fun ImageProxy.toLumaFrame(step: Int = 1): LumaFrame {
    require(step >= 1)
    val plane = planes[0]
    val buffer = plane.buffer.duplicate().also { it.rewind() }
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val outW = width / step
    val outH = height / step
    val out = IntArray(outW * outH)
    val row = ByteArray(rowStride)
    for (y in 0 until outH) {
        buffer.position(y * step * rowStride)
        val len = minOf(rowStride, buffer.remaining())
        buffer.get(row, 0, len)
        var o = y * outW
        var x = 0
        while (x < outW) {
            out[o++] = row[x * step * pixelStride].toInt() and 0xFF
            x++
        }
    }
    return LumaFrame(outW, outH, out, imageInfo.rotationDegrees)
}

/** Copies an RGBA_8888 ImageProxy into packed ARGB ints, honoring row padding. */
fun ImageProxy.toArgbFrame(step: Int = 1): ArgbFrame {
    require(step >= 1)
    val plane = planes[0]
    val buffer = plane.buffer.duplicate().also { it.rewind() }
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride // 4 for RGBA_8888
    val outW = width / step
    val outH = height / step
    val out = IntArray(outW * outH)
    val row = ByteArray(rowStride)
    for (y in 0 until outH) {
        buffer.position(y * step * rowStride)
        val len = minOf(rowStride, buffer.remaining())
        buffer.get(row, 0, len)
        var o = y * outW
        for (x in 0 until outW) {
            val i = x * step * pixelStride
            val r = row[i].toInt() and 0xFF
            val g = row[i + 1].toInt() and 0xFF
            val b = row[i + 2].toInt() and 0xFF
            out[o++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    return ArgbFrame(outW, outH, out, imageInfo.rotationDegrees)
}

/** Rotate a row-major int image clockwise by a multiple of 90 degrees. Returns (w, h, data). */
fun rotateInts(src: IntArray, w: Int, h: Int, degrees: Int): Triple<Int, Int, IntArray> {
    return when (((degrees % 360) + 360) % 360) {
        0 -> Triple(w, h, src)
        90 -> {
            val out = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = src[y * w + x]
            Triple(h, w, out)
        }
        180 -> {
            val out = IntArray(w * h)
            for (i in src.indices) out[w * h - 1 - i] = src[i]
            Triple(w, h, out)
        }
        270 -> {
            val out = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) out[(w - 1 - x) * h + y] = src[y * w + x]
            Triple(h, w, out)
        }
        else -> throw IllegalArgumentException("rotation must be a multiple of 90: $degrees")
    }
}
