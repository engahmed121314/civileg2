package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import kotlin.math.sqrt

/**
 * SBC shear wall concrete shear per SBC 304 11.5.4.6, Table 11.5.4.6, simplified option, row (a):
 * Vc = 0.17*lambda*sqrt(f'c)*h*d for a wall in axial compression, lambda = 1;
 * no material partial factors on the steel side (phi = 0.75 alone, Table 21.2.1).
 *
 * The entered strength is f'c: the SBC wall screen labels the field "f'c cylinder (MPa)" and no
 * cube-to-cylinder conversion is applied. The property is still named fcu.
 *
 * Hand calculation (Lw=3000, bw=200 -> d=2400, entered f'c=25):
 *   Nu = 0:        Vc = 0.17*sqrt(25)*200*2400/1000 = 408.00 kN
 *                  (an earlier fix: 0.24*sqrt(25)*200*2400/1000 = 576.0 kN, +41% on this row)
 *   Nu = 1400 kN:  the same 408.00 kN. Row (a) is flat in Nu, and 11.5.4.5 caps Vc there when no
 *                  more detailed calculation is made. The chapter-22 member form this method used to
 *                  compute gave 1 + 1.4e6/(14*600000) = 1.166667 times that, 476.00 kN: 16.7% above
 *                  the row this file reports, and below the detailed option (d),
 *                  0.27*sqrt(25)*200*2400/1000 + 1.4e6*2400/(4*3000)/1000 = 928.0 kN, not implemented.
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
    fun concreteShearWithoutAxialFollowsTable11546RowA() {
        val shearOrNull = wall.calculateShearStrength(input(0.0, 100.0))
        assertNotNull("SBC 304 11.5.4.6 row (a) is printed for a wall, so the value must be present", shearOrNull)
        val shear = shearOrNull!!
        assertEquals(408.00, shear.first, 0.1)
    }

    @Test
    fun concreteShearWithAxialCompressionUsesTheSameRowA() {
        // Same value as Nu = 0: row (a) is 0.17*lambda*sqrt(f'c)*h*d and 11.5.4.5 caps Vc there.
        // The 476.00 kN this method returned before came from the chapter-22 member boost
        // 1 + Nu/(14*Ag), which SBC does not print for a wall.
        val shearOrNull = wall.calculateShearStrength(input(1400.0, 100.0))
        assertNotNull("SBC 304 11.5.4.6 row (a) is printed for a wall, so the value must be present", shearOrNull)
        val shear = shearOrNull!!
        assertEquals(408.00, shear.first, 0.1)
    }

    @Test
    fun steelShearUsesFyvWithoutGammaS() {
        val shearOrNull = wall.calculateShearStrength(input(0.0, 100.0))
        assertNotNull("SBC 304 11.5.4.6 row (a) is printed for a wall, so the value must be present", shearOrNull)
        val shear = shearOrNull!!
        assertEquals(480.0, shear.second, 5.0)
    }
}
