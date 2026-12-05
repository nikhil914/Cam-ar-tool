package com.realworldmagic.core.color

/** A candidate name for a queried color; [distance] is CIEDE2000 between the query and [color]. */
data class ColorMatch(val color: NamedColor, val distance: Double) {
    val name: String get() = color.name
}

/**
 * Finds the closest human-readable names for a color using CIEDE2000 over a precomputed LAB palette.
 */
class ColorNamer(palette: List<NamedColor> = NamedColors.ALL) {
    private val entries: List<NamedColor> = palette.toList()

    init {
        require(entries.isNotEmpty()) { "palette must not be empty" }
    }

    val size: Int get() = entries.size

    /** Top-[k] closest names, nearest first. Ties keep palette order. Alpha is ignored. */
    fun nearest(color: Int, k: Int = 1): List<ColorMatch> = nearest(ColorSpaces.rgbToLab(color), k)

    fun nearest(lab: Lab, k: Int = 1): List<ColorMatch> {
        require(k >= 1) { "k must be >= 1" }
        return entries.asSequence()
            .map { ColorMatch(it, DeltaE.ciede2000(lab, it.lab)) }
            .sortedBy { it.distance }
            .take(k)
            .toList()
    }

    /** Name of the single closest palette entry. */
    fun name(color: Int): String = nearest(color, 1).first().name

    companion object {
        /** Shared namer over [NamedColors.ALL]. */
        val DEFAULT: ColorNamer by lazy { ColorNamer() }

        /** Namer over the 949 XKCD survey names: more everyday vocabulary ("dusty rose", "sage"). */
        val XKCD: ColorNamer by lazy { ColorNamer(XkcdColors.ALL) }
    }
}

/** Coarse color families, intended as a simple, robust answer for color-blind users ("what color is this?"). */
enum class BasicColorFamily(val displayName: String) {
    RED("Red"),
    ORANGE("Orange"),
    YELLOW("Yellow"),
    GREEN("Green"),
    CYAN("Cyan"),
    BLUE("Blue"),
    PURPLE("Purple"),
    PINK("Pink"),
    BROWN("Brown"),
    WHITE("White"),
    GRAY("Gray"),
    BLACK("Black"),
}

/**
 * Rule-based family classifier. Achromatic decisions use CIELAB lightness and chroma (perceptual);
 * hue buckets use the HSL hue angle, with LAB lightness separating brown from orange and pink from red.
 */
object BasicColorClassifier {
    /** LAB chroma below which a color is considered neutral (white/gray/black). */
    const val ACHROMATIC_CHROMA = 10.0

    fun classify(color: Int): BasicColorFamily {
        val lab = ColorSpaces.rgbToLab(color)
        val hsl = ColorSpaces.rgbToHsl(color)
        return classify(lab, hsl)
    }

    fun classify(lab: Lab): BasicColorFamily {
        val argb = ColorSpaces.labToRgb(lab)
        return classify(lab, ColorSpaces.rgbToHsl(argb))
    }

    private fun classify(lab: Lab, hsl: Hsl): BasicColorFamily {
        val lStar = lab.l
        val chroma = lab.chroma
        if (lStar < 12.0) return BasicColorFamily.BLACK
        // Darker colors need less chroma to read as colored; scale the threshold down a bit in the shadows.
        val neutralThreshold = if (lStar < 30.0) ACHROMATIC_CHROMA * 0.7 else ACHROMATIC_CHROMA
        if (chroma < neutralThreshold) {
            return when {
                lStar >= 90.0 -> BasicColorFamily.WHITE
                lStar < 22.0 -> BasicColorFamily.BLACK
                else -> BasicColorFamily.GRAY
            }
        }
        val h = hsl.h
        return when {
            h >= 345.0 || h < 15.0 -> when {
                lStar >= 70.0 && hsl.l >= 0.7 -> BasicColorFamily.PINK
                lStar < 45.0 && hsl.s < 0.65 -> BasicColorFamily.BROWN
                else -> BasicColorFamily.RED
            }
            h < 45.0 -> if (lStar < 52.0 || (lStar < 62.0 && hsl.s < 0.45)) BasicColorFamily.BROWN else BasicColorFamily.ORANGE
            h < 70.0 -> if (lStar < 40.0) BasicColorFamily.BROWN else BasicColorFamily.YELLOW
            h < 165.0 -> BasicColorFamily.GREEN
            h < 195.0 -> BasicColorFamily.CYAN
            h < 255.0 -> BasicColorFamily.BLUE
            h < 290.0 -> BasicColorFamily.PURPLE
            h < 320.0 -> if (lStar >= 75.0) BasicColorFamily.PINK else BasicColorFamily.PURPLE
            else -> if (lStar < 35.0) BasicColorFamily.PURPLE else BasicColorFamily.PINK
        }
    }
}
