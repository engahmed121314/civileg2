// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.stair

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI and SBC stair lanes do not compute a deflection. This is not a gap in the tests: it is what
 * those pages do, and the honest record of it is an assertion on the absence, with the sentence the page
 * prints, so that a future change that starts computing a deflection cannot land while this stays green.
 *
 * Case: straight flight, span 3.0 m, rise 1.8 m, width 1.2 m, waist 150 mm, dead 6.0, live 4.0,
 * fcu 25, fy 420, simply supported.
 */
class StairDeflectionAbsenceTest {

    private val input = StaircaseInput(
        stairType = StairType.STRAIGHT,
        span = 3.0,
        totalRise = 1.8,
        stairWidth = 1.2,
        waistThickness = 150.0,
        fcu = 25.0,
        fy = 420.0,
        deadLoad = 6.0,
        liveLoad = 4.0,
        supportCondition = StairSupportCondition.SIMPLY_SUPPORTED
    )

    @Test
    fun `ACI stair straight flight span 3_0 m rise 1_8 m waist 150 - deflection is not computed and the page says so`() {
        val r = ACIStaircase().designStaircase(input)
        assertFalse("the ACI lane computes no deflection: deflectionComputed must stay false", r.deflectionComputed)
        assertTrue(
            "the page must keep stating that deflection is not computed; notes were ${r.codeNotes}",
            r.codeNotes.any { it.contains("Deflection is not computed") }
        )
    }

    @Test
    fun `SBC stair straight flight span 3_0 m rise 1_8 m waist 150 - deflection is not computed and the page says so`() {
        val r = SBCStaircase().designStaircase(input)
        assertFalse("the SBC lane computes no deflection: deflectionComputed must stay false", r.deflectionComputed)
        assertTrue(
            "the page must keep stating that deflection is not computed; notes were ${r.codeNotes}",
            r.codeNotes.any { it.contains("Deflection is not computed") }
        )
    }
}
