package com.realworldmagic.artoolbox

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.realworldmagic.artoolbox.perf.ThermalWatcher
import com.realworldmagic.artoolbox.ui.ToolboxApp
import com.realworldmagic.artoolbox.ui.theme.ToolboxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ToolboxTheme {
                ThermalWatcher()
                ToolboxApp()
            }
        }
    }
}
