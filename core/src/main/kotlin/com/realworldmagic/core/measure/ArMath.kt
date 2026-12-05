package com.realworldmagic.core.measure

import com.realworldmagic.core.geom.Point2
import kotlin.math.sqrt

/** Math shared by the ARCore measure mode, kept platform-free so it can be unit-tested. */
object ArMath {
    /**
     * Projects a world point to view pixels with OpenGL-style column-major 4x4 [view] and [projection]
     * matrices (as returned by ARCore Camera.getViewMatrix / getProjectionMatrix).
     * Returns null for points behind the camera.
     */
    fun projectToView(view: FloatArray, projection: FloatArray, p: Vec3, viewWidth: Int, viewHeight: Int): Point2? {
        require(view.size == 16 && projection.size == 16)
        val e = mulVec(view, doubleArrayOf(p.x, p.y, p.z, 1.0))
        val c = mulVec(projection, e)
        val w = c[3]
        if (w <= 1e-6) return null
        val ndcX = c[0] / w
        val ndcY = c[1] / w
        return Point2((ndcX + 1) / 2 * viewWidth, (1 - ndcY) / 2 * viewHeight)
    }

    /** Column-major 4x4 times vec4. */
    fun mulVec(m: FloatArray, v: DoubleArray): DoubleArray = DoubleArray(4) { r ->
        m[r] * v[0] + m[4 + r] * v[1] + m[8 + r] * v[2] + m[12 + r] * v[3]
    }

    /**
     * Rough 1-sigma error of one ARCore hit point at [distanceM] from the camera: about 1 cm close up,
     * growing ~1% of range (consistent with the ±1–2.5 cm at 1 m, 1–3 % to 3 m figures in the research).
     */
    fun pointUncertaintyM(distanceM: Double): Double = 0.008 + 0.012 * distanceM

    /** Error of a distance between two independent points: errors add in quadrature. */
    fun segmentUncertaintyM(distanceA: Double, distanceB: Double): Double {
        val a = pointUncertaintyM(distanceA)
        val b = pointUncertaintyM(distanceB)
        return sqrt(a * a + b * b)
    }
}
