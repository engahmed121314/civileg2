// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.aci.ACIFlatSlab
import com.civileg.app.domain.calculations.sbc.SBCFlatSlab
import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gravity pair a step prints is the pair its number was computed with.
 *
 * The solid-slab step named the pair by hand - 1.4/1.6 for ECP and 1.2/1.6 for everything else - while the number
 * beside it came from CodeProvisions. ECP and ACI happened to agree; SBC, which takes 1.4 and 1.7, printed the light
 * pair next to a number computed on the heavy one. These are the hand numbers from the row's 12 Dec answer, on a
 * 6.0 x 7.5 m interior panel, h 250, finish 2, LL 3, dead 8.25.
 */
class GravityPairPrintedMatchesFactorsTest {

    @Test
    fun `the printed pair is the one the code's factors give`() {
        assertEquals("wu = 1.4DL + 1.6LL", CodeProvisions.gravityFormula(DesignCode.ECP))
        assertEquals("wu = 1.2DL + 1.6LL", CodeProvisions.gravityFormula(DesignCode.ACI))
        assertEquals("wu = 1.4DL + 1.7LL", CodeProvisions.gravityFormula(DesignCode.SBC))
        // Every code prints its own two factors, whichever they are: no pair is named anywhere else.
        for (code in DesignCode.entries) {
            val p = CodeProvisions.forCode(code)
            assertTrue(
                "$code prints a pair its factors do not form: ${CodeProvisions.gravityFormula(code)}",
                CodeProvisions.gravityFormula(code).contains("%.1f".format(p.loadFactorDead)) &&
                    CodeProvisions.gravityFormula(code).contains("%.1f".format(p.loadFactorLive))
            )
        }
    }

    private fun panel() = FlatSlabInput(
        panelType = PanelType.INTERIOR, lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
        liveLoad = 3.0, floorFinish = 2.0, columnWidth = 400.0, columnDepth = 400.0
    )

    @Test
    fun `the ACI flat slab carries the 1_2 and 1_6 pair`() {
        val r = ACIFlatSlab().design(panel())
        // D = 25 x 0.250 + 2 = 8.25; wu = 1.2 x 8.25 + 1.6 x 3 = 14.70 kN/m2; Q = 14.70 x 6.0 x 7.5 = 661.5 kN
        assertEquals(8.25, r.totalDeadLoad, 1e-9)
        assertEquals(14.70, r.totalFactoredLoad, 1e-9)
        assertEquals(661.5, r.totalFactoredLoad * 6.0 * 7.5, 1e-6)
    }

    @Test
    fun `the SBC flat slab carries the 1_4 and 1_7 pair`() {
        val r = SBCFlatSlab().design(panel())
        // wu = 1.4 x 8.25 + 1.7 x 3 = 11.55 + 5.10 = 16.65 kN/m2; Q = 16.65 x 6.0 x 7.5 = 749.25 kN
        assertEquals(8.25, r.totalDeadLoad, 1e-9)
        assertEquals(16.65, r.totalFactoredLoad, 1e-9)
        assertEquals(749.25, r.totalFactoredLoad * 6.0 * 7.5, 1e-6)
    }
}
