// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand-numbered pins for the storey model the seismic page hands the engine.
 *
 * Every number here is arithmetic done by hand from the page's stated basis, not read out of the engine:
 * the weight is split equally over the storeys, level heights count one storey height per level from the
 * base, and the building height is the top level. The point of the pins is that a wrong divisor, an
 * off-by-one in the levels or a dropped roof storey fails here instead of passing because the test built
 * the same lists the page builds.
 */
class SeismicStoreyModelTest {

    private val eps = 1e-9

    @Test
    fun theFiveStoreyHandCaseSplitsTheWeightEquallyAndCountsTheRoof() {
        // W = 6000 kN, 5 storeys at 3.2 m.
        // 6000 / 5 = 1200.0 kN at every level, roof included: 5 x 1200.0 = 6000.0.
        // Levels: 3.2, 6.4, 9.6, 12.8, 16.0 m from the base. Height = 5 x 3.2 = 16.0 m.
        val m = SeismicStoreyModel.derive(6000.0, 5, 3.2)

        assertEquals(5, m.storeyWeightsKn.size)
        m.storeyWeightsKn.forEach { assertEquals(1200.0, it, eps) }
        assertEquals(6000.0, m.storeyWeightsKn.sum(), eps)

        val expectedLevels = listOf(3.2, 6.4, 9.6, 12.8, 16.0)
        assertEquals(expectedLevels.size, m.levelHeightsM.size)
        expectedLevels.forEachIndexed { i, expected -> assertEquals(expected, m.levelHeightsM[i], eps) }
        assertEquals(16.0, m.buildingHeightM, eps)

        // The top level and the building height are the same number, which is what the drawing and the
        // sheet rely on when they draw the elevation to the building height.
        assertEquals(m.levelHeightsM.last(), m.buildingHeightM, eps)
    }

    @Test
    fun theSplitHoldsWhenTheWeightDoesNotDivideEvenly() {
        // W = 7000 kN over 7 storeys at 3.0 m: 1000.0 kN each, levels 3.0 to 21.0 m, height 21.0 m.
        // A divisor that used the storey count minus one, or a roof weight left out, changes both the
        // per-storey value and the sum here.
        val m = SeismicStoreyModel.derive(7000.0, 7, 3.0)

        m.storeyWeightsKn.forEach { assertEquals(1000.0, it, eps) }
        assertEquals(7000.0, m.storeyWeightsKn.sum(), eps)
        assertEquals(3.0, m.levelHeightsM.first(), eps)
        assertEquals(21.0, m.levelHeightsM.last(), eps)
        assertEquals(21.0, m.buildingHeightM, eps)
    }

    @Test
    fun theSingleStoreyCaseIsOneLevelAndOneStoreyHeight() {
        // A one-storey building: one level at the storey height, the whole weight on it, height = that level.
        // An off-by-one that starts the levels at zero would give 0.0 m here.
        val m = SeismicStoreyModel.derive(450.0, 1, 4.5)

        assertEquals(listOf(450.0), m.storeyWeightsKn)
        assertEquals(listOf(4.5), m.levelHeightsM)
        assertEquals(4.5, m.buildingHeightM, eps)
    }

    @Test
    fun aStoreyCountBelowOneIsRefusedRatherThanReturningAnEmptyModel() {
        // An empty model would reach the engine as no storeys at all and read as "nothing to check".
        val refused = runCatching { SeismicStoreyModel.derive(6000.0, 0, 3.2) }
        assertTrue("a zero storey count must be refused", refused.isFailure)
    }
}
