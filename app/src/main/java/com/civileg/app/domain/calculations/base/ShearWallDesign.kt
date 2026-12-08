package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.BoundaryElementType
import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallResult

/**
 * Unified interface for structural shear wall design.
 *
 * Covers:
 *  - Flexural design (wall as column under axial + bending)
 *  - Shear design (Vc + Vs)
 *  - Boundary element requirements (confined end zones)
 *  - Coupling beam design (diagonal or conventional)
 *  - Slenderness check (h/t ratio)
 */
interface ShearWallDesign {

    companion object {
        /**
         * The sentence the page and the sheet print when the horizontal steel was sized without a
         * concrete shear contribution, which happens when no printed rule covers this wall and the
         * fallback does the sizing. It is built here once so the code note and the sheet cannot drift
         * apart: both read this constant. A reader who sees more steel than before is owed the reason,
         * and a number they cannot trace is a number they cannot trust even when it is conservative.
         */
        const val NO_SOURCED_VC_NOTE: String =
            "Horizontal steel on this wall was sized with no concrete shear contribution: nothing in " +
                "this result claims a concrete shear capacity for the wall."
    }

    /**
     * Full shear wall design — main entry point.
     * @param input all design parameters
     * @return complete result including flexure, shear, boundary, coupling, quantities
     */
    fun designWall(input: ShearWallInput): ShearWallResult

    /**
     * Calculate flexural strength: moment capacity (Mn) and axial capacity (Pn).
     * Treats wall as a cantilever column with distributed + concentrated reinforcement.
     *
     * @return Pair<Mn_kN_m, Pn_kN>
     */
    fun calculateFlexuralStrength(input: ShearWallInput): Pair<Double, Double>

    /**
     * Concrete and steel shear capacity of the wall, when the code in force prints one for a wall and
     * the app can source it.
     *
     * Returns null when it cannot: the caller reports the shear row as not assessed and names the
     * reason instead of printing a number nothing supports. null is not zero and not NaN. Zero is a
     * value a code prints, such as a concrete term the clause neglects; a missing value is not a
     * capacity, and a caller that adds them up must not be able to confuse the two.
     *
     * @return Pair<Vc_kN, Vs_kN>, or null when no sourced value exists for this wall
     */
    fun calculateShearStrength(input: ShearWallInput): Pair<Double, Double>?

    /**
     * Design boundary elements when compression zone is large.
     *
     * @return boundary element type and required reinforcement
     */
    fun designBoundaryElements(input: ShearWallInput): Pair<BoundaryElementType, com.civileg.app.domain.RebarResult?>

    /**
     * Design coupling beam for coupled shear walls.
     */
    fun designCouplingBeam(input: ShearWallInput): com.civileg.app.domain.CouplingBeamResult?

    /**
     * Check slenderness: total wall height / thickness ratio.
     * @return Pair<isOk, ratio>
     */
    fun checkSlenderness(input: ShearWallInput): Pair<Boolean, Double>
}
