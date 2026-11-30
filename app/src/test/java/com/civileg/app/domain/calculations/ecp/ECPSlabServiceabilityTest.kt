package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.*
import org.junit.Test

/**
 * Hand-checked boundaries, ECP 203-2025 Table 4-10 (printed p.4-65), Eq 4-81, Eq 4-82 (p.4-66), 4-3-2-4 (p.4-72), Table 4-13 (p.4-72).
 */
class ECPSlabServiceabilityTest {

    @Test fun cover_table_4_13_slabs() {
        assertEquals(20.0, ECPSlab.slabCover(1, 25.0), 0.0)
        assertEquals(25.0, ECPSlab.slabCover(2, 25.0), 0.0)
        assertEquals(20.0, ECPSlab.slabCover(2, 30.0), 0.0)
        assertEquals(30.0, ECPSlab.slabCover(3, 25.0), 0.0)
        assertEquals(25.0, ECPSlab.slabCover(3, 30.0), 0.0)
        assertEquals(40.0, ECPSlab.slabCover(4, 25.0), 0.0)
        assertEquals(35.0, ECPSlab.slabCover(4, 30.0), 0.0)
    }

    // fy 420: factor 0.40 + 420/700 = 1.0, limit L/t = 25. L = 3000: t = 120 gives 25.0 (exempt), t = 119 gives 25.2 (not).
    @Test fun oneWay_boundary_fy420() {
        assertTrue(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 120.0, 420.0, 3.0).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 119.0, 420.0, 3.0).exempt)
    }

    // fy 400: limit = 25 / (0.40 + 400/700) = 25 / 0.971429 = 25.735. L = 3000: t = 117 gives 25.64 (exempt), t = 116 gives 25.86 (not).
    @Test fun oneWay_boundary_fy400() {
        val ok = ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 117.0, 400.0, 3.0)
        assertTrue(ok.exempt)
        assertEquals(25.735, ok.limit, 0.001)
        assertFalse(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 116.0, 400.0, 3.0).exempt)
    }

    // Eq 4-82, a = 4000, b = 5000, fy = 400, beta_p = 0: 4000 (0.85 + 0.25) / (15 + 25/1.25) = 4400 / 35 = 125.71 mm.
    @Test fun twoWay_boundary_eq482() {
        val ex = ECPSlab.deflectionExemption(false, 4000.0, 5000.0, 126.0, 400.0, 3.0)
        assertTrue(ex.exempt)
        assertEquals(125.714, ex.limit, 0.001)
        assertFalse(ECPSlab.deflectionExemption(false, 4000.0, 5000.0, 125.0, 400.0, 3.0).exempt)
    }

    // Small slab: a = 2000, b = 2000, fy = 400: 2200 / (15 + 25) = 55 mm, so the 100 mm floor governs.
    @Test fun twoWay_floor_100mm() {
        val ex = ECPSlab.deflectionExemption(false, 2000.0, 2000.0, 100.0, 400.0, 3.0)
        assertTrue(ex.exempt)
        assertEquals(100.0, ex.limit, 0.0)
        assertFalse(ECPSlab.deflectionExemption(false, 2000.0, 2000.0, 99.0, 400.0, 3.0).exempt)
    }

    @Test fun deflection_not_exempt_for_live_load_span_or_fy() {
        assertTrue(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 200.0, 420.0, 5.0).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 200.0, 420.0, 5.01).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 6000.0, 6000.0, 400.0, 420.0, 3.0).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 200.0, 520.0, 3.0).exempt)
    }

    @Test fun crack_exemption_boundaries() {
        assertTrue(ECPSlab.crackExemption(1, 420.0, 5.0, 160.0).exempt)
        assertTrue(ECPSlab.crackExemption(2, 420.0, 5.0, 160.0).exempt)
        assertFalse(ECPSlab.crackExemption(3, 420.0, 5.0, 160.0).exempt)
        assertFalse(ECPSlab.crackExemption(1, 420.0, 5.0, 161.0).exempt)
        assertFalse(ECPSlab.crackExemption(1, 420.0, 5.01, 160.0).exempt)
        assertFalse(ECPSlab.crackExemption(1, 421.0, 5.0, 160.0).exempt)
    }
}
