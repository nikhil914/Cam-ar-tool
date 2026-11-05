package com.realworldmagic.artoolbox.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Overlay colors used on top of the camera feed; chosen to stay readable on any scene. */
object OverlayColors {
    val Accent = Color(0xFF7CF2D4)
    val Warn = Color(0xFFFFD166)
    val Danger = Color(0xFFFF6B6B)
    val Face = Color(0xFF9B8CFF)
    val Scrim = Color(0x99000000)
    val Label = Color.White
}

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF7CF2D4),
    secondary = Color(0xFFFFD166),
    tertiary = Color(0xFF9B8CFF),
    background = Color(0xFF0E1022),
    surface = Color(0xFF161A33),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF006B5A),
    secondary = Color(0xFF8A5A00),
    tertiary = Color(0xFF5B4CC4),
)

@Composable
fun ToolboxTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
