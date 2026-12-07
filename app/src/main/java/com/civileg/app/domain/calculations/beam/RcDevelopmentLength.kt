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
 *  - Deformed bars in tension, straight or hooked; plain bars in tension only with a hook, because printed 4-53
 *    does not permit a plain bar in tension without one. No bundled bars, no epoxy coating, no lightweight
 *    concrete, no headed bars.
 *  - It is a length from the code formula. It does not check available anchorage, curtailment, or detailing.
 */
object RcDevelopmentLength {

    /** ECP 203-2020 material factors used by the development-length equation, section 4-2-5-1 printed 4-50. */
    const val ECP_GAMMA_S = 1.15
    const val ECP_GAMMA_C = 1.5

    /**
     * Bar surface, ECP 203-2025 Table 4-8, printed 4-53: beta is 1.00 for a plain bar and 0.75 for a deformed
     * bar in tension (0.70 and 0.45 in compression, not used by the tension function).
     */
    enum class BarSurface(val betaTension: Double, val label: String) {
        DEFORMED(0.75, "deformed"),
        PLAIN(1.00, "plain")
    }

    /**
     * Bar end shape, ECP 203-2025 Table 4-7, printed 4-52: alpha is 1.00 for a straight end and 0.75 for a hook
     * or bend in tension (1.00 in compression).
     */
    enum class EndShape(val alphaTension: Double, val label: String) {
        STRAIGHT(1.00, "straight"),
        HOOKED(0.75, "hooked")
    }

    /**
     * End shape a tension bar of this surface must take. A plain bar in tension must be hooked: the footnote
     * under Table 4-9 on printed 4-53 does not permit a plain bar without one, and item (c) on printed 4-51
     * prints the plain minimum for a plain bar with a hook.
     */
    fun tensionEndShapeFor(surface: BarSurface): EndShape =
        if (surface == BarSurface.PLAIN) EndShape.HOOKED else EndShape.STRAIGHT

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

    /**
     * ECP 203-2020 Eq. [4-66], section 4-2-5-1, printed 4-50: Ld = alpha*beta*eta*(fy/gammaS) / (4*fbu) * phi, with the companion equation
     * fbu = 0.30*sqrt(fcu/gammaC).
     *  alpha: Table 4-7, printed 4-52, 1.00 for a straight end, 0.75 for a hook or bend, in tension.
     *  beta: Table 4-8, printed 4-53, 1.00 for a plain bar and 0.75 for a deformed bar, in tension.
     *  eta: 1.30 for horizontal tension bars with more than 300 mm of concrete cast below them, else 1.00.
     * Minimum, item (c) on printed 4-51: 40 phi or 300 mm, whichever is larger, for a deformed bar; 35 phi or
     * 400 mm, whichever is larger, for a plain bar with a hook.
     * A plain bar in tension must carry a hook: the footnote under Table 4-9, printed 4-53, does not permit a
     * plain bar without one, and the plain minimum above is printed for a plain bar with a hook. Plain with a
     * straight end is refused rather than developed as if it were deformed.
     */
    fun ecpTension(
        fcuMpa: Double, fyMpa: Double, dbMm: Double,
        topBarWithMoreThan300mmBelow: Boolean = false,
        endShape: EndShape = EndShape.STRAIGHT,
        barSurface: BarSurface = BarSurface.DEFORMED
    ): Result {
        require(fcuMpa > 0 && fyMpa > 0 && dbMm > 0) { "fcu, fy and db must be positive" }
        require(!(barSurface == BarSurface.PLAIN && endShape == EndShape.STRAIGHT)) {
            "ECP 203-2025 printed 4-53: a plain bar in tension without a hook is not permitted. " +
                "Give the bar a hook (Table 4-7, printed 4-52, alpha 0.75) or use a deformed bar."
        }
        val fbu = 0.30 * sqrt(fcuMpa / ECP_GAMMA_C)
        val eta = if (topBarWithMoreThan300mmBelow) 1.30 else 1.00
        val alpha = endShape.alphaTension
        val beta = barSurface.betaTension
        val formula = alpha * beta * eta * (fyMpa / ECP_GAMMA_S) / (4.0 * fbu) * dbMm
        val minimum = if (barSurface == BarSurface.PLAIN) max(35.0 * dbMm, 400.0) else max(40.0 * dbMm, 300.0)
        val minimumText = if (barSurface == BarSurface.PLAIN) "max(35 phi, 400 mm), plain bar with a hook"
        else "max(40 phi, 300 mm), deformed bar"
        return Result(
            formulaLength = formula,
            length = max(formula, minimum),
            minimum = minimum,
            basis = "ECP 203-2025 Eq. 4-66, printed 4-50: alpha=$alpha (${endShape.label} end, Table 4-7 printed 4-52), " +
                "beta=$beta (${barSurface.label} bar, Table 4-8 printed 4-53), eta=$eta, " +
                "fbu=0.30*sqrt(fcu/1.5) (Eq 4-67, printed 4-51); minimum $minimumText (item (c), printed 4-51)"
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
