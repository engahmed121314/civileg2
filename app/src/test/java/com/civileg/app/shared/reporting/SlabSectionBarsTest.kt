// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.shared.reporting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bars a slab section draws, and when it owes the reader the note that they are indicative.
 *
 * The three expressions this replaced truncated the spaces and then capped the result at 12, 8 and 6, so the drawing
 * silently showed fewer bars than the run holds with nothing on the sheet saying so.
 */
class SlabSectionBarsTest {

    @Test
    fun `the run holds what the take-off rule says it holds`() {
        // 6.0 m at 150 mm: 40 spaces, 41 bars. 3.0 m at 160 mm: 18.75 spaces, 19 spaces, 20 bars.
        assertEquals(41, SlabSectionBars.held(6000.0, 150.0))
        assertEquals(20, SlabSectionBars.held(3000.0, 160.0))
    }

    @Test
    fun `a run that fits inside the limit is drawn whole and needs no note`() {
        // 1.2 m at 200 mm: 6 spaces, 7 bars, under the 12-bar limit.
        assertEquals(7, SlabSectionBars.drawn(1200.0, 200.0, SlabSectionBars.MAIN_LIMIT))
        assertFalse(SlabSectionBars.indicative(1200.0, 200.0, SlabSectionBars.MAIN_LIMIT))
    }

    @Test
    fun `a run above the limit is drawn at the limit and the drawing owes the note`() {
        assertEquals(12, SlabSectionBars.drawn(6000.0, 150.0, SlabSectionBars.MAIN_LIMIT))
        assertTrue(SlabSectionBars.indicative(6000.0, 150.0, SlabSectionBars.MAIN_LIMIT))
        assertEquals(8, SlabSectionBars.drawn(6000.0, 200.0, SlabSectionBars.DIST_LIMIT))
        assertEquals(6, SlabSectionBars.drawn(6000.0, 150.0, SlabSectionBars.TOP_LIMIT))
    }

    @Test
    fun `the boundary is not indicative when the run is exactly the limit`() {
        // 1.1 m at 100 mm: 11 spaces, 12 bars - exactly the limit, so nothing is hidden.
        assertEquals(12, SlabSectionBars.drawn(1100.0, 100.0, SlabSectionBars.MAIN_LIMIT))
        assertFalse(SlabSectionBars.indicative(1100.0, 100.0, SlabSectionBars.MAIN_LIMIT))
    }

    @Test
    fun `a run with no usable spacing keeps drawing a section and says it is indicative`() {
        assertEquals(SlabSectionBars.MAIN_LIMIT, SlabSectionBars.drawn(6000.0, 0.0, SlabSectionBars.MAIN_LIMIT))
        assertTrue(SlabSectionBars.indicative(6000.0, 0.0, SlabSectionBars.MAIN_LIMIT))
    }

    @Test
    fun `the note names the schedule and the take-off, so it cannot be read as a count`() {
        assertTrue(SlabSectionBars.INDICATIVE_NOTE.contains("Indicative"))
        assertTrue(SlabSectionBars.INDICATIVE_NOTE.contains("schedule"))
        assertTrue(SlabSectionBars.INDICATIVE_NOTE.contains("take-off"))
    }
}
