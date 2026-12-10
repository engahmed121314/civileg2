package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.pow

/**
 * The biaxial moment verdict, from one place and from a named method.
 *
 * ECP 203-2025 6-4-6-2 item 5 is the load contour method, Eq [6-47] on printed 6-54:
 *
 *     (Mx / M'x)^alpha_c + (My / M'y)^alpha_c <= 1
 *
 * with M'x and M'y the maximum uniaxial moments at the applied axial load, and alpha_c read from Table 6-12-ج by
 * Pu,applied / Pu. The exponent is the code's, taken from EcpColumnRules; no number is chosen here.
 *
 * The ACI and SBC lanes report no verdict. Their code bodies contain no biaxial method: SBC 304-CR-2018 10.5.1.1
 * (printed 78) requires interaction between load effects to be considered, and 10.5.2.1 sends Pn and Mn to 22.4
 * (printed 173), which has no provision for two axes; the ACI 318 body has the same shape. The methods used in
 * practice for those codes, the reciprocal load method and the load contour, live in the commentary, which this app
 * does not hold. A verdict that is in neither the code body nor a print we hold is not reported: the row says so and
 * carries no number.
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
        axialKn: Double = 0.0, axialCapacityKn: Double = 0.0
    ): Review {
        require(mx.isFinite() && my.isFinite() && mx >= 0.0 && my >= 0.0)
        if (code != DesignCode.ECP) return Review(0.0, false, false, reasonFor(code), "")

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
            basis = ("Biaxial bending: ECP 203-2025 6-4-6 load contour, Eq [6-47] (printed 6-54): " +
                "(Mx/M'x)^%.2f + (My/M'y)^%.2f = %.3f <= 1, alpha_c = %.2f from Table 6-12-ج at Pu,applied/Pu = %.2f, " +
                "the row at the largest tabulated ratio not above the demand (the table carries no interpolation and none is applied)" +
                " / العزم ثنائي الاتجاه: كنتور الحمل 6-4-6 من الكود المصري 203-2025، المعادلة [6-47] (صفحة 6-54): " +
                "(Mx/M'x)^%.2f + (My/M'y)^%.2f = %.3f ≤ 1، وalpha_c = %.2f من جدول 6-12-ج عند Pu,applied/Pu = %.2f، " +
                "بأخذ الصف عند أكبر نسبة مجدولة لا تزيد على القيمة المطلوبة (الجدول لا يتضمن نصاً للاستقراء ولا يُستخدم)")
                .format(alpha, alpha, u, alpha, puOverPu, alpha, alpha, u, alpha, puOverPu)
        )
    }

    private fun reasonFor(code: DesignCode): String = when (code) {
        DesignCode.SBC ->
            "No biaxial moment verdict is reported: SBC 304-CR-2018 contains no biaxial method. 10.5.1.1 (printed 78) requires interaction between load effects to be considered, and 10.5.2.1 sends Pn and Mn to 22.4 (printed 173), which has no provision for two axes. The methods that carry one, the reciprocal load method and the load contour, are in the commentary, which this app does not hold." +
                " / لا يُصدر حكم للعزم ثنائي الاتجاه: الكود السعودي 304-2018 لا يتضمن طريقة لثنائي الاتجاه. البند 10.5.1.1 (صفحة 78) يشترط اعتبار التفاعل بين تأثيرات الأحمال، والبند 10.5.2.1 يحيل Pn و Mn إلى 22.4 (صفحة 173) الذي لا يتضمن حكماً لمحورين. الطريقتان اللتان تحملان حكماً، طريقة الحمل المتبادل وكنتور الحمل، في الشرح الذي لا يتوفر لدينا."
        else ->
            "No biaxial moment verdict is reported: the ACI 318 body contains no biaxial method. It requires interaction between load effects to be considered and leaves the method, the reciprocal load method or the load contour, to the commentary, which this app does not hold." +
                " / لا يُصدر حكم للعزم ثنائي الاتجاه: متن ACI 318 لا يتضمن طريقة لثنائي الاتجاه. يشترط اعتبار التفاعل بين تأثيرات الأحمال ويترك الطريقة، طريقة الحمل المتبادل أو كنتور الحمل، للشرح الذي لا يتوفر لدينا."
    }
}
