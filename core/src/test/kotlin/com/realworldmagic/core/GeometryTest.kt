package com.realworldmagic.core

import com.realworldmagic.core.geom.Box
import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.geom.Polygons
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeometryTest {
    private val square = listOf(Point2(0.0, 0.0), Point2(10.0, 0.0), Point2(10.0, 10.0), Point2(0.0, 10.0))

    @Test fun areaAndPerimeter() {
        assertEquals(100.0, Polygons.area(square), 1e-9)
        assertEquals(40.0, Polygons.perimeter(square), 1e-9)
    }

    @Test fun hullDropsInteriorPoints() {
        val hull = Polygons.convexHull(square + Point2(5.0, 5.0) + Point2(2.0, 7.0))
        assertEquals(4, hull.size)
        assertTrue(Polygons.isConvex(hull))
    }

    @Test fun iou() {
        val a = Box(0.0, 0.0, 10.0, 10.0)
        val b = Box(5.0, 0.0, 15.0, 10.0)
        assertEquals(50.0 / 150.0, a.iou(b), 1e-9)
        assertEquals(1.0, a.iou(a), 1e-9)
    }
}
