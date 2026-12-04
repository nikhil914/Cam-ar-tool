package com.realworldmagic.core.measure

import com.realworldmagic.core.geom.Point2
import kotlin.math.atan
import kotlin.math.max

/**
 * Pinhole intrinsics in pixels for an image of [width] x [height].
 * Camera frame convention (OpenCV / Camera2): +x right, +y down, +z forward along the optical axis.
 * Pixel coordinates are continuous, origin at the top-left corner of the image.
 */
data class CameraIntrinsics(
    val fx: Double,
    val fy: Double,
    val cx: Double,
    val cy: Double,
    val width: Int,
    val height: Int,
    val skew: Double = 0.0,
) {
    init {
        require(fx > 0 && fy > 0) { "focal lengths must be positive" }
        require(width > 0 && height > 0) { "image size must be positive" }
    }

    /** Mean focal length in pixels. */
    val focalPx: Double get() = (fx + fy) / 2.0
    val horizontalFovRad: Double get() = 2 * atan(width / (2 * fx))
    val verticalFovRad: Double get() = 2 * atan(height / (2 * fy))

    /** Normalized image coordinates (x/z, y/z) for a pixel. */
    fun normalize(pixel: Point2): Point2 {
        val yn = (pixel.y - cy) / fy
        val xn = (pixel.x - cx - skew * yn) / fx
        return Point2(xn, yn)
    }

    /** Ray through [pixel] in the camera frame with z = 1 (not unit length). */
    fun unproject(pixel: Point2): Vec3 {
        val n = normalize(pixel)
        return Vec3(n.x, n.y, 1.0)
    }

    /** Unit-length ray direction through [pixel]. */
    fun rayDirection(pixel: Point2): Vec3 = unproject(pixel).normalized()

    /** 3D camera-frame point at depth [z] (along the optical axis, not along the ray) for [pixel]. */
    fun unprojectAtDepth(pixel: Point2, z: Double): Vec3 = unproject(pixel) * z

    /** Projects a camera-frame point; null if it is behind (or on) the camera plane. */
    fun project(p: Vec3): Point2? {
        if (p.z <= 0.0) return null
        val xn = p.x / p.z
        val yn = p.y / p.z
        return Point2(fx * xn + skew * yn + cx, fy * yn + cy)
    }

    fun isInside(p: Point2): Boolean = p.x >= 0 && p.y >= 0 && p.x <= width && p.y <= height

    /** Independent axis scaling (e.g. a stream that is a pure resize of the calibration array). */
    fun scaled(sx: Double, sy: Double): CameraIntrinsics = CameraIntrinsics(
        fx * sx, fy * sy, cx * sx, cy * sy,
        Math.round(width * sx).toInt(), Math.round(height * sy).toInt(), skew * sx,
    )

    /**
     * Intrinsics for an output stream of [newWidth] x [newHeight] produced from this array by a centered
     * crop to the target aspect ratio followed by a uniform scale (how Camera2 produces streams whose
     * aspect differs from the active array).
     */
    fun resizedWithCenterCrop(newWidth: Int, newHeight: Int): CameraIntrinsics {
        val s = max(newWidth.toDouble() / width, newHeight.toDouble() / height)
        return CameraIntrinsics(
            fx = fx * s,
            fy = fy * s,
            cx = (cx - width / 2.0) * s + newWidth / 2.0,
            cy = (cy - height / 2.0) * s + newHeight / 2.0,
            width = newWidth,
            height = newHeight,
            skew = skew * s,
        )
    }

    /**
     * Intrinsics after rotating the image clockwise by [degreesClockwise] (0/90/180/270), e.g. the
     * sensor-to-display rotation applied to analysis frames. Skew is dropped for 90/270.
     */
    fun rotated(degreesClockwise: Int): CameraIntrinsics {
        val d = ((degreesClockwise % 360) + 360) % 360
        val w = width.toDouble()
        val h = height.toDouble()
        return when (d) {
            0 -> this
            // (x, y) -> (H - y, x)
            90 -> CameraIntrinsics(fy, fx, h - cy, cx, height, width, 0.0)
            180 -> CameraIntrinsics(fx, fy, w - cx, h - cy, width, height, skew)
            // (x, y) -> (y, W - x)
            270 -> CameraIntrinsics(fy, fx, cy, w - cx, height, width, 0.0)
            else -> throw IllegalArgumentException("rotation must be a multiple of 90, was $degreesClockwise")
        }
    }

    /** Rotates a pixel of this image clockwise by [degreesClockwise], consistent with [rotated]. */
    fun rotatePixel(p: Point2, degreesClockwise: Int): Point2 {
        val d = ((degreesClockwise % 360) + 360) % 360
        return when (d) {
            0 -> p
            90 -> Point2(height - p.y, p.x)
            180 -> Point2(width - p.x, height - p.y)
            270 -> Point2(p.y, width - p.x)
            else -> throw IllegalArgumentException("rotation must be a multiple of 90, was $degreesClockwise")
        }
    }

    companion object {
        /**
         * From physical lens/sensor data (Camera2 LENS_INFO_AVAILABLE_FOCAL_LENGTHS + SENSOR_INFO_PHYSICAL_SIZE).
         * Assumes square pixels, a centered principal point and that the image is a centered crop of the
         * sensor at the image's aspect ratio (the axis that fully covers the sensor sets the pixel pitch).
         */
        fun fromPhysical(
            focalLengthMm: Double,
            sensorWidthMm: Double,
            sensorHeightMm: Double,
            imageWidth: Int,
            imageHeight: Int,
        ): CameraIntrinsics {
            require(focalLengthMm > 0 && sensorWidthMm > 0 && sensorHeightMm > 0)
            val sensorAspect = sensorWidthMm / sensorHeightMm
            val imageAspect = imageWidth.toDouble() / imageHeight
            val pixelPitchMm = if (imageAspect >= sensorAspect) sensorWidthMm / imageWidth else sensorHeightMm / imageHeight
            val f = focalLengthMm / pixelPitchMm
            return CameraIntrinsics(f, f, imageWidth / 2.0, imageHeight / 2.0, imageWidth, imageHeight)
        }

        /**
         * From Camera2 LENS_INTRINSIC_CALIBRATION `[fx, fy, cx, cy, s]`, expressed in the coordinate system of
         * the array it refers to (pre-correction active array or active array, size [arrayWidth] x [arrayHeight]).
         * Use [resizedWithCenterCrop] afterwards to map it to the actual stream size.
         */
        fun fromCalibration(calibration: FloatArray, arrayWidth: Int, arrayHeight: Int): CameraIntrinsics =
            fromCalibration(DoubleArray(calibration.size) { calibration[it].toDouble() }, arrayWidth, arrayHeight)

        fun fromCalibration(calibration: DoubleArray, arrayWidth: Int, arrayHeight: Int): CameraIntrinsics {
            require(calibration.size >= 4) { "expected [fx, fy, cx, cy, s]" }
            return CameraIntrinsics(
                calibration[0], calibration[1], calibration[2], calibration[3],
                arrayWidth, arrayHeight, if (calibration.size >= 5) calibration[4] else 0.0,
            )
        }

        /** From a horizontal field of view, centered principal point, square pixels. */
        fun fromHorizontalFov(hFovRad: Double, imageWidth: Int, imageHeight: Int): CameraIntrinsics {
            val f = imageWidth / (2 * kotlin.math.tan(hFovRad / 2))
            return CameraIntrinsics(f, f, imageWidth / 2.0, imageHeight / 2.0, imageWidth, imageHeight)
        }
    }
}
