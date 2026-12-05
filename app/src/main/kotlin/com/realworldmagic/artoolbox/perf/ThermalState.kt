package com.realworldmagic.artoolbox.perf

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Process-wide thermal and power-save state, read by analyzers on their own threads.
 * The Compose-observable [statusState] drives the "phone is hot" notice.
 */
object ThermalState {
    @Volatile var status: Int = 0
        private set

    @Volatile var powerSave: Boolean = false
        private set

    var statusState by mutableIntStateOf(0)
        private set

    internal fun update(newStatus: Int, newPowerSave: Boolean) {
        status = newStatus
        powerSave = newPowerSave
        statusState = newStatus
    }
}

/** Registers thermal listeners while the UI is shown. Call once near the root. */
@Composable
fun ThermalWatcher() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        fun refresh(status: Int) = ThermalState.update(status, pm.isPowerSaveMode)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val listener = PowerManager.OnThermalStatusChangedListener { refresh(it) }
            refresh(pm.currentThermalStatus)
            pm.addThermalStatusListener(ContextCompat.getMainExecutor(context), listener)
            onDispose { pm.removeThermalStatusListener(listener) }
        } else {
            refresh(0)
            onDispose { }
        }
    }
}
