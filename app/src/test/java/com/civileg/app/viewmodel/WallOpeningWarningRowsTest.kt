package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.base.WallOpeningDesign.WarningKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The safety-table rows must follow the KIND each warning carries, not its position or its text.
 * The kinds are deliberately interleaved (a disclosure first, a failure last, two failures apart) so a
 * mapping that goes back to "first warning = failure" or "all warnings = failure" fails here.
 */
class WallOpeningWarningRowsTest {

    private val empty = WallOpeningDesign.ReinforcementResult(0.0, 0, 0.0, 0.0, 0.0, true)

    private fun result(
        warnings: List<String>,
        kinds: List<WarningKind>,
        status: WallOpeningDesign.Status = WallOpeningDesign.Status.FAIL
    ) = WallOpeningDesign.Result(
        openingReinforcement = empty,
        headerBeamReinforcement = empty,
        sillReinforcement = empty,
        verticalReinforcementEachSide = empty,
        status = status,
        warnings = warnings,
        warningKinds = kinds
    )

    @Test
    fun rowsFollowKindNotPosition() {
        val rows = warningRows(
            result(
                listOf("disclosure A", "advisory note", "failure B", "disclosure C", "failure D"),
                listOf(WarningKind.NOT_ASSESSED, WarningKind.INFO, WarningKind.FAILURE, WarningKind.NOT_ASSESSED, WarningKind.FAILURE)
            )
        )
        assertEquals(5, rows.size)
        assertEquals(listOf("disclosure A", "advisory note", "failure B", "disclosure C", "failure D"), rows.map { it.name })
        // none of them is ever a pass
        assertTrue(rows.all { !it.passed })
        // NOT_ASSESSED: not assessed, not informational
        for (i in listOf(0, 3)) { assertTrue(rows[i].notAssessed); assertFalse(rows[i].informational) }
        // INFO: informational, not "not assessed"
        assertTrue(rows[1].informational); assertFalse(rows[1].notAssessed)
        // FAILURE: neither flag, so it renders and counts as a failed check
        for (i in listOf(2, 4)) { assertFalse(rows[i].notAssessed); assertFalse(rows[i].informational) }
    }

    @Test
    fun missingKindOnNonFailResultReadsAsNotAssessed() {
        val rows = warningRows(result(listOf("x", "y"), listOf(WarningKind.NOT_ASSESSED), WallOpeningDesign.Status.NOT_ASSESSED))
        assertTrue(rows[1].notAssessed)
        assertFalse(rows[1].informational)
    }

    @Test
    fun noKindsOnNonFailResultGivesNoInventedFailures() {
        val rows = warningRows(result(listOf("a", "b"), emptyList(), WallOpeningDesign.Status.NOT_ASSESSED))
        assertTrue(rows.all { it.notAssessed && !it.informational && !it.passed })
    }

    @Test
    fun noKindsOnFailResultReadsAsFailureNotUnderstated() {
        val rows = warningRows(result(listOf("a", "b"), emptyList(), WallOpeningDesign.Status.FAIL))
        assertTrue(rows.all { !it.notAssessed && !it.informational && !it.passed })
    }

    @Test
    fun shortKindListOnFailResultKeepsEngineKindAndFailsTheRest() {
        val rows = warningRows(result(listOf("disclosure", "unkinded"), listOf(WarningKind.NOT_ASSESSED), WallOpeningDesign.Status.FAIL))
        assertTrue(rows[0].notAssessed)
        assertFalse(rows[1].notAssessed)
    }
}
