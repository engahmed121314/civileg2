// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 Table 6-14 and 6-5-2-2-1: the row is selected by the section's own
 * stress state. Pu is entered as compression, so the all-tension row never applies; the state is compression when
 * the neutral axis reaches the far face (c >= Lw) and bending otherwise. Hand numbers: 4000 x 300 wall, fcu 30,
 * fy 400, 0.40 % of 1 200 000 mm2 = 4800 mm2, 32 bars of 14 mm = 32 x 153.94 = 4926 mm2.
 */
class ECPTable614StateTest {
    private val engine = ECPShearWall()
    private fun wall(pu: Double, fy: Double = 400.0, fcu: Double = 30.0) = ShearWallInput(
        wallType = WallType.ORDINARY, wallLength = 4000.0, wallThickness = 300.0,
        axialLoad = pu, bendingMoment = 1000.0, fcu = fcu, fy = fy, fyv = 400.0
    )

    @Test
    fun totalIsFortyHundredthsOfAPercentForEveryGradeAndStrength() {
        for (fy in listOf(240.0, 400.0, 500.0)) {
            assertEquals(0.0040, engine.minVerticalRatio(wall(2000.0, fy)), 1e-12)
        }
        val r = engine.designWall(wall(2000.0))
        assertEquals(4800.0, r.verticalReinforcement.requiredArea, 1e-6)
    }

    @Test
    fun bendingStateChecksTheTensionSideRatioAsItsOwnRow() {
        val r = engine.designWall(wall(2000.0))
        assertTrue(r.codeNotes.any { it.startsWith("Table 6-14 row: bending") })
        val row = r.safetyChecks.single { it.name.startsWith("Tension-side vertical steel") }
        // fy 400, fcu 30: 0.15 % of 1 200 000 = 1800 mm2; the bars beyond c = 903 mm are 24 of 14 mm = 3694.5
        assertEquals(1800.0, row.limit, 1e-6)
        assertEquals(24 * Math.PI * 14 * 14 / 4.0, row.value, 1e-6)
        val total = r.safetyChecks.single { it.name.startsWith("Vertical steel, total of both faces") }
        assertEquals(0.40, total.limit, 1e-12)
    }

    @Test
    fun compressionStateHasNoTensionSideRow() {
        val r = engine.designWall(wall(15000.0))   // c = 4283 mm >= Lw
        assertTrue(r.codeNotes.any { it.startsWith("Table 6-14 row: section wholly in compression") })
        // The note above proves the notes exist; the absence below is over the checks, so say the wall emitted them.
        // An ordinary wall always carries the Table 6-14 total row (ECPShearWall.kt:242).
        assertTrue(
            "the wall must emit its Table 6-14 total row: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.any { it.name.startsWith("Vertical steel, total of both faces") }
        )
        assertTrue(r.safetyChecks.none { it.name.startsWith("Tension-side vertical steel") })
    }

    @Test
    fun tensionSideRatioByGradeAndStrength() {
        assertEquals(0.0025, engine.tensionSideRatio(wall(0.0, fy = 240.0)), 1e-12)
        assertEquals(0.0025, engine.tensionSideRatio(wall(0.0, fy = 300.0)), 1e-12)   // not in the table: the 240 value
        assertEquals(0.0015, engine.tensionSideRatio(wall(0.0, fcu = 25.0)), 1e-12)
        assertEquals(0.0015, engine.tensionSideRatio(wall(0.0, fcu = 30.0)), 1e-12)
        assertEquals(0.0018, engine.tensionSideRatio(wall(0.0, fcu = 40.0)), 1e-12)
        assertEquals(0.00165, engine.tensionSideRatio(wall(0.0, fcu = 35.0)), 1e-12)  // linear between 30 and 40
    }

    @Test
    fun anAxialLoadWithNoEquilibriumDepthPrintsNoStateAndFails() {
        // Pu 30000 kN is above the force at a = Lw (the block covers the whole depth and the model has no equilibrium
        // depth). That is not "wholly in compression": no state is established, so no state row is selected and the
        // check fails on the comparison the model can make.
        val r = engine.designWall(wall(30000.0))
        // The single row read at the end of this test proves the checks exist; the note list is the subject of the
        // second absence and needs the same proof (ECPShearWall.kt:86-94, :229 write notes on every wall).
        assertTrue("the wall must carry its notes: ${r.codeNotes}", r.codeNotes.isNotEmpty())
        assertTrue(r.safetyChecks.none { it.name.startsWith("Tension-side vertical steel") })
        assertTrue(r.codeNotes.none { it.startsWith("Table 6-14 row:") })
        val row = r.safetyChecks.single { it.name.startsWith("Axial load within what the block model carries") }
        assertEquals(30000.0, row.value, 1e-9)
        assertTrue("the bound is a real number, not a placeholder", row.limit > 0.0 && !row.limit.isNaN())
        assertTrue(!row.isSafe)
        assertEquals(com.civileg.app.domain.ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun theAcReqFloorIsStatedAsNotApplied() {
        val r = engine.designWall(wall(2000.0))
        assertTrue(r.codeNotes.any { it.startsWith("6-5-2-2-1 also sets a floor of 0.50 %") })
    }

    @Test
    fun noEnvelopeRowIsPrinted() {
        val r = engine.designWall(wall(2000.0))
        // The absence is over the notes, so say the wall emitted notes: every ordinary wall carries its Table 6-14
        // row note, which the two tests above assert, and an engine that wrote no notes satisfies the absence free.
        assertTrue("the wall must emit its Table 6-14 row note", r.codeNotes.any { it.startsWith("Table 6-14 row:") })
        assertTrue(r.codeNotes.none { it.contains("envelope") })
    }
}
