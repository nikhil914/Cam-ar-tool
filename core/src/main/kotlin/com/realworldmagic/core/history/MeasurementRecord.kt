package com.realworldmagic.core.history

/** One saved result: a measurement, a color pick, a tilt reading. */
data class MeasurementRecord(
    val id: String,
    val createdAtEpochMs: Long,
    /** Which tool made it: "card", "tilt", "ar", "color", "shape". */
    val tool: String,
    val title: String,
    val entries: List<Entry>,
    /** File name of the saved snapshot (with overlay burned in), relative to the history folder. */
    val imageFile: String? = null,
    val note: String? = null,
) {
    /** One labelled value. [meters] is set for lengths so exports can convert units later. */
    data class Entry(val label: String, val display: String, val meters: Double? = null)
}

/**
 * Dependency-free JSON and CSV codecs for the history file. The format is a JSON array of records:
 * `[{"id":..,"createdAt":..,"tool":..,"title":..,"image":..,"note":..,"entries":[{"label":..,"display":..,"meters":..}]}]`.
 */
object HistoryCodec {
    fun toJson(records: List<MeasurementRecord>): String = buildString {
        append('[')
        records.forEachIndexed { i, r ->
            if (i > 0) append(',')
            append('{')
            field("id", r.id); append(',')
            append("\"createdAt\":").append(r.createdAtEpochMs).append(',')
            field("tool", r.tool); append(',')
            field("title", r.title)
            r.imageFile?.let { append(','); field("image", it) }
            r.note?.let { append(','); field("note", it) }
            append(",\"entries\":[")
            r.entries.forEachIndexed { j, e ->
                if (j > 0) append(',')
                append('{')
                field("label", e.label); append(',')
                field("display", e.display)
                e.meters?.let { append(",\"meters\":").append(it) }
                append('}')
            }
            append("]}")
        }
        append(']')
    }

    fun fromJson(text: String): List<MeasurementRecord> {
        val root = Json.parse(text)
        require(root is List<*>) { "history root must be an array" }
        return root.map { item ->
            val o = item as Map<*, *>
            MeasurementRecord(
                id = o["id"] as String,
                createdAtEpochMs = (o["createdAt"] as Number).toLong(),
                tool = o["tool"] as String,
                title = o["title"] as String,
                entries = (o["entries"] as List<*>).map { e ->
                    val m = e as Map<*, *>
                    MeasurementRecord.Entry(m["label"] as String, m["display"] as String, (m["meters"] as Number?)?.toDouble())
                },
                imageFile = o["image"] as String?,
                note = o["note"] as String?,
            )
        }
    }

    /** One row per entry: id,createdAt,tool,title,label,display,meters. RFC 4180 quoting. */
    fun toCsv(records: List<MeasurementRecord>): String = buildString {
        append("id,created_at_ms,tool,title,label,value,meters\r\n")
        for (r in records) for (e in r.entries) {
            append(listOf(r.id, r.createdAtEpochMs.toString(), r.tool, r.title, e.label, e.display, e.meters?.toString() ?: "")
                .joinToString(",") { csv(it) })
            append("\r\n")
        }
    }

    private fun csv(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun StringBuilder.field(name: String, value: String) {
        append('"').append(name).append("\":")
        Json.quote(value, this)
    }
}

/** Minimal JSON reader/writer helpers (objects -> Map, arrays -> List, numbers -> Double/Long). */
object Json {
    fun quote(s: String, out: StringBuilder) {
        out.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch < ' ') out.append("\\u%04x".format(ch.code)) else out.append(ch)
            }
        }
        out.append('"')
    }

    fun parse(text: String): Any? {
        val p = Parser(text)
        val v = p.value()
        p.skipWs()
        require(p.i == text.length) { "trailing data at ${p.i}" }
        return v
    }

    private class Parser(val s: String) {
        var i = 0

        fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(): Any? {
            skipWs()
            require(i < s.length) { "unexpected end" }
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException("bad char '$c' at $i")
            }
        }

        private fun lit(word: String, v: Any?): Any? {
            require(s.startsWith(word, i)) { "expected $word at $i" }
            i += word.length
            return v
        }

        private fun num(): Number {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(start, i)
            return if (t.any { it in ".eE" }) t.toDouble() else t.toLong()
        }

        private fun str(): String {
            val sb = StringBuilder()
            i++ // opening quote
            while (true) {
                require(i < s.length) { "unterminated string" }
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = s[i++]
                        when (e) {
                            'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun arr(): List<Any?> {
            i++
            val out = ArrayList<Any?>()
            skipWs()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out += value()
                skipWs()
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> throw IllegalArgumentException("expected , or ] at ${i - 1}")
                }
            }
        }

        private fun obj(): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (s[i] == '}') { i++; return out }
            while (true) {
                skipWs()
                val k = str()
                skipWs()
                require(s[i++] == ':') { "expected : at ${i - 1}" }
                out[k] = value()
                skipWs()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> throw IllegalArgumentException("expected , or } at ${i - 1}")
                }
            }
        }
    }
}
