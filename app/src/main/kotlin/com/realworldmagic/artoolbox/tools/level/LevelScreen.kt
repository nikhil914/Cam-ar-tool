package com.realworldmagic.artoolbox.tools.level

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.sensors.rememberGravity
import com.realworldmagic.artoolbox.sensors.rememberSurfaceRotation
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.measure.DisplayRotation
import com.realworldmagic.core.measure.GravityMath
import com.realworldmagic.core.measure.Vec3
import com.realworldmagic.core.sensor.Level
import com.realworldmagic.core.sensor.LevelMode
import com.realworldmagic.core.sensor.LowPassFilter
import kotlin.math.min

/** Current display rotation as the core enum (Surface.ROTATION_* * 90 degrees). */
@Composable
fun rememberDisplayRotation(): DisplayRotation = DisplayRotation.fromDegrees(rememberSurfaceRotation() * 90)

@Composable
fun LevelScreen(onBack: () -> Unit) {
    val gravitySample by rememberGravity()
    val rotation = rememberDisplayRotation()
    val level = remember { Level(toleranceDeg = 0.5) }
    val filter = remember { LowPassFilter.withAlpha(0.15) }
    var calibrated by remember { mutableStateOf(false) }

    // Filter once per new sensor sample, not on every recomposition.
    val gravity = remember(gravitySample) { gravitySample?.let { filter.filter(Vec3.of(it.values)) } }
    val reading = gravity?.takeIf { it.length > 0.1 }?.let { level.read(it, rotation) }
    val horizonRollDeg = gravity?.takeIf { it.length > 0.1 }?.let { Math.toDegrees(GravityMath.rollRad(it, rotation)) }

    val status = when {
        reading == null -> "Waiting for motion sensor…"
        reading.isLevel -> "Level ✓"
        reading.mode == LevelMode.FLAT -> "Tilt %.1f°  (x %.1f°, y %.1f°)".format(reading.totalTiltDeg, reading.xTiltDeg, reading.yTiltDeg)
        else -> "Off by %.1f°".format(reading.totalTiltDeg)
    }

    ToolScaffold(
        title = "Level",
        onBack = onBack,
        status = status,
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    reading?.let { "%.1f°".format(it.totalTiltDeg) } ?: "--",
                    color = if (reading?.isLevel == true) OverlayColors.Accent else Color.White,
                    style = MaterialTheme.typography.displaySmall,
                )
                OutlinedButton(enabled = calibrated || gravity != null, onClick = {
                    if (calibrated) {
                        level.clearCalibration()
                        calibrated = false
                    } else if (gravity != null) {
                        level.calibrate(gravity, rotation)
                        calibrated = true
                    }
                }) { Text(if (calibrated) "Reset calibration" else "Calibrate here", color = Color.White) }
            }
        },
    ) {
        CameraView(Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            val r = reading ?: return@Canvas
            val ok = r.isLevel
            val color = if (ok) OverlayColors.Accent else OverlayColors.Warn
            // Horizon line, counter-rotated so it stays parallel to the real horizon.
            horizonRollDeg?.let { roll ->
                rotate(degrees = (-roll).toFloat(), pivot = c) {
                    drawLine(color, Offset(-size.width, c.y), Offset(size.width * 2, c.y), strokeWidth = 4f)
                }
            }
            val ring = min(size.width, size.height) * 0.3f
            drawCircle(Color.White.copy(alpha = 0.7f), radius = ring, center = c, style = Stroke(3f))
            drawCircle(Color.White.copy(alpha = 0.7f), radius = ring * 0.12f, center = c, style = Stroke(2f))
            if (r.mode == LevelMode.FLAT) {
                // Bubble moves toward the raised side, like a real bubble level.
                val bubble = c + Offset((-r.bubbleX * ring).toFloat(), (r.bubbleY * ring).toFloat())
                drawCircle(color.copy(alpha = 0.85f), radius = ring * 0.1f, center = bubble)
            }
        }
    }
}
