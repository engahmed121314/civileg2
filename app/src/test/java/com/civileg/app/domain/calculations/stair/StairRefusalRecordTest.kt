// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.stair

import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The refusal record's content, checked without a device: the gate, the engine's own reason, and the rule that nothing
 * on the page can be read as a result. The page's layout - banner first, at phone width and at A4 - is not asserted here
 * and cannot be: it is the render that shows it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StairRefusalRecordTest {

    private fun result(
        status: StairAnalysisStatus,
        reason: String? = null,
        failed: Boolean = false,
        analysisSpanM: Double = 0.0,
        adoptedRunMm: Double = 0.0
    ) = CalculatorEngine.StairResult(
        type = CalculatorEngine.StairType.SINGLE_FLIGHT,
        thickness = 0.0,
        reinforcement = CalculatorEngine.ReinforcementBar(),
        distributionReinforcement = CalculatorEngine.ReinforcementBar(),
        isSafe = false, concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0,
        code = DesignCode.ECP,
        safetyChecks = if (reason == null) emptyList() else listOf(
            CalculatorEngine.DesignSafetyCheck(
                name = "Case model support", value = 0.0, limit = 0.0, unit = "",
                isSafe = false, notAssessed = true, reason = reason
            )
        ),
        span = 3.2, riser = 170.0, tread = 300.0, fcu = 30.0, fy = 400.0, stairWidthMm = 1200.0,
        analysisStatus = status,
        analysisSpanM = analysisSpanM, adoptedRunMm = adoptedRunMm,
        calculationFailed = failed
    )

    @Test fun aDesignUsableResultHasNoRefusalRecord() {
        // The gate, the other way round: this path must never stand in for the design export.
        assertNull(StairRefusalRecord.of(result(StairAnalysisStatus.CASE_MODEL_IMPLEMENTED)))
        assertNull(StairRefusalRecord.of(result(StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED)))
    }

    @Test fun theReasonIsTheCaseModelRowVerbatim() {
        val engineReason = "Declared support: one end continuous. No analysis model for that case, so no design was produced."
        val record = StairRefusalRecord.of(result(StairAnalysisStatus.UNSUPPORTED_CASE, engineReason))
        assertNotNull(record)
        assertEquals("the record must print the engine's row, not a rewording of it", engineReason, record!!.reason)
    }

    @Test fun aRowWithoutTextFallsBackToTheStatusInThePagesWords() {
        val record = StairRefusalRecord.of(result(StairAnalysisStatus.UNSUPPORTED_CASE))!!
        assertEquals("No analysis model for this case.", record.reason)
        val failed = StairRefusalRecord.of(result(StairAnalysisStatus.UNSUPPORTED_CASE, failed = true))!!
        assertEquals("The calculation failed, so there is nothing to design.", failed.reason)
    }

    @Test fun everyNumberCarriesItsBasisAndNoneIsADesignValue() {
        val record = StairRefusalRecord.of(
            result(StairAnalysisStatus.UNSUPPORTED_CASE, "no model", analysisSpanM = 3.2, adoptedRunMm = 4800.0)
        )!!
        assertTrue("the record carries no entered values", record.lines.isNotEmpty())
        // Entered values are the engineer's, and they are labelled so.
        val entered = record.lines.filter { it.basis == StairRefusalRecord.Basis.ENTERED }.map { it.label }
        assertTrue("the entered span is missing", entered.contains("Span"))
        assertTrue("the entered width is missing", entered.contains("Stair width"))
        // Nothing derived is labelled as a result, and no line claims a design value.
        val derived = record.lines.filter { it.basis == StairRefusalRecord.Basis.DERIVED_BEFORE_STOP }.map { it.label }
        assertEquals("only numbers produced before the stop may be derived", listOf("Analysis span", "Adopted run"), derived)
        for (l in record.lines) {
            val label = l.label.lowercase()
            assertFalse("a refusal record must not carry a design value: ${l.label}",
                label.contains("thickness") || label.contains("reinforcement") || label.contains("quantity") || label.contains("cost"))
        }
        assertTrue("the page must say the design values are absent", StairRefusalRecord.ABSENT.contains("No design values were produced"))
        assertEquals("the banner is the first thing on the page", "NO DESIGN", StairRefusalRecord.BANNER)
    }
}
