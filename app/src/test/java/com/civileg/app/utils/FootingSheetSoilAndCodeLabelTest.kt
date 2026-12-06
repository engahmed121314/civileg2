package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Isolated footing DXF sheet: blinding, soil hatch, pressure diagram and the code the user selected. */
class FootingSheetSoilAndCodeLabelTest {
    private fun dxf(pressure: Double, label: String) = DxfExporter().renderToString(
        ElementDxfDrawings.footingSheet(
            title = "FOOTING Isolated", widthMm = 2000.0, lengthMm = 2000.0, thicknessMm = 500.0, coverMm = 75.0,
            barDiaMm = 16.0, barSpacingMm = 150.0, columnWidthMm = 300.0, columnDepthMm = 500.0,
            fyMpa = 360.0, fcuMpa = 25.0, code = "SBC", soilPressureKpa = pressure, codeLabel = label
        )
    )

    @Test fun soilHatchBlindingAndPressureDiagramAreDrawn() {
        val d = dxf(135.0, "ACI")
        assertTrue(d.contains("\nHATCH\n"))
        assertTrue(d.contains("\nPC\n"))
        // Read as a text entity: the label goes on to say where the pressure came from, so the fragment is matched
        // inside a printed text rather than against the whole file, which also holds every coordinate on the sheet.
        assertTrue(
            "no printed text carries the soil pressure. Texts: ${dxfTexts(d).map { it.value }}",
            dxfTexts(d).printedContaining("SOIL PRESSURE q = 135 kPa")
        )
    }

    @Test fun noPressureMeansNoPressureDiagram() {
        // No pressure means no label anywhere, and the check is on the printed text, not on the file as one string.
        assertFalse(
            "a footing with no soil pressure must print no pressure label. Texts: ${dxfTexts(dxf(0.0, "ACI")).map { it.value }}",
            dxfTexts(dxf(0.0, "ACI")).printedContaining("SOIL PRESSURE")
        )
    }

    @Test fun sheetNamesTheSelectedCodeNotSbcForAci() {
        val d = dxf(135.0, "ACI")
        val texts = dxfTexts(d)
        assertTrue(
            "the sheet must print the selected code. Texts: ${texts.map { it.value }}",
            texts.printedContaining("DESIGN CODE: ACI")
        )
        assertFalse("the sheet must not print SBC when ACI was selected", texts.printedContaining("DESIGN CODE: SBC"))
    }
}
