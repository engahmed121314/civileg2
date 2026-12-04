package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Minimum flexural steel for ECP 203-2025, in one place for the beam, slab and stair engines.
 * Read from the supplied scan (/downloads/file-6f2d5588.pdf); printed page numbers are the code's.
 */
object EcpMinSteel {

    /**
     * Percentage floors, ECP 203-2025 4-2-1-2-4-c item 1: 0.25% for ordinary mild
     * steel; for high-grade ribbed steel 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40, linearly
     * between. The steel class is taken from fy (<= 280 MPa = mild), which is the app's existing
     * convention; the code distinguishes the steel type, not fy.
     */
    fun floorRatio(fcu: Double, fy: Double): Double =
        if (fy <= 280.0) 0.0025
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
     * Item 3 of 4-2-1-2-4 makes the slab minimum the ratio of 4-2-1-2-4-3 for
     * one-way slabs, i.e. this clause's floors rather than Eq 4-9.
     */
    fun ratioSlab(fcu: Double, fy: Double): Double = max(0.6 / fy, floorRatio(fcu, fy))

    /**
     * As,min for a beam section. Eq 4-9 is a ratio on b x d (mu = As / b d, as in Eq 4-5); the percentage floors of
     * 4-2-1-2-4-ح are a percentage of the actual concrete section Ac, which for a beam is the gross b x h.
     * As a ratio the floor is never above Eq 4-9, but on its own area it can be: the floor wins when
     * floorRatio x h exceeds the Eq 4-9 ratio x d.
     */
    fun beamArea(fcu: Double, fy: Double, b: Double, d: Double, h: Double): Double =
        max(max(0.225 * sqrt(fcu) / fy, 1.1 / fy) * b * d, floorArea(fcu, fy, b, h))

    /** The percentage floors of 4-2-1-2-4-ح item 1 on the actual concrete section Ac = b x h. */
    fun floorArea(fcu: Double, fy: Double, b: Double, h: Double): Double = floorRatio(fcu, fy) * b * h

    /** As,min for a slab on the actual concrete area b x h (6-2-1-3-2). */
    fun slabArea(fcu: Double, fy: Double, b: Double, h: Double): Double = ratioSlab(fcu, fy) * b * h
}
