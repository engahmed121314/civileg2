package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Minimum flexural steel for ECP 203-2025, in one place for the beam, slab and stair engines.
 * Read from the supplied scan (/downloads/file-6f2d5588.pdf); printed page numbers are the code's.
 */
object EcpMinSteel {

    /**
     * Percentage floors, ECP 203-2025 4-2-1-2-4-ح item 1: 0.25% for ordinary mild
     * steel; for high-grade ribbed steel 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40, linearly
     * between. The steel class is taken from fy (<= 240 MPa = the plain-bar grade of clause 2-5-2-1),
     * which is the app's existing convention; the code distinguishes the steel type, not fy.
     */
    fun floorRatio(fcu: Double, fy: Double): Double =
        if (fy <= 240.0) 0.0025
        else 0.0015 + (0.0018 - 0.0015) * ((fcu - 30.0).coerceIn(0.0, 10.0) / 10.0)

    /**
     * Eq 4-9: mu_min = 0.225 sqrt(fcu)/fy, not less than 1.1/fy, with the percentage
     * floors of the same clause. Used for sections in flexure (beams), on b x d.
     */
    fun ratioEq49(fcu: Double, fy: Double): Double =
        max(max(0.225 * sqrt(fcu) / fy, 1.1 / fy), floorRatio(fcu, fy))

    /**
     * Slabs and stairs, ECP 203-2025 6-2-1-3-2 item 1: the main-direction ratio is not
     * less than 0.6/fy of the actual concrete area Ac, and not less than 0.25% of Ac for ordinary mild
     * steel or, for high-grade ribbed steel, 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40.
     * For one-way slabs the minimum is 6-2-1-3-2 item 1 (see [ratioSlab]), which carries the same
     * percentage floors, so the slab path does not take Eq 4-9. (The former cite, 4-2-1-2-4-3, is a
     * clause the 2025 text does not print.)
     */
    fun ratioSlab(fcu: Double, fy: Double): Double = max(0.6 / fy, floorRatio(fcu, fy))

    /**
     * As,min for a beam section, ECP 203-2025 4-2-1-2-4-ح item 1: the larger of Eq 4-9 on b x d and the percentage
     * floor on the actual concrete section Ac. For a beam Ac is the gross b x h, so the floor is taken on b x h
     * (the clause writes the floors "of the actual concrete section Ac"; it does not state the area for Eq 4-9, which
     * stays on b x d as the app has always taken it).
     */
    fun beamArea(fcu: Double, fy: Double, b: Double, d: Double, h: Double): Double =
        max(ratioEq49NoFloor(fcu, fy) * b * d, floorRatio(fcu, fy) * b * h)

    /** Eq 4-9 alone: 0.225 sqrt(fcu)/fy, not less than 1.1/fy, without the percentage floors. */
    fun ratioEq49NoFloor(fcu: Double, fy: Double): Double = max(0.225 * sqrt(fcu) / fy, 1.1 / fy)

    /** As,min for a slab on the actual concrete area b x h (6-2-1-3-2). */
    fun slabArea(fcu: Double, fy: Double, b: Double, h: Double): Double = ratioSlab(fcu, fy) * b * h
}
