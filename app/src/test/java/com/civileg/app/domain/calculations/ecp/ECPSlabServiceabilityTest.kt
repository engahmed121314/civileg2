// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.*
import org.junit.Test

/**
 * Hand-checked boundaries, ECP 203-2025 Table 4-10, Eq 4-81, Eq 4-82, 4-3-2-4, Table 4-13.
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
        assertTrue(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 120.0, 420.0, 3.0, true).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 119.0, 420.0, 3.0, true).exempt)
    }

    // fy 400: limit = 25 / (0.40 + 400/700) = 25 / 0.971429 = 25.735. L = 3000: t = 117 gives 25.64 (exempt), t = 116 gives 25.86 (not).
    @Test fun oneWay_boundary_fy400() {
        val ok = ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 117.0, 400.0, 3.0, true)
        assertTrue(ok.exempt)
        assertEquals(25.735, ok.limit, 0.001)
        assertFalse(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 116.0, 400.0, 3.0, true).exempt)
    }

    // Eq 4-82, a = 4000, b = 5000, fy = 400, beta_p = 0: 4000 (0.85 + 0.25) / (15 + 25/1.25) = 4400 / 35 = 125.71 mm.
    @Test fun twoWay_boundary_eq482() {
        val ex = ECPSlab.deflectionExemption(false, 4000.0, 5000.0, 126.0, 400.0, 3.0, true)
        assertTrue(ex.exempt)
        assertEquals(125.714, ex.limit, 0.001)
        assertFalse(ECPSlab.deflectionExemption(false, 4000.0, 5000.0, 125.0, 400.0, 3.0, true).exempt)
    }

    // Small slab: a = 2000, b = 2000, fy = 400: 2200 / (15 + 25) = 55 mm, so the 100 mm floor governs.
    @Test fun twoWay_floor_100mm() {
        val ex = ECPSlab.deflectionExemption(false, 2000.0, 2000.0, 100.0, 400.0, 3.0, true)
        assertTrue(ex.exempt)
        assertEquals(100.0, ex.limit, 0.0)
        assertFalse(ECPSlab.deflectionExemption(false, 2000.0, 2000.0, 99.0, 400.0, 3.0, true).exempt)
    }

    @Test fun deflection_not_exempt_for_live_load_span_or_fy() {
        assertTrue(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 200.0, 420.0, 5.0, true).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 200.0, 420.0, 5.01, true).exempt)
        // One-way span limit is inclusive of 6.000 m (Table 4-10 title, item d): L/t = 6000/400 = 15 <= 25, exempt. Above 6 m: not exempt even for a thick slab.
        assertTrue(ECPSlab.deflectionExemption(true, 6000.0, 6000.0, 400.0, 420.0, 3.0, true).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 6001.0, 6001.0, 400.0, 420.0, 3.0, true).exempt)
        // Two-way requires span < 6 m (4-3-1-3-2).
        assertFalse(ECPSlab.deflectionExemption(false, 6000.0, 6000.0, 400.0, 420.0, 3.0, true).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 200.0, 520.0, 3.0, true).exempt)
    }

    @Test fun crack_exemption_boundaries() {
        assertTrue(ECPSlab.crackExemption(1, 420.0, 5.0, 160.0).exempt)
        assertTrue(ECPSlab.crackExemption(2, 420.0, 5.0, 160.0).exempt)
        val classThree = ECPSlab.crackExemption(3, 420.0, 5.0, 160.0)
        assertFalse(classThree.exempt)
        // The check it defers to is 4-3-2-2 (Eq 4-83 to 4-85); the exemption itself is 4-3-2-4 item a.1.
        assertTrue(classThree.text.contains("4-3-2-2"))
        assertFalse(ECPSlab.crackExemption(1, 420.0, 5.0, 161.0).exempt)
        assertFalse(ECPSlab.crackExemption(1, 420.0, 5.01, 160.0).exempt)
        assertFalse(ECPSlab.crackExemption(1, 421.0, 5.0, 160.0).exempt)
    }

    // Conditions not confirmed: never exempt, even for a thick short slab (incomplete, not a failure).
    @Test fun unconfirmed_conditions_never_exempt() {
        val ex = ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 300.0, 420.0, 3.0, false)
        assertFalse(ex.exempt)
        assertTrue(ex.text.contains("not confirmed"))
        assertFalse(ECPSlab.deflectionExemption(false, 4000.0, 5000.0, 300.0, 400.0, 3.0, false).exempt)
    }

    // Span boundary: one-way is exempt up to and including 6.000 m (Table 4-10 title, item d): 6000/240 = 25.0 at fy 420.
    @Test fun oneWay_span_6m_included_above_excluded() {
        assertTrue(ECPSlab.deflectionExemption(true, 6000.0, 6000.0, 240.0, 420.0, 3.0, true).exempt)
        assertFalse(ECPSlab.deflectionExemption(true, 6001.0, 6001.0, 400.0, 420.0, 3.0, true).exempt)
    }

    // Two-way text (4-3-1-3-2) says "less than 6 m": 6000 is excluded, 5999 with a thick slab is exempt.
    @Test fun twoWay_span_below_6m_only() {
        assertFalse(ECPSlab.deflectionExemption(false, 6000.0, 6000.0, 400.0, 420.0, 3.0, true).exempt)
        assertTrue(ECPSlab.deflectionExemption(false, 5999.0, 5999.0, 400.0, 420.0, 3.0, true).exempt)
    }

    // Eq 4-81 direction: DIVIDE. fy 240: factor 0.40 + 240/700 = 0.7429, limit = 25 / 0.7429 = 33.65 (more lenient than 25), not 25 x 0.7429 = 18.57.
    @Test fun fy_factor_divides_table_value() {
        val ex = ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 100.0, 240.0, 3.0, true)
        assertEquals(33.654, ex.limit, 0.001)
        assertTrue(ex.exempt)   // L/t = 30 <= 33.65; would fail if the factor multiplied (18.57)
        // fy 500: factor 0.40 + 500/700 = 1.1143, limit = 25 / 1.1143 = 22.436
        assertEquals(22.436, ECPSlab.deflectionExemption(true, 3000.0, 3000.0, 100.0, 500.0, 3.0, true).limit, 0.001)
    }
}
