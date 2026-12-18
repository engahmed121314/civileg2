package com.civileg.app.domain.calculations.stair

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stair anchorage length: one number, from the code clause, on every surface.
 *
 * The failure this pins: the sheet said in words that no anchorage length was computed
 * (ProfessionalStairDrawing:1342, "clause 4-2-5 is not implemented"), the report printed none, and the bar
 * schedule counted one anyway, from a second function of its own (BbsGenerator's StairTopBar). A length the
 * drawing never showed was priced into the steel, and nothing on the page said which of the two was the design.
 *
 * What is asserted here:
 *  - the length is the code clause applied to the bar the lane selected, not a constant: it moves with fcu, fy and
 *    the diameter exactly as ECP 203-2025 Eq. [4-66] with Eq. [4-67] moves, and the clause minimum governs where
 *    the formula would give less;
 *  - the lane engines carry it on their result, so nothing downstream has to compute it;
 *  - the string the drawing prints and the string the report prints are the same string, built from the same two
 *    numbers, and the extension the bar schedule cuts the top bar to is a field of the same object.
 */
class StairAnchorageTest {

    // ── The clause, worked by hand ────────────────────────────────────────────────────────────────────────
    // ECP 203-2025 4-2-5-1: Ld = alpha*beta*eta*(fy/gamma_s)/(4*fbu)*phi, fbu = 0.30*sqrt(fcu/gamma_c)
    // (Eq. [4-66], [4-67]), with the item (ج) minimum max(40 phi, 300 mm) for a ribbed bar.
    // fcu 25, fy 400: fbu = 0.30*sqrt(25/1.5) = 1.224745 N/mm2;
    //   (400/1.15)/(4*1.224745) = 347.8261/4.898979 = 70.9997; x alpha 1.00 x beta 0.75 = 53.2498 per phi.
    //   phi 16 -> 851.996 mm, minimum 640 -> 852 mm governs.
    //   phi 12 -> 638.997 mm, minimum 480 -> 639 mm governs.
    private val fcu = 25.0
    private val fy = 400.0

    /** Inclined length of a 3.000 m run with a 1.870 m rise: sqrt(3000^2 + 1870^2) = 3535.2 mm. */
    private val inclineMm = 3535.2

    @Test
    fun ecpLengthIsEq466AppliedToTheSelectedBar() {
        val a = StairAnchorageRule.ecp(
            mainDiaMm = 16.0, topDiaMm = 12.0, fcu = fcu, fy = fy, inclineMm = inclineMm
        )
        assertEquals("main phi 16: 0.75*(400/1.15)/(4*0.30*sqrt(25/1.5))*16", 852.0, a.mainDevelopmentMm, 0.5)
        assertEquals("top phi 12", 639.0, a.topDevelopmentMm, 0.5)
        assertEquals(16.0, a.mainBarDiameterMm, 0.0)
        assertEquals(12.0, a.topBarDiameterMm, 0.0)
        assertTrue("the lane recorded a length", a.isRecorded)
        assertEquals(StairAnchorageRule.ECP_CLAUSE, a.clause)
        // The same call the beam and the tank make: the stair cannot develop a different length for the same bar.
        assertEquals(
            RcDevelopmentLength.ecpTension(fcu, fy, 16.0, false, 1.0, RcDevelopmentLength.BarSurface.DEFORMED).length,
            a.mainDevelopmentMm, 1e-9
        )
    }

    @Test
    fun theClauseMinimumGovernsWhereTheFormulaWouldGiveLess() {
        // fcu 50, fy 400, phi 10: fbu = 0.30*sqrt(50/1.5) = 1.732051; 0.75*347.8261/(4*1.732051)*10 = 376.5 mm,
        // below the item (ج) minimum 40 phi = 400 mm, so 400 mm is the length.
        val a = StairAnchorageRule.ecp(mainDiaMm = 10.0, topDiaMm = 0.0, fcu = 50.0, fy = 400.0, inclineMm = inclineMm)
        assertEquals(400.0, a.mainDevelopmentMm, 0.5)
        assertEquals("no top bar designed: no top length and no extension", 0.0, a.topDevelopmentMm, 0.0)
        assertEquals(0.0, a.topExtensionMm, 0.0)
    }

    @Test
    fun theLengthMovesWithStrengthAndDiameterSoItIsNotAConstant() {
        val base = StairAnchorageRule.ecp(16.0, 0.0, 25.0, 400.0, inclineMm).mainDevelopmentMm
        val stronger = StairAnchorageRule.ecp(16.0, 0.0, 40.0, 400.0, inclineMm).mainDevelopmentMm
        val strongerSteel = StairAnchorageRule.ecp(16.0, 0.0, 25.0, 500.0, inclineMm).mainDevelopmentMm
        val biggerBar = StairAnchorageRule.ecp(20.0, 0.0, 25.0, 400.0, inclineMm).mainDevelopmentMm
        assertTrue("a stronger concrete develops in less length", stronger < base)
        assertTrue("a higher grade needs more length", strongerSteel > base)
        // 20/16 of the 16 mm length, since nothing but phi scales the formula here (the minimum does not govern).
        assertEquals(base * 20.0 / 16.0, biggerBar, 1.0)
    }

    @Test
    fun aLaneWithNoBarRecordsNoLength() {
        val none = StairAnchorageRule.ecp(0.0, 0.0, 25.0, 400.0, inclineMm)
        assertFalse(none.isRecorded)
        assertEquals("", none.sheetLine)
        assertEquals("", none.reportLine)
        assertEquals("", none.values)
        assertEquals(StairAnchorage(), StairAnchorage())
    }

    @Test
    fun aciAndSbcDivergeOnTheSizeEffectRowOfTable25422() {
        // ACI 318M-14 25.4.2.2: "No. 19 and smaller" (k 1.4) against SBC's "Dia 20 and smaller" (k 1.4). A phi 20
        // bar is small for SBC and large for ACI, so the two codes give it different lengths from the same fcu.
        val aci = StairAnchorageRule.aciSbc(DesignCode.ACI, 20.0, 0.8 * fcu, fy, inclineMm)
        val sbc = StairAnchorageRule.aciSbc(DesignCode.SBC, 20.0, 0.8 * fcu, fy, inclineMm)
        assertTrue("ACI takes phi 20 as a large bar (k 1.1), SBC as a small one (k 1.4)", aci.mainDevelopmentMm > sbc.mainDevelopmentMm)
        assertEquals(StairAnchorageRule.ACI_CLAUSE, aci.clause)
        assertEquals(StairAnchorageRule.SBC_CLAUSE, sbc.clause)
        // And neither is the ECP length for the same bar: three codes, three clauses.
        val ecp = StairAnchorageRule.ecp(20.0, 0.0, fcu, fy, inclineMm)
        assertNotEquals(ecp.mainDevelopmentMm, sbc.mainDevelopmentMm, 1.0)
    }

    // ── One statement, printed by every surface ───────────────────────────────────────────────────────────

    @Test
    fun theSheetLineAndTheReportLineCarryTheSameNumbersAndTheClause() {
        val a = StairAnchorageRule.ecp(16.0, 12.0, fcu, fy, inclineMm)
        // The drawing prints sheetLine, the report prints reportLine: both are the same values sentence.
        assertEquals("ANCHORAGE: ${a.values} (${a.clause})", a.sheetLine)
        assertEquals("${a.values} (${a.clause})", a.reportLine)
        assertTrue(a.sheetLine.contains("852"))
        assertTrue(a.sheetLine.contains("639"))
        assertTrue("the extension the schedule cuts to is printed with the lengths", a.sheetLine.contains("884"))
        assertTrue("the short citation travels with the number", a.sheetLine.contains("4-2-5-1"))
        assertTrue("the basis names the equation", a.basisLine.contains("4-66"))
    }

    @Test
    fun theTopBarExtensionIsL4OrTheDevelopmentLengthWhicheverIsLongerCappedAtHalfTheFlight() {
        // L/4 = 883.8 mm here, longer than the 639 mm development length, so L/4 governs the extension.
        val long = StairAnchorageRule.ecp(16.0, 12.0, fcu, fy, inclineMm)
        assertEquals(inclineMm / 4.0, long.topExtensionMm, 0.5)
        // A 2.000 m flight: L/4 = 500 mm against a 639 mm development length, so the development length governs.
        val short = StairAnchorageRule.ecp(16.0, 12.0, fcu, fy, 2000.0)
        assertEquals(639.0, short.topExtensionMm, 0.5)
        // A 600 mm flight: the 639 mm length is more than half the flight, so the cap holds the two support bars
        // apart at L/2 = 300 mm.
        val steeper = StairAnchorageRule.ecp(16.0, 12.0, fcu, fy, 600.0)
        assertEquals(300.0, steeper.topExtensionMm, 0.5)
    }

    // ── The lanes carry it: no caller computes a length ───────────────────────────────────────────────────

    private fun input(code: DesignCode) = StaircaseInput(
        span = 3.0, totalRise = 1.87, stairWidth = 1.2, waistThickness = 160.0,
        fcu = fcu, fy = fy, deadLoad = 6.0, liveLoad = 4.0, riserCount = 11, going = 300.0
    ).also { assertEquals(3.0, it.span, 0.0) }

    @Test
    fun theEcpLaneRecordsTheLengthOnItsOwnResult() {
        val r = ECPStaircase().designStaircase(input(DesignCode.ECP))
        assertTrue("the ECP lane records the anchorage", r.anchorage.isRecorded)
        assertEquals(DesignCode.ECP, r.designCode)
        // The main bar the lane selected, and its length from the clause: the two agree by construction, and the
        // sheet reads the second from the result rather than recomputing it from the first.
        assertEquals(
            RcDevelopmentLength.ecpTension(
                fcu, fy, r.anchorage.mainBarDiameterMm, false, 1.0, RcDevelopmentLength.BarSurface.DEFORMED
            ).length,
            r.anchorage.mainDevelopmentMm, 1e-9
        )
        assertTrue("the flight designs support top steel, so it has a top length", r.anchorage.topDevelopmentMm > 0.0)
        assertTrue(r.anchorage.topExtensionMm > 0.0)
        assertEquals(StairAnchorageRule.ECP_CLAUSE, r.anchorage.clause)
    }

    @Test
    fun theSbcAndAciLanesRecordTheirOwnClauseLength() {
        val sbc = SBCStaircase().designStaircase(input(DesignCode.SBC))
        val aci = ACIStaircase().designStaircase(input(DesignCode.ACI))
        assertTrue(sbc.anchorage.isRecorded)
        assertTrue(aci.anchorage.isRecorded)
        assertEquals(StairAnchorageRule.SBC_CLAUSE, sbc.anchorage.clause)
        assertEquals(StairAnchorageRule.ACI_CLAUSE, aci.anchorage.clause)
        // Neither lane designs support top steel, so neither records a top length or an extension.
        assertEquals(0.0, sbc.anchorage.topDevelopmentMm, 0.0)
        assertEquals(0.0, aci.anchorage.topExtensionMm, 0.0)
        assertNotEquals(
            "three lanes, three clauses: the same flight does not get one number for all codes",
            sbc.anchorage.mainDevelopmentMm, aci.anchorage.mainDevelopmentMm, 0.5
        )
    }
}
