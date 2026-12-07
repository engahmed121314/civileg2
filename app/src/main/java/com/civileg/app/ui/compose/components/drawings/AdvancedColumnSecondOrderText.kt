package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.DesignCode

/**
 * One row of second-order text: a label and the value a reader sees.
 *
 * It is a statement, not a check. It carries no calculated value against a limit and no verdict, so nothing in a
 * banner, a tally or a status line can read it as a pass or a failure.
 */
data class SecondOrderRow(val label: String, val value: String)

/**
 * The second-order row the column page prints, per design code, or null when that code's path has nothing to report.
 *
 * The codes report different quantities and must never be printed under each other's wording:
 *  - ECP 203-2025 6-4-5-2 carries the second-order effect as an added moment, Madd = Pu x delta, where delta is a
 *    deflection in millimetres from 6-37a/b and the design moment is the largest of four from 6-38. There is no
 *    magnification factor on that path, and [delta] is not used for it.
 *  - SBC 304-CR-18 6.6.4.5 and ACI report the magnification factor itself, with the 1.4 limit of 6.2.6.
 *
 * Null means "nothing to say", never zero: a number that was not published does not print as 0.00.
 */
fun secondOrderStatusRow(
    code: DesignCode,
    delta: Double?,
    ok: Boolean,
    stable: Boolean,
    deflectionMm: Double?,
    addedMoment: Double?,
    designMomentX: Double?,
    designMomentY: Double?
): SecondOrderRow? = when (code) {
    DesignCode.ECP -> {
        if (deflectionMm == null || addedMoment == null || designMomentX == null || designMomentY == null) {
            null
        } else {
            SecondOrderRow(
                label = "Second-order moment (6-4-5-2)",
                value = "\u2066" + ecpSecondOrderSentence(addedMoment, deflectionMm, designMomentX, designMomentY) +
                    " / \u2067" + ecpSecondOrderSentenceAr(addedMoment, deflectionMm, designMomentX, designMomentY) +
                    "\u2069\u2069"
            )
        }
    }
    DesignCode.SBC, DesignCode.ACI -> when {
        !stable -> SecondOrderRow(
            label = "Second-order moment (6.2.6)",
            value = "\u2066Design stops: Pu is not below 0.75 Pc, so no finite magnification factor exists and no capacity is shown / \u2067يتوقف التصميم: Pu ليس أقل من 0.75 Pc، فلا يوجد معامل تضخيم منته ولا قدرة تُعرض\u2069\u2069"
        )
        delta == null -> null
        ok -> SecondOrderRow(
            label = "Second-order moment (6.2.6)",
            value = "\u2066delta = %.2f, not above the 1.4 limit / \u2067معامل التضخيم %.2f لا يزيد عن حد 1.4\u2069\u2069".format(delta, delta)
        )
        else -> SecondOrderRow(
            label = "Second-order moment (6.2.6)",
            value = "\u2066delta = %.2f is above the 1.4 limit: fails / \u2067معامل التضخيم %.2f يزيد عن حد 1.4: لا يجتاز\u2069\u2069".format(delta, delta)
        )
    }
}

/**
 * The label the slenderness card puts above a design moment: the ECP method's largest-of-four from 6-38, the plain
 * first-order moment when no second-order addition applied, or the factor formula the magnified-moment path uses.
 *
 * Per code and per state, because a label is a claim about the formula: a short ECP column's design moment is the
 * entered first-order moment and naming 6-38 over it would be the same false formula this page already had once.
 * [additionalMoment] is the published Madd, which is non-null exactly when the additional-moment method ran.
 */
fun designMomentLabel(code: DesignCode, axis: String, additionalMoment: Double?): String = when (code) {
    DesignCode.ECP ->
        if (additionalMoment != null) "Design moment $axis (6-38, largest of four)"
        else "Design moment $axis (first-order, no second-order addition)"
    DesignCode.SBC, DesignCode.ACI -> "Design moment $axis = delta x M2"
}

/**
 * The same statement as one English line for the sheet, or null when the path has nothing to report. One wording,
 * used by the drawing summary and the PDF export, so the sheet cannot drift from the card. English because the PDF
 * is English-only by ADR-005/009.
 */
fun secondOrderSheetNote(
    addedMoment: Double?,
    deflectionMm: Double?,
    designMomentX: Double?,
    designMomentY: Double?
): String? =
    if (addedMoment == null || deflectionMm == null || designMomentX == null || designMomentY == null) null
    else ecpSecondOrderSentence(addedMoment, deflectionMm, designMomentX, designMomentY)

private fun ecpSecondOrderSentence(madd: Double, deltaMm: Double, mx: Double, my: Double): String =
    ("Second-order moment carried by the additional-moment method of 6-4-5-2, not by a magnification factor: " +
        "Madd = Pu x delta = %.1f kN.m with delta = %.1f mm from 6-37a/b; design moment %.1f / %.1f kN.m from " +
        "6-38, the largest of four").format(madd, deltaMm, mx, my)

private fun ecpSecondOrderSentenceAr(madd: Double, deltaMm: Double, mx: Double, my: Double): String =
    ("العزمة الإضافية محمولة بطريقة 6-4-5-2 وليست بمعامل تضخيم: العزمة الإضافية = %.1f kN.m مع delta = %.1f مم من " +
        "6-37-أ/ب؛ وعزم التصميم %.1f / %.1f kN.m من 6-38، أكبر أربع قيم").format(madd, deltaMm, mx, my)
