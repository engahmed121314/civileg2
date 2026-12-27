// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand calcs (ECP 203-2025): ductile 6-8-3-3-1/2 (0.25 %, bars >= 10, s <= 200);
 * ordinary Table 6-14 (total 0.40 %), 6-5-2-2-1 (s <= 250), 6-5-2-2-2 (horizontal).
 */
class ShearWallLayoutTest {
    private val engine = ECPShearWall()

    @Test
    fun ductileLayout() {
        // As/m total = 0.0025 x 300 x 1000 = 750 -> 375 per curtain; 10 mm @ 200 = 78.54 x 5 = 392.7 >= 375
        val r = engine.designWall(ShearWallInput(wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0))
        assertEquals(10, r.verticalReinforcement.diameter)
        assertEquals(200, r.verticalReinforcement.spacing)
        // per curtain floor(3950/200)+1 = 20 -> 40 bars
        assertEquals(40, r.verticalReinforcement.bars)
        assertEquals(0.0025 * 300.0 * 4000.0, r.verticalReinforcement.requiredArea, 1e-6)
        assertEquals(10, r.horizontalReinforcement.diameter)
        assertEquals(200, r.horizontalReinforcement.spacing)
    }

    @Test
    fun ordinaryLayoutFy400() {
        // Table 6-14, total of both faces 0.40 % in the compression row and as the floor of the bending row:
        // 0.0040 x 300 x 1000 = 1200 -> 600 per curtain; 14 mm @ 250 = 615.8 >= 600
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, wallLength = 4000.0, wallThickness = 300.0, fy = 400.0))
        assertEquals(14, r.verticalReinforcement.diameter)
        assertEquals(250, r.verticalReinforcement.spacing)
        assertEquals(32, r.verticalReinforcement.bars) // floor(3950/250)+1 = 16 per curtain
        // horizontal: fyv 250 < 350 -> 0.30 % -> 900/m -> 450 per curtain; s <= min(15x16, 200) = 200;
        // 10 mm @ 200 = 392.7 < 450; 12 mm @ 200 = 565.5 >= 450
        assertEquals(12, r.horizontalReinforcement.diameter)
        assertEquals(200, r.horizontalReinforcement.spacing)
    }

    @Test
    fun ordinaryThinWallFailsMinThickness() {
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, wallThickness = 100.0))
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun unlistedGradeTakesThePrintedColumnAndSaysSo() {
        // A grade with no column in the tables takes the 240 column, the larger and therefore conservative
        // one. The page states which column it used instead of holding the design short of a verdict.
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, fy = 300.0, fyv = 300.0))
        assertTrue(r.codeNotes.any { it.startsWith("Vertical steel minimum") && it.contains("takes the 240 column") })
        assertTrue(r.codeNotes.any { it.startsWith("Horizontal steel minimum") && it.contains("takes the 240 column") })
        assertTrue(r.unassessed.none { it.startsWith("Vertical steel minimum") || it.startsWith("Horizontal steel minimum") })
        val ok = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, fy = 400.0, fyv = 240.0))
        // A none {} over the notes is true of an empty note list, and this wall has no other assertion: every wall
        // carries the code reference and the section title (ECPShearWall.kt:86-87) and the 6-5-2-2-1 sentence (:229).
        assertTrue("the wall must carry its notes: ${ok.codeNotes}", ok.codeNotes.isNotEmpty())
        assertTrue(ok.codeNotes.none { it.startsWith("Vertical steel minimum") || it.startsWith("Horizontal steel minimum") })
    }
}
