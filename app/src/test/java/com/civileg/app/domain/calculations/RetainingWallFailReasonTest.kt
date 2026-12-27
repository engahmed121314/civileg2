// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * A FAIL row says why. Ahmed opened the wall PDF on 23 Dec and page 6 read "OT FS 1.48 >= 1.50 FAIL", "Sliding FS 0.98
 * >= 1.50 FAIL", "Stem Anchorage 492.00 >= 640.00 FAIL" with the Reason column empty on all three: the reader is told
 * something is wrong and left to work out what. Every failing row now carries its own sentence - the comparison, the
 * margin it missed by, and what moves it - and a passing row carries none.
 */
class RetainingWallFailReasonTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** The 3.0 m wall the report was built from: overturning and sliding both fail at the app's 1.50 limits. */
    private fun result() = engine.designRetainingWall(
        height = 3.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
        fcu = 25.0, fy = 360.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    @Test
    fun everyFailingRowSaysWhatItMissedAndWhatWouldFixIt() {
        val failing = result().safetyChecks.filter { !it.isSafe && !it.notAssessed }
        assertTrue("this design has to fail at least one check for the row to mean anything", failing.isNotEmpty())
        failing.forEach { c ->
            val why = c.reason.orEmpty()
            assertTrue("${c.name} says FAIL with an empty reason", why.isNotBlank())
            assertTrue("${c.name}: the reason must name the check: $why", why.contains(c.name))
            assertTrue(
                "${c.name}: the reason must carry the row's own value: $why",
                why.contains(String.format(Locale.US, "%.2f", c.value))
            )
            assertTrue(
                "${c.name}: the reason must carry the row's own limit: $why",
                why.contains(String.format(Locale.US, "%.2f", c.limit))
            )
            assertTrue("${c.name}: the reason must say what moves it: $why", why.contains(":"))
        }
    }

    @Test
    fun aPassingRowCarriesNoReason() {
        result().safetyChecks.filter { it.isSafe }.forEach {
            assertNull("${it.name} passes and must not carry a reason", it.reason)
        }
    }
}
