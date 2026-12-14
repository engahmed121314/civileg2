package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIDoublyReinforcedBeam
import com.civileg.app.domain.calculations.ecp.ECPDoublyReinforcedBeam
import com.civileg.app.domain.calculations.sbc.SBCDoublyReinforcedBeam
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The seam's one job: the cube strength goes in, and each engine gets it on the basis it works in.
 *
 * The family takes concrete strength three ways - ECP in fcu, ACI in f'c, the SBC wrapper in fcu converting to
 * f'c inside - and a caller that mixes them moves the compression steel from 237 mm2 to 0 on the same section
 * without saying anything. So the seam is checked as a conversion, against each engine's own entry point, not
 * against a number the seam produced.
 */
class DoublyReinforcedDesignSeamTest {

    private val mu = 184.0
    private val b = 300.0
    private val h = 400.0
    private val fy = 420.0
    private val cover = 40.0

    @Test
    fun theFactoryReturnsTheSeamForEveryCode() {
        for (code in DesignCode.entries) {
            val engine: DoublyReinforcedDesign = CalculationFactory.getDoublyReinforcedBeamDesign(code)
            val expected = when (code) {
                DesignCode.ECP -> ECPDoublyReinforcedBeam()
                DesignCode.ACI -> ACIDoublyReinforcedBeam()
                DesignCode.SBC -> SBCDoublyReinforcedBeam()
            }
            assertEquals("$code must route to its own engine", expected::class, engine::class)
        }
    }

    @Test
    fun ecpTakesTheCubeStrengthUnchanged() {
        // ECP works in fcu and divides by gamma_c itself, so the seam must not touch the strength.
        val throughSeam = ECPDoublyReinforcedBeam().designFromFcu(mu, b, h, 30.0, fy, cover, 18, 18)
        val direct = ECPDoublyReinforcedBeam().design(mu, b, h, fcu = 30.0, fy = fy, cover = cover, tensionBarDia = 18, compBarDia = 18)
        assertEquals(direct, throughSeam)
    }

    @Test
    fun aciConvertsTheCubeToTheCylinderStrengthTheAppUsesEverywhere() {
        // f'c = 0.8 fcu: 30 MPa cube is 24 MPa cylinder. The seam's number must be the engine's number at f'c 24,
        // and it must not be the engine's number at f'c 30 - which is what a caller passing a cube strength into
        // the cylinder parameter would get.
        val throughSeam = ACIDoublyReinforcedBeam().designFromFcu(mu, b, h, 30.0, fy, cover, 18, 18)
        val at24 = ACIDoublyReinforcedBeam().design(mu, b, h, fcPrime = 24.0, fy = fy, cover = cover, tensionBarDia = 18, compBarDia = 18)
        val at30 = ACIDoublyReinforcedBeam().design(mu, b, h, fcPrime = 30.0, fy = fy, cover = cover, tensionBarDia = 18, compBarDia = 18)
        assertEquals(at24, throughSeam)
        assertTrue(
            "the mixed-convention case must be a different design, or this test proves nothing",
            at24.asCompression != at30.asCompression || at24.asRequired != at30.asRequired
        )
    }

    @Test
    fun sbcTakesTheCubeStrengthItAlreadyConvertsInside() {
        val throughSeam = SBCDoublyReinforcedBeam().designFromFcu(mu, b, h, 30.0, fy, cover, 18, 18)
        val direct = SBCDoublyReinforcedBeam().design(mu, b, h, fcu = 30.0, fy = fy, cover = cover, tensionBarDia = 18, compBarDia = 18)
        assertEquals(direct, throughSeam)
    }
}
