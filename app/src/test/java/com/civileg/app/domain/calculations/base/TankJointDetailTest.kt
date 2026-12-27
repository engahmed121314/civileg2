// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall-base joint draws the lap the engine computed, and draws none when the engine recorded none.
 *
 * The number in these assertions is the one EcpTankBondLengthTest derives by hand for the ECP rectangular hand case
 * (L = B = 5 m, H = 3.0 m, hW = 2.7 m, fcu 30, fy 420): phi 12 straight, Ld = 612.49 mm, lap 1.3 Ld = 796.23 mm.
 */
class TankJointDetailTest {

    private val recorded = TankBondLengths(
        wallVerticalDevelopmentMm = 612.49,
        wallVerticalLapMm = 796.23,
        wallHorizontalDevelopmentMm = 663.53,
        wallHorizontalLapMm = 862.59,
        baseDevelopmentMm = 796.23,
        baseLapMm = 1035.11
    )

    @Test
    fun theJointCarriesTheEngineLap() {
        assertEquals(796.23, TankJointDetail.lapMm(recorded)!!, 1e-9)
        assertEquals("LAP 796 mm (1.3 Ld, ECP 203 CLAUSE 4-2-5-4-1)", TankJointDetail.lapText(recorded))
    }

    @Test
    fun theLapRunsUpFromTheTopOfTheBase() {
        // base 325 mm thick, so the lap starts at 325 and reaches 325 + 796.23
        assertEquals(1121.23, TankJointDetail.lapTopMm(325.0, recorded)!!, 1e-9)
    }

    @Test
    fun noRecordedLengthDrawsNoLap() {
        val none = TankBondLengths()
        assertNull(TankJointDetail.lapMm(none))
        assertNull(TankJointDetail.lapText(none))
        assertNull(TankJointDetail.lapTopMm(325.0, none))
    }

    @Test
    fun aRecordedDesignWithNoWallLapStillDrawsNoLap() {
        // the base length is recorded, the wall lap is not: the joint must not borrow the base number
        val baseOnly = TankBondLengths(baseDevelopmentMm = 796.23, baseLapMm = 1035.11)
        assertTrue(baseOnly.isRecorded)
        assertNull(TankJointDetail.lapMm(baseOnly))
    }

    @Test
    fun theNoLapNoteSaysWhatIsMissing() {
        assertTrue(TankJointDetail.NO_LAP_NOTE.contains("NO LAP DRAWN"))
        assertTrue(TankJointDetail.NO_LAP_NOTE.contains("NO DEVELOPMENT LENGTH"))
    }

    @Test
    fun theJointTextComesFromTheEngineResult() {
        // the same hand case the bond-length test pins, carried through to the label the drawing prints
        val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertEquals("LAP 796 mm (1.3 Ld, ECP 203 CLAUSE 4-2-5-4-1)", TankJointDetail.lapText(r.bondLengths))
    }

    @Test
    fun theCutLengthCarriesTheLap() {
        // the wall bar runs the wall height less two covers: 2700 - 2 x 35 = 2630 mm in the hand case. One lap is
        // 796.23 mm, so the bar the schedule prices is 2630 + 796.23 = 3426.23 mm, not 2630.
        assertEquals(3426.23, TankJointDetail.cutLengthMm(2630.0, recorded), 0.5)
        assertTrue(TankJointDetail.cutBasis(recorded).startsWith("CUT INCLUDES ONE LAP 796 mm"))
    }

    @Test
    fun anUnrecordedLapLeavesTheCutStraightAndSaysSo() {
        val none = TankBondLengths()
        assertEquals(2630.0, TankJointDetail.cutLengthMm(2630.0, none), 1e-9)
        assertTrue(TankJointDetail.cutBasis(none).contains("CUT EXCLUDES ANY LAP"))
        assertTrue(TankJointDetail.cutBasis(none).contains("NO DEVELOPMENT LENGTH"))
    }

    @Test
    fun theTakeOffUsesTheEngineNumber() {
        // end to end: the engine's lap for the hand case is what the schedule adds to the straight cut
        val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        val straight = 3000.0 - 2.0 * 35.0
        assertEquals(straight + 796.23, TankJointDetail.cutLengthMm(straight, r.bondLengths), 1.0)
    }
}
