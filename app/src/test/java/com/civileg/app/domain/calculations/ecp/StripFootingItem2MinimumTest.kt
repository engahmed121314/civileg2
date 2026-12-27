// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.FootingDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-7-1 item 2 on a strip footing. The clause asks two things of a footing in bending:
 * the section-area ratio on the actual concrete section Ac = b x t (0.25% ordinary mild steel, 0.15% at fcu <= 30,
 * 0.18% at fcu >= 40, linear between) and a bar minimum of five 12 mm bars per metre, "and for strip footings eight
 * 10 mm bars may be used".
 *
 * The alternative is a second permitted BAR minimum, so it follows the bar the strip places: eight 10 mm bars per metre
 * where the section carries 10 mm bars, five 12 mm ones otherwise. It is not a test of whether a 12 mm bar fits.
 *
 * The strip page reached this function with no thickness at all, so item 2's ratio was read on b x d. The arm is
 * carried on b x t now. That corrects the area the ratio is read on and moves no bar: the chapter-4 minimum of
 * 4-2-1-2-ح item 1, 0.225 sqrt(fcu)/fy on b x d, is more than twice item 2's 0.15% on b x t at every grade this app
 * designs, so item 2's ratio never governs a strip.
 *
 * The result now carries the minimum it was sized against and which rule set it, because the strip page's card had no
 * flexure row at all and a merged area cannot say whether a clause sized the steel or the bending did.
 */
class StripFootingItem2MinimumTest {

    @Test
    fun theEightTenAlternativeFollowsTheBarTheStripPlaces() {
        // Same section, 1000 mm wide and 200 mm thick at fcu 25 / fy 360: the bar floor is 8 x pi x 10^2 / 4 = 628.32
        // per metre where the strip places a 10 mm bar, and 5 x pi x 12^2 / 4 = 565.49 where it places a 12 mm one.
        assertEquals(
            628.3185,
            ECP2025FootingRules.minSteelMm2(25.0, 360.0, 1000.0, 200.0, stripFooting = true, placedBarDiameterMm = 10.0),
            1e-4
        )
        assertEquals(
            565.4867,
            ECP2025FootingRules.minSteelMm2(25.0, 360.0, 1000.0, 200.0, stripFooting = true, placedBarDiameterMm = 12.0),
            1e-4
        )
        // The permission belongs to a strip footing; every other member keeps the 12 mm floor whatever it places.
        assertEquals(
            565.4867,
            ECP2025FootingRules.minSteelMm2(25.0, 360.0, 1000.0, 200.0, stripFooting = false, placedBarDiameterMm = 10.0),
            1e-4
        )
    }

    @Test
    fun theSectionAreaRatioIsOnTheThicknessTheCallerPasses() {
        // 0.15% of 1000 x 200 = 300, below the bar floor, so the floor is what the section takes.
        assertEquals(565.4867, ECP2025FootingRules.minSteelMm2(25.0, 360.0, 1000.0, 200.0), 1e-4)
        // 0.15% of 1000 x 500 = 750, above it, so the ratio is what the section takes.
        assertEquals(750.0, ECP2025FootingRules.minSteelMm2(25.0, 360.0, 1000.0, 500.0), 1e-4)
    }

    @Test
    fun onTheStripPageTheChapter4MinimumGovernsAndTheRowSaysSo() {
        // fcu 25, fy 360, d = 419 on a 500 mm strip: 0.225 x 5 / 360 x 1000 x 419 = 1309.4 mm2/m against item 2's
        // 0.15% of 1000 x 500 = 750. The chapter-4 arm governs, and the basis names it.
        val (res, asMin) = ECPFooting().calculateFootingReinforcementWithMin(
            25.0, 360.0, 1000.0, 1000.0, 419.0, 10.0, FootingDirection.LONG, 500.0, stripFooting = true
        )
        assertEquals(0.225 * Math.sqrt(25.0) / 360.0 * 1000.0 * 419.0, asMin, 1e-6)
        assertEquals(asMin, res.minimumMm2, 1e-6)
        assertTrue("the row must name the clause that set it: ${res.minimumBasis}", res.minimumBasis.contains("4-2-1-2"))
        assertTrue("item 2's ratio on b x t is the smaller of the two arms", 750.0 < asMin)
    }

    @Test
    fun whenTheBarFloorGovernsTheBasisNamesThatArm() {
        // A 100 mm section at d = 60: the chapter-4 minimum is 0.003125 x 1000 x 60 = 187.5 mm2/m, below item 2's five
        // 12 mm bars per metre, so the bar floor sets the number and the basis says which floor it is.
        val (res, asMin) = ECPFooting().calculateFootingReinforcementWithMin(
            25.0, 360.0, 1000.0, 1000.0, 60.0, 2.0, FootingDirection.LONG, 100.0, stripFooting = true
        )
        assertEquals(565.4867, asMin, 1e-4)
        assertEquals(asMin, res.minimumMm2, 1e-6)
        assertTrue("the basis names the bar floor: ${res.minimumBasis}", res.minimumBasis.contains("6-7-1 item 2"))
        assertTrue("and the bar it is: ${res.minimumBasis}", res.minimumBasis.contains("12 mm"))
    }
}
