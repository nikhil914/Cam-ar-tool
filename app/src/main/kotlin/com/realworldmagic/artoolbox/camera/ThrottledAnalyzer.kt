package com.realworldmagic.artoolbox.camera

import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.realworldmagic.artoolbox.perf.ThermalState
import com.realworldmagic.core.perf.FrameRatePolicy

/**
 * Drops frames so the wrapped block runs at most [maxFps] times per second. The block owns
 * the ImageProxy and must close it; dropped frames are closed here.
 *
 * [maxFps] is read on every frame, so it can follow the device's thermal state (see [thermalAware]).
 */
class ThrottledAnalyzer(
    private val maxFps: () -> Int,
    private val block: (ImageProxy) -> Unit,
) : ImageAnalysis.Analyzer {
    constructor(maxFps: Int, block: (ImageProxy) -> Unit) : this({ maxFps }, block)

    private var last = 0L

    override fun analyze(image: ImageProxy) {
        val fps = maxFps()
        val minIntervalMs = if (fps <= 0) 0L else 1000L / fps
        val now = SystemClock.elapsedRealtime()
        if (now - last < minIntervalMs) {
            image.close()
            return
        }
        last = now
        try {
            block(image)
        } catch (t: Throwable) {
            image.close()
            throw t
        }
    }

    companion object {
        /** Analyzer whose rate drops when the phone heats up or battery saver is on. */
        fun thermalAware(baseFps: Int, block: (ImageProxy) -> Unit) = ThrottledAnalyzer(
            { FrameRatePolicy.fpsFor(baseFps, ThermalState.status, ThermalState.powerSave) },
            block,
        )
    }
}
