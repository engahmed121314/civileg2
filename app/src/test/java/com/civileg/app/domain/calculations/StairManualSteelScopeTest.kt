// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Entered bars are applied on the ECP lane only. The ACI and SBC lanes do not read them, and the
 * engine refuses a run that carries them on those lanes, which is why the page must not offer the
 * block there: filling it in walked a user into a refusal for a design the lane could have run on
 * its own bars.
 */
class StairManualSteelScopeTest {

    private fun input(manual: Boolean) = StaircaseInput(
        stairType = StairType.STRAIGHT, span = 3.0, totalRise = 1.8, stairWidth = 1.2,
        waistThickness = 200.0, fcu = 25.0, fy = 400.0,
        supportCondition = StairSupportCondition.SIMPLY_SUPPORTED,
        manualMainDia = if (manual) 16 else null,
        manualMainSpacing = if (manual) 150.0 else null,
        manualTopDia = if (manual) 12 else null,
        manualTopSpacing = if (manual) 200.0 else null
    )

    @Test
    fun `the ECP lane designs on the entered bars`() {
        val manual = ECPStaircase().designStaircase(input(manual = true))
        // The label now states the count as well: bars per metre from the entered spacing, 1000/150 rounded.
        assertEquals("7 Ø16 @ 150 mm", manual.mainRebar)
        assertEquals(16.0 * 16.0 * Math.PI / 4.0 * 1000.0 / 150.0, manual.mainRebarArea, 0.5)
        assertEquals("5 Ø12 @ 200 mm", manual.flightTopRebar)
    }

    @Test
    fun `the other lanes do not read them, so the page must not offer the block there`() {
        for (lane in listOf(ACIStaircase(), SBCStaircase())) {
            val auto = lane.designStaircase(input(manual = false))
            val entered = lane.designStaircase(input(manual = true))
            assertEquals(auto.mainRebar, entered.mainRebar)
            assertEquals(auto.distributionRebar, entered.distributionRebar)
            assertEquals(auto.mainRebarArea, entered.mainRebarArea, 1e-9)
            assertEquals(auto.maxMoment, entered.maxMoment, 1e-9)
        }
    }

    @Test
    fun `the entered bars reach the result the page draws and schedules`() {
        // The bars are not only a display field: they are the result's reinforcement, which the
        // drawing, the BBS and the quantities read. Applying them on a lane that ignores them would
        // issue the engine's bars under the user's numbers.
        val manual = ECPStaircase().designStaircase(input(manual = true))
        assertTrue(manual.mainRebar.contains("16"))
        assertTrue(manual.codeNotes.any { it.contains("Manual bottom steel entered by the user") })
    }
}
