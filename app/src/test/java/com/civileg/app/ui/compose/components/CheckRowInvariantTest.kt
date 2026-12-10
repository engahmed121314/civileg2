package com.civileg.app.ui.compose.components

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The invariant the stairs safety card depends on, checked across every lane, stair type and declared support:
 * a row that did not run never carries the sentence that says the model ran, and it has no numbers to print.
 *
 * It is a test rather than a sentence because the two things it compares are set in different places: the engines
 * decide `notAssessed` from the analysis status and write the reason beside it, and the card decides what a row
 * prints. A reason and a state that disagree is exactly how a row ends up saying it was not calculated next to a
 * pair of numbers, or claiming a model it never ran.
 */
class CheckRowInvariantTest {

    private val lanes: Map<String, StaircaseDesign> = mapOf(
        "ECP" to ECPStaircase(), "ACI" to ACIStaircase(), "SBC" to SBCStaircase()
    )

    private val implementedClaim = "Implemented analysis model"

    private fun input(type: StairType, support: StairSupportCondition) = StaircaseInput(
        stairType = type, span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0,
        fcu = 25.0, fy = 400.0, supportCondition = support,
        landingLengthMm = 1200.0, landingWidthMm = 1200.0, landingThicknessMm = 150.0
    )

    /** The row the page would draw for the engine's case-model check. */
    private fun caseModelRow(lane: StaircaseDesign, type: StairType, support: StairSupportCondition): CheckCardRow? {
        val result = runCatching { lane.designStaircase(input(type, support)) }.getOrNull() ?: return null
        val check = result.safetyChecks.firstOrNull { it.name == "Case model support" } ?: return null
        return CalculatorEngine.DesignSafetyCheck(
            name = check.displayName,
            value = check.value,
            limit = check.limit,
            unit = check.unit,
            isSafe = check.isSafe,
            notAssessed = check.notAssessed,
            reason = check.description
        ).cardRow()
    }

    @Test
    fun `a case-model row that did not run never claims an implemented model, and one that ran always has numbers`() {
        var rowsSeen = 0
        for ((laneName, lane) in lanes) {
            for (type in StairType.values()) {
                for (support in StairSupportCondition.values()) {
                    val where = "$laneName $type $support"
                    val row = caseModelRow(lane, type, support) ?: continue
                    rowsSeen++
                    when (row) {
                        is CheckCardRow.DidNotRun -> {
                            assertFalse(
                                "$where: a row that did not run claims a model ran: ${row.reason}",
                                row.reason.contains(implementedClaim)
                            )
                            assertTrue("$where: the row names no reason and no clause", row.reason.isNotBlank())
                            assertEquals("$where: a row that did not run printed numbers", "", row.numbersText())
                        }
                        is CheckCardRow.Ran -> assertTrue(
                            "$where: a row that ran printed no numbers",
                            row.numbersText().isNotBlank()
                        )
                        is CheckCardRow.RanVerdict -> Unit
                    }
                }
            }
        }
        assertTrue("no case-model row was produced at all, so nothing was checked", rowsSeen > 0)
    }

    @Test
    fun `a check the engine marked not assessed reaches the card as a row with no numbers`() {
        // The value/limit pair a page used to print beside "did not run": 0.08 against 0.13 is the ECP flexure row's
        // shape, and the engines leave those numbers on an unassessed check rather than clearing them.
        val check = CalculatorEngine.DesignSafetyCheck(
            name = "Punching Shear",
            value = 0.08,
            limit = 0.13,
            unit = "",
            isSafe = true,
            notAssessed = true,
            reason = "the critical perimeter is outside the drop panel, so no perimeter was formed"
        )
        val row = check.cardRow()
        assertTrue("a not-assessed check became ${row::class.simpleName}", row is CheckCardRow.DidNotRun)
        val didNotRun = row as CheckCardRow.DidNotRun
        assertEquals("", didNotRun.numbersText())
        assertFalse(didNotRun.reason.contains("0.08"))
        assertFalse(didNotRun.reason.contains("0.13"))
    }
}
