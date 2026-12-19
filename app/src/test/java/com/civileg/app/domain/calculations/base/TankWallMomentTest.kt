package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The circular wall's moment coefficient comes from the printed table, read against H2/(D t) at 1.0H, and nothing outside
 * the table is estimated.
 */
class TankWallMomentTest {

    @Test
    fun `the parameter is H squared over D t`() {
        // H 3.0 m of water, D 5.0 m clear, t 0.25 m: 9 / 1.25 = 7.2
        assertEquals(7.2, TankWallMoment.parameter(3.0, 5.0, 0.25), 1e-9)
    }

    @Test
    fun `a printed row is read as printed`() {
        assertEquals(0.0122, TankWallMoment.coefficient(10.0)!!, 1e-12)
        assertEquals(0.0079, TankWallMoment.coefficient(16.0)!!, 1e-12)
        // The supplementary rows above 16 belong to the same table.
        assertEquals(0.0063, TankWallMoment.coefficient(20.0)!!, 1e-12)
    }

    @Test
    fun `between two rows the coefficient is interpolated linearly`() {
        // 7.0 sits midway between the 6.0 row (0.0187) and the 8.0 row (0.0146).
        assertEquals((0.0187 + 0.0146) / 2.0, TankWallMoment.coefficient(7.0)!!, 1e-12)
    }

    @Test
    fun `outside the printed range no coefficient is estimated`() {
        assertNull(TankWallMoment.coefficient(0.39))
        assertNull(TankWallMoment.coefficient(56.1))
        val basis = TankWallMoment.basis(12.0, 1.0, 0.25)   // 144 / 0.25 = 576, far outside
        assertTrue("the line says the table does not reach it: $basis", basis.contains("OUTSIDE THE PRINTED TABLE"))
    }

    @Test
    fun `the basis line names the rows the value came from`() {
        val basis = TankWallMoment.basis(3.0, 5.0, 0.25)
        assertTrue("parameter: $basis", basis.contains("7.20"))
        assertTrue("the two rows it interpolates: $basis", basis.contains("6.0") && basis.contains("8.0"))
        assertTrue("the rows are named as numbers: $basis", basis.contains("ROWS 6.0 AND 8.0"))
        assertFalse("no prose on the sheet line: $basis", basis.contains("LINEAR"))
    }
}
