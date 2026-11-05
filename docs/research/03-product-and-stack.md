# 03 — Product Landscape, Feature Roadmap, Sensor Extensions & Modern Android Stack

*Real-World Magic AR Toolbox — research report, compiled 2026-11-05*

> Scope: competitor scan, candidate "camera + sensor" tools ranked by effort vs. wow-factor, a verified late-2026 Android toolchain, privacy/policy/accessibility constraints, a testing strategy for computer-vision (CV) code, and monetization/growth ideas.
>
> Verification note: where possible, versions were read directly from official AndroidX release pages (developer.android.com), gradle.org, kotlinlang.org and Maven Central `maven-metadata.xml`. `dl.google.com` / `maven.google.com` and `developers.google.com` were not reachable from the research sandbox, so ML Kit versions come from search-indexed copies of the official ML Kit release notes and must be re-checked before pinning (flagged below).

---

## 1. Executive summary

- **The market is fragmented into single-purpose apps.** Measuring (AR Ruler, Moasure), color (Color Grab, Coolors, Color Name AR), sensors (Physics Toolbox, Clinometer) and recognition (Google Lens, Photomath) each live in separate apps. No mainstream Android app bundles "pointing the camera at the world and getting numbers back" into one polished, privacy-first toolbox. That is our positioning gap.
- **Google left the AR measuring niche.** Google Measure was pulled from Play in June 2021. The incumbents that replaced it are mostly ad-heavy or have aggressive weekly subscriptions (AR Ruler lists up to USD 19.99/week), and users complain about this in reviews.
- **Color tools under-serve color-blind users.** About 8% of men and 0.4% of women of European ancestry have red-green deficiency. Most color apps are aimed at designers; colorblind modes are an afterthought.
- **Stack (verified Nov 2026):** Kotlin 2.4.21, AGP 9.5.0, Gradle 9.8.2, compileSdk 37 / targetSdk 36 (Play floor) or 37, Compose BOM 2026.09.00, Material3 1.4.0, CameraX 1.6.2, Navigation 3 1.2.1, Hilt 2.60.1, KSP 2.3.13, minSdk 26.

---

## 2. Competitor landscape

### 2.1 Measuring

| App | What it does well | Ratings / reach | Monetization | Gaps we can exploit |
|---|---|---|---|---|
| **Google Measure** (ARCore) | Was the "default" free AR tape measure | Pulled from Play for new users June 2021; Google said it "could no longer maintain the app" | Free | Dead. Reviews at the time said it was buggy and unstable. Users were told to "try alternatives". |
| **AR Ruler / Ruler App** (Grymala) | Polished AR tape, area/volume, angle, height; cross-platform | Sister app "Ruler App: AR Tape Measure cm" ~3M+ downloads, 4.2/5; main listing 4.8 in some regions | Freemium. Subscriptions vary by country: e.g. USD 6/mo, 14.99–19.99/week, 39–99.99/yr; 3-day trial | Weekly pricing feels predatory; users report billing after cancel. No color/sensor tools. |
| **Moasure** (hardware + app) | Motion-based (IMU) measuring of large/curved areas; pro exports (PDF/CSV/DXF) | Niche pro market | Hardware ~USD 349 (Moasure ONE MSRP, includes PRO app); optional Moasure PLUS export add-on reported at USD 9.99/mo | Requires a USD 300+ device. It proves that pro users pay for **export + history**, which we can offer software-only. |

Takeaways: AR measuring is commoditized, but nobody combines it with a **measurement history including photos**, honest pricing, and a clear accuracy indicator. ARCore's Depth API (raw depth plus a confidence image; 16-bit depth up to 65,535 mm since ARCore 1.31) lets us show per-point confidence. Most competitors hide uncertainty.

### 2.2 Color detection

| App | Strengths | Reach | Monetization | Gaps |
|---|---|---|---|---|
| **Color Grab** (Loomatix) | Real-time camera color pick, named colors, palettes; aimed at designers **and color-blind users** | ~4.5–4.7 stars, 15–16K ratings (aggregator snapshots) | Free, no ads | Dated UI. No live "segment everything that is red" overlay. Weak color-vision-deficiency (CVD) simulation. |
| **Coolors** | Best-in-class palette generator; Image Picker extracts a palette from a photo; huge web community | Very popular (web + iOS + Android) | Pro ≈ EUR 4.99/mo or EUR 34.99–35.99/yr (USD 3.99 / 29.49 in some stores); free limits: 5 colors per palette, 10 saved palettes | Not live-camera first. No measuring. Color naming is not tuned for accessibility. |
| **Color Name AR** (Vlad Polyanskiy, iOS) | "Live View" recognition engine; praised by colorblind reviewers | iOS only | Paid / IAP; separate iPad purchase annoyed users | iOS only, so there is an **Android gap**. |
| **AR Color Name**, **Name Color**, **Color Identifier** (iOS) | Average color in a reticle; reliability percentage; simplified "colorblind names" | Small | USD 1.99 or freemium | Listings themselves warn that sunlight and fluorescent light skew results. None does white-balance correction against a reference. |

Takeaways: build **lighting-aware color naming** (use CameraX/Camera2 AWB-locked frames, report a confidence score, and offer an optional "tap a white/grey reference" calibration). Add **CVD modes** that name the color and also highlight confusable pairs live (e.g. "this cable is red, that one is green").

### 2.3 Recognition / "Lens-like"

- **Google Lens**: the elephant. Reports cite ~20B monthly visual searches in 2024 and 25B+ more recently (secondary sources). It is Gemini-backed, with video and voice queries. Weaknesses for our niche: it is cloud-first, does not measure, and gives no persistent overlays or numeric readouts. **Do not compete on "what is this?"; compete on "how big / what color / how level / how bright".**
- **Photomath** (Google-owned since 2023): free core features plus Plus tier (~USD 9.99/mo, 59.99–69.99/yr). Reviewers complain that more features are moving behind the paywall and that "AI has taken over". Lesson: users punish paywalling previously-free core features. Keep core tools free forever.

### 2.4 Sensor utilities

| App | Strengths | Reach | Monetization | Gaps |
|---|---|---|---|---|
| **Physics Toolbox Sensor Suite** (Vieyra) | Every sensor (g-force, magnetometer, lux, sound, gyro), CSV logging, education market | ~1M+ installs (1.7–1.8M per AppBrain/AppGoblin), 4.8+ stars, ~24K ratings; Pro listing USD 2.99, ~20K installs | Ads + IAP ("IAP 50% · Ad 50%"), paid Pro | Graph-centric. No camera overlay. Not consumer-friendly. |
| **Clinometer + bubble level** (plaincode) | 3 modes incl. **camera mode**, two-way calibration | ~9.1M installs, 4.4 stars (52K ratings) | Free / USD 0.99 + IAP | Dated UI; some features are paid add-ons; calibration finicky. |
| **Bubble Level** (fr.avianey) & clones | Simple, multi-edge levels | Large | Ads | Commodity. |

**Positioning statement:** *"One camera, a dozen instruments. Everything on-device, no account, no weekly subscription."*

---

## 3. Suggested extra tools (sensors + camera)

Scoring: **Effort** 1 (days) to 5 (months). **Wow** 1 to 5. Priority = Wow ÷ Effort, adjusted for strategic fit.

| # | Tool | How it works (Android APIs) | Effort | Wow | Notes / risks |
|---|---|---|---|---|---|
| 1 | **QR / barcode scanner** | ML Kit Barcode via CameraX `MlKitAnalyzer` (`androidx.camera:camera-mlkit-vision`), bounding-box overlay | 1 | 2 | Table stakes; good retention hook (Wi-Fi join, URL preview with safe-browsing warning). |
| 2 | **Bubble level / inclinometer overlay** | `TYPE_GRAVITY` (fallback accelerometer + low-pass filter), horizon line over preview, two-way calibration | 1 | 3 | Cheap; pairs with every photo tool ("straighten" guide). |
| 3 | **Compass / heading overlay** | `TYPE_ROTATION_VECTOR` + `SensorManager.getRotationMatrix/remapCoordinateSystem` for a camera-facing azimuth; `GeomagneticField` for true north | 2 | 3 | Must show a magnetometer accuracy state and a figure-8 calibration prompt. |
| 4 | **Angle protractor** | Tap 3 points on a frozen frame (2D angle), or use device tilt (3D); snap to detected lines (OpenCV-free Hough on a downscaled luma plane) | 1–2 | 3 | Great for DIY and education. |
| 5 | **Light meter (lux + EV)** | Ambient `TYPE_LIGHT` sensor (lux) **plus** camera-derived EV from `CaptureResult.SENSOR_EXPOSURE_TIME`, `SENSOR_SENSITIVITY`, `LENS_APERTURE` via Camera2 interop: `EV100 = log2(N²/t) − log2(ISO/100)` | 2 | 4 | Photographers love it. Show "suggested f/shutter/ISO" and a spot-meter reticle. The lux sensor is on the front, so explain the difference. |
| 6 | **Text OCR + translate** | ML Kit Text Recognition v2 (Latin/Chinese/Devanagari/Japanese/Korean models) + ML Kit on-device Translate + Language ID; overlay translated text in place | 2–3 | 5 | Huge wow; models are 30 MB+ per language, so download on demand. Lens competes, but ours is offline and needs no account. |
| 7 | **Sound meter (dB SPL)** | `AudioRecord` RMS to dBFS, offset by per-device calibration; A-weighting filter | 2 | 2 | Needs the `RECORD_AUDIO` permission, a trust cost. Phone mics are uncalibrated, so label it "approximate". |
| 8 | **Object labeling** | ML Kit Image Labeling (base model, 400+ labels) or Object Detection & Tracking (bounding boxes + tracking IDs) | 2 | 3 | Combine with measuring: "tap the mug" then auto-measure its bounding box. |
| 9 | **Distance-to-object via tilt** | Known camera height h + pitch angle θ to ground contact point: `d = h / tan(θ)` | 2 | 4 | No ARCore needed; works on any phone. Ask the user's eye height once. |
| 10 | **Height of tree / building** | Two-angle clinometer method: aim at base, then top; `H = d·(tan α_top + tan α_base)` with d from tool 9 or user input | 2 | 5 | Classic "magic" demo; extremely shareable. |
| 11 | **Magnetometer metal detector** | `TYPE_MAGNETIC_FIELD` magnitude (µT) vs. a ~25–65 µT Earth-field baseline; spike = ferrous metal/wire; audio pitch + AR heatmap | 1 | 4 | Kids love it. Disclaimer: it detects ferrous metal and magnets only, not studs or wood. |
| 12 | **Sky / horizon & plant mode** | Horizon: gravity vector to a horizon line; sky segmentation via a small TFLite/LiteRT model or color+gradient heuristic; sun position from `Location` + time (SPA algorithm) | 3 | 4 | "Golden hour finder" and "where will the sun set" AR arc are high-wow. Plant ID needs a cloud or a large model, so it is a later tier. |
| 13 | **Speed via optical flow** | Lucas-Kanade on feature points (OpenCV or a custom implementation on the Y plane) + known distance to the scene to get px/s, then m/s; or ARCore pose deltas | 4 | 4 | Accuracy is hard; frame as "estimate". Good for "how fast is that car/ball". |
| 14 | **AR measuring upgrade (ARCore Depth)** | ARCore hit-test + Raw Depth API confidence; fall back to the classic face/shape heuristic on non-ARCore devices | 4 | 4 | ARCore device coverage is uneven; keep the non-AR path. |
| 15 | **"Describe scene" (on-device GenAI)** | ML Kit GenAI Image Description / Prompt API on Gemini Nano via AICore | 2 | 4 | Only on supported devices (Pixel 10 series etc.); foreground only; battery quotas; `ErrorCode.BUSY` on bursts. Make it an optional enhancement. |

### Recommended order (effort vs. wow)

1. **Quick wins (v1.1, ~2–3 weeks total):** Bubble level overlay (2), Metal detector (11), QR/barcode (1), Protractor (4).
2. **Signature "magic" (v1.2):** Height of tree/building (10) + Distance via tilt (9) as one "Clinometer Magic" tool; Light meter with EV (5); Compass (3).
3. **AI layer (v1.3):** OCR + translate (6); Object labeling tied into measurement (8); optional on-device GenAI scene description (15).
4. **Ambitious (v2):** Sun/horizon AR (12), ARCore Depth measuring (14), Optical-flow speed (13). Sound meter (7) only if users ask, because of the microphone permission cost.

---

## 4. Modern Android stack (verified, November 2026)

### 4.1 Toolchain

| Component | Recommended | Evidence / notes |
|---|---|---|
| **Kotlin** | **2.4.21** (bug-fix, 8 Oct 2026) | kotlinlang.org releases. 2.5.0 is planned for Dec 2026; KGP 2.5.0-Beta2 is on Maven Central. Do not adopt it before stable. |
| **AGP** | **9.5.0** (Oct 2026) | Supports up to API 37. Min/default Gradle **9.6.0**, JDK 17, Build Tools 36.0.0, default NDK 28.2.13676358. AGP 9 has **built-in Kotlin**: no separate `org.jetbrains.kotlin.android` plugin is needed. |
| **Gradle** | **9.8.2** (19 Oct 2026) | gradle.org. Kotlin 2.4.20's release notes advertise support up to Gradle 9.7.0. If you see KGP deprecation warnings on 9.8.x, fall back to **9.7.1**. |
| **JDK** | 17 (toolchain); building on JDK 21 is fine | AGP 9.5 minimum is 17. |
| **Android Studio** | Latest stable channel (release page lists "2026.2.x") | compileSdk 37 needs Studio Panda 3+ / AGP ≥ 9.1.1. Any current stable works. |
| **compileSdk** | **37** (Android 17, stable 16 Jun 2026) | androidx.hilt 1.4.0 and Compose 1.12 artifacts are compiled against API 37, so AGP ≥ 9.2.0 is required. |
| **targetSdk** | **36 minimum (Play requirement since 31 Aug 2026)**; plan **37** | Play: new apps and updates must target API 36+. Existing apps must target 35+ to stay visible to new users. Expect API 37 to be mandatory around Aug 2027. **Camera caveat:** with targetSdk 37, Android ignores `screenOrientation`, `resizeableActivity=false` and aspect-ratio limits on ≥600dp screens. The camera UI **must** handle rotation and large screens (CameraX `PreviewView` + rotation-aware overlays). |
| **minSdk** | **26** (Android 8.0) | Current AndroidX/Compose/CameraX already require ≥ 23. 26 gives adaptive icons, `java.time` without desugaring, and solid `TYPE_ROTATION_VECTOR`. It still covers ~97%+ of active devices. Use 24 only if analytics show a need. |
| **16 KB page size** | Mandatory | Play requires 16 KB-aligned native libraries for apps targeting API 35+ (enforced from 2025–2026, with extensions that ended in mid-2026). ML Kit / LiteRT / OpenCV `.so` files must be current builds. Verify with `zipalign -c -P 16 -v 4 app.apk`. |
| **KSP** | **2.3.13** | Maven Central. KSP2 is now versioned independently of Kotlin. |

### 4.2 Libraries (exact coordinates)

| Library | Coordinate | Notes |
|---|---|---|
| Compose BOM | `androidx.compose:compose-bom:2026.09.00` | Newest listed on the official BOM page. Maps foundation/material **1.12.1**, material3 **1.4.0**. Compose 1.12 adds mesh gradients and Wide Color Gamut (useful for accurate color swatches). |
| Compose compiler plugin | `org.jetbrains.kotlin.plugin.compose` **2.4.21** | Same version as Kotlin. |
| Material 3 | `androidx.compose.material3:material3` (from BOM → **1.4.0**) | 1.5.0-rc01 (4 Nov 2026) graduates most **Expressive** APIs. Adopt 1.5.0 when stable. |
| Activity Compose | `androidx.activity:activity-compose:1.13.0` | Stable, Mar 2026. |
| Lifecycle | `androidx.lifecycle:lifecycle-runtime-compose:2.11.0`, `lifecycle-viewmodel-compose:2.11.0` | Stable, Jun 2026. |
| Navigation | **`androidx.navigation3:navigation3-runtime:1.2.1`** + `navigation3-ui:1.2.1` | Navigation 3 is the Compose-first library. The official Navigation 2 page states that Navigation (2.x, latest `androidx.navigation:navigation-compose:2.10.2`) is in **maintenance mode, critical fixes only**. Choose Nav3 for a new app. |
| CameraX | `androidx.camera:camera-core|camera-camera2|camera-lifecycle|camera-view|camera-compose|camera-mlkit-vision:1.6.2` | Stable 26 Aug 2026. 1.6 moved onto **CameraPipe** (same stack as Pixel Camera) and stabilized the `SessionConfig` API. `camera-compose` (stable since 1.5.1) gives `CameraXViewfinder` for Compose. 1.7.0-rc02 is out (4 Nov 2026); move to it when it ships stable. |
| Core | `androidx.core:core:1.19.1` | `core-ktx` is now an empty compatibility artifact. |
| Room (history) | `androidx.room:room-runtime:2.8.5` + `ksp("androidx.room:room-compiler:2.8.5")` | For measurement history. |
| DataStore | `androidx.datastore:datastore-preferences` (latest stable) | Settings. Not verified in this pass. |
| Hilt | `com.google.dagger:hilt-android:2.60.1`, `ksp("com.google.dagger:hilt-compiler:2.60.1")`, plugin `com.google.dagger.hilt.android:2.60.1` | Maven Central latest. |
| AndroidX Hilt | `androidx.hilt:hilt-lifecycle-viewmodel-compose:1.4.0` | `hiltViewModel()` moved here in 1.3.0 (no navigation dependency). Needs KGP ≥ 2.2.0 and AGP ≥ 9.2.0. |
| ML Kit (verify!) | `com.google.mlkit:barcode-scanning:17.3.0` (bundled) or `com.google.android.gms:play-services-mlkit-barcode-scanning:18.3.1` (unbundled); `com.google.android.gms:play-services-mlkit-text-recognition:19.0.x` (unbundled v2) or `com.google.mlkit:text-recognition:16.0.1` (bundled v2) | From indexed copies of the official ML Kit release notes (latest entry 26 Oct 2026). developers.google.com was not reachable from the sandbox, so **re-check on https://developers.google.com/ml-kit/release-notes before pinning**. Prefer unbundled (Play services) models to keep the APK small. |
| Coroutines | `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0` | |
| Serialization | `org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0` | Nav3 keys and export JSON. |

### 4.3 Hilt vs. manual DI vs. Koin

- **Hilt (recommended).** Compile-time safety, first-party AndroidX integration (`hiltViewModel`), KSP support. It costs build time. For a project of about 10 feature modules it is the conventional, well-documented choice.
- **Manual DI (an `AppContainer`)** is perfectly viable for an MVP with fewer than 5 tools. CV analyzers are mostly pure classes anyway. Start manual if speed matters, and keep constructors injection-friendly so migration is mechanical.
- **Koin 4.2.2**: runtime DI, KMP-friendly. Choose it only if you plan a Compose Multiplatform/iOS port.

### 4.4 Version catalog (`gradle/libs.versions.toml`) skeleton

```toml
[versions]
agp = "9.5.0"
kotlin = "2.4.21"
ksp = "2.3.13"
composeBom = "2026.09.00"
activityCompose = "1.13.0"
lifecycle = "2.11.0"
navigation3 = "1.2.1"
camerax = "1.6.2"
core = "1.19.1"
room = "2.8.5"
hilt = "2.60.1"
androidxHilt = "1.4.0"
coroutines = "1.11.0"
serialization = "1.12.0"
robolectric = "4.17"
roborazzi = "1.77.0"
mockk = "1.14.11"
truth = "1.4.5"

[libraries]
androidx-core = { module = "androidx.core:core", version.ref = "core" }
androidx-compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
androidx-compose-material3 = { module = "androidx.compose.material3:material3" }
androidx-compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }
androidx-compose-ui-test-junit4 = { module = "androidx.compose.ui:ui-test-junit4" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-navigation3-runtime = { module = "androidx.navigation3:navigation3-runtime", version.ref = "navigation3" }
androidx-navigation3-ui = { module = "androidx.navigation3:navigation3-ui", version.ref = "navigation3" }
camerax-core = { module = "androidx.camera:camera-core", version.ref = "camerax" }
camerax-camera2 = { module = "androidx.camera:camera-camera2", version.ref = "camerax" }
camerax-lifecycle = { module = "androidx.camera:camera-lifecycle", version.ref = "camerax" }
camerax-view = { module = "androidx.camera:camera-view", version.ref = "camerax" }
camerax-compose = { module = "androidx.camera:camera-compose", version.ref = "camerax" }
camerax-mlkit = { module = "androidx.camera:camera-mlkit-vision", version.ref = "camerax" }
room-runtime = { module = "androidx.room:room-runtime", version.ref = "room" }
room-compiler = { module = "androidx.room:room-compiler", version.ref = "room" }
hilt-android = { module = "com.google.dagger:hilt-android", version.ref = "hilt" }
hilt-compiler = { module = "com.google.dagger:hilt-compiler", version.ref = "hilt" }
androidx-hilt-viewmodel-compose = { module = "androidx.hilt:hilt-lifecycle-viewmodel-compose", version.ref = "androidxHilt" }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
robolectric = { module = "org.robolectric:robolectric", version.ref = "robolectric" }
roborazzi-compose = { module = "io.github.takahirom.roborazzi:roborazzi-compose", version.ref = "roborazzi" }
mockk = { module = "io.mockk:mockk", version.ref = "mockk" }
truth = { module = "com.google.truth:truth", version.ref = "truth" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
roborazzi = { id = "io.github.takahirom.roborazzi", version.ref = "roborazzi" }
```

`gradle/wrapper/gradle-wrapper.properties`: `distributionUrl=https\://services.gradle.org/distributions/gradle-9.8.2-bin.zip`

### 4.5 Architecture notes specific to a CV app

- **One camera session, many analyzers.** Keep a single `ProcessCameraProvider` binding with `Preview` + `ImageAnalysis(STRATEGY_KEEP_ONLY_LATEST, OUTPUT_IMAGE_FORMAT_YUV_420_888)`. Swap the active `Analyzer` per tool. Do not rebind the camera per tool, because rebinding causes a black-flash delay.
- **Pure-Kotlin CV core module** (`:cv-core`, no Android deps): takes `LumaPlane(width, height, rowStride, ByteArray)` and returns results. This makes the code unit-testable on the JVM and reusable for a future KMP port.
- **Coordinate mapping**: use `MlKitAnalyzer` with `COORDINATE_SYSTEM_VIEW_REFERENCED`, or CameraX `CoordinateTransform`. Hand-rolled mapping breaks on rotation and large screens, which matters more now that targetSdk 37 forces resizability.
- **Sensors**: wrap `SensorManager` in `callbackFlow`, sample at `SENSOR_DELAY_GAME`, and unregister in `onStop` via `repeatOnLifecycle`. Fuse with `TYPE_ROTATION_VECTOR` rather than raw accelerometer and magnetometer data.

---

## 5. Privacy, permissions & Play policy

### 5.1 Camera permission UX

1. **Do not request on launch.** Show a tool picker first. Request `CAMERA` the moment the user opens a camera tool, after a one-screen rationale: "Everything is processed on your phone. No images leave your device."
2. Handle all three states: granted; denied (show inline retry); permanently denied (deep-link to app settings with `Settings.ACTION_APPLICATION_DETAILS_SETTINGS`).
3. Offer **non-camera fallbacks** (level, compass, metal detector need no permission). The app should be useful even with the camera denied.
4. Microphone (sound meter) and location (true north, sun position) are **separate, optional, just-in-time** requests. Use `ACCESS_COARSE_LOCATION`; it is enough for magnetic declination and sun position.
5. **Gallery import**: use the **Photo Picker** (`PickVisualMedia`). Play's Photo & Video Permissions policy allows `READ_MEDIA_IMAGES`/`READ_MEDIA_VIDEO` only when the picker cannot serve core functionality (policy clarified 15 Apr 2026, enforcement unchanged). Saving our own captures to MediaStore needs no read permission.

### 5.2 On-device only

- Use ML Kit on-device APIs (barcode, text v2, labeling, face, translate), which have no network round-trip. Avoid ML Kit's cloud-backed features.
- Ship **no analytics SDK by default**, or use a privacy-preserving opt-in. This keeps the **Data Safety** form honest ("No data collected"), which is a marketing asset in the store listing.
- Note that unbundled ML Kit models download through Google Play services. Disclose this.
- On-device GenAI (Gemini Nano via AICore) stays on-device, but only runs when the app is in the foreground.

### 5.3 Other policy items

- **Target API**: API 36 for every update since 31 Aug 2026.
- **16 KB page alignment** for all native libraries.
- **Android developer verification**: enforced from 30 Sep 2026 in Brazil, Indonesia, Singapore and Thailand (global rollout 2027). Play-distributed apps were ~99% auto-registered. Register the signing identity early if you also distribute APKs outside Play.
- **Face detection**: ML Kit face detection gives a bounding box and landmarks, not identity. Never store face data. State in the privacy policy that the face highlight is ephemeral. Avoid any "recognize who this is" feature (biometric data rules).
- **Metal detector, sound meter, speed tools**: add accuracy disclaimers. Do not market them as safety-critical.

---

## 6. Accessibility

### 6.1 Color-blind users (core audience)

About **8% of men and 0.4% of women** of European ancestry have red-green deficiency (4–6.5% of men of Chinese/Japanese ancestry). Design implications:

- **Never encode results only in color.** Every overlay uses shape, outline pattern or label as well (e.g. measured edges dashed vs. solid; shape highlights labelled "circle", "square").
- **Colorblind modes in the color tool**:
  - *Name it*: simplified names ("dark red") plus precise names ("crimson #DC143C"), and a confidence percentage.
  - *Distinguish*: tap two regions and the app says whether they are confusable for protan, deutan or tritan vision.
  - *Filter*: live Daltonization / CVD simulation shader over the preview (`RenderEffect` / AGSL `RuntimeShader` on API 33+, with a CPU fallback).
  - *Find*: "highlight everything that is red" via HSV thresholding, rendered as a striped overlay.
- **Palette choice for our own UI**: Okabe–Ito or a viridis-style palette for charts and overlays. Test with the Android developer option *Simulate color space*.
- Report colors in **CIELAB / ΔE2000** internally. Name matching by nearest ΔE is far more perceptually correct than RGB distance.

### 6.2 TalkBack and motor accessibility

- Live results need a `Modifier.semantics { liveRegion = LiveRegionMode.Polite }` readout, throttled to about one announcement per second to avoid spam. Example: "Level: 2 degrees left".
- **Audio and haptic feedback modes** for level and metal detector: tone pitch and vibration intensity map to the value. These help blind users and are also fun for sighted users.
- A large "Freeze" button (≥ 48dp, ideally 72dp) so users can analyze a still frame without holding steady.
- Respect font scale up to 200%, and keep overlays legible over any background (text with a scrim or outline).
- Respect *Remove animations* and *Reduce motion* settings for AR stickers and effects.
- The Accessibility Scanner and Compose `ui-test` semantics checks belong in CI (see §7).

---

## 7. Testing strategy for CV apps

| Layer | What | Tooling |
|---|---|---|
| **Pure-JVM unit tests** (fast, most tests) | Shape detection, color naming, ΔE math, EV calculation, tilt-distance trigonometry, sensor filters | JUnit + Truth 1.4.5 / MockK 1.14.11. Generate **synthetic images** programmatically: a `LumaPlane` with a drawn circle of radius r gives the expected center ± 1 px; add Gaussian noise, rotation, blur and low-contrast variants. Property-based tests catch threshold brittleness. |
| **Robolectric tests** | Code that touches `Bitmap`, `Color`, `ImageProxy` conversions, `SensorManager` (Robolectric `ShadowSensorManager` lets you inject sensor events) | Robolectric **4.17** with `@GraphicsMode(NATIVE)` so real `Bitmap`/`Canvas` drawing runs on the JVM. |
| **Golden-image fixtures** | Real photos (rulers, A4 sheets, color checker cards, coins) with ground-truth JSON. Assert metrics within tolerance (e.g. size error < 3%, ΔE < 5) | Store under `src/test/resources/fixtures`. Track accuracy over time as a CI metric, not just pass/fail. |
| **Screenshot tests** | Overlays, tool screens, dark mode, font scale 200%, colorblind palettes | **Roborazzi 1.77.0** (runs on Robolectric, supports Compose). Paparazzi stable 1.3.5 also works (2.0 is alpha). Render overlays over a fixed fixture image, never a live camera. |
| **Compose UI tests** | Permission-denied flows, navigation, semantics/TalkBack labels | `ui-test-junit4` from the BOM. Fake the camera with a `FakeFrameSource` injected via DI. |
| **Instrumented / device** | CameraX binding, rotation, large screens (targetSdk 37), real sensors | Gradle Managed Devices + Firebase Test Lab matrix (low-end Android 8 device, Pixel, Samsung foldable, tablet). |
| **Performance** | Analyzer latency per frame (budget ≤ 16–33 ms), allocations, thermal | Macrobenchmark + Baseline Profiles; `Trace.beginSection` inside analyzers. |

Rule: **every CV algorithm gets a synthetic-image test before it gets a UI.** This keeps the `:cv-core` module fully testable without a device.

---

## 8. Monetization & growth

### 8.1 Model

Recommended: **free core + one-time "Pro" unlock (≈ USD 4.99–7.99), plus an optional low-cost yearly "Pro+" (≈ USD 9.99/yr) for cloud-free power features.** No weekly subscriptions. Competitors' weekly plans (USD 14.99–19.99/week) generate billing complaints, and "fair pricing" is a differentiator we can put in the store listing.

| Free forever | Pro (one-time) | Pro+ (optional yearly, later) |
|---|---|---|
| All basic tools: measure, color pick, shapes, level, compass, QR, metal detector | Measurement history with photos, unlimited | Batch OCR + translate packs |
| No ads (or a single, non-intrusive banner option) | Export (PDF / CSV / DXF / JSON), annotated photo export | Advanced pro meters (EV spot meter, logging graphs, CSV streaming like Physics Toolbox) |
| | Palette library + export to Coolors-compatible / ASE / CSS | Custom AR sticker packs |
| | Colorblind "Distinguish" + filter modes (**consider keeping these free as an accessibility commitment**) | |

Education licensing (schools bulk-buy, like Physics Toolbox's education market) is a secondary channel: "Physics lab mode" with a data logger.

### 8.2 "Magic" wow features (growth engines)

1. **Measurement history with photos**: each measurement is stored as a photo plus overlay layers plus metadata (tool, value, confidence, time, optional place). Room + app-private storage. Users can search and re-open "the fridge gap I measured".
2. **Annotated export & share**: one tap shares an image with measurement lines, dimensions and a subtle watermark ("Measured with AR Toolbox"). That is organic growth. Android Sharesheet with `FileProvider`.
3. **AR stickers / measurement "tags"**: pin labels in the scene (ARCore anchors when available, otherwise a 2D-tracked label via ML Kit object tracking).
4. **"Room report" PDF**: a multi-measurement report for renters, movers and DIY. Exports are what Moasure-class pros pay for.
5. **Color "palette from the world"**: capture 5 colors from real objects, get CSS/Material 3 theme tokens. A Material You theme generator from your living room has strong designer and social appeal.
6. **Tree-height challenge / AR "magic tricks"**: height-of-building and metal-detector are TikTok-friendly. Add a built-in screen-record share for 10-second clips.
7. **Home-screen widgets & Quick Settings tiles**: "Level", "Scan QR", "Color pick" tiles cut time-to-value to one tap.
8. **Gemini Nano "explain this" (optional)**: an on-device caption for any freeze-frame, on supported devices.

### 8.3 ASO & growth

- Store listing keywords: "AR ruler", "tape measure", "color identifier colorblind", "bubble level", "light meter", "metal detector", "tree height". Each tool deserves a screenshot and a short video.
- Pitch the **privacy angle** ("no account, no cloud, Data Safety: no data collected") and the **accessibility angle** (outreach to colorblind communities, e.g. r/ColorBlind, accessibility bloggers).
- Deep links per tool (`artoolbox://tool/level`) for shortcuts, widgets and sharing.
- A Google Play **custom store listing** per audience (DIY / photographers / colorblind / students).

---

## 9. Risks & open questions

- **Accuracy expectations**: single-camera measuring without depth is ±5–10% at best. Always show a confidence or error band, and encourage a reference object (credit card 85.60 × 53.98 mm, A4 paper) for calibration.
- **Sensor heterogeneity**: lux sensors, magnetometers and microphones vary wildly. Offer per-device calibration and store offsets in DataStore.
- **ML Kit versions** must be re-verified from the official page before pinning (sandbox could not reach developers.google.com).
- **Gradle 9.8 + Kotlin 2.4.21**: confirm there are no KGP warnings. Otherwise pin Gradle 9.7.1.
- **Kotlin 2.5.0** (Dec 2026) and **CameraX 1.7.0** (RC now) will likely ship stable within weeks of this report. Schedule a dependency bump sprint.

---

## 10. Sources

**Toolchain / libraries**
- AGP 9.5.0 release notes: https://developer.android.com/build/releases/agp-9-5-0-release-notes
- AGP 9.4.0 / 9.3.0 / 9.2.0 notes: https://developer.android.com/build/releases/agp-9-4-0-release-notes , https://developer.android.com/build/releases/agp-9-3-0-release-notes , https://developer.android.com/build/releases/agp-9-2-0-release-notes
- Gradle releases: https://gradle.org/releases/
- Kotlin releases: https://kotlinlang.org/docs/releases.html ; Kotlin 2.4.20 blog: https://blog.jetbrains.com/kotlin/2026/09/kotlin-2-4-20-released/ ; What's new in 2.4.0: https://kotlinlang.org/docs/whatsnew24.html
- Compose BOM: https://developer.android.com/develop/ui/compose/bom ; mapping: https://developer.android.com/develop/ui/compose/bom/bom-mapping
- Compose August '26 release blog: https://android-developers.googleblog.com/2026/08/jetpack-compose-august-2026-release.html
- Compose runtime releases: https://developer.android.com/jetpack/androidx/releases/compose-runtime
- Material3 releases: https://developer.android.com/jetpack/androidx/releases/compose-material3
- CameraX releases: https://developer.android.com/jetpack/androidx/releases/camera ; CameraX 1.5 blog: https://android-developers.googleblog.com/2025/11/introducing-camerax-15-powerful-video.html
- ML Kit Analyzer: https://developer.android.com/media/camera/camerax/mlkitanalyzer ; API ref: https://developer.android.com/reference/kotlin/androidx/camera/mlkit/vision/MlKitAnalyzer
- Navigation releases: https://developer.android.com/jetpack/androidx/releases/navigation ; Navigation 3: https://developer.android.com/jetpack/androidx/releases/navigation3
- Lifecycle: https://developer.android.com/jetpack/androidx/releases/lifecycle ; Activity: https://developer.android.com/jetpack/androidx/releases/activity ; Core: https://developer.android.com/jetpack/androidx/releases/core ; Room: https://developer.android.com/jetpack/androidx/releases/room
- AndroidX Hilt: https://developer.android.com/jetpack/androidx/releases/hilt ; Dagger/Hilt on Maven Central: https://repo1.maven.org/maven2/com/google/dagger/hilt-android/maven-metadata.xml
- KSP / Robolectric / Roborazzi / Paparazzi / MockK / Koin on Maven Central: https://repo1.maven.org/maven2/com/google/devtools/ksp/ , https://repo1.maven.org/maven2/org/robolectric/robolectric/ , https://repo1.maven.org/maven2/io/github/takahirom/roborazzi/ , https://repo1.maven.org/maven2/app/cash/paparazzi/paparazzi/ , https://repo1.maven.org/maven2/io/mockk/mockk/ , https://repo1.maven.org/maven2/io/insert-koin/koin-android/
- Android Studio releases: https://developer.android.com/studio/releases
- ML Kit release notes: https://developers.google.com/ml-kit/release-notes ; ML Kit GenAI: https://developers.google.com/ml-kit/genai ; Prompt API coverage: https://www.infoq.com/news/2025/11/android-genai-prompt-api
- ARCore SDK 1.31 (16-bit depth): https://github.com/google-ar/arcore-android-sdk/releases/tag/v1.31.0 ; ARCore updates: https://developers.googleblog.com/en/unlock-new-use-cases-and-increase-developer-velocity-with-the-latest-arcore-updates/

**Platform & policy**
- Target API requirement: https://developer.android.com/google/play/requirements/target-sdk ; Play Console help: https://support.google.com/googleplay/android-developer/answer/11926878
- Android 17 overview / targetSdk 37 large-screen behavior: https://www.testmuai.com/blog/whats-new-in-android-17/ ; https://techlomedia.in/2026/06/google-rolls-out-android-17-focusing-on-ai-productivity-and-privacy-124732/
- 16 KB page size: https://github.com/expo/fyi/blob/main/android-16kb-page-sizes.md ; https://help.pushwoosh.com/hc/en-us/articles/31409797287453-Android-16KB-Page-Size-Support
- Photo & video permissions: https://support.google.com/googleplay/android-developer/answer/16926792 ; https://support.google.com/googleplay/android-developer/answer/14115180
- Developer verification: https://developer.android.com/blog/posts/android-developer-verification-building-a-safer-ecosystem-together ; https://www.techrepublic.com/article/news-google-android-developer-verification-september-2026/

**Competitors & market**
- Google Measure shutdown: https://9to5google.com/2021/06/08/google-measure-ar-app-sunset/ ; https://www.engadget.com/google-ends-support-augmented-reality-measure-app-075038678.html ; https://androidcentral.com/rip-google-measure-short-term-solution-long-term-problem
- AR Ruler (Grymala): https://apps.apple.com/np/app/tape-measure-measurement-ruler/id1326773975 ; https://mwm.ai/apps/measuring-tape-photo-ruler/1020133524 ; https://apptail.io/app/ruler-measure-measuring-tape-pIn/canada
- Moasure: https://www.lawnandlandscape.com/news/moasure-one-updates-technology ; https://www.moasure.com/pages/moasure-one-trade-in ; https://www.producthunt.com/posts/moasure-one/reviews
- Color Grab: https://apps.appfollow.io/android/color-grab-color-detection/com.loomatix.colorgrab?country=us ; https://smartphones.gadgethacks.com/how-to/identify-any-shade-color-with-your-android-device-using-color-grab-app-0140027 ; https://chrome-stats.com/d/com.loomatix.colorgrab
- Coolors: https://apps.apple.com/es/app/coolors/id956480678?l=en ; https://www.blogdumoderateur.com/tools/coolors/
- Color Name AR & peers: https://apps.apple.com/us/app/color-name-ar/id906955675 ; https://apps.apple.com/us/app/ar-color-name/id1531057219 ; https://apple.co/2UEbXOM
- Google Lens usage: https://scalevise.com/resources/google-lens-25-billion-monthly-visual-searches/ ; https://www.macrumors.com/2024/10/03/google-lens-video-search-voice-input/
- Photomath: https://en.wikipedia.org/wiki/Photomath ; https://www.myengineeringbuddy.com/blog/photomath-reviews-alternatives-pricing-offerings/ ; https://clickyourapp.com/insights/details/photomath/
- Physics Toolbox: https://www.appbrain.com/app/com.chrystianvieyra.physicstoolboxsuite ; https://appgoblin.info/apps/com.chrystianvieyra.physicstoolboxsuite ; https://www.appbrain.com/app/net.vieyrasoftware.physicstoolboxsuitepro
- Clinometer / bubble levels: https://appgoblin.info/apps/com.plaincode.clinometer ; https://www.bluestacks.com/campaign/com.plaincode.clinometer/es ; https://apps.appfollow.io/android/bubble-level-free-no-ads/fr.avianey.level?country=us

**Accessibility**
- Red-green CVD prevalence (Birch 2012, PubMed): https://pubmed.ncbi.nlm.nih.gov/22472762/
- Why CVD is more common in men: https://www.livescience.com/health/genetics/why-is-color-blindness-so-much-more-common-in-men-than-in-women

> Ratings and download counts come from third-party aggregators (AppBrain, AppGoblin, AppFollow) with differing snapshot dates. Treat them as order-of-magnitude figures.
