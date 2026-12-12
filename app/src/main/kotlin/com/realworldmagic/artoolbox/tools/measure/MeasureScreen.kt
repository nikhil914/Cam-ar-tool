package com.realworldmagic.artoolbox.tools.measure

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.camera.ThrottledAnalyzer
import com.realworldmagic.artoolbox.camera.toLumaFrame
import com.realworldmagic.artoolbox.history.HistoryStore
import com.realworldmagic.artoolbox.sensors.rememberGravity
import com.realworldmagic.artoolbox.tools.ar.ArMeasureScreen
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.history.MeasurementRecord
import com.realworldmagic.core.filter.RobustStats
import com.realworldmagic.core.measure.GravityMath
import com.realworldmagic.core.measure.Length
import com.realworldmagic.core.measure.PlanarMeasurer
import com.realworldmagic.core.measure.ReferenceObject
import com.realworldmagic.core.measure.ReferenceShape
import com.realworldmagic.core.measure.TiltMeasurer
import com.realworldmagic.core.measure.UnitSystem
import com.realworldmagic.core.measure.Vec3
import com.realworldmagic.core.overlay.ImageToViewTransform
import com.realworldmagic.core.sensor.LowPassFilter
import com.realworldmagic.core.shape.GrayImage
import com.realworldmagic.core.shape.ReferenceCardDetector
import com.realworldmagic.core.shape.ReferenceLock
import com.realworldmagic.core.shape.ShapeDetector

private enum class MeasureMode(val label: String) { AR("AR"), CARD("Card"), TILT("Tilt") }

private val RECT_REFERENCES = listOf(
    ReferenceObject.CREDIT_CARD, ReferenceObject.A4_PAPER, ReferenceObject.US_LETTER, ReferenceObject.BUSINESS_CARD_US,
).filter { it.shape == ReferenceShape.RECTANGLE }

private fun Offset.toPoint() = Point2(x.toDouble(), y.toDouble())
private fun Point2.toOffset() = Offset(x.toFloat(), y.toFloat())

@Composable
fun MeasureScreen(onBack: () -> Unit) {
    var mode by remember { mutableStateOf(MeasureMode.CARD) }
    var units by remember { mutableStateOf(UnitSystem.METRIC) }
    val chips: @Composable () -> Unit = { ModeAndUnitChips(mode, { mode = it }, units, { units = it }) }

    when (mode) {
        MeasureMode.AR -> ArMeasureScreen(onBack, units, onFallback = { mode = MeasureMode.CARD }, chips = chips)
        MeasureMode.CARD -> CardMeasure(onBack, units, chips)
        MeasureMode.TILT -> TiltMeasure(onBack, units, chips)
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

/** Card detection result in analysis-image coordinates. */
private data class CardDetection(val imageWidth: Int, val imageHeight: Int, val corners: List<Point2>, val locked: Boolean)

/**
 * Reference-card mode. Live: the shape detector looks for a rectangle with the reference's aspect and
 * locks onto it after a few steady frames. Freeze then pre-fills the corners (or the user taps them),
 * and taps in pairs give perspective-correct distances via a homography.
 */
@Composable
private fun CardMeasure(onBack: () -> Unit, units: UnitSystem, chips: @Composable () -> Unit) {
    val context = LocalContext.current
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var frozen by remember { mutableStateOf<ImageBitmap?>(null) }
    var reference by remember { mutableStateOf(ReferenceObject.CREDIT_CARD) }
    var detection by remember { mutableStateOf<CardDetection?>(null) }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    val corners = remember { mutableStateListOf<Offset>() }
    val points = remember { mutableStateListOf<Offset>() }
    // Taps that are nearly in a line (or on the same spot) give no usable homography; ask for new corners instead of crashing.
    val measurer = remember(corners.toList(), reference) {
        if (corners.size == 4) {
            runCatching {
                PlanarMeasurer.forReference(PlanarMeasurer.orderCorners(corners.map { it.toPoint() }), reference)
            }.getOrNull()
        } else {
            null
        }
    }
    val measurerState = rememberUpdatedState(measurer)
    val textMeasurer = rememberTextMeasurer()

    val analyzer = remember(reference) {
        val shapes = ShapeDetector()
        val cards = ReferenceCardDetector(targetAspect = reference.aspectRatio)
        val lock = ReferenceLock()
        ThrottledAnalyzer.thermalAware(baseFps = 10) { proxy ->
            val luma = try {
                proxy.toLumaFrame(step = 2)
            } finally {
                proxy.close()
            }
            val img = GrayImage(luma.width, luma.height, luma.data).rotate(luma.rotationDegrees)
            val candidate = cards.find(shapes.detect(img), img.width, img.height)
            val locked = lock.update(candidate)
            detection = candidate?.let { CardDetection(img.width, img.height, it.corners, locked != null) }
        }
    }

    fun reset() {
        corners.clear()
        points.clear()
    }

    fun segments(): List<Pair<Offset, Offset>> = (1 until points.size step 2).map { points[it - 1] to points[it] }

    fun distance(a: Offset, b: Offset): Length? = measurer?.let { m -> runCatching { m.distance(a.toPoint(), b.toPoint()) }.getOrNull() }

    fun label(a: Offset, b: Offset) = distance(a, b)?.formatAuto(units)

    val status = savedMessage ?: when {
        frozen == null && detection?.locked == true -> "${reference.displayName} found: tap Freeze"
        frozen == null -> "Lay a ${reference.displayName} flat beside the object"
        corners.size < 4 -> "Tap corner ${corners.size + 1} of 4 of the ${reference.displayName}"
        measurer == null -> "Those corners don't form a card shape: tap Undo and place them again"
        points.size < 2 -> "Tap two points on the same surface to measure"
        else -> segments().lastOrNull()?.let { (a, b) -> label(a, b) } ?: ""
    }

    ToolScaffold(
        title = "Measure",
        onBack = onBack,
        status = status,
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chips()
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RECT_REFERENCES.forEach { ref ->
                        FilterChip(selected = reference == ref, onClick = { reference = ref }, label = { Text(ref.displayName.substringBefore(" (")) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (frozen == null) {
                        Button(onClick = {
                            val bitmap = previewView?.bitmap
                            if (bitmap == null) {
                                savedMessage = "Camera is still starting, try again"
                                return@Button
                            }
                            frozen = bitmap.asImageBitmap()
                            reset()
                            // Pre-fill corners from a locked detection, mapped into view (= bitmap) pixels.
                            val d = detection
                            if (d != null && d.locked && viewSize.width > 0) {
                                val t = ImageToViewTransform(d.imageWidth, d.imageHeight, viewSize.width, viewSize.height)
                                d.corners.forEach { corners.add(t.toView(it).toOffset()) }
                            }
                        }) { Text("Freeze") }
                    } else {
                        OutlinedButton(onClick = { frozen = null; reset() }) { Text("Retake", color = Color.White) }
                        OutlinedButton(onClick = {
                            when {
                                points.isNotEmpty() -> points.removeAt(points.lastIndex)
                                corners.isNotEmpty() -> corners.removeAt(corners.lastIndex)
                            }
                        }) { Text("Undo", color = Color.White) }
                        OutlinedButton(onClick = { points.clear() }) { Text("Clear", color = Color.White) }
                        OutlinedButton(enabled = measurer != null && points.size >= 2, onClick = {
                            val still = frozen ?: return@OutlinedButton
                            val segs = segments()
                            val entries = segs.mapIndexedNotNull { i, (a, b) ->
                                distance(a, b)?.let { len -> MeasurementRecord.Entry("Segment ${i + 1}", len.formatAuto(units), len.meters) }
                            }
                            val snapshot = renderSnapshot(still, corners.toList(), segs, ::label)
                            HistoryStore.get(context).add(
                                MeasurementRecord(
                                    HistoryStore.newId(), System.currentTimeMillis(), "card",
                                    "Measured with ${reference.displayName.substringBefore(" (")}", entries,
                                ),
                                snapshot,
                            )
                            savedMessage = "Saved to history"
                        }) { Text("Save", color = Color.White) }
                    }
                }
            }
        },
    ) {
        val still = frozen
        Box(Modifier.fillMaxSize().onSizeChanged { viewSize = it }) {
            if (still == null) {
                CameraView(Modifier.fillMaxSize(), analyzer = analyzer, onPreviewView = { previewView = it })
                DetectionOverlay(detection)
            } else {
                // previewView.bitmap is view-sized, so tap coordinates are bitmap coordinates.
                Image(still, contentDescription = "Frozen frame", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures { tap ->
                            when {
                                corners.size < 4 -> corners.add(tap)
                                // Points only make sense once the corners give a valid reference.
                                measurerState.value != null -> points.add(tap)
                            }
                        }
                    },
                ) {
                    if (corners.isNotEmpty()) {
                        val ordered = if (corners.size == 4) {
                            PlanarMeasurer.orderCorners(corners.map { it.toPoint() }).map { it.toOffset() }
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
                    points.forEach { drawCircle(OverlayColors.Accent, 10f, it) }
                    segments().forEach { (a, b) ->
                        drawLine(OverlayColors.Accent, a, b, strokeWidth = 5f)
                        label(a, b)?.let {
                            drawText(
                                textMeasurer, it, topLeft = Offset((a.x + b.x) / 2 + 8f, (a.y + b.y) / 2 - 36f),
                                style = TextStyle(color = OverlayColors.Label, fontSize = 18.sp, background = OverlayColors.Scrim),
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(savedMessage) {
        if (savedMessage != null) {
            kotlinx.coroutines.delay(2000)
            savedMessage = null
        }
    }
}

@Composable
private fun DetectionOverlay(d: CardDetection?) {
    Canvas(Modifier.fillMaxSize()) {
        val det = d ?: return@Canvas
        if (size.width <= 0f) return@Canvas
        val t = ImageToViewTransform(det.imageWidth, det.imageHeight, size.width.toInt(), size.height.toInt())
        val pts = det.corners.map { t.toView(it).toOffset() }
        val path = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            pts.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
        val color = if (det.locked) OverlayColors.Accent else OverlayColors.Warn
        drawPath(path, color.copy(alpha = 0.2f))
        drawPath(path, color, style = Stroke(if (det.locked) 6f else 3f))
    }
}

/** Burns the reference outline, segments and labels into a copy of the frozen frame for history/sharing. */
private fun renderSnapshot(
    still: ImageBitmap,
    corners: List<Offset>,
    segments: List<Pair<Offset, Offset>>,
    label: (Offset, Offset) -> String?,
): Bitmap {
    val bmp = still.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
    val canvas = android.graphics.Canvas(bmp)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f }
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 42f; setShadowLayer(6f, 0f, 0f, android.graphics.Color.BLACK) }
    if (corners.size == 4) {
        stroke.color = OverlayColors.Warn.toArgb()
        val o = PlanarMeasurer.orderCorners(corners.map { it.toPoint() })
        for (i in 0 until 4) {
            val a = o[i]
            val b = o[(i + 1) % 4]
            canvas.drawLine(a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat(), stroke)
        }
    }
    stroke.color = OverlayColors.Accent.toArgb()
    for ((a, b) in segments) {
        canvas.drawLine(a.x, a.y, b.x, b.y, stroke)
        label(a, b)?.let { canvas.drawText(it, (a.x + b.x) / 2 + 10f, (a.y + b.y) / 2 - 14f, text) }
    }
    return bmp
}

/**
 * Tilt mode: hold the phone at a known height, aim the crosshair at the object's base (distance),
 * then at its top (height). Works on every phone with an accelerometer; no ARCore needed.
 */
@Composable
private fun TiltMeasure(onBack: () -> Unit, units: UnitSystem, chips: @Composable () -> Unit) {
    val context = LocalContext.current
    val sample by rememberGravity()
    val filter = remember { LowPassFilter.withAlpha(0.1) }
    val gravity = remember(sample) { sample?.let { filter.filter(Vec3.of(it.values)) } }
    var cameraHeightM by remember { mutableStateOf(1.4f) }
    var base by remember { mutableStateOf<Vec3?>(null) }
    var top by remember { mutableStateOf<Vec3?>(null) }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    // Hold-steady averaging: collect ~1 s of gravity samples, drop shaky outliers, average the rest.
    var sampling by remember { mutableStateOf<TiltTarget?>(null) }
    val samples = remember { mutableListOf<Vec3>() }
    var samplingStartNs by remember { mutableStateOf(0L) }
    var steadinessDeg by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(sample) {
        val target = sampling ?: return@LaunchedEffect
        val g = gravity ?: return@LaunchedEffect
        val ts = sample?.timestampNs ?: return@LaunchedEffect
        if (samples.isEmpty()) samplingStartNs = ts
        samples += g
        if (ts - samplingStartNs >= 1_000_000_000L && samples.size >= 5) {
            val avg = averageGravity(samples)
            steadinessDeg = avg.second
            when (target) {
                TiltTarget.BASE -> { base = avg.first; top = null }
                TiltTarget.TOP -> top = avg.first
            }
            samples.clear()
            sampling = null
        }
    }
    fun startSampling(t: TiltTarget) {
        samples.clear()
        sampling = t
    }

    val elevationDeg = gravity?.takeIf { it.length > 0.1 }?.let { Math.toDegrees(GravityMath.backCameraElevationRad(it)) }
    val result = base?.let { runCatching { TiltMeasurer.measure(Length(cameraHeightM.toDouble()), it, top) }.getOrNull() }
    val live = if (base == null && gravity != null && (elevationDeg ?: 0.0) < -1.0) {
        runCatching { TiltMeasurer.measure(Length(cameraHeightM.toDouble()), gravity) }.getOrNull()
    } else {
        null
    }

    fun fmt(l: Length?, err: Length?) = l?.let { v -> v.formatAuto(units) + (err?.let { " ± " + it.formatAuto(units) } ?: "") }

    val status = savedMessage ?: when {
        elevationDeg == null -> "Waiting for motion sensor…"
        base == null -> "Aim the cross at the object's base (where it meets the ground)" +
            (live?.let { " · ${it.distance.formatAuto(units)}" } ?: "")
        sampling != null -> "Hold steady…"
        top == null -> "Distance ${fmt(result?.distance, result?.distanceError)} · now aim at the top"
        else -> "Height ${fmt(result?.height, result?.heightError)}"
    }

    ToolScaffold(
        title = "Measure",
        onBack = onBack,
        status = status,
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chips()
                Text("Phone height above ground: ${Length(cameraHeightM.toDouble()).formatAuto(units)}", color = Color.White)
                Slider(value = cameraHeightM, onValueChange = { cameraHeightM = it }, valueRange = 0.3f..2.2f)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(enabled = gravity != null && sampling == null && (elevationDeg ?: 0.0) < -1.0, onClick = { startSampling(TiltTarget.BASE) }) {
                        Text(if (base == null) "Mark base" else "Re-mark base")
                    }
                    Button(enabled = base != null && gravity != null && sampling == null, onClick = { startSampling(TiltTarget.TOP) }) { Text("Mark top") }
                    OutlinedButton(onClick = { base = null; top = null }) { Text("Reset", color = Color.White) }
                    OutlinedButton(enabled = result != null, onClick = {
                        val r = result ?: return@OutlinedButton
                        val entries = listOfNotNull(
                            MeasurementRecord.Entry("Distance", fmt(r.distance, r.distanceError)!!, r.distance.meters),
                            r.height?.let { MeasurementRecord.Entry("Height", fmt(it, r.heightError)!!, it.meters) },
                            MeasurementRecord.Entry("Phone height", Length(cameraHeightM.toDouble()).formatAuto(units), cameraHeightM.toDouble()),
                        )
                        HistoryStore.get(context).add(
                            MeasurementRecord(HistoryStore.newId(), System.currentTimeMillis(), "tilt", "Tilt measurement", entries),
                        )
                        savedMessage = "Saved to history"
                    }) { Text("Save", color = Color.White) }
                }
                steadinessDeg?.let {
                    Text("Aim wobble ±%.2f°".format(it), color = if (it > 0.5) OverlayColors.Warn else Color.White, style = MaterialTheme.typography.bodySmall)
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
    LaunchedEffect(savedMessage) {
        if (savedMessage != null) {
            kotlinx.coroutines.delay(2000)
            savedMessage = null
        }
    }
}

private enum class TiltTarget { BASE, TOP }

/**
 * Robust average of gravity samples: rejects samples whose camera elevation is more than 3 robust sigmas
 * from the median, then averages the rest. Returns the averaged vector and the elevation sigma in degrees.
 */
private fun averageGravity(samples: List<Vec3>): Pair<Vec3, Double> {
    val elev = samples.map { Math.toDegrees(GravityMath.backCameraElevationRad(it)) }
    val med = RobustStats.median(elev)!!
    val sigma = maxOf(RobustStats.madSigma(elev)!!, 0.05)
    val kept = samples.filterIndexed { i, _ -> kotlin.math.abs(elev[i] - med) <= 3 * sigma }.ifEmpty { samples }
    var sum = Vec3(0.0, 0.0, 0.0)
    for (v in kept) sum += v
    val mean = sum / kept.size.toDouble()
    val keptElev = kept.map { Math.toDegrees(GravityMath.backCameraElevationRad(it)) }
    return mean to (RobustStats.robustMean(keptElev)?.sigma ?: 0.0)
}

