package com.realworldmagic.core.scan

import com.realworldmagic.core.scan.BarcodePayload.Companion.parse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BarcodePayloadTest {
    @Test fun urls() {
        assertEquals("https://example.com/a?b=1", assertIs<BarcodePayload.Url>(parse("https://example.com/a?b=1")).url)
        assertEquals("https://www.example.com", assertIs<BarcodePayload.Url>(parse("www.example.com")).url)
        assertIs<BarcodePayload.Text>(parse("hello world https://x.com"))
    }

    @Test fun wifiWithEscapes() {
        val w = assertIs<BarcodePayload.Wifi>(parse("""WIFI:T:WPA;S:My\;Net;P:pa\:ss\\word;H:true;;"""))
        assertEquals("My;Net", w.ssid)
        assertEquals("pa:ss\\word", w.password)
        assertEquals("WPA", w.security)
        assertEquals(true, w.hidden)
    }

    @Test fun openWifi() {
        val w = assertIs<BarcodePayload.Wifi>(parse("WIFI:S:Cafe;;"))
        assertEquals("nopass", w.security); assertEquals(null, w.password)
    }

    @Test fun phoneSmsMail() {
        assertEquals("+15551234", assertIs<BarcodePayload.Phone>(parse("tel:+15551234")).number)
        val sms = assertIs<BarcodePayload.Sms>(parse("SMSTO:+1555:Hi there"))
        assertEquals("+1555", sms.number); assertEquals("Hi there", sms.body)
        val sms2 = assertIs<BarcodePayload.Sms>(parse("sms:+1555?body=Hello%20you"))
        assertEquals("Hello you", sms2.body)
        val m = assertIs<BarcodePayload.Email>(parse("mailto:a@b.co?subject=Hi%21&body=x+y"))
        assertEquals("a@b.co", m.address); assertEquals("Hi!", m.subject); assertEquals("x y", m.body)
        val mm = assertIs<BarcodePayload.Email>(parse("MATMSG:TO:a@b.co;SUB:S;BODY:B;;"))
        assertEquals("a@b.co", mm.address); assertEquals("S", mm.subject)
    }

    @Test fun geo() {
        val g = assertIs<BarcodePayload.Geo>(parse("geo:48.8584,2.2945?z=15"))
        assertEquals(48.8584, g.lat); assertEquals(2.2945, g.lon)
        assertIs<BarcodePayload.Text>(parse("geo:123,456"))
    }

    @Test fun mecard() {
        val c = assertIs<BarcodePayload.Contact>(parse("MECARD:N:Doe,Jane;TEL:123;TEL:456;EMAIL:j@d.co;ORG:Acme;;"))
        assertEquals("Jane Doe", c.name)
        assertEquals(listOf("123", "456"), c.phones)
        assertEquals(listOf("j@d.co"), c.emails)
        assertEquals("Acme", c.org)
    }

    @Test fun vcard() {
        val v = "BEGIN:VCARD\r\nVERSION:3.0\r\nN:Doe;John;;;\r\nTEL;TYPE=CELL:+1 555\r\nEMAIL:j@d.co\r\nEND:VCARD"
        val c = assertIs<BarcodePayload.Contact>(parse(v))
        assertEquals("John Doe", c.name)
        assertEquals(listOf("+1 555"), c.phones)
    }

    @Test fun percentDecodeUtf8() {
        assertEquals("é", BarcodePayload.percentDecode("%C3%A9"))
        assertEquals("100%", BarcodePayload.percentDecode("100%"))
    }
}
