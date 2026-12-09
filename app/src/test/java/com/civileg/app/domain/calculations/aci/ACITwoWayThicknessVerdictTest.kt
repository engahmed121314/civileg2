package com.civileg.app.domain.calculations.aci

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

    private fun design(providedMm: Double, fy: Double = 420.0) = ACISlab().designTwoWaySlab(
        fcu = 30.0,
        fy = fy,
        slabThickness = providedMm,
        shortSpan = 6000.0,
        longSpan = 7500.0,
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
}
