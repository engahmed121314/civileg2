// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A circular column can be entered, and the app says what it can and cannot do with one.
 *
 * The engine has no circular P-M interaction: it used to design a circle as the square of equal gross area, which at the
 * same steel carries more moment than the circle does, so it does not fail safe. It refuses a circular section now, on
 * every code, and the page offers the shape so that the user can say the column is round and be told that - rather than
 * having it silently designed as a square, which is what happened while the control did not exist.
 *
 * What is still assessed on a circle is the geometry and the slenderness, and those are the numbers pinned here.
 */
class ColumnCircularSectionTest {

    private fun design(circular: Boolean, code: DesignCode = DesignCode.ECP, heightM: Double = 3.0) =
        testCalculatorEngine().designColumn(
            width = 400.0, depth = 400.0, pu = 1500.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 360.0, code = code, isCircular = circular,
            clearHeight = heightM * 1000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )

    @Test
    fun `a circular column is refused by name, on every code`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val round = design(true, code)
            assertEquals("$code: the shape is the one entered", "CIRCULAR", round.columnType)
            val row = round.safetyChecks.firstOrNull { it.name == "Circular section" }
            assertNotNull("$code: the refusal is a row the page can print", row)
            assertTrue("$code: a check that did not run, not a pass", row!!.notAssessed)
            assertTrue(
                "$code: the reason names the missing capability: ${row.reason}",
                row.reason.orEmpty().contains("no circular P-M interaction")
            )
            assertFalse("$code: a refused design is not safe", round.isSafe)
            assertFalse("$code: and is not confirmed safe either", round.confirmedSafe)
            assertEquals("$code: no volume behind a refusal", 0.0, round.concreteVolume, 0.0)
            assertEquals("$code: no capacity behind a refusal", 0.0, round.axialCapacity, 0.0)
        }
    }

    @Test
    fun `a circular column is entered and refused with the reason, not designed as a square`() {
        val round = design(true)
        assertEquals("CIRCULAR", round.columnType)
        assertTrue("a circular section is not reported safe: nothing designed it", !round.isSafe)
        val refusal = round.safetyChecks.firstOrNull { it.name == "Circular section" }
        assertTrue("the refusal is a row on the result, not a silent zero: ${round.safetyChecks.map { it.name }}", refusal != null)
        assertTrue("and it is marked not assessed rather than failed", refusal!!.notAssessed)
        assertTrue(
            "the refusal names the reason a reader needs: ${refusal.reason}",
            refusal.reason.orEmpty().contains("no circular P-M interaction") &&
                refusal.reason.orEmpty().contains("Enter a rectangular section")
        )
        // Nothing that would have to be computed from a circular P-M interaction is reported.
        assertEquals("no axial capacity", 0.0, round.axialCapacity, 0.0)
        assertEquals("no moment capacity", 0.0, round.mxCapacity, 0.0)
        assertEquals("no required steel", 0.0, round.astRequiredMm2, 0.0)
        assertEquals("no volume", 0.0, round.concreteVolume, 0.0)
        assertTrue(
            "the curve says why it is empty: ${round.pmCurves.basis}",
            round.pmCurves.basis.contains("circular")
        )
    }

    @Test
    fun `a circular ACI column's slenderness uses the circle's radius of gyration`() {
        // D/4 = 75 mm for a 300 mm circle, against the rectangle's 300/sqrt(12) = 86.60: on a 1.80 m unbraced length
        // with k = 1.0 that is 24.0 against 20.8, and the band decides whether a second-order moment is applied at all.
        // The slenderness is computed for a circle even though the section is refused, and it is reported.
        val r = testCalculatorEngine().designColumn(
            width = 300.0, depth = 300.0, pu = 800.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.ACI, isCircular = true,
            clearHeight = 1800.0, bracing = ColumnBracing.Braced
        )
        assertEquals(1800.0 / 75.0, r.slenderness!!, 1e-6)
        assertTrue("the band follows the ratio", r.isSlender)
    }

    @Test
    fun `the square of the same width is a different column`() {
        val round = design(true)
        val square = design(false)
        assertEquals("RECTANGULAR", square.columnType)
        assertEquals(0.48, square.concreteVolume, 1e-6)
        // The difference is the refusal, not a pi/4 ratio: the square is priced on its own section and the circle is
        // priced at nothing, because nothing was designed for it. An earlier version of this assertion compared the
        // two volumes as pi/4, which only holds if the circle is designed - and it is not.
        assertEquals("the circle reports no volume at all", 0.0, round.concreteVolume, 0.0)
        assertTrue("the square is priced", square.concreteVolume > 0.0)
        assertTrue(
            "the circle is the smaller column, and its design is not the square's",
            round.concreteVolume < square.concreteVolume
        )
    }
}
