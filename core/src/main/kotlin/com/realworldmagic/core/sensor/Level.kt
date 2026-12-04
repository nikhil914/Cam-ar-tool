package com.realworldmagic.core.sensor

import com.realworldmagic.core.measure.DisplayRotation
import com.realworldmagic.core.measure.GravityMath
import com.realworldmagic.core.measure.Vec3
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

enum class LevelMode {
    /** Device lying on a surface: 2-axis bubble. */
    FLAT,
    /** Device standing on an edge against a surface: 1-axis spirit level. */
    EDGE,
}

data class LevelReading(
    val mode: LevelMode,
    /** Tilt about the screen y axis (left/right), degrees; positive = right edge raised. */
    val xTiltDeg: Double,
    /** Tilt about the screen x axis (top/bottom), degrees; positive = top edge raised. */
    val yTiltDeg: Double,
    /** FLAT: angle of the screen normal from vertical. EDGE: deviation of the resting edge from horizontal. */
    val totalTiltDeg: Double,
    /** Bubble offset in screen coords (+x right, +y up), each in [-1, 1]; the bubble moves to the high side. */
    val bubbleX: Double,
    val bubbleY: Double,
    val isLevel: Boolean,
)

/**
 * Bubble level from a gravity / accelerometer reading (Android device frame, reading points up at rest).
 * [toleranceDeg] decides [LevelReading.isLevel]; [modeSwitchDeg] = screen-normal tilt above which EDGE mode is used.
 */
class Level(
    val toleranceDeg: Double = 0.5,
    val modeSwitchDeg: Double = 50.0,
) {
    /** User-set zero offsets (calibration on a known level surface), degrees. */
    var calibrationX: Double = 0.0
        private set
    var calibrationY: Double = 0.0
        private set

    fun calibrate(gravity: Vec3, rotation: DisplayRotation = DisplayRotation.ROTATION_0) {
        calibrationX = 0.0; calibrationY = 0.0
        val r = read(gravity, rotation)
        calibrationX = r.xTiltDeg
        calibrationY = r.yTiltDeg
    }

    fun clearCalibration() { calibrationX = 0.0; calibrationY = 0.0 }

    fun read(gravity: Vec3, rotation: DisplayRotation = DisplayRotation.ROTATION_0): LevelReading {
        val g = gravity.length
        require(g > 0) { "zero gravity vector" }
        val s = GravityMath.toScreenFrame(gravity, rotation) / g
        val normalTilt = Math.toDegrees(acos(abs(s.z).coerceIn(0.0, 1.0)))
        return if (normalTilt <= modeSwitchDeg) {
            val x = Math.toDegrees(asin(s.x.coerceIn(-1.0, 1.0))) - calibrationX
            val y = Math.toDegrees(asin(s.y.coerceIn(-1.0, 1.0))) - calibrationY
            val total = Math.toDegrees(acos(1.0 / sqrt(1 + tan2(x) + tan2(y))))
            LevelReading(
                LevelMode.FLAT, x, y, total,
                bubble(x), bubble(y),
                abs(x) <= toleranceDeg && abs(y) <= toleranceDeg,
            )
        } else {
            // Edge mode: angle of the world-up vector within the screen plane, relative to the nearest screen axis.
            val inPlane = Math.toDegrees(atan2(s.x, s.y)) // 0 when screen-up points up
            val dev = nearestAxisDeviation(inPlane) - calibrationX
            LevelReading(LevelMode.EDGE, dev, 0.0, abs(dev), bubble(dev), 0.0, abs(dev) <= toleranceDeg)
        }
    }

    private fun tan2(deg: Double): Double { val t = kotlin.math.tan(Math.toRadians(deg)); return t * t }

    /** Maps the bubble to [-1, 1], saturating at 10°. */
    private fun bubble(deg: Double): Double = (deg / 10.0).coerceIn(-1.0, 1.0)

    private fun nearestAxisDeviation(angleDeg: Double): Double {
        var d = angleDeg % 90.0
        if (d > 45.0) d -= 90.0
        if (d < -45.0) d += 90.0
        return d
    }
}
