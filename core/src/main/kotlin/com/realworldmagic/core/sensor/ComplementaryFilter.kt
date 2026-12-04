package com.realworldmagic.core.sensor

import com.realworldmagic.core.measure.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Fuses gyroscope (rad/s, Android device frame) and accelerometer into pitch/roll (radians).
 * Pitch = rotation about device x (top edge raised positive, range ±π),
 * roll = rotation about device y (right edge lowered positive, range ±π/2).
 *
 * angle = k·(angle + ω·dt) + (1 - k)·accelAngle, with k = τ/(τ + dt).
 * Accelerometer correction is skipped while |a| deviates from g by more than [accelTrustBand] (fraction),
 * i.e. during strong linear acceleration. Gyro rates are mapped directly (small-angle coupling).
 */
class ComplementaryFilter(
    val timeConstantSec: Double = 0.5,
    val gravity: Double = 9.80665,
    val accelTrustBand: Double = 0.15,
) {
    init { require(timeConstantSec >= 0) }

    var pitchRad: Double = 0.0
        private set
    var rollRad: Double = 0.0
        private set
    var isInitialized: Boolean = false
        private set

    fun reset() { isInitialized = false; pitchRad = 0.0; rollRad = 0.0 }

    fun update(gyro: Vec3, accel: Vec3, dtSec: Double) {
        require(dtSec >= 0) { "dtSec must be >= 0" }
        val (accPitch, accRoll) = accelAngles(accel)
        if (!isInitialized) {
            pitchRad = accPitch; rollRad = accRoll; isInitialized = true
            return
        }
        val predPitch = wrap(pitchRad + gyro.x * dtSec)
        val predRoll = rollRad + gyro.y * dtSec
        val trustAccel = abs(accel.length - gravity) <= accelTrustBand * gravity
        if (!trustAccel) {
            pitchRad = predPitch; rollRad = predRoll
            return
        }
        val k = if (timeConstantSec + dtSec == 0.0) 0.0 else timeConstantSec / (timeConstantSec + dtSec)
        // Blend via the wrapped difference so ±π crossings don't jump.
        pitchRad = wrap(predPitch + (1 - k) * wrap(accPitch - predPitch))
        rollRad = predRoll + (1 - k) * (accRoll - predRoll)
    }

    companion object {
        /** (pitch, roll) from gravity alone. */
        fun accelAngles(accel: Vec3): Pair<Double, Double> {
            val pitch = atan2(accel.y, accel.z)
            val roll = atan2(-accel.x, sqrt(accel.y * accel.y + accel.z * accel.z))
            return pitch to roll
        }

        internal fun wrap(a: Double): Double {
            var x = a % (2 * PI)
            if (x > PI) x -= 2 * PI
            if (x <= -PI) x += 2 * PI
            return x
        }
    }
}
