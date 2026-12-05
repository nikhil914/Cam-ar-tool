package com.realworldmagic.artoolbox

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.realworldmagic.artoolbox.about.AboutScreen
import com.realworldmagic.artoolbox.tools.metal.MetalDetectorScreen
import com.realworldmagic.artoolbox.ui.home.HomeScreen
import com.realworldmagic.artoolbox.ui.theme.ToolboxTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot tests for screens that do not need a camera. Record with
 * `./gradlew :app:recordRoborazziDebug`, check with `./gradlew :app:verifyRoborazziDebug`.
 * Images are written to app/build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun home() {
        compose.setContent { ToolboxTheme { HomeScreen(onOpen = {}) } }
        compose.onRoot().captureRoboImage()
    }

    @Test fun about() {
        compose.setContent { ToolboxTheme { AboutScreen(onBack = {}) } }
        compose.onRoot().captureRoboImage()
    }

    /** Robolectric has no magnetometer, so this pins the "no sensor" state. */
    @Test fun metalDetectorWithoutSensor() {
        compose.setContent { ToolboxTheme { MetalDetectorScreen(onBack = {}) } }
        compose.onRoot().captureRoboImage()
    }

    @Test fun homeDarkLargeFont() {
        // Exercises the grid at 1.3x font scale for overflow.
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        org.robolectric.RuntimeEnvironment.setQualifiers("+night")
        compose.setContent { ToolboxTheme { HomeScreen(onOpen = {}) } }
        compose.onRoot().captureRoboImage()
    }
}
