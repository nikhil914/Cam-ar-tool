package com.realworldmagic.core.color

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class XkcdColorsTest {
    @Test fun loadsAllNames() {
        assertEquals(949, XkcdColors.ALL.size)
        assertTrue(XkcdColors.ALL.any { it.name == "Cloudy Blue" && it.color == 0xFFACC2D9.toInt() })
    }

    @Test fun xkcdNamerFindsExactEntry() {
        assertEquals("Electric Lime", ColorNamer.XKCD.name(0xFFA8FF04.toInt()))
    }
}

class ColorFiltersTest {
    @Test fun identityKeepsColor() {
        val c = 0xFF336699.toInt()
        assertEquals(c, ColorFilters.apply(ColorFilters.identity(), c))
    }

    @Test fun simulationMatrixKeepsWhiteAndBlack() {
        for (t in ColorVisionDeficiency.entries) {
            val m = ColorFilters.simulation(t)
            assertEquals(0xFF000000.toInt(), ColorFilters.apply(m, 0xFF000000.toInt()))
            val w = ColorFilters.apply(m, 0xFFFFFFFF.toInt())
            assertTrue(Argb.red(w) >= 250 && Argb.green(w) >= 250 && Argb.blue(w) >= 245, "$t white -> ${ColorSpaces.toHex(w)}")
        }
    }

    @Test fun correctionSeparatesRedGreenForDeutan() {
        val red = 0xFFC83232.toInt()
        val green = 0xFF3C9632.toInt()
        val sim = ColorFilters.simulation(ColorVisionDeficiency.DEUTERANOPIA)
        val fix = ColorFilters.correction(ColorVisionDeficiency.DEUTERANOPIA)
        val before = DeltaE.ciede2000(ColorFilters.apply(sim, red), ColorFilters.apply(sim, green))
        val after = DeltaE.ciede2000(
            ColorFilters.apply(sim, ColorFilters.apply(fix, red)),
            ColorFilters.apply(sim, ColorFilters.apply(fix, green)),
        )
        assertTrue(after > before, "before=$before after=$after")
    }

    @Test fun grayUnchangedByCorrection() {
        val g = 0xFF808080.toInt()
        val out = ColorFilters.apply(ColorFilters.correction(ColorVisionDeficiency.PROTANOPIA), g)
        assertTrue(DeltaE.ciede2000(g, out) < 2.0)
    }
}
