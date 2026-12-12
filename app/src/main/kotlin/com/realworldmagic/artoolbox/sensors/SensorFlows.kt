package com.realworldmagic.artoolbox.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** A single sensor reading copied out of the reused SensorEvent. */
class SensorSample(val values: FloatArray, val timestampNs: Long, val accuracy: Int)

fun Context.hasSensor(type: Int): Boolean =
    (getSystemService(Context.SENSOR_SERVICE) as SensorManager).getDefaultSensor(type) != null

/** Cold flow of sensor samples; registers on collect, unregisters on cancel. Empty if absent. */
fun Context.sensorFlow(type: Int, delay: Int = SensorManager.SENSOR_DELAY_GAME): Flow<SensorSample> = callbackFlow {
    val manager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
    val sensor = manager.getDefaultSensor(type)
    if (sensor == null) {
        close()
        return@callbackFlow
    }
    var accuracy = SensorManager.SENSOR_STATUS_UNRELIABLE
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            trySend(SensorSample(event.values.copyOf(), event.timestamp, accuracy))
        }

        override fun onAccuracyChanged(s: Sensor, a: Int) {
            accuracy = a
        }
    }
    manager.registerListener(listener, sensor, delay)
    awaitClose { manager.unregisterListener(listener) }
}.conflate()

/**
 * Gravity vector in device coordinates (m/s^2). Prefers the fused TYPE_GRAVITY sensor and falls
 * back to the raw accelerometer, which callers should low-pass filter.
 */
fun Context.gravityFlow(): Flow<SensorSample> =
    if (hasSensor(Sensor.TYPE_GRAVITY)) sensorFlow(Sensor.TYPE_GRAVITY) else sensorFlow(Sensor.TYPE_ACCELEROMETER)

/** Latest sample of a sensor. Listens only while the app is visible, so sensors stop when it goes to the background. */
@Composable
fun rememberSensor(type: Int, delay: Int = SensorManager.SENSOR_DELAY_GAME): State<SensorSample?> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState<SensorSample?>(initialValue = null, type, delay, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.sensorFlow(type, delay).collect { value = it }
        }
    }
}

@Composable
fun rememberGravity(): State<SensorSample?> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState<SensorSample?>(initialValue = null, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.gravityFlow().collect { value = it }
        }
    }
}
