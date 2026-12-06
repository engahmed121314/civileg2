package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 clause 2-5-2-1 lists the bar grades: plain 240; ribbed 350, 400, 420, 500, 600 and 700. A tank asked
 * for a grade outside that list is refused at the door, not designed with a warning beside it - the same guard ECPBeam
 * carries, so the tank and the beam cannot disagree about which grades exist.
 */
class ECPTankGradeRefusalTest {

    private fun design(fy: Double) =
        ECPTank().calculateTank(6000.0, 6000.0, 3000.0, 2700.0, 30.0, fy, TankType.RECTANGULAR_GROUND, false)

    private fun refused(fy: Double): Boolean = try {
        design(fy); false
    } catch (e: IllegalArgumentException) {
        true
    }

    @Test fun aGradeBetweenTheListedOnesIsRefused() {
        assertTrue("fy 280 is not a listed grade and must be refused", refused(280.0))
        assertTrue("fy 300 is not a listed grade and must be refused", refused(300.0))
    }

    @Test fun aGradeAboveTheListedRangeIsRefused() {
        assertTrue("fy 800 is above the listed grades and must be refused", refused(800.0))
        assertTrue("fy 200 is below the listed grades and must be refused", refused(200.0))
    }

    @Test fun theListedGradesStillDesign() {
        listOf(240.0, 350.0, 420.0, 500.0, 700.0).forEach { fy ->
            assertTrue("fy $fy is a listed grade and must design", design(fy).wallReinforcement.numberOfBars > 0)
        }
    }
}
