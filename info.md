# info.md — context dump for AI continuation (written 2026-12-04; conversation started 2026-11-05)

## U
user=GitHub nikhil914 | email: private, in session context only, NOT stored here | git commit author used=name "rj16dp" + user's email (set via `git -c user.name=... -c user.email=...`, not global config)
goal1=deep research on Android app "Real-World Magic AR Toolbox" (camera+overlays: measure objects, detect colors, highlight shapes square/circle/face; mixes sensors+camera+image processing)
goal2=add own suggestions + roadmap + start building app
pref="consume a lot of tokens, keep task running in multiple threads" → explicit OK to use parallel subagents
decision: mid-session user said "Clone the repository nikhil914/Cam-ar-tool" then "build the app there" → repo nikhil914/cam-ar-tool = home of project
decision: user STOPPED (killed) all 3 parallel :core builder agents (color, shape, measure) before they committed. Reason not stated (?)
open, unanswered by user: (1) restart 3 parallel builder threads in cam-ar-tool vs write sequentially here? (2) OK to push to `main` of nikhil914/cam-ar-tool (repo empty)?
last request: write this info.md (dense, LLM-readable, certainty marks)
tone: session ran "caveman" terse plugin mode for chat replies; files/commits written in normal prose
rejected: none explicit

## P
name="Real-World Magic AR Toolbox" | app label="AR Toolbox" | applicationId/namespace=com.realworldmagic.artoolbox | core pkg=com.realworldmagic.core
thesis: privacy-first, on-device "one camera, many instruments", fair one-time Pro, no weekly subs
MVP tools (Tool enum order): MEASURE | COLOR | SHAPES | FACE | LEVEL
- MEASURE: reference-card mode (tap 4 corners of card/A4 → homography → tap 2 pts → mm) + tilt mode (phone height h, aim base/top) ; ARCore mode later (optional)
- COLOR: center reticle, robust patch avg, nearest name CIEDE2000 + basic family, HEX/RGB/HSV/LAB, freeze, 5-color k-means palette, TalkBack
- SHAPES: pure-Kotlin Otsu/Canny→contours→RDP→classifier(triangle,square,rectangle,pentagon,hexagon,circle,ellipse)+IoU tracker+type hysteresis
- FACE: ML Kit fast mode, tracking IDs, smile/eyes-open hints, front/back toggle (IMPLEMENTED in app)
- LEVEL: bubble level/inclinometer from gravity sensor
out-of-scope MVP: OpenCV, Hilt, Room, Navigation3, cloud anything
later (roadmap Ph2-3): ARCore measure, card auto-detect (aspect≈1.586), white-paper calibration, AE/AWB lock, CVD filters, XKCD 954 names, One-Euro filter, history w/ photos (Room), export; protractor, light meter, compass, metal detector, QR/barcode, OCR+translate, tree/building height, sun/horizon, optical-flow speed
monetization: free core forever + one-time Pro (AR multi-point, history/export, extra instruments); no weekly plans

## ARCH
repo=/home/user/cam-ar-tool (origin https://github.com/nikhil914/cam-ar-tool, branch main, NOT pushed; remote empty (v) `git ls-remote` returned nothing)
commits(local): 1cb1447 "Scaffold project with pure-Kotlin core module and geometry helpers" → d4f0e6b "Add Android app skeleton, camera pipeline, face tool, research and roadmap"
origin of history: built in /home/user/ARToolbox, then `git pull /home/user/ARToolbox main` into cam-ar-tool. ARToolbox still exists (same commits) + .claude/worktrees/ (gitignored)
root files: settings.gradle.kts | build.gradle.kts | gradle.properties | gradle/libs.versions.toml | gradle/wrapper/{gradle-wrapper.jar,properties} (Gradle 9.7.1) | gradlew(.bat) | .gitignore (.gradle/ build/ local.properties .idea/ *.iml .kotlin/ captures/ .claude/) | docs/ROADMAP.md | docs/research/01-measurement.md(810 lines) 02-color-shape-face.md(843) 03-product-and-stack.md(364)
settings.gradle.kts: pluginManagement+dependencyResolutionManagement repos = google{content includeGroupByRegex com\.android.* com\.google.* androidx.*} + mavenCentral (+gradlePluginPortal for plugins) | FAIL_ON_PROJECT_REPOS | include :core always | include :app unless `-PcoreOnly=true`
root build.gradle.kts: NO plugins (comment only). Each module applies its own plugins (fix 0a72cad; see AVOID)
gradle.properties: org.gradle.jvmargs=-Xmx4g, parallel=true, caching=true, android.useAndroidX=true, kotlin.code.style=official
:core (pure Kotlin/JVM, jvmTarget 17, java src/target 17, no toolchain; tests JUnit5 platform + kotlin-test)
- geom/Geometry.kt: data class Point2(x,y){plus,minus,times,distanceTo,cross,dot} | data class Box(left,top,right,bottom){width,height,area,center,intersect(o):Box?,iou(o):Double; companion of(points)} | object Polygons{signedArea,area,perimeter(pts,closed=true),centroid,convexHull (Andrew monotone chain, CCW),isConvex}
- overlay/ImageToViewTransform.kt: class ImageToViewTransform(imageWidth,imageHeight,viewWidth,viewHeight,scaleType=FILL_CENTER|FIT_CENTER,mirrorX=false){scale,offsetX,offsetY,toView(Point2),toView(Box),toImage(Point2),visibleImageRect()}; companion uprightSize(bufW,bufH,rot):Pair | rotatePoint(p,bufW,bufH,rot)
- tests: GeometryTest (3), overlay/ImageToViewTransformTest (5) — all pass (v)
- MISSING in repo: core/color, core/shape, core/measure, core/sensor packages (agents killed)
:app (Android, AGP 9 built-in Kotlin → no kotlin-android plugin; plugins android.application + kotlin.compose)
- app/build.gradle.kts: compileSdk 37, minSdk 26, targetSdk 36, versionCode 1, versionName 0.1.0, release minify+shrinkResources, Java 17, compose=true, unitTests.isIncludeAndroidResources; deps: project(:core), core-ktx, activity-compose, lifecycle-runtime-compose, lifecycle-viewmodel-compose, datastore-preferences, coroutines-android, compose BOM(ui, ui-graphics, tooling-preview, material3, material-icons-extended, debug ui-tooling), camerax core/camera2/lifecycle/view, mlkit face-detection (bundled), arcore; test junit4 + robolectric
- AndroidManifest: CAMERA perm; uses-feature camera.any required, camera.ar/accelerometer/compass/light required=false; meta com.google.ar.core=optional; com.google.mlkit.vision.DEPENDENCIES=face; single MainActivity exported, configChanges orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden
- res: values/strings.xml (app_name, camera_rationale, grant_camera, open_settings, tool_* titles/descs, freeze, unfreeze, privacy_note) | values/themes.xml Theme.ARToolbox parent android:Theme.Material.NoActionBar black bg transparent bars | xml/data_extraction_rules.xml | drawable/ic_launcher.xml vector (reticle #7CF2D4 + sparkle #FFD166 on #1B1F3B)
- MainActivity.kt: enableEdgeToEdge; setContent{ToolboxTheme{ToolboxApp()}}
- ui/theme/Theme.kt: OverlayColors + ToolboxTheme (dynamic color API31+, else custom dark/light)
- ui/Tool.kt: enum Tool(@StringRes title, description, icon:ImageVector, needsCamera=true): MEASURE(Straighten) COLOR(Palette) SHAPES(Category) FACE(Face) LEVEL(CenterFocusStrong)
- ui/ToolboxApp.kt: rememberSaveable current:Tool?; BackHandler; AnimatedContent; camera tools wrapped in CameraPermissionGate; routes to MeasureScreen/ColorScreen/ShapesScreen/FaceScreen/LevelScreen(onBack) — 4 of these DO NOT EXIST yet → :app won't compile
- ui/home/HomeScreen.kt: Scaffold+LargeTopAppBar, LazyVerticalGrid Adaptive(160.dp) of ToolCards + privacy note
- ui/components/ToolScaffold.kt: ToolScaffold(title,onBack,status?,actions,bottom?,content) full-bleed black, scrim top bar w/ back, status = polite liveRegion | LensToggle(lensFacing,onChange)
- camera/CameraPermissionGate.kt: checks CAMERA; RequestPermission launcher; after denial w/o rationale → "Open settings" (ACTION_APPLICATION_DETAILS_SETTINGS)
- camera/CameraView.kt: data class AnalysisConfig(targetSize=Size(640,480), outputFormat=YUV_420_888) | @Composable CameraView(modifier,lensFacing=BACK,analysisConfig,analyzer?,onCamera) → ProcessCameraProvider, Preview+ImageAnalysis both RATIO_4_3_FALLBACK_AUTO_STRATEGY (shared FOV), ResolutionStrategy FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER, STRATEGY_KEEP_ONLY_LATEST, single-thread executor "camera-analysis", PreviewView FILL_CENTER + COMPATIBLE; unbindAll on dispose
- camera/FrameConverters.kt: LumaFrame(w,h,IntArray,rot) | ArgbFrame(w,h,pixels,rot) | ImageProxy.toLumaFrame(step=1) | ImageProxy.toArgbFrame(step=1) (RGBA_8888, rowStride aware) | rotateInts(src,w,h,deg):Triple
- camera/ThrottledAnalyzer.kt: ThrottledAnalyzer(maxFps, block:(ImageProxy)->Unit) drops+closes frames; block must close
- sensors/SensorFlows.kt: SensorSample(values,timestampNs,accuracy) | Context.hasSensor(type) | Context.sensorFlow(type,delay=GAME):Flow (callbackFlow, conflate) | Context.gravityFlow() (TYPE_GRAVITY else ACCELEROMETER) | @Composable rememberSensor(type), rememberGravity()
- tools/face/FaceScreen.kt: FaceResult(id,box:core Box,contour,smiling,leftEyeOpen,rightEyeOpen,headYaw) | FaceFrame(imageWidth,imageHeight,faces) | FaceScreen(onBack): default FRONT lens; ML Kit FaceDetectorOptions PERFORMANCE_MODE_FAST, CLASSIFICATION_MODE_ALL, CONTOUR_MODE_NONE, minFaceSize 0.15f, enableTracking; ThrottledAnalyzer 15fps; InputImage.fromMediaImage(media,rotation); proxy closed in addOnCompleteListener; overlay Canvas maps via ImageToViewTransform(mirrorX=front) drawRoundRect + label "😊 smiling/😐 neutral · eyes closed/wink"
- empty dirs planned (not in git): tools/color, tools/shapes, tools/measure, tools/level
data flow: CameraX ImageAnalysis (YUV 640x480 4:3) → ThrottledAnalyzer → converter (Luma/Argb, upright via rotationDegrees) → core algorithm → Compose state → Canvas overlay mapped by ImageToViewTransform (FILL_CENTER) over PreviewView
UNCOMMITTED partial agent output (untested, NOT in cam-ar-tool, lost if container reclaimed): /home/user/ARToolbox/.claude/worktrees/
- agent-a3c35146bdd4e6e51/core/src/main/kotlin/com/realworldmagic/core/color/: ColorBlindness.kt(147) ColorNamer.kt(106) ColorSampler.kt(196) ColorSpaces.kt(322) DeltaE.kt(103) DominantColors.kt(203) NamedColors.kt(101); no tests; WhiteBalance.kt missing
- agent-a903ff194505797ed/core/.../measure/: CameraIntrinsics(158) Homography(244) PinholeMeasurer(55) ReferenceObjects(68) TiltMeasurer(162) Units(172) World3D(227); sensor/: ComplementaryFilter(69) Level(89) LowPassFilter(57); Compass.kt + LuxMeter.kt missing; no tests
- agent-a90a8a4e962d140c4/core/.../shape/: Contours(131) Filters(315) GrayImage(147) RotatingCalipers(130) Simplify(143); ShapeClassifier/ShapeDetector/ShapeTracker missing; no tests
branches in ARToolbox: worktree-agent-a3c35146bdd4e6e51 | worktree-agent-a903ff194505797ed | worktree-agent-a90a8a4e962d140c4 (all at 1cb1447, nothing committed)

## DS
overlay tokens: Accent #7CF2D4 | Warn #FFD166 | Danger #FF6B6B | Face #9B8CFF | Scrim #99000000 | Label white
dark scheme: primary #7CF2D4 secondary #FFD166 tertiary #9B8CFF background #0E1022 surface #161A33 | light: primary #006B5A secondary #8A5A00 tertiary #5B4CC4 | dynamic color on API31+
layout: home = LargeTopAppBar + adaptive grid cards (icon 36dp, title, desc); tool = full-bleed camera, translucent top bar (back, title, live status, actions), optional bottom scrim panel; face box rounded 24px stroke 5, label 18sp on scrim
a11y: status line liveRegion Polite (TalkBack announces readings); privacy note "All processing happens on-device."
nav: flat saveable enum state, no nav lib (Nav3 1.2.1 recommended later if deep links)

## CALC
FILL_CENTER: scale=max(vw/iw, vh/ih); FIT_CENTER: min(...); offset=(v - i*scale)/2; view=x*scale+offX (mirror: x=iw-x)
rotatePoint cw: 90:(bufH-y, x) | 180:(bufW-x, bufH-y) | 270:(y, bufW-x); upright size swaps w/h for 90/270
IoU=inter/(A+B-inter); shoelace area; Andrew monotone-chain hull
circularity=4πA/P² ; solidity=A/hullA ; RDP epsilon=fraction of perimeter (like approxPolyDP)
homography: DLT 4-pt, 8x8 Gaussian elim w/ partial pivot; card ID-1 85.60x53.98 mm (aspect 1.586); A4 210x297; Letter 215.9x279.4; US quarter 24.26mm; 1 Euro 23.25mm; ₹10 coin 27mm
tilt: d=h/tan(α) (α=depression angle to base) | H=h+D·tan(β) | two-angle: H=d·(tan α_top + tan α_base) ; 1° error → 6% at 5 m, 12% at 10 m → cap ~10 m, average readings
pinhole: realSize=pixelSize·Z/f ; focus distance m=1/diopters (hint only)
EV100=log2(N²/t) − log2(ISO/100)
magnetometer baseline Earth field ~25–65 µT
color: avg in linear RGB, convert to LAB, nearest name by CIEDE2000; Machado 2009 CVD matrices in linear RGB; daltonize
smoothing: EMA / One-Euro on timestamps; IoU greedy tracker + type hysteresis (N frames) + drop after M misses
ML Kit rule: contours only for most prominent face and contour mode disables tracking → CONTOUR_MODE_NONE

## RES
sources: 3 subagent reports (WebSearch/WebFetch) saved in docs/research/*.md with URLs; developers.google.com, maven.google.com, dl.google.com, ai.google.dev, mvnrepository, pmc.ncbi, mdpi BLOCKED to agents → those facts from search snippets (u)
measurement accuracy (est + sources): ARCore plane/depth ±1–2.5 cm ≤1 m, 1–3% to 3 m | ARCore Raw Depth similar, better curved | card/A4 homography 0.5–2% coplanar | ArUco 0.3–1% | pinhole+known dist 2–5% | focus distance 10–20% <1 m, useless >1.5 m | tilt+height 3–6% at 2–5 m, 10%+ >10 m | ToF DEPTH16 ±1–2% <3 m (rare hw)
ARCore: >87% active devices support Depth API as of Oct 2025 (u snippet) | ~1B Play Services for AR installs Dec 2020 | 16-bit depth up to 65,535 mm since 1.31 | ARCore 1.56 made API 37 target (leaks into apps w/o own targetSdk) | check ArCoreApk.checkAvailability + requestInstall + isDepthModeSupported | never measure on Instant Placement hits | Sceneform archived, don't use
versions (Maven Central, checked by agents Nov 2026): com.google.ar:core 1.57.0 (2026-10-16)(v) | io.github.sceneview:arsceneview 4.66.0 (2026-11-04; deps ARCore 1.57.0 + Compose BOM 2026.09.00)(v) | Filament 1.77.3 (v) | org.opencv:opencv 5.0.0 latest but fails Play 16KB page → use 5.0.0.1 (GH issue #29375) or 4.14.0 (2026-07-21)(v) ; OpenCV 5 moved approxPolyDP/arcLength/contourArea/boundingRect/minAreaRect/isContourConvex/fitEllipse/moments → org.opencv.geometry.Geometry; Canny/GaussianBlur/findContours/HoughCircles stay Imgproc; Haar cascades removed; arm64 .so 33.4 MB uncompressed/13.7 MB compressed + libc++_shared 1.3 MB; OpenCV 5 Java `ArucoDetector` class unconfirmed (u)
CameraX 1.6.2 stable 2026-08-26 (v); 1.7.0-rc02 exists, only 1.7 has OUTPUT_IMAGE_FORMAT_PRIVATE GPU analysis | setOutputImageRotationEnabled costs 10–15 ms/frame → keep off | LifecycleCameraController + COORDINATE_SYSTEM_VIEW_REFERENCED: matrix maps from SENSOR coords, combine with inverse imageInfo.sensorToBufferTransformMatrix
ML Kit: face-detection 16.1.7 bundled ~6.9 MB (u) | play-services-mlkit-face-detection 17.1.0 unbundled ~800 KB (u) | object-detection 17.0.2 (u) | barcode bundled 17.3.0 / GMS 18.3.1 (u) | text v2 bundled 16.0.1 / GMS 19.0.x (u) | mediapipe tasks-vision 1.1.1 (u; GH tag 1.2.2 not confirmed on Google Maven) 478-pt mesh, 52 blendshapes
androidx.palette:palette 1.1.0 (palette-ktx now empty artifact)(u) | XKCD color list 954 names
stack (agent 3, official pages Nov 2026): Kotlin 2.4.21 (2.5.0 planned Dec 2026) | KSP 2.3.13 | AGP 9.5.0 needs Gradle ≥9.6.0, JDK 17, Build Tools 36.0.0, built-in Kotlin | Gradle 9.8.2 latest (Kotlin 2.4.20 officially ≤9.7.0 → chose 9.7.1) | compileSdk 37 (Android 17) | Play: targetSdk ≥36 required since 2026-08-31 | targetSdk 37 → Android 17 ignores orientation locks on large screens | native libs 16 KB aligned required | Photo Picker over gallery perms | developer verification started 2026-09-30 in 4 countries, global 2027 | Compose BOM 2026.09.00 (foundation 1.12.1, material3 1.4.0; 1.5.0-rc01 Expressive) | navigation3 1.2.1 (Nav2 2.10.2 maintenance mode) | Hilt 2.60.1 + androidx.hilt:hilt-lifecycle-viewmodel-compose 1.4.0 | activity-compose 1.13.0 | lifecycle 2.11.0 | androidx.core 1.19.1 | Room 2.8.5 | coroutines 1.11.0 | serialization 1.12.0 | Robolectric 4.17 | Roborazzi 1.77.0 | MockK 1.14.11 | Truth 1.4.5
competitors: Google Measure pulled from Play June 2021 | AR Ruler/Ruler App (Grymala) ~3M+ dl 4.2★, subs USD 6/mo, 14.99–19.99/wk, 39–99.99/yr, billing complaints | Moasure hw ~USD 349, PLUS export USD 9.99/mo → pros pay for export+history | Color Grab (Loomatix) 4.5–4.7★ 15–16K ratings free no ads, dated UI | Coolors Pro ≈EUR 4.99/mo or EUR 34.99–35.99/yr, free 5 colors/palette 10 saved | Color Name AR iOS-only → Android gap | Google Lens ~20B monthly visual searches 2024, 25B+ later, cloud, no measuring | Photomath Plus ~USD 9.99/mo 59.99–69.99/yr, paywall backlash | Physics Toolbox ~1.7–1.8M installs 4.8★ ~24K ratings Pro USD 2.99 no camera overlay | Clinometer (plaincode) ~9.1M installs 4.4★ 52K ratings
gap/positioning: "One camera, a dozen instruments. Everything on-device, no account, no weekly subscription."
extra-tool ranking (Effort1-5/Wow1-5): QR 1/2 | level 1/3 | compass 2/3 | protractor 1-2/3 | light meter 2/4 | OCR+translate 2-3/5 | sound meter 2/2 (RECORD_AUDIO cost) | object labeling 2/3 | tilt distance 2/4 | tree/building height 2/5 | metal detector 1/4 | sky/horizon 3/4 | optical-flow speed 4/4 | ARCore depth 4/4 | GenAI describe (Gemini Nano/AICore) 2/4
order: v1.1 level, metal detector, QR, protractor | v1.2 clinometer magic (height+distance), light meter, compass | v1.3 OCR+translate, labeling, GenAI | v2 sun/horizon, ARCore depth, optical flow
CVD: ~8% of men colorblind → core audience; white balance = real accuracy limit for color naming

## ENV
container: cloud, ephemeral; JDK 21 only (/usr/lib/jvm/java-21-openjdk-amd64) | system gradle 8.14.3 (/opt/gradle) | maven 3.9.11 | node22/24 | 4 CPU 15 GB RAM | NO Android SDK, no sdkmanager/adb
network (agent proxy, ORIGINAL Default env; superseded by env "cam-ar-tool" below): BLOCKED 403 → dl.google.com, maven.google.com/* artifacts (redirect to dl.google.com), dl-ssl.google.com, redirector.gvt1.com, services.gradle.org, jitpack.io, mirrors (aliyun, tencent, huaweicloud) | OK → repo.maven.apache.org (rate-limits 429), plugins.gradle.org (303→Central), raw.githubusercontent.com (e.g. Sable/android-platforms android-35/android.jar 27 MB downloadable), github.com git via proxy for attached repos, npm/pypi
network now (env "cam-ar-tool", v 2026-12-05): dl.google.com + maven.google.com + services.gradle.org reachable; AGP/AndroidX/ML Kit resolve; `./gradlew :app:help` configures locally. BLOCKED: productionresultssa4.blob.core.windows.net (so `gh run download` of CI artifacts fails) and `gh api .../actions/permissions`
consequence: :app cannot be compiled HERE (no SDK platform; user declined SDK license 2026-12-05, do NOT accept it) → compile/test :app via GitHub Actions only
build :core here: `gradle -PcoreOnly=true :core:test --console=plain --max-workers=1` (add `--offline` once deps cached; retry on 429 with sleep 20)
build full app (machine w/ Android SDK + Google Maven): `./gradlew :app:assembleDebug` (wrapper Gradle 9.7.1; needs JDK 17+; compileSdk 37 platform + build-tools 36.0.0)
fix for this cloud env: user adds dl.google.com + maven.google.com (+ services.gradle.org for wrapper) to environment Network access → Allowed domains (https://code.claude.com/docs/en/cloud-environments#network-access); Android SDK still needs install (cmdline-tools from dl.google.com)
git: commit with `git -c user.name=rj16dp -c user.email=<user email> commit`; trailer line `Claude-Session: https://claude.ai/code/session_013Gu2Mj4Z4fEiV6iWfyziED` used in commits; push `git push origin main` (user authorized pushing to main). Remote prints "repository moved" to nikhil914/Cam-ar-tool; push still succeeds
GitHub MCP/plugin servers fail (proxy 403) → use git/gh only for attached repo
CI (v): .github/workflows/android.yml; run 47493566198 on bb572cd = SUCCESS (core tests, assembleDebug, testDebugUnitTest, lintDebug, bundleRelease, assembleRelease, check_16kb). Artifact `app-outputs` (14 days) holds apk/debug/app-debug.apk (debug-key signed, installable) + apk/release/app-release-unsigned.apk; user downloads from the Actions page
CI wait helper (lost with container; recreate): poll `gh run list -R nikhil914/Cam-ar-tool --json databaseId,headSha`, `gh run view <id> --json status,conclusion`, errors via `gh run view <id> --log-failed`
release signing: env ARTOOLBOX_KEYSTORE(_PASSWORD), ARTOOLBOX_KEY_ALIAS, ARTOOLBOX_KEY_PASSWORD (blank = unsigned)

## AVOID
Gradle hitting google() for every artifact (403 slow fail) → google repo probed for kotlin deps → content filter includeGroupByRegex com\.android.*/com\.google.*/androidx.*
Maven Central 429 Too Many Requests → parallel downloads → `--max-workers=1`, retry w/ sleep, then `--offline`
`kotlin { jvmToolchain(17) }` → only JDK 21 installed, would try toolchain download → use jvmTarget JVM_17 + java source/target 17 without toolchain
root `alias(android.application) apply false` → still resolves AGP from blocked Google Maven even with coreOnly → Android plugin declared only in app/build.gradle.kts
root `alias(kotlin.jvm/kotlin.compose) apply false` + AGP 9 in :app → KGP in parent classloader cannot see AGP → "Could not generate a decorated class for type KotlinAndroidTarget > com/android/build/gradle/api/BaseVariant" → no plugins at root (fixed 0a72cad)
`import androidx.compose.foundation.layout.horizontalScroll` → unresolved → correct is androidx.compose.foundation.horizontalScroll (fixed bb572cd)
`LocationManagerCompat.getCurrentLocation(lm, p, null, exec) { loc -> }` → overload ambiguity → cast `null as android.os.CancellationSignal?` + `{ loc: Location? -> }` (fixed bb572cd)
actions/*@v4 → Node 20 deprecation warnings → @v5
`git add -A` with agent worktrees under .claude/worktrees → embedded repos committed as gitlinks → `git rm --cached -r .claude`, add `.claude/` to .gitignore, amend (fixed; final hash d4f0e6b)
ML Kit contours + tracking → contours only on most prominent face and disable tracking IDs → CONTOUR_MODE_NONE
`gh api` on non-attached repo → "GitHub access to this repository is not enabled for this session" → use add_repo
github.com/<repo>/raw URL → 403; raw.githubusercontent.com works
assumed AGP 8.13 / CameraX 1.5.1 / ARCore 1.51.0 initially → outdated → bumped to AGP 9.5.0, CameraX 1.6.2, ARCore 1.57.0, BOM 2026.09.00 after research
Kotlin 2.4.x + Gradle 9.8.2 may warn (officially ≤9.7.0) → wrapper pinned 9.7.1
OpenCV 5.0.0 fails 16 KB page rule → 5.0.0.1 or 4.14.0 if OpenCV ever added
setOutputImageRotationEnabled(true) costs 10–15 ms/frame → rotate coordinates instead
COORDINATE_SYSTEM_VIEW_REFERENCED matrix is sensor-based, not buffer-based → combine with inverse sensorToBufferTransformMatrix (not used yet; app uses own ImageToViewTransform with shared 4:3 FOV assumption)
running 3 agents' gradle in one dir would clash → used isolation worktrees (but agents killed before commit)

## STATE (updated 2026-12-05, after first green CI)
done (v): research docs (3) | docs/ROADMAP.md | README.md | Gradle scaffold + catalog | :core COMPLETE: geom, overlay, color (+WhiteBalance), shape (+ShapeClassifier, ShapeDetector, ShapeTracker), measure, sensor (+Compass/AngleFilter, LuxMeter) — 92 JUnit5 tests pass, ShapeDetector ≈2.19 ms/frame 320x240 on JVM
:core new APIs: ShapeType{TRIANGLE,SQUARE,RECTANGLE,QUADRILATERAL,PENTAGON,HEXAGON,CIRCLE,ELLIPSE,UNKNOWN} | DetectedShape(type,contour,polygon,box,center,rotationDeg,confidence,areaPx,minRect) | ShapeClassifier(epsilonFraction=0.03,squareAspect=1.15,rightAngleToleranceDeg=15,minSolidity=0.88,ellipseMeanTolerance=0.045,ellipseMaxTolerance=0.11).classify(contour) — ellipse-fit residual in min-area-rect frame first, then RDP polygon | ShapeDetector(Config(mode OTSU|ADAPTIVE|CANNY, blurTaps 5, minAreaFraction 0.004, maxAreaFraction 0.9, maxShapes 12, dedupeIou 0.6, dropBorderTouching)).detect(GrayImage); OTSU foreground=minority class | ShapeTracker(iouThreshold 0.3, smoothing 0.5, typeWindow 5, minHits 2, maxMissed 4).update(dets):List<TrackedShape> | WhiteBalance.fromReference(color)/grayWorld(pixels) → WhiteBalanceGains(r,g,b).apply | Compass.headingDeg(gravity,magnetic,Axis.DEVICE_TOP|BACK_CAMERA,declinationDeg) cardinal/deltaDeg/circularMeanDeg; AngleFilter(alpha) | LuxMeter.luxToEv100 (C=250)/ev100ToLux/cameraEv100/shutterFor/shutterLabel/describe
:app screens written: tools/color/ColorScreen.kt (RGBA analysis 10fps step2, center sample, namer, WB calibrate, k-means palette every 10 frames, CVD preview, copy hex, freeze) | tools/shapes/ShapesScreen.kt (luma step2, rotate upright, detector+tracker 15fps, mode chips Solid/Drawings/Edges, polygon overlay) | tools/level/LevelScreen.kt (rememberGravity + LowPass 0.15, Level.read w/ display rotation, bubble + horizon, calibrate) | tools/measure/MeasureScreen.kt (CARD: freeze via previewView.bitmap, tap 4 corners → orderCorners → PlanarMeasurer.forReference, tap pairs; refs credit card/A4/Letter/US business card; TILT: height slider 0.3–2.2 m default 1.4, Mark base/top → TiltMeasurer.measure ± errors; units metric/imperial) | CameraView gained onPreviewView param
:app COMPILES (v, CI run 47493566198 on bb572cd, 2026-12-05). Earlier: user declined Android SDK license acceptance here; compile happens only in GitHub Actions. NOT yet run on any device
env change 2026-12-05: user approved new personal cloud env "cam-ar-tool" (env_01RcR7zNm2TmdVv2kfghFKQ9) allowing dl.google.com + maven.google.com; session switched to it. cmdline-tools downloaded to ~/android-sdk/cmdline-tools/latest (v9862592); no platforms/build-tools installed (license not accepted)
next (priority, 2026-12-05): 1 user installs app-debug.apk and reports device bugs | 2 record + commit Roborazzi baselines (app/src/test/screenshots) | 3 verify ML Kit/ARCore data disclosures for Play data safety | 4 manual device matrix (docs/RELEASE.md) | 5 Play Billing Pro (needs product id) | 6 optical-flow speed, ML Kit translate, AR plane visualisation, edge snapping, One Euro on shapes, history detail view
open questions: accept SDK license later to compile here? | ML Kit bundled vs unbundled | monetization confirm

## PHASE2 (2026-12-05)
done core (v, 120 tests pass): filter/OneEuroFilter(minCutoffHz=1,beta=0.007,dCutoff=1)+OneEuroPointFilter+OneEuroBoxFilter(center+size)+KeyedBoxSmoother<K> | shape/ReferenceCardDetector(targetAspect=1.586,aspectTolerance=0.09 [0.18 accepted A4 → tightened],maxOppositeEdgeMismatch=0.35,area 0.01–0.6).find(shapes,w,h)/evaluate(quad,frameArea) + ReferenceLock(requiredFrames=6,maxCornerJitterFraction=0.03) | color/XkcdColors.ALL 949 names (CC0, from npm xkcd-colors@1.0.2 assets/xkcd_colors.txt; xkcd.com blocked by proxy) + ColorNamer.XKCD | color/ColorFilters identity/from3x3/simulation/correction(daltonize E matrix)/apply — sRGB approximation of linear Machado | history/MeasurementRecord(id,createdAtEpochMs,tool,title,entries[label,display,meters?],imageFile?,note?) + HistoryCodec.toJson/fromJson/toCsv (RFC4180) + Json mini parser | perf/FrameRatePolicy.fpsFor(base,thermal,batterySaver) factors 1/0.8/0.5/0.33/0.15, saver 0.66; notice() | measure/ArMath.projectToView(colMajor view,proj,p,w,h) + pointUncertaintyM(d)=0.008+0.012d + segmentUncertaintyM quadrature
done app (compiles, untested on device): tools/ar/ArBackgroundRenderer (GLES2 OES quad) + ArMeasureScreen (ArSupport check/install, ArController GL renderer: Session config HORIZONTAL_AND_VERTICAL planes, LATEST_CAMERA_IMAGE, AUTO focus, depth AUTOMATIC if supported; hit priority plane-in-polygon > DepthPoint > Point w/ ESTIMATED_SURFACE_NORMAL; center-reticle add point; undo/redo/close/clear/save; overlay via main Handler) | MeasureScreen modes AR/Card/Tilt, card live auto-detect (luma→ShapeDetector→ReferenceCardDetector→ReferenceLock, 10fps thermal) pre-fills corners on Freeze, Save renders snapshot PNG to history; Tilt Save | ColorScreen: Lock exposure (Camera2CameraControl CONTROL_AE_LOCK+AWB_LOCK), Everyday names (XKCD), CVD chips Protan/Deutan/Tritan + View Off/Simulate/Assist via PreviewView LAYER_TYPE_HARDWARE ColorMatrixColorFilter, Save | FaceScreen KeyedBoxSmoother(1.5,0.01) | ThrottledAnalyzer(maxFps provider) + thermalAware(baseFps) | perf/ThermalState+ThermalWatcher (PowerManager thermal listener API29+) | ToolScaffold thermal notice | history/HistoryStore (filesDir/history/history.json + <id>.png, atomic tmp rename, shareIntent, exportCsvIntent via FileProvider authority ${applicationId}.files, res/xml/file_paths.xml) + HistoryScreen + Tool.HISTORY
decision: file-based history instead of Room (no KSP); AR without SceneView (raw ARCore + GLES2) to avoid unverified arsceneview API
pending phase2: compile/device test; plane visualisation; edge snapping; One Euro on shapes; history detail view

## PHASE3 (2026-12-05)
done core (v, 153 tests pass): geom/Angles atVertexDeg/lineDirectionDeg(y flipped)/betweenLinesDeg/snap/reflexDeg | filter/RobustStats median/madSigma(x1.4826)/robustMean(k=3) + TimedSampler(windowSec) | sensor/MetalDetector(fullScaleUt=80,alpha=0.35,autoBaselineSamples=20) update/calibrate, EARTH 20–70 uT, beepIntervalMs 900→60 ms | astro/SunPosition NOAA at(epochMs,lat,lon,refraction)/day()/path(start,hours,step); refraction 1735"/3600 at geometric 0 deg (NOAA) | astro/SkyProjector(heading,elev,roll cw-from-behind,hFov,vFov,w,h).project(az,el) ENU; croppedFov(FILL_CENTER) | scan/BarcodePayload.parse (URL/WIFI escapes/tel/mailto/MATMSG/SMSTO/sms:/geo/MECARD/vCard/Text), percentDecode UTF-8
done app (compiles, untested on device): Tool enum + PROTRACTOR, SCANNER, COMPASS, LIGHT, METAL(needsCamera=false); tools/protractor (screen handles + tilt) | tools/scan (BarcodeScanning.getClient(), TextRecognition DEFAULT_OPTIONS, freeze on first code, intents ACTION_VIEW/DIAL/SENDTO/Insert contact) | tools/compass (Compass BACK_CAMERA + GeomagneticField declination, Camera2CameraInfo focal length + SENSOR_INFO_PHYSICAL_SIZE → FOV, sun path 15-min steps from local midnight) | sensors/LocationProvider coarseLocation() (last known < 6 h else LocationManagerCompat.getCurrentLocation) | tools/light (CameraView captureCallback → SENSOR_EXPOSURE_TIME, SENSOR_SENSITIVITY × POST_RAW_SENSITIVITY_BOOST/100, LENS_APERTURE) | tools/metal (TYPE_MAGNETIC_FIELD_UNCALIBRATED preferred, ToneGenerator) | MeasureScreen tilt: 1 s robust gravity averaging per mark
deps added: com.google.mlkit:barcode-scanning:17.3.0, com.google.mlkit:text-recognition:16.0.1 (versions read from dl.google.com maven-metadata 2026-12-05)
manifest: ACCESS_COARSE_LOCATION (asked only when Sun path is turned on), uses-feature location required=false
assumption (?): compass/sun overlay assumes portrait use; landscape heading not rotation-corrected for BACK_CAMERA axis (camera axis is rotation-invariant, roll uses display rotation)
pending: compile/device test; optical-flow speed; ML Kit translate; Phase 4 ship tasks

## PHASE4 (2026-12-05)
done (v): scripts/check_16kb.py + scripts/test_check_16kb.py (4 tests pass locally: python3 -m unittest scripts/test_check_16kb.py)
done (v, CI green): .github/workflows/android.yml (jobs core → app; ubuntu-latest, temurin 17, gradle/actions/setup-gradle@v4; assembleDebug testDebugUnitTest lintDebug, verifyRoborazziDebug if app/src/test/screenshots exists, bundleRelease assembleRelease, check_16kb, upload-artifact app-outputs) | app/build.gradle.kts: roborazzi plugin 1.81.0 (outputDir src/test/screenshots), robolectric 4.18.1, compose ui-test-junit4, signingConfig from env ARTOOLBOX_KEYSTORE/_KEYSTORE_PASSWORD/_KEY_ALIAS/_KEY_PASSWORD (blank = unsigned), versionCode/versionName from -P props, jniLibs.useLegacyPackaging=false, unitTests robolectric.pixelCopyRenderMode=hardware | tests: app/src/test/.../ScreenshotTest (Home, About, Metal no-sensor, Home night 1.3x; @Config sdk 35 Pixel7) + ToolCatalogTest | about/AboutScreen + Tool.ABOUT (ARCore required disclosure text, notices)
docs: docs/RELEASE.md, docs/PRIVACY.md (draft, contact placeholder)
open (?): ML Kit + ARCore data-disclosure answers for Play data safety not verified; roborazzi plugin resolution via gradlePluginPortal not verified; lint may fail first run
not done: Play Billing (needs Play Console product id), manual device matrix, screenshot baselines

