package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-2-4-ح item 1: where the calculated steel is below Eq 4-9, 1.3 x calculated may be provided, but not
 * less than the percentage floors of the actual concrete section Ac (b x h for a beam).
 */
class ECPBeamMinSteelReliefTest {

    @Test fun `lightly loaded beam falls to the floor on the gross section, not on b x d`() {
        // fcu 20, fy 700, b 250, h 600, d 550, Mu 5 kN.m: K = 0.003306, z capped at 0.95 d = 522.5 mm,
        // As = 5e6 / (700/1.15 x 522.5) = 15.72 mm2, so 1.3 x As = 20.4 mm2, far below every minimum.
        // Eq 4-9 minimum = 216.07 mm2 on b x d. Relief = max(floor, min(Eq 4-9, 1.3 As)) = floor.
        //   floor on b x d (old): 0.0015 x 250 x 550 = 206.25 mm2
        //   floor on Ac (clause): 0.0015 x 250 x 600 = 225.00 mm2
        val r = ECPBeam().calculateFlexureReinforcement(
            fcu = 20.0, fy = 700.0, width = 250.0, effectiveDepth = 550.0, totalDepth = 600.0,
            designMoment = 5.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(225.0, r.astRequired, 1e-6)
    }

    @Test fun `when 1_3 times the calculated steel is above the floor the floor does not move the answer`() {
        // fcu 25, fy 400, same section, Mu 45 kN.m: z capped at 522.5 mm, As = 45e6 / (400/1.15 x 522.5) = 247.6 mm2,
        // below the Eq 4-9 minimum 0.0028125 x 250 x 550 = 386.7 mm2, so the 1.3 rule applies: 1.3 x 247.6 = 321.9 mm2.
        // That is above the floor on Ac (225.0) and on b x d (206.25), so both rules give 321.9.
        val r = ECPBeam().calculateFlexureReinforcement(
            fcu = 25.0, fy = 400.0, width = 250.0, effectiveDepth = 550.0, totalDepth = 600.0,
            designMoment = 45.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(1.3 * 45e6 / (400.0 / 1.15 * 522.5), r.astRequired, 1e-6)
    }
}
