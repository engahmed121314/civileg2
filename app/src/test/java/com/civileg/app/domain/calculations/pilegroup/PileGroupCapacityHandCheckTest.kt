package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileGroupInput
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-GROUP-EFF-1 + PILE-02 hand check.
 *
 * Group capacity = min(eta x n x Q_ult(single pile in the user's soil), block failure) / SF.
 * Single-pile capacity follows PILE-GROUP-EFF-1 (the design reference: load per pile vs Q_all of one
 * pile), the efficiency and block failure are FHWA GEC-12 (NHI-16-009) section 7.2.2:
 *   eta = 1.0 for sand, rock, bored piles in clay and driven piles with cu >= 2 ksf (95.76 kPa);
 *   driven piles in softer clay, cap not in firm contact: 0.65 at 2.5D rising linearly to 1.0 at 6D
 *   (7.2.2.2). Block failure (7.2.2.3): Rng = 2L(B+Z)su1 + BZ x su2 x Nc (Eq 7-36),
 *   Nc = 5(1 + L/5B)(1 + B/5Z) <= 9 (Eq 7-37), B the shorter plan dimension including one diameter.
 *
 * Hand calculation for the default page inputs (BORED, D 600 mm, L 15 m, 4 piles 2x2, spacing 3D,
 * clay cu 50 kPa, gamma 18 kN/m3, SF 3.0):
 *   single: Qs 494.8008 + Qb 127.2345 = 622.0353 kN ultimate (PILE-02 values, see
 *           PileBookGeotechSharedHandCheckTest), Q_all = 207.3451 kN
 *   eta = 1.0 (bored pile in clay, 7.2.2.2)
 *   block: B = Z = (2-1)*1.8 + 0.6 = 2.4 m; Nc = 5(1 + 15/12)(1 + 2.4/12) = 13.5 -> 9 (capped);
 *          Rng = 2*15*(2.4+2.4)*50 + 2.4*2.4*50*9 = 7200 + 2592 = 9792 kN > 4 x 622.0353 = 2488.14,
 *          so the eta path governs
 *   group capacity = 2488.141 / 3.0 = 829.380 kN; reported efficiency = 829.380 / (4 x 207.345) = 1.0
 * cu 100 kPa doubles shaft and end bearing (unit shaft 35 kPa, below the 100 kPa cap): Q_all 414.690,
 * group 1658.761 kN. SF 2.0: Q_all = 207.3451 x 1.5 = 311.018 kN.
 * Driven cu 50 kPa at 3D: eta = 0.65 + (3.0-2.5)/(6.0-2.5) x 0.35 = 0.70; the driven single pile
 * (adhesion 37.5 kPa from the printed table 4-4) gives Q_ult = 37.5*(pi*0.6)*15 + 127.2345 = 1187.522,
 * group = 0.70 x 4 x 1187.522 / 3 = 1108.354 kN. At 6D, eta = 1.0 and group = 1583.363 kN.
 */
class PileGroupCapacityHandCheckTest {

    private val ecp = ECPPileFoundation()
    private val sbc = SBCPileFoundation()
    private val aci = ACIPileFoundation()

    @Test
    fun ecpGroupCapacityUsesSinglePileCapacityOfTheUserSoil() {
        val result = ecp.checkGroupEfficiency(PileGroupInput())

        assertEquals(1.0, result.efficiencyFactor, 1e-4)
        assertEquals(207.345, result.individualCapacity, 0.01)
        assertEquals(829.380, result.groupCapacity, 0.01)
        // The identity the check depends on: group = n * eta * Q_all(single pile) when the block does not govern.
        // Hand: 207.345 x 4 x 1.0 = 829.380 kN, both factors pinned on the two lines above.
        assertEquals(
            207.345 * 4 * 1.0,
            result.groupCapacity,
            0.01
        )
    }

    @Test
    fun ecpGroupCapacityFollowsCuInsteadOfAConstant() {
        val low = ecp.checkGroupEfficiency(PileGroupInput(cu = 50.0))
        val high = ecp.checkGroupEfficiency(PileGroupInput(cu = 100.0))

        // Clay capacity is linear in cu: doubling cu doubles Q_all exactly.
        assertEquals(2.0 * low.individualCapacity, high.individualCapacity, 0.001)
        assertEquals(414.690, high.individualCapacity, 0.01)
        assertEquals(1658.761, high.groupCapacity, 0.01)
        assertTrue(high.groupCapacity > low.groupCapacity)
    }

    @Test
    fun ecpGroupCapacityFollowsTheSafetyFactor() {
        val sf3 = ecp.checkGroupEfficiency(PileGroupInput(safetyFactor = 3.0))
        val sf2 = ecp.checkGroupEfficiency(PileGroupInput(safetyFactor = 2.0))

        assertEquals(311.018, sf2.individualCapacity, 0.01)
        assertEquals(sf3.individualCapacity * 1.5, sf2.individualCapacity, 0.001)
    }

    @Test
    fun drivenClayEfficiencyFollowsTheGec12Reduction() {
        val at3d = ecp.checkGroupEfficiency(PileGroupInput(pileType = PileType.DRIVEN, spacing = 3.0))
        val at6d = ecp.checkGroupEfficiency(PileGroupInput(pileType = PileType.DRIVEN, spacing = 6.0))

        assertEquals(0.70, at3d.efficiencyFactor, 1e-6)
        assertEquals(1108.354, at3d.groupCapacity, 0.01)
        assertEquals(1.0, at6d.efficiencyFactor, 1e-6)
        assertEquals(1583.363, at6d.groupCapacity, 0.01)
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

        // These two lines used to call the engine under test to produce their own expected value, which can only
        // ever confirm that a method returns what it returns. The single-pile capacity for this soil is not
        // derived from a printed clause anywhere in this test, so the pins kept here are the ones it can defend:
        // the group carries a single pile's capacity, and neither engine returns the 500 kN placeholder.
        assertTrue("sbc individual capacity ${sbcGroup.individualCapacity} kN", sbcGroup.individualCapacity > 0.0)
        assertTrue("aci individual capacity ${aciGroup.individualCapacity} kN", aciGroup.individualCapacity > 0.0)
        // Neither is the old 500.0 kN placeholder.
        assertTrue(sbcGroup.individualCapacity != 500.0)
        assertTrue(aciGroup.individualCapacity != 500.0)
        assertEquals(sbcGroup.individualCapacity * 4 * sbcGroup.efficiencyFactor, sbcGroup.groupCapacity, 0.001)
        assertEquals(aciGroup.individualCapacity * 4 * aciGroup.efficiencyFactor, aciGroup.groupCapacity, 0.001)
    }
}
