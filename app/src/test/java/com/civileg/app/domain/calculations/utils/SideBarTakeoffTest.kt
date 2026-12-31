package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mark 6 is the side bars' own line: counted on both faces, weighed from the drawn length between covers, and absent
 * when the design layer issued none. A takeoff that kept the old total for a beam with side bars would price a beam
 * without steel that is drawn on its sheet.
 */
class SideBarTakeoffTest {

    private fun of(sideBarsPerFace: Int, sideBarDiaMm: Double) = BeamSteelTakeoff.of(
        spanMm = 6000.0, widthMm = 300.0, depthMm = 700.0, coverMm = 40.0,
        bottomDiaMm = 16.0, bottomCount = 3, topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 8.0, supportSpacingMm = 100.0, midSpacingMm = 150.0,
        code = "ECP", fyMpa = 420.0, fcuMpa = 30.0,
        sideBarsPerFace = sideBarsPerFace, sideBarDiaMm = sideBarDiaMm
    )

    @Test
    fun `side bars are their own line, counted on both faces`() {
        val line = of(2, 10.0).line("6")
        assertNotNull(line)
        line!!
        assertEquals(4, line.count)
        assertEquals(6000.0 - 2.0 * 40.0, line.cutMm, 1e-9)
        assertTrue(line.kg > 0.0)
    }

    @Test
    fun `a beam with no side bars has no mark 6 and keeps its total`() {
        val withNone = of(0, 0.0)
        assertNull(withNone.line("6"))
        assertTrue(of(2, 10.0).totalKg > withNone.totalKg)
    }
}
