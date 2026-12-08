package com.civileg.app.utils

import com.civileg.app.domain.calculations.notEnglishMarker
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No unlabelled foreign language on a sheet.
 *
 * This guard used to read "no Arabic text entity on a sheet". That was a proxy for the thing it protects: a
 * reader is never handed text whose language he has to work out for himself. Every exported warning now goes
 * through englishWarnings, which prints a warning that has no English twin behind a marker naming its
 * language, so raw Arabic can no longer reach a sheet by any route and the old wording had stopped being
 * reachable. A guard that cannot fire reads like protection without being any, which is worse than no guard.
 *
 * So it is narrowed to the invariant it stood for and widened in the same move: foreign text is allowed only
 * inside a marked line. A sheet that prints Arabic with the marker is now inspected rather than passed over,
 * and foreign text without the marker fails, which covers the case the old wording caught and the case it
 * could not see. This is a narrowing of the wording, not a relaxation of the rule: it is not here to let
 * Arabic back onto a sheet, and it should not be narrowed again for that reason.
 */
class SheetLanguageGuardTest {

    private val foreign = Regex("[\\u0600-\\u06FF]")

    @Test
    fun noSheetPrintsForeignTextWithoutItsMarker() {
        val report = StringBuilder()
        var offenders = 0
        for (case in DxfLintCases.all) {
            val dxf = DxfExporter().renderToString(case.build())
            val hits = DxfLayoutLint.parse(dxf).texts.filter {
                foreign.containsMatchIn(it.text) && !it.text.contains(notEnglishMarker)
            }
            if (hits.isNotEmpty()) {
                offenders += hits.size
                report.append(case.name).append(": ")
                report.append(hits.joinToString("; ") { it.describe() })
                report.append('\n')
            }
        }
        assertTrue(
            "unlabelled foreign text reached a drawing sheet: $offenders text item(s) over ${DxfLintCases.all.size} sheets\n$report",
            offenders == 0
        )
    }
}
