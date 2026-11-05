package com.realworldmagic.core.overlay

import com.realworldmagic.core.geom.Point2
import kotlin.test.Test
import kotlin.test.assertEquals

class ImageToViewTransformTest {
    @Test fun fillCenterCropsLongerSide() {
        // 480x640 portrait frame into 1080x1920 view: scale = max(2.25, 3.0) = 3.0, x offset negative.
        val t = ImageToViewTransform(480, 640, 1080, 1920)
        assertEquals(3.0, t.scale, 1e-9)
        assertEquals((1080 - 1440) / 2.0, t.offsetX, 1e-9)
        val c = t.toView(Point2(240.0, 320.0))
        assertEquals(540.0, c.x, 1e-9)
        assertEquals(960.0, c.y, 1e-9)
    }

    @Test fun roundTrip() {
        val t = ImageToViewTransform(640, 480, 1000, 1000, mirrorX = true)
        val p = Point2(123.0, 77.0)
        val back = t.toImage(t.toView(p))
        assertEquals(p.x, back.x, 1e-9)
        assertEquals(p.y, back.y, 1e-9)
    }

    @Test fun fitCenterLetterboxes() {
        val t = ImageToViewTransform(640, 480, 1000, 1000, ImageToViewTransform.ScaleType.FIT_CENTER)
        assertEquals(1000.0 / 640, t.scale, 1e-9)
        assertEquals(0.0, t.offsetX, 1e-9)
        assertEquals((1000 - 480 * t.scale) / 2, t.offsetY, 1e-9)
    }

    @Test fun visibleRectForFill() {
        val t = ImageToViewTransform(480, 640, 1080, 1920)
        val r = t.visibleImageRect()
        assertEquals(60.0, r.left, 1e-9)
        assertEquals(420.0, r.right, 1e-9)
        assertEquals(0.0, r.top, 1e-9)
        assertEquals(640.0, r.bottom, 1e-9)
    }

    @Test fun rotation() {
        val (w, h) = ImageToViewTransform.uprightSize(640, 480, 90)
        assertEquals(480, w); assertEquals(640, h)
        // Top-left of a 640x480 buffer rotated 90 cw lands at top-right of the 480x640 upright frame.
        val p = ImageToViewTransform.rotatePoint(Point2(0.0, 0.0), 640, 480, 90)
        assertEquals(480.0, p.x, 1e-9); assertEquals(0.0, p.y, 1e-9)
        val q = ImageToViewTransform.rotatePoint(Point2(640.0, 0.0), 640, 480, 270)
        assertEquals(0.0, q.x, 1e-9); assertEquals(0.0, q.y, 1e-9)
    }
}
