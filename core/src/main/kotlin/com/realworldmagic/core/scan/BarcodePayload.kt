package com.realworldmagic.core.scan

/**
 * Parses the raw text of a QR / barcode into something the UI can act on.
 * Formats: URLs, WIFI: (ZXing), tel:, mailto: / MATMSG:, SMSTO: / sms:, geo:, MECARD:, BEGIN:VCARD, plain text.
 */
sealed interface BarcodePayload {
    val raw: String

    data class Url(override val raw: String, val url: String) : BarcodePayload
    data class Wifi(override val raw: String, val ssid: String, val password: String?, val security: String, val hidden: Boolean) : BarcodePayload
    data class Phone(override val raw: String, val number: String) : BarcodePayload
    data class Email(override val raw: String, val address: String, val subject: String?, val body: String?) : BarcodePayload
    data class Sms(override val raw: String, val number: String, val body: String?) : BarcodePayload
    data class Geo(override val raw: String, val lat: Double, val lon: Double) : BarcodePayload
    data class Contact(override val raw: String, val name: String?, val phones: List<String>, val emails: List<String>, val org: String?) : BarcodePayload
    data class Text(override val raw: String) : BarcodePayload

    companion object {
        private val URL_RE = Regex("""^(https?://|www\.)\S+$""", RegexOption.IGNORE_CASE)

        fun parse(raw: String): BarcodePayload {
            val s = raw.trim()
            val upper = s.uppercase()
            return when {
                upper.startsWith("WIFI:") -> parseWifi(s) ?: Text(raw)
                upper.startsWith("TEL:") -> Phone(raw, s.substring(4))
                upper.startsWith("MAILTO:") -> parseMailto(s)
                upper.startsWith("MATMSG:") -> fields(s.substring(7)).let {
                    Email(raw, it["TO"].orEmpty(), it["SUB"], it["BODY"])
                }
                upper.startsWith("SMSTO:") -> s.substring(6).split(':', limit = 2).let { Sms(raw, it[0], it.getOrNull(1)?.ifEmpty { null }) }
                upper.startsWith("SMS:") -> s.substring(4).split('?', limit = 2).let { parts ->
                    val body = parts.getOrNull(1)?.let { q -> query(q)["body"] }
                    Sms(raw, parts[0], body)
                }
                upper.startsWith("GEO:") -> parseGeo(s) ?: Text(raw)
                upper.startsWith("MECARD:") -> parseMecard(s)
                upper.startsWith("BEGIN:VCARD") -> parseVcard(s)
                URL_RE.matches(s) -> Url(raw, if (s.startsWith("www.", ignoreCase = true)) "https://$s" else s)
                else -> Text(raw)
            }
        }

        /** Splits "K:v;K2:v2;;" honouring backslash escapes (\; \, \: \\ \"). */
        internal fun fields(body: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            val sb = StringBuilder()
            val parts = ArrayList<String>()
            var i = 0
            while (i < body.length) {
                val c = body[i]
                when {
                    c == '\\' && i + 1 < body.length -> { sb.append(body[i + 1]); i += 2; continue }
                    c == ';' -> { parts += sb.toString(); sb.clear() }
                    else -> sb.append(c)
                }
                i++
            }
            if (sb.isNotEmpty()) parts += sb.toString()
            for (p in parts) {
                val idx = p.indexOf(':')
                if (idx <= 0) continue
                val key = p.substring(0, idx).uppercase()
                // Keep repeated keys (e.g. TEL) by appending with a newline.
                out[key] = out[key]?.let { it + "\n" + p.substring(idx + 1) } ?: p.substring(idx + 1)
            }
            return out
        }

        private fun unescapeKeyed(body: String): List<Pair<String, String>> {
            // Same as fields() but keeps order and duplicates.
            val m = fields(body)
            return m.flatMap { (k, v) -> v.split('\n').map { k to it } }
        }

        private fun parseWifi(s: String): Wifi? {
            val f = fields(s.substring(5))
            val ssid = f["S"] ?: return null
            val t = f["T"]?.uppercase()?.ifEmpty { null } ?: if (f["P"].isNullOrEmpty()) "nopass" else "WPA"
            return Wifi(s, ssid, f["P"]?.ifEmpty { null }, t, f["H"].equals("true", ignoreCase = true))
        }

        private fun query(q: String): Map<String, String> = q.split('&').mapNotNull {
            val kv = it.split('=', limit = 2)
            if (kv.size == 2) kv[0].lowercase() to percentDecode(kv[1]) else null
        }.toMap()

        internal fun percentDecode(s: String): String {
            val bytes = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '%' && i + 2 < s.length) {
                    val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                    if (v != null) { bytes.write(v); i += 3; continue }
                }
                if (c == '+') bytes.write(' '.code) else bytes.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
            return bytes.toString(Charsets.UTF_8.name())
        }

        private fun parseMailto(s: String): Email {
            val rest = s.substring(7)
            val parts = rest.split('?', limit = 2)
            val q = parts.getOrNull(1)?.let { query(it) }.orEmpty()
            return Email(s, percentDecode(parts[0]), q["subject"], q["body"])
        }

        private fun parseGeo(s: String): Geo? {
            val coords = s.substring(4).substringBefore('?').substringBefore(';').split(',')
            val lat = coords.getOrNull(0)?.toDoubleOrNull() ?: return null
            val lon = coords.getOrNull(1)?.toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return Geo(s, lat, lon)
        }

        private fun parseMecard(s: String): Contact {
            val entries = unescapeKeyed(s.substring(7))
            val name = entries.firstOrNull { it.first == "N" }?.second?.let { n ->
                // MECARD names are "Last,First".
                n.split(',').map { it.trim() }.filter { it.isNotEmpty() }.reversed().joinToString(" ")
            }
            return Contact(
                s, name,
                entries.filter { it.first == "TEL" }.map { it.second },
                entries.filter { it.first == "EMAIL" }.map { it.second },
                entries.firstOrNull { it.first == "ORG" }?.second,
            )
        }

        private fun parseVcard(s: String): Contact {
            var fn: String? = null
            var n: String? = null
            var org: String? = null
            val phones = ArrayList<String>()
            val emails = ArrayList<String>()
            // Unfold continuation lines (RFC 6350 3.2).
            val lines = s.replace("\r\n", "\n").replace("\n ", "").replace("\n\t", "").split('\n')
            for (line in lines) {
                val idx = line.indexOf(':')
                if (idx <= 0) continue
                val key = line.substring(0, idx).substringBefore(';').uppercase()
                val value = line.substring(idx + 1).trim()
                when (key) {
                    "FN" -> fn = value
                    "N" -> n = value.split(';').let { p -> listOfNotNull(p.getOrNull(1), p.getOrNull(0)).filter { it.isNotBlank() }.joinToString(" ") }
                    "TEL" -> phones += value.removePrefix("tel:")
                    "EMAIL" -> emails += value
                    "ORG" -> org = value.replace(';', ' ').trim()
                }
            }
            return Contact(s, fn ?: n?.ifEmpty { null }, phones, emails, org)
        }
    }
}
