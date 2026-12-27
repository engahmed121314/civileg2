// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The card and the report must print the same two reactions, to the same precision.
 *
 * The card printed them and the report did not, so a reader of the report could not check the design's own equilibrium
 * without opening the app. One helper, so the pair cannot differ in order, unit or decimals.
 */
class StrapFootingReactionsTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun bothReactionsToOneDecimalInKilonewtons() {
        val r = engine.calculateStrapFooting(
            600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0, 180.0, 28.0, 420.0, DesignCode.ECP, 20, 400.0
        , coverMm = 50.0)
        val text = StrapFootingReactions.text(r)
        // R1 first, then R2, one decimal each, unit once at the end.
        assertEquals(
            "${"%.1f".format(r.reactions.first)}, ${"%.1f".format(r.reactions.second)} kN",
            text
        )
        // The engine's own pair in the engine's own order: two members, unit once, no recomputation here.
        assertEquals(2, text.split(", ").size)
        assertEquals(true, text.endsWith(" kN"))
    }
}
