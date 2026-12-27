// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stair bar labels state count, diameter and spacing on all three code paths.
 *
 * ECP was migrated first; SBC and ACI built the same "Ø.. @ .. mm" string without a count. The count in each label
 * is the one that engine's own selection computed, not a number derived from the spacing at print time, and the tests
 * below hold the shape on all three rather than on the one that happened to be edited last.
 */
class StairBarCalloutAllCodesTest {

    private fun input() = StaircaseInput(
        StairType.STRAIGHT, 3.0, 1.8, 1.2, 200.0, 25.0, 360.0, 6.0, 4.0, 0, 0.0
    )

    /** count, diameter, spacing - the three parts a callout has to state. */
    private val callout = Regex("""^\d+ Ø\d+ @ \d+ mm$""")

    @Test
    fun `every code path states the count in the main and distribution labels`() {
        val results = listOf(
            "ECP" to ECPStaircase().designStaircase(input()),
            "SBC" to SBCStaircase().designStaircase(input()),
            "ACI" to ACIStaircase().designStaircase(input())
        )
        for ((code, r) in results) {
            assertTrue("$code main label is not a callout: ${r.mainRebar}", callout.matches(r.mainRebar))
            assertTrue("$code distribution label is not a callout: ${r.distributionRebar}", callout.matches(r.distributionRebar))
            // The count in the label is the bars per metre that label's own spacing implies, which is the relation
            // each engine's selection used to build it.
            val parts = r.mainRebar.split("Ø", " @ ")
            val count = parts[0].trim().toInt()
            val spacing = parts[2].trim().split(" ")[0].toDouble()
            assertTrue("$code count $count does not match 1000 / spacing $spacing", count == Math.round(1000.0 / spacing).toInt())
            // The area is parsed back out of the label, so a count that broke the parse would show as a zero here.
            assertTrue("$code main area parsed as ${r.mainRebarArea}", r.mainRebarArea > 0.0)
            assertFalse("$code label carries an edition year: ${r.mainRebar}", r.mainRebar.contains("2025") || r.mainRebar.contains("2020"))
        }
    }
}
