# 02 — Color, Shape and Face Detection Pipelines on Android

Research for **Real-World Magic AR Toolbox** (camera + overlays: measure, detect colors, highlight squares/circles/faces).
Status: as of **2026-11-05**. Versions verified where noted; see "Verification notes" at the end.

---

## 0. TL;DR dependency table

| Purpose | Coordinate | Version | Verified how |
|---|---|---|---|
| CameraX core/camera2/lifecycle/view | `androidx.camera:camera-*` | **1.6.2** (stable, 2026-08-26). 1.7.0-rc02 exists (2026-11-04) | developer.android.com release page |
| CameraX + ML Kit glue | `androidx.camera:camera-mlkit-vision` | **1.6.2** | same |
| CameraX Compose viewfinder | `androidx.camera:camera-compose` | **1.6.2** | same |
| Palette | `androidx.palette:palette` | **1.1.0** (2026-10-21; `palette-ktx` is now an empty compat artifact) | developer.android.com release page |
| OpenCV (official) | `org.opencv:opencv` | **5.0.0.1** (2026-06-26, 16 KB page fix). Also 4.14.0 (2026-07-21) for the 4.x API | Maven Central directory listing |
| ML Kit face (bundled) | `com.google.mlkit:face-detection` | **16.1.7** | googlesamples/mlkit build.gradle + ML Kit release notes (via search) |
| ML Kit face (unbundled, Play services) | `com.google.android.gms:play-services-mlkit-face-detection` | **17.1.0** | same |
| ML Kit face mesh (beta) | `com.google.mlkit:face-mesh-detection` | 16.0.0-beta3 | same |
| ML Kit object detection | `com.google.mlkit:object-detection` | **17.0.2** | same |
| MediaPipe Tasks Vision | `com.google.mediapipe:tasks-vision` | **1.1.1** (Maven, 2026-10-14). GitHub has tags v1.2.0 / v1.2.2 (Nov 2026); confirm on Google Maven before bumping | GitHub releases + search |

```kotlin
// libs.versions.toml-style, Kotlin DSL
dependencies {
    val camerax = "1.6.2"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("androidx.camera:camera-mlkit-vision:$camerax")
    implementation("androidx.camera:camera-compose:$camerax")      // only if Compose viewfinder

    implementation("androidx.palette:palette:1.1.0")
    implementation("org.opencv:opencv:5.0.0.1")                      // or 4.14.0 (see §3.1)

    implementation("com.google.mlkit:face-detection:16.1.7")         // bundled ~6.9 MB
    // implementation("com.google.android.gms:play-services-mlkit-face-detection:17.1.0") // unbundled ~800 KB
    implementation("com.google.mlkit:object-detection:17.0.2")       // optional
    implementation("com.google.mediapipe:tasks-vision:1.1.1")        // optional, mesh/blendshapes
}
```

Do **not** use `latest.release` for MediaPipe (the official guide suggests it). It breaks reproducible builds.

---

## 1. CameraX ImageAnalysis foundation

### 1.1 Key facts (CameraX 1.6.x)

- **Backpressure.** `STRATEGY_KEEP_ONLY_LATEST` is the default. It keeps a queue of depth one and overwrites the cached frame while your analyzer is busy. `setImageQueueDepth()` is ignored in this mode. `STRATEGY_BLOCK_PRODUCER` queues frames (default depth 6), but it can stall *every* use case bound to the camera, Preview included. For a toolbox with variable-cost detectors, always use KEEP_ONLY_LATEST. ([analyze guide](https://developer.android.com/media/camera/camerax/analyze))
- **Formats.**
  - `OUTPUT_IMAGE_FORMAT_YUV_420_888` is the default and costs no conversion. The Y plane *is* a grayscale image, ideal for OpenCV edges and contours.
  - `OUTPUT_IMAGE_FORMAT_RGBA_8888`: CameraX converts YUV to RGBA internally into plane[0], (the guide's byte table lists alpha, red, green, blue; `PixelFormat.RGBA_8888` is conventionally R,G,B,A in memory, so verify on device, or just use `ImageProxy.toBitmap()`) It has extra overhead. Use it when you need a Bitmap (MediaPipe, Palette).
  - `OUTPUT_IMAGE_FORMAT_NV21` (since 1.5.0) has extra overhead.
  - `OUTPUT_IMAGE_FORMAT_PRIVATE` + `ImageProxy.getHardwareBuffer()` is for GPU analysis. It is only in **1.7.0-alpha02+**, not in 1.6.2 stable. ([release notes](https://developer.android.com/jetpack/androidx/releases/camera), [Builder ref](https://developer.android.com/reference/androidx/camera/core/ImageAnalysis.Builder))
- **Resolution.** Default bound is 640x480 with fallback `FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER`. `setTargetResolution`/`setTargetAspectRatio` have been deprecated since 1.3. Use `ResolutionSelector` and do not mix the two (doing so throws `IllegalArgumentException`).
- **Rotation.** Buffers arrive in sensor orientation. `imageInfo.rotationDegrees` tells you how to make them upright. `setOutputImageRotationEnabled(true)` (API 23+) rotates for you, but it costs about **10–15 ms per 640x480 frame on a mid-range device** (official figure). Don't enable it. Map coordinates instead.
- **Always `imageProxy.close()`** in `finally`. If you use ML Kit async tasks, close it in `addOnCompleteListener`. `MlKitAnalyzer` closes frames for you.

```kotlin
val analysisExecutor = Executors.newSingleThreadExecutor()

val imageAnalysis = ImageAnalysis.Builder()
    .setResolutionSelector(
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(Size(640, 480),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
            .build())
    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
    .build()

imageAnalysis.setAnalyzer(analysisExecutor) { image ->
    try { pipeline.process(image) } finally { image.close() }
}
```

Make Preview and ImageAnalysis use the **same aspect ratio** (both 4:3, say). Otherwise the analysis frame covers a different field of view than the preview, and overlays drift. With `ProcessCameraProvider`, bind through a `UseCaseGroup` with `previewView.viewPort` so all use cases share one crop rect.

### 1.2 Coordinate transforms: three options

**Option A, recommended: `LifecycleCameraController` + `COORDINATE_SYSTEM_VIEW_REFERENCED`.**
`CameraController` is wired to `PreviewView`. Any analyzer whose `getTargetCoordinateSystem()` returns `ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED` gets `updateTransform(matrix)` callbacks. The matrix maps **camera-sensor coordinates to PreviewView coordinates**. It includes FILL_CENTER crop/scale, display rotation and the **front-camera mirror**. Since 1.4.0-alpha05 the constant lives on `ImageAnalysis`; the value is unchanged from the old `CameraController` constant. ([Analyzer ref](https://developer.android.com/reference/androidx/camera/core/ImageAnalysis.Analyzer), [MlKitAnalyzer guide](https://developer.android.com/media/camera/camerax/mlkitanalyzer))

Note: the matrix starts from *sensor* coordinates, not buffer coordinates. To map a point found in the `ImageProxy` buffer, combine it with the inverse of `imageInfo.sensorToBufferTransformMatrix`. `MlKitAnalyzer` does this internally.

```kotlin
/** Base for non-ML-Kit analyzers (OpenCV, color) that want view coordinates for free. */
abstract class ViewReferencedAnalyzer : ImageAnalysis.Analyzer {
    @Volatile private var sensorToView: Matrix? = null

    override fun getTargetCoordinateSystem() = ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED
    override fun updateTransform(matrix: Matrix?) { sensorToView = matrix?.let { Matrix(it) } }

    final override fun analyze(image: ImageProxy) {
        try {
            val s2v = sensorToView ?: return            // preview not laid out yet
            val bufferToView = Matrix().apply {
                image.imageInfo.sensorToBufferTransformMatrix.invert(this) // buffer -> sensor
                postConcat(s2v)                                            // sensor -> view
            }
            analyze(image, bufferToView)
        } finally { image.close() }
    }
    protected abstract fun analyze(image: ImageProxy, bufferToView: Matrix)
}

// Wiring
val controller = LifecycleCameraController(context).apply {
    cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
    setEnabledUseCases(CameraController.IMAGE_ANALYSIS)          // Preview is always on
    imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
}
previewView.controller = controller
controller.bindToLifecycle(lifecycleOwner)
controller.setImageAnalysisAnalyzer(analysisExecutor, shapeAnalyzer)
```

**Option B: `CoordinateTransform` (camera-view, since 1.1.0).** Use it with `ProcessCameraProvider` when you control use cases yourself. Source and target must share one `ViewPort` (`UseCaseGroup`). ([ref](https://developer.android.com/reference/androidx/camera/view/transform/CoordinateTransform))

```kotlin
val source = ImageProxyTransformFactory().apply { isUsingRotationDegrees = true }
    .getOutputTransform(imageProxy)
val target = previewView.outputTransform ?: return   // main thread; null before layout
val t = CoordinateTransform(source, target)
val box = RectF(detectedRectInBuffer); t.mapRect(box)  // box is now in PreviewView px
```

`previewView.getOutputTransform()` must be read on the main thread. Cache it on layout changes. Since 1.4 there is also `PreviewView#getSensorToViewTransform()` plus `ImageAnalysis.COORDINATE_SYSTEM_SENSOR`.

**Option C: manual FILL_CENTER math.** Use it for Compose or custom viewfinders. It assumes analysis and preview have the same FOV/aspect ratio.

```kotlin
/** Maps raw (unrotated) buffer px to view px for PreviewView.ScaleType.FILL_CENTER. */
fun bufferToViewMatrix(
    bufW: Int, bufH: Int, rotationDegrees: Int,
    viewW: Float, viewH: Float, mirror: Boolean
): Matrix {
    val uprightW = if (rotationDegrees % 180 == 0) bufW else bufH
    val uprightH = if (rotationDegrees % 180 == 0) bufH else bufW
    val scale = max(viewW / uprightW, viewH / uprightH)   // FILL = max; FIT = min
    return Matrix().apply {
        postTranslate(-bufW / 2f, -bufH / 2f)             // center at origin
        postRotate(rotationDegrees.toFloat())             // upright
        postScale(scale, scale)
        if (mirror) postScale(-1f, 1f)                    // front camera selfie mirror
        postTranslate(viewW / 2f, viewH / 2f)             // center in view; overflow is cropped
    }
}
```

With FILL_CENTER, the overflow `(uprightW*scale - viewW)/2` is cropped on each side. Detections near the cropped edges map off-screen, so filter them out.

### 1.3 `MlKitAnalyzer`

```kotlin
controller.setImageAnalysisAnalyzer(
    ContextCompat.getMainExecutor(ctx),
    MlKitAnalyzer(
        listOf(faceDetector),                       // invoked sequentially per frame
        ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED,
        ContextCompat.getMainExecutor(ctx)
    ) { result ->
        val faces = result.getValue(faceDetector) ?: emptyList() // already in PreviewView px
        result.getThrowable(faceDetector)?.let { Log.w(TAG, "face", it) }
        overlay.setFaces(faces)
    })
```

CameraX 1.5.0-beta01 fixed wrong bounding boxes with `CameraController` (b/409808510), and 1.5.1 had another ML Kit bounding-box fix. Use ≥1.5.1; 1.6.2 is recommended. `MlKitAnalyzer` also overrides the default target resolution for ML Kit. Run it on a background executor if the main thread is busy. Results can still be delivered on main.

---

## 2. Color detection

### 2.1 Center-patch sampling straight from YUV (zero conversion)

The image center is invariant under rotation, and with a centered FILL_CENTER crop it is also the screen center. So the reticle color comes from the buffer center, with no transform needed. Sample an NxN patch (for example 15x15 px, step 1–2). Convert per pixel using BT.601 full-range (JFIF), which is what Android camera YUV normally uses. Average in **linear light**, not in gamma-encoded sRGB, so the result isn't biased dark.

```kotlin
private val SRGB_TO_LIN = FloatArray(256) { i ->
    val c = i / 255f; if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
}
private fun linToSrgb8(l: Float): Int {
    val c = if (l <= 0.0031308f) 12.92f * l else 1.055f * l.pow(1 / 2.4f) - 0.055f
    return (c * 255f + 0.5f).toInt().coerceIn(0, 255)
}

/** Returns ARGB of the linear-light mean of a (2h+1)^2 patch centered at (cx,cy) in buffer px. */
fun samplePatchYuv(img: ImageProxy, cx: Int = img.width / 2, cy: Int = img.height / 2, h: Int = 7): Int {
    val (yP, uP, vP) = img.planes
    val yb = yP.buffer; val ub = uP.buffer; val vb = vP.buffer
    var r = 0f; var g = 0f; var b = 0f; var n = 0
    for (y in (cy - h)..(cy + h)) for (x in (cx - h)..(cx + h)) {
        val Y = (yb.get(y * yP.rowStride + x * yP.pixelStride).toInt() and 0xFF).toFloat()
        val ui = (y shr 1) * uP.rowStride + (x shr 1) * uP.pixelStride
        val vi = (y shr 1) * vP.rowStride + (x shr 1) * vP.pixelStride
        val U = (ub.get(ui).toInt() and 0xFF) - 128f
        val V = (vb.get(vi).toInt() and 0xFF) - 128f
        val R = (Y + 1.402f * V).toInt().coerceIn(0, 255)
        val G = (Y - 0.344136f * U - 0.714136f * V).toInt().coerceIn(0, 255)
        val B = (Y + 1.772f * U).toInt().coerceIn(0, 255)
        r += SRGB_TO_LIN[R]; g += SRGB_TO_LIN[G]; b += SRGB_TO_LIN[B]; n++
    }
    return Color.rgb(linToSrgb8(r / n), linToSrgb8(g / n), linToSrgb8(b / n))
}
```

Robustness:

- Reject specular pixels (Y > 245) and near-black pixels (Y < 10) before averaging.
- Or use a **per-channel median / 20% trimmed mean**, which is more robust to texture and highlights.
- Smooth the output temporally (EMA in LAB, §5.3) so the label doesn't flicker.

### 2.2 Color spaces

- **HSV/HSL**: `android.graphics.Color.RGBToHSV(r, g, b, hsv)` or `androidx.core.graphics.ColorUtils.RGBToHSL(...)`. HSV is good for coarse *hue families* ("red", "orange", ...) and for "highlight all reds" masks. It is perceptually non-uniform, so don't use it for nearest-name matching.
- **CIELAB (D65)**: `ColorUtils.colorToLAB(color, outLab)` / `ColorUtils.LABToColor(...)` ship in `androidx.core`. LAB is the space for color *distance* and naming.

### 2.3 Color naming: nearest named color via CIEDE2000

Lists:

- **CSS Color 4 named colors** (148 keywords, W3C). Familiar names, but sparse in some regions ("darkkhaki"...). https://www.w3.org/TR/css-color-4/#named-colors
- **XKCD color survey**: 954 most common RGB monitor color names from ~222k participants, public domain (CC0). Better coverage of everyday names ("teal", "mustard", "dusty rose"). https://xkcd.com/color/rgb/ (`rgb.txt`)

UX recommendation: show a two-tier label. The top tier is a basic family from 11 Berlin–Kay basic terms (red, orange, yellow, green, blue, purple, pink, brown, grey, black, white). Compute it as the nearest CIEDE2000 match over 11 hand-picked prototypes, or with HSV buckets plus a lightness/chroma check for grey, black, white and brown. The fine tier is the nearest XKCD name.

Precompute LAB for the list once (954 entries x 3 floats is trivial). A linear scan of 954 CIEDE2000 evaluations is under 0.2 ms, so no KD-tree is needed. You could prefilter by ΔE76 (Euclidean LAB) and refine the top 10 with ΔE00.

CIEDE2000 implementation, following Sharma, Wu & Dalal (2005), *Color Res. Appl.* 30(1). Test data: https://hajim.rochester.edu/ece/sites/gsharma/ciede2000/

```kotlin
import kotlin.math.*

private fun rad(d: Double) = Math.toRadians(d)
private fun hueDeg(b: Double, a: Double): Double =
    if (a == 0.0 && b == 0.0) 0.0 else (Math.toDegrees(atan2(b, a)) + 360.0) % 360.0
private val P25_7 = 25.0.pow(7)

fun deltaE2000(l1: Double, a1: Double, b1: Double, l2: Double, a2: Double, b2: Double): Double {
    val cBar = (hypot(a1, b1) + hypot(a2, b2)) / 2
    val g = 0.5 * (1 - sqrt(cBar.pow(7) / (cBar.pow(7) + P25_7)))
    val a1p = (1 + g) * a1; val a2p = (1 + g) * a2
    val c1p = hypot(a1p, b1); val c2p = hypot(a2p, b2)
    val h1p = hueDeg(b1, a1p); val h2p = hueDeg(b2, a2p)
    val dLp = l2 - l1; val dCp = c2p - c1p
    val dhp = when {
        c1p * c2p == 0.0 -> 0.0
        abs(h2p - h1p) <= 180 -> h2p - h1p
        h2p - h1p > 180 -> h2p - h1p - 360
        else -> h2p - h1p + 360
    }
    val dHp = 2 * sqrt(c1p * c2p) * sin(rad(dhp / 2))
    val lBp = (l1 + l2) / 2; val cBp = (c1p + c2p) / 2
    val hBp = when {
        c1p * c2p == 0.0 -> h1p + h2p
        abs(h1p - h2p) <= 180 -> (h1p + h2p) / 2
        h1p + h2p < 360 -> (h1p + h2p + 360) / 2
        else -> (h1p + h2p - 360) / 2
    }
    val t = 1 - 0.17 * cos(rad(hBp - 30)) + 0.24 * cos(rad(2 * hBp)) +
            0.32 * cos(rad(3 * hBp + 6)) - 0.20 * cos(rad(4 * hBp - 63))
    val dTheta = 30 * exp(-((hBp - 275) / 25).pow(2))
    val rc = 2 * sqrt(cBp.pow(7) / (cBp.pow(7) + P25_7))
    val sl = 1 + 0.015 * (lBp - 50).pow(2) / sqrt(20 + (lBp - 50).pow(2))
    val sc = 1 + 0.045 * cBp
    val sh = 1 + 0.015 * cBp * t
    val rt = -sin(rad(2 * dTheta)) * rc
    return sqrt((dLp / sl).pow(2) + (dCp / sc).pow(2) + (dHp / sh).pow(2) + rt * (dCp / sc) * (dHp / sh))
}
// Unit test: (50, 2.6772, -79.7751) vs (50, 0, -82.7485) => 2.0425 (Sharma pair #1)

data class NamedColor(val name: String, val rgb: Int, val lab: DoubleArray)

class ColorNamer(entries: List<Pair<String, Int>>) {
    private val table = entries.map { (n, c) ->
        NamedColor(n, c, DoubleArray(3).also { ColorUtils.colorToLAB(c, it) })
    }
    fun nearest(color: Int): Pair<NamedColor, Double> {
        val lab = DoubleArray(3).also { ColorUtils.colorToLAB(color, it) }
        return table.map { it to deltaE2000(lab[0], lab[1], lab[2], it.lab[0], it.lab[1], it.lab[2]) }
            .minBy { it.second }
    }
}
```

Interpretation: ΔE00 < 1 is not perceptible, 2–10 is a perceptible difference, and > 10 is a different color. If the best match is > ~10, show "≈ name" so you don't overclaim.

### 2.4 White balance and exposure: the real accuracy limit

The camera reports *appearance under current light, after AWB and tone mapping*, not the surface reflectance. Under tungsten light, AWB tries to neutralize the scene, and a white sheet may still read cream. Mitigations, best first:

1. **Reference-white calibration.** The user points at white paper and taps "calibrate". Store the per-channel linear gains `g_c = mean(white_lin) / white_lin_c` (von Kries diagonal adaptation). Apply them to samples before converting to LAB.
2. **Lock AWB/AE after calibration**, so gains stay valid while the user moves. Use Camera2 interop:
   ```kotlin
   Camera2CameraControl.from(camera.cameraControl).captureRequestOptions =
       CaptureRequestOptions.Builder()
           .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
           .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
           .build()
   ```
   (`androidx.camera.camera2.interop`, `@ExperimentalCamera2Interop`.)
3. **Gray-world fallback**: estimate the illuminant from the frame mean, or from a 5% white-patch (max-RGB). It is cheap, but fails on scenes dominated by one color.
4. Use the torch (`cameraControl.enableTorch(true)`) for close-up swatches. It gives more repeatable light.
5. Ask for lightness-insensitive naming. Weight ΔL lower by using `kL = 2` in ΔE00, the textile convention. Shadows then don't flip "red" into "maroon".

### 2.5 Dominant color and palette

**k-means in LAB** on a downscaled region (for example 48x48 = 2304 px), with k = 3..5, k-means++ init and 6–10 iterations. It runs in a few ms. The dominant color is the largest cluster after dropping clusters with L* < 8 or L* > 97 if you want "object color" rather than background.

```kotlin
fun kMeansLab(px: Array<DoubleArray>, k: Int = 4, iters: Int = 8, rnd: Random = Random(1)): List<Pair<DoubleArray, Int>> {
    val cent = mutableListOf(px[rnd.nextInt(px.size)].copyOf())
    while (cent.size < k) {                                   // k-means++ seeding
        val d2 = px.map { p -> cent.minOf { c -> sq(p, c) } }
        var r = rnd.nextDouble() * d2.sum(); var i = 0
        while (r > d2[i] && i < px.lastIndex) { r -= d2[i]; i++ }
        cent += px[i].copyOf()
    }
    val assign = IntArray(px.size)
    repeat(iters) {
        for (i in px.indices) assign[i] = cent.indices.minBy { sq(px[i], cent[it]) }
        val sum = Array(k) { DoubleArray(3) }; val cnt = IntArray(k)
        for (i in px.indices) { val a = assign[i]; cnt[a]++; for (j in 0..2) sum[a][j] += px[i][j] }
        for (c in 0 until k) if (cnt[c] > 0) for (j in 0..2) cent[c][j] = sum[c][j] / cnt[c]
    }
    val counts = IntArray(k).also { c -> assign.forEach { c[it]++ } }
    return cent.indices.map { cent[it] to counts[it] }.sortedByDescending { it.second }
}
private fun sq(a: DoubleArray, b: DoubleArray) = (a[0]-b[0]).pow(2) + (a[1]-b[1]).pow(2) + (a[2]-b[2]).pow(2)
```

OpenCV alternative: `Core.kmeans(samples, k, labels, TermCriteria(...), attempts, Core.KMEANS_PP_CENTERS, centers)`. It is still in `Core` in 5.0.0.1, which I checked in the AAR's classes.

**Median cut / `androidx.palette`**: `Palette` uses a modified median-cut quantizer and gives Vibrant / Muted / Dominant swatches with population counts. It needs a `Bitmap`. Generate it from a small crop at ≤ 2–4 Hz, not per frame:

```kotlin
val crop = Bitmap.createScaledBitmap(centerCropBitmap, 96, 96, true)
Palette.from(crop).maximumColorCount(8).clearFilters().generate { p ->
    val dominant = p?.dominantSwatch            // .rgb, .population, .hsl
    val vibrant = p?.vibrantSwatch
}
```

`clearFilters()` removes the default filter that drops near-white and near-black colors. Use it when the user scans a white wall. Since 1.1.0 the KTX extensions live in `palette` itself. ([palette releases](https://developer.android.com/jetpack/androidx/releases/palette))

### 2.6 Color-blind assist modes

1. **Speak / label**: show the name in large text and call `view.announceForAccessibility(name)`, throttled to changes only, for TalkBack users.
2. **"Find color X" highlight**: build an HSV or LAB-distance mask for a target hue range, then draw hatching or outlines over the matching regions. Patterns work regardless of CVD type. Compute the mask on a 160x120 grid and render it as a scaled Bitmap overlay.
3. **Simulation / daltonization filter on the preview**: apply 3x3 Machado et al. (2009) CVD matrices (protan/deutan/tritan, severity 0–1) via `ColorMatrixColorFilter`. On API 31+, `previewView.setRenderEffect(RenderEffect.createColorFilterEffect(filter))` works only with `PreviewView.ImplementationMode.COMPATIBLE` (TextureView). SurfaceView output is not affected by view RenderEffects. Daltonize (Fidaner et al.) = original + M_err · (original − simulated). Matrices: https://www.inf.ufrgs.br/~oliveira/pubs_files/CVD_Simulation/CVD_Simulation.html
4. Alternative GPU path: CameraX `camera-effects` (`OverlayEffect`) or a custom `CameraEffect` with a GL shader. Use it if you want the filter baked into captured photos.

---

## 3. Shape detection (square / rectangle / triangle / circle)

### 3.1 OpenCV for Android: official Maven artifact

Checked on Maven Central (`repo1.maven.org/maven2/org/opencv/opencv/`):

- Versions: 4.9.0, 4.10.0, 4.10.0-kleidicv, 4.11.0, 4.12.0, 4.13.0 (2026-01-22), **5.0.0** (2026-06-11), **5.0.0.1** (2026-06-26), **4.14.0** (2026-07-21). `maven-metadata.xml` says `<release>5.0.0</release>`, but **5.0.0.1 is the build to use**.
- **5.0.0's AAR was built with an old NDK, so its native libs are not 16 KB-page aligned.** Google Play requires 16 KB support. The maintainer republished the AAR as `5.0.0.1`. ([issue #29375](https://github.com/opencv/opencv/issues/29375), [5.0.0 release](https://github.com/opencv/opencv/releases/tag/5.0.0)). 4.12.0 also had 16 KB crashes ([#27618](https://github.com/opencv/opencv/issues/27618)).
- **Java API changes in 5.x that hit this pipeline** (I checked `classes.jar` of 5.0.0.1 with `javap`):
  - `approxPolyDP`, `arcLength`, `contourArea`, `boundingRect`, `minAreaRect`, `moments`, `isContourConvex`, `convexHull`, `minEnclosingCircle` and `fitEllipse` moved from `org.opencv.imgproc.Imgproc` to **`org.opencv.geometry.Geometry`**.
  - `Canny`, `GaussianBlur`, `cvtColor`, `threshold`, `adaptiveThreshold`, `morphologyEx`, `resize`, `findContours` and `HoughCircles` remain in `Imgproc`.
  - Haar `CascadeClassifier` moved to opencv_contrib `xobjdetect`, and `ml` moved to contrib. Don't plan on Haar faces from the official AAR. ([4→5 migration](https://github.com/opencv/opencv/wiki/OpenCV-4-to-5-migration))
  - Use 4.14.0 if you want tutorial-compatible `Imgproc.*` calls.
- Init: `OpenCVLoader.initLocal()`. `initDebug()` still exists. No OpenCV Manager is needed.
- **Size**: the 5.0.0.1 AAR is 153 MB (all ABIs). `arm64-v8a/libopencv_java5.so` is **33.4 MB uncompressed / 13.7 MB deflated**, plus `libc++_shared.so` at 1.3 MB. armeabi-v7a is 22.3 MB and x86_64 is 67.8 MB. With an App Bundle, each user downloads one ABI, but **install size grows by ~35 MB on arm64**, because AGP stores native libs uncompressed by default for 16 KB/mmap. Mitigations:
  - Ship an AAB, set `ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }`, and drop x86 from release builds.
  - Build a custom OpenCV with `-DBUILD_LIST=core,imgproc,geometry`. That gives a few MB.
  - Use [nihui/opencv-mobile](https://github.com/nihui/opencv-mobile), a minimal build; its README cites ~25 MB package vs 303 MB official SDK.
  - Go pure-Kotlin (§3.4).

### 3.2 Contour pipeline (grayscale → blur → Canny → findContours → approxPolyDP)

Use the **Y plane directly** as a `CV_8UC1` Mat. There is no copy and no color conversion, because the Y plane is already the grayscale image. Downscale to ~320 px wide for speed. Do the work in raw buffer coordinates and map with `bufferToView` (§1.2). Rotation doesn't change shape type.

```kotlin
enum class ShapeKind { TRIANGLE, SQUARE, RECTANGLE, CIRCLE, POLYGON }
data class Shape(val kind: ShapeKind, val pts: FloatArray /* view px x0,y0,... */, val score: Float)

class ShapeAnalyzer(private val onShapes: (List<Shape>) -> Unit) : ViewReferencedAnalyzer() {
    // Reused Mats: never allocate per frame.
    private val small = Mat(); private val blur = Mat(); private val edges = Mat(); private val hier = Mat()
    private val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))

    override fun analyze(image: ImageProxy, bufferToView: Matrix) {
        val yPlane = image.planes[0]
        val gray = Mat(image.height, image.width, CvType.CV_8UC1, yPlane.buffer, yPlane.rowStride.toLong())
        val f = image.width / 320.0
        Imgproc.resize(gray, small, Size(image.width / f, image.height / f), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.GaussianBlur(small, blur, Size(5.0, 5.0), 0.0)
        // Auto-Canny: thresholds from median intensity
        val med = Core.mean(blur).`val`[0]  // cheap proxy for median
        Imgproc.Canny(blur, edges, 0.66 * med, 1.33 * med)
        Imgproc.dilate(edges, edges, kernel)                 // close small gaps in outlines

        val contours = mutableListOf<MatOfPoint>()
        Imgproc.findContours(edges, contours, hier, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

        val m = Matrix(bufferToView).apply { preScale(f.toFloat(), f.toFloat()) } // small px -> view px
        val minArea = 0.002 * small.total()
        val out = ArrayList<Shape>()
        for (c in contours) {
            val area = Geometry.contourArea(c)               // OpenCV 5: Geometry, 4.x: Imgproc
            if (area < minArea) { c.release(); continue }
            val c2f = MatOfPoint2f(*c.toArray())
            val peri = Geometry.arcLength(c2f, true)
            val approx = MatOfPoint2f()
            Geometry.approxPolyDP(c2f, approx, 0.02 * peri, true)
            val circularity = (4 * PI * area / (peri * peri)).toFloat()   // 1.0 = perfect circle
            val n = approx.total().toInt()
            val convex = Geometry.isContourConvex(MatOfPoint(*approx.toArray()))
            val kind = when {
                n == 3 && convex -> ShapeKind.TRIANGLE
                n == 4 && convex && maxCosine(approx.toArray()) < 0.3 -> {
                    val rr = Geometry.minAreaRect(c2f)
                    val ar = max(rr.size.width, rr.size.height) / min(rr.size.width, rr.size.height)
                    if (ar < 1.15) ShapeKind.SQUARE else ShapeKind.RECTANGLE
                }
                n >= 7 && circularity > 0.85f -> ShapeKind.CIRCLE
                else -> null
            }
            if (kind != null) {
                val src = approx.toArray().flatMap { listOf(it.x.toFloat(), it.y.toFloat()) }.toFloatArray()
                m.mapPoints(src)
                out += Shape(kind, src, circularity)
            }
            c.release(); c2f.release(); approx.release()
        }
        gray.release()   // releases the header only; buffer belongs to ImageProxy
        onShapes(out)
    }

    /** Max |cos| of corner angles (OpenCV squares.cpp heuristic): < 0.3 means corners ~90° ± 17°. */
    private fun maxCosine(p: Array<Point>): Double = (0 until 4).maxOf { i ->
        val a = p[i]; val b = p[(i + 1) % 4]; val c = p[(i + 2) % 4]
        val dx1 = a.x - b.x; val dy1 = a.y - b.y; val dx2 = c.x - b.x; val dy2 = c.y - b.y
        abs((dx1 * dx2 + dy1 * dy2) / sqrt((dx1 * dx1 + dy1 * dy1) * (dx2 * dx2 + dy2 * dy2) + 1e-10))
    }
}
```

Notes:

- **Perspective**: a square seen at an angle becomes a general quadrilateral. Use corner-angle and convexity tests with a loose angle tolerance (`maxCos < 0.3–0.4`). Classify "square" vs "rectangle" from the side ratio of `minAreaRect`, or better, after a homography to a fronto-parallel view if you have ARCore plane pose (see the measure research doc).
- `approxPolyDP` epsilon 0.02·P is the classic default. Use 0.01–0.04 depending on noise, and try 2–3 epsilons if n is unstable.
- **Circularity** 4πA/P² is 1.0 for a circle, ≈0.785 for a square and ≈0.60 for an equilateral triangle. Perimeter on a pixel grid is overestimated, so real circles score about 0.85–0.95. Ellipses from oblique circles score lower. For those, use `Geometry.fitEllipse` and accept axis ratio ≤ 1.6 as "circle (tilted)".
- `RETR_EXTERNAL` gives outer outlines only. Use `RETR_TREE` + hierarchy to find nested shapes, such as a square inside a frame.
- Adaptive threshold (`Imgproc.adaptiveThreshold`) + `findContours` can beat Canny on flat colored paper shapes. Offer both modes and pick one per scene.

### 3.3 HoughCircles

It is better than contours for partially occluded circles and coins. It is slower, and it gives false positives on texture.

```kotlin
val circles = Mat()
Imgproc.medianBlur(small, blur, 5)
Imgproc.HoughCircles(blur, circles, Imgproc.HOUGH_GRADIENT_ALT,
    /* dp */ 1.5, /* minDist */ small.rows() / 8.0,
    /* param1 (Canny high) */ 300.0, /* param2 = circle "perfectness" 0..1 */ 0.85,
    /* minRadius */ 8, /* maxRadius */ small.rows() / 2)
for (i in 0 until circles.cols()) {
    val (x, y, r) = circles.get(0, i)            // DoubleArray(3)
}
```

`HOUGH_GRADIENT_ALT` (OpenCV ≥ 4.3) is more accurate than `HOUGH_GRADIENT`, and its `param2` is a 0–1 quality score. Run Hough on ~320 px, and only every 2–3 frames.

### 3.4 Pure-Kotlin alternative (no OpenCV, ~0 MB)

For the "highlight squares/circles" feature the needed primitives are small:

1. Grayscale = the Y plane. Box-downsample to 160x120 or 240x180.
2. Binarize: Otsu threshold (global), or Sauvola/mean adaptive with an integral image.
3. Connected components (two-pass union-find) or border following (Suzuki–Abe 1985 / Moore-neighbor tracing) gives contours.
4. Ramer–Douglas–Peucker for approxPolyDP, the shoelace formula for area, and the sum of segment lengths for perimeter. Then use the same classification rules.

```kotlin
fun otsu(gray: ByteArray): Int {
    val hist = IntArray(256); gray.forEach { hist[it.toInt() and 0xFF]++ }
    val total = gray.size; var sum = 0.0; for (i in 0..255) sum += i * hist[i].toDouble()
    var sumB = 0.0; var wB = 0; var best = 0.0; var thr = 0
    for (t in 0..255) {
        wB += hist[t]; if (wB == 0) continue
        val wF = total - wB; if (wF == 0) break
        sumB += t * hist[t].toDouble()
        val mB = sumB / wB; val mF = (sum - sumB) / wF
        val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
        if (between > best) { best = between; thr = t }
    }
    return thr
}

fun rdp(pts: List<PointF>, eps: Float): List<PointF> {
    if (pts.size < 3) return pts
    val a = pts.first(); val b = pts.last()
    var idx = -1; var dMax = 0f
    for (i in 1 until pts.lastIndex) {
        val d = perpDist(pts[i], a, b); if (d > dMax) { dMax = d; idx = i }
    }
    return if (dMax > eps) rdp(pts.subList(0, idx + 1), eps).dropLast(1) + rdp(pts.subList(idx, pts.size), eps)
           else listOf(a, b)
}
private fun perpDist(p: PointF, a: PointF, b: PointF): Float {
    val dx = b.x - a.x; val dy = b.y - a.y
    val len = hypot(dx, dy); if (len == 0f) return hypot(p.x - a.x, p.y - a.y)
    return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
}
fun shoelaceArea(p: List<PointF>) = abs(p.indices.sumOf { i ->
    val j = (i + 1) % p.size; (p[i].x * p[j].y - p[j].x * p[i].y).toDouble() }) / 2
```

(For closed contours, run RDP on the contour split at its two farthest points.) At 160x120 this runs in ~2–5 ms in Kotlin/JIT on a mid-range phone, which is my estimate; benchmark it. Tradeoff: ~500 LOC to maintain, and less robust edges than Canny+dilate. **Recommendation:** start with pure Kotlin for the MVP. That keeps the APK small, around +0 MB vs +14 MB download / +35 MB install for OpenCV arm64. Switch to OpenCV 5.0.0.1 (arm64-only) if quality is insufficient or you need Hough/k-means/homography.

### 3.5 ML Kit Object Detection (complement, not shape)

`com.google.mlkit:object-detection:17.0.2` finds up to 5 prominent objects with tracking IDs in `STREAM_MODE`. Classification is coarse: Fashion good, Food, Home good, Place, Plant. Use it as a **region proposal** ("highlight object"). Then run shape and color classification inside each box. For custom classes, use `object-detection-custom` with a TFLite classifier.

```kotlin
val objDetector = ObjectDetection.getClient(
    ObjectDetectorOptions.Builder()
        .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
        .enableMultipleObjects()
        .enableClassification()
        .build())
// Pass to MlKitAnalyzer alongside the face detector; result.getValue(objDetector): List<DetectedObject>
```

---

## 4. Face detection

### 4.1 ML Kit Face Detection (default choice)

- **Bundled** `com.google.mlkit:face-detection:16.1.7`: the model ships in the APK, **~6.9 MB**, and works offline immediately.
- **Unbundled** `com.google.android.gms:play-services-mlkit-face-detection:17.1.0`: **~800 KB**. The model is downloaded by Google Play services. Request an install-time download:
  ```xml
  <meta-data android:name="com.google.mlkit.vision.DEPENDENCIES" android:value="face" />
  ```
  Handle "model not yet available" on first launch. It won't work on devices without Play services, such as Huawei or some Chinese ROMs. ([ML Kit face Android](https://developers.google.com/ml-kit/vision/face-detection/android))
- Features:
  - Bounding box.
  - Euler Y/Z, and X head angle, added in the 2026 release notes.
  - **Landmarks**: eyes, ears, cheeks, nose base, mouth corners and bottom.
  - **Contours**: face oval, eyebrows, eyes, lips and nose, as point lists.
  - **Classification**: `smilingProbability`, `leftEyeOpenProbability`, `rightEyeOpenProbability`.
  - **Tracking IDs.**
- Constraints:
  - Contours are computed for the **most prominent face only**, and tracking IDs are not useful with contour mode.
  - Faces should be ≥ ~100x100 px for detection and larger for contours. Set `setMinFaceSize(0.15f)` to skip tiny faces and gain speed.
  - Use `PERFORMANCE_MODE_FAST` for live preview.
  - The subject's "left eye" appears on the image's right. Mirroring the front preview makes it appear on the user's left, which is what users expect.

```kotlin
val faceDetector = FaceDetection.getClient(
    FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
        .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)      // _ALL only for "face mesh" mode
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
        .setMinFaceSize(0.15f)
        .enableTracking()
        .build())

// with MlKitAnalyzer (§1.3) faces are already in PreviewView coordinates, mirroring included
fun Face.label(): String = buildString {
    smilingProbability?.let { if (it > 0.7f) append("smiling ") }
    val l = leftEyeOpenProbability; val r = rightEyeOpenProbability
    if (l != null && r != null && l < 0.3f && r < 0.3f) append("eyes closed ")
    append("#$trackingId")
}
```

Smooth probabilities with an EMA (α≈0.3), and apply hysteresis (smile on > 0.7, off < 0.5) so labels don't flicker.

Without `MlKitAnalyzer`:

```kotlin
val input = InputImage.fromMediaImage(imageProxy.image!!, imageProxy.imageInfo.rotationDegrees)
faceDetector.process(input)
    .addOnSuccessListener { faces -> /* boxes are in *upright* image coords (rotation applied) */ }
    .addOnCompleteListener { imageProxy.close() }
```

Here the boxes are in rotated-upright coordinates. Map them with Option C, using `rotationDegrees = 0` and upright dimensions.

**ML Kit Face Mesh** (`com.google.mlkit:face-mesh-detection:16.0.0-beta3`) gives 468 3D points and is still beta. Prefer MediaPipe if you need a mesh.

### 4.2 MediaPipe Face Landmarker

- `com.google.mediapipe:tasks-vision:1.1.1`. The `face_landmarker.task` model bundle (float16) is downloaded from `https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task` into `assets/`.
- Output: per face, **478 normalized 3D landmarks** (468 mesh + 10 iris), optional **52 blendshape scores** (`mouthSmileLeft/Right`, `eyeBlinkLeft/Right`, `jawOpen`, ...), and optional 4x4 facial transformation matrices for 3D AR attachments.
- LIVE_STREAM mode runs asynchronously, drops frames when busy, and uses tracking so the face detector doesn't run every frame. Timestamps must be monotonically increasing.
- **Mirrored input inverts the blendshapes** (left/right). Don't mirror the bitmap; mirror the overlay instead. ([Android guide](https://ai.google.dev/edge/mediapipe/solutions/vision/face_landmarker/android))
- Cost: it needs an RGB Bitmap, so use `OUTPUT_IMAGE_FORMAT_RGBA_8888` + `imageProxy.toBitmap()`. It also adds a sizable native library. Measure it with APK Analyzer, and check 16 KB alignment with `zipalign -c -P 16 -v 4 app.apk`.

```kotlin
val landmarker = FaceLandmarker.createFromOptions(context,
    FaceLandmarker.FaceLandmarkerOptions.builder()
        .setBaseOptions(BaseOptions.builder()
            .setModelAssetPath("face_landmarker.task")
            .setDelegate(Delegate.GPU)                       // fall back to CPU on error
            .build())
        .setRunningMode(RunningMode.LIVE_STREAM)
        .setNumFaces(2)
        .setMinFaceDetectionConfidence(0.5f)
        .setMinFacePresenceConfidence(0.5f)
        .setMinTrackingConfidence(0.5f)
        .setOutputFaceBlendshapes(true)
        .setResultListener { result: FaceLandmarkerResult, input: MPImage ->
            // result.faceLandmarks(): List<List<NormalizedLandmark>> in [0,1] of the *upright* image
            overlay.post { overlay.setLandmarks(result, input.width, input.height) }
        }
        .setErrorListener { e -> Log.e(TAG, "mp", e) }
        .build())

// Analyzer (RGBA_8888 output format)
override fun analyze(image: ImageProxy) {
    image.use {
        val mp = BitmapImageBuilder(it.toBitmap()).build()
        val opts = ImageProcessingOptions.builder()
            .setRotationDegrees(it.imageInfo.rotationDegrees).build()
        landmarker.detectAsync(mp, opts, SystemClock.uptimeMillis())
    }
}
```

Map normalized landmarks with `x * uprightW, y * uprightH`, then Option C with mirror = front camera.

**Performance**: no official Android latency table. Third-party reports range from ~8–12 ms with GPU on recent Snapdragon 7-class SoCs to ~100 ms on old devices ([mediapipe-samples #275](https://github.com/google-ai-edge/mediapipe-samples/issues/275)). ML Kit FAST mode is lighter for boxes and smile/eyes. **Recommendation:** use ML Kit for the "highlight face" + smile/eyes feature, and add MediaPipe only for mesh, AR masks or blendshape effects.

---

## 5. Overlay rendering

### 5.1 Custom View over PreviewView

```xml
<FrameLayout ...>
    <androidx.camera.view.PreviewView android:id="@+id/preview"
        android:layout_width="match_parent" android:layout_height="match_parent"
        app:scaleType="fillCenter" app:implementationMode="performance"/>
    <com.example.artoolbox.OverlayView android:id="@+id/overlay"
        android:layout_width="match_parent" android:layout_height="match_parent"/>
</FrameLayout>
```

```kotlin
class OverlayView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f * resources.displayMetrics.density; color = Color.CYAN }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 16f * resources.displayMetrics.scaledDensity; color = Color.WHITE
        setShadowLayer(4f, 0f, 0f, Color.BLACK) }
    private val path = Path()
    @Volatile private var tracks: List<Track> = emptyList()

    fun submit(t: List<Track>) { tracks = t; postInvalidateOnAnimation() } // any thread

    override fun onDraw(canvas: Canvas) {
        for (t in tracks) {
            when (t.kind) {
                ShapeKind.CIRCLE -> canvas.drawOval(t.box, stroke)
                else -> { path.rewind(); path.moveTo(t.pts[0], t.pts[1])
                    for (i in 2 until t.pts.size step 2) path.lineTo(t.pts[i], t.pts[i + 1])
                    path.close(); canvas.drawPath(path, stroke) }
            }
            canvas.drawText(t.label, t.box.left, t.box.top - 8f, text)  // text never mirrored
        }
    }
}
```

- **Mirroring**: with VIEW_REFERENCED / CoordinateTransform the matrix already mirrors front-camera points. Draw text un-mirrored at the mapped position; never `canvas.scale(-1,1)` the text. With manual mapping, `x' = viewWidth − x` after scaling (Option C, `mirror = true`).
- **FILL_CENTER**: scale = max(viewW/imgW, viewH/imgH), offset = (view − img·scale)/2, which can be negative (cropped). FIT_CENTER uses min and adds letterbox offsets.

### 5.2 Compose

Option 1 is the simplest and most reliable: `AndroidView { PreviewView }` plus a Compose `Canvas` overlay. Read detection state **inside the draw lambda**, so frames trigger only redraw, not recomposition:

```kotlin
val shapes by viewModel.shapes.collectAsStateWithLifecycle()   // StateFlow<List<Track>>, ≤30 Hz
Box(Modifier.fillMaxSize()) {
    AndroidView(factory = { PreviewView(it).apply { controller = cameraController } },
                modifier = Modifier.fillMaxSize())
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val stroke = Stroke(width = 3.dp.toPx())
        onDrawBehind { shapes.forEach { t -> drawRect(Color.Cyan, t.box.topLeftOffset(), t.box.sizeF(), style = stroke) } }
    })
}
```

Option 2: `androidx.camera:camera-compose:1.6.2` `CameraXViewfinder(surfaceRequest, coordinateTransformer = MutableCoordinateTransformer())`. It is native Compose, and 1.7 adds pinch-zoom and tap-to-focus. The coordinate transformer maps *Compose to surface* coordinates (for tap-to-focus), so overlays need the inverse matrix, or Option C math. Use it if the app is Compose-first; otherwise Option 1 is less work. ([camera releases](https://developer.android.com/jetpack/androidx/releases/camera))

The View overlay is marginally cheaper per frame. Compose is fine if drawing happens in the draw phase and the state list is immutable per frame.

### 5.3 Smoothing and tracking (anti-jitter)

**EMA per coordinate** (α 0.3–0.5). It is simple but lags fast motion. **One Euro filter** (Casiez et al., CHI 2012) adapts the cutoff to speed: low jitter when still, low lag when moving. It is the standard for AR overlays. https://gery.casiez.net/1euro/

```kotlin
class OneEuro(private val minCutoff: Double = 1.0, private val beta: Double = 0.007, private val dCutoff: Double = 1.0) {
    private var x: Double? = null; private var dx = 0.0; private var tPrev = 0L
    private fun alpha(cutoff: Double, dt: Double) = 1.0 / (1.0 + 1.0 / (2 * PI * cutoff * dt))
    fun filter(value: Double, tNanos: Long): Double {
        val prev = x ?: run { x = value; tPrev = tNanos; return value }
        val dt = ((tNanos - tPrev) / 1e9).coerceAtLeast(1e-3); tPrev = tNanos
        val a_d = alpha(dCutoff, dt); dx = a_d * ((value - prev) / dt) + (1 - a_d) * dx
        val a = alpha(minCutoff + beta * abs(dx), dt)
        return (a * value + (1 - a) * prev).also { x = it }
    }
}
```

Use `imageProxy.imageInfo.timestamp` (ns, monotonic) as `tNanos`.

**IoU tracker** for shapes, which have no detector-provided IDs (ML Kit faces and objects already carry `trackingId`). Use greedy matching on IoU > 0.3, plus hysteresis: show after 3 hits, keep for 5 missed frames, and set the label by majority vote over the last 8 frames.

```kotlin
data class Track(val id: Int, var box: RectF, var kind: ShapeKind, var hits: Int = 1, var misses: Int = 0,
                 val votes: ArrayDeque<ShapeKind> = ArrayDeque(), val fx: Array<OneEuro> = Array(4) { OneEuro() },
                 var pts: FloatArray = FloatArray(0), var label: String = "")

class IouTracker(private val minHits: Int = 3, private val maxMisses: Int = 5) {
    private val tracks = mutableListOf<Track>(); private var nextId = 0
    fun update(dets: List<Pair<RectF, ShapeKind>>, t: Long): List<Track> {
        val unmatched = dets.toMutableList()
        for (tr in tracks) {
            val best = unmatched.maxByOrNull { iou(tr.box, it.first) }
            if (best != null && iou(tr.box, best.first) > 0.3f) {
                unmatched.remove(best); tr.hits++; tr.misses = 0
                val b = best.first
                tr.box = RectF(tr.fx[0].filter(b.left.toDouble(), t).toFloat(), tr.fx[1].filter(b.top.toDouble(), t).toFloat(),
                               tr.fx[2].filter(b.right.toDouble(), t).toFloat(), tr.fx[3].filter(b.bottom.toDouble(), t).toFloat())
                tr.votes.addLast(best.second); if (tr.votes.size > 8) tr.votes.removeFirst()
                tr.kind = tr.votes.groupingBy { it }.eachCount().maxBy { it.value }.key
            } else tr.misses++
        }
        tracks.removeAll { it.misses > maxMisses }
        unmatched.forEach { tracks += Track(nextId++, it.first, it.second) }
        return tracks.filter { it.hits >= minHits }
    }
    private fun iou(a: RectF, b: RectF): Float {
        val i = RectF(); if (!i.setIntersect(a, b)) return 0f
        val inter = i.width() * i.height()
        return inter / (a.width() * a.height() + b.width() * b.height() - inter)
    }
}
```

Smooth in **view coordinates** after mapping. Reset the filters when the camera switches or the view resizes.

---

## 6. Performance checklist

1. **One active detector per mode.** Color mode runs only the patch sampler; Shape mode runs only contours; Face mode runs only ML Kit. Never stack all of them on every frame.
2. **KEEP_ONLY_LATEST + single-thread executor per pipeline.** Don't run analysis on the main thread. ML Kit's own threads are fine.
3. **Throttle by cost.**
   - Color patch: every frame (< 1 ms).
   - Contours: 15–30 Hz.
   - Hough / Palette / k-means: 2–10 Hz.
   - Implement it as `if (ts - lastTs < periodNs) { image.close(); return }`.
4. **Downscale early.** 640x480 analysis is plenty. Shapes use 320 px or less; Otsu/pure-Kotlin uses 160–240 px.
5. **Use the Y plane** for grayscale: wrap it zero-copy in a Mat. Avoid RGBA output and `toBitmap()` except for MediaPipe/Palette.
6. **No per-frame allocation**: reuse Mats, FloatArrays and Paths, and call `release()` on temporary Mats. JNI-backed Mats don't pressure the Java heap, so leaks are invisible until OOM.
7. **Don't enable** `setOutputImageRotationEnabled` (10–15 ms per frame). Map coordinates instead.
8. **PreviewView `PERFORMANCE` mode** (SurfaceView) for lower latency and power. Switch to `COMPATIBLE` only when you need view effects (CVD filter, §2.6) or animations.
9. **ML Kit**: FAST mode, `setMinFaceSize(0.15–0.2)`, contours off unless needed. Reuse one detector instance and `close()` it in `onDestroy`.
10. **Thermal adaptation**: `PowerManager.getThermalHeadroom(10)` (API 30+) / `addThermalStatusListener` (API 29+). Halve analysis rates at `THERMAL_STATUS_MODERATE`.
11. **APK size**:
    - AAB + `abiFilters`.
    - OpenCV is the big hit (+13.7 MB download / +35 MB install on arm64).
    - The bundled ML Kit face model is +6.9 MB; use unbundled if you target Play-services devices.
    - Verify 16 KB alignment for every native dependency before release.
12. **Measure**: Android Studio Profiler (CPU/System Trace) + `Trace.beginSection("shape")`. Log `analyze()` duration percentiles, and keep p95 below 33 ms for a 30 fps feel.

---

## 7. Recommended architecture

```
CameraController (LifecycleCameraController) ── PreviewView (FILL_CENTER, PERFORMANCE)
      │ setImageAnalysisAnalyzer(executor, ModeRouter)
      ▼
ModeRouter : ImageAnalysis.Analyzer (VIEW_REFERENCED; caches sensor->view Matrix)
  ├─ ColorPipeline   : YUV patch → linear mean → WB gains → LAB → ΔE00 name (XKCD/CSS) → EMA
  ├─ ShapePipeline   : Y plane → downscale → (pure-Kotlin | OpenCV) contours → classify → IoU+1€ tracker
  └─ FacePipeline    : MlKitAnalyzer(faceDetector [, objectDetector]) → trackingId-based smoothing
      ▼
StateFlow<OverlayState> (≤30 Hz) → OverlayView / Compose Canvas (draw-phase only)
```

`MlKitAnalyzer` is itself an Analyzer. Swap it in with `controller.setImageAnalysisAnalyzer(...)` when the mode changes, instead of nesting it.

---

## 8. Verification notes and sources

What I verified directly in this session:

- **CameraX** 1.6.2 stable / 1.7.0-rc02: the developer.android.com release notes page.
- **OpenCV** versions and dates: the Maven Central directory listing. For 5.0.0.1, I downloaded the AAR and inspected the native-lib sizes and the `classes.jar` API locations with `javap`.
- **Palette** 1.1.0: the release page.
- **ML Kit** versions: the official `googlesamples/mlkit` vision-quickstart `build.gradle` on GitHub, and ML Kit release notes as seen through search. developers.google.com was not reachable from this sandbox, so the ML Kit / MediaPipe doc pages were read through search snippets.
- **MediaPipe** 1.1.1 on Maven (2026-10-14): from search results. GitHub tags show v1.2.0 (Oct 28) and v1.2.2 (Nov 3), but I could not confirm these on Google Maven (maven.google.com was blocked). Check `https://maven.google.com/web/index.html#com.google.mediapipe:tasks-vision` before bumping.
- **The 478-landmark count** and the model URL come from MediaPipe docs and model card knowledge, not re-fetched in this session.

Sources:

- CameraX releases: https://developer.android.com/jetpack/androidx/releases/camera
- Image analysis guide: https://developer.android.com/media/camera/camerax/analyze
- ImageAnalysis.Builder: https://developer.android.com/reference/androidx/camera/core/ImageAnalysis.Builder
- ImageAnalysis.Analyzer (updateTransform / getTargetCoordinateSystem): https://developer.android.com/reference/androidx/camera/core/ImageAnalysis.Analyzer
- CoordinateTransform: https://developer.android.com/reference/androidx/camera/view/transform/CoordinateTransform
- ML Kit Analyzer guide: https://developer.android.com/media/camera/camerax/mlkitanalyzer
- CameraX-MLKit sample: https://github.com/android/camera-samples/tree/main/CameraX-MLKit
- Palette releases: https://developer.android.com/jetpack/androidx/releases/palette
- OpenCV Maven Central: https://repo1.maven.org/maven2/org/opencv/opencv/ · https://central.sonatype.com/artifact/org.opencv/opencv
- OpenCV 5.0.0 release: https://github.com/opencv/opencv/releases/tag/5.0.0
- OpenCV 16 KB issue (5.0.0.1 fix): https://github.com/opencv/opencv/issues/29375 · 4.12 crash: https://github.com/opencv/opencv/issues/27618
- OpenCV 4→5 migration: https://github.com/opencv/opencv/wiki/OpenCV-4-to-5-migration
- opencv-mobile: https://github.com/nihui/opencv-mobile
- ML Kit release notes: https://developers.google.com/ml-kit/release-notes
- ML Kit face detection Android: https://developers.google.com/ml-kit/vision/face-detection/android
- ML Kit face mesh: https://developers.google.com/ml-kit/vision/face-mesh-detection
- ML Kit quickstart build.gradle: https://github.com/googlesamples/mlkit/blob/master/android/vision-quickstart/app/build.gradle
- MediaPipe Face Landmarker Android: https://ai.google.dev/edge/mediapipe/solutions/vision/face_landmarker/android
- MediaPipe releases: https://github.com/google-ai-edge/mediapipe/releases
- MediaPipe samples (face_landmarker): https://github.com/google-ai-edge/mediapipe-samples/tree/main/examples/face_landmarker/android · perf issue: https://github.com/google-ai-edge/mediapipe-samples/issues/275
- CIEDE2000 (Sharma et al.) + test data: https://hajim.rochester.edu/ece/sites/gsharma/ciede2000/
- XKCD color survey names: https://xkcd.com/color/rgb/
- CSS named colors: https://www.w3.org/TR/css-color-4/#named-colors
- Machado et al. CVD simulation: https://www.inf.ufrgs.br/~oliveira/pubs_files/CVD_Simulation/CVD_Simulation.html
- One Euro filter: https://gery.casiez.net/1euro/
