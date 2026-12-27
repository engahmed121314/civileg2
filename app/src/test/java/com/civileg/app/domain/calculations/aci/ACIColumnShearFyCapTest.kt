// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI column ties are designed with fyt = min(fy, 420) MPa. The 420 MPa limit is printed in SBC 304-CR-18
 * Table 20.2.2.4a and ECP 203-2025 clause 4-2-2-1-6-1 item (هـ), and capping can only reduce the capacity credited.
 *
 * The assertions are contracts, not pinned outputs: the credited capacity is rebuilt from the result's own phiVc,
 * providedAsvPerS and d at 420 MPa, so any credited yield above 420 fails the test without naming a number the
 * engine printed.
 */
class ACIColumnShearFyCapTest {

    private val column = ACIColumn()
    private val phi = 0.75
    private val width = 400.0
    private val depth = 400.0
    private val fcu = 30.0
    private val cover = 40.0
    private val vu = 250.0

    private fun design(fy: Double) = column.calculateShearDesign(vu, width, depth, fcu, fy, cover)

    @Test
    fun steelAboveTheLimitIsCreditedAtTheLimit() {
        val atTheLimit = design(420.0)
        val entered = design(500.0)
        assertEquals(atTheLimit.phiVc, entered.phiVc, 1e-9)
        assertEquals(atTheLimit.designAsvPerS, entered.designAsvPerS, 1e-9)
        assertEquals(atTheLimit.providedAsvPerS, entered.providedAsvPerS, 1e-9)
        assertEquals(atTheLimit.utilizationRatio, entered.utilizationRatio, 1e-9)
        assertEquals(atTheLimit.isSafe, entered.isSafe)
    }

    @Test
    fun creditedCapacityUsesTheCappedYieldAndNotTheEnteredOne() {
        val r = design(500.0)
        // d is the distance to the centroid of the bar, not to the cover: h less the cover and half the Dia 20 bar this
        // call leaves as the default, so 400 - 40 - 10 = 350 mm. Rebuilding the capacity with the old 360 mm made the
        // two sides of this assertion describe different sections, which is what moved the number, not the note text.
        val d = depth - cover - 20.0 / 2.0
        val creditedAt420 = r.phiVc + phi * 420.0 * r.providedAsvPerS * d / 1000.0
        assertEquals(vu / creditedAt420, r.utilizationRatio, 1e-9)
    }

    @Test
    fun belowTheLimitTheEnteredYieldStillGoverns() {
        // 280 MPa is under the cap, so the steel the design needs must follow it: a lower fyt carries less shear per
        // square millimetre, so more area per spacing is required for the same demand. This is what makes the equality
        // at 420 and 500 a cap rather than the engine ignoring fy.
        //
        // Utilization is the wrong proxy for it, and it took a depth change to show why: once the selected spacing is
        // free - no 100 mm cap binding - the loop picks asv/(required asv/s) with no rounding, so capacity lands on Vu
        // exactly and BOTH cases report 1.0. On master the 420 case happened to hit the 100 mm spacing cap, which is
        // the only reason the comparison had a difference to find; it was measuring the cap, not the yield.
        val at280 = design(280.0)
        val at420 = design(420.0)
        assertTrue(
            "280 MPa must need more steel per spacing than 420: ${at280.designAsvPerS} vs ${at420.designAsvPerS} mm2/mm",
            at280.designAsvPerS > at420.designAsvPerS + 1e-9
        )
        assertTrue(
            "and the provided steel follows the required one: ${at280.providedAsvPerS} vs ${at420.providedAsvPerS} mm2/mm",
            at280.providedAsvPerS > at420.providedAsvPerS + 1e-9
        )
    }

    @Test
    fun theNoteNamesTheCapAndKeepsTheEnteredYieldVisible() {
        val entered = design(500.0)
        val note = entered.codeNotes.firstOrNull { it.contains("fyt = 420") }
        assertTrue("a column designed above the cap has to say so on the page", note != null)
        assertTrue("the note has to keep the engineer's own fy visible", note!!.contains("500"))
        assertFalse(
            "a column at or below the cap carries no cap note",
            design(420.0).codeNotes.any { it.contains("fyt = 420") }
        )
    }
}
