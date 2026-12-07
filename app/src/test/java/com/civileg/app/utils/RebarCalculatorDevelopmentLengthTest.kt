package com.civileg.app.utils

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rebar tool's ACI 318 and SBC 304 development lengths are the shared helper's, so these tests feed one bar through
 * the tool and require the helper's number. They also pin the one place the two codes differ in this clause: Table
 * 25.4.2.2 breaks at Dia 20 for SBC 304-CR-18 and at "No. 19 and smaller" for ACI 318M-14, so a Dia 20 bar takes
 * k = 1.4 under SBC and k = 1.1 under ACI.
 */
class RebarCalculatorDevelopmentLengthTest {

    private val db16 = 16.0
    private val db20 = 20.0
    private val fy = 400.0
    private val fcu = 25.0

    @Test
    fun dia16OtherCasesIsTheHelperNumberUnderBothCodes() {
        val aci = RebarCalculator.developmentLengthACI(db16, fcu, fy, RebarCalculator.DesignCode.ACI_318)
        val sbc = RebarCalculator.developmentLengthACI(db16, fcu, fy, RebarCalculator.DesignCode.SBC_304)
        // fy / (1.4 sqrt(0.8 x 25)) x 16 = 1022.2 mm
        assertEquals(1022.2, aci.modifiedLd, 0.1)
        assertEquals(1022.2, sbc.modifiedLd, 0.1)
        assertEquals(RebarCalculator.DesignCode.ACI_318, aci.code)
        assertEquals(RebarCalculator.DesignCode.SBC_304, sbc.code)
    }

    @Test
    fun dia20TakesK14UnderSbcAndK11UnderAci() {
        val sbc = RebarCalculator.developmentLengthACI(db20, fcu, fy, RebarCalculator.DesignCode.SBC_304)
        val aci = RebarCalculator.developmentLengthACI(db20, fcu, fy, RebarCalculator.DesignCode.ACI_318)
        // f'c = 0.8 x 25 = 20 MPa. SBC: Dia 20 and smaller, k = 1.4 -> 1277.8 mm. ACI: No. 19 and smaller, so a 20 mm
        // bar is a large bar, k = 1.1 -> 1626.2 mm.
        assertEquals(1277.8, sbc.modifiedLd, 0.1)
        assertEquals(1626.2, aci.modifiedLd, 0.1)
    }

    @Test
    fun spacingAndCoverMetTakesTheTablesOwnRow() {
        val met = RebarCalculator.developmentLengthACI(
            db16, fcu, fy, RebarCalculator.DesignCode.ACI_318, spacingAndCoverMet = true
        )
        // k = 2.1 for a small bar with the first row of Table 25.4.2.2 satisfied: 681.5 mm
        assertEquals(681.5, met.modifiedLd, 0.1)
    }

    @Test
    fun theThreeHundredMillimetreMinimumIsApplied() {
        val small = RebarCalculator.developmentLengthACI(6.0, 40.0, 250.0, RebarCalculator.DesignCode.ACI_318)
        assertEquals(300.0, small.modifiedLd, 0.001)
        assertTrue(small.basicLd < 300.0)
    }

    @Test
    fun noExcessReductionAndTheNoteNamesTheClause() {
        val r = RebarCalculator.developmentLengthACI(db16, fcu, fy, RebarCalculator.DesignCode.ACI_318)
        assertEquals(1.0, r.excessRebarModifier, 0.0)
        assertEquals(1.0, r.confinementModifier, 0.0)
        assertTrue(r.notes.any { it.contains("25.4.10.2") })
    }
    @Test
    fun ecpStraightDeformedTensionIsEq466() {
        val r = RebarCalculator.developmentLengthECP(16.0, 400.0, 25.0)
        // alpha 1.00, beta 0.75, eta 1.00, fbu = 0.30 sqrt(25/1.5): 852.0 mm
        assertEquals(852.0, r.modifiedLd, 0.1)
    }

    @Test
    fun ecpRatioAppliesOnlyToAFlexuralMemberAndTheMinimumStillGoverns() {
        val notFlexural = RebarCalculator.developmentLengthECP(16.0, 400.0, 25.0, excessReinforcementRatio = 1.5)
        val flexural = RebarCalculator.developmentLengthECP(
            16.0, 400.0, 25.0, excessReinforcementRatio = 1.5, flexuralMember = true
        )
        assertEquals(852.0, notFlexural.modifiedLd, 0.1)
        // 852.0 / 1.5 = 568.0, so the (ج) minimum of 40 phi = 640 mm governs the reduced length.
        assertEquals(640.0, flexural.modifiedLd, 0.1)
    }

    @Test
    fun ecpPlainAndCompressionBarsUseTheOtherCellsOfTable48() {
        val plain = RcDevelopmentLength.ecpTension(25.0, 400.0, 16.0, surface = RcDevelopmentLength.Surface.PLAIN)
        val comp = RcDevelopmentLength.ecpTension(25.0, 400.0, 16.0, stress = RcDevelopmentLength.Stress.COMPRESSION)
        // plain tension: beta 1.00 -> 1136.0 mm, above the 35 phi = 560 mm floor.
        assertEquals(1136.0, plain.length, 0.5)
        // deformed compression: beta 0.45 -> 511.2 mm, so the 40 phi = 640 mm floor governs.
        assertEquals(640.0, comp.length, 0.1)
    }

    @Test
    fun ecpEtaIsInertOnACompressionBar() {
        val tension = RcDevelopmentLength.ecpTension(45.0, 500.0, 12.0)
        val tensionTop = RcDevelopmentLength.ecpTension(45.0, 500.0, 12.0, topBarWithMoreThan300mmBelow = true)
        val comp = RcDevelopmentLength.ecpTension(45.0, 500.0, 12.0, stress = RcDevelopmentLength.Stress.COMPRESSION)
        val compTop = RcDevelopmentLength.ecpTension(
            45.0, 500.0, 12.0, topBarWithMoreThan300mmBelow = true, stress = RcDevelopmentLength.Stress.COMPRESSION
        )
        assertEquals(595.3, tension.length, 0.6)
        assertEquals(774.0, tensionTop.length, 0.6)
        // 1.30 would give 774.0 on the compression bar; the floor of 480 mm is what the clause gives either way.
        assertEquals(480.0, comp.length, 0.1)
        assertEquals(480.0, compTop.length, 0.1)
    }
}
