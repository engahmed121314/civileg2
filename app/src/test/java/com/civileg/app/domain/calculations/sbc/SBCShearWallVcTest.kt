package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/**
 * Finding 17: SBC shear wall concrete shear per SBC 304 22.5.5.1/22.5.6.1 (printed p.174):
 * Vc = 0.17*(1 + Nu/(14*Ag))*sqrt(f'c)*bw*d, f'c = 0.8*fcu; no material partial factors on
 * the steel side (phi = 0.75 alone, Table 21.2.1 printed pp.167-168).
 *
 * Hand calculation (Lw=3000, bw=200 -> d=2400, Ag=600000 mm2, fcu=25 -> f'c=20):
 *   Nu = 0:        Vc = 0.17*sqrt(20)*200*2400/1000 = 365.26 kN
 *                  (pre-fix: 0.24*sqrt(25)*200*2400/1000 = 576.0 kN, +58% unconservative)
 *   Nu = 1400 kN:  boost = 1 + 1.4e6/(14*600000) = 1.166667 -> Vc = 426.13 kN
 *   Steel side with min horizontal ratio 0.0025: asProvided = 0.5 mm2/mm (10mm @ 157)
 *   Vs = 0.5*400*2400/1000 = 480.0 kN (pre-fix divided fyv by 1.15 -> 417.4 kN)
 */
class SBCShearWallVcTest {
    private val wall = SBCShearWall()

    private fun input(nu: Double, vu: Double) = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 3000.0,
        wallThickness = 200.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = nu,
        shearForce = vu,
        bendingMoment = 500.0,
        fcu = 25.0,
        fy = 400.0,
        fyv = 400.0,
        clearCover = 25.0
    )

    @Test
    fun concreteShearWithoutAxialFollows22551() {
        val (vc, _) = wall.calculateShearStrength(input(0.0, 100.0))
        assertEquals(365.26, vc, 0.5)
    }

    @Test
    fun concreteShearWithAxialCompressionFollows22561() {
        val (vc, _) = wall.calculateShearStrength(input(1400.0, 100.0))
        assertEquals(426.13, vc, 0.5)
    }

    @Test
    fun steelShearUsesFyvWithoutGammaS() {
        val (_, vs) = wall.calculateShearStrength(input(0.0, 100.0))
        assertEquals(480.0, vs, 5.0)
    }
}
