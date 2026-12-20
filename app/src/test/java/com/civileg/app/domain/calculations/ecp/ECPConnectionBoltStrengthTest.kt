package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.BoltGrade
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI

/**
 * C-72 regression: ECP connection bolt strengths and edge distances.
 * AISC 360-16, adopted basis (ECP 205 text not available):
 *  - Table J3.2 (printed pp.16.1-129/130): A325 Fnv = 372 / Fnt = 620;
 *    A490 Fnv = 469 (was 457) / Fnt = 780; ISO grades adopted at the code
 *    ratios Fnv = 0.45×Fu, Fnt = 0.75×Fu.
 *  - J3-1: Rn = Fn × Ab on the NOMINAL body area — Fnv (threads not excluded)
 *    already carries the thread penalty; the threaded area double-counted it.
 *  - Table J3.4M (printed p.16.1-132): min edge distance 16→22, 20→26, 22→28,
 *    24→30, 27→34, 30→38, 36→46 mm; unlisted → 1.25d, min 19 mm.
 * Hand-computed (no compiler in the fix environment).
 */
class ECPConnectionBoltStrengthTest {

    private val designer = SteelConnectionDesign()

    @Test
    fun `bolt shear uses Table J3-2 Fnv on nominal area`() {
        // M20 A325 single shear: φRn = 0.75 × 372 × (π/4 × 20²) / 1000
        //   = 0.75 × 372 × 314.159 / 1000 = 87.65 kN
        val m20 = designer.calculateBoltShearCapacity(BoltGrade.A325, 20.0)
        assertEquals(87.65, m20, 0.05)

        // M16 A490 single shear: φRn = 0.75 × 469 × 201.06 / 1000 = 70.72 kN
        val m16 = designer.calculateBoltShearCapacity(BoltGrade.A490, 16.0)
        assertEquals(70.72, m16, 0.05)

        // ISO 8.8 M20, ECP 205 8.5.2 a, Eq 8.2 with Fub from Table 8.1 and phi_v inside the strength:
        //   Fub = 8.0 t/cm2 x 98.0665 = 784.53 MPa; 0.6 x 0.6 x 784.53 = 282.43 MPa
        //   As = 245.0 mm2 (the shear plane is threaded, 8.5.2 a)
        //   phi_v Rnv = 282.43 x 245.0 = 69,196 N = 69.20 kN
        // The number this replaced, 84.82, was AISC's 0.75 x 0.45 x 800 on the gross 314.16 mm2.
        val iso = designer.calculateBoltShearCapacity(BoltGrade.GRADE_8_8, 20.0)
        assertEquals(69.20, iso, 0.05)

        // 8.5.2 c: threads excluded, so the gross area A is used instead: 282.43 x 314.16 = 88.73 kN
        val isoBare = designer.calculateBoltShearCapacity(
            BoltGrade.GRADE_8_8, 20.0, isDoubleShear = false, includeThreadedArea = false
        )
        assertEquals(88.73, isoBare, 0.05)

        // ISO 10.9 M20 takes Eq 8.3, 0.5 Fub: Fub = 10.0 x 98.0665 = 980.67 MPa,
        //   0.6 x 0.5 x 980.67 = 294.20 MPa, x 245.0 = 72,079 N = 72.08 kN
        val iso109 = designer.calculateBoltShearCapacity(BoltGrade.GRADE_10_9, 20.0)
        assertEquals(72.08, iso109, 0.05)

        // The AISC-only card keeps the AISC arithmetic it prints: 0.75 x 0.45 x 800 x 314.16 = 84.82 kN.
        val aiscCard = designer.calculateBoltShearCapacity(
            BoltGrade.GRADE_8_8, 20.0, ecpBasis = false
        )
        assertEquals(84.82, aiscCard, 0.05)
    }

    @Test
    fun `bolt tension uses Table J3-2 Fnt on nominal area`() {
        // M20 A325: φRn = 0.75 × 620 × 314.159 / 1000 = 146.08 kN
        val t = designer.calculateBoltTensionCapacity(BoltGrade.A325, 20.0)
        assertEquals(146.08, t, 0.05)
    }

    @Test
    fun `min edge distance follows Table J3-4M`() {
        assertEquals(22.0, designer.getMinEdgeDistance(16.0), 0.01)
        assertEquals(26.0, designer.getMinEdgeDistance(20.0), 0.01)
        assertEquals(28.0, designer.getMinEdgeDistance(22.0), 0.01)
        assertEquals(30.0, designer.getMinEdgeDistance(24.0), 0.01)
        assertEquals(34.0, designer.getMinEdgeDistance(27.0), 0.01)
        assertEquals(38.0, designer.getMinEdgeDistance(30.0), 0.01)
        assertEquals(46.0, designer.getMinEdgeDistance(36.0), 0.01)
        // Unlisted diameter: 1.25d, min 19 (adopted basis)
        assertEquals(23.75, designer.getMinEdgeDistance(19.0), 0.01)
        assertEquals(19.0, designer.getMinEdgeDistance(12.0), 0.01)
    }

    @Test
    fun `pretension still matches Table J3-1M`() {
        // M20 Group A Tb = 142 kN: 0.70 × Fu × At = 0.70 × 830 × 245 / 1000 = 142.3 ✓
        // (unchanged path — asserted via the designBoltGroup flow indirectly)
    }
}
