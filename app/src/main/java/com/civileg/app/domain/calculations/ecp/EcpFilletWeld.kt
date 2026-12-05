package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.min

/**
 * Fillet weld rules of ECP 205 LRFD (Structural Welding, chapter 9), as printed. Lengths in mm, stresses in MPa.
 *
 * Design strength per unit length, Eq 9.7: 0.7 s (0.4 Fu), s the leg and Fu the ultimate strength of the base metal.
 * The product is carried as printed. The 0.7 is not named here as a resistance factor or as a throat factor, and no
 * second factor is applied on top of it.
 */
object EcpFilletWeld {
    /** One tonne-force per cm2 in MPa; Table 1.1 of the code prints Fu in t/cm2. */
    const val T_PER_CM2_TO_MPA = 98.0665

    /** Eq 9.7, N per mm: 0.7 s (0.4 Fu). */
    fun strengthNPerMm(legMm: Double, fuMpa: Double): Double = 0.7 * legMm * (0.4 * fuMpa)

    /** 9.6.4.2: effective length is the overall length minus twice the weld size. */
    fun effectiveLengthMm(overallMm: Double, legMm: Double): Double = overallMm - 2.0 * legMm

    /** Eq 9.6, beta = 1.2 - 0.2 L / (70 s), L the overall length, for lengths above 70 s; not above 1. */
    fun beta(overallMm: Double, legMm: Double): Double =
        if (overallMm > 70.0 * legMm) min(1.0, 1.2 - 0.2 * overallMm / (70.0 * legMm)) else 1.0

    /** Table 9.6, thickness of the thicker part joined: to 6 mm 4, over 6 to 12 mm 5, over 12 to 18 mm 6, over 18 mm 8. */
    fun minSizeMm(thicknessMm: Double): Double = when {
        thicknessMm <= 6.0 -> 4.0
        thicknessMm <= 12.0 -> 5.0
        thicknessMm <= 18.0 -> 6.0
        else -> 8.0
    }

    /** 9.6.3 c: under 6 mm the size is not over the thickness; from 6 mm it is not over the thickness minus 1.5 mm. */
    fun maxSizeMm(thicknessMm: Double): Double = if (thicknessMm < 6.0) thicknessMm else thicknessMm - 1.5

    /** 9.6.3 d: effective length for strength is not less than 4 s or 50 mm, whichever is largest. */
    fun minEffectiveLengthMm(legMm: Double): Double = max(4.0 * legMm, 50.0)

    /** Design strength of one weld line in kN: Eq 9.7 times the effective length, reduced by beta (Eq 9.6). */
    fun designStrengthKn(legMm: Double, overallMm: Double, fuMpa: Double): Double {
        require(legMm > 0.0 && overallMm > 0.0 && fuMpa > 0.0) { "weld size, length and base metal Fu must be positive" }
        val eff = effectiveLengthMm(overallMm, legMm)
        require(eff > 0.0) { "weld length must exceed twice the weld size" }
        return strengthNPerMm(legMm, fuMpa) * eff * beta(overallMm, legMm) / 1000.0
    }
}
