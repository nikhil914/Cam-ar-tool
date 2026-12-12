package com.realworldmagic.artoolbox.tools.light

import android.hardware.Sensor
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.SystemClock
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.sensors.hasSensor
import com.realworldmagic.artoolbox.sensors.rememberSensor
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.sensor.LowPassFilter
import com.realworldmagic.core.sensor.LuxMeter
import kotlinx.coroutines.delay

/** What the phone's own auto-exposure chose for the current preview frame. */
data class CameraExposure(
    val exposureSec: Double,
    val iso: Double,
    val aperture: Double,
    /** True when the frame didn't report its aperture and [aperture] is the lens spec or a typical value. */
    val apertureEstimated: Boolean = false,
) {
    val ev100 get() = LuxMeter.cameraEv100(aperture, exposureSec, iso)
}

private val APERTURES = listOf(1.8, 2.8, 4.0, 5.6, 8.0, 11.0, 16.0)
private val ISOS = listOf(100.0, 200.0, 400.0, 800.0, 1600.0, 3200.0)

// Typical main-camera aperture, used when neither the frame nor the lens spec gives one.
private const val TYPICAL_PHONE_APERTURE = 1.8

/**
 * Two readings: incident light from the ambient light sensor (lux, under the screen), and reflected
 * light from the camera's auto-exposure (EV of the scene it sees). Suggests settings for a real camera.
 */
@Composable
fun LightMeterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hasLux = remember { context.hasSensor(Sensor.TYPE_LIGHT) }
    val luxSample by rememberSensor(Sensor.TYPE_LIGHT)
    val luxFilter = remember { LowPassFilter.withAlpha(0.2) }
    val lux = remember(luxSample) { luxSample?.values?.firstOrNull()?.let { luxFilter.filter(doubleArrayOf(it.toDouble()))[0] } }
    var camera by remember { mutableStateOf<CameraExposure?>(null) }
    var aperture by remember { mutableDoubleStateOf(5.6) }
    var iso by remember { mutableDoubleStateOf(100.0) }
    var waitedLong by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(4000)
        waitedLong = true
    }

    val callback = remember {
        val cameraManager = context.getSystemService(CameraManager::class.java)
        object : CameraCaptureSession.CaptureCallback() {
            private var lastMs = 0L
            private var specCameraId: String? = null
            private var specAperture: Float? = null

            // Phone lenses have a fixed aperture, so the spec value is exact when there is only one.
            private fun lensSpecAperture(cameraId: String): Float? {
                if (cameraId != specCameraId) {
                    specCameraId = cameraId
                    specAperture = runCatching {
                        cameraManager?.getCameraCharacteristics(cameraId)
                            ?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                            ?.filter { it > 0f }
                            ?.minOrNull()
                    }.getOrNull()
                }
                return specAperture
            }

            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastMs < 250) return
                lastMs = now
                val t = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
                val s = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
                if (t <= 0 || s <= 0) return
                val reported = result.get(CaptureResult.LENS_APERTURE)?.takeIf { it > 0f }
                val n = reported ?: lensSpecAperture(session.device.id) ?: TYPICAL_PHONE_APERTURE.toFloat()
                // Some devices apply extra digital gain after the sensor; 100 = none.
                val boost = (result.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100) / 100.0
                camera = CameraExposure(t / 1e9, s * boost, n.toDouble(), apertureEstimated = reported == null)
            }
        }
    }

    val luxEv = lux?.let { LuxMeter.luxToEv100(it) }
    val sceneEv = camera?.ev100
    val ev = sceneEv ?: luxEv

    ToolScaffold(
        title = "Light meter",
        onBack = onBack,
        status = when {
            ev == null && !hasLux && waitedLong -> "This phone doesn't report light levels to apps"
            ev == null -> "Measuring…"
            !hasLux -> "No light sensor: using the camera only"
            else -> "Point the camera at the subject; face the screen toward the light for lux"
        },
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lux?.let {
                    Text("%.0f lux · %s".format(it, LuxMeter.describe(it).label), color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    luxEv?.let { e -> Text("Incident EV100 %.1f".format(e), color = Color.White) }
                }
                camera?.let { c ->
                    Text(
                        "Scene EV100 %.1f  (phone: %sf/%.1f, %s, ISO %.0f)".format(
                            c.ev100,
                            if (c.apertureEstimated) "~" else "",
                            c.aperture,
                            LuxMeter.shutterLabel(c.exposureSec),
                            c.iso,
                        ),
                        color = Color.White,
                    )
                }
                ev?.let { e ->
                    Text(
                        "Use f/%s at ISO %.0f → %s".format(fmtAperture(aperture), iso, LuxMeter.shutterLabel(LuxMeter.shutterFor(e, aperture, iso))),
                        color = OverlayColors.Accent,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    APERTURES.forEach { a -> FilterChip(selected = aperture == a, onClick = { aperture = a }, label = { Text("f/" + fmtAperture(a)) }) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ISOS.forEach { i -> FilterChip(selected = iso == i, onClick = { iso = i }, label = { Text("ISO %.0f".format(i)) }) }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            CameraView(Modifier.fillMaxSize(), captureCallback = callback)
        }
    }
}

private fun fmtAperture(a: Double) = if (a == Math.floor(a)) "%.0f".format(a) else "%.1f".format(a)
