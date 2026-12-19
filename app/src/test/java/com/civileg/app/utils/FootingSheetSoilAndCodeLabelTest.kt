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
            fyMpa = 360.0, fcuMpa = 25.0, code = "SBC", soilPressureKpa = pressure, codeLabel = label,
            countSpacedAcrossLength = SheetBarCallout.runCount(2000.0, 75.0, 150.0),
            countSpacedAcrossWidth = SheetBarCallout.runCount(2000.0, 75.0, 150.0)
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
                    countSpacedAcrossLength = SheetBarCallout.runCount(side, 75.0, 150.0),
                    countSpacedAcrossWidth = SheetBarCallout.runCount(side, 75.0, 150.0),
                    reviewNotes = notes
                )
            )
            // Asserted on the phrase, not on one fixed sentence: on a small sheet the notes band is narrow enough
            // that "Cut lengths PRELIMINARY; steel cost NOT ISSUED" wraps by itself, which is correct. What must
            // never happen is the phrase splitting inside itself, leaving a record that reads only ISSUED.
            assertTrue("NOT ISSUED reaches the sheet whole at $side mm", d.contains("NOT ISSUED\n"))
            assertFalse("no text record is the bare word ISSUED at $side mm", d.contains("\nISSUED\n"))
            // Scoped to this status on purpose. The sheet has other sentences that legitimately end at NOT
            // ("CLEAR COVER: NOT DEFINED (...)" wraps on the words after it), so a blanket "no record ends at NOT"
            // would fail on a correct sheet - which is exactly what it did on this test's first CI run.
            assertFalse("the status is not split before its last word at $side mm", d.contains("steel cost NOT\n"))
        }
    }
}
