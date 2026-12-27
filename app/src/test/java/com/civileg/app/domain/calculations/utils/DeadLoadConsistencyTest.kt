// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dead-load comparison says what it compared, on every page that has one - and a footing is not asked at all.
 *
 * Two things are pinned here. The member messages carry the numbers and the basis: the entered value, the computed
 * self-weight, and the section and unit weight they were computed from, so an engineer can reproduce the comparison
 * instead of taking it on trust. The slab already did this; the beam and the column named their self-weight without
 * saying where it came from.
 *
 * And the footing: it has no dead-load input, so this check has no definition for it. The arm that was written to say
 * that could never run - a footing has no self-weight here, so the guard above it is never true for a footing - and
 * the page has stopped asking, so the answer is now plainly nothing rather than a call that looks like a passing
 * check.
 */
class DeadLoadConsistencyTest {

    private fun en(r: CalculationValidator.ValidationReport) = r.warnings.map { it.en }

    @Test
    fun `a beam below its own weight carries both numbers and the section they came from`() {
        // 250 x 600 mm at 25 kN/m3 = 3.75 kN/m; 2.0 entered is below 0.95 x 3.75.
        val r = CalculationValidator.inspectDeadLoadConsistency("BEAM", mapOf("width" to 250.0, "depth" to 600.0), 2.0)
        val w = r.warnings.single().en
        assertTrue("the entered load: $w", w.contains("2.00"))
        assertTrue("the computed self-weight: $w", w.contains("3.75"))
        assertTrue("the section it was computed from: $w", w.contains("250 x 600"))
        assertTrue("and the unit weight: $w", w.contains("25 kN/m3"))
    }

    @Test
    fun `a beam at its own weight raises nothing`() {
        val r = CalculationValidator.inspectDeadLoadConsistency("BEAM", mapOf("width" to 250.0, "depth" to 600.0), 3.75)
        assertTrue("3.75 entered against a 3.75 self-weight is not a defect: ${en(r)}", r.warnings.isEmpty())
    }

    @Test
    fun `a column below its own weight carries the section, the height and both numbers`() {
        // 300 x 300 mm over 3.0 m at 25 kN/m3 = 6.75 kN; 4.0 entered is below 0.95 x 6.75.
        val r = CalculationValidator.inspectDeadLoadConsistency(
            "COLUMN", mapOf("width" to 300.0, "depth" to 300.0, "height" to 3.0), 4.0
        )
        val w = r.warnings.single().en
        assertTrue("the entered load: $w", w.contains("4.00"))
        assertTrue("the computed self-weight: $w", w.contains("6.75"))
        assertTrue("the section: $w", w.contains("300 x 300"))
        assertTrue("the height: $w", w.contains("3.00 m"))
        assertTrue("and the unit weight: $w", w.contains("25 kN/m3"))
    }

    @Test
    fun `the slab comparison still carries the thickness it was computed at`() {
        val r = CalculationValidator.inspectDeadLoadConsistency("SLAB", mapOf("thickness" to 150.0), 2.5)
        val w = r.warnings.single().en
        assertTrue("the entered load: $w", w.contains("2.50"))
        assertTrue("the computed self-weight: $w", w.contains("3.75"))
        assertTrue("the thickness: $w", w.contains("150"))
        assertTrue("and the unit weight: $w", w.contains("25 kN/m3"))
    }

    @Test
    fun `a footing is not given a comparison it has no definition for`() {
        // The footing page passes its service axial load, not a dead load on a member, and it no longer calls this
        // check. If a caller asks anyway, the answer is nothing at all - not a silent pass dressed as a check.
        val r = CalculationValidator.inspectDeadLoadConsistency(
            "FOOTING", mapOf("width" to 300.0, "depth" to 600.0), 1200.0
        )
        assertEquals("a footing gets no finding from this check", 0, r.warnings.size)
    }
}
