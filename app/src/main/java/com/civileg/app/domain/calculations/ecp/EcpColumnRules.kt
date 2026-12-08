package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.min

/**
 * ECP 203-2025 column rules read from the scan (/downloads/file-6f2d5588.pdf), UNTESTED (not compiled in the sandbox).
 * Every constant carries its PDF page / printed page. Nothing here is invented; assumptions are labelled ASSUMPTION.
 */
object EcpColumnRules {
    enum class Position { MIDDLE, EDGE, CORNER }

    /** Eq 4-11 / 6-4-3: e_min = max(0.05 x dimension in bending direction, 20 mm). */
    /** Material factors of ECP 203-2025 3-2-1-2 for one bending check. */
    data class MaterialFactors(val gammaC: Double, val gammaS: Double, val eMm: Double, val tMm: Double, val eOverT: Double, val brace: Double) {
        val applied: Boolean get() = brace > 1.0 + 1e-12
        fun note(): String =
            "ECP 203-2025 3-2-1-2, Eq 3-16-a/b (bending with axial compression, e/t >= 0.05): design e = max(Mu, Pu e_min)/Pu = " +
                "${"%.1f".format(eMm)} mm, t = ${"%.0f".format(tMm)} mm, e/t = ${"%.3f".format(eOverT)}, gamma_c = ${"%.3f".format(gammaC)}, gamma_s = ${"%.3f".format(gammaS)}"
    }

    /**
     * Eq 3-16-a/b: gamma_c = 1.5 {7/6 - (e/t)/3} >= 1.5 and gamma_s = 1.15 {7/6 - (e/t)/3} >= 1.15, condition e/t >= 0.05.
     * e is the DESIGN eccentricity max(Mu, Pu e_min)/Pu: the demand e gives the larger, more conservative factor than the e of a
     * capacity point. t is the dimension in the bending direction. e/t below 0.05 is taken as 0.05. Pu = 0 keeps the flat
     * 1.5 and 1.15 (pure bending, Eq 3-15-a/b). puN in N, muNmm in N.mm.
     */
    fun bendingWithAxialFactors(puN: Double, muNmm: Double, tMm: Double): MaterialFactors {
        if (!(puN > 0.0) || !(tMm > 0.0)) return MaterialFactors(1.5, 1.15, 0.0, tMm, 0.0, 1.0)
        val e = max(muNmm, puN * minEccentricity(tMm)) / puN
        val ratio = max(e / tMm, 0.05)
        val brace = max(7.0 / 6.0 - ratio / 3.0, 1.0)
        return MaterialFactors(1.5 * brace, 1.15 * brace, e, tMm, e / tMm, brace)
    }

    fun minEccentricity(bendingDimension: Double): Double = max(0.05 * bendingDimension, 20.0)

    /** Eq 6-32a: rectangular i = 0.30 b. */
    fun radiusRect(dimension: Double): Double = 0.30 * dimension

    /** Eq 6-32b: circular i = 0.25 D. */
    fun radiusCircular(diameter: Double): Double = 0.25 * diameter

    /** Table 6-7, rectangular column, lambda_t = He/t or lambda_b = He/b: 15 braced, 10 unbraced. */
    fun shortLimitLambdaT(braced: Boolean): Double = if (braced) 15.0 else 10.0

    /** Table 6-7, circular column, lambda_D = He/D: 12 braced, 8 unbraced. */
    fun shortLimitLambdaD(braced: Boolean): Double = if (braced) 12.0 else 8.0

    /** Table 6-8, upper limit for slender columns, rectangular lambda_t or lambda_b: 30 braced, 23 unbraced. */
    fun maxLambdaT(braced: Boolean): Double = if (braced) 30.0 else 23.0

    /** Table 6-8, upper limit for slender columns, circular lambda_D: 25 braced, 18 unbraced. */
    fun maxLambdaD(braced: Boolean): Double = if (braced) 25.0 else 18.0

    /**
     * ECP 203-2025 6-4-5-ب (printed page 6-43): a column under axial load and primary moments whose e/t does not
     * exceed 0.05 may go past the slenderness of Tables 6-7 and 6-8 up to the lambda of Table 6-9, provided
     * Pu,applied/Pu is not above the tabulated ratio. e is the eccentricity of the first-order moment on that axis and
     * t the depth in that axis. The line prints (e/t), read from the scan; it is not lambda/t.
     */
    const val extensionEccentricityLimit: Double = 0.05

    /** One row of Table 6-9: the lambda that is allowed, and the largest Pu,applied/Pu at which it is allowed. */
    data class LambdaExtension(val lambda: Double, val maxLoadRatio: Double)

    /**
     * Table 6-9-أ (rectangular, printed 6-43) and 6-9-ب (circular): rectangular 35 @ 0.50 braced, 25 @ 0.50 and
     * 30 @ 0.30 unbraced; circular 28 @ 0.50 braced, 20 @ 0.50 and 23 @ 0.30 unbraced. A lower load ratio buys a
     * higher lambda, so the row returned is the one with the largest lambda among those whose ratio the column does
     * not exceed; null when it exceeds every row, which is the case 6-4-5-ب does not cover at all.
     */
    fun lambdaExtension(circular: Boolean, braced: Boolean, loadRatio: Double): LambdaExtension? {
        val rows = if (circular) {
            if (braced) listOf(28.0 to 0.50) else listOf(20.0 to 0.50, 23.0 to 0.30)
        } else {
            if (braced) listOf(35.0 to 0.50) else listOf(25.0 to 0.50, 30.0 to 0.30)
        }
        return rows.filter { loadRatio <= it.second + 1e-12 }
            .maxByOrNull { it.first }
            ?.let { LambdaExtension(it.first, it.second) }
    }

    /**
     * Eq 6-33 a/b (braced): He = H0 [0.7 + 0.05 (a1 + a2)] or H0 [0.85 + 0.05 a_min], each <= H0; the smaller governs.
     * alpha = sum(Ec Ic / H0) / sum(Ec Ib / Lb) (Eq 6-35), taken between 1 (fully fixed) and 10 (hinged).
     */
    fun effectiveLengthBraced(h0: Double, alpha1: Double, alpha2: Double): Double {
        val a1 = alpha1.coerceIn(1.0, 10.0); val a2 = alpha2.coerceIn(1.0, 10.0)
        return min(h0, min(h0 * (0.7 + 0.05 * (a1 + a2)), h0 * (0.85 + 0.05 * min(a1, a2))))
    }

    /** Eq 6-34 a/b (unbraced): He = H0 [1.0 + 0.15 (a1 + a2)] or H0 [2.0 + 0.3 a_min], each >= H0; the smaller governs. */
    fun effectiveLengthUnbraced(h0: Double, alpha1: Double, alpha2: Double): Double {
        val a1 = alpha1.coerceIn(1.0, 10.0); val a2 = alpha2.coerceIn(1.0, 10.0)
        return max(h0, min(h0 * (1.0 + 0.15 * (a1 + a2)), h0 * (2.0 + 0.3 * min(a1, a2))))
    }

    /**
     * Table 6-7 (short-column limit) and Table 6-8 (upper limit for a slender column) for ONE section, selected in one
     * place: a rectangular section is compared on lambda_t = He/t with t the smaller side, a circular one on lambda_D =
     * He/D (6-4-4). No caller picks a limit by hand, so a wrong shape or bracing selection is one line
     * here instead of a number copied into a screen or an engine. The numbers are the four functions above, unchanged.
     */
    data class SlendernessLimits(val shortLimit: Double, val maxLimit: Double)

    fun slendernessLimits(braced: Boolean, circular: Boolean = false): SlendernessLimits =
        if (circular) SlendernessLimits(shortLimitLambdaD(braced), maxLambdaD(braced))
        else SlendernessLimits(shortLimitLambdaT(braced), maxLambdaT(braced))

    /** Table 6-7: short-column limit on lambda_i (general sections only): 50 braced, 35 unbraced. */
    fun shortLimitLambdaI(braced: Boolean): Double = if (braced) 50.0 else 35.0

    /** Max longitudinal steel: 4% middle, 5% edge, 6% corner columns; 8% only at laps. */
    fun maxSteelRatio(position: Position, atLap: Boolean = false): Double =
        if (atLap) 0.08 else when (position) {
            Position.MIDDLE -> 0.04
            Position.EDGE -> 0.05
            Position.CORNER -> 0.06
        }

    /**
     * Min steel, tied columns: ECP 203-2025 6-4-7 (أ), with 6-4-4 (أ) and Table 6-7 for the slenderness boundary.
     *
     * Short column, the slenderness not above the Table 6-7 value: 0.80% of the required concrete area, not below
     * 0.60% of the actual area. Slender column, above that value: 0.25 + 0.015 lambda_i per cent of the required area
     * (Eq 6-48, lambda_i = He/i the general coefficient of 6-4-4 (أ)), or for a rectangular section 0.25 + 0.052
     * lambda_b per cent (Eq 6-49). The print puts the 0.60% floor in the short-column branch only: it is NOT applied
     * to the slender branch, which below the Table 6-7 boundary would give less than 0.60% and at the boundary gives
     * more than 0.80%.
     *
     * requiredConcreteArea is the area the analysis requires. The app carries no such quantity, so callers pass the
     * provided area (see [minSteelAreaFor]): both percentages are then of the same area, the floor cannot bind, and
     * the result is never below what the print asks, because a required area is not larger than the provided one.
     */
    fun minSteelArea(requiredConcreteArea: Double, actualArea: Double, slender: Boolean,
                     lambdaB: Double = 0.0, lambdaI: Double? = null): Double {
        if (!slender) return max(0.0080 * requiredConcreteArea, 0.0060 * actualArea)
        val percent = if (lambdaI != null) 0.25 + 0.015 * lambdaI else 0.25 + 0.052 * lambdaB
        return percent / 100.0 * requiredConcreteArea
    }

    /**
     * The same minimum for a caller that holds one area, which is every live caller: the provided section stands in
     * for the required one. lambdaB is the slenderness ratio about the section side in the direction of buckling
     * (He over that side; for a rectangle that is the smaller side, the larger of the two ratios), lambdaI the general
     * coefficient He/i of Eq 6-32a / Eq 6-32b.
     */
    fun minSteelAreaFor(areaMm2: Double, slender: Boolean, lambdaB: Double = 0.0, lambdaI: Double? = null): Double =
        minSteelArea(areaMm2, areaMm2, slender, lambdaB, lambdaI)

    /** Ties: spacing <= min(15 x smallest long. bar dia, 200 mm). */
    fun tieMaxSpacing(smallestBarDia: Double): Double = min(15.0 * smallestBarDia, 200.0)

    /** Ties: dia >= max(8 mm, 1/4 largest long. bar). */
    fun tieMinDia(largestBarDia: Double): Double = max(8.0, largestBarDia / 4.0)

    /**
     * Table 6-12-ج «قيم المعامل αc»: αc = 1.20 at Pu(applied)/Pu <= 0.40, 1.25 at 0.6, 1.30 at 0.8 and
     * 1.40 at 1.0, where Pu is the column's axial capacity under compression from Eqs 4-12. The print gives four
     * points and no interpolation wording, so the straight lines drawn between them are an ASSUMPTION of this app
     * and not a code value.
     */
    fun alphaN(puOverPo: Double): Double {
        val r = puOverPo.coerceIn(0.0, 1.0)
        return when {
            r <= 0.4 -> 1.20
            r <= 0.6 -> 1.20 + (r - 0.4) / 0.2 * 0.05
            r <= 0.8 -> 1.25 + (r - 0.6) / 0.2 * 0.05
            else -> 1.30 + (r - 0.8) / 0.2 * 0.10
        }
    }

    /**
     * Minimum number of longitudinal bars (ECP 203-2025 clause 6-4-7, item و): six in a
     * circular section, four in a rectangular one (item ج: a bar in every corner of the section).
     */
    fun minLongitudinalBars(circular: Boolean): Int = if (circular) 6 else 4
}
