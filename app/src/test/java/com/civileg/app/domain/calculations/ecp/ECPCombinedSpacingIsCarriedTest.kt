package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP combined footing hands its own bar spacing to the result instead of leaving it at zero for a consumer to fill in.
 *
 * Case: the ECPCombinedFootingHandCheckTest geometry (P1 1500, P2 1800 kN, cols 400x500, c-c 4000 mm, SBC 200 kPa,
 * t 500, fcu 25, fy 360): L 5700, B 2300, cover 75, 20 D14 bottom across the width and 49 D14 transverse along the length.
 *   bottom spacing = (2300 - 2*75) / (20 - 1) = 2150 / 19 = 113.158 mm
 *   transverse spacing = (5700 - 2*75) / (49 - 1) = 5550 / 48 = 115.625 mm
 */
class ECPCombinedSpacingIsCarriedTest {

    private val r = ECPFooting().designCombinedFooting(
        fcu = 25.0, fy = 360.0,
        axialLoad1 = 1500.0, axialLoad2 = 1800.0,
        distanceBetweenColumns = 4000.0,
        soilBearingCapacity = 200.0,
        footingDepth = 500.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnWidth = 400.0, columnDepth = 500.0,
        col2Width = 400.0, col2Depth = 500.0
    )

    @Test
    fun `the bottom mat carries the spacing its own count lays out`() {
        val n = r.reinforcement.numberOfBars
        assertTrue("the engine must report a count", n > 1)
        assertEquals(113.158, r.reinforcement.spacing, 0.01)
        // The spacing is the layout of the count the engine chose, not a page default.
        assertEquals(
            r.requiredWidth,
            r.reinforcement.spacing * (n - 1) + 2 * ECPCombinedFooting.MIN_COVER,
            0.01
        )
    }

    @Test
    fun `the transverse mat carries its own spacing too`() {
        val t = r.transverseReinforcement.first()
        val n = t.numberOfBars
        assertTrue("the engine must report a transverse count", n > 1)
        assertEquals(115.625, t.spacing, 0.01)
        assertEquals(
            r.requiredLength,
            t.spacing * (n - 1) + 2 * ECPCombinedFooting.MIN_COVER,
            0.01
        )
    }

    @Test
    fun `no mat is issued without a spacing`() {
        assertTrue(r.reinforcement.spacing > 0.0)
        assertTrue(r.transverseReinforcement.all { it.spacing > 0.0 })
    }
}
