// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-2018 seismic cites for the advanced slab path.
 *
 * The three cites this path carried - Section 21, 21.5.2 (0.0025 minimum ratio) and 21.5.3 (200 mm
 * maximum spacing) - are ACI 318-11 numbers. SBC 304-CR-2018 Chapter 21 is Strength Reduction Factors
 * and holds no 21.5.2 or 21.5.3; Chapter 18 is Earthquake-Resistant Structures, and for a slab the homes
 * are 18.12 (diaphragm) and 18.14 (not designated as part of the seismic-force-resisting system).
 *
 * Each test below fails on the parent for a reason that names the number, not only the value: the
 * parent raised reinforcement to 0.0025 of the EFFECTIVE depth and capped spacing at 200 mm.
 */
class SbcSeismicClauseTest {

    private val engine = SBCAdvancedSlab()

    private fun design(
        provided: Double = 500.0,
        spacing: Double = 300.0,
        barDiameter: Double = 12.0
    ) = SlabDesignResult(
        requiredReinforcement = 400.0,
        providedReinforcement = provided,
        barDiameter = barDiameter,
        barSpacing = spacing,
        minThickness = 160.0,
        shearCapacity = 120.0,
        isSafe = true,
        utilizationRatio = 0.8
    )

    @Test
    fun `every seismic note names a clause SBC 304-CR-2018 contains`() {
        val out = engine.applySeismicProvisions(
            fcPrime = 30.0, fy = 420.0, seismicZone = "C",
            designResult = design(provided = 200.0), slabThickness = 200.0, span = 5000.0
        )
        val text = (out.codeNotes + out.warnings).joinToString(" | ")
        assertFalse("no ACI 318-11 §21 number may survive: $text", text.contains("21.5"))
        assertFalse("no 'Section 21' cite may survive: $text", text.contains("Section 21"))
        assertTrue("the diaphragm minimum must name 18.12.7.1 with 24.4: $text",
            text.contains("18.12.7.1") && text.contains("24.4"))
        assertFalse("no zone factor may print, it scales nothing: $text", text.contains("factor="))
        assertFalse("no numeric zone factor may print: $text",
            Regex("factor\\s*0\\.\\d").containsMatchIn(text))
    }

    @Test
    fun `minimum ratio follows 24-4 on the gross area, not 0-0025 on the effective depth`() {
        // t = 200, fc' = 30, fy = 420 -> 24.4 gives 0.0018 of the gross area = 360 mm2/m.
        // The parent required 0.0025 of the effective depth = 0.0025 x 1000 x 183 = 457 mm2/m and would
        // have raised this 500 mm2/m design. It must not be raised now.
        val out = engine.applySeismicProvisions(
            fcPrime = 30.0, fy = 420.0, seismicZone = "C",
            designResult = design(provided = 500.0, spacing = 300.0), slabThickness = 200.0, span = 5000.0
        )
        assertEquals("24.4 minimum for fy 420 is 0.0018 of the gross area", 0.0018,
            SBCAdvancedSlab.diaphragmMinRatio(420.0), 1e-9)
        assertEquals("a design above the 24.4 minimum must not be upgraded", 500.0, out.providedReinforcement, 1e-6)
        assertEquals("spacing within 450 mm must not be reduced", 300.0, out.barSpacing, 1e-6)
        assertTrue("no upgrade warning may be printed: ${out.warnings}", out.warnings.isEmpty())
    }

    @Test
    fun `spacing is capped at min(450, 4h, 300), not at 450 alone and not at 200`() {
        // 18.12.7.1(b) allows 450 mm each way; 24.4.3.3 allows the lesser of 4h and 300 mm for the
        // shrinkage and temperature bars, which these are. On a 200 mm slab 300 mm governs.
        val out = engine.applySeismicProvisions(
            fcPrime = 30.0, fy = 420.0, seismicZone = "C",
            designResult = design(provided = 500.0, spacing = 250.0), slabThickness = 200.0, span = 5000.0
        )
        assertEquals("250 mm spacing is inside the 300 mm limit and stays", 250.0, out.barSpacing, 1e-6)

        val reduced = engine.applySeismicProvisions(
            fcPrime = 30.0, fy = 420.0, seismicZone = "C",
            designResult = design(provided = 500.0, spacing = 500.0), slabThickness = 200.0, span = 5000.0
        )
        assertEquals("500 mm spacing is cut to the 300 mm limit for a 200 mm slab", 300.0, reduced.barSpacing, 1e-6)
        assertTrue("the spacing note must name both clauses: ${reduced.warnings}",
            reduced.warnings.any { it.contains("18.12.7.1") && it.contains("24.4.3.3") })
        assertTrue("the note must say what 18.12.7.1 alone would have allowed: ${reduced.warnings}",
            reduced.warnings.any { it.contains("450") })
    }

    @Test
    fun `the span-over-4 bottom bar extension is gone because no SBC clause sets it`() {
        val out = engine.applySeismicProvisions(
            fcPrime = 30.0, fy = 420.0, seismicZone = "C",
            designResult = design(provided = 500.0, spacing = 300.0), slabThickness = 200.0, span = 8000.0
        )
        val text = out.codeNotes.joinToString(" | ")
        assertFalse("no 21.5.4 extension rule may be applied: $text", text.contains("21.5.4"))
        assertFalse("no span/4 extension may be reported: $text", text.contains("span/4 ="))
        assertTrue("the removal is stated with the clause that governs instead: $text",
            text.contains("18.12.8.1"))
    }

    @Test
    fun `the diaphragm minimum does not scale with a zone factor no clause defines`() {
        val zoneA = engine.calculateDiaphragmMinimumReinforcement(420.0, 200.0, "A")
        val zoneD = engine.calculateDiaphragmMinimumReinforcement(420.0, 200.0, "D")
        assertEquals("18.12.7.1 sets one minimum; a zone factor must not scale it",
            zoneA.requiredReinforcement, zoneD.requiredReinforcement, 1e-6)
        assertEquals("minimum on the gross area: 0.0018 x 1000 x 200",
            0.0018 * 1000.0 * 200.0, zoneD.requiredReinforcement, 1e-6)
        assertFalse("no 21.5 cite may survive", zoneD.codeNotes.any { it.contains("21.5") })
    }

    @Test
    fun `24-4 ratio steps with fy as Table 24-4-3-2 does`() {
        assertEquals("below 420 MPa the table gives 0.0020", 0.0020, SBCAdvancedSlab.diaphragmMinRatio(280.0), 1e-9)
        assertEquals("at 420 MPa it gives 0.0018", 0.0018, SBCAdvancedSlab.diaphragmMinRatio(420.0), 1e-9)
        assertEquals("above 420 MPa it gives the greater of 0.0018x420/fy and 0.0014",
            0.0018 * 420.0 / 500.0, SBCAdvancedSlab.diaphragmMinRatio(500.0), 1e-9)
        assertEquals("and never below the 0.0014 floor", 0.0014,
            SBCAdvancedSlab.diaphragmMinRatio(600.0), 1e-9)
    }
}
