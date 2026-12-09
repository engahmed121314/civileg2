package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The slab sheet takes its design code from the page, and an ECP bar takes an ECP lap or none.
 *
 * Before this, the sheet read `fcCylMpa <= 0` as ECP and anything else as SBC, so an ACI slab arrived on the SBC
 * branch, and an ECP bar whose lap could not be computed fell through to the SBC/ACI Class B formula. These four
 * assertions are on the rendered sheet, because the branch is only wrong where a reader sees it: the stock line in
 * the bar-shapes panel, or the sentence that says the lap was not computed.
 */
class SlabSheetCodeTest {

    /** A 13 m long span: the secondary bar (13000 - 2 x 20 = 12960 mm) is over the 12 m stock, so it laps. */
    private fun sheet(code: DesignCode, fy: Double, fcu: Double, fcCyl: Double): String =
        DxfExporter().renderToString(
            ElementDxfDrawings.slabSheet(
                title = "SLAB TEST", lxMm = 5000.0, lyMm = 13000.0, thicknessMm = 200.0, coverMm = 20.0,
                mainDiaMm = 16.0, mainSpacingMm = 150.0, secDiaMm = 12.0, secSpacingMm = 200.0,
                fyMpa = fy, fcuMpa = fcu, fcCylMpa = fcCyl, code = code
            )
        )

    @Test
    fun anEcpSheetWithBothStrengthsSplitsWithEcpLaps() {
        val dxf = sheet(DesignCode.ECP, fy = 400.0, fcu = 30.0, fcCyl = 0.0)
        assertTrue("the ECP stock split is on the schedule", dxf.contains("STOCK 12 m:"))
        assertFalse("no refusal on a sheet whose lap was computed", dxf.contains("NOT SUPPLIED"))
    }

    @Test
    fun anEcpSheetWithNoStrengthRefusesInsteadOfBorrowingTheSbcLap() {
        val dxf = sheet(DesignCode.ECP, fy = 0.0, fcu = 30.0, fcCyl = 0.0)
        assertTrue("the sheet says the lap was not computed and why", dxf.contains("NOT SUPPLIED"))
        assertTrue("the sentence names the missing input", dxf.contains("fy"))
        assertFalse("no stock split is invented without a strength", dxf.contains("STOCK 12 m:"))
    }

    @Test
    fun anAciSheetNeverPrintsTheEcpRefusal() {
        val dxf = sheet(DesignCode.ACI, fy = 400.0, fcu = 25.0, fcCyl = 25.0)
        assertFalse("an ACI sheet does not carry an ECP refusal", dxf.contains("NOT SUPPLIED"))
        assertFalse("and it does not take the ECP splice either", dxf.contains("STOCK 12 m:"))
    }

    @Test
    fun anEcpSheetThatAlsoCarriesACylinderStrengthStillTakesTheEcpLap() {
        // The old inference read any fcCylMpa > 0 as SBC and dropped the ECP splice from an ECP slab.
        val dxf = sheet(DesignCode.ECP, fy = 400.0, fcu = 30.0, fcCyl = 25.0)
        assertTrue("the page's code decides, not the strength field", dxf.contains("STOCK 12 m:"))
        assertFalse(dxf.contains("NOT SUPPLIED"))
    }
}
