// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every drawing sheet is English-only, so no text entity on any sheet may carry Arabic characters.
 *
 * The app's text is composed bilingually through fsT, which returns the Arabic string on an Arabic device.
 * A warning or note that reaches a sheet without an English twin therefore prints Arabic inside an English
 * drawing - the same defect as an Arabic export anywhere else. This guard walks the sample sheets in
 * [DxfLintCases] and fails on the first sheet that prints Arabic, naming the sheet, the layer and the
 * coordinates, so a missed migration site is found by the suite instead of by a reader of the drawing.
 */
class SheetLanguageGuardTest {

    private val arabic = Regex("[\\u0600-\\u06FF]")

    @Test
    fun noSampleSheetPrintsArabicText() {
        val report = StringBuilder()
        var offenders = 0
        for (case in DxfLintCases.all) {
            val dxf = DxfExporter().renderToString(case.build())
            val hits = DxfLayoutLint.parse(dxf).texts.filter { arabic.containsMatchIn(it.text) }
            if (hits.isNotEmpty()) {
                offenders += hits.size
                report.append(case.name).append(": ")
                report.append(hits.joinToString("; ") { it.describe() })
                report.append('\n')
            }
        }
        assertTrue(
            "Arabic text reached a drawing sheet: $offenders text item(s) over ${DxfLintCases.all.size} sheets\n$report",
            offenders == 0
        )
    }
}
