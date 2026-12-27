// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * COMB-ECP-ROUTE-1: ECPFooting.designCombinedFooting now delegates to the specialized
 * ECPCombinedFooting. Interface loads are FACTORED (ultimate), as in the SBC/ACI combined ports and in
 * LoadCombination.getFactorForCode's contract (P_service = P_factored / factor). That recovery is gone: the service
 * load under each column is entered and passed through, because dividing by the averaged factor assumes the live load
 * equals the dead one and comes out low on a dead-heavy footing.
 *
 * Hand case A (DEAD_LIVE, factor 1.5): factored P1=3600, P2=2400 kN (= 2400/1600 service x 1.5), S=3.0m,
 * cols 400x400, t=800, SBC=200 kPa, fcu=25, fy=360:
 *   netSBC = 200-25*0.8 = 180; A req = 4000*1.1/180 = 24.444 m2; centroid = 1.2m from col1
 *   L = max(sqrt(24.444*2.5), 4.30) -> 7.85m, B = 3.15m; col1X = 2.725, col2X = 5.725; d = 715
 *   q = 6000/24.7275 = 242.64 kPa; muPosLeft = 2436.5 kNm -> K 0.0605, z 662.7
 *     -> As,bot = 11744.7 mm2 (117.45 cm2) -> 31Phi22 (11784.1 mm2)
 *   zero-shear x0 = 4.71, M(x0) = +1331 kNm sagging -> NO top steel
 *   transverse: mu = 229.38 kNm/m -> min-governed 2234.4 mm2/m x 7.85m = 17539.8 mm2 -> 69Phi18
 *   one-way shear at d/2 (ECP 203-2025 Fig 6-3-26): w = 242.6448*3.15 = 764.3 kN/m, x = 2.525 - 0.3575 = 2.1675 m, Vu = 1656.6 kN (left of col1; at d it was 1383.4) vs Vc = 0.16*sqrt(25/1.5)*3150*715/1000
 *     = 1471.2 kN (ECP 203-2025 Eq 4-29, printed 4-19) -> FAILS, so the case is not safe
 *   punching col1: bo = 4460, net = 3600-242.64*1.2432 = 3298.3 kN
 *     -> 1.0343 MPa vs 1.2901 MPa (Eq 4-46-c governs, printed 4-28 area) -> safe
 *
 * Hand case B (equal 1500/1500 service, S=4.0m, t=600): centroid 2.0m, L=6.7, B=2.7,
 *   zero-shear at midspan M = -731.25 kNm -> TOP steel 4774.5 mm2 (47.75 cm2) -> 24Phi16;
 *   bottom min-governed 4345.3 mm2 -> 22Phi16. Verifies hogging top steel survives the mapping.
 */
class ECPCombinedRoutingHandCheckTest {

    private val r = ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
        fcu = 25.0, fy = 360.0, axialLoad1 = 3600.0, axialLoad2 = 2400.0,
        distanceBetweenColumns = 3000.0, soilBearingCapacity = 200.0, footingDepth = 800.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnWidth = 400.0, columnDepth = 400.0, col2Width = 400.0, col2Depth = 400.0
    , 3600.0 / 1.5, 2400.0 / 1.5)

    @Test fun handCaseAGeometryAndPressure() {
        assertEquals(7850.0, r.requiredLength, 0.1)
        assertEquals(3150.0, r.requiredWidth, 0.1)
        assertEquals(800.0, r.requiredThickness, 0.01)
        // Service pressure (ECP 203-2025 bearing is checked at service level): P = 2400+1600 = 4000 kN on 7.85 x 3.15 = 24.7275 m2
        // with the resultant at the plan centroid -> uniform q = 4000 / 24.7275 = 161.76 kPa (= ultimate 242.6448 / 1.5), below the net allowable 200 - 25*0.8 = 180.
        assertEquals(161.7632, r.soilPressure, 0.001)
    }

    @Test fun handCaseASteelAndShear() {
        assertEquals(11744.65, r.reinforcement.astRequired, 0.5)
        assertEquals(11784.11, r.reinforcement.astProvided, 0.5)
        assertEquals(22.0, r.reinforcement.barDiameter, 0.01)
        assertTrue(r.reinforcement.numberOfBars == 31)
        assertTrue(r.topReinforcement == null)  // sagging at the zero-shear point: no hogging
        assertEquals(17539.84, r.transverseReinforcement[0].astRequired, 1.0)
        assertEquals(1.034318, r.punchingShearCheck.appliedShear, 0.0005)
        assertEquals(1.290065, r.punchingShearCheck.shearCapacity, 0.0005)
        assertTrue(r.punchingShearCheck.isSafe)
        assertEquals(false, r.isSafe)  // one-way shear 1656.6 > Vc 1471.2 kN at d/2 (ECP 203-2025 Fig 6-3-26); punching above is safe
    }

    @Test fun routingMatchesDirectEngineCall() {
        // The facade hands factored loads to the engine unchanged: it must reproduce the direct call exactly.
        val direct = ECPCombinedFooting().apply { coverMm = 75.0 }.design(
            p1 = 2400.0 * 1.5, p2 = 1600.0 * 1.5,
            col1Width = 400.0, col1Depth = 400.0, col2Width = 400.0, col2Depth = 400.0,
            distanceBetweenColumns = 3000.0, soilBearingCapacity = 200.0,
            footingThickness = 800.0, fcu = 25.0, fy = 360.0, p1Service = 2400.0, p2Service = 1600.0
        )
        assertEquals(direct.footingLength * 1000, r.requiredLength, 0.01)
        assertEquals(direct.footingWidth * 1000, r.requiredWidth, 0.01)
        assertEquals(direct.longBottomAs * 100, r.reinforcement.astRequired, 0.01)
        assertEquals(direct.oneWayShearVu, 1656.625, 0.1)
        assertEquals(direct.oneWayShearVc, 1471.1635, 0.01)
        assertEquals(direct.isSafe, r.isSafe)
    }

    @Test fun deadOnlyThreadsTheSameFactor() {
        // DEAD_ONLY (factor 1.4): the same SERVICE loads (2400/1600 -> factored 3360/2240) give the same dimensions (service sizing),
        // lower ultimate pressure -> less bottom steel. Verifies the entered service loads are threaded through, not a
        // factor: the two calls carry the same service loads, so the dimensions are the same and only the pressure moves.
        val rd = ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            fcu = 25.0, fy = 360.0, axialLoad1 = 3360.0, axialLoad2 = 2240.0,
            distanceBetweenColumns = 3000.0, soilBearingCapacity = 200.0, footingDepth = 800.0,
            loadCombination = LoadCombination.DEAD_ONLY,
            columnWidth = 400.0, columnDepth = 400.0, col2Width = 400.0, col2Depth = 400.0
        // DEAD_ONLY's factor is 1.4, not the 1.5 this used to divide by: 3360/1.4 = 2400 and 2240/1.4 = 1600, the
        // service loads this case's own comment names. The two numbers agree with the hand check below to the rounding
        // step - netSBC 200 - 25 x 0.8 = 180, area 4000 x 1.1 / 180 = 24.44, length sqrt(24.44 x 2.5) = 7.82 -> 7.85,
        // width 24.44 / 7.85 = 3.11 -> 3.15 - which is why the dimensions do not move.
        , 2400.0, 1600.0)
        assertEquals(7850.0, rd.requiredLength, 0.1)
        assertEquals(3150.0, rd.requiredWidth, 0.1)
        // Same service loads and plan -> same service pressure 4000 / 24.7275 = 161.76 kPa (= ultimate 226.4685 / 1.4).
        assertEquals(161.7632, rd.soilPressure, 0.001)
        assertEquals(10899.82, rd.reinforcement.astRequired, 0.5)
        assertEquals(false, rd.isSafe)  // factor 1.4: w = 226.4685*3.15 = 713.4 kN/m, V = 713.4*2.1675 = 1546.3 > 1471.2 kN at d/2
    }

    @Test fun handCaseBHoggingTopSteel() {
        val rb = ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            fcu = 25.0, fy = 360.0, axialLoad1 = 2250.0, axialLoad2 = 2250.0,  // 1500/1500 service x 1.5
            distanceBetweenColumns = 4000.0, soilBearingCapacity = 200.0, footingDepth = 600.0,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = 400.0, columnDepth = 400.0, col2Width = 400.0, col2Depth = 400.0
        , 2250.0 / 1.5, 2250.0 / 1.5)
        assertEquals(6700.0, rb.requiredLength, 0.1)
        assertEquals(2700.0, rb.requiredWidth, 0.1)
        assertEquals(4345.31, rb.reinforcement.astRequired, 0.5)       // min-steel governed bottom
        assertEquals(4774.53, rb.topReinforcement!!.astRequired, 0.5)  // hogging at zero-shear point
        assertTrue(rb.topReinforcement!!.numberOfBars == 24)
        assertEquals(16.0, rb.topReinforcement!!.barDiameter, 0.01)
        assertEquals(1.083206, rb.punchingShearCheck.appliedShear, 0.0005)
        assertTrue(rb.punchingShearCheck.isSafe)
        assertEquals(false, rb.isSafe)  // w = 248.756*2.7 = 671.6 kN/m, inner section x = 1.8075: |671.6*1.8075 - 2250| = 1036.0 > Vc 908.3 kN at d/2
    }
}
