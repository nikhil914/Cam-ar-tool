package com.realworldmagic.artoolbox.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.realworldmagic.artoolbox.camera.CameraPermissionGate
import com.realworldmagic.artoolbox.about.AboutScreen
import com.realworldmagic.artoolbox.history.HistoryScreen
import com.realworldmagic.artoolbox.tools.color.ColorScreen
import com.realworldmagic.artoolbox.tools.compass.CompassScreen
import com.realworldmagic.artoolbox.tools.light.LightMeterScreen
import com.realworldmagic.artoolbox.tools.metal.MetalDetectorScreen
import com.realworldmagic.artoolbox.tools.protractor.ProtractorScreen
import com.realworldmagic.artoolbox.tools.scan.ScannerScreen
import com.realworldmagic.artoolbox.tools.face.FaceScreen
import com.realworldmagic.artoolbox.tools.level.LevelScreen
import com.realworldmagic.artoolbox.tools.measure.MeasureScreen
import com.realworldmagic.artoolbox.tools.shapes.ShapesScreen
import com.realworldmagic.artoolbox.ui.home.HomeScreen

/**
 * Single-activity app with a flat tool list, so a saveable "current tool" is all the
 * navigation state we need. Swap for Navigation 3 if deep links or nested flows appear.
 */
@Composable
fun ToolboxApp() {
    var current by rememberSaveable { mutableStateOf<Tool?>(null) }

    BackHandler(enabled = current != null) { current = null }

    AnimatedContent(targetState = current, label = "tool") { tool ->
        val back = { current = null }
        when (tool) {
            null -> HomeScreen(onOpen = { current = it })
            else -> if (tool.needsCamera) {
                CameraPermissionGate(onBack = back) { ToolContent(tool, back) }
            } else {
                ToolContent(tool, back)
            }
        }
    }
}

@Composable
private fun ToolContent(tool: Tool, onBack: () -> Unit) {
    when (tool) {
        Tool.MEASURE -> MeasureScreen(onBack)
        Tool.COLOR -> ColorScreen(onBack)
        Tool.SHAPES -> ShapesScreen(onBack)
        Tool.FACE -> FaceScreen(onBack)
        Tool.LEVEL -> LevelScreen(onBack)
        Tool.PROTRACTOR -> ProtractorScreen(onBack)
        Tool.SCANNER -> ScannerScreen(onBack)
        Tool.COMPASS -> CompassScreen(onBack)
        Tool.LIGHT -> LightMeterScreen(onBack)
        Tool.METAL -> MetalDetectorScreen(onBack)
        Tool.HISTORY -> HistoryScreen(onBack)
        Tool.ABOUT -> AboutScreen(onBack)
    }
}
