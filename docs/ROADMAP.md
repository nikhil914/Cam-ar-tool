# Real-World Magic AR Toolbox — Roadmap

Research behind every decision lives in `docs/research/`:
[01 Measurement](research/01-measurement.md) ·
[02 Color, shape, face](research/02-color-shape-face.md) ·
[03 Product & stack](research/03-product-and-stack.md).

## Product thesis

One privacy-first, on-device camera app that turns the phone into a box of instruments.
Competitors split this into single-purpose apps, often with weekly subscriptions (AR Ruler)
or cloud processing (Lens). Google Measure left Play in 2021; Color Name AR is iOS-only.
Our wedge: **one camera, many instruments, fair one-time Pro, nothing leaves the device.**

## Architecture

```
:core  (pure Kotlin/JVM, unit-tested on any machine)
  geom/     Point2, Box, polygons, convex hull, IoU
  color/    color spaces, CIEDE2000, color naming, sampler, k-means palette, color-blind sim, white balance
  shape/    gray image, filters, Canny/Otsu, contour tracing, RDP, shape classifier, tracker
  measure/  units, camera intrinsics, homography (reference card), tilt/height, pinhole, 3D sessions
  sensor/   low-pass, complementary filter, level, compass, lux/EV
  overlay/  analysis-image -> PreviewView coordinate transform

:app   (Android, Compose + CameraX 1.6, ML Kit face, ARCore optional)
  camera/   CameraView (Preview + ImageAnalysis 4:3), frame converters, throttling, permission gate
  sensors/  Flow wrappers for gravity / magnetometer / light
  tools/    measure, color, shapes, face, level  (one screen per tool, overlay drawn on Canvas)
```

Why pure-Kotlin vision in `:core` instead of OpenCV: 0 MB APK cost vs ~14 MB download / ~35 MB install,
and every algorithm is testable with synthetic images. OpenCV `5.0.0.1` (16 KB-page-safe) stays as the
upgrade path if real-world shape quality is not good enough (note: geometry functions moved to
`org.opencv.geometry.Geometry` in 5.x).

## Stack (Nov 2026)

| Piece | Version |
|---|---|
| AGP / Gradle / Kotlin | 9.5.0 / 9.7.1 / 2.4.21 (AGP built-in Kotlin) |
| compileSdk / targetSdk / minSdk | 37 / 36 (Play minimum since 31 Aug 2026) / 26 |
| Compose BOM | 2026.09.00 |
| CameraX | 1.6.2 (1.7 adds GPU analysis format; adopt when stable) |
| ML Kit face (bundled) | 16.1.7 — re-verify on Google Maven |
| ARCore | 1.57.0, declared `optional` |

## Phases

### Phase 0 — Foundations ✅ (this commit series)
- Repo, version catalog, `:core` / `:app` split, `-PcoreOnly=true` build for SDK-less CI.
- Camera pipeline: shared-FOV Preview + Analysis, KEEP_ONLY_LATEST, throttled analyzers.
- Overlay coordinate transform (FILL_CENTER / FIT_CENTER, rotation, mirroring) with tests.
- Permission UX with rationale + "open settings" path; on-device-only privacy note.

### Phase 1 — MVP tools ✅ (code complete; `:app` not yet compiled)
Color, Shapes, Faces, Measure (card + tilt), Level.

### Phase 2 — AR + polish (in progress: code written, `:app` not yet compiled)
- ✅ ARCore measure mode (`tools/ar/`): availability check + install prompt, plane > depth > oriented-point
  hit priority, anchors, multi-point polylines, close-to-area, undo/redo, per-segment ± uncertainty
  (`ArMath.pointUncertaintyM` = 0.8 cm + 1.2 % of range), coaching from `TrackingFailureReason`.
- ✅ Card auto-detect: `ReferenceCardDetector` (aspect within 9 % of the chosen reference, opposite edges
  within 35 %) + `ReferenceLock` (6 steady frames); Freeze pre-fills the 4 corners.
- ✅ Color: AE/AWB lock (Camera2 interop), 949 XKCD "everyday" names, live color-blind preview
  (simulate / daltonize assist via `ColorFilters` 4x5 matrices on the PreviewView layer).
- ✅ One Euro filter (`core/filter`) smoothing face boxes per tracking id.
- ✅ Thermal-aware analysis rate (`FrameRatePolicy` + `ThermalWatcher`), "phone is hot" notice.
- ✅ History: JSON file store with PNG snapshots (overlay burned in), share sheet, CSV export
  (FileProvider). Chose a dependency-free file store over Room; Room remains the upgrade path.
- ⏳ Not done yet: compile + device test; ARCore plane visualisation; snapping to edges; 3D labels
  occlusion; One Euro on shape overlays; history detail screen.

### Phase 3 — More instruments (code written, `:app` not yet compiled)
1. ✅ Protractor: three draggable handles on the preview (snap 15°, reflex), plus a tilt inclinometer with zero/hold.
2. ✅ Light meter: ambient lux + incident EV100, scene EV100 from the camera's own auto-exposure
   (Camera2 capture results via `CameraView(captureCallback=…)`), suggested shutter for a chosen f-stop / ISO.
3. ✅ Compass overlay: tilt-compensated heading for the back camera, horizon with 15° ticks, true north from
   `GeomagneticField` declination when location is granted, figure-8 calibration hint.
4. ✅ Metal detector: uncalibrated magnetometer magnitude vs. baseline (`core/sensor/MetalDetector`), gauge,
   trace, Geiger-style beeps.
5. ✅ Scanner: ML Kit barcode-scanning 17.3.0 + text-recognition 16.0.1 (bundled Latin). Payload parser
   (`core/scan/BarcodePayload`: URL, Wi-Fi, tel, mailto/MATMSG, SMS, geo, MECARD, vCard) with one-tap actions;
   OCR freeze/copy/share. Translate not added (on-device model download, ~30 MB per language).
6. ✅ Tree / building height: tilt mode now averages ~1 s of samples per mark with robust outlier rejection
   (`core/filter/RobustStats`, `TimedSampler`) and shows aim wobble.
7. ✅ Sun path AR: NOAA sun position (`core/astro/SunPosition`, sunrise/sunset tested to ±3 min) projected
   into the preview by `SkyProjector` using camera FOV from Camera2 characteristics. Coarse location only.
   ⏳ Optical-flow speed not done (stretch).

### Phase 4 — Ship (tooling written; first real build happens in CI)
- ✅ GitHub Actions CI (`.github/workflows/android.yml`): core tests, debug build, Robolectric/Roborazzi
  tests, lint, release AAB/APK, 16 KB check, artifacts.
- ✅ Release signing from environment variables only; versionCode/versionName from Gradle properties.
- ✅ `scripts/check_16kb.py` (ELF PT_LOAD alignment + APK zip alignment), with self-tests;
  `jniLibs.useLegacyPackaging = false`.
- ✅ Screenshot tests for camera-free screens (Home light/dark at 1.3x font, About, Metal detector).
- ✅ About screen: privacy summary, required ARCore disclosure, accuracy note, open-source notices.
- ✅ `docs/RELEASE.md` (checklist, device matrix, Play Console notes), `docs/PRIVACY.md` (draft policy).
- ⏳ Fix whatever the first CI build reports; record and commit screenshot baselines.
- ⏳ Verify ML Kit / ARCore data disclosures before the data-safety form ("no data collected" is unverified).
- ⏳ Manual device matrix; Play Billing for Pro (needs a Play Console product ID first).

## Known risks
- `:app` has never been compiled: the build container has no Android SDK (license not accepted there).
  The CI workflow is the first build; `:core` is fully built and tested.
- Intrinsics scaling (sensor → analysis crop/rotation/zoom) is the most common measurement bug — lock zoom while measuring.
- White balance limits color-name accuracy; calibration UX matters more than the naming math.
