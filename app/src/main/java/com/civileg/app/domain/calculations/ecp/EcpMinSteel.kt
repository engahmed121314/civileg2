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
     * Percentage floors, ECP 203-2025 4-2-1-2-ح item 1: 0.25% for ordinary mild
     * steel; for high-grade ribbed steel 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40, linearly
     * between. The steel class is taken from fy (<= 240 MPa = the plain-bar grade of clause 2-5-2-1),
     * which is the app's existing convention; the code distinguishes the steel type, not fy.
     */
    fun floorRatio(fcu: Double, fy: Double): Double =
        if (fy <= MILD_STEEL_MAX_FY) 0.0025
        else 0.0015 + (0.0018 - 0.0015) * ((fcu - 30.0).coerceIn(0.0, 10.0) / 10.0)

    /**
     * Eq 4-9: mu_min = 0.225 sqrt(fcu)/fy, not less than 1.1/fy, with the percentage
     * floors of the same clause. Used for sections in flexure (beams), on b x d.
     */
    fun ratioEq49(fcu: Double, fy: Double): Double =
        max(max(0.225 * sqrt(fcu) / fy, 1.1 / fy), floorRatio(fcu, fy))

    /**
     * Slabs and stairs, ECP 203-2025 6-2-1-2-3 item 1: the main-direction ratio is not
     * less than 0.6/fy of the actual concrete area Ac, and not less than 0.25% of Ac for ordinary mild
     * steel or, for high-grade ribbed steel, 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40.
     * Item 3 of 4-2-1-2-ح makes the slab minimum, for one-way and two-way slabs
     * alike, the ratio given in 6-2-1-2-3 and 6-2-1-3-4 - this clause's floors rather
     * than Eq 4-9.
     */
    fun ratioSlab(fcu: Double, fy: Double): Double = max(0.6 / fy, floorRatio(fcu, fy))

    /** As,min for a beam section on b x d (Eq 4-9). */
    fun beamArea(fcu: Double, fy: Double, b: Double, d: Double): Double = ratioEq49(fcu, fy) * b * d

    /** As,min for a slab on the actual concrete area b x h (6-2-1-2-3). */
    fun slabArea(fcu: Double, fy: Double, b: Double, h: Double): Double = ratioSlab(fcu, fy) * b * h
}
