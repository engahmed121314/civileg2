// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.6.2.1 (a) and (c). Boundaries are worked by hand from the clause:
 * (a) ln >= 4d, and the span field is the clear span ln, so with d = 500 mm, 4d = 2000 mm and the boundary
 *     sits at ln = 2000 mm: equal to it passes, a millimetre below it warns.
 * (c) projection = (bw - c2) / 2 against min(c2, 0.75 c1).
 */
class SBC18621DimensionsTest {
    private val engine = SBCAdvancedBeam()

    private fun check(spanMm: Double, c1: Double?, c2: Double?, bw: Double = 300.0) =
        engine.checkSpecialMomentFrameDimensions(bw, 500.0, spanMm, c1, c2).first

    private fun has(w: List<String>, tag: String) = w.any { it.contains(tag) }

    // ln is the entered span, so 4d = 2000 puts the boundary at span 2000 exactly. The clause says at least, so
    // equality passes and a millimetre below it warns.
    @Test fun a_passes_at_ln_equal_4d() = assertTrue(!has(check(2000.0, 500.0, 300.0), "18.6.2.1(a)"))
    @Test fun a_fails_just_below_4d() = assertTrue(has(check(1999.0, 500.0, 300.0), "18.6.2.1(a)"))
    @Test fun a_passes_just_above_4d() = assertTrue(!has(check(2001.0, 500.0, 300.0), "18.6.2.1(a)"))

    // The 6.0 m default field value reaches the note as 6000 mm, with no derivation between the input and the clause.
    @Test fun clear_span_6m_reaches_the_note_as_entered() {
        val notes = engine.checkSpecialMomentFrameDimensions(300.0, 500.0, 6000.0, 600.0, 600.0).second
        assertTrue(notes.any { it.contains("18.6.2.1(a): ln = 6000.0 mm") })
    }

    // c2 limit: c2 = 200, c1 = 400 (0.75 c1 = 300), limit = 200. bw 600 -> projection 200.
    @Test fun c_passes_at_c2_limit() = assertTrue(!has(check(9000.0, 400.0, 200.0, bw = 600.0), "18.6.2.1(c)"))
    @Test fun c_fails_just_over_c2_limit() = assertTrue(has(check(9000.0, 400.0, 200.0, bw = 602.0), "18.6.2.1(c)"))

    // 0.75 c1 limit: c2 = 300, c1 = 200 (0.75 c1 = 150), limit = 150. bw 600 -> projection 150.
    @Test fun c_passes_at_075c1_limit() = assertTrue(!has(check(9000.0, 200.0, 300.0, bw = 600.0), "18.6.2.1(c)"))
    @Test fun c_fails_just_over_075c1_limit() = assertTrue(has(check(9000.0, 199.0, 300.0, bw = 600.0), "18.6.2.1(c)"))

    // A missing column dimension is named and (c) is not run. Nothing is substituted, so a beam whose columns
    // were never entered cannot show a (c) pass. (a) needs no column dimension and still runs.
    @Test fun missing_columns_are_not_run() {
        val notes = engine.checkSpecialMomentFrameDimensions(300.0, 500.0, 6000.0, null, null).second
        assertTrue(notes.any { it.contains("supporting column c1 and c2 not entered - (c) not run") })
        assertTrue(notes.none { it.contains("18.6.2.1(c)") })
        assertTrue(notes.any { it.contains("18.6.2.1(a): ln = 6000.0 mm") })
    }

    @Test fun one_missing_column_is_named() {
        val notes = engine.checkSpecialMomentFrameDimensions(300.0, 500.0, 6000.0, 600.0, null).second
        assertTrue(notes.any { it.contains("supporting column c2 not entered") })
        assertTrue(notes.none { it.contains("18.6.2.1(c)") })
    }

    private fun design(combo: LoadCombination, c1: Double?) = engine.designBeam(
        BeamType.SimplySupported(2.5), BeamSectionType.RECTANGULAR, 30.0, 420.0, 20.0, 10.0, 300.0, 600.0,
        null, combo, supportC1Mm = c1, supportC2Mm = 300.0
    )

    @Test fun gated_on_special_moment_frame_combination() {
        // ln is the 2.5 m span, 2500 mm, against 4d = 4 x (600 - cover - 22). The note carries the entered span
        // unchanged, and the gravity combination must not run the check at all.
        val seismic = design(LoadCombination.DEAD_LIVE_EARTHQUAKE, 600.0)
        assertTrue(seismic.codeNotes.any { it.contains("18.6.2.1(a): ln = 2500.0 mm") })
        val gravity = design(LoadCombination.DEAD_LIVE, 600.0)
        assertTrue(!gravity.codeNotes.any { it.contains("18.6.2.1(a): ln") })
        assertEquals(false, has(gravity.warnings, "18.6.2.1(a)"))
    }
}
