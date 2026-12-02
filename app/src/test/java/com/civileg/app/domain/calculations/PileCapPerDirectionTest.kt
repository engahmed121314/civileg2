package com.civileg.app.domain.calculations

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pile cap with a 3 x 2 group (3 piles along x, 2 along y), D600 @ 1800, column 400 x 400, P = 3000 kN service,
 * fcu 30, fy 400, cover 75. The two directions are no longer the same: the section moment along x comes from the
 * 2 piles at x = 1800 (lever arm 1.6 m), along y from the 3 piles at y = 900 (lever arm 0.7 m).
 *   ACI (factor 1.6, R = 800 kN): Mu x = 2 x 800 x 1.6 = 2560 kN.m, Mu y = 3 x 800 x 0.7 = 1680 kN.m
 *   SBC (factor 1.7, R = 850 kN): Mu x = 2720 kN.m, Mu y = 1785 kN.m
 * Numbers below were reproduced by an independent script of the same statics (and that script reproduced the unchanged
 * 4-pile and 9-pile cases of the older tests).
 */
class PileCapPerDirectionTest {
    private val input = PileCapInput(
        axialLoad = 3000.0, numberOfPiles = 6, pileDiameter = 600.0, pileSpacing = 1800.0,
        columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0,
        pileGroupPattern = "3x2"
    )

    @Test fun aciSizesAndDesignsBothDirections() {
        val r = ACIPileFoundation().designPileCap(input)
        assertEquals(4560.0, r.capWidth, 0.01)   // 3600 + 600 + 2 x 180 (pile edge + overhang)
        assertEquals(2760.0, r.capLength, 0.01)  // 1800 + 600 + 2 x 180
        assertEquals(1050.0, r.capThickness, 0.01)
        assertEquals(7664.70, r.reinforcementAlongX!!.requiredArea, 1.0)   // 2560 kN.m, lower layer d = 955: flexure governs (As,min 0.0020*2760*1050 = 5796)
        assertEquals(9576.00, r.reinforcementAlongY!!.requiredArea, 0.5)  // 1680 kN.m on the 4560 mm width: As,min governs, 0.0020*4560*1050
        assertEquals(r.reinforcementAlongY!!.requiredArea, r.flexuralReinforcement.requiredArea, 1e-9)
        assertTrue(r.reinforcementAlongX!!.area >= r.reinforcementAlongX!!.requiredArea)
        assertTrue(r.reinforcementAlongY!!.area >= r.reinforcementAlongY!!.requiredArea)
        assertEquals(0.9273, r.punchingShearStress, 0.001)
        assertEquals(0.6070, r.beamShearStress, 0.001)
        assertTrue(r.punchingShearOk && r.beamShearOk)
    }

    @Test fun sbcSizesAndDesignsBothDirections() {
        val r = SBCPileFoundation().designPileCap(input)
        assertEquals(4560.0, r.capWidth, 0.01)
        assertEquals(2760.0, r.capLength, 0.01)
        assertEquals(1100.0, r.capThickness, 0.01)
        assertEquals(7729.11, r.reinforcementAlongX!!.requiredArea, 0.5)
        assertEquals(5116.97, r.reinforcementAlongY!!.requiredArea, 0.5)
        assertEquals(r.reinforcementAlongX!!.requiredArea, r.flexuralReinforcement.requiredArea, 1e-9)
        // the 0.0020 Ag minimum (0.0020 x 4560 x 1100 = 10032 mm2) is provided along y even though it needs less
        assertTrue(r.reinforcementAlongY!!.area >= 10032.0)
        assertEquals(0.9030, r.punchingShearStress, 0.001)
        assertEquals(0.6129, r.beamShearStress, 0.001)
        assertTrue(r.punchingShearOk && r.beamShearOk)
    }

    @Test fun ecpSizesFromThePilePositionsAndDesignsBothDirections() {
        val r = ECPPileFoundation().designPileCap(input)
        assertEquals(5000.0, r.capWidth, 0.01)   // (3600 + 600 + 2 x 400) rounded up to 50
        assertEquals(3200.0, r.capLength, 0.01)  // (1800 + 600 + 2 x 400)
        assertNotNull(r.reinforcementAlongX)
        assertNotNull(r.reinforcementAlongY)
        assertTrue(r.reinforcementAlongX!!.area >= r.reinforcementAlongX!!.requiredArea)
        assertTrue(r.reinforcementAlongY!!.area >= r.reinforcementAlongY!!.requiredArea)
        assertTrue(r.beamShearOk)
    }

    @Test fun momentAboutYRaisesTheXDirectionDesignAndThicknessInTheAciCase() {
        val none = ACIPileFoundation().designPileCap(input)
        val withMoment = ACIPileFoundation().designPileCap(input.copy(momentY = 300.0))
        // My = 300 x 1.6 gives R = 800 +/- 66.67 kN on the piles at x = +/-1800: Mu x = 2 x 866.67 x 1.6 = 2773.33 kN.m (was 2560.0)
        assertEquals(1150.0, withMoment.capThickness, 0.01)
        assertTrue(withMoment.capThickness > none.capThickness)
        assertEquals(7491.03, withMoment.reinforcementAlongX!!.requiredArea, 1.0)  // flexure now governs (As,min 0.0020*2760*1150 = 6348, Table 7.6.1.1)
    }

    @Test fun everyCodeSaysWhatItDidNotCheck() {
        listOf(ACIPileFoundation().designPileCap(input), SBCPileFoundation().designPileCap(input), ECPPileFoundation().designPileCap(input))
            .forEach { r ->
                assertTrue(r.notes.any { it.contains("Deep-beam") })
                // pile (b) added the pile punching check, so the old "column only" note was replaced by one that states the column
                // assumption (interior column) and that the pile check uses the equivalent square and the cap outline
                assertTrue(r.notes.any { it.contains("Column punching assumes an interior column") })
                assertTrue(r.notes.any { it.contains("factored by") })
            }
    }

    @Test fun aPatternThatDoesNotGiveNPilesFallsBackToTheStandardLayoutWithANote() {
        val r = ACIPileFoundation().designPileCap(input.copy(numberOfPiles = 2, pileGroupPattern = "2x2"))
        assertEquals(1800.0 + 600.0 + 360.0, r.capWidth, 0.01)  // 2 piles along x
        assertEquals(600.0 + 360.0, r.capLength, 0.01)
        assertTrue(r.notes.any { it.contains("does not give 2 piles") })
    }

    @Test fun pilePunchingIsReportedForEveryCode() {
        // 4 piles D600 @1800, no moment, ACI: R = 3200/4 = 800 kN, d = 655: 0.5690 vs 0.75 x 0.33 x sqrt(24) = 1.2125 MPa
        val four = PileCapInput(axialLoad = 2000.0, numberOfPiles = 4, pileDiameter = 600.0, pileSpacing = 1800.0,
            columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
        val aci = ACIPileFoundation().designPileCap(four)
        assertEquals(750.0, aci.capThickness, 0.01)
        assertEquals(0.5690, aci.pilePunchingStress, 0.0005)
        assertEquals(1.2125, aci.pilePunchingCapacity, 0.001)
        assertTrue(aci.pilePunchingOk)
        val sbc = SBCPileFoundation().designPileCap(four)
        assertTrue(sbc.pilePunchingOk)
        assertTrue(sbc.pilePunchingCapacity > 0.0 && sbc.pilePunchingStress > 0.0)
        val ecp = ECPPileFoundation().designPileCap(four)
        assertTrue(ecp.pilePunchingOk)
        assertTrue(ecp.pilePunchingCapacity > 0.0 && ecp.pilePunchingStress > 0.0)
    }
}
