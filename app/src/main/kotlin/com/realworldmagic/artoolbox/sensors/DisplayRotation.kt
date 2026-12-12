package com.realworldmagic.artoolbox.sensors

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView

/**
 * Current display rotation (a Surface.ROTATION_* value) that updates when the phone turns.
 *
 * The activity handles orientation changes itself, so nothing is recreated on rotation, and a flip
 * between the two landscape sides does not even change the configuration. A display listener catches both.
 */
@Composable
fun rememberSurfaceRotation(): Int {
    val view = LocalView.current
    var rotation by remember { mutableIntStateOf(view.display?.rotation ?: Surface.ROTATION_0) }
    DisposableEffect(view) {
        val manager = view.context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayChanged(displayId: Int) {
                val display = view.display ?: return
                if (display.displayId == displayId) rotation = display.rotation
            }

            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
        }
        manager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        view.display?.let { rotation = it.rotation }
        onDispose { manager?.unregisterDisplayListener(listener) }
    }
    return rotation
}
