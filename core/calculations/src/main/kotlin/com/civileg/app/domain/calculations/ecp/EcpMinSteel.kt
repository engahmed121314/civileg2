package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Minimum flexural steel for ECP 203-2025, in one place for every engine that applies it.
 *
 * The rule lives in the core module so that the frame engines, whose code provisions sit in
 * `com.civileg.app.domain.entities`, can read the same definition as the ECP engines; the package is
 * unchanged, so every existing call site still resolves without an import.
 */
object EcpMinSteel {

    /** The plain-bar grade boundary of ECP 203-2025 clause 2-5-2-1: fy at or below 240 MPa is ordinary mild steel. */
    const val MILD_STEEL_MAX_FY = 240.0

    /**
     * The percentage floors of ECP 203-2025 4-2-1-2-ح item 1: 0.25% for ordinary mild steel;
     * for high-grade ribbed steel 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40, linearly between.
     * The clause states them as a share of the actual concrete area Ac, which is why the engines that
     * read a floor against b x h pass Ac and the ones that read it against b x d pass that area.
     *
     * The steel class is taken from fy (<= 240 MPa = the plain-bar grade of clause 2-5-2-1), which is
     * the app's existing convention; the code distinguishes the steel type, not fy.
     */
    fun floorRatio(fcu: Double, fy: Double): Double =
        if (fy <= MILD_STEEL_MAX_FY) 0.0025
        else 0.0015 + (0.0018 - 0.0015) * ((fcu - 30.0).coerceIn(0.0, 10.0) / 10.0)

    /**
     * Eq 4-9 on its own: mu_min = 0.225 sqrt(fcu)/fy, not less than 1.1/fy.
     *
     * Read this one where the floors are applied separately (a beam's gross area Ac against b x d) or
     * where item 1's 1.3 x calculated relief is capped by the Eq 4-9 value: capping that relief at the
     * floors instead would apply a limit the clause does not put there.
     */
    fun eq49(fcu: Double, fy: Double): Double =
        max(0.225 * sqrt(fcu) / fy, 1.1 / fy)

    /**
     * Eq 4-9 with the clause's percentage floors folded in, for a section whose minimum is read as a
     * single ratio on b x d.
     */
    fun ratioEq49(fcu: Double, fy: Double): Double =
        max(eq49(fcu, fy), floorRatio(fcu, fy))

    /**
     * Slabs and stairs, ECP 203-2025 6-2-1-2-3 item 1: the main-direction ratio is not
     * less than 0.6/fy of the actual concrete area Ac, and not less than 0.25% of Ac for ordinary mild
     * steel or, for high-grade ribbed steel, 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40.
     * Item 3 of 4-2-1-2-4 sends slabs to the ratios of 6-2-1-3 and 4-2-1-2-3, so the slab minimum is this clause's
     * floors rather than Eq 4-9, and 6-2-1-2-3 is the item that states them.
     */
    fun ratioSlab(fcu: Double, fy: Double): Double = max(0.6 / fy, floorRatio(fcu, fy))

    /**
     * The minimum steel for a section in bending, ECP 203-2025 4-2-1-2-4 item 1, as the clause states it.
     *
     * Eq 4-9 on b x d is a THRESHOLD, not the minimum. Where the calculated steel is below it, the minimum ratio in
     * the section is 30 per cent greater than the CALCULATED ratio, "on condition that that ratio, after the increase,
     * does not exceed the value given in Eq 4-9" - the cap is a condition inside the same sentence as the relief, not a
     * separate rule. Where the calculated steel is at or above the threshold, the threshold does not bite at all.
     *
     * The percentage floors are a separate minimum, stated on the actual concrete area Ac; [depth] is the area the
     * caller reads them on (b x h for a beam that knows its gross depth, b x d where it does not), and they take no
     * relief: they are a floor under the answer, not a threshold over it.
     *
     * Reading Eq 4-9 as the minimum over-reinforces wherever the calculated steel is light, and reading 1.3 x the
     * threshold instead of 1.3 x the calculated value is the same mistake in smaller print. Neither under-reinforces,
     * which is why no check catches it: the bar count is simply larger and nobody looks.
     */
    fun minimumArea(
        calculated: Double,
        b: Double,
        d: Double,
        depth: Double,
        fcu: Double,
        fy: Double
    ): Double {
        val eq49Area = eq49(fcu, fy) * b * d
        val floorArea = floorRatio(fcu, fy) * b * depth
        val relief = if (calculated < eq49Area) minOf(eq49Area, 1.3 * calculated) else 0.0
        return max(relief, floorArea)
    }

    /** As,min for a beam section on b x d (Eq 4-9). */
    fun beamArea(fcu: Double, fy: Double, b: Double, d: Double): Double = ratioEq49(fcu, fy) * b * d

    /** As,min for a slab on the actual concrete area b x h, ECP 203-2025 6-2-1-2-3 item 1. */
    fun slabArea(fcu: Double, fy: Double, b: Double, h: Double): Double = ratioSlab(fcu, fy) * b * h
}
