package com.realworldmagic.core.measure

import com.realworldmagic.core.geom.Point2

/** Size-from-distance and distance-from-size using the pinhole model: size = pixels·Z / f. */
object PinholeMeasurer {
    /**
     * Camera2 LENS_FOCUS_DISTANCE is in diopters (1/m). Returns meters, or null for 0 (focused at infinity)
     * or negative values. Only meaningful when LENS_INFO_FOCUS_DISTANCE_CALIBRATION is APPROXIMATE/CALIBRATED.
     */
    fun diopterToMeters(diopters: Double): Double? = if (diopters > 0.0) 1.0 / diopters else null

    fun metersToDiopters(meters: Double): Double {
        require(meters > 0) { "distance must be positive" }
        return 1.0 / meters
    }

    /** Real size (same units as [depth]) of a span of [pixelSize] pixels at depth [depth] with focal [focalPx]. */
    fun realSize(pixelSize: Double, depth: Double, focalPx: Double): Double {
        require(depth > 0 && focalPx > 0)
        return pixelSize * depth / focalPx
    }

    /** Distance (same units as [realSize]) to an object of known [realSize] spanning [pixelSize] pixels. */
    fun distanceFromKnownSize(realSize: Double, pixelSize: Double, focalPx: Double): Double {
        require(pixelSize > 0 && focalPx > 0)
        return realSize * focalPx / pixelSize
    }

    /** Camera-frame 3D point for [pixel] at optical-axis depth [depthM]. */
    fun pointAtDepth(pixel: Point2, depthM: Double, intrinsics: CameraIntrinsics): Vec3 =
        intrinsics.unprojectAtDepth(pixel, depthM)

    /**
     * Distance between two image points assumed to lie at the same depth [depthM] (a plane parallel to the
     * sensor). Handles off-center points and fx != fy exactly.
     */
    fun distanceAtDepth(a: Point2, b: Point2, depthM: Double, intrinsics: CameraIntrinsics): Length =
        Length(pointAtDepth(a, depthM, intrinsics).distanceTo(pointAtDepth(b, depthM, intrinsics)))

    /** Distance between two image points with individual depths (e.g. from a ToF / depth map). */
    fun distanceWithDepths(a: Point2, depthA: Double, b: Point2, depthB: Double, intrinsics: CameraIntrinsics): Length =
        Length(pointAtDepth(a, depthA, intrinsics).distanceTo(pointAtDepth(b, depthB, intrinsics)))

    /** Optical-axis depth of an object of [realSizeM] spanning image points [a]..[b] (fronto-parallel). */
    fun depthFromKnownSize(realSizeM: Double, a: Point2, b: Point2, intrinsics: CameraIntrinsics): Double {
        val span = intrinsics.unproject(a).distanceTo(intrinsics.unproject(b)) // at depth 1
        require(span > 0) { "points must differ" }
        return realSizeM / span
    }

    /** Converts a radial (along-the-ray) range, as some ToF sensors report, to optical-axis depth. */
    fun rangeToDepth(pixel: Point2, rangeM: Double, intrinsics: CameraIntrinsics): Double =
        rangeM / intrinsics.unproject(pixel).length
}
