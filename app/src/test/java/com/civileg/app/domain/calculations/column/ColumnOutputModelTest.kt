package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CalculatorEngine.ColumnResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine.DesignSafetyCheck
import com.civileg.app.domain.calculations.utils.CalculatorEngine.ReinforcementBar
import com.civileg.app.domain.calculations.utils.CalculatorEngine.StirrupReinforcement
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Expected values are written out by hand, not read back from the code under test. */
class ColumnOutputModelTest {
    private fun result(
        checks: List<DesignSafetyCheck> = listOf(DesignSafetyCheck("Axial Capacity", 1000.0, 1500.0, "kN", true)),
        isSafe: Boolean = true, complete: Boolean = true, axialAssessed: Boolean = true,
        code: DesignCode = DesignCode.ECP
    ) = ColumnResult(
        width = 300.0, depth = 400.0, appliedAxial = 1234.56, code = code,
        reinforcement = ReinforcementBar(numBars = 8, diameter = 16),
        stirrups = StirrupReinforcement(description = "Ø8@150"),
        concreteVolume = 0.27, steelWeight = 52.349,
        safetyChecks = checks, isSafe = isSafe, assessmentComplete = complete, axialAssessed = axialAssessed
    )

    @Test fun coverIs50ForSbcAnd40ForEcpAndAci() {
        assertEquals(50.0, ColumnCover.mm(DesignCode.SBC), 0.0)
        assertEquals(40.0, ColumnCover.mm(DesignCode.ECP), 0.0)
        assertEquals(40.0, ColumnCover.mm(DesignCode.ACI), 0.0)
        assertEquals(50.0, ColumnOutputModel.from(result(code = DesignCode.SBC)).coverMm, 0.0)
    }

    @Test fun failedCheckOutranksIncompleteAssessment() {
        val failing = listOf(DesignSafetyCheck("Biaxial Moment", 120.0, 100.0, "%", false))
        assertEquals(ColumnStatus.FAIL, ColumnStatus.of(result(failing, isSafe = false, complete = false)))
        assertEquals(ColumnStatus.FAIL, ColumnStatus.of(result(failing, isSafe = false, axialAssessed = false)))
    }

    @Test fun passedButIncompleteReadsPreliminaryNeverSafe() {
        assertEquals(ColumnStatus.PRELIMINARY, ColumnStatus.of(result(isSafe = true, complete = false)))
    }

    @Test fun axialOutsideDomainWithNoFailedCheckIsPreliminary() {
        // No "NOT ASSESSED" status is shown: an unassessed axial value keeps the result preliminary.
        assertEquals(ColumnStatus.PRELIMINARY, ColumnStatus.of(result(isSafe = false, axialAssessed = false)))
    }

    @Test fun completeAndPassedIsSafe() {
        assertEquals(ColumnStatus.SAFE, ColumnStatus.of(result()))
    }

    @Test fun slendernessRowAloneDoesNotFailAColumn() {
        val checks = listOf(DesignSafetyCheck("Slenderness", 40.0, 22.0, "", false))
        assertEquals(ColumnStatus.SAFE, ColumnStatus.of(result(checks)))
    }

    @Test fun failWithoutAnyFailedRowStillFails() {
        assertEquals(ColumnStatus.FAIL, ColumnStatus.of(result(isSafe = false)))
    }

    @Test fun modelPrintsTheSameValuesTheResultHolds() {
        val m = ColumnOutputModel.from(result())
        assertEquals("1234.6 kN", m.appliedPuText)
        assertEquals("8Ø16", m.reinforcementText)
        assertEquals("Ø8@150", m.stirrupsText)
        assertEquals("0.270 m3", m.concreteVolumeText)
        assertEquals("52.3 kg", m.steelWeightText)
    }

    @Test fun bbsQuotesTheSameNetSteelAndCarriesNoPreliminaryLabel() {
        val text = ColumnOutputModel.from(result()).bbsStatusText
        assertFalse(text.contains("PRELIMINARY"))
        assertTrue(text.contains("52.3 kg"))
    }

    @Test fun steelAboveTheLimitCarriesTheRowsOwnNumbers() {
        // 4.90 % against the 4 % the row applies. The note must carry the ROW's numbers, so that a change in the row
        // moves the note with it: no second calculation of the percentage or of the limit anywhere.
        val checks = listOf(DesignSafetyCheck("Reinforcement Ratio", 4.90, 4.0, "%", false))
        val limit = ColumnOutputModel.from(result(checks, isSafe = false)).reinforcementLimit
        assertNotNull(limit)
        assertEquals(4.90, limit!!.percent, 0.0)
        assertEquals(4.0, limit.limitPercent, 0.0)
        assertEquals("ECP 203-2025 6-4-7", limit.clause)
    }

    @Test fun steelInsideTheLimitCarriesNoNote() {
        val checks = listOf(DesignSafetyCheck("Reinforcement Ratio", 2.10, 4.0, "%", true))
        assertNull(ColumnOutputModel.from(result(checks)).reinforcementLimit)
    }

    @Test fun anUnassessedRatioRowCarriesNoNote() {
        val checks = listOf(DesignSafetyCheck("Reinforcement Ratio", 0.0, 4.0, "%", false, notAssessed = true))
        assertNull(ColumnOutputModel.from(result(checks)).reinforcementLimit)
    }

    @Test fun theClauseFollowsTheCodeTheRowWasFormedFrom() {
        val checks = listOf(DesignSafetyCheck("Reinforcement Ratio", 9.0, 8.0, "%", false))
        assertEquals(
            "ACI 318 10.6.1.1",
            ColumnOutputModel.from(result(checks, isSafe = false, code = DesignCode.ACI)).reinforcementLimit!!.clause
        )
        assertEquals(
            "SBC 304-CR-18 18.7.4.1",
            ColumnOutputModel.from(result(checks, isSafe = false, code = DesignCode.SBC)).reinforcementLimit!!.clause
        )
    }
}
