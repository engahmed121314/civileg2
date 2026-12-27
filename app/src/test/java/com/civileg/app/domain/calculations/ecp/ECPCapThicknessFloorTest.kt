// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cap thickness floor of ECP 203-2025 6-7-1 item 5, pinned where the smaller column dimension governs.
 *
 * Hand calc: 500 mm square column, pile spacing 1.2 m, D 400 mm, four piles, service axial 700 kN.
 *   spacing/3 = 400 mm; the cap floor is 400 mm; the smaller column dimension is 500 mm.
 *   Floor = max(400, 400, 500) = 500 mm, and the loop starts at the next 50 mm step, 500 mm, where the
 *   punching, one-way shear and pile checks pass, so the cap issues at 500 mm.
 * Measured, not assumed: with the old floor max(spacing/3, 400) the same input starts at 400 mm and the
 * shear loop raises it to 450 mm. So this case moves 450 -> 500 on identical input, and nothing else in
 * the suite notices that movement. The note names the column dimension as the reason, not the spacing.
 */
class ECPCapThicknessFloorTest {
    private val engine = ECPPileFoundation()

    @Test fun theSmallerColumnDimensionSetsTheFloor() {
        val cap = engine.designPileCap(
            PileCapInput(
                axialLoad = 700.0, numberOfPiles = 4, pileDiameter = 400.0, pileSpacing = 1200.0,
                columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0
            )
        )
        assertEquals(500.0, cap.capThickness, 1e-9)
        assertTrue(cap.notes.any { it.contains("smaller column dimension (500 mm)") })
    }
}
