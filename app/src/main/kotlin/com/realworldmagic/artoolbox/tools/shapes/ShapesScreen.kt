package com.realworldmagic.artoolbox.tools.shapes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.camera.ThrottledAnalyzer
import com.realworldmagic.artoolbox.camera.toLumaFrame
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.overlay.ImageToViewTransform
import com.realworldmagic.core.shape.GrayImage
import com.realworldmagic.core.shape.ShapeDetector
import com.realworldmagic.core.shape.ShapeTracker
import com.realworldmagic.core.shape.ShapeType
import com.realworldmagic.core.shape.TrackedShape

data class ShapesFrame(val imageWidth: Int, val imageHeight: Int, val shapes: List<TrackedShape>)

private fun colorFor(type: ShapeType): Color = when (type) {
    ShapeType.CIRCLE, ShapeType.ELLIPSE -> OverlayColors.Warn
    ShapeType.SQUARE, ShapeType.RECTANGLE, ShapeType.QUADRILATERAL -> OverlayColors.Accent
    ShapeType.TRIANGLE -> OverlayColors.Danger
    else -> OverlayColors.Face
}

private fun modeLabel(m: ShapeDetector.ThresholdMode) = when (m) {
    ShapeDetector.ThresholdMode.OTSU -> "Solid objects"
    ShapeDetector.ThresholdMode.ADAPTIVE -> "Drawings"
    ShapeDetector.ThresholdMode.CANNY -> "Edges"
}

@Composable
fun ShapesScreen(onBack: () -> Unit) {
    var frame by remember { mutableStateOf<ShapesFrame?>(null) }
    var mode by remember { mutableStateOf(ShapeDetector.ThresholdMode.OTSU) }

    // Rebuilt when the mode changes; detector and tracker are only touched on the analysis thread.
    val analyzer = remember(mode) {
        val detector = ShapeDetector(ShapeDetector.Config(mode = mode))
        val tracker = ShapeTracker()
        ThrottledAnalyzer.thermalAware(baseFps = 15) { proxy ->
            val luma = try {
                proxy.toLumaFrame(step = 2)
            } finally {
                proxy.close()
            }
            val upright = GrayImage(luma.width, luma.height, luma.data).rotate(luma.rotationDegrees)
            val shapes = tracker.update(detector.detect(upright))
            frame = ShapesFrame(upright.width, upright.height, shapes)
        }
    }

    val shapes = frame?.shapes.orEmpty()
    ToolScaffold(
        title = "Shapes",
        onBack = onBack,
        status = if (shapes.isEmpty()) "Point at objects with clear edges" else shapes.joinToString { it.type.displayName },
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShapeDetector.ThresholdMode.entries.forEach { m ->
                    FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(modeLabel(m)) })
                }
            }
        },
    ) {
        CameraView(Modifier.fillMaxSize(), analyzer = analyzer)
        ShapesOverlay(frame, Modifier.fillMaxSize())
    }
}

@Composable
private fun ShapesOverlay(frame: ShapesFrame?, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val f = frame ?: return@Canvas
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val t = ImageToViewTransform(f.imageWidth, f.imageHeight, size.width.toInt(), size.height.toInt())
        for (s in f.shapes) {
            if (s.polygon.size < 3) continue
            val color = colorFor(s.type)
            val path = Path()
            s.polygon.forEachIndexed { i, p ->
                val v = t.toView(p)
                if (i == 0) path.moveTo(v.x.toFloat(), v.y.toFloat()) else path.lineTo(v.x.toFloat(), v.y.toFloat())
            }
            path.close()
            drawPath(path, color.copy(alpha = 0.18f))
            drawPath(path, color, style = Stroke(width = 6f))
            val c = t.toView(s.center)
            drawText(
                measurer, s.type.displayName,
                topLeft = Offset(c.x.toFloat() - 40f, c.y.toFloat() - 20f),
                style = TextStyle(color = OverlayColors.Label, fontSize = 16.sp, background = OverlayColors.Scrim),
            )
        }
    }
}
