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
        assertTrue(d.contains("SOIL PRESSURE q = 135 kPa"))
    }

    @Test fun noPressureMeansNoPressureDiagram() {
        assertFalse(dxf(0.0, "ACI").contains("SOIL PRESSURE"))
    }

    @Test fun sheetNamesTheSelectedCodeNotSbcForAci() {
        val d = dxf(135.0, "ACI")
        assertTrue(d.contains("DESIGN CODE: ACI"))
        assertFalse(d.contains("DESIGN CODE: SBC"))
    }
}
