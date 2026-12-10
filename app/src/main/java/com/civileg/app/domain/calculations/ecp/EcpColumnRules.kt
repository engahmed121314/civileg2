package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.pow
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
     * Min steel, tied columns. requiredConcreteArea is the hand-calculated required area;
     * ASSUMPTION: the app has no such quantity, callers pass Ag, so the 0.6%-of-actual floor equals 0.6% Ag.
     * Within Table 6-7: 0.80% of required area, not below 0.60% of actual area.
     * Above Table 6-7 (rectangular, Eq 6-49): (0.25 + 0.052 lambda_b)% of required area.
     * General sections use Eq 6-48 (0.25 + 0.015 lambda_i); pass lambdaI for those.
     */
    fun minSteelArea(requiredConcreteArea: Double, actualArea: Double, slender: Boolean,
                     lambdaB: Double = 0.0, lambdaI: Double? = null): Double {
        val base = if (!slender) 0.0080 * requiredConcreteArea
        else if (lambdaI != null) (0.25 + 0.015 * lambdaI) / 100.0 * requiredConcreteArea
        else (0.25 + 0.052 * lambdaB) / 100.0 * requiredConcreteArea
        return max(base, 0.0060 * actualArea)
    }

    /** Ties: spacing <= min(15 x smallest long. bar dia, 200 mm). */
    fun tieMaxSpacing(smallestBarDia: Double): Double = min(15.0 * smallestBarDia, 200.0)

    /** Ties: dia >= max(8 mm, 1/4 largest long. bar). */
    fun tieMinDia(largestBarDia: Double): Double = max(8.0, largestBarDia / 4.0)

    /**
     * One row of Table 6-12-ج: the contour exponent alpha_c the row gives and the tabulated load ratio it belongs to.
     * [label] names the row on the page, so a reader can find it in the table without the engine.
     */
    data class LoadContourRow(val alphaC: Double, val ratioLimit: Double) {
        val label: String get() = "Pu,applied/Pu up to " + "%.2f".format(ratioLimit)
    }

    /** The four entries of Table 6-12-ج, in the order the table prints them. */
    private val contourRows = listOf(
        LoadContourRow(1.20, 0.40),
        LoadContourRow(1.25, 0.60),
        LoadContourRow(1.30, 0.80),
        LoadContourRow(1.40, 1.00)
    )

    /**
     * Table 6-12-ج (ECP 203-2025 6-4-6 item 5): alpha_c by Pu(applied)/Pu, Pu being the column's axial resistance from
     * Eq 4-12-a. The table prints four entries and gives no value between them and no interpolation rule, so the ratio
     * takes the row at the largest tabulated ratio not above it: a tabulated ratio keeps its printed value, and a ratio
     * between two entries takes the row below. That is the conservative side, because the smaller alpha_c of the lower
     * row makes the contour sum larger for a demand below capacity. Null above 1.0, where the table stops and the
     * column is over its axial resistance anyway.
     */
    fun alphaC(puOverCapacity: Double): LoadContourRow? {
        if (!puOverCapacity.isFinite() || puOverCapacity < 0.0) return null
        if (puOverCapacity > 1.00 + 1e-12) return null
        return contourRows.lastOrNull { it.ratioLimit <= puOverCapacity + 1e-12 } ?: contourRows.first()
    }

    /**
     * The load-contour check of ECP 203-2025 6-4-6 item 5, Eq 6-47: (Mx/M'x)^alpha_c + (My/M'y)^alpha_c <= 1, with
     * M'x and M'y the uniaxial moment capacities of the section at the same Pu. A check that cannot be formed says so
     * and carries no number, so a caller never reads a missing result as a passing one.
     */
    sealed class LoadContour {
        data class Formed(
            val utilization: Double, val mxCapacityKnM: Double, val myCapacityKnM: Double,
            val row: LoadContourRow, val loadRatio: Double
        ) : LoadContour() {
            val passed: Boolean get() = utilization <= 1.0 + 1e-9
        }
        data class NotFormed(val reason: String) : LoadContour()
    }

    /**
     * Eq 6-47 for one section at one axial load. The ratio that selects alpha_c is Pu(applied)/Pu with Pu the axial
     * resistance of Eq 4-12-a; a term is zero only when its demand is zero, and any other missing capacity refuses the
     * check instead of passing it.
     */
    fun loadContour(
        mxKnM: Double, myKnM: Double, mxCapacityKnM: Double, myCapacityKnM: Double,
        puAppliedKn: Double, puCapacityKn: Double
    ): LoadContour {
        if (!puCapacityKn.isFinite() || puCapacityKn <= 0.0)
            return LoadContour.NotFormed(
                "the axial resistance of Eq 4-12-a could not be formed, so the Table 6-12-ج ratio has no denominator"
            )
        val ratio = puAppliedKn / puCapacityKn
        val row = alphaC(ratio) ?: return LoadContour.NotFormed(
            "Pu,applied/Pu = " + "%.2f".format(ratio) +
                " is above the last row of Table 6-12-ج (1.00), so the table gives no alpha_c for it"
        )
        fun term(moment: Double, capacity: Double): Double? = when {
            moment == 0.0 -> 0.0
            !capacity.isFinite() || capacity <= 0.0 -> null
            else -> (moment / capacity).pow(row.alphaC)
        }
        val x = term(mxKnM, mxCapacityKnM) ?: return LoadContour.NotFormed(
            "no uniaxial moment capacity about x at Pu = " + "%.0f".format(puAppliedKn) + " kN, so M'x cannot be formed"
        )
        val y = term(myKnM, myCapacityKnM) ?: return LoadContour.NotFormed(
            "no uniaxial moment capacity about y at Pu = " + "%.0f".format(puAppliedKn) + " kN, so M'y cannot be formed"
        )
        return LoadContour.Formed(x + y, mxCapacityKnM, myCapacityKnM, row, ratio)
    }

    /**
     * Minimum number of longitudinal bars (ECP 203-2025 clause 6-4-7, item و): six in a
     * circular section, four in a rectangular one (item ج: a bar in every corner of the section).
     */
    fun minLongitudinalBars(circular: Boolean): Int = if (circular) 6 else 4
}
