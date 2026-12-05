package com.realworldmagic.core.astro

import java.time.Instant
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SunPositionTest {
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()
    private val londonLat = 51.5074
    private val londonLon = -0.1278

    @Test fun londonSolsticeSunriseSunsetNoon() {
        val d = SunPosition.day(ms("2024-06-20T10:00:00Z"), londonLat, londonLon)
        // Published times: sunrise 03:43 UTC, solar noon 13:02 BST = 12:02 UTC, sunset 20:21 UTC.
        assertTrue(abs(d.sunriseMs!! - ms("2024-06-20T03:43:00Z")) < 3 * 60_000, "sunrise ${Instant.ofEpochMilli(d.sunriseMs!!)}")
        assertTrue(abs(d.solarNoonMs - ms("2024-06-20T12:02:00Z")) < 2 * 60_000, "noon ${Instant.ofEpochMilli(d.solarNoonMs)}")
        assertTrue(abs(d.sunsetMs!! - ms("2024-06-20T20:21:00Z")) < 3 * 60_000, "sunset ${Instant.ofEpochMilli(d.sunsetMs!!)}")
    }

    @Test fun noonElevationMatchesLatitudePlusDeclination() {
        val d = SunPosition.day(ms("2024-06-20T10:00:00Z"), londonLat, londonLon)
        val h = SunPosition.at(d.solarNoonMs, londonLat, londonLon, refraction = false)
        assertEquals(90 - londonLat + 23.43, h.elevationDeg, 0.3)
        assertEquals(180.0, h.azimuthDeg, 1.0)
    }

    @Test fun morningEastEveningWest() {
        val am = SunPosition.at(ms("2024-06-20T06:00:00Z"), londonLat, londonLon)
        val pm = SunPosition.at(ms("2024-06-20T18:00:00Z"), londonLat, londonLon)
        assertTrue(am.azimuthDeg in 60.0..110.0, "am ${am.azimuthDeg}")
        assertTrue(pm.azimuthDeg in 250.0..300.0, "pm ${pm.azimuthDeg}")
        assertTrue(am.elevationDeg > 10 && pm.elevationDeg > 10)
    }

    @Test fun equatorEquinoxNearZenith() {
        val h = SunPosition.at(ms("2024-03-20T12:07:00Z"), 0.0, 0.0)
        assertTrue(h.elevationDeg > 89.0, "${h.elevationDeg}")
    }

    @Test fun southernHemisphereNoonSunIsNorth() {
        val d = SunPosition.day(ms("2024-06-20T00:00:00Z"), -33.87, 151.21)
        val h = SunPosition.at(d.solarNoonMs, -33.87, 151.21)
        assertTrue(abs(h.azimuthDeg) < 2 || abs(h.azimuthDeg - 360) < 2, "${h.azimuthDeg}")
    }

    @Test fun polarDayAndNight() {
        val summer = SunPosition.day(ms("2024-06-21T12:00:00Z"), 69.65, 18.96)
        assertTrue(summer.polarDay); assertNull(summer.sunriseMs)
        val winter = SunPosition.day(ms("2024-12-21T12:00:00Z"), 69.65, 18.96)
        assertTrue(winter.polarNight); assertNull(winter.sunsetMs)
        val normal = SunPosition.day(ms("2024-03-20T12:00:00Z"), 69.65, 18.96)
        assertNotNull(normal.sunriseMs)
    }

    @Test fun refractionLiftsHorizon() {
        assertEquals(1735.0 / 3600, SunPosition.refractionDeg(0.0), 1e-9) // NOAA value at geometric elevation 0
        assertEquals(0.0, SunPosition.refractionDeg(89.0))
    }

    @Test fun pathOnlyAboveHorizon() {
        val p = SunPosition.path(ms("2024-06-20T00:00:00Z"), londonLat, londonLon, minElevationDeg = 0.0)
        assertTrue(p.isNotEmpty() && p.all { it.second.elevationDeg >= 0 })
        assertTrue(p.size in 30..36, "${p.size}")
    }
}
