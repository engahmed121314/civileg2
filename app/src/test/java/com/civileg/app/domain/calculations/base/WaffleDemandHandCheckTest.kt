// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The waffle page's demand step: the entered spans and area loads become the rib moment.
 *
 * Entered through ECPWaffleSlabDesign.design(input), which is the function the page calls
 * (WaffleSlabViewModel.calculateWaffleSlab -> CalculationFactory.getWaffleSlabDesign(code).design(input)),
 * so the whole chain is under test: self weight, the ECP factored load, the Table 6-2(a) share
 * coefficient, the rib line load and the simply supported moment.
 *
 * Hand numbers, ECP 203-2025, slab carried on beams:
 *   self weight sw = 25 x (ts + h) = 25 x (50 + 300) / 1000 = 8.75 kN/m2
 *   wu = 1.4 x (DL + sw) + 1.6 x LL = 1.4 x (3.00 + 8.75) + 1.6 x 3.00 = 16.45 + 4.80 = 21.25 kN/m2
 *   r = ly / lx = 7500 / 6000 = 1.25
 *   alpha at r = 1.25 = 0.543 + (0.606 - 0.543) x 0.5 = 0.5745   (Table 6-2(a), linear between 1.2 and 1.3)
 *   w on one rib = alpha x wu x s = 0.5745 x 21.25 x 0.600 = 7.324875 kN/m
 *   Mu = w x L^2 / 8 = 7.324875 x 6.0^2 / 8 = 32.9619 kN.m
 *
 * Tolerance 0.01: the hand number is carried to four decimals (32.9619) and asserted at two (32.96),
 * so 0.01 is the last asserted digit, not a margin tuned to the engine.
 *
 * Inputs chosen deliberately: lx = 6000 with ribSpacing = 600 keeps r at 1.25, which is between two
 * printed rows of Table 6-2(a) so the interpolation is exercised rather than read off; ribHeight = 300
 * and topping 50 give a self weight that is not a round number, so a page that drops the self weight
 * fails the pin instead of passing on a coincidence.
 *
 * The shear demand by the same arithmetic is Vu = w x L / 2 = 7.324875 x 3.0 = 21.9746 kN. It is not
 * asserted here because at h = 300 mm the concrete-only rib shear gate is closed (h > max(250, 2.5 ts)),
 * so the engine reports the shear as not computed rather than as a demand.
 */
class WaffleDemandHandCheckTest {

    @Test
    fun `the rib moment comes from the entered loads and not from a moment handed in`() {
        val input = WaffleSlabDesign.WaffleSlabInput(
            lx = 6000.0,
            ly = 7500.0,
            ribSpacing = 600.0,
            ribWidth = 150.0,
            ribHeight = 300.0,
            toppingThickness = 50.0,
            solidHeadSize = 1000.0,
            columnWidth = 400.0,
            fcu = 30.0,
            fy = 400.0,
            liveLoad = 3.0,
            deadLoad = 3.0,
            clearCover = 25.0,
            spanBasis = WaffleSlabDesign.SpanBasis.CENTRE_TO_CENTRE,
            supportWidthMm = 0.0,
            designCode = DesignCode.ECP,
            supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS
        )

        val r = ECPWaffleSlabDesign().design(input)
        val rib = r.ribDesign ?: throw AssertionError(
            "ECP waffle on beams must design the rib; warnings were ${r.warnings}"
        )

        assertEquals(
            "Mu = alpha x (1.4 x (DL + sw) + 1.6 x LL) x s x L^2 / 8 = 32.9619 kN.m",
            32.96,
            rib.momentKnM,
            0.01
        )
    }
}
