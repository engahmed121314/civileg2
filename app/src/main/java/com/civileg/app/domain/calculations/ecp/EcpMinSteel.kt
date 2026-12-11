package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.CodeProvisions
import kotlin.math.max

/**
 * Minimum flexural steel for ECP 203-2025, the entry point the beam, slab and stair engines use.
 *
 * The definition lives in [CodeProvisions], in the core module, because that is the only place both modules can read
 * it from; this object delegates so the callers keep one name and there is one rule behind it.
 */
object EcpMinSteel {

    /** The plain-bar grade of clause 2-5-2-1, held in [CodeProvisions] with the rule it governs. */
    const val MILD_STEEL_MAX_FY = CodeProvisions.MILD_STEEL_MAX_FY

    /** Percentage floors of 4-2-1-2-4-ح item 1. See [CodeProvisions.ecpFloorRatio]. */
    fun floorRatio(fcu: Double, fy: Double): Double = CodeProvisions.ecpFloorRatio(fcu, fy)

    /** Eq 4-9 with the floors. See [CodeProvisions.ecpRhoMinEq49]. */
    fun ratioEq49(fcu: Double, fy: Double): Double = CodeProvisions.ecpRhoMinEq49(fcu, fy)

    /** Slabs and stairs, ECP 203-2025 6-2-1-2-3 item 1: 0.6/fy, and not less than the percentage floor. */
    fun ratioSlab(fcu: Double, fy: Double): Double = max(0.6 / fy, floorRatio(fcu, fy))

    /** As,min for a beam section on b x d (Eq 4-9). */
    fun beamArea(fcu: Double, fy: Double, b: Double, d: Double): Double = ratioEq49(fcu, fy) * b * d

    /** As,min for a slab on the actual concrete area b x h (6-2-1-2-3). */
    fun slabArea(fcu: Double, fy: Double, b: Double, h: Double): Double = ratioSlab(fcu, fy) * b * h
}
