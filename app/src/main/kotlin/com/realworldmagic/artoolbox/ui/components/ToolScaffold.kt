package com.realworldmagic.artoolbox.ui.components

import androidx.camera.core.CameraSelector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.realworldmagic.artoolbox.perf.ThermalState
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.perf.FrameRatePolicy

/**
 * Full-bleed camera layout shared by every tool: content fills the screen, a translucent top
 * bar holds back + actions, and an optional bottom panel holds readouts and controls.
 * The status line is a polite live region so TalkBack announces readings as they change.
 */
@Composable
fun ToolScaffold(
    title: String,
    onBack: () -> Unit,
    status: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        content()
        Row(
            Modifier.fillMaxWidth().background(OverlayColors.Scrim).statusBarsPadding().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium)
                FrameRatePolicy.notice(ThermalState.statusState)?.let {
                    Text(it, color = OverlayColors.Warn, style = MaterialTheme.typography.labelSmall)
                }
                if (status != null) {
                    Text(
                        status, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            actions()
        }
        if (bottom != null) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(OverlayColors.Scrim)
                    .navigationBarsPadding().padding(16.dp),
                content = bottom,
            )
        }
    }
}

@Composable
fun LensToggle(lensFacing: Int, onChange: (Int) -> Unit) {
    IconButton(onClick = {
        onChange(if (lensFacing == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK)
    }) {
        Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
    }
}
