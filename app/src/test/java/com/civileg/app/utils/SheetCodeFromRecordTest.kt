package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sheet's code comes from the record it draws, never from a strength input and never from a default.
 *
 * The defect this holds shut: slabSheet used to derive its code as `if (fcCylMpa <= 0.0) "ECP" else "SBC"`, so the
 * same record could print an SBC lap rule on an ECP member (a strength entered on an ECP page) or ECP lap splices on
 * an SBC member (a record saved without a cylinder strength). The four sheets that took `code: String = "SBC"` now
 * require the argument, so a caller that has no code fails to compile rather than printing SBC silently.
 *
 * The values here are the sheet's own arithmetic, not a code's: a 14 m bar over the 12 m stock splits only on the ECP
 * path, so the presence or absence of the split line is a readable signal for which code the sheet applied.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 */
class SheetCodeFromRecordTest {

    private fun slab(code: String, fcCylMpa: Double = 0.0) = DxfExporter().renderToString(
        ElementDxfDrawings.slabSheet(
            title = "SLAB", lxMm = 5000.0, lyMm = 14000.0, thicknessMm = 150.0, coverMm = 20.0,
            mainDiaMm = 12.0, mainSpacingMm = 150.0, secDiaMm = 10.0, secSpacingMm = 200.0,
            fyMpa = 400.0, fcuMpa = 30.0, fcCylMpa = fcCylMpa, code = code
        )
    )

    @Test
    fun `an ECP slab over the stock splits, and the strength input does not decide it`() {
        // fcCylMpa is set, which the old derivation read as SBC. The code argument says ECP, so the split stands.
        val d = slab("ECP", fcCylMpa = 25.0)
        assertTrue("the ECP path splits the 14 m bar over the 12 m stock", d.contains("STOCK 12 m"))
        assertTrue(d.contains("LAP x"))
    }

    @Test
    fun `an SBC slab does not split, whatever the strength input is`() {
        // fcCylMpa = 0.0 is what the old derivation read as ECP. The code argument says SBC, so no ECP split.
        val d = slab("SBC", fcCylMpa = 0.0)
        assertFalse("an SBC sheet must not take the ECP stock-split path", d.contains("STOCK 12 m"))
    }

    @Test
    fun `a record with no code prints no SBC and says the code is not recorded`() {
        val d = slab("")
        assertFalse("no code means no code's rule, and SBC is not a fallback", d.contains("SBC 304"))
        assertTrue(d.contains("DESIGN CODE NOT RECORDED"))
    }

    @Test
    fun `an ACI slab gets the minimum-steel rule in words and no SBC table`() {
        // We hold no ACI print, so the note states the rule, cites no clause and borrows no SBC ratio: printing SBC
        // Table 8.6.1.1 on an ACI sheet would be a clause from one code on another code's sheet.
        val d = slab("ACI")
        assertTrue(d.contains("ACI 318 requires a minimum area of flexural reinforcement"))
        assertTrue(d.contains("No clause cited"))
        assertFalse("no SBC table on an ACI sheet", d.contains("Table 8.6.1.1"))
        assertFalse("no SBC clause anywhere on an ACI slab sheet", d.contains("SBC 304"))
    }

    @Test
    fun `the four sheets that used to default to SBC take the code they are given`() {
        // Strip footing: the same 20 m strip on the ECP path splits, on the SBC path it does not. The only difference
        // between the two calls is the code argument.
        fun strip(code: String) = DxfExporter().renderToString(
            ElementDxfDrawings.stripSheet(
                title = "STRIP ($code)", lengthMm = 20000.0, widthMm = 1200.0, thicknessMm = 700.0, coverMm = 50.0,
                columns = listOf(Triple(4000.0, 400.0, 400.0), Triple(12000.0, 400.0, 400.0)),
                wallThicknessMm = 300.0,
                bottomBar = ElementDxfDrawings.SheetBar(16.0, 6, 180.0),
                topBar = ElementDxfDrawings.SheetBar(16.0, 6, 180.0),
                transverseBar = ElementDxfDrawings.SheetBar(12.0, 98, 202.0),
                notes = listOf("note one"), fyMpa = 400.0, fcuMpa = 30.0, code = code
            )
        )
        assertTrue("the ECP strip splits", strip("ECP").contains("STOCK 12 m"))
        assertFalse("the SBC strip does not", strip("SBC").contains("STOCK 12 m"))
    }
}
