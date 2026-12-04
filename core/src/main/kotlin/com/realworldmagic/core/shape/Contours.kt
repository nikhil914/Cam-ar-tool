package com.realworldmagic.core.shape

import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.geom.Polygons

/** Per-component statistics. (startX, startY) is the first pixel in raster order, always on the outer border. */
data class ComponentStats(
    val label: Int,
    val pixelCount: Int,
    val minX: Int,
    val minY: Int,
    val maxX: Int,
    val maxY: Int,
    val startX: Int,
    val startY: Int,
)

/** Label image (0 = background, 1..count = components) with per-component stats; `stats[k]` has label k+1. */
class ComponentLabels(val width: Int, val height: Int, val labels: IntArray, val stats: List<ComponentStats>) {
    val count: Int get() = stats.size
}

/** Outer boundary of one connected component, as ordered pixel-centre points (clockwise on screen, y down). */
class Contour(val points: List<Point2>, val component: ComponentStats) {
    val area: Double by lazy { Polygons.area(points) }
    val perimeter: Double by lazy { Polygons.perimeter(points) }

    fun touchesBorder(width: Int, height: Int): Boolean =
        component.minX <= 0 || component.minY <= 0 || component.maxX >= width - 1 || component.maxY >= height - 1
}

object Contours {
    private val DX = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1) // E, SE, S, SW, W, NW, N, NE (clockwise, y down)
    private val DY = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)

    /** Connected-component labelling by BFS flood fill (8- or 4-connectivity). */
    fun labelComponents(mask: BinaryImage, eightConnected: Boolean = true): ComponentLabels {
        val w = mask.width
        val h = mask.height
        val m = mask.data
        val labels = IntArray(w * h)
        val queue = IntArray(w * h)
        val stats = ArrayList<ComponentStats>()
        var next = 1
        for (start in 0 until w * h) {
            if (m[start].toInt() == 0 || labels[start] != 0) continue
            val label = next++
            var head = 0
            var tail = 0
            queue[tail++] = start
            labels[start] = label
            var minX = start % w
            var maxX = minX
            val minY = start / w
            var maxY = minY
            while (head < tail) {
                val p = queue[head++]
                val px = p % w
                val py = p / w
                if (px < minX) minX = px
                if (px > maxX) maxX = px
                if (py > maxY) maxY = py
                for (k in 0 until 8) {
                    if (!eightConnected && (k and 1) == 1) continue
                    val nx = px + DX[k]
                    val ny = py + DY[k]
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (m[j].toInt() != 0 && labels[j] == 0) {
                        labels[j] = label
                        queue[tail++] = j
                    }
                }
            }
            stats.add(ComponentStats(label, tail, minX, minY, maxX, maxY, start % w, start / w))
        }
        return ComponentLabels(w, h, labels, stats)
    }

    /**
     * Moore-neighbour tracing of the outer border of the component [label], starting at its first raster-order
     * pixel ([startX], [startY]). Terminates when the start pixel is about to be left in the initial direction
     * again (the tracer state then repeats). Returns the ordered border pixels without repetition of the start.
     */
    fun traceOuterBoundary(labels: IntArray, width: Int, height: Int, label: Int, startX: Int, startY: Int): List<Point2> {
        val pts = ArrayList<Point2>()
        pts.add(Point2(startX.toDouble(), startY.toDouble()))
        val firstDir = nextDir(labels, width, height, label, startX, startY, 4) // backtrack: West is background
        if (firstDir < 0) return pts
        var cx = startX
        var cy = startY
        var dir = firstDir
        val maxSteps = 4 * width * height + 8
        var steps = 0
        while (steps++ < maxSteps) {
            cx += DX[dir]
            cy += DY[dir]
            val back = if ((dir and 1) == 0) (dir + 6) and 7 else (dir + 5) and 7
            val nd = nextDir(labels, width, height, label, cx, cy, back)
            if (cx == startX && cy == startY && nd == firstDir) break
            pts.add(Point2(cx.toDouble(), cy.toDouble()))
            dir = nd
        }
        return pts
    }

    private fun nextDir(labels: IntArray, w: Int, h: Int, label: Int, cx: Int, cy: Int, back: Int): Int {
        for (k in 1..8) {
            val d = (back + k) and 7
            val nx = cx + DX[d]
            val ny = cy + DY[d]
            if (nx >= 0 && ny >= 0 && nx < w && ny < h && labels[ny * w + nx] == label) return d
        }
        return -1
    }

    /** Outer contours of all components with at least [minPixelCount] pixels. */
    fun findOuterContours(mask: BinaryImage, minPixelCount: Int = 1, eightConnected: Boolean = true): List<Contour> {
        val cl = labelComponents(mask, eightConnected)
        val out = ArrayList<Contour>()
        for (s in cl.stats) {
            if (s.pixelCount < minPixelCount) continue
            out.add(Contour(traceOuterBoundary(cl.labels, cl.width, cl.height, s.label, s.startX, s.startY), s))
        }
        return out
    }

    /** Keep contours whose enclosed polygon area is at least [minArea] pixels. */
    fun filterByArea(contours: List<Contour>, minArea: Double, maxArea: Double = Double.MAX_VALUE): List<Contour> =
        contours.filter { it.area in minArea..maxArea }
}
