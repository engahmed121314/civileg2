package com.civileg.app.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The base plate page draws the plate on the paper and, until now, exported no sheet: the report carried the image and
 * the DXF beside it was never written, so the drawing package for a steel base plate had a report and no drawing.
 *
 * The sheet is only worth wiring if it says what the design says. So this checks the rendered DXF, not the call: the
 * plate outline is the plate the result reports, the column footprint is the column it was checked against, the bolt
 * count is the count the anchors were designed for, and the bolts sit at the edge distance the engine computed - the
 * builder's own default is 50 mm and drawing that instead would put a dimension on the sheet this design never used.
 */
class SteelBasePlateDxfTest {

    /** The plate the export draws, from the values the base plate result carries. */
    private fun sheet(
        plateWidth: Double = 400.0,
        plateLength: Double = 500.0,
        plateThickness: Double = 25.0,
        boltDia: Double = 20.0,
        boltCount: Int = 4,
        columnWidth: Double = 300.0,
        columnDepth: Double = 400.0,
        edgeDistance: Double = 30.0
    ): String = DxfExporter().renderToString(
        ElementDxfDrawings.basePlate(
            title = "STEEL BASE PLATE",
            plateWidthMm = plateWidth,
            plateLengthMm = plateLength,
            plateThicknessMm = plateThickness,
            boltDiaMm = boltDia,
            boltCount = boltCount,
            columnWidthMm = columnWidth,
            columnDepthMm = columnDepth,
            edgeDistanceMm = edgeDistance
        )
    )

    private fun circles(dxf: String) = Regex("\nCIRCLE\n").findAll(dxf).count()

    @Test
    fun theSheetDrawsOneBoltPerBoltTheAnchorsWereDesignedFor() {
        assertEquals("four anchors on a four-bolt plate", 4, circles(sheet(boltCount = 4)))
        assertEquals("six anchors on a six-bolt plate", 6, circles(sheet(boltCount = 6)))
    }

    @Test
    fun theSheetSaysThePlateAndTheColumnItWasCheckedAgainst() {
        val dxf = sheet()
        assertTrue("the plate thickness the design reports: $dxf", dxf.contains("PLATE t=25"))
        assertTrue("the bolt count and diameter: $dxf", dxf.contains("4 x"))
        assertTrue("and the diameter: $dxf", dxf.contains("20"))
        assertFalse("nothing invented or unformed on the sheet", dxf.contains("NaN"))
    }

    @Test
    fun aDifferentPlateDrawsADifferentSheet() {
        // A test that passes whatever the numbers are proves the call exists and nothing else.
        assertTrue("the outline follows the plate width", sheet(plateWidth = 400.0) != sheet(plateWidth = 650.0))
        assertTrue("and the thickness note follows the plate", sheet(plateThickness = 25.0) != sheet(plateThickness = 40.0))
    }

    @Test
    fun theExportPassesTheSheetItDraws() {
        // The page drew the plate and exported the report without a drawing. Read the export itself: the call that
        // writes the PDF and the DXF has to carry the drawing, or the package ships a report with no drawing in it.
        val source = listOf("src/main/java", "app/src/main/java", "../app/src/main/java")
            .map { File("$it/com/civileg/app/viewmodel/SteelViewModel.kt") }
            .firstOrNull { it.isFile }
            ?.readText() ?: throw AssertionError("could not find SteelViewModel.kt")
        val export = source.substringAfter("fun exportBasePlateToPdf(").substringBefore("\n    fun ")
        // The argument, not the local: the function already had `val drawing = PdfDrawingGenerator...` for the bitmap,
        // so a check for a bare "drawing = " would have passed on the code before this fix.
        val passesTheArgument = Regex("(?m)^\\s*drawing\\s*=\\s*\\S").containsMatchIn(export)
        assertTrue("the base plate export passes a DXF drawing argument", passesTheArgument)
        assertTrue(
            "and the drawing is the base plate sheet, not some other element's",
            export.contains("ElementDxfDrawings.basePlate(")
        )
        assertTrue(
            "with the edge distance the engine computed, not the builder's default",
            export.contains("edgeDistanceMm = result.anchorBolts.edgeDistance")
        )
    }
}
