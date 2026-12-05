package com.realworldmagic.core.perf

/**
 * Chooses the analysis frame rate from the device thermal state, so long sessions do not cook the
 * phone and trigger system throttling. Status values mirror android.os.PowerManager.THERMAL_STATUS_*
 * (0 NONE, 1 LIGHT, 2 MODERATE, 3 SEVERE, 4 CRITICAL, 5 EMERGENCY, 6 SHUTDOWN).
 */
object FrameRatePolicy {
    const val THERMAL_NONE = 0
    const val THERMAL_LIGHT = 1
    const val THERMAL_MODERATE = 2
    const val THERMAL_SEVERE = 3
    const val THERMAL_CRITICAL = 4

    /** Analysis fps for a tool whose normal rate is [baseFps]; never below 1. */
    fun fpsFor(baseFps: Int, thermalStatus: Int, batterySaver: Boolean = false): Int {
        val factor = when {
            thermalStatus >= THERMAL_CRITICAL -> 0.15
            thermalStatus == THERMAL_SEVERE -> 0.33
            thermalStatus == THERMAL_MODERATE -> 0.5
            thermalStatus == THERMAL_LIGHT -> 0.8
            else -> 1.0
        }
        val saver = if (batterySaver) 0.66 else 1.0
        return (baseFps * factor * saver).toInt().coerceAtLeast(1)
    }

    /** Message to show the user when the rate is reduced, or null when running at full speed. */
    fun notice(thermalStatus: Int): String? = when {
        thermalStatus >= THERMAL_SEVERE -> "Phone is hot: live analysis slowed down"
        thermalStatus == THERMAL_MODERATE -> "Phone is warm: analysis slowed slightly"
        else -> null
    }
}
