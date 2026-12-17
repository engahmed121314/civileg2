package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The flags are comparisons of numbers the design produced, and a number that does not exist produces no flag. */
class PlanElementReportTest {

    @Test
    fun aCheckCloseToItsLimitIsMarked() {
        assertEquals(listOf(PlanElementReport.Risk.LOW_SAFETY), PlanElementReport.risks(0.95, 100.0, 0.10))
        assertEquals(listOf(PlanElementReport.Risk.LOW_SAFETY), PlanElementReport.risks(0.90, 100.0, 0.10))
        assertTrue(PlanElementReport.risks(0.60, 100.0, 0.10).isEmpty())
    }

    @Test
    fun heavySteelAndHeavyLoadAreMarkedSeparately() {
        assertEquals(listOf(PlanElementReport.Risk.HIGH_STEEL), PlanElementReport.risks(0.50, 160.0, 0.10))
        assertEquals(listOf(PlanElementReport.Risk.HIGH_LOAD), PlanElementReport.risks(0.50, 100.0, 0.31))
        assertEquals(
            listOf(PlanElementReport.Risk.LOW_SAFETY, PlanElementReport.Risk.HIGH_STEEL, PlanElementReport.Risk.HIGH_LOAD),
            PlanElementReport.risks(0.92, 151.0, 0.35)
        )
    }

    @Test
    fun aNumberThatWasNeverFormedProducesNoFlag() {
        assertTrue(PlanElementReport.risks(null, null, null).isEmpty())
        assertNull(PlanElementReport.steelPerM3(500.0, 0.0))
        assertNull(PlanElementReport.loadShareOfFcu(1000.0, 0.0, 0.0, 30.0))
        assertNull(PlanElementReport.loadShareOfFcu(1000.0, 300.0, 600.0, 0.0))
    }

    @Test
    fun theSharesAreComputedTheWayThePagePrintsThem() {
        // 500 kg in 4 m3 is 125 kg/m3; 954 kN on 300 x 600 at fcu 30 is 954000 / (180000 x 30).
        assertEquals(125.0, PlanElementReport.steelPerM3(500.0, 4.0)!!, 1e-9)
        assertEquals(0.17666, PlanElementReport.loadShareOfFcu(954.0, 300.0, 600.0, 30.0)!!, 1e-4)
    }
}
