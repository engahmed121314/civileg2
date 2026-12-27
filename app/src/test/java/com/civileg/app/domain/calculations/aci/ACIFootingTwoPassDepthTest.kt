// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.calculations.base.FootingDesignResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The effective depth of a footing is h less the cover and half a bar, and the bar is not known until the steel is
 * designed from the moments. The engine used to take half a Dia 20 bar for every footing and check the shear and
 * punching capacities on it, then print a note saying the checks had been run on a bar the design might not place.
 *
 * It now runs the d-dependent part twice: once at a stand-in half-bar to find the bar, once at that bar's half, and
 * the second pass is the result. These tests hold the two properties that makes true - d is the bar that is placed,
 * and the steel reported is the steel that d gives - and show that d and the capacity move with the bar.
 */
class ACIFootingTwoPassDepthTest {

    private val depth = 800.0
    private val column = 400.0
    private val cover = FootingCover.ACI_DEFAULT_MM
    private val fcu = 30.0
    private val fy = 420.0
    private val sbc = 300.0

    private fun design(axial: Double): FootingDesignResult = ACIFooting().designIsolatedFooting(
        fcu = fcu, fy = fy, columnWidth = column, columnDepth = column, axialLoad = axial,
        momentX = 0.0, momentY = 0.0, soilBearingCapacity = sbc, footingDepth = depth,
        loadCombination = LoadCombination.DEAD_LIVE, serviceAxialLoad = axial / 1.4
    )

    /** Loads chosen to walk the bar selection from the smallest diameter it offers to the largest. */
    private val sweep = listOf(150.0, 300.0, 500.0, 700.0, 900.0, 1200.0, 1600.0, 2000.0, 2500.0, 3000.0)

    @Test
    fun `d is h less the cover and half the bar the design places`() {
        for (axial in sweep) {
            val r = design(axial)
            val d = r.effectiveDepthMm
            assertNotNull("the engine states its effective depth at ${axial.toInt()} kN", d)
            assertEquals(
                "d follows the placed bar (Dia ${r.reinforcement.barDiameter}) at ${axial.toInt()} kN",
                depth - cover - r.reinforcement.barDiameter / 2.0, d!!, 1e-6
            )
        }
    }

    @Test
    fun `the depth is the bar placed, not the stand-in`() {
        // What the sweep showed on the way here, and the reason this test is written this way: on an ordinary pad the
        // minimum steel governs and the engine picks the same bar whatever the load, so a test that waits for two
        // different bar sizes waits forever. The correction the two-pass makes is still real and still on every
        // footing - the stand-in assumed half a Dia 20 bar, and the bar placed is smaller, so d was short by the
        // difference. This asserts that difference directly instead of hoping the bar moves.
        var corrected = 0
        for (axial in sweep) {
            val r = design(axial)
            val d = r.effectiveDepthMm!!
            val placed = r.reinforcement.barDiameter
            val standIn = depth - cover - 10.0
            assertEquals("d is the placed bar's depth", depth - cover - placed / 2.0, d, 1e-6)
            if (placed != 20.0) {
                corrected++
                assertTrue(
                    "d = $d has to differ from the stand-in's $standIn when the bar placed is Dia $placed",
                    kotlin.math.abs(d - standIn) > 1e-9
                )
                assertEquals("and by half the bar difference", (20.0 - placed) / 2.0, d - standIn, 1e-9)
            }
        }
        assertTrue("the sweep has to meet a bar that is not Dia 20", corrected > 0)
    }

    @Test
    fun `the punching capacity is the capacity at the depth reported`() {
        // The capacity has to belong to the d the result states, not to the stand-in. Recomputed here from the
        // clause's three expressions with the section the engine used; a capacity computed on any other depth
        // misses this by the ratio of the two.
        var checked = 0
        for (axial in sweep) {
            val r = design(axial)
            val check = r.punchingShearCheck
            if (!check.assessed) continue
            val d = r.effectiveDepthMm!!
            val b0 = 2.0 * (column + column + 2.0 * d)
            val rootFc = kotlin.math.sqrt(fcu)
            val vc = minOf(
                0.33 * rootFc,
                0.17 * (1.0 + 2.0 / 1.0) * rootFc,
                0.083 * (2.0 + 40.0 * d / b0) * rootFc
            )
            val expected = 0.75 * vc * b0 * d / 1000.0
            assertEquals(
                "punching capacity at ${axial.toInt()} kN is the capacity of d = $d mm",
                expected, check.shearCapacity, 1.0
            )
            checked++
        }
        assertTrue("no load in the sweep produced an assessed punching check", checked > 0)
    }

    @Test
    fun `the reported steel is the steel its own depth gives`() {
        for (axial in listOf(700.0, 1200.0, 2000.0)) {
            val r = design(axial)
            val d = r.effectiveDepthMm!!
            val qFactored = axial / (r.requiredWidth * r.requiredLength / 1e6)
            val cantX = (r.requiredWidth - column) / 2.0 / 1000.0
            val muX = qFactored * (r.requiredLength / 1000.0) * cantX * cantX / 2.0
            val again = ACIFooting().flexurePerMeter(
                fcu = fcu, fy = fy, footingDepth = depth, effectiveDepth = d,
                designMoment = muX / (r.requiredLength / 1000.0), direction = FootingDirection.SHORT
            )
            val reported = r.reinforcementAlongWidth!!
            assertEquals(
                "the steel reported is the steel d = $d gives, at ${axial.toInt()} kN",
                again.astRequired, reported.astRequired, 1e-6
            )
            assertEquals(
                "and the same bar comes out of it",
                again.barDiameter, reported.barDiameter, 1e-9
            )
        }
    }

    @Test
    fun `the page states which bar each pass picked`() {
        val notes = design(1200.0).codeNotes.joinToString(" | ")
        assertTrue("pass 1 is named with the bar it picked: $notes", notes.contains("Pass 1 assumed a"))
        assertTrue("pass 2 is named with the bar it picked: $notes", notes.contains("pass 2 took that bar's half"))
        assertTrue(
            "and the note says which pass is reported",
            notes.contains("the two passes agree") || notes.contains("The second pass is reported")
        )
    }
}
