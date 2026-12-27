// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand-calculation checks for the inclined column statics. Every expected number below is worked out on paper
 * from the geometry (3-4-5 triangle: sin = 0.6, cos = 0.8) and does not come from the code under test.
 */
class InclinedColumnStaticsTest {
    private val eps = 1e-9

    @Test fun geometry_345_triangle() {
        val g = InclinedGeometry(4.0, 3.0, LeanDirection.WITH_H)
        assertEquals(5.0, g.axisLengthM, eps)
        assertEquals(0.6, g.sinTheta, eps)
        assertEquals(0.8, g.cosTheta, eps)
        assertEquals(36.8698976458, g.thetaDeg, 1e-6)
    }

    @Test fun vertical_column_reduces_to_the_usual_column() {
        val g = InclinedGeometry(3.0, 0.0, LeanDirection.WITH_H)
        // Mb + Mt = h H = 60
        val a = InclinedActions(nvKn = 500.0, hKn = 20.0, mtKnM = 20.0, mbKnM = 40.0)
        val r = InclinedColumnStatics.resolve(g, a)
        assertEquals(500.0, r.base.axialKn, eps); assertEquals(500.0, r.top.axialKn, eps)
        assertEquals(20.0, r.base.shearKn, eps); assertEquals(20.0, r.top.shearKn, eps)
        assertEquals(-40.0, r.base.momentKnM, eps); assertEquals(20.0, r.top.momentKnM, eps)
        assertTrue(r.staticsConsistent)
    }

    @Test fun pin_ended_column_under_vertical_load_has_no_shear_and_axial_nv_over_cos() {
        // With no moments and V = 0 the thrust is H = -s Nv tan(theta) = -400 * 0.75 = -300.
        val g = InclinedGeometry(4.0, 3.0, LeanDirection.WITH_H)
        val a = InclinedActions(nvKn = 400.0, hKn = -300.0, mtKnM = 0.0, mbKnM = 0.0)
        val r = InclinedColumnStatics.resolve(g, a)
        assertEquals(0.0, r.maxShearKn, 1e-9)
        assertEquals(500.0, r.base.axialKn, 1e-9)       // Nv / cos(theta) = 400 / 0.8
        assertEquals(0.0, r.maxMomentKnM, 1e-9)
        assertTrue(r.staticsConsistent)
    }

    @Test fun lean_with_H_hand_numbers() {
        val g = InclinedGeometry(4.0, 3.0, LeanDirection.WITH_H)
        // V = H cos + Nv sin = 100*0.8 + 400*0.6 = 320; N = Nv cos - H sin = 320 - 60 = 260.
        // Mb + Mt = ex Nv + h H = 3*400 + 4*100 = 1600 -> Mb = 600, Mt = 1000. M(x) = -Mb + V x, M(5) = -600 + 1600 = 1000.
        val a = InclinedActions(nvKn = 400.0, hKn = 100.0, mtKnM = 1000.0, mbKnM = 600.0)
        val r = InclinedColumnStatics.resolve(g, a)
        assertEquals(260.0, r.base.axialKn, 1e-9)
        assertEquals(320.0, r.base.shearKn, 1e-9)
        assertEquals(320.0, r.maxShearKn, 1e-9)
        assertEquals(-600.0, r.base.momentKnM, 1e-9)
        assertEquals(1000.0, r.top.momentKnM, 1e-9)
        assertTrue(r.staticsConsistent)
    }

    @Test fun lean_against_H_hand_numbers() {
        val g = InclinedGeometry(4.0, 3.0, LeanDirection.AGAINST_H)
        // s = -1: V = 80 - 240 = -160; N = 320 + 60 = 380. Mb + Mt = (-3)(400) + 400 = -800.
        val a = InclinedActions(nvKn = 400.0, hKn = 100.0, mtKnM = -500.0, mbKnM = -300.0)
        val r = InclinedColumnStatics.resolve(g, a)
        assertEquals(380.0, r.base.axialKn, 1e-9)
        assertEquals(-160.0, r.base.shearKn, 1e-9)
        assertEquals(300.0, r.base.momentKnM, 1e-9)   // -Mb
        assertEquals(-500.0, r.top.momentKnM, 1e-9)
        assertTrue(r.staticsConsistent)
    }

    @Test fun lean_direction_changes_the_shear_the_page_must_not_guess() {
        val up = InclinedColumnStatics.sectionAt(
            InclinedGeometry(4.0, 3.0, LeanDirection.WITH_H), InclinedActions(400.0, 100.0, 0.0, 0.0), 0.0)
        val dn = InclinedColumnStatics.sectionAt(
            InclinedGeometry(4.0, 3.0, LeanDirection.AGAINST_H), InclinedActions(400.0, 100.0, 0.0, 0.0), 0.0)
        assertEquals(320.0, Math.abs(up.shearKn), 1e-9)
        assertEquals(160.0, Math.abs(dn.shearKn), 1e-9)
    }

    @Test fun inconsistent_end_moments_are_flagged() {
        val g = InclinedGeometry(4.0, 3.0, LeanDirection.WITH_H)
        val a = InclinedActions(nvKn = 400.0, hKn = 100.0, mtKnM = 900.0, mbKnM = 600.0)
        val r = InclinedColumnStatics.resolve(g, a)
        assertFalse(r.staticsConsistent)
        assertEquals(100.0, r.staticsResidualKnM, 1e-9)   // 1000 - 900
    }

    @Test fun self_weight_of_a_pin_ended_leaning_column() {
        // q = 10 kN/m on L = 5 m: W = 50 kN. Base moment from statics about B: Mb = 1.5 * 50 = 75 (G is at x = 1.5 m).
        val g = InclinedGeometry(4.0, 3.0, LeanDirection.WITH_H)
        val a = InclinedActions(nvKn = 0.0, hKn = 0.0, mtKnM = 0.0, mbKnM = 75.0, selfWeightKnPerM = 10.0)
        val r = InclinedColumnStatics.resolve(g, a)
        assertTrue(r.staticsConsistent)
        assertEquals(50.0 * 0.8, r.base.axialKn, 1e-9)    // W cos(theta) at the base
        assertEquals(0.0, r.top.axialKn, 1e-9)
        // Transverse load q sin(theta) = 6 kN/m on 5 m, simply supported: M at mid axis = 6 * 25 / 8 = 18.75.
        // Pin at both ends means Mb = Mt = 0 in the sense of an applied couple, and the statics above gives Mb = 75
        // only because the column carries its weight with the top free of moment; the mid value is the check.
        val mid = InclinedColumnStatics.sectionAt(g, a, 2.5)
        assertEquals(-18.75, mid.momentKnM, 1e-9)
    }

    @Test fun axis_length_and_zero_offset_guards() {
        var failed = false
        try { InclinedGeometry(0.0, 1.0, LeanDirection.WITH_H) } catch (e: IllegalArgumentException) { failed = true }
        assertTrue(failed)
        failed = false
        try { InclinedGeometry(3.0, -1.0, LeanDirection.WITH_H) } catch (e: IllegalArgumentException) { failed = true }
        assertTrue(failed)
    }
}
