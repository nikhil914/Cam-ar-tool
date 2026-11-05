package com.realworldmagic.artoolbox.camera

import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy

/**
 * Drops frames so the wrapped block runs at most [maxFps] times per second. The block owns
 * the ImageProxy and must close it; dropped frames are closed here.
 */
class ThrottledAnalyzer(
    private val maxFps: Int,
    private val block: (ImageProxy) -> Unit,
) : ImageAnalysis.Analyzer {
    private val minIntervalMs = if (maxFps <= 0) 0L else 1000L / maxFps
    private var last = 0L

    override fun analyze(image: ImageProxy) {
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
}
