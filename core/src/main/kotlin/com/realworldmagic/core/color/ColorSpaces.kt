package com.realworldmagic.core.color

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Helpers for colors packed as `0xAARRGGBB` Ints (the Android `@ColorInt` layout).
 */
object Argb {
    fun pack(alpha: Int, red: Int, green: Int, blue: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or
            (red.coerceIn(0, 255) shl 16) or
            (green.coerceIn(0, 255) shl 8) or
            blue.coerceIn(0, 255)

    fun opaque(red: Int, green: Int, blue: Int): Int = pack(255, red, green, blue)

    fun alpha(color: Int): Int = color ushr 24
    fun red(color: Int): Int = (color shr 16) and 0xFF
    fun green(color: Int): Int = (color shr 8) and 0xFF
    fun blue(color: Int): Int = color and 0xFF

    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
}

/** 8-bit gamma-encoded sRGB color, each channel in 0..255. */
data class Rgb(val r: Int, val g: Int, val b: Int) {
    init {
        require(r in 0..255 && g in 0..255 && b in 0..255) { "RGB channels must be in 0..255: ($r, $g, $b)" }
    }

    fun toArgb(alpha: Int = 255): Int = Argb.pack(alpha, r, g, b)

    companion object {
        fun fromArgb(color: Int): Rgb = Rgb(Argb.red(color), Argb.green(color), Argb.blue(color))

        /** Builds from unit-range doubles, clamping and rounding. */
        fun fromUnit(r: Double, g: Double, b: Double): Rgb = Rgb(unitTo8(r), unitTo8(g), unitTo8(b))

        internal fun unitTo8(v: Double): Int = (v.coerceIn(0.0, 1.0) * 255.0).roundToInt()
    }
}

/** Linear-light sRGB (no gamma), nominally in [0, 1] per channel; may exceed that range when out of gamut. */
data class LinearRgb(val r: Double, val g: Double, val b: Double) {
    /** Relative luminance Y (Rec. 709 / sRGB primaries). */
    val luminance: Double get() = 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** HSV: hue in degrees [0, 360), saturation and value in [0, 1]. */
data class Hsv(val h: Double, val s: Double, val v: Double)

/** HSL: hue in degrees [0, 360), saturation and lightness in [0, 1]. */
data class Hsl(val h: Double, val s: Double, val l: Double)

/** CIE XYZ with Y normalized so that the reference white has Y = 1. */
data class Xyz(val x: Double, val y: Double, val z: Double)

/** CIELAB (D65). L in [0, 100]. */
data class Lab(val l: Double, val a: Double, val b: Double) {
    /** CIE C*ab. */
    val chroma: Double get() = hypot(a, b)

    /** CIE h_ab in degrees [0, 360). */
    val hue: Double
        get() {
            if (a == 0.0 && b == 0.0) return 0.0
            val h = Math.toDegrees(atan2(b, a))
            return if (h < 0) h + 360.0 else h
        }
}

/** CMYK, each component in [0, 1]. Naive (device-independent, no ICC profile) conversion. */
data class Cmyk(val c: Double, val m: Double, val y: Double, val k: Double)

/**
 * Conversions between sRGB and other color spaces. All conversions use the sRGB primaries and the
 * D65 white point (IEC 61966-2-1).
 */
object ColorSpaces {
    /** D65 reference white, Y normalized to 1 (matches the row sums of the sRGB matrix). */
    val D65: Xyz = Xyz(0.95047, 1.0, 1.08883)

    private const val LAB_EPSILON = 216.0 / 24389.0
    private const val LAB_KAPPA = 24389.0 / 27.0

    private val SRGB_TO_LINEAR_LUT = DoubleArray(256) { srgbToLinear(it / 255.0) }

    // ---------- Transfer function ----------

    /** sRGB electro-optical transfer: gamma-encoded [0, 1] to linear [0, 1]. */
    fun srgbToLinear(v: Double): Double =
        if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

    /** Inverse sRGB transfer: linear [0, 1] to gamma-encoded [0, 1]. Negative inputs map to 0. */
    fun linearToSrgb(v: Double): Double = when {
        v <= 0.0 -> 0.0
        v <= 0.0031308 -> v * 12.92
        else -> 1.055 * v.pow(1.0 / 2.4) - 0.055
    }

    /** Fast table-driven 8-bit decode. */
    fun srgb8ToLinear(v: Int): Double = SRGB_TO_LINEAR_LUT[v and 0xFF]

    /** Linear value to 8-bit encoded channel, clamped. */
    fun linearToSrgb8(v: Double): Int = Rgb.unitTo8(linearToSrgb(v.coerceIn(0.0, 1.0)))

    fun toLinear(color: Int): LinearRgb = LinearRgb(
        srgb8ToLinear(Argb.red(color)), srgb8ToLinear(Argb.green(color)), srgb8ToLinear(Argb.blue(color)),
    )

    fun toLinear(rgb: Rgb): LinearRgb = LinearRgb(srgb8ToLinear(rgb.r), srgb8ToLinear(rgb.g), srgb8ToLinear(rgb.b))

    /** Linear to an ARGB Int, clamping out-of-gamut values. */
    fun fromLinear(lin: LinearRgb, alpha: Int = 255): Int =
        Argb.pack(alpha, linearToSrgb8(lin.r), linearToSrgb8(lin.g), linearToSrgb8(lin.b))

    /** Relative luminance (WCAG definition) of an ARGB color, in [0, 1]. */
    fun relativeLuminance(color: Int): Double = toLinear(color).luminance

    /** WCAG 2.x contrast ratio between two colors, in [1, 21]. */
    fun contrastRatio(c1: Int, c2: Int): Double {
        val l1 = relativeLuminance(c1)
        val l2 = relativeLuminance(c2)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    // ---------- HSV / HSL ----------

    fun rgbToHsv(rgb: Rgb): Hsv {
        val r = rgb.r / 255.0
        val g = rgb.g / 255.0
        val b = rgb.b / 255.0
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val s = if (mx == 0.0) 0.0 else d / mx
        return Hsv(hueOf(r, g, b, mx, d), s, mx)
    }

    fun hsvToRgb(hsv: Hsv): Rgb {
        val s = hsv.s.coerceIn(0.0, 1.0)
        val v = hsv.v.coerceIn(0.0, 1.0)
        val c = v * s
        val (r1, g1, b1) = hueToRgbComponents(hsv.h, c)
        val m = v - c
        return Rgb.fromUnit(r1 + m, g1 + m, b1 + m)
    }

    fun rgbToHsl(rgb: Rgb): Hsl {
        val r = rgb.r / 255.0
        val g = rgb.g / 255.0
        val b = rgb.b / 255.0
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val l = (mx + mn) / 2.0
        val s = if (d == 0.0) 0.0 else d / (1.0 - abs(2.0 * l - 1.0))
        return Hsl(hueOf(r, g, b, mx, d), s.coerceIn(0.0, 1.0), l)
    }

    fun hslToRgb(hsl: Hsl): Rgb {
        val s = hsl.s.coerceIn(0.0, 1.0)
        val l = hsl.l.coerceIn(0.0, 1.0)
        val c = (1.0 - abs(2.0 * l - 1.0)) * s
        val (r1, g1, b1) = hueToRgbComponents(hsl.h, c)
        val m = l - c / 2.0
        return Rgb.fromUnit(r1 + m, g1 + m, b1 + m)
    }

    fun rgbToHsv(color: Int): Hsv = rgbToHsv(Rgb.fromArgb(color))
    fun rgbToHsl(color: Int): Hsl = rgbToHsl(Rgb.fromArgb(color))

    private fun hueOf(r: Double, g: Double, b: Double, mx: Double, d: Double): Double {
        if (d == 0.0) return 0.0
        val h = when (mx) {
            r -> 60.0 * (((g - b) / d) % 6.0)
            g -> 60.0 * ((b - r) / d + 2.0)
            else -> 60.0 * ((r - g) / d + 4.0)
        }
        return normalizeHue(h)
    }

    private fun hueToRgbComponents(hue: Double, c: Double): Triple<Double, Double, Double> {
        val h = normalizeHue(hue) / 60.0
        val x = c * (1.0 - abs(h % 2.0 - 1.0))
        return when {
            h < 1 -> Triple(c, x, 0.0)
            h < 2 -> Triple(x, c, 0.0)
            h < 3 -> Triple(0.0, c, x)
            h < 4 -> Triple(0.0, x, c)
            h < 5 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
    }

    /** Wraps any angle in degrees to [0, 360). */
    fun normalizeHue(h: Double): Double {
        val r = h % 360.0
        val n = if (r < 0) r + 360.0 else r
        return if (n >= 360.0) 0.0 else n
    }

    // ---------- XYZ / LAB ----------

    fun linearToXyz(lin: LinearRgb): Xyz = Xyz(
        0.4124564 * lin.r + 0.3575761 * lin.g + 0.1804375 * lin.b,
        0.2126729 * lin.r + 0.7151522 * lin.g + 0.0721750 * lin.b,
        0.0193339 * lin.r + 0.1191920 * lin.g + 0.9503041 * lin.b,
    )

    /** XYZ to linear sRGB. Result is not clamped (out-of-gamut colors produce values outside [0, 1]). */
    fun xyzToLinear(xyz: Xyz): LinearRgb = LinearRgb(
        3.2404542 * xyz.x - 1.5371385 * xyz.y - 0.4985314 * xyz.z,
        -0.9692660 * xyz.x + 1.8760108 * xyz.y + 0.0415560 * xyz.z,
        0.0556434 * xyz.x - 0.2040259 * xyz.y + 1.0572252 * xyz.z,
    )

    fun xyzToLab(xyz: Xyz, white: Xyz = D65): Lab {
        val fx = labF(xyz.x / white.x)
        val fy = labF(xyz.y / white.y)
        val fz = labF(xyz.z / white.z)
        return Lab(116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz))
    }

    fun labToXyz(lab: Lab, white: Xyz = D65): Xyz {
        val fy = (lab.l + 16.0) / 116.0
        val fx = fy + lab.a / 500.0
        val fz = fy - lab.b / 200.0
        val xr = labFInv(fx)
        val yr = if (lab.l > LAB_KAPPA * LAB_EPSILON) fy * fy * fy else lab.l / LAB_KAPPA
        val zr = labFInv(fz)
        return Xyz(xr * white.x, yr * white.y, zr * white.z)
    }

    private fun labF(t: Double): Double =
        if (t > LAB_EPSILON) cbrt(t) else (LAB_KAPPA * t + 16.0) / 116.0

    private fun labFInv(f: Double): Double {
        val f3 = f * f * f
        return if (f3 > LAB_EPSILON) f3 else (116.0 * f - 16.0) / LAB_KAPPA
    }

    fun rgbToXyz(color: Int): Xyz = linearToXyz(toLinear(color))
    fun rgbToXyz(rgb: Rgb): Xyz = linearToXyz(toLinear(rgb))

    fun linearToLab(lin: LinearRgb): Lab = xyzToLab(linearToXyz(lin))
    fun labToLinear(lab: Lab): LinearRgb = xyzToLinear(labToXyz(lab))

    fun rgbToLab(color: Int): Lab = linearToLab(toLinear(color))
    fun rgbToLab(rgb: Rgb): Lab = linearToLab(toLinear(rgb))

    /** LAB to opaque ARGB, clamping out-of-gamut values to the sRGB cube. */
    fun labToRgb(lab: Lab, alpha: Int = 255): Int = fromLinear(labToLinear(lab), alpha)

    /** True when [lab] is representable in sRGB (within [tolerance] in linear units). */
    fun isInGamut(lab: Lab, tolerance: Double = 1e-6): Boolean {
        val l = labToLinear(lab)
        val lo = -tolerance
        val hi = 1.0 + tolerance
        return l.r in lo..hi && l.g in lo..hi && l.b in lo..hi
    }

    // ---------- Hex ----------

    /** Formats as `#RRGGBB`, or `#AARRGGBB` when [includeAlpha]. Upper-case. */
    fun toHex(color: Int, includeAlpha: Boolean = false): String =
        if (includeAlpha) "#%08X".format(color) else "#%06X".format(color and 0xFFFFFF)

    /**
     * Parses `#RGB`, `#ARGB`, `#RRGGBB` or `#AARRGGBB` (Android ordering, alpha first). The `#` or `0x`
     * prefix is optional and surrounding whitespace is ignored. Returns null on malformed input.
     */
    fun parseHexOrNull(text: String): Int? {
        var s = text.trim()
        if (s.startsWith("#")) s = s.substring(1)
        else if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2)
        if (s.length !in setOf(3, 4, 6, 8) || s.any { Character.digit(it, 16) < 0 }) return null
        val v = s.toLong(16).toInt()
        return when (s.length) {
            3 -> Argb.opaque(nib(v shr 8), nib(v shr 4), nib(v))
            4 -> Argb.pack(nib(v shr 12), nib(v shr 8), nib(v shr 4), nib(v))
            6 -> v or (0xFF shl 24)
            else -> v
        }
    }

    /** As [parseHexOrNull] but throws [IllegalArgumentException] on malformed input. */
    fun parseHex(text: String): Int =
        parseHexOrNull(text) ?: throw IllegalArgumentException("Not a hex color: '$text'")

    private fun nib(v: Int): Int = (v and 0xF) * 17

    // ---------- CMYK ----------

    fun rgbToCmyk(rgb: Rgb): Cmyk {
        val r = rgb.r / 255.0
        val g = rgb.g / 255.0
        val b = rgb.b / 255.0
        val k = 1.0 - max(r, max(g, b))
        if (k >= 1.0) return Cmyk(0.0, 0.0, 0.0, 1.0)
        val d = 1.0 - k
        return Cmyk((1.0 - r - k) / d, (1.0 - g - k) / d, (1.0 - b - k) / d, k)
    }

    fun rgbToCmyk(color: Int): Cmyk = rgbToCmyk(Rgb.fromArgb(color))

    fun cmykToRgb(cmyk: Cmyk): Rgb {
        val k = cmyk.k.coerceIn(0.0, 1.0)
        return Rgb.fromUnit(
            (1.0 - cmyk.c.coerceIn(0.0, 1.0)) * (1.0 - k),
            (1.0 - cmyk.m.coerceIn(0.0, 1.0)) * (1.0 - k),
            (1.0 - cmyk.y.coerceIn(0.0, 1.0)) * (1.0 - k),
        )
    }
}
