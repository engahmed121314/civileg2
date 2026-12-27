// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 4-2-2-3 item 6 on the ECP 203-2025 print: the stud zone extends at least L_larger/6 in the same
 * direction and no more than L_shorter/4, both measured from the COLUMN AXES. Two bounds on one datum cannot both
 * be met once L_larger / L_shorter > 1.5, so the engine has to say which one it applied and why the other is unmet.
 *
 * The two panels below are design points, not constructed ones. Both are 300 mm slabs on a 300 mm square column
 * with 20 kN/m2 live; the only difference is the aspect ratio.
 *
 *  - 3.0 x 4.5 m (ratio 1.5): the bounds are satisfiable and the rows still pass the cap (6 rows at 105 mm = 780 mm
 *    from the axis against 750 mm), so the extent is a refusal: the outer-section row does not read as passed.
 *  - 3.0 x 6.0 m (ratio 2.0): the printed minimum L_larger/6 = 1000 mm is already past the printed maximum
 *    L_shorter/4 = 750 mm, so no row count can satisfy both. The minimum governs, the row discloses the ratio, and
 *    the extent is not a failure.
 */
class ECPFlatSlabStudZoneCapVerdictTest {

    private val engine = ECPFlatSlab()

    private fun panel(lx: Double, ly: Double, thickness: Double = 300.0) = engine.design(
        FlatSlabInput(
            panelType = PanelType.INTERIOR, lx = lx, ly = ly, slabThickness = thickness,
            liveLoad = 20.0, columnWidth = 300.0, columnDepth = 300.0
        )
    )

    private fun outerRow(r: com.civileg.app.domain.FlatSlabResult) =
        r.safetyChecks.firstOrNull { it.name.startsWith("Punching d/2 beyond the studs") }

    @Test
    fun `the cap measures the zone from the column axis in arm steps`() {
        val under = engine.studZoneQuarterSpan(2, 130.0, 300.0, 300.0, 3000.0, 6000.0)
        assertEquals(150.0 + 2 * 130.0, under.neededMm, 1e-9)
        assertEquals(750.0, under.capMm, 1e-9)
        assertFalse("two rows stay inside the quarter span", under.pastCap)

        val over = engine.studZoneQuarterSpan(6, 130.0, 300.0, 300.0, 3000.0, 6000.0)
        assertEquals(150.0 + 6 * 130.0, over.neededMm, 1e-9)
        assertTrue("six rows pass the quarter span", over.pastCap)
    }

    @Test
    fun `the printed pair is unsatisfiable only above a ratio of one and a half`() {
        assertFalse("at exactly 1.5 the two bounds meet", engine.studZoneBoundsUnsatisfiable(3000.0, 4500.0))
        assertFalse(engine.studZoneBoundsUnsatisfiable(6000.0, 4500.0))
        assertTrue(engine.studZoneBoundsUnsatisfiable(3000.0, 6000.0))
    }

    @Test
    fun `a satisfiable cap that the rows break is still a refusal`() {
        val r = panel(3000.0, 4500.0, 250.0)
        assertTrue("studs are designed on this panel", r.punchingReinforcement != null)
        val outer = outerRow(r)
        assertTrue("the outer-section row is printed", outer != null)
        assertFalse("a zone past a satisfiable cap does not read as passed", outer!!.passed)
        assertFalse("and the panel is not safe", r.isSafe)
        // The row can fail while its own numbers show the demand under the capacity, so the reason has to be on the
        // row itself and not only in the note above it.
        assertTrue("the row's demand is under its capacity: ${outer.calculated} vs ${outer.limit}", outer.calculated < outer.limit)
        assertTrue("the row does not name the cap that refused it: ${outer.name}", outer.name.contains("quarter-span cap"))
        assertTrue("the row does not name the clause behind the cap: ${outer.name}", outer.name.contains("4-2-2-3 item 6"))
        val capMm = engine.studZoneQuarterSpan(
            6, 130.0, 300.0, 300.0, 3000.0, 4500.0).capMm
        assertTrue(
            "the row does not print the cap's own number (${"%.0f".format(capMm)} mm): ${outer.name}",
            outer.name.contains("%.0f".format(capMm))
        )
    }

    @Test
    fun `an unsatisfiable pair applies the minimum and discloses the maximum`() {
        val r = panel(3000.0, 6000.0)
        assertTrue("studs are designed on this panel", r.punchingReinforcement != null)
        val outer = outerRow(r)
        assertTrue("the outer-section row is printed", outer != null)
        assertTrue("the extent is not a failure where the clause's own bounds conflict", outer!!.passed)
        assertTrue(
            "the row states which bound governs and that the other is unmet",
            r.codeNotes.any { it.contains("L_larger/L_shorter") }
        )
        assertTrue(
            "no other row turns the extent into a failure",
            r.safetyChecks.none { it.name.startsWith("Punching d/2 beyond the studs") && !it.passed }
        )
    }

    @Test
    fun `no panel is refused on an extent whose bounds the clause cannot satisfy`() {
        var refused = 0
        var disclosed = 0
        for (pt in listOf(PanelType.INTERIOR, PanelType.EDGE, PanelType.CORNER)) {
            for (lx in listOf(3000.0, 4000.0)) {
                for (aspect in listOf(1.0, 1.25, 1.5, 1.75, 2.0)) {
                    for (h in listOf(250.0, 300.0, 400.0)) {
                        for (c in listOf(300.0, 400.0)) {
                            for (ll in listOf(10.0, 20.0, 30.0)) {
                                val r = engine.design(
                                    FlatSlabInput(
                                        panelType = pt, lx = lx, ly = lx * aspect, slabThickness = h,
                                        liveLoad = ll, columnWidth = c, columnDepth = c
                                    )
                                )
                                val note = r.codeNotes.firstOrNull { it.contains("Stud rows:") } ?: continue
                                val rows = Regex("Stud rows: (\\d+) at").find(note)!!.groupValues[1].toInt()
                                val spacing = Regex("Stud rows: \\d+ at (\\d+)").find(note)!!.groupValues[1].toDouble()
                                val ceiling = engine.studZoneQuarterSpan(rows, spacing, c, c, lx, lx * aspect)
                                if (!ceiling.pastCap) continue
                                val unsatisfiable = engine.studZoneBoundsUnsatisfiable(lx, lx * aspect)
                                val outer = r.safetyChecks.firstOrNull { it.name.startsWith("Punching d/2 beyond the studs") }
                                if (unsatisfiable) {
                                    disclosed++
                                    assertTrue(
                                        "pt=$pt lx=$lx aspect=$aspect h=$h c=$c ll=$ll: the extent may not be a failure here",
                                        outer == null || outer.passed
                                    )
                                } else {
                                    refused++
                                    assertFalse("pt=$pt lx=$lx aspect=$aspect h=$h c=$c ll=$ll", r.isSafe)
                                }
                            }
                        }
                    }
                }
            }
        }
        assertTrue("the sweep has to reach the disclosure path", disclosed > 0)
        assertTrue("the sweep has to reach the refusal path", refused > 0)
    }
}
