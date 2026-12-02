package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileGroupInput
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-GROUP-EFF-1 hand check.
 *
 * The group check built its single-pile capacity from hardcoded soil parameters (cu 50 kPa, phi 30 deg,
 * gamma 18 kN/m3, SF 3.0) in ECP and from the literal 500.0 kN in SBC and ACI, so the group capacity did
 * not move when the user changed the soil, the pile length or the safety factor.
 *
 * the design reference, "Deep Foundations" (the standard design reference, 2016 edition): Q_all is the safe axial force
 * of a SINGLE pile in that soil: the worked example takes load per pile = total load / number of
 * piles and compares it with Q_all(pile): "Load on pile = Total load / No. of piles". The group
 * capacity is therefore n * eta * Q_all(single pile in the user's soil), not n * eta * a constant.
 *
 * Hand calculation for the default page inputs (BORED, D 600 mm, L 15 m, 4 piles, 2x2, spacing 3D,
 * clay cu 50 kPa, gamma 18 kN/m3, embedment 1.5 m, SF 3.0):
 *   area          = pi * 0.6^2 / 4                          = 0.282743 m2
 *   [PILE-ALPHA-1: alpha 0.35 for bored piles, the design reference Deep Foundations]
 *   end bearing   = 9 * 50 * 0.282743 * min(1.5 / (5*0.6), 1)
 *                 = 9 * 50 * 0.282743 * 0.5                  = 63.6173 kN
 *   shaft         = 0.35 * 50 * (pi * 0.6) * 15              = 494.8008 kN
 *   Q_ult         = 63.6173 + 494.8008                       = 558.4181 kN
 *   Q_all         = 558.4181 / 3.0                           = 186.1392 kN
 *   eta (2x2, s=3d): theta = atan(d/s) = atan(1/3) = 18.4349 deg
 *     eta = 1 - (theta/90) * [(m-1)(n-1)*sqrt(2)*d + d(m-1) + d(n-1)] / (m*n*s)
 *         = 1 - (18.4349/90) * [(1*1*1.41421*0.6 + 0.6 + 0.6)] / (4 * 1.8)
 *         = 1 - 0.204832 * (2.04853 / 7.2) = 1 - 0.204832 * 0.284518 = 0.94172
 *   group capacity = 4 * 0.94172 * 186.1392                   = 701.166 kN
 * With cu doubled to 100 kPa both the end bearing and the shaft double (unit shaft 35 kPa, below the 100 kPa cap), so Q_all = 372.279 kN and the
 * group capacity = 1402.33 kN. With SF 2.0 instead of 3.0, Q_all = 186.1392 * 1.5 = 279.209 kN.
 */
class PileGroupCapacityHandCheckTest {

    private val ecp = ECPPileFoundation()
    private val sbc = SBCPileFoundation()
    private val aci = ACIPileFoundation()

    @Test
    fun ecpGroupCapacityUsesSinglePileCapacityOfTheUserSoil() {
        val result = ecp.checkGroupEfficiency(PileGroupInput())

        assertEquals(0.94172, result.efficiencyFactor, 1e-4)
        assertEquals(186.139, result.individualCapacity, 0.01)
        assertEquals(701.166, result.groupCapacity, 0.01)
        // The identity the check depends on: group = n * eta * Q_all(single pile)
        assertEquals(
            result.individualCapacity * 4 * result.efficiencyFactor,
            result.groupCapacity,
            0.001
        )
    }

    @Test
    fun ecpGroupCapacityFollowsCuInsteadOfAConstant() {
        val low = ecp.checkGroupEfficiency(PileGroupInput(cu = 50.0))
        val high = ecp.checkGroupEfficiency(PileGroupInput(cu = 100.0))

        // Clay capacity is linear in cu: doubling cu doubles Q_all exactly.
        assertEquals(2.0 * low.individualCapacity, high.individualCapacity, 0.001)
        assertEquals(372.279, high.individualCapacity, 0.01)
        assertEquals(1402.33, high.groupCapacity, 0.01)
        // With the old hardcoded cu = 50 both cases returned the same 701.166 kN.
        assertTrue(high.groupCapacity > low.groupCapacity)
    }

    @Test
    fun ecpGroupCapacityFollowsTheSafetyFactor() {
        val sf3 = ecp.checkGroupEfficiency(PileGroupInput(safetyFactor = 3.0))
        val sf2 = ecp.checkGroupEfficiency(PileGroupInput(safetyFactor = 2.0))

        assertEquals(279.209, sf2.individualCapacity, 0.01)
        assertEquals(sf3.individualCapacity * 1.5, sf2.individualCapacity, 0.001)
    }

    @Test
    fun sbcAndAciGroupCapacityUsesSinglePileCapacityNotAConstant() {
        val input = PileGroupInput(cu = 50.0)
        val single = PileInput(
            pileType = input.pileType,
            pileDiameter = input.pileDiameter,
            pileLength = input.pileLength,
            numberOfPiles = 1,
            spacing = input.spacing,
            axialLoad = 0.0,
            lateralLoad = 0.0,
            momentLoad = 0.0,
            soilType = input.soilType,
            cu = input.cu,
            phi = input.phi,
            gammaSoil = input.gammaSoil,
            safetyFactor = input.safetyFactor
        )

        val sbcGroup = sbc.checkGroupEfficiency(input)
        val aciGroup = aci.checkGroupEfficiency(input)

        assertEquals(sbc.calculatePileCapacity(single).allowableCapacity, sbcGroup.individualCapacity, 0.001)
        assertEquals(aci.calculatePileCapacity(single).allowableCapacity, aciGroup.individualCapacity, 0.001)
        // Neither is the old 500.0 kN placeholder.
        assertTrue(sbcGroup.individualCapacity != 500.0)
        assertTrue(aciGroup.individualCapacity != 500.0)
        assertEquals(sbcGroup.individualCapacity * 4 * sbcGroup.efficiencyFactor, sbcGroup.groupCapacity, 0.001)
        assertEquals(aciGroup.individualCapacity * 4 * aciGroup.efficiencyFactor, aciGroup.groupCapacity, 0.001)
    }
}
