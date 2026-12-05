package com.realworldmagic.core.history

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HistoryCodecTest {
    private val records = listOf(
        MeasurementRecord(
            id = "a1", createdAtEpochMs = 1_764_900_000_000, tool = "card", title = "Desk \"top\"",
            entries = listOf(
                MeasurementRecord.Entry("Width", "120.0 cm", 1.2),
                MeasurementRecord.Entry("Note, with comma", "x\ny"),
            ),
            imageFile = "a1.png", note = "ünïcödé ✓",
        ),
        MeasurementRecord(id = "b2", createdAtEpochMs = 0, tool = "color", title = "Wall", entries = emptyList()),
    )

    @Test fun jsonRoundTrip() {
        assertEquals(records, HistoryCodec.fromJson(HistoryCodec.toJson(records)))
        assertEquals(emptyList(), HistoryCodec.fromJson("[]"))
    }

    @Test fun parsesWhitespaceAndEscapes() {
        val v = Json.parse(""" { "a" : [ 1 , 2.5 , -3e2 , true , null , "é\t" ] } """) as Map<*, *>
        assertEquals(listOf(1L, 2.5, -300.0, true, null, "é\t"), v["a"])
    }

    @Test fun rejectsGarbage() {
        assertFailsWith<IllegalArgumentException> { Json.parse("[1,]x") }
        assertFailsWith<IllegalArgumentException> { Json.parse("{\"a\":1} trailing") }
    }

    @Test fun csvQuotesSpecialCharacters() {
        val csv = HistoryCodec.toCsv(records)
        val lines = csv.split("\r\n")
        assertEquals("id,created_at_ms,tool,title,label,value,meters", lines[0])
        assertTrue(lines[1].startsWith("a1,1764900000000,card,\"Desk \"\"top\"\"\",Width,120.0 cm,1.2"))
        assertTrue(csv.contains("\"Note, with comma\",\"x\ny\""))
    }
}
