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
     * Slabs and stairs, ECP 203-2025 6-2-1-3-2 item 1: the main-direction ratio is not
     * less than 0.6/fy of the actual concrete area Ac, and not less than 0.25% of Ac for ordinary mild
     * steel or, for high-grade ribbed steel, 0.15% at fcu <= 30 N/mm2 and 0.18% at fcu >= 40.
     * Item 3 of 4-2-1-2-4 makes the slab minimum the ratio of 4-2-1-2-4-3 for
     * one-way slabs, i.e. this clause's floors rather than Eq 4-9.
     */
    fun ratioSlab(fcu: Double, fy: Double): Double = max(0.6 / fy, floorRatio(fcu, fy))

    /**
     * As,min for a beam section: Eq 4-9 on b x d, and the clause's percentage floor on the actual concrete area b x h.
     *
     * 4-2-1-2-4 states the floor as a share of Ac, the gross section. Folding it into [ratioEq49] and multiplying by
     * b x d applied a gross-area rule to an effective depth, so wherever the floor governed the minimum came out short
     * by h/d. The two terms are therefore kept apart here and the gross depth is a parameter: Eq 4-9 is a flexural
     * ratio on the effective section, the floor is a percentage of the concrete that is actually there.
     */
    fun beamArea(fcu: Double, fy: Double, b: Double, d: Double, h: Double): Double =
        max(eq49(fcu, fy) * b * d, floorRatio(fcu, fy) * b * h)

    /** As,min for a slab on the actual concrete area b x h (6-2-1-3-2). */
    fun slabArea(fcu: Double, fy: Double, b: Double, h: Double): Double = ratioSlab(fcu, fy) * b * h
}
