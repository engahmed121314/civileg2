package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * SBC 304 Appendix B Method 1, against TABLE B1 as printed.
 *
 * The worked panel is 4.0 m x 5.0 m, m = 0.8, w = 10 kN/m2, all four edges continuous (Case 1, no discontinuous
 * edge). Table B1 at m = 0.8 reads 0.048 and 0.036 for the short span and 0.033 and 0.025 for the long span, and
 * B.2.5 makes M = C w S^2 with S = 4.0 m, so w S^2 = 160 kN and:
 *
 *   middle strip M- short = 0.048 x 160 = 7.68 kN.m/m
 *   middle strip M+ short = 0.036 x 160 = 5.76 kN.m/m
 *   middle strip M- long  = 0.033 x 160 = 5.28 kN.m/m
 *   middle strip M+ long  = 0.025 x 160 = 4.00 kN.m/m
 *   column strip is two-thirds of each (B.2.5.1): 5.12, 3.84, 3.52, 2.6667 kN.m/m
 *
 * The coefficient ladder this replaces read 0.070 for ly/lx = 1.25 and designed 0.070 x 160 = 11.20 kN.m/m for the
 * short positive strip, a coefficient that appears nowhere in TABLE B1, so the first test fails on it.
 */
class SbcTwoWayMethodOneTest {

    private fun allEdges(e: EdgeCondition) = SlabSupportConditions(e, e, e, e)

    private fun design(
        lxM: Double = 4.0,
        lyM: Double = 5.0,
        edges: SlabSupportConditions = allEdges(EdgeCondition.CONTINUOUS)
    ) = SBCSlab().designTwoWaySlab(
        fcu = 30.0,
        fy = 420.0,
        slabThickness = 160.0,
        shortSpan = lxM * 1000.0,
        longSpan = lyM * 1000.0,
        supportConditions = edges,
        totalLoad = 10.0,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test fun interiorPanelReadsTableB1AtItsOwnColumnAndCase() {
        val r = design()
        assertEquals("Case 1 at m = 0.8: the middle-strip positive short moment is 0.036 x 10 x 4^2 = 5.76 kN.m/m; the old ladder's 0.070 gives 11.20.",
            5.76, r.middleStripMomentShort ?: Double.NaN, 1e-6)
        assertEquals("Case 1 at m = 0.8: the long-span coefficient is the table's single long-span column, 0.025, read at S = 4.0 m, so 4.00 kN.m/m.",
            4.00, r.middleStripMomentLong ?: Double.NaN, 1e-6)
        assertEquals("The moment the page prints for the short direction is the one the strip was designed for.", 5.76, r.designedMomentShort ?: Double.NaN, 1e-6)
        assertEquals("The moment the page prints for the long direction is the one the strip was designed for, not the coefficient times the long span (0.025 x 10 x 5^2 = 6.25).",
            4.00, r.designedMomentLong ?: Double.NaN, 1e-6)
        assertEquals("The coefficients the page reports are Table B1's cells for Case 1 at m = 0.8.", 0.048, r.momentCoefficients.negativeShort, 1e-9)
        assertEquals(0.036, r.momentCoefficients.positiveShort, 1e-9)
        assertEquals(0.033, r.momentCoefficients.negativeLong, 1e-9)
        assertEquals(0.025, r.momentCoefficients.positiveLong, 1e-9)
    }

    @Test fun columnStripIsTwoThirdsOfTheMiddleStripInBothDirections() {
        val r = design()
        assertEquals("B.2.5.1: the column strip's positive short moment is two-thirds of the middle strip's 5.76 = 3.84.",
            3.84, r.columnStripMomentShort ?: Double.NaN, 1e-6)
        assertEquals("B.2.5.1: the column strip's positive long moment is two-thirds of the middle strip's 4.00 = 2.6667.",
            2.0 / 3.0 * 4.00, r.columnStripMomentLong ?: Double.NaN, 1e-6)
        assertEquals("The column strip is two-thirds of the middle strip and not a second design of its own.",
            (r.middleStripMomentShort ?: 0.0) * 2.0 / 3.0, r.columnStripMomentShort ?: Double.NaN, 1e-9)
    }

    @Test fun aRatioBetweenTwoPrintedColumnsReadsTheNextLowerColumn() {
        // m = 0.83 is between the printed 0.9 and 0.8 columns; the table prints no interpolation rule, so 0.8 is read.
        val r = design(lxM = 4.15, lyM = 5.0)
        assertEquals("m = 0.83 reads the printed column at m = 0.8, whose Case 1 short positive cell is 0.036.", 0.036, r.momentCoefficients.positiveShort, 1e-9)
        assertEquals("m = 0.83 reads the printed column at m = 0.8, whose Case 1 short negative cell is 0.048.", 0.048, r.momentCoefficients.negativeShort, 1e-9)
        assertTrue("The note names the column it read and says the table prints no interpolation rule.",
            (r.momentBasis).any { it.contains("next lower printed column") })
    }

    @Test fun fourSimplySupportedEdgesIsCaseFiveAndPrintsNoContinuousEdgeMoment() {
        val r = design(edges = allEdges(EdgeCondition.SIMPLY_SUPPORTED))
        // Case 5 at m = 0.8: positive 0.064, discontinuous negative 0.043, no continuous edge.
        assertEquals("Case 5 at m = 0.8 prints a positive coefficient of 0.064 and no continuous edge.", 0.064, r.momentCoefficients.positiveShort, 1e-9)
        assertEquals("Case 5's negative moment is the discontinuous-edge cell, 0.043.", 0.043, r.momentCoefficients.negativeShort, 1e-9)
        assertEquals("Case 5's short positive middle-strip moment is 0.064 x 160 = 10.24 kN.m/m.", 10.24, r.middleStripMomentShort ?: Double.NaN, 1e-6)
    }

    @Test fun aFreeEdgeIsRefusedWithTheClauseAndTheRoute() {
        val supports = SlabSupportConditions(EdgeCondition.FREE, EdgeCondition.CONTINUOUS, EdgeCondition.CONTINUOUS, EdgeCondition.CONTINUOUS)
        try {
            design(edges = supports)
            fail("A free edge is outside B.2.2's scope and must be refused, not designed with a coefficient.")
        } catch (e: IllegalArgumentException) {
            val msg = e.message.orEmpty()
            assertTrue("The refusal quotes B.2.2 in its own words about all four sides being supported: $msg", msg.contains("supported on all four sides by walls or beams"))
            assertTrue("The refusal gives the route a user can take: the Cantilever or the One-Way slab.", msg.contains("Cantilever") && msg.contains("One-Way"))
        }
    }

    @Test fun aRatioBelowTheLowestPrintedColumnIsRefusedRatherThanRead() {
        try {
            design(lxM = 2.25, lyM = 5.0) // m = 0.45
            fail("Table B1's lowest printed column is 0.5; m = 0.45 has no coefficients and must be refused.")
        } catch (e: IllegalArgumentException) {
            val msg = e.message.orEmpty()
            assertTrue("The refusal names the lowest printed column and the table: $msg", msg.contains("0.5") && msg.contains("Table B1"))
            assertTrue("The refusal gives the route: a One-Way slab across the short span.", msg.contains("One-Way"))
        }
    }

    // The two notes that used to fail silently: .format bound to the last literal of a concatenation, so their
    // numbers landed in the wrong slots and nothing threw. These assertions are on the printed text, so a slot
    // that shifts again is a failure rather than a plausible-looking line.
    @Test fun theMethodNotesPrintTheHandCalculatedNumbersInTheirOwnSlots() {
        val r = design()
        val shortNotes = r.shortDirection.codeNotes.joinToString("\n")
        assertTrue("The case note prints the ratio and the printed column it read: $shortNotes",
            shortNotes.contains("m = lx/ly = 4/5 = 0.800, read at the printed column m = 0.8."))
        assertTrue("The S note prints w = 10.000 kN/m2, not the span in the load's slot: $shortNotes",
            shortNotes.contains("w = 10.000 kN/m2."))
        assertTrue("The short-span note prints its own moment in its own slot: $shortNotes",
            shortNotes.contains("middle-strip M+ = 0.036 x 10.000 x 4.000^2 = 5.760 kN.m/m"))
        assertTrue("The column strip is printed beside the middle strip with its two-thirds value: $shortNotes",
            shortNotes.contains("column strip M+ = 3.840, M- = 5.120 kN.m/m"))
        val longNotes = r.longDirection.codeNotes.joinToString("\n")
        assertTrue("The long direction carries the long-span note and its own moment: $longNotes",
            longNotes.contains("middle-strip M+ = 4.000 kN.m/m"))
    }
}
