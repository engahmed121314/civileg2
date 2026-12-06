package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A tank row that did not run reaches the card with its own reason, and the reason is a sentence about the design, not a label.
 * Input: rectangular elevated tank, 50 m3, 3.0 m, fcu 30, fy 420, floor support NOT confirmed (the default), so exactly the
 * "Floor Support Confirmation" row is outside its condition; every other scope row is inside it (h = 3.0 <= 3.0, fy 420 tabulated, elevated).
 */
class ECPTankUnrunRowReasonTest {
    private val eng = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun unconfirmedFloorRowCarriesItsReasonWithoutTheLabel() {
        val res = eng.designTank(TankType.RECTANGULAR_ELEVATED, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0)
        val row = res.safetyChecks.first { it.name == "Floor Support Confirmation" }
        assertTrue("row: Floor Support Confirmation did not run", row.notAssessed)
        assertTrue("row: Floor Support Confirmation names its condition", row.reason.contains("all four wall lines"))
        assertFalse("row: reason is a fact, not the banned label", row.reason.contains("not assessed", ignoreCase = true))
    }

    @Test
    fun rowThatRanCarriesNoReason() {
        val res = eng.designTank(TankType.RECTANGULAR_ELEVATED, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0, floorSupportConfirmed = true)
        val row = res.safetyChecks.first { it.name == "Floor Support Confirmation" }
        assertFalse("row: Floor Support Confirmation ran once confirmed", row.notAssessed)
        assertTrue("row: a row that ran has no reason", row.reason.isEmpty())
    }

    /**
     * fy 360 is not a tabulated grade (Tables 4-14/4-15: 240, 350, 420), so the crack row's verdict is withheld. The row keeps its computed
     * numbers (showValue) and its reason says why no verdict is drawn.
     */
    @Test
    fun crackRowKeepsItsNumbersAndWithholdsTheVerdictForAnUntabulatedGrade() {
        val res = eng.designTank(TankType.RECTANGULAR_ELEVATED, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 360.0, floorSupportConfirmed = true)
        val row = res.safetyChecks.first { it.name == "Service Steel Stress (Crack)" }
        assertTrue("row: Service Steel Stress (Crack), fy 360 is not tabulated", row.notAssessed)
        assertTrue("row: Service Steel Stress (Crack) keeps its computed numbers", row.showValue && row.value > 0.0 && row.limit > 0.0)
        assertTrue("row: Service Steel Stress (Crack) says the grade is not tabulated", row.reason.contains("fy 240, 350 and 420 only"))
    }
}
