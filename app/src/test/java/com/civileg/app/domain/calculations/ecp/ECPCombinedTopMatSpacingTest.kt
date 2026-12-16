package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live ECP mapping carries the top row's own spacing, not a 0 standing in for it.
 *
 * `CombinedFootingResult.longTopBarSpacing` carries the layout the selector placed the top row at, and the mapping at
 * ECPFooting.designCombinedFooting passed no spacing to `barsToReinforcement` for that row, so the mapped
 * `topReinforcement.spacing` was 0 while the engine held a real number. Every reader of the mapped row then printed 0 mm
 * for a row the design had placed - the same class as the fabricated diameters: a number the design holds, printed as
 * nothing.
 *
 * This asserts on the live path only: ECPFooting.designCombinedFooting is what CalculatorEngine's combined branch calls.
 * The forEcp mapping in CombinedFootingSheetBars is not on this path and is not asserted here.
 */
class ECPCombinedTopMatSpacingTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun `the mapped top row carries the spacing the selector placed it at`() {
        val mapping = ECPFooting().designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
        )
        val top = mapping.topReinforcement
        assertNotNull("this case must design a top mat, otherwise the assertion below proves nothing", top)

        val direct = ECPCombinedFooting().design(
            p1 = 1500.0, p2 = 1800.0,
            col1Width = 400.0, col1Depth = 500.0, col2Width = 400.0, col2Depth = 500.0,
            distanceBetweenColumns = 4000.0, soilBearingCapacity = 200.0, footingThickness = 600.0,
            fcu = 25.0, fy = 360.0,
            serviceLoadFactor = LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.ECP)
        )
        assertTrue("the engine states a spacing for this row", direct.longTopBarSpacing > 0.0)
        assertEquals(
            "the mapped top row must carry the engine's own spacing, not 0",
            direct.longTopBarSpacing, top!!.spacing, 1e-9
        )
    }

    @Test
    fun `the screen's top row carries that same spacing`() {
        val screen = engine.calculateFooting(
            CalculatorEngine.FootingType.COMBINED, 1500.0, 25.0, 360.0, 200.0, 400.0, 500.0, DesignCode.ECP,
            p2 = 1800.0, distance = 4000.0
        )
        val row = screen.topRowStated
        assertNotNull("this case must design a top row, otherwise the assertion below proves nothing", row)
        assertTrue("the screen's top row must carry a spacing, not 0", row!!.spacing > 0.0)
    }
}
