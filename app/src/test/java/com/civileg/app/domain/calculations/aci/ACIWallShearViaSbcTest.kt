// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/** ACI 318-14 evaluated from SBC 304-CR-18 text (11.5.4). Hand calc as SBCWallShearRowTest:
 *  Lw 4000, h 300, f'c 30, fyt 250: Vc = 893.88 kN, 10 mm @ 205 gives phi Vn = 1130.16 kN for Vu 800. */
class ACIWallShearViaSbcTest {
    private val base = ShearWallInput(
        WallType.ORDINARY, 4000.0, 300.0, 3000.0, 10, 5000.0, 800.0, 3000.0, 30.0, 400.0, 250.0, 25.0)

    @Test
    fun rowCarriesLabelAndPasses() {
        val r = ACIShearWall().designWall(base)
        val row = r.safetyChecks.first { it.name.startsWith("Wall shear") }
        assertTrue(row.name.contains("ACI 318 via SBC 304"))
        assertEquals(1130.16, row.limit, 0.05)
        assertTrue(row.isSafe)
        assertTrue(r.codeNotes.contains("ACI 318 evaluated from SBC 304 text"))
        assertNotEquals(ShearWallVerdict.PASS, r.verdict)
    }

    @Test
    fun thePageReportsTheSharedFunctionsRowAndSteel() {
        // This page has no shear helper of its own: the row and the bars are the shared SBC 304 function's output
        // for the ACI label. Pinned so that deleting the ACI helper cannot quietly take the page's shear row or its
        // steel with it - the deletion is only safe if what the user reads is still here.
        val r = ACIShearWall().designWall(base)
        val rows = r.safetyChecks.filter { it.name.startsWith("Wall shear") }
        assertEquals("one shear row, and it is the shared function's", 1, rows.size)
        assertTrue(rows[0].name.contains("ACI 318 via SBC 304"))
        assertEquals("phi Vn, kN", 1130.16, rows[0].limit, 0.05)
        assertEquals("bar diameter, mm", 10, r.horizontalReinforcement.diameter)
        assertEquals("bar spacing, mm", 205, r.horizontalReinforcement.spacing)
        assertTrue("the row must be a real comparison, not a placeholder", rows[0].isSafe)
    }

    @Test
    fun aboveMaximumFails() {
        // Vu/phi = 5333 > 0.83 sqrt(30) x 300 x 3200 = 4364.25 kN
        val r = ACIShearWall().designWall(base.copy(shearForce = 4000.0))
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }
}
