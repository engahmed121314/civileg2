// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The stair result carries the bar counts its own selection produced.
 *
 * The labels state a count, but a count that exists only inside a display string cannot be printed on a sheet without
 * being parsed back out of it or divided out of the spacing at print time - and a derived count is a number no design
 * computed. So the selection returns its count beside its label, the result carries it, and a consumer prints that.
 */
class StairBarCountFieldsTest {

    private fun input() = StaircaseInput(
        StairType.STRAIGHT, 3.0, 1.8, 1.2, 200.0, 25.0, 360.0, 6.0, 4.0, 0, 0.0
    )

    private fun countOf(label: String): Int = label.substringBefore(" Ø").trim().toInt()

    @Test
    fun `every code path carries the main and distribution counts`() {
        val results = listOf(
            "ECP" to ECPStaircase().designStaircase(input()),
            "SBC" to SBCStaircase().designStaircase(input()),
            "ACI" to ACIStaircase().designStaircase(input())
        )
        for ((code, r) in results) {
            assertNotNull("$code carries no main bar count", r.mainBarCount)
            assertNotNull("$code carries no distribution bar count", r.distributionBarCount)
            // The field and the label state the same number: one design, two places it is printed.
            assertEquals("$code main count ${r.mainBarCount} against label ${r.mainRebar}",
                countOf(r.mainRebar), r.mainBarCount)
            assertEquals("$code distribution count ${r.distributionBarCount} against label ${r.distributionRebar}",
                countOf(r.distributionRebar), r.distributionBarCount)
        }
    }
}
