package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.PileSettlementResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The settlement row on the pile sheet.
 *
 * The sheet printed "Settlement 0.00 mm" two lines above its own warning saying settlement had not been run because the
 * soil modulus was not entered. A zero is a number for a check that never ran; the row now carries the engine's
 * sentence instead, and this pins both states.
 */
class PileSettlementRowTest {

    @Test
    fun aSettlementThatRanPrintsItsNumberInMillimetres() {
        val ran = PileSettlementResult(
            immediateSettlement = 9.0,
            consolidationSettlement = 3.345,
            totalSettlement = 12.345,
            allowableSettlement = 25.0,
            isOk = true,
            computed = true
        )
        assertEquals("12.35 mm", settlementRowText(ran))
    }

    @Test
    fun aSettlementThatDidNotRunPrintsTheReasonAndNoNumber() {
        val notRun = PileSettlementResult(
            immediateSettlement = 0.0,
            consolidationSettlement = 0.0,
            totalSettlement = 0.0,
            allowableSettlement = 0.0,
            isOk = false,
            computed = false,
            notComputedReason = "Settlement: not run - the soil modulus Es is not entered, and the elastic settlement formula divides by it."
        )
        val text = settlementRowText(notRun)
        assertTrue("the row carries the engine's sentence: $text", text.contains("Es is not entered"))
        assertTrue("and no millimetre value: $text", !text.contains("0.00 mm"))
    }
}
