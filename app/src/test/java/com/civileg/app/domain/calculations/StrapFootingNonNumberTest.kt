// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A flexure calculation that returns no number must not become a quantity.
 *
 * The engine used to answer a section too shallow for its moment - K above K_bal, or a code hook returning NaN - with
 * 4 per cent of b x d, the most steel the section could physically hold. On a 7350 mm pad that sized 951 dia16 at
 * 7.7 mm centres and 17,323 kg of steel in one footing, and the number reached the page, the PDF, the BOQ row and the
 * saved record as if it had been designed.
 */
class StrapFootingNonNumberTest {

    /** The ECP hook returns NaN when the section is over-reinforced; this is that case, with the loads that show it. */
    private val overReinforced = StrapFootingDesignEngine.Inputs(
        column1Load = 1500.0, column2Load = 2000.0,
        distanceBetweenColumns = 5000.0,
        column1Width = 400.0, column1Depth = 400.0,
        column2Width = 400.0, column2Depth = 400.0,
        soilBearingCapacity = 150.0, fcu = 25.0, fy = 360.0,
        flexureAs = { _, _, _, _, _ -> Double.NaN }
    )

    @Test
    fun `a hook that returns no number names the section and sizes no maximum steel`() {
        val r = StrapFootingDesignEngine.design(overReinforced)
        val text = r.calculationSteps.joinToString("\n")

        assertTrue("the shallow sections must be named on the result", r.flexureDepthTooSmall.isNotEmpty())
        assertTrue("the row must say the flexure was not assessed", text.contains("NOT ASSESSED"))
        assertTrue(
            "the line must say the area is the code minimum, not a designed area",
            text.contains("is the code minimum, not a designed area")
        )
        assertFalse(
            "the 4 per cent ceiling must not appear as a designed area",
            text.contains("26000 mm²/m")
        )
        assertFalse(
            "951 bars across the pad was the ceiling, not a design",
            text.contains("951Ø16")
        )
    }
}
