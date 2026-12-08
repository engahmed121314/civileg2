package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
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
        // 0.9*0.18*4.472136 = 0.724486
        assertEquals(0.724486, ECP2025WallShear.ductileConcreteStress(30.0, 1000.0, 2000.0, 2e6, 6e5, 1.5), 1e-5)
        assertEquals(2.459675, ECP2025WallShear.maxShearStress(30.0, 1.5), 1e-5)  // 0.55*root
    }

    @Test fun ductileConcreteIgnoredBelowFivePercent() {
        // 0.05*30*600000 = 900000 N; 800000 N below it
        assertEquals(0.0, ECP2025WallShear.ductileConcreteStress(30.0, 1000.0, 2000.0, 8e5, 6e5, 1.5), 0.0)
    }

    @Test fun ordinaryUsesCrackedWithDeltaC() {
        assertEquals(0.12 * root * 1.14, ECP2025WallShear.ordinaryConcreteStress(30.0, 2.0, 1.5), 1e-6)  // 0.611795
        assertEquals(0.12 * root * 1.5, ECP2025WallShear.ordinaryConcreteStress(30.0, 10.0, 1.5), 1e-6)  // cap 1.5
    }

    private fun input(type: WallType, n: Double, v: Double) = ShearWallInput(
        type, 3000.0, 250.0, 3000.0, 1, n, v, 1000.0, 30.0, 400.0, 400.0, 25.0)

    @Test fun engineSpecialWallVcAndCap() {
        // Lw=3000, bw=250, d=2400, N=4000 kN > 0.05*30*750000=1.125e6 N; hw/Lw=1 -> ac=0.18
        // Vc = 0.724486*250*2400/1000 = 434.69 kN
        val w = ECPShearWall()
        val shearOrNull = w.calculateShearStrength(input(WallType.SPECIAL, 4000.0, 500.0))
        assertNotNull("a ductile wall has a sourced 6-8-3-5 value", shearOrNull)
        val shear = shearOrNull!!
        assertEquals(434.69, shear.first, 0.01)
        // cap 2.459675*250*2400/1000 = 1475.8 kN
        assertEquals(1475.81, w.maxWallShearKn(input(WallType.SPECIAL, 4000.0, 500.0)), 0.01)
    }

    @Test fun engineSpecialWallSmallAxialGivesNoConcrete() {
        val shearOrNull = ECPShearWall().calculateShearStrength(input(WallType.SPECIAL, 500.0, 500.0))
        assertNotNull("a ductile wall has a sourced 6-8-3-5 value", shearOrNull)
        val shear = shearOrNull!!
        // Zero, not null: 6-8-3-5 c neglects the concrete term below 0.05 fcu Ac, and a neglected term
        // is a value the print gives, not a missing one.
        assertEquals(0.0, shear.first, 0.0)
    }

    @Test fun engineOrdinaryWallReturnsNull() {
        // The helper used to return 442.21 kN here, from the chapter 4 member rule with stirrups
        // (q = 0.12 sqrt(fcu/gc) dc, dc = 1.37333 at N = 4000 kN on Ac = 750000 mm2). ECP 203-2025 prints
        // no in-plane shear rule for an ordinary wall and that member rule's applicability to a wall is
        // unverified, so the value is not reported. The cap function is unchanged and still answers.
        assertNull(
            "an ordinary wall has no sourced ECP wall-shear value",
            ECPShearWall().calculateShearStrength(input(WallType.ORDINARY, 4000.0, 500.0))
        )
        assertTrue(ECPShearWall().maxWallShearKn(input(WallType.ORDINARY, 4000.0, 500.0)) > 0.0)
    }
}
