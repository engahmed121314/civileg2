// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SlabBarSpacingCeiling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three ceilings ECP 203 6-2-1-2-6 prints for a solid slab's bars, read from the items rather than from the app.
 *
 * The solid-slab page held every bar under one number, `min(3t, 200)`. That is item 4's flat 200 mm tightened by item
 * 5's 3t, and it is the right ceiling for a MAIN bar in a moment region. It is not item 7, which is written for the
 * distribution bars and prints five times the main pitch with at least four bars per metre - 250 mm on any main pitch
 * the page can produce, and never item 4's 200 mm.
 */
class SlabBarSpacingCeilingTest {

    @Test
    fun `item 4 holds a main bar at 200 mm flat, with no thickness term`() {
        listOf(80.0, 120.0, 150.0, 220.0, 300.0, 600.0).forEach { t ->
            val ceiling = SlabBarSpacingCeiling.mainBarsMomentRegion(t)
            assertEquals("t=$t", 200.0, ceiling.limitMm, 1e-9)
            assertEquals("t=$t", "200 mm", ceiling.governingTerm)
            assertEquals("t=$t", SlabBarSpacingCeiling.ITEM_4, ceiling.clause)
        }
    }

    @Test
    fun `item 5's 3t takes the main ceiling below 66-point-7 mm`() {
        // 3t = 180 under the flat 200: the thickness term is the one that decides.
        val thin = SlabBarSpacingCeiling.mainBarsMomentRegion(60.0)
        assertEquals(180.0, thin.limitMm, 1e-9)
        assertEquals("3t", thin.governingTerm)
        assertEquals(SlabBarSpacingCeiling.ITEM_5, thin.clause)
        // The crossover is exactly 200/3: there the flat term is the one printed.
        val crossover = SlabBarSpacingCeiling.mainBarsMomentRegion(200.0 / 3.0)
        assertEquals(200.0, crossover.limitMm, 1e-9)
        assertEquals(SlabBarSpacingCeiling.ITEM_4, crossover.clause)
        // A hair under it the 3t term governs.
        assertEquals(199.8, SlabBarSpacingCeiling.mainBarsMomentRegion(66.6).limitMm, 1e-9)
        assertEquals(SlabBarSpacingCeiling.ITEM_5, SlabBarSpacingCeiling.mainBarsMomentRegion(66.6).clause)
    }

    @Test
    fun `item 7 gives the distribution bars four bars per metre, not item 4's 200 mm`() {
        val ceiling = SlabBarSpacingCeiling.distribution(200.0)
        assertEquals(250.0, ceiling.limitMm, 1e-9)
        assertEquals("four bars per metre", ceiling.governingTerm)
        assertEquals(SlabBarSpacingCeiling.ITEM_7, ceiling.clause)
        // Five times a 200 mm main pitch is 1000 mm, so the count floor is what decides.
        assertEquals(250.0, SlabBarSpacingCeiling.distribution(1000.0).limitMm, 1e-9)
        // And it is not the main-bar ceiling: the two are different numbers on the same panel.
        assertTrue(
            "the distribution ceiling must not be item 4's 200 mm",
            SlabBarSpacingCeiling.distribution(200.0).limitMm > SlabBarSpacingCeiling.mainBarsMomentRegion(150.0).limitMm
        )
    }

    @Test
    fun `item 7's five-times term decides only on a main pitch under 50 mm`() {
        val tight = SlabBarSpacingCeiling.distribution(45.0)
        assertEquals(225.0, tight.limitMm, 1e-9)
        assertEquals("5 x the main spacing", tight.governingTerm)
        assertEquals(SlabBarSpacingCeiling.ITEM_7, tight.clause)
        // At the page's own 50 mm floor the two terms meet, and the count floor is the printed one.
        assertEquals(250.0, SlabBarSpacingCeiling.distribution(50.0).limitMm, 1e-9)
        assertEquals("four bars per metre", SlabBarSpacingCeiling.distribution(50.0).governingTerm)
    }

    @Test
    fun `item 5's support term is the looser 5t`() {
        assertEquals(750.0, SlabBarSpacingCeiling.bottomBarsAtSupport(150.0).limitMm, 1e-9)
        assertEquals("5t", SlabBarSpacingCeiling.bottomBarsAtSupport(150.0).governingTerm)
        assertEquals(SlabBarSpacingCeiling.ITEM_5, SlabBarSpacingCeiling.bottomBarsAtSupport(150.0).clause)
        assertTrue(
            "the support region is the looser of the two item-5 terms",
            SlabBarSpacingCeiling.bottomBarsAtSupport(150.0).limitMm >
                SlabBarSpacingCeiling.mainBarsMomentRegion(150.0).limitMm
        )
    }

    @Test
    fun `the notes cite the item that decided, with no edition year and no page`() {
        val main = SlabBarSpacingCeiling.mainBarsNote(12, 200.0, 150.0, arabic = false)
        assertTrue(main, main.contains("ECP 203 6-2-1-2-6 item 4"))
        assertTrue(main, main.contains("200 mm"))
        // The term, not only the clause: a reader checks the pitch against the item without the app's source.
        assertTrue(main, main.contains("the term that decided it is the largest spacing between main bars in a moment region"))
        val thin = SlabBarSpacingCeiling.mainBarsNote(12, 180.0, 60.0, arabic = false)
        assertTrue(thin, thin.contains("ECP 203 6-2-1-2-6 item 5"))
        assertTrue(thin, thin.contains("the term that decided it is three times the slab thickness"))
        val dist = SlabBarSpacingCeiling.distributionNote(12, 250.0, 200.0, arabic = false)
        assertTrue(dist, dist.contains("ECP 203 6-2-1-2-6 item 7"))
        assertTrue(dist, dist.contains("250"))
        assertTrue(dist, dist.contains("the term that decided it is four bars per metre"))
        assertTrue(dist, dist.contains("five times the main pitch is 1000 mm"))
        listOf(main, thin, dist).forEach { text ->
            listOf("2025", "2018", "2014", "p.", "page", "printed", "edition").forEach { banned ->
                assertFalse("carries '$banned': $text", text.contains(banned, ignoreCase = true))
            }
        }
    }

    @Test
    fun `the ceiling refuses without the dimension it is written against`() {
        var threw = false
        try {
            SlabBarSpacingCeiling.mainBarsMomentRegion(0.0)
        } catch (e: IllegalArgumentException) {
            threw = true
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("thickness"))
        }
        assertTrue("3t cannot be computed without t", threw)
        threw = false
        try {
            SlabBarSpacingCeiling.distribution(Double.NaN)
        } catch (e: IllegalArgumentException) {
            threw = true
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("main spacing"))
        }
        assertTrue("five times the main spacing cannot be computed without it", threw)
    }
}
