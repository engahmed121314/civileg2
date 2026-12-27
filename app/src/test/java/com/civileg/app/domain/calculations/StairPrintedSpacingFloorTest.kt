// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A printed spacing is truncated, never rounded up.
 *
 * Seven bars over a metre is a pitch of 142.857 mm. Printing 143 would put less steel on the sheet than the design
 * provided, because a larger pitch is fewer bars; printing 142 tightens it, which is the safe direction. This test
 * holds that direction on every stair label: the printed pitch may not exceed the exact pitch the count implies.
 */
class StairPrintedSpacingFloorTest {

    private fun input() = StaircaseInput(
        StairType.STRAIGHT, 3.0, 1.8, 1.2, 200.0, 25.0, 360.0, 6.0, 4.0, 0, 0.0
    )

    @Test
    fun `no stair label prints a pitch larger than the count implies`() {
        val results = listOf(
            "ECP" to ECPStaircase().designStaircase(input()),
            "SBC" to SBCStaircase().designStaircase(input()),
            "ACI" to ACIStaircase().designStaircase(input())
        )
        // The main label is the case where the count drives the pitch: numBars = ceil(As,req / barArea) and the pitch is
        // 1000 / numBars. The distribution label is the other way round - the pitch comes from the area and the count
        // is derived from it - so the floor rule does not apply to it and it is not asserted here.
        for ((code, r) in results) {
            val label = r.mainRebar
            val count = label.substringBefore(" Ø").trim().toInt()
            val printed = label.substringAfter(" @ ").substringBefore(" mm").trim().toDouble()
            val exact = 1000.0 / count
            assertTrue("$code prints $printed mm for $count bars, above the exact $exact mm: $label", printed <= exact)
        }
    }
}
