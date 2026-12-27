// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.utils.LocaleHelper

/**
 * Flat-slab engine text: Arabic in the Arabic build, English otherwise (tests and the English build).
 * Clause references, equation numbers and symbols (phi, Vu, Vc, f'c, Mo ...) stay in English in both. Text only: no value is computed here.
 * The English literal is the original text; code elsewhere matches on "NOT ASSESSED", which both versions keep.
 */
internal fun fsT(ar: String, en: String): String = if (LocaleHelper.isArabic()) ar else en
