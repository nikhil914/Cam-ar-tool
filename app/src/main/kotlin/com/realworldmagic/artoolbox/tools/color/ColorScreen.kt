package com.realworldmagic.artoolbox.tools.color

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.hardware.camera2.CaptureRequest
import android.view.View
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.ImageAnalysis
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.realworldmagic.artoolbox.R
import com.realworldmagic.artoolbox.camera.AnalysisConfig
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.camera.ThrottledAnalyzer
import com.realworldmagic.artoolbox.camera.toArgbFrame
import com.realworldmagic.artoolbox.history.HistoryStore
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.core.color.Argb
import com.realworldmagic.core.color.BasicColorClassifier
import com.realworldmagic.core.color.ColorBlindness
import com.realworldmagic.core.color.ColorFilters
import com.realworldmagic.core.color.ColorNamer
import com.realworldmagic.core.color.ColorSampler
import com.realworldmagic.core.color.ColorSpaces
import com.realworldmagic.core.color.ColorVisionDeficiency
import com.realworldmagic.core.color.DominantColors
import com.realworldmagic.core.color.WhiteBalance
import com.realworldmagic.core.color.WhiteBalanceGains
import com.realworldmagic.core.history.MeasurementRecord
import kotlin.math.min
import kotlin.math.roundToInt

/** Everything the UI shows for one analysed frame. */
data class ColorReading(
    val color: Int,
    val name: String,
    val family: String,
    val hex: String,
    val rgb: String,
    val hsv: String,
    val lab: String,
    val stability: Double,
    val palette: List<Pair<Int, Double>>,
    /** Raw (uncorrected) sample, used for white calibration. */
    val raw: Int,
)

/** How the live preview is filtered for color-vision deficiencies. */
private enum class CvdPreview(val label: String) { OFF("Off"), SIMULATE("Simulate"), ASSIST("Assist") }

/** State shared with the analysis thread. */
private class ColorAnalyzerState {
    @Volatile var gains: WhiteBalanceGains = WhiteBalanceGains.IDENTITY
    @Volatile var frozen = false
    @Volatile var namer: ColorNamer = ColorNamer.DEFAULT
    var frameCount = 0
    var palette: List<Pair<Int, Double>> = emptyList()
}

/** Locks auto-exposure and auto-white-balance so readings stop drifting while comparing colors. */
@OptIn(ExperimentalCamera2Interop::class)
private fun setAeAwbLock(camera: Camera, lock: Boolean) {
    Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(
        CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, lock)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, lock)
            .build(),
    )
}

/**
 * Applies a 4x5 color matrix to everything the PreviewView draws, via a hardware layer paint.
 * Works with PreviewView's COMPATIBLE (TextureView) mode, which CameraView uses.
 */
private fun PreviewView.applyColorMatrix(matrix: FloatArray?) {
    if (matrix == null) {
        setLayerType(View.LAYER_TYPE_NONE, null)
    } else {
        setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(matrix)) })
    }
}

@Composable
fun ColorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var reading by remember { mutableStateOf<ColorReading?>(null) }
    var frozen by remember { mutableStateOf(false) }
    var calibrated by remember { mutableStateOf(false) }
    var aeLocked by remember { mutableStateOf(false) }
    var xkcd by remember { mutableStateOf(false) }
    var cvd by remember { mutableStateOf(ColorVisionDeficiency.DEUTERANOPIA) }
    var cvdPreview by remember { mutableStateOf(CvdPreview.OFF) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    val state = remember { ColorAnalyzerState() }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(xkcd) { state.namer = if (xkcd) ColorNamer.XKCD else ColorNamer.DEFAULT }
    LaunchedEffect(aeLocked, camera) { camera?.let { setAeAwbLock(it, aeLocked) } }
    LaunchedEffect(cvd, cvdPreview, previewView) {
        previewView?.applyColorMatrix(
            when (cvdPreview) {
                CvdPreview.OFF -> null
                CvdPreview.SIMULATE -> ColorFilters.simulation(cvd)
                CvdPreview.ASSIST -> ColorFilters.correction(cvd)
            },
        )
    }

    val analyzer = remember {
        ThrottledAnalyzer.thermalAware(baseFps = 10) { proxy ->
            val frame = try {
                proxy.toArgbFrame(step = 2)
            } finally {
                proxy.close()
            }
            if (state.frozen) return@thermalAware
            // The reticle sits at the view centre; with FILL_CENTER the view centre is the image centre,
            // so rotation does not matter for the sample position.
            val radius = (min(frame.width, frame.height) * 0.04).roundToInt().coerceAtLeast(3)
            val sample = ColorSampler.sample(
                frame.pixels, frame.width, frame.height, frame.width / 2, frame.height / 2, radius,
            ) ?: return@thermalAware
            val corrected = state.gains.apply(sample.color)
            // The palette is the expensive part; refresh it about once a second.
            if (state.frameCount++ % 10 == 0) {
                state.palette = DominantColors.kMeans(frame.pixels, k = 5, maxSamples = 3000)
                    .map { state.gains.apply(it.color) to it.fraction }
            }
            val hsv = ColorSpaces.rgbToHsv(corrected)
            val lab = ColorSpaces.rgbToLab(corrected)
            reading = ColorReading(
                color = corrected,
                name = state.namer.name(corrected),
                family = BasicColorClassifier.classify(corrected).displayName,
                hex = ColorSpaces.toHex(corrected),
                rgb = "RGB ${Argb.red(corrected)}, ${Argb.green(corrected)}, ${Argb.blue(corrected)}",
                hsv = "HSV ${hsv.h.roundToInt()}°, ${(hsv.s * 100).roundToInt()}%, ${(hsv.v * 100).roundToInt()}%",
                lab = "LAB ${lab.l.roundToInt()}, ${lab.a.roundToInt()}, ${lab.b.roundToInt()}",
                stability = sample.stability,
                palette = state.palette,
                raw = sample.color,
            )
        }
    }

    val r = reading
    ToolScaffold(
        title = "Color",
        onBack = onBack,
        status = savedMessage ?: r?.let { "${it.name} · ${it.family}" } ?: "Point the circle at a color",
        actions = {
            TextButton(onClick = {
                frozen = !frozen
                state.frozen = frozen
            }) { Text(stringResource(if (frozen) R.string.unfreeze else R.string.freeze), color = Color.White) }
        },
        bottom = {
            if (r != null) {
                ColorPanel(
                    r = r,
                    calibrated = calibrated,
                    aeLocked = aeLocked,
                    xkcd = xkcd,
                    cvd = cvd,
                    cvdPreview = cvdPreview,
                    onCvd = { cvd = it },
                    onCvdPreview = { cvdPreview = it },
                    onXkcd = { xkcd = it },
                    onAeLock = { aeLocked = it },
                    onCopy = { clipboard.setText(AnnotatedString(r.hex)) },
                    onSave = {
                        HistoryStore.get(context).add(
                            MeasurementRecord(
                                HistoryStore.newId(), System.currentTimeMillis(), "color", r.name,
                                listOf(
                                    MeasurementRecord.Entry("Name", r.name),
                                    MeasurementRecord.Entry("Family", r.family),
                                    MeasurementRecord.Entry("HEX", r.hex),
                                    MeasurementRecord.Entry("RGB", r.rgb.removePrefix("RGB ")),
                                    MeasurementRecord.Entry("HSV", r.hsv.removePrefix("HSV ")),
                                    MeasurementRecord.Entry("LAB", r.lab.removePrefix("LAB ")),
                                ),
                            ),
                        )
                        savedMessage = "Saved ${r.name}"
                    },
                    onCalibrate = {
                        if (calibrated) {
                            state.gains = WhiteBalanceGains.IDENTITY
                            calibrated = false
                        } else {
                            // The user is pointing at something white or neutral gray.
                            state.gains = WhiteBalance.fromReference(r.raw)
                            calibrated = true
                        }
                    },
                )
            }
        },
    ) {
        CameraView(
            Modifier.fillMaxSize(),
            analysisConfig = AnalysisConfig(outputFormat = ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888),
            analyzer = analyzer,
            onCamera = { camera = it },
            onPreviewView = { previewView = it },
        )
        Reticle(r?.color, Modifier.fillMaxSize())
    }
    LaunchedEffect(savedMessage) {
        if (savedMessage != null) {
            kotlinx.coroutines.delay(2000)
            savedMessage = null
        }
    }
}

@Composable
private fun Reticle(color: Int?, modifier: Modifier) {
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val radius = min(size.width, size.height) * 0.06f
        color?.let { drawCircle(Color(it), radius = radius * 0.35f, center = c + Offset(radius * 2.2f, -radius * 2.2f)) }
        drawCircle(Color.Black.copy(alpha = 0.6f), radius = radius, center = c, style = Stroke(6f))
        drawCircle(Color.White, radius = radius, center = c, style = Stroke(3f))
        drawLine(Color.White, c - Offset(radius * 0.3f, 0f), c + Offset(radius * 0.3f, 0f), strokeWidth = 2f)
        drawLine(Color.White, c - Offset(0f, radius * 0.3f), c + Offset(0f, radius * 0.3f), strokeWidth = 2f)
    }
}

@Composable
private fun ColorPanel(
    r: ColorReading,
    calibrated: Boolean,
    aeLocked: Boolean,
    xkcd: Boolean,
    cvd: ColorVisionDeficiency,
    cvdPreview: CvdPreview,
    onCvd: (ColorVisionDeficiency) -> Unit,
    onCvdPreview: (CvdPreview) -> Unit,
    onXkcd: (Boolean) -> Unit,
    onAeLock: (Boolean) -> Unit,
    onCopy: () -> Unit,
    onSave: () -> Unit,
    onCalibrate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(56.dp)
                    .background(Color(r.color), RoundedCornerShape(12.dp))
                    .border(2.dp, Color.White, RoundedCornerShape(12.dp)),
            )
            Column(Modifier.weight(1f)) {
                Text(r.name, color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text("${r.family} · ${r.hex}", color = Color.White.copy(alpha = 0.85f), fontFamily = FontFamily.Monospace)
                val confidence = when {
                    r.stability > 0.8 -> "steady"
                    r.stability > 0.5 -> "a bit noisy"
                    else -> "uneven area"
                }
                Text("Reading: $confidence", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onCopy) { Text("Copy", color = Color.White) }
            OutlinedButton(onClick = onSave) { Text("Save", color = Color.White) }
        }
        Text(
            "${r.rgb}   ${r.hsv}   ${r.lab}",
            color = Color.White, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
        )
        if (r.palette.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().height(20.dp)) {
                r.palette.forEach { (c, f) ->
                    Box(Modifier.weight(f.toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(Color(c)))
                }
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onCalibrate) { Text(if (calibrated) "Reset white" else "Set as white", color = Color.White) }
            FilterChip(selected = aeLocked, onClick = { onAeLock(!aeLocked) }, label = { Text("Lock exposure") })
            FilterChip(selected = xkcd, onClick = { onXkcd(!xkcd) }, label = { Text("Everyday names") })
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ColorVisionDeficiency.entries.forEach { t ->
                FilterChip(
                    selected = cvd == t,
                    onClick = { onCvd(t) },
                    label = {
                        Text(
                            when (t) {
                                ColorVisionDeficiency.PROTANOPIA -> "Protan"
                                ColorVisionDeficiency.DEUTERANOPIA -> "Deutan"
                                ColorVisionDeficiency.TRITANOPIA -> "Tritan"
                            },
                        )
                    },
                )
            }
            CvdPreview.entries.forEach { p ->
                FilterChip(selected = cvdPreview == p, onClick = { onCvdPreview(p) }, label = { Text("View: ${p.label}") })
            }
        }
        // How the sampled color looks with the chosen deficiency, next to the original.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).background(Color(r.color), CircleShape))
            Text("looks like", color = Color.White)
            Box(Modifier.size(28.dp).background(Color(ColorBlindness.simulate(r.color, cvd)), CircleShape))
            Text("to someone with ${cvd.name.lowercase()}", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
        }
    }
}
