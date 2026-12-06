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
 * The tank steel quantity is one blanket ratio of 120 kg per m3 of concrete, not a take-off from the designed bars, and
 * the tank bar schedule is withheld. Every surface that prints the number has to carry that basis, and the ratio has to
 * be one value so a printed basis cannot drift from the number it describes.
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
        assertTrue(TankSteelEstimate.NOTE.contains("no tank bar schedule is issued"))
    }

    @Test fun theNoteIsTheOneTheRowPrints() {
        // BoqEstimator.tankRows, the drawing summary and the tank screen all print this same string, so the basis cannot
        // say 120 while the engine uses something else.
        assertEquals(
            "app estimate 120 kg/m3 x concrete volume, not a take-off from the designed bars (no tank bar schedule is issued)",
            TankSteelEstimate.NOTE
        )
    }
}
