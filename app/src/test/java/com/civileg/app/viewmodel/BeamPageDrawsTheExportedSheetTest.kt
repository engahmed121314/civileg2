// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The beam page shows the sheet the export issues, not a second drawing of its own.
 *
 * It used to hold both: `DxfSheetView` when `buildDxfDrawing` returned a sheet, and `ProfessionalBeamDrawing` - a
 * Compose sheet laid out in proportions of whatever canvas it was given, with pixel constants for the text - when it
 * returned null. The Compose one overlapped itself on a narrow canvas, nothing checked it, and the picture a reader
 * was shown was not the file he could export. Three null cases reached it: no bottom bars, no span, no stored cover.
 *
 * The page now prints the reason instead, and both sides read the same function, so a case that draws no sheet and a
 * case that says why cannot drift apart.
 */
class BeamPageDrawsTheExportedSheetTest {

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/civileg/app/$path"), File("app/src/main/java/com/civileg/app/$path"))
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    @Test
    fun `the beam page no longer draws its own sheet`() {
        val screen = source("ui/compose/screens/BeamScreen.kt")
        assertFalse(
            "the Compose sheet is back on the page: it is a drawing the export does not have",
            screen.contains("ProfessionalBeamDrawing")
        )
        assertTrue("the page draws the exported sheet", screen.contains("DxfSheetView("))
        assertEquals(
            "both the page and the PDF capture draw the DXF sheet",
            2, Regex("DxfSheetView\\(").findAll(screen).count()
        )
    }

    @Test
    fun `a page with no sheet says why instead of drawing one`() {
        val screen = source("ui/compose/screens/BeamScreen.kt")
        assertEquals(
            "both places that used to fall back to the Compose sheet ask the view model why there is none",
            2, Regex("NoBeamSheetNote\\(viewModel\\.sheetUnavailableReason\\(\\)\\)").findAll(screen).count()
        )
    }

    @Test
    fun `the reason is defined once and the sheet builder uses it`() {
        val vm = source("viewmodel/BeamViewModel.kt")
        assertTrue("the reason function exists", vm.contains("fun sheetUnavailableReason(): SheetUnavailable?"))
        assertTrue("the sheet builder reads it", vm.contains("if (sheetUnavailableReason() != null) return null"))
        assertFalse(
            "the sheet builder still carries its own copy of the conditions",
            vm.contains("if (res.reinforcementBottom.numBars <= 0 || res.span <= 0.0) return null")
        )
    }
}
