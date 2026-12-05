package com.realworldmagic.artoolbox.tools.measure

import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.sensors.rememberGravity
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.measure.GravityMath
import com.realworldmagic.core.measure.Length
import com.realworldmagic.core.measure.PlanarMeasurer
import com.realworldmagic.core.measure.ReferenceObject
import com.realworldmagic.core.measure.ReferenceShape
import com.realworldmagic.core.measure.TiltMeasurer
import com.realworldmagic.core.measure.UnitSystem
import com.realworldmagic.core.measure.Vec3
import com.realworldmagic.core.sensor.LowPassFilter

private enum class MeasureMode(val label: String) { CARD("Card"), TILT("Tilt") }

private val RECT_REFERENCES = listOf(
    ReferenceObject.CREDIT_CARD, ReferenceObject.A4_PAPER, ReferenceObject.US_LETTER, ReferenceObject.BUSINESS_CARD_US,
).filter { it.shape == ReferenceShape.RECTANGLE }

private fun Offset.toPoint() = Point2(x.toDouble(), y.toDouble())

@Composable
fun MeasureScreen(onBack: () -> Unit) {
    var mode by remember { mutableStateOf(MeasureMode.CARD) }
    var units by remember { mutableStateOf(UnitSystem.METRIC) }

    when (mode) {
        MeasureMode.CARD -> CardMeasure(onBack, mode, { mode = it }, units, { units = it })
        MeasureMode.TILT -> TiltMeasure(onBack, mode, { mode = it }, units, { units = it })
    }
}

@Composable
private fun ModeAndUnitChips(
    mode: MeasureMode,
    onMode: (MeasureMode) -> Unit,
    units: UnitSystem,
    onUnits: (UnitSystem) -> Unit,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MeasureMode.entries.forEach { m -> FilterChip(selected = mode == m, onClick = { onMode(m) }, label = { Text(m.label) }) }
        FilterChip(
            selected = units == UnitSystem.METRIC,
            onClick = { onUnits(if (units == UnitSystem.METRIC) UnitSystem.IMPERIAL else UnitSystem.METRIC) },
            label = { Text(if (units == UnitSystem.METRIC) "cm / m" else "in / ft") },
        )
    }
}

/**
 * Reference-card mode: freeze the frame, tap the 4 corners of a card lying on the same surface,
 * then tap pairs of points. Distances are perspective-correct via a homography.
 */
@Composable
private fun CardMeasure(
    onBack: () -> Unit,
    mode: MeasureMode,
    onMode: (MeasureMode) -> Unit,
    units: UnitSystem,
    onUnits: (UnitSystem) -> Unit,
) {
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var frozen by remember { mutableStateOf<ImageBitmap?>(null) }
    var reference by remember { mutableStateOf(ReferenceObject.CREDIT_CARD) }
    val corners = remember { mutableStateListOf<Offset>() }
    val points = remember { mutableStateListOf<Offset>() }
    val measurer = remember(corners.toList(), reference) {
        if (corners.size == 4) {
            PlanarMeasurer.forReference(PlanarMeasurer.orderCorners(corners.map { it.toPoint() }), reference)
        } else {
            null
        }
    }
    val textMeasurer = rememberTextMeasurer()

    fun reset() {
        corners.clear()
        points.clear()
    }

    val status = when {
        frozen == null -> "Lay a ${reference.displayName} flat beside the object, then Freeze"
        corners.size < 4 -> "Tap corner ${corners.size + 1} of 4 of the ${reference.displayName}"
        points.size < 2 -> "Tap two points on the same surface to measure"
        else -> {
            val last = points.size - points.size % 2
            measurer?.distance(points[last - 2].toPoint(), points[last - 1].toPoint())?.formatAuto(units) ?: ""
        }
    }

    ToolScaffold(
        title = "Measure",
        onBack = onBack,
        status = status,
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeAndUnitChips(mode, onMode, units, onUnits)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RECT_REFERENCES.forEach { ref ->
                        FilterChip(
                            selected = reference == ref,
                            onClick = { reference = ref },
                            label = { Text(ref.displayName.substringBefore(" (")) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (frozen == null) {
                        Button(onClick = {
                            frozen = previewView?.bitmap?.asImageBitmap()
                            reset()
                        }) { Text("Freeze") }
                    } else {
                        OutlinedButton(onClick = {
                            frozen = null
                            reset()
                        }) { Text("Retake", color = Color.White) }
                        OutlinedButton(onClick = {
                            when {
                                points.isNotEmpty() -> points.removeAt(points.lastIndex)
                                corners.isNotEmpty() -> corners.removeAt(corners.lastIndex)
                            }
                        }) { Text("Undo", color = Color.White) }
                        OutlinedButton(onClick = { points.clear() }) { Text("Clear", color = Color.White) }
                    }
                }
            }
        },
    ) {
        val still = frozen
        if (still == null) {
            CameraView(Modifier.fillMaxSize(), onPreviewView = { previewView = it })
        } else {
            // previewView.bitmap is exactly view-sized, so tap coordinates are image coordinates.
            Image(still, contentDescription = "Frozen frame", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures { tap -> if (corners.size < 4) corners.add(tap) else points.add(tap) }
                },
            ) {
                // Reference outline.
                if (corners.isNotEmpty()) {
                    val ordered = if (corners.size == 4) {
                        PlanarMeasurer.orderCorners(corners.map { it.toPoint() }).map { Offset(it.x.toFloat(), it.y.toFloat()) }
                    } else {
                        corners.toList()
                    }
                    val path = Path().apply {
                        moveTo(ordered[0].x, ordered[0].y)
                        ordered.drop(1).forEach { lineTo(it.x, it.y) }
                        if (ordered.size == 4) close()
                    }
                    drawPath(path, OverlayColors.Warn, style = Stroke(4f))
                    ordered.forEach { drawCircle(OverlayColors.Warn, 10f, it) }
                }
                // Measured segments: points are taken in pairs.
                points.forEachIndexed { i, p ->
                    drawCircle(OverlayColors.Accent, 10f, p)
                    if (i % 2 == 1) {
                        val a = points[i - 1]
                        drawLine(OverlayColors.Accent, a, p, strokeWidth = 5f)
                        val label = measurer?.distance(a.toPoint(), p.toPoint())?.formatAuto(units)
                        if (label != null) {
                            val mid = Offset((a.x + p.x) / 2, (a.y + p.y) / 2)
                            drawText(
                                textMeasurer, label, topLeft = mid + Offset(8f, -36f),
                                style = TextStyle(color = OverlayColors.Label, fontSize = 18.sp, background = OverlayColors.Scrim),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tilt mode: hold the phone at a known height, aim the crosshair at the object's base (distance),
 * then at its top (height). Works on every phone with an accelerometer; no ARCore needed.
 */
@Composable
private fun TiltMeasure(
    onBack: () -> Unit,
    mode: MeasureMode,
    onMode: (MeasureMode) -> Unit,
    units: UnitSystem,
    onUnits: (UnitSystem) -> Unit,
) {
    val sample by rememberGravity()
    val filter = remember { LowPassFilter.withAlpha(0.1) }
    val gravity = remember(sample) { sample?.let { filter.filter(Vec3.of(it.values)) } }
    var cameraHeightM by remember { mutableStateOf(1.4f) }
    var base by remember { mutableStateOf<Vec3?>(null) }
    var top by remember { mutableStateOf<Vec3?>(null) }

    val elevationDeg = gravity?.takeIf { it.length > 0.1 }?.let { Math.toDegrees(GravityMath.backCameraElevationRad(it)) }
    val result = base?.let { runCatching { TiltMeasurer.measure(Length(cameraHeightM.toDouble()), it, top) }.getOrNull() }
    val live = if (base == null && gravity != null && (elevationDeg ?: 0.0) < -1.0) {
        runCatching { TiltMeasurer.measure(Length(cameraHeightM.toDouble()), gravity) }.getOrNull()
    } else {
        null
    }

    fun fmt(l: Length?, err: Length?) = l?.let { v -> v.formatAuto(units) + (err?.let { " ± " + it.formatAuto(units) } ?: "") }

    val status = when {
        elevationDeg == null -> "Waiting for motion sensor…"
        base == null -> "Aim the cross at the object's base (where it meets the ground)" +
            (live?.let { " · ${it.distance.formatAuto(units)}" } ?: "")
        top == null -> "Distance ${fmt(result?.distance, result?.distanceError)} · now aim at the top"
        else -> "Height ${fmt(result?.height, result?.heightError)}"
    }

    ToolScaffold(
        title = "Measure",
        onBack = onBack,
        status = status,
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeAndUnitChips(mode, onMode, units, onUnits)
                Text(
                    "Phone height above ground: ${Length(cameraHeightM.toDouble()).formatAuto(units)}",
                    color = Color.White,
                )
                Slider(value = cameraHeightM, onValueChange = { cameraHeightM = it }, valueRange = 0.3f..2.2f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = gravity != null && (elevationDeg ?: 0.0) < -1.0,
                        onClick = {
                            base = gravity
                            top = null
                        },
                    ) { Text(if (base == null) "Mark base" else "Re-mark base") }
                    Button(enabled = base != null && gravity != null, onClick = { top = gravity }) { Text("Mark top") }
                    OutlinedButton(onClick = {
                        base = null
                        top = null
                    }) { Text("Reset", color = Color.White) }
                }
                result?.let { r ->
                    Text("Distance: ${fmt(r.distance, r.distanceError)}", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    r.height?.let { Text("Height: ${fmt(it, r.heightError)}", color = OverlayColors.Accent, style = MaterialTheme.typography.titleLarge) }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            CameraView(Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                val arm = 40f
                drawLine(Color.Black, c - Offset(arm, 0f), c + Offset(arm, 0f), strokeWidth = 6f)
                drawLine(Color.Black, c - Offset(0f, arm), c + Offset(0f, arm), strokeWidth = 6f)
                drawLine(OverlayColors.Accent, c - Offset(arm, 0f), c + Offset(arm, 0f), strokeWidth = 3f)
                drawLine(OverlayColors.Accent, c - Offset(0f, arm), c + Offset(0f, arm), strokeWidth = 3f)
            }
            elevationDeg?.let {
                Text(
                    "%+.1f°".format(it),
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center).padding(top = 110.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
