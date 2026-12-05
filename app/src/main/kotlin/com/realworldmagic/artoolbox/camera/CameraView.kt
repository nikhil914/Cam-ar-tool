package com.realworldmagic.artoolbox.camera

import android.hardware.camera2.CameraCaptureSession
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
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
    androidx.compose.runtime.LaunchedEffect(previewView) { onPreviewView(previewView) }
    val currentAnalyzer = rememberUpdatedState(analyzer)
    val currentOnCamera = rememberUpdatedState(onCamera)

    DisposableEffect(lifecycleOwner, lensFacing, analysisConfig, analyzer != null, captureCallback) {
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "camera-analysis") }
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null

        providerFuture.addListener({
            val p = providerFuture.get().also { provider = it }
            val ratio = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            val previewBuilder = Preview.Builder().setResolutionSelector(ratio.build())
            if (captureCallback != null) attachCaptureCallback(previewBuilder, captureCallback)
            val preview = previewBuilder
                .build()
                .also { it.surfaceProvider = previewView.surfaceProvider }

            val useCases = mutableListOf<androidx.camera.core.UseCase>(preview)
            if (currentAnalyzer.value != null) {
                val analysis = ImageAnalysis.Builder()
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
                    .build()
                analysis.setAnalyzer(executor) { image ->
                    val a = currentAnalyzer.value
                    if (a == null) image.close() else a.analyze(image)
                }
                useCases += analysis
            }

            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            p.unbindAll()
            val camera = p.bindToLifecycle(lifecycleOwner, selector, *useCases.toTypedArray())
            currentOnCamera.value(camera)
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            provider?.unbindAll()
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@OptIn(ExperimentalCamera2Interop::class)
private fun attachCaptureCallback(builder: Preview.Builder, callback: CameraCaptureSession.CaptureCallback) {
    Camera2Interop.Extender(builder).setSessionCaptureCallback(callback)
}
