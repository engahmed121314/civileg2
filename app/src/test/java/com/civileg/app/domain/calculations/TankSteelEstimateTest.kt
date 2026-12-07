package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankSteelEstimate
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank steel estimate is one blanket ratio of 120 kg per m3 of concrete, not a take-off from the designed bars.
 * Where a tank issues a bar schedule its total is the quantity and this estimate prints beside it as a record; where it
 * issues none (a circular base, or a base the engine records with one mat) the estimate is the only steel figure, and
 * the note says so about that tank rather than about tanks in general. The ratio has to be one value so a printed basis
 * cannot drift from the number it describes.
 */
class TankSteelEstimateTest {

    private fun ecp() = ECPTank().calculateTank(6000.0, 6000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND, false)
    private fun sbc() = SBCTank().calculateTank(6000.0, 6000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
    private fun aci() = ACITank().calculateTank(6000.0, 6000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)

    @Test fun theRatioIsTheSameOneEverywhere() {
        assertEquals(120.0, TankSteelEstimate.KG_PER_M3, 0.0)
        listOf(ecp(), sbc(), aci()).forEach { r ->
            assertEquals(TankSteelEstimate.KG_PER_M3 * r.concreteVolume, r.steelWeight, 1e-6)
        }
    }

    @Test fun theNoteNamesTheRatioAndSaysItIsNotATakeOff() {
        assertTrue(TankSteelEstimate.NOTE.contains("120 kg/m3"))
        assertTrue(TankSteelEstimate.NOTE.contains("not a take-off from the designed bars"))
        // "this tank", not "no tank": the app now issues a schedule for a rectangular tank, so a note claiming no tank
        // schedule exists would be false on the sheet it is printed on. The note only prints where there is none.
        assertTrue(TankSteelEstimate.NOTE.contains("this tank issues no bar schedule"))
    }

    @Test fun theNoteIsTheOneTheRowPrints() {
        // BoqEstimator.tankRows, the drawing summary and the tank screen all print this same string, so the basis cannot
        // say 120 while the engine uses something else.
        assertEquals(
            "app estimate 120 kg/m3 x concrete volume, not a take-off from the designed bars (this tank issues no bar schedule)",
            TankSteelEstimate.NOTE
        )
    }
}
