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
     * ECP 203 Eq. [4-66], section 4-2-5-1: Ld = alpha*beta*eta*(fy/gammaS) / (4*fbu) * phi, with the companion equation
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
        // Table 4-7 prints 1.00 for a straight end and 0.75 for every hook and bend shape, so the alpha alone says which
        // end the length assumes. It is named in the basis because the length is printed on sheets that draw a straight
        // bar: an alpha of 0.75 under a straight line is a hook the drawing does not show.
        val endShape = if (alpha >= 0.999) "straight end" else "hook or bend, Table 4-7"
        val formula = alpha * beta * eta * (fyMpa / ECP_GAMMA_S) / (4.0 * fbu) * dbMm
        val minimum = if (plain) max(35.0 * dbMm, 400.0) else max(40.0 * dbMm, 300.0)
        return Result(
            formulaLength = formula,
            length = max(formula, minimum),
            minimum = minimum,
            basis = "ECP 203 Eq. 4-66: alpha=$alpha ($endShape), beta=$beta (" +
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
            basis = "ECP 203 Eq. 4-66 with the Table 4-8 compression coefficient: beta=$beta (" +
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
    /**
     * ACI 318M-14 25.4.3.1, standard hook in tension: ldh is the greatest of
     *   (a) 0.24 fy psi_e psi_c psi_r / (lambda sqrt(f'c)) x db,
     *   (b) 8 db, and
     *   (c) 150 mm,
     * with the factors of Table 25.4.3.2. lambda is 1.0 for normalweight and 0.75 for lightweight; psi_e is 1.0 for
     * uncoated or galvanised and 1.2 for epoxy-coated; psi_c is 0.7 for a No. 36 bar or smaller whose side cover
     * normal to the plane of the hook is at least 65 mm and, for a 90 degree hook, whose cover on the bar extension
     * beyond the hook is at least 50 mm, otherwise 1.0; psi_r is 0.8 for a 90 degree hook of a No. 36 bar or smaller
     * enclosed along ldh within ties or stirrups perpendicular to ldh at s <= 3db, otherwise 1.0. 25.4.3.2 permits
     * psi_c and psi_r to be taken as 1.0, which is the conservative side and the default here.
     *
     * The length is measured from the critical section to the outside end of the hook (R25.4.3.1), which is why a
     * caller has to hand it the embedment it actually has rather than the straight projection of the bar.
     */
    fun aciHookedTension(
        fcPrimeMpa: Double,
        fyMpa: Double,
        dbMm: Double,
        sideCoverMm: Double,
        coverBeyondHookMm: Double,
        confinedByTies: Boolean = false,
        epoxyFactor: Double = 1.0,
        lightweightFactor: Double = 1.0
    ): Result {
        require(fcPrimeMpa > 0 && fyMpa > 0 && dbMm > 0) { "f'c, fy and db must be positive" }
        // 25.4.1.4 caps sqrt(f'c) at 8.3 MPa, the same cap the straight-bar expression carries.
        val rootFc = minOf(sqrt(fcPrimeMpa), 8.3)
        val psiC = if (sideCoverMm >= 65.0 && coverBeyondHookMm >= 50.0) 0.7 else 1.0
        val psiR = if (confinedByTies) 0.8 else 1.0
        val formula = 0.24 * fyMpa * epoxyFactor * psiC * psiR / (lightweightFactor * rootFc) * dbMm
        val minimum = maxOf(8.0 * dbMm, 150.0)
        val length = maxOf(formula, minimum)
        return Result(
            formulaLength = formula,
            length = length,
            minimum = minimum,
            basis = "ACI 318 25.4.3.1 hooked bar: 0.24 fy psi_e psi_c psi_r/(lambda sqrt(f'c)) db = " +
                String.format("%.0f mm", formula) +
                " with psi_c=$psiC, psi_r=$psiR, psi_e=$epoxyFactor, lambda=$lightweightFactor; not less than 8db " +
                String.format("(%.0f mm) or 150 mm", 8.0 * dbMm)
        )
    }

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
            basis = "SBC 304 / ACI 318 25.4.2: k=$k, psi_t=$psiT, psi_e=$psiE, lambda=1; no separate psi_s (size effect is in k); minimum 300 mm"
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
    fun sbcHookTension(fcPrimeMpa: Double, fyMpa: Double, dbMm: Double): Double =
        aciHookedTension(fcPrimeMpa, fyMpa, dbMm)

    /**
     * ACI 318M-14 25.4.3.1: the development length of a bar in tension that ends in a standard hook, measured from the
     * critical section to the OUTSIDE END OF THE HOOK - not along the bar, which is what makes it a different quantity
     * from [aciSbcTension] rather than a variant of it.
     *
     * It is the greatest of three: a bar-diameter term carrying fy, the concrete strength and the four factors below;
     * 8 db; and 150 mm. The square root of the strength is capped at 8.3 MPa, as in [sbcHookTension], so a high-grade
     * mix cannot buy an arbitrarily short hook.
     *
     * The factors are Table 25.4.3.2 and the caller states which it used, because they are where the length actually
     * moves: the cover factor alone takes a top mat from 1.0 to 0.7. [sbcHookTension] is this function with all four at
     * 1.0, which 25.4.3.2 permits for the cover and confining factors and is the shape the SBC path has always used.
     *
     *  lambda: 0.75 lightweight, 1.0 normalweight.
     *  psiE:   1.2 epoxy-coated, 1.0 uncoated or galvanized.
     *  psiC:   0.7 where side cover normal to the hook plane is at least 65 mm for No. 36 and smaller, and for a 90
     *          degree hook where the cover on the bar extension beyond the hook is at least 50 mm; otherwise 1.0.
     *  psiR:   0.8 for 90 degree hooks of No. 36 and smaller enclosed along the hooked length within ties or stirrups
     *          perpendicular to it at 3 db or closer; otherwise 1.0.
     */
    fun aciHookedTension(
        fcPrimeMpa: Double, fyMpa: Double, dbMm: Double,
        lambda: Double = 1.0, psiE: Double = 1.0, psiC: Double = 1.0, psiR: Double = 1.0
    ): Double {
        require(fcPrimeMpa > 0 && fyMpa > 0 && dbMm > 0) { "fc', fy and db must be positive" }
        require(lambda > 0.0) { "lambda must be positive" }
        require(psiE > 0.0 && psiC > 0.0 && psiR > 0.0) { "the modification factors must be positive" }
        val sqrtFc = min(sqrt(fcPrimeMpa), 8.3)
        return maxOf(0.24 * fyMpa * psiE * psiC * psiR / (lambda * sqrtFc) * dbMm, 8.0 * dbMm, 150.0)
    }

    /** A standard hook's two dimensions, mm: the inside bend diameter and the straight extension after the bend. */
    data class StandardHook(val insideBendDiameterMm: Double, val extensionMm: Double)

    /**
     * Table 25.3.1 for a 90 degree hook, derived from the bar diameter because the app holds no hook-geometry input:
     * the inside bend diameter is 6 db for No. 10 to No. 25, 8 db for No. 29 to No. 36 and 12 db above that, and the
     * straight extension is the greater of 4 db and 65 mm. A reader of a sheet that uses this must be told it was
     * derived from the bar size rather than entered, which is why it is a named function and not two multiplications
     * inline.
     */
    fun standardNinetyDegreeHook(dbMm: Double): StandardHook {
        require(dbMm > 0.0) { "db must be positive" }
        val bend = when {
            dbMm <= 25.0 -> 6.0 * dbMm
            dbMm <= 36.0 -> 8.0 * dbMm
            else -> 12.0 * dbMm
        }
        return StandardHook(bend, max(4.0 * dbMm, 65.0))
    }
}
