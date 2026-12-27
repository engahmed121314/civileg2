// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 section 7-3-3-1 (chapter 7, detailing).
 *
 * The clause asks CLEAR distances. The figure for single bars puts b between adjacent bars in a layer and a between
 * layers; the figure for bundled bars swaps them, a between bundles and b between layers. The two definitions are not
 * interchangeable, because a carries the nominal maximum aggregate plus 15 mm and b does not:
 *
 *   b = max(largest bar diameter, equivalent bundle diameter, 1.5 * aggregate)
 *   a = max(equivalent bundle diameter, 1.5 * aggregate, aggregate + 15)
 *
 * A footing mat is single bars in a layer, so b is the bar-to-bar floor. Its value on centres is b + the bar diameter,
 * and that is the number the engines' 100 mm layout floor has to be compared against.
 */
class FootingBarSpacingClauseTest {

    @Test
    fun `bar to bar clear spacing is the greater of the bar and one and a half times the aggregate`() {
        // 16 mm bars in a 20 mm aggregate mix: 1.5 * 20 = 30 governs over the 16 mm bar.
        assertEquals(30.0, ECP2025FootingRules.clearSpacingBarToBarMm(16.0, 0.0, 20.0), 1e-9)
        assertEquals(46.0, ECP2025FootingRules.minCentresBarToBarMm(16.0, 0.0, 20.0), 1e-9)

        // 32 mm bars in the same mix: the bar itself governs, 32 > 30.
        assertEquals(32.0, ECP2025FootingRules.clearSpacingBarToBarMm(32.0, 0.0, 20.0), 1e-9)
        assertEquals(64.0, ECP2025FootingRules.minCentresBarToBarMm(32.0, 0.0, 20.0), 1e-9)
    }

    @Test
    fun `between layers the plus fifteen term governs until the aggregate passes 30 mm`() {
        // Below a 30 mm aggregate, aggregate + 15 is the larger term: 10 + 15 = 25 against 15.
        assertEquals(25.0, ECP2025FootingRules.clearSpacingBetweenLayersMm(0.0, 10.0), 1e-9)
        // At 20 mm it is 35 against 30.
        assertEquals(35.0, ECP2025FootingRules.clearSpacingBetweenLayersMm(0.0, 20.0), 1e-9)
        // Above 30 mm the 1.5x term takes over: 1.5 * 40 = 60 against 40 + 15 = 55.
        assertEquals(60.0, ECP2025FootingRules.clearSpacingBetweenLayersMm(0.0, 40.0), 1e-9)
    }

    @Test
    fun `the two dimensions are not interchangeable and a is the stricter one`() {
        // Same bars and same mix, read through the wrong label: a would ask 35 mm of clear space where b asks 30.
        val b = ECP2025FootingRules.clearSpacingBarToBarMm(16.0, 0.0, 20.0)
        val a = ECP2025FootingRules.clearSpacingBetweenLayersMm(0.0, 20.0)
        assertEquals(30.0, b, 1e-9)
        assertEquals(35.0, a, 1e-9)
        assertTrue("a must not be used as the bar-to-bar floor", a > b)
    }

    @Test
    fun `a bundle's equivalent diameter governs over the bars inside it`() {
        // Three 25 mm bars bundled: equivalent diameter 40 mm against 1.5 * 20 = 30 for bar to bar.
        assertEquals(40.0, ECP2025FootingRules.clearSpacingBarToBarMm(25.0, 40.0, 20.0), 1e-9)
        assertEquals(65.0, ECP2025FootingRules.minCentresBarToBarMm(25.0, 40.0, 20.0), 1e-9)
        // Between bundles a is 40 as well here, because the bundle beats both aggregate terms.
        assertEquals(40.0, ECP2025FootingRules.clearSpacingBetweenLayersMm(40.0, 20.0), 1e-9)
    }

    @Test
    fun `inside the usual range the clause asks less than the engine's 100 mm floor, so no design moves`() {
        // 16 mm bars in a 20 mm aggregate: the clause asks 46 mm on centres, the engine places at 100 or more.
        val clauseCentres = ECP2025FootingRules.minCentresBarToBarMm(16.0, 0.0, 20.0)
        assertTrue("clause floor $clauseCentres must stay below the engine floor", clauseCentres < 100.0)
    }

    @Test
    fun `with a large aggregate the clause asks more than the engine's floor and the layout must widen`() {
        // 16 mm bars in a 60 mm aggregate: 1.5 * 60 = 90 clear, 106 on centres, past the engine's 100 mm.
        val clauseCentres = ECP2025FootingRules.minCentresBarToBarMm(16.0, 0.0, 60.0)
        assertEquals(106.0, clauseCentres, 1e-9)
        assertTrue("clause floor $clauseCentres must exceed the engine floor", clauseCentres > 100.0)
        // The aggregate at which the engine floor is exactly met with 16 mm bars: (100 - 16) / 1.5.
        val windowAggregate = (100.0 - 16.0) / 1.5
        assertEquals(56.0, windowAggregate, 1e-9)
        assertEquals(100.0, ECP2025FootingRules.minCentresBarToBarMm(16.0, 0.0, windowAggregate), 1e-9)
    }
}
