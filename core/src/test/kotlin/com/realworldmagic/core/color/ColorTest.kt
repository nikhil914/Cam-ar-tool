package com.realworldmagic.core.color

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ColorSpacesTest {
    @Test fun hexRoundTrip() {
        assertEquals("#1E90FF", ColorSpaces.toHex(0xFF1E90FF.toInt()))
        assertEquals(0xFF1E90FF.toInt(), ColorSpaces.parseHex("#1e90ff"))
        assertNull(ColorSpaces.parseHexOrNull("not a color"))
    }

    @Test fun hsvOfPrimaries() {
        val red = ColorSpaces.rgbToHsv(Argb.opaque(255, 0, 0))
        assertEquals(0.0, red.h, 1e-9)
        assertEquals(1.0, red.s, 1e-9)
        assertEquals(1.0, red.v, 1e-9)
        assertEquals(240.0, ColorSpaces.rgbToHsv(Argb.opaque(0, 0, 255)).h, 1e-9)
    }

    @Test fun hsvAndHslRoundTrip() {
        for (c in listOf(Rgb(12, 200, 99), Rgb(250, 128, 3), Rgb(77, 77, 77), Rgb(0, 0, 0))) {
            assertEquals(c, ColorSpaces.hsvToRgb(ColorSpaces.rgbToHsv(c)))
            assertEquals(c, ColorSpaces.hslToRgb(ColorSpaces.rgbToHsl(c)))
        }
    }

    @Test fun labOfWhiteAndBlack() {
        val white = ColorSpaces.rgbToLab(Argb.opaque(255, 255, 255))
        assertEquals(100.0, white.l, 0.01)
        assertEquals(0.0, white.a, 0.01)
        assertEquals(0.0, white.b, 0.01)
        assertEquals(0.0, ColorSpaces.rgbToLab(Argb.opaque(0, 0, 0)).l, 0.01)
    }

    @Test fun labRoundTrip() {
        for (c in intArrayOf(0xFF336699.toInt(), 0xFFFFCC00.toInt(), 0xFF10A050.toInt())) {
            assertEquals(c, ColorSpaces.labToRgb(ColorSpaces.rgbToLab(c)))
        }
    }

    @Test fun contrastRatioBlackWhite() {
        assertEquals(21.0, ColorSpaces.contrastRatio(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
    }

    @Test fun cmyk() {
        val k = ColorSpaces.rgbToCmyk(Argb.opaque(0, 0, 0))
        assertEquals(1.0, k.k, 1e-9)
        assertEquals(Rgb(255, 0, 0), ColorSpaces.cmykToRgb(ColorSpaces.rgbToCmyk(Rgb(255, 0, 0))))
    }
}

class DeltaETest {
    // Sharma, Wu & Dalal (2005) CIEDE2000 test data.
    private val sharma = listOf(
        doubleArrayOf(50.0, 2.6772, -79.7751, 50.0, 0.0, -82.7485, 2.0425),
        doubleArrayOf(50.0, 3.1571, -77.2803, 50.0, 0.0, -82.7485, 2.8615),
        doubleArrayOf(50.0, 2.8361, -74.0200, 50.0, 0.0, -82.7485, 3.4412),
        doubleArrayOf(50.0, -1.3802, -84.2814, 50.0, 0.0, -82.7485, 1.0000),
        doubleArrayOf(50.0, -1.1848, -84.8006, 50.0, 0.0, -82.7485, 1.0000),
        doubleArrayOf(50.0, -0.9009, -85.5211, 50.0, 0.0, -82.7485, 1.0000),
        doubleArrayOf(50.0, 0.0, 0.0, 50.0, -1.0, 2.0, 2.3669),
        doubleArrayOf(50.0, -1.0, 2.0, 50.0, 0.0, 0.0, 2.3669),
        doubleArrayOf(50.0, 2.5, 0.0, 73.0, 25.0, -18.0, 27.1492),
        doubleArrayOf(50.0, 2.5, 0.0, 61.0, -5.0, 29.0, 22.8977),
        doubleArrayOf(50.0, 2.5, 0.0, 56.0, -27.0, -3.0, 31.9030),
        doubleArrayOf(50.0, 2.5, 0.0, 58.0, 24.0, 15.0, 19.4535),
        doubleArrayOf(50.0, 2.5, 0.0, 50.0, 3.1736, 0.5854, 1.0000),
        doubleArrayOf(60.2574, -34.0099, 36.2677, 60.4626, -34.1751, 39.4387, 1.2644),
        doubleArrayOf(63.0109, -31.0961, -5.8663, 62.8187, -29.7946, -4.0864, 1.2630),
    )

    @Test fun ciede2000MatchesSharma() {
        for (r in sharma) {
            val d = DeltaE.ciede2000(Lab(r[0], r[1], r[2]), Lab(r[3], r[4], r[5]))
            assertEquals(r[6], d, 1e-4, "pair ${r.toList()}")
        }
    }

    @Test fun symmetricAndZero() {
        val a = Lab(40.0, 20.0, -10.0)
        val b = Lab(70.0, -5.0, 30.0)
        assertEquals(DeltaE.ciede2000(a, b), DeltaE.ciede2000(b, a), 1e-9)
        assertEquals(0.0, DeltaE.ciede2000(a, a), 1e-12)
        assertEquals(5.0, DeltaE.cie76(Lab(0.0, 0.0, 0.0), Lab(3.0, 4.0, 0.0)), 1e-12)
    }
}

class ColorNamerTest {
    private val namer = ColorNamer()

    @Test fun exactCssColorsNameThemselves() {
        assertEquals("Red", namer.name(0xFFFF0000.toInt()))
        assertEquals("Navy", namer.name(0xFF000080.toInt()))
        assertEquals(0.0, namer.nearest(0xFF000080.toInt()).first().distance, 1e-9)
    }

    @Test fun nearestReturnsSortedTopK() {
        val m = namer.nearest(0xFF1F8FFE.toInt(), 3)
        assertEquals(3, m.size)
        assertTrue(m[0].distance <= m[1].distance && m[1].distance <= m[2].distance)
        assertEquals("Dodger Blue", m[0].name)
    }

    @Test fun basicFamilies() {
        val cases = mapOf(
            0xFFE02020.toInt() to BasicColorFamily.RED,
            0xFFFF8C00.toInt() to BasicColorFamily.ORANGE,
            0xFFFFE000.toInt() to BasicColorFamily.YELLOW,
            0xFF20A040.toInt() to BasicColorFamily.GREEN,
            0xFF2040D0.toInt() to BasicColorFamily.BLUE,
            0xFF8030B0.toInt() to BasicColorFamily.PURPLE,
            0xFFFF9EC8.toInt() to BasicColorFamily.PINK,
            0xFF7A4A20.toInt() to BasicColorFamily.BROWN,
            0xFFFAFAFA.toInt() to BasicColorFamily.WHITE,
            0xFF808080.toInt() to BasicColorFamily.GRAY,
            0xFF080808.toInt() to BasicColorFamily.BLACK,
        )
        for ((c, family) in cases) assertEquals(family, BasicColorClassifier.classify(c), ColorSpaces.toHex(c))
    }

    @Test fun namesAreUnique() {
        assertEquals(NamedColors.ALL.size, NamedColors.ALL.map { it.name.lowercase() }.toSet().size)
        assertNotNull(NamedColors.byName("dodger blue"))
    }
}

class ColorSamplerTest {
    @Test fun uniformPatchIsExactAndStable() {
        val c = 0xFF3366CC.toInt()
        val s = assertNotNull(ColorSampler.sample(IntArray(64 * 64) { c }, 64, 64, 32, 32, 10))
        assertEquals(c, s.color)
        assertTrue(s.stability > 0.99)
    }

    @Test fun rejectsGlareOutliers() {
        val base = 0xFF2A6E2A.toInt()
        val px = IntArray(40 * 40) { if (it % 37 == 0) 0xFFFFFFFF.toInt() else base }
        val s = assertNotNull(ColorSampler.sample(px, 40, 40, 20, 20, 15))
        assertTrue(DeltaE.ciede2000(s.color, base) < 1.0, "glare should be rejected")
        assertTrue(s.rejectedCount > 0)
    }

    @Test fun outsideImageIsNull() {
        assertNull(ColorSampler.sample(IntArray(100) { -1 }, 10, 10, 100, 100, 2))
    }
}

class DominantColorsTest {
    private val red = 0xFFD02020.toInt()
    private val blue = 0xFF2030D0.toInt()
    private val pixels = IntArray(1000) { if (it < 700) red else blue }

    @Test fun kMeansFindsTwoClustersWithFractions() {
        val clusters = DominantColors.kMeans(pixels, k = 2)
        assertEquals(2, clusters.size)
        assertTrue(DeltaE.ciede2000(clusters[0].color, red) < 1.0)
        assertEquals(0.7, clusters[0].fraction, 0.01)
        assertEquals(0.3, clusters[1].fraction, 0.01)
    }

    @Test fun kMeansIsDeterministic() {
        val noisy = IntArray(2000) { i -> Argb.opaque((i * 37) % 256, (i * 91) % 256, (i * 13) % 256) }
        assertEquals(DominantColors.kMeans(noisy, 4, seed = 7), DominantColors.kMeans(noisy, 4, seed = 7))
    }

    @Test fun medianCutSeparatesColors() {
        val clusters = DominantColors.medianCut(pixels, k = 2)
        assertEquals(2, clusters.size)
        assertEquals(1.0, clusters.sumOf { it.fraction }, 1e-9)
    }
}

class ColorBlindnessTest {
    @Test fun grayIsUnchanged() {
        val gray = 0xFF808080.toInt()
        for (t in ColorVisionDeficiency.entries) {
            val sim = ColorBlindness.simulate(gray, t)
            assertTrue(DeltaE.ciede2000(gray, sim) < 1.5, "$t changed gray to ${ColorSpaces.toHex(sim)}")
        }
    }

    @Test fun deuteranopiaCollapsesRedGreen() {
        val red = 0xFFD03030.toInt()
        val green = 0xFF30A030.toInt()
        val before = DeltaE.ciede2000(red, green)
        val after = DeltaE.ciede2000(
            ColorBlindness.simulate(red, ColorVisionDeficiency.DEUTERANOPIA),
            ColorBlindness.simulate(green, ColorVisionDeficiency.DEUTERANOPIA),
        )
        assertTrue(after < before * 0.6, "before=$before after=$after")
    }

    @Test fun zeroSeverityIsIdentity() {
        val c = 0xFFC04080.toInt()
        assertEquals(c, ColorBlindness.simulate(c, ColorVisionDeficiency.PROTANOPIA, severity = 0.0))
    }
}

class WhiteBalanceTest {
    @Test fun referenceBecomesNeutral() {
        val warmWhite = Argb.opaque(255, 230, 190)
        val gains = WhiteBalance.fromReference(warmWhite)
        val fixed = gains.apply(warmWhite)
        val hsv = ColorSpaces.rgbToHsv(fixed)
        assertTrue(hsv.s < 0.02, "saturation ${hsv.s}")
    }

    @Test fun grayWorldOnNeutralSceneIsIdentity() {
        val g = WhiteBalance.grayWorld(IntArray(100) { if (it % 2 == 0) 0xFF404040.toInt() else 0xFFC0C0C0.toInt() })
        assertEquals(1.0, g.r, 1e-9)
        assertEquals(1.0, g.b, 1e-9)
    }

    @Test fun degenerateReferenceGivesIdentity() {
        assertEquals(WhiteBalanceGains.IDENTITY, WhiteBalance.fromReference(0xFF000000.toInt()))
    }
}
