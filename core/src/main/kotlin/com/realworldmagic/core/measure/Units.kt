package com.realworldmagic.core.measure

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.roundToLong

/** Which family of units the UI should prefer. */
enum class UnitSystem { METRIC, IMPERIAL }

/** Linear units with their size in meters. */
enum class LengthUnit(val meters: Double, val symbol: String) {
    MILLIMETER(0.001, "mm"),
    CENTIMETER(0.01, "cm"),
    METER(1.0, "m"),
    INCH(0.0254, "in"),
    FOOT(0.3048, "ft"),
}

/** Area units with their size in square meters. */
enum class AreaUnit(val squareMeters: Double, val symbol: String) {
    SQUARE_MILLIMETER(1e-6, "mm²"),
    SQUARE_CENTIMETER(1e-4, "cm²"),
    SQUARE_METER(1.0, "m²"),
    SQUARE_INCH(0.0254 * 0.0254, "in²"),
    SQUARE_FOOT(0.3048 * 0.3048, "ft²"),
}

/** A length, stored in meters. */
@JvmInline
value class Length(val meters: Double) : Comparable<Length> {
    val millimeters: Double get() = meters * 1000.0
    val centimeters: Double get() = meters * 100.0
    val inches: Double get() = meters / LengthUnit.INCH.meters
    val feet: Double get() = meters / LengthUnit.FOOT.meters

    fun to(unit: LengthUnit): Double = meters / unit.meters

    operator fun plus(o: Length) = Length(meters + o.meters)
    operator fun minus(o: Length) = Length(meters - o.meters)
    operator fun times(s: Double) = Length(meters * s)
    operator fun div(s: Double) = Length(meters / s)
    operator fun div(o: Length): Double = meters / o.meters
    operator fun unaryMinus() = Length(-meters)
    override fun compareTo(other: Length): Int = meters.compareTo(other.meters)

    /** e.g. `format(LengthUnit.CENTIMETER, 1)` -> "12.3 cm". Always uses '.' as decimal separator. */
    fun format(unit: LengthUnit, decimals: Int = 1): String =
        "${UnitFormat.decimal(to(unit), decimals)} ${unit.symbol}"

    /**
     * Feet + inches with a reduced fraction, e.g. `5' 7 1/2"`. [fractionDenominator] must be a power of 2
     * (1 = whole inches). Below one foot only inches are shown (`7 1/2"`).
     */
    fun formatFeetInches(fractionDenominator: Int = 8): String =
        UnitFormat.feetInches(inches, fractionDenominator)

    /** Fractional inches only, e.g. `3 3/16"`. */
    fun formatInches(fractionDenominator: Int = 16): String =
        UnitFormat.fractionalInches(inches, fractionDenominator)

    /** Picks a human-friendly unit for the magnitude in the given system. */
    fun formatAuto(system: UnitSystem): String {
        val a = abs(meters)
        return when (system) {
            UnitSystem.METRIC -> when {
                a < 0.01 -> format(LengthUnit.MILLIMETER, 1)
                a < 1.0 -> format(LengthUnit.CENTIMETER, 1)
                a < 1000.0 -> format(LengthUnit.METER, 2)
                else -> "${UnitFormat.decimal(meters / 1000.0, 2)} km"
            }
            UnitSystem.IMPERIAL -> if (a < LengthUnit.FOOT.meters) formatInches(16) else formatFeetInches(8)
        }
    }

    override fun toString(): String = "${meters}m"

    companion object {
        val ZERO = Length(0.0)
        fun ofMillimeters(v: Double) = Length(v / 1000.0)
        fun ofCentimeters(v: Double) = Length(v / 100.0)
        fun ofMeters(v: Double) = Length(v)
        fun ofInches(v: Double) = Length(v * LengthUnit.INCH.meters)
        fun ofFeet(v: Double) = Length(v * LengthUnit.FOOT.meters)
        fun ofFeetInches(feet: Int, inches: Double) = ofInches(feet * 12.0 + inches)
        fun of(value: Double, unit: LengthUnit) = Length(value * unit.meters)
    }
}

/** An area, stored in square meters. */
@JvmInline
value class Area(val squareMeters: Double) : Comparable<Area> {
    val squareMillimeters: Double get() = squareMeters * 1e6
    val squareCentimeters: Double get() = squareMeters * 1e4

    fun to(unit: AreaUnit): Double = squareMeters / unit.squareMeters

    operator fun plus(o: Area) = Area(squareMeters + o.squareMeters)
    operator fun minus(o: Area) = Area(squareMeters - o.squareMeters)
    operator fun times(s: Double) = Area(squareMeters * s)
    override fun compareTo(other: Area): Int = squareMeters.compareTo(other.squareMeters)

    fun format(unit: AreaUnit, decimals: Int = 1): String =
        "${UnitFormat.decimal(to(unit), decimals)} ${unit.symbol}"

    fun formatAuto(system: UnitSystem): String {
        val a = abs(squareMeters)
        return when (system) {
            UnitSystem.METRIC -> when {
                a < 1e-4 -> format(AreaUnit.SQUARE_MILLIMETER, 0)
                a < 1.0 -> format(AreaUnit.SQUARE_CENTIMETER, 1)
                else -> format(AreaUnit.SQUARE_METER, 2)
            }
            UnitSystem.IMPERIAL ->
                if (a < AreaUnit.SQUARE_FOOT.squareMeters) format(AreaUnit.SQUARE_INCH, 1)
                else format(AreaUnit.SQUARE_FOOT, 2)
        }
    }

    override fun toString(): String = "${squareMeters}m²"

    companion object {
        fun ofSquareMillimeters(v: Double) = Area(v * 1e-6)
        fun of(value: Double, unit: AreaUnit) = Area(value * unit.squareMeters)
    }
}

/** Locale-independent number formatting (always '.', HALF_UP on the shortest decimal representation). */
object UnitFormat {
    fun decimal(value: Double, decimals: Int): String {
        require(decimals >= 0) { "decimals must be >= 0" }
        if (value.isNaN()) return "NaN"
        if (value.isInfinite()) return if (value > 0) "∞" else "-∞"
        val bd = BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP)
        val s = bd.toPlainString()
        return if (bd.signum() == 0 && s.startsWith("-")) s.substring(1) else s
    }

    fun feetInches(totalInches: Double, fractionDenominator: Int = 8): String {
        val den = checkDenominator(fractionDenominator)
        val neg = totalInches < 0
        val units = (abs(totalInches) * den).roundToLong()
        val perFoot = 12L * den
        val feet = units / perFoot
        val rem = units % perFoot
        val sign = if (neg && units != 0L) "-" else ""
        if (feet == 0L) return sign + inchString(rem, den)
        return "$sign$feet' ${inchString(rem, den)}"
    }

    fun fractionalInches(totalInches: Double, fractionDenominator: Int = 16): String {
        val den = checkDenominator(fractionDenominator)
        val units = (abs(totalInches) * den).roundToLong()
        val sign = if (totalInches < 0 && units != 0L) "-" else ""
        return sign + inchString(units, den)
    }

    private fun checkDenominator(d: Int): Int {
        require(d >= 1 && (d and (d - 1)) == 0) { "fraction denominator must be a power of two, was $d" }
        return d
    }

    /** [units] is in 1/[den] inch. */
    private fun inchString(units: Long, den: Int): String {
        val whole = units / den
        var num = units % den
        var d = den.toLong()
        if (num == 0L) return "$whole\""
        while (num % 2 == 0L) { num /= 2; d /= 2 }
        return if (whole == 0L) "$num/$d\"" else "$whole $num/$d\""
    }
}
