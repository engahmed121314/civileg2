package com.civileg.app.domain.calculations.ecp

import kotlin.math.ceil
import kotlin.math.max

/**
 * Mandatory footing rules of ECP 203-2025 section 6-7-1 "General considerations" (printed, read at 220 dpi):
 *  - item 2: minimum steel on the full section Ac = b*t: 0.25% for ordinary mild steel; 0.15% for high-grade deformed bars with fcu <= 30 MPa,
 *    0.18% for fcu >= 40 MPa, linear in between; and at least 5 bars of 12 mm per metre (10 mm bars allowed for strip footings), 5*pi*12^2/4 = 565.49 mm2/m.
 *  - item 5: thickness of isolated or connected footings at least 300 mm (pile caps 400 mm), and in both cases not less than the smaller column dimension.
 * Mild steel is read as fy <= 240 N/mm2 (the ordinary smooth bar grade the same page names in the beam clause 4-2-2-1-6).
 */
object ECP2025FootingRules {
    const val MIN_BARS_AS_PER_M = 565.4867 // 5 phi 12/m: equal to the printed count-and-diameter rule only while the
    // footing page's bar list starts at 12 mm (ECPFooting.selectBarDiameter); widen it to 10 mm and this area floor
    // passes schedules the sentence refuses, so the floor would then have to count bars at the printed diameter.
    const val MIN_THICKNESS_MM = 300.0
    const val MIN_PILE_CAP_THICKNESS_MM = 400.0

    /** Minimum steel ratio on the full section b*t. */
    fun minSteelSectionRatio(fcu: Double, fy: Double): Double = when {
        fy <= 240.0 -> 0.0025
        fcu <= 30.0 -> 0.0015
        fcu >= 40.0 -> 0.0018
        else -> 0.0015 + 0.0003 * (fcu - 30.0) / 10.0
    }

    /** Smallest allowed thickness for the given smaller column dimension (mm), before rounding. */
    fun minThickness(smallerColumnDimension: Double): Double = max(MIN_THICKNESS_MM, smallerColumnDimension)

    /** Requested thickness raised to the mandatory minimum, rounded up to a 50 mm step. */
    fun sizedThickness(requested: Double, smallerColumnDimension: Double): Double {
        val minT = minThickness(smallerColumnDimension)
        return if (requested >= minT) requested else ceil(minT / 50.0) * 50.0
    }

    /** Minimum steel (mm2) for a strip of width b (mm) in a footing of thickness t (mm): the larger of the section-area ratio and the 5 phi 12 per metre floor. */
    fun minSteelMm2(fcu: Double, fy: Double, bMm: Double, tMm: Double): Double =
        max(minSteelSectionRatio(fcu, fy) * bMm * tMm, MIN_BARS_AS_PER_M * bMm / 1000.0)
}
