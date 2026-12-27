// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
    const val MIN_BARS_AS_PER_M = 565.4867

    /**
     * 8 phi 10 per metre, 8 x pi x 10^2 / 4 = 628.32 mm2/m: the alternative bar minimum 6-7-1 item 2 permits on a strip
     * footing. The printed sentence (ECP 203-2025 6-7-1 item 2) reads "and a minimum of five 12 mm bars per
     * metre, and for strip footings eight 10 mm bars may be used". It is a second permitted bar minimum, tied to the bar
     * placed - five 12 mm bars per metre, or eight 10 mm ones - not a test of whether a 12 mm bar fits the section. It
     * does not lower the section-area ratio, which item 2 states separately on Ac with no strip exception, so it replaces
     * the BAR floor only, and only on a strip footing that places a 10 mm bar.
     */
    const val MIN_BARS_AS_PER_M_STRIP_10MM = 628.3185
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

    /**
     * ECP 203 section 7-3-3-1, chapter 7 detailing.
     * The clause asks for CLEAR distances, and its figures label them a, b and c:
     *  - b, between adjacent bars in a layer for single bars: the greater of the largest bar diameter, the equivalent
     *    bundle diameter, and 1.5 x the nominal maximum aggregate;
     *  - a, between layers for single bars and between bundles for bundled bars: the greater of the equivalent bundle
     *    diameter, 1.5 x the nominal maximum aggregate, and the nominal maximum aggregate + 15 mm;
     *  - c, the cover.
     * A footing mat is single bars in a layer, so b governs bar to bar and a governs the gap between layers. The two
     * are not interchangeable: applying a to bar-to-bar spacing asks 15 mm more than the clause does and would widen
     * a footing that the code allows.
     *
     * Which gap each letter measures is settled by the chapter's own two figures. Figure 7-2-(a), for single bars, puts
     * b on every horizontal gap between adjacent bars along a face, a on the vertical gap between the corner bar and the
     * bar above it, and c on the cover; figure 7-2-(b), for bundles, puts a between two bundles and b between bundle
     * rows. So for a single-bar layer - a footing mat and a beam layer alike - the bar-to-bar distance is b, and a is a
     * gap between layers. Read at 320 dpi on the copy held. Where that copy is small: the rotated vertical labels in
     * figure 7-2-(a) are not crisp enough to swear which of a and b sits on the middle vertical gap between two single
     * bars. It does not touch the bar-to-bar reading, which is b on every horizontal gap in that figure.
     *
     * There is deliberately no default for maxAggregateMm. The nominal maximum aggregate is a property of the mix the
     * user is placing, not something this app may assume: a fabricated value here would produce a spacing that looks
     * checked and is not. A caller that does not have the number must not call these functions.
     */
    fun clearSpacingBarToBarMm(
        largestBarDiameterMm: Double,
        equivalentBundleDiameterMm: Double,
        maxAggregateMm: Double
    ): Double = max(max(largestBarDiameterMm, equivalentBundleDiameterMm), 1.5 * maxAggregateMm)

    fun clearSpacingBetweenLayersMm(equivalentBundleDiameterMm: Double, maxAggregateMm: Double): Double =
        max(max(equivalentBundleDiameterMm, 1.5 * maxAggregateMm), maxAggregateMm + 15.0)

    /** The bar-to-bar floor expressed on centres, which is the quantity the footing engines hold a spacing against. */
    fun minCentresBarToBarMm(
        barDiameterMm: Double,
        equivalentBundleDiameterMm: Double,
        maxAggregateMm: Double
    ): Double = clearSpacingBarToBarMm(barDiameterMm, equivalentBundleDiameterMm, maxAggregateMm) + barDiameterMm

    /** Minimum steel (mm2) for a strip of width b (mm) in a footing of thickness t (mm): the larger of the section-area
     *  ratio and the bar floor - five 12 mm bars per metre, or eight 10 mm bars per metre where a strip footing places a
     *  10 mm bar ([stripFooting] and [placedBarDiameterMm]). The ratio is the same on every footing:
     *  item 2's strip alternative reaches the bar floor and nothing else. */
    fun minSteelMm2(
        fcu: Double,
        fy: Double,
        bMm: Double,
        tMm: Double,
        stripFooting: Boolean = false,
        placedBarDiameterMm: Double = 12.0
    ): Double {
        val barFloor = if (stripFooting && placedBarDiameterMm <= 10.0) MIN_BARS_AS_PER_M_STRIP_10MM
                       else MIN_BARS_AS_PER_M
        return max(minSteelSectionRatio(fcu, fy) * bMm * tMm, barFloor * bMm / 1000.0)
    }
}
