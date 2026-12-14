package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.InputGuard
import kotlin.math.sqrt

/**
 * SBC 304-CR-18 two-way (punching) shear strength of concrete: the clause in one place.
 *
 * 22.6.5.2 (printed p.183) sends vc to Table 22.6.5.2 (printed p.183), which reads "Least of (a), (b) and (c)":
 *   (a) 0.33 lambda sqrt(f'c)
 *   (b) 0.17 (1 + 2/beta) lambda sqrt(f'c)
 *   (c) 0.083 (2 + alpha_s d / bo) lambda sqrt(f'c)
 * beta is the ratio of the long side to the short side of the column, concentrated load or reaction area, and alpha_s is
 * given by 22.6.5.3 (printed p.177): 40 interior, 30 edge, 20 corner. 22.6.3.1 (printed p.177) caps the sqrt(f'c) used
 * here at 8.3 MPa.
 *
 * (a) is the largest of the three whenever (b) or (c) is smaller, so a check that carries (a) alone reads high: a 300 x 1200
 * column at beta 4 gives (b) 0.255 against (a) 0.33, so the bare term overstates by 29 per cent. Every SBC two-way check
 * therefore routes through this object rather than writing the minOf out again, because that is how one site came to carry
 * a single term while the others carried the clause.
 *
 * The position is required, not defaulted. alpha_s 40 is the most permissive of the three values, so a caller that cannot
 * say which position the column is in passes null and is refused rather than given the benefit of the doubt. beta is
 * required for the same reason: term (b) needs it and no other term implies it.
 */
object SbcPunchingShear {

    /** Two-way shear strength reduction factor, 0.75: the value this path already carried. The SBC clause that sets it
     *  has not been read on the print, so it is cited here without a page and belongs on the printed-codes row. */
    const val PHI_SHEAR = 0.75

    /** 22.6.3.1, printed p.177: the sqrt(f'c) used to calculate vc for two-way shear shall not exceed 8.3 MPa. */
    const val MAX_SQRT_FC_MPA = 8.3

    /**
     * vc for two-way shear, MPa, unfactored: the least of (a), (b) and (c) of Table 22.6.5.2.
     * [lambda] is the lightweight concrete factor (19.2.4), 1.0 for normal weight concrete, which is what this app designs.
     */
    fun vcStress(
        fcPrimeMpa: Double,
        beta: Double?,
        criticalPerimeterMm: Double,
        effectiveDepthMm: Double,
        position: ColumnPosition?,
        lambda: Double = 1.0
    ): Double {
        InputGuard.positive("f'c", fcPrimeMpa)
        InputGuard.positive("bo", criticalPerimeterMm)
        InputGuard.positive("d", effectiveDepthMm)
        val pos = position ?: throw IllegalArgumentException(
            "SBC 304-CR-18 22.6.5.3 gives alpha_s by column position - 40 interior, 30 edge, 20 corner - and this call did " +
                "not state one. 40 is the most permissive of the three, so it is not assumed: a column whose position " +
                "nobody stated gets a refusal, not a pass."
        )
        val b = beta ?: throw IllegalArgumentException(
            "SBC 304-CR-18 Table 22.6.5.2 term (b) needs beta, the ratio of the long side of the column or loaded area to " +
                "the short side, and this call did not state it. Without (b) the least of the three cannot be taken."
        )
        InputGuard.positive("beta", b)
        val rootFc = sqrt(fcPrimeMpa).coerceAtMost(MAX_SQRT_FC_MPA)
        val a = 0.33 * rootFc
        val bTerm = 0.17 * (1.0 + 2.0 / b.coerceAtLeast(1.0)) * rootFc
        val cTerm = 0.083 * (2.0 + pos.aciAlphaS * effectiveDepthMm / criticalPerimeterMm) * rootFc
        return minOf(a, bTerm, cTerm) * lambda
    }

    /** phi vc bo d / 1000: the design punching capacity in kN, from the same clause. */
    fun capacityKn(
        fcPrimeMpa: Double,
        criticalPerimeterMm: Double,
        effectiveDepthMm: Double,
        beta: Double?,
        position: ColumnPosition?,
        lambda: Double = 1.0,
        phi: Double = PHI_SHEAR
    ): Double = phi * vcStress(fcPrimeMpa, beta, criticalPerimeterMm, effectiveDepthMm, position, lambda) *
        criticalPerimeterMm * effectiveDepthMm / 1000.0
}
