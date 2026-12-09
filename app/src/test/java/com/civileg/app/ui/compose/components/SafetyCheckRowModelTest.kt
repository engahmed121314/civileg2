package com.civileg.app.ui.compose.components

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.checkReasonText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The safety card's row model. A page can lie about a check in three ways: drop the row, show it as a pass, or
 * print a bare "NOT ASSESSED". Each of those is a test here, and so is the shape the sealed type exists to prevent:
 * a row that says it did not run while carrying the numbers the engine left behind.
 */
class SafetyCheckRowModelTest {

    private fun check(
        name: String,
        isSafe: Boolean,
        notAssessed: Boolean,
        reason: String? = null
    ) = CalculatorEngine.DesignSafetyCheck(name, 0.0, 1.0, "", isSafe, notAssessed = notAssessed, reason = reason)

    @Test
    fun aCheckThatDidNotRunKeepsARow() {
        // The engines leave isSafe = true on an unassessed check ("nothing failed"), so the state must not follow isSafe.
        val row = check("Punching Shear", isSafe = true, notAssessed = true, reason = "a reason").cardRow()
        assertTrue("a not-assessed check must be a row that did not run", row is CheckCardRow.DidNotRun)
        assertEquals("Punching Shear", row.name)
    }

    @Test
    fun anAssessedCheckIsAPassOrAFailure() {
        val pass = check("Flexure Steel", isSafe = true, notAssessed = false).cardRow()
        val fail = check("Flexure Steel", isSafe = false, notAssessed = false).cardRow()
        assertTrue(pass is CheckCardRow.Ran && pass.isSafe)
        assertTrue(fail is CheckCardRow.Ran && !fail.isSafe)
    }

    @Test
    fun theVerdictPhraseIsDroppedAndTheReasonKept() {
        assertEquals(
            "weight/buoyancy ratio computed (groundwater at the surface assumed)",
            checkReasonText("NOT ASSESSED: weight/buoyancy ratio computed (groundwater at the surface assumed)")
        )
        assertEquals(
            "SBC 304-CR-18 1.4.8 excludes tanks and reservoirs",
            checkReasonText("NOT ASSESSED as a tank: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs")
        )
        assertEquals(
            "above 3.0 m: the cantilever wall rule covers h <= 3.0 m",
            checkReasonText("NOT ASSESSED above 3.0 m: the cantilever wall rule covers h <= 3.0 m")
        )
    }

    @Test
    fun aReasonThatNamesNoVerdictIsKeptWhole() {
        val reason = "crack-width check required (t > 160 mm): ECP 203-2025 4-3-2-6 sets the width limit"
        assertEquals(reason, checkReasonText(reason))
    }

    @Test
    fun noRowReasonPrintsTheVerdictWording() {
        val reasons = listOf(
            "NOT ASSESSED: weight/buoyancy ratio computed",
            "NOT ASSESSED as a tank: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs",
            "NOT ASSESSED above 3.0 m: the cantilever wall rule covers h <= 3.0 m"
        )
        reasons.forEach { reason ->
            val row = check("Code Scope", isSafe = false, notAssessed = true, reason = reason).cardRow()
            val text = (row as CheckCardRow.DidNotRun).reason
            assertFalse(text, text.contains("NOT ASSESSED"))
            assertTrue(text, text.isNotBlank())
        }
    }

    @Test
    fun anAssessedRowPrintsItsNumbers() {
        val row = CalculatorEngine.DesignSafetyCheck("Soil Bearing", 180.0, 200.0, "kPa", true).cardRow()
        assertEquals("\u2066180.00 / 200.00 kPa\u2069", row.numbersText())
    }

    @Test
    fun aRowThatDidNotRunHasNoNumbersToPrint() {
        // The engines keep the computed value on a check they could not assess; the row must not carry it.
        val row = check("Punching Shear", isSafe = true, notAssessed = true, reason = "no perimeter formed").cardRow()
        assertEquals("", row.numbersText())
    }

    @Test
    fun aRecordSavedBeforeTheReasonExistedStillGetsARow() {
        // Results are stored as JSON: a result saved by an older build has no reason field, so it reads back as null.
        val row = check("Punching Shear", isSafe = true, notAssessed = true, reason = null).cardRow()
        assertTrue(row is CheckCardRow.DidNotRun)
        assertEquals("", (row as CheckCardRow.DidNotRun).reason)
    }

    @Test
    fun aVerdictRowCanNeverBecomeANumberRow() {
        // The pages that state a row from a result (the hollo-block slab's declared/assessed lines) go through here,
        // so a page cannot hand the card a value pair dressed as a verdict.
        val didNotRun = verdictRow("Material class", "bond class not declared", CheckRowState.DID_NOT_RUN)
        assertTrue(didNotRun is CheckCardRow.DidNotRun)
        assertEquals("", didNotRun.numbersText())
        val passed = verdictRow("Material class", "declared", CheckRowState.PASS)
        assertTrue(passed is CheckCardRow.RanVerdict && passed.isSafe)
    }
}
