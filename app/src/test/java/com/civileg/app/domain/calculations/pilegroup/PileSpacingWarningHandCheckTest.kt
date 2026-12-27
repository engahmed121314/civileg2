// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import com.civileg.app.domain.pileSpacingWarnings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-SPACING-1: the design reference printed: S_min 3d friction pile / 2d on rock, S_max 6d.
 * Warning only, the design still runs. Default page spacing 3.0 d: no warning (3.0 is not below 3.0).
 * D 600 mm: 2.5 d = 1500 mm -> below 3d; 6.5 d = 3900 mm -> above 6d; rock 2.0 d is allowed.
 */
class PileSpacingWarningHandCheckTest {
    @Test fun defaultSpacingGivesNoWarning() {
        assertTrue(pileSpacingWarnings(PileInput()).isEmpty())
    }

    @Test fun tooCloseAndTooFar() {
        val close = pileSpacingWarnings(PileInput(spacing = 2.5))
        assertEquals(1, close.size)
        assertTrue(close[0].contains("1500 mm") && close[0].contains("Pile spacing"))
        val far = pileSpacingWarnings(PileInput(spacing = 6.5))
        assertEquals(1, far.size)
        assertTrue(far[0].contains("3900 mm") && far[0].contains("maximum 6 d"))
    }

    @Test fun rockAllowsTwoD() {
        assertTrue(pileSpacingWarnings(PileInput(spacing = 2.0, soilType = SoilType.ROCK)).isEmpty())
        assertEquals(1, pileSpacingWarnings(PileInput(spacing = 1.9, soilType = SoilType.ROCK)).size)
    }

    @Test fun designStillRunsAndShowsTheWarning() {
        val input = PileInput(spacing = 2.5)
        for (r in listOf(ECPPileFoundation().designPile(input), SBCPileFoundation().designPile(input), ACIPileFoundation().designPile(input))) {
            assertTrue(r.warnings.any { it.contains("below the minimum 3.0 d") })
        }
    }
}
