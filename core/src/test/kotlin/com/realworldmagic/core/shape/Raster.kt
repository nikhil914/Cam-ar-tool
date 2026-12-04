package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Point2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Tiny test rasterizer: fills shapes into a GrayImage by testing pixel centres. */
class Raster(val width: Int = 320, val height: Int = 240, background: Int = 200) {
    val image = GrayImage(width, height, IntArray(width * height) { background })

    fun fill(value: Int, inside: (Double, Double) -> Boolean): Raster {
        for (y in 0 until height) for (x in 0 until width) if (inside(x + 0.0, y + 0.0)) image[x, y] = value
        return this
    }

    fun polygon(pts: List<Point2>, value: Int = 40) = fill(value) { x, y -> inPolygon(pts, x, y) }

    fun circle(cx: Double, cy: Double, r: Double, value: Int = 40) =
        fill(value) { x, y -> (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r }

    fun ellipse(cx: Double, cy: Double, a: Double, b: Double, angleDeg: Double, value: Int = 40): Raster {
        val t = Math.toRadians(angleDeg)
        return fill(value) { x, y ->
            val dx = x - cx
            val dy = y - cy
            val u = dx * cos(t) + dy * sin(t)
            val v = -dx * sin(t) + dy * cos(t)
            (u / a) * (u / a) + (v / b) * (v / b) <= 1
        }
    }

    fun noise(amplitude: Int, seed: Int = 1): Raster {
        val rnd = Random(seed)
        for (i in image.data.indices) image.data[i] = (image.data[i] + rnd.nextInt(-amplitude, amplitude + 1)).coerceIn(0, 255)
        return this
    }

    companion object {
        fun regular(n: Int, cx: Double, cy: Double, r: Double, rotDeg: Double = 0.0): List<Point2> = List(n) {
            val a = Math.toRadians(rotDeg + 360.0 * it / n - 90)
            Point2(cx + r * cos(a), cy + r * sin(a))
        }

        fun rect(cx: Double, cy: Double, w: Double, h: Double, rotDeg: Double = 0.0): List<Point2> {
            val t = Math.toRadians(rotDeg)
            return listOf(-w / 2 to -h / 2, w / 2 to -h / 2, w / 2 to h / 2, -w / 2 to h / 2).map { (u, v) ->
                Point2(cx + u * cos(t) - v * sin(t), cy + u * sin(t) + v * cos(t))
            }
        }

        fun inPolygon(pts: List<Point2>, x: Double, y: Double): Boolean {
            var inside = false
            var j = pts.size - 1
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[j]
                if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) inside = !inside
                j = i
            }
            return inside
        }
    }
}
