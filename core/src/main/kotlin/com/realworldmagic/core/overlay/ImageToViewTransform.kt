package com.realworldmagic.core.overlay

import com.realworldmagic.core.geom.Box
import com.realworldmagic.core.geom.Point2
import kotlin.math.max
import kotlin.math.min

/**
 * Maps points from an analysis frame (already rotated upright, i.e. after applying the
 * ImageProxy rotationDegrees) into the coordinates of a preview view that shows the same
 * camera stream scaled with FILL_CENTER (crop to fill) or FIT_CENTER (letterbox).
 *
 * This mirrors CameraX PreviewView's default ScaleType.FILL_CENTER behaviour, assuming the
 * Preview and ImageAnalysis use cases share the same field of view (same aspect ratio).
 */
class ImageToViewTransform(
    val imageWidth: Int,
    val imageHeight: Int,
    val viewWidth: Int,
    val viewHeight: Int,
    val scaleType: ScaleType = ScaleType.FILL_CENTER,
    /** Mirror horizontally, e.g. for the front camera whose preview is shown mirrored. */
    val mirrorX: Boolean = false,
) {
    enum class ScaleType { FILL_CENTER, FIT_CENTER }

    init {
        require(imageWidth > 0 && imageHeight > 0) { "image size must be positive" }
        require(viewWidth > 0 && viewHeight > 0) { "view size must be positive" }
    }

    val scale: Double = run {
        val sx = viewWidth.toDouble() / imageWidth
        val sy = viewHeight.toDouble() / imageHeight
        if (scaleType == ScaleType.FILL_CENTER) max(sx, sy) else min(sx, sy)
    }

    val offsetX: Double = (viewWidth - imageWidth * scale) / 2.0
    val offsetY: Double = (viewHeight - imageHeight * scale) / 2.0

    fun toView(p: Point2): Point2 {
        val x = if (mirrorX) imageWidth - p.x else p.x
        return Point2(x * scale + offsetX, p.y * scale + offsetY)
    }

    fun toView(b: Box): Box {
        val a = toView(Point2(b.left, b.top))
        val c = toView(Point2(b.right, b.bottom))
        return Box(min(a.x, c.x), min(a.y, c.y), max(a.x, c.x), max(a.y, c.y))
    }

    fun toImage(v: Point2): Point2 {
        val x = (v.x - offsetX) / scale
        val y = (v.y - offsetY) / scale
        return Point2(if (mirrorX) imageWidth - x else x, y)
    }

    /** The visible part of the image (in image coordinates) after FILL_CENTER cropping. */
    fun visibleImageRect(): Box {
        val tl = toImage(Point2(0.0, 0.0))
        val br = toImage(Point2(viewWidth.toDouble(), viewHeight.toDouble()))
        return Box(
            max(0.0, min(tl.x, br.x)), max(0.0, min(tl.y, br.y)),
            min(imageWidth.toDouble(), max(tl.x, br.x)), min(imageHeight.toDouble(), max(tl.y, br.y)),
        )
    }

    companion object {
        /** Upright frame size for a sensor buffer rotated by [rotationDegrees]. */
        fun uprightSize(bufferWidth: Int, bufferHeight: Int, rotationDegrees: Int): Pair<Int, Int> =
            if (rotationDegrees % 180 == 0) bufferWidth to bufferHeight else bufferHeight to bufferWidth

        /** Rotate a point in raw buffer coordinates into the upright frame. */
        fun rotatePoint(p: Point2, bufferWidth: Int, bufferHeight: Int, rotationDegrees: Int): Point2 =
            when (((rotationDegrees % 360) + 360) % 360) {
                0 -> p
                90 -> Point2(bufferHeight - p.y, p.x)
                180 -> Point2(bufferWidth - p.x, bufferHeight - p.y)
                270 -> Point2(p.y, bufferWidth - p.x)
                else -> throw IllegalArgumentException("rotation must be a multiple of 90: $rotationDegrees")
            }
    }
}
