package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.base.SideReinforcementAnswer
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Side (skin) reinforcement, one test per code, each pinned to the numbers that code prints.
 *
 * The three codes do not share a rule here: ECP asks for bars above 600 mm with an area of 8 per cent of the tension
 * steel and a 300 mm spacing and prints no bar size or diameter rule; ACI and SBC ask above 900 mm for bars uniformly
 * distributed over h/2 from the tension face, spaced at s of 24.3.2, with no area minimum. A test that let one code's
 * number stand in for another's would pass while the page printed a rule nobody's clause contains.
 */
class SideReinforcementCodeTest {

    @Test
    fun `ECP asks for nothing at 600 mm and issues bars above it`() {
        val ecp = ECPBeam()
        val none = ecp.sideReinforcement(300.0, 600.0, 520.0, 1200.0, null)
        assertTrue(none is SideReinforcementAnswer.NoneRequired)
        assertEquals("ECP 203 §6-3-1-9 item 5", (none as SideReinforcementAnswer.NoneRequired).clause)
        val answer = ecp.sideReinforcement(300.0, 700.0, 620.0, 1200.0, null)
        assertTrue(answer is SideReinforcementAnswer.Issued)
        val bars = (answer as SideReinforcementAnswer.Issued).bars
        assertEquals("ECP 203 §6-3-1-9 item 5", bars.clause)
        assertTrue("spacing ${bars.spacingMm} must not exceed 300 mm", bars.spacingMm <= 300.0)
        assertTrue(
            "both faces ${bars.areaBothFacesMm2} must reach 8 per cent of 1200",
            bars.areaBothFacesMm2 >= 0.08 * 1200.0
        )
    }

    @Test
    fun `ECP issues no diameter rule above 900 mm`() {
        val ecp = ECPBeam()
        val shallow = (ecp.sideReinforcement(300.0, 800.0, 700.0, 2000.0, null) as SideReinforcementAnswer.Issued).bars
        val deep = (ecp.sideReinforcement(300.0, 1200.0, 1100.0, 2000.0, null) as SideReinforcementAnswer.Issued).bars
        assertEquals(
            "ECP prints no diameter rule, so depth alone must not change the bar size",
            shallow.diameterMm, deep.diameterMm
        )
        assertTrue(deep.basisNote.contains("No diameter rule is claimed"))
    }

    @Test
    fun `ECP states that the per face reading is open`() {
        val bars = (ECPBeam().sideReinforcement(300.0, 700.0, 620.0, 1200.0, null) as SideReinforcementAnswer.Issued).bars
        assertTrue(bars.basisNote.contains("that reading is open"))
    }

    @Test
    fun `ACI asks for nothing at 900 mm and spreads bars over h over 2 above it`() {
        val aci = ACIBeam()
        val none = aci.sideReinforcement(300.0, 900.0, 820.0, 2000.0, 200.0)
        assertTrue(none is SideReinforcementAnswer.NoneRequired)
        assertEquals("ACI 318 §9.7.2.3", (none as SideReinforcementAnswer.NoneRequired).clause)
        val bars = (aci.sideReinforcement(300.0, 1000.0, 900.0, 2000.0, 200.0) as SideReinforcementAnswer.Issued).bars
        assertEquals("ACI 318 §9.7.2.3", bars.clause)
        assertEquals(500.0, bars.extentMm, 1e-9)
        assertTrue("spacing ${bars.spacingMm} must not exceed the 24.3.2 cap of 200 mm", bars.spacingMm <= 200.0)
        assertTrue("no area minimum is claimed", bars.areaPerFaceMm2 > 0.0)
    }

    @Test
    fun `ACI issues no number when the 24_3_2 cap has not been computed`() {
        val answer = ACIBeam().sideReinforcement(300.0, 1000.0, 900.0, 2000.0, null)
        assertTrue(answer is SideReinforcementAnswer.NotIssued)
        assertTrue((answer as SideReinforcementAnswer.NotIssued).reason.contains("24.3.2"))
    }

    @Test
    fun `SBC uses its own clause number and its own threshold`() {
        val sbc = SBCBeam()
        val none = sbc.sideReinforcement(300.0, 900.0, 820.0, 2000.0, 200.0)
        assertTrue(none is SideReinforcementAnswer.NoneRequired)
        assertEquals("SBC 304 §9.7.2.3", (none as SideReinforcementAnswer.NoneRequired).clause)
        val bars = (sbc.sideReinforcement(300.0, 1200.0, 1100.0, 2000.0, 200.0) as SideReinforcementAnswer.Issued).bars
        assertEquals("SBC 304 §9.7.2.3", bars.clause)
        assertEquals(600.0, bars.extentMm, 1e-9)
    }
}
