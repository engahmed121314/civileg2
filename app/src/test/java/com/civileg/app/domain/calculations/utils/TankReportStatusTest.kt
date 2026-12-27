// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank verdict that reaches a report, a sheet or a saved row.
 *
 * "Not assessed" is not a state this app prints: there is no such thing on a page, and a Status row that says it
 * tells an engineer the design was not assessed, on a document he may hand to a client. The incomplete case has to
 * say the assessment is incomplete, name the checks that did not run, and never read as a pass - in either language.
 */
class TankReportStatusTest {

    /** The engine's own incomplete case: a rectangular ground tank whose code acceptance never completes. */
    private fun incomplete() = CalculatorEngine(mockk(relaxed = true))
        .designTank(TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0)

    private fun banned(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("not assessed") || text.contains("\u063a\u064a\u0631 \u0645\u0642\u064a\u0645")
    }

    @Test
    fun theIncompleteTankVerdict_isNotAPassAndNotTheBannedPhrase() {
        val res = incomplete()
        assertFalse("fixture must be the incomplete case", res.codeAcceptanceComplete)
        assertFalse("an incomplete assessment must not read as a pass: ${res.reportStatus}", res.reportStatus.startsWith("SAFE"))
        assertFalse("banned phrase in the report status: ${res.reportStatus}", banned(res.reportStatus))
        assertFalse("banned phrase in the verdict token: ${res.safetyCheck}", banned(res.safetyCheck))
        assertTrue("the status must say the assessment is incomplete: ${res.reportStatus}", res.reportStatus.contains("INCOMPLETE"))
    }

    @Test
    fun theReportedStatus_carriesNoEngineReason() {
        val res = incomplete()
        val reasons = res.safetyChecks.filter { it.notAssessed }.mapNotNull { it.reason?.takeIf { r -> r.isNotBlank() } }
        assertTrue("the fixture must carry a check that did not run, with its reason", reasons.isNotEmpty())
        for (reason in reasons) {
            assertFalse("the report status repeats an engine reason: ${res.reportStatus}", res.reportStatus.contains(reason))
        }
        for (check in res.safetyChecks.filter { it.notAssessed }) {
            assertFalse("the report status names a check: ${res.reportStatus}", res.reportStatus.contains(check.name))
        }
        assertTrue(
            "the report status must tell the reader to review the design: ${res.reportStatus}",
            res.reportStatus.contains("review design")
        )
    }

    @Test
    fun noCalculationStepOnTheTankPage_printsTheBannedPhrase() {
        val res = incomplete()
        assertTrue("the fixture must carry steps, or this test proves nothing", res.calculationSteps.isNotEmpty())
        for (step in res.calculationSteps) {
            assertFalse("step ${step.stepNumber} result: ${step.result}", banned(step.result))
            assertFalse("step ${step.stepNumber} formula: ${step.formulaWithValues}", banned(step.formulaWithValues))
        }
    }

    @Test
    fun aFailedDesignStillReadsUnsafe() {
        assertTrue(TankVerdict.token(isSafe = false, codeAcceptanceComplete = false) == "UNSAFE")
        assertTrue(TankVerdict.token(isSafe = false, codeAcceptanceComplete = true) == "UNSAFE")
        assertTrue(TankVerdict.token(isSafe = true, codeAcceptanceComplete = true) == "SAFE")
    }
}
