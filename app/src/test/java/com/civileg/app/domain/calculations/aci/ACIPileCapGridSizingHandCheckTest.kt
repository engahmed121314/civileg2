// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI pile cap sizing for n > 4 piles - twin of the SBC case (same ACI 318-14 basis):
 * 9 piles D600 @1800, col 500x500, P=6000 kN service, fcu=30, fy=400, cover=75.
 *   Grid 3x3: cap = 4460mm (was 2660 - outer piles outside the cap, CAP-GRID-1)
 * TEST-ACI-CAP-1: with CAP-THICK-1 and f'c = 30 as entered the thickness is iterated to h=1200 mm, d = 1105 mm (punching 9600e3/(4*1605*1105) = 1.3532 vs 1.3556,
 * one-way 3200e3/(4560*1105) = 0.6351 vs 0.6983 MPa). R = 6000*1.6/9 = 1066.67 kN, upper-layer (d = 1080) Mu = 3*1066.67*1.55 = 4960 kN.m, flexure 13027.5 mm2 vs As,min 0.0020*4560*1200 = 10944.0 mm2 (ACI 318-14 Table 7.6.1.1, SBC 304-CR-18 printed)
 */
class ACIPileCapGridSizingHandCheckTest {
    private val r = ACIPileFoundation().designPileCap(
        PileCapInput(axialLoad = 6000.0, momentX = 0.0, numberOfPiles = 9, pileDiameter = 600.0,
            pileSpacing = 1800.0, columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0)
    )

    @Test fun capCoversThreeByThreeGrid() {
        // CAP-EDGE-1: 3 x 1800 + 600 + 2 x 180 = 4560 (pile edge + overhang)
        assertEquals(4560.0, r.capWidth, 0.1)
        assertEquals(4560.0, r.capLength, 0.1)
        // As,min 0.0020*4560*1200 = 10944 (Table 7.6.1.1) is below the upper-layer flexure steel (d = 1105-25 = 1080): 13027.5
        assertEquals(13027.49, r.flexuralReinforcement.requiredArea, 5.0)
        assertTrue(r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea)
    }
}
