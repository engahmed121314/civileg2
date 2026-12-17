package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hollow block page printed one aggregate row, so a failed flexure and a failed shear read the same. These rows are
 * built from the engine's own two numbers each, and the test pins both directions of both rows.
 *
 * Hand values, per rib: required 420 mm2, provided 452 mm2 (4 dia 12), design shear 38.5 kN, capacity 41.2 kN.
 */
class HordiRowsTest {

    private fun rows(req: Double = 420.0, prov: Double = 452.0, vu: Double = 38.5, cap: Double = 41.2) =
        HordiRows.numeric(req, prov, vu, cap)

    @Test
    fun `two rows, each with the engine's own number on both sides`() {
        val r = rows()
        assertEquals(2, r.size)
        assertEquals(HordiRows.FLEXURE_NAME, r[0].name)
        assertEquals(452.0, r[0].calculated, 1e-9)
        assertEquals(420.0, r[0].limit, 1e-9)
        assertEquals("mm²", r[0].unit)
        assertEquals(HordiRows.SHEAR_NAME, r[1].name)
        assertEquals(38.5, r[1].calculated, 1e-9)
        assertEquals(41.2, r[1].limit, 1e-9)
        assertEquals("kN", r[1].unit)
    }

    @Test
    fun `both pass on the hand values`() {
        assertTrue(rows().all { it.passed })
    }

    @Test
    fun `one millimetre squared short of steel fails flexure and leaves shear passing`() {
        val r = rows(prov = 419.0)
        assertFalse(r[0].passed)
        assertTrue(r[1].passed)
    }

    @Test
    fun `one kilonewton over the capacity fails shear and leaves flexure passing`() {
        val r = rows(cap = 37.5)
        assertTrue(r[0].passed)
        assertFalse(r[1].passed)
    }

    @Test
    fun `a capacity of zero never reads as a pass`() {
        // No capacity was formed: that is not a slab that passes shear, it is a check that produced nothing.
        assertFalse(rows(vu = 0.0, cap = 0.0)[1].passed)
    }

    @Test
    fun `exactly at each limit passes`() {
        assertTrue(rows(prov = 420.0, vu = 41.2).all { it.passed })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a negative required area is refused rather than printed`() {
        HordiRows.numeric(-1.0, 452.0, 38.5, 41.2)
    }
}
