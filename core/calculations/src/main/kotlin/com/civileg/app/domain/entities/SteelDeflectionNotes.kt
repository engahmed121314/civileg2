package com.civileg.app.domain.entities

/**
 * Why a steel member carries no deflection check, in one place, so the member card and the report cannot
 * say different things.
 *
 * The member page has no service live load input. A deflection computed without one is a deflection against
 * a load of zero: 0.0 mm against the allowable, which reads as a pass over nothing. Until the input exists,
 * both surfaces say the check was not run and why, rather than printing a row that looks like an answer.
 */
object SteelDeflectionNotes {
    const val NOT_RUN_AR =
        "الانحراف لم يُفحص: صفحة القطاع لا تُدخل حملاً حياً للخدمة، فالانحراف المحسوب بلا حمل يساوي صفراً ويُقرأ كنجاح على لا شيء. يُفحص الانحراف عند إدخال الحمل الحي."

    const val NOT_RUN_EN =
        "Deflection not checked: the member page has no service live load input, so a deflection here would be measured against a load of zero and read as a pass over nothing. The check runs when a service load is entered."
}
