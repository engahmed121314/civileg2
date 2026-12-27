// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.ElectrodeType
import kotlin.math.max
import kotlin.math.min

/**
 * Joint type of a fillet-welded connection: the input chapter 9 needs to decide the length rules.
 *
 * 9.6.3 f limits the effective length of a fillet weld loaded by forces parallel to the weld to 70 s and gives the
 * reduction beta of Eq 9.6 for lap joints longer than that. 9.6.3 g states that there is no length limitation for
 * beam-to-column connections or for the flange-to-web weld of a welded built-up plate girder.
 */
enum class EcpWeldJoint(val displayName: String, val lengthLimited: Boolean) {
    LAP("Lap joint", true),
    BEAM_TO_COLUMN("Beam to column", false),
    FLANGE_TO_WEB("Flange to web", false)
}

/**
 * Fillet weld rules of ECP 205 LRFD (Structural Welding, chapter 9), as printed. Lengths in mm, stresses in MPa.
 *
 * Design strength per unit length, Eq 9.7: 0.7 s (0.4 Fu), s the leg and Fu the ultimate strength of the base metal.
 * The product is carried as printed: no second factor is applied on top of it, and no factor is renamed here.
 */
object EcpFilletWeld {
    /** One tonne-force per cm2 in MPa; the tables of the code print strengths in t/cm2. */
    const val T_PER_CM2_TO_MPA = 98.0665

    /** Eq 9.7, N per mm: 0.7 s (0.4 Fu). */
    fun strengthNPerMm(legMm: Double, fuMpa: Double): Double = 0.7 * legMm * (0.4 * fuMpa)

    /** 9.6.4.2: effective length is the overall length minus twice the weld size. */
    fun effectiveLengthMm(overallMm: Double, legMm: Double): Double = overallMm - 2.0 * legMm

    /** Eq 9.6, beta = 1.2 - 0.2 L / (70 s), for a lap joint longer than 70 s; 1 for the joints 9.6.3 g exempts. */
    fun beta(joint: EcpWeldJoint, overallMm: Double, legMm: Double): Double =
        if (!joint.lengthLimited || overallMm <= 70.0 * legMm) 1.0
        else min(1.0, 1.2 - 0.2 * overallMm / (70.0 * legMm))

    /** Eq 9.6 read as a lap joint, for a caller that does not ask the joint type. */
    fun beta(overallMm: Double, legMm: Double): Double = beta(EcpWeldJoint.LAP, overallMm, legMm)

    /** Table 9.6, read on the thicker part joined: to 6 mm 4, over 6 to 12 mm 5, over 12 to 18 mm 6, over 18 mm 8. */
    fun minSizeMm(thickerPartMm: Double): Double = when {
        thickerPartMm <= 6.0 -> 4.0
        thickerPartMm <= 12.0 -> 5.0
        thickerPartMm <= 18.0 -> 6.0
        else -> 8.0
    }

    /** 9.6.3 c, read on the thinner connected part: not over t under 6 mm, not over t - 1.5 mm from 6 mm. */
    fun maxSizeMm(thinnerPartMm: Double): Double = if (thinnerPartMm < 6.0) thinnerPartMm else thinnerPartMm - 1.5

    /**
     * Table 9.6 minimum size for the thicker part joined, when the leg entered is below it; null when the leg is
     * admissible. Every surface that prints a weld capacity asks this, so the refusal reads the same everywhere.
     */
    fun refusedMinimumSize(legMm: Double, thickerPartMm: Double): Double? =
        minSizeMm(thickerPartMm).takeIf { legMm < it }

    /** 9.6.3 d: effective length for strength is not less than 4 s or 50 mm, whichever is largest. */
    fun minEffectiveLengthMm(legMm: Double): Double = max(4.0 * legMm, 50.0)

    /**
     * Table 9.2, minimum tensile strength of the matching weld metal in MPa, for a base metal of [baseMetalFuMpa].
     *
     * The table groups the base metals by their printed tensile band: St 37 3.40-3.70 t/cm2 matches a deposit of
     * 4.15 t/cm2, while St 44 4.10-4.40 and St 52 4.90-5.20 both match 4.80 t/cm2. The entered Fu takes the weakest
     * band that reaches it; a Fu above the table's top band is matched at the St 52 value.
     */
    fun matchingDepositTensileMpa(baseMetalFuMpa: Double): Double {
        require(baseMetalFuMpa > 0.0) { "base metal Fu must be positive" }
        return if (baseMetalFuMpa / T_PER_CM2_TO_MPA <= 3.70) 4.15 * T_PER_CM2_TO_MPA else 4.80 * T_PER_CM2_TO_MPA
    }

    /** 9.6.4.1: weld metal below the matching weld metal is not allowed; one strength level greater may be used. */
    fun fillerMetalMatches(electrodeType: ElectrodeType, baseMetalFuMpa: Double): Boolean =
        electrodeType.tensileStrength >= matchingDepositTensileMpa(baseMetalFuMpa)

    /**
     * The one switch on how 9.6.3 f is read, kept in one place so the reading can change in a single line.
     *
     * The print caps the effective length of a weld loaded by forces parallel to the weld at 70 s, and then gives beta of
     * Eq 9.6 for lap joints longer than 70 s. This code applies beta to the actual effective length (false). Setting this
     * to true caps the length at 70 s and drops beta instead, which is the stricter of the two readings.
     */
    const val CAP_LENGTH_AT_70_S_FOR_LAP = false

    /** The effective length used for strength and the beta that goes with it, in one place (9.6.3 f, g, Eq 9.6). */
    fun lengthForStrength(joint: EcpWeldJoint, overallMm: Double, legMm: Double): Pair<Double, Double> {
        val eff = effectiveLengthMm(overallMm, legMm)
        if (!joint.lengthLimited) return eff to 1.0
        return if (CAP_LENGTH_AT_70_S_FOR_LAP) min(eff, 70.0 * legMm) to 1.0
        else eff to beta(EcpWeldJoint.LAP, overallMm, legMm)
    }

    /** Design strength of one weld line in kN: Eq 9.7 times the effective length, reduced by beta (Eq 9.6). */
    fun designStrengthKn(
        legMm: Double,
        overallMm: Double,
        fuMpa: Double,
        joint: EcpWeldJoint = EcpWeldJoint.LAP
    ): Double {
        require(legMm > 0.0 && overallMm > 0.0 && fuMpa > 0.0) { "weld size, length and base metal Fu must be positive" }
        require(effectiveLengthMm(overallMm, legMm) > 0.0) { "weld length must exceed twice the weld size" }
        val (eff, b) = lengthForStrength(joint, overallMm, legMm)
        return strengthNPerMm(legMm, fuMpa) * eff * b / 1000.0
    }
}
