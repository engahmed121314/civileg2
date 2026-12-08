package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The pile page's capacity card printed the average per-pile load while every check, the pile
 * reinforcement and the take-off ran on the governing pile of the elastic distribution. On a
 * 2x2 group under 2000 kN with 50 kN.m the card read 500.0 kN against a design value of
 * 513.889 kN, so the card showed a number smaller than the one the design was made for.
 */
class PerPileLoadsTest {

    @Test
    fun bothLoadsAreReportedAndTheDesignUsesTheGoverningOne() {
        val loads = perPileLoads(axialLoad = 2000.0, numberOfPiles = 4, governingPileLoadKn = 513.889, dragload = 0.0)
        assertEquals(500.0, loads.average, 1e-6)
        assertEquals(513.889, loads.governing!!, 1e-6)
        assertEquals(513.889, loads.designAxial, 1e-6)
    }

    @Test
    fun theAverageIsNeverPresentedAsTheDesignLoad() {
        val loads = perPileLoads(2000.0, 4, 513.889, 0.0)
        assertNotEquals(loads.average, loads.designAxial, 1e-9)
    }

    @Test
    fun dragloadIsAddedToTheGoverningPile() {
        val loads = perPileLoads(2000.0, 4, 513.889, 50.0)
        assertEquals(563.889, loads.designAxial, 1e-6)
    }

    @Test
    fun aResultWithNoDistributionHasNoGoverningRowAndFallsBackToTheAverage() {
        val loads = perPileLoads(2000.0, 4, 0.0, 0.0)
        assertNull(loads.governing)
        assertEquals(500.0, loads.designAxial, 1e-6)
    }

    @Test
    fun aZeroPileCountDoesNotDivideByZero() {
        assertEquals(0.0, perPileLoads(2000.0, 0, 0.0, 0.0).average, 1e-9)
    }
}
