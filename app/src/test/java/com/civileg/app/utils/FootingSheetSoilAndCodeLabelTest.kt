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

    /**
     * The review block carries one status statement, whole. The sentence was once one long line the notes block
     * wrapped at its character budget, and on some footing sizes the break fell between NOT and ISSUED, so the sheet
     * held a text record reading only ISSUED next to a bar table reading TOTAL (PRELIMINARY). Asserted on the DXF text
     * records themselves, at sizes either side of the ones that used to split it.
     */
    @Test fun theStatusPhraseIsOneTextRecordAtEveryFootingSize() {
        val notes = listOf(
            "REVIEW ONLY - NOT A FABRICATION DETAIL",
            "Pile and footing calcs, bearing and punching are assessed on the result page, not by this drawing.",
            "Cut lengths PRELIMINARY; steel cost NOT ISSUED"
        )
        for (side in listOf(1200.0, 1500.0, 2000.0, 2500.0, 2800.0, 3500.0, 4000.0, 6000.0)) {
            val d = DxfExporter().renderToString(
                ElementDxfDrawings.footingSheet(
                    title = "FOOTING Isolated", widthMm = side, lengthMm = side, thicknessMm = 500.0, coverMm = 75.0,
                    barDiaMm = 16.0, barSpacingMm = 150.0, columnWidthMm = 400.0, columnDepthMm = 400.0,
                    fyMpa = 360.0, fcuMpa = 25.0, code = "SBC", soilPressureKpa = 135.0, codeLabel = "SBC",
                    reviewNotes = notes
                )
            )
            assertTrue("the status is one text record at $side mm", d.contains("\nCut lengths PRELIMINARY; steel cost NOT ISSUED\n"))
            assertFalse("no text record is the bare word ISSUED at $side mm", d.contains("\nISSUED\n"))
            assertFalse("no text record ends at NOT at $side mm", d.contains(" NOT\n"))
        }
    }
}
