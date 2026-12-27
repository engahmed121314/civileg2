// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The location switch on the tank page must not change the shape the engineer chose.
 *
 * The three chips this replaced set the rectangular variant every time, so choosing a location after choosing
 * circular silently turned a circular tank into a rectangular one, and a circular tank could not be given a
 * location at all. The numbers do not move with location, so this mapping is the only place the defect shows:
 * these tests are the proof, not a screenshot.
 */
class TankLocationSwitchTest {

    @Test
    fun circularTankStaysCircularWhenTheUndergroundSwitchGoesOn() {
        assertEquals(TankType.CIRCULAR_UNDERGROUND, undergroundTypeOf(TankType.CIRCULAR_GROUND))
        assertTrue("a circular tank must still read as circular", isCircularTank(undergroundTypeOf(TankType.CIRCULAR_GROUND)))
    }

    @Test
    fun circularTankStaysCircularWhenTheUndergroundSwitchGoesOff() {
        assertEquals(TankType.CIRCULAR_GROUND, groundTypeOf(TankType.CIRCULAR_UNDERGROUND))
        assertTrue("a circular tank must still read as circular", isCircularTank(groundTypeOf(TankType.CIRCULAR_UNDERGROUND)))
    }

    @Test
    fun aCircularTankCanTakeBothLocations() {
        // The old chips could not express "circular underground" at all: the shape came back rectangular.
        assertTrue(isCircularTank(undergroundTypeOf(TankType.CIRCULAR_GROUND)))
        assertTrue(isCircularTank(groundTypeOf(TankType.CIRCULAR_GROUND)))
        assertFalse("underground must be a real location, not the ground case renamed", undergroundTypeOf(TankType.CIRCULAR_GROUND) == TankType.CIRCULAR_GROUND)
    }

    @Test
    fun theShapeSurvivesAFullRoundTrip() {
        for (start in listOf(TankType.CIRCULAR_GROUND, TankType.CIRCULAR_UNDERGROUND)) {
            val roundTrip = groundTypeOf(undergroundTypeOf(start))
            assertEquals(TankType.CIRCULAR_GROUND, roundTrip)
        }
        for (start in listOf(TankType.RECTANGULAR_GROUND, TankType.UNDERGROUND)) {
            val roundTrip = groundTypeOf(undergroundTypeOf(start))
            assertEquals(TankType.RECTANGULAR_GROUND, roundTrip)
        }
    }

    @Test
    fun rectangularTankTakesTheRectangularVariants() {
        assertEquals(TankType.UNDERGROUND, undergroundTypeOf(TankType.RECTANGULAR_GROUND))
        assertEquals(TankType.RECTANGULAR_GROUND, groundTypeOf(TankType.UNDERGROUND))
        assertFalse(isCircularTank(undergroundTypeOf(TankType.RECTANGULAR_GROUND)))
        assertFalse(isCircularTank(groundTypeOf(TankType.UNDERGROUND)))
    }

    @Test
    fun theSwitchNeverProducesTheElevatedCase() {
        // The elevated types are no longer produced by the page: a record saved before it came off the page can still
        // be opened, and moving its switch must land on a type the page can actually design.
        for (type in TankType.values()) {
            assertFalse("underground switch produced $type", undergroundTypeOf(type) == TankType.RECTANGULAR_ELEVATED || undergroundTypeOf(type) == TankType.CIRCULAR_ELEVATED)
            assertFalse("ground switch produced $type", groundTypeOf(type) == TankType.RECTANGULAR_ELEVATED || groundTypeOf(type) == TankType.CIRCULAR_ELEVATED)
        }
    }
}
