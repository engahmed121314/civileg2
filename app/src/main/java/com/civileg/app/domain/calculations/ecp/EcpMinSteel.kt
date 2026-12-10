package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Minimum flexural steel for ECP 203-2025, in one place for the beam, slab and stair engines.
 * Read from the supplied scan (/downloads/file-6f2d5588.pdf); printed page numbers are the code's.
 */
object EcpMinSteel {

    /**
     * The plain-bar grade of clause 2-5-2-1, 240 N/mm2: at or below it the 0.25 per cent floor applies.
     *
     * Named rather than written into each condition, because a screen that says "0.25% mild" has to agree with the
     * ratio the engine used. When this number was written twice, the stair page showed 280 while the function
     * switched at 240, so on a 280 MPa bar the sheet named a floor the design had not used.
     */
    const val MILD_STEEL_MAX_FY = 240.0

    /**
     * Percentage floors, ECP 203-2025 4-2-1-2-4-ح item 1: 0.25% for ordinary mild
     * steel; for high-grade ribbed steel 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40, linearly
     * between. The steel class is taken from fy (<= 240 MPa = the plain-bar grade of clause 2-5-2-1),
     * which is the app's existing convention; the code distinguishes the steel type, not fy.
     */
    fun floorRatio(fcu: Double, fy: Double): Double =
        if (fy <= MILD_STEEL_MAX_FY) 0.0025
        else 0.0015 + (0.0018 - 0.0015) * ((fcu - 30.0).coerceIn(0.0, 10.0) / 10.0)

    /**
     * Eq 4-9: mu_min = 0.225 sqrt(fcu)/fy, not less than 1.1/fy, on b x d.
     *
     * The equation and nothing else. The percentage floors of the same clause are measured on Ac = b x h, so they are
     * applied by [floorRatio] where Ac is known, in [governingSteel], and never folded in here: folded in, the floor was
     * computed on one area and applied on another inside a single max, which reads as one expression and hides it.
     */
    fun ratioEq49(fcu: Double, fy: Double): Double =
        max(0.225 * sqrt(fcu) / fy, 1.1 / fy)

    /**
     * Slabs and stairs, ECP 203-2025 6-2-1-2-3 item 1: the main-direction ratio is not
     * less than 0.6/fy of the actual concrete area Ac, and not less than 0.25% of Ac for ordinary mild
     * steel or, for high-grade ribbed steel, 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40.
     * Item 3 of 4-2-1-2-4 makes the slab minimum the ratio of 4-2-1-2-4-3 for
     * one-way slabs, i.e. this clause's floors rather than Eq 4-9.
     */
    fun ratioSlab(fcu: Double, fy: Double): Double = max(0.6 / fy, floorRatio(fcu, fy))

    /** The Eq [4-9] area on b x d. It is one term of the rule, not the minimum: [governingSteel] is the rule. */
    fun beamArea(fcu: Double, fy: Double, b: Double, d: Double): Double = ratioEq49(fcu, fy) * b * d

    /**
     * The steel that governs a section in flexure, from ECP 203-2025 4-2-1-2-4-ح item 1 - the rule stated once, for
     * every page that applies a minimum.
     *
     * The item is not a floor. Read in order it says: where the computed reinforcement ratio for the flexural moment
     * is less than the value of Eq [4-9], the minimum reinforcement ratio shall be taken as 30 per cent above that
     * computed ratio, provided the increased ratio does not exceed the value of Eq [4-9]; and the section's
     * reinforcement ratio shall not fall below the percentage floors that follow, which the print measures on the
     * actual concrete area Ac. So the steel is
     *
     *   max( min(1.30 x As,required, Eq [4-9] area)   when As,required is below the Eq [4-9] area,
     *        As,required otherwise,
     *        floor ratio x Ac )
     *
     * The basis, which the print does not name and item 1 settles by consistency rather than by naming an area: the
     * comparison in that item is between the computed ratio and the Eq [4-9] value, and the computed ratio is
     * As,required/(b d), so both sides of that one comparison are the same quantity on the same base and the Eq [4-9]
     * area is taken on b x d. The percentage floors are a separate sentence and name Ac = b x h in so many words.
     *
     * @param asRequired the steel the flexural design needs, before any minimum.
     * @param floorRatio the percentage floor, on Ac. The default is this clause's; a caller whose member is governed by
     *   another clause's floor (the joist rules read the steel class rather than fy) passes its own, so the shape of
     *   the rule is shared while the floor it applies stays that member's.
     * @param acArea Ac, the concrete section area the floor is a percentage of. The default is b x h; a section whose
     *   concrete is not a rectangle over its full depth passes its own, so the percentage is taken on the area the
     *   member actually has and not on a smaller one.
     */
    fun governingSteel(
        fcu: Double, fy: Double, b: Double, h: Double, d: Double, asRequired: Double,
        floorRatio: Double = floorRatio(fcu, fy),
        acArea: Double = b * h
    ): Double {
        val equationArea = beamArea(fcu, fy, b, d)
        val demandAlternative = if (asRequired < equationArea) minOf(1.3 * asRequired, equationArea) else asRequired
        return max(demandAlternative, floorRatio * acArea)
    }

    /**
     * The note a page prints when the minimum governed, so both pages say it the same way and neither announces a ratio
     * it did not use. Which of the two branches fired is the whole point: the 1.30 with the Eq [4-9] cap, or the floor.
     */
    fun governingSteelNote(
        fcu: Double, fy: Double, b: Double, h: Double, d: Double, asRequired: Double,
        floorRatio: Double = floorRatio(fcu, fy),
        acArea: Double = b * h,
        acLabel: String = "b x h"
    ): String {
        val equationArea = beamArea(fcu, fy, b, d)
        val demandAlternative = if (asRequired < equationArea) minOf(1.3 * asRequired, equationArea) else asRequired
        val floorArea = floorRatio * acArea
        return if (floorArea > demandAlternative) {
            "Minimum reinforcement applied: the percentage floor governs, rho = ${"%.3f".format(floorRatio * 100)}% of " +
                "Ac = $acLabel = ${"%.0f".format(acArea)} mm², As = ${"%.0f".format(floorArea)} mm²"
        } else {
            "Minimum reinforcement applied: 1.30 x the computed steel, capped by Eq 4-9, As = " +
                "${"%.0f".format(demandAlternative)} mm² (computed ${"%.0f".format(asRequired)} mm², " +
                "Eq 4-9 ${"%.0f".format(equationArea)} mm²)"
        }
    }

    /** As,min for a slab on the actual concrete area b x h (6-2-1-2-3). */
    fun slabArea(fcu: Double, fy: Double, b: Double, h: Double): Double = ratioSlab(fcu, fy) * b * h
}
