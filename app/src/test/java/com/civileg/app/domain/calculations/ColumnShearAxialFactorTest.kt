// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.calculations.sbc.SBCColumn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column's shear capacity carries the axial force. ACI 318M-14 22.5.6.1 and SBC 304-CR-18 22.5.6.1 give Vc as
 * 0.17 (1 + Nu/(14 Ag)) lambda sqrt(f'c) bw d in compression, and 22.5.7.1 in both codes gives
 * 0.17 (1 + Nu/(3.5 Ag)) lambda sqrt(f'c) bw d in tension with Nu negative and Vc not taken below zero. Both pages
 * were read for this test; the coefficients are the codes' own and are NOT ECP 4-32's 1 - 0.3 Pu/Ac, which belongs
 * to a different code and a different clause.
 *
 * Hand figures, 300 x 300, fcu 30 so f'c = 0.8 fcu = 24 MPa, cover 50, Ag = 90000 mm2, sqrt(24) = 4.898979:
 *   no axial   both codes with a 10 mm tie and a Dia 16 bar: d = 300 - 50 - 10 - 8 = 232 mm, so
 *              0.17 x 4.898979 x 300 x 232 / 1000 = 57.96 kN. (ACI took d = depth - cover = 250 mm and reported
 *              62.46 kN until the effective-depth change landed above this one; both codes now use the same d.)
 *   Nu = -150 kN tension:      factor 1 - 150000/(3.5 x 90000) = 0.52381 -> 30.36 kN in both codes
 *   Nu = +300 kN compression:  factor 1 + 300000/(14 x 90000) = 1.23810 -> 71.77 kN in both codes
 * A clamp at zero, or a capacity computed without the axial, lands on the no-axial number in every case, which is
 * what makes these assertions pins rather than smoke tests.
 */
class ColumnShearAxialFactorTest {

    private val sbc = SBCColumn()
    private val aci = ACIColumn()

    private fun sbcVc(axial: Double?) =
        sbc.calculateShearDesign(50.0, 300.0, 300.0, 30.0, 420.0, 50.0, longitudinalBarDia = 16.0, axialKn = axial).Vc

    private fun aciVc(axial: Double?) =
        aci.calculateShearDesign(
            50.0, 300.0, 300.0, 30.0, 420.0, 50.0,
            longitudinalBarDia = 16.0, axialKn = axial, tieDiaMm = 10.0
        ).Vc

    @Test
    fun `SBC takes 22_5_6_1 in compression and 22_5_7_1 in tension`() {
        assertEquals("no axial supplied: the no-axial equation stands", 57.96, sbcVc(null), 0.05)
        assertEquals("Nu = -150 kN tension, 1 + Nu/(3.5 Ag) = 0.52381", 30.36, sbcVc(-150.0), 0.05)
        assertEquals("Nu = +300 kN compression, 1 + Nu/(14 Ag) = 1.23810", 71.77, sbcVc(300.0), 0.05)
    }

    @Test
    fun `ACI takes 22_5_6_1 in compression and 22_5_7_1 in tension`() {
        assertEquals("no axial supplied: the no-axial equation stands", 57.96, aciVc(null), 0.05)
        assertEquals("Nu = -150 kN tension, 1 + Nu/(3.5 Ag) = 0.52381", 30.36, aciVc(-150.0), 0.05)
        assertEquals("Nu = +300 kN compression, 1 + Nu/(14 Ag) = 1.23810", 71.77, aciVc(300.0), 0.05)
    }

    @Test
    fun `tension lowers the capacity and compression raises it, in both codes`() {
        assertTrue("SBC: tension is below the no-axial value", sbcVc(-150.0) < sbcVc(null))
        assertTrue("SBC: compression is above it", sbcVc(300.0) > sbcVc(null))
        assertTrue("ACI: tension is below the no-axial value", aciVc(-150.0) < aciVc(null))
        assertTrue("ACI: compression is above it", aciVc(300.0) > aciVc(null))
        // 22.5.7.1 stops at zero: a tension beyond 3.5 Ag does not give a negative capacity.
        assertEquals("Vc is not taken below zero", 0.0, sbcVc(-400.0), 1e-9)
        assertFalse("and the note still reports a value", sbcVc(-400.0).isNaN())
    }
}
