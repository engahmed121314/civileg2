package com.civileg.app.domain.calculations

import com.civileg.app.utils.LocaleHelper

/**
 * Flat-slab engine text: Arabic in the Arabic build, English otherwise (tests and the English build).
 * Clause references, equation numbers and symbols (phi, Vu, Vc, f'c, Mo ...) stay in English in both. Text only: no value is computed here.
 * The English literal is the original text; code elsewhere matches on "NOT ASSESSED", which both versions keep.
 */
internal fun fsT(ar: String, en: String): String = if (LocaleHelper.isArabic()) ar else en

/**
 * What the ECP flat slab page designs and what it therefore does not cover, in both languages.
 *
 * The page designs the panel by the empirical coefficient method of 6-2-5-5. A panel inside a limited-ductility frame
 * is the case 6-8-2-2-1 governs, and none of that clause's seven detailing requirements is applied here, so the page
 * says so where it states its basis. It names the clause it does not apply and does not describe what the clause says.
 * One source for the sheet and the page, so the two cannot drift.
 */
object FlatSlabMethodScope {
    const val EN: String = "METHOD SCOPE: this panel is designed by the empirical coefficient method of ECP 203 6-2-5-5. A panel inside a limited-ductility frame, the case ECP 203 6-8-2-2-1 governs, is outside what this page covers: none of that clause's detailing requirements is applied here."
    const val AR: String = "نطاق الطريقة: تُصمَّم هذه البلاطة بالطريقة التجريبية لمعاملات العزوم في البند 6-2-5-5 من ECP 203. البلاطة داخل إطار ذي مطيلية محدودة، وهي الحالة التي يحكمها البند 6-8-2-2-1، خارج ما تغطيه هذه الصفحة: لا يُطبَّق هنا أي من اشتراطات التفاصيل الواردة في ذلك البند."
}
