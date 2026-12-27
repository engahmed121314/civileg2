// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The seismic PDF's input block is built from the inputs the result was computed from.
 *
 * The block used to be assembled from the page's fields inside the export button's click, so a weight edited after
 * Solve printed beside a base shear computed with the old one, and the spectrum column and Table 12-1 row that decide
 * the base shear were not printed at all. The page now captures a SeismicInputsUsed at Solve and the report prints
 * that. This reads the wiring, which is the weak shape: a case that presses export after editing a field and reads
 * the PDF back would pin the same thing, and it needs a device.
 */
class SeismicPdfInputsFromSnapshotTest {

    private fun source(): String {
        val rel = "main/java/com/civileg/app/ui/compose/screens/SeismicScreen.kt"
        val candidates = listOf(File("src/$rel"), File("app/src/$rel"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("SeismicScreen.kt not found from ${File(".").absolutePath}; tried $candidates")
        return file.readText()
    }

    @Test
    fun `the export prints the captured inputs, not the fields`() {
        val s = source()
        assertTrue("the export does not build its input block from the snapshot",
            s.contains("val details = seismicReportInputs(snapshot)"))
        assertFalse("the export still reads the entered weight off the screen at press time",
            s.contains("labelWeight to \"\$weight kN\""))
        assertFalse("the export still reads the zone off the screen at press time",
            s.contains("labelZone to zoneText"))
    }

    @Test
    fun `the result is captured with its inputs, and cleared when there is none`() {
        val s = source()
        assertTrue(s.contains("var inputsUsed by remember { mutableStateOf<SeismicInputsUsed?>(null) }"))
        // Two calculate branches capture it (ECP and SBC) and the failure path clears it.
        assertTrue("the ECP branch does not capture its inputs",
            s.contains("basis = \"ECP 201 design spectrum \""))
        assertTrue("the SBC branch does not capture its inputs",
            s.contains("Table 12-1 row \${sbcSystem.code}"))
        assertTrue("a failed calculation leaves the previous inputs in place",
            s.contains("inputsUsed = null"))
    }
}
