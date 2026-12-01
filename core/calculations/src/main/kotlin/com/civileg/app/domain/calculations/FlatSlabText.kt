package com.civileg.app.domain.calculations

import com.civileg.core.locale.LocaleProvider


/**
 * Flat-slab engine text: Arabic in the Arabic build, English otherwise (tests and the English build).
 * Clause references, equation numbers and symbols (phi, Vu, Vc, f'c, Mo ...) stay in English in both. Text only: no value is computed here.
 * The English literal is the original text; code elsewhere matches on "NOT ASSESSED", which both versions keep.
 */
internal fun fsT(ar: String, en: String): String = if (LocaleProvider.isArabic()) ar else en
