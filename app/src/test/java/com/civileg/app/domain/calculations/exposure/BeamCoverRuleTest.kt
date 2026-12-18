package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * A beam's cover comes from the same reads a column's does, and the page must supply what the read needs.
 *
 * The constant this replaces was 40 mm on every code. ECP Table 4-13's general group gives a beam 20 mm at
 * exposure class 1 and fcu above 25, so the constant was four times the code's own value on the mildest class and
 * exactly right only on class 4 above 25: that is why it survived.
 */
class BeamCoverRuleTest {

    private val interior = Exposure(SurfaceExposure.INTERIOR)
    private val row = EcpDurabilityRow.CARBONATION_VERY_DRY   // 20 mm: below every table value tested here

    private fun ecp(cls: EcpExposureClass, fcu: Double) = EcpColumnInputs(cls, fcu, row)

    private fun mm(outcome: CoverOutcome): Double {
        assertTrue("expected a cover, got a refusal", outcome is CoverOutcome.Cover)
        return (outcome as CoverOutcome.Cover).mm
    }

    @Test
    fun ecpAboveTwentyFive_classOneToFour_isTwentyToForty() {
        assertEquals(20.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, ecp(EcpExposureClass.FIRST, 30.0))), 1e-9)
        assertEquals(25.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, ecp(EcpExposureClass.SECOND, 30.0))), 1e-9)
        assertEquals(30.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, ecp(EcpExposureClass.THIRD, 30.0))), 1e-9)
        assertEquals(40.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, ecp(EcpExposureClass.FOURTH, 30.0))), 1e-9)
    }

    @Test
    fun ecpAtOrBelowTwentyFive_classOneToFour_isTwentyFiveToFortyFive() {
        assertEquals(25.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, ecp(EcpExposureClass.FIRST, 25.0))), 1e-9)
        assertEquals(30.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, ecp(EcpExposureClass.SECOND, 25.0))), 1e-9)
        assertEquals(35.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, ecp(EcpExposureClass.THIRD, 25.0))), 1e-9)
        assertEquals(45.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, ecp(EcpExposureClass.FOURTH, 25.0))), 1e-9)
    }

    @Test
    fun ecpCoverNeverFallsBelowTheLargestBarDiameter() {
        // Class 1 above 25 gives 20 mm; a 32 mm bar raises it, the table's footnote.
        assertEquals(32.0, mm(BeamCoverRule.cover(DesignCode.ECP, interior, 32.0, ecp(EcpExposureClass.FIRST, 30.0))), 1e-9)
    }

    @Test
    fun ecpWithoutTheDurabilityRowRefusesAndNamesIt() {
        val refused = BeamCoverRule.cover(DesignCode.ECP, interior, 16.0, null)
        assertTrue(refused is CoverOutcome.Refused)
        val reason = (refused as CoverOutcome.Refused).reasonEn
        assertTrue(reason.contains("Tables 2-21 to 2-23"))
        assertTrue(reason.contains("durability row"))
        assertTrue(reason.contains("no cover is guessed"))
    }

    @Test
    fun sbcAndAciReadTheColumnRowsNotASecondCopy() {
        // Table 20.6.1.3.1, not exposed to weather or in contact with ground: beams, columns, pedestals and
        // tension ties, 40 mm. The same 40 the beam constant carried, now produced by a row.
        assertEquals(40.0, mm(BeamCoverRule.cover(DesignCode.ACI, interior, 20.0)), 1e-9)
        assertEquals(40.0, mm(BeamCoverRule.cover(DesignCode.SBC, interior, 20.0)), 1e-9)
        // Cast against and permanently in contact with ground: 75 mm, whatever the bar.
        assertEquals(75.0, mm(BeamCoverRule.cover(DesignCode.ACI, Exposure(SurfaceExposure.CAST_AGAINST_GROUND), 20.0)), 1e-9)
    }
}
