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

### Phase 1 — MVP tools (in progress)
- **Color**: center reticle, robust patch average, nearest name (CIEDE2000) + basic family,
  HEX/RGB/HSV/LAB readouts, freeze, live 5-color palette (k-means in LAB), TalkBack announcements.
- **Shapes**: pure-Kotlin Otsu/Canny → contours → RDP → classifier (triangle, square, rectangle,
  pentagon, hexagon, circle, ellipse) with IoU tracker + type hysteresis to kill jitter.
- **Faces**: ML Kit fast mode, tracking IDs, smile / eyes-open hints, front/back camera.
- **Measure (no ARCore needed)**:
  - Reference-card mode: tap the 4 corners of a credit card (85.60×53.98 mm) or A4, then tap any
    two points on the same plane → perspective-correct distance via homography (≈0.5–2 % error).
  - Tilt mode: enter phone height, aim at base then top → distance h/tanα and object height.
- **Level**: bubble level + inclinometer from the gravity sensor.

### Phase 2 — AR + polish
- ARCore measure mode (when `ArCoreApk.checkAvailability` says supported): plane hit-tests,
  anchors, multi-point polylines and areas, ± uncertainty display, "scan the surface" coaching.
- Auto-detect the reference card with the shape detector (rectangle with aspect ≈1.586) — no taps.
- Color: white-paper calibration, AE/AWB lock, color-blind filters (Machado/daltonize), XKCD 954-name list.
- One-Euro filter for overlay smoothing; adaptive frame rate under thermal pressure.
- Measurement history with photos (Room), export/share image with overlay burned in.

### Phase 3 — More instruments (ranked by wow ÷ effort)
1. Protractor (angle between two taps / two detected edges)
2. Light meter (lux sensor + camera EV100 = log2(N²/t) − log2(ISO/100))
3. Compass/heading overlay with tilt compensation
4. Magnetometer "metal detector"
5. QR/barcode (ML Kit) and OCR + translate (ML Kit text v2)
6. Tree / building height (tilt method with averaging)
7. Sun path / horizon AR, optical-flow speed (stretch)

### Phase 4 — Ship
- Robolectric + Roborazzi screenshot tests; device matrix incl. one non-ARCore phone.
- 16 KB page-size check on all native deps; App Bundle; Play data-safety form ("no data collected").
- Monetization: free core tools, one-time Pro (AR multi-point, history/export, extra instruments). No weekly plans.

## Known risks
- Google Maven/`dl.google.com` was unreachable from the build container, so `:app` has not been
  compiled there; `:core` is fully built and tested. Verify `./gradlew :app:assembleDebug` locally.
- Intrinsics scaling (sensor → analysis crop/rotation/zoom) is the most common measurement bug — lock zoom while measuring.
- White balance limits color-name accuracy; calibration UX matters more than the naming math.
