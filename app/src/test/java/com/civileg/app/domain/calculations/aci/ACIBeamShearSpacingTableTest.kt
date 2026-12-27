// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The maximum stirrup spacing a nonprestressed ACI beam is allowed.
 *
 * The table has two rows and they are selected by Vs against 0.33 sqrt(f'c) bw d: the lesser of d/2 and 600 mm
 * below that threshold, the lesser of d/4 and 300 mm above it. These tests are written against that table, so the
 * expected value is the table's own expression, never a number read back from the engine.
 *
 * The d/2 row is where the engine used to be wrong: it applied a flat 300 mm ceiling on top of the row, which only
 * shows on sections deeper than 600 mm, because below that d/2 is already 300 or less.
 */
class ACIBeamShearSpacingTableTest {

    private val beam = ACIBeam()

    private fun spacing(fcu: Double, fy: Double, width: Double, d: Double, vuKn: Double): Double =
        beam.calculateShearReinforcement(
            fcu = fcu,
            fy = fy,
            width = width,
            effectiveDepth = d,
            designShear = vuKn,
            axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        ).stirrupSpacing

    @Test
    fun rowOne_allowsHalfTheEffectiveDepthWhereThatIsUnder600() {
        // d/2 = 575 mm governs; the minimum-steel spacing required by strength is wider still, so the table's
        // limit is what decides. A flat 300 mm ceiling returns 300 here.
        val d = 1150.0
        val tableLimit = minOf(d / 2.0, 600.0)
        assertEquals(tableLimit, spacing(30.0, 420.0, 300.0, d, 200.0), 1e-6)
        assertTrue("the d/2 row must not be capped at 300 mm", tableLimit > 300.0)
    }

    @Test
    fun rowOne_stopsAt600OnDeepSections() {
        // d/2 = 700 mm exceeds the table's 600 mm ceiling, so 600 governs.
        val d = 1400.0
        val tableLimit = minOf(d / 2.0, 600.0)
        assertEquals(600.0, tableLimit, 1e-6)
        assertEquals(tableLimit, spacing(30.0, 420.0, 300.0, d, 240.0), 1e-6)
    }

    @Test
    fun rowTwo_halvesTheLimitAboveTheVsThreshold() {
        val d = 1150.0
        val result = beam.calculateShearReinforcement(
            fcu = 30.0,
            fy = 420.0,
            width = 300.0,
            effectiveDepth = d,
            designShear = 900.0,
            axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue(result.stirrupSpacing <= minOf(d / 4.0, 300.0) + 1e-6)
        assertTrue(result.stirrupSpacing >= 50.0)
    }

    @Test
    fun shallowSectionsAreUnaffected() {
        // d = 400 mm: d/2 = 200 mm is already below 300, so this reading was right before the fix and must stay.
        val d = 400.0
        assertEquals(minOf(d / 2.0, 600.0), spacing(30.0, 420.0, 250.0, d, 60.0), 1e-6)
    }
}
