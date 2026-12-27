// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

/**
 * The bottom-mesh minimum steel of a footing: the ratio the code sets, and the required area per metre it gives.
 *
 * The sheet prints this row as "provided against required", so the required area is a design number. It used to be
 * computed on a steel strength the design did not give: SBC fell back to 420 MPa, and ECP divided by fy with no guard
 * at all, so a footing with no solved input printed an invented 0.0018 on one code and an infinite required area on
 * the other. Both are one defect: a check evaluating on an input the sheet does not have.
 *
 * Here the check either evaluates on the strength it was given, or it does not evaluate and names the input it is
 * missing. It never substitutes a strength, and it never returns an area it could not compute.
 */
object FootingMeshMinSteel {

    sealed class Result {
        /** The ratio the code sets, and the required area per metre in mm2/m. */
        data class Evaluated(val ratio: Double, val requiredMm2PerM: Double) : Result()

        /** No area: the check did not run, and [missing] is the input the sheet does not have. */
        data class NotEvaluated(val missing: String) : Result()
    }

    /**
     * ECP 203-2025 Eq 4-9: mu_min = 0.225 sqrt(fcu) / fy, at least 1.1 / fy, at least 0.0015.
     * [effectiveDepthMm] is the d the sheet uses for the bottom mesh.
     */
    fun ecp(fcuMpa: Double, fyMpa: Double, effectiveDepthMm: Double): Result {
        if (fyMpa <= 0.0 || fcuMpa <= 0.0) return Result.NotEvaluated(missingStrength(fcuMpa, fyMpa))
        if (effectiveDepthMm <= 0.0) return Result.NotEvaluated("the effective depth")
        val muMin = maxOf(0.225 * Math.sqrt(fcuMpa) / fyMpa, 1.1 / fyMpa, 0.0015)
        return Result.Evaluated(muMin, muMin * 1000.0 * effectiveDepthMm)
    }

    /** SBC 304-CR-2018 Table 8.6.1.1: 0.0020 below 420 MPa, otherwise the greater of 0.0018 x 420 / fy and 0.0014. */
    fun sbc(fyMpa: Double, thicknessMm: Double): Result {
        if (fyMpa <= 0.0) return Result.NotEvaluated("the steel strength fy")
        if (thicknessMm <= 0.0) return Result.NotEvaluated("the footing thickness")
        val ratio = if (fyMpa < 420.0) 0.0020 else maxOf(0.0018 * 420.0 / fyMpa, 0.0014)
        return Result.Evaluated(ratio, ratio * 1000.0 * thicknessMm)
    }

    private fun missingStrength(fcuMpa: Double, fyMpa: Double): String = when {
        fyMpa <= 0.0 && fcuMpa <= 0.0 -> "the steel strength fy and the concrete strength fcu"
        fyMpa <= 0.0 -> "the steel strength fy"
        else -> "the concrete strength fcu"
    }
}
