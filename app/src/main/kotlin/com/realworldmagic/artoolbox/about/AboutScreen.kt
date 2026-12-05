package com.realworldmagic.artoolbox.about

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private data class Notice(val name: String, val detail: String, val url: String? = null)

private val NOTICES = listOf(
    Notice(
        "Google Play Services for AR (ARCore)",
        "Used by the AR measure mode on supported phones.",
        "https://developers.google.com/ar/develop/privacy-requirements",
    ),
    Notice("Google ML Kit", "Face detection, barcode scanning and text recognition, run on the phone.", "https://developers.google.com/ml-kit/terms"),
    Notice("AndroidX, Jetpack Compose, CameraX", "Apache License 2.0.", "https://www.apache.org/licenses/LICENSE-2.0"),
    Notice("XKCD color survey names", "949 color names by Randall Munroe, released under CC0.", "https://xkcd.com/color/rgb/"),
    Notice("NOAA solar calculator", "Sun position equations (public domain).", "https://gml.noaa.gov/grad/solcalc/"),
    Notice("Machado et al. 2009", "Color vision deficiency simulation matrices (IEEE TVCG 15(6)).", null),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Real-World Magic AR Toolbox $version", style = MaterialTheme.typography.titleLarge)
            Text("Privacy", style = MaterialTheme.typography.titleMedium)
            Text(
                "Camera frames are analysed on this phone and never leave it. Saved measurements stay in the app's " +
                    "private storage until you share or delete them. Location is used only for the sun path and " +
                    "true north, only after you turn the sun path on, and is not stored.",
            )
            // Required disclosure for apps using ARCore.
            Text(
                "This application runs on Google Play Services for AR (ARCore), which is provided by Google and " +
                    "governed by the Google Privacy Policy.",
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = { open(context, "https://policies.google.com/privacy") }) { Text("Google Privacy Policy") }
            HorizontalDivider()
            Text("Accuracy", style = MaterialTheme.typography.titleMedium)
            Text(
                "Measurements are estimates. AR lengths are typically within about 1 cm + 1–2 % of distance; card and " +
                    "tilt methods depend on how squarely the phone is held. Do not use for safety-critical work.",
            )
            HorizontalDivider()
            Text("Open-source and third-party notices", style = MaterialTheme.typography.titleMedium)
            NOTICES.forEach { n ->
                Column {
                    Text(n.name, style = MaterialTheme.typography.titleSmall)
                    Text(n.detail, style = MaterialTheme.typography.bodySmall)
                    n.url?.let { url -> TextButton(onClick = { open(context, url) }) { Text("Details") } }
                }
            }
        }
    }
}

private fun open(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
