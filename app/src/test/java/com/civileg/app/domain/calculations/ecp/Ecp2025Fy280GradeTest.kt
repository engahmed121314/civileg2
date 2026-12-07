package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 clause 2-5-2-1 lists the reinforcement bar grades: plain bars at 240 N/mm2 and ribbed
 * bars at 350, 400, 420, 500, 600 and 700. No bar grade lies between 240 and 350, so a design value in
 * that band is refused instead of taking the ordinary mild steel floor of 0.25% that clause
 * 4-2-1-2-4-c item 1 gives that class.
 */
class Ecp2025Fy280GradeTest {

    private fun refusesFlexure(fcu: Double, fy: Double): Boolean = try {
        ECPBeam().calculateFlexureReinforcement(
            fcu = fcu,
            fy = fy,
            width = 300.0,
            effectiveDepth = 550.0,
            totalDepth = 620.0,
            designMoment = 150.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        false
    } catch (e: IllegalArgumentException) {
        true
    }

    @Test
    fun `a value in the 240 to 350 band takes no mild steel floor`() {
        assertEquals(
            EcpMinSteel.floorRatio(30.0, 350.0),
            EcpMinSteel.floorRatio(30.0, 280.0),
            1e-12
        )
    }

    @Test
    fun `flexure refuses a grade the code does not list`() {
        assertTrue("fy 280 is not a bar grade of clause 2-5-2-1", refusesFlexure(30.0, 280.0))
    }

    @Test
    fun `flexure still designs the legal grades on both sides of the gap`() {
        assertFalse("fy 240 (plain) must design", refusesFlexure(30.0, 240.0))
        assertFalse("fy 350 (ribbed) must design", refusesFlexure(30.0, 350.0))
    }

    @Test
    fun `a value below the lowest listed grade is refused too`() {
        // fy <= 240 was the old test, so 200 and anything under it was admitted and designed as ordinary
        // mild steel. The clause lists 240 and nothing lower.
        assertTrue("fy 200 is not a bar grade of clause 2-5-2-1", refusesFlexure(30.0, 200.0))
        assertTrue("fy 235 is not a bar grade of clause 2-5-2-1", refusesFlexure(30.0, 235.0))
        assertTrue("fy 100 is not a bar grade of clause 2-5-2-1", refusesFlexure(30.0, 100.0))
    }

    @Test
    fun `a value above the highest listed grade is refused`() {
        assertTrue("fy 750 is not a bar grade of clause 2-5-2-1", refusesFlexure(45.0, 750.0))
    }

    @Test
    fun `the highest listed grade still designs when the concrete grade it needs is supplied`() {
        // Table 2-13 pairs fy 700 with fcu 40 at the lowest, so 45 is a legal pair.
        assertFalse("fy 700 with fcu 45 must design", refusesFlexure(45.0, 700.0))
    }
}
