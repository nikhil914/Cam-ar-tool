# Real-World Magic AR Toolbox

An Android app that turns the camera into a box of on-device instruments:

- **Measure (AR)**: ARCore tape measure with multi-point lines, areas and ± uncertainty, on supported phones.
- **Measure (Card)**: auto-detects a credit card (or tap the corners of a credit card (or A4 or Letter paper) on a frozen frame, then tap points on the same surface. Distances are perspective-correct (homography). **Tilt mode** gives distance and height from the phone's tilt and its height above the ground.
- **Color**: color name (CIEDE2000 nearest of ~200 names), basic color family, HEX/RGB/HSV/LAB, a live 5-color palette, white calibration and color-blind previews.
- **Shapes**: live outlines of squares, rectangles, quadrilaterals, triangles, pentagons, hexagons, circles and ellipses. Uses a pure-Kotlin detector (no OpenCV) plus a tracker to reduce jitter.
- **Faces**: ML Kit face boxes with smile and eyes-open hints, front or back camera.
- **Level**: bubble level and horizon line from the gravity sensor.
- **Protractor**: drag three handles to measure an angle on screen, or use the phone edge as an inclinometer.
- **Scanner**: QR codes and barcodes (links, Wi-Fi, contacts, phone, email, maps) and printed text (OCR).
- **Compass & Sun**: heading overlay on the camera and today's sun path with sunrise/sunset times.
- **Light meter**: lux, EV100 and suggested shutter speed for a chosen aperture and ISO.
- **Metal detector**: finds magnets, steel and wiring with the magnetometer.
- **History**: saved measurements and colors with snapshots; share or export CSV.

Everything runs on the device. No frames leave the phone.

## Modules

| Module | What | Builds where |
|---|---|---|
| `:core` | Pure Kotlin/JVM: geometry, color, shape detection, measurement and sensor math, overlay transforms. 153 unit tests. | Anywhere with JDK 17+ and Maven Central |
| `:app` | Android app (Compose, CameraX 1.6.2, ML Kit face 16.1.7, ARCore 1.57.0 optional) | Needs the Android SDK and Google Maven |

## Build

```bash
./gradlew -PcoreOnly=true :core:test      # core only, no Android SDK needed
./gradlew :app:assembleDebug              # full app (compileSdk 37, build-tools 36.0.0, JDK 17+)
```

Toolchain: Gradle 9.7.1 (wrapper), AGP 9.5.0 (built-in Kotlin), Kotlin 2.4.21, minSdk 26, targetSdk 36.

> **Status:** `:core` is built and tested. `:app` has **not been compiled yet**: it was written in a container without the Android SDK. Expect small API fixes on the first build.

See `docs/ROADMAP.md` for the plan and `docs/research/` for the research behind it. `info.md` is a dense context dump for continuing work with an AI assistant.
