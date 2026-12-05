package com.realworldmagic.core.measure

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArMathTest {
    private val identity = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

    /** Column-major OpenGL perspective matrix (like Matrix.perspectiveM), fovY 90 deg, aspect 1. */
    private fun perspective(near: Float = 0.1f, far: Float = 100f): FloatArray {
        val f = 1f // 1 / tan(45 deg)
        return FloatArray(16).also {
            it[0] = f
            it[5] = f
            it[10] = (far + near) / (near - far)
            it[11] = -1f
            it[14] = 2 * far * near / (near - far)
        }
    }

    @Test fun pointOnAxisLandsAtCentre() {
        val p = assertNotNull(ArMath.projectToView(identity, perspective(), Vec3(0.0, 0.0, -2.0), 1000, 1000))
        assertEquals(500.0, p.x, 1e-6)
        assertEquals(500.0, p.y, 1e-6)
    }

    @Test fun offAxisPointAndYFlip() {
        // At z=-2 with 90 deg fov, x = 1 maps to half-way between centre and right edge.
        val p = assertNotNull(ArMath.projectToView(identity, perspective(), Vec3(1.0, 1.0, -2.0), 1000, 1000))
        assertEquals(750.0, p.x, 1e-6)
        assertEquals(250.0, p.y, 1e-6) // +y up in world -> smaller y on screen
    }

    @Test fun behindCameraIsNull() {
        assertNull(ArMath.projectToView(identity, perspective(), Vec3(0.0, 0.0, 2.0), 100, 100))
    }

    @Test fun viewTranslationApplies() {
        val view = identity.copyOf().also { it[12] = -1f } // camera moved +1 in x
        val p = assertNotNull(ArMath.projectToView(view, perspective(), Vec3(1.0, 0.0, -2.0), 1000, 1000))
        assertEquals(500.0, p.x, 1e-6)
    }

    @Test fun uncertaintyGrowsWithRange() {
        assertTrue(ArMath.pointUncertaintyM(3.0) > ArMath.pointUncertaintyM(0.5))
        assertEquals(0.02, ArMath.pointUncertaintyM(1.0), 1e-12)
        assertEquals(kotlin.math.sqrt(2.0) * 0.02, ArMath.segmentUncertaintyM(1.0, 1.0), 1e-12)
    }
}
