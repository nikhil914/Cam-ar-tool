package com.realworldmagic.artoolbox.tools.scan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.realworldmagic.artoolbox.camera.CameraView
import com.realworldmagic.artoolbox.camera.ThrottledAnalyzer
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.geom.Box as CoreBox
import com.realworldmagic.core.overlay.ImageToViewTransform
import com.realworldmagic.core.scan.BarcodePayload

private enum class ScanMode(val label: String) { CODES("Codes"), TEXT("Text") }

data class ScanHit(val box: CoreBox?, val text: String)

data class ScanFrame(val imageWidth: Int, val imageHeight: Int, val hits: List<ScanHit>, val fullText: String)

@OptIn(ExperimentalGetImage::class)
@Composable
fun ScannerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(ScanMode.CODES) }
    var frame by remember { mutableStateOf<ScanFrame?>(null) }
    var frozen by remember { mutableStateOf<ScanFrame?>(null) }

    val barcodes = remember { BarcodeScanning.getClient() }
    val textRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    DisposableEffect(Unit) { onDispose { barcodes.close(); textRecognizer.close() } }

    val analyzer = remember(mode) {
        ThrottledAnalyzer.thermalAware(baseFps = if (mode == ScanMode.CODES) 10 else 4) { proxy ->
            val media = proxy.image
            if (media == null || frozen != null) {
                proxy.close(); return@thermalAware
            }
            val rotation = proxy.imageInfo.rotationDegrees
            val (w, h) = ImageToViewTransform.uprightSize(proxy.width, proxy.height, rotation)
            val input = InputImage.fromMediaImage(media, rotation)
            fun android.graphics.Rect.core() = CoreBox(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble())
            when (mode) {
                ScanMode.CODES -> barcodes.process(input)
                    .addOnSuccessListener { list ->
                        val hits = list.mapNotNull { b -> b.rawValue?.let { ScanHit(b.boundingBox?.core(), it) } }
                        frame = ScanFrame(w, h, hits, hits.joinToString("\n") { it.text })
                        // Freeze on the first code so the result does not flicker away.
                        if (hits.isNotEmpty()) frozen = frame
                    }
                    .addOnCompleteListener { proxy.close() }
                ScanMode.TEXT -> textRecognizer.process(input)
                    .addOnSuccessListener { result ->
                        val hits = result.textBlocks.map { ScanHit(it.boundingBox?.core(), it.text) }
                        frame = ScanFrame(w, h, hits, result.text)
                    }
                    .addOnCompleteListener { proxy.close() }
            }
        }
    }

    val shown = frozen ?: frame
    val payload = if (mode == ScanMode.CODES) frozen?.hits?.firstOrNull()?.let { BarcodePayload.parse(it.text) } else null

    ToolScaffold(
        title = "Scanner",
        onBack = onBack,
        status = when {
            mode == ScanMode.CODES && frozen == null -> "Point at a QR code or barcode"
            mode == ScanMode.TEXT && frozen == null -> "${shown?.hits?.size ?: 0} text blocks · Freeze to copy"
            else -> null
        },
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScanMode.entries.forEach { m ->
                        FilterChip(selected = mode == m, onClick = { mode = m; frozen = null; frame = null }, label = { Text(m.label) })
                    }
                }
                if (payload != null) PayloadCard(payload, context)
                if (mode == ScanMode.TEXT && frozen != null) {
                    Text(
                        frozen!!.fullText.ifBlank { "No text found" },
                        color = Color.White,
                        modifier = Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
                    )
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mode == ScanMode.TEXT) {
                        Button(onClick = { frozen = if (frozen == null) frame else null }) { Text(if (frozen == null) "Freeze" else "Live") }
                        OutlinedButton(enabled = frozen?.fullText?.isNotBlank() == true, onClick = { copy(context, frozen!!.fullText) }) {
                            Text("Copy all", color = Color.White)
                        }
                        OutlinedButton(enabled = frozen?.fullText?.isNotBlank() == true, onClick = { share(context, frozen!!.fullText) }) {
                            Text("Share", color = Color.White)
                        }
                    } else if (frozen != null) {
                        OutlinedButton(onClick = { frozen = null }) { Text("Scan again", color = Color.White) }
                    }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            CameraView(Modifier.fillMaxSize(), analyzer = analyzer)
            Canvas(Modifier.fillMaxSize()) {
                val f = shown ?: return@Canvas
                if (size.width <= 0f) return@Canvas
                val t = ImageToViewTransform(f.imageWidth, f.imageHeight, size.width.toInt(), size.height.toInt())
                for (hit in f.hits) {
                    val b = hit.box?.let { t.toView(it) } ?: continue
                    drawRect(
                        if (mode == ScanMode.CODES) OverlayColors.Accent else OverlayColors.Warn,
                        topLeft = Offset(b.left.toFloat(), b.top.toFloat()),
                        size = Size(b.width.toFloat(), b.height.toFloat()),
                        style = Stroke(5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PayloadCard(p: BarcodePayload, context: Context) {
    val (title, detail) = describe(p)
    Text(title, color = OverlayColors.Accent, style = MaterialTheme.typography.titleMedium)
    Text(detail, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.heightIn(max = 120.dp).verticalScroll(rememberScrollState()))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actionIntent(p)?.let { (label, intent) ->
            Button(onClick = { runCatching { context.startActivity(intent) } }) { Text(label) }
        }
        if (p is BarcodePayload.Wifi && p.password != null) {
            OutlinedButton(onClick = { copy(context, p.password!!) }) { Text("Copy password", color = Color.White) }
        }
        OutlinedButton(onClick = { copy(context, p.raw) }) { Text("Copy", color = Color.White) }
        OutlinedButton(onClick = { share(context, p.raw) }) { Text("Share", color = Color.White) }
    }
}

private fun describe(p: BarcodePayload): Pair<String, String> = when (p) {
    is BarcodePayload.Url -> "Link" to p.url
    is BarcodePayload.Wifi -> "Wi-Fi network" to buildString {
        append("Network: ${p.ssid}\nSecurity: ${p.security}")
        p.password?.let { append("\nPassword: $it") }
        if (p.hidden) append("\nHidden network")
    }
    is BarcodePayload.Phone -> "Phone number" to p.number
    is BarcodePayload.Email -> "Email" to listOfNotNull(p.address, p.subject?.let { "Subject: $it" }, p.body).joinToString("\n")
    is BarcodePayload.Sms -> "Text message" to listOfNotNull(p.number, p.body).joinToString("\n")
    is BarcodePayload.Geo -> "Location" to "%.5f, %.5f".format(p.lat, p.lon)
    is BarcodePayload.Contact -> "Contact" to listOfNotNull(p.name, p.org, *p.phones.toTypedArray(), *p.emails.toTypedArray()).joinToString("\n")
    is BarcodePayload.Text -> "Text" to p.raw
}

/** The one obvious action for a payload. Links are opened in the browser only when the user taps. */
private fun actionIntent(p: BarcodePayload): Pair<String, Intent>? = when (p) {
    is BarcodePayload.Url -> "Open link" to Intent(Intent.ACTION_VIEW, Uri.parse(p.url))
    is BarcodePayload.Phone -> "Call" to Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(p.number)))
    is BarcodePayload.Email -> "Write email" to Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(p.address))).apply {
        p.subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
        p.body?.let { putExtra(Intent.EXTRA_TEXT, it) }
    }
    is BarcodePayload.Sms -> "Send text" to Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(p.number))).apply {
        p.body?.let { putExtra("sms_body", it) }
    }
    is BarcodePayload.Geo -> "Open map" to Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}"))
    is BarcodePayload.Contact -> "Add contact" to Intent(ContactsContract.Intents.Insert.ACTION).apply {
        type = ContactsContract.RawContacts.CONTENT_TYPE
        p.name?.let { putExtra(ContactsContract.Intents.Insert.NAME, it) }
        p.phones.firstOrNull()?.let { putExtra(ContactsContract.Intents.Insert.PHONE, it) }
        p.emails.firstOrNull()?.let { putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
        p.org?.let { putExtra(ContactsContract.Intents.Insert.COMPANY, it) }
    }
    is BarcodePayload.Wifi, is BarcodePayload.Text -> null
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Scanned", text))
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}
