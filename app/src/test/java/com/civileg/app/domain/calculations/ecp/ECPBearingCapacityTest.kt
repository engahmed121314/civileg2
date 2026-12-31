package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 205 8.5.3 bearing.
 *
 * Eq 8.4: phi_br R_br = phi_br d (min sum t)(alpha Fu), phi_br = 0.70. The print works in cm and t/cm2; in mm and
 * MPa the same expression gives the same number, because 1 t/cm2 is 98.0665 MPa and 1 cm is 10 mm, so
 * (d/10)(t/10)(Fu/98.0665) t x 9.80665 kN/t = d t Fu / 1000 kN.
 *
 * alpha = 0.8 e1 / d, not more than 2.40 (8.5.3 a-). Where 8.5.3 b- lets Table 8.2 apply - end distance not less than
 * 1.5d, spacing not less than 3d - alpha is the table's value: 2.4 at 3d, 2.0 at 2.5d, 1.6 at 2.0d, 1.2 at 1.5d, which
 * is 0.8 e1/d stepped down to the bottom of each band.
 *
 * Hand-computed, d = 20 mm, t = 10 mm, Fu = 400 MPa, spacing 60 mm = 3d:
 *   e1 = 60 (3.0d): alpha 2.40 -> 0.70 x 20 x 10 x 2.40 x 400 / 1000 = 134.4 kN
 *   e1 = 50 (2.5d): alpha 2.00 -> 112.0 kN
 *   e1 = 40 (2.0d): alpha 1.60 -> 89.6 kN
 *   e1 = 30 (1.5d): alpha 1.20 -> 67.2 kN
 *   e1 = 25 (1.25d): the table does not apply, alpha = 0.8 x 1.25 = 1.00 -> 56.0 kN
 * The AISC form on the same numbers at e1 = 60 is 0.75 x min(1.2 x 49 x 10 x 400, 2.4 x 20 x 10 x 400) = 144.0 kN, so
 * the ECP rule is 6.7 per cent lower there - the factor and the alpha both differ.
 */
class ECPBearingCapacityTest {

    private val designer = SteelConnectionDesign()

    @Test
    fun `alpha follows the equation below 1_5d and the table's band at and above it`() {
        assertEquals(2.40, designer.ecpBearingAlpha(60.0, 20.0, 60.0), 1e-9)
        assertEquals(2.00, designer.ecpBearingAlpha(50.0, 20.0, 60.0), 1e-9)
        assertEquals(1.60, designer.ecpBearingAlpha(40.0, 20.0, 60.0), 1e-9)
        assertEquals(1.20, designer.ecpBearingAlpha(30.0, 20.0, 60.0), 1e-9)
        assertEquals(1.00, designer.ecpBearingAlpha(25.0, 20.0, 60.0), 1e-9)
    }

    @Test
    fun `the table is not applied when the spacing is under 3d`() {
        // 2.6d would be 2.0 in the table's band; with a 50 mm spacing the table does not apply and the equation gives
        // 0.8 x 2.6 = 2.08, which is higher - and that is what the clause says, since 8.5.3 b- needs both distances.
        assertEquals(2.08, designer.ecpBearingAlpha(52.0, 20.0, 50.0), 1e-9)
    }

    @Test
    fun `the ECP bearing capacity is Eq 8_4 at phi 0_70`() {
        assertEquals(134.4, designer.calculateBearingCapacity(
            boltDiameter = 20.0, plateThickness = 10.0, fuPlate = 400.0,
            edgeDistance = 60.0, spacing = 60.0, ecpBasis = true
        ), 1e-6)
        assertEquals(89.6, designer.calculateBearingCapacity(
            boltDiameter = 20.0, plateThickness = 10.0, fuPlate = 400.0,
            edgeDistance = 40.0, spacing = 60.0, ecpBasis = true
        ), 1e-6)
    }

    @Test
    fun `the AISC route is unchanged when the card is not the ECP one`() {
        // J3-10 takes the lesser of three, and this hand case had only two of them: at the edge 0.75 x 1.2 x 49 x 10 x 400
        // = 176.4 kN, at the bolt line 0.75 x 2.4 x 20 x 10 x 400 = 144.0 kN, and Lc between the bolts - the spacing less
        // the hole, 60 - 22 = 38 - 0.75 x 1.2 x 38 x 10 x 400 = 136.8 kN, which is the one that controls. 136.8 is what
        // this function returned before the ECP branch was added, which is what "unchanged" is being pinned to here.
        assertEquals(136.8, designer.calculateBearingCapacity(
            boltDiameter = 20.0, plateThickness = 10.0, fuPlate = 400.0,
            edgeDistance = 60.0, spacing = 60.0
        ), 1e-6)
    }
}
