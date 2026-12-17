package com.civileg.app.domain.calculations.beam

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Tension development and lap lengths of deformed bars, transcribed from the primary code texts.
 *
 * Sources (checked against page images / text, not recall):
 *  - ECP 203-2020 (5th update) section 4-2-5-1, Eq. [4-66], Tables 4-7, 4-8, 4-9 (consistency),
 *    item (c) minimum length, and the lap splice rules.
 *  - SBC 304-CR-2018 (text) 25.4.2.1, Table 25.4.2.2, Table 25.4.2.4, 25.4.1.4, 25.4.3.1, Table 25.5.2.1.
 *  - ACI 318M-14: the supplied bilingual volume 4 shows the same 25.4.2.1 (300 mm) and the same Table 25.4.2.2
 *    coefficients, with "No. 19 and smaller" where SBC says "Dia 20 and smaller".
 *
 * Scope limits (the caller must say so wherever a result is shown):
 *  - Straight bars in tension and in compression, ribbed or plain. No bundled bars, no epoxy coating, no
 *    lightweight concrete, no headed bars.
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
     * The print's eta, from the one fact it is a test on: the concrete cast below the bar. Item ه gives 1.30 for a
     * horizontal bar in tension with more than 300 mm of concrete below it and 1.00 otherwise, and Table 4-9 is
     * tabulated at eta 1.0 with that qualification.
     *
     * [concreteBelowBarFaceMm] is the distance from the bar's own surface to the concrete face below it - not the
     * member depth: a 400 mm raft with 75 mm of cover and a 20 mm bar has 305 mm below the bottom mat and far less
     * below the top one. Null means the position is not known, and an unknown position returns null rather than 1.00:
     * a default of 1.00 is a development length 30 per cent shorter than the print allows, printed with confidence.
     */
    fun etaFromConcreteBelowMm(concreteBelowBarFaceMm: Double?): Double? =
        concreteBelowBarFaceMm?.let { if (it > 300.0) 1.30 else 1.00 }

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

    /** A tension lap: the length, which item of 4-2-5-4-4-1 it came from, and the inputs it was formed from. */
    data class LapResult(val lengthMm: Double, val item: String, val basis: String)

    /**
     * ECP 203 section 4-2-5-4-4-1, the lap of tension bars in a bending element. Two items, each with its own
     * condition, and the condition decides the length:
     *
     *  - item (b): the lap equals Ld, provided the distance between the centres of the lapped bars is not less than
     *    1.3 times the lap length. The condition is on the lap the item produces, so it is tested against 1.3 Ld:
     *    a splice at 1.3 Ld or more of centre spacing takes Ld, and one closer than that does not.
     *  - item (c): the lap is 1.3 Ld, with the light-stress condition printed beside it - the steel area at the
     *    section at least twice the area required, and not more than 50 per cent of the bars lapped there.
     *
     * The version this replaces returned Ld whenever the light-stress condition held, which is not what the print
     * permits: Ld is item (b)'s length and item (b) carries the spacing condition, so a lightly stressed splice with
     * the bars closer than 1.3 Ld came out shorter than the code allows. That is the dangerous direction.
     *
     * [centreSpacingMm] is the distance between the centres of the lapped bars. Null means the spacing was not shown,
     * and an unshown condition is not a satisfied one: the lap is 1.3 Ld. [asProvidedOverRequired] and
     * [fractionLapped] qualify item (c) and are recorded in the basis; they never shorten the lap below 1.3 Ld.
     */
    fun ecpTensionLapResult(
        ld: Double,
        centreSpacingMm: Double?,
        asProvidedOverRequired: Double?,
        fractionLapped: Double?
    ): LapResult {
        require(ld > 0.0) { "Ld must be positive to form a lap" }
        val spacingHolds = centreSpacingMm != null && centreSpacingMm >= 1.3 * ld
        val lightStress = asProvidedOverRequired != null && fractionLapped != null &&
            asProvidedOverRequired >= 2.0 && fractionLapped <= 0.50
        return if (spacingHolds) {
            LapResult(
                lengthMm = ld,
                item = "4-2-5-4-4-1 (b)",
                basis = "centre spacing %.0f mm is not less than 1.3 Ld = %.0f mm, so the lap is Ld = %.0f mm".format(
                    centreSpacingMm, 1.3 * ld, ld
                )
            )
        } else {
            LapResult(
                lengthMm = 1.3 * ld,
                item = "4-2-5-4-4-1 (c)",
                basis = (
                    if (centreSpacingMm == null)
                        "the centre spacing of the lapped bars is not shown, so item (b) is not established; "
                    else
                        "centre spacing %.0f mm is below 1.3 Ld = %.0f mm, so item (b) does not apply; ".format(
                            centreSpacingMm, 1.3 * ld
                        )
                    ) + "the lap is 1.3 Ld = %.0f mm".format(1.3 * ld) +
                    (if (lightStress)
                        ", with the light-stress condition of item (c) met (provided %.2f x required, %.0f%% lapped)".format(
                            asProvidedOverRequired, fractionLapped!! * 100.0
                        )
                    else ", and the light-stress condition of item (c) is not shown to be met")
            )
        }
    }

    /** The lap length alone, for the callers that print a number and not a basis. */
    fun ecpTensionLap(
        ld: Double,
        asProvidedOverRequired: Double?,
        fractionLapped: Double?,
        centreSpacingMm: Double? = null
    ): Double = ecpTensionLapResult(ld, centreSpacingMm, asProvidedOverRequired, fractionLapped).lengthMm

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
