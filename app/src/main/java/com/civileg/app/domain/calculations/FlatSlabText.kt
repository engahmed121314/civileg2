package com.civileg.app.domain.calculations

import com.civileg.app.utils.LocaleHelper

/**
 * Flat-slab engine text: Arabic in the Arabic build, English otherwise (tests and the English build).
 * Clause references, equation numbers and symbols (phi, Vu, Vc, f'c, Mo ...) stay in English in both. Text only: no value is computed here.
 * The English literal is the original text; code elsewhere matches on "NOT ASSESSED", which both versions keep.
 */
internal fun fsT(ar: String, en: String): String = if (LocaleHelper.isArabic()) ar else en

/**
 * What the ECP flat slab page designs by, and the frame detailing it does not apply.
 *
 * The page designs a panel by the empirical coefficient method of 6-2-5-5. A panel inside a limited-ductility frame is
 * governed by 6-8-2-2-1, whose seven requirements are about how moment is shared between the column strip and the
 * effective width and how far the steel runs - and they are written for a slab whose moments come from the 6-2-5-4
 * frame analysis. This page has no frame analysis, so applying those seven on top of a coefficient design would dress
 * an empirical panel in a frame's reinforcement. The seven are therefore not applied, and the page says so rather than
 * leaving a reader to infer coverage it does not have.
 *
 * Both languages sit in this one object so the report and the sheet cannot drift, the Arabic carries no tashkeel, and
 * the sentence names the clause that is not applied without describing its contents.
 */
object FlatSlabMethodScope {

    const val EN = "Designed by the empirical coefficient method of ECP 203 6-2-5-5. The frame-detailing " +
        "requirements of ECP 203 6-8-2-2-1 are not applied: this panel's moments come from the empirical " +
        "coefficients, not from a 6-2-5-4 frame analysis."

    const val AR = "التصميم بمعاملات الطريقة التجريبية وفق ECP 203 6-2-5-5. اشتراطات تفاصيل الإطارات ذات " +
        "المطاولة المحدودة في ECP 203 6-8-2-2-1 غير مطبقة، لأن عزوم هذا العنصر مأخوذة من المعاملات التجريبية " +
        "وليست من تحليل إطار وفق 6-2-5-4."

    /** The sentence in the language the build is running in. */
    fun text(): String = fsT(AR, EN)
}
