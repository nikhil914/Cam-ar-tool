package com.realworldmagic.artoolbox.camera

import android.hardware.camera2.CameraCaptureSession
import android.util.Log
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.realworldmagic.artoolbox.sensors.rememberSurfaceRotation
import java.util.concurrent.Executors

/** Settings for the analysis stream a tool wants. */
data class AnalysisConfig(
    /** Upright-ish target; CameraX picks the closest supported size with a 4:3 ratio. */
    val targetSize: Size = Size(640, 480),
    val outputFormat: Int = ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888,
)

/**
 * Camera preview with an optional analysis stream.
 *
 * Preview and ImageAnalysis are both forced to 4:3 so they share a field of view, which is what
 * lets [com.realworldmagic.core.overlay.ImageToViewTransform] map analysis coordinates onto the
 * FILL_CENTER preview with plain scale + offset.
 */
@Composable
fun CameraView(
    modifier: Modifier = Modifier,
    lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    analysisConfig: AnalysisConfig = AnalysisConfig(),
    analyzer: ImageAnalysis.Analyzer? = null,
    onCamera: (Camera) -> Unit = {},
    /** Gives callers the PreviewView, e.g. to grab `previewView.bitmap` for a freeze-frame. */
    onPreviewView: (PreviewView) -> Unit = {},
    /** Receives every preview capture result (exposure time, ISO, aperture) for tools such as the light meter. */
    captureCallback: CameraCaptureSession.CaptureCallback? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    LaunchedEffect(previewView) { onPreviewView(previewView) }
    val currentAnalyzer = rememberUpdatedState(analyzer)
    val currentOnCamera = rememberUpdatedState(onCamera)
    val rotation = rememberSurfaceRotation()
    val currentRotation = rememberUpdatedState(rotation)
    val bound = remember { BoundUseCases() }
    var error by remember { mutableStateOf<String?>(null) }

    // Analysis frames carry rotationDegrees from the target rotation, so keep it in step with the display.
    LaunchedEffect(rotation) {
        bound.preview?.targetRotation = rotation
        bound.analysis?.targetRotation = rotation
    }

    DisposableEffect(lifecycleOwner, lensFacing, analysisConfig, analyzer != null, captureCallback) {
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "camera-analysis") }
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        // The provider can arrive after the screen is gone (quick back, lens switch); binding then would
        // leave the camera on behind the next screen.
        var disposed = false

        providerFuture.addListener({
            if (disposed) return@addListener
            val p = try {
                providerFuture.get()
            } catch (e: Exception) {
                error = "Camera unavailable"
                return@addListener
            }
            provider = p
            val ratio = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            val previewBuilder = Preview.Builder().setResolutionSelector(ratio.build()).setTargetRotation(currentRotation.value)
            if (captureCallback != null) attachCaptureCallback(previewBuilder, captureCallback)
            val preview = previewBuilder
                .build()
                .also { it.surfaceProvider = previewView.surfaceProvider }

            val useCases = mutableListOf<androidx.camera.core.UseCase>(preview)
            var analysis: ImageAnalysis? = null
            if (currentAnalyzer.value != null) {
                analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    analysisConfig.targetSize,
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                ),
                            )
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(analysisConfig.outputFormat)
                    .setTargetRotation(currentRotation.value)
                    .build()
                analysis.setAnalyzer(executor) { image ->
                    val a = currentAnalyzer.value
                    if (a == null) image.close() else a.analyze(image)
                }
                useCases += analysis
            }

            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            try {
                p.unbindAll()
                val camera = p.bindToLifecycle(lifecycleOwner, selector, *useCases.toTypedArray())
                bound.preview = preview
                bound.analysis = analysis
                error = null
                currentOnCamera.value(camera)
            } catch (e: Exception) {
                // No camera with that lens (e.g. no front camera), or the camera is held by another app.
                Log.w(TAG, "Could not start camera", e)
                error = if (lensFacing == CameraSelector.LENS_FACING_FRONT) "No front camera available" else "Camera unavailable"
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            provider?.unbindAll()
            bound.preview = null
            bound.analysis = null
            executor.shutdown()
        }
    }

    Box(modifier) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        error?.let {
            Text(
                it,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            )
        }
    }
}

private class BoundUseCases {
    var preview: Preview? = null
    var analysis: ImageAnalysis? = null
}

private const val TAG = "CameraView"

@OptIn(ExperimentalCamera2Interop::class)
private fun attachCaptureCallback(builder: Preview.Builder, callback: CameraCaptureSession.CaptureCallback) {
    Camera2Interop.Extender(builder).setSessionCaptureCallback(callback)
}
