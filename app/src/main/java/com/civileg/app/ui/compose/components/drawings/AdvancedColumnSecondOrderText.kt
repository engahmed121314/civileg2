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
 * The second-order statement the column page prints, per design code.
 *
 * The codes report different quantities and must never be printed under each other's wording:
 *  - ECP 203-2025 6-4-5-2 carries the second-order effect as an added moment, Madd = Pu x delta, where delta is a
 *    deflection in millimetres from 6-37a/b and the design moment is the largest of four from 6-38. There is no
 *    magnification factor on that path, and [delta] is not used for it.
 *  - SBC 304-CR-18 6.6.4.5 and ACI report the magnification factor itself, with the 1.4 limit of 6.2.6.
 *
 * The ECP row is never null. A short column, or a run that published no added moment, gets a row that says so and
 * says why: a row that disappears leaves a reader unable to tell "not applicable" from "not computed".
 */
fun secondOrderStatusRow(
    code: DesignCode,
    slender: Boolean,
    delta: Double?,
    ok: Boolean,
    stable: Boolean,
    deflectionMm: Double?,
    addedMoment: Double?,
    designMomentX: Double?,
    designMomentY: Double?
): SecondOrderRow? = when (code) {
    DesignCode.ECP -> SecondOrderRow(
        label = "Second-order moment (6-4-5-2)",
        value = when {
            slender && addedMoment != null && deflectionMm != null && designMomentX != null && designMomentY != null ->
                "\u2066Carried as an added moment, Madd = Pu x delta, and not as a magnification factor: the rows below give delta from 6-37a/b, Madd from 6-36 and the design moment from 6-38 / \u2067تُحمل كعزمة إضافية، العزمة الإضافية = Pu × delta، وليست معامل تضخيم: الصفوف التالية تعطي delta من 6-37-أ/ب، والعزمة الإضافية من 6-36، وعزم التصميم من 6-38\u2069\u2069"
            !slender ->
                "\u2066Does not apply: the column is below the Table 6-7 short limit, so no added moment is made and the design moment is the entered first-order moment / \u2067لا يُطبق: العمود تحت حد العمود القصير في الجدول 6-7، فلا عزمة إضافية، وعزم التصميم هو العزم الأولي المُدخل\u2069\u2069"
            else ->
                "\u2066The additional moment was not published for this run, so no second-order value is shown / \u2067لم تُنشر العزمة الإضافية لهذا التشغيل، فلا تُعرض قيمة من الرتبة الثانية\u2069\u2069"
        }
    )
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
 * The ECP numbers as rows: delta of 6-37a/b and Madd of 6-36, for a slender column only.
 *
 * The design moments are printed by the rows [designMomentLabel] names, so they are not repeated here. A short
 * column gets no rows because it has no added moment to show; the status row above says why.
 */
fun ecpSecondOrderValueRows(slender: Boolean, deflectionMm: Double?, addedMoment: Double?): List<SecondOrderRow> =
    if (!slender || deflectionMm == null || addedMoment == null) emptyList()
    else listOf(
        SecondOrderRow("Deflection delta (6-37a/b)", "%.1f mm".format(deflectionMm)),
        SecondOrderRow("Added moment Madd = Pu x delta (6-36)", "%.1f kN.m".format(addedMoment))
    )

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
 * The same statement as one English line for the sheet. Never null: a short column's answer is zero by the
 * code's own limit, and a blank line on a sheet reads as a check that was not made. One wording, used
 * by the drawing summary and the PDF export, so the sheet cannot drift from the card. English because the PDF is
 * English-only by ADR-005/009.
 *
 * The numbers are here rather than on the card's rows because the sheet has no such rows: the card prints delta,
 * Madd and the design moment as rows, and this line is the only place the sheet can carry them.
 */
fun secondOrderSheetNote(
    slender: Boolean,
    addedMoment: Double?,
    deflectionMm: Double?,
    designMomentX: Double?,
    designMomentY: Double?
): String = when {
    slender && addedMoment != null && deflectionMm != null && designMomentX != null && designMomentY != null ->
        ("Second-order moment carried by the additional-moment method of 6-4-5-2, not by a magnification factor: " +
            "Madd = Pu x delta = %.1f kN.m with delta = %.1f mm from 6-37a/b; design moment %.1f / %.1f kN.m from " +
            "6-38, the largest of four").format(addedMoment, deflectionMm, designMomentX, designMomentY)
    // A short column's answer is zero by the code's own limit, which is a checked result and not a skipped check:
    // the sheet says that in words, because a blank line there reads as "not assessed".
    !slender ->
        "Second-order moment: none, and none is required - the column is below the Table 6-7 short limit, so " +
            "6-4-5-2 makes no added moment and the design moment is the entered first-order moment."
    else ->
        "Second-order moment: the engine published no added moment for this run, so the sheet states none."
}
