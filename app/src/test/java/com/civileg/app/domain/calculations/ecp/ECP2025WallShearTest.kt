package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand values, ECP 203-2025 Eq 6-65 and Eq 4-30/4-31.
 * fcu=30, gc=1.5: sqrt(fcu/gc)=4.472136. Axial-threshold and ordinary-wall mapping are UNVERIFIED rules,
 * tested only as the implemented behaviour.
 */
class ECP2025WallShearTest {
    private val root = 4.472136

    @Test fun alphaCInterpolates() {
        assertEquals(0.18, ECP2025WallShear.alphaC(1500.0, 1000.0), 1e-12)
        assertEquals(0.133, ECP2025WallShear.alphaC(2000.0, 1000.0), 1e-12)
        assertEquals(0.1565, ECP2025WallShear.alphaC(1750.0, 1000.0), 1e-12)
        assertEquals(0.18, ECP2025WallShear.alphaC(500.0, 1000.0), 1e-12)
    }

    @Test fun ductileConcreteTermAndCap() {
        // Above the threshold the concrete term stands: 0.9*0.18*4.472136 = 0.724486.
        // 0.05*30*600000 = 900000 N; 900001 N is above it.
        assertEquals(0.724486, ECP2025WallShear.ductileConcreteStress(30.0, 1000.0, 2000.0, 900001.0, 6e5, 1.5), 1e-5)
        assertEquals(2.459675, ECP2025WallShear.maxShearStress(30.0, 1.5), 1e-5)  // 0.55*root
    }

    @Test fun ductileConcreteNeglectedBelowFivePercent() {
        // 6-8-3-5 item (ج) neglects the concrete term when the maximum axial compression is LESS than
        // 0.05 fcu Ac, so the term is zero below the threshold and stands from it upward. The pair pins the
        // direction: 899999 N is below 900000 N and gets nothing, 900001 N is above it and gets the term.
        assertEquals(0.0, ECP2025WallShear.ductileConcreteStress(30.0, 1000.0, 2000.0, 899999.0, 6e5, 1.5), 0.0)
        assertEquals(0.0, ECP2025WallShear.ductileConcreteStress(30.0, 1000.0, 2000.0, 1e5, 6e5, 1.5), 0.0)
        assertTrue(ECP2025WallShear.ductileConcreteStress(30.0, 1000.0, 2000.0, 900001.0, 6e5, 1.5) > 0.0)
    }

    @Test fun ordinaryUsesCrackedWithDeltaC() {
        assertEquals(0.12 * root * 1.14, ECP2025WallShear.ordinaryConcreteStress(30.0, 2.0, 1.5), 1e-6)  // 0.611795
        assertEquals(0.12 * root * 1.5, ECP2025WallShear.ordinaryConcreteStress(30.0, 10.0, 1.5), 1e-6)  // cap 1.5
    }

    private fun input(type: WallType, n: Double, v: Double) = ShearWallInput(
        type, 3000.0, 250.0, 3000.0, 1, n, v, 1000.0, 30.0, 400.0, 400.0, 25.0)

    @Test fun engineSpecialWallCreditsConcreteAboveThreshold() {
        // Lw=3000, bw=250, Ac=750000 mm2; 0.05*30*750000 = 1.125e6 N = 1125 kN. N=4000 kN is above it, so the
        // concrete term stands (6-8-3-5 item (ج) neglects it only below the threshold): hw/Lw = 1 -> ac = 0.18,
        // Vc = 0.724486 x 250 x 2400 / 1000 = 434.69 kN.
        val w = ECPShearWall()
        val (vc, _) = w.calculateShearStrength(input(WallType.SPECIAL, 4000.0, 500.0))
        assertEquals(434.69, vc, 0.01)
        // The cap is a stress, 0.55 sqrt(fcu/gc) = 0.55 x sqrt(30/1.5) = 2.459675 N/mm2 (Eq 6-65), and the
        // concrete term does not move it. Asserted as the stress the page compares qu against: expressing it in kN
        // needs a wall depth, and the print gives no d for a wall.
        assertEquals(2.459675, ECP2025WallShear.maxShearStress(30.0, 1.5), 1e-6)
    }

    @Test fun engineSpecialWallNeglectsConcreteBelowThreshold() {
        // N=500 kN is below the 1125 kN threshold, so the concrete term is neglected and Vc = 0 whatever ac is.
        val (vc, _) = ECPShearWall().calculateShearStrength(input(WallType.SPECIAL, 500.0, 500.0))
        assertEquals(0.0, vc, 0.0)
    }

    @Test fun engineOrdinaryWallVc() {
        // N=4000 kN, Ac=750000 mm2 -> 5.3333 N/mm2, dc=1.37333; q=0.12*4.472136*1.373333=0.737015; *250*2400/1000=442.21 kN
        val (vc, _) = ECPShearWall().calculateShearStrength(input(WallType.ORDINARY, 4000.0, 500.0))
        assertEquals(442.21, vc, 0.01)
        // The cap on this section (2.459675 x 250 x 2400 / 1000 = 1475.8 kN) is far above Vc = 442.21 kN, so the
        // concrete term is never the governing limit here. The arithmetic is the test's own: a kN cap needs a depth
        // the print does not give, and the engine no longer carries one.
        assertTrue(2.459675 * 250.0 * 2400.0 / 1000.0 > vc)
    }
}
