package com.civileg.app.domain.calculations.beam

import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Development, lap and bundle lengths of reinforcing bars, transcribed from the primary code texts.
 *
 * Sources (checked against page images / text, not recall):
 *  - ECP 203-2020 (5th update) section 4-2-5-1, Eq. [4-66], Tables 4-7, 4-8, 4-9 (consistency),
 *    item (c) minimum length, and the lap splice rules.
 *  - SBC 304-CR-2018 (text) 25.4.2.1, Table 25.4.2.2, Table 25.4.2.4, 25.4.1.4, 25.4.3.1, Table 25.5.2.1.
 *  - ACI 318M-14: the supplied bilingual volume 4 shows the same 25.4.2.1 (300 mm) and the same Table 25.4.2.2
 *    coefficients, with "No. 19 and smaller" where SBC says "Dia 20 and smaller".
 *
 * Scope limits (the caller must say so wherever a result is shown):
 *  - ECP: straight bars in tension and in compression, ribbed or plain.
 *  - SBC / ACI: deformed bars in tension (25.4.2) and in compression (25.4.9), and the bundled-bar increase of
 *    25.6.1.5, which the caller applies to whichever of those two lengths it prints. Chapter 25 develops deformed
 *    bars and deformed wires only: it prints no development length for a plain round bar, so this object returns
 *    none for one on that side and no length is borrowed from another code to fill the gap.
 *  - Not modelled, left to the caller: 25.6.1.1's limit of four bars in a bundle (enforced in the factor),
 *    25.6.1.3 (a bar larger than Dia 36 is not bundled in a beam), 25.6.1.6 (the equivalent bar diameter used for
 *    spacing and cover, which is not used for the development length), 25.6.1.7 (lap splices of bundled bars),
 *    25.4.10.1's As,required/As,provided reduction, lightweight concrete, headed bars.
 *  - It is a length from the code formula. It does not check available anchorage, curtailment, or detailing.
 */
object RcDevelopmentLength {

    /** ECP 203-2020 material factors used by the development-length equation, section 4-2-5-1. */
    const val ECP_GAMMA_S = 1.15
    const val ECP_GAMMA_C = 1.5

    /**
     * Bar surface. Table 4-8 gives beta by surface for both directions: tension 0.75 ribbed and
     * 1.00 plain; compression 0.45 ribbed and 0.70 plain.
     */
    enum class BarSurface { DEFORMED, PLAIN }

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
     * ECP 203-2020 Eq. [4-66], section 4-2-5-1: Ld = alpha*beta*eta*(fy/gammaS) / (4*fbu) * phi, with the companion equation
     * fbu = 0.30*sqrt(fcu/gammaC).
     *  alpha: Table 4-7, 1.0 for a straight end (0.75 for the hook/bend shapes, tension).
     *  beta: Table 4-8 in tension, 1.00 plain bar, 0.75 deformed bar.
     *  eta: 1.30 for horizontal tension bars with more than 300 mm of concrete cast below them, else 1.00.
     * Minimum (item ج, written for tension or compression): 40 phi or 300 mm, whichever is larger, for a
     * ribbed bar; 35 phi or 400 mm for a plain bar.
     *
     * A plain bar is not permitted without a hook (footnote *** under Table 4-9), so [endShapeAlpha]
     * defaults to the Table 4-7 hook value 0.75 for a plain bar and to 1.0 (straight end) for a ribbed one. Note that
     * at the plain grade the mandatory hook cancels the higher beta: 1.00 * 0.75 equals 0.75 * 1.00, so the formula
     * length is the same as a straight ribbed bar and only the minimum differs.
     */
    fun ecpTension(
        fcuMpa: Double, fyMpa: Double, dbMm: Double,
        topBarWithMoreThan300mmBelow: Boolean = false,
        endShapeAlpha: Double? = null,
        surface: BarSurface = BarSurface.DEFORMED
    ): Result {
        require(fcuMpa > 0 && fyMpa > 0 && dbMm > 0) { "fcu, fy and db must be positive" }
        val fbu = 0.30 * sqrt(fcuMpa / ECP_GAMMA_C)
        val eta = if (topBarWithMoreThan300mmBelow) 1.30 else 1.00
        val plain = surface == BarSurface.PLAIN
        val beta = if (plain) 1.00 else 0.75
        val alpha = endShapeAlpha ?: if (plain) 0.75 else 1.0
        val formula = alpha * beta * eta * (fyMpa / ECP_GAMMA_S) / (4.0 * fbu) * dbMm
        val minimum = if (plain) max(35.0 * dbMm, 400.0) else max(40.0 * dbMm, 300.0)
        return Result(
            formulaLength = formula,
            length = max(formula, minimum),
            minimum = minimum,
            basis = "ECP 203/2025 Eq. 4-66: alpha=$alpha, beta=$beta (" +
                (if (plain) "plain bar" else "ribbed bar") + "), eta=$eta, " +
                "fbu=0.30*sqrt(fcu/1.5); minimum " +
                (if (plain) "max(35 phi, 400 mm)" else "max(40 phi, 300 mm)")
        )
    }

    /**
     * ECP 203/2025 compression development length, section 4-2-5-1.
     *
     * The print has no separate compression equation. Table 4-8 gives the compression surface
     * coefficient, 0.45 for a ribbed bar and 0.70 for a plain one, and Eq [4-66] with that coefficient and Eq [4-67]
     * for fbu is the compression length. The item (ج) minimum is written for tension or compression:
     * max(40 phi, 300 mm) ribbed, max(35 phi, 400 mm) plain. 4-2-5-2 anchors compression steel by this
     * length. Eta is defined for horizontal bars in tension only, so it does not enter here.
     *
     * Table 4-9 tabulates the same rule and is what fixes the coefficient: at fcu 25 it prints 40 phi
     * for fy 500, which is 0.45*(500/1.15)/(4*1.2247) = 39.9 phi, and 40 phi for fy 400/420, where the formula gives
     * 33.5 phi and the 40 phi minimum is what governs; the plain grade prints 35 phi, which is its minimum.
     */
    fun ecpCompression(
        fcuMpa: Double, fyMpa: Double, dbMm: Double,
        surface: BarSurface = BarSurface.DEFORMED
    ): Result {
        require(fcuMpa > 0 && fyMpa > 0 && dbMm > 0) { "fcu, fy and db must be positive" }
        val fbu = 0.30 * sqrt(fcuMpa / ECP_GAMMA_C)
        val plain = surface == BarSurface.PLAIN
        val beta = if (plain) 0.70 else 0.45
        val formula = beta * (fyMpa / ECP_GAMMA_S) / (4.0 * fbu) * dbMm
        val minimum = if (plain) max(35.0 * dbMm, 400.0) else max(40.0 * dbMm, 300.0)
        return Result(
            formulaLength = formula,
            length = max(formula, minimum),
            minimum = minimum,
            basis = "ECP 203/2025 Eq. 4-66 with the Table 4-8 compression coefficient: beta=$beta (" +
                (if (plain) "plain bar, compression" else "ribbed bar, compression") +
                "), fbu=0.30*sqrt(fcu/1.5); minimum " +
                (if (plain) "max(35 phi, 400 mm)" else "max(40 phi, 300 mm)")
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
     * gives 1.4 / 1.1. The size effect is in these k values, so there is no separate psi_s (SBC 25.4.2.3a carries psi_s 0.8 for Dia 20 and smaller / 1.0 for Dia 22 and larger; the Table 25.4.2.2 rows do not). Read on the SBC scan.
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
     * SBC 304-CR-2018 25.4.9 / ACI 318M-14 25.4.9, deformed bars in compression, normalweight concrete (lambda = 1).
     * 25.4.9.1: ldc is the greater of (a) the length from 25.4.9.2 and (b) 200 mm.
     * 25.4.9.2: (a) (0.24 fy psi_r / (lambda sqrt(fc'))) db and (b) 0.043 fy psi_r db; the greater of the two.
     * 25.4.9.3 refers the modification factors to Table 25.4.9.3 and permits psi_r to be taken as 1.0.
     * [confiningFactor] is that psi_r: 0.75 where the bar is enclosed by a spiral, a circular continuously wound tie
     * with db 6 mm or more at 100 mm pitch, Dia 12 ties at 100 mm on center, or hoops at 100 mm on center; 1.0 in
     * every other case the table lists, and 1.0 is what a caller passes when it cannot show the confinement.
     * sqrt(fc') is not more than 8.3 MPa, as 25.4.1.4 requires of the development equations.
     *
     * The 200 mm minimum of 25.4.9.1(b) is a floor on the answer and is reported as [Result.minimum] when it
     * governs, so a section that is short on the formula still prints 200 mm rather than a shorter number.
     */
    fun aciSbcCompression(
        fcPrimeMpa: Double, fyMpa: Double, dbMm: Double,
        confiningFactor: Double = 1.0
    ): Result {
        require(fcPrimeMpa > 0 && fyMpa > 0 && dbMm > 0) { "fc', fy and db must be positive" }
        require(confiningFactor > 0.0) { "the confining factor must be positive" }
        val sqrtFc = min(sqrt(fcPrimeMpa), 8.3)
        val a = 0.24 * fyMpa * confiningFactor / sqrtFc * dbMm
        val b = 0.043 * fyMpa * confiningFactor * dbMm
        val formula = max(a, b)
        val minimum = 200.0
        return Result(
            formulaLength = formula,
            length = max(formula, minimum),
            minimum = minimum,
            basis = "SBC 304-CR-2018 / ACI 318M-14 25.4.9.2 in compression: greater of " +
                "0.24 fy psi_r/(lambda sqrt(fc')) db = ${round(a * 10.0) / 10.0} mm and " +
                "0.043 fy psi_r db = ${round(b * 10.0) / 10.0} mm, " +
                "psi_r=${if (confiningFactor == 1.0) "1.0 (not shown confined)" else confiningFactor.toString()}, " +
                "lambda=1; 25.4.9.1(b) minimum 200 mm"
        )
    }

    /**
     * SBC 304-CR-2018 25.6.1.5 / ACI 318M-14 25.6.1.5: the development length of an individual bar within a bundle,
     * in tension or in compression, is that of the individual bar increased 20 percent for a three-bar bundle and
     * 33 percent for a four-bar bundle. One and two bars take 1.0.
     * 25.6.1.1 limits a bundle to four bars in any one bundle, so a larger count is refused here rather than given
     * a factor this code does not print.
     *
     * This returns the factor only. The caller multiplies the length it is going to print, because the factor
     * applies to whichever of [aciSbcTension] and [aciSbcCompression] that length came from, and to the lap splice
     * of 25.6.1.7 as well.
     */
    fun aciSbcBundledFactor(barsInBundle: Int): Double {
        require(barsInBundle in 1..4) {
            "SBC 304-CR-2018 / ACI 318M-14 25.6.1.1 limits a bundle to four bars in any one bundle; " +
                "$barsInBundle is not a bundle this code defines"
        }
        return when (barsInBundle) {
            3 -> 1.20
            4 -> 1.33
            else -> 1.0
        }
    }

    /**
     * SBC 304-CR-2018 25.4.3.1 standard hook, tension (Table 25.4.3.2; read on the scan; matches this formula): the greatest of (0.24 fy psi_e psi_c psi_r /(lambda sqrt(fc'))) db,
     * 8 db and 150 mm, taking psi_e = psi_c = psi_r = lambda = 1.0 (uncoated, normalweight; psi_c and psi_r may
     * be taken as 1.0 per 25.4.3.2). Epoxy hooks would take psi_e 1.2 (Table 25.4.3.2); this helper is for uncoated bars, so do not call it for epoxy bars.
     */
    fun sbcHookTension(fcPrimeMpa: Double, fyMpa: Double, dbMm: Double): Double {
        require(fcPrimeMpa > 0 && fyMpa > 0 && dbMm > 0) { "fc', fy and db must be positive" }
        val sqrtFc = min(sqrt(fcPrimeMpa), 8.3)
        return maxOf(0.24 * fyMpa / sqrtFc * dbMm, 8.0 * dbMm, 150.0)
    }
}
