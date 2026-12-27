// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * One-way shear on the flat slab, driven through the real entry point [ECPFlatSlab.design].
 *
 * ECP 203-2025 4-2-2 item 1 designs a slab, and fixes its thickness, on the basis that the concrete
 * alone carries the shear, per Eq 4-29: qcu = 0.16 sqrt(fcu / gamma_c) N/mm2. Item 2 hands the punching stress to
 * 4-2-2-3. The 250 mm line belongs to 4-2-2-3 item 1-a, which allows the concrete-only basis for solid and flat slabs
 * under 250 mm at the critical section.
 *
 * Hand numbers for the default panel: wu = 1.4 (25 x 0.25 + 2.0) + 1.6 x 3.0 = 16.35 kN/m2, fcu = 30,
 * gamma_c = 1.5, cover 25, phi12 -> d = 250 - 25 - 6 = 219 mm, sqrt(30/1.5) = 4.4721,
 * qcu = 0.16 x 4.4721 = 0.7155 N/mm2, Vc = 0.7155 x 1000 x 219 / 1000 = 156.7 kN/m.
 * Long direction: Vu = 16.35 x (7500/2 - 200 - 219)/1000 = 16.35 x 3.331 = 54.5 kN/m.
 */
class ECPFlatSlabOneWayShearTest {
    private val engine = ECPFlatSlab()

    private fun row(r: FlatSlabResult) = r.safetyChecks.firstOrNull { it.name == "One-way shear (Eq 4-29)" }

    @Test
    fun `default panel reports the one-way shear row against Eq 4-29`() {
        val r = engine.design(FlatSlabInput())
        val row = row(r)
        assertNotNull("the flat slab must report a one-way shear row, not punching alone", row)
        // Independent of the engine's own helper: the same clause expression written out here.
        val d = 250.0 - 25.0 - 12.0 / 2.0
        val vc = 0.16 * Math.sqrt(30.0 / 1.5) * 1000.0 * d / 1000.0
        assertEquals(vc, row!!.limit, 1e-9)
        assertEquals("kN/m", row.unit)
        val wu = 1.4 * (25.0 * 0.250 + 2.0) + 1.6 * 3.0
        val vuLong = wu * (7500.0 / 2.0 - 200.0 - d) / 1000.0
        val vuShort = wu * (6000.0 / 2.0 - 200.0 - d) / 1000.0
        assertEquals(maxOf(vuLong, vuShort), row.calculated, 1e-9)
        assertTrue("the governing direction is the long one on a 6.0 x 7.5 m panel", vuLong > vuShort)
        assertTrue(row.passed)
    }

    @Test
    fun `a thin heavily loaded panel fails the one-way shear row`() {
        // h = 150 -> d = 119 mm, Vc = 0.7155 x 119 = 85.1 kN/m.
        // wu = 1.4 (25 x 0.15 + 2.0) + 1.6 x 20.0 = 8.05 + 32.0 = 40.05 kN/m2,
        // Vu = 40.05 x (7500/2 - 200 - 119)/1000 = 40.05 x 3.431 = 137.4 kN/m > Vc.
        val r = engine.design(FlatSlabInput(slabThickness = 150.0, liveLoad = 20.0))
        val row = row(r)
        assertNotNull(row)
        val d = 150.0 - 25.0 - 6.0
        val vc = 0.16 * Math.sqrt(30.0 / 1.5) * d
        val wu = 1.4 * (25.0 * 0.150 + 2.0) + 1.6 * 20.0
        val vu = wu * (7500.0 / 2.0 - 200.0 - d) / 1000.0
        assertEquals(vc, row!!.limit, 1e-9)
        assertEquals(vu, row.calculated, 1e-9)
        assertTrue("Vu = $vu kN/m against Vc = $vc kN/m must fail", !row.passed)
        assertTrue(r.warnings.any { it.contains("اتجاه واحد") })
    }

    @Test
    fun `the 250 mm line is carried in the note, in both directions`() {
        // Under 250 mm: the concrete-only basis is the one that applies.
        val thin = engine.design(FlatSlabInput(slabThickness = 180.0))
        val thinNote = thin.codeNotes.first { it.contains("4-2-2 item 1") }
        assertTrue(thinNote, thinNote.contains("4-2-2-3 item 1-a"))
        assertTrue(thinNote, thinNote.contains("the concrete-only basis is the one that applies"))

        // At 250 mm: it does not apply, and the note says links may not be avoided.
        val atLimit = engine.design(FlatSlabInput(slabThickness = 250.0))
        val limitNote = atLimit.codeNotes.first { it.contains("4-2-2 item 1") }
        assertTrue(limitNote, limitNote.contains("does not apply"))
        assertTrue(limitNote, limitNote.contains("links may not be avoided"))
    }

    @Test
    fun `no section is formed when d from the face falls inside the loaded area`() {
        // lx = 1000, cx = 900 -> L/2 - c/2 = 50 mm, and d = 219 mm, so the section sits inside the column.
        val r = engine.design(FlatSlabInput(lx = 1000.0, ly = 1200.0, columnWidth = 900.0, columnDepth = 900.0))
        assertNull("a panel with no one-way section must report no row rather than a pass", row(r))
        assertTrue("the refusal has to be visible: no row and no warning is silence",
            r.warnings.any { it.contains("غير مُشكَّل") })
    }
}
