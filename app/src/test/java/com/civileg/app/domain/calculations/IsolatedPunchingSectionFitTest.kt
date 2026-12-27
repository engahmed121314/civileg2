// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An isolated footing whose plan cannot hold the punching section it checks must not answer that check.
 *
 * The plan comes from the bearing area and nothing else may set it: a footing resized past the bearing check is a
 * different footing from the one the hand checks describe, which is the rule the combined engines already follow. But
 * the critical section at d/2 from the column face then lies outside the footing on both sides, and none of the three
 * isolated engines can see that - checkPunchingShear takes no edge distances in any of them, and the multi-edge refusal
 * in the SBC file is on its combined path only. So the check is declined (assessed = false) with a reason naming the
 * plan and the section it needs, the reason travels in warnings and in assessmentIncomplete, and the plan is not
 * touched.
 *
 * Case, the same three times: 400 x 400 column, 800 mm thick, 300 kPa allowable, 400 kN factored. d is 715 mm in ACI
 * and SBC (cover 75) and about 738 mm in ECP (cover 50), so the section needs over 1100 mm each way while the bearing
 * area gives a plan under 1100 mm. A 3000 kN column on the same soil sizes the plan well past the section, and there
 * the check must run.
 */
class IsolatedPunchingSectionFitTest {

    private val load = LoadCombination.DEAD_LIVE

    private fun aci(axialLoad: Double = 400.0) = ACIFooting().designIsolatedFooting(
        fcu = 30.0, fy = 420.0, columnWidth = 400.0, columnDepth = 400.0, axialLoad = axialLoad,
        momentX = 0.0, momentY = 0.0, soilBearingCapacity = 300.0, footingDepth = 800.0,
        loadCombination = load, serviceAxialLoad = axialLoad / 1.4
    )

    private fun sbc(axialLoad: Double = 400.0) = SBCFooting().designIsolatedFooting(
        fcu = 30.0, fy = 420.0, columnWidth = 400.0, columnDepth = 400.0, axialLoad = axialLoad,
        momentX = 0.0, momentY = 0.0, soilBearingCapacity = 300.0, footingDepth = 800.0,
        loadCombination = load, serviceAxialLoad = axialLoad / 1.4
    )

    private fun ecp(axialLoad: Double = 400.0) = ECPFooting().also { it.coverMm = 50.0 }.designIsolatedFooting(
        fcu = 30.0, fy = 420.0, columnWidth = 400.0, columnDepth = 400.0, axialLoad = axialLoad,
        momentX = 0.0, momentY = 0.0, soilBearingCapacity = 300.0, footingDepth = 800.0,
        loadCombination = load, serviceAxialLoad = axialLoad / 1.5
    )

    private fun assertDeclinedNotResized(
        width: Double, length: Double, assessed: Boolean, safe: Boolean,
        warnings: List<String>, incomplete: List<String>
    ) {
        // The smallest section requirement of the three codes here is column + d = 400 + (800 - 75 - 10) = 1115 mm (SBC's
        // d; ACI's is the same and ECP's is larger on a 50 mm cover). "Not resized" means the plan stays below the section it
        // cannot hold - and 1100 is the SBC plan itself (bearing area, 50 mm rounding), so the bound must be the section.
        assertTrue("the plan must not be resized past the bearing check: $width x $length", width < 1115.0 && length < 1115.0)
        assertFalse("a section that is not there cannot pass", safe)
        assertFalse("and it must not be reported as a performed check", assessed)
        assertTrue("the reason must reach the page: $warnings", warnings.any { it.contains("does not fit inside this footing") })
        assertTrue("and travel with the result: $incomplete", incomplete.any { it.contains("does not fit inside this footing") })
    }

    @Test
    fun `aci isolated declines the punching check when the plan cannot hold the section`() {
        val r = aci()
        assertDeclinedNotResized(r.requiredWidth, r.requiredLength, r.punchingShearCheck.assessed, r.isSafe, r.warnings, r.assessmentIncomplete)
    }

    @Test
    fun `sbc isolated declines the punching check when the plan cannot hold the section`() {
        val r = sbc()
        assertDeclinedNotResized(r.requiredWidth, r.requiredLength, r.punchingShearCheck.assessed, r.isSafe, r.warnings, r.assessmentIncomplete)
    }

    @Test
    fun `ecp isolated declines the punching check when the plan cannot hold the section`() {
        val r = ecp()
        assertDeclinedNotResized(r.requiredWidth, r.requiredLength, r.punchingShearCheck.assessed, r.isSafe, r.warnings, r.assessmentIncomplete)
    }

    @Test
    fun `a plan the bearing area sizes past the section still runs the check`() {
        listOf(aci(3000.0), sbc(3000.0), ecp(3000.0)).forEach { r ->
            assertTrue("the section fits, so the check runs: ${r.requiredWidth} x ${r.requiredLength}", r.punchingShearCheck.assessed)
            assertFalse(
                "and no decline is recorded: ${r.assessmentIncomplete}",
                r.assessmentIncomplete.any { it.contains("does not fit inside this footing") }
            )
        }
    }
}
