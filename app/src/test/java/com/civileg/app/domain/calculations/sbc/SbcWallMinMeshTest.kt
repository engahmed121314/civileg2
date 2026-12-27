// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 11.6.1 and Table 11.6.1: the table governs a wall's distributed minima
 * only while the in-plane shear does not exceed 0.5 phi Vc, and above that 11.6.2 sets 0.0025 each way.
 *
 * The wall page used to apply 0.0025 unconditionally and cite 11.6.2 as though it were unconditional. Below the
 * threshold the table's rows are lower, and the row turns on the bar size as well as the yield: 16 mm or smaller at
 * fy >= 420 MPa takes 0.0012 longitudinal and 0.0020 transverse, 16 mm or smaller below 420 MPa takes 0.0015 and
 * 0.0025, and bars larger than 16 mm take 0.0015 and 0.0025 at any fy.
 *
 * The wall below is Lw 4000, h 300, fcu 30: Vc = 0.17 x sqrt(30) x 300 x 3200 / 1000 = 893.9 kN, so the threshold is
 * 0.5 x 0.75 x 893.9 = 335.2 kN. Vu 100 is under it and Vu 800 is over it.
 */
class SbcWallMinMeshTest {

    private fun wall(vu: Double, fy: Double = 420.0, fyv: Double = 420.0) = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = 500.0,
        shearForce = vu,
        bendingMoment = 500.0,
        fcu = 30.0,
        fy = fy,
        fyv = fyv,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 3200.0
    )

    @Test
    fun `the table row follows the printed bar size and yield`() {
        val small = SbcWallMinMesh.row(420.0, 16.0)
        assertEquals(0.0012, small.rhoL, 1e-12)
        assertEquals(0.0020, small.rhoT, 1e-12)

        val smallLowFy = SbcWallMinMesh.row(400.0, 16.0)
        assertEquals(0.0015, smallLowFy.rhoL, 1e-12)
        assertEquals(0.0025, smallLowFy.rhoT, 1e-12)

        val large = SbcWallMinMesh.row(420.0, 20.0)
        assertEquals("a bar larger than 16 mm takes the 0.0015 row at any fy", 0.0015, large.rhoL, 1e-12)
        assertEquals(0.0025, large.rhoT, 1e-12)
    }

    @Test
    fun `the threshold is 0_5 phi Vc and phi is the table factor 0-75`() {
        // The number the page prints, pinned: 0.5 x 0.75 x 0.17 x sqrt(30) x 300 x 3200 / 1000.
        val vc = SbcWallMinMesh.vcOrdinary(30.0, 300.0, 3200.0)
        assertEquals(893.88, vc, 0.05)
        assertTrue(SbcWallMinMesh.governsTable1161(100.0, 30.0, 300.0, 3200.0, 0.75))
        assertFalse(SbcWallMinMesh.governsTable1161(800.0, 30.0, 300.0, 3200.0, 0.75))
        assertEquals(335.2, 0.5 * 0.75 * vc, 0.1)
    }

    @Test
    fun `an ordinary wall under the threshold takes the table row and says so`() {
        val r = SBCShearWall().designWall(wall(100.0))

        val note = r.codeNotes.firstOrNull { it.contains("Horizontal steel minimum (Table 11.6.1)") }
        assertTrue("the page must name the rule it applied: ${r.codeNotes}", note != null)
        assertTrue("the note carries the threshold arithmetic: $note", note!!.contains("0.5 x 0.75 x 893.9 = 335.2"))
        assertTrue("the note names the row: $note", note.contains("16 mm or smaller, fy >= 420 MPa"))

        val rhoH = r.horizontalReinforcement.requiredArea / (300.0 * 1000.0)
        assertEquals("the transverse minimum is the table's 0.0020, not 0.0025", 0.0020, rhoH, 1e-9)

        val vNote = r.codeNotes.firstOrNull { it.startsWith("Vertical steel minimum (Table 11.6.1)") }
        assertTrue("the vertical minimum is stated too: ${r.codeNotes}", vNote != null)
        val rhoV = r.verticalReinforcement.requiredArea / (300.0 * 4000.0)
        assertTrue("bars 16 mm or smaller take 0.0012: diameter ${r.verticalReinforcement.diameter}, rho $rhoV",
            r.verticalReinforcement.diameter > 16 || kotlin.math.abs(rhoV - 0.0012) < 1e-9)
    }

    @Test
    fun `an ordinary wall at or above the threshold keeps 0_0025 and prints no table note`() {
        val r = SBCShearWall().designWall(wall(800.0))

        assertFalse(
            "11.6.2 governs here, so the table note must not appear: ${r.codeNotes}",
            r.codeNotes.any { it.contains("Horizontal steel minimum (Table 11.6.1)") }
        )
        val rhoH = r.horizontalReinforcement.requiredArea / (300.0 * 1000.0)
        assertTrue("the transverse minimum is at least 11.6.2's 0.0025: $rhoH", rhoH >= 0.0025 - 1e-9)
    }
}
