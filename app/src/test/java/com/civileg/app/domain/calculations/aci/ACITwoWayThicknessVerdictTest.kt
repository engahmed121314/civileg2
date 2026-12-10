package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The minimum thickness of a two-way slab is Table 8.3.1.1's value, and the result carries the comparison with the
 * provided thickness. Before this test the panel printed Table 7.3.1.1's strip value, 6000 / 20 = 300 mm, as a bare
 * number, and nothing compared it with the 200 mm provided.
 */
class ACITwoWayThicknessVerdictTest {

    private val simplySupported = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun design(providedMm: Double, fy: Double = 420.0, shortSpanMm: Double = 6000.0, longSpanMm: Double = 7500.0) = ACISlab().designTwoWaySlab(
        fcu = 30.0,
        fy = fy,
        slabThickness = providedMm,
        shortSpan = shortSpanMm,
        longSpan = longSpanMm,
        supportConditions = simplySupported,
        totalLoad = 12.0,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun theMinimumIsTheTwoWayTableValueAndTheRowSaysItIsNotMet() {
        // Table 8.3.1.1, exterior panel, no drop panels, fy 420: ln / 30 = 7500 / 30 = 250 mm against 200 mm provided.
        val s = design(200.0).shortDirection
        assertEquals(250.0, s.minThickness, 0.5)
        assertEquals(200.0, s.minThicknessProvided ?: 0.0, 1e-9)
        assertTrue(s.minThicknessMet == false)
        assertTrue(s.minThicknessBasis.orEmpty().contains("Table 8.3.1.1"))
        assertTrue(s.warnings.any { it.contains("NOT met") })
        // The row says which check the engineer still owes, not that the design failed.
        assertTrue(s.warnings.any { it.contains("deflection must be calculated") })
        assertFalse(s.warnings.any { it.contains("FAIL") })
    }

    @Test
    fun aPanelAtTheMinimumIsMetAndTheRowSaysSo() {
        val s = design(250.0).shortDirection
        assertTrue(s.minThicknessMet == true)
        assertEquals(250.0, s.minThickness, 0.5)
        assertFalse(s.warnings.any { it.contains("NOT met") })
    }

    @Test
    fun theOneWayTableNoLongerSuppliesTheTwoWayMinimum() {
        // 6000 / 20 = 300 mm was the strip value; it must not appear as this panel's minimum.
        val s = design(200.0).shortDirection
        assertTrue(s.minThickness < 300.0)
    }

    // Integrator's case, not the lane's: the boundary at the table minimum, on the 6 m panel the row was
    // computed for, and the ladder's behaviour on both sides of it.
    @Test
    fun theBoundaryIsTheTableMinimumAndTheLadderStopsShortOfFail() {
        // Exterior panel, no drop panels, fy 420: 6000 / 30 = 200 mm required.
        val atTheMinimum = design(200.0, shortSpanMm = 6000.0, longSpanMm = 6000.0).shortDirection
        assertEquals(200.0, atTheMinimum.minThickness, 0.5)
        assertTrue("provided equal to the table minimum is met", atTheMinimum.minThicknessMet == true)
        assertFalse(atTheMinimum.warnings.any { it.contains("NOT met") })

        val oneMillimetreUnder = design(199.0, shortSpanMm = 6000.0, longSpanMm = 6000.0).shortDirection
        assertTrue("one millimetre under the table minimum is not met", oneMillimetreUnder.minThicknessMet == false)

        // Met and not-met both stop short of FAIL, because no deflection was calculated on either side.
        val met = CalculatorEngine.SlabResult(isSafe = true, serviceabilityAssessed = false, minThicknessMet = true)
        val below = CalculatorEngine.SlabResult(isSafe = true, serviceabilityAssessed = false, minThicknessMet = false)
        assertEquals(CalculatorEngine.SlabAssessment.INCOMPLETE, met.assessment)
        assertEquals(CalculatorEngine.SlabAssessment.INCOMPLETE, below.assessment)
    }
}
