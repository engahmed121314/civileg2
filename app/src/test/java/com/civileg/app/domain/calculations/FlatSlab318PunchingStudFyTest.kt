// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.PanelType
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Punching shear reinforcement in an ACI/SBC flat slab is credited at no more than 420 MPa.
 *
 * 22.6.3.2 (SBC 304-CR-18) sends the fyt used to calculate vs to the limits in 20.2.2.4, and Table
 * 20.2.2.4a prints no row for headed studs; the deformed-bar Shear row is 420 MPa. So raising the
 * entered yield above 420 must not buy a smaller stud or a wider spacing, and before this it did.
 *
 * The case: a 500 mm square interior column, d = 200 mm, fcu 30 MPa, 840 kN of column shear with no transferred
 * moment. The peak stress, 1.50 MPa, sits above phi vc = 1.36 MPa so studs are designed, and the demand is light
 * enough that the outer section d/2 beyond the last stud line is satisfied.
 */
class FlatSlab318PunchingStudFyTest {

    private fun core() = FlatSlab318Core(
        code = "SBC 304-CR-18",
        designCode = DesignCode.SBC,
        codeRef = "test",
        unitWeight = 25.0,
        gammaDead = 1.4,
        gammaLive = 1.7,
        loadNote = "test"
    )

    private fun studsAt(fy: Double) = core().punch(
        vuKN = 840.0,
        mscX = 0.0,
        mscY = 0.0,
        c1 = 500.0,
        c2 = 500.0,
        d = 200.0,
        fcu = 30.0,
        fy = fy,
        type = PanelType.INTERIOR,
        studsAllowed = true
    ).result

    @Test
    fun punchingStuds_creditNoMoreThan420() {
        val at420 = studsAt(420.0)
        val at500 = studsAt(500.0)

        assertTrue("the case must need studs for this to mean anything", at420.studDia > 0.0)
        assertTrue("and they must carry shear", at420.vsProvided > 0.0)

        assertEquals(at420.studDia, at500.studDia, 1e-9)
        assertEquals(at420.studSpacing, at500.studSpacing, 1e-9)
        assertEquals(at420.studRows, at500.studRows)
        assertEquals("the credited shear must not rise with the entered yield", at420.vsProvided, at500.vsProvided, 1e-9)
    }
}
