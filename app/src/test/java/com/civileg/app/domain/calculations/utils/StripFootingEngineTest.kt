// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand-checked strip footing cases (ACI, f'c = 30 MPa as entered, cover 50 mm, bar allowance D20).
 *
 * WALL: L = 5000, B = 1500, h = 500, soil 150 kPa, wall 300 mm, 150 kN/m service, 210 kN/m factored.
 *   service pressure 150/1.5 = 100 kPa (both ends), net allowable 150 - 25 x 0.5 = 137.5, width needed 150/137.5 = 1.0909 m.
 *   factored pressure 140 kPa = wall line load / B, so the strip is in equilibrium with no bending along its length.
 *   Transverse: cantilever (1500 - 300)/2 = 600; M = 140 x 0.6^2 / 2 = 25.2 kN.m/m; d = 500 - 50 - 10 = 440;
 *   V at d from the face = 140 x (0.6 - 0.44) = 22.4 kN/m; phiVc = 0.75 x 0.17 x sqrt(30) x 440 = 307.27 kN/m (22.5.5.1).
 *   ECP 203-2025 (shear section d/2 = 220 from the face, 6-7-3-2): V = 140 x (0.6 - 0.22) = 53.2 kN/m; qcu = 0.16 sqrt(30/1.5) = 0.7155 MPa, Vc = 0.7155 x 440 = 314.84 kN/m (Eq 4-29).
 *
 * COLUMNS: L = 6000, B = 1000, h = 700, soil 250, two 400 x 400 columns at x = 1000 and 5000, Ps = 600, Pu = 840 each.
 *   service 1200/(1 x 6) = 200 kPa, net allowable 250 - 17.5 = 232.5, width needed 1200/(6 x 232.5) = 0.8602 m.
 *   factored 1680/6 = 280 kN/m on the 1 m band: M at the column face (0.8 m): 280 x 0.64/2 = 89.6 kN.m (right face 33.6);
 *   at mid-span 280 x 9/2 - 840 x 2 = -420 kN.m (tension at the top). d = 700 - 50 - 10 = 640; V at d from the face:
 *   |280 x 1.84 - 840| = 324.8 kN vs 0.75 x 0.17 x sqrt(30) x 1000 x 640 = 446.94 kN.
 *   ECP (section d/2 = 320 from the face, 0.2 + 0.32 = 0.52 m from the column axis): |280 x 1.52 - 840| = 414.4 kN vs 0.7155 x 1000 x 640 = 457.95 kN.
 *   Punching, d = 630: the 1030 mm section is cut at both long edges (B = 1000): bo = 2 x 1000, area 1.03 m2,
 *   net 840 - 280 x 1.03 = 551.6 kN, 551.6e3/(2000 x 630) = 0.4378 MPa vs 0.75 x 0.33 x sqrt(30) = 1.3556 (alpha_s = 20 at 2 cut sides).
 *   Transverse: cantilever 300, M = 280 x 0.3^2/2 = 12.6 kN.m/m, d = 700 - 50 - 30 = 620 > 300, so no shear demand.
 */
class StripFootingEngineTest {
    private val wallInput = StripFootingEngine.Input(
        5000.0, 1500.0, 500.0, emptyList(), StripFootingEngine.Wall(300.0, 210.0, 150.0),
        150.0, 30.0, 400.0, DesignCode.ACI, 50.0
    )
    private fun col(x: Double, pu: Double = 840.0, ps: Double = 600.0) = StripFootingEngine.Column(x, 400.0, 400.0, pu, ps)
    private val colInput = StripFootingEngine.Input(
        6000.0, 1000.0, 700.0, listOf(col(1000.0), col(5000.0)), null,
        250.0, 30.0, 400.0, DesignCode.ACI, 50.0
    )

    @Test fun wallPressureAndWidth() {
        val r = StripFootingEngine.design(wallInput)
        assertEquals(100.0, r.serviceEndPressuresKpa[0], 1e-9)
        assertEquals(100.0, r.serviceEndPressuresKpa[1], 1e-9)
        assertEquals(140.0, r.factoredEndPressuresKpa[0], 1e-9)
        assertEquals(137.5, r.allowableNetKpa, 1e-9)
        assertEquals(1090.909, r.requiredWidthMm, 0.001)
        assertTrue(r.bearingOk && r.contactOk)
    }

    @Test fun wallHasNoLongitudinalBendingAndAHandCheckedCantilever() {
        val r = StripFootingEngine.design(wallInput)
        assertEquals(0.0, r.longitudinal.mBottomKnM, 1e-6)
        assertEquals(0.0, r.longitudinal.mTopKnM, 1e-6)
        assertEquals(1.0, r.longitudinal.pressureScale, 1e-9)
        assertEquals(600.0, r.transverse.cantileverMm, 1e-9)
        assertEquals(25.2, r.transverse.mKnMPerM, 1e-9)
        assertEquals(440.0, r.transverse.effectiveDepthMm, 1e-9)
        assertEquals(22.4, r.transverse.vKnPerM, 1e-9)
        assertEquals(307.27, r.transverse.oneWayCapacityKnPerM, 0.01)
        assertTrue(r.transverse.oneWayOk)
        assertTrue(r.punching.isEmpty())
        assertTrue(r.transverse.bars.astProvided > 0.0)
    }

    @Test fun columnLineMomentsShearAndPressure() {
        val r = StripFootingEngine.design(colInput)
        assertEquals(200.0, r.serviceEndPressuresKpa[0], 1e-9)
        assertEquals(232.5, r.allowableNetKpa, 1e-9)
        assertEquals(860.215, r.requiredWidthMm, 0.001)
        assertEquals(1.0, r.longitudinal.pressureScale, 1e-9)
        assertEquals(89.6, r.longitudinal.mBottomKnM, 1e-6)
        assertEquals(420.0, r.longitudinal.mTopKnM, 1e-6)
        assertEquals(324.8, r.longitudinal.vMaxKn, 1e-6)
        assertEquals(446.94, r.longitudinal.oneWayCapacityKn, 0.01)
        assertTrue(r.longitudinal.oneWayOk)
        assertEquals(12.6, r.transverse.mKnMPerM, 1e-9)
        assertEquals(0.0, r.transverse.vKnPerM, 1e-9)
    }

    @Test fun ecpTakesOneWayShearAtHalfTheEffectiveDepthFromTheFace() {
        val w = StripFootingEngine.design(wallInput.copy(code = DesignCode.ECP))
        assertEquals(53.2, w.transverse.vKnPerM, 1e-9)
        assertEquals(314.84, w.transverse.oneWayCapacityKnPerM, 0.01)
        val c = StripFootingEngine.design(colInput.copy(code = DesignCode.ECP))
        assertEquals(414.4, c.longitudinal.vMaxKn, 1e-6)
        assertEquals(457.95, c.longitudinal.oneWayCapacityKn, 0.01)
        assertTrue(c.notes.any { it.contains("6-7-3-2") })
        // ACI keeps the section at d: the ECP demand is larger for the same loads
        assertTrue(c.longitudinal.vMaxKn > StripFootingEngine.design(colInput).longitudinal.vMaxKn)
    }

    @Test fun fcPrimeIsUsedAsEntered() {
        // f'c = 30 (not 24): the ACI capacity moves with sqrt(30), not sqrt(24)
        val a = StripFootingEngine.design(colInput)
        assertEquals(0.75 * 0.17 * Math.sqrt(30.0) * 640.0, a.longitudinal.oneWayCapacityKn, 1e-6)
    }

    // ECP 203-2025 6-7-3-2, column case (L 6000, B 1000, h 700, fcu 30, two columns 4000 apart):
    //   Ec = 4400 sqrt(30) = 24100 MPa; I = 1000 x 700^3 / 12 = 2.8583e10 mm4; I_B = I / L = 4.7639e6 mm3.
    //   Esoil 20 MPa: Kr = 24100 x 4.7639e6 / (20 x 1000^3) = 5.74 >= 0.5.
    //   K = 20000 kN/m3: beta = (2e7 x 1 / (4 x 2.41e10 x 2.8583e-2))^(1/4) = 0.2919 1/m, 1.75/beta = 5995 mm > 4000: rigid.
    //   K = 200000 kN/m3: beta = 0.5191, 1.75/beta = 3372 mm < 4000: condition b fails.  Esoil 2000 MPa: Kr = 0.0574 < 0.5: condition a fails.
    //   The clause makes the strip rigid when EITHER condition is met, so not-rigid needs BOTH to fail.
    private val ecpCol get() = colInput.copy(code = DesignCode.ECP)

    @Test fun ecpRigidWhenKrAndSpacingBothPass() {
        val r = StripFootingEngine.design(ecpCol.copy(esoilMpa = 20.0, subgradeKnM3 = 20000.0))
        assertEquals(StripFootingEngine.RigidStatus.RIGID, r.rigidity.status)
        assertEquals(5.74, r.rigidity.kr!!, 0.01)
        assertEquals(0.2919, r.rigidity.beta!!, 0.0005)
        assertEquals(4000.0, r.rigidity.meanSpacingMm!!, 1e-9)
        assertEquals(5995.5, r.rigidity.spacingLimitMm!!, 1.0)
        assertEquals(r.checksOk, r.isSafe)   // rigidity no longer blocks SAFE
        // The note records the I_B basis: the literal reading of the clause text (no worked example defines it).
        assertTrue(r.notes.any { it.contains("I_B = B h^3 / 12 per unit length") })
    }

    @Test fun ecpEitherConditionAloneMakesTheStripRigid() {
        // condition a passes (Kr 5.74), condition b fails (3372 < 4000): rigid
        val soft = StripFootingEngine.design(ecpCol.copy(esoilMpa = 20.0, subgradeKnM3 = 200000.0))
        assertEquals(3371.5, soft.rigidity.spacingLimitMm!!, 1.0)
        assertEquals(false, soft.rigidity.spacingOk)
        assertEquals(StripFootingEngine.RigidStatus.RIGID, soft.rigidity.status)
        // condition b passes (4000 < 5995), condition a fails (Kr 0.0574): rigid
        val weak = StripFootingEngine.design(ecpCol.copy(esoilMpa = 2000.0, subgradeKnM3 = 20000.0))
        assertEquals(0.0574, weak.rigidity.kr!!, 0.0005)
        assertEquals(false, weak.rigidity.krOk)
        assertEquals(StripFootingEngine.RigidStatus.RIGID, weak.rigidity.status)
    }

    @Test fun ecpNotRigidNeedsBothConditionsToFailAndStaysIncompleteNotFailed() {
        // Esoil 2000 (Kr 0.0574 fails) + K 200000 (limit 3372 < 4000 fails): neither condition is met
        val r = StripFootingEngine.design(ecpCol.copy(esoilMpa = 2000.0, subgradeKnM3 = 200000.0))
        assertEquals(StripFootingEngine.RigidStatus.NOT_RIGID, r.rigidity.status)
        assertFalse(r.isSafe); assertTrue(r.checksOk); assertTrue(r.verdictIncomplete)
        assertTrue(r.notes.any { it.contains("NEITHER 6-7-3-2 condition is met") })
    }

    @Test fun ecpBlankSoilValuesPromptForInputAndAreNeverSafe() {
        val none = StripFootingEngine.design(ecpCol)
        assertEquals(StripFootingEngine.RigidStatus.NOT_ASSESSED, none.rigidity.status)
        assertFalse(none.isSafe); assertTrue(none.verdictIncomplete)
        assertTrue(none.rigidity.needsK)
        // condition a alone can settle it: Esoil 20 gives Kr 5.74 >= 0.5, rigid even with K blank
        val noK = StripFootingEngine.design(ecpCol.copy(esoilMpa = 20.0))
        assertEquals(StripFootingEngine.RigidStatus.RIGID, noK.rigidity.status)
        // condition a fails (Kr 0.0574) and K is blank: the check stays open with a prompt for K
        val noKWeak = StripFootingEngine.design(ecpCol.copy(esoilMpa = 2000.0))
        assertEquals(StripFootingEngine.RigidStatus.NOT_ASSESSED, noKWeak.rigidity.status)
        assertFalse(noKWeak.isSafe); assertTrue(noKWeak.verdictIncomplete)
        assertTrue(noKWeak.rigidity.needsK)
    }

    @Test fun aWallOnlyStripNeedsEsoilButNoSpacing() {
        // wall strip L 5000, B 1500, h 500, fcu 30: I = 1500 x 500^3/12 = 1.5625e10, I_B = 3.125e6, Esoil 20: Kr = 24100 x 3.125e6 / (20 x 1500^3) = 1.116
        val r = StripFootingEngine.design(wallInput.copy(code = DesignCode.ECP, esoilMpa = 20.0))
        assertEquals(1.116, r.rigidity.kr!!, 0.001)
        assertEquals(StripFootingEngine.RigidStatus.RIGID, r.rigidity.status)
    }

    @Test fun aKnownNumericFailureOutranksIncomplete() {
        // bearing fails (250 > 232.5 kPa) and the rigidity inputs are blank: NOT SAFE, not INCOMPLETE
        val r = StripFootingEngine.design(ecpCol.copy(columns = listOf(col(1000.0, 840.0, 600.0), col(5000.0, 420.0, 300.0))))
        assertFalse(r.checksOk); assertFalse(r.isSafe); assertFalse(r.verdictIncomplete)
    }

    @Test fun otherCodesAreNotGatedByTheEcpCheckAndCarryNoRigidityNote() {
        val r = StripFootingEngine.design(colInput)
        assertEquals(StripFootingEngine.RigidStatus.NOT_REQUIRED, r.rigidity.status)
        assertEquals(r.checksOk, r.isSafe)
        // No rigidity criterion exists in the ACI/SBC text: nothing about 6-7-3-2 is written for them.
        assertTrue(r.notes.none { it.contains("6-7-3-2") })
    }

    @Test fun narrowStripCutsThePunchingSectionAtBothLongEdges() {
        val r = StripFootingEngine.design(colInput)
        val p = r.punching[0]
        assertEquals(2, p.sidesCritical)
        assertEquals(2000.0, p.perimeterMm, 1e-9)
        assertEquals(551.6, p.netForceKn, 1e-6)
        assertEquals(0.43778, p.appliedMpa, 0.0005)
        assertEquals(1.3556, p.capacityMpa, 0.001)
        assertTrue(p.ok)
        assertTrue(r.notes.any { it.contains("cut at two or more strip edges") })
    }

    @Test fun unequalColumnLoadsGiveALinearPressureAndFailBearing() {
        // Ps 600 and 300: resultant at x = 2333.3, e = -0.6667 m, I = 18 m4: q = 150 - 33.33 (x - 3) -> 250 and 50 kPa
        val r = StripFootingEngine.design(colInput.copy(columns = listOf(col(1000.0, 840.0, 600.0), col(5000.0, 420.0, 300.0))))
        assertEquals(250.0, r.serviceEndPressuresKpa[0], 1e-6)
        assertEquals(50.0, r.serviceEndPressuresKpa[1], 1e-6)
        assertFalse(r.bearingOk)   // 250 > 232.5
        assertTrue(r.contactOk)
        assertFalse(r.isSafe)
    }

    @Test fun contactLostWhenTheResultantLeavesTheMiddleThird() {
        val r = StripFootingEngine.design(colInput.copy(columns = listOf(col(1000.0, 840.0, 900.0), col(5000.0, 84.0, 60.0))))
        assertFalse(r.contactOk)
        assertTrue(r.notes.any { it.startsWith("Contact lost") })
    }

    @Test fun changingAnInputChangesTheResult() {
        val base = StripFootingEngine.design(wallInput)
        val heavier = StripFootingEngine.design(wallInput.copy(wall = StripFootingEngine.Wall(300.0, 420.0, 300.0)))
        assertEquals(2.0 * base.transverse.mKnMPerM, heavier.transverse.mKnMPerM, 1e-9)
        assertEquals(200.0, heavier.serviceEndPressuresKpa[0], 1e-9)
        val wider = StripFootingEngine.design(wallInput.copy(widthMm = 2000.0))
        assertEquals(850.0, wider.transverse.cantileverMm, 1e-9)
        val thicker = StripFootingEngine.design(wallInput.copy(thicknessMm = 600.0))
        assertEquals(540.0, thicker.transverse.effectiveDepthMm, 1e-9)
    }

    @Test fun everyCodeRunsAndKeepsItsSourcedNote() {
        val ecp = StripFootingEngine.design(colInput.copy(code = DesignCode.ECP))
        assertTrue(ecp.notes.any { it.startsWith("Rigidity (ECP 203 6-7-3-2)") })
        assertEquals(89.6, ecp.longitudinal.mBottomKnM, 1e-6)
        val sbc = StripFootingEngine.design(colInput.copy(code = DesignCode.SBC))
        assertTrue(sbc.notes.any { it.startsWith("SBC 304: a one-way shallow foundation (13.3.2.1)") })
        assertEquals(420.0, sbc.longitudinal.mTopKnM, 1e-6)
    }

    // ECP 203-2025 6-7-1-5: strip thickness not under 300 mm and not under the smaller column dimension.
    // Columns 400 x 400: the floor is max(engine minimum, 300, 400) >= 400 mm, so h = 350 must fail.
    @Test fun ecpMinimumThicknessIs300AndTheSmallerColumnDimension() {
        val thin = StripFootingEngine.design(ecpCol.copy(thicknessMm = 350.0))
        assertTrue(thin.minThicknessMm >= 400.0)
        assertFalse(thin.thicknessOk)
        assertFalse(thin.checksOk)   // a known failure, whatever the rigidity state
        val wall = StripFootingEngine.design(wallInput.copy(code = DesignCode.ECP, esoilMpa = 20.0))
        assertTrue(wall.minThicknessMm >= 300.0)
        assertTrue(wall.thicknessOk)   // h = 500
    }

    @Test fun badInputIsRejectedNotDefaulted() {
        listOf(
            colInput.copy(columns = emptyList(), wall = null),
            colInput.copy(widthMm = 0.0),
            colInput.copy(columns = listOf(col(100.0))),
            colInput.copy(soilAllowableKpa = 10.0)
        ).forEach {
            try { StripFootingEngine.design(it); org.junit.Assert.fail("should have been rejected") } catch (_: IllegalArgumentException) {}
        }
    }
}
