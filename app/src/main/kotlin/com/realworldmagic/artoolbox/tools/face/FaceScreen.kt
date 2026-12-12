package com.realworldmagic.artoolbox.tools.face

import android.content.pm.PackageManager
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.camera.ThrottledAnalyzer
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.components.LensToggle
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.geom.Box as CoreBox
import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.filter.KeyedBoxSmoother
import com.realworldmagic.core.overlay.ImageToViewTransform

/** One face, already in upright analysis-image coordinates. */
data class FaceResult(
    val id: Int?,
    val box: CoreBox,
    val contour: List<Point2>,
    val smiling: Float?,
    val leftEyeOpen: Float?,
    val rightEyeOpen: Float?,
    val headYaw: Float,
)

data class FaceFrame(val imageWidth: Int, val imageHeight: Int, val faces: List<FaceResult>)

@OptIn(ExperimentalGetImage::class)
@Composable
fun FaceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var lensFacing by remember {
        val hasFront = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
        mutableStateOf(if (hasFront) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK)
    }
    var frame by remember { mutableStateOf<FaceFrame?>(null) }

    val detector = remember {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                // Contours only cover the most prominent face and disable tracking IDs, so keep them off.
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
                .setMinFaceSize(0.15f)
                .enableTracking()
                .build(),
        )
    }
    DisposableEffect(detector) { onDispose { detector.close() } }

    // One Euro smoothing per tracking id keeps boxes steady without lagging fast head turns.
    val smoother = remember { KeyedBoxSmoother<Int>(minCutoffHz = 1.5, beta = 0.01) }

    val analyzer = remember(detector) {
        ThrottledAnalyzer.thermalAware(baseFps = 15) { proxy ->
            val media = proxy.image
            if (media == null) {
                proxy.close(); return@thermalAware
            }
            val rotation = proxy.imageInfo.rotationDegrees
            val (w, h) = ImageToViewTransform.uprightSize(proxy.width, proxy.height, rotation)
            val timeSec = proxy.imageInfo.timestamp / 1e9
            detector.process(InputImage.fromMediaImage(media, rotation))
                .addOnSuccessListener { faces ->
                    val raw = faces.mapIndexed { i, f ->
                        val b = f.boundingBox
                        (f.trackingId ?: -(i + 1)) to CoreBox(b.left.toDouble(), b.top.toDouble(), b.right.toDouble(), b.bottom.toDouble())
                    }.toMap()
                    val smoothed = smoother.smooth(raw, timeSec)
                    frame = FaceFrame(w, h, faces.mapIndexed { i, f ->
                        FaceResult(
                            id = f.trackingId,
                            box = smoothed.getValue(f.trackingId ?: -(i + 1)),
                            contour = f.getContour(FaceContour.FACE)?.points?.map { Point2(it.x.toDouble(), it.y.toDouble()) }.orEmpty(),
                            smiling = f.smilingProbability,
                            leftEyeOpen = f.leftEyeOpenProbability,
                            rightEyeOpen = f.rightEyeOpenProbability,
                            headYaw = f.headEulerAngleY,
                        )
                    })
                }
                .addOnCompleteListener { proxy.close() }
        }
    }

    val count = frame?.faces?.size ?: 0
    ToolScaffold(
        title = "Faces",
        onBack = onBack,
        status = if (count == 0) "Looking for faces…" else "$count face${if (count > 1) "s" else ""}",
        actions = { LensToggle(lensFacing) { lensFacing = it } },
    ) {
        Box(Modifier.fillMaxSize()) {
            CameraView(Modifier.fillMaxSize(), lensFacing = lensFacing, analyzer = analyzer)
            FaceOverlay(frame, mirror = lensFacing == CameraSelector.LENS_FACING_FRONT, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun FaceOverlay(frame: FaceFrame?, mirror: Boolean, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val f = frame ?: return@Canvas
        if (size.width <= 0 || size.height <= 0) return@Canvas
        val t = ImageToViewTransform(f.imageWidth, f.imageHeight, size.width.toInt(), size.height.toInt(), mirrorX = mirror)
        for (face in f.faces) {
            val b = t.toView(face.box)
            drawRoundRect(
                color = OverlayColors.Face,
                topLeft = Offset(b.left.toFloat(), b.top.toFloat()),
                size = Size(b.width.toFloat(), b.height.toFloat()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(24f, 24f),
                style = Stroke(width = 5f),
            )
            if (face.contour.size > 2) {
                val path = Path()
                face.contour.forEachIndexed { i, p ->
                    val v = t.toView(p)
                    if (i == 0) path.moveTo(v.x.toFloat(), v.y.toFloat()) else path.lineTo(v.x.toFloat(), v.y.toFloat())
                }
                path.close()
                drawPath(path, OverlayColors.Accent, style = Stroke(width = 3f))
            }
            val label = buildString {
                face.smiling?.let { append(if (it > 0.6f) "😊 smiling" else "😐 neutral") }
                val l = face.leftEyeOpen; val r = face.rightEyeOpen
                if (l != null && r != null) append(if (l < 0.3f && r < 0.3f) " · eyes closed" else if (l < 0.3f || r < 0.3f) " · wink" else "")
            }
            if (label.isNotEmpty()) {
                drawText(
                    measurer, label,
                    topLeft = Offset(b.left.toFloat(), (b.top - 56).toFloat().coerceAtLeast(0f)),
                    style = TextStyle(color = OverlayColors.Label, fontSize = 18.sp, background = OverlayColors.Scrim),
                )
            }
        }
    }
}
