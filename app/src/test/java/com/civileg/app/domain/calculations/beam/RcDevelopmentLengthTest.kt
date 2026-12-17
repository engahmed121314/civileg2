package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Expected values are hand-evaluated from the printed formulas (see RcDevelopmentLength KDoc). This class compiles and
 * runs against the real engine in the slice harness: the real InputGuard is compiled with only the locale helper
 * stubbed, so a refusal asserted here is the engine's own refusal and not a stub's. ECP Table 4-9 is a rounded design
 * table, so the formula is only required to land near its cells.
 */
class RcDevelopmentLengthTest {

    @Test
    fun ecpEq466_fcu30_fy400_phi16_bottomBar() {
        // fbu = 0.30*sqrt(30/1.5) = 1.34164; Ld/phi = 0.75*(400/1.15)/(4*1.34164) = 48.61; Ld = 777.8 mm
        val r = RcDevelopmentLength.ecpTension(30.0, 400.0, 16.0)
        assertEquals(0.30 * sqrt(20.0), 1.34164, 1e-4)
        assertEquals(48.61 * 16.0, r.formulaLength, 1.0)
        assertEquals(640.0, r.minimum, 1e-9) // 40 phi governs over 300 mm
        assertEquals(r.formulaLength, r.length, 1e-9)
    }

    @Test
    fun ecpTopBarUsesEta130() {
        val bottom = RcDevelopmentLength.ecpTension(30.0, 400.0, 16.0)
        val top = RcDevelopmentLength.ecpTension(30.0, 400.0, 16.0, topBarWithMoreThan300mmBelow = true)
        assertEquals(1.3, top.formulaLength / bottom.formulaLength, 1e-9)
    }

    @Test
    fun ecpFormulaIsCloseToTable49Tension_deformed_fy400() {
        // Table 4-9, tension, high-grade deformed fy 400/420: fcu 20->60, 25->55, 30->50, 35->45, 40->42 (x phi).
        val table = mapOf(20.0 to 60.0, 25.0 to 55.0, 30.0 to 50.0, 35.0 to 45.0, 40.0 to 42.0)
        for ((fcu, mult) in table) {
            val perPhi = RcDevelopmentLength.ecpTension(fcu, 400.0, 1.0).formulaLength
            assertTrue("fcu=$fcu formula ${perPhi}phi vs table ${mult}phi", kotlin.math.abs(perPhi - mult) <= 2.5)
        }
    }

    @Test
    fun ecpMinimumGovernsForShortLengthsAndIsNeverBelow300() {
        val r = RcDevelopmentLength.ecpTension(60.0, 240.0, 10.0)
        assertTrue(r.length >= 400.0 - 1e-9) // 40 phi = 400 mm
        assertTrue(RcDevelopmentLength.ecpTension(60.0, 240.0, 6.0).length >= 300.0)
    }

    /**
     * ECP 203 4-2-5-4-4-1: Ld is item (b)'s length and item (b) carries the spacing condition (centre distance not
     * less than 1.3 times the lap). The light-stress condition belongs to item (c), whose length is 1.3 Ld, so it
     * cannot shorten the lap: the old version returned Ld for it and produced a lap shorter than the print allows.
     */
    @Test
    fun ecpLapIsLdOnlyWhenTheSpacingConditionOfItemBIsMet() {
        // (b): centre spacing at 1.3 Ld exactly -> Ld
        assertEquals(1000.0, RcDevelopmentLength.ecpTensionLap(1000.0, 2.0, 0.5, centreSpacingMm = 1300.0), 1e-9)
        // one millimetre short of the condition, however lightly stressed the section is -> 1.3 Ld
        assertEquals(1300.0, RcDevelopmentLength.ecpTensionLap(1000.0, 2.0, 0.5, centreSpacingMm = 1299.0), 1e-9)
        // spacing not shown at all is not a satisfied condition -> 1.3 Ld
        assertEquals(1300.0, RcDevelopmentLength.ecpTensionLap(1000.0, 2.0, 0.5), 1e-9)
        assertEquals(1300.0, RcDevelopmentLength.ecpTensionLap(1000.0, null, null), 1e-9)
        // and the basis says which item produced the number
        assertEquals("4-2-5-4-4-1 (b)", RcDevelopmentLength.ecpTensionLapResult(1000.0, 1400.0, null, null).item)
        assertEquals("4-2-5-4-4-1 (c)", RcDevelopmentLength.ecpTensionLapResult(1000.0, 1200.0, null, null).item)
    }

    /**
     * Eq 4-66 against the print's own tabulation (Table 4-9, eta 1.0, fcu 25): a deformed bar in tension gives
     * 0.75 x (fy/1.15) / (4 x 0.30 x sqrt(25/1.5)) x phi, which is 55.92 phi at fy 420 against the table's 55, and
     * 66.56 phi at fy 500 against the table's 67. The table is the equation evaluated, so these two cells pin the
     * coefficients this file uses.
     */
    @Test
    fun ecpEquation466MatchesThePrintedTableCells() {
        assertEquals(55.92, RcDevelopmentLength.ecpTension(25.0, 420.0, 1.0).formulaLength, 0.01)
        assertEquals(66.56, RcDevelopmentLength.ecpTension(25.0, 500.0, 1.0).formulaLength, 0.01)
    }

    @Test
    fun sbcTable25422_largeBar_otherCases() {
        // fc' 30, fy 420, db 25, other cases large bar k=1.1, psi_t=psi_e=psi_s=1:
        // ld = 420/(1.1*sqrt(30))*25 = 420/(1.1*5.4772)*25 = 1742.7 mm
        val r = RcDevelopmentLength.aciSbcTension(30.0, 420.0, 25.0, smallBarLimitMm = 20.0)
        assertEquals(1742.7, r.formulaLength, 1.0)
        assertEquals(r.formulaLength, r.length, 1e-9)
    }

    @Test
    fun sbcTable25422_smallBar_metSpacing_noPsiS() {
        // fc' 30, fy 420, db 16 (small), spacing+cover met k=2.1, no separate psi_s (size effect is in k):
        // ld = 420/(2.1*5.4772)*16 = 584.2 mm -> above 300
        val r = RcDevelopmentLength.aciSbcTension(30.0, 420.0, 16.0, 20.0, spacingAndCoverMet = true)
        assertEquals(584.2, r.formulaLength, 1.0)
    }

    @Test
    fun aci19mmLimitTreatsA20mmBarAsLarge_sbcTreatsItAsSmall() {
        val aci = RcDevelopmentLength.aciSbcTension(30.0, 420.0, 20.0, smallBarLimitMm = 19.0)
        val sbc = RcDevelopmentLength.aciSbcTension(30.0, 420.0, 20.0, smallBarLimitMm = 20.0)
        assertTrue(aci.formulaLength > sbc.formulaLength)
    }

    @Test
    fun aciSbcMinimumIs300AndLapIsClassBByDefault() {
        val r = RcDevelopmentLength.aciSbcTension(60.0, 240.0, 6.0, 20.0, spacingAndCoverMet = true)
        assertEquals(300.0, r.length, 1e-9)
        assertEquals(1.3 * 1000.0, RcDevelopmentLength.aciSbcTensionLap(1000.0), 1e-9)
        assertEquals(1000.0, RcDevelopmentLength.aciSbcTensionLap(1000.0, classB = false), 1e-9)
        assertEquals(300.0, RcDevelopmentLength.aciSbcTensionLap(100.0, classB = false), 1e-9)
    }

    @Test
    fun sbcHook_25431() {
        // fc' 30, fy 420, db 16: 0.24*420/5.4772*16 = 294.4 mm; 8db=128; 150 -> 294.4
        assertEquals(294.4, RcDevelopmentLength.sbcHookTension(30.0, 420.0, 16.0), 1.0)
        // small stress: 8 db or 150 governs
        assertEquals(150.0, RcDevelopmentLength.sbcHookTension(60.0, 100.0, 10.0), 1e-9)
    }

    /**
     * eta is a test on the concrete cast below the bar, not on the member: more than 300 mm gives 1.30, anything less
     * gives 1.00, and a position nobody stated gives nothing at all. The third case is the point - the app used to
     * reach for 1.00 there, which is a development length 30 per cent shorter than the print allows.
     */
    @Test
    fun etaFollowsTheConcreteBelowTheBarAndRefusesWhenItIsNotKnown() {
        assertEquals(1.30, RcDevelopmentLength.etaFromConcreteBelowMm(305.0)!!, 1e-9)
        assertEquals(1.00, RcDevelopmentLength.etaFromConcreteBelowMm(300.0)!!, 1e-9)
        assertEquals(1.00, RcDevelopmentLength.etaFromConcreteBelowMm(75.0)!!, 1e-9)
        assertNull(RcDevelopmentLength.etaFromConcreteBelowMm(null))
    }
}
