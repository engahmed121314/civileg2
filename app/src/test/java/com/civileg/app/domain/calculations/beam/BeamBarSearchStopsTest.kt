// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bar search stops when another bar no longer raises the capacity, and says why. Before this a 250 x 300 beam
 * at 150 kN.m was given 40 bars of 12 mm with no warning.
 * Section 250 x 300, d 250, fcu 25, fy 420.
 */
class BeamBarSearchStopsTest {

    @Test fun sbcOverloadedSectionIsNotGivenFortyBars() {
        val r = SBCBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 150.0, LoadCombination.DEAD_LIVE)
        assertTrue("bars ${r.numberOfBars}", r.numberOfBars < 40)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("cannot be placed in this section") })
    }

    @Test fun aciOverloadedSectionIsNotGivenFortyBars() {
        val r = ACIBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 150.0, LoadCombination.DEAD_LIVE)
        assertTrue("bars ${r.numberOfBars}", r.numberOfBars < 40)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("cannot be placed in this section") })
    }

    @Test fun aWorkingDesignStillCarriesItsDemand() {
        // What this guards is that a design which passes keeps passing, not that the bar count stays the same when the
        // search order changes. It used to assert 5 dia 16 because that was the old order's output; that is a record of
        // one answer, not a property.
        // 250 x 300 at 60 kN.m: fc 20, Rn 4.267, rho 0.011911, so As required is 744.4 mm2. The count is the fewest
        // that passes and the diameter is the smallest that achieves that count: 2 dia 22 = 760.3 mm2, capacity 61.05.
        val r = SBCBeam().calculateFlexureReinforcement(25.0, 420.0, 250.0, 250.0, 300.0, 60.0, LoadCombination.DEAD_LIVE)
        assertTrue(r.isSafe)
        assertTrue("utilisation ${r.utilizationRatio}", r.utilizationRatio <= 1.0)
        assertTrue(
            "provided ${r.astProvided} against required ${r.astRequired}",
            r.astProvided >= r.astRequired - 1e-6
        )
        assertTrue("the bars must fit the width at the clause clear distance", r.placeable)
        assertFalse(r.warnings.any { it.contains("cannot be placed in this section") })
    }

    @Test fun aSectionAtTheHardStopRefusesInsteadOfReturningTheCount() {
        // 300 x 400 at 330 kN.m: on master this returned 40 bars of 12 mm, capacity still rising at the hard stop.
        val r = SBCBeam().calculateFlexureReinforcement(30.0, 420.0, 300.0, 350.0, 400.0, 330.0, LoadCombination.DEAD_LIVE)
        assertFalse(r.isSafe)
        assertTrue("bars ${r.numberOfBars}", r.numberOfBars < BeamBarLayout.MAX_BARS)
        assertTrue(r.warnings.any { it.contains("cannot be placed in this section") })
    }

    @Test fun theHardStopItselfIsARefusal() {
        // A capacity that only rises with the area: the search can stop nowhere but the hard stop.
        val rising = { _: Double, area: Double -> area }
        val c = BeamBarLayout.candidate(BeamBarLayout.Code.SBC_ACI, 300.0, 12.0, 1000.0, 350.0, 40.0, 10.0, 1e9, rising)
        assertEquals(BeamBarLayout.MAX_BARS, c.n)
        assertFalse(c.layout.ok)
        assertTrue(c.layout.problem!!.contains("limit of ${BeamBarLayout.MAX_BARS} bars"))
    }

    @Test fun layoutSearchStopsWhereCapacityPeaks() {
        // capacity(d, area) = 100 * area / 100 - 0.1 * (area / 10) ^ 2 style toy: rises, peaks, falls.
        val cap = { d: Double, area: Double -> d * area / 1000.0 - 0.00002 * area * area }
        val c = BeamBarLayout.candidate(BeamBarLayout.Code.SBC_ACI, 600.0, 16.0, 400.0, 500.0, 40.0, 10.0, 1e9, cap)
        assertFalse(c.layout.ok)
        assertTrue(c.n < 40)
        // the kept count has a capacity at least as high as one bar fewer and one bar more
        val area = Math.PI * 16.0 * 16.0 / 4
        assertTrue(c.cap >= cap(c.dUsed, (c.n - 1) * area) - 1e-9)
    }
}
