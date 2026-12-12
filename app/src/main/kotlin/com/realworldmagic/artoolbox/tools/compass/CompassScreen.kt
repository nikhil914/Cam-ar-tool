package com.realworldmagic.artoolbox.tools.compass

import android.Manifest
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.sensors.coarseLocation
import com.realworldmagic.artoolbox.sensors.hasCoarseLocation
import com.realworldmagic.artoolbox.sensors.hasSensor
import com.realworldmagic.artoolbox.sensors.rememberGravity
import com.realworldmagic.artoolbox.sensors.rememberSensor
import com.realworldmagic.artoolbox.tools.level.rememberDisplayRotation
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.astro.SkyProjector
import com.realworldmagic.core.astro.SunPosition
import com.realworldmagic.core.measure.GravityMath
import com.realworldmagic.core.measure.Vec3
import com.realworldmagic.core.sensor.AngleFilter
import com.realworldmagic.core.sensor.Compass
import com.realworldmagic.core.sensor.LowPassFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.atan

/** Upright (portrait) field of view of the back camera in degrees; a typical phone value until the camera reports. */
data class Fov(val h: Double = 50.0, val v: Double = 64.0)

@OptIn(ExperimentalCamera2Interop::class)
private fun cameraFov(camera: androidx.camera.core.Camera): Fov? = runCatching {
    val info = Camera2CameraInfo.from(camera.cameraInfo)
    val f = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: return null
    val s = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
    // Sensor is landscape; preview is 4:3, so crop the long side to 4:3 before converting.
    val long = minOf(s.width.toDouble(), s.height * 4.0 / 3.0)
    val short = long * 3.0 / 4.0
    Fov(h = Math.toDegrees(2 * atan(short / (2 * f))), v = Math.toDegrees(2 * atan(long / (2 * f))))
}.getOrNull()

@Composable
fun CompassScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val gravitySample by rememberGravity()
    val magSample by rememberSensor(Sensor.TYPE_MAGNETIC_FIELD)
    val rotation = rememberDisplayRotation()
    val gFilter = remember { LowPassFilter.withAlpha(0.15) }
    val mFilter = remember { LowPassFilter.withAlpha(0.15) }
    val headingFilter = remember { AngleFilter(0.15) }
    val gravity = remember(gravitySample) { gravitySample?.let { gFilter.filter(Vec3.of(it.values)) } }
    val magnetic = remember(magSample) { magSample?.let { mFilter.filter(Vec3.of(it.values)) } }

    var fov by remember { mutableStateOf(Fov()) }
    var showSun by remember { mutableStateOf(false) }
    var location by remember { mutableStateOf<android.location.Location?>(null) }
    var locationAsked by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { locationAsked = true }

    LaunchedEffect(showSun, locationAsked) {
        if (showSun && location == null) {
            if (context.hasCoarseLocation()) location = context.coarseLocation()
            else if (!locationAsked) permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }

    val declination = location?.let { GeomagneticField(it.latitude.toFloat(), it.longitude.toFloat(), it.altitude.toFloat(), System.currentTimeMillis()).declination.toDouble() } ?: 0.0
    val rawHeading = if (gravity != null && magnetic != null) Compass.headingDeg(gravity, magnetic, Compass.Axis.BACK_CAMERA, declination) else null
    val heading = remember(rawHeading) { rawHeading?.let { headingFilter.filter(it) } }
    val elevationDeg = gravity?.takeIf { it.length > 0.1 }?.let { Math.toDegrees(GravityMath.backCameraElevationRad(it)) }
    val rollDeg = gravity?.takeIf { it.length > 0.1 }?.let { Math.toDegrees(GravityMath.rollRad(it, rotation)) }
    val lowAccuracy = (magSample?.accuracy ?: SensorManager.SENSOR_STATUS_ACCURACY_HIGH) <= SensorManager.SENSOR_STATUS_ACCURACY_LOW

    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    val sunInfo = location?.takeIf { showSun }?.let { loc ->
        val start = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        Triple(
            SunPosition.path(start, loc.latitude, loc.longitude, stepMinutes = 15),
            SunPosition.at(now, loc.latitude, loc.longitude),
            SunPosition.day(now, loc.latitude, loc.longitude),
        )
    }
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)

    val hasCompass = remember { context.hasSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    val status = when {
        !hasCompass -> "This phone has no compass sensor"
        heading == null -> "Waiting for compass…"
        lowAccuracy -> "Compass needs calibration: wave the phone in a figure 8"
        showSun && location == null -> if (locationAsked && !context.hasCoarseLocation()) "Sun path needs location permission" else "Finding your location…"
        sunInfo != null -> {
            val (_, sun, day) = sunInfo
            val rise = day.sunriseMs?.let { timeFmt.format(Instant.ofEpochMilli(it)) } ?: if (day.polarDay) "up all day" else "--"
            val set = day.sunsetMs?.let { timeFmt.format(Instant.ofEpochMilli(it)) } ?: if (day.polarNight) "down all day" else "--"
            "Sun %.0f° %s, %.0f° up · rise %s · set %s".format(sun.azimuthDeg, Compass.cardinal(sun.azimuthDeg), sun.elevationDeg, rise, set)
        }
        else -> if (location == null) "Magnetic north" else "True north"
    }

    ToolScaffold(
        title = "Compass",
        onBack = onBack,
        status = status,
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    heading?.let { "%03.0f° %s".format(it, Compass.cardinal(it)) } ?: "--",
                    color = Color.White,
                    style = MaterialTheme.typography.displaySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = showSun, onClick = { showSun = !showSun }, label = { Text("Sun path") })
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            CameraView(Modifier.fillMaxSize(), onCamera = { cam -> cameraFov(cam)?.let { fov = it } })
            SkyOverlay(heading, elevationDeg, rollDeg, fov, sunInfo?.first, sunInfo?.second, timeFmt, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun SkyOverlay(
    heading: Double?,
    elevationDeg: Double?,
    rollDeg: Double?,
    fov: Fov,
    path: List<Pair<Long, SunPosition.Horizontal>>?,
    sun: SunPosition.Horizontal?,
    timeFmt: DateTimeFormatter,
    modifier: Modifier,
) {
    val measurer = rememberTextMeasurer()
    val label = TextStyle(color = OverlayColors.Label, fontSize = 14.sp, background = OverlayColors.Scrim)
    Canvas(modifier) {
        val h = heading ?: return@Canvas
        val e = elevationDeg ?: return@Canvas
        if (size.width <= 0f) return@Canvas
        val (hf, vf) = SkyProjector.croppedFov(fov.h, fov.v, size.width.toDouble(), size.height.toDouble())
        val sky = SkyProjector(h, e, rollDeg ?: 0.0, hf, vf, size.width.toDouble(), size.height.toDouble())
        fun at(az: Double, el: Double) = sky.project(az, el)?.let { Offset(it.x.toFloat(), it.y.toFloat()) }

        // Horizon with ticks every 15 degrees and cardinal labels.
        var prev: Offset? = null
        for (i in -90..90 step 3) {
            val p = at(h + i, 0.0)
            if (p != null && prev != null) drawLine(OverlayColors.Accent, prev, p, strokeWidth = 3f)
            prev = p
        }
        val firstTick = (Math.floor((h - 90) / 15) * 15).toInt()
        for (az in firstTick..(h + 90).toInt() step 15) {
            val p = at(az.toDouble(), 0.0) ?: continue
            if (!sky.isInView(com.realworldmagic.core.geom.Point2(p.x.toDouble(), p.y.toDouble()), 50.0)) continue
            val major = Compass.normalizeDeg(az.toDouble()).toInt() % 90 == 0
            drawLine(OverlayColors.Accent, p - Offset(0f, if (major) 30f else 14f), p + Offset(0f, if (major) 30f else 14f), strokeWidth = 3f)
            val text = if (major) Compass.cardinal(az.toDouble()) else "${Compass.normalizeDeg(az.toDouble()).toInt()}"
            drawText(measurer, text, topLeft = p + Offset(-14f, 34f), style = label)
        }

        if (path != null) {
            var last: Offset? = null
            for ((t, pos) in path) {
                val p = at(pos.azimuthDeg, pos.elevationDeg)
                if (p != null && last != null && (p - last).getDistance() < size.width) {
                    drawLine(OverlayColors.Warn, last, p, strokeWidth = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                }
                last = p
                if (p != null && Instant.ofEpochMilli(t).atZone(timeFmt.zone).minute == 0) {
                    drawCircle(OverlayColors.Warn, 6f, p)
                    drawText(measurer, timeFmt.format(Instant.ofEpochMilli(t)), topLeft = p + Offset(8f, -24f), style = label)
                }
            }
        }
        sun?.let { s ->
            at(s.azimuthDeg, s.elevationDeg)?.let { p ->
                drawCircle(Color.Black, 30f, p)
                drawCircle(Color(0xFFFFD54F), 26f, p)
            }
        }
    }
}
