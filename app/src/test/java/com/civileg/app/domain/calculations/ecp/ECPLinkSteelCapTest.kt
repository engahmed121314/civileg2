// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Punching-link yield cap, ECP 203-2025 4-2-2-1-6 item (هـ): the stirrup yield stress is not taken above
 * 420 N/mm2. The link area is a detailing count (the concrete-only punching check decides the verdict), but
 * at fy above 420 the raw value under-provided the links.
 *
 * Case: 4 piles at 3.0 m (5D), D 600, fcu 30, column 400 x 400, cover 75, P 160000 kN service. The cap
 * reaches the 2500 mm limit with punching still failing, so links are issued.
 *   t = 2500 mm, d = 2500 - 75 - 10 = 2415 mm, bo = 2 x (400 + 400) + 4 x 2415 = 11260 mm
 *   punching stress 8.2883 MPa against capacity 1.1336 MPa (engine-run)
 *   vpExcess = (8.2883 - 1.1336) x 11260 x 2415 / 1000 = 194555.43 kN
 *   asv = 194555.43 x 1000 / (min(fy, 420) / 1.15 x 2415) = 220.58 mm2
 *   fy 420 and fy 500 both give 220.58 mm2 -> the first size whose 4 legs cover it: 10 mm
 *     (4 x 78.54 = 314.16 mm2 >= 220.58), 4 links at the 75 mm spacing.
 *   Without the cap, fy 500 gives 194555.43 x 1000 / (500 / 1.15 x 2415) = 185.29 mm2 -> 8 mm
 *     (4 x 50.27 = 201.06 mm2), 8.9% short of the 220.58 mm2 the same case needs at 420.
 */
class ECPLinkSteelCapTest {
    private fun cap(fy: Double) = ECPPileFoundation().designPileCap(
        PileCapInput(
            axialLoad = 160000.0, numberOfPiles = 4, pileDiameter = 600.0, pileSpacing = 3000.0,
            columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = fy
        )
    )

    @Test
    fun linkSteelIsTheSameAtFy420AndFy500() {
        val at420 = cap(420.0).punchingReinforcement!!
        val at500 = cap(500.0).punchingReinforcement!!
        assertEquals(220.58, at420.requiredArea, 0.01)
        assertEquals(at420.requiredArea, at500.requiredArea, 1e-9)
        assertEquals(10, at500.diameter)
        assertEquals(4, at500.bars)
        assertEquals(75, at500.spacing)
        assertEquals(at420.diameter, at500.diameter)
        assertEquals(at420.bars, at500.bars)
        assertEquals(at420.spacing, at500.spacing)
    }

    @Test
    fun theCapIsStatedOnThePageOnlyWhenTheEnteredFyIsAboveIt() {
        assertTrue(cap(500.0).notes.any { it.contains("4-2-2-1-6") && it.contains("420") })
        assertTrue(cap(500.0).notes.any { it.contains("still sizes the flexural steel") })
        assertFalse(cap(400.0).notes.any { it.contains("4-2-2-1-6") })
        assertFalse(cap(420.0).notes.any { it.contains("4-2-2-1-6") })
    }
}
