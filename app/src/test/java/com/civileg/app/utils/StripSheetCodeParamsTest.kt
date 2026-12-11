package com.civileg.app.utils

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StripSheetCodeParamsTest {
    private fun strip(code: String = "SBC", fy: Double = 0.0, fcu: Double = 0.0, lengthMm: Double = 20000.0) =
        ElementDxfDrawings.stripSheet(
            "STRIP ($code)", lengthMm, 1200.0, 700.0, 50.0,
            listOf(Triple(4000.0, 400.0, 400.0), Triple(12000.0, 400.0, 400.0)), 300.0,
            ElementDxfDrawings.SheetBar(16.0, 6, 180.0),
            ElementDxfDrawings.SheetBar(16.0, 6, 180.0),
            ElementDxfDrawings.SheetBar(12.0, 98, 202.0),
            listOf("note one"), fyMpa = fy, fcuMpa = fcu, code = code
        )

    /** An ECP strip longer than the 12 m stock: the schedule must carry the split and its lap. */
    @Test fun ecpStripOverStockSplitsWithLapsWhenGivenTheDesignValues() {
        val d = DxfExporter().renderToString(strip(code = "ECP", fy = 400.0, fcu = 30.0))
        assertTrue(d.contains("STOCK 12 m"))
        assertTrue(d.contains("LAP x"))
    }

    /** An ECP sheet without the real fy/fcu used to draw silently with no stock split: it must refuse instead. */
    @Test fun ecpStripWithoutTheDesignValuesIsRefused() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            DxfExporter().renderToString(strip(code = "ECP"))
        }
        assertTrue("the refusal must name the missing inputs", e.message!!.contains("fyMpa/fcuMpa"))
    }

    /**
     * SBC now computes the stock split, so a strip longer than the 12 m stock carries the split and its lap.
     *
     * This test used to assert the opposite - that an SBC strip never carried a split - and that was the old
     * truth: SBC passed no design values to the detailing helper, so the sheet drew a 12 m bar in silence
     * whatever the length. The branch gives SBC the same computation ECP has, which is why the assertion and
     * the name both change rather than the code.
     */
    @Test fun sbcStripOverStockSplitsWithLapsWhenGivenTheDesignValues() {
        val d = DxfExporter().renderToString(strip(code = "SBC", fy = 400.0, fcu = 30.0))
        assertTrue("an SBC strip longer than one stock bar must carry the split", d.contains("STOCK 12 m"))
        assertTrue("the split must state its lap", d.contains("LAP x"))
    }
}
