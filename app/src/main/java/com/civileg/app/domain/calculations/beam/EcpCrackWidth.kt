// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.CrackWidthCheckResult
import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import kotlin.math.sqrt

/**
 * ECP 203 4-3-2 crack width, in the print's own form.
 *
 * The width is the mean strain over the mean spacing, multiplied by the ratio of the maximum to the mean crack
 * spacing:
 *
 *     Wk = beta * s_rm * eps_sm                                  (Eq 4-85)
 *     s_rm = 50 + 0.25 * k1 * k2 * phi / rho_r                   (Eq 4-84)
 *     eps_sm = (fs / Es) * (1 - beta1 * beta2 * (fsr / fs)^2)    (Eq 4-83)
 *
 * The symbols are the print's: phi is the bar diameter, the average where more than one size
 * is used and the equivalent diameter for a bundle (3-7-3); k1 is 0.80 for ribbed bars and 1.60 for plain; k2 is
 * 0.50 in pure bending and 1.00 in pure tension (Eq 4-86); beta1 is 0.80 ribbed and 0.50 plain;
 * beta2 is 1.00 short-term and 0.50 sustained or repeated; beta is 1.70 for a crack opened by load. beta is the
 * ratio of the maximum to the mean spacing, so it multiplies the whole s_rm term; it is not a factor inside it.
 * The factor k of the restraint path does not appear in the equation at all. Whoever builds that path reads the
 * print's 4-69 and 4-70 for three things this load path never needs, and none of them is the two-branch k of the
 * lecture tables:
 *
 *   1. k has three branches, not two: 0.80 where the restraint is intrinsic, 0.80 or 0.50 for a rectangular section
 *      by its height, and 1.00 where the tensile stress comes from extrinsic restraint - a deformation imposed on the
 *      element from outside it, as opposed to the element's own shrinkage or thermal movement.
 *   2. Where the element is stressed by restraint of a dimensional change, beta1 may be taken equal to beta2. The
 *      load path's 0.80 and 1.00 above are not the pair that path uses.
 *   3. The effective tension area is the section width times h_cf, with h_cf 2.5 * (t - d) for a beam and, for a
 *      slab, capped at (t - c)/3 with c measured from the compression side. The beam form is what the code below
 *      implements; the slab cap is not implemented and no slab path calls this object yet.
 *
 * The beam design takes ribbed longitudinal bars, so the constants below are the ribbed, short-term, pure-bending
 * ones. A plain-bar or sustained-load member needs k1 1.60, beta1 0.50 and beta2 0.50, which no page asks for yet;
 * they are named here rather than left as a silent assumption.
 *
 * [TENSION_ZONE_DEPTH_FACTOR] is Fig 4-24(a): for a beam the depth of the concrete that shares the
 * tension with the steel is h_cf = 2.5 * (t - d), t the overall depth and d the effective depth, so the depth is
 * measured from the tension face up to the level of the tension-steel centroid. Acef = b * h_cf, rho_r = As / Acef.
 * The factor 2.5 belongs to the beam drawing: the slab drawing, Fig 4-24(b), takes a different depth.
 *
 * LIMIT. This Acef is Fig 4-24(a), beams: h_cf = 2.5 * (t - d). Fig 4-24(b), slabs, takes a different depth - the
 * 2.5-based depth capped at (t - c)/3 with c measured from the compression side, which is item 3 of the block above.
 * This object implements the beam form only: a slab path must not call it until that depth is built here, and today
 * only the four ECP beam design paths call it.
 *
 * The print's own item 3 cross-refers to "equation (4-16)" where the surrounding text is Eq 4-83 to 4-85, a slip
 * in the code itself. Quoted as printed where quoted, never corrected to 4-84.
 *
 * [fs] is the elastic stress in the cracked transformed section, n * M * (d - x) / Icr with n = Es / Ec and
 * Ec = 4400 * sqrt(fcu). It is not M / (0.85 d As): the 0.85 lever arm belongs to the ultimate flexural design, not
 * to a service stress.
 *
 * The allowable is Table 4-12's Wkmax for the exposure class of the tension surface (Table 4-11), 0.30, 0.20, 0.15
 * and 0.10 mm. There is no default class: with no class the limit is unknown, and the check reports that it cannot
 * be assessed instead of assuming the mildest limit.
 */
object EcpCrackWidth {

    /** Fig 4-24(a): Acef is b times this factor times the distance from the tension face to the steel centroid. */
    const val TENSION_ZONE_DEPTH_FACTOR = 2.5

    /** Eq 4-85: the ratio of the maximum to the mean crack spacing, 1.70 for a crack opened by load. */
    const val BETA = 1.70

    const val CLAUSE = "ECP 203 4-3-2"
    const val CODE_REFERENCE = "ECP 203 4-3-2 (Eq 4-83 to 4-85), Table 4-12, Fig 4-24(a)"

    private const val K1 = 0.80            // bond: ribbed bars, 1.60 for plain
    private const val K2 = 0.50            // strain distribution: pure bending, 1.00 in pure tension
    private const val BETA_1 = 0.80        // ribbed bars, 0.50 for plain
    private const val BETA_2 = 1.00        // short-term load, 0.50 sustained or repeated
    private const val ES = 200000.0        // MPa
    private const val SRM_BASE_MM = 50.0
    private const val SRM_COEFFICIENT = 0.25
    private const val FCTR_COEFFICIENT = 0.6   // fctr = 0.6 * sqrt(fcu)
    private const val CONCRETE_MODULUS_FACTOR = 4400.0

    /** One case: the section, the service moment, and the exposure class the allowable comes from. */
    data class Inputs(
        val sectionWidthMm: Double,
        val sectionDepthMm: Double,
        val effectiveDepthMm: Double,
        val steelAreaMm2: Double,
        val barDiameterMm: Double,
        val fcuMpa: Double,
        val serviceMomentKnm: Double,
        /** Table 4-11. Null when the engineer has not entered it: no class means no limit, not the mildest one. */
        val exposureClass: EcpExposureClass?
    )

    /** The intermediate quantities, so a sheet or a test can print the row rather than only the answer. */
    data class Terms(
        val modularRatio: Double,
        val neutralAxisMm: Double,
        val crackedInertiaMm4: Double,
        val crackingMomentKnm: Double,
        val steelStressMpa: Double,
        val crackingSteelStressMpa: Double,
        val epsilonSm: Double,
        val effectiveTensionAreaMm2: Double,
        val rhoR: Double,
        val spacingSrmMm: Double,
        /** The service moment does not reach Mcr: the section has no crack, and eps_sm is zero. */
        val uncracked: Boolean
    ) {
        /** Eq 4-85, the width the terms above give. */
        fun widthMm(): Double = EcpCrackWidth.BETA * spacingSrmMm * epsilonSm
    }

    /**
     * The terms of Eq 4-83 to 4-85 for one case. Requires a positive section, steel and fcu; [check] is the entry
     * point that names those cases instead of throwing.
     */
    fun terms(inputs: Inputs): Terms {
        val b = inputs.sectionWidthMm
        val h = inputs.sectionDepthMm
        val d = inputs.effectiveDepthMm
        val ast = inputs.steelAreaMm2

        val ec = CONCRETE_MODULUS_FACTOR * sqrt(inputs.fcuMpa)
        val n = ES / ec
        // Cracked transformed section, tension steel only: b x^2 / 2 = n As (d - x).
        val nas = n * ast
        val x = (-nas + sqrt(nas * nas + 2.0 * b * nas * d)) / b
        val icr = b * x * x * x / 3.0 + nas * (d - x) * (d - x)

        val ig = b * h * h * h / 12.0
        val fctr = FCTR_COEFFICIENT * sqrt(inputs.fcuMpa)
        val mcr = fctr * ig / (h / 2.0) / 1e6

        val ms = inputs.serviceMomentKnm
        val fs = n * ms * 1e6 * (d - x) / icr
        val fsr = n * mcr * 1e6 * (d - x) / icr
        val uncracked = ms <= mcr
        val ratio = if (fs > 0.0) fsr / fs else 0.0
        val epsilon = if (uncracked) 0.0 else maxOf(0.0, (fs / ES) * (1.0 - BETA_1 * BETA_2 * ratio * ratio))

        val dc = h - d
        val acef = b * TENSION_ZONE_DEPTH_FACTOR * dc
        val rhoR = ast / acef
        val srm = SRM_BASE_MM + SRM_COEFFICIENT * K1 * K2 * inputs.barDiameterMm / rhoR

        return Terms(
            modularRatio = n,
            neutralAxisMm = x,
            crackedInertiaMm4 = icr,
            crackingMomentKnm = mcr,
            steelStressMpa = fs,
            crackingSteelStressMpa = fsr,
            epsilonSm = epsilon,
            effectiveTensionAreaMm2 = acef,
            rhoR = rhoR,
            spacingSrmMm = srm,
            uncracked = uncracked
        )
    }

    /**
     * The crack-width check for one case. Every path that reports a width calls this one; nothing keeps a second
     * copy of Eq 4-83 to 4-85.
     */
    fun check(inputs: Inputs): CrackWidthCheckResult {
        val limit = inputs.exposureClass?.crackWidthLimitMm ?: 0.0
        if (inputs.steelAreaMm2 <= 0.0) {
            return notComputed(CrackWidthNotComputedReason.NO_PROVIDED_STEEL, limit)
        }
        if (inputs.effectiveDepthMm <= 0.0 || inputs.sectionWidthMm <= 0.0 ||
            inputs.sectionDepthMm <= inputs.effectiveDepthMm
        ) {
            return notComputed(CrackWidthNotComputedReason.NO_EFFECTIVE_DEPTH, limit)
        }
        if (inputs.serviceMomentKnm <= 0.0) {
            return notComputed(CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT, limit)
        }
        if (inputs.exposureClass == null) {
            return notComputed(CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED, 0.0)
        }
        val t = terms(inputs)
        if (t.uncracked) {
            return CrackWidthCheckResult(
                calculatedWidth = 0.0,
                allowableWidth = limit,
                clause = "$CLAUSE (uncracked at the service moment: Mcr = ${"%.1f".format(t.crackingMomentKnm)} kN.m)",
                codeReference = CODE_REFERENCE
            )
        }
        return CrackWidthCheckResult(
            calculatedWidth = t.widthMm(),
            allowableWidth = limit,
            clause = CLAUSE,
            codeReference = CODE_REFERENCE
        )
    }

    private fun notComputed(reason: CrackWidthNotComputedReason, limit: Double) = CrackWidthCheckResult(
        calculatedWidth = null,
        allowableWidth = limit,
        notComputed = reason,
        codeReference = CODE_REFERENCE,
        clause = CLAUSE
    )
}
