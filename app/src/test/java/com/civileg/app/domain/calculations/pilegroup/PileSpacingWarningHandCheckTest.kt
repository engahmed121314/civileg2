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
        // One statement, with each number in the slot that gives it its meaning: the 2.5 d the user entered, the
        // 1500 mm that is, and the 3.0 d minimum it falls short of. Two separate substrings could come from anywhere
        // in the sentence. 2.5 x 600 mm = 1500 mm on the default 600 mm pile.
        assertTrue(
            "the close-spacing warning must state the entered spacing and the minimum: ${close[0]}",
            close[0].contains("Pile spacing 2.5 d (1500 mm) is below the minimum 3.0 d")
        )
        val far = pileSpacingWarnings(PileInput(spacing = 6.5))
        assertEquals(1, far.size)
        // 6.5 x 600 mm = 3900 mm, against the 6 d maximum.
        assertTrue(
            "the wide-spacing warning must state the entered spacing and the maximum: ${far[0]}",
            far[0].contains("Pile spacing 6.5 d (3900 mm) is above the maximum 6 d")
        )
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
