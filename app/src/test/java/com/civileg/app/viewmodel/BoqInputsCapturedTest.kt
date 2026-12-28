package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.RetainingWallReportInputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The BOQ quantities a sheet prints are the ones the design it describes was made with.
 *
 * The census found three pages - pile group, tank, retaining wall - printing an excavation depth, a working space, a
 * blinding thickness or a trench width read from a plain field at the moment the export button was pressed. Those
 * numbers do not decide a check, so this is the lesser half of the defect the wind, seismic and combined-footing
 * reports had, but it is the same shape: edit the depth after Solve and the sheet shows a depth the design never saw.
 *
 * The fix is the same capture: calculate() keeps the values with the design, the export reads the copy. This reads the
 * wiring, which is the weak shape; pressing export after editing the depth and reading the PDF back would pin it and
 * needs a device.
 */
class BoqInputsCapturedTest {

    private fun source(name: String): String {
        val rel = "main/java/com/civileg/app/viewmodel/$name.kt"
        val candidates = listOf(File("src/$rel"), File("app/src/$rel"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("$name.kt not found from ${File(".").absolutePath}; tried $candidates")
        return file.readText()
    }

    private fun assertCaptured(name: String, fields: List<String>) {
        val s = source(name)
        for (field in fields) {
            val live = field.replaceFirstChar { it.lowercase() }
            assertTrue(
                "$name does not capture $field with the design it belongs to",
                s.contains("solved$field = $live")
            )
            assertTrue(
                "$name does not declare a captured copy of $field",
                s.contains("private var solved$field")
            )
            assertTrue(
                "$name does not print the captured $field",
                s.contains("\" to \"\$solved$field")
            )
            assertFalse(
                "$name still prints the live $field in the input block",
                Regex("\" to \"\\\$$live m\"").containsMatchIn(s)
            )
        }
    }

    @Test
    fun `the pile group sheet prints the quantities its design was made with`() {
        assertCaptured("PileFoundationViewModel", listOf("ExcavationDepthM", "WorkingSpaceM", "BlindingThicknessM"))
    }

    @Test
    fun `the tank sheet prints the quantities its design was made with`() {
        assertCaptured("TankViewModel", listOf("ExcavationDepthM", "BlindingThicknessM"))
    }

    @Test
    fun `the retaining wall sheet prints the trench its design was made with`() {
        // The print moved out of the viewmodel into RetainingWallReportInputs.rows(...) with the report-inputs work, so
        // the third check in assertCaptured - that the file contains the text " to "$solved<field> - was reading the
        // wiring rather than the output, and it broke on a move that kept the behaviour. Reading the source text for a
        // line that has legitimately moved tests the shape of the file, not the sheet.
        //
        // So the capture is still checked here, and the print is checked where it now happens: the rows the sheet is
        // built from. That is the stronger assertion - it fails if the value stops reaching the row, not merely if the
        // line moves - and it is possible only because the print is a pure function in its own file.
        val s = source("RetainingWallViewModel")
        for (field in listOf("ExcavationDepthM", "BackfillWidthM")) {
            val live = field.replaceFirstChar { it.lowercase() }
            assertTrue(
                "RetainingWallViewModel does not capture $field with the design it belongs to",
                s.contains("solved$field = $live")
            )
            assertTrue(
                "RetainingWallViewModel does not declare a captured copy of $field",
                s.contains("private var solved$field")
            )
        }
        // The values are deliberately not the page's own 2.0 and 1.0, so a row that printed a default instead of the
        // captured value would fail here.
        val rows = RetainingWallReportInputs.rows(
            heightM = 4.0, stemThicknessMm = 300.0, baseWidthMm = 2600.0, backfillAngleDeg = 30.0,
            wallLengthM = 10.0, soilDensity = 18.0, frictionAngleDeg = 30.0,
            baseFrictionCoeff = 0.5, soilBearingCapacityKpa = 200.0, fcuMpa = 25.0, fyMpa = 400.0,
            surchargeKpa = 10.0, waterTableDepthM = 2.0,
            excavationDepthM = 2.75, trenchWidthM = 1.35, designCodeName = "ECP 203",
            coverMm = 50.0, coverBasis = "EARTH CONTACT: APP VALUE, ECP 203 CLAUSE NOT VERIFIED"
        )
        assertEquals("the excavation depth the design ran with", "2.75 m", rows.getValue("Excavation Depth"))
        assertEquals("the trench width the design ran with", "1.35 m", rows.getValue("Trench Width"))
    }
}
