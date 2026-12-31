package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.column.ColumnBarPlacement
import com.civileg.app.domain.calculations.column.ColumnMomentCapacity
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The biaxial moment verdict, from one place and from a named method.
 *
 * ECP 203-2025 6-4-6-2 item 5 is the load contour method, Eq [6-47]:
 *
 *     (Mx / M'x)^alpha_c + (My / M'y)^alpha_c <= 1
 *
 * with M'x and M'y the maximum uniaxial moments at the applied axial load, and alpha_c read from Table 6-12-ج by
 * Pu,applied / Pu. The exponent is the code's, taken from EcpColumnRules; no number is chosen here.
 *
 * The ACI and SBC lanes report no verdict. Their code bodies contain no biaxial method: SBC 304-CR-2018 10.5.1.1
 * requires interaction between load effects to be considered, and 10.5.2.1 sends Pn and Mn to 22.4, which has no
 * provision for two axes; the ACI 318 body has the same shape. The methods used in practice for those codes, the
 * reciprocal load method and the load contour, live in the commentary, which this app does not hold. A verdict that
 * is in neither the code body nor a print we hold is not reported: the row says so and carries no number.
 *
 * The former implementation used a fixed exponent of 1.5 for every code. It had no source, and on the ACI page it
 * contradicted the contour that chose the bars, which is why it is gone.
 */
object ColumnMomentReview {

    data class Review(
        val utilization: Double,
        val passed: Boolean,
        val assessed: Boolean,
        val reason: String? = null,
        /** The method and the printed page the verdict came from, for the code notes. Empty when there was no verdict. */
        val basis: String = ""
    )

    fun assess(
        code: DesignCode,
        mx: Double, my: Double,
        mxCapacity: Double, myCapacity: Double,
        axialKn: Double = 0.0, axialCapacityKn: Double = 0.0,
        /**
         * The ACI and SBC verdict: the section's capacity in the demand direction, from the same strain-compatibility
         * contour the bars were chosen with, as a demand-over-capacity ratio. Null when the section cannot form it.
         */
        statedContourUtilization: (() -> Double?)? = null
    ): Review {
        require(mx.isFinite() && my.isFinite() && mx >= 0.0 && my >= 0.0)
        if (code != DesignCode.ECP) {
            // No moment demand: nothing to combine, and the axial row already covers the section. Reported as assessed
            // at zero, the same answer the ECP path gives for the same demand.
            if (mx == 0.0 && my == 0.0) return Review(0.0, true, true, null, statedBasis(code, 0.0))
            val u = statedContourUtilization?.invoke()
            if (u == null || !u.isFinite()) return Review(0.0, false, false, reasonFor(code), "")
            return Review(u, u <= 1.0 + 1e-9, true, null, statedBasis(code, u))
        }

        fun ratio(demand: Double, capacity: Double): Double? = when {
            demand == 0.0 -> 0.0
            !capacity.isFinite() || capacity <= 0.0 -> null
            else -> demand / capacity
        }
        val x = ratio(mx, mxCapacity)
        val y = ratio(my, myCapacity)
        if (x == null || y == null) return Review(
            0.0, false, false,
            "No biaxial moment verdict is reported: the section has no computed moment capacity to compare the demand against." +
                " / لا يُصدر حكم للعزم ثنائي الاتجاه: لا توجد قدرة عزم محسوبة للمقطع تُقارن بها القوة المؤثرة.",
            ""
        )

        val puOverPu = if (axialCapacityKn.isFinite() && axialCapacityKn > 0.0) axialKn / axialCapacityKn else 0.0
        val alpha = EcpColumnRules.alphaN(puOverPu)
        val u = x.pow(alpha) + y.pow(alpha)
        return Review(
            utilization = u,
            passed = u.isFinite() && u <= 1.0 + 1e-9,
            assessed = true,
            reason = null,
            basis = ("Biaxial bending: ECP 203 6-4-6 load contour, Eq [6-47]: " +
                "(Mx/M'x)^%.2f + (My/M'y)^%.2f = %.3f <= 1, alpha_c = %.2f from Table 6-12-c at Pu,applied/Pu = %.2f, " +
                "the row at the largest tabulated ratio not above the demand (the table carries no interpolation and none is applied)" +
                " / العزم ثنائي الاتجاه: كنتور الحمل 6-4-6 من الكود المصري 203، المعادلة [6-47]: " +
                "(Mx/M'x)^%.2f + (My/M'y)^%.2f = %.3f ≤ 1، وalpha_c = %.2f من جدول 6-12-ج عند Pu,applied/Pu = %.2f، " +
                "بأخذ الصف عند أكبر نسبة مجدولة لا تزيد على القيمة المطلوبة (الجدول لا يتضمن نصاً للاستقراء ولا يُستخدم)")
                .format(alpha, alpha, u, alpha, puOverPu, alpha, alpha, u, alpha, puOverPu)
        )
    }

    /**
     * What one ECP biaxial check used, so a page can print the numbers it was formed from.
     */
    data class SectionCheck(
        val review: Review,
        val placement: ColumnBarPlacement.Placement,
        val mxCapacity: Double,
        val myCapacity: Double,
        val axialCapacityKn: Double,
        val alpha: Double
    )

    /**
     * The ECP 203-2025 biaxial check for one section, formed once for both column pages.
     *
     * The column page and the advanced page each had their own: the same Eq [6-47] and the same exponent, fed from two
     * capacity solvers, two bar idealisations, two covers and two axial capacities, so one column could read passed on
     * one page and failed on the other. This is the one formation. The method does not change - Eq 6-47 with the alpha
     * of Table 6-12-c and the Po of Eq 4-12-a - and nothing here chooses a number the code does not carry.
     *
     * A circular section's two axes are formed on the equivalent square of the same area (side = D x sqrt(pi / 4)),
     * the idealisation the column page states in words for a circular column's compression zone, so both pages report
     * a verdict for a circle instead of one of them reporting none. Po is formed on the section's own gross area, pi
     * D^2 / 4 for a circle: a percentage of a section that is not there is not a percentage of anything.
     */
    fun ecpSection(
        circular: Boolean, widthMm: Double, depthMm: Double,
        astProvidedMm2: Double, barDiameterMm: Double, numberOfBars: Int, tiesDiameterMm: Double,
        coverMm: Double, position: EcpColumnRules.Position,
        fcu: Double, fy: Double, puKn: Double, mxKn: Double, myKn: Double,
        /**
         * The axial capacity the caller has already formed for this section, when it has one. The column page does,
         * and it reports zero when the eccentricity is outside Eq 4-12-a's domain - so the exponent that page has
         * always used is the one at a ratio of zero, and passing its number is what keeps that page's figures where
         * they are. Null forms Po here, from Eq 4-12-a on the section's gross area.
         */
        axialCapacityKn: Double? = null
    ): SectionCheck {
        val side = widthMm * sqrt(PI / 4.0)
        val momentWidth = if (circular) side else widthMm
        val momentDepth = if (circular) side else depthMm
        val grossAreaMm2 = if (circular) PI * widthMm * widthMm / 4.0 else widthMm * depthMm
        val placement = ColumnBarPlacement.forSection(
            circular = circular, widthMm = momentWidth, depthMm = momentDepth, coverMm = coverMm,
            tieDiaMm = tiesDiameterMm, barDiaMm = barDiameterMm, count = numberOfBars, steelAreaMm2 = astProvidedMm2
        )
        val barAreaMm2 = PI * barDiameterMm * barDiameterMm / 4.0
        val rowsForMx = placement.points?.let { pts -> ColumnBarPlacement.rows(pts.map { it.second }, barAreaMm2) }
        val rowsForMy = placement.points?.let { pts -> ColumnBarPlacement.rows(pts.map { it.first }, barAreaMm2) }
        // ECP 203-2025 3-2-1-2, Eq 3-16-a/b: bending with axial compression raises gamma_c and gamma_s at the design e.
        val factorsX = EcpColumnRules.bendingWithAxialFactors(puKn * 1000.0, abs(mxKn) * 1e6, momentDepth)
        val factorsY = EcpColumnRules.bendingWithAxialFactors(puKn * 1000.0, abs(myKn) * 1e6, momentWidth)
        val mxCapacity = ColumnMomentCapacity.at(
            code = DesignCode.ECP, width = momentWidth, depth = momentDepth,
            reinforcementArea = astProvidedMm2, barDiameter = barDiameterMm, fcu = fcu, fy = fy,
            axialKn = puKn, gammaC = factorsX.gammaC, gammaS = factorsX.gammaS,
            steelRows = rowsForMx, coverMm = coverMm
        )
        val myCapacity = ColumnMomentCapacity.at(
            code = DesignCode.ECP, width = momentDepth, depth = momentWidth,
            reinforcementArea = astProvidedMm2, barDiameter = barDiameterMm, fcu = fcu, fy = fy,
            axialKn = puKn, gammaC = factorsY.gammaC, gammaS = factorsY.gammaS,
            steelRows = rowsForMy, coverMm = coverMm
        )
        // Po: Eq 4-12-a on the section's own gross area, at the steel the position's ceiling allows.
        val steelForPo = astProvidedMm2.coerceAtMost(grossAreaMm2 * EcpColumnRules.maxSteelRatio(position))
        val poKn = axialCapacityKn
            ?: EcpColumnRules.eq412aAxialCapacity(fcu, fy, grossAreaMm2, steelForPo) / 1000.0
        // The magnitude is what the interaction sum is formed on; a page may carry the moment's sense in its sign.
        val review = assess(DesignCode.ECP, abs(mxKn), abs(myKn), mxCapacity, myCapacity, puKn, poKn)
        val alpha = EcpColumnRules.alphaN(
            if (poKn.isFinite() && poKn > 0.0) puKn / poKn else 0.0
        )
        return SectionCheck(review, placement, mxCapacity, myCapacity, poKn, alpha)
    }

    /**
     * The ACI and SBC basis, said as what it is.
     *
     * There is no clause to cite: neither code body carries a biaxial method, and this app does not hold their
     * commentaries. What it does have is the section evaluation the bars were chosen with, so the verdict is that
     * evaluation's own ratio and the sentence names it as a stated method rather than a clause.
     */
    private fun statedBasis(code: DesignCode, utilization: Double): String {
        // The code family, not the edition: no printed edition year reaches a reader anywhere in this app (the rule
        // the edition-year guard exists to hold), and the sentence below states a method rather than a clause, so
        // there is no edition for it to name either way.
        val codeName = if (code == DesignCode.SBC) "SBC 304" else "ACI 318"
        return ("Biaxial bending: stated method, the section's own equilibrium in the demand direction: " +
            "|Mu| / capacity = %.3f <= 1. $codeName carries no biaxial method in its body - it requires interaction " +
            "between load effects to be considered and leaves the method to the commentary, which this app does not " +
            "hold - so this is the strain-compatibility contour the bars were chosen with, and the verdict and the " +
            "sizing cannot disagree." +
            " / العزم ثنائي الاتجاه: طريقة معلنة، وهي اتزان المقطع نفسه في اتجاه العزم: |Mu| / المقاومة = %.3f ≤ 1. " +
            "لا يتضمن متن $codeName طريقة لثنائي الاتجاه، بل يشترط اعتبار التفاعل بين تأثيرات الأحمال ويترك الطريقة " +
            "للشرح الذي لا يتوفر لدينا، فهذا هو كنتور التوافق مع الانفعال الذي اختير به التسليح، فلا يخالف الحكمُ " +
            "اختيارَ التسليح.").format(utilization, utilization)
    }

    private fun reasonFor(code: DesignCode): String = when (code) {
        DesignCode.SBC ->
            "No biaxial moment verdict is reported: SBC 304 contains no biaxial method. 10.5.1.1 requires interaction between load effects to be considered, and 10.5.2.1 sends Pn and Mn to 22.4, which has no provision for two axes. The methods that carry one, the reciprocal load method and the load contour, are in the commentary, which this app does not hold." +
                " / لا يُصدر حكم للعزم ثنائي الاتجاه: الكود السعودي 304 لا يتضمن طريقة لثنائي الاتجاه. البند 10.5.1.1 يشترط اعتبار التفاعل بين تأثيرات الأحمال، والبند 10.5.2.1 يحيل Pn و Mn إلى 22.4 الذي لا يتضمن حكماً لمحورين. الطريقتان اللتان تحملان حكماً، طريقة الحمل المتبادل وكنتور الحمل، في الشرح الذي لا يتوفر لدينا."
        else ->
            "No biaxial moment verdict is reported: the ACI 318 body contains no biaxial method. It requires interaction between load effects to be considered and leaves the method, the reciprocal load method or the load contour, to the commentary, which this app does not hold." +
                " / لا يُصدر حكم للعزم ثنائي الاتجاه: متن ACI 318 لا يتضمن طريقة لثنائي الاتجاه. يشترط اعتبار التفاعل بين تأثيرات الأحمال ويترك الطريقة، طريقة الحمل المتبادل أو كنتور الحمل، للشرح الذي لا يتوفر لدينا."
    }
}
