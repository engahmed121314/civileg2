package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 4-46 (printed pp.4-27, 4-28): qcup = least of
 * (a) 0.8 ls (alpha d/b0 + 0.2) sqrt(fcu/gc), (b) 0.316 ls (0.5 + a/b) sqrt(fcu/gc), (c) 0.316 ls sqrt(fcu/gc), max 1.70 MPa,
 * ls = min(1, (1000/d)^0.25), alpha 2 for a corner column (used, position is not an input).
 * Hand case: column 400 x 400, slab 200 mm so d = 170, fcu 25: b0 = 2 x 800 + 4 x 170 = 2280 mm, ls = 1 (1.557 capped),
 * sqrt(25/1.5) = 4.0825. qa = 0.8 x (2 x 170/2280 + 0.2) x 4.0825 = 1.140, qb = 1.935, qc = 1.290 -> q = 1.140 MPa,
 * capacity 1.140 x 2280 x 170 / 1000 = 441.97 kN.
 * Before: capacity 0.316 x 5 / 1.5 = 1.053 MPa (408.3 kN) and the load was multiplied by an unsourced 0.90.
 * Pu = 450 kN: stress 450000 / (2280 x 170) = 1.161 MPa > 1.140 fails (before: 0.9 x 1.161 = 1.045 < 1.053 passed).
 */
class ECPAdvancedColumnPunchingTest {
    private val col = ECPAdvancedColumn()
    private val type = ColumnType.Rectangular(400.0, 400.0)

    @Test fun `capacity follows Eq 4-46 least of the three`() {
        val r = col.checkPunching(type, 100.0, 25.0, false)
        assertEquals(2280.0, r.criticalPerimeter, 1e-6)
        assertEquals(441.97, r.capacity, 0.2)
        assertTrue(r.isSafe)
    }

    @Test fun `applied load is not reduced by an unsourced factor`() {
        assertFalse(col.checkPunching(type, 450.0, 25.0, false).isSafe)
        assertTrue(col.checkPunching(type, 430.0, 25.0, false).isSafe)   // 430000 / 387600 = 1.109 <= 1.140
    }
}
