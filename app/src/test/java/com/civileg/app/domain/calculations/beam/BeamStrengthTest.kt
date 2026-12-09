package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strength a beam design runs on, and the two surfaces that show it. The numbers here are hand arithmetic:
 * 0.8 x 30 = 24 and 30 / 1.5 = 20. Nothing in this file reads an expected value back from the code.
 */
class BeamStrengthTest {

    @Test
    fun `aci and sbc design on 0_8 fcu taken from the entered cube strength`() {
        assertEquals(24.0, BeamStrength.cylinderFromCube(30.0), 1e-9)
        assertEquals(24.0, BeamStrength.designStrengthMpa(DesignCode.ACI, 30.0), 1e-9)
        assertEquals(24.0, BeamStrength.designStrengthMpa(DesignCode.SBC, 30.0), 1e-9)
    }

    @Test
    fun `ecp designs on fcu over gamma_c`() {
        assertEquals(20.0, BeamStrength.designStrengthMpa(DesignCode.ECP, 30.0), 1e-9)
    }

    @Test
    fun `a result that recorded no strength prints no row`() {
        assertNull(BeamStrength.reportRow(DesignCode.ACI, 30.0, null))
        assertNull(BeamStrength.reportRow(DesignCode.ECP, 30.0, null))
    }

    @Test
    fun `the aci row states both numbers and stays ascii`() {
        val row = BeamStrength.reportRow(DesignCode.ACI, 30.0, 24.0)!!
        assertEquals("f'c used (0.8 x fcu)", row.first)
        assertEquals("24.0 MPa (fcu 30.0 entered)", row.second)
        for (text in listOf(row.first, row.second)) {
            assertTrue("the report is English only, so the row must be ASCII: $text", text.all { it.code in 32..126 })
        }
    }

    @Test
    fun `the ecp row never calls the design strength f'c`() {
        val row = BeamStrength.reportRow(DesignCode.ECP, 30.0, 20.0)!!
        assertFalse("ECP designs on fcu/gamma_c, which is not a cylinder strength", row.first.contains("f'c"))
        assertEquals("20.0 MPa (fcu 30.0 entered)", row.second)
    }
}
