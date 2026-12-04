package com.realworldmagic.core.measure

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt
import kotlin.math.tan

/** Display rotation, matching Android `Surface.ROTATION_0/90/180/270` (device rotated counter-clockwise). */
enum class DisplayRotation(val degrees: Int) {
    ROTATION_0(0), ROTATION_90(90), ROTATION_180(180), ROTATION_270(270);

    companion object {
        fun fromDegrees(d: Int): DisplayRotation {
            val n = ((d % 360) + 360) % 360
            return entries.firstOrNull { it.degrees == n }
                ?: throw IllegalArgumentException("rotation must be a multiple of 90, was $d")
        }
    }
}

/** Camera attitude relative to gravity. */
data class CameraAttitude(
    /** Elevation of the back camera's optical axis above the horizon (radians, negative = looking down). */
    val elevationRad: Double,
    /** Rotation of the screen-space image around the optical axis (radians, positive = device turned clockwise). */
    val rollRad: Double,
)

/**
 * Converts accelerometer / TYPE_GRAVITY readings (Android device frame: +x right, +y top of the device,
 * +z out of the screen; at rest the reading points *up*, i.e. flat face-up ≈ (0, 0, +9.81)).
 */
object GravityMath {
    /** Re-expresses a device-frame vector in the current screen frame (+x screen right, +y screen up). */
    fun toScreenFrame(v: Vec3, rotation: DisplayRotation): Vec3 = when (rotation) {
        DisplayRotation.ROTATION_0 -> v
        DisplayRotation.ROTATION_90 -> Vec3(-v.y, v.x, v.z)
        DisplayRotation.ROTATION_180 -> Vec3(-v.x, -v.y, v.z)
        DisplayRotation.ROTATION_270 -> Vec3(v.y, -v.x, v.z)
    }

    /** Elevation of the back camera axis (-z) above the horizon. Independent of display rotation and roll. */
    fun backCameraElevationRad(gravity: Vec3): Double {
        val g = gravity.length
        require(g > 0) { "zero gravity vector" }
        return -asin((gravity.z / g).coerceIn(-1.0, 1.0))
    }

    /** Angle of the back camera axis from straight down (0 = pointing at the floor, π/2 = horizontal). */
    fun backCameraAngleFromNadirRad(gravity: Vec3): Double = PI / 2 + backCameraElevationRad(gravity)

    /** Roll of the screen image about the optical axis; 0 when the screen's "up" is aligned with world up. */
    fun rollRad(gravity: Vec3, rotation: DisplayRotation = DisplayRotation.ROTATION_0): Double {
        val s = toScreenFrame(gravity, rotation)
        return atan2(-s.x, s.y)
    }

    fun attitude(gravity: Vec3, rotation: DisplayRotation = DisplayRotation.ROTATION_0) =
        CameraAttitude(backCameraElevationRad(gravity), rollRad(gravity, rotation))

    /**
     * Pitch/roll for a device lying (roughly) flat, Android-orientation style: pitch is rotation about
     * the screen x axis (positive = top edge raised), roll about the screen y axis (positive = right edge lowered).
     */
    fun flatPitchRollRad(gravity: Vec3, rotation: DisplayRotation = DisplayRotation.ROTATION_0): Pair<Double, Double> {
        val s = toScreenFrame(gravity, rotation)
        val pitch = atan2(s.y, s.z)
        val roll = atan2(-s.x, sqrt(s.y * s.y + s.z * s.z))
        return pitch to roll
    }
}

/** Result of a tilt measurement, all lengths in meters. */
data class TiltMeasurement(
    val distance: Length,
    val height: Length?,
    val distanceError: Length?,
    val heightError: Length?,
)

/**
 * Classic phone-tilt rangefinder. The camera is held at height `h` above the ground; aim the crosshair at
 * the object's base: the axis is depressed by `-elevation`, i.e. at angle θ = π/2 + elevation from vertical,
 * so the horizontal distance is d = h·tan(θ). Aiming at the top (elevation α) gives height H = h + d·tan(α).
 */
object TiltMeasurer {
    /** d = h·tan(θ), θ measured from straight down. */
    fun distanceFromNadirAngle(cameraHeightM: Double, angleFromNadirRad: Double): Double {
        require(cameraHeightM > 0) { "camera height must be positive" }
        require(angleFromNadirRad >= 0 && angleFromNadirRad < PI / 2) { "the base must be below the horizon" }
        return cameraHeightM * tan(angleFromNadirRad)
    }

    /** Horizontal distance to the base from the base elevation (must be < 0, i.e. looking down). */
    fun distanceToBase(cameraHeightM: Double, baseElevationRad: Double): Double =
        distanceFromNadirAngle(cameraHeightM, PI / 2 + baseElevationRad)

    /** Height of an object from horizontal [distanceM] and elevation of its top. */
    fun heightFromDistance(cameraHeightM: Double, distanceM: Double, topElevationRad: Double): Double {
        require(abs(topElevationRad) < PI / 2) { "top elevation must be within ±90°" }
        return cameraHeightM + distanceM * tan(topElevationRad)
    }

    /** Object height from the two aim angles. */
    fun objectHeight(cameraHeightM: Double, baseElevationRad: Double, topElevationRad: Double): Double =
        heightFromDistance(cameraHeightM, distanceToBase(cameraHeightM, baseElevationRad), topElevationRad)

    /**
     * 1σ error in distance by first-order propagation of independent errors:
     * ∂d/∂h = tan θ, ∂d/∂θ = h·sec²θ.
     */
    fun distanceError(cameraHeightM: Double, angleFromNadirRad: Double, heightErrorM: Double, angleErrorRad: Double): Double {
        val t = tan(angleFromNadirRad)
        val sec2 = 1.0 / (cos(angleFromNadirRad) * cos(angleFromNadirRad))
        return sqrt((t * heightErrorM).let { it * it } + (cameraHeightM * sec2 * angleErrorRad).let { it * it })
    }

    /**
     * 1σ error in object height H = h(1 + tanθ·tanα) with independent errors on h, θ (base) and α (top).
     */
    fun heightError(
        cameraHeightM: Double,
        angleFromNadirRad: Double,
        topElevationRad: Double,
        heightErrorM: Double,
        angleErrorRad: Double,
    ): Double {
        val tb = tan(angleFromNadirRad)
        val ta = tan(topElevationRad)
        val secB2 = 1.0 / (cos(angleFromNadirRad) * cos(angleFromNadirRad))
        val secA2 = 1.0 / (cos(topElevationRad) * cos(topElevationRad))
        val dh = (1 + tb * ta) * heightErrorM
        val db = cameraHeightM * secB2 * ta * angleErrorRad
        val da = cameraHeightM * tb * secA2 * angleErrorRad
        return sqrt(dh * dh + db * db + da * da)
    }

    /**
     * Full measurement from two gravity readings (aim at base, optionally aim at top).
     * [angleErrorRad] defaults to ~0.5°, typical of a hand-held phone.
     */
    fun measure(
        cameraHeight: Length,
        gravityAtBase: Vec3,
        gravityAtTop: Vec3? = null,
        cameraHeightError: Length = Length.ofCentimeters(3.0),
        angleErrorRad: Double = Math.toRadians(0.5),
    ): TiltMeasurement {
        val h = cameraHeight.meters
        val theta = GravityMath.backCameraAngleFromNadirRad(gravityAtBase)
        val d = distanceFromNadirAngle(h, theta)
        val dErr = distanceError(h, theta, cameraHeightError.meters, angleErrorRad)
        if (gravityAtTop == null) return TiltMeasurement(Length(d), null, Length(dErr), null)
        val alpha = GravityMath.backCameraElevationRad(gravityAtTop)
        val height = heightFromDistance(h, d, alpha)
        val hErr = heightError(h, theta, alpha, cameraHeightError.meters, angleErrorRad)
        return TiltMeasurement(Length(d), Length(height), Length(dErr), Length(hErr))
    }
}
