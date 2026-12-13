package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Boundary fixtures for [CombinedFootingWidthSupport].
 *
 * Every number here is hand-computed from the geometry, not read back from an engine: with a column c and an
 * effective depth d, the side margin is (width - c) / 2, so the width at which the margin is exactly d/2 is c + d.
 * For a 500 mm column and d = 415 mm that is 915 mm, and 865 mm leaves 182.5 mm a side against the 207.5 mm the
 * section needs. The tests pin the boundary from both sides so a change of direction cannot pass unnoticed.
 */
class CombinedFootingWidthSupportTest {

    private val d = 415.0        // mm, effective depth used by the hand numbers below
    private val c500 = 500.0     // mm
    private val c400 = 400.0     // mm

    @Test
    fun exactlyColumnPlusDepthIsSupported() {
        // 500 + 415 = 915, margin 207.5 = d/2 exactly: the section closes, so this side of the boundary passes.
        val v = CombinedFootingWidthSupport.assess(915.0, c500, c400, d)
        assertTrue(v is CombinedFootingWidthSupport.Verdict.Supported)
        assertNull(v.refusal)
    }

    @Test
    fun fiftyMillimetresBelowTheBoundaryIsRefused() {
        // 865 mm leaves 182.5 mm a side where 207.5 mm is needed.
        val v = CombinedFootingWidthSupport.assess(865.0, c500, c400, d)
        assertTrue(v is CombinedFootingWidthSupport.Verdict.PerimeterClippedBySideEdge)
        v as CombinedFootingWidthSupport.Verdict.PerimeterClippedBySideEdge
        assertEquals(915.0, v.neededWidthMm, 1e-9)
        assertEquals(500.0, v.columnWidthMm, 1e-9)
        assertEquals(865.0, v.footingWidthMm, 1e-9)
    }

    @Test
    fun oneMillimetreBelowTheBoundaryIsRefused() {
        // No tolerance: 914.999 leaves 207.4995 mm a side against 207.5 mm.
        val v = CombinedFootingWidthSupport.assess(914.999, c500, c400, d)
        assertTrue(v is CombinedFootingWidthSupport.Verdict.PerimeterClippedBySideEdge)
    }

    @Test
    fun narrowerThanItsColumnIsNotContainedEvenThoughItIsAlsoClipped() {
        // 499 mm under a 500 mm column: the containment statement is the one that must be printed.
        val v = CombinedFootingWidthSupport.assess(499.0, c500, c400, d)
        assertTrue(v is CombinedFootingWidthSupport.Verdict.ColumnNotContained)
        v as CombinedFootingWidthSupport.Verdict.ColumnNotContained
        assertEquals(500.0, v.columnWidthMm, 1e-9)
    }

    @Test
    fun theWiderColumnSetsTheBoundary() {
        // Column 2 is the wider one here, so the refusal must name it and the boundary must follow it: 500 + 415.
        val supported = CombinedFootingWidthSupport.assess(915.0, c400, c500, d)
        assertTrue(supported is CombinedFootingWidthSupport.Verdict.Supported)
        val refused = CombinedFootingWidthSupport.assess(880.0, c400, c500, d)
        assertTrue(refused is CombinedFootingWidthSupport.Verdict.PerimeterClippedBySideEdge)
        assertEquals("Column 2", (refused as CombinedFootingWidthSupport.Verdict.PerimeterClippedBySideEdge).columnLabel)
    }

    @Test
    fun theRowWorkedCaseIsRefused() {
        // The row's worked case: a 500 mm column, a 850 mm wide footing and d = 515 mm. Margin 175 mm a side
        // against 257.5 mm needed, so 850 < 500 + 515 = 1015.
        val v = CombinedFootingWidthSupport.assess(850.0, 500.0, 400.0, 515.0)
        assertTrue(v is CombinedFootingWidthSupport.Verdict.PerimeterClippedBySideEdge)
        assertEquals(1015.0, (v as CombinedFootingWidthSupport.Verdict.PerimeterClippedBySideEdge).neededWidthMm, 1e-9)
    }

    @Test
    fun theRefusalCarriesBothWidthsAndTheMarginItHas() {
        val v = CombinedFootingWidthSupport.assess(865.0, c500, c400, d) as
            CombinedFootingWidthSupport.Verdict.PerimeterClippedBySideEdge
        val text = v.refusal ?: ""
        assertTrue(text.contains("865"))
        assertTrue(text.contains("915"))
        assertTrue(text.contains("183"))   // the margin it has, (865 - 500) / 2 = 182.5, printed at %.0f
        assertTrue(text.contains("208"))   // d/2 = 207.5, printed at %.0f
    }

    @Test
    fun neededWidthIsTheColumnPlusTheDepth() {
        assertEquals(915.0, CombinedFootingWidthSupport.neededWidthMm(500.0, 415.0), 1e-9)
        assertEquals(1015.0, CombinedFootingWidthSupport.neededWidthMm(500.0, 515.0), 1e-9)
    }
}
