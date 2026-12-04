package com.realworldmagic.core.measure

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class ReferenceShape { RECTANGLE, CIRCLE }

/**
 * Everyday objects with standardized dimensions, usable as scale references.
 * For rectangles [widthMm] x [heightMm] is the nominal (portrait-agnostic) size; for circles both equal the diameter.
 */
enum class ReferenceObject(
    val displayName: String,
    val shape: ReferenceShape,
    val widthMm: Double,
    val heightMm: Double,
) {
    // Cards (ISO/IEC 7810)
    CREDIT_CARD("Credit / ID card (ISO/IEC 7810 ID-1)", ReferenceShape.RECTANGLE, 85.60, 53.98),
    ID_2_CARD("ID-2 card (ISO/IEC 7810)", ReferenceShape.RECTANGLE, 105.0, 74.0),
    PASSPORT_PAGE("Passport page (ISO/IEC 7810 ID-3)", ReferenceShape.RECTANGLE, 125.0, 88.0),
    BUSINESS_CARD_US("Business card (US)", ReferenceShape.RECTANGLE, 88.9, 50.8),
    BUSINESS_CARD_EU("Business card (EU)", ReferenceShape.RECTANGLE, 85.0, 55.0),

    // Paper
    A3_PAPER("A3 paper", ReferenceShape.RECTANGLE, 297.0, 420.0),
    A4_PAPER("A4 paper", ReferenceShape.RECTANGLE, 210.0, 297.0),
    A5_PAPER("A5 paper", ReferenceShape.RECTANGLE, 148.0, 210.0),
    US_LETTER("US Letter paper", ReferenceShape.RECTANGLE, 215.9, 279.4),
    US_LEGAL("US Legal paper", ReferenceShape.RECTANGLE, 215.9, 355.6),
    US_DOLLAR_BILL("US banknote", ReferenceShape.RECTANGLE, 156.0, 66.3),

    // Coins and discs
    US_PENNY("US 1¢ coin", ReferenceShape.CIRCLE, 19.05, 19.05),
    US_NICKEL("US 5¢ coin", ReferenceShape.CIRCLE, 21.21, 21.21),
    US_DIME("US 10¢ coin", ReferenceShape.CIRCLE, 17.91, 17.91),
    US_QUARTER("US 25¢ coin", ReferenceShape.CIRCLE, 24.26, 24.26),
    EURO_1_CENT("1 euro cent", ReferenceShape.CIRCLE, 16.25, 16.25),
    EURO_10_CENT("10 euro cent", ReferenceShape.CIRCLE, 19.75, 19.75),
    EURO_50_CENT("50 euro cent", ReferenceShape.CIRCLE, 24.25, 24.25),
    EURO_1("1 euro coin", ReferenceShape.CIRCLE, 23.25, 23.25),
    EURO_2("2 euro coin", ReferenceShape.CIRCLE, 25.75, 25.75),
    UK_1_PENNY("UK 1p coin", ReferenceShape.CIRCLE, 20.3, 20.3),
    UK_2_PENCE("UK 2p coin", ReferenceShape.CIRCLE, 25.9, 25.9),
    INDIA_10_RUPEE("Indian ₹10 coin", ReferenceShape.CIRCLE, 27.0, 27.0),
    CANADA_1_DOLLAR("Canadian \$1 coin (loonie)", ReferenceShape.CIRCLE, 26.5, 26.5),
    COMPACT_DISC("CD / DVD", ReferenceShape.CIRCLE, 120.0, 120.0),
    ;

    val isCircle: Boolean get() = shape == ReferenceShape.CIRCLE
    val diameterMm: Double get() = widthMm
    val longSideMm: Double get() = max(widthMm, heightMm)
    val shortSideMm: Double get() = min(widthMm, heightMm)
    /** long / short (>= 1). */
    val aspectRatio: Double get() = longSideMm / shortSideMm

    companion object {
        val rectangles: List<ReferenceObject> get() = entries.filter { it.shape == ReferenceShape.RECTANGLE }
        val circles: List<ReferenceObject> get() = entries.filter { it.shape == ReferenceShape.CIRCLE }

        /** Rectangle reference whose aspect ratio (orientation-free) is closest to [aspect]. */
        fun closestRectangle(aspect: Double): ReferenceObject {
            val a = if (aspect < 1.0) 1.0 / aspect else aspect
            return rectangles.minBy { abs(it.aspectRatio - a) }
        }
    }
}
