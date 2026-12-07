package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankSteelEstimate
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank steel estimate is one blanket ratio of 120 kg per m3 of concrete, not a take-off from the designed bars.
 * It is no longer the quantity: the steel weight is the take-off of the designed bars (TankSteelTakeoff), and this
 * ratio prints beside it as a record. The ratio has to be one value so a printed basis cannot drift from the number
 * it describes.
 */
class TankSteelEstimateTest {

    /**
     * The result the screen, the PDF and the BOQ read: CalculatorEngine maps the engine's own result onto it.
     * designTank is an instance method (CalculatorEngine.kt, called as calculatorEngine.designTank in TankViewModel), so
     * the engine is built here the way the other engine tests build it: a relaxed mock settings manager, which this path
     * never reads.
     */
    private fun mapped() = CalculatorEngine(io.mockk.mockk(relaxed = true))
        .designTank(TankType.RECTANGULAR_GROUND, 50.0, 3.0, 30.0, 420.0)

    @Test fun theRatioIsTheSameOneEverywhereAndItIsOnlyARecord() {
        assertEquals(120.0, TankSteelEstimate.KG_PER_M3, 0.0)
        val r = mapped()
        // The estimate is kept on the result, but the steel weight is the take-off of the designed bars.
        assertEquals(TankSteelEstimate.KG_PER_M3 * r.concreteVolume, r.steelEstimateKg, 1e-6)
        assertTrue("steel weight must be a take-off, not the ratio", r.steelWeight > 0.0)
        assertTrue(
            "the take-off must differ from the blanket ratio",
            kotlin.math.abs(r.steelWeight - r.steelEstimateKg) > 1e-6
        )
    }

    @Test fun theTakeOffIsTheScheduleTotal() {
        // One arithmetic: the steel weight is the sum of the bar schedule the page and the PDF print, taken off the
        // same result object they hand to the schedule.
        val r = mapped()
        val bbs = BbsGenerator.generateTankBbs("T1", r, r.coverMm)
        assertEquals(bbs.sumOf { it.totalWeightKg }, r.steelWeight, 1e-6)
    }

    @Test fun theNoteNamesTheRatioAndSaysItIsNotATakeOff() {
        assertTrue(TankSteelEstimate.NOTE.contains("120 kg/m3"))
        // The note no longer claims to be the quantity: the take-off is.
        assertTrue(TankSteelEstimate.NOTE.contains("kept as a record"))
        assertTrue(TankSteelEstimate.NOTE.contains("take-off of the designed bars"))
    }

    @Test fun theNoteIsTheOneTheRowPrints() {
        // BoqEstimator.tankRows, the drawing summary and the tank screen all print this same string, so the basis cannot
        // say 120 while the engine uses something else.
        assertEquals(
            "app estimate 120 kg/m3 x concrete volume, kept as a record; the quantity is the take-off of the designed bars",
            TankSteelEstimate.NOTE
        )
    }
}
