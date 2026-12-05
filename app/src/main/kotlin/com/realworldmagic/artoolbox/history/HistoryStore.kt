package com.realworldmagic.artoolbox.history

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.realworldmagic.core.history.HistoryCodec
import com.realworldmagic.core.history.MeasurementRecord
import java.io.File
import java.util.UUID

/**
 * Saved results live in app-private storage: `files/history/history.json` plus one PNG per record.
 * Nothing leaves the device unless the user shares it. A plain JSON file keeps the app free of a
 * database dependency; Room is the upgrade path if history grows to thousands of rows.
 */
class HistoryStore(context: Context) {
    private val appContext = context.applicationContext
    val dir: File = File(appContext.filesDir, "history").apply { mkdirs() }
    private val index = File(dir, "history.json")
    private val lock = Any()

    fun load(): List<MeasurementRecord> = synchronized(lock) {
        if (!index.exists()) return emptyList()
        runCatching { HistoryCodec.fromJson(index.readText()) }.getOrDefault(emptyList())
    }

    /** Saves [record] (newest first), writing [snapshot] as its image when given. Returns the stored record. */
    fun add(record: MeasurementRecord, snapshot: Bitmap? = null): MeasurementRecord = synchronized(lock) {
        val withImage = if (snapshot != null) {
            val name = "${record.id}.png"
            File(dir, name).outputStream().use { snapshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            record.copy(imageFile = name)
        } else {
            record
        }
        write(listOf(withImage) + load())
        withImage
    }

    fun delete(id: String) = synchronized(lock) {
        val all = load()
        all.firstOrNull { it.id == id }?.imageFile?.let { File(dir, it).delete() }
        write(all.filterNot { it.id == id })
    }

    fun imageFile(record: MeasurementRecord): File? = record.imageFile?.let { File(dir, it) }?.takeIf { it.exists() }

    private fun write(records: List<MeasurementRecord>) {
        val tmp = File(dir, "history.json.tmp")
        tmp.writeText(HistoryCodec.toJson(records))
        if (!tmp.renameTo(index)) {
            index.writeText(tmp.readText())
            tmp.delete()
        }
    }

    /** Share sheet for one record: its snapshot (if any) plus a text summary. */
    fun shareIntent(record: MeasurementRecord): Intent {
        val text = buildString {
            appendLine(record.title)
            record.entries.forEach { appendLine("${it.label}: ${it.display}") }
            record.note?.let { appendLine(it) }
        }
        val image = imageFile(record)
        val intent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text)
        if (image != null) {
            intent.type = "image/png"
            intent.putExtra(Intent.EXTRA_STREAM, uriFor(image))
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            intent.type = "text/plain"
        }
        return Intent.createChooser(intent, record.title)
    }

    /** Share sheet with all records as CSV. */
    fun exportCsvIntent(): Intent {
        val file = File(dir, "export.csv").apply { writeText(HistoryCodec.toCsv(load())) }
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uriFor(file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(intent, "Export measurements")
    }

    private fun uriFor(file: File) = FileProvider.getUriForFile(appContext, "${appContext.packageName}.files", file)

    companion object {
        fun newId(): String = UUID.randomUUID().toString().substring(0, 8)

        @Volatile private var instance: HistoryStore? = null

        fun get(context: Context): HistoryStore =
            instance ?: synchronized(this) { instance ?: HistoryStore(context).also { instance = it } }
    }
}
