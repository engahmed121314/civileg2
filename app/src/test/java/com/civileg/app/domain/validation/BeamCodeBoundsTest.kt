// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.validation

import com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page's bounds, held to the census and to nothing else.
 *
 * These tests are the reason the page can print a clause beside a field: if a number in [BeamCodeBounds] is not the
 * one the census records, the page is putting a citation on a limit that does not match it, which is worse than
 * showing no limit at all.
 *
 * They also hold the two rules that decide what a row may carry: no edition year in front of a clause, and no
 * reference page number in the app at all. A row that grows either one fails here rather than in the guard that
 * scans the whole repo.
 */
class BeamCodeBoundsTest {

    @Test
    fun `fcu carries the reinforced-concrete floor and the ceiling with their clause`() {
        val fcu = BeamCodeBounds.FCU
        assertEquals(20.0, fcu.min!!, 0.0)
        assertEquals(60.0, fcu.max!!, 0.0)
        assertEquals("2-3-2-1-2", fcu.clause)
        assertEquals("ECP 203", fcu.code)
    }

    @Test
    fun `fy carries the span of the seven printed grades with its clause`() {
        val fy = BeamCodeBounds.FY
        assertEquals(240.0, fy.min!!, 0.0)
        assertEquals(700.0, fy.max!!, 0.0)
        assertEquals("2-5-2-1", fy.clause)
    }

    @Test
    fun `a row names no edition year, which no screen prints`() {
        val year = Regex("\\b(?:19|20)\\d{2}\\b")
        listOf(BeamCodeBounds.FCU, BeamCodeBounds.FY).forEach { bound ->
            assertEquals("the code is named without a year", "ECP 203", bound.code)
            assertFalse("${bound.fieldId} names a year", year.containsMatchIn(bound.code))
            assertFalse("${bound.fieldId} names a year in its clause", year.containsMatchIn(bound.clause))
        }
    }

    @Test
    fun `a value outside the bound is outside, the limit itself is inside`() {
        val fcu = BeamCodeBounds.FCU
        assertTrue("19 is below the reinforced floor of 20", fcu.isOutside(19.0))
        assertFalse("20 is the floor and is allowed", fcu.isOutside(20.0))
        assertFalse("60 is the ceiling and is allowed", fcu.isOutside(60.0))
        assertTrue("61 is above the ceiling of 60", fcu.isOutside(61.0))
    }

    @Test
    fun `the seven grade chips sit inside the fy bound the same control prints`() {
        val fy = BeamCodeBounds.FY
        assertEquals(7, ECP2025FlexureLimits.PRINTED_GRADES.size)
        ECP2025FlexureLimits.PRINTED_GRADES.forEach { grade ->
            assertFalse("printed grade $grade is outside the fy bound the page shows", fy.isOutside(grade))
        }
    }

    @Test
    fun `a field the census does not bound has no bound, so the page keeps it free`() {
        listOf("width", "height", "span", "deadLoad", "liveLoad", "barDiameter").forEach { id ->
            assertNull("$id is not a census row and must not be given a limit", BeamCodeBounds.ecpBound(id))
        }
    }

    @Test
    fun `the two census rows are reachable by the field id the page uses`() {
        assertEquals(BeamCodeBounds.FCU, BeamCodeBounds.ecpBound("fcu"))
        assertEquals(BeamCodeBounds.FY, BeamCodeBounds.ecpBound("fy"))
    }
}
