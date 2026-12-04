package com.realworldmagic.core.shape

/**
 * End-to-end shape detection on a grayscale frame:
 * blur -> binarize (Otsu / adaptive / Canny edges) -> outer contours -> classify -> de-duplicate.
 *
 * Intended input is a downscaled luma plane (e.g. 320x240); at that size the pipeline runs in a few
 * milliseconds on a phone, so it can sit inside a CameraX analyzer throttled to ~15 fps.
 */
class ShapeDetector(val config: Config = Config()) {

    enum class ThresholdMode { OTSU, ADAPTIVE, CANNY }

    data class Config(
        val mode: ThresholdMode = ThresholdMode.OTSU,
        /** Gaussian taps (3 or 5); 0 disables blur. */
        val blurTaps: Int = 5,
        /** Minimum contour area as a fraction of the frame. */
        val minAreaFraction: Double = 0.004,
        /** Maximum contour area as a fraction of the frame (drops the background blob). */
        val maxAreaFraction: Double = 0.9,
        val maxShapes: Int = 12,
        val epsilonFraction: Double = 0.03,
        /** Shapes whose boxes overlap more than this are de-duplicated (highest confidence wins). */
        val dedupeIou: Double = 0.6,
        val dropBorderTouching: Boolean = true,
        val includeUnknown: Boolean = false,
        val cannyLow: Double = 40.0,
        val cannyHigh: Double = 100.0,
        val adaptiveRadius: Int = 7,
        val adaptiveC: Int = 7,
    )

    private val classifier = ShapeClassifier(epsilonFraction = config.epsilonFraction)

    fun detect(gray: GrayImage): List<DetectedShape> {
        val blurred = if (config.blurTaps > 0) Filters.gaussianBlur(gray, config.blurTaps) else gray
        val mask = binarize(blurred)
        val frameArea = gray.width.toDouble() * gray.height
        val minArea = config.minAreaFraction * frameArea
        val maxArea = config.maxAreaFraction * frameArea
        val minPixels = (minArea / 4).toInt().coerceAtLeast(8)

        val shapes = Contours.findOuterContours(mask, minPixelCount = minPixels)
            .asSequence()
            .filter { !(config.dropBorderTouching && it.touchesBorder(gray.width, gray.height)) }
            .filter { it.area in minArea..maxArea }
            .mapNotNull { classifier.classify(it.points) }
            .filter { config.includeUnknown || it.type != ShapeType.UNKNOWN }
            .sortedByDescending { it.confidence * it.areaPx }
            .toList()
        return dedupe(shapes).take(config.maxShapes)
    }

    /** Foreground = 1. For OTSU the minority class is foreground, so dark-on-light and light-on-dark both work. */
    fun binarize(gray: GrayImage): BinaryImage = when (config.mode) {
        ThresholdMode.OTSU -> {
            val t = Filters.otsuThreshold(gray)
            val dark = Filters.threshold(gray, t, invert = true)
            if (dark.count() * 2 <= dark.data.size) dark else dark.inverted()
        }
        ThresholdMode.ADAPTIVE -> Filters.adaptiveMeanThreshold(gray, config.adaptiveRadius, config.adaptiveC, darkForeground = true)
        // Edge rings are closed with a dilation; the outer boundary of each ring is the shape outline.
        ThresholdMode.CANNY -> Filters.dilate3x3(Filters.canny(gray, config.cannyLow, config.cannyHigh))
    }

    private fun dedupe(sorted: List<DetectedShape>): List<DetectedShape> {
        val kept = ArrayList<DetectedShape>()
        for (s in sorted) {
            if (kept.none { it.box.iou(s.box) > config.dedupeIou }) kept += s
        }
        return kept
    }
}
