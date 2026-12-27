// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

/**
 * The flexural resistance factor as a function of the tension strain, for nonprestressed concrete members.
 *
 * One rule, in one place, so the sheets and the engines cannot hold two versions of it. Both codes below print the
 * same endpoints - 0.65 at the compression-controlled end (0.75 for spiral members) and 0.90 at the
 * tension-controlled end - and the same lower limit eps_ty = fy / Es. They differ in one place: the strain at which
 * the section becomes tension-controlled.
 *
 *   ACI 318-19, Table 21.2.2: tension-controlled at eps_ty + 0.003.
 *   SBC 304-CR-2018, clause 21.2.2, Table 21.2.2: tension-controlled at a fixed 0.005 for every grade, and clause
 *   21.2.2.1 permits eps_ty = 0.002 for Grade 420. The transition is the older form,
 *   0.65 + 0.25 (eps_t - eps_ty) / (0.005 - eps_ty).
 *
 * At Grade 420 the two codes agree exactly, because 0.002 + 0.003 = 0.005. That agreement is a coincidence and not
 * a shared rule: at Grade 550 the ACI limit is 0.00575 and the SBC limit is 0.005, and at Grade 280 the ACI limit is
 * 0.0044 and the SBC limit is still 0.005. So the code is a parameter of this function and not a constant in it, and
 * the tests that separate the two codes are written on grades where they differ. A test suite written only on
 * Grade 420 cannot tell the two apart, which is how a shared rule goes wrong quietly.
 *
 * The app's label says "ACI 318 (USA)" with no edition, and one string in the app says "ACI 318-14"; the 318-14
 * print has not been read here, so if the app claims 318-14 where a capacity is printed, that claim needs the table
 * read in that edition.
 *
 * Not in this rule, deliberately: SBC clause 21.2.4 on the same table modifies phi for shear to 0.60 and 0.85 in the
 * cases it lists for structures resisting earthquake effects. That is a second factor with its own branch.
 */
object PhiFlexure {

    /** Steel modulus, MPa. eps_ty = fy / Es. */
    const val ES_MPA = 200_000.0

    /** phi at and below the compression-controlled limit. */
    const val PHI_COMPRESSION_CONTROLLED = 0.65

    /** phi for a spiral-reinforced member at the compression-controlled end. */
    const val PHI_COMPRESSION_CONTROLLED_SPIRAL = 0.75

    /** phi at and above the tension-controlled limit. */
    const val PHI_TENSION_CONTROLLED = 0.90

    /** The two code tables this rule can state, named as a code choice rather than as a number. */
    enum class Code {
        /** ACI 318-19 Table 21.2.2: tension-controlled at eps_ty + 0.003. */
        ACI_318_19,

        /** SBC 304-CR-2018 clause 21.2.2 Table 21.2.2: tension-controlled at a fixed 0.005. */
        SBC_304_CR_2018
    }

    /** eps_ty, the strain at which the steel yields: fy / Es. The same limit in both codes. */
    fun yieldStrain(fyMpa: Double): Double = fyMpa / ES_MPA

    /** The strain at which the section becomes tension-controlled, for [code]. */
    fun tensionControlledStrain(fyMpa: Double, code: Code): Double = when (code) {
        Code.ACI_318_19 -> yieldStrain(fyMpa) + 0.003
        Code.SBC_304_CR_2018 -> 0.005
    }

    /**
     * phi for a tension strain [epsilonT] on steel grade [fyMpa] under [code].
     *
     * At or below [yieldStrain] the section is compression-controlled and phi is [PHI_COMPRESSION_CONTROLLED]; at or
     * above [tensionControlledStrain] it is tension-controlled and phi is [PHI_TENSION_CONTROLLED]; between them phi
     * is linear in the strain. A spiral member takes 0.75 at the bottom end and calls this same function with
     * `spiral = true`; it must not grow a second spiral rule beside it, because two copies of a rule is how the
     * sheets ended up with several versions of phi. A strain that is not a number is refused rather than answered.
     */
    fun phi(
        epsilonT: Double,
        fyMpa: Double,
        code: Code,
        spiral: Boolean = false
    ): Double {
        require(epsilonT.isFinite()) { "epsilon_t must be a number, got $epsilonT" }
        require(epsilonT >= 0.0) { "epsilon_t cannot be negative, got $epsilonT" }
        require(fyMpa > 0.0) { "fy must be positive, got $fyMpa" }
        val low = if (spiral) PHI_COMPRESSION_CONTROLLED_SPIRAL else PHI_COMPRESSION_CONTROLLED
        val ey = yieldStrain(fyMpa)
        val tc = tensionControlledStrain(fyMpa, code)
        require(tc > ey) { "the tension-controlled limit $tc must sit above the yield strain $ey for $code" }
        return when {
            epsilonT <= ey -> low
            epsilonT >= tc -> PHI_TENSION_CONTROLLED
            else -> low + (PHI_TENSION_CONTROLLED - low) * (epsilonT - ey) / (tc - ey)
        }
    }

    /** True when [epsilonT] is at or above the tension-controlled limit for [fyMpa] under [code]. */
    fun isTensionControlled(epsilonT: Double, fyMpa: Double, code: Code): Boolean =
        epsilonT.isFinite() && epsilonT >= tensionControlledStrain(fyMpa, code)

    /** True when [epsilonT] is at or below the compression-controlled limit for [fyMpa]. */
    fun isCompressionControlled(epsilonT: Double, fyMpa: Double): Boolean =
        epsilonT.isFinite() && epsilonT <= yieldStrain(fyMpa)
}
