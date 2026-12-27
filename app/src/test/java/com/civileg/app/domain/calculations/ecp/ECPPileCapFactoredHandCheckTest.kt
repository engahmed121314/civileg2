// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP pile cap on factored loads (max(1.4,1.6)=1.6; PileCapInput loads are service).
 * Case: 4 piles D600 @1800, col 400x400, P=2000 service, M_x=50, fcu=30, fy=400, cover=75.
 *   cap 3200x3200; Rmax per pile = 800 + 80*0.9/3.24 = 822.2 kN
 *   CAP-THICK-1 + the 6-7-3-2 section: one-way shear is now taken at d/2 from the column face
 *   (ECP 203-2025 6-7-3-2, Fig 6-3-26) with the pile rule of 6-7-3-4 (Fig 6-3-26, case c).
 *   The thickness iterates to t=850 (d=765): at 700/750/800 the section at 200+d/2 =
 *   507.5/532.5/557.5 mm leaves the row at 900 mm fully outside (392.5/367.5/342.5 mm out, all
 *   beyond the half-diameter fringe), so the demand is the full 1644.4 kN each time: 0.8361/0.7726/
 *   0.7187 MPa, all above qcu 0.7155; at 850 the row is 317.5 mm out (full) and
 *   1644.4 kN over 3200x765 = 0.6718 MPa passes. Punching stays on the full factored load
 *   (the fringe leaves the row outside the perimeter): 3200 kN over bo 4660 x d 765 = 0.8976 vs
 *   1.4132 MPa. Before this change the d-section cut the row at a 0.6417 fraction and 1055.1 kN
 *   passed at t=700 - the d/2 section raises the one-way demand here by 55.8%.
 *   Flexure at 850: Mu_x = 0.7*800*2 = 1120.0 kN.m (the 50 kN.m input moment acts about the other
 *   axis); the x bars (upper layer, d=740, z capped at 0.95d = 703) need 1120e6/(703*347.83) =
 *   4580.4 mm2 and govern over the y bars (d=765, z capped 726.75: 4555.0); prov 31T14 = 4772.1.
 */
class ECPPileCapFactoredHandCheckTest {
    private val r = ECPPileFoundation().designPileCap(
        PileCapInput(axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun punchingFactored() {
        assertEquals(850.0, r.capThickness, 0.01)
        assertEquals(0.897641, r.punchingShearStress, 0.0005)
        assertEquals(1.413195, r.punchingShearCapacity, 0.0005)
        assertTrue(r.punchingShearOk)
    }

    @Test fun beamShearFactored() {
        // At d=765 the d/2 section (582.5 mm from centre) leaves the row at 900 mm a full 317.5 mm
        // outside (>= D/2), so both piles count in full: Vu = 2*822.2 = 1644.4 kN -> 0.6718 MPa.
        assertEquals(0.671750, r.beamShearStress, 0.0005)
        assertEquals(0.715542, r.beamShearCapacity, 0.0005)
        assertTrue(r.beamShearOk)
    }

    @Test fun shaftUsesLoadFactorNotGammaC() {
        // Nu = P*1.6 (was P*1.5 via the misused material factor GAMMA_C). D=600, P=2000, M=50:
        // demand still below concrete+min, so the result is the 0.5% app minimum (no located ECP
        // clause): 0.005*pi*600^2/4 = 1413.72 mm2
        val r = ECPPileFoundation().designPileReinforcement(
            com.civileg.app.domain.PileInput(axialLoad = 2000.0, pileDiameter = 600.0, momentLoad = 50.0, fcu = 30.0, fy = 400.0, fyp = 400.0),
            2000.0, 50.0
        )
        assertEquals(1413.72, r.requiredLongitudinalArea, 0.1)
        assertEquals(true, r.longitudinalArea >= r.requiredLongitudinalArea)
    }

    @Test fun flexureHandValue() {
        // At t=850: Mu = 1151.1 kN.m (bars along y, lower layer, d = 765, z capped 726.75: 4555.0) and
        // 1120.0 kN.m (bars along x, upper layer, d = 740, z capped 703.0: 4580.4): x governs.
        assertEquals(4580.37, r.flexuralReinforcement.requiredArea, 0.5)
        assertEquals(true, r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
