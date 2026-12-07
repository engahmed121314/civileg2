package com.civileg.app.domain.calculations

import com.civileg.app.utils.LocaleHelper

/**
 * Flat-slab engine text: Arabic in the Arabic build, English otherwise (tests and the English build).
 * Clause references, equation numbers and symbols (phi, Vu, Vc, f'c, Mo ...) stay in English in both. Text only: no value is computed here.
 * The English literal is the original text. No surface matches on these strings: the open verdict is carried by
 * FlatSlabResult.notAssessedReason, not by a phrase inside a note.
 */
internal fun fsT(ar: String, en: String): String = if (LocaleHelper.isArabic()) ar else en
