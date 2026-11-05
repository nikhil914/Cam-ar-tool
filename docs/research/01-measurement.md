# 01 — Object Measurement on Android

**Project:** Real-World Magic AR Toolbox
**Topic:** Measuring real objects with the phone camera, with and without ARCore
**Research date:** 2026-11-05

**Method:** Web search plus direct reads of Maven Central metadata, GitHub release pages and the Android `CameraCharacteristics` reference. `developers.google.com` and a few academic hosts could not be fetched from the research sandbox. Claims about those pages come from search-result snippets and carry their URLs. Statements marked *(engineering estimate)* are my own derivations, not sourced numbers.

---

## 1. Executive summary

- Use **ARCore** where it is available. It is the only method that gives metric 3D points from a single phone camera in general scenes. In good conditions, expect about ±1–2.5 cm over 1 m.
- Make ARCore **optional** in the manifest. Give every device at least two fallbacks that need no ARCore:
  1. **Reference-object scaling:** a credit card, A4 sheet or coin seen through a homography. This is the most accurate fallback for flat objects, often better than 1–2 %.
  2. **Tilt + height trigonometry:** gravity sensor plus a known camera height. This gives distance and height of large objects, at about 3–10 %, and the error grows with distance.
- Add the **pinhole model with Camera2 intrinsics** and **ToF/DEPTH16** as opportunistic enhancers. Do not treat them as primary modes: intrinsics are often missing and ToF sensors are now rare.
- **Pinned versions as of 2026-11-05**, verified on Maven Central where noted:
  - `com.google.ar:core:1.57.0`
  - `io.github.sceneview:arsceneview:4.66.0` (Maven Central, last updated 2026-11-04; its POM depends on ARCore 1.57.0 and Compose BOM 2026.09.00)
  - Filament `com.google.android.filament:filament-android:1.77.3`
  - OpenCV `org.opencv:opencv:5.0.0`
- **Sceneform** is archived. Do not use it.

---

## 2. ARCore-based measurement

### 2.1 What ARCore provides

| Feature | What it gives a measuring app | Notes |
|---|---|---|
| Motion tracking (VIO) | Metric 6-DoF camera pose per frame | Scale comes from IMU fusion. The user must move the phone a little before tracking is good. |
| Plane detection | Horizontal and vertical `Plane` trackables with polygons | Best on textured surfaces. Fails or is slow on white walls, glass, glossy or dark surfaces. |
| Hit test (`Frame.hitTest(x, y)`) | `HitResult` with pose, `getDistance()` (metres from the ray origin) and trackable | Four hit types: **Depth, Plane, Point (feature point), Instant Placement**. [Hit test docs](https://Developers.google.com/ar/develop/hit-test) |
| Anchors | Points fixed to the world. ARCore updates them as its map improves. | Always measure between **anchors**, not raw poses, so endpoints stay put while tracking refines. |
| Depth API (`DepthMode.AUTOMATIC`) | Dense, smoothed depth image. Also enables **depth hit tests** on non-planar surfaces (`DepthPoint` trackables). | Needs no ToF sensor, but uses one when present. Max encoded range rose from 8.191 m to 65.535 m in ARCore 1.31. Practical density and accuracy fall off beyond about 20–30 m. [Depth changes](https://developers.google.com/ar/develop/depth/changes), [Geospatial Depth](https://developers.google.com/ar/develop/unity-arf/depth/geospatial-depth) |
| Raw Depth (`DepthMode.RAW_DEPTH_ONLY`) | Sparse but **more accurate** depth plus a per-pixel confidence image. Confidence 0 means no estimate. | Available on all Depth-capable devices. [Raw Depth codelab](https://codelabs.developers.google.com/codelabs/arcore-rawdepthapi), [Raw Depth guide](https://developers.google.com/ar/develop/unity-arf/depth/raw-depth) |
| Instant Placement | Immediate hit result at an *app-supplied approximate distance*. It is refined later. | **Not suitable for measuring** until its tracking method becomes `FULL_TRACKING`. [Instant Placement guide](https://developers.google.com/ar/develop/java/instant-placement/developer-guide) |
| Camera intrinsics (`Camera.getImageIntrinsics()` / `getTextureIntrinsics()`) | fx, fy, cx, cy for the frame ARCore delivers | Useful to reuse the same pinhole math as the non-AR path on `frame.acquireCameraImage()`. |
| Geospatial / Streetscape / Cloud Anchors | — | **Not relevant** to tabletop or room measurement. Skip them. |

ARCore 1.56.0 (Sep 2026) added methods that return depth directly as **float metres**. The release notes name them `AcquireDepthImageMeters` and `AcquireRawDepthImageMeters`. The same release made **API 37 ARCore's target SDK**, which manifest merging can impose on apps that do not set their own. Set `targetSdk` explicitly. ARCore 1.57.0 (16 Oct 2026) changed only sample build configurations. [ARCore Android SDK releases](https://github.com/google-ar/arcore-android-sdk/releases)

Do not confuse `com.google.ar:core` with **ARCore for Jetpack XR** (`androidx.xr.arcore`, 1.0.0 on 21 Oct 2026). That library targets Android XR headsets and devices, not the phone measuring use case. [Jetpack XR ARCore releases](https://developer.android.com/jetpack/androidx/releases/xr-arcore)

### 2.2 Device coverage

- Google keeps a certified-device list at [developers.google.com/ar/devices](https://developers.google.com/ar/devices). A device is "supported" only after it passes Google's certification. Support means compatibility, not active usage. [Tom's Guide](https://www.tomsguide.com/uk/us/google-arcore,news-25738.html), [ARCore blog](https://blog.google/products/arcore/arcore-augmented-reality-android-scale)
- Historical scale: about 250 M devices (2018), about 400 M (2019), and over 1 B Play Services for AR installs (Dec 2020). [Android Police](https://www.androidpolice.com/2020/12/15/googles-arcore-library-is-now-installed-on-1-billion-devices/), [Artillry brief](https://artillry.co/wp-content/uploads/2019/05/ARCore-Reaches-400-Million-Devices.pdf)
- The device page states: **"As of October 2025, over 87% of active devices support the Depth API"** (via search snippet of [the device list](https://developers.google.com/ar/devices)).
- **Practical gaps:**
  - Cheap Android Go devices.
  - Devices without Google Play services, such as Huawei after 2019 and many China-market phones, AOSP builds and some tablets.
  - Emulators.
  - Uncertified models.

  This is why the app must ship with non-ARCore fallbacks.
- **Runtime check:** call `ArCoreApk.getInstance().checkAvailability(context)`. Then call `requestInstall()` to install or update *Google Play Services for AR*. Before turning depth on, call `session.isDepthModeSupported(Config.DepthMode.AUTOMATIC / RAW_DEPTH_ONLY)`.

Manifest for an "AR optional" app:

```xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-feature android:name="android.hardware.camera.ar" android:required="false" />
<application>
    <meta-data android:name="com.google.ar.core" android:value="optional" />
</application>
```

### 2.3 Rendering stack: Sceneform, SceneView, Filament

- **Sceneform:** Google archived the official repository. Google's README says 1.15.0 (or 1.17.1, which is identical) still works, and warns not to use 1.17.0. The ARCore Depth API (1.18+) never worked with Sceneform. **Do not use it for a new app.** [google-ar/sceneform-android-sdk](https://www.github.com/google-ar/sceneform-android-sdk), [SceneView/sceneform-android fork](https://www.github.com/SceneView/sceneform-android/releases)
- **SceneView** (`io.github.sceneview:sceneview` and `io.github.sceneview:arsceneview`) is the maintained successor. It is built on Filament and is Compose-first.
  - **Latest on Maven Central: 4.66.0**, last updated 2026-11-04. The `arsceneview-4.66.0` POM depends on `com.google.ar:core:1.57.0`, Compose BOM `2026.09.00` and Kotlin stdlib `2.4.21`.
  - v4.64.0 (31 Oct 2026) shipped a guarded gesture listener on `ARSceneView`.
  - It also added measuring-adjacent APIs: `ModelNode.worldSize` and `worldBoundingBox` in metres, `PlacementSize.RealWorld` / `FitInto`, and an oriented-box scan-measure demo with locale-based imperial or metric units.
  - Sources: [Maven Central metadata](https://repo1.maven.org/maven2/io/github/sceneview/arsceneview/maven-metadata.xml), [v4.64.0 release](https://github.com/sceneview/sceneview/releases/tag/v4.64.0), [docs](https://sceneview.github.io/docs/)
  - Mirrors such as mvnrepository and libraries.io show stale versions (4.52, 4.38, 3.x). Pin from Maven Central.
- **Filament** (`com.google.android.filament:filament-android`): **1.77.3** on Maven Central, updated 2026-10-08. SceneView already brings in a matching Filament and gltfio version, so do not add your own Filament version alongside it. [Filament release notes](https://www.github.com/google/filament/blob/main/RELEASE_NOTES.md)

**Recommendation:**
- ARCore *requires* drawing the camera feed from an external OES GL texture, so a GL renderer is unavoidable on the AR path.
- Use `ARScene { }` from arsceneview 4.66.0 for camera background, plane rendering and anchors.
- Draw measurement lines, labels and crosshair in a **Compose `Canvas` overlay**. Project anchor world positions to screen with the view and projection matrices. This keeps the overlay code identical between AR and non-AR modes.
- Adding 3D line meshes is optional polish.

### 2.4 How Google's Measure app worked, and what it achieved

- Measure began as a **Project Tango** app. It moved to ARCore phones in 2018. [9to5Google guide](https://9to5google.com/guides/google-measure/), [Lowyat](https://lowyat.net/2021/241446/google-kills-its-ar-measure-app-three-years-after-project-tango)
- **UX:**
  - Move the phone so ARCore can find surfaces.
  - A reticle dot sits at screen centre and is continuously hit-tested against planes and feature points.
  - Tap **+** to drop the first anchor.
  - A live "rubber-band" line and length follow the reticle.
  - Tap again to fix the second point.
  - Chained segments give perimeter, plus a height mode on vertical planes.
- **Reported accuracy (hands-on reviews, not controlled studies):**
  - Margin of about **±2 cm** [Xataka Android](https://www.xatakandroid.com/aplicaciones-android/mide-distancias-precision-arcore-google-measure); one test read 88 cm against a true 86.5 cm.
  - Another review gave **−2.5 to +2.5 cm** [Inquirer](https://technology.inquirer.net/76830/google-ar-measure-app-turns-android-phones-into-virtual-measuring-tapes).
  - An A4 long edge read **29 cm ±1 cm against a true 29.7 cm** [PC-WELT](https://www.pcwelt.de/article/1173624/laengen-und-flaechen-mit-dem-smartphone-messen.html).
  - Some reviews reported large misses, for example on a door width [Olhar Digital](https://olhardigital.com.br/2018/06/25/dicas-e-tutoriais/fita-metrica-como-usar-o-app-measure-para-tirar-medidas-usando-o-smartphone/).
- **Sunset:** Google ended support in **June 2021** ("no longer able to support ongoing maintenance") and removed the app from Play for new users. Reviews had cited stability problems and incorrect measurements. [9to5Google](https://9to5google.com/2021/06/08/google-measure-ar-app-sunset/), [Engadget](https://www.engadget.com/google-ends-support-augmented-reality-measure-app-075038678.html), [Android Central](https://androidcentral.com/rip-google-measure-short-term-solution-long-term-problem)

**Lessons:**
1. Show uncertainty: round sensibly, show "±".
2. Guide the user to scan before measuring.
3. Refuse to measure while `TrackingState != TRACKING` or on Instant Placement hits.
4. Prefer anchors attached to planes.

### 2.5 Accuracy literature (broader AR tracking)

- **ARKit/LiDAR distance estimation:** mean error about 0.5 cm at 2 m and 1.4 cm at 1 m (ARKit back camera). [PMC10939328](https://pmc.ncbi.nlm.nih.gov/articles/PMC10939328/)
  This is iOS. ARCore phones without depth hardware should be expected to be somewhat worse.
- **Hologram drift study (ARCore vs ARKit):** 95 % of cases within 0.4 cm drift. Neither platform was uniformly better. [arXiv 2109.14757](https://arxiv.org/pdf/2109.14757)
- **Industrial localization:** an average drift of about 17 m per 120 m and **scale error up to 14.4 cm/m** in dynamic environments, with ARCore worst. [SciTePress 2020](https://www.scitepress.org/Papers/2020/89899/89899.pdf)
  This is the worst case for long walks. Short tabletop measurements do not hit this.
- **Indoor tracking benchmark across popular devices:** [Sensors 22(14):5382](https://www.mdpi.com/1424-8220/22/14/5382).

**Planning numbers for ARCore** *(engineering estimate, consistent with the sources above)*:

| Condition | Expected error |
|---|---|
| 0.2–1 m, textured surface, good light | ±0.5–2 cm |
| 1–3 m | ±1–3 % |
| More than 5 m, textureless surface, low light, or fast motion | 5–10 %+ |

### 2.6 ARCore error sources and mitigations

| Source | Mitigation |
|---|---|
| Poor initial scale or tracking | Show a "move phone slowly" coach until planes are found. Block measuring before then. |
| Endpoint placement (finger occludes, wrong pixel) | Use a centre crosshair plus a magnifier loupe. Snap to plane edges and corners. |
| Hit on noisy feature point instead of plane | Prefer hit types: `Plane` (pose in polygon), then `DepthPoint` with high confidence, then `Point` with `ORIENTATION` mode. Never accept `InstantPlacementPoint` unless it is in `FULL_TRACKING`. |
| Anchor drift over time | Recompute length every frame from the current anchor poses. Finish measurements quickly. |
| Textureless or reflective surfaces | Enable the Depth API. Warn the user. Offer the reference-object fallback. |
| Measuring height or off-plane points | Use a vertical plane hit, or a "height" mode: a vertical ray from the base anchor intersected with the screen ray. |

---

## 3. Non-ARCore fallbacks

These all run on a plain **CameraX** pipeline: `Preview` plus `ImageAnalysis`. The same pipeline serves the colour-detection and shape-highlighting features.

### 3.1 Reference-object scaling (recommended primary fallback)

Known standard dimensions:

| Object | Size | Notes |
|---|---|---|
| ISO/IEC 7810 **ID-1** card (credit, debit, ID, loyalty card) | **85.60 × 53.98 mm**, corner radius 3.18 mm | The best reference: rigid, flat, high contrast, aspect ratio 1.586. |
| **A4** paper (ISO 216) | **210 × 297 mm** | Large, so it reduces relative corner error. It bends, so tell the user to flatten it. US Letter is 215.9 × 279.4 mm. |
| Coins | 1 € = 23.25 mm, 2 € = 25.75 mm, US quarter = 24.26 mm, US penny = 19.05 mm, UK £1 = 23.43 mm | A circle gives scale but no orientation. It needs a fronto-parallel shot. Coin size depends on region, so let the user pick the coin. |
| ArUco / AprilTag marker printed at a known size | User-defined (for example 50 mm) | Robust automatic detection and full pose. See §3.6. |

**Method A — simple ratio (fronto-parallel only):**

```
scale [mm/px] = L_ref_mm / L_ref_px
L_obj_mm      = L_obj_px * scale
```

This is valid only if the camera looks straight at the plane and the object lies in the same plane as the reference. Perspective tilt of θ shortens lengths by cos θ, about 1.5 % at 10°.

**Method B — homography (recommended):** detect or let the user drag the reference's 4 corners `p_i = (u_i, v_i)` in the image. Map them to metric plane coordinates:

```
P_0 = (0, 0)   P_1 = (85.60, 0)   P_2 = (85.60, 53.98)   P_3 = (0, 53.98)   [mm]
```

Solve for the 3×3 homography `H` with `s·[X Y 1]^T = H·[u v 1]^T`, 8 degrees of freedom. Use the DLT on 4 points: OpenCV `Imgproc.getPerspectiveTransform` or `Calib3d.findHomography`.

Any image point `q` that lies **on the same plane** maps to metric coordinates:

```
[X' Y' W']^T = H · [u v 1]^T
X = X'/W' ,  Y = Y'/W'
length = sqrt((X_a − X_b)^2 + (Y_a − Y_b)^2)       (mm)
```

This removes perspective, so the phone may be tilted. The method also gives areas, by applying the shoelace formula to mapped polygon points.

Before doing the DLT, undistort the corners with `LENS_DISTORTION` (§3.2) if it is available. Wide lenses have 1–3 % barrel distortion near the edges *(engineering estimate)*.

**Error sources and expected accuracy:**

- **Corner localization:** with σ ≈ 1 px corner noise and a card spanning N px, relative error is about √2·σ/N. A card 400 px wide gives about 0.35 %. Refine corners with `Imgproc.cornerSubPix`.
- **Out-of-plane error:** the object's top surface sits higher than the card plane. A point at height h above the plane, viewed from distance Z, is misplaced by a factor of about h/Z. For example, a 3 cm thick box viewed from 30 cm reads about 10 % too large on its top face. Tell users to place the card **on the same face** they are measuring. Alternatively, use Method C with intrinsics.
- **Extrapolating far beyond the card:** homography error grows outside the card's convex hull. A4 is better than a card for large objects.
- **Card detection failures:** rounded corners, card colour similar to the table, glare. Always let the user correct the corners manually with draggable handles and a loupe.
- **Expected overall error** *(engineering estimate)*: 0.5–2 % for flat objects coplanar with the reference within about 3× the reference size. It grows to 5 %+ with off-plane geometry.

**Method C — card pose with intrinsics:** if K is known, `Calib3d.solvePnP` on the 4 card corners (with `SOLVEPNP_IPPE` for planar targets) gives rotation R and translation t. That gives the camera-to-plane distance and plane normal. Any ray `K⁻¹·[u v 1]^T` can then be intersected with **other** planes, such as a plane parallel to the card at a user-given offset. Distance-to-card also feeds §3.2.

### 3.2 Pinhole model with Camera2 intrinsics

**Projection:** a camera-space point (X, Y, Z) with Z > 0 forward maps to pixel coordinates:

```
u = f_x · X/Z + s · Y/Z + c_x
v = f_y · Y/Z + c_y
```

Inverse, for a known depth Z:

```
X = (u − c_x) · Z / f_x
Y = (v − c_y) · Z / f_y
```

**Size of a fronto-parallel object at known distance Z:**

```
W_real = w_px · Z / f_x            H_real = h_px · Z / f_y
```

**Distance to an object of known size:**

```
Z = f_x · W_real / w_px
```

This works for faces, cards, doors and similar objects of known size.

**Getting the intrinsics on Android:**

1. **`CameraCharacteristics.LENS_INTRINSIC_CALIBRATION`** (API 23+): `float[5] = [f_x, f_y, c_x, c_y, s]`, in pixels.
   - Coordinates are in the **`SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE`** frame.
   - Lens distortion must be applied, then converted to `ACTIVE_ARRAY_SIZE` coordinates, for processed (non-RAW) buffers.
   - Pixel (x, y) has its centre at (x+0.5, y+0.5).
   - Source: [Android CameraCharacteristics reference](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics#LENS_INTRINSIC_CALIBRATION)
   - It is optional. Many devices return `null` or zeros, so always check.
2. **`LENS_DISTORTION`** (API 28+): Brown–Conrady `[κ1, κ2, κ3, κ4, κ5]`, with radial terms κ1–κ3 and tangential terms κ4 and κ5. The correction runs in coordinates centred at (c_x, c_y) and normalised by the focal terms ([same reference](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics#LENS_DISTORTION)):
   ```
   x_c = x_i(1 + κ1 r² + κ2 r⁴ + κ3 r⁶) + κ4(2 x_i y_i) + κ5(r² + 2 x_i²)
   y_c = y_i(1 + κ1 r² + κ2 r⁴ + κ3 r⁶) + κ5(2 x_i y_i) + κ4(r² + 2 y_i²)
   ```
3. **Fallback from physical specs:**
   - `LENS_INFO_AVAILABLE_FOCAL_LENGTHS` gives focal lengths in **mm**, usually one value.
   - `SENSOR_INFO_PHYSICAL_SIZE` gives the **full pixel array** size in mm (`SizeF`).
   - `SENSOR_INFO_PIXEL_ARRAY_SIZE` gives the full pixel array size in px.
   - `SENSOR_INFO_ACTIVE_ARRAY_SIZE` gives the active area (`Rect`).

   ```
   pixelPitch_x [mm/px] = physicalWidth_mm / pixelArrayWidth_px
   f_x(active px)       = f_mm / pixelPitch_x
   c_x ≈ activeWidth/2 ,  c_y ≈ activeHeight/2
   ```
   This ignores manufacturing offsets of the principal point, which are usually only a few pixels. It also ignores distortion. Expect about 1–3 % focal error *(engineering estimate)*.
4. **ARCore path:** `frame.camera.imageIntrinsics` already accounts for ARCore's CPU image resolution.

**Mapping to the analysis buffer.** This step is critical and often wrong. CameraX `ImageAnalysis` output, such as 1280×720, is the active array **scaled and possibly cropped** to the stream aspect ratio, then rotated by `imageInfo.rotationDegrees`. For a centre crop:

```
k     = min(activeW / bufW, activeH / bufH)              // active px per buffer px
cropX = (activeW − bufW·k)/2 ,  cropY = (activeH − bufH·k)/2
f_x'  = f_x / k ,  f_y' = f_y / k
c_x'  = (c_x − activeLeft − cropX)/k ,  c_y' = (c_y − activeTop − cropY)/k
```

After that, swap axes for a 90° or 270° rotation. Also account for digital zoom, `SCALER_CROP_REGION` and `CONTROL_ZOOM_RATIO`. If the user zooms, intrinsics scale with the zoom ratio. Logical multi-cameras can switch physical lenses on zoom, so lock to one physical camera or disable zoom in measure mode.

Mapping UI taps to buffer pixels: use `PreviewView`'s `OutputTransform` / `CoordinateTransform` from `androidx.camera.view.transform`.

**The unknown is Z.** A single camera cannot know depth, so the pinhole model alone needs one of these:

- a known object size (§3.1),
- a known distance (the user types it, or a "hold the phone 30 cm away" guide),
- focus distance (below),
- ToF depth (§3.5),
- ARCore depth,
- tilt geometry (§3.4).

**Focus distance as a depth hint:** `CaptureResult.LENS_FOCUS_DISTANCE` is in **diopters** (1/m), so `Z ≈ 1 / focusDistance`. This holds only when `LENS_INFO_FOCUS_DISTANCE_CALIBRATION` is `APPROXIMATE` or `CALIBRATED`. On `UNCALIBRATED` devices the units are not physical. 0 means infinity. `LENS_INFO_MINIMUM_FOCUS_DISTANCE` is the nearest focus. [CameraCharacteristics](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics#LENS_INFO_FOCUS_DISTANCE_CALIBRATION)

Accuracy *(engineering estimate)*:
- Depth of field and autofocus hysteresis give roughly ±10–20 % at 20–50 cm.
- Beyond about 1.5 m the result is useless, because diopter steps become tiny.
- Use it only as a rough hint or a sanity check, never as the primary measurement.
- Trigger a tap-to-focus metering point on the object first, then read the converged value once `CONTROL_AF_STATE == FOCUSED_LOCKED`.

### 3.3 Two-image or "move the phone" methods (optional)

Structure-from-motion with IMU scale is essentially rebuilding ARCore. This is not worth it for an MVP.

Monocular depth networks (MiDaS, Depth Anything class) produce **relative** depth. They still need a metric anchor such as a reference object or tilt geometry. They are a possible v2 add-on, not an MVP item.

### 3.4 Phone tilt + known camera height (Smart Measure style)

**How Smart Measure works:**
- The user stands still and holds the phone at a known height. The default is 4.9 ft (about 1.5 m) and is editable.
- They aim the crosshair at the **base** of the target on the ground. The app computes distance from the tilt angle.
- They aim at the **top** of the target. The app computes height.
- Stated working range is 1–50 m. Reviewers saw errors from a few inches up to about 2 ft.
- Sources: [MakeTechEasier](https://maketecheasier.com/android-all-in-one-measuring-tool/), [AppFollow listing](https://apps.appfollow.io/android/smart-measure/kr.sira.measure?country=us), [AndroidAyuda](https://en.androidayuda.com/?p=357128)

**Geometry.** Assume the ground is flat and level, and the camera optical centre is at height `h` above the ground.

- **Depression angle** α = angle of the line of sight **below** horizontal when aiming at the base:
  ```
  D = h / tan(α)                     (horizontal distance to the base)
  ```
- **Top of object:** aim at the top. The elevation angle β is positive above horizontal and negative below:
  ```
  H_obj = h + D · tan(β)
  ```
- **Width or length at the same distance:** take two bearings or use the pinhole model, `W = w_px · R / f_x`, where `R = sqrt(D² + h²)` is the slant range.

**Angle from the gravity sensor.** Use Android `TYPE_GRAVITY`, or a low-pass-filtered `TYPE_ACCELEROMETER`. These give `g = (g_x, g_y, g_z)` in device coordinates. At rest the vector points **up**: a phone lying flat face-up reads (0, 0, +9.81). The back camera looks along device **−Z**.

```
sin(α_axis) = g_z / |g|            // α_axis > 0  ⇒ optical axis points below horizontal
```

Check: phone flat face-up gives g_z = |g|, so α = 90° and the camera points at the floor. Phone upright in portrait gives g_z = 0, so α = 0.

**Off-centre pixel correction.** This lets the user tap a point instead of moving a crosshair. Rotate the pixel ray `K⁻¹[u v 1]^T` into the gravity frame and take its angle to the horizontal plane. In portrait with negligible roll, a simple approximation is:

```
α_pixel ≈ α_axis + atan((v − c_y) / f_y)        // v grows downward
```

**Error sensitivity.** This is why the method degrades with range. Differentiate `D = h / tan α`:

```
∂D/∂α = −h / sin²α            ∂D/∂h = 1/tan α = D/h   (relative: ΔD/D = Δh/h)
```

Worked example *(engineering estimate)* with h = 1.50 m and 1° of angle error (0.01745 rad):

| D | α | ΔD from 1° error |
|---|---|---|
| 2 m | 36.9° | ±0.073 m (3.6 %) |
| 5 m | 16.7° | ±0.32 m (6.3 %) |
| 10 m | 8.5° | ±1.19 m (12 %) |

A 5 cm error in h gives a 3.3 % distance error at any range.

**Other error sources:**
- Sloped ground.
- The user's height estimate, plus the arm/eye offset.
- Sensor bias. Calibrate by laying the phone flat and storing the offset.
- Hand tremor. Average 0.5 s of gravity samples and show a stability indicator.
- Camera tilt from vertical holding versus where the lens actually sits.

**Expected error** *(engineering estimate)*: 3–6 % from 2 to 5 m, 10 % or more beyond 10 m.

### 3.5 ToF / hardware depth (DEPTH16)

- Camera2 exposes depth cameras that advertise `REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT` and stream `ImageFormat.DEPTH16`, and optionally `DEPTH_POINT_CLOUD`.
- `DEPTH_DEPTH_IS_EXCLUSIVE` says whether depth can stream alongside colour. [CameraCharacteristics](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics), [Zebra ToF guide](https://developer.zebra.com/blog/using-time-flight-tof-sensor-capture-depth-data)
- **DEPTH16 format:** each 16-bit sample has the low 13 bits = range in **mm** and the high 3 bits = confidence. Confidence 0 means 100 %; otherwise confidence = (c−1)/7.
- Depth cameras are often a separate camera ID that exposes only DEPTH16 (no JPEG). They have their own intrinsics and a `LENS_POSE_*` extrinsic relative to the main camera. [Samsung dev forum](https://forum.developer.samsung.com/t/access-to-tof-camera-depth-data-while-taking-pictures-note-10-camera2-api/2054)
- **Market reality:** Samsung dropped ToF after the S20 and Note10+ generation. It cited low user interest and said software could do some of the work. Most 2022+ Android flagships have no third-party-accessible ToF. Some OEMs do not expose ToF to apps at all. [iMore](https://imore.com/samsung-might-be-about-ditch-time-flight-sensors-future-phones), [PhoneArena](https://www.phonearena.com/news/First-Samsung-Galaxy-S22-leak-says-Time-of-Flight-ToF-camera-unlikely_id131529)
- **Recommendation:** do not build a dedicated ToF mode. When ARCore is present it uses ToF automatically through the Depth API. A raw DEPTH16 probe is a low-priority "lab" feature.

### 3.6 ArUco markers via OpenCV

- **Dependency:** `implementation("org.opencv:opencv:5.0.0")` from Maven Central, an AAR with Gradle metadata. 4.12.0 and 4.14.0 are also published. [Sonatype](https://central.sonatype.com/artifact/org.opencv/opencv), [OpenCV Android distribution](https://www.opencv.ai/blog/opencv-for-android-distribution)
- **API:** since 4.7, ArUco lives in the main `objdetect` module as `org.opencv.objdetect.ArucoDetector`, with `Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50)`. The OpenCV 5.0 docs still list `aruco_detector.hpp`, `aruco_board.hpp` and `aruco_dictionary.hpp` under objdetect. [OpenCV 5 objdetect tutorials](https://docs.opencv.org/5.0/tutorials/objdetect/table_of_content_objdetect.html), [5.x headers](https://docs.opencv.org/5.x/dir_ce54f0d335b65079d3aced25a66762dc.html)
  The Java binding name has not been confirmed in the 5.0 AAR. Verify it with a smoke test before committing.
- **Use:** ship a printable PDF with one 50 mm marker. Detection gives 4 sub-pixel corners plus an ID, which is more robust than card contours. The same homography and `solvePnP` math as §3.1 then applies.
  - With a ChArUco board, the app can even **calibrate intrinsics** on devices that lack `LENS_INTRINSIC_CALIBRATION`. Store K per device model.
- **Size cost:** the full OpenCV AAR adds roughly 20–40 MB per ABI *(engineering estimate)*. Use ABI splits or App Bundles. If ArUco is the only use, consider a lighter detector (AprilTag C library via NDK). For an MVP, OpenCV is worth it, because shape detection (squares and circles) also needs `findContours`, `approxPolyDP` and `HoughCircles`.

---

## 4. Accuracy summary

| Method | Needs | Typical error *(est. + sources above)* | Best for | Main error sources |
|---|---|---|---|---|
| ARCore plane/depth hits | ARCore device, textured scene | ±1–2.5 cm at ≤1 m; 1–3 % to 3 m | Anything, including 3D, rooms and furniture | Tracking init, textureless surfaces, drift, endpoint placement |
| ARCore + Raw Depth | Depth-capable device (87 %+ of active ARCore devices) | Similar, better on non-planar objects | Curved or irregular objects | Low-confidence pixels, edges, range beyond 5 m |
| Reference card or A4 homography | Any camera | 0.5–2 % coplanar | Flat objects, desk items, paper, screens | Off-plane height, corner detection, distortion |
| ArUco marker | Printed marker + OpenCV | 0.3–1 % coplanar | Repeatable precision | Print scale wrong, marker not flat |
| Pinhole + known distance | Intrinsics or specs | 2–5 % (dominated by distance error) | Objects at a fixed rig distance | Distance guess, distortion, zoom/crop mapping |
| Focus distance | AF calibration APPROXIMATE/CALIBRATED | 10–20 % under 1 m, useless beyond 1.5 m | Rough hint only | DoF, AF hysteresis, uncalibrated modules |
| Tilt + height | Gravity sensor | 3–6 % at 2–5 m, 10 %+ beyond 10 m | Trees, buildings, room distances | Ground slope, h estimate, angle noise |
| ToF DEPTH16 | Rare hardware | ±1–2 % under 3 m | — (let ARCore use it) | Multipath, IR-absorbing or dark surfaces, sunlight |

---

## 5. UX patterns

1. **Centre crosshair plus live readout.** Hit-test, or map the ray, at screen centre every frame. Show a reticle that changes state:
   - grey: no surface
   - white ring: surface found
   - filled: snapped to a corner or edge

   Tapping anywhere commits the crosshair point. This avoids finger occlusion. The pattern comes from Google Measure and Apple Measure.
2. **Tap-points mode** for photo or reference modes. Freeze the frame so the user measures on a still image, which removes hand shake. Add draggable handles, a **magnifier loupe** at 2–3× above the finger, and long-press to nudge.
3. **Snapping:**
   - AR: plane polygon edges, plane-plane intersection lines, and existing endpoints within about 1 cm or 20 dp.
   - 2D: card or shape corners from `approxPolyDP`, and Harris or Shi-Tomasi corners within 15–20 dp.
   - Axis-lock when within about 3° of horizontal or vertical (gravity-aligned).
4. **Coaching overlay:** "Move your phone slowly to detect surfaces" (AR); "Place a card flat next to the object" (reference mode); "Hold phone at eye level, aim at the base" (tilt mode). Show a tracking-quality badge.
5. **Units:** metric or imperial follows the locale by default, with a toggle (cm, mm, m, in, ft-in fractions to 1/8 in). Round to the method's precision: show 23.4 cm, never 23.4172 cm. Optionally show "±1 cm".
6. **Result types:** segment length, polyline perimeter, rectangle area (W×H), height-from-floor, and distance-to-surface (crosshair range from `HitResult.getDistance()`).
7. **Freeze and share:** capture the camera frame plus the overlay to an image with labels.
8. **Honesty:** gate low-confidence states. Examples: "Tracking limited — results may be inaccurate", or a homography whose aspect ratio does not match the card's 1.586 by more than 5 %.
9. **Mode chooser:** auto-select the best available method, but let the user switch: AR → Reference object → Tilt/height → Manual (known distance).

---

## 6. Recommended MVP architecture

```
:core (pure Kotlin, unit-tested)          :app (Android)
  geometry/                                 capability/CapabilityProbe
    Vec2, Vec3, Mat3, Homography (DLT)      camera/CameraXSession (Preview+ImageAnalysis)
    Pinhole(Intrinsics), Distortion         ar/ArSessionController (SceneView ARScene)
    TiltHeight                              measure/
  measure/                                    ArMeasurer          : Measurer
    Measurer (interface)                      ReferenceMeasurer   : Measurer (OpenCV)
    Measurement(value, unit, sigma, method)   TiltHeightMeasurer  : Measurer (SensorManager)
    Units / formatting                        KnownDistanceMeasurer
                                            ui/ MeasureScreen (Compose) + OverlayCanvas
```

1. **`CapabilityProbe`**, run at startup:
   - ARCore availability: `ArCoreApk.checkAvailability`.
   - Depth support.
   - Intrinsics present: `LENS_INTRINSIC_CALIBRATION != null && fx > 0`.
   - Focus calibration level.
   - Gravity sensor present.
   - Depth camera present.

   It produces an ordered `List<MeasureMode>`.
2. **Two camera owners, never at the same time.** ARCore owns the camera in AR mode. CameraX owns it otherwise. Switching modes tears down one and starts the other. ARCore's *Shared Camera* API exists but adds complexity, so skip it for the MVP.

   The colour and shape features can take frames from either source:
   - CameraX `ImageProxy`
   - ARCore `frame.acquireCameraImage()` (YUV_420_888)

   Define a `FrameSource` abstraction that emits `(yuv, intrinsicsForThisBuffer, rotation, timestamp)`.
3. **One overlay layer.** A Compose `Canvas` draws points, lines, labels and the crosshair in **view coordinates**. Each measurer converts its internal points (world or plane mm) to view coordinates:
   - AR: project with `camera.getViewMatrix()` and `getProjectionMatrix()`.
   - 2D: use the buffer→view `CoordinateTransform`.
4. **`Measurement` carries an uncertainty** (`sigma`). The UI uses it for rounding and to show "±".
5. **The geometry is pure Kotlin in `:core`.** It has no Android dependencies, so it can be JVM unit-tested with synthetic projections. OpenCV is used only for detection (contours, ArUco, subpixel) and is optional for the DLT.
6. **Persistence:** per-device calibration in DataStore: gravity bias, user eye height, and optional ChArUco intrinsics keyed by `Build.MODEL` + cameraId.

**MVP scope order:**
1. Reference card (manual corners + auto-detect) with homography.
2. ARCore two-point and polyline measurement.
3. Tilt/height.
4. Known-distance pinhole.
5. ArUco and depth-hit enhancements.

**Gradle snippet (versions verified on Maven Central 2026-11-05):**

```kotlin
dependencies {
    implementation("com.google.ar:core:1.57.0")
    implementation("io.github.sceneview:arsceneview:4.66.0")   // brings Filament/gltfio
    implementation("org.opencv:opencv:5.0.0")                  // verify ArucoDetector binding; 4.12.0 fallback
    implementation("androidx.camera:camera-camera2:<current>")
    implementation("androidx.camera:camera-lifecycle:<current>")
    implementation("androidx.camera:camera-view:<current>")
}
```

---

## 7. Kotlin code sketches

### 7.1 Core types and units

```kotlin
data class Vec2(val x: Double, val y: Double) {
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    fun norm() = kotlin.math.hypot(x, y)
}
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    fun norm() = kotlin.math.sqrt(x * x + y * y + z * z)
}

enum class Method { ARCORE, REFERENCE, TILT, PINHOLE }
data class Measurement(val meters: Double, val sigmaMeters: Double, val method: Method)

fun Measurement.format(imperial: Boolean): String {
    if (imperial) {
        val inches = meters / 0.0254
        return if (inches < 36) "%.1f in".format(inches)
        else "%d ft %.0f in".format((inches / 12).toInt(), inches % 12)
    }
    return when {
        meters < 0.10 -> "%.0f mm".format(meters * 1000)
        meters < 2.0  -> "%.1f cm".format(meters * 100)
        else          -> "%.2f m".format(meters)
    }
}
```

### 7.2 ARCore: two-point measurement with anchors

```kotlin
fun bestHit(frame: Frame, x: Float, y: Float): HitResult? =
    frame.hitTest(x, y).firstOrNull { hit ->
        when (val t = hit.trackable) {
            is Plane -> t.isPoseInPolygon(hit.hitPose) && t.trackingState == TrackingState.TRACKING
            is DepthPoint -> true                       // requires DepthMode enabled
            is Point -> t.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
            is InstantPlacementPoint -> false           // never measure on estimated depth
            else -> false
        }
    }

class ArTwoPoint {
    private val anchors = mutableListOf<Anchor>()

    fun addPoint(frame: Frame, cx: Float, cy: Float): Boolean {
        if (frame.camera.trackingState != TrackingState.TRACKING) return false
        val hit = bestHit(frame, cx, cy) ?: return false
        anchors += hit.createAnchor()
        return true
    }

    /** Recompute each frame: anchors are refined by ARCore over time. */
    fun currentLength(): Measurement? {
        if (anchors.size < 2) return null
        val a = anchors[anchors.size - 2].pose
        val b = anchors.last().pose
        val d = Vec3((a.tx() - b.tx()).toDouble(), (a.ty() - b.ty()).toDouble(),
                     (a.tz() - b.tz()).toDouble()).norm()
        val sigma = 0.01 + 0.015 * d          // planning model: 1 cm + 1.5 %
        return Measurement(d, sigma, Method.ARCORE)
    }
}

/** World point -> view pixel for the Compose overlay. */
fun projectToView(cam: com.google.ar.core.Camera, p: FloatArray, viewW: Int, viewH: Int): Vec2? {
    val view = FloatArray(16); val proj = FloatArray(16); val vp = FloatArray(16)
    cam.getViewMatrix(view, 0); cam.getProjectionMatrix(proj, 0, 0.05f, 100f)
    android.opengl.Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
    val clip = FloatArray(4)
    android.opengl.Matrix.multiplyMV(clip, 0, vp, 0, floatArrayOf(p[0], p[1], p[2], 1f), 0)
    if (clip[3] <= 0f) return null                     // behind camera
    val ndcX = clip[0] / clip[3]; val ndcY = clip[1] / clip[3]
    return Vec2(((ndcX + 1) / 2 * viewW).toDouble(), ((1 - ndcY) / 2 * viewH).toDouble())
}

fun configureSession(session: Session) {
    val cfg = session.config.apply {
        planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
        depthMode = if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
            Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
        instantPlacementMode = Config.InstantPlacementMode.DISABLED
        focusMode = Config.FocusMode.AUTO
    }
    session.configure(cfg)
}
```

### 7.3 Homography (DLT) with a reference card, pure Kotlin

```kotlin
object RefObjects {
    val ID1_CARD_MM = 85.60 to 53.98
    val A4_MM = 297.0 to 210.0
}

/** 3x3 row-major homography mapping image px -> plane mm. */
class Homography(private val h: DoubleArray) {
    fun map(p: Vec2): Vec2 {
        val w = h[6] * p.x + h[7] * p.y + h[8]
        return Vec2((h[0] * p.x + h[1] * p.y + h[2]) / w, (h[3] * p.x + h[4] * p.y + h[5]) / w)
    }

    companion object {
        /** Exact solution from 4 correspondences (h33 = 1): solve the 8x8 linear system. */
        fun fromFourPoints(src: List<Vec2>, dst: List<Vec2>): Homography {
            require(src.size == 4 && dst.size == 4)
            val a = Array(8) { DoubleArray(9) }
            for (i in 0 until 4) {
                val (u, v) = src[i].x to src[i].y
                val (X, Y) = dst[i].x to dst[i].y
                a[2 * i]     = doubleArrayOf(u, v, 1.0, 0.0, 0.0, 0.0, -u * X, -v * X, X)
                a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, u, v, 1.0, -u * Y, -v * Y, Y)
            }
            // Gaussian elimination with partial pivoting on augmented matrix [8x8 | 8x1]
            for (c in 0 until 8) {
                val piv = (c until 8).maxBy { kotlin.math.abs(a[it][c]) }
                val tmp = a[c]; a[c] = a[piv]; a[piv] = tmp
                require(kotlin.math.abs(a[c][c]) > 1e-12) { "Degenerate corners" }
                for (r in 0 until 8) if (r != c) {
                    val f = a[r][c] / a[c][c]
                    for (k in c..8) a[r][k] -= f * a[c][k]
                }
            }
            val x = DoubleArray(9) { if (it < 8) a[it][8] / a[it][it] else 1.0 }
            return Homography(x)
        }
    }
}

/** corners: TL, TR, BR, BL in (undistorted) image px; card in landscape orientation. */
fun measureOnCardPlane(corners: List<Vec2>, a: Vec2, b: Vec2): Measurement {
    val (w, h) = RefObjects.ID1_CARD_MM
    val H = Homography.fromFourPoints(
        corners, listOf(Vec2(0.0, 0.0), Vec2(w, 0.0), Vec2(w, h), Vec2(0.0, h)))
    val mm = (H.map(a) - H.map(b)).norm()
    val cardPx = (corners[1] - corners[0]).norm()
    val sigmaRel = 1.414 * 1.0 / cardPx + 0.005       // 1 px corner noise + model slack
    return Measurement(mm / 1000.0, mm / 1000.0 * sigmaRel, Method.REFERENCE)
}

/** Sanity check: detected quad should look like a card once rectified. */
fun cardAspectOk(corners: List<Vec2>): Boolean {
    val top = (corners[1] - corners[0]).norm(); val bottom = (corners[2] - corners[3]).norm()
    val left = (corners[3] - corners[0]).norm(); val right = (corners[2] - corners[1]).norm()
    val ratio = ((top + bottom) / 2) / ((left + right) / 2)
    return kotlin.math.abs(ratio - 1.586) / 1.586 < 0.25   // loose: perspective distorts it
}
```

Card auto-detection uses OpenCV. Steps: grey → `GaussianBlur` → `Canny` → `findContours` → `approxPolyDP(eps = 0.02·perimeter)` → convex 4-gons with area above 2 % of the frame → `cornerSubPix` → order TL/TR/BR/BL. The pure-Kotlin DLT above can be swapped for `Imgproc.getPerspectiveTransform`.

### 7.4 Intrinsics from Camera2, with fallback, mapped to an analysis buffer

```kotlin
data class Intrinsics(val fx: Double, val fy: Double, val cx: Double, val cy: Double,
                      val width: Int, val height: Int, val calibrated: Boolean)

fun activeArrayIntrinsics(ch: CameraCharacteristics): Intrinsics? {
    val active = ch.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return null
    val pre = ch.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE) ?: active
    ch.get(CameraCharacteristics.LENS_INTRINSIC_CALIBRATION)?.let { k ->
        if (k.size >= 4 && k[0] > 0f && k[1] > 0f) {
            // K is in pre-correction coords; shift into active-array coords (approx., ignores distortion)
            return Intrinsics(k[0].toDouble(), k[1].toDouble(),
                (k[2] - (active.left - pre.left)).toDouble(), (k[3] - (active.top - pre.top)).toDouble(),
                active.width(), active.height(), calibrated = true)
        }
    }
    val fMm = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return null
    val phys = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null      // full pixel array, mm
    val pix = ch.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return null    // full pixel array, px
    val fx = fMm / (phys.width / pix.width)
    val fy = fMm / (phys.height / pix.height)
    return Intrinsics(fx.toDouble(), fy.toDouble(), active.width() / 2.0, active.height() / 2.0,
        active.width(), active.height(), calibrated = false)
}

/** Centre-crop + scale from active array into a bufW x bufH stream (before rotation). */
fun Intrinsics.toBuffer(bufW: Int, bufH: Int, zoomRatio: Double = 1.0): Intrinsics {
    val k = minOf(width.toDouble() / bufW, height.toDouble() / bufH) / zoomRatio
    val cropX = (width - bufW * k) / 2; val cropY = (height - bufH * k) / 2
    return Intrinsics(fx / k, fy / k, (cx - cropX) / k, (cy - cropY) / k, bufW, bufH, calibrated)
}

/** Object size at known distance Z (fronto-parallel). */
fun sizeAtDistance(px: Double, zMeters: Double, f: Double) = px * zMeters / f

/** Distance to object of known real size. */
fun distanceFromKnownSize(px: Double, realMeters: Double, f: Double) = f * realMeters / px

/** Focus distance hint (diopters -> m); null if uncalibrated or at infinity. */
fun focusDistanceMeters(ch: CameraCharacteristics, result: CaptureResult): Double? {
    val cal = ch.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)
    if (cal == CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED) return null
    val d = result.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: return null
    return if (d > 0f) 1.0 / d else null
}
```

### 7.5 Tilt + height

```kotlin
import kotlin.math.*

class GravityAngle(private val sm: SensorManager) : SensorEventListener {
    private val g = DoubleArray(3); private var n = 0
    private val window = ArrayDeque<Double>()        // last ~0.5 s of angles for stability

    fun start() = sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_GRAVITY),
        SensorManager.SENSOR_DELAY_GAME)
    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        val a = 0.2                                     // extra low-pass on top of TYPE_GRAVITY
        for (i in 0..2) g[i] = if (n == 0) e.values[i].toDouble() else g[i] + a * (e.values[i] - g[i])
        n++
        window.addLast(depressionRad()); if (window.size > 25) window.removeFirst()
    }
    override fun onAccuracyChanged(s: Sensor?, acc: Int) {}

    /** Angle of back-camera optical axis below horizontal (rad). Positive = looking down. */
    fun depressionRad(biasRad: Double = 0.0): Double {
        val norm = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
        return asin((g[2] / norm).coerceIn(-1.0, 1.0)) - biasRad
    }
    fun isSteady(maxStdDeg: Double = 0.3): Boolean {
        if (window.size < 10) return false
        val m = window.average()
        val sd = sqrt(window.sumOf { (it - m).pow(2) } / window.size)
        return Math.toDegrees(sd) < maxStdDeg
    }
}

/** Pixel offset correction in portrait with ~zero roll (v grows downward). */
fun depressionForPixel(axisRad: Double, v: Double, cy: Double, fy: Double) =
    axisRad + atan((v - cy) / fy)

/** Horizontal ground distance to the point aimed at (needs depression > 0). */
fun groundDistance(cameraHeightM: Double, depressionRad: Double): Measurement? {
    if (depressionRad <= Math.toRadians(1.0)) return null           // near horizon: unstable
    val d = cameraHeightM / tan(depressionRad)
    val sigmaAngle = Math.toRadians(0.5)
    val sigma = hypot(cameraHeightM / sin(depressionRad).pow(2) * sigmaAngle,
                      d * 0.03)                                     // 3 % height uncertainty
    return Measurement(d, sigma, Method.TILT)
}

/** Height of object whose base is at distance d; elevation of top aim (rad, + = above horizon). */
fun objectHeight(cameraHeightM: Double, distanceM: Double, topElevationRad: Double) =
    cameraHeightM + distanceM * tan(topElevationRad)
// note: elevation = -depressionRad(...) when aiming at the top
```

### 7.6 DEPTH16 decode (optional probe)

```kotlin
/** Returns metres and confidence [0..1] for one DEPTH16 sample. */
fun decodeDepth16(sample: Short): Pair<Double, Double> {
    val s = sample.toInt() and 0xFFFF
    val rangeMm = s and 0x1FFF
    val c = (s shr 13) and 0x7
    val conf = if (c == 0) 1.0 else (c - 1) / 7.0
    return rangeMm / 1000.0 to conf
}

fun findDepthCamera(cm: CameraManager): String? = cm.cameraIdList.firstOrNull { id ->
    cm.getCameraCharacteristics(id)
        .get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        ?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT) == true
}
```

### 7.7 Mode selection

```kotlin
enum class MeasureMode { AR, REFERENCE, TILT, KNOWN_DISTANCE }

suspend fun probeModes(ctx: Context): List<MeasureMode> {
    val modes = mutableListOf<MeasureMode>()
    var avail = ArCoreApk.getInstance().checkAvailability(ctx)
    while (avail.isTransient) { kotlinx.coroutines.delay(200); avail = ArCoreApk.getInstance().checkAvailability(ctx) }
    if (avail.isSupported) modes += MeasureMode.AR       // may still need requestInstall()
    modes += MeasureMode.REFERENCE                       // always available
    val sm = ctx.getSystemService(SensorManager::class.java)
    if (sm.getDefaultSensor(Sensor.TYPE_GRAVITY) != null ||
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) modes += MeasureMode.TILT
    modes += MeasureMode.KNOWN_DISTANCE
    return modes
}
```

---

## 8. Testing and validation plan

- **Unit tests (`:core`):**
  - Synthesize a camera with known K and pose, project a card and test points, and assert that the homography recovers lengths to within 1e-6.
  - Add Gaussian pixel noise (σ = 1 px) and verify the error stays within `sigma`.
  - Check tilt formulas against hand-computed values (the table in §3.4).
- **Device test matrix:**
  - One ARCore+Depth phone (Pixel).
  - One ARCore phone without Depth.
  - One non-ARCore phone (no GMS, or an uncertified budget device).
  - A tablet.
- **Fixtures:** an A4 sheet (297 mm), a credit card, a 1 m tape on the floor and a 2 m door. Record error per method in a CSV and tune the `sigma` models.
- **Regression cases:** zoom changes, rotation changes, switching between front and rear camera, and mode switching between ARCore and CameraX.

---

## 9. Sources

- ARCore Android SDK releases — https://github.com/google-ar/arcore-android-sdk/releases
- What's new in ARCore — https://developers.google.com/ar/whatsnew-arcore
- ARCore for Jetpack XR releases — https://developer.android.com/jetpack/androidx/releases/xr-arcore
- ARCore supported devices — https://developers.google.com/ar/devices
- ARCore hit test — https://Developers.google.com/ar/develop/hit-test
- Instant Placement guide — https://developers.google.com/ar/develop/java/instant-placement/developer-guide
- Depth API changes (65.535 m range) — https://developers.google.com/ar/develop/depth/changes
- Geospatial Depth (typical 20–30 m range) — https://developers.google.com/ar/develop/unity-arf/depth/geospatial-depth
- Raw Depth guide — https://developers.google.com/ar/develop/unity-arf/depth/raw-depth
- Raw Depth codelab — https://codelabs.developers.google.com/codelabs/arcore-rawdepthapi
- Sceneform (archived) — https://www.github.com/google-ar/sceneform-android-sdk
- SceneView Sceneform fork — https://www.github.com/SceneView/sceneform-android/releases
- SceneView v4.64.0 release — https://github.com/sceneview/sceneview/releases/tag/v4.64.0
- SceneView docs — https://sceneview.github.io/docs/
- arsceneview Maven metadata — https://repo1.maven.org/maven2/io/github/sceneview/arsceneview/maven-metadata.xml
- Filament release notes — https://www.github.com/google/filament/blob/main/RELEASE_NOTES.md
- Filament Maven metadata — https://repo1.maven.org/maven2/com/google/android/filament/filament-android/maven-metadata.xml
- Android CameraCharacteristics reference — https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics
- OpenCV Maven artifact — https://central.sonatype.com/artifact/org.opencv/opencv
- OpenCV for Android distribution — https://www.opencv.ai/blog/opencv-for-android-distribution
- OpenCV 5.0 objdetect tutorials — https://docs.opencv.org/5.0/tutorials/objdetect/table_of_content_objdetect.html
- OpenCV 5.x objdetect headers — https://docs.opencv.org/5.x/dir_ce54f0d335b65079d3aced25a66762dc.html
- Google Measure sunset — https://9to5google.com/2021/06/08/google-measure-ar-app-sunset/ , https://www.engadget.com/google-ends-support-augmented-reality-measure-app-075038678.html , https://androidcentral.com/rip-google-measure-short-term-solution-long-term-problem , https://9to5google.com/guides/google-measure/
- Google Measure accuracy reviews — https://www.xatakandroid.com/aplicaciones-android/mide-distancias-precision-arcore-google-measure , https://technology.inquirer.net/76830/google-ar-measure-app-turns-android-phones-into-virtual-measuring-tapes , https://www.pcwelt.de/article/1173624/laengen-und-flaechen-mit-dem-smartphone-messen.html , https://olhardigital.com.br/2018/06/25/dicas-e-tutoriais/fita-metrica-como-usar-o-app-measure-para-tirar-medidas-usando-o-smartphone/
- ARCore scale history — https://www.androidpolice.com/2020/12/15/googles-arcore-library-is-now-installed-on-1-billion-devices/ , https://artillry.co/wp-content/uploads/2019/05/ARCore-Reaches-400-Million-Devices.pdf , https://blog.google/products/arcore/arcore-augmented-reality-android-scale
- Smartphone distance estimation accuracy — https://pmc.ncbi.nlm.nih.gov/articles/PMC10939328/
- Hologram stability ARCore vs ARKit — https://arxiv.org/pdf/2109.14757
- Indoor tracking benchmark — https://www.mdpi.com/1424-8220/22/14/5382
- AR localization limits — https://www.scitepress.org/Papers/2020/89899/89899.pdf
- Smart Measure — https://maketecheasier.com/android-all-in-one-measuring-tool/ , https://apps.appfollow.io/android/smart-measure/kr.sira.measure?country=us , https://en.androidayuda.com/?p=357128
- ToF / DEPTH16 — https://developer.zebra.com/blog/using-time-flight-tof-sensor-capture-depth-data , https://forum.developer.samsung.com/t/access-to-tof-camera-depth-data-while-taking-pictures-note-10-camera2-api/2054 , https://imore.com/samsung-might-be-about-ditch-time-flight-sensors-future-phones , https://www.phonearena.com/news/First-Samsung-Galaxy-S22-leak-says-Time-of-Flight-ToF-camera-unlikely_id131529
