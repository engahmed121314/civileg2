package com.civileg.app.utils

import android.util.Log
import com.civileg.app.domain.calculations.exportWarnings

/**
 * The export path's version of [exportWarnings]: the same choice, plus a log line when it goes wrong.
 *
 * The English PDF reporter is Helvetica and cannot render Arabic. [exportWarnings] prints the English twin
 * when it is one entry per warning, and otherwise prints what the page printed before, which on these
 * reports means Arabic through a Latin font. That fallback is right for a page nobody has migrated yet, and
 * it is silent, so a page that regresses to it looks like a page with Arabic notes rather than a bug.
 *
 * This logs the regression once per export. It does not change what is printed, and the reason is worth
 * stating precisely: on this reporter the Arabic is not readable either. The Latin font prints the digits
 * and drops the words, so what the fallback buys is an unreadable line rather than no line - the numbers
 * still land, and a person can see that something was said. It does not buy a warning the reader can read.
 * The log line is how we learn the twin regressed; the parity test is what stops it happening.
 */
object ExportWarnings {

    private const val TAG = "CivilEG-export"

    /** True when the list would print through a Latin font as Arabic. */
    private fun carriesArabic(text: String) = text.any { it in '\u0600'..'\u06FF' }

    fun logged(warnings: List<String>, warningsEn: List<String>?, page: String): List<String> {
        val exported = exportWarnings(warnings, warningsEn)
        if (exported === warnings && warnings.any(::carriesArabic)) {
            Log.w(
                TAG,
                "$page: no English twin for ${warnings.size} warning(s) " +
                    "(twin has ${warningsEn?.size ?: 0}); the report will print Arabic through a Latin font"
            )
        }
        return exported
    }
}
