package com.realworldmagic.artoolbox.tools.protractor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.sensors.rememberGravity
import com.realworldmagic.artoolbox.tools.level.rememberDisplayRotation
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.geom.Angles
import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.measure.GravityMath
import com.realworldmagic.core.measure.Vec3
import com.realworldmagic.core.sensor.Compass
import com.realworldmagic.core.sensor.LowPassFilter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private enum class ProtractorMode(val label: String) { SCREEN("On screen"), TILT("Tilt") }

@Composable
fun ProtractorScreen(onBack: () -> Unit) {
    var mode by remember { mutableStateOf(ProtractorMode.SCREEN) }
    val chips: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProtractorMode.entries.forEach { m -> FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) }) }
        }
    }
    when (mode) {
        ProtractorMode.SCREEN -> ScreenProtractor(onBack, chips)
        ProtractorMode.TILT -> TiltProtractor(onBack, chips)
    }
}

/**
 * Three draggable handles: the vertex and one point on each arm. The angle is exact on screen and
 * matches the real angle only when the camera looks straight at the flat surface holding it.
 */
@Composable
private fun ScreenProtractor(onBack: () -> Unit, chips: @Composable () -> Unit) {
    val handles = remember { mutableStateListOf<Offset>() }
    var dragging by remember { mutableIntStateOf(-1) }
    var snap by remember { mutableStateOf(true) }
    var reflex by remember { mutableStateOf(false) }
    val measurer = rememberTextMeasurer()

    val angle = if (handles.size == 3) {
        Angles.atVertexDeg(handles[1].toPoint(), handles[0].toPoint(), handles[2].toPoint())
            ?.let { if (snap) Angles.snap(it) else it }
            ?.let { if (reflex) Angles.reflexDeg(it) else it }
    } else {
        null
    }

    ToolScaffold(
        title = "Protractor",
        onBack = onBack,
        status = angle?.let { "%.1f°".format(it) } ?: "Drag the handles onto the corner and both edges",
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chips()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = snap, onClick = { snap = !snap }, label = { Text("Snap 15°") })
                    FilterChip(selected = reflex, onClick = { reflex = !reflex }, label = { Text("Reflex") })
                }
                Text(
                    "Hold the phone square to the surface; tilt distorts angles.",
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    if (handles.isEmpty() && size.width > 0) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = size.width * 0.3f
                        handles += listOf(c, c + Offset(r, 0f), c + Offset(r * cos(-1.0).toFloat(), r * sin(-1.0).toFloat()))
                    }
                },
        ) {
            CameraView(Modifier.fillMaxSize())
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { p ->
                                dragging = handles.indices.minByOrNull { (handles[it] - p).getDistance() }
                                    ?.takeIf { (handles[it] - p).getDistance() < 120f } ?: -1
                            },
                            onDragEnd = { dragging = -1 },
                            onDragCancel = { dragging = -1 },
                        ) { change, delta ->
                            if (dragging >= 0) {
                                change.consume()
                                handles[dragging] = handles[dragging] + delta
                            }
                        }
                    },
            ) {
                if (handles.size < 3) return@Canvas
                val v = handles[0]
                for (arm in listOf(handles[1], handles[2])) {
                    // Extend arms across the screen so they are easy to line up with edges.
                    val dir = (arm - v).let { it / it.getDistance().coerceAtLeast(1f) }
                    val far = v + dir * (size.width + size.height)
                    drawLine(Color.Black, v, far, strokeWidth = 7f)
                    drawLine(OverlayColors.Accent, v, far, strokeWidth = 3f)
                }
                val a1 = atan2((handles[1] - v).y, (handles[1] - v).x)
                val a2 = atan2((handles[2] - v).y, (handles[2] - v).x)
                var sweep = a2 - a1
                while (sweep > Math.PI) sweep -= (2 * Math.PI).toFloat()
                while (sweep < -Math.PI) sweep += (2 * Math.PI).toFloat()
                if (reflex) sweep = if (sweep > 0) sweep - (2 * Math.PI).toFloat() else sweep + (2 * Math.PI).toFloat()
                val r = 90f
                drawArc(
                    OverlayColors.Warn, Math.toDegrees(a1.toDouble()).toFloat(), Math.toDegrees(sweep.toDouble()).toFloat(),
                    useCenter = false, topLeft = v - Offset(r, r), size = Size(2 * r, 2 * r), style = Stroke(5f),
                )
                handles.forEachIndexed { i, h ->
                    drawCircle(Color.Black, 26f, h)
                    drawCircle(if (i == 0) OverlayColors.Warn else OverlayColors.Accent, 22f, h, style = Stroke(6f))
                }
                angle?.let {
                    val mid = a1 + sweep / 2
                    val pos = v + Offset(cos(mid) * (r + 60f), sin(mid) * (r + 60f)) - Offset(40f, 20f)
                    drawText(
                        measurer, "%.1f°".format(it), topLeft = pos,
                        style = TextStyle(color = OverlayColors.Label, fontSize = 22.sp, background = OverlayColors.Scrim),
                    )
                }
            }
        }
    }
}

/** Angle of the phone's long edge against gravity; "Zero" turns it into a relative angle gauge. */
@Composable
private fun TiltProtractor(onBack: () -> Unit, chips: @Composable () -> Unit) {
    val sample by rememberGravity()
    val rotation = rememberDisplayRotation()
    val filter = remember { LowPassFilter.withAlpha(0.15) }
    val gravity = remember(sample) { sample?.let { filter.filter(Vec3.of(it.values)) } }
    var zero by remember { mutableStateOf<Double?>(null) }
    var hold by remember { mutableStateOf<Double?>(null) }

    // Roll: 0 when the screen's x axis is level. Flat on a table it is meaningless, so use pitch there.
    val g = gravity?.takeIf { it.length > 0.1 }
    val flat = g?.let { kotlin.math.abs(it.z) / it.length > 0.9 } ?: false
    val raw = g?.let {
        if (flat) Math.toDegrees(GravityMath.flatPitchRollRad(it, rotation).first)
        else Math.toDegrees(GravityMath.rollRad(it, rotation))
    }
    val shown = hold ?: raw?.let { r -> zero?.let { Compass.deltaDeg(it, r) } ?: r }

    ToolScaffold(
        title = "Protractor",
        onBack = onBack,
        status = when {
            raw == null -> "Waiting for motion sensor…"
            flat -> "Lying flat: showing front-to-back slope"
            else -> "Lay the phone's edge against the surface"
        },
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chips()
                Text(
                    shown?.let { "%+.1f°".format(it) } ?: "--",
                    color = if (hold != null) OverlayColors.Warn else Color.White,
                    style = MaterialTheme.typography.displayMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = raw != null, onClick = { zero = if (zero == null) raw else null; hold = null }) {
                        Text(if (zero == null) "Zero here" else "Absolute", color = Color.White)
                    }
                    OutlinedButton(enabled = shown != null, onClick = { hold = if (hold == null) shown else null }) {
                        Text(if (hold == null) "Hold" else "Release", color = Color.White)
                    }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            CameraView(Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val deg = raw ?: return@Canvas
                val r = size.width * 0.42f
                val t = Math.toRadians(-deg).toFloat()
                // Horizon line that stays level in the world while the phone rolls.
                drawLine(Color.Black, c - Offset(cos(t), sin(t)) * r, c + Offset(cos(t), sin(t)) * r, strokeWidth = 8f)
                drawLine(OverlayColors.Accent, c - Offset(cos(t), sin(t)) * r, c + Offset(cos(t), sin(t)) * r, strokeWidth = 4f)
                drawLine(Color.White.copy(alpha = 0.6f), c - Offset(r, 0f), c + Offset(r, 0f), strokeWidth = 2f)
            }
        }
    }
}

private fun Offset.toPoint() = Point2(x.toDouble(), y.toDouble())
