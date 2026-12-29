package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every dimension string on the flat slab sheet prints at the sheet's own annotation height.
 *
 * The failure this pins was measured on the exported sheet of 29 Dec (artifact 18139012941, DXF sha256
 * c59f1f6e...23d2): six TEXT entities on the DIMENSIONS layer, every one of them 2.5 model mm tall, while the notes
 * and the callouts on the same sheet are drawn at 170. The sheet never called flushDimensionText, so the exporter kept
 * its unset default and chose the style at scale 1 - the 2.5 mm paper standard with no scale applied. At this sheet's
 * own size that is about 0.05 mm on paper: the two panel-edge dimensions, the two 3750s and the two section thickness
 * 250s were all below the resolution a reader has.
 *
 * The heights are read from the emitted file's group codes, not recomputed from the exporter's constants, so a style
 * that is chosen wrongly anywhere on the path shows up here.
 */
class FlatSlabDimensionTextHeightTest {

    private fun sheetDxf(): String {
        val input = FlatSlabInput(
            panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
            lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
            dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
            columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
            liveLoad = 3.0, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
        )
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        return DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
    }

    /** Height and text of every TEXT entity on the DIMENSIONS layer, read from the file's own group codes. */
    private fun dimensionStrings(dxf: String): List<Pair<Double, String>> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val out = ArrayList<Pair<Double, String>>()
        var entity = ""
        var layer = ""
        var height = 0.0
        var text = ""
        fun flush() {
            if (entity == "TEXT" && layer == "DIMENSIONS" && height > 0.0) out.add(height to text)
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    flush()
                    entity = value; layer = ""; height = 0.0; text = ""
                }
                "8" -> layer = value
                "40" -> height = value.toDoubleOrNull() ?: 0.0
                "1" -> text = value
            }
        }
        flush()
        return out
    }

    @Test
    fun everyDimensionStringPrintsAtTheSheetAnnotationHeight() {
        val strings = dimensionStrings(sheetDxf())
        assertTrue(
            "the sheet must carry the dimensions this test measures; it carried ${strings.size}: $strings",
            strings.size >= 6
        )
        val below = strings.filter { it.first < 170.0 }
        assertTrue(
            "dimension strings below the sheet's 170 mm annotation height, " +
                "(height mm, text): $below - all strings: $strings",
            below.isEmpty()
        )
    }

    @Test
    fun aDimensionStringIsReadFromTheFileAndNotAssumed() {
        // The reader itself has to be able to fail: a sheet with no dimension on the DIMENSIONS layer reads as an
        // empty list, which is what the assertion above would report as a missing sheet rather than a passing one.
        val strings = dimensionStrings(sheetDxf())
        assertTrue(
            "the dimension reader found ${strings.size} strings and at least one must carry text: $strings",
            strings.any { it.second.isNotEmpty() }
        )
    }
}
