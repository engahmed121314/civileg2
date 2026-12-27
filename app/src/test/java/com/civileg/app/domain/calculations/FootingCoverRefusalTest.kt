// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.FootingRowNotes
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A design refused for want of a cover comes back as a refusal on the result, not as an exception.
 *
 * The case is the one the page was reported with: two 500 kN factored columns, 400 x 400, fcu 25 / fy 360, SBC 250 kPa,
 * 3.0 m apart, 500 mm thick, service loads 333.33 kN each, ECP, no typed cover and no exposure class. Before this, the
 * engine threw and the page said the form was complete; the sentence ended in a snackbar and never reached the card.
 */
class FootingCoverRefusalTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun pageCase() = engine.calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = 500.0, p2 = 500.0, distance = 3.0,
        fcu = 25.0, fy = 360.0, soil = 250.0, colB = 400.0, colT = 400.0,
        code = DesignCode.ECP,
        combinedThickness = 500.0,
        serviceLoad1Kn = 333.33, serviceLoad2Kn = 333.33
    )

    @Test
    fun `the page case returns a refusal instead of throwing`() {
        val r = pageCase()
        assertNotNull("the refusal is on the result, not in an exception", r.refusalEn)
        assertTrue(r.refusalEn!!.contains("No cover to design this ECP footing on"))
        assertNotNull("the refusal carries its Arabic twin", r.refusalAr)
        assertNull("a refusal is not a design with a warning beside it", r.safetyChecks.firstOrNull())
    }

    @Test
    fun `a refusal carries nothing that can be drawn, scheduled or priced`() {
        val r = pageCase()
        assertFalse(r.isSafe)
        assertEquals(0.0, r.width, 0.0)
        assertEquals(0.0, r.length, 0.0)
        assertEquals(0.0, r.thickness, 0.0)
        assertEquals(0.0, r.concreteVolume, 0.0)
        assertEquals(0.0, r.steelWeight, 0.0)
        assertEquals(0, r.barsX)
        assertEquals(0, r.barsY)
        assertTrue(
            "no schedule sentence is owed for a refusal: nothing behind it is drawn or priced",
            FootingRowNotes.forResult(r).isEmpty()
        )
    }

    @Test
    fun `an isolated ECP design with no cover refuses the same way`() {
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED,
            p = 800.0, ps = 533.0,
            fcu = 25.0, fy = 360.0, soil = 200.0, colB = 400.0, colT = 400.0,
            code = DesignCode.ECP
        )
        assertNotNull("the same door, on the other footing type", r.refusalEn)
        assertEquals(0.0, r.width, 0.0)
    }
}
