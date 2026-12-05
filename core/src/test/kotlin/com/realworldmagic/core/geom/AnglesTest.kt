package com.realworldmagic.core.geom

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AnglesTest {
    @Test fun vertexAngles() {
        val o = Point2(0.0, 0.0)
        assertEquals(90.0, Angles.atVertexDeg(Point2(1.0, 0.0), o, Point2(0.0, 1.0))!!, 1e-9)
        assertEquals(45.0, Angles.atVertexDeg(Point2(1.0, 0.0), o, Point2(1.0, 1.0))!!, 1e-9)
        assertEquals(180.0, Angles.atVertexDeg(Point2(1.0, 0.0), o, Point2(-2.0, 0.0))!!, 1e-9)
        assertEquals(135.0, Angles.atVertexDeg(Point2(1.0, 0.0), o, Point2(-1.0, -1.0))!!, 1e-9)
        assertNull(Angles.atVertexDeg(o, o, Point2(1.0, 1.0)))
        assertEquals(270.0, Angles.reflexDeg(90.0))
    }

    @Test fun lineDirectionFlipsY() {
        // Screen y grows down, so a line going up-right is +45.
        assertEquals(45.0, Angles.lineDirectionDeg(Point2(0.0, 0.0), Point2(1.0, -1.0))!!, 1e-9)
        assertEquals(135.0, Angles.lineDirectionDeg(Point2(0.0, 0.0), Point2(1.0, 1.0))!!, 1e-9)
        assertEquals(0.0, Angles.lineDirectionDeg(Point2(1.0, 0.0), Point2(0.0, 0.0))!!, 1e-9)
    }

    @Test fun betweenLinesIsAcute() {
        val d = Angles.betweenLinesDeg(Point2(0.0, 0.0), Point2(1.0, 0.0), Point2(0.0, 0.0), Point2(-1.0, -0.2))!!
        assertEquals(Math.toDegrees(kotlin.math.atan(0.2)), d, 1e-9)
        assertEquals(90.0, Angles.betweenLinesDeg(Point2(0.0, 0.0), Point2(1.0, 0.0), Point2(0.0, 0.0), Point2(0.0, 1.0))!!, 1e-9)
    }

    @Test fun snapping() {
        assertEquals(90.0, Angles.snap(89.4))
        assertEquals(88.0, Angles.snap(88.0))
    }
}
