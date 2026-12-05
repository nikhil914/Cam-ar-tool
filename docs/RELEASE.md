# Release checklist (Phase 4)

Status: tooling written 2026-12-05. **`:app` has not been compiled yet**: the first CI run is the first build.
Expect compile fixes there before any of the steps below.

## 1. Build pipeline

`.github/workflows/android.yml` runs on every push to `main` and on pull requests:

| Job | What it does |
|---|---|
| `core` | `:core:test` (pure JVM) and the 16 KB checker's self-test |
| `app` | `assembleDebug`, `testDebugUnitTest` (Robolectric + Roborazzi), `lintDebug`, `bundleRelease`, `assembleRelease`, then `scripts/check_16kb.py` on the debug APK and release AAB. Outputs are uploaded as the `app-outputs` artifact. |

GitHub's hosted Ubuntu runner already includes the Android SDK, so the build needs no SDK set-up step.

### Release signing
Signing values are read only from environment variables:

| Variable | Meaning |
|---|---|
| `ARTOOLBOX_KEYSTORE` | path to the upload keystore (.jks) |
| `ARTOOLBOX_KEYSTORE_PASSWORD` | keystore password |
| `ARTOOLBOX_KEY_ALIAS` | key alias |
| `ARTOOLBOX_KEY_PASSWORD` | key password |

Without them the release outputs are unsigned. To sign in CI, add the passwords as repository secrets
and decode the keystore into a file in a step before the build (for example from a base64 secret),
then set `ARTOOLBOX_KEYSTORE` to that path. Never commit the keystore. Use Play App Signing, so the
upload key can be reset if it leaks.

Version: `-PversionCode=<n> -PversionName=<x.y.z>`. CI uses the workflow run number as `versionCode`.

## 2. Screenshot tests

`app/src/test/.../ScreenshotTest.kt` covers the camera-free screens: Home (light, and dark at 1.3x font),
About, and Metal detector (no-sensor state). CameraX and ARCore do not run under Robolectric.

```
./gradlew :app:recordRoborazziDebug    # write baselines to app/src/test/screenshots
./gradlew :app:verifyRoborazziDebug    # compare against them
```

Commit the baselines once they look right. CI verifies them whenever that folder exists.

## 3. 16 KB page size

`python3 scripts/check_16kb.py <apk|aab>` checks every 64-bit `.so`: each `PT_LOAD` alignment must be at
least 16384. In an APK, stored libraries must also start at 16 KB offsets. `jniLibs.useLegacyPackaging = false`
keeps libraries stored and aligned. If an ML Kit or ARCore library fails, update that dependency. These
libraries can't be rebuilt here.

## 4. Device test matrix (manual)

| Device class | Why |
|---|---|
| Recent Pixel (ARCore + Depth) | AR mode with depth hits, 16 KB page kernel if available |
| Mid-range Samsung (ARCore, no Depth) | plane-only hits, One UI camera quirks |
| Phone **without** ARCore support | AR chip must fall back to Card/Tilt cleanly |
| Phone without TYPE_GRAVITY or magnetometer | Level/Compass/Metal fallbacks and messages |
| Android 8.0 (minSdk 26) emulator | permission flow, no thermal API (< 29) |
| Small screen at 1.3x font | bottom bars wrap without clipping |

Per device, check:
- each tool opens and closes without a crash;
- denying and granting the camera permission;
- denying location and then turning on Sun path;
- rotation;
- Save → History → Share and CSV export.

## 5. Play Console

- **Target API**: targetSdk 36 (meets the current Play requirement as of 2026-12).
- **Permissions**:
  - `CAMERA` is the core feature.
  - `ACCESS_COARSE_LOCATION` is optional. It is asked only for the sun path and true north, and is not stored.
- **Data safety**: see `docs/PRIVACY.md`. The app itself collects and shares nothing. Before answering
  the form, read the current data disclosures of the bundled SDKs, because Play counts their collection
  as yours:
  - ML Kit: https://developers.google.com/ml-kit/android-data-disclosure
  - ARCore: https://developers.google.com/ar/develop/privacy-requirements
  Do not answer "no data collected" until both have been checked. (?) not verified in this session.
- **ARCore disclosure**: shown on the About screen (required text). Mention it in the privacy policy too.
- **Content rating**: utility, no user-generated content shared, no ads.
- **Store listing**: say that measurements are estimates, and list which tools need ARCore.

## 6. Monetization (decision pending, not implemented)

The plan from the roadmap: the core tools stay free, plus a one-time "Pro" purchase. Pro would cover AR
multi-point and area, history export and the extra instruments. There would be no subscriptions and no ads.

Play Billing is **not** in the code yet. It needs a Play Console app and an in-app product ID first.
After that, add `com.android.billingclient:billing-ktx` and gate the Pro features behind one `Entitlements` flow.
