package com.realworldmagic.artoolbox.tools.metal

import android.hardware.Sensor
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.realworldmagic.artoolbox.sensors.hasSensor
import com.realworldmagic.artoolbox.sensors.rememberSensor
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.measure.Vec3
import com.realworldmagic.core.sensor.MetalDetector
import kotlinx.coroutines.delay

/**
 * Magnetometer "metal detector". Uses the uncalibrated field when available, because the calibrated
 * one slowly learns a nearby magnet as a hard-iron offset and the reading fades away.
 */
@Composable
fun MetalDetectorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val type = remember {
        when {
            context.hasSensor(Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED) -> Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED
            context.hasSensor(Sensor.TYPE_MAGNETIC_FIELD) -> Sensor.TYPE_MAGNETIC_FIELD
            else -> null
        }
    }
    val sample by rememberSensor(type ?: Sensor.TYPE_MAGNETIC_FIELD)
    val detector = remember { MetalDetector() }
    // Uncalibrated readings include the phone's own hard-iron offset (often 100+ µT). Subtract the offset the
    // system reported at the start and keep it fixed, so the magnitude is real but a nearby magnet is not learned away.
    val hardIron = remember { arrayOfNulls<Vec3>(1) }
    val trace = remember { ArrayDeque<Float>() }
    var sound by remember { mutableStateOf(true) }

    val reading = remember(sample) {
        sample?.let { s ->
            val raw = Vec3(s.values[0].toDouble(), s.values[1].toDouble(), s.values[2].toDouble())
            val field = if (s.values.size >= 6) {
                val bias = hardIron[0] ?: Vec3(s.values[3].toDouble(), s.values[4].toDouble(), s.values[5].toDouble()).also { hardIron[0] = it }
                raw - bias
            } else {
                raw
            }
            detector.update(field).also { r ->
                trace.addLast(r.level.toFloat())
                while (trace.size > 240) trace.removeFirst()
            }
        }
    }

    // Geiger-style beeps: faster when stronger.
    val level by rememberUpdatedState(reading?.level ?: 0.0)
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull() }
    DisposableEffect(tone) { onDispose { tone?.release() } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(sound, tone, lifecycle) {
        if (!sound || tone == null) return@LaunchedEffect
        // Only beep while the screen is in front; the sensor stops in the background and the last level would repeat forever.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val interval = MetalDetector.beepIntervalMs(level)
                if (interval == null) {
                    delay(100)
                } else {
                    tone.startTone(ToneGenerator.TONE_PROP_BEEP, 40)
                    delay(interval)
                }
            }
        }
    }

    ToolScaffold(
        title = "Metal detector",
        onBack = onBack,
        status = when {
            type == null -> "This phone has no magnetometer"
            reading?.baselineUt == null -> "Hold still away from metal…"
            else -> "Sweep the top of the phone slowly over the wall or object"
        },
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                reading?.let { r ->
                    Text("%.0f µT".format(r.magnitudeUt), color = Color.White, style = MaterialTheme.typography.displaySmall)
                    Text(
                        r.deltaUt?.let { "Change %+.0f µT from baseline %.0f µT".format(r.magnitudeUt - r.baselineUt!!, r.baselineUt) } ?: "Setting baseline…",
                        color = Color.White,
                    )
                    if (!r.earthFieldPlausible) Text("Strong field nearby (Earth's field is 25–65 µT)", color = OverlayColors.Warn)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = reading != null, onClick = { detector.calibrate() }) { Text("Set zero here", color = Color.White) }
                    FilterChip(selected = sound, onClick = { sound = !sound }, label = { Text("Sound") })
                }
                Text(
                    "Finds iron, steel, magnets and live wiring; not gold, silver or aluminium.",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
    ) {
        Column(Modifier.fillMaxSize().padding(top = 96.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(260.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val lv = (reading?.level ?: 0.0).toFloat()
                    val d = minOf(size.width, size.height * 2f) * 0.9f
                    val topLeft = Offset((size.width - d) / 2, size.height - d / 2)
                    drawArc(Color.White.copy(alpha = 0.2f), 180f, 180f, false, topLeft, Size(d, d), style = Stroke(36f, cap = StrokeCap.Round))
                    drawArc(
                        lerp(OverlayColors.Accent, OverlayColors.Danger, lv), 180f, 180f * lv, false, topLeft, Size(d, d),
                        style = Stroke(36f, cap = StrokeCap.Round),
                    )
                }
            }
            Canvas(Modifier.fillMaxWidth().height(120.dp)) {
                if (trace.size < 2) return@Canvas
                val path = Path()
                val dx = size.width / 239f
                trace.forEachIndexed { i, v ->
                    val x = i * dx
                    val y = size.height * (1 - v)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, OverlayColors.Accent, style = Stroke(3f))
            }
        }
    }
}
