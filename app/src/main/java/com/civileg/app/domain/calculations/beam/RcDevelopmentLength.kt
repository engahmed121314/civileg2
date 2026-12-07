package com.civileg.app.domain.calculations.beam

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Tension development and lap lengths of deformed bars, transcribed from the primary code texts.
 *
 * Sources (checked against page images / text, not recall):
 *  - ECP 203-2020 (5th update) section 4-2-5-1, Eq. [4-66], printed 4-50, Tables 4-7, 4-8, 4-9 (consistency),
 *    item (c) minimum length, and the lap splice rules.
 *  - SBC 304-CR-2018 (text) 25.4.2.1, Table 25.4.2.2, Table 25.4.2.4, 25.4.1.4, 25.4.3.1, Table 25.5.2.1.
 *  - ACI 318M-14: the supplied bilingual volume 4 shows the same 25.4.2.1 (300 mm) and the same Table 25.4.2.2
 *    coefficients, with "No. 19 and smaller" where SBC says "Dia 20 and smaller".
 *
 * Scope limits (the caller must say so wherever a result is shown):
 *  - Straight deformed bars in tension. No bundled bars, no epoxy coating, no lightweight concrete, no headed bars.
 *  - It is a length from the code formula. It does not check available anchorage, curtailment, or detailing.
 */
object RcDevelopmentLength {

    /** ECP 203-2020 material factors used by the development-length equation, section 4-2-5-1 printed 4-50. */
    const val ECP_GAMMA_S = 1.15
    const val ECP_GAMMA_C = 1.5

    data class Result(
        /** Development length from the code formula, before the code minimum. */
        val formulaLength: Double,
        /** Length to use: formula length not less than the code minimum. */
        val length: Double,
        /** Minimum that governed, mm. */
        val minimum: Double,
        /** One-line statement of the clause and the inputs used. */
        val basis: String
    )

    /** Bar surface, for beta of Table 4-8 and for the minimum of 4-2-5-1 (ج). */
    enum class Surface { PLAIN, DEFORMED }

    /** Stress state of the bar being developed. beta and alpha are tabulated separately for each. */
    enum class Stress { TENSION, COMPRESSION }

    /** Bar end, for alpha of Table 4-7. A deformed bar has no two-hook row. */
    enum class End { STRAIGHT, ONE_HOOK, TWO_HOOKS }

    /**
     * alpha of Table (4-7), printed page 4-52, by surface, end and stress state: deformed straight 1.00; deformed with a
     * standard hook 0.75 in tension and 1.00 in compression; plain straight 1.00; plain with one hook 0.70; plain with two
     * hooks 0.50, the plain values the same in both states.
     */
    fun ecpAlpha(surface: Surface, end: End, stress: Stress): Double = when (end) {
        End.STRAIGHT -> 1.00
        End.ONE_HOOK -> if (surface == Surface.DEFORMED) {
            if (stress == Stress.TENSION) 0.75 else 1.00
        } else 0.70
        End.TWO_HOOKS -> {
            require(surface == Surface.PLAIN) { "Table 4-7 gives a two-hook row for plain bars only" }
            0.50
        }
    }

    /**
     * ECP 203-2020 Eq. [4-66], section 4-2-5-1 clause (b), printed page 4-50:
     * Ld = alpha beta eta (fy/gammaS) / (4 fbu) * phi, with fbu = 0.30 sqrt(fcu/gammaC) from Eq. [4-67] on printed 4-51.
     *
     * alpha: Table (4-7) on printed 4-52, by surface, end and stress state; [endShapeAlpha] overrides it where a caller
     * already knows the factor. beta: Table (4-8) on printed 4-53, plain 1.00 in tension and 0.70 in compression, deformed
     * 0.75 in tension and 0.45 in compression. eta: clause (ه) on printed 4-51, 1.30 for horizontal tension bars with more
     * than 300 mm of concrete cast below them and 1.00 otherwise, inert on a compression bar rather than a value applied
     * anyway. None of the three is conditioned on cover or spacing: those appear as a duty in clause (د), not a multiplier.
     *
     * Minimum, clause (ج) on printed 4-51: the greater of 40 phi and 300 mm for deformed bars, of 35 phi and 400 mm for
     * plain, in tension and compression alike.
     *
     * [asProvidedOverRequired] is the reduction of clause (ز) on printed 4-51: in members subject to bending Ld may be
     * reduced by As,required / As,provided. The caller asserts that condition; the exceptions run onto printed 4-52 - bottom
     * bars of slabs into supports per 4-2-1-2-6, flat slabs per 5-0-4 and figure 7-4, negative-moment cutoffs per
     * 4-2-5-3-2, beams of seismic frames per 6-2-2-8-1 and 1-3-2-8-6, precast elements on simple supports per 4-0-5-9-4.
     * The ratio is applied to the formula length and the (ج) minimum is applied after it, so the floor always governs.
     */
    fun ecpTension(
        fcuMpa: Double, fyMpa: Double, dbMm: Double,
        topBarWithMoreThan300mmBelow: Boolean = false,
        endShapeAlpha: Double? = null,
        surface: Surface = Surface.DEFORMED,
        stress: Stress = Stress.TENSION,
        end: End = End.STRAIGHT,
        asProvidedOverRequired: Double? = null
    ): Result {
        require(fcuMpa > 0 && fyMpa > 0 && dbMm > 0) { "fcu, fy and db must be positive" }
        require(asProvidedOverRequired == null || asProvidedOverRequired > 0.0) {
            "the As provided / As required ratio must be positive"
        }
        val fbu = 0.30 * sqrt(fcuMpa / ECP_GAMMA_C)
        val alpha = endShapeAlpha ?: ecpAlpha(surface, end, stress)
        val beta = when (surface) {
            Surface.PLAIN -> if (stress == Stress.TENSION) 1.00 else 0.70
            Surface.DEFORMED -> if (stress == Stress.TENSION) 0.75 else 0.45
        }
        val eta = if (stress == Stress.TENSION && topBarWithMoreThan300mmBelow) 1.30 else 1.00
        val reduction = asProvidedOverRequired?.coerceAtMost(1.0) ?: 1.0
        val formula = alpha * beta * eta * (fyMpa / ECP_GAMMA_S) / (4.0 * fbu) * dbMm * reduction
        val minimum = when (surface) {
            Surface.DEFORMED -> max(40.0 * dbMm, 300.0)
            Surface.PLAIN -> max(35.0 * dbMm, 400.0)
        }
        val minimumWords = if (surface == Surface.DEFORMED) "40 phi, 300" else "35 phi, 400"
        return Result(
            formulaLength = formula,
            length = max(formula, minimum),
            minimum = minimum,
            basis = "ECP 203 Eq. 4-66, printed 4-50: alpha=$alpha, beta=$beta (${if (surface == Surface.DEFORMED) "deformed" else "plain"}, " +
                "${if (stress == Stress.TENSION) "tension" else "compression"}), eta=$eta, fbu=0.30*sqrt(fcu/1.5)" +
                (if (reduction < 1.0) ", x As required/As provided = $reduction (4-2-5-1 (ز))" else "") +
                "; minimum max($minimumWords mm)"
        )
    }

    /**
     * ECP 203-2020 tension lap: Ld when the bars are staggered and the provided area is at
     * least twice the required area and not more than 50 percent of the bars are lapped at the section,
     * otherwise 1.3 Ld. [asProvidedOverRequired] is null when the required area at the splice is not known,
     * which takes the 1.3 Ld case.
     */
    fun ecpTensionLap(ld: Double, asProvidedOverRequired: Double?, fractionLapped: Double?): Double {
        val relaxed = asProvidedOverRequired != null && fractionLapped != null &&
            asProvidedOverRequired >= 2.0 && fractionLapped <= 0.50
        return if (relaxed) ld else 1.3 * ld
    }

    /**
     * SBC 304-CR-2018 25.4.2 / ACI 318M-14 25.4.2 deformed bars in tension, normalweight concrete (lambda = 1),
     * uncoated (psi_e = 1.0):
     *  ld = (fy * psi_t * psi_e * psi_s / (k * lambda * sqrt(fc'))) * db, not less than 300 mm (25.4.2.1),
     *  with sqrt(fc') not more than 8.3 MPa (25.4.1.4) and psi_t*psi_e not more than 1.7.
     * Table 25.4.2.2: [spacingAndCoverMet] true gives k = 2.1 (small bars) / 1.7 (large bars), false ("Other cases")
     * gives 1.4 / 1.1. The size effect is in these k values, so there is no separate psi_s (SBC 25.4.2.3a, printed p.202, carries psi_s 0.8 for Dia 20 and smaller / 1.0 for Dia 22 and larger; the Table 25.4.2.2 rows do not). Read on the SBC scan.
     * SBC sizes: the k boundary is Dia 20 / Dia 22 (a Dia 22 bar takes 1.7 / 1.1).
     * Small bars: SBC "Dia 20 and smaller"; ACI 318M-14 "No. 19 and smaller". [smallBarLimitMm] is 20.0 for SBC
     * and 19.0 for ACI. psi_t = 1.3 for more than 300 mm of fresh concrete
     * below the bar (top bars in a deep beam), else 1.0.
     */
    fun aciSbcTension(
        fcPrimeMpa: Double, fyMpa: Double, dbMm: Double,
        smallBarLimitMm: Double,
        spacingAndCoverMet: Boolean = false,
        topBarWithMoreThan300mmBelow: Boolean = false,
        epoxyFactor: Double = 1.0
    ): Result {
        require(fcPrimeMpa > 0 && fyMpa > 0 && dbMm > 0) { "fc', fy and db must be positive" }
        val small = dbMm <= smallBarLimitMm
        val k = when {
            spacingAndCoverMet && small -> 2.1
            spacingAndCoverMet -> 1.7
            small -> 1.4
            else -> 1.1
        }
        val psiT = if (topBarWithMoreThan300mmBelow) 1.3 else 1.0
        val psiE = epoxyFactor
        val sqrtFc = min(sqrt(fcPrimeMpa), 8.3)
        val formula = fyMpa * min(psiT * psiE, 1.7) / (k * 1.0 * sqrtFc) * dbMm
        val minimum = 300.0
        return Result(
            formulaLength = formula,
            length = max(formula, minimum),
            minimum = minimum,
            basis = "SBC 304-CR-2018 / ACI 318M-14 25.4.2: k=$k, psi_t=$psiT, psi_e=$psiE, lambda=1; no separate psi_s (size effect is in k); minimum 300 mm"
        )
    }

    /** SBC 304-CR-2018 Table 25.5.2.1 tension lap: Class A = 1.0 ld, Class B = 1.3 ld, both not less than 300 mm. */
    fun aciSbcTensionLap(ld: Double, classB: Boolean = true): Double =
        max(if (classB) 1.3 * ld else ld, 300.0)

    /**
     * SBC 304-CR-2018 25.4.3.1 standard hook, tension (printed p.202; Table 25.4.3.2 printed p.214; read on the scan; matches this formula): the greatest of (0.24 fy psi_e psi_c psi_r /(lambda sqrt(fc'))) db,
     * 8 db and 150 mm, taking psi_e = psi_c = psi_r = lambda = 1.0 (uncoated, normalweight; psi_c and psi_r may
     * be taken as 1.0 per 25.4.3.2). Epoxy hooks would take psi_e 1.2 (Table 25.4.3.2); this helper is for uncoated bars, so do not call it for epoxy bars.
     */
    fun sbcHookTension(fcPrimeMpa: Double, fyMpa: Double, dbMm: Double): Double {
        require(fcPrimeMpa > 0 && fyMpa > 0 && dbMm > 0) { "fc', fy and db must be positive" }
        val sqrtFc = min(sqrt(fcPrimeMpa), 8.3)
        return maxOf(0.24 * fyMpa / sqrtFc * dbMm, 8.0 * dbMm, 150.0)
    }
}
